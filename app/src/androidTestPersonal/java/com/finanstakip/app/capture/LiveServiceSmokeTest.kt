package com.finanstakip.app.capture

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.auth.OwnerSessions
import com.finanstakip.app.auth.PersonalAuthStorage
import com.finanstakip.app.auth.PersonalServices
import com.finanstakip.app.core.FinanceDatabase
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.rehearsal.SampleApi
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit operator smoke test. Only the isolated budget and the fixed messages below supply model context. */
@RunWith(AndroidJUnit4::class)
class LiveServiceSmokeTest {
    @Test fun signedInPhoneReconcilesSyntheticSources() = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue(arguments.getString("liveSynthetic") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val storage = PersonalAuthStorage(context)
        val services = requireNotNull(PersonalServices.configured)
        val session = checkNotNull(OwnerSessions.current(services.auth, storage)) { "Sign in before running the live smoke test" }
        val installation = storage.paymentInstallation()
        val api = SampleApi(services.paymentsUrl, { session.accessToken }, installation)
        api.register()

        val temporaryDb = "live-smoke-${UUID.randomUUID()}.db"
        try {
            FinanceDatabase(context, temporaryDb).use { db ->
                val budget = FinanceRepository(context, db)
                fun id(label: String) = UUID.nameUUIDFromBytes(("financepro/smoke/messages/v2/" + installation.id + label).toByteArray()).toString()
                val timestamp = 1_795_000_000_000L
                val messages = listOf(
                    "sms" to "Ada Kahve işyerinde 150,00 TL tutarında ödeme tamamlandı. İşlem no DEMO-825.",
                    "bank_push" to "Ada Kahve işyerinde 150,00 TL harcama gerçekleşti. İşlem no DEMO-825.",
                    "sms" to "Hesabınıza 850,00 TL maaş yatırıldı. İşlem no DEMO-941.",
                    "bank_push" to "Kendi hesaplarınız arasında 240,00 TL transfer tamamlandı. İşlem no DEMO-670.",
                )
                // A release check can bypass a previously cached decision; replay below still uses the same batch ID.
                val batchId = if (arguments.getString("freshBatch") == "true") UUID.randomUUID().toString() else id("batch")
                val batch = CaptureBatch(batchId, messages.mapIndexed { index, (channel, body) ->
                    val signals = requireNotNull(paymentMessage(body) { SignalIdentity.digest("masked-number", it) })
                    CaptureEvent(id("event$index"), 1, channel, "synthetic-$channel", timestamp + index * 1000, signals.toString())
                })
                val input = messageRequest(batch, budget.snapshot())
                val (events, result) = normalizeMessageReply(batch, api.classifyMessages(batch.id, input))
                assertTrue(budget.applyLiveBatch(batch.id, events, result))
                val replay = normalizeMessageReply(batch, api.classifyMessages(batch.id, input))
                assertTrue(budget.applyLiveBatch(batch.id, replay.first, replay.second))
                val records = budget.snapshot().transactions
                assertTrue(records.all { it.aiOrigin && it.currency == "TRY" })
                assertEquals(2, records.size)
                assertEquals(15_000L, records.single { it.kind == TransactionKind.EXPENSE }.amount)
                assertEquals(85_000L, records.single { it.kind == TransactionKind.INCOME }.amount)
                assertEquals(3, budget.livePrior().length())
                val cafe = records.single { it.kind == TransactionKind.EXPENSE }
                assertTrue(cafe.aiMerchant.contains("Ada", ignoreCase = true))
                assertTrue(budget.saveTransaction(cafe.copy(party = "My local cafe", category = "category_dining")))
                val next = CaptureBatch(UUID.randomUUID().toString(), listOf(CaptureEvent(id("next"), 1, "sms",
                    "synthetic-sms", timestamp + 86_400_000L,
                    JSONObject().put("message", "Kartınızdaki Ada Kahve harcaması tamamlandı: 195,00 TL.").toString())))
                val followup = normalizeMessageReply(next, api.classifyMessages(next.id, messageRequest(next, budget.snapshot())))
                assertTrue(budget.applyLiveBatch(next.id, followup.first, followup.second))
                val repeat = budget.snapshot().transactions.single { it.amount == 19_500L }
                assertEquals("My local cafe", repeat.party)
                assertEquals("category_dining", repeat.category)
            }
        } finally {
            context.deleteDatabase(temporaryDb)
        }
        Unit
    }
}

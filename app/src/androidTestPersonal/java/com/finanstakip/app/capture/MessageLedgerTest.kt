package com.finanstakip.app.capture

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.FinanceDatabase
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.possibleMerchants
import com.finanstakip.app.core.newId
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MessageLedgerTest {
    @Test fun correctionsReplaysAndLateNotificationsUseOriginalLedgerEntry() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "fixture-${newId()}.db"
        try {
            FinanceDatabase(context, dbName).use { db ->
                val repo = FinanceRepository(context, db)
                repo.accept("TY YEMEK", 0)
                val first = repo.snapshot().transactions.single()
                assertTrue(repo.saveTransaction(first.copy(party="Trendyol Yemek", category="category_dining")))
                repo.accept("TRENDYOL YMK POS", 60, alias="TY YEMEK")
                val second = repo.snapshot().transactions.single { it.id != first.id }
                assertEquals("Trendyol Yemek", second.party)
                assertEquals("category_dining", second.category)
                repo.accept("TRENDYOL YMK POS", 61, channel="bank_push", target=second.id)
                assertEquals(2, repo.snapshot().transactions.size)
                repo.accept("Mahalle Market", 62)
                assertEquals(3, repo.snapshot().transactions.size)
            }
        } finally {
            context.deleteDatabase(dbName)
        }
        Unit
    }

    @Test fun reviewUpdatesEarlierAliasesAndFutureBookingsAcrossReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val filename = "merchant-review-${newId()}.db"
        try {
            FinanceDatabase(context, filename).use { db ->
                val repo = FinanceRepository(context, db)
                repo.accept("ADA KAFE", 0)
                repo.accept("ADA POS", 30, alias = "ADA KAFE")
                val before = repo.snapshot().transactions
                val candidate = repo.snapshot().possibleMerchants().single()
                assertEquals(2, candidate.count)
                assertFalse(repo.matchMerchant(candidate.id, "Ada", "category_salary"))
                assertTrue(repo.matchMerchant(candidate.id, "Ada", "category_dining"))
                assertTrue(repo.snapshot().possibleMerchants().isEmpty())
                for (row in repo.snapshot().transactions) {
                    val old = before.single { it.id == row.id }
                    assertEquals(old.copy(party = "Ada", category = "category_dining", merchantEditedAt = row.merchantEditedAt), row)
                    assertTrue(row.merchantEditedAt > 0)
                }
            }
            FinanceDatabase(context, filename).use { db ->
                val repo = FinanceRepository(context, db)
                repo.accept("Ada Pos", 61)
                repo.accept("ADA KAFE SUBE 2", 95, alias = "ADA POS")
                assertEquals(4, repo.snapshot().transactions.size)
                assertTrue(repo.snapshot().transactions.all { it.party == "Ada" && it.category == "category_dining" })
                assertTrue(repo.snapshot().possibleMerchants().isEmpty())
            }
        } finally {
            context.deleteDatabase(filename)
        }
        Unit
    }

    private suspend fun FinanceRepository.accept(merchant: String, minute: Int, channel: String = "sms",
                       alias: String = "", target: String = "") {
        val text = "$merchant · 185,50 TL"
        val batch = CaptureBatch(newId(), listOf(CaptureEvent(newId(), 1, channel, channel,
            1795000000000L + minute * 60_000L, JSONObject().put("message", text).toString())))
        val input = messageRequest(batch, snapshot())
        if (alias.isNotEmpty()) assertTrue(input.getJSONArray("rules").toString().contains(alias))
        if (target.isNotEmpty()) assertTrue(input.getJSONArray("prior").toString().contains(target))
        val g = JSONObject().put("events", JSONArray().put(1)).put("kind","expense")
            .put("amount_minor",18550).put("currency","TRY").put("amount_quote","185,50")
            .put("merchant",merchant).put("category","category_shopping").put("matched_alias",alias)
            .put("reference","").put("target",target)
        val (events, groups) = normalizeMessageReply(batch, JSONArray().put(g))
        assertTrue(applyLiveBatch(batch.id,events,groups))
        assertTrue(applyLiveBatch(batch.id,events,groups))
    }
}

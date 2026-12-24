package com.finanstakip.app.providers

import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.capture.*
import java.util.UUID
import com.finanstakip.app.core.FinanceDatabase
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.exportBackup
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class DirectProviderTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val group = """{"events":[1],"kind":"expense","amount_minor":1234,"currency":"USD",
        "amount_quote":"12.34","merchant":"Ada Coffee","reference":"","category":"category_coffee",
        "matched_alias":"","prior":0}"""

    private fun reply(id: String, decision: String): JSONObject {
        val text = JSONObject().put("groups", JSONArray().put(JSONObject(decision))).toString()
        val block = JSONObject().put("text", text)
        return when (id) {
            "openai" -> JSONObject().put("status", "completed").put("output", JSONArray().put(JSONObject()
                .put("type", "message").put("content", JSONArray().put(block.put("type", "output_text")))))
            "anthropic" -> JSONObject().put("stop_reason", "end_turn").put("content", JSONArray().put(block.put("type", "text")))
            else -> JSONObject().put("choices", JSONArray().put(JSONObject().put("finish_reason", "stop")
                .put("message", JSONObject().put("content", text))))
        }
    }

    @Test fun allAdaptersSendOnlyProjectedFieldsAndAcceptValidReplies() {
        for (provider in catalog) {
            val id = provider.choice.id
            val client = DirectProvider(context) { _, body ->
                assertFalse(body.toString().contains("fixture-secret"))
                assertFalse(body.toString().contains("private-field"))
                when (id) {
                    "openai" -> assertFalse(body.getBoolean("store"))
                    "anthropic" -> assertTrue(body.has("output_config"))
                    else -> assertEquals("deny", body.getJSONObject("provider").getString("data_collection"))
                }
                reply(id, group)
            }
            val account = Account(Connection(id, provider.models.first().id, 1), "fixture-secret")
            client.test(account)
            val event = JSONObject().put("message", "Ada Coffee 12.34 USD").put("channel", "sms")
                .put("received_at_ms", 1760000000000L).put("id", "private-field").put("note", "private-field")
            val previous = JSONObject(event.toString()).put("kind", "expense").put("merchant", "Ada Coffee")
                .put("amount_minor", 1234).put("currency", "USD")
            val request = JSONObject().put("events", JSONArray().put(event)).put("rules", JSONArray())
                .put("prior", JSONArray().put(previous))
            assertEquals(1, client.classify(account, request).length())
            for (bad in listOf(group.replace("1234", "123"), group.replace("[1]", "[2]"),
                group.replace("12.34", "2.34"), group.replace("Ada Coffee", "Another merchant"),
                group.replace("category_coffee", "category_salary"), group.replace("prior", "target"))) {
                val rejected = DirectProvider(context) { _, _ -> reply(id, bad) }
                assertTrue(runCatching { rejected.classify(account, request) }.exceptionOrNull() is ServiceFailure)
            }
        }
    }

    @Test fun retryCommitsOnceAndDoesNotSendAfterRevocation() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("isolated") == "true")
        val phone = object : ContextWrapper(context) {
            override fun checkPermission(permission: String, pid: Int, uid: Int) = PackageManager.PERMISSION_GRANTED
        }
        check(!DeviceKey.configured(context))
        val db = FinanceDatabase(context, "fake-account-" + UUID.randomUUID() + ".db")
        val repo = FinanceRepository(context, db)
        val model = catalog.first().models.first().id
        val revision = DeviceKey.options(phone).active.revision
        val event = CaptureEvent(UUID.randomUUID().toString(), 1, "sms", "fixture", System.currentTimeMillis() + 60000,
            JSONObject().put("message", "Ada Coffee 12.34 USD").toString())
        try {
            DeviceKey.activate(phone, "openai", model, "fixture", revision) {}
            LiveIntake.select(phone, LiveIntake.SMS, true)
            CaptureQueue(phone).use { queue ->
                assertEquals(EnqueueResult.ADDED, queue.enqueue(event))
                val offline = DirectProvider(context) { _, _ -> throw ServiceFailure(503) }
                assertTrue(runCatching { LiveDelivery.drain(phone, true, offline, repo) }.isFailure)
                assertEquals(1L, queue.pendingCount())
                val valid = DirectProvider(context) { _, _ -> reply("openai", group) }
                LiveDelivery.drain(phone, true, valid, repo)
                assertEquals(0L, queue.pendingCount())
                assertEquals(1234L, repo.snapshot().transactions.single().amount)
                assertEquals(EnqueueResult.REPLAY, queue.enqueue(event))
                queue.enqueue(event.copy(id = UUID.randomUUID().toString()))
                LiveIntake.select(phone, LiveIntake.SMS, false)
                LiveDelivery.drain(phone, true, DirectProvider(context) { _, _ -> error("Revoked") }, repo)
                assertEquals(0L, queue.pendingCount())
                assertEquals(1, repo.snapshot().transactions.size)
            }
        } finally {
            db.close()
            context.deleteDatabase(db.databaseName)
            DeviceKey.remove(phone)
        }
    }

    @Test fun syntheticKeyStaysEncryptedAndOutsideTheBackup() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("isolated") == "true")
        check(!DeviceKey.configured(context))
        val original = DeviceKey.options(context).active
        val model = catalog.first().models.first().id
        val fake = "fixture-secret-123"
        try {
            DeviceKey.activate(context, "openai", model, fake, original.revision) {}
            val current = DeviceKey.current(context)
            assertEquals(fake, current.key)
            assertFalse(current.toString().contains(fake))
            val prefs = context.getSharedPreferences("direct-provider-v1", 0)
            assertFalse(prefs.all.toString().contains(fake))
            FinanceRepository.get(context).exportBackup().use {
                val budget = it.manifest.toString(Charsets.UTF_8)
                assertFalse(budget.contains(fake))
                assertFalse(budget.contains(prefs.getString("cipher", null)!!))
            }
            assertTrue(runCatching {
                DeviceKey.activate(context, "openai", model, "bad", current.connection.revision) { throw ServiceFailure(401) }
            }.isFailure)
            assertEquals(fake, DeviceKey.current(context).key)
        } finally {
            DeviceKey.remove(context)
        }
        assertFalse(DeviceKey.configured(context))
    }
}

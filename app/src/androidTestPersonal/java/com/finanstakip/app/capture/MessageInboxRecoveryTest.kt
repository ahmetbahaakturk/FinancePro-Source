package com.finanstakip.app.capture

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.auth.PersonalAuthStorage
import com.finanstakip.app.auth.PersonalSession
import com.finanstakip.app.core.FinanceDatabase
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.exportBackup
import com.finanstakip.app.core.newId
import com.finanstakip.app.core.restoreBackup
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MessageInboxRecoveryTest {
    @Test fun restoredBackupAndServerResultsRetainOneCopyAndOwnerEdits() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val prefix = "recovery-" + newId()
        val preferences = mutableSetOf<String>()
        val context = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val scoped = prefix + name
                synchronized(preferences) { preferences.add(scoped) }
                return super.getSharedPreferences(scoped, mode)
            }
        }
        val first = page(1, 12000, "Fixture Cafe")
        val second = page(2, 34000, "Fixture Market")
        val pages = listOf(first, second)
        val end = JSONObject().put("pending", 0)
        try {
            PersonalAuthStorage(context).saveSession(PersonalSession("fixture-access", "fixture-refresh", Long.MAX_VALUE))
            context.getSharedPreferences("owner_budget_backup", 0).edit().putLong("revision", 1).commit()
            FinanceDatabase(context, prefix + "-old").use { old ->
                val original = FinanceRepository(context, old)
                MessageInbox.collect(context, original) { if (it == 0L) first else end }
                val row = original.snapshot().transactions.single()
                assertTrue(original.saveTransaction(row.copy(party = "My cafe")))
                original.exportBackup().use { snapshot ->
                    MessageInbox.collect(context, original) { pages.getOrNull(it.toInt()) ?: end }
                    val expected = original.snapshot().transactions.associate { it.id to it.party }
                    assertEquals(2, expected.size)
                    FinanceDatabase(context, prefix + "-new").use { fresh ->
                        val recovered = FinanceRepository(context, fresh)
                        val empty = recovered.exportBackup().use { it.digest }
                        recovered.restoreBackup(snapshot.manifest, snapshot.blobs, empty)
                        // The persisted cursor is ahead of the restored ledger. The second run simulates lost app storage.
                        val cursors = mutableListOf<Long>()
                        MessageInbox.collect(context, recovered) { cursors.add(it); pages.getOrNull(it.toInt()) ?: end }
                        assertEquals(listOf(0L, 1L, 2L), cursors)
                        context.getSharedPreferences("payment_result_inbox", 0).edit().clear().commit()
                        MessageInbox.collect(context, recovered) { pages.getOrNull(it.toInt()) ?: end }
                        assertEquals(expected, recovered.snapshot().transactions.associate { it.id to it.party })
                        assertTrue("My cafe" in expected.values)
                    }
                }
            }
        } finally {
            base.deleteDatabase(prefix + "-old")
            base.deleteDatabase(prefix + "-new")
            synchronized(preferences) { preferences.forEach { base.deleteSharedPreferences(it) } }
        }
        Unit
    }

    private fun page(position: Long, amount: Long, merchant: String): JSONObject {
        val header = JSONObject().put("id", newId()).put("revision", 1).put("channel", "sms")
            .put("received_at_ms", 1795000000000L + position * 60_000).put("source_id", "a".repeat(64))
        val group = JSONObject().put("events", JSONArray().put(1)).put("kind", "expense")
            .put("amount_minor", amount).put("currency", "TRY").put("merchant", merchant)
            .put("reference", "").put("matched_alias", "").put("category", "category_shopping")
        return JSONObject().put("batch_id", newId()).put("position", position).put("pending", 0)
            .put("result", JSONObject().put("events", JSONArray().put(header)).put("groups", JSONArray().put(group)))
    }
}

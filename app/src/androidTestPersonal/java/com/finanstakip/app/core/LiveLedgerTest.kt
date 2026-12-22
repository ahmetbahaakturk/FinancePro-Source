package com.finanstakip.app.core

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class LiveLedgerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "live-ledger-test-${newId()}.db"
    private val timestamp = 1_790_000_000_000L
    private val reference = "a".repeat(64)

    @After fun removeIsolatedBudget() { context.deleteDatabase(name) }

    @Test fun groupsPostOnceAndRespectEditsAfterRestart() = runBlocking {
        val batch = newId()
        val purchase = event()
        val own = event(clues = listOf("completed", "transfer", "own"), hash = "d".repeat(64))
        val salary = event(clues = listOf("completed", "credit", "salary"), hash = "c".repeat(64))
        val events = array(purchase, own, salary)
        val groups = array(group(purchase), group(own, "neutral", "transfer"), group(salary, kind = "income", category = "category_salary"))
        FinanceDatabase(context, name).use { db ->
            val repo = FinanceRepository(context, db)
            assertTrue(repo.applyLiveBatch(batch, events, groups))
            val rows = repo.state.value.transactions
            assertEquals(2, rows.size)
            assertTrue(rows.all { it.aiOrigin && it.amount == 4560L })
            assertEquals(3, repo.livePrior().length())
            val expense = rows.single { it.kind == TransactionKind.EXPENSE }
            assertTrue(repo.saveTransaction(expense.copy(amount = 5400L, party = "Edited locally", aiOrigin = false)))
        }
        FinanceDatabase(context, name).use { db ->
            val repo = FinanceRepository(context, db)
            assertTrue(repo.applyLiveBatch(batch, events, groups))
            assertTrue(repo.applyLiveBatch(newId(), events, groups))
            val expense = repo.snapshot().transactions.single { it.kind == TransactionKind.EXPENSE }
            val push = event(channel = "bank_push")
            assertTrue(repo.applyLiveBatch(newId(), array(push), array(group(push, "attach", target = expense.id))))
            assertEquals(listOf(expense), repo.state.value.transactions.filter { it.kind == TransactionKind.EXPENSE })
            assertEquals(5400L, expense.amount)
            assertTrue(expense.aiOrigin)
            assertEquals("Edited locally", expense.party)
            assertFalse(repo.livePrior().toString().contains(expense.party))
        }
    }

    @Test fun noPartialWriteOnInvalidMoneyCategoryOrTarget() = runBlocking {
        FinanceDatabase(context, name).use { db ->
            val repo = FinanceRepository(context, db)
            val a = event()
            val b = event(hash = "b".repeat(64))
            val events = array(a, b)
            for (invalid in listOf(group(b, amount = 42), group(b, category = "category_salary"), group(b, "attach", target = newId()))) {
                assertFalse(repo.applyLiveBatch(newId(), events, array(group(a), invalid)))
                assertTrue(repo.snapshot().transactions.isEmpty())
                assertEquals(0, repo.livePrior().length())
            }
            assertTrue(repo.applyLiveBatch(newId(), events, array(group(a), group(b))))
            assertEquals(2, repo.state.value.transactions.size)
        }
    }

    @Test fun ignoredPendingAndRecentlyEnteredManualPaymentsDoNotAlterTheBudget() = runBlocking {
        FinanceDatabase(context, name).use { db ->
            val repo = FinanceRepository(context, db)
            val a = event()
            val b = event()
            val c = event()
            val time = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault())
            val manual = Transaction(kind = TransactionKind.EXPENSE, amount = 4560, currency = "TRY", party = "Manually recorded",
                date = time.toLocalDate(), time = time.toLocalTime())
            assertTrue(repo.saveTransaction(manual))
            assertTrue(repo.applyLiveBatch(newId(), array(a, b, c), array(group(a, "ignore", "none", 0),
                group(b, "pending", "none", 0), group(c))))
            assertEquals(listOf(manual), repo.state.value.transactions)
            val prior = repo.livePrior().getJSONObject(0)
            assertEquals(manual.id, prior.getString("id"))
            assertTrue(prior.isNull("reference"))
            assertEquals(6, prior.length())
        }
    }

    @Test fun versionOneBudgetSurvivesUpgradeAndIgnoresReplayOfDeletedEntries() = runBlocking {
        val old = Transaction(kind = TransactionKind.INCOME, amount = 1200, currency = "USD", party = "Local fixture",
            date = java.time.LocalDate.of(2026, 1, 1), time = java.time.LocalTime.NOON)
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE records (type TEXT NOT NULL,id TEXT NOT NULL,data TEXT NOT NULL,PRIMARY KEY(type,id))")
            db.execSQL("CREATE TABLE seen_notices (id TEXT PRIMARY KEY NOT NULL)")
            val record = FinanceCodec.encode(FinanceState(transactions = listOf(old))).first()
            val oldData = JSONObject(record.data).apply { remove("aiOrigin"); remove("category") }
            db.execSQL("INSERT INTO records VALUES(?,?,?)", arrayOf(record.type, record.id, oldData.toString()))
            db.version = 1
        }
        FinanceDatabase(context, name).use { db ->
            val repo = FinanceRepository(context, db)
            assertEquals(listOf(old), repo.snapshot().transactions)
            val first = event()
            assertTrue(repo.applyLiveBatch(newId(), array(first), array(group(first))))
            val id = repo.state.value.transactions.single { it.aiOrigin }.id
            assertTrue(repo.deleteTransaction(id))
        }
        FinanceDatabase(context, name).use { db ->
            val repo = FinanceRepository(context, db)
            val duplicate = event(channel = "bank_push")
            assertTrue(repo.applyLiveBatch(newId(), array(duplicate), array(group(duplicate))))
            assertEquals(listOf(old), repo.snapshot().transactions)
            assertEquals(1, repo.livePrior().length())
        }
    }

    private fun event(channel: String = "sms", clues: List<String> = listOf("completed", "purchase"), hash: String = reference) =
        JSONObject().put("id", newId()).put("revision", 1).put("received_at_ms", timestamp)
            .put("channel", channel).put("source_id", "f".repeat(64))
            .put("signals", JSONObject().put("clues", JSONArray(clues)).put("reference", hash)
                .put("amounts", array(JSONObject().put("amount_minor", 4560).put("currency", "TRY"))))

    private fun group(event: JSONObject, action: String = "create", kind: String = "expense", amount: Long = 4560,
                      category: String = if (action == "create") "category_other" else "", target: String? = null) =
        JSONObject().put("event_ids", JSONArray().put(event.getString("id"))).put("action", action).put("kind", kind)
            .put("amount_minor", amount).put("currency", if (amount == 0L) "" else "TRY")
            .put("target", target ?: JSONObject.NULL).put("category", category)

    private fun array(vararg items: JSONObject) = JSONArray(items.toList())
}

package com.finanstakip.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.*
import com.finanstakip.app.ui.theme.FinanceProTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class TransactionRemovalTest {
    @get:Rule val compose = createComposeRule()

    @Test fun fullLeftSwipeRemovesRepaymentAndUndoRestoresItWithItsAttachment() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "remove-${newId()}.db"
        val today = LocalDate.now()
        val debt = Debt(receivable = false, amount = 1800, currency = "EUR", party = "Fixture loan", date = today)
        val attachment = Attachment(newId(), "fixture.txt", "text/plain")
        val file = File(context.filesDir, "attachments/${attachment.id}/${attachment.name}")
        val settlement = Transaction(kind = TransactionKind.DEBT_PAID, amount = debt.amount, currency = "EUR",
            party = debt.party, date = today, time = LocalTime.NOON, debtId = debt.id, attachments = listOf(attachment))
        val income = settlement.copy(id = newId(), kind = TransactionKind.INCOME, category = null,
            debtId = null, party = "Fixture salary", attachments = emptyList())
        try {
            file.parentFile?.mkdirs()
            file.writeText("Synthetic receipt")
            FinanceDatabase(context, name).use { database ->
                val repo = FinanceRepository(context, database)
                runBlocking {
                    assertTrue(repo.saveDebt(debt))
                    assertTrue(repo.saveTransaction(settlement))
                    assertTrue(repo.saveTransaction(income))
                }
                compose.setContent {
                    val state by repo.state.collectAsState()
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        FinanceProTheme {
                            FinanceScaffold(state, repo, repo, dark = false)
                        }
                    }
                }
                assertEquals(0L, repo.state.value.remaining(debt))
                compose.onNodeWithTag("finance-open-menu").performClick()
                compose.onNodeWithTag("finance-tab-HISTORY").performClick()
                val row = compose.onNodeWithText(debt.party)
                val delete = compose.onNodeWithText(context.getString(R.string.transaction_delete_action))
                row.performTouchInput { swipeLeft(startX = width * .65f, endX = width * .34f, durationMillis = 120) }
                delete.assertIsDisplayed()
                assertEquals(2, repo.state.value.transactions.size)
                row.performTouchInput { swipeRight() }
                delete.assertDoesNotExist()

                row.performTouchInput { swipeLeft() }
                compose.waitUntil(5_000) { repo.state.value.transactions.size == 1 }
                row.assertDoesNotExist()
                compose.onNodeWithText(context.getString(R.string.transaction_deleted)).assertIsDisplayed()
                assertEquals(debt.amount, database.readState().remaining(debt))
                assertTrue(file.isFile)

                compose.onNodeWithText(context.getString(R.string.inbox_undo)).performClick()
                compose.waitUntil(5_000) { repo.state.value.transactions.size == 2 }
                row.assertIsDisplayed()
                assertEquals(settlement, database.readState().transactions.single { it.id == settlement.id })
                assertEquals(0L, database.readState().remaining(debt))
                assertEquals("Synthetic receipt", file.readText())

                row.performTouchInput { swipeLeft() }
                compose.waitUntil(5_000) { repo.state.value.transactions.size == 1 }
                compose.onNodeWithTag("finance-open-menu").performClick()
                compose.onNodeWithTag("finance-tab-HOME").performClick()
                compose.waitUntil(5_000) { !file.exists() }
                assertFalse(runBlocking { repo.saveTransaction(settlement, requireExisting = true) })
            }
        } finally {
            context.deleteDatabase(name)
            file.delete()
            file.parentFile?.delete()
        }
    }
}

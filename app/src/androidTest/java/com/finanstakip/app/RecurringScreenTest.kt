package com.finanstakip.app

import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.PreviewData
import com.finanstakip.app.core.RecurringPlan
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.forms.RecurringScreen
import com.finanstakip.app.ui.theme.FinanceProTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class RecurringScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun editingAndEndingAPlanPreservesItsRecordedTransactions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val start = LocalDate.of(2025, 2, 14)
        val plan = RecurringPlan(
            kind = TransactionKind.EXPENSE, amount = 1_500, currency = "EUR",
            party = "Phone plan", category = "category_subscription", startDate = start,
        )
        val payment = Transaction(
            kind = plan.kind, amount = 1_500, currency = plan.currency, party = plan.party,
            date = start, time = LocalTime.NOON, planId = plan.id, dueDate = start,
        )
        val state = FinanceState(plans = listOf(plan), transactions = listOf(payment))
        val repository = FinanceRepository.preview(context, PreviewData(state, emptyMap()))
        try {
            compose.setContent {
                FinanceProTheme { RecurringScreen(repository.state.collectAsState().value, repository, onBack = {}) }
            }
            compose.onNodeWithText(plan.party).performClick()
            val renamed = "Home phone"
            compose.onNodeWithContentDescription(context.getString(R.string.recurring_name))
                .performTextReplacement(renamed)
            compose.onNodeWithText(context.getString(R.string.recurring_save_plan)).performClick()
            compose.waitUntil { repository.state.value.plans.single().party == renamed }
            compose.onNodeWithText(renamed).performClick()
            val stop = context.getString(R.string.recurring_end_plan)
            compose.onNodeWithText(stop).performScrollTo().performClick()
            compose.onNode(hasText(stop) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
            compose.waitUntil { !repository.state.value.plans.single().active }
            assertEquals(plan.id, repository.state.value.plans.single().id)
            assertEquals(listOf(payment), repository.state.value.transactions)
            compose.onAllNodesWithText(renamed).assertCountEquals(0)
        } finally {
            repository.discardPreview()
        }
    }

    @Test
    fun showsEachActivePlanOnceInItsOwnTabEvenAfterRecordingAnOccurrence() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val start = LocalDate.now().withDayOfMonth(1)
        val bill = RecurringPlan(
            kind = TransactionKind.EXPENSE, amount = 12_500, currency = "EUR",
            party = "Example internet plan", category = "category_subscription", startDate = start,
        )
        val salary = RecurringPlan(
            kind = TransactionKind.INCOME, amount = 98_000, currency = "EUR",
            party = "Example salary plan", category = "category_salary", startDate = start,
        )
        val archivedName = "Archived plan"
        val recordedBill = Transaction(
            kind = bill.kind, amount = checkNotNull(bill.amount), currency = bill.currency,
            party = bill.party, date = start, time = LocalTime.NOON, planId = bill.id, dueDate = start,
        )
        val state = FinanceState(
            plans = listOf(bill, salary, bill.copy(id = "archived", party = archivedName, active = false)),
            transactions = listOf(recordedBill),
        )
        val repository = FinanceRepository.preview(context, PreviewData(state, emptyMap()))
        try {
            compose.setContent {
                FinanceProTheme { RecurringScreen(state, repository, onBack = {}) }
            }
            compose.onNodeWithText(context.getString(R.string.transaction_expense)).assertIsSelected()
            compose.onAllNodesWithText(bill.party).assertCountEquals(1)
            compose.onAllNodesWithText(salary.party).assertCountEquals(0)
            compose.onAllNodesWithText(archivedName).assertCountEquals(0)

            val incomeTab = compose.onNodeWithText(context.getString(R.string.transaction_income))
            incomeTab.performClick()
            incomeTab.assertIsSelected()
            compose.onNodeWithText(salary.party).assertIsDisplayed()
            compose.onAllNodesWithText(bill.party).assertCountEquals(0)
        } finally {
            repository.discardPreview()
        }
    }
}

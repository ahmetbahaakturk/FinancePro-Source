package com.finanstakip.app

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.PreviewData
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.ui.theme.FinanceProTheme
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PossibleNamesScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun reviewFromHomeUpdatesOnlyTheChosenDirectionAcrossCurrencies() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val a = Transaction(kind = TransactionKind.EXPENSE, amount = 475, currency = "TRY", party = "Cafe",
            category = "category_shopping", date = LocalDate.now(), time = LocalTime.NOON, aiOrigin = true, aiMerchant = "CAFE")
        val b = a.copy(id = "euro", currency = "EUR", aiMerchant = "Café ")
        val income = a.copy(id = "income", kind = TransactionKind.INCOME, category = "category_salary")
        val manual = a.copy(id = "manual", aiOrigin = false, aiMerchant = "")
        val repo = FinanceRepository.preview(context, PreviewData(FinanceState(transactions = listOf(a, b, income, manual)), emptyMap()))
        val title = context.getString(R.string.merchant_review_title)
        try {
            compose.setContent {
                val state by repo.state.collectAsState()
                var open by rememberSaveable { mutableStateOf(false) }
                FinanceProTheme {
                    if (open) EditionPossibleNames(state, repo) { open = false }
                    else EditionPossibleNamesShortcut(state) { open = true }
                }
            }
            compose.onNodeWithText(title).performClick()
            val expenseRows = context.getString(R.string.merchant_review_rows, context.getString(R.string.transaction_expense), 2)
            compose.onNodeWithText(expenseRows).performClick()
            val category = context.getString(R.string.merchant_review_category, context.getString(R.string.category_shopping))
            compose.onNodeWithText(category).performClick()
            compose.onNodeWithText(context.getString(R.string.category_dining)).performClick()
            compose.onNode(hasSetTextAction()).performTextReplacement("Corner Café")
            compose.onNodeWithText(context.getString(R.string.merchant_review_apply)).performClick()
            compose.waitUntil(5000) { repo.state.value.transactions.count { it.party == "Corner Café" } == 2 }
            assertEquals(income, repo.state.value.transactions.single { it.id == income.id })
            assertEquals(manual, repo.state.value.transactions.single { it.id == manual.id })
            val incomeRows = context.getString(R.string.merchant_review_rows, context.getString(R.string.transaction_income), 1)
            compose.onNodeWithText(incomeRows).performClick()
            compose.onNodeWithText(context.getString(R.string.merchant_review_apply)).performClick()
            compose.onNodeWithText(context.getString(R.string.merchant_review_empty)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.form_back)).performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isEmpty() }
        } finally {
            repo.discardPreview()
        }
    }
}

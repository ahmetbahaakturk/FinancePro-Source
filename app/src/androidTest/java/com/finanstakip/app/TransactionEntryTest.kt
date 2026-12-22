package com.finanstakip.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.Debt
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.PreviewData
import com.finanstakip.app.core.SavedName
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionArgs
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.forms.TransactionForm
import com.finanstakip.app.ui.theme.FinanceProTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class TransactionEntryTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun savingWithoutPickingACategoryUsesOther() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val state = FinanceState()
        val repository = FinanceRepository.preview(context, PreviewData(state, emptyMap()))
        val saved = AtomicReference<Transaction>()
        try {
            compose.setContent {
                FinanceProTheme {
                    TransactionForm(state, repository, TransactionArgs(), onBack = {}, onNewDebt = {},
                        onManageNames = {}, onSaved = saved::set, initialCurrency = "EUR")
                }
            }
            compose.onNodeWithContentDescription(context.getString(R.string.transaction_amount)).performTextInput("8")
            compose.onNodeWithContentDescription(context.getString(R.string.transaction_party_placeholder))
                .performScrollTo().performTextInput("Example cafe")
            compose.onNodeWithText(context.getString(R.string.entry_save_expense)).performClick()
            compose.waitUntil(5_000) { saved.get() != null }
            assertEquals("category_other", saved.get().category)
            assertEquals("category_other", repository.state.value.transactions.single().category)
        } finally {
            repository.discardPreview()
        }
    }

    @Test
    fun narrowFormValidatesAmountThenFillsPartyAndCategoryFromOneSavedContact() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val contact = SavedName(name = "Example market", category = "category_groceries")
        val state = FinanceState(names = listOf(contact))
        val repository = FinanceRepository.preview(context, PreviewData(state, emptyMap()))
        val saved = AtomicReference<Transaction>()
        try {
            compose.setContent {
                FinanceProTheme {
                    Box(Modifier.width(320.dp).fillMaxHeight()) {
                        TransactionForm(
                            state, repository, TransactionArgs(), onBack = {}, onNewDebt = {},
                            onManageNames = {}, onSaved = saved::set, initialCurrency = "EUR",
                        )
                    }
                }
            }
            val save = compose.onNodeWithText(context.getString(R.string.entry_save_expense))
            val amount = compose.onNodeWithContentDescription(context.getString(R.string.transaction_amount))
            save.performClick()
            amount.assertIsFocused().performTextInput("25")
            amount.performImeAction()
            val party = compose.onNodeWithContentDescription(context.getString(R.string.transaction_party_placeholder))
            party.assertIsFocused().performTextInput("Example")
            compose.onNode(hasText(contact.name) and !hasContentDescription(contact.name, substring = true))
                .performScrollTo().performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.form_back)).performScrollTo().performClick()
            compose.onNodeWithText(context.getString(R.string.form_keep_editing)).performClick()
            save.performClick()
            compose.waitUntil(5_000) { saved.get() != null }
            val record = saved.get()
            assertEquals(2_500L, record.amount)
            assertEquals("EUR", record.currency)
            assertEquals(contact.name, record.party)
            assertEquals(contact.category, record.category)
        } finally {
            repository.discardPreview()
        }
    }

    @Test
    fun historyShortcutSetsNameAndCategoryWhilePreservingTheNewAmountAndCurrency() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prior = Transaction(
            kind = TransactionKind.EXPENSE, amount = 4_000, currency = "USD", party = "Neighborhood cafe",
            category = "category_coffee", date = LocalDate.now(), time = LocalTime.NOON,
        )
        val state = FinanceState(transactions = listOf(prior))
        val repository = FinanceRepository.preview(context, PreviewData(state, emptyMap()))
        val saved = AtomicReference<Transaction>()
        try {
            compose.setContent {
                FinanceProTheme {
                    TransactionForm(
                        state, repository, TransactionArgs(), onBack = {}, onNewDebt = {},
                        onManageNames = {}, onSaved = saved::set, initialCurrency = "EUR",
                    )
                }
            }
            compose.onNodeWithContentDescription(context.getString(R.string.transaction_amount))
                .performClick().performTextInput("12")
            val shortcut = context.getString(
                R.string.counterparty_option, prior.party, context.getString(R.string.category_coffee),
            )
            compose.onNodeWithContentDescription(shortcut).performClick()
            compose.onNodeWithText(context.getString(R.string.entry_save_expense)).performClick()
            compose.waitUntil(5_000) { saved.get() != null }
            assertEquals(1_200L, saved.get().amount)
            assertEquals("EUR", saved.get().currency)
            assertEquals(prior.party, saved.get().party)
            assertEquals(prior.category, saved.get().category)
        } finally {
            repository.discardPreview()
        }
    }

    @Test
    fun choosingAReceivableRecordsOnlyItsRemainingBalanceInTheDebtCurrency() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val debt = Debt(
            receivable = true, amount = 12_500, currency = "USD", party = "Example borrower", date = LocalDate.now(),
        )
        val previous = Transaction(
            kind = TransactionKind.DEBT_RECEIVED, amount = 2_000, currency = debt.currency, party = debt.party,
            debtId = debt.id, date = debt.date, time = LocalTime.NOON,
        )
        val state = FinanceState(debts = listOf(debt), transactions = listOf(previous))
        val repository = FinanceRepository.preview(context, PreviewData(state, emptyMap()))
        val saved = AtomicReference<Transaction>()
        try {
            compose.setContent {
                FinanceProTheme {
                    TransactionForm(
                        state, repository, TransactionArgs(), onBack = {}, onNewDebt = {},
                        onManageNames = {}, onSaved = saved::set, initialCurrency = "EUR",
                    )
                }
            }
            compose.onNodeWithText(context.getString(R.string.record_debt_mode)).performClick()
            compose.onNodeWithText(context.getString(R.string.transaction_debt_received)).performClick()
            compose.onNodeWithText(debt.party).performScrollTo().performClick().assertIsSelected()
            compose.onNodeWithText(context.getString(R.string.record_save_collection)).performClick()
            compose.waitUntil(5_000) { saved.get() != null }
            val record = saved.get()
            assertEquals(10_500L, record.amount)
            assertEquals(debt.currency, record.currency)
            assertEquals(debt.id, record.debtId)
            assertEquals(TransactionKind.DEBT_RECEIVED, record.kind)
        } finally {
            repository.discardPreview()
        }
    }
}

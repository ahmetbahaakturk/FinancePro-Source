package com.finanstakip.app

import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.Debt
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.PreviewData
import com.finanstakip.app.forms.DebtsScreen
import com.finanstakip.app.forms.SavedNamesScreen
import com.finanstakip.app.ui.theme.FinanceProTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class SecondaryRecordFlowTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun newDebtKeepsEditedFieldsAndReturnsTheSavedRecordToTheCallingEntry() {
        val repository = FinanceRepository.preview(context, PreviewData(FinanceState(), emptyMap()))
        val returned = AtomicReference<Debt?>()
        try {
            compose.setContent {
                FinanceProTheme {
                    DebtsScreen(
                        repository.state.collectAsState().value, repository, openForm = {},
                        onOpenHistory = {}, initialNewDebt = true, onBack = {}, onCreatedFromEntry = returned::set,
                    )
                }
            }
            val save = compose.onNodeWithText(context.getString(R.string.record_save_debt))
            save.performClick()
            val amount = compose.onNodeWithContentDescription(context.getString(R.string.record_debt_amount))
            amount.assertIsFocused().performTextInput("25")
            amount.performImeAction()
            val name = compose.onNodeWithContentDescription(context.getString(R.string.debt_lent_party))
            name.assertIsFocused().performTextInput("Sample borrower")
            compose.onNodeWithContentDescription(context.getString(R.string.form_back)).performScrollTo().performClick()
            compose.onNodeWithText(context.getString(R.string.form_keep_editing)).performClick()
            save.performClick()
            compose.waitUntil(5_000) { returned.get() != null }
            assertEquals("Sample borrower", returned.get()?.party)
            assertEquals(repository.state.value.debts.single().id, returned.get()?.id)
        } finally {
            repository.discardPreview()
        }
    }

    @Test
    fun contactCreationOpensMissingCategoryAndAccidentalBackProtectsAnEdit() {
        val repository = FinanceRepository.preview(context, PreviewData(FinanceState(), emptyMap()))
        try {
            compose.setContent {
                FinanceProTheme { SavedNamesScreen(repository.state.collectAsState().value, repository, onBack = {}) }
            }
            compose.onNodeWithText(context.getString(R.string.nav_add)).performClick()
            val name = compose.onNodeWithContentDescription(context.getString(R.string.counterparty_name))
            name.performClick().performTextInput("Example Coffee")
            val save = compose.onNodeWithText(context.getString(R.string.common_save))
            save.performClick()
            compose.onNodeWithText(context.getString(R.string.category_coffee)).performScrollTo().performClick()
            save.performClick()
            compose.waitUntil(5_000) { repository.state.value.names.singleOrNull()?.category == "category_coffee" }

            val search = compose.onNodeWithContentDescription(context.getString(R.string.record_search_names))
            search.performClick().performTextInput("missing")
            compose.onNodeWithText(context.getString(R.string.record_no_names_match)).assertIsDisplayed()
            compose.onNodeWithContentDescription(context.getString(R.string.records_clear_search)).performClick()
            compose.onNodeWithText("Example Coffee").performScrollTo().performClick()
            name.performTextReplacement("Unfinished edit")
            compose.onNodeWithContentDescription(context.getString(R.string.form_back)).performScrollTo().performClick()
            compose.onNodeWithText(context.getString(R.string.form_discard)).performClick()
            compose.onNodeWithText("Example Coffee").assertIsDisplayed()
            assertEquals("Example Coffee", repository.state.value.names.single().name)
        } finally {
            repository.discardPreview()
        }
    }
}

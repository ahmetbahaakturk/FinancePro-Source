package com.finanstakip.app

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.Preferences
import com.finanstakip.app.core.PreviewData
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.demo.PreviewBudgetModel
import com.finanstakip.app.ui.theme.FinanceProTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class EntryNavigationFlowTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun newReceivableReturnsToSettlementWithOriginalNoteAndExactBalance() {
        val state = FinanceState(settings = Preferences(language = "en", listCurrency = "USD"))
        val repository = FinanceRepository.preview(context, PreviewData(state, emptyMap()))
        val english = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            setLocale(Locale.US)
        })
        fun button(id: Int) = compose.onNodeWithText(english.getString(id))
        fun field(id: Int) = compose.onNodeWithContentDescription(english.getString(id))
        try {
            compose.setContent { FinanceApp(repository, remember { PreviewBudgetModel() }) }
            compose.onNodeWithTag("finance-open-menu").performClick()
            compose.onNodeWithTag("finance-tab-ADD").performClick()
            button(R.string.record_debt_mode).performClick()
            field(R.string.record_description).performScrollTo().performTextInput("Lunch split")
            Espresso.closeSoftKeyboard()
            button(R.string.record_new_debt).performScrollTo().performClick()
            button(R.string.debt_lent).performClick()
            field(R.string.record_debt_amount).performTextInput("25")
            field(R.string.debt_lent_party).performTextInput("Alex")
            button(R.string.record_save_debt).performClick()
            compose.onNodeWithText("Alex").assertIsSelected()
            button(R.string.record_save_collection).performClick()
            compose.waitUntil(5_000) { repository.state.value.transactions.size == 1 }
            val saved = repository.state.value
            val debt = saved.debts.single()
            val entry = saved.transactions.single()
            assertEquals(debt.id, entry.debtId)
            assertEquals(TransactionKind.DEBT_RECEIVED, entry.kind)
            assertEquals(debt.amount, entry.amount)
            assertEquals(debt.currency, entry.currency)
            assertEquals("Lunch split", entry.description)
            assertEquals(0L, saved.remaining(debt))
        } finally {
            repository.discardPreview()
        }
    }

    @Test
    fun narrowRtlNavigationKeepsFiveNamedTouchTargetsAtDoubleFontSize() {
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(
                LocalDensity provides Density(density, fontScale = 2f),
                LocalLayoutDirection provides LayoutDirection.Rtl,
            ) {
                FinanceProTheme {
                    Box(Modifier.width(320.dp)) {
                        FinanceDrawer(Route.HOME, noticeCount = 8, onSelect = {}) { open ->
                            androidx.compose.material3.Button(onClick = open) { androidx.compose.material3.Text("Menu") }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Menu").performClick()
        val routes = listOf(
            Route.HOME to R.string.home_back, Route.HISTORY to R.string.nav_transactions,
            Route.ADD to R.string.transaction_add, Route.NOTIFICATIONS to R.string.nav_notifications, Route.MORE to R.string.nav_more,
        )
        val bounds = routes.map { (route, label) ->
            compose.onNodeWithTag("finance-tab-${route.name}")
                .assertTextContains(context.getString(label)).getUnclippedBoundsInRoot()
        }
        assertTrue(bounds.all { it.right - it.left >= 48.dp && it.bottom - it.top >= 48.dp })
        assertTrue(bounds.zipWithNext().all { (above, below) -> above.bottom <= below.top + 1.dp })
    }
}

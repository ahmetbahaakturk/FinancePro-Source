package com.finanstakip.app

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.PreviewData
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.dashboard.BudgetChartPager
import com.finanstakip.app.dashboard.FinanceDashboard
import com.finanstakip.app.ui.theme.FinanceProTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class DashboardInteractionTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun chartIndicatorTracksAPartialSwipeInRightToLeftLayout() {
        var indicator = Color.Unspecified
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                FinanceProTheme(darkTheme = false) {
                    indicator = MaterialTheme.colorScheme.primary
                    Box(Modifier.fillMaxWidth().testTag("charts")) {
                        BudgetChartPager({ Text("1") }, { Text("2") }, { Text("3") })
                    }
                }
            }
        }
        val charts = compose.onNodeWithTag("charts")
        val bounds = charts.fetchSemanticsNode().boundsInRoot
        val first = compose.onNodeWithText(context.getString(R.string.cashflow_title)).fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithText(context.getString(R.string.categories_title)).fetchSemanticsNode().boundsInRoot
        // The midpoint between tabs is covered only while the underline is moving.
        val x = ((first.center.x + second.center.x) / 2 - bounds.left).toInt()
        val y = (first.bottom - bounds.top).toInt() - 2
        fun midpointColor() = charts.captureToImage().toPixelMap()[x, y].toArgb()
        assertNotEquals(indicator.toArgb(), midpointColor())
        charts.performTouchInput {
            down(center)
            repeat(6) { moveBy(Offset(width * .06f, 0f)) }
        }
        try {
            assertEquals(indicator.toArgb(), midpointColor())
        } finally {
            charts.performTouchInput { up() }
        }
    }

    @Test
    fun turkishChartLabelsRemainCompleteInANarrowLargeTextViewport() {
        val configuration = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("tr")) }
        val resources = context.createConfigurationContext(configuration).resources
        compose.setContent {
            val enlarged = Density(LocalDensity.current.density, 1.35f)
            CompositionLocalProvider(LocalDensity provides enlarged, LocalResources provides resources) {
                FinanceProTheme {
                    Box(Modifier.width(240.dp)) {
                        BudgetChartPager({ Text("one") }, { Text("two") }, { Text("three") })
                    }
                }
            }
        }
        listOf(R.string.cashflow_title, R.string.categories_title, R.string.dashboard_fixed).forEach { id ->
            val label = resources.getString(id)
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label, useUnmergedTree = true).performScrollTo()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertEquals(label, 1, layout.lineCount)
            assertEquals(label, label.length, layout.getLineEnd(0, visibleEnd = true))
            val inkWidth = layout.getLineRight(0) - layout.getLineLeft(0)
            assertTrue("$label measured $inkWidth px in ${layout.size.width} px",
                inkWidth <= layout.size.width + 1 && !layout.isLineEllipsized(0))
        }
        compose.onNodeWithText(resources.getString(R.string.dashboard_fixed)).performClick()
        compose.onNodeWithText("three").assertIsDisplayed()
    }

    @Test
    fun emptyBudgetOffersFirstTransaction() {
        var added = false
        val repository = showDashboard(FinanceState(), history = false, onAdd = { added = true })
        try {
            compose.onNodeWithText(context.getString(R.string.dashboard_first_title)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.transaction_add)).performClick()
            compose.runOnIdle { assertTrue(added) }
        } finally {
            repository.discardPreview()
        }
    }

    @Test
    fun historyPreservesCombinedSearchAndTypeFilterAfterRestoration() {
        val sample = Transaction(
            kind = TransactionKind.EXPENSE, amount = 1200, currency = "EUR", party = "Studio",
            date = LocalDate.now(), time = LocalTime.NOON, description = "lunch",
        )
        val state = FinanceState(transactions = listOf(
            sample,
            sample.copy(id = "refund", party = "Cafe refund", kind = TransactionKind.INCOME),
            sample.copy(id = "usd", party = "USD cafe", currency = "USD"),
            sample.copy(id = "unrelated", party = "Library", description = ""),
        ))
        val restoration = StateRestorationTester(compose)
        val repository = showDashboard(state, history = true, restoration = restoration)
        try {
            val search = compose.onNode(hasSetTextAction())
            search.performTextInput("lunch")
            search.performImeAction()
            compose.onNodeWithText(context.getString(R.string.transaction_list_filter)).performClick()
            compose.onNodeWithText(context.getString(R.string.transaction_expense)).performClick()
            compose.onNodeWithText(context.getString(R.string.transaction_list_apply)).performClick()
            restoration.emulateSavedInstanceStateRestore()
            compose.onNodeWithText("Studio").assertIsDisplayed()
            listOf("Cafe refund", "USD cafe", "Library").forEach { party ->
                compose.onAllNodesWithText(party).assertCountEquals(0)
            }
        } finally {
            repository.discardPreview()
        }
    }

    @Test
    fun emptySearchCanResetAllRestrictionsWithinTheSelectedCurrency() {
        val expense = Transaction(
            kind = TransactionKind.EXPENSE, amount = 900, currency = "EUR", party = "Bookshop",
            date = LocalDate.now(), time = LocalTime.NOON,
        )
        val state = FinanceState(transactions = listOf(
            expense, expense.copy(id = "pay", kind = TransactionKind.INCOME, party = "Studio pay"),
            expense.copy(id = "usd", currency = "USD", party = "Dollar shop"),
        ))
        val repository = showDashboard(state, history = true)
        try {
            compose.onNodeWithText(context.getString(R.string.transaction_list_filter)).performClick()
            compose.onNodeWithText(context.getString(R.string.transaction_expense)).performClick()
            compose.onNodeWithText(context.getString(R.string.transaction_list_apply)).performClick()
            val search = compose.onNode(hasSetTextAction())
            search.performTextInput("missing party")
            search.performImeAction()
            compose.onNodeWithText(context.getString(R.string.transaction_list_no_match)).assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.dashboard_clear_restrictions)).performClick()
            compose.onNodeWithText("Bookshop").assertIsDisplayed()
            compose.onNodeWithText("Studio pay").assertIsDisplayed()
            compose.onAllNodesWithText("Dollar shop").assertCountEquals(0)
        } finally {
            repository.discardPreview()
        }
    }

    private fun showDashboard(
        state: FinanceState,
        history: Boolean,
        onAdd: () -> Unit = {},
        restoration: StateRestorationTester = StateRestorationTester(compose),
    ): FinanceRepository {
        val repository = FinanceRepository.preview(context, PreviewData(state, emptyMap()))
        restoration.setContent {
            FinanceProTheme {
                FinanceDashboard(
                    state = state, repository = repository, isHistory = history, listCurrency = "EUR",
                    onOpenHistory = {}, onAdd = onAdd, onEdit = {}, onOpenDebts = {},
                    onOpenRecurring = {}, onOpenNames = {}, onOpenNotifications = {}, onDelete = { _, _ -> },
                )
            }
        }
        return repository
    }
}

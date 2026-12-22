package com.finanstakip.app

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.PreviewData
import com.finanstakip.app.core.TransactionArgs
import com.finanstakip.app.forms.TransactionForm
import com.finanstakip.app.ui.theme.FinanceProTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransactionFormLayoutTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun standardPhoneGroupsRelatedControlsInEntryOrder() = verifyHandset(LayoutDirection.Ltr)

    @Test
    fun rightToLeftMirrorsAmountAndCounterpartyControls() = verifyHandset(LayoutDirection.Rtl)

    @Test
    fun largeTextReflowsDetailsWithoutCrowdingTheAmount() {
        withForm(320.dp, 1.35f, LayoutDirection.Ltr) {
            val amount = bounds(R.string.transaction_amount)
            val currency = bounds(R.string.common_currency)
            val party = bounds(R.string.transaction_party_placeholder)
            val category = bounds(R.string.common_category)
            assertTrue("Amount and currency must not overlap", separate(amount, currency))
            assertTrue("The name precedes the category at large text sizes", party.bottom <= category.top)
            assertTrue("The stacked field uses the available width", party.width >= 280.dp)
            val date = bounds(R.string.transaction_date)
            val time = bounds(R.string.transaction_time)
            assertTrue("Date and time must stay individually tappable", separate(date, time))
            assertTrue("Date fills its half of the entry row", date.height >= 51.5.dp && date.width >= 132.dp)
            assertTrue("Time fills its half of the entry row", time.height >= 51.5.dp && time.width >= 132.dp)
        }
    }

    private fun verifyHandset(direction: LayoutDirection) {
        withForm(360.dp, 1f, direction) {
            val rows = listOf(
                bounds(R.string.transaction_amount) to bounds(R.string.common_currency),
                bounds(R.string.transaction_party_placeholder) to bounds(R.string.common_category),
                bounds(R.string.transaction_date) to bounds(R.string.transaction_time),
            )
            for ((primary, secondary) in rows) {
                assertTrue(
                    "Fields sharing a row must overlap vertically",
                    primary.top < secondary.bottom && secondary.top < primary.bottom,
                )
                val gap = if (direction == LayoutDirection.Ltr) secondary.left - primary.right
                    else primary.left - secondary.right
                assertTrue("Two separate touch targets in reading order", gap >= 0.dp)
            }
            for ((previous, next) in rows.zipWithNext()) {
                assertTrue("Rows follow entry order", previous.first.bottom < next.first.top)
            }
        }
    }

    private fun separate(first: DpRect, second: DpRect) =
        first.right <= second.left || second.right <= first.left ||
            first.bottom <= second.top || second.bottom <= first.top

    private fun bounds(@StringRes label: Int): DpRect =
        compose.onNodeWithContentDescription(context.getString(label), substring = true).getUnclippedBoundsInRoot()

    private fun withForm(width: Dp, fontScale: Float, direction: LayoutDirection, verify: () -> Unit) {
        val state = FinanceState()
        val repository = FinanceRepository.preview(context, PreviewData(state, emptyMap()))
        try {
            compose.setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, fontScale),
                    LocalLayoutDirection provides direction,
                ) {
                    FinanceProTheme {
                        Box(Modifier.requiredWidth(width).fillMaxHeight()) {
                            TransactionForm(
                                state, repository, TransactionArgs(), onBack = {}, onNewDebt = {},
                                onManageNames = {}, onSaved = {}, initialCurrency = "EUR",
                            )
                        }
                    }
                }
            }
            verify()
        } finally {
            repository.discardPreview()
        }
    }
}

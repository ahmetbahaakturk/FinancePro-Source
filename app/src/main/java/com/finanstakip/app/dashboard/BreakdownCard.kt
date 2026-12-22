package com.finanstakip.app.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.R
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.categoryByKey
import com.finanstakip.app.core.formatMoney
import java.math.BigInteger
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun BreakdownCard(
    currency: String,
    transactions: List<Transaction>,
    kind: TransactionKind,
    selectedCategories: Set<String>,
    contextLabel: String,
    locale: Locale,
    onKind: (TransactionKind) -> Unit,
    onCategory: (String) -> Unit,
) = BudgetChartCard(scrollContent = false) {
    BreakdownKindOptions(kind, onKind)
    ChartNote("$contextLabel · $currency", Modifier.padding(top = 8.dp))
    val entries = remember(transactions) {
        transactions.groupBy(Transaction::effectiveCategory)
            .mapValues { (_, rows) -> rows.sumOf { it.amount.toBigInteger() } }
            .toList().sortedByDescending { it.second }
    }
    if (entries.isEmpty()) {
        ChartEmpty(stringResource(R.string.breakdown_empty))
    } else {
        CategoryDistribution(
            entries, currency, locale, selectedCategories, onCategory,
            Modifier.weight(1f).padding(top = 8.dp),
        )
    }
}

@Composable
private fun BreakdownKindOptions(kind: TransactionKind, onKind: (TransactionKind) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraSmall
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(colors.surfaceContainerLow).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(TransactionKind.EXPENSE, TransactionKind.INCOME).forEach { option ->
            val selected = option == kind
            val tint = if (!selected) Color.Transparent else when {
                option.incoming -> colors.tertiaryContainer
                else -> colors.errorContainer
            }
            val textColor = if (!selected) colors.onSurfaceVariant else when {
                option.incoming -> colors.onTertiaryContainer
                else -> colors.onErrorContainer
            }
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(shape).background(tint)
                    .selectable(selected, role = Role.RadioButton, onClick = { onKind(option) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(option.label), color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun CategoryDistribution(
    entries: List<Pair<String, BigInteger>>,
    currency: String,
    locale: Locale,
    selectedCategories: Set<String>,
    onCategory: (String) -> Unit,
    modifier: Modifier,
) {
    val total = entries.sumOf { it.second }
    val selectedAmount = if (selectedCategories.isEmpty()) total else
        entries.filter { it.first in selectedCategories }.sumOf { it.second }
    val percent = remember(locale) { NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 1 } }
    val selectedShare = categoryShare(selectedAmount, total, percent)
    val amountLabel = if (selectedCategories.isEmpty()) R.string.dashboard_total else R.string.dashboard_selected_total
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(amountLabel, formatMoney(selectedAmount, currency, locale)),
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface,
        )
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val ringSize = (maxWidth * .30f).coerceIn(64.dp, 112.dp)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InteractiveDonut(
                    slices = entries.mapIndexed { index, (key, amount) ->
                        DonutSlice(amount.toFloat() / total.toFloat(), chartColor(index), key in selectedCategories)
                    },
                    centerLabel = selectedShare,
                    onSelect = { onCategory(entries[it].first) },
                    modifier = Modifier.size(ringSize),
                )
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    entries.forEachIndexed { index, (key, amount) ->
                        BreakdownEntry(
                            key, amount, categoryShare(amount, total, percent), currency, locale,
                            chartColor(index), key in selectedCategories,
                        ) { onCategory(key) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreakdownEntry(
    category: String,
    amount: BigInteger,
    share: String,
    currency: String,
    locale: Locale,
    color: Color,
    isSelected: Boolean,
    onSelect: () -> Unit,
) {
    val detail = "${formatMoney(amount, currency, locale)} · $share"
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .toggleable(isSelected, role = Role.Checkbox, onValueChange = { onSelect() }).heightIn(min = 48.dp).padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).background(color, CircleShape))
        Column {
            val label = categoryByKey(category)?.label ?: R.string.category_other
            Text(stringResource(label), fontSize = 12.sp, lineHeight = 14.sp)
            Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, lineHeight = 13.sp)
        }
    }
}

private fun categoryShare(amount: BigInteger, total: BigInteger, formatter: NumberFormat): String {
    val fraction = amount.toDouble() / total.toDouble()
    // Reserve zero and one hundred percent for genuinely empty or complete selections.
    return when {
        amount.signum() > 0 && fraction < 0.001 -> "<${formatter.format(0.001)}"
        amount < total && fraction > 0.999 -> ">${formatter.format(0.999)}"
        else -> formatter.format(fraction)
    }
}

private val slicesPalette = listOf(
    Color(0xFF4587DB), Color(0xFFBE6C4D), Color(0xFF986BD8), Color(0xFF559341),
    Color(0xFFD45A83), Color(0xFF198D91), Color(0xFFA67A17), Color(0xFFAC68AA),
)

private fun chartColor(index: Int): Color = slicesPalette[index % slicesPalette.size]

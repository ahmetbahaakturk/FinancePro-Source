package com.finanstakip.app.dashboard

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.forms.rememberFormDatePicker
import com.finanstakip.app.core.formatMoney
import java.math.BigInteger
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class DailyFlow(val date: LocalDate, val income: BigInteger, val expense: BigInteger)

@Composable
internal fun CashFlowCard(
    days: List<DailyFlow>,
    currency: String,
    locale: Locale,
    lastSevenDays: Boolean,
    selectedDay: LocalDate?,
    onRange: (Boolean) -> Unit,
    onDay: (LocalDate) -> Unit,
) = BudgetChartCard {
    val dateFormat = cashFlowDateFormat(locale)
    val dayTemplate = stringResource(R.string.cashflow_day_totals)
    val dayLabels = remember(days, currency, locale, dayTemplate) {
        days.associate { day ->
            day.date to dayTemplate.format(
                locale, dateFormat.format(day.date),
                formatMoney(day.income, currency, locale), formatMoney(day.expense, currency, locale),
            )
        }
    }
    val chooseDay = rememberFormDatePicker(
        selectedDay ?: days.lastOrNull()?.date, earliest = days.firstOrNull()?.date, latest = days.lastOrNull()?.date,
    ) { if (it != selectedDay) onDay(it) }
    Row(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CashFlowPeriod(lastSevenDays, onRange, Modifier.weight(1f))
        IconButton(
            modifier = Modifier.size(52.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.small),
            shape = MaterialTheme.shapes.small,
            enabled = days.isNotEmpty(),
            onClick = chooseDay,
        ) { FinanceIcon("calendar", stringResource(R.string.dashboard_choose_day), Modifier.size(20.dp)) }
    }
    CashFlowTotals(days, currency, locale)
    ChartNote(periodLabel(days, locale), Modifier.padding(top = 4.dp))
    CashFlowBars(days, dayLabels, selectedDay, locale, onDay)
    ChartNote(
        selectedDay?.let(dayLabels::get) ?: stringResource(R.string.cashflow_separate_scales),
        Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun CashFlowPeriod(lastSevenDays: Boolean, onRange: (Boolean) -> Unit, modifier: Modifier) {
    Row(
        modifier.background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.small)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        CashFlowRangeOption(R.string.cashflow_month, !lastSevenDays, Modifier.weight(1f)) { onRange(false) }
        CashFlowRangeOption(R.string.cashflow_week, lastSevenDays, Modifier.weight(1f)) { onRange(true) }
    }
}

@Composable
private fun CashFlowRangeOption(label: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraSmall
    Box(
        modifier.heightIn(min = 48.dp)
            .clip(shape)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(label),
            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun CashFlowTotals(days: List<DailyFlow>, currency: String, locale: Locale) {
    val income = days.sumOf(DailyFlow::income)
    val expense = days.sumOf(DailyFlow::expense)
    ChartNote(stringResource(R.string.cashflow_net), Modifier.padding(top = 9.dp))
    val net = income - expense
    val netColor = if (net.signum() == 0) MaterialTheme.colorScheme.onSurface else flowColor(net.signum() > 0)
    ChartAmount(signedAmount(net, currency, locale), color = netColor)
    HorizontalDivider(Modifier.padding(top = 9.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().padding(top = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CashFlowTotal(R.string.transaction_income, formatMoney(income, currency, locale), true, Modifier.weight(1f))
        CashFlowTotal(R.string.transaction_expense, formatMoney(expense, currency, locale), false, Modifier.weight(1f))
    }
}

@Composable
private fun CashFlowTotal(label: Int, total: String, income: Boolean, modifier: Modifier) {
    val ink = flowColor(income)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(8.dp).background(ink, CircleShape))
            ChartNote(stringResource(label))
        }
        Text(total, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 17.sp)
    }
}

@Composable
private fun CashFlowBars(
    days: List<DailyFlow>,
    dayLabels: Map<LocalDate, String>,
    selected: LocalDate?,
    locale: Locale,
    onDay: (LocalDate) -> Unit,
) {
    val maxIncome = (days.maxOfOrNull(DailyFlow::income) ?: BigInteger.ZERO).coerceAtLeast(BigInteger.ONE)
    val maxExpense = (days.maxOfOrNull(DailyFlow::expense) ?: BigInteger.ZERO).coerceAtLeast(BigInteger.ONE)
    val colors = MaterialTheme.colorScheme
    val incomeColor = flowColor(true)
    val expenseColor = flowColor(false)
    val useSparseLabels = days.size > 10
    Box(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth()) {
            days.forEach { day ->
                val label = dayLabels.getValue(day.date)
                val isSelected = selected == day.date
                Column(
                    Modifier.weight(1f).clip(MaterialTheme.shapes.extraSmall)
                        .selectable(isSelected, role = Role.Button, onClick = { onDay(day.date) })
                        .semantics { contentDescription = label }
                        .background(if (isSelected) colors.primaryContainer else Color.Transparent),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val barWidth = if (useSparseLabels) .7f else .66f
                    DailyBar(day.income, maxIncome, incomeColor, Alignment.BottomCenter, barWidth)
                    Spacer(Modifier.height(2.dp))
                    DailyBar(day.expense, maxExpense, expenseColor, Alignment.TopCenter, barWidth)
                    // Keep the date axis inside the same day's touch target.
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
        HorizontalDivider(Modifier.padding(top = 34.dp), color = colors.outline)
        DayAxis(days, locale, onDay, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun DayAxis(days: List<DailyFlow>, locale: Locale, onDay: (LocalDate) -> Unit, modifier: Modifier) {
    if (days.isEmpty()) return
    val dayNumbers = remember(days, locale) {
        val format = NumberFormat.getIntegerInstance(locale)
        days.map { format.format(it.date.dayOfMonth) }
    }
    BoxWithConstraints(modifier.fillMaxWidth().height(20.dp)) {
        val tickWidth = 28.dp
        val step = when {
            days.size <= 7 -> 1
            else -> (days.size / 4).coerceAtLeast(2)
        }
        // Month-end bars are narrower than two-digit dates. Lay out labels on a separate axis.
        val ticks = days.indices.filter { it == 0 || it == days.lastIndex ||
            (it % step == 0 && days.lastIndex - it >= (step + 1) / 2) }
        ticks.forEach { index ->
            val center = maxWidth * ((index + .5f) / days.size)
            val offset = (center - tickWidth / 2).coerceIn(0.dp, (maxWidth - tickWidth).coerceAtLeast(0.dp))
            Text(
                dayNumbers[index],
                Modifier.offset(x = offset).width(tickWidth)
                    .clickable(role = Role.Button) { onDay(days[index].date) },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun DailyBar(amount: BigInteger, max: BigInteger, color: Color, alignment: Alignment, width: Float) {
    Box(Modifier.fillMaxWidth().height(33.dp), contentAlignment = alignment) {
        if (amount.signum() > 0) {
            val fraction = (amount.toFloat() / max.toFloat()).coerceIn(.04f, 1f)
            Box(
                Modifier.widthIn(max = 26.dp).fillMaxWidth(width).fillMaxHeight(fraction)
                    .background(color, RoundedCornerShape(4.dp)),
            )
        }
    }
}

@Composable
internal fun periodLabel(days: List<DailyFlow>, locale: Locale): String {
    val format = cashFlowDateFormat(locale)
    return if (days.isEmpty()) "" else stringResource(
        R.string.cashflow_dates, days.first().date.format(format), days.last().date.format(format),
    )
}

@Composable
private fun cashFlowDateFormat(locale: Locale): DateTimeFormatter = remember(locale) {
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMMd"), locale)
}

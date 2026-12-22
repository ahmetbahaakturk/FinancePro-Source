package com.finanstakip.app.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale

@Stable
internal class ChartSelection {
    var lastSevenDays by mutableStateOf(false)
    var selectedDay by mutableStateOf<LocalDate?>(null)
    var kind by mutableStateOf(TransactionKind.EXPENSE)
    var selectedCategories by mutableStateOf<List<String>>(emptyList())

    fun startOfRange(today: LocalDate): LocalDate = if (lastSevenDays) today.minusDays(6) else today.withDayOfMonth(1)

    fun matches(transaction: Transaction, today: LocalDate): Boolean {
        if (!transaction.isCashFlow()) return false
        val categorySelected = selectedCategories.isNotEmpty()
        if (transaction.date !in (selectedDay ?: startOfRange(today))..(selectedDay ?: today)) return false
        return !categorySelected || transaction.kind == kind && transaction.effectiveCategory() in selectedCategories
    }

    companion object {
        val saver = listSaver<ChartSelection, Any>(
            save = { selection ->
                listOf(
                    selection.lastSevenDays, selection.selectedDay?.toString().orEmpty(),
                    selection.kind.name, ArrayList(selection.selectedCategories),
                )
            },
            restore = { values ->
                // Saved states from older versions begin with three per-chart currency codes.
                val (range, date, kindName, categories) = values.takeLast(4)
                ChartSelection().apply {
                    lastSevenDays = range as Boolean
                    selectedDay = (date as String).takeIf(String::isNotEmpty)?.let(LocalDate::parse)
                    kind = TransactionKind.valueOf(kindName as String)
                    selectedCategories = (categories as List<*>).filterIsInstance<String>()
                }
            },
        )
    }
}

@Composable
internal fun rememberChartSelection(
    listCurrency: String,
    today: LocalDate,
): ChartSelection {
    val chart = rememberSaveable(saver = ChartSelection.saver) { ChartSelection() }
    var previousCurrency by rememberSaveable { mutableStateOf(listCurrency) }
    LaunchedEffect(listCurrency, today) {
        val date = chart.selectedDay
        if (date != null && date !in chart.startOfRange(today)..today) chart.selectedDay = null
        if (listCurrency != previousCurrency) {
            chart.selectedCategories = emptyList()
            previousCurrency = listCurrency
        }
    }
    return chart
}

@Composable
internal fun DashboardCharts(
    state: FinanceState,
    chart: ChartSelection,
    currency: String,
    today: LocalDate,
    locale: Locale,
    onChange: () -> Unit,
) {
    val cashFlows = remember(state.transactions) { state.transactions.filter(Transaction::isCashFlow) }
    val month = YearMonth.from(today)
    val plans = remember(state.plans, month, currency) {
        state.plans.filter { it.active && it.currency == currency && it.startDate <= month.atEndOfMonth() }
    }
    val start = chart.startOfRange(today)
    val selectedDay = chart.selectedDay
    val days = remember(cashFlows, currency, start, today) { dailyFlows(cashFlows, currency, start, today) }
    val breakdown = remember(cashFlows, currency, start, today, selectedDay, chart.kind) {
        cashFlows.filter { it.currency == currency && it.kind == chart.kind &&
            it.date in (selectedDay ?: start)..(selectedDay ?: today) }
    }
    BudgetChartPager(
        cashFlow = {
            CashFlowCard(days, currency, locale, chart.lastSevenDays, selectedDay, {
                chart.lastSevenDays = it
                chart.selectedDay = null
                chart.selectedCategories = emptyList()
                onChange()
            }, {
                chart.selectedDay = if (it == selectedDay) null else it
                chart.selectedCategories = emptyList()
                onChange()
            })
        },
        categoryBreakdown = {
            val context = if (selectedDay == null) periodLabel(days, locale) else displayDate(selectedDay, locale)
            BreakdownCard(
                currency, breakdown, chart.kind, chart.selectedCategories.toSet(),
                context, locale,
                onKind = {
                    chart.kind = it
                    chart.selectedCategories = emptyList()
                    onChange()
                },
                onCategory = { key ->
                    val current = chart.selectedCategories
                    chart.selectedCategories = if (key in current) current - key else current + key
                    onChange()
                },
            )
        },
        fixedBudget = {
            FixedBudgetCard(plans, currency, month, locale)
        },
    )
}

internal fun Transaction.isCashFlow(): Boolean = kind == TransactionKind.INCOME || kind == TransactionKind.EXPENSE

private fun dailyFlows(
    transactions: List<Transaction>, currency: String, from: LocalDate, to: LocalDate,
): List<DailyFlow> {
    val byDate = transactions.filter { it.currency == currency && it.date in from..to }.groupBy(Transaction::date)
    val count = ChronoUnit.DAYS.between(from, to).toInt() + 1
    return List(count) { index ->
        val date = from.plusDays(index.toLong())
        val transactionsForDay = byDate[date].orEmpty()
        DailyFlow(
            date,
            transactionsForDay.filter { it.kind == TransactionKind.INCOME }.sumOf { it.amount.toBigInteger() },
            transactionsForDay.filter { it.kind == TransactionKind.EXPENSE }.sumOf { it.amount.toBigInteger() },
        )
    }
}

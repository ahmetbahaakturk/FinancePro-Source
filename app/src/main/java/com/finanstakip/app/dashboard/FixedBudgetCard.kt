package com.finanstakip.app.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.R
import com.finanstakip.app.core.RecurringPlan
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.formatMoney
import java.math.BigInteger
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun FixedBudgetCard(
    plans: List<RecurringPlan>,
    currency: String,
    month: YearMonth,
    locale: Locale,
) = BudgetChartCard {
    ChartHeading(R.string.fixed_budget_title)
    val monthLabel = month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
    ChartNote(
        "$monthLabel · ${stringResource(R.string.fixed_budget_planned)}",
        Modifier.padding(top = 4.dp),
    )
    val fixed = plans.filter { it.amount != null }
    val variable = plans.filter { it.amount == null }
    if (fixed.isEmpty()) {
        ChartEmpty(stringResource(R.string.fixed_budget_empty))
    } else {
        FixedBudgetSummary(fixed, currency, locale)
    }
    if (variable.isNotEmpty()) {
        Text(
            stringResource(R.string.fixed_budget_variable),
            Modifier.padding(top = 10.dp, bottom = 4.dp),
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Bold,
        )
        variable.forEach { plan ->
            PlanAmount(plan.party, stringResource(plan.kind.label))
        }
    }
}

@Composable
private fun FixedBudgetSummary(fixed: List<RecurringPlan>, currency: String, locale: Locale) {
    val income = fixed.filter { it.kind == TransactionKind.INCOME }
    val expense = fixed.filter { it.kind == TransactionKind.EXPENSE }
    val incomeTotal = income.sumOf { (it.amount ?: 0).toBigInteger() }
    val expenseTotal = expense.sumOf { (it.amount ?: 0).toBigInteger() }
    val net = incomeTotal - expenseTotal
    val max = maxOf(incomeTotal, expenseTotal).coerceAtLeast(BigInteger.ONE)
    val label = when {
        net.signum() > 0 -> R.string.fixed_budget_remaining
        net.signum() < 0 -> R.string.fixed_budget_deficit
        else -> R.string.fixed_budget_balanced
    }
    ChartNote(stringResource(label), Modifier.padding(top = 10.dp))
    ChartAmount(
        formatMoney(net.abs(), currency, locale),
        color = if (net.signum() == 0) MaterialTheme.colorScheme.onSurface else flowColor(net.signum() > 0),
    )
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        FixedBar(R.string.fixed_budget_income, incomeTotal, max, currency, locale, true)
        FixedBar(R.string.fixed_budget_expense, expenseTotal, max, currency, locale, false)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            ChartNote(formatMoney(0, currency, locale))
            ChartNote(formatMoney(max, currency, locale))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        if (maxWidth < 420.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PlanTable(R.string.fixed_budget_income, income, currency, locale, Modifier.fillMaxWidth())
                PlanTable(R.string.fixed_budget_expense, expense, currency, locale, Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlanTable(R.string.fixed_budget_income, income, currency, locale, Modifier.weight(1f))
                PlanTable(R.string.fixed_budget_expense, expense, currency, locale, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun FixedBar(label: Int, amount: BigInteger, max: BigInteger, currency: String, locale: Locale, income: Boolean) {
    val ink = flowColor(income)
    PlanAmount(stringResource(label), formatMoney(amount, currency, locale), amountColor = ink)
    Box(
        Modifier.fillMaxWidth().padding(top = 5.dp).height(8.dp).clip(MaterialTheme.shapes.extraSmall)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        if (amount.signum() > 0) {
            Box(
                Modifier.fillMaxWidth((amount.toFloat() / max.toFloat()).coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(ink, MaterialTheme.shapes.extraSmall),
            )
        }
    }
}

@Composable
private fun PlanTable(
    title: Int,
    plans: List<RecurringPlan>,
    currency: String,
    locale: Locale,
    modifier: Modifier,
) {
    Column(modifier) {
        Text(
            stringResource(title),
            Modifier.padding(bottom = 4.dp),
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Bold,
        )
        plans.forEach { plan ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            PlanAmount(plan.party, formatMoney(plan.amount ?: 0, currency, locale), Modifier.padding(vertical = 5.dp))
        }
    }
}

@Composable
private fun PlanAmount(
    label: String,
    amount: String,
    modifier: Modifier = Modifier,
    amountColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.padding(end = 6.dp), fontSize = 12.sp, lineHeight = 15.sp)
        Text(amount, color = amountColor, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

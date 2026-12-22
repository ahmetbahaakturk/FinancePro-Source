package com.finanstakip.app.forms

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.RecurringPlan
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.categoryByKey
import com.finanstakip.app.core.formatMoney

private val recurringTabs = listOf(TransactionKind.INCOME, TransactionKind.EXPENSE)

@Composable
fun RecurringScreen(state: FinanceState, repository: FinanceRepository, onBack: () -> Unit) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedKind by rememberSaveable { mutableStateOf(TransactionKind.EXPENSE) }
    val incomeScroll = rememberLazyListState()
    val expenseScroll = rememberLazyListState()
    val editing = state.plans.firstOrNull { it.id == editingId }
    if (creating || editing != null) {
        val close = {
            creating = false
            editingId = null
        }
        RecurringPlanEditor(repository, selectedKind, state, editing, close) { savedKind ->
            selectedKind = savedKind
            close()
        }
        return
    }
    val plans = remember(state.plans, selectedKind) {
        state.plans.filter { it.active && it.kind == selectedKind }.sortedBy { it.startDate.dayOfMonth }
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 15.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FormHeading(R.string.recurring_title, onBack, R.string.nav_add) { creating = true }
        RecurringTabs(selectedKind) { selectedKind = it }
        LazyColumn(
            modifier = Modifier.weight(1f),
            state = if (selectedKind.incoming) incomeScroll else expenseScroll,
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (plans.isEmpty()) {
                item {
                    ListMessage(
                        if (selectedKind == TransactionKind.INCOME) R.string.recurring_empty_income
                        else R.string.recurring_empty_expense,
                    )
                }
            }
            items(plans, key = RecurringPlan::id) { plan ->
                RecurringPlanCard(plan) { editingId = plan.id }
            }
        }
    }
}

@Composable
private fun RecurringTabs(selectedKind: TransactionKind, onSelect: (TransactionKind) -> Unit) {
    val colors = MaterialTheme.colorScheme
    PrimaryTabRow(
        selectedTabIndex = recurringTabs.indexOf(selectedKind),
        containerColor = colors.surface,
        contentColor = colors.primary,
    ) {
        for (kind in recurringTabs) {
            Tab(
                selected = kind == selectedKind,
                onClick = { onSelect(kind) },
                selectedContentColor = colors.primary,
                unselectedContentColor = colors.onSurfaceVariant,
                text = { Text(stringResource(kind.label)) },
            )
        }
    }
}

@Composable
private fun RecurringPlanCard(plan: RecurringPlan, onEdit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val category = categoryByKey(plan.category)
    val amount = plan.amount?.let { formatMoney(it, plan.currency, formLocale()) }
    val tone = if (plan.kind.incoming) FormTone.Income else FormTone.Expense
    FormSurface {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .clickable(onClickLabel = stringResource(R.string.counterparty_edit), role = Role.Button, onClick = onEdit)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(28.dp).background(colors.surfaceVariant, MaterialTheme.shapes.extraSmall),
                contentAlignment = Alignment.Center,
            ) {
                FinanceIcon(category?.icon ?: "repeat", modifier = Modifier.size(17.dp))
            }
            RecordRowSummary(
                plan.party, stringResource(R.string.recurring_monthly_day, plan.startDate.dayOfMonth),
                amount ?: stringResource(R.string.recurring_variable),
                if (amount == null) colors.onSurfaceVariant else tone.ink(), Modifier.weight(1f),
            )
            FinanceIcon("pencil", modifier = Modifier.size(14.dp))
        }
    }
}

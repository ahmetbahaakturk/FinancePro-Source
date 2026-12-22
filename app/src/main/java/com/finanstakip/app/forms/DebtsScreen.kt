package com.finanstakip.app.forms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.Debt
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.debtBalances

@Composable
fun DebtsScreen(
    state: FinanceState,
    repository: FinanceRepository,
    initialReceivable: Boolean? = null,
    openForm: (String) -> Unit,
    onOpenHistory: () -> Unit,
    initialNewDebt: Boolean? = null,
    onBack: () -> Unit,
    onCreatedFromEntry: (Debt) -> Unit = { onBack() },
) {
    var receivable by rememberSaveable { mutableStateOf(initialNewDebt ?: initialReceivable ?: true) }
    var creating by rememberSaveable { mutableStateOf(initialNewDebt != null) }
    var detailsId by rememberSaveable { mutableStateOf<String?>(null) }
    var saved by rememberSaveable { mutableStateOf(false) }
    val receivableScroll = rememberLazyListState()
    val payableScroll = rememberLazyListState()
    val closeEditor: () -> Unit = {
        if (initialNewDebt != null) onBack() else creating = false
    }
    if (creating) {
        DebtEditor(repository, receivable, state, closeEditor) { debt ->
            receivable = debt.receivable
            creating = false
            if (initialNewDebt != null) onCreatedFromEntry(debt) else saved = true
        }
        return
    }

    val debts = remember(state.debts, state.transactions, receivable) {
        state.debtBalances().filter { it.debt.receivable == receivable && it.remaining > 0 }
            .sortedByDescending { it.debt.date }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FormHeading(
            R.string.debt_title,
            onBack,
            R.string.debt_add_action,
            navigationAction = {
                IconButton(onClick = onOpenHistory) {
                    FinanceIcon("clock", stringResource(R.string.debt_history), Modifier.size(24.dp))
                }
            },
        ) { creating = true }
        ToggleChoices(
            listOf(R.string.debt_receivables, R.string.debt_payables), if (receivable) 0 else 1,
            tones = listOf(FormTone.Receivable, FormTone.Payable),
            indicators = listOf("arrow-down-left", "arrow-up-right"),
        ) {
            receivable = it == 0
            saved = false
        }
        LazyColumn(
            modifier = Modifier.weight(1f), state = if (receivable) receivableScroll else payableScroll,
            contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (saved) item { ListMessage(R.string.common_record_added) }
            if (debts.isEmpty()) {
                item { ListMessage(if (receivable) R.string.debt_empty_receivable else R.string.debt_empty_payable) }
            }
            items(debts, key = { it.debt.id }) { balance ->
                DebtListRow(
                    balance,
                    onDetails = { detailsId = balance.debt.id },
                    onSettle = { openForm(balance.debt.id) },
                )
            }
        }
    }
    debts.firstOrNull { it.debt.id == detailsId }?.let { balance ->
        DebtDetails(balance, state.transactions, repository, onSettle = {
            detailsId = null
            openForm(balance.debt.id)
        }) { detailsId = null }
    }
}

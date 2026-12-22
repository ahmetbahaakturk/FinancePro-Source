package com.finanstakip.app.forms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.debtBalances

@Composable
internal fun DebtHistoryScreen(state: FinanceState, repository: FinanceRepository, onBack: () -> Unit) {
    val history = remember(state.debts, state.transactions) {
        state.debtBalances().filter { it.remaining == 0L }.sortedByDescending { it.closedAt }
    }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().padding(horizontal = 15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FormHeading(R.string.debt_history, onBack, backLabel = R.string.debt_short)
        LazyColumn(
            Modifier.weight(1f), contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (history.isEmpty()) item { ListMessage(R.string.debt_history_empty) }
            items(history, key = { it.debt.id }) { balance ->
                DebtListRow(balance, onDetails = { selectedId = balance.debt.id })
            }
        }
    }

    history.firstOrNull { it.debt.id == selectedId }?.let { balance ->
        DebtDetails(balance, state.transactions, repository) { selectedId = null }
    }
}

package com.finanstakip.app.forms

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.DebtBalance
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.formatMoney
import com.finanstakip.app.ui.AttachmentImage

@Composable
internal fun DebtListRow(balance: DebtBalance, onDetails: () -> Unit, onSettle: (() -> Unit)? = null) {
    val debt = balance.debt
    val closed = balance.remaining == 0L
    val displayAmount = formatMoney(if (closed) debt.amount else balance.remaining, debt.currency, formLocale())
    val tone = if (debt.receivable) FormTone.Receivable else FormTone.Payable
    val subtitle = if (closed) {
        val direction = stringResource(if (debt.receivable) R.string.debt_receivable else R.string.debt_payable)
        val date = balance.closedAt?.let { formDate(it.toLocalDate()) } ?: stringResource(R.string.debt_closed)
        "$direction · $date"
    } else {
        debt.dueDate?.let { stringResource(R.string.debt_due_on, formDate(it)) } ?: formDate(debt.date)
    }
    FormSurface {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 52.dp)
                    .clickable(role = Role.Button, onClick = onDetails).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RecordRowSummary(
                    debt.party, subtitle, displayAmount, tone.ink(), Modifier.fillMaxWidth(),
                )
            }
            if (onSettle != null) {
                val label = if (debt.receivable) R.string.debt_collect else R.string.debt_pay
                IconButton(onClick = onSettle) {
                    FinanceIcon(
                        if (debt.receivable) "arrow-down-left" else "arrow-up-right",
                        stringResource(R.string.records_settle_action, stringResource(label), debt.party, displayAmount),
                        Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun DebtDetails(
    balance: DebtBalance,
    transactions: List<Transaction>,
    repository: FinanceRepository,
    onSettle: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val debt = balance.debt
    val locale = formLocale()
    var error by remember { mutableStateOf<Int?>(null) }
    val payments = remember(debt.id, transactions) {
        transactions.filter { it.debtId == debt.id }
            .sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.time })
    }
    FormDialog(
        onDismissRequest = onDismiss,
        title = { Text(debt.party) },
        text = {
            LazyColumn(Modifier.heightIn(max = 350.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    val closed = balance.remaining == 0L
                    val label = if (closed) R.string.debt_closed else R.string.debt_remaining
                    Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
                    Text(
                        formatMoney(if (closed) debt.amount else balance.remaining, debt.currency, locale),
                        style = MaterialTheme.typography.headlineSmall,
                        color = (if (debt.receivable) FormTone.Receivable else FormTone.Payable).ink(),
                    )
                    if (!closed && balance.remaining != debt.amount) {
                        Text(stringResource(R.string.debt_original_amount, formatMoney(debt.amount, debt.currency, locale)))
                    }
                }
                item { Text("${stringResource(R.string.debt_date)} · ${formDate(debt.date)}") }
                debt.dueDate?.let { due -> item { Text(stringResource(R.string.debt_due_on, formDate(due))) } }
                if (debt.description.isNotBlank()) item { Text(debt.description) }
                if (payments.isNotEmpty()) item {
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Text(stringResource(R.string.nav_transactions), style = MaterialTheme.typography.titleSmall)
                }
                items(payments, key = { "payment-${it.id}" }) { payment ->
                    Row(
                        Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "${formDate(payment.date)} · ${formTime(payment.time)}", Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(formatMoney(payment.amount, debt.currency, locale), style = MaterialTheme.typography.titleSmall)
                    }
                }
                if (debt.attachments.isNotEmpty()) item { Text(stringResource(R.string.record_files)) }
                items(debt.attachments, key = { it.id }) {
                    AttachmentImage(it, repository::attachmentUri)
                    PickerRow(it.name, icon = "paperclip") {
                        if (!repository.openAttachment(it)) error = R.string.record_files_unavailable
                    }
                }
                item { FormError(error) }
            }
        },
        confirmButton = {
            if (onSettle == null) FormAction(R.string.ad_close, onClick = onDismiss)
            else FormAction(if (debt.receivable) R.string.debt_collect else R.string.debt_pay, onSettle, primary = true)
        },
        dismissButton = if (onSettle == null) null else ({ FormAction(R.string.ad_close, onClick = onDismiss) }),
    )
}

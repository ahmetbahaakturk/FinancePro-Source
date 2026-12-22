package com.finanstakip.app.forms

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.BankNotice
import com.finanstakip.app.core.Debt
import com.finanstakip.app.core.DebtBalance
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.SavedName
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.categoriesFor
import com.finanstakip.app.core.categoryByKey
import com.finanstakip.app.core.debtBalances
import com.finanstakip.app.core.formatMoney
import com.finanstakip.app.notifications.localNoticeAmountEstimator
import java.util.Locale

private enum class RecordPicker { CURRENCY, CATEGORY, SAVED_NAMES }

@Composable
internal fun RegularTransactionPanel(
    draft: TransactionDraft,
    state: FinanceState,
    matchingName: SavedName?,
    amountHint: Int?,
    error: Int?,
    amountFocus: FocusRequester,
    partyFocus: FocusRequester,
    onChange: (TransactionDraft) -> Unit,
    onManageNames: () -> Unit,
) {
    var picker by remember { mutableStateOf<RecordPicker?>(null) }
    val names = state.names
    val locale = formLocale()
    val focus = LocalFocusManager.current
    val categories = categoriesFor(draft.kind)
    val allowedCategories = remember(categories) { categories.mapTo(mutableSetOf()) { it.key } }
    val chooseSaved: (SavedName) -> Unit = { entry ->
        val key = entry.category.takeIf { it in allowedCategories } ?: draft.category
        onChange(draft.copy(party = entry.name, category = key, rememberName = false))
        focus.clearFocus()
        picker = null
    }
    val categoryKey = draft.kind.categoryOrDefault(draft.category)
    val category = categoryByKey(categoryKey)
    EntryAmount(
        draft.amount.displayText(draft.currency, locale), draft.currency, R.string.transaction_amount,
        onAmount = { onChange(draft.copy(amount = DraftAmount.fromText(it, locale))) },
        onCurrency = {
            focus.clearFocus()
            picker = RecordPicker.CURRENCY
        },
        hint = amountHint, focusRequester = amountFocus,
        onNext = { partyFocus.requestFocus() },
        fieldError = if (draft.amount.needsReentry(draft.currency, locale)) R.string.form_reenter_amount
            else error?.takeIf { it == R.string.form_positive_amount },
    )
    FrequentPartyStrip(
        state, draft.kind, draft.party, draft.category,
        onPick = { name, key ->
            onChange(draft.copy(party = name, category = key, rememberName = false))
        },
        onBrowse = {
            focus.clearFocus()
            picker = RecordPicker.SAVED_NAMES
        },
    )
    var partyFocused by remember { mutableStateOf(false) }
    PartyAndCategoryFields(
        draft.party, category,
        onPartyChange = { onChange(draft.copy(party = it, rememberName = false)) },
        onPartyFocus = { partyFocused = it },
        focusRequester = partyFocus,
        fieldError = error?.takeIf { it == R.string.transaction_party_required },
        onCategoryClick = {
            focus.clearFocus()
            picker = RecordPicker.CATEGORY
        },
    ) {
        SavedPartySuggestions(
            names, draft.party, categoryKey, allowedCategories, partyFocused,
            onSelect = chooseSaved,
        )
    }
    if (draft.party.isNotBlank() && matchingName?.category != categoryKey) {
        CheckChoice(
            if (matchingName == null) R.string.record_remember_party else R.string.record_update_party_category,
            draft.rememberName,
        ) { onChange(draft.copy(rememberName = it)) }
    }
    when (picker) {
        RecordPicker.CURRENCY -> CurrencyPicker(state, draft.currency, {
            onChange(draft.copy(currency = it))
            picker = null
        }) { picker = null }
        RecordPicker.CATEGORY -> CategoryPicker(categories, categoryKey, {
            onChange(draft.copy(category = it.key))
            picker = null
        }) { picker = null }
        RecordPicker.SAVED_NAMES -> SavedNamePicker(names, allowedCategories, chooseSaved, { picker = null }, {
            picker = null
            onManageNames()
        })
        null -> Unit
    }
}

@Composable
internal fun CheckChoice(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun SourceNotification(notice: BankNotice) {
    FormSection(R.string.notice_source, notice.appName) {
        Text(
            "${formDate(notice.date)} · ${formTime(notice.time)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(notice.message, style = MaterialTheme.typography.bodyMedium)
    }
}

internal fun noticeAmountHint(notice: BankNotice): Int? {
    if (notice.amount != null) return R.string.notice_amount_estimate
    val estimate = localNoticeAmountEstimator?.invoke(notice.message) ?: return null
    return if (estimate.ambiguous) R.string.notice_amount_ambiguous else R.string.notice_amount_missing
}

@Composable
internal fun DebtSettlementPanel(
    draft: TransactionDraft,
    state: FinanceState,
    debt: Debt?,
    capacity: Long,
    immutableLink: Boolean,
    editing: Boolean,
    onChange: (TransactionDraft) -> Unit,
    onNewDebt: (Boolean) -> Unit,
) {
    val receivable = draft.kind == TransactionKind.DEBT_RECEIVED
    val locale = formLocale()
    val available = remember(state.debts, state.transactions, receivable) {
        state.debtBalances().filter { it.debt.receivable == receivable && it.remaining > 0 }
            .sortedWith(compareBy<DebtBalance> { it.debt.dueDate == null }.thenBy { it.debt.dueDate }
                .thenByDescending { it.debt.date })
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!immutableLink) {
            ToggleChoices(
                listOf(R.string.transaction_debt_paid, R.string.transaction_debt_received),
                if (receivable) 1 else 0,
                tones = listOf(FormTone.Payable, FormTone.Receivable),
            ) { choice ->
                val next = if (choice == 1) TransactionKind.DEBT_RECEIVED else TransactionKind.DEBT_PAID
                if (next != draft.kind) {
                    onChange(draft.copy(kind = next, debtId = null, partial = false, paymentAmount = DraftAmount()))
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(if (receivable) R.string.debt_receivable_record else R.string.debt_payable_record),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                )
                TextButton(onClick = { onNewDebt(receivable) }) {
                    FinanceIcon("plus", modifier = Modifier.size(16.dp))
                    Text(stringResource(R.string.record_new_debt))
                }
            }
            if (available.isEmpty()) {
                Text(
                    stringResource(R.string.debt_no_open), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                key(receivable) {
                    OpenDebtRows(available, draft.debtId, locale) { record ->
                        if (record.debt.id != draft.debtId) {
                            val value = DraftAmount.fromMinorUnits(record.remaining, record.debt.currency, locale)
                            onChange(draft.copy(debtId = record.debt.id, partial = false, paymentAmount = value))
                        }
                    }
                }
            }
        }
        if (debt != null) {
            LinkedDebtAmount(draft, debt, capacity, editing, showBalance = immutableLink, onChange)
        }
    }
}

@Composable
private fun LinkedDebtAmount(
    draft: TransactionDraft,
    debt: Debt,
    capacity: Long,
    editing: Boolean,
    showBalance: Boolean,
    onChange: (TransactionDraft) -> Unit,
) {
    val locale = formLocale()
    if (showBalance) {
        Text(debt.party, style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.debt_remaining_amount, formatMoney(capacity, debt.currency, locale)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (editing) {
        LinkedDebtInput(draft, debt.currency, onChange)
    } else {
        FormDisclosure(
            if (debt.receivable) R.string.record_partial_collection else R.string.record_partial_payment,
            null, draft.partial,
            onExpanded = {
                val value = draft.paymentAmount.takeIf { amount -> amount.text.isNotEmpty() }
                    ?: DraftAmount.fromMinorUnits(capacity, debt.currency, locale)
                onChange(draft.copy(partial = it, paymentAmount = value))
            },
        ) { LinkedDebtInput(draft, debt.currency, onChange) }
    }
}

@Composable
private fun LinkedDebtInput(draft: TransactionDraft, currency: String, onChange: (TransactionDraft) -> Unit) {
    val locale = formLocale()
    val error = R.string.form_reenter_amount.takeIf { draft.paymentAmount.needsReentry(currency, locale) }
    Column(Modifier.fillMaxWidth()) {
        FormLabel(R.string.transaction_amount)
        Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FormInputControl(
                draft.paymentAmount.displayText(currency, locale),
                { onChange(draft.copy(paymentAmount = DraftAmount.fromText(it, locale))) },
                R.string.transaction_amount, Modifier.weight(1f), keyboardType = KeyboardType.Decimal,
                fieldError = error, flat = true,
            )
            Text(currency, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FormError(error)
    }
}

@Composable
private fun OpenDebtRows(
    records: List<DebtBalance>,
    selectedId: String?,
    locale: Locale,
    onSelect: (DebtBalance) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    LaunchedEffect(selectedId) {
        if (selectedId != null && listState.layoutInfo.visibleItemsInfo.none { it.key == selectedId }) {
            val index = records.indexOfFirst { it.debt.id == selectedId }
            if (index >= 0) listState.scrollToItem(index)
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraSmall,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        // A bounded list lets users scroll records without pushing the rest of the form off screen.
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 200.dp).selectableGroup(), state = listState) {
            itemsIndexed(records, key = { _, record -> record.debt.id }) { index, record ->
                if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                OpenDebtRow(record, record.debt.id == selectedId, locale) { onSelect(record) }
            }
        }
    }
}

@Composable
private fun OpenDebtRow(record: DebtBalance, selected: Boolean, locale: Locale, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .background(if (selected) colors.primaryContainer else colors.surface)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.size(18.dp))
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.padding(end = 8.dp)) {
                Text(
                    record.debt.party, style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    formDate(record.debt.date), style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Text(
                formatMoney(record.remaining, record.debt.currency, locale),
                modifier = Modifier.align(Alignment.CenterVertically),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

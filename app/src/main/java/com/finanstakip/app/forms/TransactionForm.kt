package com.finanstakip.app.forms

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import com.finanstakip.app.R
import com.finanstakip.app.core.Debt
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.SavedName
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionArgs
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.categoriesFor
import com.finanstakip.app.core.defaultCurrency
import kotlinx.coroutines.launch
import java.time.LocalDateTime

@Composable
fun TransactionForm(
    state: FinanceState,
    repository: FinanceRepository,
    args: TransactionArgs,
    onBack: () -> Unit,
    onNewDebt: (Boolean) -> Unit,
    onManageNames: () -> Unit,
    onSaved: (Transaction) -> Unit,
    initialCurrency: String? = null,
    onBusyChange: (Boolean) -> Unit = {},
    createdDebtId: String? = null,
    onDebtResultConsumed: () -> Unit = {},
) {
    val locale = formLocale()
    val original = args.transactionId?.let { id ->
        remember(state.transactions, id) { state.transactions.find { it.id == id } }
    }
    val linked = args.debtId?.let { id ->
        remember(state.debts, id) { state.debts.find { it.id == id } }
    }
    val notice = args.noticeId?.let { id ->
        remember(state.notices, id) { state.notices.find { it.id == id } }
    }
    var initialDraft by rememberSaveable(args, stateSaver = TransactionDraft.Saver) {
        mutableStateOf(initialTransactionDraft(original, linked, notice, locale, initialCurrency))
    }
    var draft by rememberSaveable(args, stateSaver = TransactionDraft.Saver) { mutableStateOf(initialDraft) }
    LaunchedEffect(initialCurrency) {
        // A pristine tab resumes as a new entry even after midnight. Preserve explicit edits, including dates.
        if (args == TransactionArgs() && draft == initialDraft) {
            val now = LocalDateTime.now()
            initialDraft = initialDraft.copy(
                date = now.toLocalDate(), time = now.toLocalTime().withSecond(0).withNano(0),
                currency = initialCurrency ?: defaultCurrency(),
            )
            draft = initialDraft
        }
    }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var working by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val amountFocus = remember { FocusRequester() }
    val partyFocus = remember { FocusRequester() }
    LaunchedEffect(working, importing) { onBusyChange(working || importing) }
    val createdDebt = remember(createdDebtId, state.debts) {
        createdDebtId?.let { id -> state.debts.find { it.id == id } }
    }
    LaunchedEffect(createdDebt) {
        if (createdDebt != null) {
            draft = draft.copy(
                kind = if (createdDebt.receivable) TransactionKind.DEBT_RECEIVED else TransactionKind.DEBT_PAID,
                debtId = createdDebt.id, partial = false, paymentAmount = DraftAmount(),
            )
            error = null
            onDebtResultConsumed()
        }
    }
    val scope = rememberCoroutineScope()
    val editing = args.transactionId != null
    val unavailable = when {
        editing && original == null -> R.string.transaction_edit_conflict
        args.debtId != null && linked == null -> R.string.debt_open_missing
        args.noticeId != null && notice == null -> R.string.notice_unavailable
        else -> null
    }
    val title = when {
        editing -> R.string.transaction_edit
        linked != null && linked.receivable -> R.string.transaction_debt_received
        linked != null -> R.string.transaction_debt_paid
        else -> R.string.transaction_add
    }

    if (unavailable != null) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FormHeading(title, onBack)
            FormError(unavailable)
        }
        return
    }

    val discardDraft: () -> Unit = {
        confirmDiscard = false
        if (!working && !importing) {
            working = true
            scope.launch {
                val savedIds = original?.attachments.orEmpty().mapTo(hashSetOf()) { it.id }
                draft.attachments.filterNot { it.id in savedIds }.forEach { repository.discardAttachment(it) }
                onBack()
            }
        }
    }
    val closeDraft: () -> Unit = {
        if (!working && !importing) {
            if (draft == initialDraft) discardDraft() else confirmDiscard = true
        }
    }
    BackHandler(onBack = closeDraft)
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.form_discard_title)) },
            confirmButton = {
                TextButton(onClick = discardDraft) { Text(stringResource(R.string.form_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.form_keep_editing)) }
            },
        )
    }

    val immutableLink = linked != null || original?.kind?.isDebt == true
    val debt = draft.debtId?.let { id ->
        remember(state.debts, id) { state.debts.find { it.id == id } }
    }
    val capacity = debt?.let { selected ->
        remember(state.transactions, selected, original) {
            state.remaining(selected) + (original?.takeIf { it.debtId == selected.id }?.amount ?: 0L)
        }
    } ?: 0L
    val settlement = draft.kind.isDebt
    val matchingName = if (settlement) null else remember(state.names, draft.party) {
        val party = draft.party.trim()
        if (party.isEmpty()) null else state.names.find { it.name.equals(party, ignoreCase = true) }
    }

    val submitLabel = when {
        editing -> R.string.common_save
        draft.kind == TransactionKind.DEBT_PAID -> R.string.debt_pay
        draft.kind == TransactionKind.DEBT_RECEIVED -> R.string.record_save_collection
        draft.kind == TransactionKind.INCOME -> R.string.entry_save_income
        else -> R.string.entry_save_expense
    }
    val updateDraft: (TransactionDraft) -> Unit = {
        draft = it
        error = null
    }
    val inlineError = !settlement && (error == R.string.form_positive_amount || error == R.string.transaction_party_required)
    FormLayout(title, closeDraft, submitLabel, working || importing, onSubmit = {
        if (working || importing) return@FormLayout
        val amount = if (settlement) {
            when {
                debt == null -> null
                !draft.partial -> capacity
                else -> draft.paymentAmount.minorUnits(debt.currency)
            }
        } else draft.amount.minorUnits(draft.currency)
        error = transactionError(draft, debt != null, amount, capacity, original?.aiOrigin == true)
        if (!settlement) {
            when (error) {
                R.string.form_positive_amount -> amountFocus.requestFocus()
                R.string.transaction_party_required -> partyFocus.requestFocus()
            }
        }
        if (error == null && amount != null) {
            val transaction = draft.toTransaction(amount, original, debt)
            val name = draft.rememberedName(matchingName)
            working = true
            scope.launch {
                try {
                    if (repository.saveTransaction(transaction, name, args.noticeId, requireExisting = editing)) onSaved(transaction)
                    else error = R.string.record_local_save_error
                } finally {
                    working = false
                }
            }
        }
    }, error = error?.takeUnless { inlineError }) {
        notice?.let { SourceNotification(it) }
        if (!immutableLink) {
            TransactionKindChoices(draft, original == null, updateDraft)
        }
        if (settlement) {
            DebtSettlementPanel(
                draft,
                state,
                debt,
                capacity,
                immutableLink,
                editing,
                updateDraft,
                onNewDebt,
            )
        } else {
            val hint = remember(notice) { notice?.let(::noticeAmountHint) }
            RegularTransactionPanel(
                draft, state, matchingName, hint, error,
                amountFocus, partyFocus, updateDraft, onManageNames,
            )
        }
        Column {
            EntryDateTime(
                draft.date, draft.time,
                onDate = { updateDraft(draft.copy(date = it)) },
                onTime = { updateDraft(draft.copy(time = it)) },
            )
            RecordExtras(
                draft.description, draft.attachments, repository,
                onDescriptionChange = { updateDraft(draft.copy(description = it)) },
                onAddFiles = { updateDraft(draft.copy(attachments = draft.attachments + it)) },
                onRemoveFile = { attachment ->
                    updateDraft(draft.copy(attachments = draft.attachments - attachment))
                    scope.launch { repository.discardAttachment(attachment) }
                },
                onError = { error = it },
                onImporting = { importing = it },
                enabled = !(importing || working),
                compact = true,
            )
        }
    }
}

@Composable
private fun TransactionKindChoices(
    draft: TransactionDraft,
    showDebt: Boolean,
    onChange: (TransactionDraft) -> Unit,
) {
    val options = if (showDebt) listOf(TransactionKind.EXPENSE, TransactionKind.INCOME, TransactionKind.DEBT_PAID)
        else listOf(TransactionKind.EXPENSE, TransactionKind.INCOME)
    val selected = if (draft.kind.isDebt) TransactionKind.DEBT_PAID else draft.kind
    val colors = MaterialTheme.colorScheme
    PrimaryTabRow(
        selectedTabIndex = options.indexOf(selected),
        containerColor = colors.background,
        contentColor = colors.primary,
    ) {
        for (kind in options) {
            Tab(
                selected = kind == selected,
                selectedContentColor = colors.primary,
                unselectedContentColor = colors.onSurfaceVariant,
                text = { Text(stringResource(if (kind.isDebt) R.string.record_debt_mode else kind.label)) },
                onClick = {
                    if (kind != selected) {
                        onChange(
                            draft.copy(
                                kind = kind,
                                category = draft.category?.takeIf { key ->
                                    kind.isDebt || categoriesFor(kind).any { it.key == key }
                                },
                                debtId = null, paymentAmount = DraftAmount(), partial = false, rememberName = false,
                            ),
                        )
                    }
                },
            )
        }
    }
}

private fun transactionError(draft: TransactionDraft, hasDebt: Boolean, amount: Long?, capacity: Long, allowUnnamed: Boolean): Int? = when {
    draft.kind.isDebt && !hasDebt -> R.string.debt_choose_record
    amount == null || amount <= 0 -> R.string.form_positive_amount
    !draft.kind.isDebt && draft.party.isBlank() && !allowUnnamed -> R.string.transaction_party_required
    draft.kind.isDebt && amount > capacity -> R.string.debt_overpayment
    else -> null
}

private fun TransactionDraft.toTransaction(
    amount: Long,
    original: Transaction?,
    debt: Debt?,
): Transaction = Transaction(
    id = id,
    kind = kind,
    amount = amount,
    currency = debt?.currency ?: currency,
    party = debt?.party ?: party.trim(),
    category = kind.categoryOrDefault(if (kind.isDebt) null else category),
    date = date,
    time = time,
    description = description.trim(),
    attachments = attachments,
    debtId = debt?.id,
    planId = original?.planId,
    dueDate = original?.dueDate,
    aiOrigin = original?.aiOrigin == true,
)

private fun TransactionDraft.rememberedName(existing: SavedName?): SavedName? {
    val key = kind.categoryOrDefault(category)
    if (!rememberName || kind.isDebt) return null
    return existing?.copy(name = party.trim(), category = key) ?: SavedName(name = party.trim(), category = key)
}

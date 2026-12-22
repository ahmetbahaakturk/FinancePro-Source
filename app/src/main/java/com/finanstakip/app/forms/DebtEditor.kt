package com.finanstakip.app.forms

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import com.finanstakip.app.R
import com.finanstakip.app.core.Attachment
import com.finanstakip.app.core.Debt
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.budgetCurrency
import com.finanstakip.app.core.newId
import java.time.LocalDate
import kotlinx.coroutines.launch

private val AttachmentSaver = listSaver<List<Attachment>, String>(
    save = { entries -> entries.flatMap { listOf(it.id, it.name, it.mimeType) } },
    restore = { entries -> entries.chunked(3).filter { it.size == 3 }.map { Attachment(it[0], it[1], it[2]) } },
)

@Composable
internal fun DebtEditor(
    repository: FinanceRepository,
    initialReceivable: Boolean,
    state: FinanceState,
    onCancel: () -> Unit,
    onSaved: (Debt) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val locale = formLocale()
    val id = rememberSaveable { newId() }
    var receivable by rememberSaveable { mutableStateOf(initialReceivable) }
    val initialCurrency = rememberSaveable { state.budgetCurrency().selected }
    val initialDate = rememberSaveable { LocalDate.now().toString() }
    var amount by rememberSaveable(stateSaver = RecordAmountSaver) { mutableStateOf(DraftAmount()) }
    var currency by rememberSaveable { mutableStateOf(initialCurrency) }
    val amountFocus = remember { FocusRequester() }
    val partyFocus = remember { FocusRequester() }
    var party by rememberSaveable { mutableStateOf("") }
    var dateValue by rememberSaveable { mutableStateOf(initialDate) }
    var dueValue by rememberSaveable { mutableStateOf<String?>(null) }
    var description by rememberSaveable { mutableStateOf("") }
    var attachments by rememberSaveable(stateSaver = AttachmentSaver) { mutableStateOf(emptyList()) }
    var working by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var chooseCurrency by rememberSaveable { mutableStateOf(false) }
    val date = LocalDate.parse(dateValue)
    val dueDate = dueValue?.let(LocalDate::parse)

    val hasChanges = receivable != initialReceivable || party.isNotBlank() || amount.text.isNotBlank() ||
        currency != initialCurrency || dateValue != initialDate || dueValue != null ||
        description.isNotBlank() || attachments.isNotEmpty()
    val closeDraft = recordDraftExit(hasChanges, working || importing) {
        working = true
        scope.launch {
            attachments.forEach { repository.discardAttachment(it) }
            onCancel()
        }
    }
    BackHandler(onBack = closeDraft)
    FormLayout(R.string.debt_add, closeDraft, R.string.record_save_debt, working || importing, onSubmit = {
        val minorUnits = amount.minorUnits(currency)
        error = when {
            minorUnits == null || minorUnits <= 0L -> R.string.form_positive_amount
            party.isBlank() -> R.string.transaction_party_required
            dueDate != null && dueDate < date -> R.string.transaction_filter_date_order
            else -> null
        }
        when (error) {
            R.string.form_positive_amount -> amountFocus.requestFocus()
            R.string.transaction_party_required -> partyFocus.requestFocus()
        }
        if (error == null && minorUnits != null) {
            val record = Debt(
                id, receivable, minorUnits, currency, party.trim(), date, dueDate, description.trim(), attachments,
            )
            working = true
            scope.launch {
                try {
                    if (repository.saveDebt(record)) onSaved(record)
                    else error = R.string.record_local_save_error
                } finally {
                    working = false
                }
            }
        }
    }, error = error?.takeUnless { it == R.string.form_positive_amount || it == R.string.transaction_party_required }) {
        ToggleChoices(
            listOf(R.string.debt_borrowed, R.string.debt_lent), if (receivable) 1 else 0,
            tones = listOf(FormTone.Payable, FormTone.Receivable),
        ) {
            receivable = it == 1
        }
        EntryAmount(
            amount.displayText(currency, locale), currency, R.string.record_debt_amount,
            onAmount = { amount = DraftAmount.fromText(it, locale); error = null },
            onCurrency = { chooseCurrency = true },
            focusRequester = amountFocus, onNext = { partyFocus.requestFocus() },
            fieldError = error?.takeIf { it == R.string.form_positive_amount },
        )
        TextField(
            party,
            { party = it; error = null },
            if (receivable) R.string.debt_lent_party else R.string.debt_borrowed_party,
            R.string.transaction_party_placeholder,
            focusRequester = partyFocus, fieldError = error?.takeIf { it == R.string.transaction_party_required },
        )
        DebtDates(date, dueDate, { dateValue = it.toString() }, { dueValue = it?.toString() })
        RecordExtras(
            description, attachments, repository,
            onDescriptionChange = { description = it },
            onAddFiles = { attachments = attachments + it },
            onRemoveFile = { attachment ->
                attachments = attachments - attachment
                scope.launch { repository.discardAttachment(attachment) }
            },
            onError = { error = it },
            onImporting = { importing = it },
            enabled = !(working || importing),
            compact = true,
        )
    }
    if (chooseCurrency) {
        CurrencyPicker(state, currency, {
            currency = it
            error = null
            chooseCurrency = false
        }) { chooseCurrency = false }
    }
}

@Composable
private fun DebtDates(
    date: LocalDate,
    due: LocalDate?,
    onDate: (LocalDate) -> Unit,
    onDue: (LocalDate?) -> Unit,
) {
    val openDate = rememberFormDatePicker(date, latest = due, onChange = onDate)
    val openDue = rememberFormDatePicker(due, earliest = date, onChange = onDue)
    PairedFormFields(
        R.string.debt_date, R.string.debt_due_optional,
        primary = { modifier ->
            FormChoiceControl(R.string.debt_date, formDate(date), openDate, modifier)
        },
        secondary = { modifier ->
            FormChoiceControl(
                R.string.debt_due_optional, due?.let { formDate(it) } ?: stringResource(R.string.common_select),
                openDue, modifier,
            )
        },
    )
    if (due != null) FormLink(R.string.records_clear_due) { onDue(null) }
}

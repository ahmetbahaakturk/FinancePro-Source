package com.finanstakip.app.forms

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.RecurringPlan
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.budgetCurrency
import com.finanstakip.app.core.categoriesFor
import com.finanstakip.app.core.categoryByKey
import com.finanstakip.app.core.newId
import java.time.LocalDate
import kotlinx.coroutines.launch

private enum class PlanPicker { CURRENCY, CATEGORY, END }

@Composable
internal fun RecurringPlanEditor(
    repository: FinanceRepository,
    initialKind: TransactionKind,
    state: FinanceState,
    existing: RecurringPlan?,
    onDismiss: () -> Unit,
    onSaved: (TransactionKind) -> Unit,
) {
    val locale = formLocale()
    val scope = rememberCoroutineScope()
    val id = rememberSaveable { existing?.id ?: newId() }
    val initialDate = rememberSaveable { (existing?.startDate ?: LocalDate.now()).toString() }
    val initialCurrency = rememberSaveable { existing?.currency ?: state.budgetCurrency().selected }
    val initialCategory = if (existing == null) defaultPlanCategory(initialKind) else existing.category
    val amountFocus = remember { FocusRequester() }
    val nameFocus = remember { FocusRequester() }
    var kind by rememberSaveable { mutableStateOf(existing?.kind ?: initialKind) }
    var title by rememberSaveable { mutableStateOf(existing?.party.orEmpty()) }
    var categoryKey by rememberSaveable { mutableStateOf(initialCategory) }
    var startValue by rememberSaveable { mutableStateOf(initialDate) }
    var currency by rememberSaveable { mutableStateOf(initialCurrency) }
    var amount by rememberSaveable(stateSaver = RecordAmountSaver) {
        mutableStateOf(existing?.amount?.let { DraftAmount.fromMinorUnits(it, currency, locale) } ?: DraftAmount())
    }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var working by remember { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf<PlanPicker?>(null) }
    val startDate = LocalDate.parse(startValue)
    val category = categoryByKey(categoryKey)

    fun save(plan: RecurringPlan) {
        if (working) return
        working = true
        scope.launch {
            try {
                if (repository.savePlan(plan)) onSaved(plan.kind)
                else error = R.string.record_local_save_error
            } finally {
                working = false
            }
        }
    }

    val amountChanged = if (existing?.amount == null) amount.text.isNotBlank()
        else amount.minorUnits(currency) != existing.amount
    val changed = kind != (existing?.kind ?: initialKind) || title != existing?.party.orEmpty() ||
        categoryKey != initialCategory || startValue != initialDate || currency != initialCurrency || amountChanged
    val close = recordDraftExit(changed, working, onDismiss)
    BackHandler(onBack = close)
    FormLayout(
        if (existing == null) R.string.recurring_create else R.string.recurring_edit_plan,
        close, R.string.recurring_save_plan, working,
        error = error?.takeUnless { it == R.string.recurring_invalid_amount || it == R.string.recurring_name_required },
        onSubmit = {
            val minorUnits = amount.minorUnits(currency)
            error = when {
                title.isBlank() -> R.string.recurring_name_required
                amount.text.isNotBlank() && (minorUnits == null || minorUnits <= 0) -> R.string.recurring_invalid_amount
                else -> null
            }
            when (error) {
                R.string.recurring_name_required -> nameFocus.requestFocus()
                R.string.recurring_invalid_amount -> amountFocus.requestFocus()
            }
            if (error == null) save(RecurringPlan(id, kind, minorUnits, currency, title.trim(), categoryKey, startDate))
        },
    ) {
        ToggleChoices(
            listOf(R.string.transaction_expense, R.string.transaction_income), if (kind.incoming) 1 else 0,
            tones = listOf(FormTone.Expense, FormTone.Income),
        ) { index ->
            kind = if (index == 0) TransactionKind.EXPENSE else TransactionKind.INCOME
            if (categoriesFor(kind).none { it.key == categoryKey }) categoryKey = defaultPlanCategory(kind)
        }
        TextField(
            title, { title = it; error = null }, R.string.recurring_name, R.string.recurring_name_example,
            focusRequester = nameFocus, fieldError = error?.takeIf { it == R.string.recurring_name_required },
        )
        AmountCurrencyPanel(
            amount.displayText(currency, locale), currency, R.string.recurring_amount,
            { amount = DraftAmount.fromText(it, locale); error = null },
            { picker = PlanPicker.CURRENCY }, hint = R.string.recurring_variable_placeholder,
            focusRequester = amountFocus, fieldError = error?.takeIf { it == R.string.recurring_invalid_amount },
        )
        FieldChoice(
            R.string.common_category, stringResource(category?.label ?: R.string.category_select),
            { picker = PlanPicker.CATEGORY }, icon = category?.icon,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DateChoice(R.string.recurring_start, startDate, { startValue = it.toString() })
            Text(
                stringResource(R.string.recurring_monthly_day, startDate.dayOfMonth),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (existing != null) FormLink(R.string.recurring_end_plan) { picker = PlanPicker.END }
    }
    when (picker) {
        PlanPicker.CURRENCY -> CurrencyPicker(state, currency, {
            currency = it
            picker = null
        }) { picker = null }
        PlanPicker.CATEGORY -> CategoryPicker(categoriesFor(kind), categoryKey, {
            categoryKey = it.key
            picker = null
        }) { picker = null }
        PlanPicker.END -> if (existing != null) {
            FormDialog(
                onDismissRequest = { picker = null },
                title = { Text(stringResource(R.string.recurring_end_plan)) },
                text = { Text(stringResource(R.string.recurring_end_message, existing.party)) },
                confirmButton = {
                    FormAction(R.string.recurring_end_plan, primary = true, onClick = {
                        picker = null
                        save(existing.copy(active = false))
                    })
                },
                dismissButton = { CancelChoice { picker = null } },
            )
        }
        null -> Unit
    }
}

private fun defaultPlanCategory(kind: TransactionKind): String =
    if (kind.incoming) "category_salary" else "category_subscription"

package com.finanstakip.app.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.amountInput
import com.finanstakip.app.forms.rememberFormDatePicker
import com.finanstakip.app.core.parseAmount
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale

internal enum class DatePreset(val label: Int) {
    ANY(R.string.transaction_filter_any_date),
    WEEK(R.string.cashflow_week),
    MONTH(R.string.cashflow_month),
    CUSTOM(R.string.transaction_filter_custom_date),
}

internal enum class Presence(val label: Int) {
    EITHER(R.string.transaction_filter_any_presence),
    PRESENT(R.string.transaction_filter_present),
    ABSENT(R.string.transaction_filter_absent);

    fun matches(present: Boolean) = this == EITHER || (this == PRESENT) == present
}

internal data class HistoryFilters(
    val kinds: Set<TransactionKind> = emptySet(),
    val categories: Set<String> = emptySet(),
    val datePreset: DatePreset = DatePreset.ANY,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val minAmount: Long? = null,
    val maxAmount: Long? = null,
    val description: Presence = Presence.EITHER,
    val attachments: Presence = Presence.EITHER,
) {
    fun matches(transaction: Transaction, today: LocalDate): Boolean {
        val start = when (datePreset) {
            DatePreset.WEEK -> today.minusDays(6)
            DatePreset.MONTH -> today.withDayOfMonth(1)
            else -> from
        }
        val end = if (datePreset == DatePreset.WEEK || datePreset == DatePreset.MONTH) today else to
        return (kinds.isEmpty() || transaction.kind in kinds) &&
            (categories.isEmpty() || transaction.effectiveCategory() in categories) &&
            (start == null || transaction.date >= start) &&
            (end == null || transaction.date <= end) &&
            (minAmount == null || transaction.amount >= minAmount) &&
            (maxAmount == null || transaction.amount <= maxAmount) &&
            description.matches(transaction.description.isNotBlank()) &&
            attachments.matches(transaction.attachments.isNotEmpty())
    }
    companion object {
        val saver = listSaver<HistoryFilters, Any>(
            save = {
                listOf(
                    ArrayList(it.kinds.map(TransactionKind::name)), ArrayList(it.categories),
                    it.datePreset.name, it.from?.toString().orEmpty(), it.to?.toString().orEmpty(),
                    it.minAmount?.toString().orEmpty(), it.maxAmount?.toString().orEmpty(),
                    it.description.name, it.attachments.name,
                )
            },
            restore = {
                HistoryFilters(
                    kinds = (it[0] as List<*>).filterIsInstance<String>().map(TransactionKind::valueOf).toSet(),
                    categories = (it[1] as List<*>).filterIsInstance<String>().toSet(),
                    datePreset = DatePreset.valueOf(it[2] as String),
                    from = (it[3] as String).takeIf(String::isNotEmpty)?.let(LocalDate::parse),
                    to = (it[4] as String).takeIf(String::isNotEmpty)?.let(LocalDate::parse),
                    minAmount = (it[5] as String).toLongOrNull(),
                    maxAmount = (it[6] as String).toLongOrNull(),
                    description = Presence.valueOf(it[7] as String),
                    attachments = Presence.valueOf(it[8] as String),
                )
            },
        )
    }

}

private enum class FilterSection { DATE, AMOUNT, EXTRAS }

@Composable
internal fun FilterDialog(
    filters: HistoryFilters,
    currency: String,
    locale: Locale,
    onApply: (HistoryFilters) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by rememberSaveable(stateSaver = HistoryFilters.saver) { mutableStateOf(filters) }
    var minimum by rememberSaveable { mutableStateOf(filters.minAmount?.let { amountInput(it, currency, locale) }.orEmpty()) }
    var maximum by rememberSaveable { mutableStateOf(filters.maxAmount?.let { amountInput(it, currency, locale) }.orEmpty()) }
    var section by rememberSaveable { mutableStateOf<FilterSection?>(null) }
    var showCategories by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    val submit = {
        val min = minimum.takeIf(String::isNotBlank)?.let { parseBound(it, currency, locale) }
        val max = maximum.takeIf(String::isNotBlank)?.let { parseBound(it, currency, locale) }
        val from = draft.from
        val to = draft.to
        when {
            from != null && to != null && from > to -> {
                error = R.string.transaction_filter_date_order
                section = FilterSection.DATE
            }
            (minimum.isNotBlank() && min == null) || (maximum.isNotBlank() && max == null) -> {
                error = R.string.transaction_filter_amount_invalid
                section = FilterSection.AMOUNT
            }
            min != null && max != null && min > max -> {
                error = R.string.transaction_filter_amount_order
                section = FilterSection.AMOUNT
            }
            else -> onApply(draft.copy(minAmount = min, maxAmount = max))
        }
    }
    if (showCategories) {
        FilterCategoryPicker(draft.categories, { categories ->
            draft = draft.copy(categories = categories)
            showCategories = false
        }, { showCategories = false })
        return
    }
    DashboardDialog(
        title = R.string.transaction_list_filter,
        secondaryLabel = R.string.transaction_list_clear,
        primaryLabel = R.string.transaction_list_apply,
        onDismiss = onDismiss,
        onSecondary = { onApply(HistoryFilters()) },
        onPrimary = submit,
    ) {
        TypeFilters(draft.kinds) { draft = draft.copy(kinds = it) }
        CategoryFilterRow(draft.categories.size, locale) { showCategories = true }
        SectionHeading(R.string.transaction_filter_date_range, "calendar", section == FilterSection.DATE,
            stringResource(draft.datePreset.label)) {
            section = if (section == FilterSection.DATE) null else FilterSection.DATE
        }
        if (section == FilterSection.DATE) {
            DateFilters(draft, locale) {
                draft = it
                error = null
            }
            if (error == R.string.transaction_filter_date_order) FilterError(error)
        }
        SectionHeading(R.string.transaction_filter_amount_range, "wallet", section == FilterSection.AMOUNT,
            rangeSummary(minimum.ifBlank { null }, maximum.ifBlank { null })) {
            section = if (section == FilterSection.AMOUNT) null else FilterSection.AMOUNT
        }
        if (section == FilterSection.AMOUNT) {
            AmountFilters(currency, minimum, maximum, { minimum = it; error = null }, { maximum = it; error = null })
            FilterError(error?.takeUnless { it == R.string.transaction_filter_date_order })
        }
        SectionHeading(R.string.record_description_and_files, "paperclip", section == FilterSection.EXTRAS) {
            section = if (section == FilterSection.EXTRAS) null else FilterSection.EXTRAS
        }
        if (section == FilterSection.EXTRAS) {
            PresenceOptions(R.string.record_description, draft.description) { draft = draft.copy(description = it) }
            PresenceOptions(R.string.record_files, draft.attachments) { draft = draft.copy(attachments = it) }
        }
    }

}

@Composable
private fun FilterError(error: Int?) {
    if (error != null) Text(
        stringResource(error), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun SectionHeading(label: Int, icon: String, open: Boolean, detail: String? = null, onClick: () -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterIcon(icon)
        Column(Modifier.weight(1f)) {
            Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
            detail?.let { ChartNote(it) }
        }
        FinanceIcon(if (open) "chevron-up" else "chevron-down", modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun CategoryFilterRow(count: Int, locale: Locale, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterIcon("layout-list")
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.common_category), style = MaterialTheme.typography.titleSmall)
            ChartNote(if (count == 0) stringResource(R.string.transaction_list_all_categories)
                else stringResource(R.string.transaction_list_selected_categories, NumberFormat.getIntegerInstance(locale).format(count)))
        }
        val chevron = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "chevron-left" else "chevron-right"
        FinanceIcon(chevron, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun FilterIcon(icon: String) {
    Box(Modifier.size(32.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center) {
        FinanceIcon(icon, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun TypeFilters(selected: Set<TransactionKind>, onSelect: (Set<TransactionKind>) -> Unit) {
    Text(stringResource(R.string.transaction_type), style = MaterialTheme.typography.titleSmall)
    TransactionKind.entries.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { type ->
                FilterChip(
                    selected = type in selected,
                    onClick = { onSelect(if (type in selected) selected - type else selected + type) },
                    label = { Text(stringResource(type.label)) },
                    leadingIcon = {
                        FinanceIcon(
                            if (type in selected) "check" else if (type.incoming) "arrow-down-left" else "arrow-up-right",
                            modifier = Modifier.size(17.dp),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DateFilters(draft: HistoryFilters, locale: Locale, onChange: (HistoryFilters) -> Unit) {
    DatePreset.entries.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { preset ->
                FilterChip(
                    selected = draft.datePreset == preset,
                    onClick = {
                        val next = draft.copy(datePreset = preset)
                        onChange(if (preset == DatePreset.CUSTOM) next else next.copy(from = null, to = null))
                    },
                    label = { Text(stringResource(preset.label)) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
    if (draft.datePreset == DatePreset.CUSTOM) {
        DateBound(R.string.transaction_filter_start_date, draft.from, locale, latest = draft.to) { onChange(draft.copy(from = it)) }
        DateBound(R.string.transaction_filter_end_date, draft.to, locale, earliest = draft.from) { onChange(draft.copy(to = it)) }
    }
}

@Composable
private fun DateBound(
    label: Int, value: LocalDate?, locale: Locale,
    earliest: LocalDate? = null, latest: LocalDate? = null, onSelect: (LocalDate?) -> Unit,
) {
    val openDate = rememberFormDatePicker(value, earliest, latest, onSelect)
    val title = stringResource(label)
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = openDate,
            modifier = Modifier.weight(1f),
        ) {
            Text(if (value == null) title else "$title · ${displayDate(value, locale)}")
        }
        if (value != null) {
            TextButton(onClick = { onSelect(null) }) { Text(stringResource(R.string.transaction_list_clear_selection)) }
        }
    }
}

@Composable
private fun AmountFilters(
    currency: String, min: String, max: String, onMin: (String) -> Unit, onMax: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        ChartNote(stringResource(R.string.common_currency))
        Text(currency, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        OutlinedTextField(
            value = min, onValueChange = onMin, modifier = Modifier.weight(1f), singleLine = true,
            label = { Text(stringResource(R.string.transaction_filter_min_amount)) }, keyboardOptions = keyboard,
        )
        OutlinedTextField(
            value = max, onValueChange = onMax, modifier = Modifier.weight(1f), singleLine = true,
            label = { Text(stringResource(R.string.transaction_filter_max_amount)) }, keyboardOptions = keyboard,
        )
    }
}

@Composable
private fun PresenceOptions(label: Int, selected: Presence, onSelect: (Presence) -> Unit) {
    Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Presence.entries.forEach { option ->
            FilterChip(
                selected = selected == option,
                onClick = { onSelect(option) },
                label = { Text(stringResource(option.label)) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// The transaction parser may require a positive amount. A history filter also accepts a zero bound.
private fun parseBound(value: String, code: String, locale: Locale): Long? {
    val zero = amountInput(0, code, locale)
    if (value.trim() == zero || (value.isNotEmpty() && value.all { it.digitToIntOrNull() == 0 })) return 0
    return parseAmount(value, code, locale)?.takeIf { it >= 0 }
}

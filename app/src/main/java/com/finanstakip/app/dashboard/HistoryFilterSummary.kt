package com.finanstakip.app.dashboard

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.finanstakip.app.R
import com.finanstakip.app.core.categoryByKey
import com.finanstakip.app.core.formatMoney
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun historyFilterSummary(filters: HistoryFilters, currency: String, locale: Locale): String {
    val kinds = filters.kinds.map { stringResource(it.label) }
    val categories = if (filters.categories.size > 2) {
        val count = NumberFormat.getIntegerInstance(locale).format(filters.categories.size)
        listOf(stringResource(R.string.transaction_list_selected_categories, count))
    } else {
        filters.categories.map { stringResource(categoryByKey(it)?.label ?: R.string.category_other) }
    }
    val date = when (filters.datePreset) {
        DatePreset.ANY -> null
        DatePreset.CUSTOM -> rangeSummary(
            filters.from?.let { displayDate(it, locale) },
            filters.to?.let { displayDate(it, locale) },
        )
        else -> stringResource(filters.datePreset.label)
    }
    val amount = rangeSummary(
        filters.minAmount?.let { formatMoney(it, currency, locale) },
        filters.maxAmount?.let { formatMoney(it, currency, locale) },
    )
    val extras = listOf(R.string.record_description to filters.description, R.string.record_files to filters.attachments)
        .filter { (_, state) -> state != Presence.EITHER }
        .map { (label, state) ->
            stringResource(R.string.transaction_filter_presence_summary, stringResource(label), stringResource(state.label))
        }
    return (kinds + categories + listOfNotNull(date, amount) + extras).joinToString(" · ")
}

@Composable
internal fun rangeSummary(start: String?, end: String?): String? = when {
    start != null && end != null -> stringResource(R.string.cashflow_dates, start, end)
    start != null -> "≥ $start"
    end != null -> "≤ $end"
    else -> null
}

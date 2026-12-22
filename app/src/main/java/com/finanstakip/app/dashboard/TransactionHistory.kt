package com.finanstakip.app.dashboard

import android.icu.text.RelativeDateTimeFormatter
import android.net.Uri
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.R
import com.finanstakip.app.core.Attachment
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.Preferences
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.categoryByKey
import com.finanstakip.app.forms.EntrySelectionSheet
import com.finanstakip.app.ui.AttachmentImage
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun HistoryControls(
    isHistory: Boolean,
    selectedDay: LocalDate?,
    filterSummary: String,
    chartCategories: List<String>,
    locale: Locale,
    onFilter: () -> Unit,
    onView: () -> Unit,
    onClearDay: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!isHistory) {
                Text(
                    stringResource(R.string.transaction_recent),
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                HistoryTool("filter", R.string.transaction_list_filter, filterSummary.isNotEmpty(), onFilter)
                HistoryTool("layout-list", R.string.transaction_list_view, false, onView)
            } else {
                DashboardButton(
                    stringResource(R.string.transaction_list_filter), onFilter, modifier = Modifier.weight(1f),
                    icon = "filter", showBadge = filterSummary.isNotEmpty(),
                )
                DashboardButton(
                    stringResource(R.string.transaction_list_view), onView, modifier = Modifier.weight(1f),
                    icon = "layout-list",
                )
            }
        }
        val categories = chartCategories.map { stringResource(categoryByKey(it)?.label ?: R.string.category_other) }
        val summary = (listOf(filterSummary) + categories).filter { it.isNotBlank() }.joinToString(" · ")
        if (summary.isNotEmpty()) ChartNote(summary)
        if (selectedDay != null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChartNote(displayDate(selectedDay, locale))
                DashboardButton(stringResource(R.string.chart_all_days), onClearDay)
            }
        }
    }
}

@Composable
private fun HistoryTool(icon: String, label: Int, active: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    IconButton(onClick = onClick, shape = MaterialTheme.shapes.small, modifier = Modifier.size(52.dp).background(
        color = if (active) colors.primaryContainer else colors.surface,
        shape = MaterialTheme.shapes.small,
    )) {
        FinanceIcon(icon, stringResource(label), Modifier.size(20.dp))
    }
}

internal fun LazyListScope.historyRows(
    rows: List<Transaction>,
    preferences: Preferences,
    today: LocalDate,
    locale: Locale,
    onDelete: (String, () -> Unit) -> Unit,
    onOpen: (Transaction) -> Unit,
) {
    itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
        val first = index == 0 || (preferences.showDate && rows[index - 1].date != row.date)
        val last = index == rows.lastIndex || (preferences.showDate && rows[index + 1].date != row.date)
        Column(Modifier.fillMaxWidth()) {
            if (first && preferences.showDate) {
                Text(
                    remember(row.date, today, locale) { dayHeading(row.date, today, locale) },
                    modifier = Modifier.padding(start = 2.dp, top = if (index == 0) 2.dp else 14.dp, bottom = 6.dp)
                        .semantics { heading() },
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (12 * preferences.fontScale).sp,
                    lineHeight = (16 * preferences.fontScale).sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val top = if (first) 4.dp else 0.dp
            val bottom = if (last) 4.dp else 0.dp
            Surface(shape = RoundedCornerShape(top, top, bottom, bottom)) {
                Column {
                    if (!first) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    SwipeTransactionRow(row, preferences, locale, onOpen = { onOpen(row) }, onDelete = onDelete)
                }
            }
        }
    }
}

@Composable
internal fun TransactionRow(transaction: Transaction, preferences: Preferences, locale: Locale,
    modifier: Modifier = Modifier, onOpen: (() -> Unit)? = null) {
    val category = categoryByKey(transaction.category) ?: categoryByKey(transaction.effectiveCategory())
    Row(
        modifier.fillMaxWidth().then(if (onOpen == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpen))
            .heightIn(min = 54.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (preferences.showIcons) {
            Box(
                Modifier.size(34.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.small),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                    FinanceIcon(category?.icon ?: "arrows-exchange", modifier = Modifier.size(19.dp))
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            val amount = if (transaction.kind.incoming) transaction.amount else -transaction.amount
            TransactionTitle(transaction, amount, preferences.fontScale, locale)
            val meta = if (preferences.showDetails) {
                val kind = stringResource(transaction.kind.label)
                if (category == null) kind else "${stringResource(category.label)} · $kind"
            } else null
            val time = if (preferences.showDate) {
                displayTime(transaction.time, locale)
            } else null
            val note = transaction.description.isNotBlank()
            val files = transaction.attachments.isNotEmpty()
            if (meta != null || time != null || note || files || transaction.aiOrigin) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        listOfNotNull(meta, time).joinToString(" · "), Modifier.weight(1f),
                        fontSize = (12 * preferences.fontScale).sp,
                        lineHeight = (16 * preferences.fontScale).sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (note) FinanceIcon("notes", stringResource(R.string.record_description), Modifier.size(13.dp))
                    if (files) FinanceIcon("paperclip", stringResource(R.string.record_files), Modifier.size(13.dp))
                    if (transaction.aiOrigin) FinanceIcon("sparkles", stringResource(R.string.transaction_ai_origin), Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun TransactionTitle(transaction: Transaction, amount: Long, fontScale: Float, locale: Locale) {
    val amountLabel = remember(amount, transaction.currency, locale) { signedAmount(amount, transaction.currency, locale) }
    FlowRow(
        modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            transaction.displayParty(),
            Modifier.padding(end = 8.dp),
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.SemiBold,
            fontSize = (14 * fontScale).sp,
            lineHeight = (17 * fontScale).sp,
        )
        Text(
            amountLabel,
            fontWeight = FontWeight.SemiBold,
            color = flowColor(transaction.kind.incoming),
            fontSize = (14 * fontScale).sp,
            lineHeight = (17 * fontScale).sp,
        )
    }
}

@Composable
internal fun TransactionDetail(
    transaction: Transaction,
    locale: Locale,
    onOpenAttachment: (Attachment) -> Boolean,
    attachmentUri: (Attachment) -> Uri?,
    onEdit: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var unavailableId by remember(transaction.id) { mutableStateOf<String?>(null) }
    EntrySelectionSheet(
        title = R.string.record_details,
        onDismiss = onDismiss,
        dismissLabel = R.string.dashboard_close,
        footer = {
            if (onEdit != null) {
                DashboardButton(stringResource(R.string.transaction_edit), onEdit, Modifier.fillMaxWidth(), primary = true)
            }
        },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(transaction.displayParty(), style = MaterialTheme.typography.titleLarge)
            if (transaction.aiOrigin) Text(stringResource(R.string.transaction_ai_origin), style = MaterialTheme.typography.labelSmall)
            val amount = if (transaction.kind.incoming) transaction.amount else -transaction.amount
            Text(
                signedAmount(amount, transaction.currency, locale),
                style = MaterialTheme.typography.headlineSmall, color = flowColor(transaction.kind.incoming),
            )
            val category = categoryByKey(transaction.effectiveCategory())?.let { stringResource(it.label) }
            Text(listOfNotNull(category, stringResource(transaction.kind.label)).joinToString(" · "))
            ChartNote("${displayDate(transaction.date, locale)} · ${displayTime(transaction.time, locale)}")
            if (transaction.description.isNotBlank()) {
                HorizontalDivider()
                Text(stringResource(R.string.record_description), style = MaterialTheme.typography.titleSmall)
                Text(transaction.description)
            }
            if (transaction.attachments.isNotEmpty()) {
                HorizontalDivider()
                Text(stringResource(R.string.record_files), style = MaterialTheme.typography.titleSmall)
                transaction.attachments.forEach { attachment ->
                    Surface(
                        onClick = { unavailableId = if (onOpenAttachment(attachment)) null else attachment.id },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                            Box(Modifier.clearAndSetSemantics {}) { AttachmentImage(attachment, attachmentUri) }
                            Row(
                                Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FinanceIcon("paperclip", modifier = Modifier.size(18.dp))
                                Text(attachment.name)
                            }
                        }
                    }
                    if (unavailableId == attachment.id) {
                        Text(
                            stringResource(R.string.record_files_unavailable),
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

private val historyDateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

@Composable
private fun Transaction.displayParty(): String {
    if (party.isNotBlank() || !aiOrigin) return party
    val specific = category?.takeUnless { it == "category_other" }?.let(::categoryByKey)
    return stringResource(specific?.label ?: kind.label)
}

internal fun displayDate(date: LocalDate, locale: Locale): String = date.format(historyDateFormat.withLocale(locale))

@Composable
private fun displayTime(time: LocalTime, locale: Locale): String {
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val formatter = remember(locale, is24Hour) {
        val pattern = DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hm")
        DateTimeFormatter.ofPattern(pattern, locale)
    }
    return remember(time, formatter) { time.format(formatter) }
}

private fun dayHeading(day: LocalDate, today: LocalDate, locale: Locale): String {
    val date = displayDate(day, locale)
    if (day != today && day != today.minusDays(1)) return date
    val direction = if (day == today) RelativeDateTimeFormatter.Direction.THIS
    else RelativeDateTimeFormatter.Direction.LAST
    val relative = RelativeDateTimeFormatter.getInstance(locale)
        .format(direction, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
    return "$relative · $date"
}

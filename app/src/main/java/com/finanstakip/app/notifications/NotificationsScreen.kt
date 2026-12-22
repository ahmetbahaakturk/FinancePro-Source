package com.finanstakip.app.notifications

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import com.finanstakip.app.R
import com.finanstakip.app.core.BankNotice
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

@Composable
fun NotificationsScreen(
    state: FinanceState,
    repository: FinanceRepository,
    onApprove: (String) -> Unit,
    onOpenBankApps: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val resumeCount = rememberResumeCount()
    val hasAccess = remember(context, resumeCount) { hasNotificationAccess(context) }
    val dateFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    val use24Hours = remember(context, resumeCount) { DateFormat.is24HourFormat(context) }
    val timeFormat = remember(locale, use24Hours) {
        val pattern = DateFormat.getBestDateTimePattern(locale, if (use24Hours) "Hm" else "hm")
        DateTimeFormatter.ofPattern(pattern, locale)
    }
    val count = state.notices.size
    val scope = rememberCoroutineScope()
    val feedback = remember { SnackbarHostState() }
    val owner = checkNotNull(LocalView.current.findViewTreeViewModelStoreOwner())
    val actions = remember(owner) { ViewModelProvider(owner)[InboxActionsModel::class.java] }
    val undo = actions.pending?.takeIf { it.repository === repository }
    val accessibility = LocalAccessibilityManager.current
    val saveError = stringResource(R.string.record_local_save_error)
    fun showError() { scope.launch { feedback.showSnackbar(saveError) } }
    val needsApps = !state.settings.demoMode && state.settings.trackedApps.isEmpty()
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 15.dp, top = 5.dp, end = 15.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                InboxHeading(
                    count = count,
                    formattedCount = NumberFormat.getIntegerInstance(locale).format(count),
                    showSummary = count > 0 || state.settings.demoMode || (!needsApps && hasAccess),
                )
            }
            if (!state.settings.demoMode) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (needsApps) Text(
                        stringResource(R.string.bank_apps_device_hint), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    NoticeAction(
                        if (needsApps) R.string.bank_apps_choose else R.string.notice_manage_apps,
                        onClick = onOpenBankApps, secondary = !needsApps,
                    )
                }
            }
            if (!state.settings.demoMode && !needsApps && !hasAccess) item {
                NotificationAccessPrompt { openNotificationAccess(context) }
            }
            items(state.notices, key = { it.id }) { notice ->
                NoticeCard(
                    notice = notice,
                    dateLabel = dateFormat.format(notice.date),
                    timeLabel = timeFormat.format(notice.time),
                    onApprove = { onApprove(notice.id) },
                    onIgnore = {
                        val timeout = accessibility?.calculateRecommendedTimeoutMillis(
                            originalTimeoutMillis = 10_000L, containsText = true, containsControls = true,
                        ) ?: 10_000L
                        actions.ignore(repository, notice.id, timeout, ::showError)
                    },
                )
            }
        }
        if (undo != null) {
            Snackbar(
                modifier = Modifier.padding(8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                action = {
                    TextButton(onClick = { actions.undo(undo, ::showError) }) {
                        Text(stringResource(R.string.inbox_undo), color = MaterialTheme.colorScheme.inversePrimary)
                    }
                },
            ) { Text(stringResource(R.string.notice_ignored)) }
        } else SnackbarHost(feedback)
    }
}

@Composable
private fun InboxHeading(
    count: Int,
    formattedCount: String,
    showSummary: Boolean,
) {
    val summary = when (count) {
        0 -> stringResource(R.string.notice_empty)
        1 -> stringResource(R.string.notice_waiting_one, formattedCount)
        else -> stringResource(R.string.notice_waiting_many, formattedCount)
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            stringResource(R.string.notice_title),
            modifier = Modifier.padding(top = 10.dp).semantics { heading() },
            fontSize = 24.sp,
            lineHeight = 29.sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (showSummary) Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoticeCard(
    notice: BankNotice,
    dateLabel: String,
    timeLabel: String,
    onApprove: () -> Unit,
    onIgnore: () -> Unit,
) {
    val ignoreLabel = stringResource(R.string.notice_ignore_accessible, notice.appName, timeLabel)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(notice.appName, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "$dateLabel · $timeLabel",
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            NoticeMessage(notice)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                NoticeAction(R.string.inbox_review, onClick = onApprove)
                NoticeAction(
                    R.string.notice_ignore,
                    onClick = onIgnore,
                    modifier = Modifier.semantics { contentDescription = ignoreLabel },
                    secondary = true,
                )
            }
        }
    }
}


@Composable
private fun NoticeMessage(notice: BankNotice) {
    var expanded by rememberSaveable(notice.id) { mutableStateOf(false) }
    var overflows by remember(notice.message) { mutableStateOf(false) }
    Column {
        Text(
            notice.message,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
            style = MaterialTheme.typography.bodyMedium.copy(
                textDirection = TextDirection.Content, fontSize = 13.sp, lineHeight = 19.sp,
            ),
        )
        if (expanded || overflows) TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(if (expanded) R.string.inbox_less else R.string.inbox_more))
        }
    }
}

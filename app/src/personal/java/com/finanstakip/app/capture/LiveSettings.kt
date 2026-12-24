package com.finanstakip.app.capture

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.forms.FormHeading
import com.finanstakip.app.settings.SettingsPanel
import com.finanstakip.app.notifications.rememberResumeCount
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class SourceAccess(val granted: Boolean, val selected: Boolean)

private fun access(context: Context, source: String) =
    SourceAccess(LiveIntake.permitted(context, source), LiveIntake.selected(context, source))

@Composable
internal fun LiveSettings(
    bankCount: Int, onBanks: () -> Unit, onBack: () -> Unit,
    hasKey: (Context) -> Boolean = com.finanstakip.app.providers.DeviceKey::configured,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val resumed = rememberResumeCount()
    var sms by remember { mutableStateOf(access(context, LiveIntake.SMS)) }
    var push by remember { mutableStateOf(access(context, LiveIntake.PUSH)) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun refresh() {
        sms = access(context, LiveIntake.SMS)
        push = access(context, LiveIntake.PUSH)
    }
    fun select(source: String, enabled: Boolean) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                LiveIntake.select(context, source, enabled)
                error = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IllegalStateException) {
                error = R.string.record_local_save_error
            } finally {
                saving = false
                refresh()
            }
        }
    }
    val enable = rememberEnableTracking(
        hasPermission = { LiveIntake.permitted(context, it) },
        onEnable = { select(it, true) },
        onError = { error = it },
    )
    fun toggle(source: String, active: Boolean) {
        if (saving) return
        error = null
        if (active && !hasKey(context)) {
            error = R.string.ai_connect_session
            return
        }
        if (active) enable(source) else select(source, false)
    }
    LaunchedEffect(resumed) { refresh() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FormHeading(R.string.capture_permissions_title, onBack, backLabel = R.string.nav_more)
        Text(stringResource(R.string.live_capture_consent), style = MaterialTheme.typography.bodyMedium)
        SettingsPanel {
            Column {
                TrackingSwitchRow(R.string.capture_permissions_sms, "device-mobile", sms, !saving) {
                    toggle(LiveIntake.SMS, it)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                TrackingSwitchRow(R.string.capture_permissions_push, "bell", push, !saving) {
                    toggle(LiveIntake.PUSH, it)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                TrackedBanksLink(bankCount, onBanks)
            }
        }
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        if ((sms.granted && sms.selected) || (push.granted && push.selected)) DeliveryStatus()
    }
}

@Composable
internal fun MessageQueueSummary() {
    val counts by MessageInbox.counts.collectAsState()
    Text(stringResource(R.string.queue_phone_only, counts), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun DeliveryStatus() {
    val status by LiveIntake.state.collectAsState()
    val label = when (status) {
        LiveState.WAITING -> R.string.live_capture_waiting
        LiveState.CHECK_LOGIN -> R.string.ai_connect_access
        LiveState.RETRY -> R.string.live_capture_retry
        else -> null
    }
    if (label != null) PermissionHint(label)
    if (status == LiveState.SAVED) {
        val locale = LocalConfiguration.current.locales[0]
        val formatted = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
            .format(Date(LiveIntake.lastProcessed(LocalContext.current)))
        Text(stringResource(R.string.live_capture_processed, formatted), style = MaterialTheme.typography.bodySmall)
    }
}

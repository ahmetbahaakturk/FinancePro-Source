package com.finanstakip.app

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.finanstakip.app.capture.LiveIntake
import com.finanstakip.app.capture.LiveSettings
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.notifications.rememberResumeCount
import com.finanstakip.app.rehearsal.SamplePaymentSheet
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock

internal suspend fun withRestoreGuard(context: Context, restore: suspend () -> Unit) {
    LiveIntake.access.withLock {
        restore()
        LiveIntake.resetLocked(context)
    }
}

@Composable
internal fun EditionAccess(activity: ComponentActivity, content: @Composable () -> Unit) {
    val resume = rememberResumeCount()
    val repo = remember(activity) { FinanceRepository.get(activity) }
    val sources by remember(repo) {
        repo.state.map { it.settings.trackedApps }.distinctUntilChanged()
    }.collectAsState(initial = repo.state.value.settings.trackedApps)
    LaunchedEffect(resume, sources) { LiveIntake.resume(activity.applicationContext) }
    content()
}

internal val capturePermissionsLabel: Int? = R.string.capture_permissions_title

@Composable
internal fun EditionCapturePermissions(bankCount: Int, onBanks: () -> Unit, onBack: () -> Unit) =
    LiveSettings(bankCount, onBanks, onBack)

@Composable
internal fun EditionConnectionSetting() {
    com.finanstakip.app.providers.ProviderSettingsEntry()
    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
internal fun EditionAccountActions() {
    com.finanstakip.app.capture.MessageQueueSummary()
    var showSample by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(
        onClick = { showSample = true },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.medium,
    ) { Text(stringResource(R.string.sample_payment_title)) }
    if (showSample) SamplePaymentSheet() { showSample = false }
}

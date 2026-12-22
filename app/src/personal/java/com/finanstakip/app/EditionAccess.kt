package com.finanstakip.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.util.Consumer
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.finanstakip.app.auth.PersonalAccess
import com.finanstakip.app.auth.PersonalAccessModel
import com.finanstakip.app.auth.googleCallback
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.rehearsal.SamplePaymentSheet
import com.finanstakip.app.capture.LiveIntake
import com.finanstakip.app.capture.LiveSettings
import com.finanstakip.app.backup.BackupManager
import com.finanstakip.app.backup.BackupJobs
import com.finanstakip.app.backup.BackupPhase
import com.finanstakip.app.backup.availableNetwork
import com.finanstakip.app.backup.syncWhileOpen
import com.finanstakip.app.backup.BackupSettings
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.notifications.rememberResumeCount
import com.finanstakip.app.ui.theme.FinanceProTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map

private val LocalOwnerSession = staticCompositionLocalOf<PersonalAccessModel?> { null }

@Composable
internal fun EditionAccess(activity: ComponentActivity, content: @Composable () -> Unit) {
    val model = remember(activity) { ViewModelProvider(activity)[PersonalAccessModel::class.java] }
    // A previously signed-in owner may reopen the app before the phone has a network.
    if (model.access != PersonalAccess.AUTHORIZED) {
        LaunchedEffect(activity, model) {
            activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                availableNetwork(activity.applicationContext).collect { online ->
                    if (online && model.access == PersonalAccess.UNAVAILABLE) model.restore()
                }
            }
        }
    }
    DisposableEffect(activity, model) {
        val listener = Consumer<Intent> { intent ->
            val uri = intent.data
            if (uri != null && googleCallback(uri)) {
                intent.data = null
                model.finishGoogle(uri)
            }
        }
        activity.addOnNewIntentListener(listener)
        listener.accept(activity.intent)
        onDispose { activity.removeOnNewIntentListener(listener) }
    }
    if (model.access == PersonalAccess.AUTHORIZED) {
        val resume = rememberResumeCount()
        val repo = remember(activity) { FinanceRepository.get(activity) }
        val context = activity.applicationContext
        var initialCheck by remember { mutableStateOf(BackupManager.lastSaved(context) == 0L) }
        LaunchedEffect(activity, repo) {
            BackupJobs.ensurePeriodic(context)
            if (initialCheck) {
                if (BackupManager.sync(context) == BackupPhase.PENDING) BackupJobs.schedule(context)
                initialCheck = false
            }
            activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { syncWhileOpen(context, repo) }
        }
        if (initialCheck) {
            FinanceProTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.backup_busy), modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
            return
        }
        val sources by remember(repo) {
            repo.state.map { it.settings.trackedApps }.distinctUntilChanged()
        }.collectAsState(initial = repo.state.value.settings.trackedApps)
        LaunchedEffect(resume, sources) {
            LiveIntake.resume(activity.applicationContext)
        }
        CompositionLocalProvider(LocalOwnerSession provides model, content = content)
    } else {
        PersonalSignIn(
            access = model.access,
            onGoogle = { model.beginGoogle { activity.openAuthBrowser(it) } },
            onRetry = model::restore,
        )
    }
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
    val model = LocalOwnerSession.current ?: return
    com.finanstakip.app.capture.MessageQueueSummary()
    BackupSettings()
    var showSample by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(
        onClick = { showSample = true },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.medium,
    ) { Text(stringResource(R.string.sample_payment_title)) }
    if (showSample) SamplePaymentSheet(model::accessToken) { showSample = false }
    TextButton(onClick = model::signOut, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(R.string.personal_auth_sign_out))
    }
}

@Composable
private fun PersonalSignIn(access: PersonalAccess, onGoogle: () -> Unit, onRetry: () -> Unit) {
    FinanceProTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    FinanceIcon("shield-check", modifier = Modifier.size(32.dp))
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        stringResource(R.string.personal_auth_instruction),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PersonalSignInActions(access, onGoogle, onRetry)
                }
            }
        }
    }
}

@Composable
private fun PersonalSignInActions(access: PersonalAccess, onGoogle: () -> Unit, onRetry: () -> Unit) {
    val message = when (access) {
        PersonalAccess.CHECKING -> R.string.personal_auth_checking
        PersonalAccess.DENIED -> R.string.personal_auth_denied
        PersonalAccess.UNAVAILABLE -> R.string.personal_auth_unavailable
        PersonalAccess.UNCONFIGURED -> R.string.personal_auth_unconfigured
        else -> null
    }
    if (message != null) Text(
        stringResource(message),
        color = if (access == PersonalAccess.CHECKING) MaterialTheme.colorScheme.onSurfaceVariant
        else MaterialTheme.colorScheme.error,
    )
    if (access == PersonalAccess.CHECKING) CircularProgressIndicator(Modifier.size(24.dp))
    OutlinedButton(
        onClick = onGoogle,
        enabled = access != PersonalAccess.CHECKING && access != PersonalAccess.UNCONFIGURED,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = MaterialTheme.shapes.medium,
    ) {
        Text(stringResource(R.string.personal_auth_google))
    }
    if (access == PersonalAccess.UNAVAILABLE) {
        TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.personal_auth_retry))
        }
    }
}

private fun ComponentActivity.openAuthBrowser(uri: Uri): Boolean =
    try {
        startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

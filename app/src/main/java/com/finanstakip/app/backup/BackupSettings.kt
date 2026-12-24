package com.finanstakip.app.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.exportBackup
import com.finanstakip.app.settings.SettingsPanel
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun BackupSettings() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val state by BackupManager.status.collectAsState()
    val linked = BackupManager.linked(context)
    var expected by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(false) }
    val enabled = state != BackupState.BUSY && !preparing
    val create = rememberLauncherForActivityResult(CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.launch { BackupManager.connect(context, uri) }
    }
    val open = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        val digest = expected
        expected = null
        if (uri != null && digest != null) scope.launch { BackupManager.restore(context, uri, digest) }
    }
    fun run(action: suspend () -> Unit) {
        preparing = true
        failed = false
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                preparing = false
            }
        }
    }
    SettingsPanel {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(stringResource(R.string.storage_title), style = MaterialTheme.typography.titleMedium)
            val message = when {
                failed || state == BackupState.FAILED -> R.string.storage_failed
                state == BackupState.CONFLICT -> R.string.storage_conflict
                state == BackupState.BUSY || preparing -> R.string.storage_busy
                state == BackupState.RESTORED -> R.string.storage_restored
                linked -> R.string.storage_connected
                else -> R.string.storage_local
            }
            Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
            if (linked) {
                val date = BackupManager.lastSaved(context)
                if (date > 0) Text(stringResource(R.string.storage_saved,
                    DateFormat.getDateTimeInstance().format(Date(date))), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = enabled, onClick = { run { BackupManager.save(context, true) } }) {
                    Text(stringResource(R.string.storage_save))
                }
                TextButton(enabled = enabled, onClick = { run { BackupManager.disconnect(context) } }) {
                    Text(stringResource(R.string.storage_disconnect))
                }
            } else {
                Text(stringResource(R.string.storage_warning), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(enabled = enabled, onClick = { run { create.launch("FinancePro.fbp") } }) {
                    Text(stringResource(R.string.storage_create))
                }
                TextButton(enabled = enabled, onClick = { confirm = true }) {
                    Text(stringResource(R.string.storage_restore))
                }
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.storage_restore)) },
        text = { Text(stringResource(R.string.storage_replace)) },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                run {
                    expected = FinanceRepository.get(context).exportBackup().use { it.digest }
                    open.launch(arrayOf("*/*"))
                }
            }) { Text(stringResource(R.string.storage_restore)) }
        },
        dismissButton = {
            TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

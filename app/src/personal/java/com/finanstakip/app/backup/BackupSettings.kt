package com.finanstakip.app.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@Composable
internal fun BackupSettings() {
    val context = LocalContext.current.applicationContext
    val state by BackupManager.status.collectAsState()
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf<BackupResolution?>(null) }
    val last = state.saved.takeIf { it > 0 } ?: BackupManager.lastSaved(context)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.backup_about), style = MaterialTheme.typography.bodySmall)
        if (last > 0) {
            val locale = LocalConfiguration.current.locales[0]
            val moment = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale).format(Date(last))
            Text(stringResource(R.string.backup_last, moment), style = MaterialTheme.typography.bodyMedium)
        }
        val label = when (state.phase) {
            BackupPhase.BUSY -> R.string.backup_busy
            BackupPhase.PENDING -> R.string.backup_pending
            BackupPhase.SIGN_IN -> R.string.backup_login
            BackupPhase.CONFLICT -> R.string.backup_conflict
            BackupPhase.LIMIT -> R.string.backup_limit
            BackupPhase.SAVED -> R.string.backup_saved
            BackupPhase.IDLE -> if (last <= 0) R.string.backup_initial else null
        }
        if (label != null) Text(stringResource(label), style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { scope.launch { if (BackupManager.sync(context) == BackupPhase.PENDING) BackupJobs.schedule(context) } },
            enabled = state.phase != BackupPhase.BUSY) { Text(stringResource(R.string.backup_now)) }
        state.conflict?.let { conflict ->
            if (conflict.remote > 0) TextButton(onClick = { ask = BackupResolution(conflict, BackupChoice.SERVER) }) {
                Text(stringResource(R.string.backup_use_server))
            }
            TextButton(onClick = { ask = BackupResolution(conflict, BackupChoice.PHONE) }) {
                Text(stringResource(R.string.backup_use_phone))
            }
        }
    }
    ask?.let { resolution ->
        val phone = resolution.choice == BackupChoice.PHONE
        val action = if (phone) R.string.backup_use_phone else R.string.backup_use_server
        AlertDialog(onDismissRequest = { ask = null }, title = { Text(stringResource(action)) },
            text = { Text(stringResource(if (phone) R.string.backup_replace_server else R.string.backup_replace_phone)) },
            confirmButton = { TextButton(onClick = {
                ask = null
                scope.launch { BackupManager.sync(context, resolution) }
            }) { Text(stringResource(action)) } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text(stringResource(android.R.string.cancel)) } })
    }
}

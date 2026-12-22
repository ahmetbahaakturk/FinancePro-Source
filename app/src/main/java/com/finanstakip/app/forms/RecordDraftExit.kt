package com.finanstakip.app.forms

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.finanstakip.app.R

internal val RecordAmountSaver = listSaver<DraftAmount, String>(
    save = { listOf(it.text, it.localeTag) },
    restore = { DraftAmount(it[0], it[1]) },
)

@Composable
internal fun recordDraftExit(hasChanges: Boolean, busy: Boolean, onExit: () -> Unit): () -> Unit {
    var confirming by rememberSaveable { mutableStateOf(false) }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.form_discard_title)) },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    confirming = false
                    onExit()
                }) {
                    Text(stringResource(R.string.form_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.form_keep_editing)) }
            },
        )
    }
    return {
        if (!busy) {
            if (hasChanges) confirming = true else onExit()
        }
    }
}

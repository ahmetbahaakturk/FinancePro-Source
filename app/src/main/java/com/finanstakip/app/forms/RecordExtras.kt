package com.finanstakip.app.forms

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.Attachment
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.FinanceRepository
import kotlinx.coroutines.launch

@Composable
internal fun RecordExtras(
    description: String,
    attachments: List<Attachment>,
    repository: FinanceRepository,
    onDescriptionChange: (String) -> Unit,
    onAddFiles: (List<Attachment>) -> Unit,
    onRemoveFile: (Attachment) -> Unit,
    onError: (Int) -> Unit,
    onImporting: (Boolean) -> Unit,
    enabled: Boolean,
    compact: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        importing = true
        onImporting(true)
        scope.launch {
            try {
                val imported = uris.distinct().mapNotNull { repository.importAttachment(it) }
                onAddFiles(imported)
                if (imported.size < uris.distinct().size) onError(R.string.record_files_unavailable)
            } finally {
                importing = false
                onImporting(false)
            }
        }
    }
    val addFiles = { picker.launch(arrayOf("image/*", "application/*", "text/*")) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (compact) {
            CompactRecordNote(description, onDescriptionChange, addFiles, enabled && !importing, importing)
        } else {
            TextField(
                description, onDescriptionChange, R.string.record_description,
                R.string.record_description_placeholder, singleLine = false,
            )
            TextButton(
                onClick = addFiles, enabled = enabled && !importing,
                contentPadding = PaddingValues(horizontal = 4.dp),
            ) {
                AttachmentActionIcon(importing)
                Spacer(Modifier.width(7.dp))
                Text(stringResource(R.string.record_add_files))
            }
        }
        for (attachment in attachments) {
            AttachmentRow(
                attachment,
                onOpen = {
                    if (!repository.openAttachment(attachment)) onError(R.string.record_files_unavailable)
                },
                onRemove = { onRemoveFile(attachment) },
            )
        }
    }
}

@Composable
private fun CompactRecordNote(
    description: String,
    onDescriptionChange: (String) -> Unit,
    addFiles: () -> Unit,
    enabled: Boolean,
    importing: Boolean,
) {
    val attachmentLabel = stringResource(R.string.record_add_files)
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(width = 25.dp, height = 48.dp), contentAlignment = Alignment.Center) {
                FinanceIcon("notes", modifier = Modifier.size(18.dp))
            }
            FormInputControl(
                description, onDescriptionChange, R.string.record_description, Modifier.weight(1f),
                placeholder = stringResource(R.string.record_description_placeholder), singleLine = false, flat = true,
            )
            IconButton(
                onClick = addFiles, enabled = enabled,
                modifier = Modifier.size(48.dp).semantics { contentDescription = attachmentLabel },
            ) { AttachmentActionIcon(importing) }
        }
    }
}

@Composable
private fun AttachmentActionIcon(importing: Boolean) {
    if (importing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
    else FinanceIcon("paperclip", modifier = Modifier.size(18.dp))
}

@Composable
private fun AttachmentRow(attachment: Attachment, onOpen: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FinanceIcon("paperclip")
        TextButton(onClick = onOpen, modifier = Modifier.weight(1f)) { Text(attachment.name) }
        IconButton(onClick = onRemove) {
            FinanceIcon("trash", stringResource(R.string.record_remove_file, attachment.name))
        }
    }
}

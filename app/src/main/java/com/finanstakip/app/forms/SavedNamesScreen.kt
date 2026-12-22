package com.finanstakip.app.forms

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.SavedName
import com.finanstakip.app.core.categoryByKey
import com.finanstakip.app.core.newId
import java.text.Collator
import kotlinx.coroutines.launch

@Composable
fun SavedNamesScreen(state: FinanceState, repository: FinanceRepository, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var editorId by rememberSaveable { mutableStateOf<String?>(null) }
    var status by rememberSaveable { mutableStateOf<Int?>(null) }
    val feedback = remember { SnackbarHostState() }
    val message = status?.let { stringResource(it) }
    LaunchedEffect(message) {
        if (message != null) {
            feedback.showSnackbar(message)
            status = null
        }
    }
    val listState = rememberLazyListState()
    editorId?.let { id ->
        SavedNameEditor(id, state.names, repository, { editorId = null }) { feedbackLabel, savedName ->
            editorId = null
            status = feedbackLabel
            if (savedName != null && !savedName.contains(query.trim(), ignoreCase = true)) {
                query = ""
                listState.requestScrollToItem(0)
            }
        }
        return
    }
    val locale = formLocale()
    val sortedNames = remember(state.names, locale) {
        val collator = Collator.getInstance(locale)
        state.names.sortedWith { first, second -> collator.compare(first.name, second.name) }
    }
    val names = remember(sortedNames, query) {
        sortedNames.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FormHeading(R.string.counterparty_saved_names, onBack, R.string.nav_add) { editorId = newId() }
            if (state.names.isNotEmpty() || query.isNotEmpty()) {
                NameSearch(query) {
                    query = it
                    listState.requestScrollToItem(0)
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f), state = listState,
                contentPadding = PaddingValues(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (names.isEmpty()) item {
                    ListMessage(if (state.names.isEmpty()) R.string.counterparty_empty else R.string.record_no_names_match)
                }
                items(names, key = { it.id }) { entry -> SavedNameCard(entry) { editorId = entry.id } }
            }
        }
        SnackbarHost(feedback, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun NameSearch(query: String, onQuery: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FinanceIcon("search", modifier = Modifier.size(18.dp))
        FormInputControl(
            query, onQuery, R.string.record_search_names, Modifier.weight(1f),
            placeholder = stringResource(R.string.record_search_names), flat = true,
        )
        if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) {
            FinanceIcon("x", stringResource(R.string.records_clear_search), Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SavedNameCard(entry: SavedName, onEdit: () -> Unit) {
    val category = categoryByKey(entry.category)
    val edit = stringResource(R.string.counterparty_edit)
    FormSurface {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClickLabel = edit, onClick = onEdit)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FinanceIcon(category?.icon ?: "users", modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f)) {
                Text(entry.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (category != null) Text(
                    stringResource(category.label), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FinanceIcon("pencil", modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun SavedNameEditor(
    id: String,
    names: List<SavedName>,
    repository: FinanceRepository,
    onDismiss: () -> Unit,
    onComplete: (Int, String?) -> Unit,
) {
    val existing = names.find { it.id == id }
    var name by rememberSaveable(id) { mutableStateOf(existing?.name.orEmpty()) }
    var key by rememberSaveable(id) { mutableStateOf(existing?.category) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val category = categoryByKey(key)
    val nameFocus = remember { FocusRequester() }
    val nameError = error?.takeIf { it == R.string.transaction_party_required || it == R.string.counterparty_duplicate }
    val close = recordDraftExit(name != existing?.name.orEmpty() || key != existing?.category, working, onDismiss)
    BackHandler(onBack = close)
    if (removing && existing != null) {
        FormDialog(
            onDismissRequest = { if (!working) removing = false },
            title = { Text(stringResource(R.string.counterparty_delete)) },
            text = { Text(existing.name) },
            confirmButton = {
                FormAction(R.string.counterparty_delete, primary = true, enabled = !working, onClick = {
                    working = true
                    scope.launch {
                        try {
                            if (repository.deleteName(id)) onComplete(R.string.counterparty_removed, null)
                            else {
                                error = R.string.record_local_save_error
                                removing = false
                            }
                        } finally {
                            working = false
                        }
                    }
                })
            },
            dismissButton = { CancelChoice { if (!working) removing = false } },
        )
        return
    }
    FormLayout(
        if (existing == null) R.string.records_add_contact else R.string.records_edit_contact,
        close, R.string.common_save, working,
        error = error?.takeIf { it == R.string.record_local_save_error },
        onSubmit = {
            val value = key
            error = when {
                name.isBlank() -> R.string.transaction_party_required
                names.any { it.id != id && it.name.equals(name.trim(), ignoreCase = true) } ->
                    R.string.counterparty_duplicate
                value == null -> R.string.counterparty_category_required
                else -> null
            }
            if (error == R.string.counterparty_category_required) picking = true
            else if (error != null) nameFocus.requestFocus()
            else if (value != null && !working) {
                working = true
                scope.launch {
                    try {
                        if (repository.saveName(SavedName(id, name.trim(), value))) {
                            onComplete(R.string.counterparty_saved, name.trim())
                        } else error = R.string.record_local_save_error
                    } finally {
                        working = false
                    }
                }
            }
        },
    ) {
        TextField(
            name, { name = it; error = null }, R.string.counterparty_name,
            focusRequester = nameFocus, fieldError = nameError,
        )
        FieldChoice(
            R.string.common_category, stringResource(category?.label ?: R.string.category_select),
            { picking = true }, icon = category?.icon ?: "dots",
        )
        FormError(error?.takeIf { it == R.string.counterparty_category_required })
        if (existing != null) FormLink(R.string.counterparty_delete) { removing = true }
    }
    if (picking) {
        SavedCategoryPicker(key, {
            key = it
            error = null
            picking = false
        }, { picking = false })
    }
}

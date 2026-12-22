package com.finanstakip.app.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.forms.EntrySelectionSheet
import java.text.Normalizer
import java.util.Locale

@Composable
internal fun InstalledAppsPicker(
    options: List<InstalledApp>,
    locale: Locale,
    saving: Boolean,
    failed: Boolean,
    onClose: () -> Unit,
    onApply: (Set<String>) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val indexed = remember(options, locale) {
        options.map { app -> app to "${app.label} ${app.packageName}".searchable(locale) }
    }
    val duplicateLabels = remember(options) {
        options.groupingBy { it.label }.eachCount().filterValues { it > 1 }.keys
    }
    val matches = remember(indexed, query, locale) {
        val needle = query.trim().searchable(locale)
        indexed.filter { needle in it.second }.map { it.first }
    }
    val available = remember(options) { options.mapTo(hashSetOf()) { it.packageName } }
    val selection = picked.intersect(available)
    EntrySelectionSheet(R.string.bank_apps_choose, onClose, footer = {
        if (failed) Text(stringResource(R.string.record_local_save_error), color = MaterialTheme.colorScheme.error)
        Button(
            shape = MaterialTheme.shapes.small,
            onClick = { onApply(selection) }, enabled = !saving && selection.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.source_apply, selection.size)) }
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.bank_apps_search)) },
                singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                leadingIcon = { FinanceIcon("search", modifier = Modifier.size(20.dp)) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                        FinanceIcon("x", stringResource(R.string.source_clear_query), Modifier.size(18.dp))
                    }
                },
            )
            if (matches.isEmpty()) Text(
                stringResource(R.string.bank_apps_no_match), Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(matches, key = InstalledApp::packageName) { app ->
                    Row(
                        Modifier.fillMaxWidth().toggleable(
                            value = app.packageName in selection, enabled = !saving, role = Role.Checkbox,
                        ) { chosen ->
                            picked = ArrayList(if (chosen) picked + app.packageName else picked - app.packageName)
                        }.heightIn(min = 52.dp).padding(horizontal = 5.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(app)
                        Column(Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.bodyMedium)
                            if (app.label in duplicateLabels) Text(
                                app.packageName, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Checkbox(checked = app.packageName in selection, onCheckedChange = null)
                    }
                }
            }
        }
    }
}

private val combiningMarks = Regex("""\p{M}+""")

private fun String.searchable(locale: Locale): String {
    return Normalizer.normalize(lowercase(locale), Normalizer.Form.NFD)
        .replace(combiningMarks, "").replace('ı', 'i')
}

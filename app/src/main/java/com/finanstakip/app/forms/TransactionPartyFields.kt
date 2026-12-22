package com.finanstakip.app.forms

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.Category
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.SavedName
import com.finanstakip.app.core.categoryByKey

private const val SUGGESTION_LIMIT = 2

@Composable
internal fun PartyAndCategoryFields(
    party: String,
    category: Category?,
    onPartyChange: (String) -> Unit,
    onPartyFocus: (Boolean) -> Unit,
    onCategoryClick: () -> Unit,
    focusRequester: FocusRequester,
    fieldError: Int?,
    suggestions: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
        PairedFormFields(
            R.string.transaction_party_placeholder, R.string.common_category, primaryError = fieldError,
            primarySupporting = suggestions,
            primary = { modifier ->
                FormInputControl(
                    party, onPartyChange, R.string.transaction_party_placeholder, modifier,
                    placeholder = stringResource(R.string.entry_enter_name), flat = true,
                    onFocusChange = onPartyFocus, focusRequester = focusRequester, fieldError = fieldError,
                )
            },
            secondary = { modifier -> EntryCategoryChoice(category, onCategoryClick, modifier) },
        )
    }
}

@Composable
private fun EntryCategoryChoice(category: Category?, onClick: () -> Unit, modifier: Modifier) {
    val value = stringResource(category?.label ?: R.string.common_select)
    val label = stringResource(R.string.common_category)
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
        Row(
            modifier.heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "$label, $value" },
            horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            category?.let { FinanceIcon(it.icon, modifier = Modifier.size(17.dp)) }
            Text(value, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium)
            FinanceIcon("chevron-down", modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
internal fun SavedPartySuggestions(
    names: List<SavedName>,
    party: String,
    category: String?,
    allowedCategories: Set<String>,
    focused: Boolean,
    onSelect: (SavedName) -> Unit,
) {
    val locale = formLocale()
    val query = party.trim()
    if (names.isEmpty()) return
    val matches = remember(names, query, category, allowedCategories, locale, focused) {
        if (!focused || query.isEmpty()) return@remember emptyList()
        names.asSequence()
            .filter { it.name.contains(query, ignoreCase = true) }
            .filterNot {
                it.name.equals(query, ignoreCase = true) &&
                    (it.category == category || it.category !in allowedCategories)
            }
            .sortedWith(
                compareBy<SavedName> { !it.name.startsWith(query, ignoreCase = true) }
                    .thenBy { it.category !in allowedCategories }
                    .thenBy { it.name.lowercase(locale) },
            )
            .take(SUGGESTION_LIMIT)
            .toList()
    }
    if (matches.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.small,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column {
            matches.forEachIndexed { index, entry ->
                if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                SavedPartyRow(entry, allowedCategories, onSelect)
            }
        }
    }
}

@Composable
private fun SavedPartyRow(entry: SavedName, allowedCategories: Set<String>, onSelect: (SavedName) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val category = categoryByKey(entry.category).takeIf { entry.category in allowedCategories }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clickable(role = Role.Button) { onSelect(entry) }.padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(entry.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        category?.let {
            Text(
                stringResource(it.label),
                modifier = Modifier.widthIn(max = 96.dp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

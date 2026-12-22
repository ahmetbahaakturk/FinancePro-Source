package com.finanstakip.app.forms

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.R
import com.finanstakip.app.core.Category
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.SavedName
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.categoriesFor
import com.finanstakip.app.core.categoryByKey
import com.finanstakip.app.core.currencyLabel
import com.finanstakip.app.core.currencySymbol
import com.finanstakip.app.core.entryCurrencyChoices

private data class CurrencyChoice(val code: String, val label: String, val symbol: String)

@Composable
fun CurrencyPicker(
    state: FinanceState,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val codes = remember(state.transactions, state.debts, state.plans, selected) { state.entryCurrencyChoices(selected) }
    CurrencySelectionSheet(codes, selected, onSelect, onDismiss)
}

@Composable
internal fun CurrencySelectionSheet(
    codes: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = formLocale()
    var query by rememberSaveable { mutableStateOf("") }
    val choices = remember(locale, codes) {
        codes.map { CurrencyChoice(it, currencyLabel(it, locale), currencySymbol(it)) }
    }
    val term = query.trim()
    val matches = remember(choices, term) {
        choices.filter { (code, label, symbol) ->
            code.contains(term, ignoreCase = true) || label.contains(term, ignoreCase = true) ||
                symbol.contains(term, ignoreCase = true)
        }
    }
    EntrySelectionSheet(R.string.common_currency, onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (codes.size > 6) PickerSearch(query, R.string.record_search_currency) { query = it }
            if (matches.isEmpty()) Text(stringResource(R.string.record_no_currencies_match))
            LazyColumn(Modifier.heightIn(max = 374.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(matches, key = { it.code }) { (code, label, symbol) ->
                    PickerRow(label, selected = code == selected, symbol = symbol) { onSelect(code) }
                }
            }
        }
    }
}

@Composable
fun CategoryPicker(
    categories: List<Category>,
    selected: String?,
    onSelect: (Category) -> Unit,
    onClear: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    CategoryDialog(onDismiss, onClear?.takeIf { selected != null }) {
        categorySection(categories, selected, onSelect)
    }
}

@Composable
internal fun SavedCategoryPicker(selected: String?, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    CategoryDialog(onDismiss) {
        val choose: (Category) -> Unit = { onSelect(it.key) }
        categorySection(
            categoriesFor(TransactionKind.EXPENSE).filterNot { it.key == "category_other" },
            selected, choose, R.string.transaction_expense,
        )
        categorySection(
            categoriesFor(TransactionKind.INCOME).filterNot { it.key == "category_other" },
            selected, choose, R.string.transaction_income,
        )
        categoryByKey("category_other")?.let { categorySection(listOf(it), selected, choose) }
    }
}

@Composable
private fun CategoryDialog(onDismiss: () -> Unit, onClear: (() -> Unit)? = null, content: LazyGridScope.() -> Unit) {
    EntrySelectionSheet(
        R.string.category_select, onDismiss,
        footer = {
            if (onClear != null) TextButton(onClick = onClear) {
                Text(stringResource(R.string.transaction_list_clear_selection))
            }
        },
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(82.dp),
            modifier = Modifier.heightIn(max = 420.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

private fun LazyGridScope.categorySection(
    categories: List<Category>,
    selected: String?,
    onSelect: (Category) -> Unit,
    @StringRes title: Int? = null,
) {
    if (title != null) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                stringResource(title), Modifier.padding(top = 5.dp),
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            )
        }
    }
    items(categories, key = { it.key }) {
        CategoryTile(it, selected == it.key) { onSelect(it) }
    }
}

@Composable
private fun CategoryTile(category: Category, isSelected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraSmall
    Surface(
        onClick = onClick,
        modifier = Modifier.semantics { selected = isSelected },
        shape = shape,
        color = if (isSelected) colors.surfaceVariant else Color.Transparent,
        contentColor = colors.onSurface,
        border = if (isSelected) BorderStroke(1.dp, colors.outlineVariant) else null,
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 2.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(Modifier.size(36.dp).background(colors.surfaceVariant, shape), contentAlignment = Alignment.Center) {
                FinanceIcon(category.icon, modifier = Modifier.size(23.dp))
            }
            Text(stringResource(category.label), textAlign = TextAlign.Center, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
internal fun PickerRow(
    label: String,
    selected: Boolean = false,
    icon: String? = null,
    symbol: String? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().semantics { this.selected = selected },
        shape = MaterialTheme.shapes.extraSmall,
        color = if (selected) colors.primaryContainer else colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant),
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (symbol != null) Text(symbol, style = MaterialTheme.typography.titleMedium)
            if (icon != null) FinanceIcon(icon, modifier = Modifier.size(17.dp))
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (selected) FinanceIcon("check", modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
internal fun CancelChoice(onDismiss: () -> Unit) = FormAction(R.string.common_cancel, onDismiss)

@Composable
internal fun SavedNamePicker(
    names: List<SavedName>,
    allowedCategories: Set<String>,
    onSelect: (SavedName) -> Unit,
    onDismiss: () -> Unit,
    onManage: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val locale = formLocale()
    val entries = remember(names, query, allowedCategories, locale) {
        names.filter { it.name.contains(query.trim(), ignoreCase = true) }
            .sortedWith(compareBy<SavedName> { it.category !in allowedCategories }.thenBy { it.name.lowercase(locale) })
    }
    EntrySelectionSheet(R.string.counterparty_saved_names, onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PickerSearch(query, R.string.record_search_names) { query = it }
            if (entries.isEmpty()) Text(stringResource(R.string.record_no_names_match))
            LazyColumn(Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(entries, key = { it.id }) { entry ->
                    val category = categoryByKey(entry.category.takeIf { it in allowedCategories })
                    val label = category?.let {
                        stringResource(R.string.counterparty_option, entry.name, stringResource(it.label))
                    } ?: entry.name
                    PickerRow(label, icon = category?.icon) { onSelect(entry) }
                }
                item(key = "manage-contacts", contentType = "action") {
                    TextButton(onClick = onManage) { Text(stringResource(R.string.counterparty_manage)) }
                }
            }
        }
    }
}


@Composable
private fun PickerSearch(query: String, @StringRes label: Int, onChange: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query, onValueChange = onChange, modifier = Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(label)) },
        leadingIcon = { FinanceIcon("search", modifier = Modifier.size(18.dp)) },
        trailingIcon = if (query.isEmpty()) null else ({
            IconButton(onClick = { onChange("") }) { FinanceIcon("x", stringResource(R.string.picker_clear_query)) }
        }),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
    )
}

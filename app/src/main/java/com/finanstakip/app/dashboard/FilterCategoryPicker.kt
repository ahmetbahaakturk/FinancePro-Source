package com.finanstakip.app.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.Category
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.categoriesFor
import com.finanstakip.app.core.categoryByKey

@Composable
internal fun FilterCategoryPicker(initial: Set<String>, onApply: (Set<String>) -> Unit, onClose: () -> Unit) {
    var selectedKeys by rememberSaveable { mutableStateOf(ArrayList(initial)) }
    val selected = selectedKeys.toSet()
    val income = categoriesFor(TransactionKind.INCOME).filterNot { it.key == "category_other" }
    val expense = categoriesFor(TransactionKind.EXPENSE).filterNot { it.key == "category_other" }
    val debt = categoryByKey("category_debt") ?: Category("category_debt", R.string.category_debt, "arrows-exchange")
    val other = categoryByKey("category_other") ?: Category("category_other", R.string.category_other, "dots")
    val all = (income + expense + listOf(debt, other)).map(Category::key).toSet()
    val toggle: (String) -> Unit = { key -> selectedKeys = ArrayList(if (key in selected) selected - key else selected + key) }
    DashboardDialog(
        title = R.string.transaction_list_choose_categories,
        primaryLabel = R.string.transaction_list_apply,
        onDismiss = onClose,
        onPrimary = { onApply(selected) },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { selectedKeys = ArrayList(all) }, enabled = selected != all) {
                Text(stringResource(R.string.transaction_list_select_all))
            }
            TextButton(onClick = { selectedKeys = arrayListOf() }, enabled = selected.isNotEmpty()) {
                Text(stringResource(R.string.transaction_list_clear_selection))
            }
        }
        BoxWithConstraints {
            val columns = (maxWidth / (88.dp * LocalDensity.current.fontScale)).toInt().coerceIn(1, 4)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CategoryGroup(R.string.transaction_income, income, selected, toggle, columns)
                CategoryGroup(R.string.transaction_expense, expense, selected, toggle, columns)
                CategoryGroup(R.string.debt_short, listOf(debt), selected, toggle, columns)
                CategoryGroup(null, listOf(other), selected, toggle, columns)
            }
        }
    }
}

@Composable
private fun CategoryGroup(
    title: Int?,
    categories: List<Category>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    columns: Int,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 12.dp)) {
        if (title != null) Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
        categories.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { category ->
                    CategoryTile(category, category.key in selected, Modifier.weight(1f)) { onToggle(category.key) }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CategoryTile(category: Category, checked: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .heightIn(min = 60.dp)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
                .padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                FinanceIcon(category.icon, modifier = Modifier.size(20.dp))
                if (checked) FinanceIcon("check", modifier = Modifier.align(Alignment.CenterEnd).size(15.dp))
            }
            Text(stringResource(category.label), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
        }
    }
}

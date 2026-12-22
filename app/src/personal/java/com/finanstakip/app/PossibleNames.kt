package com.finanstakip.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.PossibleMerchant
import com.finanstakip.app.core.categoryByKey
import com.finanstakip.app.core.possibleMerchants
import com.finanstakip.app.forms.FormHeading
import com.finanstakip.app.forms.ListMessage

@Composable
internal fun EditionPossibleNamesShortcut(state: FinanceState, onOpen: () -> Unit) {
    val candidates = remember(state.transactions, state.names) { state.possibleMerchants() }
    if (candidates.isNotEmpty()) {
        MerchantRow(
            stringResource(R.string.merchant_review_title), stringResource(R.string.merchant_review_pending, candidates.size),
            "sparkles", onOpen, Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
internal fun EditionPossibleNames(state: FinanceState, repository: FinanceRepository, onBack: () -> Unit) {
    val candidates = remember(state.transactions, state.names) { state.possibleMerchants() }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FormHeading(R.string.merchant_review_title, onBack)
        if (candidates.isEmpty()) ListMessage(R.string.merchant_review_empty)
        else LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(candidates, key = { it.listKey }) { name ->
                MerchantRow(name.alias, stringResource(R.string.merchant_review_rows, stringResource(name.id.kind.label), name.count),
                    categoryByKey(name.category)?.icon ?: "list-details", { selected = name.listKey })
            }
        }
    }
    candidates.find { it.listKey == selected }?.let { name ->
        MerchantMatchEditor(name, repository) { selected = null }
    }
}

private val PossibleMerchant.listKey: String get() = id.kind.name + "/" + id.key

@Composable
private fun MerchantRow(title: String, detail: String, icon: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceContainer) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = { Text(detail) },
            leadingContent = { FinanceIcon(icon, modifier = Modifier.size(23.dp)) },
            trailingContent = {
                val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                FinanceIcon(if (rtl) "chevron-left" else "chevron-right", modifier = Modifier.size(18.dp))
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

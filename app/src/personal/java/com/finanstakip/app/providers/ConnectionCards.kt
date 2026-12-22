package com.finanstakip.app.providers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.currentFinanceLocale

@Composable
internal fun SavedConnection(provider: Provider, model: Choice, onModels: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = MaterialTheme.shapes.small, color = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer) {
                    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                        FinanceIcon("shield-check", modifier = Modifier.size(24.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(provider.choice.name, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.ai_saved_in_use), color = colors.primary,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            Text(model.name, style = MaterialTheme.typography.titleMedium)
            PriceLabel(model.id)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                FinanceIcon("key", modifier = Modifier.size(16.dp))
                Text(stringResource(R.string.ai_connect_key), style = MaterialTheme.typography.bodySmall)
                Text("•••• ••••", Modifier.clearAndSetSemantics {}, color = colors.onSurfaceVariant)
            }
            FilledTonalButton(onClick = onModels, modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small) {
                Text(stringResource(R.string.ai_change_model))
            }
        }
    }
}

@Composable
private fun PriceLabel(id: String) {
    val price = estimatedModelPrice(id, currentFinanceLocale())
    Text(if (price == null) stringResource(R.string.ai_price_unknown)
        else stringResource(R.string.ai_price_100, price),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun ModelCards(provider: Provider, selected: String, enabled: Boolean, choose: (Choice) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        provider.models.forEach { model ->
            val active = model.id == selected
            val colors = MaterialTheme.colorScheme
            Surface(shape = MaterialTheme.shapes.small,
                color = if (active) colors.secondaryContainer else colors.surfaceContainerHigh,
                border = BorderStroke(1.dp, if (active) colors.primary else colors.outlineVariant)) {
                Row(Modifier.fillMaxWidth().selectable(active, enabled, Role.RadioButton) { choose(model) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(model.name, style = MaterialTheme.typography.titleSmall)
                        PriceLabel(model.id)
                    }
                    RadioButton(selected = active, onClick = null, enabled = enabled)
                }
            }
        }
    }
    Text(stringResource(R.string.ai_price_basis), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun ProviderTiles(catalog: List<Provider>, choose: (Provider) -> Unit) {
    catalog.forEach { provider ->
        Surface(onClick = { choose(provider) }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FinanceIcon("sparkles", modifier = Modifier.size(20.dp))
                Text(provider.choice.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                FinanceIcon("chevron-right", modifier = Modifier.size(16.dp))
            }
        }
    }
}

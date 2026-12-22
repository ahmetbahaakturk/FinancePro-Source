package com.finanstakip.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finanstakip.app.core.BudgetCurrency
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.currencyLabel
import com.finanstakip.app.core.currencySymbol
import com.finanstakip.app.core.currentFinanceLocale
import com.finanstakip.app.forms.CurrencySelectionSheet
import com.finanstakip.app.ui.theme.LocalPrimaryActionColor

@Composable
internal fun FinanceHeader(
    demoMode: Boolean,
    currency: BudgetCurrency,
    showCurrency: Boolean,
    dark: Boolean,
    menuEnabled: Boolean,
    onOpenMenu: () -> Unit,
    onExitSample: () -> Unit,
    onTheme: () -> Unit,
    onCurrency: (String) -> Unit,
) {
    val (codes, selected) = currency
    var currencyPicker by rememberSaveable { mutableStateOf(false) }
    val locale = currentFinanceLocale()
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.background) {
        Column(Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                val menuLabel = stringResource(R.string.nav_open_menu)
                Box(
                    Modifier.size(48.dp).clip(MaterialTheme.shapes.small)
                        .testTag("finance-open-menu")
                        .clickable(enabled = menuEnabled, role = Role.Button, onClick = onOpenMenu)
                        .semantics { contentDescription = menuLabel },
                    contentAlignment = Alignment.Center,
                ) { BrandMark() }
                val exitLabel = stringResource(R.string.sample_exit_action)
                val brandModifier = if (demoMode) Modifier.clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClickLabel = exitLabel, onClick = onExitSample)
                else Modifier
                Column(Modifier.weight(1f).then(brandModifier).heightIn(min = 48.dp),
                    verticalArrangement = Arrangement.Center) {
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (demoMode) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.common_sample_data), style = MaterialTheme.typography.labelSmall,
                                color = colors.primary)
                            FinanceIcon("x", modifier = Modifier.size(12.dp))
                        }
                    }
                }
                val themeLabel = stringResource(if (dark) R.string.theme_switch_light else R.string.theme_switch_dark)
                Box(
                    Modifier.size(48.dp).clip(MaterialTheme.shapes.extraSmall)
                        .clickable(role = Role.Button, onClick = onTheme)
                        .semantics { contentDescription = themeLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                        FinanceIcon(if (dark) "sun" else "moon", modifier = Modifier.size(19.dp))
                    }
                }
                if (showCurrency && codes.isNotEmpty()) {
                    val symbol = currencySymbol(selected)
                    val label = stringResource(R.string.common_currency) + " · " + currencyLabel(selected, locale)
                    CurrencyHeaderButton(
                        text = if (codes.count { currencySymbol(it) == symbol } == 1) symbol else selected,
                        label = label,
                        onClick = if (codes.size > 1) ({ currencyPicker = true }) else null,
                    )
                }
            }
        }
    }
    if (currencyPicker && codes.size > 1 && showCurrency) {
        CurrencySelectionSheet(codes, selected, onSelect = {
            currencyPicker = false
            onCurrency(it)
        }, onDismiss = { currencyPicker = false })
    }
}

@Composable
private fun BrandMark() {
    Box(
        Modifier.size(32.dp).clip(MaterialTheme.shapes.small).background(LocalPrimaryActionColor.current),
        contentAlignment = Alignment.Center,
    ) {
        Text("F", Modifier.clearAndSetSemantics { }, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun SampleBudgetStrip() {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().background(colors.surfaceContainerLow)
            .windowInsetsPadding(WindowInsets.statusBars).padding(horizontal = 16.dp, vertical = 3.dp),
    ) {
        Text(stringResource(R.string.common_sample_data), color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun CurrencyHeaderButton(text: String, label: String, onClick: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.sizeIn(minWidth = 56.dp, minHeight = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics { contentDescription = label }
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = colors.primary)
        if (onClick != null) FinanceIcon("chevron-down", modifier = Modifier.size(14.dp))
    }
}

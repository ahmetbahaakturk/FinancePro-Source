package com.finanstakip.app.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun DashboardHeading(isHistory: Boolean) {
    Text(
        stringResource(if (isHistory) R.string.nav_transactions else R.string.dashboard_overview),
        Modifier.fillMaxWidth().semantics { heading() },
        style = MaterialTheme.typography.headlineSmall,
    )
}

@Composable
internal fun FirstTransactionCard(onAdd: () -> Unit, onOpenSample: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        shape = MaterialTheme.shapes.large,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(44.dp).background(colors.primaryContainer, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center) {
                FinanceIcon("wallet", modifier = Modifier.size(24.dp))
            }
            Text(stringResource(R.string.dashboard_first_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.dashboard_first_body), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DashboardButton(stringResource(R.string.transaction_add), onAdd, primary = true, icon = "plus")
                if (onOpenSample != null) TextButton(onClick = onOpenSample) {
                    Text(stringResource(R.string.sample_explore))
                }
            }
        }
    }
}

@Composable
internal fun HistorySearch(query: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.dashboard_search)) },
        placeholder = { Text(stringResource(R.string.dashboard_search_hint)) },
        leadingIcon = { FinanceIcon("search", modifier = Modifier.size(20.dp)) },
        trailingIcon = if (query.isEmpty()) null else {
            { IconButton(onClick = { onChange("") }) {
                FinanceIcon("x", stringResource(R.string.dashboard_clear_search), Modifier.size(18.dp))
            } }
        },
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = MaterialTheme.shapes.medium,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
}

@Composable
internal fun NotificationShortcut(count: Int, locale: Locale, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(34.dp).background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.shapes.extraSmall,
                ),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides MaterialTheme.colorScheme.primary,
                ) { FinanceIcon("bell", modifier = Modifier.size(19.dp)) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(R.string.notice_bank_title), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                val number = NumberFormat.getIntegerInstance(locale).format(count)
                val subtitle = when (count) {
                    0 -> stringResource(R.string.notice_empty)
                    1 -> stringResource(R.string.notice_home_one, number)
                    else -> stringResource(R.string.notice_home_many, number)
                }
                Text(subtitle, fontSize = 13.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "chevron-left" else "chevron-right"
            FinanceIcon(forward, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun DashboardAdPreview() {
    Column(Modifier.padding(top = 8.dp)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 31.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.ad_banner_preview),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
internal fun DashboardShortcuts(onDebts: () -> Unit, onRecurring: () -> Unit, onNames: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            DashboardShortcut(R.string.dashboard_debts, "arrows-exchange", onDebts, Modifier.weight(1f))
            ShortcutDivider()
            DashboardShortcut(R.string.dashboard_recurring_short, "repeat", onRecurring, Modifier.weight(1f))
            ShortcutDivider()
            DashboardShortcut(R.string.dashboard_people, "users", onNames, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ShortcutDivider() {
    Box(Modifier.fillMaxHeight().width(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
}

@Composable
private fun DashboardShortcut(label: Int, icon: String, onClick: () -> Unit, modifier: Modifier) {
    val accessibleLabel = stringResource(when (label) {
        R.string.dashboard_debts -> R.string.debt_title
        R.string.dashboard_recurring_short -> R.string.recurring_title
        else -> R.string.counterparty_saved_names
    })
    Column(
        modifier.fillMaxHeight()
            .clip(MaterialTheme.shapes.extraSmall)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = accessibleLabel }
            .heightIn(min = 64.dp).padding(horizontal = 5.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
            ) { FinanceIcon(icon, modifier = Modifier.size(20.dp)) }
        }
        Text(
            stringResource(label),
            textAlign = TextAlign.Center,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

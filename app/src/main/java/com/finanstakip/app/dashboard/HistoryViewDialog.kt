package com.finanstakip.app.dashboard

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.Preferences
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun HistoryViewDialog(
    preferences: Preferences,
    locale: Locale,
    preview: Transaction?,
    onApply: (Preferences) -> Unit,
    onDismiss: () -> Unit,
) {
    var icons by rememberSaveable { mutableStateOf(preferences.showIcons) }
    var details by rememberSaveable { mutableStateOf(preferences.showDetails) }
    var date by rememberSaveable { mutableStateOf(preferences.showDate) }
    var size by rememberSaveable { mutableStateOf(preferences.fontScale) }
    val draft = preferences.copy(showIcons = icons, showDetails = details, showDate = date, fontScale = size)
    DashboardDialog(
        title = R.string.transaction_list_view,
        primaryLabel = R.string.transaction_list_apply,
        onDismiss = onDismiss,
        onPrimary = { onApply(draft) },
    ) {
        if (preview != null) {
            Text(stringResource(R.string.dashboard_preview), style = MaterialTheme.typography.titleSmall)
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.medium) {
                TransactionRow(preview, draft, locale)
            }
        }
        ViewSwitch(R.string.transaction_list_show_icons, icons) { icons = it }
        ViewSwitch(R.string.transaction_list_show_details, details) { details = it }
        ViewSwitch(R.string.transaction_list_show_date, date) { date = it }
        FontSizeOptions(size, locale) { size = it }
    }
}

@Composable
private fun ViewSwitch(label: Int, selected: Boolean, onChange: (Boolean) -> Unit) {
    val title = stringResource(label)
    Row(Modifier.fillMaxWidth().toggleable(selected, role = Role.Switch, onValueChange = onChange)
        .heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = selected, onCheckedChange = null)
    }
}

@Composable
private fun FontSizeOptions(fontScale: Float, locale: Locale, onChange: (Float) -> Unit) {
    val title = stringResource(R.string.transaction_list_font_size)
    val decrease = stringResource(R.string.transaction_list_font_decrease)
    val increase = stringResource(R.string.transaction_list_font_increase)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(NumberFormat.getPercentInstance(locale).format(fontScale))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = { onChange(stepFont(fontScale - .1f)) },
            enabled = fontScale > .8f,
            modifier = Modifier.semantics { contentDescription = decrease },
        ) { Text("−") }
        Slider(
            value = fontScale.coerceIn(.8f, 1.4f),
            onValueChange = { onChange(stepFont(it)) },
            valueRange = .8f..1.4f,
            steps = 5,
            modifier = Modifier.weight(1f).semantics { contentDescription = title },
        )
        TextButton(
            onClick = { onChange(stepFont(fontScale + .1f)) },
            enabled = fontScale < 1.4f,
            modifier = Modifier.semantics { contentDescription = increase },
        ) { Text("+") }
    }
}

private fun stepFont(value: Float): Float = (value * 10).roundToInt().coerceIn(8, 14) / 10f

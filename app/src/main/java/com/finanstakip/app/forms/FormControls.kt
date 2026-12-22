package com.finanstakip.app.forms

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.ui.theme.LocalPrimaryActionColor

internal enum class FormTone { Neutral, Expense, Income, Receivable, Payable }

private val formControlText = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 17.sp)

@Composable
internal fun FormSurface(
    modifier: Modifier = Modifier.fillMaxWidth(),
    color: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        color = color,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.extraSmall,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) { Column(content = content) }
}

@Composable
internal fun FormAction(
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    minHeight: Dp = 52.dp,
    busy: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val background = if (enabled && primary) LocalPrimaryActionColor.current else colors.surfaceVariant
    val ink = when {
        !enabled -> colors.onSurfaceVariant
        primary -> Color.White
        else -> colors.onSurface
    }
    Surface(
        onClick = onClick, modifier = modifier, enabled = enabled, shape = MaterialTheme.shapes.extraSmall,
        color = background, contentColor = ink,
    ) {
        Row(
            Modifier.heightIn(min = minHeight).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = ink)
            Text(stringResource(label), style = formControlText, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun FieldChoice(
    @StringRes label: Int,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    icon: String? = null,
    showLabel: Boolean = true,
    minHeight: Dp = 52.dp,
) {
    FormChoiceControl(label, value, onClick, modifier, icon, showLabel, minHeight)
}

@Composable
internal fun FormChoiceControl(
    @StringRes label: Int,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: String? = null,
    showLabel: Boolean = false,
    minHeight: Dp = PairedControlHeight,
) {
    val colors = MaterialTheme.colorScheme
    val name = stringResource(label)
    val selectionLabel = if (value.isEmpty()) name else "$name, $value"
    Surface(
        onClick = onClick,
        modifier = modifier.semantics {
            if (!showLabel) contentDescription = selectionLabel
        },
        shape = MaterialTheme.shapes.extraSmall,
        color = colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        FieldChoiceContent(label, value, icon, showLabel, minHeight)
    }
}

@Composable
private fun FieldChoiceContent(
    @StringRes label: Int,
    value: String,
    icon: String?,
    showLabel: Boolean,
    minHeight: Dp,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.heightIn(min = minHeight).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(
                Modifier.size(28.dp).background(colors.surfaceVariant, MaterialTheme.shapes.extraSmall),
                contentAlignment = Alignment.Center,
            ) { FinanceIcon(icon, modifier = Modifier.size(17.dp)) }
        }
        Column(Modifier.weight(1f)) {
            if (showLabel && value.isNotEmpty()) {
                Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            Text(value.ifEmpty { stringResource(label) }, style = formControlText)
        }
        val chevron = if (LocalLayoutDirection.current == LayoutDirection.Rtl) "chevron-left" else "chevron-right"
        FinanceIcon(chevron, modifier = Modifier.size(16.dp))
    }
}

@Composable
internal fun ToggleChoices(
    choices: List<Int>,
    selected: Int,
    tones: List<FormTone> = emptyList(),
    indicators: List<String> = emptyList(),
    onChange: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        for ((index, label) in choices.withIndex()) {
            ToggleChoice(
                label, index == selected, tones.getOrElse(index) { FormTone.Neutral },
                indicators.getOrNull(index), Modifier.weight(1f),
            ) { onChange(index) }
        }
    }
}

@Composable
private fun ToggleChoice(
    @StringRes label: Int,
    selected: Boolean,
    tone: FormTone,
    indicator: String?,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val ink = tone.ink()
    val shape = MaterialTheme.shapes.extraSmall
    val background = when {
        selected && tone == FormTone.Neutral -> colors.primaryContainer
        selected -> tone.fill()
        indicator != null -> colors.background
        else -> colors.surfaceVariant
    }
    Row(
        modifier.heightIn(min = 48.dp).fillMaxHeight().clip(shape).background(background, shape)
            .border(1.dp, if (selected) ink else Color.Transparent, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (indicator != null) FinanceIcon(indicator, modifier = Modifier.size(17.dp))
        Text(
            stringResource(label), style = formControlText, textAlign = TextAlign.Center,
            color = if (selected || indicator != null) ink else colors.onSurface,
        )
    }
}

@Composable
internal fun FormTone.ink(): Color {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    return when (this) {
        FormTone.Neutral -> colors.primary
        FormTone.Expense -> colors.error
        FormTone.Income -> colors.tertiary
        FormTone.Receivable -> if (dark) Color(0xFFB7CCE4) else Color(0xFF365D87)
        FormTone.Payable -> if (dark) Color(0xFFE1C8A4) else Color(0xFF775219)
    }
}

@Composable
internal fun FormLabel(@StringRes label: Int) {
    Text(stringResource(label), style = formControlText)
}


@Composable
internal fun FormTone.fill(): Color {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    return when (this) {
        FormTone.Neutral -> colors.primaryContainer
        FormTone.Expense -> colors.errorContainer
        FormTone.Income -> colors.tertiaryContainer
        FormTone.Receivable -> if (dark) Color(0xFF394756) else Color(0xFFEDF2F7)
        FormTone.Payable -> if (dark) Color(0xFF4A4137) else Color(0xFFF7F2E8)
    }
}

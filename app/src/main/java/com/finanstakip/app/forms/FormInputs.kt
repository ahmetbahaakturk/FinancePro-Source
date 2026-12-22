package com.finanstakip.app.forms

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart

@Composable
internal fun TextField(
    value: String,
    onChange: (String) -> Unit,
    @StringRes label: Int,
    @StringRes placeholder: Int? = null,
    singleLine: Boolean = true,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onFocusChange: ((Boolean) -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    @StringRes fieldError: Int? = null,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        FormLabel(label)
        FormInputControl(
            value, onChange, label, placeholder = placeholder?.let { stringResource(it) },
            singleLine = singleLine, onFocusChange = onFocusChange, focusRequester = focusRequester,
            fieldError = fieldError,
        )
        FormError(fieldError)
    }
}

@Composable
internal fun FormInputControl(
    value: String,
    onChange: (String) -> Unit,
    @StringRes label: Int,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    prominent: Boolean = false,
    onFocusChange: ((Boolean) -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    onNext: (() -> Unit)? = null,
    @StringRes fieldError: Int? = null,
    flat: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val heroAmount = prominent && flat
    val typography = MaterialTheme.typography
    val inputStyle = when {
        heroAmount -> typography.displayMedium.copy(
            fontSize = 42.sp, lineHeight = 50.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum",
        )
        prominent -> typography.bodyLarge.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
        else -> typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal)
    }.copy(color = colors.onSurface)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var inputHeight by remember { mutableIntStateOf(0) }
    val focusViewport = rememberInputViewport(focused, inputHeight)
    val fieldLabel = stringResource(label)
    val errorMessage = fieldError?.let { stringResource(it) }
    val shape = MaterialTheme.shapes.extraSmall
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { onFocusChange?.invoke(it.isFocused) }
            .onSizeChanged { inputHeight = it.height }
            .bringIntoViewRequester(focusViewport)
            .semantics {
                contentDescription = fieldLabel
                if (errorMessage != null) error(errorMessage)
            },
        textStyle = inputStyle,
        singleLine = singleLine,
        maxLines = if (singleLine) 1 else 4,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = when {
                onNext != null -> ImeAction.Next
                singleLine -> ImeAction.Done
                else -> ImeAction.Default
            },
        ),
        keyboardActions = KeyboardActions(onNext = onNext?.let { next -> { next() } }),
        cursorBrush = SolidColor(colors.primary),
        interactionSource = interaction,
        decorationBox = { innerField ->
            val minHeight = if (singleLine) PairedControlHeight else 64.dp
            val outline = when {
                fieldError != null -> colors.error
                focused -> colors.primary
                else -> colors.outlineVariant
            }
            val decoration = if (flat) {
                Modifier.fillMaxWidth().heightIn(min = 48.dp).drawBehind {
                    if (focused || fieldError != null) {
                        val thickness = 2.dp.toPx()
                        val y = size.height - thickness / 2
                        drawLine(outline, Offset(0f, y), Offset(size.width, y), strokeWidth = thickness)
                    }
                }.padding(vertical = 6.dp)
            } else {
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .background(colors.surface, shape)
                    .border(if (focused) 2.dp else 1.dp, outline, shape)
                    .padding(horizontal = 10.dp, vertical = 9.dp)
            }
            Box(
                decoration,
                contentAlignment = if (singleLine || flat) Alignment.CenterStart else Alignment.TopStart,
            ) {
                if (value.isEmpty() && !placeholder.isNullOrEmpty()) {
                    val placeholderColor = if (heroAmount) colors.onSurface else colors.onSurfaceVariant
                    Text(placeholder, style = inputStyle.copy(color = placeholderColor), maxLines = 1)
                }
                innerField()
            }
        },
    )
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberInputViewport(focused: Boolean, inputHeight: Int): BringIntoViewRequester {
    val requester = remember { BringIntoViewRequester() }
    val ime = WindowInsets.ime
    val target = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    LaunchedEffect(focused, ime, target, density, inputHeight) {
        if (!focused) return@LaunchedEffect
        // Reveal on focus or field growth, then recheck after the keyboard reaches its final height.
        snapshotFlow { ime.getBottom(density).takeIf { it == target.getBottom(density) } }
            .onStart { emit(ime.getBottom(density)) }
            .filterNotNull()
            .distinctUntilChanged()
            .collectLatest {
                withFrameNanos { }
                requester.bringIntoView()
            }
    }
    return requester
}

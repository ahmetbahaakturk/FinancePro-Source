package com.finanstakip.app.forms

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

internal val PairedControlHeight = 54.dp
private val ColumnGap = 12.dp
private val LabelGap = 5.dp
private const val PrimaryWeight = 0.6f
private const val SecondaryWeight = 0.4f

@Composable
internal fun PairedFormFields(
    @StringRes primaryLabel: Int,
    @StringRes secondaryLabel: Int,
    @StringRes primaryError: Int? = null,
    primarySupporting: (@Composable () -> Unit)? = null,
    primary: @Composable (Modifier) -> Unit,
    secondary: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val secondaryWidth = (maxWidth - ColumnGap) * SecondaryWeight
        if (secondaryWidth < 112.dp * LocalDensity.current.fontScale) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(LabelGap)) {
                    PairLabel(primaryLabel)
                    primary(Modifier.fillMaxWidth())
                    FormError(primaryError)
                    primarySupporting?.invoke()
                }
                Column(verticalArrangement = Arrangement.spacedBy(LabelGap)) {
                    PairLabel(secondaryLabel)
                    secondary(Modifier.fillMaxWidth())
                }
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LabelGap)) {
                // Separate label and control rows so a wrapping translation cannot stagger the inputs.
                Row(horizontalArrangement = Arrangement.spacedBy(ColumnGap), verticalAlignment = Alignment.Bottom) {
                    PairLabel(primaryLabel, Modifier.weight(PrimaryWeight))
                    PairLabel(secondaryLabel, Modifier.weight(SecondaryWeight))
                }
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(ColumnGap)) {
                    primary(Modifier.weight(PrimaryWeight).fillMaxHeight())
                    secondary(Modifier.weight(SecondaryWeight).fillMaxHeight())
                }
                FormError(primaryError)
                primarySupporting?.invoke()
            }
        }
    }
}

@Composable
private fun PairLabel(@StringRes label: Int, modifier: Modifier = Modifier) {
    // Both interactive controls announce their own label and value to accessibility services.
    Box(modifier.clearAndSetSemantics { }) { FormLabel(label) }
}

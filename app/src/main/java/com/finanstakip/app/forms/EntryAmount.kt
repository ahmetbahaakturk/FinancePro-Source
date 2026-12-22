package com.finanstakip.app.forms

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.FinanceIcon
import com.finanstakip.app.core.amountInput
import com.finanstakip.app.core.currencySymbol

@Composable
internal fun EntryAmount(
    amount: String,
    currency: String,
    @StringRes label: Int,
    onAmount: (String) -> Unit,
    onCurrency: () -> Unit,
    @StringRes hint: Int? = null,
    focusRequester: FocusRequester? = null,
    onNext: (() -> Unit)? = null,
    @StringRes fieldError: Int? = null,
) {
    val colors = MaterialTheme.colorScheme
    val amountField: @Composable (Modifier) -> Unit = { modifier ->
        FormInputControl(
            amount, onAmount, label, modifier,
            placeholder = amountInput(0, currency, formLocale()), keyboardType = KeyboardType.Decimal,
            prominent = true, focusRequester = focusRequester, onNext = onNext, fieldError = fieldError, flat = true,
        )
    }
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(label), Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 200.dp * LocalDensity.current.fontScale) {
                Column {
                    amountField(Modifier.fillMaxWidth())
                    CurrencyAction(currency, onCurrency)
                }
            } else {
                Row(
                    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    amountField(Modifier.weight(1f))
                    CurrencyAction(currency, onCurrency)
                }
            }
        }
        FormError(fieldError)
        if (hint != null) {
            Text(stringResource(hint), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
        HorizontalDivider(Modifier.padding(top = 8.dp), color = colors.outlineVariant)
    }
}

@Composable
private fun CurrencyAction(currency: String, onClick: () -> Unit) {
    val symbol = currencySymbol(currency)
    val value = if (symbol == currency) currency else "$symbol $currency"
    val label = stringResource(R.string.common_currency)
    val shape = MaterialTheme.shapes.medium
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.heightIn(min = 48.dp).clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "$label, $value" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.background(colors.surfaceVariant, shape).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(value, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            FinanceIcon("chevron-down", modifier = Modifier.size(14.dp))
        }
    }
}

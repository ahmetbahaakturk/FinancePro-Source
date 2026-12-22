package com.finanstakip.app.forms

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.finanstakip.app.R
import com.finanstakip.app.core.amountInput
import com.finanstakip.app.core.currencySymbol

@Composable
internal fun AmountCurrencyPanel(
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
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PairedFormFields(
            label, R.string.common_currency, primaryError = fieldError,
            primary = { modifier ->
                FormInputControl(
                    amount, onAmount, label, modifier,
                    placeholder = amountInput(0, currency, formLocale()), keyboardType = KeyboardType.Decimal,
                    prominent = true, focusRequester = focusRequester, onNext = onNext, fieldError = fieldError,
                )
            },
            secondary = { modifier ->
                val symbol = currencySymbol(currency)
                FormChoiceControl(
                    R.string.common_currency, if (symbol == currency) currency else "$symbol  $currency",
                    onCurrency, modifier,
                )
            },
        )
        if (hint != null) {
            Text(
                stringResource(hint), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

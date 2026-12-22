package com.finanstakip.app.dashboard

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.finanstakip.app.R
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.formatMoney
import java.math.BigInteger
import java.util.Locale

@Composable
internal fun ChartHeading(title: Int) {
    Text(stringResource(title), fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun flowColor(income: Boolean): Color {
    val colors = MaterialTheme.colorScheme
    return if (income) colors.tertiary else colors.error
}

@Composable
internal fun ChartNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp,
        lineHeight = 14.sp,
    )
}

@Composable
internal fun ChartAmount(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(
        text,
        modifier.padding(top = 5.dp),
        color = color,
        fontSize = 28.sp,
        lineHeight = 33.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

internal fun Transaction.effectiveCategory(): String = when (kind) {
    TransactionKind.DEBT_PAID, TransactionKind.DEBT_RECEIVED -> "category_debt"
    else -> category ?: "category_other"
}

internal fun signedAmount(amount: BigInteger, currency: String, locale: Locale): String {
    val formatted = formatMoney(amount, currency, locale)
    return if (amount.signum() > 0) "+$formatted" else formatted
}

internal fun signedAmount(amount: Long, currency: String, locale: Locale): String =
    signedAmount(BigInteger.valueOf(amount), currency, locale)

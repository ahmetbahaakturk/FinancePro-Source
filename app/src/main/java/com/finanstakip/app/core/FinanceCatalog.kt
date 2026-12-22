package com.finanstakip.app.core

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import com.finanstakip.app.R
import java.math.BigDecimal
import java.math.BigInteger
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.ZoneId
import java.util.Currency
import java.util.Locale

data class Category(val key: String, val label: Int, val icon: String)

private val debtCategory = Category("category_debt", R.string.category_debt, "arrows-exchange")
private val categories = (expenseCategories + incomeCategories + debtCategory).associateBy { it.key }
val supportedCurrencies: List<String> = currencyCatalog.keys.sorted()

fun categoriesFor(kind: TransactionKind): List<Category> = when (kind) {
    TransactionKind.EXPENSE -> expenseCategories
    TransactionKind.INCOME -> incomeCategories
    else -> listOf(debtCategory)
}

fun categoryByKey(key: String?): Category? = categories[key]

fun currencyLabel(code: String, locale: Locale): String {
    val label = findCurrency(code)?.getDisplayName(locale) ?: currencyCatalog[code]?.englishName
    return if (label == null || label == code) code else "$label · $code"
}

fun currencySymbol(code: String): String = findCurrency(code)?.getSymbol(symbolLocale(code)) ?: code

fun amountInput(amount: Long, currency: String, locale: Locale): String {
    val digits = fractionDigits(currency)
    return NumberFormat.getNumberInstance(locale).apply {
        isGroupingUsed = false
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(BigDecimal.valueOf(amount, digits))
}

fun formatMoney(amount: Long, currency: String, locale: Locale): String =
    formatMoney(BigInteger.valueOf(amount), currency, locale)

// NumberFormat is mutable. Keep only the active display format on each calling thread.
private val lastMoneyFormat = ThreadLocal<MoneyFormat>()

fun formatMoney(amount: BigInteger, currency: String, locale: Locale): String {
    val symbols = symbolLocale(currency)
    val previous = lastMoneyFormat.get()
    val format = previous?.takeIf { it.code == currency && it.locale == locale && it.symbolLocale == symbols }
        ?: MoneyFormat(currency, locale, symbols).also(lastMoneyFormat::set)
    return format.format(amount)
}

private class MoneyFormat(val code: String, val locale: Locale, val symbolLocale: Locale) {
    private val digits = fractionDigits(code)
    private val unit = findCurrency(code)
    private val formatter = if (unit == null) {
        NumberFormat.getNumberInstance(locale).apply { isGroupingUsed = false }
    } else {
        NumberFormat.getCurrencyInstance(locale).apply {
            currency = unit
            if (this is DecimalFormat) {
                decimalFormatSymbols = decimalFormatSymbols.apply { currencySymbol = unit.getSymbol(symbolLocale) }
            }
        }
    }.apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }

    fun format(amount: BigInteger): String {
        val value = formatter.format(BigDecimal(amount, digits))
        return if (unit == null) "$value $code" else value
    }
}

fun parseAmount(text: String, currency: String, locale: Locale): Long? {
    val digits = fractionDigits(currency)
    val symbols = DecimalFormatSymbols.getInstance(locale)
    val compact = text.trim().map { character ->
        character.digitToIntOrNull()?.let { '0' + it }
            ?: if (character.isSpaceChar() && symbols.groupingSeparator.isSpaceChar()) {
                symbols.groupingSeparator
            } else character
    }.joinToString("")
    val normalized = normalizeAmount(compact, symbols) ?: return null
    val number = normalized.toBigDecimalOrNull() ?: return null
    if (number.scale() > digits) return null
    return runCatching { number.movePointRight(digits).longValueExact() }.getOrNull()
}

private fun normalizeAmount(text: String, symbols: DecimalFormatSymbols): String? {
    val group = Regex.escape(symbols.groupingSeparator.toString())
    val decimal = Regex.escape(symbols.decimalSeparator.toString())
    val whole = "(?:[0-9]+|[0-9]{1,3}(?:${group}[0-9]{3})+)"
    if (text.matches(Regex("$whole(?:${decimal}[0-9]+)?"))) {
        return text.replace(symbols.groupingSeparator.toString(), "").replace(symbols.decimalSeparator, '.')
    }
    // Some keyboards emit a dot even when the device language displays a decimal comma.
    return text.takeIf { symbols.decimalSeparator != '.' && it.matches(Regex("[0-9]+\\.[0-9]+")) }
}

private fun Char.isSpaceChar(): Boolean = Character.isSpaceChar(this)

fun defaultCurrency(): String {
    val zone = ZoneId.systemDefault().id
    val zoneCurrency = when (zone) {
        "Europe/Istanbul" -> "TRY"
        "Europe/London" -> "GBP"
        "Europe/Zurich" -> "CHF"
        in euroZones -> "EUR"
        else -> null
    }
    return zoneCurrency ?: regionCurrencies[Locale.getDefault().country] ?: "TRY"
}

private val euroZones = setOf(
    "Europe/Amsterdam", "Europe/Athens", "Europe/Berlin", "Europe/Brussels", "Europe/Dublin",
    "Europe/Helsinki", "Europe/Lisbon", "Europe/Madrid", "Europe/Paris", "Europe/Rome",
    "Europe/Sofia", "Europe/Tallinn", "Europe/Vienna", "Europe/Vilnius", "Asia/Nicosia",
)

private fun fractionDigits(code: String): Int = currencyCatalog[code]?.digits ?: 2
private fun findCurrency(code: String): Currency? = runCatching { Currency.getInstance(code) }.getOrNull()
private val turkishCurrencyLocale = Locale.forLanguageTag("tr-TR")

private fun symbolLocale(code: String): Locale = when (code) {
    "TRY" -> turkishCurrencyLocale
    "USD" -> Locale.US
    "GBP" -> Locale.UK
    "EUR" -> Locale.FRANCE
    else -> Locale.getDefault()
}

fun localizedRes(key: String): Int = categoryByKey(key)?.label ?: labelResources[key] ?: 0

@Composable
fun FinanceIcon(name: String, contentDescription: String? = null, modifier: Modifier = Modifier) {
    val resource = iconResources[name] ?: R.drawable.ic_finance_dots
    Icon(painterResource(resource), contentDescription, modifier)
}

@Composable
fun currentFinanceLocale(): Locale = LocalConfiguration.current.locales[0]

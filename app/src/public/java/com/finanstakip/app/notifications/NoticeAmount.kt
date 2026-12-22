package com.finanstakip.app.notifications

import java.util.Currency
import java.util.Locale

internal val localNoticeAmountEstimator: ((String) -> NoticeAmountEstimate)? = ::noticeAmountEstimate

private const val SPACE_GROUPED_NUMBER = """\p{Nd}{1,3}(?:[ \u00A0\u202F]\p{Nd}{3})+"""
private const val NUMBER_DELIMITERS = """[.,\u066B\u066C]"""
private const val MONEY_NUMBER =
    """(?:$SPACE_GROUPED_NUMBER(?:$NUMBER_DELIMITERS\p{Nd}+)?|\p{Nd}+(?:$NUMBER_DELIMITERS\p{Nd}+)*)"""
private const val MONEY_MARKER = """(?:R|US|CA|C|AU|A|NZ|HK|SG|MX)[$]|[₺$€£]|[A-Z]{3}|TL"""
private const val MONEY_SPACE = """[\t \u00A0\u202F]*"""

private val moneyAfterNumber = Regex(
    """(?<![\p{L}\p{N}.,])($MONEY_NUMBER)$MONEY_SPACE($MONEY_MARKER)(?![\p{L}\p{N}])""",
    RegexOption.IGNORE_CASE,
)
private val moneyBeforeNumber = Regex(
    """(?<!\p{L})($MONEY_MARKER)$MONEY_SPACE($MONEY_NUMBER)(?![\p{L}\p{N}])""",
    RegexOption.IGNORE_CASE,
)
private val aliases = mapOf(
    "TL" to "TRY", "₺" to "TRY", "$" to "USD", "€" to "EUR", "£" to "GBP",
    "R$" to "BRL", "US$" to "USD", "CA$" to "CAD", "C$" to "CAD",
    "AU$" to "AUD", "A$" to "AUD", "NZ$" to "NZD", "HK$" to "HKD",
    "SG$" to "SGD", "MX$" to "MXN",
)

/**
 * Extracts a provisional amount only when the notification gives one distinct, unambiguous
 * currency and value. Multiple values may describe a charge, balance, or limit in the same message.
 * The review form is the source of truth for the value the user ultimately saves.
 */
internal fun noticeAmountEstimate(message: String): NoticeAmountEstimate {
    val suffixMatches = moneyAfterNumber.findAll(message).map { it.groupValues[1] to it.groupValues[2] }
    val prefixMatches = moneyBeforeNumber.findAll(message).map { it.groupValues[2] to it.groupValues[1] }
    val matches = (suffixMatches + prefixMatches).flatMap { (number, marker) ->
        val label = marker.uppercase(Locale.ROOT)
        val code = aliases[label] ?: label
        val currency = runCatching { Currency.getInstance(code) }.getOrNull()
        val digits = currency?.defaultFractionDigits ?: -1
        if (digits < 0) emptySequence() else amountReadings(number, digits).asSequence().map { it to code }
    }.distinct().take(2).toList()

    if (matches.size > 1) return NoticeAmountEstimate(ambiguous = true)
    val (amount, currency) = matches.singleOrNull() ?: return NoticeAmountEstimate()
    return NoticeAmountEstimate(amount, currency)
}

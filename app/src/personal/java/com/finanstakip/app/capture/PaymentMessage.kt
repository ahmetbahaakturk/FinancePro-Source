package com.finanstakip.app.capture

import com.finanstakip.app.core.supportedCurrencies
import java.text.Normalizer
import java.util.Locale
import org.json.JSONObject

internal const val MAX_SIGNAL_TEXT = 8_192

private val whitespace = Regex("""\s+""")
private val links = Regex("""(?i)\b(?:https?://|www\.)\S+""")
private val account = Regex("""(?i)\b[A-Z]{2}\d{2}(?:[ ]?[A-Z0-9]){11,30}\b|\b(?:\d[ -]?){13,19}\b""")
private val secretWords = Regex("""(?i)\b(?:otp|pin|cvv2?|cvc2?|2fa|mfa|sifre\w*|parola\w*|kod\w*|dogrula\w*|giris\w*|guvenlik\w*|aktivasyon\w*|onay\s+kodu|pass(?:word|code)\w*|code|authenticat\w*|verification|one[- ]time|3d[- ]?secure|tek\s+kullan\w*|reset|recovery|kurtarma\w*|authenticator|m-token|pin2|tan|tac|验证码|確認コード|رمز)\b""")
private val currencyToken = "(?:\\p{Sc}|(?<![\\p{L}])(?:" +
    (supportedCurrencies + setOf("TL", "lira", "liradır", "dolar", "euro", "euros", "dollars", "pounds")).joinToString("|") +
    ")(?![\\p{L}]))"
private const val NUMBER = """[0-9]+(?:[.,][0-9]+)*"""
private val monetary = Regex("""(?:$currencyToken\s*$NUMBER|$NUMBER\s*$currencyToken)""", RegexOption.IGNORE_CASE)
private val numericSecret = Regex("""[0-9]{3,}""")
private val accents = Regex("""\p{M}+""")

/** Preserve the wording and monetary expressions. The model determines what happened and who was paid. */
internal fun paymentMessage(body: String, blind: (String) -> String): JSONObject? {
    return paymentText(body, blind)?.let { JSONObject().put("message", it) }
}

internal fun paymentText(body: String, blind: (String) -> String): String? {
    if (body.isBlank() || body.length > MAX_SIGNAL_TEXT) return null
    val folded = accents.replace(Normalizer.normalize(body, Normalizer.Form.NFD), "")
        .lowercase(Locale.ROOT).replace('ı', 'i')
    if (secretWords.containsMatchIn(folded)) return null
    val cleaned = whitespace.replace(links.replace(account.replace(body, "[account]"), "[link]"), " ").trim()
    val amounts = monetary.findAll(cleaned).map { it.range }.toList()
    val text = numericSecret.replace(cleaned) { number ->
        if (amounts.any { number.range.first >= it.first && number.range.last <= it.last }) number.value
        else "ref" + blind(number.value).take(16).map { ('a'.code + it.digitToInt(16)).toChar() }.joinToString("")
    }
    return text.takeIf { it.isNotBlank() && it.toByteArray().size <= 8192 }
}

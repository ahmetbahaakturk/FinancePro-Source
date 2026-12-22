package com.finanstakip.app.forms

import com.finanstakip.app.core.amountInput
import com.finanstakip.app.core.parseAmount
import java.util.Locale

/** A separator can change an amount by a factor of 1,000 between locales. Parse with the entry locale. */
internal data class DraftAmount(val text: String = "", val localeTag: String = "") {
    fun minorUnits(currency: String): Long? =
        localeTag.takeIf { it.isNotEmpty() }?.let { parseAmount(text, currency, Locale.forLanguageTag(it)) }

    fun displayText(currency: String, locale: Locale): String {
        if (text.isBlank() || localeTag == locale.toLanguageTag()) return text
        return minorUnits(currency)?.let { amountInput(it, currency, locale) } ?: text
    }

    fun needsReentry(currency: String, locale: Locale): Boolean =
        text.isNotBlank() && localeTag != locale.toLanguageTag() && minorUnits(currency) == null

    companion object {
        fun fromText(text: String, locale: Locale): DraftAmount =
            if (text.isEmpty()) DraftAmount() else DraftAmount(text, locale.toLanguageTag())

        fun fromMinorUnits(amount: Long, currency: String, locale: Locale): DraftAmount =
            DraftAmount(amountInput(amount, currency, locale), locale.toLanguageTag())
    }
}

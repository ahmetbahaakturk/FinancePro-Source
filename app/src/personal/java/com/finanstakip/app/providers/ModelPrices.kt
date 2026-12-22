package com.finanstakip.app.providers

import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

// Standard short-context text rates in USD per million tokens, checked on 2026-11-25.
// The comparison rounds the mean of the three synthetic batches documented in personal-payments/README.
private data class TokenRates(val input: Double, val output: Double) {
    fun perHundredRequests() = 100 * (1600 * input + 260 * output) / 1_000_000
}

private val standard = TokenRates(2.0, 10.0)
private val economy = TokenRates(0.10, 0.50)
private val ratesByModel = mapOf(
    "gpt-6.2-sol" to standard, "gpt-6-luna" to economy,
    "claude-sonnet-5-5" to standard, "claude-haiku-5-5" to economy,
    "openai/gpt-6-luna" to economy, "anthropic/claude-sonnet-5.5" to standard,
)

internal fun estimatedModelPrice(modelId: String, locale: Locale): String? {
    val rates = ratesByModel[modelId] ?: return null
    val format = NumberFormat.getCurrencyInstance(locale).apply {
        currency = Currency.getInstance("USD")
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    return format.format(rates.perHundredRequests())
}

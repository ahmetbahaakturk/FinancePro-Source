package com.finanstakip.app.notifications

import org.junit.Assert.assertEquals
import org.junit.Test

class NoticeAmountTest {
    @Test
    fun readsTurkishAmountsWithGroupingAndDecimalSeparators() {
        assertEstimate("Your card was charged 764,50 TL at a grocery store.", 76_450L, "TRY")
        assertEstimate("Your FAST transfer of 5.000,00 TL went through.", 500_000L, "TRY")
        assertEstimate("Charge on card 1234 764,50 TL", 76_450L, "TRY")
    }

    @Test
    fun readsUnicodeDigitsAndGroupingSpaces() {
        assertEstimate("Coffee ٤٥٫٥٠ TRY.", 4_550L, "TRY")
        assertEstimate("1 234,56 EUR", 123_456L, "EUR")
    }

    @Test
    fun recognizesCurrencyPrefixesAndUsesCurrencyFractionDigits() {
        assertEstimate("Transaction \$19.75 at a supermarket.", 1_975L, "USD")
        assertEstimate("Amount TRY 21.45", 2_145L, "TRY")
        assertEstimate("Compra R\$ 3,60", 360L, "BRL")
        assertEstimate("Billed CA\$15.99", 1_599L, "CAD")
        assertEstimate("Balance 100 JPY.", 100L, "JPY")
    }

    @Test
    fun leavesAmountBlankWhenMessageHasMultipleDistinctReadings() {
        val ambiguous = NoticeAmountEstimate(ambiguous = true)
        assertEquals(ambiguous, noticeAmountEstimate("Limit 1.250,00 USD. Charge 24,99 USD."))
        assertEquals(ambiguous, noticeAmountEstimate("101.365 BHD"))
        assertEstimate("Receipt 19.99 USD, approved for 19.99 USD.", 1_999L, "USD")
    }

    @Test
    fun leavesMissingOrInvalidAmountsBlank() {
        assertEquals(NoticeAmountEstimate(), noticeAmountEstimate("Another offer is available."))
        assertEquals(NoticeAmountEstimate(), noticeAmountEstimate("TRY 0 or 0 JPY"))
        assertEquals(NoticeAmountEstimate(), noticeAmountEstimate("Amount 1,23,45 TL"))
    }

    private fun assertEstimate(message: String, amount: Long, currency: String) {
        assertEquals(message, NoticeAmountEstimate(amount, currency), noticeAmountEstimate(message))
    }
}
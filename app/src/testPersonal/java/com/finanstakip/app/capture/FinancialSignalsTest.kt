package com.finanstakip.app.capture

import org.junit.Assert.*
import org.junit.Test

class FinancialSignalsTest {
    private fun text(body: String) = paymentText(body) { "a".repeat(64) }

    @Test fun preservesUnfamiliarWordingAndBalancesForModel() {
        val source = "Trendyol Yemek · ₺1.245,50 · kalan bakiye 5.205,10 TRY"
        assertEquals(source, text(source))
        assertEquals("Ada Kafe – 100 EUR · provizyon", text("Ada Kafe – 100 EUR · provizyon"))
        assertEquals("İadeniz hesabınıza yatırıldı", text("İadeniz hesabınıza yatırıldı"))
        assertEquals("Görüşmek üzere!", text("Görüşmek üzere!"))
    }

    @Test fun securityMessagesStayOffTheNetwork() {
        for (s in listOf("Şifreniz 591274", "OTP: 412889", "Your verification code is 455555", "Doğrulama kodunuz 418112")) {
            assertNull(text("650 TRY — " + s))
        }
    }

    @Test fun masksUnrelatedNumbersAndPaymentLinksBeforeQueueing() {
        val out = requireNotNull(text("Ada Kahve 1.045,90 TL. Kart 4523. Ref DEMO-825. https://example.org/x?token=test"))
        assertTrue("1.045,90 TL" in out && "Ada Kahve" in out)
        assertFalse(listOf("4523","825","example.org","token=test").any { it in out })
        assertNull(text("   "))
        assertNull(text("1 TRY " + "A".repeat(9000)))
    }
}

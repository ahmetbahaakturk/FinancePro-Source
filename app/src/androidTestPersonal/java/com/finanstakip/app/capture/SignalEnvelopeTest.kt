package com.finanstakip.app.capture

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SignalEnvelopeTest {
    @Test fun masksReferencesWhileKeepingThePaymentAmount() {
        val raw = "Ada Kahve 150,00 TL. Ref K-88892."
        val blind = { value: String -> SignalIdentity.digest("masked-number", value) }
        val sms = requireNotNull(paymentMessage(raw, blind)).getString("message")
        assertTrue("Ada Kahve" in sms && "150,00 TL" in sms)
        assertFalse("88892" in sms)
    }
}

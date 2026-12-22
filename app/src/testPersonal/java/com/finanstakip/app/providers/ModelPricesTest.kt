package com.finanstakip.app.providers

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelPricesTest {
    @Test fun standardUncachedBatchCostsRoundInDollars() {
        val expected = mapOf(
            "gpt-6.2-sol" to "$0.58", "claude-sonnet-5-5" to "$0.58",
            "anthropic/claude-sonnet-5.5" to "$0.58", "gpt-6-luna" to "$0.03",
            "claude-haiku-5-5" to "$0.03", "openai/gpt-6-luna" to "$0.03",
        )
        for ((model, price) in expected) assertEquals(price, estimatedModelPrice(model, Locale.US))
        assertNull(estimatedModelPrice("unpriced-model", Locale.US))
    }
}

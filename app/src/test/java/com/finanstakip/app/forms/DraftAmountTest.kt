package com.finanstakip.app.forms

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class DraftAmountTest {
    private val turkish = Locale.forLanguageTag("tr-TR")
    private val currency = "KWD"

    @Test
    fun restoredExpenseAndPartialPaymentKeepTheirEntryLocale() {
        val original = TransactionDraft(
            currency = currency,
            amount = DraftAmount.fromText("1.250", Locale.US),
            paymentAmount = DraftAmount.fromText("1,250", Locale.US),
            partial = true,
        )
        val saved = save(original)
        val restored = checkNotNull(TransactionDraft.Saver.restore(saved))
        assertEquals(1_250L, restored.amount.minorUnits(currency))
        assertEquals("1,250", restored.amount.displayText(currency, turkish))
        assertEquals(1_250_000L, restored.paymentAmount.minorUnits(currency))
        assertEquals("1250,000", restored.paymentAmount.displayText(currency, turkish))
        assertFalse(restored.amount.needsReentry(currency, turkish))
    }

    @Test
    fun incompleteAndLegacyAmountsCannotAcquireANewMeaningAfterLanguageChange() {
        val incomplete = DraftAmount.fromText("1,25", Locale.US)
        assertEquals("1,25", incomplete.displayText(currency, turkish))
        assertNull(incomplete.minorUnits(currency))
        assertTrue(incomplete.needsReentry(currency, turkish))

        val draft = TransactionDraft(amount = DraftAmount.fromText("1.250", Locale.US))
        val legacy = (save(draft) as List<*>).take(14)
        val restored = checkNotNull(TransactionDraft.Saver.restore(legacy))
        assertNull(restored.amount.minorUnits(currency))
        assertTrue(restored.amount.needsReentry(currency, turkish))
        assertEquals(1_250L, DraftAmount.fromText("1,250", turkish).minorUnits(currency))
        assertEquals(DraftAmount(), DraftAmount.fromText("", turkish))
    }

    private fun save(draft: TransactionDraft): Any {
        val scope = object : SaverScope {
            override fun canBeSaved(value: Any): Boolean = true
        }
        return with(TransactionDraft.Saver) { checkNotNull(scope.save(draft)) }
    }
}

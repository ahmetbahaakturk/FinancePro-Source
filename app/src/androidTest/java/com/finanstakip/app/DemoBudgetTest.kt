package com.finanstakip.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finanstakip.app.core.FinanceRepository
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.demo.demoBudget
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class DemoBudgetTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val anchor = LocalDate.of(2026, 11, 18)
    private val currencies = setOf("TRY", "USD", "EUR")

    @Test
    fun includesBothDebtDirectionsAndBalancesForEachCurrency() {
        val state = demoBudget(context, anchor).state
        assertTrue(state.transactions.size >= 300)
        assertEquals(state.transactions.size, state.transactions.map { it.id }.distinct().size)
        assertEquals(currencies, state.transactions.map { it.currency }.toSet())
        assertEquals(currencies, state.plans.map { it.currency }.toSet())
        assertEquals(21, state.names.size)
        for (code in currencies) {
            for (receivable in listOf(true, false)) {
                val balances = state.debts.filter { it.currency == code && it.receivable == receivable }
                assertTrue(balances.any { state.remaining(it) == it.amount })
                assertTrue(balances.any { state.remaining(it) in 1 until it.amount })
                assertTrue(balances.any { state.remaining(it) == 0L })
            }
        }
    }

    @Test
    fun reviewEditsAndPreferencesStayInThePreviewSession() = runBlocking {
        val live = FinanceRepository.get(context)
        val original = live.snapshot()
        val data = demoBudget(context, anchor)
        val preview = FinanceRepository.preview(context, data)
        val initial = preview.snapshot()
        val notice = initial.notices.first { it.currency == "EUR" && it.amount != null }
        val record = initial.transactions.first { it.kind == TransactionKind.EXPENSE && it.planId == null }
            .copy(id = "demo-test-notice-payment", currency = "EUR", amount = checkNotNull(notice.amount))
        assertTrue(preview.updateSettings { it.copy(listCurrency = "EUR") })
        assertEquals(initial.notices, preview.snapshot().notices)
        assertTrue(preview.saveTransaction(record, noticeId = notice.id))
        assertFalse(preview.snapshot().notices.any { it.id == notice.id })
        assertTrue(preview.snapshot().transactions.any { it.id == record.id })
        assertEquals(original, live.snapshot())

        val sampleFile = data.documents.keys.first()
        val uri = checkNotNull(preview.attachmentUri(sampleFile))
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        assertEquals(data.documents[sampleFile], text)
        preview.discardPreview()
    }
}

package com.finanstakip.app

import com.finanstakip.app.core.Debt
import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.Preferences
import com.finanstakip.app.core.RecurringPlan
import com.finanstakip.app.core.budgetCurrency
import com.finanstakip.app.core.debtBalances
import com.finanstakip.app.core.entryCurrencyChoices
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.formatMoney
import com.finanstakip.app.core.initialLanguage
import com.finanstakip.app.core.monthlyDueDate
import com.finanstakip.app.core.parseAmount
import com.finanstakip.app.core.supportedCurrencies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

class FinanceRulesTest {
    @Test
    fun startsWithASupportedDeviceLanguage() {
        assertEquals("tr", initialLanguage(Locale.forLanguageTag("tr-TR")))
        assertEquals("pt-BR", initialLanguage(Locale.forLanguageTag("pt-PT")))
        assertEquals("id", initialLanguage(Locale.forLanguageTag("id-ID")))
        assertEquals("en", initialLanguage(Locale.JAPAN))
    }

    @Test
    fun usesTheSameCurrencyWhenARecurringPlanHasNoTransactionsYet() {
        val date = LocalDate.of(2026, 11, 18)
        val plan = RecurringPlan(
            kind = TransactionKind.INCOME, amount = 42_000, currency = "EUR",
            party = "Sample", category = null, startDate = date,
        )
        val plannedOnly = FinanceState(
            plans = listOf(plan, plan.copy(id = "inactive", currency = "USD", active = false)),
            settings = Preferences(listCurrency = "USD"),
        )
        assertEquals(listOf("EUR"), plannedOnly.budgetCurrency().options)
        assertEquals("EUR", plannedOnly.budgetCurrency().selected)

        val transaction = Transaction(
            kind = TransactionKind.EXPENSE, amount = 100, currency = "TRY", party = "Sample",
            date = date, time = LocalTime.NOON,
        )
        val mixed = plannedOnly.copy(transactions = listOf(transaction))
        assertEquals(listOf("TRY", "EUR"), mixed.budgetCurrency().options)
        assertEquals("TRY", mixed.budgetCurrency().selected)
        assertEquals("EUR", mixed.copy(settings = Preferences(listCurrency = "EUR")).budgetCurrency().selected)

        val debt = Debt(receivable = false, amount = 1_000, currency = "CHF", party = "Sample", date = date)
        val choices = mixed.copy(debts = listOf(debt)).entryCurrencyChoices("TRY")
        assertEquals(listOf("TRY", "CHF", "EUR", "USD"), choices.take(4))
        assertEquals(supportedCurrencies.filterNot { it in choices.take(4) }, choices.drop(4))
    }

    @Test
    fun parsesAmountsWithLocaleSeparatorsAndCurrencyPrecision() {
        val turkish = Locale.forLanguageTag("tr-TR")
        assertEquals(125_050L, parseAmount("1,250.50", "USD", Locale.US))
        assertEquals(125_050L, parseAmount("1.250,50", "TRY", turkish))
        assertEquals(125_050L, parseAmount("١٬٢٥٠٫٥٠", "SAR", Locale.forLanguageTag("ar-SA")))
        assertEquals(12L, parseAmount("12", "JPY", Locale.JAPAN))
        assertNull(parseAmount("12.30", "JPY", Locale.JAPAN))
        assertNull(parseAmount("12,3.4", "USD", Locale.US))
        assertNull(parseAmount("92233720368547758.08", "USD", Locale.US))
        assertTrue(formatMoney(12_345L, "TRY", Locale.US).contains("₺"))
        assertEquals(155, supportedCurrencies.size)
    }

    @Test
    fun changingDisplayCurrencyOrLocaleKeepsSymbolsAndPrecision() {
        assertEquals("\$1,234.56", formatMoney(123_456L, "USD", Locale.US))
        assertTrue(formatMoney(123_456L, "JPY", Locale.US).endsWith("123,456"))
        assertTrue(formatMoney(123_456L, "KWD", Locale.US).endsWith("123.456"))
        assertEquals("1234.56 ZZZ", formatMoney(123_456L, "ZZZ", Locale.US))
        assertEquals("1234,56 ZZZ", formatMoney(123_456L, "ZZZ", Locale.forLanguageTag("tr-TR")))
        assertEquals("\$1,234.56", formatMoney(123_456L, "USD", Locale.US))
    }

    @Test
    fun preservesMonthlyAnchorAfterShortMonth() {
        assertEquals(LocalDate.of(2026, 2, 28), monthlyDueDate(YearMonth.of(2026, 2), 31))
        assertEquals(LocalDate.of(2026, 3, 31), monthlyDueDate(YearMonth.of(2026, 3), 31))
        assertEquals(LocalDate.of(2028, 2, 29), monthlyDueDate(YearMonth.of(2028, 2), 31))
    }

    @Test
    fun subtractsOnlyPaymentsLinkedToTheDebt() {
        val date = LocalDate.of(2026, 11, 18)
        val debt = Debt("tracked", false, 10_000, "TRY", "Sample", date)
        val payment = Transaction(
            id = "payment", kind = TransactionKind.DEBT_PAID, amount = 4_000,
            currency = "TRY", party = debt.party, date = date, time = LocalTime.NOON, debtId = debt.id,
        )
        val otherPayment = payment.copy(id = "other", amount = 2_000, debtId = "other")
        assertEquals(6_000, FinanceState(transactions = listOf(payment, otherPayment)).remaining(debt))
    }
    @Test
    fun closesOnlySettledDebtsAndUsesTheirLastLinkedPaymentDate() {
        val date = LocalDate.of(2026, 11, 18)
        val debt = Debt("closed", false, 10_000, "TRY", "Sample", date.minusDays(3))
        val partial = debt.copy(id = "partial")
        val payment = Transaction(
            id = "first", kind = TransactionKind.DEBT_PAID, amount = 4_000,
            currency = "TRY", party = debt.party, date = date.minusDays(2), time = LocalTime.NOON, debtId = debt.id,
        )
        val finalPayment = payment.copy(id = "final", amount = 6_000, date = date)
        val balances = FinanceState(
            debts = listOf(debt, partial),
            transactions = listOf(finalPayment, payment, payment.copy(id = "partial-payment", debtId = partial.id)),
        ).debtBalances().associateBy { it.debt.id }

        assertEquals(date.atTime(LocalTime.NOON), balances.getValue(debt.id).closedAt)
        assertEquals(0L, balances.getValue(debt.id).remaining)
        assertEquals(6_000L, balances.getValue(partial.id).remaining)
        assertNull(balances.getValue(partial.id).closedAt)
    }

}

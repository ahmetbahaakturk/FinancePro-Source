package com.finanstakip.app.forms

import com.finanstakip.app.core.SavedName
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class FrequentPartiesTest {
    private val expense = TransactionKind.EXPENSE
    private val income = TransactionKind.INCOME

    @Test
    fun frequencyBeatsRecencyAndSavedCategoryBeatsHistoricalCategory() {
        val transactions = listOf(
            entry("Corner bakery", "category_coffee", 4),
            entry(" Green Market ", "category_coffee", 2),
            entry("green market", "category_transport", 3, currency = "EUR"),
            entry("Downtown", "category_coffee", 1),
            entry("Office", "category_salary", 7, income),
            entry("Loan", "category_debt", 8, TransactionKind.DEBT_RECEIVED),
        )
        val saved = listOf(SavedName(name = "Green Market", category = "category_groceries"))
        val choices = frequentParties(transactions, saved, expense)
        assertEquals(listOf("Green Market", "Corner bakery", "Downtown"), choices.map { it.name })
        assertEquals("category_groceries", choices.first().category.key)
        assertEquals("Office", frequentParties(transactions, saved, income).single().name)
    }

    @Test
    fun latestCompatibleCategorySurvivesOtherEditsAndSavedNamesFillOnlyVacantSlots() {
        val transactions = listOf(
            entry("Book café", "category_coffee", 6),
            entry("Book café", "category_groceries", 2),
            entry("Book café", null, 7),
            entry("Bad category", "category_salary", 9),
            entry("Unknown", "removed_category", 10),
        )
        val saved = listOf(
            SavedName(name = "book CAFÉ", category = "category_salary"),
            SavedName(name = "Metro", category = "category_groceries"),
            SavedName(name = "metro", category = "category_coffee"),
            SavedName(name = "Bakery", category = "category_coffee"),
            SavedName(name = "  ", category = "category_coffee"),
        )
        val choices = frequentParties(transactions, saved, expense)
        assertEquals(listOf("Book café", "Bakery", "Metro"), choices.map { it.name })
        assertEquals("category_coffee", choices.first().category.key)
        assertEquals(choices, frequentParties(transactions.reversed(), saved, expense))
    }

    @Test
    fun emptyBudgetAndDebtModesHaveNoCounterpartyShortcuts() {
        val names = listOf(SavedName(name = "Lender", category = "category_debt"))
        assertTrue(frequentParties(emptyList(), names, expense).isEmpty())
        assertTrue(frequentParties(emptyList(), names, TransactionKind.DEBT_PAID).isEmpty())
    }

    private fun entry(
        party: String,
        category: String?,
        day: Int,
        kind: TransactionKind = expense,
        currency: String = "TRY",
    ) = Transaction(
        kind = kind, party = party, category = category, amount = 100, currency = currency,
        date = LocalDate.of(2026, 1, day), time = LocalTime.NOON,
    )
}

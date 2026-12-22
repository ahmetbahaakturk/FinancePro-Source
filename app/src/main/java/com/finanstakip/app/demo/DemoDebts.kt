package com.finanstakip.app.demo

import android.content.Context
import androidx.annotation.StringRes
import com.finanstakip.app.R
import com.finanstakip.app.core.Debt
import com.finanstakip.app.core.SavedName
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import java.time.LocalDate
import java.time.LocalTime

internal data class DemoDebts(
    val debts: List<Debt>,
    val payments: List<Transaction>,
    val names: List<SavedName>,
)

private data class DebtExample(
    val key: String,
    val party: String,
    val currency: String,
    val receivable: Boolean,
    val principal: Long,
    val openedDaysAgo: Long,
    val daysUntilDue: Long?,
    @param:StringRes val reason: Int,
    val payments: List<PaymentExample> = emptyList(),
)

private data class PaymentExample(val amount: Long, val daysAgo: Long)

internal fun demoDebts(context: Context, today: LocalDate): DemoDebts {
    val examples = liraDebts + dollarDebts + euroDebts
    val debts = examples.map { it.toDebt(context, today) }
    val payments = examples.zip(debts).flatMap { (example, debt) ->
        example.toPayments(context, today, debt)
    }
    return DemoDebts(debts, payments, savedCounterparties)
}

private fun DebtExample.toDebt(context: Context, today: LocalDate) = Debt(
    id = "demo-debt-$key",
    receivable = receivable,
    amount = principal,
    currency = currency,
    party = party,
    date = today.minusDays(openedDaysAgo),
    dueDate = daysUntilDue?.let(today::plusDays),
    description = context.getString(reason),
)

private fun DebtExample.toPayments(context: Context, today: LocalDate, debt: Debt): List<Transaction> {
    val kind = if (receivable) TransactionKind.DEBT_RECEIVED else TransactionKind.DEBT_PAID
    val partialLabel = if (receivable) R.string.record_partial_collection else R.string.record_partial_payment
    val fullySettled = payments.sumOf { it.amount } == principal
    return payments.mapIndexed { index, payment ->
        val closesDebt = fullySettled && index == payments.lastIndex
        Transaction(
            id = "${debt.id}-payment-$index",
            kind = kind,
            amount = payment.amount,
            currency = debt.currency,
            party = debt.party,
            category = "category_debt",
            date = today.minusDays(payment.daysAgo),
            time = LocalTime.of(10 + index * 3, 25),
            description = context.getString(if (closesDebt) R.string.debt_closed else partialLabel),
            debtId = debt.id,
        )
    }
}

// Each currency has an open, partial, and settled example in both directions.
private val liraDebts = listOf(
    DebtExample("deniz", "Deniz Kaya", "TRY", true, 375_000, 19, -2, R.string.category_travel),
    DebtExample(
        "mert", "Mert Arslan", "TRY", true, 640_000, 48, 12, R.string.category_education,
        listOf(PaymentExample(150_000, 21), PaymentExample(175_000, 4)),
    ),
    DebtExample(
        "selin", "Selin Demir", "TRY", true, 225_000, 62, -14, R.string.category_shopping,
        listOf(PaymentExample(225_000, 16)),
    ),
    DebtExample("ece", "Ece Aydın", "TRY", false, 280_000, 6, 0, R.string.category_health),
    DebtExample(
        "aylin", "Aylin Yılmaz", "TRY", false, 925_000, 35, 6, R.string.category_repairs,
        listOf(PaymentExample(325_000, 11)),
    ),
    DebtExample(
        "kerem", "Kerem Yıldız", "TRY", false, 175_000, 71, -28, R.string.category_transport,
        listOf(PaymentExample(75_000, 42), PaymentExample(100_000, 28)),
    ),
)

private val dollarDebts = listOf(
    DebtExample("maya", "Maya Patel", "USD", true, 28_500, 11, 9, R.string.category_travel),
    DebtExample(
        "jordan", "Jordan Reed", "USD", true, 74_950, 44, -4, R.string.category_education,
        listOf(PaymentExample(20_000, 12), PaymentExample(18_500, 3)),
    ),
    DebtExample(
        "olivia", "Olivia Bennett", "USD", true, 15_250, 57, -19, R.string.category_shopping,
        listOf(PaymentExample(15_250, 19)),
    ),
    DebtExample("morgan", "Morgan Ellis", "USD", false, 22_000, 9, null, R.string.category_entertainment),
    DebtExample(
        "theo", "Theo Carter", "USD", false, 51_250, 28, 4, R.string.category_bill,
        listOf(PaymentExample(17_500, 7)),
    ),
    DebtExample(
        "riley", "Riley Brooks", "USD", false, 32_000, 64, -21, R.string.category_health,
        listOf(PaymentExample(12_000, 41), PaymentExample(20_000, 23)),
    ),
)

private val euroDebts = listOf(
    DebtExample("sofia", "Sofia Martin", "EUR", true, 31_800, 13, 14, R.string.category_travel),
    DebtExample(
        "lucas", "Lucas Weber", "EUR", true, 63_500, 33, 2, R.string.category_rent,
        listOf(PaymentExample(21_250, 9)),
    ),
    DebtExample(
        "amelie", "Amélie Laurent", "EUR", true, 20_400, 66, -20, R.string.category_dining,
        listOf(PaymentExample(8_900, 35), PaymentExample(11_500, 22)),
    ),
    DebtExample("nina", "Nina Bauer", "EUR", false, 16_700, 18, -1, R.string.category_shopping),
    DebtExample(
        "luca", "Luca Rossi", "EUR", false, 47_500, 37, null, R.string.category_repairs,
        listOf(PaymentExample(15_000, 14), PaymentExample(7_500, 2)),
    ),
    DebtExample(
        "elena", "Elena Costa", "EUR", false, 26_000, 54, -16, R.string.category_transport,
        listOf(PaymentExample(26_000, 17)),
    ),
)

private val savedCounterparties = listOf(
    SavedName("demo-name-deniz", "Deniz Kaya", "category_travel"),
    SavedName("demo-name-selin", "Selin Demir", "category_shopping"),
    SavedName("demo-name-aylin", "Aylin Yılmaz", "category_repairs"),
    SavedName("demo-name-maya", "Maya Patel", "category_travel"),
    SavedName("demo-name-morgan", "Morgan Ellis", "category_entertainment"),
    SavedName("demo-name-theo", "Theo Carter", "category_bill"),
    SavedName("demo-name-sofia", "Sofia Martin", "category_travel"),
    SavedName("demo-name-amelie", "Amélie Laurent", "category_dining"),
    SavedName("demo-name-nina", "Nina Bauer", "category_shopping"),
    SavedName("demo-name-cinar-market", "Çınar Market", "category_groceries"),
    SavedName("demo-name-mavi-fincan", "Mavi Fincan", "category_coffee"),
    SavedName("demo-name-istanbulkart", "İstanbulkart", "category_transport"),
    SavedName("demo-name-atlas-design", "Atlas Tasarım", "category_freelance"),
    SavedName("demo-name-cedar-grocery", "Cedar Corner Grocery", "category_groceries"),
    SavedName("demo-name-loopstream", "Loopstream", "category_subscription"),
    SavedName("demo-name-harbor-books", "Harbor Books", "category_education"),
    SavedName("demo-name-cedar-studio", "Cedar Studio", "category_freelance"),
    SavedName("demo-name-linden-markt", "Linden Markt", "category_groceries"),
    SavedName("demo-name-atelier-koffie", "Atelier Koffie", "category_coffee"),
    SavedName("demo-name-mosaik-kino", "Mosaik Kino", "category_entertainment"),
    SavedName("demo-name-studio-linden", "Studio Linden", "category_freelance"),
)

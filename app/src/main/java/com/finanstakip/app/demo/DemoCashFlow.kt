package com.finanstakip.app.demo

import android.content.Context
import com.finanstakip.app.R
import com.finanstakip.app.core.RecurringPlan
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.TransactionKind.EXPENSE
import com.finanstakip.app.core.TransactionKind.INCOME
import com.finanstakip.app.core.monthlyDueDate
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

internal data class DemoCashFlow(val transactions: List<Transaction>, val plans: List<RecurringPlan>)

private const val HISTORY_DAYS = 90

internal fun demoCashFlow(context: Context, today: LocalDate): DemoCashFlow {
    val start = today.minusDays(HISTORY_DAYS - 1L)
    val samplesAndPlans = markets.flatMap { market ->
        market.plans.map { sample -> sample to sample.plan(market.currency, start, today) }
    }
    val history = markets.flatMap { it.history(context, today) }
    val payments = samplesAndPlans.flatMap { (sample, plan) -> sample.payments(context, plan, today) }
    return DemoCashFlow(history + payments, samplesAndPlans.map { (_, plan) -> plan })
}

private data class Spending(
    val party: String,
    val category: String,
    val amount: Long,
    val note: Int? = null,
)

private data class DemoMarket(
    val currency: String,
    val spending: List<Spending>,
    val income: List<Spending>,
    val plans: List<DemoPlan>,
    val step: Int = 1,
)

private fun DemoMarket.history(context: Context, today: LocalDate): List<Transaction> = buildList {
    for (age in 0 until HISTORY_DAYS) {
        val date = today.minusDays(age.toLong())
        val sequence = date.toEpochDay() / step
        if (age % step == 0) {
            val item = spending[Math.floorMod(sequence, spending.size.toLong()).toInt()]
            add(item.transaction(context, date, currency, "morning", EXPENSE, LocalTime.of(9, 25)))
        }
        if (age % 5 == 0 || age == 2) {
            val item = spending[Math.floorMod(sequence + 3, spending.size.toLong()).toInt()]
            add(item.transaction(context, date, currency, "evening", EXPENSE, LocalTime.of(18, 40)))
        }
        if (age % 7 == 0 || age == 3) {
            val item = income[Math.floorMod(date.toEpochDay() / 7, income.size.toLong()).toInt()]
            add(item.transaction(context, date, currency, "income", INCOME, LocalTime.of(14, 10)))
        }
    }
}

private fun Spending.transaction(
    context: Context,
    date: LocalDate,
    currency: String,
    slot: String,
    kind: TransactionKind,
    time: LocalTime,
): Transaction {
    // Use the date as a repeatable variation so every category shows realistic day-to-day changes.
    val variation = Math.floorMod(date.toEpochDay(), 8L) - 3
    return Transaction(
        id = "demo-history-${currency.lowercase(Locale.ROOT)}-$date-$slot",
        kind = kind,
        amount = amount + amount * variation / 24,
        currency = currency,
        party = party,
        category = category,
        date = date,
        time = time,
        description = note?.let(context::getString).orEmpty(),
    )
}

private data class DemoPlan(
    val key: String,
    val party: String,
    val category: String,
    val kind: TransactionKind,
    val amount: Long,
    val anchorDay: Int,
    val variable: Boolean = false,
    val currentPaid: Boolean = true,
    val note: Int? = null,
) {
    fun plan(currency: String, start: LocalDate, today: LocalDate): RecurringPlan {
        // A zero anchor creates a pending bill near today while keeping its date valid in every month.
        val day = anchorDay.takeIf { it > 0 } ?: today.dayOfMonth.coerceAtMost(28)
        val firstMonth = YearMonth.from(start)
        val firstDue = monthlyDueDate(firstMonth, day)
        val date = if (firstDue < start) monthlyDueDate(firstMonth.plusMonths(1), day) else firstDue
        return RecurringPlan(
            id = "demo-plan-${currency.lowercase(Locale.ROOT)}-$key",
            kind = kind,
            amount = amount.takeUnless { variable },
            currency = currency,
            party = party,
            category = category,
            startDate = date,
        )
    }

    fun payments(context: Context, plan: RecurringPlan, today: LocalDate): List<Transaction> = buildList {
        val currentMonth = YearMonth.from(today)
        var month = YearMonth.from(plan.startDate)
        while (month <= currentMonth) {
            val due = monthlyDueDate(month, plan.startDate.dayOfMonth)
            if (due <= today && (month < currentMonth || currentPaid)) {
                add(payment(context, plan, due))
            }
            month = month.plusMonths(1)
        }
    }

    private fun payment(context: Context, plan: RecurringPlan, due: LocalDate): Transaction {
        val adjustment = if (variable) (due.monthValue % 5 - 2) * amount / 12 else 0
        return Transaction(
            id = "demo-payment-${plan.id.removePrefix("demo-plan-")}-$due",
            kind = plan.kind,
            amount = amount + adjustment,
            currency = plan.currency,
            party = plan.party,
            category = plan.category,
            date = due,
            time = LocalTime.of(8, 15),
            description = note?.let(context::getString).orEmpty(),
            planId = plan.id,
            dueDate = due,
        )
    }
}

private val tryMarket = DemoMarket(
    currency = "TRY",
    spending = listOf(
        Spending("Çınar Market", "category_groceries", 74_500, R.string.demo_weekly_groceries),
        Spending("Mavi Fincan", "category_coffee", 14_250),
        Spending("Ada Sofrası", "category_dining", 58_900, R.string.demo_dinner),
        Spending("İstanbulkart", "category_transport", 11_200),
        Spending("Kent Kitabevi", "category_education", 32_980),
        Spending("Güneş Eczanesi", "category_health", 24_750),
        Spending("Rota Spor", "category_sport", 55_000),
        Spending("Kuzey Pet", "category_pets", 49_950),
        Spending("Yaka Giyim", "category_clothing", 109_900),
        Spending("Ege Yakıt", "category_fuel", 126_650),
    ),
    income = listOf(
        Spending("Atlas Tasarım", "category_freelance", 475_000, R.string.category_freelance),
        Spending("Kent Kitabevi", "category_refund", 18_900, R.string.category_refund),
        Spending("Arda", "category_gift_income", 110_000),
    ),
    plans = listOf(
        DemoPlan("salary", "Pera Atölye", "category_salary", INCOME, 3_650_000, 1, note = R.string.category_salary),
        DemoPlan("rent", "Lale Apartmanı", "category_rent", EXPENSE, 1_350_000, 5),
        DemoPlan("internet", "Sedir Net", "category_bill", EXPENSE, 59_900, 9, note = R.string.demo_internet_bill),
        DemoPlan(
            "electricity", "Trakya Enerji", "category_bill", EXPENSE, 84_500, 0,
            variable = true, currentPaid = false, note = R.string.demo_electricity,
        ),
        DemoPlan("dues", "Lale Yönetim", "category_bill", EXPENSE, 170_000, 3, currentPaid = false),
    ),
)

private val usdMarket = DemoMarket(
    currency = "USD",
    spending = listOf(
        Spending("Cedar Corner Grocery", "category_groceries", 12_850, R.string.demo_market_shopping),
        Spending("North Loop Cafe", "category_coffee", 995),
        Spending("Juniper Kitchen", "category_dining", 4_580, R.string.demo_dinner),
        Spending("Harbor Books", "category_education", 2_750, R.string.demo_bookstore),
        Spending("Loopstream", "category_subscription", 1_199),
        Spending("West Park Transit", "category_transport", 275),
        Spending("Studio West", "category_sport", 3_800),
        Spending("Maple Goods", "category_shopping", 7_289),
        Spending("Foxline Workshop", "category_repairs", 14_850),
    ),
    income = listOf(
        Spending("Cedar Studio", "category_freelance", 29_800, R.string.category_freelance),
        Spending("Maple Goods", "category_refund", 2_299, R.string.category_refund),
        Spending("Harbor Investments", "category_investment", 7_300),
    ),
    plans = listOf(
        DemoPlan("salary", "Harbor Labs", "category_salary", INCOME, 245_000, 1, note = R.string.category_salary),
        DemoPlan("studio", "West Park Studio", "category_rent", EXPENSE, 72_000, 9),
        DemoPlan("streaming", "Loopstream", "category_subscription", EXPENSE, 1_199, 7),
        DemoPlan("commission", "Cedar Studio", "category_freelance", INCOME, 46_500, 16, variable = true),
        DemoPlan("insurance", "Orchard Mutual", "category_insurance", EXPENSE, 9_800, 0, currentPaid = false),
    ),
    step = 2,
)

private val eurMarket = DemoMarket(
    currency = "EUR",
    spending = listOf(
        Spending("Linden Markt", "category_groceries", 8_450, R.string.demo_weekly_groceries),
        Spending("Atelier Koffie", "category_coffee", 675),
        Spending("Tramline", "category_transport", 805),
        Spending("Nova Bücher", "category_education", 2_890, R.string.demo_bookstore),
        Spending("Edera Pharmacy", "category_health", 1_825),
        Spending("Mosaik Kino", "category_entertainment", 1_490),
        Spending("Porto Verde", "category_travel", 15_000),
        Spending("Oliva Bistrot", "category_dining", 5_280, R.string.demo_dinner),
        Spending("Éclat Atelier", "category_personal_care", 4_250),
    ),
    income = listOf(
        Spending("Studio Linden", "category_freelance", 39_500, R.string.category_freelance),
        Spending("Nova Bücher", "category_refund", 1_685, R.string.category_refund),
        Spending("Noémie", "category_gift_income", 12_000),
    ),
    plans = listOf(
        DemoPlan("salary", "Atelier Nord", "category_salary", INCOME, 239_000, 1, note = R.string.category_salary),
        DemoPlan("rent", "Linden Loft", "category_rent", EXPENSE, 91_000, 5),
        DemoPlan("internet", "Mosaik Net", "category_bill", EXPENSE, 3_995, 12, note = R.string.demo_internet_bill),
        DemoPlan("royalties", "Studio Linden", "category_freelance", INCOME, 16_500, 18, variable = true),
        DemoPlan(
            "utility", "Edera Energia", "category_bill", EXPENSE, 10_500, 0,
            variable = true, currentPaid = false, note = R.string.demo_electricity,
        ),
    ),
    step = 2,
)

private val markets = listOf(tryMarket, usdMarket, eurMarket)

package com.finanstakip.app.demo

import android.content.Context
import androidx.annotation.StringRes
import com.finanstakip.app.R
import com.finanstakip.app.core.BankNotice
import com.finanstakip.app.core.formatMoney
import java.time.LocalDate
import java.time.LocalTime

private enum class DemoBank(val appName: String, val appPackage: String) {
    LINDEN("Linden Bank", "com.finanstakip.demo.linden"),
    ORBIT("Orbit Pay", "com.finanstakip.demo.orbit"),
    MAPLE("Maple Bank", "com.finanstakip.demo.maple"),
}

private data class DemoMoney(val amount: Long, val currency: String)

internal fun demoInbox(context: Context, today: LocalDate): List<BankNotice> = listOf(
    notice(
        "market", DemoBank.LINDEN, today, LocalTime.of(10, 14),
        context.getString(R.string.demo_notice_market), DemoMoney(76_450, "TRY"),
    ),
    context.paymentNotice(
        "subscription", DemoBank.ORBIT, today, LocalTime.of(8, 52),
        DemoMoney(1_299, "USD"), R.string.transaction_expense, R.string.category_subscription,
    ),
    context.paymentNotice(
        "transport", DemoBank.MAPLE, today.minusDays(1), LocalTime.of(17, 28),
        DemoMoney(2_440, "EUR"), R.string.transaction_expense, R.string.category_transport,
    ),
    notice(
        "online-limit", DemoBank.ORBIT, today.minusDays(1), LocalTime.of(13, 5),
        context.getString(R.string.demo_notice_online),
    ),
    context.paymentNotice(
        "freelance", DemoBank.ORBIT, today.minusDays(2), LocalTime.of(15, 40),
        DemoMoney(129_000, "USD"), R.string.transaction_income, R.string.category_freelance,
    ),
    notice(
        "transfer", DemoBank.LINDEN, today.minusDays(2), LocalTime.of(11, 36),
        context.getString(R.string.demo_notice_fast), DemoMoney(500_000, "TRY"),
    ),
    context.paymentNotice(
        "rent-income", DemoBank.MAPLE, today.minusDays(3), LocalTime.of(9, 23),
        DemoMoney(85_000, "EUR"), R.string.transaction_income, R.string.category_rental_income,
    ),
    notice(
        "offer", DemoBank.LINDEN, today.minusDays(4), LocalTime.of(14, 12),
        context.getString(R.string.demo_notice_offer),
    ),
)

private fun Context.paymentNotice(
    id: String,
    bank: DemoBank,
    date: LocalDate,
    time: LocalTime,
    money: DemoMoney,
    @StringRes kind: Int,
    @StringRes category: Int,
): BankNotice {
    val locale = resources.configuration.locales[0]
    val amount = formatMoney(money.amount, money.currency, locale)
    val message = "${getString(kind)} · $amount\n${getString(category)}"
    return notice(id, bank, date, time, message, money)
}

private fun notice(
    id: String,
    bank: DemoBank,
    date: LocalDate,
    time: LocalTime,
    message: String,
    money: DemoMoney? = null,
): BankNotice = BankNotice(
    id = "demo-notice-$id",
    appPackage = bank.appPackage,
    appName = bank.appName,
    message = message,
    date = date,
    time = time,
    amount = money?.amount,
    currency = money?.currency,
)

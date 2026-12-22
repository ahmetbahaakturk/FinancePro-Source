package com.finanstakip.app.core

import com.finanstakip.app.R
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale
import java.util.UUID

enum class TransactionKind(val label: Int, val incoming: Boolean) {
    EXPENSE(R.string.transaction_expense, false),
    INCOME(R.string.transaction_income, true),
    DEBT_PAID(R.string.transaction_debt_paid, false),
    DEBT_RECEIVED(R.string.transaction_debt_received, true);

    val isDebt: Boolean get() = this == DEBT_PAID || this == DEBT_RECEIVED

    internal fun categoryOrDefault(category: String?): String =
        category?.takeIf { it.isNotBlank() } ?: if (isDebt) "category_debt" else "category_other"
}

data class Transaction(
    val id: String = newId(),
    val kind: TransactionKind,
    val amount: Long,
    val currency: String,
    val party: String,
    val category: String? = kind.categoryOrDefault(null),
    val date: LocalDate,
    val time: LocalTime,
    val description: String = "",
    val attachments: List<Attachment> = emptyList(),
    val debtId: String? = null,
    val planId: String? = null,
    val dueDate: LocalDate? = null,
    val aiOrigin: Boolean = false,
    val aiMerchant: String = "",
    val aiChannel: String = "",
    val merchantEditedAt: Long = 0,
    val aiMerchantAlias: String = "",
)

data class TransactionArgs(
    val transactionId: String? = null,
    val debtId: String? = null,
    val noticeId: String? = null,
)

data class Debt(
    val id: String = newId(),
    val receivable: Boolean,
    val amount: Long,
    val currency: String,
    val party: String,
    val date: LocalDate,
    val dueDate: LocalDate? = null,
    val description: String = "",
    val attachments: List<Attachment> = emptyList(),
)

data class RecurringPlan(
    val id: String = newId(),
    val kind: TransactionKind,
    val amount: Long?,
    val currency: String,
    val party: String,
    val category: String?,
    val startDate: LocalDate,
    val active: Boolean = true,
)

data class SavedName(val id: String = newId(), val name: String, val category: String)
data class Attachment(val id: String, val name: String, val mimeType: String)

data class BankNotice(
    val id: String,
    val appPackage: String,
    val appName: String,
    val message: String,
    val date: LocalDate,
    val time: LocalTime,
    val amount: Long? = null,
    val currency: String? = null,
)

internal fun initialLanguage(locale: Locale = Locale.getDefault()): String = when (locale.language) {
    "tr", "es", "de", "fr", "ar" -> locale.language
    "pt" -> "pt-BR"
    "id", "in" -> "id"
    else -> "en"
}

data class Preferences(
    val language: String = initialLanguage(),
    val darkMode: Boolean? = null,
    val listCurrency: String? = null,
    val showIcons: Boolean = true,
    val showDetails: Boolean = true,
    val showDate: Boolean = true,
    val fontScale: Float = 1f,
    val trackedApps: Set<String> = emptySet(),
    val demoMode: Boolean = false,
)

data class FinanceState(
    val transactions: List<Transaction> = emptyList(),
    val debts: List<Debt> = emptyList(),
    val plans: List<RecurringPlan> = emptyList(),
    val names: List<SavedName> = emptyList(),
    val notices: List<BankNotice> = emptyList(),
    val settings: Preferences = Preferences(),
) {
    fun remaining(debt: Debt): Long = transactions.asSequence()
        .filter { it.debtId == debt.id }
        .fold(debt.amount) { remaining, payment -> (remaining - payment.amount).coerceAtLeast(0) }

    fun isRecorded(plan: RecurringPlan, dueDate: LocalDate): Boolean =
        transactions.any { it.planId == plan.id && it.dueDate == dueDate }
}

fun newId(): String = UUID.randomUUID().toString()

/** Uses the original anchor so February does not shift the following month's due date. */
fun monthlyDueDate(month: YearMonth, anchorDay: Int): LocalDate =
    month.atDay(minOf(anchorDay, month.lengthOfMonth()))

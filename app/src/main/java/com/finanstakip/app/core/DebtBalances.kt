package com.finanstakip.app.core

import java.time.LocalDateTime

internal data class DebtBalance(val debt: Debt, val remaining: Long, val closedAt: LocalDateTime?)

internal fun FinanceState.debtBalances(): List<DebtBalance> {
    val paymentsByDebt = transactions.filter { it.debtId != null }.groupBy { it.debtId }
    return debts.map { debt ->
        val payments = paymentsByDebt[debt.id].orEmpty()
        val remaining = payments.fold(debt.amount) { balance, payment ->
            (balance - payment.amount).coerceAtLeast(0)
        }
        val closedAt = if (remaining == 0L) {
            payments.maxOfOrNull { it.date.atTime(it.time) }
        } else null
        DebtBalance(debt, remaining, closedAt)
    }
}

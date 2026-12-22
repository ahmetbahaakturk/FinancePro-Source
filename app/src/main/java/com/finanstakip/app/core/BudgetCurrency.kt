package com.finanstakip.app.core

internal data class BudgetCurrency(val options: List<String>, val selected: String)

internal fun FinanceState.entryCurrencyChoices(selected: String): List<String> {
    val used = buildSet {
        transactions.forEach { add(it.currency) }
        debts.forEach { add(it.currency) }
        plans.forEach { add(it.currency) }
    }
    return supportedCurrencies.sortedWith(compareBy<String> { it != selected }.thenBy { it !in used }.thenBy { it })
}

internal fun FinanceState.budgetCurrency(): BudgetCurrency {
    val options = (
        transactions.asSequence().map { it.currency } +
            plans.asSequence().filter { it.active }.map { it.currency }
        ).distinct().sortedWith(compareBy<String> { it != "TRY" }.thenBy { it }).toList()
    val selected = settings.listCurrency?.takeIf { it in options } ?: options.firstOrNull() ?: defaultCurrency()
    return BudgetCurrency(options, selected)
}

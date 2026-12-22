package com.finanstakip.app.forms

import com.finanstakip.app.core.Category
import com.finanstakip.app.core.SavedName
import com.finanstakip.app.core.Transaction
import com.finanstakip.app.core.TransactionKind
import com.finanstakip.app.core.categoriesFor

internal data class PartyShortcut(val name: String, val category: Category)

private const val SHORTCUT_LIMIT = 3
private val transactionOrder = compareBy<Transaction> { it.date }.thenBy { it.time }.thenBy { it.id }

private class PartyUsage(var latest: Transaction) {
    var count = 0
    var lastCategorized: Transaction? = null

    fun record(transaction: Transaction, categories: Map<String, Category>) {
        count++
        if (transactionOrder.compare(transaction, latest) > 0) latest = transaction
        val previous = lastCategorized
        val isLatestCategory = previous == null || transactionOrder.compare(transaction, previous) > 0
        if (transaction.category in categories && isLatestCategory) {
            lastCategorized = transaction
        }
    }
}

/**
 * Ranks counterparties within one transaction kind across currencies. A saved category takes precedence over
 * the last compatible category in history. Saved contacts also fill unused slots when a budget has little history.
 */
internal fun frequentParties(
    transactions: List<Transaction>,
    names: List<SavedName>,
    kind: TransactionKind,
): List<PartyShortcut> {
    if (kind.isDebt) return emptyList()
    val categories = categoriesFor(kind).associateBy { it.key }
    val saved = sortedMapOf<String, PartyShortcut>(String.CASE_INSENSITIVE_ORDER)
    for (entry in names) {
        val name = entry.name.trim()
        val category = categories[entry.category] ?: continue
        if (name.isNotEmpty()) saved.putIfAbsent(name, PartyShortcut(name, category))
    }
    val usage = sortedMapOf<String, PartyUsage>(String.CASE_INSENSITIVE_ORDER)
    for (transaction in transactions) {
        if (transaction.kind != kind) continue
        val name = transaction.party.trim()
        if (name.isNotEmpty()) usage.getOrPut(name) { PartyUsage(transaction) }.record(transaction, categories)
    }
    val usageOrder = compareByDescending<PartyUsage> { it.count }
        .thenByDescending { it.latest.date }
        .thenByDescending { it.latest.time }
    val result = mutableListOf<PartyShortcut>()
    for (party in usage.values.sortedWith(usageOrder)) {
        val name = party.latest.party.trim()
        val shortcut = saved.remove(name) ?: categories[party.lastCategorized?.category]?.let {
            PartyShortcut(name, it)
        }
        if (shortcut != null) result += shortcut
        if (result.size == SHORTCUT_LIMIT) return result
    }
    return result + saved.values.take(SHORTCUT_LIMIT - result.size)
}

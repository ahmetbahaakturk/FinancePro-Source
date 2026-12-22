package com.finanstakip.app.core

import java.text.Normalizer
import java.util.Locale

internal data class MerchantRule(val alias: String, val kind: String, val party: String, val category: String, val ownerDefined: Boolean, val rootAlias: String = alias)

private val marks = Regex("""\p{M}+""")
private val spaces = Regex("""\s+""")
internal fun merchantKey(label: String): String = marks.replace(Normalizer.normalize(label, Normalizer.Form.NFKD), "")
    .lowercase(Locale.ROOT).replace('ı', 'i').trim().replace(spaces, " ")

internal fun validAiCategory(kind: String, category: String): Boolean = when (kind) {
    "income" -> incomeCategories.any { it.key == category }
    "expense" -> expenseCategories.any { it.key == category }
    else -> false
}

internal data class MerchantIdentity(val kind: TransactionKind, val key: String)

internal data class PossibleMerchant(
    val id: MerchantIdentity,
    val alias: String,
    val party: String,
    val category: String,
    val count: Int,
)

private val newestFirst = compareByDescending<Transaction> { it.date }.thenByDescending { it.time }.thenBy { it.id }

private fun Transaction.rootAlias() = aiMerchantAlias.ifBlank { aiMerchant }

private fun Transaction.merchantIdentity(): MerchantIdentity? {
    if (!aiOrigin || kind.isDebt || aiMerchant.isBlank()) return null
    val key = merchantKey(rootAlias())
    return if (key.isEmpty()) null else MerchantIdentity(kind, key)
}

private fun FinanceState.savedRules(): List<MerchantRule> = names.flatMap { person ->
    listOf("income", "expense").filter { validAiCategory(it, person.category) }
        .map { MerchantRule(person.name, it, person.name, person.category, true) }
}

private fun MerchantIdentity.wireKind() = if (kind.incoming) "income" else "expense"

private data class MerchantHistory(
    val id: MerchantIdentity,
    val rows: List<Transaction>,
    val latest: Transaction,
    val choice: MerchantRule,
    val correctedAt: Long,
) {
    fun needsReview(): Boolean = !choice.ownerDefined || rows.any { it.category != choice.category || it.party != choice.party }

    fun suggestion() = PossibleMerchant(id, choice.rootAlias, choice.party, choice.category, rows.size)

    fun aliasRules(): List<MerchantRule> =
        (listOf(choice.rootAlias) + rows.map { it.aiMerchant }).distinctBy(::merchantKey).map { choice.copy(alias = it) }
}

private fun FinanceState.merchantHistories(saved: List<MerchantRule>): List<MerchantHistory> {
    val favorites = saved.associateBy { it.kind to merchantKey(it.alias) }
    val groups = transactions.mapNotNull { row -> row.merchantIdentity()?.let { it to row } }
        .groupBy({ it.first }, { it.second })
    return groups.map { (id, rows) ->
        val kind = id.wireKind()
        val correction = rows.filter { it.merchantEditedAt > 0 && validAiCategory(kind, it.category.orEmpty()) }
            .maxWithOrNull(compareBy<Transaction> { it.merchantEditedAt }.thenBy { it.id })
        val savedName = favorites[kind to id.key]
        val latest = rows.minWith(newestFirst)
        val root = latest.rootAlias()
        val party = correction?.party ?: savedName?.party ?: latest.party.ifBlank { latest.aiMerchant }
        val category = correction?.category ?: savedName?.category ?: latest.category?.takeIf { validAiCategory(kind, it) }
            ?: "category_other"
        MerchantHistory(id, rows, latest, MerchantRule(root, kind, party, category, correction != null || savedName != null),
            correction?.merchantEditedAt ?: 0L)
    }
}

internal fun FinanceState.merchantRules(): List<MerchantRule> {
    val saved = savedRules()
    val histories = merchantHistories(saved).sortedWith(compareByDescending<MerchantHistory> { it.correctedAt }
        .thenByDescending { it.latest.date }.thenByDescending { it.latest.time }.thenBy { it.id.key })
    val rules = histories.flatMap { it.aliasRules() }
    return (rules.filter { it.ownerDefined } + saved + rules.filterNot { it.ownerDefined })
        .distinctBy { it.kind to merchantKey(it.alias) }
}

internal fun FinanceState.possibleMerchants(): List<PossibleMerchant> =
    merchantHistories(savedRules()).filter { it.needsReview() }.map { it.suggestion() }
        .sortedWith(compareByDescending<PossibleMerchant> { it.count }.thenBy { it.id.key }.thenBy { it.id.kind })

/** Re-evaluate under the repository write lock so imports racing with review receive the same choice. */
internal fun FinanceState.withMerchantMatch(id: MerchantIdentity, party: String, category: String): FinanceState? {
    if (party.isBlank() || id.kind.isDebt || !validAiCategory(id.wireKind(), category)) return null
    if (possibleMerchants().none { it.id == id }) return null
    val editedAt = System.currentTimeMillis()
    return copy(transactions = transactions.map { row ->
        if (row.merchantIdentity() == id) row.copy(party = party, category = category, merchantEditedAt = editedAt)
        else row
    })
}

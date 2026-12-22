package com.finanstakip.app.core

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

internal data class LiveMoney(val minor: Long, val currency: String)

internal val liveAmounts = 1L..999_999_999_999_999L
internal val liveMoments = 946_684_800_000L..4_102_444_800_000L
internal fun LiveMoney.isSupported(): Boolean =
    minor in liveAmounts && currency in supportedCurrencies && currency != "XTS" && currency != "XXX"

internal data class LiveEvidence(
    val id: String, val revision: Long, val received: Long, val reference: String?, val amounts: List<LiveMoney>,
    val channel: String, val source: String, val clues: List<String>, val fromMessage: Boolean,
)

internal data class LiveGroup(
    val events: List<LiveEvidence>, val action: String, val kind: String, val money: LiveMoney,
    val target: String?, val category: String, val merchant: String, val alias: String,
)

internal data class LiveDecision(val groups: List<LiveGroup>, val fingerprint: String)

internal fun parseLiveDecision(batchId: String, rawEvents: JSONArray, rawGroups: JSONArray): LiveDecision {
    requireLiveUuid(batchId)
    require(rawEvents.length() in 1..12 && rawGroups.length() in 1..rawEvents.length())
    val events = (0 until rawEvents.length()).map { readLiveEvidence(rawEvents.getJSONObject(it)) }
    val byId = events.associateBy { it.id }
    require(byId.size == events.size)
    val groups = (0 until rawGroups.length()).map { readLiveGroup(rawGroups.getJSONObject(it), byId) }
    val assigned = groups.flatMap { group -> group.events.map { it.id } }
    require(assigned.size == events.size && assigned.toSet() == byId.keys)
    val canonical = events.sortedBy { it.id }.joinToString("\n") {
        listOf(it.id, it.revision, it.received, it.reference, it.channel, it.source, it.clues.sorted(),
            it.amounts.map { money -> "${money.currency}:${money.minor}" }.sorted()).joinToString("|")
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
    return LiveDecision(groups, digest.joinToString("") { "%02x".format(it) })
}

private val hashPattern = Regex("[0-9a-f]{64}")
private val allowedClues = setOf("purchase", "credit", "debit", "transfer", "own", "refund", "salary",
    "completed", "pending", "declined", "balance", "fee")

private fun readLiveEvidence(event: JSONObject): LiveEvidence {
    val signals = event.getJSONObject("signals")
    val amounts = signals.getJSONArray("amounts")
    val fromMessage = signals.optBoolean("from_message", false)
    require(amounts.length() in (if (fromMessage) 0 else 1)..4)
    val money = (0 until amounts.length()).map {
        val amount = amounts.getJSONObject(it)
        LiveMoney(amount.integer("amount_minor"), amount.getString("currency")).also { value ->
            require(value.isSupported())
        }
    }
    val clues = signals.getJSONArray("clues").strings()
    require(clues.isNotEmpty() && clues.distinct().size == clues.size && clues.all { it in allowedClues })
    return LiveEvidence(
        requireLiveUuid(event.getString("id")), event.integer("revision").also { require(it in 1L..Int.MAX_VALUE.toLong()) },
        event.integer("received_at_ms").also { require(it in liveMoments) },
        signals.nullableString("reference")?.also { require(hashPattern.matches(it)) }, money,
        event.getString("channel").also { require(it == "sms" || it == "bank_push") },
        event.getString("source_id").also { require(hashPattern.matches(it)) }, clues, fromMessage,
    )
}

private fun readLiveGroup(raw: JSONObject, byId: Map<String, LiveEvidence>): LiveGroup {
    val ids = raw.getJSONArray("event_ids").strings()
    require(ids.isNotEmpty() && ids.size <= byId.size)
    val group = LiveGroup(
        ids.map { requireNotNull(byId[it]) }, raw.getString("action"), raw.getString("kind"),
        LiveMoney(raw.integer("amount_minor"), raw.getString("currency")),
        raw.nullableString("target")?.let(::requireLiveUuid), raw.getString("category"),
        raw.optString("merchant", ""), raw.optString("matched_alias", ""),
    )
    val fromMessages = group.events.all { it.fromMessage }
    require(listOf(group.merchant, group.alias).all { it.length <= 192 && it.none(Char::isISOControl) })
    require(fromMessages || (group.merchant.isEmpty() && group.alias.isEmpty()))
    if (group.action == "ignore" || group.action == "pending") {
        require(group.kind == "none" && group.money == LiveMoney(0, "") && group.target == null && group.category.isEmpty())
        return group
    }
    require(group.events.all {
        it.amounts.singleOrNull() == group.money && "completed" in it.clues && "pending" !in it.clues && "declined" !in it.clues
    })
    if (group.events.size > 1) {
        val shared = group.events.first().reference
        val crossChannel = fromMessages && shared == null && group.events.size == 2 &&
            group.events.map { it.channel }.distinct().size == 2 && group.merchant.isNotBlank()
        require((shared != null || crossChannel) && group.events.all { it.reference == shared })
    }
    when (group.action) {
        "create" -> {
            require(group.target == null && group.kind in setOf("income", "expense"))
            val supported = if (fromMessages) validAiCategory(group.kind, group.category) else when (group.category) {
                "category_other" -> true
                "category_salary" -> group.kind == "income" && group.events.any { "salary" in it.clues }
                "category_refund" -> group.kind == "income" && group.events.any { "refund" in it.clues }
                else -> false
            }
            require(supported)
        }
        "attach" -> require(group.target != null && group.kind in setOf("income", "expense", "transfer") && group.category.isEmpty())
        "neutral" -> require(group.kind == "transfer" && group.target == null && group.category.isEmpty())
        else -> throw IllegalArgumentException("Unknown reconciliation action")
    }
    return group
}

internal fun requireLiveUuid(id: String): String {
    require(id.length == 36 && id != "00000000-0000-0000-0000-000000000000" && UUID.fromString(id).toString() == id)
    return id
}

private fun JSONObject.nullableString(key: String): String? {
    val value = get(key)
    if (value === JSONObject.NULL) return null
    require(value is String)
    return value
}

private fun JSONArray.strings() = (0 until length()).map { get(it) as? String ?: throw IllegalArgumentException("Expected text") }

private fun JSONObject.integer(key: String): Long = when (val n = get(key)) {
    is Int -> n.toLong()
    is Long -> n
    else -> throw IllegalArgumentException("Expected integer")
}

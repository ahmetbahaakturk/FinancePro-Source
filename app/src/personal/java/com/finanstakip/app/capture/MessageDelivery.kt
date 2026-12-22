package com.finanstakip.app.capture

import com.finanstakip.app.core.FinanceState
import com.finanstakip.app.core.merchantRules
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** Keep the membership stable across retries even if the owner changes a merchant preference. */
internal fun CaptureBatch.deliveryParts(): List<CaptureBatch> {
    if (events.none { it.isMessage }) return listOf(this)
    val parts = mutableListOf<MutableList<CaptureEvent>>()
    var bytes = 0
    for (event in events) {
        val cost = event.encode().toByteArray().size + 256
        val group = parts.lastOrNull()
        if (group == null || group.first().isMessage != event.isMessage || bytes + cost > 20_000) {
            parts.add(mutableListOf())
            bytes = 0
        }
        parts.last().add(event)
        bytes += cost
    }
    return parts.map { entries ->
        val seed = id + "/payment-v2/" + entries.joinToString(",") { it.id }
        CaptureBatch(UUID.nameUUIDFromBytes(seed.toByteArray(Charsets.UTF_8)).toString(), entries)
    }
}

internal fun messageRequest(batch: CaptureBatch, current: FinanceState): JSONObject {
    val events = JSONArray()
    batch.events.forEach { e ->
        events.put(eventHeader(e).put("message", JSONObject(e.text).getString("message")))
    }
    val rules = JSONArray()
    for (rule in current.merchantRules()) {
        if (rules.length() >= 32) break
        if (rule.alias.length !in 1..96 || rule.alias.any(Char::isISOControl)) continue
        val value = JSONObject().put("alias", rule.alias).put("kind", rule.kind)
        if (rules.toString().toByteArray().size + value.toString().toByteArray().size > 6000) break
        rules.put(value)
    }
    val prior = JSONArray()
    val start = batch.events.minOf { it.receivedAtMillis } - 600_000
    val end = batch.events.maxOf { it.receivedAtMillis } + 600_000
    current.transactions.asSequence().filter { it.aiChannel in setOf("sms", "bank_push") && it.aiMerchant.length in 1..96 }
        .map { it to it.date.atTime(it.time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        .filter { (_, time) -> time in start..end }.sortedByDescending { it.second }.take(12)
        .forEach { (record, time) ->
            prior.put(JSONObject().put("id", record.id).put("kind", if (record.kind.incoming) "income" else "expense")
                .put("amount_minor", record.amount).put("currency", record.currency).put("merchant", record.aiMerchant)
                .put("channel", record.aiChannel).put("received_at_ms", time))
        }
    val input = JSONObject().put("events", events).put("rules", rules).put("prior", prior)
    while (input.toString().toByteArray().size > 32_000 && rules.length() > 0) rules.remove(rules.length() - 1)
    while (input.toString().toByteArray().size > 32_000 && prior.length() > 0) prior.remove(prior.length() - 1)
    return input
}

/** Translate the checked model result into the existing atomic ledger/receipt operation. */
internal fun normalizeMessageReply(batch: CaptureBatch, groups: JSONArray): Pair<JSONArray, JSONArray> {
    val headers = JSONArray()
    batch.events.forEach { headers.put(eventHeader(it)) }
    return ledgerMessageResult(headers, groups, batch.events.map { JSONObject(it.text).getString("message") })
}

/** Recovery receives verified group decisions and event headers, without a copy of the source text. */
internal fun ledgerMessageResult(headers: JSONArray, groups: JSONArray, sourceTexts: List<String>? = null): Pair<JSONArray, JSONArray> {
    val events = JSONArray()
    val booked = JSONArray()
    val seen = mutableSetOf<Int>()
    for (i in 0 until groups.length()) {
        val g = groups.getJSONObject(i)
        val indices = g.getJSONArray("events")
        val kind = g.getString("kind")
        val action = when (kind) {
            "income", "expense" -> if (g.optString("target").isEmpty()) "create" else "attach"
            "transfer" -> "neutral"
            "pending", "ignore" -> kind
            else -> error("Invalid payment decision")
        }
        val monetary = action in setOf("create", "attach", "neutral")
        val merchant = g.getString("merchant")
        val reference = g.getString("reference")
        val ids = JSONArray()
        val texts = mutableListOf<String>()
        require(indices.length() in 1..headers.length())
        for (j in 0 until indices.length()) {
            val index = (indices.get(j) as Int) - 1
            require(index in 0 until headers.length() && seen.add(index))
            val header = JSONObject(headers.getJSONObject(index).toString())
            sourceTexts?.get(index)?.let { text ->
                texts.add(text)
                require(reference.isEmpty() || text.contains(reference))
            }
            val hash = reference.takeIf(String::isNotEmpty)?.let {
                if (sourceTexts == null) it else SignalIdentity.digest("reference", it.lowercase(Locale.ROOT))
            }
            val amounts = JSONArray()
            if (monetary) amounts.put(JSONObject().put("amount_minor", g.get("amount_minor")).put("currency", g.get("currency")))
            val signals = JSONObject().put("from_message", true).put("amounts", amounts)
                .put("clues", JSONArray().put(if (monetary) "completed" else "pending"))
                .put("reference", hash ?: JSONObject.NULL)
            events.put(header.put("signals", signals))
            ids.put(header.getString("id"))
        }
        if (monetary && sourceTexts != null) {
            val quote = g.getString("amount_quote")
            require(quote.isNotEmpty() && texts.any { it.contains(quote) })
            require(merchant.isEmpty() || texts.any { it.contains(merchant) })
            if (texts.size > 1 && reference.isEmpty()) require(merchant.isNotEmpty() && texts.all { it.contains(merchant, true) })
        }
        booked.put(JSONObject().put("event_ids", ids).put("action", action).put("kind", if (monetary) kind else "none")
            .put("amount_minor", g.get("amount_minor")).put("currency", g.get("currency")).put("target", g.optString("target").takeIf(String::isNotEmpty) ?: JSONObject.NULL)
            .put("category", if (action == "attach") "" else g.getString("category")).put("merchant", merchant).put("matched_alias", g.getString("matched_alias")))
    }
    require(seen.size == headers.length())
    return events to booked
}

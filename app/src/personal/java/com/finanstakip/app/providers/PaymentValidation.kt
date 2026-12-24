package com.finanstakip.app.providers

import com.finanstakip.app.core.LiveMoney
import com.finanstakip.app.core.isSupported
import com.finanstakip.app.core.parseAmount
import java.util.Locale
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun JSONObject.only(vararg fields: String) = JSONObject().also { item ->
    fields.forEach { item.put(it, get(it)) }
}

// Construct new objects so a future local metadata field cannot silently enter a model request.
internal fun modelInput(input: JSONObject, categories: JSONObject): JSONObject {
    val events = input.getJSONArray("events").objects().mapIndexed { i, event ->
        event.only("channel", "received_at_ms", "message").put("number", i + 1)
    }
    val rules = input.getJSONArray("rules").objects().map { it.only("alias", "kind") }
    val prior = input.getJSONArray("prior").objects().map {
        it.only("kind", "amount_minor", "currency", "merchant", "channel", "received_at_ms")
    }
    return JSONObject().put("events", JSONArray(events)).put("prior", JSONArray(prior))
        .put("known_merchants", JSONArray(rules)).put("categories", categories)
}

private val locales = listOf(Locale.US, Locale.GERMANY, Locale.FRANCE, Locale.forLanguageTag("ar-EG"))

internal fun validateGroups(input: JSONObject, groups: JSONArray, categories: JSONObject) {
    val events = input.getJSONArray("events").objects()
    val assigned = mutableSetOf<Int>()
    val targets = mutableSetOf<Int>()
    require(events.size in 1..12 && groups.length() in 1..events.size)
    for (item in groups.objects()) {
        require(!item.has("target"))
        val indices = item.getJSONArray("events")
        require(indices.length() in 1..events.size)
        val sources = (0 until indices.length()).map {
            val index = (indices.get(it) as Int) - 1
            require(index in events.indices && assigned.add(index))
            events[index]
        }
        val prior = item.get("prior") as Int
        val kind = item.get("kind") as String
        val amount = item.get("amount_minor")
        require(amount is Int || amount is Long)
        val minor = (amount as Number).toLong()
        val currency = item.get("currency") as String
        val merchant = item.get("merchant") as String
        val alias = item.get("matched_alias") as String
        val quote = item.get("amount_quote") as String
        val reference = item.get("reference") as String
        val category = item.get("category") as String
        if (kind in setOf("pending", "ignore")) {
            require(minor == 0L && prior == 0 && listOf(currency, merchant, alias, quote, reference, category).all { it.isEmpty() })
            continue
        }
        require(LiveMoney(minor, currency).isSupported() && quote.length in 1..48)
        require(locales.any { parseAmount(quote, currency, it) == minor })
        val quoted = Regex("(?<![0-9.,])" + Regex.escape(quote) + "(?![0-9]|[.,][0-9])")
        require(sources.any { quoted.containsMatchIn(it.getString("message")) })
        require(merchant.length <= 96 && sources.any { it.getString("message").contains(merchant) })
        require(reference.length <= 96 && sources.all { it.getString("message").contains(reference) })
        if (kind == "transfer") require(category.isEmpty() && alias.isEmpty() && prior == 0)
        else {
            require(kind == "expense" || kind == "income")
            val valid = categories.getJSONArray(kind)
            require((0 until valid.length()).any { valid.getString(it) == category })
        }
        require(alias.isEmpty() || input.getJSONArray("rules").objects().any {
            it.getString("alias") == alias && it.getString("kind") == kind
        })
        if (prior != 0) {
            require(prior > 0 && targets.add(prior))
            val match = input.getJSONArray("prior").getJSONObject(prior - 1)
            require(match.getString("kind") == kind && match.getString("currency") == currency &&
                match.getLong("amount_minor") == minor && merchant.isNotBlank() &&
                merchant.equals(match.getString("merchant"), ignoreCase = true))
            require(sources.all {
                it.getString("channel") != match.getString("channel") &&
                    abs(it.getLong("received_at_ms") - match.getLong("received_at_ms")) <= 600_000
            })
            item.put("target", match.getString("id"))
        }
    }
    require(assigned.size == events.size)
}

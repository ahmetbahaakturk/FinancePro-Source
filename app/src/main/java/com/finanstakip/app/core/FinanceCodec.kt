package com.finanstakip.app.core

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

internal data class StoredRecord(val type: String, val id: String, val data: String)

internal object FinanceCodec {
    fun encode(state: FinanceState): List<StoredRecord> = buildList {
        state.transactions.forEach { add(transactionRecord(it)) }
        state.debts.forEach { add(record("debt", it.id, encodeDebt(it))) }
        state.plans.forEach { add(record("plan", it.id, encodePlan(it))) }
        state.names.forEach { name ->
            add(record("name", name.id, json("name" to name.name, "category" to name.category)))
        }
        state.notices.forEach { add(record("notice", it.id, encodeNotice(it))) }
        add(record("settings", "settings", encodeSettings(state.settings)))
    }

    fun decode(records: List<StoredRecord>): FinanceState {
        val groups = records.groupBy { it.type }
        return FinanceState(
            transactions = groups.read("transaction", ::decodeTransaction),
            debts = groups.read("debt", ::decodeDebt),
            plans = groups.read("plan", ::decodePlan),
            names = groups.read("name") { row, data ->
                SavedName(row, data.getString("name"), data.getString("category"))
            },
            notices = groups.read("notice", ::decodeNotice).sortedWith(
                compareByDescending<BankNotice> { it.date }.thenByDescending { it.time },
            ),
            settings = groups.read("settings") { _, data -> decodeSettings(data) }.firstOrNull() ?: Preferences(),
        )
    }

    fun transactionRecord(value: Transaction): StoredRecord = record("transaction", value.id, encodeTransaction(value))

    private fun encodeTransaction(value: Transaction) = json(
        "kind" to value.kind.name, "amount" to value.amount, "currency" to value.currency,
        "party" to value.party, "category" to value.category, "date" to value.date.toString(),
        "time" to value.time.toString(), "description" to value.description,
        "attachments" to encodeAttachments(value.attachments), "debtId" to value.debtId,
        "planId" to value.planId, "dueDate" to value.dueDate?.toString(), "aiOrigin" to value.aiOrigin,
    ).apply {
        if (value.aiMerchant.isNotEmpty()) put("aiMerchant", value.aiMerchant)
        if (value.aiMerchantAlias.isNotEmpty()) put("aiMerchantAlias", value.aiMerchantAlias)
        if (value.aiChannel.isNotEmpty()) put("aiChannel", value.aiChannel)
        if (value.merchantEditedAt > 0) put("merchantEditedAt", value.merchantEditedAt)
    }

    private fun decodeTransaction(id: String, data: JSONObject) = Transaction(
        id = id, kind = data.kind(), amount = data.getLong("amount"),
        currency = data.getString("currency"), party = data.getString("party"),
        category = data.kind().categoryOrDefault(data.stringOrNull("category")), date = data.date("date"),
        time = LocalTime.parse(data.getString("time")), description = data.optString("description"),
        attachments = decodeAttachments(data.optJSONArray("attachments")), debtId = data.stringOrNull("debtId"),
        planId = data.stringOrNull("planId"), dueDate = data.optionalDate("dueDate"),
        aiOrigin = data.optBoolean("aiOrigin", false),
        aiMerchantAlias = data.optString("aiMerchantAlias", ""),
        aiMerchant = data.optString("aiMerchant", ""), aiChannel = data.optString("aiChannel", ""), merchantEditedAt = data.optLong("merchantEditedAt", 0),
    )

    private fun encodeDebt(value: Debt) = json(
        "receivable" to value.receivable, "amount" to value.amount, "currency" to value.currency,
        "party" to value.party, "date" to value.date.toString(), "dueDate" to value.dueDate?.toString(),
        "description" to value.description, "attachments" to encodeAttachments(value.attachments),
    )

    private fun decodeDebt(id: String, data: JSONObject) = Debt(
        id = id, receivable = data.getBoolean("receivable"), amount = data.getLong("amount"),
        currency = data.getString("currency"), party = data.getString("party"), date = data.date("date"),
        dueDate = data.optionalDate("dueDate"), description = data.optString("description"),
        attachments = decodeAttachments(data.optJSONArray("attachments")),
    )

    private fun encodePlan(value: RecurringPlan) = json(
        "kind" to value.kind.name, "amount" to value.amount, "currency" to value.currency,
        "party" to value.party, "category" to value.category, "startDate" to value.startDate.toString(),
        "active" to value.active,
    )

    private fun decodePlan(id: String, data: JSONObject) = RecurringPlan(
        id = id, kind = data.kind(), amount = data.longOrNull("amount"), currency = data.getString("currency"),
        party = data.getString("party"), category = data.stringOrNull("category"),
        startDate = data.date("startDate"), active = data.optBoolean("active", true),
    )

    private fun encodeNotice(value: BankNotice) = json(
        "appPackage" to value.appPackage, "appName" to value.appName, "message" to value.message,
        "date" to value.date.toString(), "time" to value.time.toString(),
        "amount" to value.amount, "currency" to value.currency,
    )

    private fun decodeNotice(id: String, data: JSONObject) = BankNotice(
        id = id, appPackage = data.getString("appPackage"), appName = data.getString("appName"),
        message = data.getString("message"), date = data.date("date"),
        time = LocalTime.parse(data.getString("time")), amount = data.longOrNull("amount"),
        currency = data.stringOrNull("currency"),
    )

    private fun encodeSettings(value: Preferences) = json(
        "language" to value.language, "darkMode" to value.darkMode, "listCurrency" to value.listCurrency,
        "showIcons" to value.showIcons, "showDetails" to value.showDetails, "showDate" to value.showDate,
        "fontScale" to value.fontScale.toDouble(), "trackedApps" to JSONArray(value.trackedApps.sorted()),
        "demoMode" to value.demoMode,
    )

    private fun decodeSettings(data: JSONObject) = Preferences(
        language = data.optString("language", initialLanguage()),
        darkMode = if (data.isNull("darkMode")) null else data.getBoolean("darkMode"),
        listCurrency = data.stringOrNull("listCurrency"),
        showIcons = data.optBoolean("showIcons", true), showDetails = data.optBoolean("showDetails", true),
        showDate = data.optBoolean("showDate", true), fontScale = data.optDouble("fontScale", 1.0).toFloat(),
        trackedApps = data.optJSONArray("trackedApps").items { array, index -> array.getString(index) }.toSet(),
        demoMode = data.optBoolean("demoMode"),
    )

    private fun encodeAttachments(values: List<Attachment>) = JSONArray().apply {
        values.forEach { file -> put(json("id" to file.id, "name" to file.name, "mimeType" to file.mimeType)) }
    }

    private fun decodeAttachments(data: JSONArray?) = data.items { array, index ->
        val value = array.getJSONObject(index)
        Attachment(value.getString("id"), value.getString("name"), value.getString("mimeType"))
    }

    private fun <T> JSONArray?.items(decode: (JSONArray, Int) -> T): List<T> =
        if (this == null) emptyList() else List(length()) { decode(this, it) }

    private fun <T> Map<String, List<StoredRecord>>.read(
        type: String,
        decode: (String, JSONObject) -> T,
    ): List<T> = get(type).orEmpty().map { decode(it.id, JSONObject(it.data)) }

    private fun JSONObject.kind() = TransactionKind.valueOf(getString("kind"))
    private fun JSONObject.date(key: String) = LocalDate.parse(getString(key))
    private fun JSONObject.optionalDate(key: String) = stringOrNull(key)?.let(LocalDate::parse)
    private fun JSONObject.stringOrNull(key: String) = if (isNull(key)) null else getString(key)
    private fun JSONObject.longOrNull(key: String) = if (isNull(key)) null else getLong(key)
    private fun json(vararg pairs: Pair<String, Any?>) = JSONObject().apply {
        pairs.forEach { (key, value) -> put(key, value ?: JSONObject.NULL) }
    }
    private fun record(type: String, id: String, data: JSONObject) = StoredRecord(type, id, data.toString())
}

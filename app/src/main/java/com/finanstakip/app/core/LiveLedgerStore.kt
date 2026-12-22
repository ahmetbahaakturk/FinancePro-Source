package com.finanstakip.app.core

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

internal fun createLiveLedgerTables(db: SQLiteDatabase) {
    db.execSQL("CREATE TABLE live_batches (id TEXT PRIMARY KEY NOT NULL, fingerprint TEXT NOT NULL)")
    db.execSQL("""
        CREATE TABLE live_movements (
            id TEXT PRIMARY KEY NOT NULL, kind TEXT NOT NULL, amount_minor INTEGER NOT NULL,
            currency TEXT NOT NULL, received_at_ms INTEGER NOT NULL, reference TEXT
        )
    """.trimIndent())
    db.execSQL("CREATE INDEX live_reference ON live_movements(reference)")
    db.execSQL("CREATE INDEX live_recent ON live_movements(received_at_ms DESC)")
    db.execSQL("""
        CREATE TABLE live_evidence (
            event_id TEXT NOT NULL, revision INTEGER NOT NULL, movement_id TEXT,
            PRIMARY KEY (event_id, revision)
        )
    """.trimIndent())
}

/** The original receipt survives budget edits. Replayed evidence can never recreate or overwrite a user's row. */
internal class LiveLedgerStore(private val database: FinanceDatabase) {
    private val columns = "id, kind, amount_minor, currency, received_at_ms, reference"

    fun prior(current: FinanceState): JSONArray {
        val result = JSONArray()
        val automated = database.readableDatabase.rawQuery("""
            SELECT $columns FROM live_movements m WHERE kind = 'transfer' OR EXISTS
                (SELECT 1 FROM records r WHERE r.type = 'transaction' AND r.id = m.id)
            ORDER BY received_at_ms DESC, id LIMIT 32
        """.trimIndent(), null).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.movement()) }
        }
        val manual = current.transactions.asSequence().filter { !it.aiOrigin && !it.kind.isDebt }
            .filter { LiveMoney(it.amount, it.currency).isSupported() && runCatching { requireLiveUuid(it.id) }.isSuccess }
            .map {
                Movement(it.id, if (it.kind.incoming) "income" else "expense", LiveMoney(it.amount, it.currency),
                    it.date.atTime(it.time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), null)
            }
        (automated.asSequence() + manual).filter { it.received in liveMoments }
            .sortedWith(compareByDescending<Movement> { it.received }.thenBy { it.id }).take(32)
            .forEach { result.put(it.toPrior()) }
        return result
    }

    fun apply(batchId: String, events: JSONArray, groups: JSONArray, current: FinanceState): FinanceState {
        val decision = parseLiveDecision(batchId, events, groups)
        val db = database.writableDatabase
        return db.transaction {
            val priorFingerprint = rawQuery("SELECT fingerprint FROM live_batches WHERE id = ?", arrayOf(batchId))
                .use { if (it.moveToFirst()) it.getString(0) else null }
            if (priorFingerprint != null) {
                require(priorFingerprint == decision.fingerprint)
                return@transaction current
            }
            val created = mutableListOf<Transaction>()
            decision.groups.forEach { group ->
                val id = if (group.kind == "none") null else resolve(group, current, created)
                group.events.forEach { event ->
                    execSQL("INSERT OR IGNORE INTO live_evidence(event_id, revision, movement_id) VALUES(?,?,?)",
                        arrayOf<Any?>(event.id, event.revision, id))
                }
            }
            val next = if (created.isEmpty()) current else current.copy(transactions = current.transactions + created)
            created.forEach { insertOrThrow("records", null, FinanceCodec.transactionRecord(it).values()) }
            insertOrThrow("live_batches", null, ContentValues().apply {
                put("id", batchId)
                put("fingerprint", decision.fingerprint)
            })
            next
        }
    }

    private fun SQLiteDatabase.resolve(group: LiveGroup, current: FinanceState, created: MutableList<Transaction>): String? {
        val prior = group.events.flatMap { event ->
            rawQuery("SELECT revision, movement_id FROM live_evidence WHERE event_id = ?", arrayOf(event.id)).use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getString(1)) }
            }.filter { it.second != null || it.first >= event.revision }
        }
        val linked = prior.mapNotNull { it.second }.distinct()
        val references = group.events.mapNotNull { it.reference }.distinct()
        if (linked.size > 1 || references.size > 1) return null
        val reference = references.singleOrNull()
        val matches = reference?.let { hash ->
            rawQuery("SELECT $columns FROM live_movements WHERE reference = ? AND amount_minor = ? AND currency = ? LIMIT 2",
                arrayOf(hash, group.money.minor.toString(), group.money.currency))
                .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.movement()) } }
        }.orEmpty()
        if (group.action == "attach") {
            if (group.events.all { it.fromMessage }) {
                val target = current.transactions.singleOrNull { it.id == group.target } ?: return null
                val original = rawQuery("SELECT $columns FROM live_movements WHERE id=?", arrayOf(target.id))
                    .use { if (it.moveToFirst()) it.movement() else null } ?: return null
                val opposite = group.events.size == 1 && target.aiChannel in setOf("sms", "bank_push") &&
                    group.events.single().channel != target.aiChannel
                val time = group.events.first().received - original.received
                if (!opposite || time !in -600_000L..600_000L || !original.matches(group) ||
                    merchantKey(target.aiMerchant) != merchantKey(group.merchant) ||
                    (reference != null && original.reference != null && reference != original.reference) ||
                    matches.any { it.id != target.id } || linked.any { it != target.id }) return null
                return target.id
            }
            val target = matches.singleOrNull()
            require(target != null && target.id == group.target && target.matches(group))
            return target.id.takeIf { linked.isEmpty() || linked.single() == it }
        }
        if (linked.isNotEmpty()) {
            val existing = rawQuery("SELECT $columns FROM live_movements WHERE id = ?", arrayOf(linked.single()))
                .use { if (it.moveToFirst()) it.movement() else null } ?: return null
            if (!existing.matches(group) || matches.any { it.id != existing.id } ||
                (reference != null && existing.reference != null && reference != existing.reference)) return null
            if (reference != null && existing.reference == null) {
                execSQL("UPDATE live_movements SET reference = ? WHERE id = ?", arrayOf(reference, existing.id))
            }
            return existing.id
        }
        if (matches.isNotEmpty()) return matches.singleOrNull()?.takeIf { it.matches(group) }?.id
        if (prior.isNotEmpty() || hasNearbyCandidate(group, reference, current, created)) return null
        // Later receipts can refer to this movement even when it was rebuilt from an older backup.
        val id = if (group.events.all { it.fromMessage }) {
            val identity = group.events.map { it.id }.sorted().joinToString("/")
            java.util.UUID.nameUUIDFromBytes("payment-movement/v1/$identity".toByteArray(Charsets.UTF_8)).toString()
        } else newId()
        val movement = Movement(id, group.kind, group.money, group.events.minOf { it.received }, reference)
        execSQL("INSERT INTO live_movements($columns) VALUES(?,?,?,?,?,?)",
            arrayOf<Any?>(movement.id, movement.kind, movement.money.minor, movement.money.currency, movement.received, reference))
        if (group.action == "create") {
            val rules = if (group.merchant.isBlank()) emptyList() else current.merchantRules().filter { it.kind == group.kind }
            val exact = rules.find { merchantKey(it.alias) == merchantKey(group.merchant) }
            val alias = rules.find { it.alias == group.alias }
            val rule = exact?.takeIf { it.ownerDefined } ?: alias?.takeIf { it.ownerDefined } ?: exact ?: alias
            val channel = group.events.map { it.channel }.distinct().singleOrNull() ?: "both"
            created.add(movement.toTransaction(rule?.category ?: group.category, rule?.party ?: group.merchant, group.merchant, channel,
                rule?.rootAlias?.takeUnless { merchantKey(it) == merchantKey(group.merchant) }.orEmpty()))
        }
        return movement.id
    }

    /** A matching manual entry can arrive after the request leaves the phone. Check again under the write lock. */
    private fun SQLiteDatabase.hasNearbyCandidate(group: LiveGroup, reference: String?, current: FinanceState, created: List<Transaction>): Boolean {
        val received = group.events.minOf { it.received }
        val window = (received - 86_400_000L)..(received + 86_400_000L)
        val manualMatch = current.transactions.any {
            !it.aiOrigin && !it.kind.isDebt && group.kind == (if (it.kind.incoming) "income" else "expense") &&
                it.amount == group.money.minor && it.currency == group.money.currency &&
                it.date.atTime(it.time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() in window
        }
        if (manualMatch) return true
        val sameOrUnknownRef = if (reference == null) "" else " AND reference IS NULL"
        return rawQuery("""
            SELECT id, received_at_ms FROM live_movements WHERE kind = ? AND amount_minor = ? AND currency = ?
                AND received_at_ms BETWEEN ? AND ? $sameOrUnknownRef LIMIT 1
        """.trimIndent(), arrayOf(group.kind, group.money.minor.toString(), group.money.currency,
            window.first.toString(), window.last.toString())).use { rows ->
            while (rows.moveToNext()) {
                if (group.merchant.isBlank()) return@use true
                val id = rows.getString(0)
                val other = created.find { it.id == id } ?: current.transactions.find { it.id == id }
                if (other == null || other.aiMerchant.isBlank()) return@use true
                val near = kotlin.math.abs(rows.getLong(1) - received) <= 600_000L
                if (near && (merchantKey(other.aiMerchant) == merchantKey(group.merchant) ||
                        merchantKey(other.aiMerchant) == merchantKey(group.alias))) return@use true
            }
            false
        }
    }
}

private data class Movement(val id: String, val kind: String, val money: LiveMoney, val received: Long, val reference: String?) {
    fun matches(group: LiveGroup): Boolean = kind == group.kind && money == group.money

    fun toPrior(): JSONObject = JSONObject().put("id", id).put("kind", kind)
        .put("amount_minor", money.minor).put("currency", money.currency).put("received_at_ms", received)
        .put("reference", reference ?: JSONObject.NULL)

    fun toTransaction(category: String, party: String, merchant: String, channel: String, rootAlias: String): Transaction {
        val whenReceived = Instant.ofEpochMilli(received).atZone(ZoneId.systemDefault())
        return Transaction(id, if (kind == "income") TransactionKind.INCOME else TransactionKind.EXPENSE,
            money.minor, money.currency, party = party, category = category,
            date = whenReceived.toLocalDate(), time = whenReceived.toLocalTime(), aiOrigin = true, aiMerchant = merchant, aiChannel = channel,
            aiMerchantAlias = rootAlias)
    }
}

private fun Cursor.movement(): Movement =
    Movement(getString(0), getString(1), LiveMoney(getLong(2), getString(3)), getLong(4), getString(5))

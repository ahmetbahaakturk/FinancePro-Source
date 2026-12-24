package com.finanstakip.app.core

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import org.json.JSONArray
import org.json.JSONObject

private val recordTypes = setOf("transaction", "debt", "plan", "name", "settings")
private const val budgetFilter = "type IN ('transaction','debt','plan','name','settings')"

/** The column lists also define the version-one archive format. No notification inbox or device tables are eligible. */
private enum class BackupTable(val table: String, val columns: String, val order: String) {
    RECORDS("records", "type,id,data", "type,id"),
    BATCHES("live_batches", "id,fingerprint", "id"),
    MOVEMENTS("live_movements", "id,kind,amount_minor,currency,received_at_ms,reference", "id"),
    EVIDENCE("live_evidence", "event_id,revision,movement_id", "event_id,revision"),
}

internal fun FinanceDatabase.exportBudgetTables(): JSONObject {
    val db = readableDatabase
    return db.transaction {
        JSONObject().put("version", 1).apply {
            for (table in BackupTable.entries) {
                val where = if (table == BackupTable.RECORDS) " WHERE $budgetFilter" else ""
                val query = "SELECT ${table.columns} FROM ${table.table}$where ORDER BY ${table.order}"
                put(table.table, db.rawQuery(query, null).use { cursor ->
                    JSONArray().apply { while (cursor.moveToNext()) put(cursor.archiveRow()) }
                })
            }
        }
    }
}

private fun Cursor.archiveRow() = JSONArray().apply {
    for (col in 0 until columnCount) put(when (getType(col)) {
        Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
        Cursor.FIELD_TYPE_INTEGER -> this@archiveRow.getLong(col)
        Cursor.FIELD_TYPE_STRING -> this@archiveRow.getString(col)
        else -> error("Unexpected budget column type")
    })
}

internal fun JSONObject.budgetState(): FinanceState {
    require(getLong("version") == 1L)
    val rows = getJSONArray("records")
    val records = List(rows.length()) { i ->
        val row = rows.getJSONArray(i)
        val record = StoredRecord(row.getString(0), row.getString(1), row.getString(2))
        require(row.length() == 3 && record.type in recordTypes && record.id.isNotBlank())
        if (record.type == "settings") require(record.id == "settings")
        record
    }
    return FinanceCodec.decode(records).also { state ->
        require(state.transactions.all { it.amount > 0 && it.currency.length == 3 })
        require(state.debts.all { it.amount > 0 && it.currency.length == 3 })
        require(state.plans.all { !it.kind.isDebt && (it.amount == null || it.amount > 0) && it.currency.length == 3 })
    }
}

internal fun JSONObject.hasBudgetData(): Boolean = BackupTable.entries.any { getJSONArray(it.table).length() > 0 }

internal fun FinanceDatabase.replaceBudgetTables(manifest: JSONObject) {
    val db = writableDatabase
    db.transaction {
        for (table in BackupTable.entries) {
            val rows = manifest.getJSONArray(table.table)
            db.delete(table.table, budgetFilter.takeIf { table == BackupTable.RECORDS }, null)
            val fields = table.columns.split(',')
            val query = "INSERT INTO ${table.table}(${table.columns}) VALUES(${fields.joinToString(",") { "?" }})"
            db.compileStatement(query).use { stmt ->
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONArray(i)
                    require(row.length() == fields.size)
                    row.validateLedgerRow(table)
                    for (j in fields.indices) {
                        val value = row.get(j)
                        when {
                            value === JSONObject.NULL && fields[j] in setOf("reference", "movement_id") -> stmt.bindNull(j + 1)
                            fields[j] in setOf("amount_minor", "received_at_ms", "revision") -> {
                                require(value is Int || value is Long)
                                stmt.bindLong(j + 1, (value as Number).toLong())
                            }
                            else -> {
                                require(value is String)
                                stmt.bindString(j + 1, value)
                            }
                        }
                    }
                    stmt.executeInsert()
                }
            }
        }
        // A damaged receipt archive must not partially replace the user's previous database.
        require(!db.rawQuery("""
            SELECT 1 FROM live_evidence e LEFT JOIN live_movements m ON m.id=e.movement_id
            WHERE e.movement_id IS NOT NULL AND m.id IS NULL LIMIT 1
        """.trimIndent(), null).use { it.moveToFirst() })
        readState()
    }
}

private val digestFormat = Regex("[0-9a-f]{64}")

private fun JSONArray.validateLedgerRow(table: BackupTable) {
    if (table == BackupTable.RECORDS) return
    requireLiveUuid(getString(0))
    when (table) {
        BackupTable.BATCHES -> require(getString(1).matches(digestFormat))
        BackupTable.MOVEMENTS -> {
            require(getString(1) in setOf("income", "expense", "transfer") && getLong(2) > 0)
            require(getString(3).length == 3 && getLong(4) in liveMoments)
            require(isNull(5) || getString(5).matches(digestFormat))
        }
        BackupTable.EVIDENCE -> {
            require(getLong(1) in 1..Int.MAX_VALUE)
            if (!isNull(2)) requireLiveUuid(getString(2))
        }
        BackupTable.RECORDS -> Unit
    }
}

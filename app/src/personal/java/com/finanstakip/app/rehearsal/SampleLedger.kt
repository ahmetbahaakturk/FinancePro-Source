package com.finanstakip.app.rehearsal

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID

/** This exercise uses its own database. Sample money cannot enter the user's real budget. */
internal class SampleLedger(context: Context, name: String = "personal_payment_sample.db") :
    SQLiteOpenHelper(context, name, null, 1) {

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE sample_state (
                slot INTEGER PRIMARY KEY CHECK(slot=1), version INTEGER NOT NULL DEFAULT 0,
                batch_id TEXT, input_version INTEGER, input_record TEXT, acknowledged INTEGER NOT NULL DEFAULT 0
            )""",
        )
        db.execSQL("INSERT INTO sample_state(slot) VALUES (1)")
        db.execSQL(
            """CREATE TABLE sample_entry (
                slot INTEGER PRIMARY KEY CHECK(slot=1), id TEXT UNIQUE NOT NULL, party TEXT NOT NULL,
                amount_minor INTEGER NOT NULL, currency TEXT NOT NULL, manual INTEGER NOT NULL
            )""",
        )
        db.execSQL("CREATE TABLE evidence(id TEXT PRIMARY KEY, entry_id TEXT NOT NULL REFERENCES sample_entry(id))")
        db.execSQL(
            """CREATE TABLE receipts (
                decision_id TEXT PRIMARY KEY, status TEXT NOT NULL, version INTEGER NOT NULL, existing_id TEXT
            )""",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        error("Unsupported sample ledger migration")

    fun snapshot(): SampleLedgerState = writableDatabase.inTransaction {
        val (acknowledged, started) = rawQuery("SELECT acknowledged,batch_id FROM sample_state", null).use {
            it.moveToFirst()
            (it.getInt(0) != 0) to !it.isNull(1)
        }
        val count = rawQuery("SELECT COUNT(*) FROM evidence", null).use { it.moveToFirst(); it.getInt(0) }
        SampleLedgerState(entry(), count, acknowledged, started)
    }

    fun startOrResume(queueId: String? = null): SampleBatch = writableDatabase.inTransaction {
        rawQuery("SELECT batch_id,input_version,input_record FROM sample_state", null).use { row ->
            row.moveToFirst()
            if (!row.isNull(0)) return@inTransaction SampleBatch(row.getString(0), row.getLong(1), row.getString(2))
        }
        val batch = SampleBatch(queueId ?: UUID.randomUUID().toString(), version(), entry()?.id)
        execSQL(
            "UPDATE sample_state SET batch_id=?, input_version=?, input_record=?",
            arrayOf<Any?>(batch.id, batch.version, batch.existingId),
        )
        batch
    }

    fun addManual() = writableDatabase.inTransaction {
        if (entry() == null) {
            insertEntry("Ada Kahve", SAMPLE_AMOUNT, "TRY", manual = true)
            execSQL("UPDATE sample_state SET version=version+1")
        }
    }

    fun apply(batchId: String, decision: SampleDecision): SampleReceipt = writableDatabase.inTransaction {
        requireBatch(batchId)
        receipt(decision.id)?.let { return@inTransaction it }
        val previous = entry()
        val current = version()
        // The manual edit, stale result and updated decision each survive an interrupted HTTP acknowledgment.
        val result = when {
            decision.version < current -> SampleReceipt(decision.id, "stale", current, previous?.id)
            decision.version != current -> throw ProtocolError()
            else -> {
                val target = when {
                    decision.action == "create" && previous == null && decision.target == null ->
                        insertEntry(decision.party, decision.amountMinor, decision.currency, manual = false)
                    decision.action == "attach" && previous != null && decision.target == previous.id -> previous.id
                    else -> throw ProtocolError()
                }
                for (source in decision.evidence) {
                    execSQL("INSERT INTO evidence(id,entry_id) VALUES (?,?)", arrayOf(source, target))
                }
                execSQL("UPDATE sample_state SET version=version+1")
                SampleReceipt(decision.id, "applied", current + 1, null)
            }
        }
        execSQL(
            "INSERT INTO receipts(decision_id,status,version,existing_id) VALUES (?,?,?,?)",
            arrayOf<Any?>(result.decisionId, result.status, result.version, result.existingId),
        )
        result
    }

    fun acknowledge(batchId: String, decisionId: String?) = writableDatabase.inTransaction {
        requireBatch(batchId)
        val hasReceipt = rawQuery("SELECT decision_id FROM receipts WHERE status='applied'", null).use {
            it.moveToFirst() && (decisionId == null || it.getString(0) == decisionId)
        }
        if (!hasReceipt) throw ProtocolError()
        execSQL("UPDATE sample_state SET acknowledged=1")
    }

    private fun SQLiteDatabase.requireBatch(id: String) {
        rawQuery("SELECT 1 FROM sample_state WHERE batch_id=?", arrayOf(id)).use { if (!it.moveToFirst()) throw ProtocolError() }
    }

    private fun SQLiteDatabase.receipt(id: String): SampleReceipt? =
        rawQuery("SELECT status,version,existing_id FROM receipts WHERE decision_id=?", arrayOf(id)).use {
            if (it.moveToFirst()) SampleReceipt(id, it.getString(0), it.getLong(1), it.getString(2)) else null
        }

    private fun SQLiteDatabase.entry(): SampleEntry? =
        rawQuery("SELECT id,party,amount_minor,currency,manual FROM sample_entry", null).use {
            if (it.moveToFirst()) SampleEntry(it.getString(0), it.getString(1), it.getLong(2), it.getString(3), it.getInt(4) != 0)
            else null
        }

    private fun SQLiteDatabase.insertEntry(party: String, amount: Long, currency: String, manual: Boolean): String {
        val id = UUID.randomUUID().toString()
        insertOrThrow("sample_entry", null, ContentValues().apply {
            put("slot", 1)
            put("id", id)
            put("party", party)
            put("amount_minor", amount)
            put("currency", currency)
            put("manual", manual)
        })
        return id
    }

    private fun SQLiteDatabase.version(): Long =
        rawQuery("SELECT version FROM sample_state", null).use { it.moveToFirst(); it.getLong(0) }

    private inline fun <T> SQLiteDatabase.inTransaction(block: SQLiteDatabase.() -> T): T {
        beginTransaction()
        return try {
            block().also { setTransactionSuccessful() }
        } finally {
            endTransaction()
        }
    }
}

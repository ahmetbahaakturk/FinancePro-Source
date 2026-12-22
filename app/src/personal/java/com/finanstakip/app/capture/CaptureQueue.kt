package com.finanstakip.app.capture

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest
import java.util.UUID

/**
 * Durable, single-flight outbox. All calls perform disk I/O and belong off the UI thread.
 * Acknowledging a batch erases its event bodies and retains identity receipts to recognize replays.
 */
internal class CaptureQueue(context: Context, name: String = "personal_capture_queue.db") :
    SQLiteOpenHelper(context.applicationContext, name, null, 1) {

    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE delivery_receipt (
                event_id TEXT NOT NULL, revision INTEGER NOT NULL, digest BLOB NOT NULL,
                PRIMARY KEY(event_id, revision)
            ) WITHOUT ROWID""",
        )
        db.execSQL("CREATE TABLE batch (id TEXT PRIMARY KEY NOT NULL, acknowledged INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE UNIQUE INDEX one_active_batch ON batch(acknowledged) WHERE acknowledged=0")
        db.execSQL(
            """CREATE TABLE outbox (
                sequence INTEGER PRIMARY KEY, due_ms INTEGER NOT NULL, batch_id TEXT REFERENCES batch(id),
                payload TEXT NOT NULL, source_bytes INTEGER NOT NULL, wire_bytes INTEGER NOT NULL
            )""",
        )
        db.execSQL("CREATE INDEX pending_order ON outbox(batch_id, sequence)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        error("Unsupported capture queue migration")

    /** The first arrival fixes its window's deadline. A later callback never extends it. */
    fun enqueue(event: CaptureEvent, nowMillis: Long = System.currentTimeMillis()): EnqueueResult {
        require(nowMillis in 0..Long.MAX_VALUE - WINDOW_MILLIS)
        if (event.text.length > MAX_SOURCE_BYTES) return EnqueueResult.TOO_LARGE
        val sourceBytes = event.text.toByteArray().size
        if (sourceBytes > MAX_SOURCE_BYTES) return EnqueueResult.TOO_LARGE
        val encoded = event.encode()
        val bytes = encoded.toByteArray()
        if (bytes.size + ARRAY_BRACKETS > MAX_EVENT_ARRAY_BYTES) return EnqueueResult.TOO_LARGE
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return writableDatabase.transaction {
            val prior = rawQuery(
                "SELECT digest FROM delivery_receipt WHERE event_id=? AND revision=?",
                arrayOf(event.id, event.revision.toString()),
            ).use { if (it.moveToFirst()) it.getBlob(0) else null }
            if (prior != null) {
                return@transaction if (prior.contentEquals(digest)) EnqueueResult.REPLAY else EnqueueResult.CONFLICT
            }
            val deadline = latestWindow()?.takeIf { nowMillis < it } ?: (nowMillis + WINDOW_MILLIS)
            execSQL("INSERT INTO delivery_receipt VALUES (?,?,?)", arrayOf<Any>(event.id, event.revision, digest))
            execSQL(
                "INSERT INTO outbox (due_ms, payload, source_bytes, wire_bytes) VALUES (?,?,?,?)",
                arrayOf<Any>(deadline, encoded, sourceBytes, bytes.size),
            )
            EnqueueResult.ADDED
        }
    }

    fun pendingCount(): Long = readableDatabase.rawQuery("SELECT COUNT(*) FROM outbox", null)
        .use { it.moveToFirst(); it.getLong(0) }

    /** Null means idle. An already claimed batch keeps its original deadline; retries use caller backoff. */
    fun nextDueAtMillis(): Long? = readableDatabase.rawQuery(
        "SELECT due_ms FROM outbox ORDER BY sequence LIMIT 1", null,
    ).use { if (it.moveToFirst()) it.getLong(0) else null }

    /** A partially revoked batch needs a new ID: a late cached answer for the old membership is no longer valid. */
    fun discardWhere(drop: (CaptureEvent) -> Boolean) = writableDatabase.transaction {
        val removed = mutableListOf<Long>()
        val invalidated = mutableSetOf<String>()
        rawQuery("SELECT sequence,batch_id,payload FROM outbox", null).use { rows ->
            while (rows.moveToNext()) {
                if (drop(CaptureEvent.decode(rows.getString(2)))) {
                    removed += rows.getLong(0)
                    if (!rows.isNull(1)) invalidated += rows.getString(1)
                }
            }
        }
        for (sequence in removed) delete("outbox", "sequence=?", arrayOf(sequence.toString()))
        for (id in invalidated) {
            execSQL("UPDATE outbox SET batch_id=NULL WHERE batch_id=?", arrayOf(id))
            execSQL("UPDATE batch SET acknowledged=1 WHERE id=?", arrayOf(id))
        }
    }

    fun isActive(id: String): Boolean = readableDatabase.rawQuery(
        "SELECT 1 FROM batch WHERE id=? AND acknowledged=0", arrayOf(id),
    ).use { it.moveToFirst() }

    /**
     * Returns an immutable batch, repeating its original membership until acknowledged. An app-open flush
     * may send early. Batch limits apply to UTF-8 text and the serialized event array. The transport must
     * also cap the full request including its separate ledger context at 128 KiB.
     */
    fun claim(nowMillis: Long = System.currentTimeMillis(), flushNow: Boolean = false): CaptureBatch? =
        writableDatabase.transaction {
            val current = rawQuery("SELECT id FROM batch WHERE acknowledged=0", null)
                .use { if (it.moveToFirst()) it.getString(0) else null }
            if (current != null) return@transaction readBatch(current)
            val due = rawQuery("SELECT due_ms FROM outbox ORDER BY sequence LIMIT 1", null)
                .use { if (it.moveToFirst()) it.getLong(0) else return@transaction null }
            if (!flushNow && nowMillis < due) return@transaction null

            val selected = readySequences(due)
            check(selected.isNotEmpty())
            val id = UUID.randomUUID().toString()
            execSQL("INSERT INTO batch (id) VALUES (?)", arrayOf(id))
            for (sequence in selected) {
                execSQL("UPDATE outbox SET batch_id=? WHERE sequence=?", arrayOf<Any>(id, sequence))
            }
            readBatch(id)
        }

    /** Invoke after the server durably accepts the messages or a legacy decision is committed. A stale or unknown ID cannot clear a newer batch. */
    fun acknowledge(batchId: String): Boolean = writableDatabase.transaction {
        val acknowledged = rawQuery("SELECT acknowledged FROM batch WHERE id=?", arrayOf(batchId))
            .use { if (it.moveToFirst()) it.getInt(0) == 1 else return@transaction false }
        if (!acknowledged) {
            delete("outbox", "batch_id=?", arrayOf(batchId))
            execSQL("UPDATE batch SET acknowledged=1 WHERE id=?", arrayOf(batchId))
        }
        true
    }

    private fun SQLiteDatabase.latestWindow(): Long? = rawQuery(
        "SELECT due_ms FROM outbox WHERE batch_id IS NULL ORDER BY sequence DESC LIMIT 1", null,
    ).use { if (it.moveToFirst()) it.getLong(0) else null }

    private fun SQLiteDatabase.readySequences(due: Long): List<Long> {
        var textBytes = 0
        var arrayBytes = ARRAY_BRACKETS
        val selected = mutableListOf<Long>()
        rawQuery(
            """SELECT sequence, source_bytes, wire_bytes FROM outbox
               WHERE batch_id IS NULL AND due_ms=? ORDER BY sequence LIMIT ?""",
            arrayOf(due.toString(), MAX_EVENTS.toString()),
        ).use { rows ->
            while (rows.moveToNext()) {
                textBytes += rows.getInt(1)
                arrayBytes += rows.getInt(2) + if (selected.isEmpty()) 0 else 1
                if (textBytes > MAX_SOURCE_BYTES || arrayBytes > MAX_EVENT_ARRAY_BYTES) break
                selected += rows.getLong(0)
            }
        }
        return selected
    }

    private fun SQLiteDatabase.readBatch(id: String): CaptureBatch {
        val events = rawQuery("SELECT payload FROM outbox WHERE batch_id=? ORDER BY sequence", arrayOf(id)).use { rows ->
            buildList { while (rows.moveToNext()) add(CaptureEvent.decode(rows.getString(0))) }
        }
        check(events.isNotEmpty())
        return CaptureBatch(id, events)
    }

    private inline fun <T> SQLiteDatabase.transaction(block: SQLiteDatabase.() -> T): T {
        beginTransaction()
        return try {
            val result = block()
            setTransactionSuccessful()
            result
        } finally {
            endTransaction()
        }
    }

    private companion object {
        const val WINDOW_MILLIS = 5 * 60_000L
        const val MAX_EVENTS = 12
        const val MAX_SOURCE_BYTES = 64 * 1024
        // Leave space for batch metadata. Larger contextual data needs its own transport budget.
        const val MAX_EVENT_ARRAY_BYTES = 127 * 1024
        const val ARRAY_BRACKETS = 2
    }
}

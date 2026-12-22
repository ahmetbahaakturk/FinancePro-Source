package com.finanstakip.app.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction

internal class FinanceDatabase(context: Context, name: String = "finance.db") : SQLiteOpenHelper(context, name, null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE records (
                type TEXT NOT NULL,
                id TEXT NOT NULL,
                data TEXT NOT NULL,
                PRIMARY KEY (type, id)
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE TABLE seen_notices (id TEXT PRIMARY KEY NOT NULL)")
        createLiveLedgerTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        check(oldVersion == 1 && newVersion == 2)
        createLiveLedgerTables(db)
    }

    fun readState(): FinanceState = readableDatabase.rawQuery("SELECT type, id, data FROM records", null)
        .use { rows ->
            val records = buildList {
                while (rows.moveToNext()) add(StoredRecord(rows.getString(0), rows.getString(1), rows.getString(2)))
            }
            FinanceCodec.decode(records)
        }

    fun hasSeenNotice(id: String): Boolean = readableDatabase.rawQuery(
        "SELECT 1 FROM seen_notices WHERE id = ?", arrayOf(id),
    ).use { it.moveToFirst() }

    fun applyChange(previous: FinanceState, next: FinanceState, newNoticeId: String?) {
        val before = FinanceCodec.encode(previous).associateBy { it.type to it.id }
        val after = FinanceCodec.encode(next).associateBy { it.type to it.id }
        writableDatabase.transaction {
            for ((type, id) in before.keys - after.keys) {
                delete("records", "type = ? AND id = ?", arrayOf(type, id))
            }
            for ((key, record) in after) {
                if (record == before[key]) continue
                insertWithOnConflict("records", null, record.values(), SQLiteDatabase.CONFLICT_REPLACE).also { check(it != -1L) }
            }
            if (newNoticeId != null) {
                insertOrThrow("seen_notices", null, ContentValues().apply { put("id", newNoticeId) })
            }
        }
    }
}

internal fun StoredRecord.values() = ContentValues().apply {
    put("type", type)
    put("id", id)
    put("data", data)
}

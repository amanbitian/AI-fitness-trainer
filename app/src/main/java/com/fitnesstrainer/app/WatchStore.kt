package com.fitnesstrainer.app

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

internal data class WatchCheckpoint(val token: String, val includesHistory: Boolean)
internal data class WatchCategory(val kind: WatchKind, val count: Int)
internal data class WatchRow(
    val kind: WatchKind, val origin: String, val id: String, val startMillis: Long,
    val startOffsetSeconds: Int?, val title: String, val summary: String, val source: String
)

internal class WatchStore(context: Context, name: String = "watch.db") : SQLiteOpenHelper(context, name, null, 1) {
    override fun onConfigure(db: SQLiteDatabase) {
        db.rawQuery("PRAGMA secure_delete = ON", null).use { it.moveToFirst() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE watch_records (
                kind TEXT NOT NULL, origin TEXT NOT NULL, record_id TEXT NOT NULL,
                start_ms INTEGER NOT NULL, end_ms INTEGER, start_offset INTEGER, end_offset INTEGER,
                modified_ms INTEGER NOT NULL, recording_method INTEGER NOT NULL, device_type INTEGER,
                manufacturer TEXT, device_model TEXT, client_id TEXT, client_version INTEGER NOT NULL,
                title TEXT NOT NULL, summary TEXT NOT NULL, payload_json TEXT NOT NULL, import_run TEXT,
                PRIMARY KEY (kind, origin, record_id)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX watch_records_by_date ON watch_records(kind, start_ms DESC, record_id)")
        db.execSQL("CREATE TABLE watch_checkpoints (kind TEXT PRIMARY KEY, token TEXT NOT NULL, includes_history INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE watch_sync (id INTEGER PRIMARY KEY CHECK (id = 1), last_sync_ms INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun checkpoint(kind: WatchKind): WatchCheckpoint? = readableDatabase.rawQuery(
        "SELECT token, includes_history FROM watch_checkpoints WHERE kind = ?", arrayOf(kind.name)
    ).use { if (it.moveToFirst()) WatchCheckpoint(it.getString(0), it.getInt(1) != 0) else null }

    fun snapshotPage(entries: List<WatchEntry>, run: String) = transaction { db ->
        entries.forEach { upsert(db, it, run) }
    }

    fun finishSnapshot(kind: WatchKind, run: String, from: Long, to: Long, checkpoint: WatchCheckpoint) =
        transaction { db ->
            // Keep archived rows outside the visible time window, which may include expired permissions.
            db.delete(
                "watch_records",
                "kind = ? AND origin = ? AND start_ms >= ? AND start_ms < ? AND (import_run IS NULL OR import_run <> ?)",
                arrayOf(kind.name, SAMSUNG_HEALTH, from.toString(), to.toString(), run)
            )
            setCheckpoint(db, kind, checkpoint)
        }

    fun changePage(kind: WatchKind, changes: List<WatchChange>, checkpoint: WatchCheckpoint) =
        transaction { db ->
            changes.forEach { change ->
                when (change) {
                    is WatchChange.Upsert -> upsert(db, change.entry, null)
                    is WatchChange.Delete -> db.delete(
                        "watch_records", "kind = ? AND origin = ? AND record_id = ?",
                        arrayOf(kind.name, SAMSUNG_HEALTH, change.id)
                    )
                }
            }
            setCheckpoint(db, kind, checkpoint)
        }

    fun updateLastSync(now: Long) {
        writableDatabase.insertWithOnConflict("watch_sync", null, ContentValues().apply {
            put("id", 1)
            put("last_sync_ms", now)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun lastSync(): Long? = readableDatabase.rawQuery("SELECT last_sync_ms FROM watch_sync WHERE id = 1", null).use {
        if (it.moveToFirst()) it.getLong(0) else null
    }

    fun categories(): List<WatchCategory> = readableDatabase.rawQuery(
        "SELECT kind, COUNT(*) FROM watch_records GROUP BY kind", null
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(WatchCategory(WatchKind.valueOf(cursor.getString(0)), cursor.getInt(1)))
        }.sortedBy { it.kind.ordinal }
    }

    fun rows(kind: WatchKind, offset: Int, limit: Int): List<WatchRow> = readableDatabase.rawQuery(
        """
        SELECT kind, origin, record_id, start_ms, start_offset, title, summary, device_type, manufacturer, device_model
        FROM watch_records WHERE kind = ? ORDER BY start_ms DESC, record_id LIMIT ? OFFSET ?
        """.trimIndent(),
        arrayOf(kind.name, limit.toString(), offset.toString())
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(
                    WatchRow(
                        kind, cursor.getString(1), cursor.getString(2), cursor.getLong(3), cursor.nullableInt(4),
                        cursor.getString(5), cursor.getString(6),
                        watchSource(cursor.nullableInt(7), cursor.getString(8), cursor.getString(9))
                    )
                )
            }
        }
    }

    fun details(row: WatchRow): String? = readableDatabase.rawQuery(
        "SELECT payload_json FROM watch_records WHERE kind = ? AND origin = ? AND record_id = ?",
        arrayOf(row.kind.name, row.origin, row.id)
    ).use { if (it.moveToFirst()) it.getString(0) else null }

    fun clear() = transaction { db ->
        db.delete("watch_records", null, null)
        db.delete("watch_checkpoints", null, null)
        db.delete("watch_sync", null, null)
    }

    private fun upsert(db: SQLiteDatabase, entry: WatchEntry, run: String?) {
        val values = ContentValues().apply {
            put("kind", entry.kind.name)
            put("origin", entry.origin)
            put("record_id", entry.id)
            put("start_ms", entry.startMillis)
            put("end_ms", entry.endMillis)
            put("start_offset", entry.startOffsetSeconds)
            put("end_offset", entry.endOffsetSeconds)
            put("modified_ms", entry.modifiedMillis)
            put("recording_method", entry.recordingMethod)
            put("device_type", entry.deviceType)
            put("manufacturer", entry.manufacturer)
            put("device_model", entry.deviceModel)
            put("client_id", entry.clientId)
            put("client_version", entry.clientVersion)
            put("title", entry.title)
            put("summary", entry.summary)
            put("payload_json", entry.payload)
            put("import_run", run)
        }
        if (db.insertWithOnConflict("watch_records", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L) return
        val key = arrayOf(entry.kind.name, entry.origin, entry.id)
        val identity = "kind = ? AND origin = ? AND record_id = ?"
        db.update("watch_records", values, "$identity AND modified_ms <= ?", key + entry.modifiedMillis.toString())
        if (run != null) {
            db.update("watch_records", ContentValues().apply { put("import_run", run) }, identity, key)
        }
    }

    private fun setCheckpoint(db: SQLiteDatabase, kind: WatchKind, checkpoint: WatchCheckpoint) {
        db.insertWithOnConflict("watch_checkpoints", null, ContentValues().apply {
            put("kind", kind.name)
            put("token", checkpoint.token)
            put("includes_history", if (checkpoint.includesHistory) 1 else 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun transaction(action: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            action(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun Cursor.nullableInt(column: Int) = if (isNull(column)) null else getInt(column)

    companion object {
        @Volatile private var instance: WatchStore? = null

        fun local(context: Context): WatchStore = instance ?: synchronized(this) {
            instance ?: WatchStore(context.applicationContext).also { instance = it }
        }
    }
}


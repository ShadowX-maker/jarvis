package com.jarvis.assistant.security.sentry.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.jarvis.assistant.security.sentry.IntruderEventEntity
import java.io.File

/**
 * Local SQLite persistence for Sentry Guard intruder events (zero extra Room/KSP deps).
 * Stores private photo paths under context.filesDir/intruders/ (never exposed in Gallery).
 */
class SentryEventDao private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_EVENTS (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp INTEGER NOT NULL,
                reason TEXT NOT NULL,
                photoPath TEXT,
                secondaryPhotoPath TEXT,
                dismissedAt INTEGER
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_sentry_ts ON $TABLE_EVENTS(timestamp DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    fun insert(event: IntruderEventEntity): Long {
        val cv = ContentValues().apply {
            put("timestamp", event.timestamp)
            put("reason", event.reason)
            put("photoPath", event.photoPath)
            put("secondaryPhotoPath", event.secondaryPhotoPath)
            if (event.dismissedAt != null) put("dismissedAt", event.dismissedAt)
            else putNull("dismissedAt")
        }
        return writableDatabase.insert(TABLE_EVENTS, null, cv)
    }

    fun getAll(limit: Int = 100): List<IntruderEventEntity> {
        val out = mutableListOf<IntruderEventEntity>()
        readableDatabase.query(
            TABLE_EVENTS,
            null,
            null,
            null,
            null,
            null,
            "timestamp DESC",
            limit.toString()
        ).use { c ->
            val idxId = c.getColumnIndexOrThrow("id")
            val idxTs = c.getColumnIndexOrThrow("timestamp")
            val idxReason = c.getColumnIndexOrThrow("reason")
            val idxPhoto = c.getColumnIndexOrThrow("photoPath")
            val idxPhoto2 = c.getColumnIndexOrThrow("secondaryPhotoPath")
            val idxDismissed = c.getColumnIndexOrThrow("dismissedAt")
            while (c.moveToNext()) {
                out.add(
                    IntruderEventEntity(
                        id = c.getLong(idxId),
                        timestamp = c.getLong(idxTs),
                        reason = c.getString(idxReason),
                        photoPath = if (c.isNull(idxPhoto)) null else c.getString(idxPhoto),
                        secondaryPhotoPath = if (c.isNull(idxPhoto2)) null else c.getString(idxPhoto2),
                        dismissedAt = if (c.isNull(idxDismissed)) null else c.getLong(idxDismissed)
                    )
                )
            }
        }
        return out
    }

    fun markUndismissedAsDismissed(dismissedAt: Long = System.currentTimeMillis()): Int {
        val cv = ContentValues().apply { put("dismissedAt", dismissedAt) }
        return writableDatabase.update(TABLE_EVENTS, cv, "dismissedAt IS NULL", null)
    }

    fun deleteById(id: Long): Boolean {
        val event = getAll(limit = 500).firstOrNull { it.id == id }
        event?.photoPath?.let { path -> runCatching { File(path).delete() } }
        event?.secondaryPhotoPath?.let { path -> runCatching { File(path).delete() } }
        return writableDatabase.delete(TABLE_EVENTS, "id = ?", arrayOf(id.toString())) > 0
    }

    fun clearAll() {
        getAll(limit = 500).forEach { ev ->
            ev.photoPath?.let { runCatching { File(it).delete() } }
            ev.secondaryPhotoPath?.let { runCatching { File(it).delete() } }
        }
        writableDatabase.delete(TABLE_EVENTS, null, null)
    }

    companion object {
        private const val DB_NAME = "friday_sentry.db"
        private const val DB_VERSION = 1
        private const val TABLE_EVENTS = "sentry_intruder_events"

        @Volatile
        private var instance: SentryEventDao? = null

        fun getInstance(context: Context): SentryEventDao =
            instance ?: synchronized(this) {
                instance ?: SentryEventDao(context.applicationContext).also { instance = it }
            }
    }
}

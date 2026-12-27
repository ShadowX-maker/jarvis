package com.jarvis.assistant.core.agentic.memory

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.jarvis.assistant.core.agentic.models.MemoryCategory
import com.jarvis.assistant.core.agentic.models.MemoryEntry

/**
 * Local SQLite persistence for long-term episodic memory (habits, preferences, contact aliases,
 * projects, and facts). Zero extra Room/KSP Gradle dependencies.
 */
class EpisodicMemoryDao private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_MEMORY (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                category TEXT NOT NULL,
                memKey TEXT NOT NULL,
                memValue TEXT NOT NULL,
                confidence REAL NOT NULL DEFAULT 0.85,
                lastUsedAt INTEGER NOT NULL,
                hitCount INTEGER NOT NULL DEFAULT 1,
                isPinned INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_ep_mem_key ON $TABLE_MEMORY(category, memKey)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_ep_mem_rank ON $TABLE_MEMORY(isPinned DESC, lastUsedAt DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        onCreate(db)
    }

    fun upsert(entry: MemoryEntry): Long {
        val normKey = entry.key.trim().lowercase()
        val existing = getAll().firstOrNull { it.category == entry.category && it.key.trim().lowercase() == normKey }
        val cv = ContentValues().apply {
            put("category", entry.category.name)
            put("memKey", entry.key.trim())
            put("memValue", entry.value.trim())
            put("confidence", entry.confidence.coerceIn(0f, 1f))
            put("lastUsedAt", System.currentTimeMillis())
            put("hitCount", (existing?.hitCount ?: 0) + 1)
            put("isPinned", if (existing?.isPinned == true || entry.isPinned) 1 else 0)
        }
        return if (existing != null) {
            writableDatabase.update(TABLE_MEMORY, cv, "id = ?", arrayOf(existing.id.toString()))
            existing.id
        } else {
            writableDatabase.insertWithOnConflict(TABLE_MEMORY, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun updateValue(id: Long, newValue: String): Boolean {
        val cv = ContentValues().apply {
            put("memValue", newValue.trim())
            put("lastUsedAt", System.currentTimeMillis())
        }
        return writableDatabase.update(TABLE_MEMORY, cv, "id = ?", arrayOf(id.toString())) > 0
    }

    fun setPinned(id: Long, pinned: Boolean): Boolean {
        val cv = ContentValues().apply { put("isPinned", if (pinned) 1 else 0) }
        return writableDatabase.update(TABLE_MEMORY, cv, "id = ?", arrayOf(id.toString())) > 0
    }

    fun markUsed(id: Long) {
        writableDatabase.execSQL(
            "UPDATE $TABLE_MEMORY SET hitCount = hitCount + 1, lastUsedAt = ? WHERE id = ?",
            arrayOf(System.currentTimeMillis(), id)
        )
    }

    fun deleteById(id: Long): Boolean =
        writableDatabase.delete(TABLE_MEMORY, "id = ?", arrayOf(id.toString())) > 0

    fun getAll(): List<MemoryEntry> {
        val out = mutableListOf<MemoryEntry>()
        readableDatabase.query(
            TABLE_MEMORY,
            null,
            null,
            null,
            null,
            null,
            "isPinned DESC, hitCount DESC, lastUsedAt DESC",
            "300"
        ).use { c ->
            val iId = c.getColumnIndexOrThrow("id")
            val iCat = c.getColumnIndexOrThrow("category")
            val iKey = c.getColumnIndexOrThrow("memKey")
            val iVal = c.getColumnIndexOrThrow("memValue")
            val iConf = c.getColumnIndexOrThrow("confidence")
            val iLast = c.getColumnIndexOrThrow("lastUsedAt")
            val iHits = c.getColumnIndexOrThrow("hitCount")
            val iPin = c.getColumnIndexOrThrow("isPinned")
            while (c.moveToNext()) {
                val cat = runCatching { MemoryCategory.valueOf(c.getString(iCat)) }.getOrDefault(MemoryCategory.FACT)
                out.add(
                    MemoryEntry(
                        id = c.getLong(iId),
                        category = cat,
                        key = c.getString(iKey),
                        value = c.getString(iVal),
                        confidence = c.getFloat(iConf),
                        lastUsedAt = c.getLong(iLast),
                        hitCount = c.getInt(iHits),
                        isPinned = c.getInt(iPin) == 1
                    )
                )
            }
        }
        return out
    }

    companion object {
        private const val DB_NAME = "friday_agentic_memory.db"
        private const val DB_VERSION = 1
        private const val TABLE_MEMORY = "episodic_memories"

        @Volatile
        private var cachedInstance: EpisodicMemoryDao? = null

        fun getInstance(context: Context): EpisodicMemoryDao =
            cachedInstance ?: synchronized(this) {
                cachedInstance ?: EpisodicMemoryDao(context.applicationContext).also { cachedInstance = it }
            }
    }
}

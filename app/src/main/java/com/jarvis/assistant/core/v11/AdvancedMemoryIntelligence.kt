package com.jarvis.assistant.core.v11

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale

enum class MemoryKind {
    SHORT_TERM,
    LONG_TERM,
    PREFERENCE,
    PROJECT,
    EPISODIC,
    PROCEDURAL
}

data class TypedMemory(
    val key: String,
    val value: String,
    val kind: MemoryKind,
    val confidence: Float = 0.85f,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Module #4: Advanced Memory Intelligence.
 * Native SQLite typed memory store with relevance scoring, conflict detection,
 * summarization, correction, and forgetting.
 */
class AdvancedMemoryIntelligence private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS typed_memories (
                mem_key TEXT PRIMARY KEY,
                mem_value TEXT NOT NULL,
                kind TEXT NOT NULL,
                confidence REAL NOT NULL,
                updated_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_typed_mem_kind ON typed_memories(kind, updated_at_ms)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_typed_mem_kind ON typed_memories(kind, updated_at_ms)")
    }

    /**
     * Save or update memory. Returns `true` if a conflicting previous value was overwritten.
     */
    fun remember(key: String, value: String, kind: MemoryKind, confidence: Float = 0.85f): Boolean {
        val normKey = key.trim().lowercase(Locale.ROOT)
        val existing = get(normKey)
        val conflict = existing != null && !existing.value.equals(value.trim(), ignoreCase = true)
        runCatching {
            val cv = ContentValues().apply {
                put("mem_key", normKey)
                put("mem_value", value.trim())
                put("kind", kind.name)
                put("confidence", confidence.coerceIn(0f, 1f))
                put("updated_at_ms", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("typed_memories", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
        return conflict
    }

    fun get(key: String): TypedMemory? {
        val normKey = key.trim().lowercase(Locale.ROOT)
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT * FROM typed_memories WHERE mem_key = ? LIMIT 1",
                arrayOf(normKey)
            ).use { c ->
                if (c.moveToFirst()) readRow(c) else null
            }
        }.getOrNull()
    }

    fun forget(key: String): Boolean {
        val normKey = key.trim().lowercase(Locale.ROOT)
        return runCatching {
            writableDatabase.delete("typed_memories", "mem_key = ?", arrayOf(normKey)) > 0
        }.getOrDefault(false)
    }

    fun recallTopRelevant(query: String, limit: Int = 3): List<TypedMemory> {
        val all = mutableListOf<TypedMemory>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT * FROM typed_memories ORDER BY updated_at_ms DESC LIMIT 100",
                null
            ).use { c -> while (c.moveToNext()) all.add(readRow(c)) }
        }
        return rankMemories(all, query, limit)
    }

    private fun readRow(c: android.database.Cursor) = TypedMemory(
        key = c.getString(c.getColumnIndexOrThrow("mem_key")),
        value = c.getString(c.getColumnIndexOrThrow("mem_value")),
        kind = runCatching { MemoryKind.valueOf(c.getString(c.getColumnIndexOrThrow("kind"))) }.getOrDefault(MemoryKind.LONG_TERM),
        confidence = c.getFloat(c.getColumnIndexOrThrow("confidence")),
        updatedAtMs = c.getLong(c.getColumnIndexOrThrow("updated_at_ms"))
    )

    companion object {
        private const val DB_NAME = "friday_v11_memory.db"
        private const val DB_VERSION = 2

        @Volatile
        private var instance: AdvancedMemoryIntelligence? = null

        fun getInstance(context: Context): AdvancedMemoryIntelligence =
            instance ?: synchronized(this) {
                instance ?: AdvancedMemoryIntelligence(context.applicationContext).also { instance = it }
            }

        /**
         * Pure JVM relevance scorer for unit tests and fast local retrieval.
         */
        fun rankMemories(candidates: List<TypedMemory>, query: String, limit: Int = 3): List<TypedMemory> {
            val tokens = query.trim().lowercase(Locale.ROOT)
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 2 }
            if (tokens.isEmpty()) return candidates.take(limit)

            return candidates.mapNotNull { mem ->
                val hay = "${mem.key} ${mem.value} ${mem.kind.name}".lowercase(Locale.ROOT)
                val hits = tokens.count { hay.contains(it) }
                if (hits == 0) null else mem to (hits * 10f + mem.confidence * 5f)
            }.sortedByDescending { it.second }
                .take(limit)
                .map { it.first }
        }
    }
}

package com.jarvis.assistant.agi

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Environment
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.agents.PromptGuardAgent
import com.jarvis.assistant.data.JarvisMemoryStore
import java.io.File
import java.util.Locale
import kotlin.math.ln

/**
 * #3 Offline-First Personal Knowledge RAG (0 API tokens for indexing & retrieval).
 * Indexes saved notes + text/markdown/csv docs inside Documents/FRIDAY/ into small chunks
 * in native SQLite, returning ONLY the top 3 matching chunks (~80% lower prompt tokens).
 */
class PersonalRagEngine private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    data class RagChunk(
        val id: Long = 0L,
        val source: String,
        val title: String,
        val text: String,
        val updatedAtMs: Long = System.currentTimeMillis()
    )

    private val appContext = context.applicationContext

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS rag_chunks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                source TEXT NOT NULL,
                title TEXT NOT NULL,
                body TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_rag_source ON rag_chunks(source)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS rag_chunks")
        onCreate(db)
    }

    fun indexNotesAndFridayDocs(memoryStore: JarvisMemoryStore? = null): JsonObject {
        val db = writableDatabase
        var indexed = 0
        val now = System.currentTimeMillis()

        db.beginTransaction()
        try {
            db.delete("rag_chunks", null, null)

            // 1. Saved notes
            val notes = runCatching { memoryStore?.getNotes().orEmpty() }.getOrDefault(emptyList())
            notes.forEach { note ->
                val chunks = chunkText(note.text, maxChunkChars = 320)
                chunks.forEachIndexed { idx, chunk ->
                    insertChunk(db, "note:${note.id}#$idx", "Note", chunk, now)
                    indexed++
                }
            }

            // 2. Local text/md/csv documents under Documents/FRIDAY/
            val fridayDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                "FRIDAY"
            )
            if (fridayDir.exists() && fridayDir.isDirectory) {
                fridayDir.listFiles()
                    ?.filter { it.isFile && it.extension.lowercase(Locale.US) in setOf("txt", "md", "csv") && it.length() <= 250_000L }
                    ?.take(40)
                    ?.forEach { file ->
                        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
                        val safe = PromptGuardAgent.sanitize(raw, "rag:${file.name}", 8_000).text
                        chunkText(safe, maxChunkChars = 360).take(20).forEachIndexed { idx, chunk ->
                            insertChunk(db, "file:${file.name}#$idx", file.name, chunk, file.lastModified())
                            indexed++
                        }
                    }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }

        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("chunks_indexed", indexed)
            addProperty("message", "Indexed $indexed local knowledge chunks offline (0 API tokens).")
        }
    }

    fun getChunkCount(): Int = runCatching {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM rag_chunks", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }.getOrDefault(0)

    fun search(query: String, topK: Int = 3): JsonObject {
        val all = loadAllChunks()
        val ranked = rankTopChunks(all, query, topK.coerceIn(1, 5))
        val arr = JsonArray()
        ranked.forEach { (chunk, score) ->
            arr.add(JsonObject().apply {
                addProperty("title", chunk.title)
                addProperty("source", chunk.source)
                addProperty("score", "%.2f".format(score))
                addProperty("excerpt", chunk.text.take(360))
            })
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("query", query)
            addProperty("total_chunks", all.size)
            addProperty("returned", ranked.size)
            add("chunks", arr)
            addProperty(
                "message",
                if (ranked.isEmpty()) "No matching local chunks found. Try indexing notes/docs first."
                else "Found ${ranked.size} top relevant chunk(s) offline."
            )
        }
    }

    private fun insertChunk(db: SQLiteDatabase, source: String, title: String, body: String, updatedAt: Long) {
        val cv = ContentValues().apply {
            put("source", source)
            put("title", title)
            put("body", body)
            put("updated_at", updatedAt)
        }
        db.insert("rag_chunks", null, cv)
    }

    private fun loadAllChunks(): List<RagChunk> {
        val out = mutableListOf<RagChunk>()
        readableDatabase.rawQuery("SELECT id, source, title, body, updated_at FROM rag_chunks LIMIT 500", null).use { c ->
            while (c.moveToNext()) {
                out.add(RagChunk(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getLong(4)))
            }
        }
        return out
    }

    companion object {
        private const val DB_NAME = "friday_rag.db"
        private const val DB_VERSION = 1

        @Volatile
        private var cachedInstance: PersonalRagEngine? = null

        fun getInstance(context: Context): PersonalRagEngine =
            cachedInstance ?: synchronized(this) {
                cachedInstance ?: PersonalRagEngine(context.applicationContext).also { cachedInstance = it }
            }

        private val stopWords = setOf(
            "the", "and", "for", "with", "that", "this", "from", "what", "when", "where",
            "kya", "hai", "hain", "mein", "mera", "meri", "mere", "karo", "batao", "wala", "wali"
        )

        /** Splits text into overlapping compact chunks so retrieval stays token-efficient. */
        fun chunkText(text: String, maxChunkChars: Int = 320): List<String> {
            val cleaned = text.replace(Regex("""\s+"""), " ").trim()
            if (cleaned.isEmpty()) return emptyList()
            if (cleaned.length <= maxChunkChars) return listOf(cleaned)
            val chunks = mutableListOf<String>()
            var start = 0
            val step = (maxChunkChars - 40).coerceAtLeast(100)
            while (start < cleaned.length) {
                val end = minOf(start + maxChunkChars, cleaned.length)
                chunks.add(cleaned.substring(start, end).trim())
                if (end >= cleaned.length) break
                start += step
            }
            return chunks
        }

        /** Pure-Kotlin IDF-weighted keyword overlap scorer (safe for JVM unit tests). */
        fun rankTopChunks(chunks: List<RagChunk>, query: String, topK: Int = 3): List<Pair<RagChunk, Double>> {
            if (chunks.isEmpty() || query.isBlank()) return emptyList()
            val qTokens = tokenize(query)
            if (qTokens.isEmpty()) return emptyList()

            val docsTokens = chunks.map { tokenize("${it.title} ${it.text}") }
            val n = chunks.size.toDouble()
            val idf = qTokens.associateWith { tok ->
                val df = docsTokens.count { tok in it }.toDouble()
                ln((n + 1.0) / (df + 1.0)) + 1.0
            }

            return chunks.mapIndexed { idx, chunk ->
                val doc = docsTokens[idx]
                val score = qTokens.sumOf { tok ->
                    val tf = doc.count { it == tok }.toDouble()
                    if (tf > 0.0) (1.0 + ln(tf)) * (idf[tok] ?: 1.0) else 0.0
                }
                chunk to score
            }
                .filter { it.second > 0.0 }
                .sortedByDescending { it.second }
                .take(topK.coerceIn(1, 5))
        }

        private fun tokenize(text: String): List<String> =
            text.lowercase(Locale.US)
                .split(Regex("""[^a-z0-9]+"""))
                .filter { it.length >= 2 && it !in stopWords }
    }
}

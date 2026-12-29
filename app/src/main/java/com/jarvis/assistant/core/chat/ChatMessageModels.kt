package com.jarvis.assistant.core.chat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID

enum class ChatRole {
    USER,
    ASSISTANT,
    TOOL
}

enum class ChatModality {
    TEXT,
    VOICE,
    VISION
}

data class ChatMessage(
    val id: String = "msg_${UUID.randomUUID().toString().take(10)}",
    val role: ChatRole,
    val modality: ChatModality = ChatModality.TEXT,
    val text: String,
    val attachmentUri: String? = null,
    val toolSummary: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Native SQLite persistence for unified Text + Voice + Vision chat turns (zero Room dep).
 */
class ChatHistoryStore private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS chat_messages (
                id TEXT PRIMARY KEY,
                role TEXT NOT NULL,
                modality TEXT NOT NULL,
                text TEXT NOT NULL,
                attachment_uri TEXT,
                tool_summary TEXT,
                timestamp_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_chat_ts ON chat_messages(timestamp_ms DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS chat_messages")
        onCreate(db)
    }

    fun append(msg: ChatMessage) {
        runCatching {
            val cv = ContentValues().apply {
                put("id", msg.id)
                put("role", msg.role.name)
                put("modality", msg.modality.name)
                put("text", msg.text)
                if (msg.attachmentUri != null) put("attachment_uri", msg.attachmentUri) else putNull("attachment_uri")
                if (msg.toolSummary != null) put("tool_summary", msg.toolSummary) else putNull("tool_summary")
                put("timestamp_ms", msg.timestampMs)
            }
            writableDatabase.insertWithOnConflict("chat_messages", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun getRecent(limit: Int = 80): List<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT * FROM chat_messages ORDER BY timestamp_ms ASC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        ChatMessage(
                            id = c.getString(c.getColumnIndexOrThrow("id")),
                            role = runCatching { ChatRole.valueOf(c.getString(c.getColumnIndexOrThrow("role"))) }.getOrDefault(ChatRole.USER),
                            modality = runCatching { ChatModality.valueOf(c.getString(c.getColumnIndexOrThrow("modality"))) }.getOrDefault(ChatModality.TEXT),
                            text = c.getString(c.getColumnIndexOrThrow("text")),
                            attachmentUri = if (c.isNull(c.getColumnIndexOrThrow("attachment_uri"))) null else c.getString(c.getColumnIndexOrThrow("attachment_uri")),
                            toolSummary = if (c.isNull(c.getColumnIndexOrThrow("tool_summary"))) null else c.getString(c.getColumnIndexOrThrow("tool_summary")),
                            timestampMs = c.getLong(c.getColumnIndexOrThrow("timestamp_ms"))
                        )
                    )
                }
            }
        }
        return out
    }

    fun clear() {
        runCatching { writableDatabase.delete("chat_messages", null, null) }
    }

    companion object {
        private const val DB_NAME = "friday_hybrid_chat.db"
        private const val DB_VERSION = 1

        @Volatile
        private var instance: ChatHistoryStore? = null

        fun getInstance(context: Context): ChatHistoryStore =
            instance ?: synchronized(this) {
                instance ?: ChatHistoryStore(context.applicationContext).also { instance = it }
            }
    }
}

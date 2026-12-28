package com.jarvis.assistant.security.intel

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Native SQLite cache for daily cybersecurity news & threat intelligence (6-hour TTL, 0 extra deps).
 */
class CyberNewsDao private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    data class CyberNewsItem(
        val id: String,
        val title: String,
        val source: String,
        val category: String, // "ZERO_DAY" | "ANDROID" | "INDIA_CERT" | "BREACH"
        val severity: String, // "INFO" | "HIGH" | "CRITICAL"
        val shortSummary: String,
        val whyItMatters: String,
        val url: String,
        val publishedAtMs: Long,
        val isRead: Boolean = false
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cyber_news (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                source TEXT NOT NULL,
                category TEXT NOT NULL,
                severity TEXT NOT NULL,
                short_summary TEXT NOT NULL,
                why_it_matters TEXT NOT NULL,
                url TEXT NOT NULL,
                published_at INTEGER NOT NULL,
                is_read INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_cyber_news_cat ON cyber_news(category)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS cyber_news")
        onCreate(db)
    }

    fun replaceAll(items: List<CyberNewsItem>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("cyber_news", null, null)
            items.forEach { item ->
                db.insertWithOnConflict("cyber_news", null, ContentValues().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("source", item.source)
                    put("category", item.category)
                    put("severity", item.severity)
                    put("short_summary", item.shortSummary)
                    put("why_it_matters", item.whyItMatters)
                    put("url", item.url)
                    put("published_at", item.publishedAtMs)
                    put("is_read", if (item.isRead) 1 else 0)
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getAll(category: String = "all", limit: Int = 20): List<CyberNewsItem> {
        val normalized = category.trim().uppercase()
        val sql = if (normalized.isBlank() || normalized == "ALL") {
            "SELECT id, title, source, category, severity, short_summary, why_it_matters, url, published_at, is_read FROM cyber_news ORDER BY published_at DESC LIMIT ?"
        } else {
            "SELECT id, title, source, category, severity, short_summary, why_it_matters, url, published_at, is_read FROM cyber_news WHERE category=? ORDER BY published_at DESC LIMIT ?"
        }
        val args = if (normalized.isBlank() || normalized == "ALL") {
            arrayOf(limit.toString())
        } else {
            arrayOf(normalized, limit.toString())
        }
        val out = mutableListOf<CyberNewsItem>()
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                out.add(
                    CyberNewsItem(
                        id = c.getString(0),
                        title = c.getString(1),
                        source = c.getString(2),
                        category = c.getString(3),
                        severity = c.getString(4),
                        shortSummary = c.getString(5),
                        whyItMatters = c.getString(6),
                        url = c.getString(7),
                        publishedAtMs = c.getLong(8),
                        isRead = c.getInt(9) == 1
                    )
                )
            }
        }
        return out
    }

    fun markRead(id: String) {
        writableDatabase.update("cyber_news", ContentValues().apply { put("is_read", 1) }, "id=?", arrayOf(id))
    }

    companion object {
        private const val DB_NAME = "friday_cyber_intel.db"
        private const val DB_VERSION = 1

        @Volatile
        private var cachedInstance: CyberNewsDao? = null

        fun getInstance(context: Context): CyberNewsDao =
            cachedInstance ?: synchronized(this) {
                cachedInstance ?: CyberNewsDao(context.applicationContext).also { cachedInstance = it }
            }
    }
}

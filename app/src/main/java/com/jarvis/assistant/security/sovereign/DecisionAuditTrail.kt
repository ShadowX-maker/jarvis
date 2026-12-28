package com.jarvis.assistant.security.sovereign

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.google.gson.JsonObject

/**
 * Explainable decision ledger (native SQLite, 0 extra Gradle deps).
 * Records autonomous security/agentic blocks, warnings, and scope restrictions so
 * F.R.I.D.A.Y. is never a black box.
 */
class DecisionAuditTrail private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    data class DecisionRecord(
        val id: Long = 0L,
        val timestampMs: Long = System.currentTimeMillis(),
        val module: String,
        val actionTaken: String,
        val confidence: Float,
        val taintLevel: String,
        val reasoningSummary: String,
        val evidenceIds: String = "",
        val userOverridden: Boolean = false
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS decisions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts INTEGER NOT NULL,
                module TEXT NOT NULL,
                action_taken TEXT NOT NULL,
                confidence REAL NOT NULL,
                taint_level TEXT NOT NULL,
                reasoning_summary TEXT NOT NULL,
                evidence_ids TEXT NOT NULL DEFAULT '',
                user_overridden INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_decisions_ts ON decisions(ts)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS decisions")
        onCreate(db)
    }

    fun log(record: DecisionRecord): Long = runCatching {
        writableDatabase.insert("decisions", null, ContentValues().apply {
            put("ts", record.timestampMs)
            put("module", record.module.take(40))
            put("action_taken", record.actionTaken.take(60))
            put("confidence", record.confidence.coerceIn(0f, 1f))
            put("taint_level", record.taintLevel.take(24))
            put("reasoning_summary", record.reasoningSummary.take(240))
            put("evidence_ids", record.evidenceIds.take(120))
            put("user_overridden", if (record.userOverridden) 1 else 0)
        })
    }.getOrDefault(-1L)

    fun getRecent(limit: Int = 15): List<DecisionRecord> {
        val out = mutableListOf<DecisionRecord>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT id, ts, module, action_taken, confidence, taint_level, reasoning_summary, evidence_ids, user_overridden FROM decisions ORDER BY ts DESC LIMIT ?",
                arrayOf(limit.coerceIn(1, 50).toString())
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        DecisionRecord(
                            id = c.getLong(0),
                            timestampMs = c.getLong(1),
                            module = c.getString(2),
                            actionTaken = c.getString(3),
                            confidence = c.getFloat(4),
                            taintLevel = c.getString(5),
                            reasoningSummary = c.getString(6),
                            evidenceIds = c.getString(7),
                            userOverridden = c.getInt(8) == 1
                        )
                    )
                }
            }
        }
        return out
    }

    fun explainLastJson(): JsonObject {
        val last = getRecent(1).firstOrNull()
        return if (last == null) {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("has_decision", false)
                addProperty("message", "Abhi tak koi autonomous security block ya restriction record nahi hua hai Boss.")
            }
        } else {
            JsonObject().apply {
                addProperty("ok", true)
                addProperty("has_decision", true)
                addProperty("module", last.module)
                addProperty("action_taken", last.actionTaken)
                addProperty("taint_level", last.taintLevel)
                addProperty("confidence", "%.2f".format(last.confidence))
                addProperty("message", "Last decision (${last.module}): ${last.actionTaken}. Reason: ${last.reasoningSummary}")
            }
        }
    }

    companion object {
        private const val DB_NAME = "friday_decisions.db"
        private const val DB_VERSION = 1

        @Volatile
        private var cachedInstance: DecisionAuditTrail? = null

        fun getInstance(context: Context): DecisionAuditTrail =
            cachedInstance ?: synchronized(this) {
                cachedInstance ?: DecisionAuditTrail(context.applicationContext).also { cachedInstance = it }
            }
    }
}

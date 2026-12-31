package com.jarvis.assistant.core.v11

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Calendar
import java.util.Locale

/**
 * Module #3: Predictive Intelligence Engine.
 * Learns time-of-day habit patterns locally in SQLite and suggests the next likely action
 * without ever executing sensitive tasks without Boss's approval.
 */
class PredictiveIntelligenceEngine private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    data class Prediction(
        val actionKey: String,
        val displaySuggestion: String,
        val confidence: Float,
        val hitCount: Int
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS habit_events (
                action_key TEXT NOT NULL,
                hour_bucket INTEGER NOT NULL,
                hit_count INTEGER NOT NULL DEFAULT 1,
                last_seen_ms INTEGER NOT NULL,
                PRIMARY KEY (action_key, hour_bucket)
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS habit_events")
        onCreate(db)
    }

    fun recordAction(actionKey: String, hourOfDay: Int = currentHour()) {
        val key = actionKey.trim().lowercase(Locale.ROOT)
        if (key.isEmpty()) return
        val bucket = hourOfDay.coerceIn(0, 23)
        runCatching {
            val existingHits = readableDatabase.rawQuery(
                "SELECT hit_count FROM habit_events WHERE action_key = ? AND hour_bucket = ?",
                arrayOf(key, bucket.toString())
            ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

            val cv = ContentValues().apply {
                put("action_key", key)
                put("hour_bucket", bucket)
                put("hit_count", existingHits + 1)
                put("last_seen_ms", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("habit_events", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun predictNext(hourOfDay: Int = currentHour()): Prediction? {
        val bucket = hourOfDay.coerceIn(0, 23)
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT action_key, hit_count FROM habit_events WHERE hour_bucket BETWEEN ? AND ? ORDER BY hit_count DESC LIMIT 1",
                arrayOf((bucket - 1).coerceAtLeast(0).toString(), (bucket + 1).coerceAtMost(23).toString())
            ).use { c ->
                if (c.moveToFirst()) {
                    val key = c.getString(0)
                    val hits = c.getInt(1)
                    if (hits < 2) null
                    else {
                        val conf = (0.45f + (hits * 0.08f)).coerceAtMost(0.95f)
                        Prediction(
                            actionKey = key,
                            displaySuggestion = "Boss, is time par aap aksar '$key' karte ho ($hits×). Ready kar doon?",
                            confidence = conf,
                            hitCount = hits
                        )
                    }
                } else null
            }
        }.getOrNull()
    }

    companion object {
        private const val DB_NAME = "friday_predictive_habits.db"
        private const val DB_VERSION = 1

        @Volatile
        private var instance: PredictiveIntelligenceEngine? = null

        fun getInstance(context: Context): PredictiveIntelligenceEngine =
            instance ?: synchronized(this) {
                instance ?: PredictiveIntelligenceEngine(context.applicationContext).also { instance = it }
            }

        private fun currentHour(): Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    }
}

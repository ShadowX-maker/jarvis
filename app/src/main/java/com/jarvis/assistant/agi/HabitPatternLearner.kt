package com.jarvis.assistant.agi

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.util.Calendar

/**
 * #4 Self-Learning Habit Automator ("Auto-Skill Suggester", 0 API tokens).
 * Tracks repeated (tool/action, hour-of-day bucket) patterns locally and suggests
 * saving reusable routines/skills after 3+ repetitions.
 */
class HabitPatternLearner private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    data class HabitEvent(
        val action: String,
        val hourOfDay: Int,
        val count: Int,
        val dismissed: Boolean = false
    )

    data class HabitSuggestion(
        val suggestionKey: String,
        val suggestedName: String,
        val timeLabel: String,
        val actions: List<String>,
        val totalHits: Int
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS habit_counts (
                action TEXT NOT NULL,
                hour_bucket INTEGER NOT NULL,
                hit_count INTEGER NOT NULL DEFAULT 1,
                last_ts INTEGER NOT NULL,
                dismissed INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (action, hour_bucket)
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS habit_counts")
        onCreate(db)
    }

    fun recordAction(action: String, hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        if (action.isBlank() || action in ignoredActions) return
        val bucket = hourBucket(hourOfDay)
        val now = System.currentTimeMillis()
        runCatching {
            val db = writableDatabase
            val updated = db.rawQuery(
                "SELECT hit_count FROM habit_counts WHERE action=? AND hour_bucket=?",
                arrayOf(action, bucket.toString())
            ).use { c -> if (c.moveToFirst()) c.getInt(0) else null }

            if (updated == null) {
                db.insert("habit_counts", null, ContentValues().apply {
                    put("action", action)
                    put("hour_bucket", bucket)
                    put("hit_count", 1)
                    put("last_ts", now)
                    put("dismissed", 0)
                })
            } else {
                db.update("habit_counts", ContentValues().apply {
                    put("hit_count", updated + 1)
                    put("last_ts", now)
                }, "action=? AND hour_bucket=?", arrayOf(action, bucket.toString()))
            }
        }
    }

    fun dismissBucket(hourBucket: Int) {
        runCatching {
            writableDatabase.update(
                "habit_counts",
                ContentValues().apply { put("dismissed", 1) },
                "hour_bucket=?",
                arrayOf(hourBucket.toString())
            )
        }
    }

    fun getSuggestions(): List<HabitSuggestion> {
        val events = mutableListOf<HabitEvent>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT action, hour_bucket, hit_count, dismissed FROM habit_counts WHERE hit_count >= 3 AND dismissed = 0 ORDER BY hit_count DESC LIMIT 30",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    events.add(HabitEvent(c.getString(0), c.getInt(1), c.getInt(2), c.getInt(3) == 1))
                }
            }
        }
        return detectSuggestions(events)
    }

    fun suggestionsJson(): JsonObject {
        val list = getSuggestions()
        val arr = JsonArray()
        list.forEach { s ->
            arr.add(JsonObject().apply {
                addProperty("key", s.suggestionKey)
                addProperty("name", s.suggestedName)
                addProperty("time_window", s.timeLabel)
                addProperty("hits", s.totalHits)
                add("actions", JsonArray().apply { s.actions.forEach { add(it) } })
            })
        }
        return JsonObject().apply {
            addProperty("ok", true)
            addProperty("count", list.size)
            add("suggestions", arr)
            addProperty(
                "message",
                if (list.isEmpty()) "Abhi koi repeated habit pattern (3+ baar) detect nahi hua."
                else "Boss, ${list.size} auto-skill suggestion ready hai: ${list.first().suggestedName} (${list.first().timeLabel})."
            )
        }
    }

    companion object {
        private const val DB_NAME = "friday_habits.db"
        private const val DB_VERSION = 1

        private val ignoredActions = setOf(
            "get_current_time", "inspect_screen", "tap", "scroll", "wait", "task_done",
            "habit_suggestions", "get_weekly_report"
        )

        @Volatile
        private var cachedInstance: HabitPatternLearner? = null

        fun getInstance(context: Context): HabitPatternLearner =
            cachedInstance ?: synchronized(this) {
                cachedInstance ?: HabitPatternLearner(context.applicationContext).also { cachedInstance = it }
            }

        /** Groups hours into 4 human routine buckets: 0=Morning(6-11), 1=Afternoon(12-16), 2=Evening(17-20), 3=Night(21-5). */
        fun hourBucket(hourOfDay: Int): Int = when (hourOfDay) {
            in 6..11 -> 0
            in 12..16 -> 1
            in 17..20 -> 2
            else -> 3
        }

        fun bucketLabel(bucket: Int): String = when (bucket) {
            0 -> "Morning (6–11 AM)"
            1 -> "Afternoon (12–4 PM)"
            2 -> "Evening (5–8 PM)"
            else -> "Night (9 PM–5 AM)"
        }

        fun bucketSkillName(bucket: Int): String = when (bucket) {
            0 -> "Morning Routine"
            1 -> "Afternoon Boost"
            2 -> "Evening Wrap"
            else -> "Night Reset"
        }

        /** Pure-Kotlin detector turning repeated actions (count >= 3) into skill suggestions. */
        fun detectSuggestions(events: List<HabitEvent>, minHits: Int = 3): List<HabitSuggestion> {
            return events
                .filter { !it.dismissed && it.count >= minHits }
                .groupBy { it.hourOfDay } // hour_bucket stored here
                .map { (bucket, group) ->
                    HabitSuggestion(
                        suggestionKey = "habit_bucket_$bucket",
                        suggestedName = bucketSkillName(bucket),
                        timeLabel = bucketLabel(bucket),
                        actions = group.sortedByDescending { it.count }.map { it.action }.distinct().take(5),
                        totalHits = group.sumOf { it.count }
                    )
                }
                .sortedByDescending { it.totalHits }
        }
    }
}

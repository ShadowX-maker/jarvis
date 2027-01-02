package com.jarvis.assistant.core.agentic.engine

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Native SQLite checkpoint store for cross-session `GoalTask` resume.
 * Allows interrupted multi-step plans to resume cleanly after network drops or app restarts.
 */
class GoalCheckpointStore private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    data class GoalCheckpoint(
        val goalId: String,
        val goalText: String,
        val completedStepIds: String,
        val status: String,
        val updatedAtMs: Long
    )

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS goal_checkpoints (
                goal_id TEXT PRIMARY KEY,
                goal_text TEXT NOT NULL,
                completed_step_ids TEXT NOT NULL DEFAULT '',
                status TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_goal_chk_status ON goal_checkpoints(status, updated_at_ms)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_goal_chk_status ON goal_checkpoints(status, updated_at_ms)")
    }

    fun saveCheckpoint(goalId: String, goalText: String, completedStepIds: List<String>, status: String) {
        runCatching {
            val cv = ContentValues().apply {
                put("goal_id", goalId)
                put("goal_text", goalText)
                put("completed_step_ids", completedStepIds.joinToString(","))
                put("status", status)
                put("updated_at_ms", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("goal_checkpoints", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun getResumableGoals(limit: Int = 5): List<GoalCheckpoint> {
        val out = mutableListOf<GoalCheckpoint>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT * FROM goal_checkpoints WHERE status IN ('RUNNING', 'PAUSED', 'WAITING_CONFIRM') ORDER BY updated_at_ms DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(
                        GoalCheckpoint(
                            goalId = c.getString(c.getColumnIndexOrThrow("goal_id")),
                            goalText = c.getString(c.getColumnIndexOrThrow("goal_text")),
                            completedStepIds = c.getString(c.getColumnIndexOrThrow("completed_step_ids")),
                            status = c.getString(c.getColumnIndexOrThrow("status")),
                            updatedAtMs = c.getLong(c.getColumnIndexOrThrow("updated_at_ms"))
                        )
                    )
                }
            }
        }
        return out
    }

    fun markCompleted(goalId: String) {
        runCatching {
            val cv = ContentValues().apply {
                put("status", "DONE")
                put("updated_at_ms", System.currentTimeMillis())
            }
            writableDatabase.update("goal_checkpoints", cv, "goal_id = ?", arrayOf(goalId))
        }
    }

    companion object {
        private const val DB_NAME = "friday_goal_checkpoints.db"
        private const val DB_VERSION = 2

        @Volatile
        private var instance: GoalCheckpointStore? = null

        fun getInstance(context: Context): GoalCheckpointStore =
            instance ?: synchronized(this) {
                instance ?: GoalCheckpointStore(context.applicationContext).also { instance = it }
            }
    }
}

package com.jarvis.assistant.data

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.tools.BlockedApps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar

/**
 * Local JSON-backed Goal & Task Planner store with checkable completion state
 * and daily digest stats.
 */
class JarvisTaskStore(context: Context) {

    data class TaskItem(
        val id: Int,
        val title: String,
        val goal: String,
        val done: Boolean,
        val createdAtMs: Long,
        val completedAtMs: Long
    )

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _tasksFlow = MutableStateFlow(loadTasks())
    val tasksFlow: StateFlow<List<TaskItem>> = _tasksFlow.asStateFlow()

    @Synchronized
    fun getTasks(includeDone: Boolean = true): List<TaskItem> {
        return if (includeDone) _tasksFlow.value else _tasksFlow.value.filterNot { it.done }
    }

    @Synchronized
    fun addTask(rawTitle: String, rawGoal: String = ""): Result<TaskItem> {
        val title = rawTitle.trim()
        if (title.isEmpty()) return Result.failure(IllegalArgumentException("Task title is required."))
        if (title.length > MAX_TITLE_LENGTH) {
            return Result.failure(IllegalArgumentException("Task title is too long (max $MAX_TITLE_LENGTH chars)."))
        }
        if (BlockedApps.isSensitiveTextInput(false, "", title)) {
            return Result.failure(IllegalArgumentException("Refusing to store payment card numbers in tasks."))
        }
        val current = _tasksFlow.value.toMutableList()
        if (current.size >= MAX_TASKS) {
            // Evict oldest completed task if possible before rejecting.
            val oldestDone = current.indexOfLast { it.done }
            if (oldestDone >= 0) {
                current.removeAt(oldestDone)
            } else {
                return Result.failure(IllegalStateException("Maximum $MAX_TASKS active tasks reached. Complete or remove some first."))
            }
        }
        val id = prefs.getInt(KEY_NEXT_ID, 1)
        prefs.edit().putInt(KEY_NEXT_ID, id + 1).apply()

        val entry = TaskItem(
            id = id,
            title = title,
            goal = rawGoal.trim().take(60),
            done = false,
            createdAtMs = System.currentTimeMillis(),
            completedAtMs = 0L
        )
        current.add(0, entry)
        persist(current)
        return Result.success(entry)
    }

    @Synchronized
    fun planGoal(rawGoal: String, steps: List<String>): Result<List<TaskItem>> {
        val goal = rawGoal.trim().take(60)
        if (goal.isEmpty()) return Result.failure(IllegalArgumentException("Goal name is required."))
        val cleaned = steps.map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_PLAN_STEPS)
        if (cleaned.isEmpty()) return Result.failure(IllegalArgumentException("Provide at least 1 step for the goal plan."))

        val added = mutableListOf<TaskItem>()
        for (step in cleaned) {
            val res = addTask(step, goal)
            res.onSuccess { added.add(it) }
                .onFailure { return Result.failure(it) }
        }
        return Result.success(added)
    }

    @Synchronized
    fun setTaskDone(id: Int, done: Boolean): Boolean {
        val current = _tasksFlow.value.toMutableList()
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return false
        val item = current[idx]
        current[idx] = item.copy(
            done = done,
            completedAtMs = if (done) System.currentTimeMillis() else 0L
        )
        persist(current)
        return true
    }

    @Synchronized
    fun deleteTask(id: Int): Boolean {
        val current = _tasksFlow.value
        val kept = current.filterNot { it.id == id }
        if (kept.size == current.size) return false
        persist(kept)
        return true
    }

    @Synchronized
    fun clearCompleted(): Int {
        val current = _tasksFlow.value
        val kept = current.filterNot { it.done }
        val removed = current.size - kept.size
        if (removed > 0) persist(kept)
        return removed
    }

    @Synchronized
    fun getTodayStats(nowMs: Long = System.currentTimeMillis()): Pair<Int, Int> {
        val startOfDay = startOfLocalDayMs(nowMs)
        val pending = _tasksFlow.value.count { !it.done }
        val completedToday = _tasksFlow.value.count { it.done && it.completedAtMs >= startOfDay }
        return pending to completedToday
    }

    private fun persist(items: List<TaskItem>) {
        val arr = JsonArray()
        for (item in items) {
            arr.add(
                JsonObject().apply {
                    addProperty("id", item.id)
                    addProperty("title", item.title)
                    addProperty("goal", item.goal)
                    addProperty("done", item.done)
                    addProperty("createdAtMs", item.createdAtMs)
                    addProperty("completedAtMs", item.completedAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_TASKS, arr.toString()).apply()
        _tasksFlow.value = items
    }

    private fun loadTasks(): List<TaskItem> {
        val raw = prefs.getString(KEY_TASKS, null) ?: return emptyList()
        return runCatching {
            val arr = JsonParser.parseString(raw).asJsonArray
            arr.mapNotNull { el ->
                runCatching {
                    val obj = el.asJsonObject
                    TaskItem(
                        id = obj.get("id").asInt,
                        title = obj.get("title").asString,
                        goal = obj.get("goal")?.asString.orEmpty(),
                        done = obj.get("done")?.asBoolean ?: false,
                        createdAtMs = obj.get("createdAtMs")?.asLong ?: 0L,
                        completedAtMs = obj.get("completedAtMs")?.asLong ?: 0L
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val PREFS_NAME = "jarvis_tasks"
        private const val KEY_TASKS = "tasks_json"
        private const val KEY_NEXT_ID = "next_task_id"
        private const val MAX_TASKS = 100
        private const val MAX_TITLE_LENGTH = 200
        private const val MAX_PLAN_STEPS = 10

        internal fun startOfLocalDayMs(nowMs: Long): Long {
            return Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }
    }
}

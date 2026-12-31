package com.jarvis.assistant.core.v11

import java.util.concurrent.ConcurrentHashMap

/**
 * Module #7: Workflow Learning Intelligence.
 * Detects repeated command/action sequences (`>= 2` times) and suggests promoting
 * them into reusable 1-command routines (always with Boss approval).
 */
object WorkflowLearningEngine {

    private const val PROMOTE_AFTER = 2

    data class LearnedRoutine(
        val name: String,
        val steps: List<String>,
        val seenCount: Int
    )

    private val counts = ConcurrentHashMap<String, Int>()
    private val routines = ConcurrentHashMap<String, LearnedRoutine>()

    fun observeSequence(suggestedName: String, steps: List<String>): LearnedRoutine? {
        if (steps.size < 2) return null
        val key = steps.joinToString("|") { it.trim().lowercase() }
        val next = (counts[key] ?: 0) + 1
        counts[key] = next
        if (next >= PROMOTE_AFTER) {
            val routine = LearnedRoutine(suggestedName.trim().ifBlank { "Routine" }, steps, next)
            routines[key] = routine
            return routine
        }
        return null
    }

    fun getLearnedRoutines(): List<LearnedRoutine> =
        routines.values.sortedByDescending { it.seenCount }

    fun clearForTest() {
        counts.clear()
        routines.clear()
    }
}

package com.jarvis.assistant.core.governor.engine

/**
 * Tier-3 context optimizer: keeps only the last 4–6 conversation turns inside the active
 * prompt buffer and flags whether older context exists for on-demand `search_memory` lookup.
 */
object ContextSlidingWindow {

    data class WindowResult(
        val activeTurns: List<String>,
        val droppedTurnCount: Int,
        val olderContextAvailable: Boolean
    )

    fun slice(
        turns: List<String>,
        maxTurns: Int = 6,
        maxCharsPerTurn: Int = 360
    ): WindowResult {
        val cap = maxTurns.coerceIn(4, 6)
        if (turns.isEmpty()) return WindowResult(emptyList(), 0, false)
        val trimmed = turns.takeLast(cap).map { it.trim().take(maxCharsPerTurn) }
        val dropped = (turns.size - trimmed.size).coerceAtLeast(0)
        return WindowResult(
            activeTurns = trimmed,
            droppedTurnCount = dropped,
            olderContextAvailable = dropped > 0
        )
    }
}

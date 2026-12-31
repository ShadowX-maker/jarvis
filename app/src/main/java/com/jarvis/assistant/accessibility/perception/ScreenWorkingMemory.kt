package com.jarvis.assistant.accessibility.perception

import java.util.ArrayDeque

/**
 * Multi-screen visual working memory retaining compact summaries of the last 3 screens
 * so comparative requests ("pehle wale item se compare karo") work without navigating back.
 */
object ScreenWorkingMemory {

    private const val MAX_SCREENS = 3

    data class ScreenSnapshot(
        val packageName: String,
        val compactSummary: String,
        val timestampMs: Long = System.currentTimeMillis(),
        val screenHash: Int = 0
    )

    private val history = ArrayDeque<ScreenSnapshot>(MAX_SCREENS)

    @Synchronized
    fun record(packageName: String, compactSummary: String, screenHash: Int = 0) {
        val clean = compactSummary.trim().take(1200)
        if (clean.isEmpty()) return
        if (history.isNotEmpty() && history.first.compactSummary == clean && history.first.packageName == packageName && history.first.screenHash == screenHash) {
            return
        }
        if (history.size >= MAX_SCREENS) {
            history.removeLast()
        }
        history.addFirst(ScreenSnapshot(packageName, clean, System.currentTimeMillis(), screenHash))
    }

    @Synchronized
    fun lastHash(): Int? = history.firstOrNull()?.screenHash

    @Synchronized
    fun hasVisitedHash(hash: Int): Boolean =
        hash != 0 && history.any { it.screenHash == hash }

    @Synchronized
    fun getRecent(limit: Int = MAX_SCREENS): List<ScreenSnapshot> =
        history.toList().take(limit.coerceIn(1, MAX_SCREENS))

    @Synchronized
    fun formatForPrompt(): String {
        if (history.isEmpty()) return ""
        return history.mapIndexed { idx, snap ->
            val tag = if (idx == 0) "CURRENT" else "PREV-$idx"
            "[$tag | ${snap.packageName}]\n${snap.compactSummary.take(400)}"
        }.joinToString("\n---\n")
    }

    @Synchronized
    fun clear() {
        history.clear()
    }
}

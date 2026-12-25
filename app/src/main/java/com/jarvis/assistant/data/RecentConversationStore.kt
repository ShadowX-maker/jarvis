package com.jarvis.assistant.data

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.tools.BlockedApps
import java.util.Locale

/**
 * Persistent short-term conversation buffer for F.R.I.D.A.Y. v4.1.
 * Keeps up to 30 privacy-scrubbed recent turns for 48 hours so Friday remembers
 * what Boss said 15 minutes, 2 hours, or a day ago across silence timeouts,
 * reconnects (`onGoAway`), and app restarts.
 */
class RecentConversationStore(context: Context) {

    data class ChatTurn(
        val userText: String,
        val assistantText: String,
        val timestampMs: Long
    )

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun recordTurn(
        rawUserText: String,
        rawAssistantText: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val userText = rawUserText.replace(Regex("\\s+"), " ").trim().take(MAX_TURN_CHARS)
        val assistantText = rawAssistantText.replace(Regex("\\s+"), " ").trim().take(MAX_TURN_CHARS)
        if (userText.isEmpty() && assistantText.isEmpty()) return false
        if (isSensitive(userText) || isSensitive(assistantText)) return false

        val current = pruneTurns(
            turns = loadTurnsInternal().toMutableList().apply {
                add(ChatTurn(userText = userText, assistantText = assistantText, timestampMs = nowMs))
            },
            nowMs = nowMs,
            maxAgeMs = MAX_AGE_MS,
            maxTurns = MAX_STORED_TURNS
        )
        persistTurnsInternal(current)
        return true
    }

    @Synchronized
    fun getRecentTurns(
        maxTurns: Int = MAX_STORED_TURNS,
        nowMs: Long = System.currentTimeMillis(),
        query: String? = null,
        maxMinutesAgo: Int? = null
    ): List<ChatTurn> {
        val pruned = pruneTurns(
            turns = loadTurnsInternal(),
            nowMs = nowMs,
            maxAgeMs = MAX_AGE_MS,
            maxTurns = MAX_STORED_TURNS
        )
        return filterTurns(pruned, nowMs = nowMs, query = query, maxMinutesAgo = maxMinutesAgo)
            .takeLast(maxTurns.coerceIn(1, MAX_STORED_TURNS))
    }

    @Synchronized
    fun getFormattedTurnsForPrompt(
        maxTurns: Int = MAX_PROMPT_TURNS,
        nowMs: Long = System.currentTimeMillis()
    ): List<String> {
        val recent = getRecentTurns(maxTurns = maxTurns, nowMs = nowMs)
        return formatForPrompt(recent, nowMs)
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY_TURNS).apply()
    }

    private fun isSensitive(text: String): Boolean {
        if (text.isEmpty()) return false
        return AutoMemoryExtractor.containsSensitiveSecret(text) ||
            runCatching { BlockedApps.isSensitiveTextInput(false, "", text) }.getOrDefault(false)
    }

    private fun loadTurnsInternal(): List<ChatTurn> {
        val raw = prefs.getString(KEY_TURNS, null) ?: return emptyList()
        return runCatching {
            val arr = JsonParser.parseString(raw).asJsonArray
            arr.mapNotNull { el ->
                runCatching {
                    val obj = el.asJsonObject
                    ChatTurn(
                        userText = obj.get("u")?.asString.orEmpty(),
                        assistantText = obj.get("a")?.asString.orEmpty(),
                        timestampMs = obj.get("t")?.asLong ?: 0L
                    )
                }.getOrNull()?.takeIf { it.timestampMs > 0L && (it.userText.isNotBlank() || it.assistantText.isNotBlank()) }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistTurnsInternal(turns: List<ChatTurn>) {
        val arr = JsonArray()
        for (turn in turns) {
            arr.add(
                JsonObject().apply {
                    addProperty("u", turn.userText)
                    addProperty("a", turn.assistantText)
                    addProperty("t", turn.timestampMs)
                }
            )
        }
        prefs.edit().putString(KEY_TURNS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_recent_chat"
        private const val KEY_TURNS = "turns_json"
        const val MAX_STORED_TURNS = 30
        const val MAX_PROMPT_TURNS = 14
        const val MAX_AGE_MS = 48L * 60 * 60 * 1000
        private const val MAX_TURN_CHARS = 260

        internal fun pruneTurns(
            turns: List<ChatTurn>,
            nowMs: Long,
            maxAgeMs: Long = MAX_AGE_MS,
            maxTurns: Int = MAX_STORED_TURNS
        ): List<ChatTurn> {
            val cutoff = nowMs - maxAgeMs
            return turns
                .filter { it.timestampMs >= cutoff && it.timestampMs <= nowMs + 60_000L }
                .sortedBy { it.timestampMs }
                .takeLast(maxTurns.coerceAtLeast(1))
        }

        internal fun filterTurns(
            turns: List<ChatTurn>,
            nowMs: Long,
            query: String? = null,
            maxMinutesAgo: Int? = null
        ): List<ChatTurn> {
            val cleanQuery = query?.trim()?.lowercase(Locale.US).orEmpty()
            val minTimestamp = if (maxMinutesAgo != null && maxMinutesAgo > 0) {
                nowMs - (maxMinutesAgo.toLong() * 60_000L)
            } else {
                Long.MIN_VALUE
            }
            return turns.filter { turn ->
                val timeOk = turn.timestampMs >= minTimestamp
                val queryOk = cleanQuery.isEmpty() ||
                    turn.userText.lowercase(Locale.US).contains(cleanQuery) ||
                    turn.assistantText.lowercase(Locale.US).contains(cleanQuery)
                timeOk && queryOk
            }
        }

        internal fun formatForPrompt(turns: List<ChatTurn>, nowMs: Long): List<String> {
            return turns.map { turn ->
                val age = formatRelativeAge((nowMs - turn.timestampMs).coerceAtLeast(0L))
                buildString {
                    append("[$age] ")
                    if (turn.userText.isNotBlank()) {
                        append("Boss: ").append(turn.userText)
                    }
                    if (turn.assistantText.isNotBlank()) {
                        if (turn.userText.isNotBlank()) append(" | ")
                        append("Friday: ").append(turn.assistantText)
                    }
                }
            }
        }

        internal fun formatRelativeAge(ageMs: Long): String {
            val seconds = ageMs / 1_000L
            val minutes = seconds / 60L
            val hours = minutes / 60L
            return when {
                seconds < 60L -> "just now"
                minutes < 60L -> "${minutes}m ago"
                hours < 24L -> "${hours}h ago"
                else -> "${hours / 24L}d ago"
            }
        }
    }
}

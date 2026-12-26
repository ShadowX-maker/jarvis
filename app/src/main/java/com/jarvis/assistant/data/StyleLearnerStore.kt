package com.jarvis.assistant.data

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Locale

/**
 * Smart Style & Tone Learner for F.R.I.D.A.Y. v4.7.
 * Observes Boss's natural turns locally on-device (never uploaded separately) to adapt:
 * - Language blend (Hinglish / English / Hindi / Gujarati)
 * - Preferred brevity (ultra-short / balanced / detailed)
 * - Tone vibe (playful/casual, formal, direct/urgent)
 * - Recurring phrases & explicit style instructions.
 */
class StyleLearnerStore(context: Context) {

    data class TurnSignal(
        val language: String,
        val wordCount: Int,
        val tone: String,
        val explicitBrevity: String?,
        val keywords: List<String>
    )

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun observeUserTurn(rawText: String) {
        val text = rawText.trim()
        if (text.length < 3) return
        if (AutoMemoryExtractor.containsSensitiveSecret(text)) return

        val signal = analyzeTurn(text)
        val state = loadState()

        val total = state.optInt("total_turns", 0) + 1
        state.addProperty("total_turns", total)

        val langKey = "lang_${signal.language}"
        state.addProperty(langKey, state.optInt(langKey, 0) + 1)

        val toneKey = "tone_${signal.tone}"
        state.addProperty(toneKey, state.optInt(toneKey, 0) + 1)

        val totalWords = state.optInt("total_words", 0) + signal.wordCount
        state.addProperty("total_words", totalWords)

        if (signal.explicitBrevity != null) {
            state.addProperty("explicit_brevity", signal.explicitBrevity)
        }

        val phrases = loadPhraseCounts(state)
        for (kw in signal.keywords) {
            phrases[kw] = (phrases[kw] ?: 0) + 1
        }
        val trimmedPhrases = JsonObject()
        phrases.entries
            .sortedByDescending { it.value }
            .take(MAX_TRACKED_PHRASES)
            .forEach { (k, v) -> trimmedPhrases.addProperty(k, v) }
        state.add("phrases", trimmedPhrases)

        prefs.edit().putString(KEY_STATE, state.toString()).apply()
    }

    @Synchronized
    fun setCustomNote(rawNote: String) {
        val cleaned = rawNote.trim().take(200)
        val state = loadState()
        if (cleaned.isEmpty()) {
            state.remove("custom_note")
        } else {
            state.addProperty("custom_note", cleaned)
        }
        prefs.edit().putString(KEY_STATE, state.toString()).apply()
    }

    @Synchronized
    fun reset() {
        prefs.edit().remove(KEY_STATE).apply()
    }

    @Synchronized
    fun formatForPrompt(): String {
        val state = loadState()
        val total = state.optInt("total_turns", 0)
        val customNote = state.optString("custom_note", "")
        if (total < 2 && customNote.isBlank()) return ""

        return buildStyleSummary(
            totalTurns = total,
            langCounts = mapOf(
                "Hinglish" to state.optInt("lang_Hinglish", 0),
                "English" to state.optInt("lang_English", 0),
                "Hindi" to state.optInt("lang_Hindi", 0),
                "Gujarati" to state.optInt("lang_Gujarati", 0)
            ),
            toneCounts = mapOf(
                "casual" to state.optInt("tone_casual", 0),
                "formal" to state.optInt("tone_formal", 0),
                "direct" to state.optInt("tone_direct", 0),
                "balanced" to state.optInt("tone_balanced", 0)
            ),
            totalWords = state.optInt("total_words", 0),
            explicitBrevity = state.optString("explicit_brevity", "").ifBlank { null },
            topPhrases = loadPhraseCounts(state).entries
                .filter { it.value >= 2 }
                .sortedByDescending { it.value }
                .take(5)
                .map { it.key },
            customNote = customNote.ifBlank { null }
        )
    }

    private fun loadState(): JsonObject {
        val raw = prefs.getString(KEY_STATE, null) ?: return JsonObject()
        return runCatching { JsonParser.parseString(raw).asJsonObject }.getOrDefault(JsonObject())
    }

    private fun loadPhraseCounts(state: JsonObject): MutableMap<String, Int> {
        val map = LinkedHashMap<String, Int>()
        val obj = runCatching { state.getAsJsonObject("phrases") }.getOrNull() ?: return map
        for (entry in obj.entrySet()) {
            val count = runCatching { entry.value.asInt }.getOrDefault(0)
            if (count > 0) map[entry.key] = count
        }
        return map
    }

    private fun JsonObject.optInt(key: String, default: Int): Int {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else runCatching { el.asInt }.getOrDefault(default)
    }

    private fun JsonObject.optString(key: String, default: String): String {
        val el = get(key) ?: return default
        return if (el.isJsonNull) default else runCatching { el.asString }.getOrDefault(default)
    }

    companion object {
        private const val PREFS_NAME = "jarvis_style_profile"
        private const val KEY_STATE = "style_state_json"
        private const val MAX_TRACKED_PHRASES = 24

        private val HINGLISH_MARKERS = setOf(
            "kya", "hai", "hain", "kar", "karo", "kardo", "mujhe", "mera", "meri", "mere",
            "bhai", "yaar", "aaj", "kal", "abhi", "batao", "nahi", "nahin", "thoda", "zyada",
            "pehle", "baad", "chalo", "sun", "suno", "haan", "achha", "accha", "theek", "thike",
            "baje", "kaam", "paisa", "kaisa", "kaise", "kahan", "kyu", "kyun", "wala", "wali",
            "kitna", "kitne", "dekh", "dekho", "laga", "rakh", "rakho", "bolo", "bhej", "samjhao"
        )

        private val CASUAL_MARKERS = setOf(
            "yaar", "bro", "bhai", "mast", "op", "cool", "haha", "lol", "chill", "vibe", "tagda", "badiya"
        )

        private val FORMAL_MARKERS = setOf(
            "please", "kindly", "would", "could", "regards", "thank", "appreciate", "schedule"
        )

        private val DIRECT_MARKERS = setOf(
            "jaldi", "fast", "quick", "urgent", "asap", "short", "brief", "seedha", "turant", "abhi"
        )

        private val STOPWORDS = setOf(
            "the", "and", "for", "that", "this", "with", "from", "have", "what", "when", "where",
            "your", "about", "just", "like", "into", "mera", "meri", "mere", "mujhe", "karo",
            "kardo", "haan", "nahi", "hai", "hain", "kya", "bhi", "aur", "mein", "par", "se", "ko", "ke", "ka", "ki"
        )

        internal fun analyzeTurn(rawText: String): TurnSignal {
            val trimmed = rawText.trim()
            val lower = trimmed.lowercase(Locale.US)
            val hasDevanagari = trimmed.any { it in '\u0900'..'\u097F' }
            val hasGujarati = trimmed.any { it in '\u0A80'..'\u0AFF' }
            val words = lower.split(Regex("[^a-z0-9\\u0900-\\u097F\\u0A80-\\u0AFF']+"))
                .filter { it.isNotEmpty() }

            val language = when {
                hasGujarati -> "Gujarati"
                hasDevanagari -> "Hindi"
                words.any { it in HINGLISH_MARKERS } -> "Hinglish"
                else -> "English"
            }

            val tone = when {
                words.any { it in DIRECT_MARKERS } -> "direct"
                words.any { it in CASUAL_MARKERS } -> "casual"
                words.any { it in FORMAL_MARKERS } -> "formal"
                else -> "balanced"
            }

            val explicitBrevity = when {
                listOf("short mein", "short bolo", "ek line", "one line", "briefly", "in short", "keep it short").any { lower.contains(it) } -> "ultra-short (1 crisp line)"
                listOf("detail mein", "in detail", "poora explain", "deep dive", "step by step", "elaborate").any { lower.contains(it) } -> "detailed when asked"
                else -> null
            }

            val keywords = words
                .filter { it.length >= 4 && it !in STOPWORDS && !it.all(Char::isDigit) }
                .distinct()
                .take(4)

            return TurnSignal(
                language = language,
                wordCount = words.size,
                tone = tone,
                explicitBrevity = explicitBrevity,
                keywords = keywords
            )
        }

        internal fun buildStyleSummary(
            totalTurns: Int,
            langCounts: Map<String, Int>,
            toneCounts: Map<String, Int>,
            totalWords: Int,
            explicitBrevity: String?,
            topPhrases: List<String>,
            customNote: String?
        ): String {
            val parts = ArrayList<String>()
            if (totalTurns >= 2) {
                val topLang = langCounts.maxByOrNull { it.value }
                if (topLang != null && topLang.value > 0) {
                    val pct = ((topLang.value * 100f) / totalTurns).toInt().coerceIn(1, 100)
                    parts.add("primary ${topLang.key} ($pct%)")
                }
                val topTone = toneCounts.filter { it.key != "balanced" }.maxByOrNull { it.value }
                if (topTone != null && topTone.value >= 2) {
                    parts.add("${topTone.key} vibe")
                }
                val avgWords = totalWords / totalTurns.coerceAtLeast(1)
                val brevity = explicitBrevity ?: when {
                    avgWords <= 6 -> "ultra-short punchy replies"
                    avgWords >= 16 -> "thorough structured replies"
                    else -> "balanced concise replies"
                }
                parts.add("prefers $brevity")
                if (topPhrases.isNotEmpty()) {
                    parts.add("frequent words: ${topPhrases.joinToString(", ")}")
                }
            } else if (explicitBrevity != null) {
                parts.add("prefers $explicitBrevity")
            }
            if (!customNote.isNullOrBlank()) {
                parts.add("explicit style note: \"$customNote\"")
            }
            return if (parts.isEmpty()) "" else "Learned Boss style ($totalTurns turns): ${parts.joinToString("; ")}."
        }
    }
}

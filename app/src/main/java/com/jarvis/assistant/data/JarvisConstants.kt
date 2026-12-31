package com.jarvis.assistant.data

/**
 * Core app-wide constants for wake phrases, Gemini Live model/endpoint, and voices.
 */
object JarvisConstants {
    val WAKE_PHRASES: List<String> = listOf("hey sera", "ok sera", "sera", "hey sarah", "sarah", "hey sara", "sara")

    data class LiveModelOption(
        val id: String,
        val label: String,
        val shortLabel: String
    )

    // GA default plus real verified BidiGenerateContent fallbacks.
    const val GEMINI_MODEL = "models/gemini-live-1"
    const val GEMINI_LIVE_MODEL_AUTO = "auto"
    const val GEMINI_MODEL_4_LIVE = "models/gemini-4-live"
    const val GEMINI_MODEL_3_8_LIVE = "models/gemini-3.8-live"
    const val GEMINI_MODEL_3_1_LIVE = "models/gemini-3.1-flash-live-preview"
    const val GEMINI_MODEL_2_5_NATIVE_AUDIO = "models/gemini-2.5-flash-native-audio-preview-12-2025"

    val GEMINI_LIVE_FALLBACK_ORDER: List<String> = listOf(
        GEMINI_MODEL,
        GEMINI_MODEL_4_LIVE,
        GEMINI_MODEL_3_8_LIVE,
        GEMINI_MODEL_3_1_LIVE,
        GEMINI_MODEL_2_5_NATIVE_AUDIO
    )

    val GEMINI_LIVE_MODELS: List<LiveModelOption> = listOf(
        LiveModelOption(GEMINI_LIVE_MODEL_AUTO, "Auto (Live 1 → 4 → 3.8 → 3.1 → 2.5)", "Auto"),
        LiveModelOption(GEMINI_MODEL, "Gemini Live 1 (GA)", "Live 1"),
        LiveModelOption(GEMINI_MODEL_4_LIVE, "Gemini 4 Live", "4 Live"),
        LiveModelOption(GEMINI_MODEL_3_8_LIVE, "Gemini 3.8 Live", "3.8 Live"),
        LiveModelOption(GEMINI_MODEL_3_1_LIVE, "Gemini 3.1 Flash Live", "3.1 Live"),
        LiveModelOption(GEMINI_MODEL_2_5_NATIVE_AUDIO, "Gemini 2.5 Flash Audio", "2.5 Audio")
    )

    const val GEMINI_WS_ENDPOINT =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

    fun resolveInitialLiveModel(preferredId: String?): String {
        val clean = preferredId?.trim().orEmpty()
        return if (clean in GEMINI_LIVE_FALLBACK_ORDER) clean else GEMINI_MODEL
    }

    fun shortLabelForModel(modelId: String): String {
        return GEMINI_LIVE_MODELS.firstOrNull { it.id == modelId }?.shortLabel ?: modelId
    }

    fun nextFallbackModel(
        currentModel: String,
        exhaustedModels: Set<String>,
        autoFallbackEnabled: Boolean
    ): String? {
        if (!autoFallbackEnabled) return null
        val blocked = exhaustedModels + currentModel
        val currentIdx = GEMINI_LIVE_FALLBACK_ORDER.indexOf(currentModel)
        // First walk forward in priority order (Live 1 -> 3.1 -> 2.5), then wrap to any untried model.
        if (currentIdx >= 0) {
            for (i in (currentIdx + 1) until GEMINI_LIVE_FALLBACK_ORDER.size) {
                val candidate = GEMINI_LIVE_FALLBACK_ORDER[i]
                if (candidate !in blocked) return candidate
            }
        }
        return GEMINI_LIVE_FALLBACK_ORDER.firstOrNull { it !in blocked }
    }

    fun isDefiniteQuotaOrMissingModel(code: Int, reason: String): Boolean {
        val lower = reason.lowercase()
        if (code == 1000 || code == 1001) return false
        return lower.contains("quota") ||
            lower.contains("resource has been exhausted") ||
            lower.contains("resource_exhausted") ||
            lower.contains("rate limit") ||
            lower.contains("rate_limit") ||
            lower.contains("too many requests") ||
            lower.contains("429") ||
            lower.contains("not found") ||
            lower.contains("not supported") ||
            lower.contains("unsupported model") ||
            lower.contains("deprecated")
    }

    fun shouldSwitchModelOnError(code: Int, reason: String): Boolean {
        val lower = reason.lowercase()
        if (code == 1000 || code == 1001) return false
        return isDefiniteQuotaOrMissingModel(code, reason) ||
            code == 1011 ||
            lower.contains("limit")
    }

    fun formatModelSwitchReason(code: Int, reason: String): String {
        val lower = reason.lowercase()
        return when {
            lower.contains("quota") || lower.contains("resource has been exhausted") ||
                lower.contains("resource_exhausted") || lower.contains("429") ||
                lower.contains("rate limit") || lower.contains("rate_limit") ||
                lower.contains("too many requests") -> "quota hit"
            lower.contains("not found") -> "not found"
            lower.contains("not supported") || lower.contains("unsupported") -> "unsupported"
            lower.contains("deprecated") -> "deprecated"
            code > 0 -> "ws $code"
            reason.isNotBlank() -> reason.take(20).lowercase().trim()
            else -> "unavailable"
        }
    }

    const val DEFAULT_VOICE = "Kore"
    val FEMALE_VOICES: Set<String> = setOf("Kore", "Aoede", "Leda", "Zephyr")
    val ALL_VOICES: List<String> = listOf(
        "Aoede",
        "Charon",
        "Kore",
        "Fenrir",
        "Puck",
        "Leda",
        "Orus",
        "Zephyr"
    )

    const val DEFAULT_LANGUAGE = "auto"
    val SUPPORTED_LANGUAGES: List<String> = listOf(
        "auto",
        "Hinglish",
        "Hindi",
        "English"
    )

    const val DEFAULT_PERSONA = "default"
    val SUPPORTED_PERSONAS: List<String> = listOf(
        "default",
        "concise",
        "study buddy",
        "friendly"
    )

    const val DEFAULT_SILENCE_TIMEOUT_SEC = 10
    val SILENCE_TIMEOUT_OPTIONS_SEC: List<Int> = listOf(10, 20, 30, 60)
}

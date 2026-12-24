package com.jarvis.assistant.data

/**
 * Core app-wide constants for wake phrases, Gemini Live model/endpoint, and voices.
 */
object JarvisConstants {
    val WAKE_PHRASES: List<String> = listOf("hey jarvis", "ok jarvis", "jarvis")

    // Upgraded from legacy gemini-3.1-flash-live-preview to GA Gemini Live 1.
    const val GEMINI_MODEL = "models/gemini-live-1"
    const val GEMINI_WS_ENDPOINT =
        "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"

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

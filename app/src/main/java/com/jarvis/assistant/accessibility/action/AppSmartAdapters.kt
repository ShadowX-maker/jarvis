package com.jarvis.assistant.accessibility.action

/**
 * Lightweight app-specific smart heuristics for WhatsApp, Spotify, YouTube, Uber, Ola, and Rapido.
 * Accelerates node targeting and tap accuracy with 0 LLM tokens.
 */
object AppSmartAdapters {

    data class AdapterHint(
        val appName: String,
        val packageName: String,
        val primaryInputHints: List<String>,
        val primaryActionHints: List<String>,
        val confirmationRequiredLabels: List<String>
    )

    private val ADAPTERS = listOf(
        AdapterHint(
            appName = "WhatsApp",
            packageName = "com.whatsapp",
            primaryInputHints = listOf("message", "type a message", "search"),
            primaryActionHints = listOf("send", "voice message", "attach"),
            confirmationRequiredLabels = listOf("send", "delete for everyone")
        ),
        AdapterHint(
            appName = "Spotify",
            packageName = "com.spotify.music",
            primaryInputHints = listOf("what do you want to listen to", "search"),
            primaryActionHints = listOf("play", "pause", "next", "previous", "shuffle"),
            confirmationRequiredLabels = emptyList()
        ),
        AdapterHint(
            appName = "YouTube",
            packageName = "com.google.android.youtube",
            primaryInputHints = listOf("search youtube", "search"),
            primaryActionHints = listOf("play", "pause", "skip", "skip ad", "fullscreen"),
            confirmationRequiredLabels = listOf("buy", "subscribe", "join")
        ),
        AdapterHint(
            appName = "Uber",
            packageName = "com.ubercab",
            primaryInputHints = listOf("where to", "enter destination", "pickup"),
            primaryActionHints = listOf("choose", "confirm pickup", "see prices"),
            confirmationRequiredLabels = listOf("confirm uber", "book", "pay")
        ),
        AdapterHint(
            appName = "Ola",
            packageName = "com.olacabs.customer",
            primaryInputHints = listOf("search destination", "drop"),
            primaryActionHints = listOf("confirm", "select"),
            confirmationRequiredLabels = listOf("book now", "confirm booking", "pay")
        ),
        AdapterHint(
            appName = "Rapido",
            packageName = "com.rapido.passenger",
            primaryInputHints = listOf("where are you going", "drop location"),
            primaryActionHints = listOf("book", "select"),
            confirmationRequiredLabels = listOf("book bike", "book auto", "confirm", "pay")
        )
    )

    fun forPackage(packageName: String?): AdapterHint? {
        if (packageName.isNullOrBlank()) return null
        return ADAPTERS.firstOrNull { it.packageName.equals(packageName, ignoreCase = true) }
    }

    fun requiresConfirmation(packageName: String?, label: String): Boolean {
        val adapter = forPackage(packageName) ?: return false
        val lower = label.trim().lowercase()
        return adapter.confirmationRequiredLabels.any { lower.contains(it) }
    }
}

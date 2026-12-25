package com.jarvis.assistant.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds the active structured Visual Card displayed on the Home screen
 * alongside Friday's live voice reply. Automatically suppresses non-critical cards
 * while Smart Driving Mode is active.
 */
object VisualCardStore {

    val VALID_TYPES = setOf("person", "product", "fact", "comparison", "timeline", "market", "none")

    data class VisualCard(
        val type: String,
        val title: String,
        val subtitle: String,
        val keyPoints: List<String>,
        val sourceName: String,
        val autoDismissSeconds: Int,
        val createdAtMs: Long
    )

    private val _cardFlow = MutableStateFlow<VisualCard?>(null)
    val cardFlow: StateFlow<VisualCard?> = _cardFlow.asStateFlow()

    @Synchronized
    fun showCard(
        rawType: String,
        rawTitle: String,
        rawSubtitle: String = "",
        rawKeyPoints: List<String> = emptyList(),
        rawSourceName: String = "",
        autoDismissSeconds: Int = 12,
        drivingModeActive: Boolean = false
    ): Boolean {
        val type = rawType.trim().lowercase().ifBlank { "fact" }
        val title = rawTitle.trim().take(80)
        if (type == "none" || title.isEmpty()) {
            _cardFlow.value = null
            return false
        }
        // Smart Driving Mode suppresses visual cards so Boss keeps eyes on the road.
        if (drivingModeActive) {
            _cardFlow.value = null
            return false
        }
        val safeType = if (type in VALID_TYPES) type else "fact"
        val cleanPoints = rawKeyPoints
            .map { sanitizePlainText(it).take(90) }
            .filter { it.isNotEmpty() }
            .take(5)
        _cardFlow.value = VisualCard(
            type = safeType,
            title = sanitizePlainText(title),
            subtitle = sanitizePlainText(rawSubtitle).take(100),
            keyPoints = cleanPoints,
            sourceName = sanitizePlainText(rawSourceName).take(50),
            autoDismissSeconds = autoDismissSeconds.coerceIn(5, 60),
            createdAtMs = System.currentTimeMillis()
        )
        return true
    }

    @Synchronized
    fun dismiss() {
        _cardFlow.value = null
    }

    internal fun sanitizePlainText(raw: String): String {
        return raw
            .replace(Regex("""<[^>]*>"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}

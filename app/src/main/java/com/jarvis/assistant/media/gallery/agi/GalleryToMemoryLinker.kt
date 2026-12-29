package com.jarvis.assistant.media.gallery.agi

import com.jarvis.assistant.media.gallery.data.GalleryIndexEntity

/**
 * Scans screenshots for actionable signals (deadlines, tracking IDs, assignments, code snippets)
 * and generates lightweight 1-tap proactive memory/task suggestions.
 */
object GalleryToMemoryLinker {

    enum class SignalType {
        DEADLINE,
        TRACKING_ID,
        ASSIGNMENT,
        CODE_SNIPPET
    }

    data class MemorySuggestion(
        val mediaId: Long,
        val displayName: String,
        val signalType: SignalType,
        val prompt: String,
        val snippet: String
    )

    private val DEADLINE_REGEX = Regex(
        "(deadline|due\\s+date|last\\s+date|submit\\s+by|exam\\s+on)\\s*[:\\-]?\\s*([^\\n]{3,40})",
        RegexOption.IGNORE_CASE
    )
    private val TRACKING_REGEX = Regex(
        "(tracking\\s*(?:id|no|#)|awb|order\\s*id)\\s*[:\\-]?\\s*([A-Z0-9\\-]{6,22})",
        RegexOption.IGNORE_CASE
    )
    private val ASSIGNMENT_REGEX = Regex(
        "(assignment|homework|lab\\s+manual|semester\\s+\\d+|practical)",
        RegexOption.IGNORE_CASE
    )
    private val CODE_REGEX = Regex(
        "(fun\\s+\\w+\\(|def\\s+\\w+\\(|class\\s+\\w+|import\\s+[a-z0-9_.]+)",
        RegexOption.IGNORE_CASE
    )

    fun scan(items: List<GalleryIndexEntity>): List<MemorySuggestion> {
        val suggestions = mutableListOf<MemorySuggestion>()
        for (item in items) {
            if (!item.isScreenshot && !item.labels.contains("document")) continue
            val text = "${item.displayName}\n${item.ocrText}"
            if (text.isBlank()) continue

            val deadlineMatch = DEADLINE_REGEX.find(text)
            if (deadlineMatch != null) {
                suggestions.add(
                    MemorySuggestion(
                        item.mediaId,
                        item.displayName,
                        SignalType.DEADLINE,
                        "Add deadline to Tasks?",
                        deadlineMatch.value.take(60)
                    )
                )
                continue
            }
            val trackingMatch = TRACKING_REGEX.find(text)
            if (trackingMatch != null) {
                suggestions.add(
                    MemorySuggestion(
                        item.mediaId,
                        item.displayName,
                        SignalType.TRACKING_ID,
                        "Save tracking ID to Second Brain?",
                        trackingMatch.value.take(60)
                    )
                )
                continue
            }
            if (ASSIGNMENT_REGEX.containsMatchIn(text)) {
                suggestions.add(
                    MemorySuggestion(
                        item.mediaId,
                        item.displayName,
                        SignalType.ASSIGNMENT,
                        "Save assignment screenshot to Study Notes?",
                        item.displayName
                    )
                )
                continue
            }
            if (CODE_REGEX.containsMatchIn(text)) {
                suggestions.add(
                    MemorySuggestion(
                        item.mediaId,
                        item.displayName,
                        SignalType.CODE_SNIPPET,
                        "Save code snippet to Second Brain?",
                        item.displayName
                    )
                )
            }
        }
        return suggestions.take(12)
    }
}

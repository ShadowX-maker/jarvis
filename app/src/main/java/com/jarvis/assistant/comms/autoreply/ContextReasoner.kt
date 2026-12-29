package com.jarvis.assistant.comms.autoreply

import java.util.Locale

/**
 * Generates privacy-safe availability hints from active `ContextMode` and optional calendar summary.
 * NEVER leaks exact GPS coordinates to non-family contacts.
 */
object ContextReasoner {

    fun buildStatusHint(
        contextMode: String,
        relationship: RelationshipType,
        upcomingEventEndLabel: String? = null
    ): String {
        val mode = contextMode.trim().uppercase(Locale.ROOT)
        val isFamily = relationship == RelationshipType.FAMILY
        return when (mode) {
            "DRIVING" -> if (isFamily) "driving kar raha hoon, pahunch ke call karta hoon" else "currently driving, will call back shortly"
            "STUDY" -> {
                val until = upcomingEventEndLabel?.let { " until $it" }.orEmpty()
                if (isFamily) "padhai/lecture mein hoon$until, free hoke call karta hoon" else "in a study/lecture session$until, will reply soon"
            }
            "WORK", "FOCUS" -> {
                val until = upcomingEventEndLabel?.let { " until $it" }.orEmpty()
                if (isFamily) "kaam mein busy hoon$until, thodi der mein baat karta hoon" else "in focus/work mode$until, will get back shortly"
            }
            "SLEEP" -> if (isFamily) "so raha hoon, subah call karta hoon" else "away right now, will respond in the morning"
            else -> if (isFamily) "thoda busy hoon, jaldi reply karta hoon" else "currently busy, will reply when free"
        }
    }

    /**
     * Strip any raw coordinate pairs (`lat, lon`) before placing text into an outbound reply.
     */
    fun stripCoordinates(text: String): String =
        text.replace(Regex("-?\\d{1,2}\\.\\d{3,}\\s*,\\s*-?\\d{1,3}\\.\\d{3,}"), "[location hidden]")
}

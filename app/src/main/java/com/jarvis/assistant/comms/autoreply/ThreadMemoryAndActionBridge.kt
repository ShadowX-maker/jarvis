package com.jarvis.assistant.comms.autoreply

import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Rolling ring buffer holding the last `8` messages per conversation thread
 * plus lightweight offline action-request detection (scheduling / file sharing).
 */
object ThreadMemoryAndActionBridge {

    private const val MAX_MESSAGES_PER_THREAD = 8

    private val threads = ConcurrentHashMap<String, ArrayDeque<ThreadMessage>>()

    fun appendMessage(threadKey: String, message: ThreadMessage) {
        val key = PersonaMirrorEngine.normalizeKey(threadKey)
        synchronized(this) {
            val dq = threads.getOrPut(key) { ArrayDeque(MAX_MESSAGES_PER_THREAD) }
            dq.addLast(message)
            while (dq.size > MAX_MESSAGES_PER_THREAD) {
                dq.removeFirst()
            }
        }
    }

    fun getThread(threadKey: String, contactName: String = threadKey): ThreadContext {
        val key = PersonaMirrorEngine.normalizeKey(threadKey)
        val snapshot = synchronized(this) {
            threads[key]?.toList().orEmpty()
        }
        return ThreadContext(threadKey = key, contactName = contactName, messages = snapshot)
    }

    /**
     * Detect actionable requests in incoming text so the draft card can attach
     * a Calendar check or file-lookup hint before Boss confirms.
     */
    fun detectActionHint(incomingText: String): String? {
        val lower = incomingText.trim().lowercase(Locale.ROOT)
        return when {
            listOf("free friday", "free tomorrow", "free at", "meeting", "schedule", "mil sakte").any { lower.contains(it) } ->
                "Calendar clash check recommended before replying."
            listOf("send me", "pdf", "notes", "file bhej", "document bhej", "share the").any { lower.contains(it) } ->
                "File request detected — locate matching file via SmartFileFinder before sending."
            else -> null
        }
    }

    fun buildOfflineDraftText(
        incomingText: String,
        persona: ContactPersona,
        activeMode: String,
        instruction: String? = null
    ): String {
        if (!instruction.isNullOrBlank()) {
            return ContextReasoner.stripCoordinates(instruction.trim())
        }
        val status = ContextReasoner.buildStatusHint(activeMode, persona.relationship)
        return when {
            persona.formalityLevel >= 3 -> "Thank you for your message. I am $status."
            persona.preferredLanguage.equals("English", ignoreCase = true) ->
                "Hey, $status."
            else -> if (persona.usesEmoji) "Hey, $status 👍" else "Hey, $status."
        }
    }

    fun clearForTest() {
        threads.clear()
    }
}

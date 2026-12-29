package com.jarvis.assistant.comms.autoreply

import com.google.gson.JsonObject

/**
 * Shared models for F.R.I.D.A.Y. v10.4 Autonomous Reply & Communication Brain.
 * Zero root, offline-first, and strictly treats external message text as UNTRUSTED_EXTERNAL.
 */
enum class RelationshipType {
    CLOSE_FRIEND,
    FAMILY,
    FORMAL_PROFESSOR_HR,
    ACQUAINTANCE,
    UNKNOWN
}

enum class ReplyTier {
    AUTO_SAFE,
    DRAFT_CONFIRM,
    BLOCK_MANUAL
}

data class ContactPersona(
    val contactKey: String,
    val displayName: String,
    val relationship: RelationshipType = RelationshipType.UNKNOWN,
    val preferredLanguage: String = "Hinglish",
    val formalityLevel: Int = 2, // 1 = casual, 2 = neutral, 3 = formal
    val usesEmoji: Boolean = false,
    val isWhitelistedAutoSafe: Boolean = false,
    val isVip: Boolean = false
)

data class ThreadMessage(
    val sender: String,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val isIncoming: Boolean = true
)

data class ThreadContext(
    val threadKey: String,
    val contactName: String,
    val messages: List<ThreadMessage>
)

data class ReplyDraft(
    val id: String,
    val threadKey: String,
    val contactName: String,
    val tier: ReplyTier,
    val incomingSnippet: String,
    val proposedReply: String,
    val reason: String,
    val attachedActionHint: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val isUrgent: Boolean = false
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("id", id)
        addProperty("thread_key", threadKey)
        addProperty("contact_name", contactName)
        addProperty("tier", tier.name)
        addProperty("incoming_snippet", incomingSnippet.take(120))
        addProperty("proposed_reply", proposedReply)
        addProperty("reason", reason)
        attachedActionHint?.let { addProperty("attached_action_hint", it) }
        addProperty("is_urgent", isUrgent)
    }
}

data class AutoReplyLog(
    val threadKey: String,
    val contactName: String,
    val tier: ReplyTier,
    val sentText: String,
    val viaRemoteInput: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

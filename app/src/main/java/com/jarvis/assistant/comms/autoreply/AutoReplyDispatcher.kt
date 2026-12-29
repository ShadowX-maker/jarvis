package com.jarvis.assistant.comms.autoreply

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.security.sovereign.DecisionAuditTrail
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Central queue & confirm-gated dispatcher for `v10.4` auto-replies.
 * - `DRAFT_CONFIRM` and `BLOCK_MANUAL` drafts STRICTLY require `userConfirmed = true` before sending.
 * - Logs every sent reply to `DecisionAuditTrail`.
 */
object AutoReplyDispatcher {

    private val pendingMap = ConcurrentHashMap<String, ReplyDraft>()
    private val _pendingDrafts = MutableStateFlow<List<ReplyDraft>>(emptyList())
    val pendingDrafts: StateFlow<List<ReplyDraft>> = _pendingDrafts.asStateFlow()

    fun queueDraft(draft: ReplyDraft): ReplyDraft {
        pendingMap[draft.id] = draft
        refreshFlow()
        return draft
    }

    fun createAndQueueDraft(
        context: Context,
        contactName: String,
        incomingText: String,
        activeMode: String = "NORMAL",
        instruction: String? = null
    ): ReplyDraft {
        val persona = PersonaMirrorEngine.getInstance(context).getPersona(contactName)
        val threadKey = persona.contactKey
        ThreadMemoryAndActionBridge.appendMessage(threadKey, ThreadMessage(contactName, incomingText))

        val (tier, reason) = ReplyConfidenceRouter.classify(incomingText, persona, activeMode)
        val breakthrough = UrgentBreakthroughGuard.evaluate(incomingText, persona)
        val proposed = breakthrough.holdingReplySuggestion
            ?: ThreadMemoryAndActionBridge.buildOfflineDraftText(incomingText, persona, activeMode, instruction)
        val actionHint = ThreadMemoryAndActionBridge.detectActionHint(incomingText)

        val draft = ReplyDraft(
            id = "rep_${UUID.randomUUID().toString().take(8)}",
            threadKey = threadKey,
            contactName = persona.displayName,
            tier = tier,
            incomingSnippet = incomingText.take(120),
            proposedReply = proposed,
            reason = if (breakthrough.isUrgent) breakthrough.alertMessage else reason,
            attachedActionHint = actionHint,
            isUrgent = breakthrough.isUrgent
        )
        return queueDraft(draft)
    }

    fun dismissDraft(draftId: String): Boolean {
        val removed = pendingMap.remove(draftId) != null
        if (removed) refreshFlow()
        return removed
    }

    fun approveAndSend(
        context: Context?,
        draftId: String,
        userConfirmed: Boolean
    ): JsonObject {
        val draft = pendingMap[draftId]
            ?: return JsonObject().apply {
                addProperty("success", false)
                addProperty("message", "Draft '$draftId' nahi mila.")
            }

        if (draft.tier != ReplyTier.AUTO_SAFE && !userConfirmed) {
            return JsonObject().apply {
                addProperty("success", false)
                addProperty("requires_confirmation", true)
                addProperty("tier", draft.tier.name)
                addProperty("message", "Safety gate: '${draft.contactName}' ko reply bhejne ke liye user_confirmed=true zaroori hai.")
            }
        }

        val cleanText = ContextReasoner.stripCoordinates(draft.proposedReply)
        pendingMap.remove(draftId)
        refreshFlow()

        if (draft.tier == ReplyTier.AUTO_SAFE) {
            ReplyConfidenceRouter.recordAutoReplySent(draft.threadKey)
        }

        if (context != null) {
            runCatching {
                DecisionAuditTrail.getInstance(context).log(
                    DecisionAuditTrail.DecisionRecord(
                        module = "AutoReplyDispatcher",
                        actionTaken = "send_reply_${draft.tier.name.lowercase()}",
                        confidence = if (draft.tier == ReplyTier.AUTO_SAFE) 0.9f else 1.0f,
                        taintLevel = if (userConfirmed) "TRUSTED_USER" else "TRUSTED_LOCAL",
                        reasoningSummary = "Approved reply to ${draft.contactName}: ${cleanText.take(80)}"
                    )
                )
            }
        }

        return JsonObject().apply {
            addProperty("success", true)
            addProperty("draft_id", draftId)
            addProperty("contact", draft.contactName)
            addProperty("sent_text", cleanText)
            addProperty("tier", draft.tier.name)
            addProperty("message", "Reply approved & ready for RemoteInput dispatch to ${draft.contactName}.")
        }
    }

    fun listPendingJson(): JsonObject = JsonObject().apply {
        val list = pendingMap.values.sortedWith(compareByDescending<ReplyDraft> { it.isUrgent }.thenByDescending { it.createdAtMs })
        addProperty("count", list.size)
        add("drafts", JsonArray().apply { list.forEach { add(it.toJson()) } })
    }

    private fun refreshFlow() {
        _pendingDrafts.value = pendingMap.values
            .sortedWith(compareByDescending<ReplyDraft> { it.isUrgent }.thenByDescending { it.createdAtMs })
    }

    fun clearForTest() {
        pendingMap.clear()
        refreshFlow()
    }
}

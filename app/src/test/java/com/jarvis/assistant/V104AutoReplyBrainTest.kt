package com.jarvis.assistant

import com.jarvis.assistant.comms.autoreply.AutoReplyDispatcher
import com.jarvis.assistant.comms.autoreply.ContactPersona
import com.jarvis.assistant.comms.autoreply.ContextReasoner
import com.jarvis.assistant.comms.autoreply.PersonaMirrorEngine
import com.jarvis.assistant.comms.autoreply.RelationshipType
import com.jarvis.assistant.comms.autoreply.ReplyConfidenceRouter
import com.jarvis.assistant.comms.autoreply.ReplyDraft
import com.jarvis.assistant.comms.autoreply.ReplyTier
import com.jarvis.assistant.comms.autoreply.ThreadMemoryAndActionBridge
import com.jarvis.assistant.comms.autoreply.ThreadMessage
import com.jarvis.assistant.comms.autoreply.UrgentBreakthroughGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V104AutoReplyBrainTest {

    @Test
    fun confidenceRouterBlocksSensitiveUnknownAndThrottlesAutoSafe() {
        ReplyConfidenceRouter.clearThrottleForTest()
        ReplyConfidenceRouter.autoReplyEnabled = true
        ReplyConfidenceRouter.allowAutoSafe = true

        val family = ContactPersona(
            contactKey = "mummy", displayName = "Mummy",
            relationship = RelationshipType.FAMILY,
            isWhitelistedAutoSafe = true, isVip = true
        )
        val unknown = PersonaMirrorEngine.inferDefaultPersona("Random Number")

        assertEquals(ReplyTier.BLOCK_MANUAL, ReplyConfidenceRouter.classify("Send OTP 4512", family, "DRIVING").first)
        assertEquals(ReplyTier.BLOCK_MANUAL, ReplyConfidenceRouter.classify("Where are you?", unknown, "DRIVING").first)

        val (firstTier, _) = ReplyConfidenceRouter.classify("Where are you?", family, "DRIVING", nowMs = 1_000_000L)
        assertEquals(ReplyTier.AUTO_SAFE, firstTier)
        ReplyConfidenceRouter.recordAutoReplySent(family.contactKey, nowMs = 1_000_000L)

        // Second routine ping within 30m must downgrade to DRAFT_CONFIRM (anti-loop)
        val (secondTier, _) = ReplyConfidenceRouter.classify("Reached?", family, "DRIVING", nowMs = 1_000_000L + 60_000L)
        assertEquals(ReplyTier.DRAFT_CONFIRM, secondTier)
    }

    @Test
    fun threadMemoryCapsAtEightAndDetectsActionHints() {
        ThreadMemoryAndActionBridge.clearForTest()
        repeat(12) { i ->
            ThreadMemoryAndActionBridge.appendMessage("rahul", ThreadMessage("Rahul", "msg $i"))
        }
        val thread = ThreadMemoryAndActionBridge.getThread("rahul")
        assertEquals(8, thread.messages.size)
        assertEquals("msg 11", thread.messages.last().text)

        assertNotNull(ThreadMemoryAndActionBridge.detectActionHint("Are you free Friday at 5?"))
        assertNotNull(ThreadMemoryAndActionBridge.detectActionHint("Send me the Sem 5 notes PDF"))
    }

    @Test
    fun contextReasonerStripsGpsCoordinates() {
        val cleaned = ContextReasoner.stripCoordinates("Near 23.0225, 72.5714 right now")
        assertFalse(cleaned.contains("23.0225"))
        assertTrue(cleaned.contains("[location hidden]"))
    }

    @Test
    fun urgentBreakthroughAndApprovalGateWork() {
        val vip = ContactPersona("papa", "Papa", RelationshipType.FAMILY, isVip = true)
        val res = UrgentBreakthroughGuard.evaluate("Emergency hospital call now!", vip)
        assertTrue(res.isUrgent)
        assertTrue(res.shouldBypassQuietMode)

        AutoReplyDispatcher.clearForTest()
        val draft = AutoReplyDispatcher.queueDraft(
            ReplyDraft(
                id = "d_test", threadKey = "papa", contactName = "Papa",
                tier = ReplyTier.DRAFT_CONFIRM, incomingSnippet = "Free tomorrow?",
                proposedReply = "Haan free hoon", reason = "test"
            )
        )
        val blocked = AutoReplyDispatcher.approveAndSend(null, draft.id, userConfirmed = false)
        assertFalse(blocked.get("success").asBoolean)
        assertTrue(blocked.get("requires_confirmation").asBoolean)

        val approved = AutoReplyDispatcher.approveAndSend(null, draft.id, userConfirmed = true)
        assertTrue(approved.get("success").asBoolean)
    }
}

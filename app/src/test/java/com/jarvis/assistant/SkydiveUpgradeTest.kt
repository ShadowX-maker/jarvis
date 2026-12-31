package com.jarvis.assistant

import com.jarvis.assistant.accessibility.action.SpeculativeActionRunner
import com.jarvis.assistant.accessibility.perception.DiffStallEscalator
import com.jarvis.assistant.accessibility.perception.ScreenInspector
import com.jarvis.assistant.accessibility.perception.ScreenWorkingMemory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkydiveUpgradeTest {

    @Test
    fun screenInspector_hashDetectsChangesDeterministically() {
        val h1 = ScreenInspector.computeHash("com.example", listOf("Button:Search:", "Text:Home:"))
        val h2 = ScreenInspector.computeHash("com.example", listOf("Button:Search:", "Text:Home:"))
        val h3 = ScreenInspector.computeHash("com.example", listOf("Button:Search:", "Text:Results:"))
        assertEquals(h1, h2)
        assertTrue(h1 != h3)
    }

    @Test
    fun screenWorkingMemory_tracksVisitedHashesForLoopPrevention() {
        ScreenWorkingMemory.clear()
        ScreenWorkingMemory.record("com.whatsapp", "Chats screen", screenHash = 101)
        ScreenWorkingMemory.record("com.whatsapp", "Search screen", screenHash = 202)
        assertEquals(202, ScreenWorkingMemory.lastHash())
        assertTrue(ScreenWorkingMemory.hasVisitedHash(101))
        assertFalse(ScreenWorkingMemory.hasVisitedHash(999))
    }

    @Test
    fun speculativeRunner_blocksPaymentAndDestructiveLabelsUnlessConfirmed() = runBlocking {
        assertTrue(SpeculativeActionRunner.isDestructiveLabel("Checkout"))
        assertTrue(SpeculativeActionRunner.isDestructiveLabel("Place Order"))
        assertTrue(SpeculativeActionRunner.isDestructiveLabel("Pay ₹499"))

        val blocked = SpeculativeActionRunner.runChain(
            goal = "Checkout",
            steps = listOf(SpeculativeActionRunner.ChainStep("tap", "Place Order")),
            userConfirmed = false,
            stepExecutor = { true }
        )
        assertTrue(blocked.blockedBySafety)
        assertFalse(blocked.completed)

        val allowed = SpeculativeActionRunner.runChain(
            goal = "Confirmed Checkout",
            steps = listOf(SpeculativeActionRunner.ChainStep("tap", "Place Order")),
            userConfirmed = true,
            stepExecutor = { true }
        )
        assertFalse(allowed.blockedBySafety)
        assertTrue(allowed.completed)
    }

    @Test
    fun speculativeRunner_cancelFlowSignalsStop() {
        SpeculativeActionRunner.requestCancel()
        assertTrue(SpeculativeActionRunner.cancelRequestedFlow.value)
        assertFalse(SpeculativeActionRunner.status.value.active)
    }

    @Test
    fun diffStallEscalator_capsVisionEscalationsAtThree() {
        val esc = DiffStallEscalator()
        repeat(3) {
            assertEquals(DiffStallEscalator.StallDecision.CONTINUE_LOCAL, esc.recordOutcome(unchanged = true))
            assertEquals(DiffStallEscalator.StallDecision.ESCALATE_VISION, esc.recordOutcome(unchanged = true))
        }
        assertEquals(DiffStallEscalator.StallDecision.CONTINUE_LOCAL, esc.recordOutcome(unchanged = true))
        assertEquals(DiffStallEscalator.StallDecision.ABORT_CAP_REACHED, esc.recordOutcome(unchanged = true))
    }
}

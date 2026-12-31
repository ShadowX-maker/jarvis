package com.jarvis.assistant

import com.jarvis.assistant.core.v11.AdaptiveResourceIntelligence
import com.jarvis.assistant.core.v11.AdvancedMemoryIntelligence
import com.jarvis.assistant.core.v11.AttentionIntelligence
import com.jarvis.assistant.core.v11.CognitiveCore
import com.jarvis.assistant.core.v11.CognitiveIntent
import com.jarvis.assistant.core.v11.FridayOperatingMode
import com.jarvis.assistant.core.v11.IntelligentToolRouter
import com.jarvis.assistant.core.v11.MemoryKind
import com.jarvis.assistant.core.v11.SelfVerificationEngine
import com.jarvis.assistant.core.v11.TypedMemory
import com.jarvis.assistant.core.v11.WorkflowLearningEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V110AdaptiveBrainTest {

    @Test
    fun cognitiveCoreAndToolRouterPlanAndPreferLocalFirst() {
        CognitiveCore.setOperatingMode(FridayOperatingMode.BALANCED)
        val projectPlan = CognitiveCore.analyze("FRIDAY, मुझे आज अपना project पूरा करना है", batteryPercent = 70)
        assertEquals(CognitiveIntent.PLAN_PROJECT, projectPlan.intent)
        assertTrue(projectPlan.recommendedSteps.size >= 3)

        val storagePlan = CognitiveCore.analyze("mere phone mein kitni storage bachi hai", batteryPercent = 70)
        assertEquals(CognitiveIntent.LOCAL_SYSTEM, storagePlan.intent)
        val route = IntelligentToolRouter.route(storagePlan)
        assertTrue(route.localZeroToken)
        assertEquals("manage_storage", route.primaryTool)

        // Low battery auto-forces ECO mode
        val lowBattPlan = CognitiveCore.analyze("Scan camera", batteryPercent = 12, isCharging = false)
        assertEquals(FridayOperatingMode.ECO, lowBattPlan.activeMode)
        assertFalse(lowBattPlan.activeMode.allowVision)
    }

    @Test
    fun adaptiveResourceIntelligenceRespectsBatteryThermalAndRam() {
        val eco = AdaptiveResourceIntelligence.evaluatePolicy(14, false, 34f, false, 2000L)
        assertEquals(FridayOperatingMode.ECO, eco.recommendedMode)
        assertFalse(eco.allowHeavyVision)

        val hot = AdaptiveResourceIntelligence.evaluatePolicy(80, true, 44f, false, 3000L)
        assertFalse(hot.allowBackgroundIndexing)
        assertTrue(hot.preferLocalOnly)

        val charging = AdaptiveResourceIntelligence.evaluatePolicy(75, true, 32f, false, 3000L)
        assertEquals(FridayOperatingMode.ADVANCED, charging.recommendedMode)
        assertTrue(charging.allowBackgroundIndexing)
    }

    @Test
    fun memoryRelevanceVerificationWorkflowAndAttentionWork() {
        val mems = listOf(
            TypedMemory("android_project", "F.R.I.D.A.Y. Kotlin Compose app", MemoryKind.PROJECT, 0.95f),
            TypedMemory("fav_drink", "Cold coffee", MemoryKind.PREFERENCE, 0.80f)
        )
        val ranked = AdvancedMemoryIntelligence.rankMemories(mems, "open my android project")
        assertEquals("android_project", ranked.first().key)

        SelfVerificationEngine.clearForTest()
        val v1 = SelfVerificationEngine.verifyAction("send_msg", executedOk = true, evidenceConfirmed = true, nowMs = 10_000L)
        assertEquals(SelfVerificationEngine.VerificationStatus.VERIFIED, v1.status)
        val dup = SelfVerificationEngine.verifyAction("send_msg", executedOk = true, nowMs = 10_500L)
        assertEquals(SelfVerificationEngine.VerificationStatus.DUPLICATE_BLOCKED, dup.status)
        val wrong = SelfVerificationEngine.verifyAction("tap_send", executedOk = true, expectedPackage = "com.whatsapp", actualPackage = "com.android.settings", nowMs = 20_000L)
        assertEquals(SelfVerificationEngine.VerificationStatus.WRONG_SCREEN, wrong.status)

        WorkflowLearningEngine.clearForTest()
        val first = WorkflowLearningEngine.observeSequence("Study Mode", listOf("focus on", "mute alerts"))
        assertEquals(null, first)
        val second = WorkflowLearningEngine.observeSequence("Study Mode", listOf("focus on", "mute alerts"))
        assertNotNull(second)
        assertEquals(2, second!!.seenCount)

        AttentionIntelligence.clearForTest()
        assertEquals(AttentionIntelligence.DeliveryDecision.SPEAK_NOW, AttentionIntelligence.evaluate("Mummy", "Call urgent", true, true, 50_000L))
        assertEquals(AttentionIntelligence.DeliveryDecision.DROP_DUPLICATE, AttentionIntelligence.evaluate("Mummy", "Call urgent", true, true, 55_000L))
        assertEquals(AttentionIntelligence.DeliveryDecision.BATCH_SUMMARY, AttentionIntelligence.evaluate("Promo", "50% sale today", false, true, 60_000L))
    }
}

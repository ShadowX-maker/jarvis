package com.jarvis.assistant

import com.jarvis.assistant.data.AgentPlanTracker
import com.jarvis.assistant.data.BrainBackupManager
import com.jarvis.assistant.data.JarvisModeStore
import com.jarvis.assistant.tools.DiagnosticsHelper
import com.jarvis.assistant.tools.FocusCoachHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AllRemainingFeaturesTest {

    @Test
    fun modeSsidMatchingHandlesQuotesAndUnknown() {
        assertTrue(JarvisModeStore.matchesSsid("CampusNet", "\"campusnet\""))
        assertFalse(JarvisModeStore.matchesSsid("CampusNet", "<unknown ssid>"))
        assertFalse(JarvisModeStore.matchesSsid("", "HomeWiFi"))
    }

    @Test
    fun focusCoachFlagsDistractingAppsOverThreshold() {
        val usage = mapOf(
            "com.instagram.android" to 18L,
            "com.google.android.youtube" to 5L,
            "com.android.settings" to 40L,
            "com.reddit.frontpage" to 12L
        )
        val flagged = FocusCoachHelper.evaluateDistractions(usage, thresholdMinutes = 10L)
        assertEquals(2, flagged.size)
        assertEquals("com.instagram.android", flagged[0].first)
        assertEquals("com.reddit.frontpage", flagged[1].first)
    }

    @Test
    fun diagnosticsClassifiersWorkCorrectly() {
        assertEquals("normal", DiagnosticsHelper.classifyThermal(340))
        assertEquals("warm", DiagnosticsHelper.classifyThermal(390))
        assertEquals("hot", DiagnosticsHelper.classifyThermal(440))
        assertEquals("unknown", DiagnosticsHelper.classifyThermal(0))

        assertEquals("healthy", DiagnosticsHelper.classifyStorage(40.0, 100.0))
        assertEquals("low", DiagnosticsHelper.classifyStorage(6.0, 100.0))
        assertEquals("critical", DiagnosticsHelper.classifyStorage(1.5, 100.0))
    }

    @Test
    fun agentPlanTrackerTransitionsStepsCleanly() {
        AgentPlanTracker.clear()
        AgentPlanTracker.startPlan("Trip Prep", listOf("Check weather", "Save reminder"))
        val snap = AgentPlanTracker.planFlow.value
        assertNotNull(snap)
        assertEquals("Trip Prep", snap?.title)
        assertEquals(AgentPlanTracker.StepStatus.RUNNING, snap?.steps?.get(0)?.status)
        assertEquals(AgentPlanTracker.StepStatus.WAITING, snap?.steps?.get(1)?.status)

        AgentPlanTracker.recordToolStep("get_weather", "Check weather", AgentPlanTracker.StepStatus.DONE)
        assertEquals(AgentPlanTracker.StepStatus.DONE, AgentPlanTracker.planFlow.value?.steps?.get(0)?.status)

        AgentPlanTracker.clear()
        assertNull(AgentPlanTracker.planFlow.value)
    }

    @Test
    fun brainBackupEncryptsAndDecryptsRoundTrip() {
        val bundle = BrainBackupManager.BrainBundle(
            memories = listOf("Preparing for GATE" to "goal"),
            notes = listOf("[Research: Transformers]\nSelf-attention basics"),
            tasks = listOf("Revise graphs" to "DSA"),
            aliases = listOf("Mom" to "Sunita Sharma"),
            vips = listOf("Mom"),
            modes = listOf(JarvisModeStore.ModeProfile("College", "CampusNet", "study", true))
        )
        val encryptedRes = BrainBackupManager.encryptBundle(bundle, "friday-secret")
        assertTrue(encryptedRes.isSuccess)
        val encrypted = encryptedRes.getOrThrow()
        assertFalse(encrypted.contains("Sunita Sharma"))

        val decryptedRes = BrainBackupManager.decryptBundle(encrypted, "friday-secret")
        assertTrue(decryptedRes.isSuccess)
        val restored = decryptedRes.getOrThrow()
        assertEquals(bundle.memories, restored.memories)
        assertEquals(bundle.notes, restored.notes)
        assertEquals(bundle.tasks, restored.tasks)
        assertEquals(bundle.aliases, restored.aliases)
        assertEquals(bundle.vips, restored.vips)
        assertEquals(bundle.modes, restored.modes)

        val wrongKey = BrainBackupManager.decryptBundle(encrypted, "wrong-password")
        assertTrue(wrongKey.isFailure)
    }
}

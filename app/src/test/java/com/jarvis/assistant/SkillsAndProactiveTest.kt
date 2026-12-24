package com.jarvis.assistant

import com.jarvis.assistant.data.JarvisSkillStore
import com.jarvis.assistant.service.JarvisProactiveEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.ArrayDeque

class SkillsAndProactiveTest {

    @Test
    fun skillNameNormalizesWhitespaceAndCase() {
        assertEquals("college mode", JarvisSkillStore.normalizeName("  College   Mode  "))
    }

    @Test
    fun skillAllowlistAllowsSafeToolsAndBlocksRiskyOnes() {
        val safe = JarvisSkillStore.SkillStep("set_volume", """{"percent":0}""")
        assertNull(JarvisSkillStore.validateStep(safe))

        val blockedSend = JarvisSkillStore.SkillStep("send_whatsapp_message", """{"recipient":"a","message":"hi"}""")
        assertNotNull(JarvisSkillStore.validateStep(blockedSend))

        val blockedTap = JarvisSkillStore.SkillStep("tap", """{"number":1,"label":"Pay"}""")
        assertNotNull(JarvisSkillStore.validateStep(blockedTap))

        val blockedBankApp = JarvisSkillStore.SkillStep("open_app", """{"app_name":"PhonePe"}""")
        assertNotNull(JarvisSkillStore.validateStep(blockedBankApp))
    }

    @Test
    fun quietHoursMatchesNightWindow() {
        assertTrue(JarvisProactiveEngine.isQuietHour(22))
        assertTrue(JarvisProactiveEngine.isQuietHour(23))
        assertTrue(JarvisProactiveEngine.isQuietHour(0))
        assertTrue(JarvisProactiveEngine.isQuietHour(6))
        assertFalse(JarvisProactiveEngine.isQuietHour(7))
        assertFalse(JarvisProactiveEngine.isQuietHour(14))
        assertFalse(JarvisProactiveEngine.isQuietHour(21))
    }

    @Test
    fun burstTriggerRespectsSlidingWindow() {
        val dq = ArrayDeque<Long>()
        dq.addLast(10_000L)
        dq.addLast(50_000L)
        assertFalse(JarvisProactiveEngine.shouldFireBurst(dq, 60_000L, 120_000L, 3))

        dq.addLast(90_000L)
        assertTrue(JarvisProactiveEngine.shouldFireBurst(dq, 90_000L, 120_000L, 3))

        // Oldest timestamp expires outside 120s window
        assertFalse(JarvisProactiveEngine.shouldFireBurst(dq, 140_000L, 120_000L, 3))
    }
}

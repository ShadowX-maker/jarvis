package com.jarvis.assistant

import com.jarvis.assistant.agi.EcoBudgetController
import com.jarvis.assistant.agi.ExpenseLedgerEngine
import com.jarvis.assistant.agi.HabitPatternLearner
import com.jarvis.assistant.agi.NotificationTriageEngine
import com.jarvis.assistant.agi.PersonalRagEngine
import com.jarvis.assistant.agi.ScreenshotIntelEngine
import com.jarvis.assistant.agi.WorkflowTemplateEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V86AgiSuiteTest {

    @Test
    fun notificationTriage_classifiesAndBuildsCleanBriefing() {
        assertEquals(
            NotificationTriageEngine.TriageCategory.OTP,
            NotificationTriageEngine.classify("com.google.android.apps.messaging", "Bank", "Your OTP is 492011")
        )
        assertEquals(
            NotificationTriageEngine.TriageCategory.VIP,
            NotificationTriageEngine.classify("com.whatsapp", "Mom", "Call me", isVipSender = true)
        )
        assertEquals(
            NotificationTriageEngine.TriageCategory.URGENT,
            NotificationTriageEngine.classify("com.google.android.gm", "HR", "Urgent deadline today")
        )
        assertEquals(
            NotificationTriageEngine.TriageCategory.PROMO,
            NotificationTriageEngine.classify("com.flipkart.android", "Flipkart", "50% off today! Flash deal")
        )
        assertEquals(
            NotificationTriageEngine.TriageCategory.CHAT,
            NotificationTriageEngine.classify("com.whatsapp", "Rahul", "Kal milte hain")
        )

        val briefing = NotificationTriageEngine.buildBriefingSummary(
            listOf(
                NotificationTriageEngine.TriagedNotification("com.whatsapp", "WhatsApp", "Mom", "Call me", NotificationTriageEngine.TriageCategory.VIP, 1L),
                NotificationTriageEngine.TriagedNotification("com.shop", "Shop", "Deals", "50% off", NotificationTriageEngine.TriageCategory.PROMO, 2L)
            )
        )
        assertTrue(briefing.contains("VIP"))
        assertTrue(briefing.contains("1 promos muted"))
    }

    @Test
    fun personalRag_chunksAndRanksTopRelevantOffline() {
        val longText = "SQL injection allows attackers to manipulate database queries. ".repeat(12)
        val chunks = PersonalRagEngine.chunkText(longText, maxChunkChars = 220)
        assertTrue(chunks.size >= 3)

        val ranked = PersonalRagEngine.rankTopChunks(
            listOf(
                PersonalRagEngine.RagChunk(1, "s1", "DBMS", "Normalization removes redundancy in tables"),
                PersonalRagEngine.RagChunk(2, "s2", "Cyber", "SQL injection uses unsanitized inputs in queries"),
                PersonalRagEngine.RagChunk(3, "s3", "OS", "Deadlock happens with circular wait")
            ),
            query = "SQL injection database",
            topK = 2
        )
        assertTrue(ranked.isNotEmpty())
        assertEquals("Cyber", ranked.first().first.title)
    }

    @Test
    fun habitPatternLearner_detectsRepeatedBucketRoutines() {
        assertEquals(3, HabitPatternLearner.hourBucket(23))
        assertEquals(0, HabitPatternLearner.hourBucket(8))

        val suggestions = HabitPatternLearner.detectSuggestions(
            listOf(
                HabitPatternLearner.HabitEvent("set_alarm", 3, count = 4),
                HabitPatternLearner.HabitEvent("start_focus_mode", 3, count = 3),
                HabitPatternLearner.HabitEvent("get_weather", 0, count = 2) // below threshold
            )
        )
        assertEquals(1, suggestions.size)
        assertEquals("Night Reset", suggestions.first().suggestedName)
        assertEquals(7, suggestions.first().totalHits)
        assertTrue(suggestions.first().actions.contains("set_alarm"))
    }

    @Test
    fun workflowTemplateEngine_resolvesAllFourTemplates() {
        assertEquals(4, WorkflowTemplateEngine.templates.size)
        val morning = WorkflowTemplateEngine.resolveTemplate("morning_command")
        assertNotNull(morning)
        assertTrue(morning!!.second.contains("weather"))

        val research = WorkflowTemplateEngine.resolveTemplate("research_to_whatsapp", "Zero Trust Security")
        assertNotNull(research)
        assertTrue(research!!.second.contains("Zero Trust Security"))
        assertTrue(research.second.contains("confirmation"))

        assertNull(WorkflowTemplateEngine.resolveTemplate("nonexistent_flow"))
    }

    @Test
    fun screenshotIntel_detectsAmountsPhishingAndOtp() {
        val scam = ScreenshotIntelEngine.analyze("URGENT! Click http://192.168.1.9/kyc to avoid Rs. 5000 penalty")
        assertTrue(scam.hasPhishingRisk)
        assertTrue(scam.amounts.isNotEmpty())

        val otp = ScreenshotIntelEngine.analyze("Your verification code OTP is 123456")
        assertTrue(otp.containsOtp)
        assertFalse(otp.hasPhishingRisk)

        val order = ScreenshotIntelEngine.analyze("Total ₹1,299.00 · Order OD12345678 confirmed")
        assertTrue(order.amounts.any { it.contains("1,299") })
        assertTrue(order.trackingIds.any { it.contains("OD12345678") })
    }

    @Test
    fun expenseLedger_parsesSpendSmsAndInfersCategory() {
        val zomato = ExpenseLedgerEngine.parseFromText("Rs. 450 debited paid to Zomato via UPI")
        assertNotNull(zomato)
        assertEquals(450.0, zomato!!.amountInr, 0.01)
        assertEquals("Food", zomato.category)

        val uber = ExpenseLedgerEngine.parseFromText("Paid ₹210.50 to Uber India")
        assertNotNull(uber)
        assertEquals("Travel", uber!!.category)

        assertNull(ExpenseLedgerEngine.parseFromText("Good morning Boss, how are you?"))
    }

    @Test
    fun ecoBudgetController_autoThrottlesAt75PctAndComputesSavings() {
        assertFalse(EcoBudgetController.shouldEnableEco(usedRatioPct = 50, manualEco = false))
        assertTrue(EcoBudgetController.shouldEnableEco(usedRatioPct = 75, manualEco = false))
        assertTrue(EcoBudgetController.shouldEnableEco(usedRatioPct = 10, manualEco = true))
        assertEquals(60, EcoBudgetController.computeSavedPercent(totalCalls = 10, savedCalls = 6))
        assertEquals(0, EcoBudgetController.computeSavedPercent(totalCalls = 0, savedCalls = 0))
    }
}

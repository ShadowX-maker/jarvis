package com.jarvis.assistant

import com.jarvis.assistant.core.governor.engine.LocalIntentRouter
import com.jarvis.assistant.security.sentry.SentryGuardController
import com.jarvis.assistant.security.sentry.SentrySensitivity
import com.jarvis.assistant.security.sentry.SentrySensorMonitor
import com.jarvis.assistant.security.sentry.TriggerReason
import com.jarvis.assistant.voice.accuracy.CommandIntentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SentryGuardTest {

    @Test
    fun commandIntentParser_detectsNaturalLanguageSentryArmAndDisarm() {
        val arm1 = CommandIntentParser.parse("Friday, main phone charge mein rakh raha hoon, dhyaan rakhna koi chhuye nahi")
        val arm2 = CommandIntentParser.parse("Friday, main paani peene ja raha hoon, phone ka dhyaan rakhna")
        val arm3 = CommandIntentParser.parse("Thodi der bahar ja raha hoon, phone sambhal lena")
        val arm4 = CommandIntentParser.parse("Watch my phone please")

        assertEquals("sentry_arm", arm1.intent)
        assertEquals("sentry_arm", arm2.intent)
        assertEquals("sentry_arm", arm3.intent)
        assertEquals("sentry_arm", arm4.intent)

        val disarm1 = CommandIntentParser.parse("Friday, main aa gaya")
        val disarm2 = CommandIntentParser.parse("Guard band kar do")
        val disarm3 = CommandIntentParser.parse("Stand down")

        assertEquals("sentry_disarm", disarm1.intent)
        assertEquals("sentry_disarm", disarm2.intent)
        assertEquals("sentry_disarm", disarm3.intent)
    }

    @Test
    fun localIntentRouter_classifiesSentryWithoutApiTokens() {
        assertEquals(
            LocalIntentRouter.LocalKind.SENTRY_ARM,
            LocalIntentRouter.classify("charge pe rakh raha hoon phone sambhal lena")
        )
        assertEquals(
            LocalIntentRouter.LocalKind.SENTRY_DISARM,
            LocalIntentRouter.classify("main aa gaya guard band")
        )
    }

    @Test
    fun accelDelta_andSensitivityThresholdsWorkCorrectly() {
        // Resting upright phone (~gravity)
        val calm = SentrySensorMonitor.computeAccelDelta(0f, 9.80665f, 0f)
        assertTrue(calm < 0.05f)

        // Picked up / shaken (delta ~= 3.32 m/s^2 > MEDIUM 2.2 m/s^2)
        val lifted = SentrySensorMonitor.computeAccelDelta(3.5f, 12.5f, 2.0f)
        assertTrue(lifted > SentrySensitivity.MEDIUM.deltaThresholdMs2)

        assertEquals(SentrySensitivity.LOW, SentrySensitivity.fromSlider(0f))
        assertEquals(SentrySensitivity.MEDIUM, SentrySensitivity.fromSlider(0.5f))
        assertEquals(SentrySensitivity.HIGH, SentrySensitivity.fromSlider(1f))
    }

    @Test
    fun tripleVolumeDownDetector_triggersOnlyWithinOneSecond() {
        val dq = ArrayDeque<Long>()
        assertFalse(SentryGuardController.isTriplePress(dq, 1000L))
        assertFalse(SentryGuardController.isTriplePress(dq, 1400L))
        assertTrue(SentryGuardController.isTriplePress(dq, 1800L))

        val slow = ArrayDeque<Long>()
        assertFalse(SentryGuardController.isTriplePress(slow, 1000L))
        assertFalse(SentryGuardController.isTriplePress(slow, 2200L))
        assertFalse(SentryGuardController.isTriplePress(slow, 3000L))
    }

    @Test
    fun returnSummary_describesTriggerReasonNaturally() {
        assertTrue(SentryGuardController.formatReturnSummary(0, null).contains("Koi intruder"))
        assertTrue(SentryGuardController.formatReturnSummary(1, TriggerReason.MOTION).contains("hilaya gaya"))
        assertTrue(SentryGuardController.formatReturnSummary(2, TriggerReason.UNPLUGGED).contains("charger nikala"))
        assertTrue(SentryGuardController.formatReturnSummary(1, TriggerReason.TOUCH).contains("screen chhui"))
    }

    @Test
    fun voiceCache_parsesSampleRateAndWritesValidWavHeader() {
        val rate = com.jarvis.assistant.security.sentry.SentryVoiceCache.parseSampleRate("audio/L16;codec=pcm;rate=24000")
        assertEquals(24_000, rate)
        assertEquals(24_000, com.jarvis.assistant.security.sentry.SentryVoiceCache.parseSampleRate("audio/pcm"))

        val fakePcm = ByteArray(100) { 1 }
        val wav = com.jarvis.assistant.security.sentry.SentryVoiceCache.wrapPcm16MonoAsWav(fakePcm, 24_000)
        assertEquals(144, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))

        val sampleJson = """
            {"candidates":[{"content":{"parts":[{"inlineData":{"mimeType":"audio/L16;rate=24000","data":"AQID"}}]}}]}
        """.trimIndent()
        val parsed = com.jarvis.assistant.security.sentry.SentryVoiceCache.parseInlineAudio(sampleJson)
        assertEquals("AQID", parsed?.base64Data)
        assertEquals("audio/L16;rate=24000", parsed?.mimeType)
    }

    @Test
    fun silentIntruderCamera_extractsExplicitLensLabels() {
        assertEquals("FRONT", com.jarvis.assistant.security.sentry.SilentIntruderCamera.lensLabelFromPath("/data/files/intruders/intruder_123_front_c1.jpg"))
        assertEquals("BACK", com.jarvis.assistant.security.sentry.SilentIntruderCamera.lensLabelFromPath("/data/files/intruders/intruder_123_back_c0.jpg"))
        assertEquals("CAM", com.jarvis.assistant.security.sentry.SilentIntruderCamera.lensLabelFromPath("/data/files/intruders/old.jpg"))
    }
}

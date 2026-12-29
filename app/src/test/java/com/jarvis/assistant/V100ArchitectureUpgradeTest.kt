package com.jarvis.assistant

import com.jarvis.assistant.accessibility.action.AppSmartAdapters
import com.jarvis.assistant.accessibility.macros.MacroSequenceLearner
import com.jarvis.assistant.accessibility.perception.ScreenWorkingMemory
import com.jarvis.assistant.core.governor.engine.ProviderToolSuccessTracker
import com.jarvis.assistant.core.pipelines.CrossBrainPipelines
import com.jarvis.assistant.rides.RideFareBaselineStore
import com.jarvis.assistant.security.agi.TimeWeightedAnomalyScorer
import com.jarvis.assistant.security.sovereign.TamperEvidentHashChain
import com.jarvis.assistant.security.voiceid.ml.AdaptiveVoiceProfileRefiner
import com.jarvis.assistant.system.filemanager.SafeArchiveEngine
import com.jarvis.assistant.voice.SpeechStressAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.sqrt

class V100ArchitectureUpgradeTest {

    @Test
    fun adaptiveVoiceProfileRefinerBlendsAndNormalizesOnlyHighConfidence() {
        val base = floatArrayOf(1f, 0f, 0f, 0f)
        val newSample = floatArrayOf(0f, 1f, 0f, 0f)

        assertNull(AdaptiveVoiceProfileRefiner.refineCentroid(base, newSample, confidence = 0.70f))
        val updated = AdaptiveVoiceProfileRefiner.refineCentroid(base, newSample, confidence = 0.91f, alpha = 0.1f)
        assertNotNull(updated)
        val norm = sqrt(updated!!.map { it * it }.sum())
        assertEquals(1.0f, norm, 0.001f)
        assertTrue(updated[1] > 0f)
    }

    @Test
    fun speechStressAdapterDetectsRushedTone() {
        val est = SpeechStressAdapter.estimate(wordCount = 60, durationMs = 18_000L, avgRmsNormalized = 0.72f)
        assertEquals(SpeechStressAdapter.ToneMode.CALM_CONCISE, est.mode)
    }

    @Test
    fun providerToolSuccessTrackerRoutesAwayFromFailingProviders() {
        ProviderToolSuccessTracker.clearForTest()
        ProviderToolSuccessTracker.record("fast_good", success = true, latencyMs = 350L)
        ProviderToolSuccessTracker.record("fast_good", success = true, latencyMs = 420L)
        ProviderToolSuccessTracker.record("flaky", success = false, latencyMs = 4000L)
        ProviderToolSuccessTracker.record("flaky", success = false, latencyMs = 3500L)
        assertEquals("fast_good", ProviderToolSuccessTracker.pickBest(listOf("flaky", "fast_good")))
    }

    @Test
    fun accessibilityAdaptersWorkingMemoryAndMacroLearnerWork() {
        assertTrue(AppSmartAdapters.requiresConfirmation("com.whatsapp", "Send"))
        assertTrue(AppSmartAdapters.requiresConfirmation("com.ubercab", "Confirm Uber"))
        assertFalse(AppSmartAdapters.requiresConfirmation("com.spotify.music", "Play"))

        ScreenWorkingMemory.clear()
        ScreenWorkingMemory.record("app.a", "Screen 1")
        ScreenWorkingMemory.record("app.b", "Screen 2")
        ScreenWorkingMemory.record("app.c", "Screen 3")
        ScreenWorkingMemory.record("app.d", "Screen 4")
        assertEquals(3, ScreenWorkingMemory.getRecent().size)
        assertEquals("app.d", ScreenWorkingMemory.getRecent().first().packageName)

        MacroSequenceLearner.clear()
        MacroSequenceLearner.recordStep("tap", "Search")
        MacroSequenceLearner.recordStep("type", "LoFi")
        assertNull(MacroSequenceLearner.recordStep("tap", "Play"))

        MacroSequenceLearner.recordStep("tap", "Search")
        MacroSequenceLearner.recordStep("type", "LoFi")
        val candidate = MacroSequenceLearner.recordStep("tap", "Play")
        assertNotNull(candidate)
        assertEquals(2, candidate!!.seenCount)
    }

    @Test
    fun tamperEvidentHashChainDetectsTampering() {
        val e1 = TamperEvidentHashChain.append(TamperEvidentHashChain.GENESIS_HASH, "event_1")
        val e2 = TamperEvidentHashChain.append(e1.entryHash, "event_2")
        assertTrue(TamperEvidentHashChain.verifyChain(listOf(e1, e2)))

        val tampered = e1.copy(payload = "event_1_modified")
        assertFalse(TamperEvidentHashChain.verifyChain(listOf(tampered, e2)))
    }

    @Test
    fun timeWeightedAnomalyScorerWeightsNightScreenOffHigher() {
        val dayActive = TimeWeightedAnomalyScorer.score(
            rawDeviation = 25f, hourOfDay24 = 14, screenOff = false,
            category = TimeWeightedAnomalyScorer.SignalCategory.CAMERA_OR_MIC
        )
        val nightOff = TimeWeightedAnomalyScorer.score(
            rawDeviation = 25f, hourOfDay24 = 3, screenOff = true,
            category = TimeWeightedAnomalyScorer.SignalCategory.CAMERA_OR_MIC
        )
        assertTrue(nightOff > dayActive)
    }

    @Test
    fun archivePreviewAndDropQuarantinePipelineCatchRiskyFiles() {
        val tempRoot = Files.createTempDirectory("friday_v10_pipe").toFile()
        try {
            val disguised = File(tempRoot, "invoice.pdf.apk")
            val assess1 = CrossBrainPipelines.inspectDroppedFile(disguised)
            assertEquals(CrossBrainPipelines.DropRiskLevel.CRITICAL, assess1.riskLevel)
            assertTrue(assess1.recommendQuarantine)

            val riskyZip = File(tempRoot, "bundle.zip")
            ZipOutputStream(FileOutputStream(riskyZip)).use { zos ->
                zos.putNextEntry(ZipEntry("safe.txt"))
                zos.write("ok".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("dropper.apk"))
                zos.write("bad".toByteArray())
                zos.closeEntry()
            }
            val preview = SafeArchiveEngine.previewArchive(riskyZip)
            assertEquals(2, preview.entryCount)
            assertTrue(preview.riskyEntries.contains("dropper.apk"))

            val assess2 = CrossBrainPipelines.inspectDroppedFile(riskyZip)
            assertEquals(CrossBrainPipelines.DropRiskLevel.CAUTION, assess2.riskLevel)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun rideFareBaselineDetectsSurgePricing() {
        val normal = RideFareBaselineStore.evaluateSurgeMath("home__office", 110.0, 100.0)
        assertFalse(normal.isSurge)

        val surge = RideFareBaselineStore.evaluateSurgeMath("home__office", 145.0, 100.0)
        assertTrue(surge.isSurge)
        assertTrue(surge.message.contains("1.5x") || surge.message.contains("1.4x"))
    }
}

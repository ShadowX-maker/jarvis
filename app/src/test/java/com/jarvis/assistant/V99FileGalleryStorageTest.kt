package com.jarvis.assistant

import com.jarvis.assistant.media.gallery.agi.EventTimelineClusterer
import com.jarvis.assistant.media.gallery.agi.NotesToStudyBridge
import com.jarvis.assistant.media.gallery.agi.ReceiptExpenseExtractor
import com.jarvis.assistant.media.gallery.data.GalleryIndexEntity
import com.jarvis.assistant.media.gallery.engine.GalleryHygieneAnalyzer
import com.jarvis.assistant.media.gallery.engine.LocalPhotoIndexer
import com.jarvis.assistant.media.gallery.engine.SemanticGallerySearch
import com.jarvis.assistant.system.filemanager.ConflictStrategy
import com.jarvis.assistant.system.filemanager.FileOperationsEngine
import com.jarvis.assistant.system.filemanager.SafeArchiveEngine
import com.jarvis.assistant.system.filemanager.SmartFileOrganizer
import com.jarvis.assistant.system.storage.CleanupCategory
import com.jarvis.assistant.system.storage.CleanupSuggestion
import com.jarvis.assistant.system.storage.DuplicateAndBloatEngine
import com.jarvis.assistant.system.storage.PredictiveStorageForecaster
import com.jarvis.assistant.system.storage.SafeCleanupExecutor
import com.jarvis.assistant.system.storage.agi.DevJunkCleaner
import com.jarvis.assistant.system.storage.agi.FlashHealthMonitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class V99FileGalleryStorageTest {

    @Test
    fun safeArchiveBlocksZipSlipAndRoundTripsCleanFiles() {
        val tempRoot = Files.createTempDirectory("friday_zip_test").toFile()
        try {
            val dest = File(tempRoot, "out").apply { mkdirs() }
            assertNull(SafeArchiveEngine.resolveSafeEntryTarget(dest, "../evil.sh"))
            assertNull(SafeArchiveEngine.resolveSafeEntryTarget(dest, "a/../../escape.txt"))
            assertNull(SafeArchiveEngine.resolveSafeEntryTarget(dest, "/etc/passwd"))
            assertNotNull(SafeArchiveEngine.resolveSafeEntryTarget(dest, "docs/hello.txt"))

            assertTrue(
                SafeArchiveEngine.isZipBombLimitExceeded(
                    entryCount = 5001,
                    alreadyExtractedBytes = 100L,
                    compressedSizeHint = 10L,
                    entryBytesSoFar = 10L
                )
            )
            assertTrue(
                SafeArchiveEngine.isZipBombLimitExceeded(
                    entryCount = 1,
                    alreadyExtractedBytes = SafeArchiveEngine.DEFAULT_MAX_UNCOMPRESSED_BYTES + 1L,
                    compressedSizeHint = 10L,
                    entryBytesSoFar = 10L
                )
            )

            val srcFile = File(tempRoot, "notes.txt").apply { writeText("Hello F.R.I.D.A.Y. Archive!") }
            val zipFile = File(tempRoot, "pack.zip")
            val zipRes = SafeArchiveEngine.compressFiles(listOf(srcFile), zipFile)
            assertTrue(zipRes.success)
            assertTrue(zipFile.exists())

            val extractRes = SafeArchiveEngine.extractArchive(zipFile, dest, ConflictStrategy.RENAME_AUTO)
            assertTrue(extractRes.success)
            assertEquals("Hello F.R.I.D.A.Y. Archive!", File(dest, "notes.txt").readText())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun fileOperationsEnforcesDeleteConfirmationAndUndo() {
        val tempRoot = Files.createTempDirectory("friday_ops_test").toFile()
        try {
            val ops = FileOperationsEngine(null)
            val created = ops.createFolder("Sem5/Notes", tempRoot)
            assertTrue(created.success)
            val folder = File(tempRoot, "Sem5/Notes")
            assertTrue(folder.isDirectory)

            val sample = File(folder, "draft.txt").apply { writeText("important") }
            val blockedDelete = ops.deleteFiles(listOf(sample), userConfirmed = false)
            assertFalse(blockedDelete.success)
            assertTrue(blockedDelete.requiresConfirmation)
            assertTrue(sample.exists())

            val renamed = ops.renameFile(sample, "final.txt")
            assertTrue(renamed.success)
            assertTrue(File(folder, "final.txt").exists())

            val undone = ops.undoLastOperation()
            assertTrue(undone.success)
            assertTrue(sample.exists())

            val deleted = ops.deleteFiles(listOf(sample), userConfirmed = true)
            assertTrue(deleted.success)
            assertFalse(sample.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun smartFileOrganizerBuildsDryRunPlan() {
        val tempRoot = Files.createTempDirectory("friday_org_test").toFile()
        try {
            File(tempRoot, "report.pdf").writeText("pdf")
            File(tempRoot, "app.apk").writeText("apk")
            File(tempRoot, "main.kt").writeText("fun main() {}")
            File(tempRoot, "photo.jpg").writeText("jpg")

            val plan = SmartFileOrganizer.buildPlan(tempRoot)
            assertEquals(4, plan.items.size)
            assertEquals(1, plan.categoryCounts["PDFs"])
            assertEquals(1, plan.categoryCounts["APKs"])
            assertEquals(1, plan.categoryCounts["Code"])
            assertEquals(1, plan.categoryCounts["Images"])
            // Dry-run must not move files
            assertTrue(File(tempRoot, "report.pdf").exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun galleryHashHygieneSearchReceiptsAndClusteringWork() {
        val gradient = IntArray(72) { idx -> (idx % 9) * 20 }
        val h1 = LocalPhotoIndexer.computeDHashHex(gradient)
        val h2 = h1
        assertEquals(16, h1.length)
        assertEquals(0, LocalPhotoIndexer.hammingDistance(h1, h2))

        val now = 1_700_000_000_000L
        val shotSharp = GalleryIndexEntity(
            mediaId = 1L, uri = "content://1", displayName = "IMG_1.jpg", bucketName = "Camera",
            dateTakenMs = now - 60_000L, dateAddedSec = now / 1000L, sizeBytes = 500_000L,
            width = 1080, height = 1920, dHash = h1, blurScore = 62f, brightnessScore = 130f
        )
        val shotBlurryDup = shotSharp.copy(
            mediaId = 2L, displayName = "IMG_2.jpg", dateTakenMs = now - 120_000L,
            blurScore = 12f, brightnessScore = 120f
        )
        val receiptShot = GalleryIndexEntity(
            mediaId = 3L, uri = "content://3", displayName = "Screenshot_UPI.png", bucketName = "Screenshots",
            dateTakenMs = now - 24L * 60L * 60L * 1000L, dateAddedSec = now / 1000L, sizeBytes = 250_000L,
            width = 1080, height = 2400, isScreenshot = true,
            ocrText = "Paid to Swiggy ₹459.00 UPI Ref 123456 OTP: 987654",
            labels = "screenshot,receipt"
        )

        val hygiene = GalleryHygieneAnalyzer.analyzeItems(listOf(shotSharp, shotBlurryDup, receiptShot))
        assertEquals(1, hygiene.duplicateGroups.size)
        assertEquals(1L, hygiene.duplicateGroups.first().keepBest.mediaId)
        assertEquals(1, hygiene.sensitiveScreenshots.size)

        val searchHits = SemanticGallerySearch.rankCandidates(listOf(shotSharp, receiptShot), "receipt screenshot", now)
        assertEquals(3L, searchHits.first().item.mediaId)

        val receipt = ReceiptExpenseExtractor.parseReceipt(receiptShot)
        assertNotNull(receipt)
        assertEquals(459.0, receipt!!.amountInr, 0.01)

        val clusters = EventTimelineClusterer.cluster(listOf(shotSharp, shotBlurryDup, receiptShot))
        assertEquals(2, clusters.size)

        val md = NotesToStudyBridge.formatToMarkdown("OS Notes", "Deadlock:\nMutual exclusion\nHold and wait", "board.jpg", now)
        assertTrue(md.contains("### Deadlock"))
        assertTrue(md.contains("- Mutual exclusion"))
    }

    @Test
    fun storageJunkDuplicatesForecastAndSafeCleanupGateWork() {
        assertTrue(DevJunkCleaner.isSafeJunkFile("old_build.apk"))
        assertTrue(DevJunkCleaner.isSafeJunkFile("crash.log"))
        assertTrue(DevJunkCleaner.isSafeJunkFile("temp.part"))
        assertFalse(DevJunkCleaner.isSafeJunkFile("MainActivity.kt"))
        assertFalse(DevJunkCleaner.isSafeJunkFile("thesis.pdf"))
        assertFalse(DevJunkCleaner.isSafeJunkFile("script.py"))
        assertFalse(DevJunkCleaner.isSafeJunkFile("resume.docx"))

        val health = FlashHealthMonitor.evaluate(totalBytes = 100L, freeBytes = 8L)
        assertEquals(FlashHealthMonitor.Status.CRITICAL_LAG_RISK, health.status)

        val fc = PredictiveStorageForecaster.computeForecast(
            totalBytes = 100_000L,
            currentFreeBytes = 20_000L,
            avgDailyDrainBytes = 2_000L
        )
        assertEquals(5, fc.daysUntilBelow10Pct)

        val tempRoot = Files.createTempDirectory("friday_storage_test").toFile()
        try {
            val f1 = File(tempRoot, "a.tmp").apply { writeText("same-data-123"); setLastModified(1_000L) }
            val f2 = File(tempRoot, "b.tmp").apply { writeText("same-data-123"); setLastModified(2_000L) }
            val dups = DuplicateAndBloatEngine.findExactDuplicates(listOf(f1, f2))
            assertEquals(1, dups.size)
            assertEquals("b.tmp", dups.first().name)

            val suggestion = CleanupSuggestion(
                category = CleanupCategory.DEV_JUNK,
                title = "1 temp junk",
                filePaths = listOf(f2.absolutePath),
                reclaimableBytes = f2.length(),
                reason = "test"
            )
            val blocked = SafeCleanupExecutor.execute(null, suggestion, userConfirmed = false)
            assertFalse(blocked.success)
            assertTrue(blocked.requiresConfirmation)
            assertTrue(f2.exists())

            val cleaned = SafeCleanupExecutor.execute(null, suggestion, userConfirmed = true)
            assertTrue(cleaned.success)
            assertFalse(f2.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}

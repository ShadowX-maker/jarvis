package com.jarvis.assistant.media.gallery.engine

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.media.gallery.data.GalleryIndexDao
import com.jarvis.assistant.media.gallery.data.GalleryIndexEntity

/**
 * Local offline gallery hygiene analyzer:
 * - Groups near-duplicate burst shots via Hamming distance on `dHash <= 6` and picks the sharpest/best shot.
 * - Flags ultra-blurry images (`blurScore < 18f`) and accidental dark pocket shots (`brightnessScore < 18f`).
 * - Flags sensitive screenshots containing OTP / UPI / card / API key / password signals.
 */
object GalleryHygieneAnalyzer {

    const val DUPLICATE_HAMMING_THRESHOLD = 6
    const val BLURRY_THRESHOLD = 18f
    const val DARK_POCKET_THRESHOLD = 18f

    private val SENSITIVE_PATTERNS = listOf(
        Regex("\\botp\\b", RegexOption.IGNORE_CASE),
        Regex("\\bpassword\\b|\\bpasscode\\b|\\bpin\\s*:", RegexOption.IGNORE_CASE),
        Regex("\\bAIza[0-9A-Za-z\\-_]{16,}"),
        Regex("\\bgsk_[0-9A-Za-z]{16,}"),
        Regex("\\b\\d{4}[\\s-]\\d{4}[\\s-]\\d{4}[\\s-]\\d{4}\\b"),
        Regex("[a-zA-Z0-9._-]+@(oksbi|okhdfcbank|okaxis|okicici|ybl|paytm|upi)", RegexOption.IGNORE_CASE)
    )

    data class DuplicateGroup(
        val keepBest: GalleryIndexEntity,
        val extrasToReview: List<GalleryIndexEntity>
    ) {
        val recoverableBytes: Long
            get() = extrasToReview.sumOf { it.sizeBytes }
    }

    data class HygieneReport(
        val duplicateGroups: List<DuplicateGroup>,
        val blurryShots: List<GalleryIndexEntity>,
        val darkPocketShots: List<GalleryIndexEntity>,
        val sensitiveScreenshots: List<GalleryIndexEntity>
    ) {
        val estimatedRecoverableBytes: Long
            get() = duplicateGroups.sumOf { it.recoverableBytes } +
                blurryShots.sumOf { it.sizeBytes } +
                darkPocketShots.sumOf { it.sizeBytes }

        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("duplicate_groups", duplicateGroups.size)
            addProperty("duplicate_extras_count", duplicateGroups.sumOf { it.extrasToReview.size })
            addProperty("blurry_count", blurryShots.size)
            addProperty("pocket_dark_count", darkPocketShots.size)
            addProperty("sensitive_screenshots_count", sensitiveScreenshots.size)
            addProperty("estimated_recoverable_bytes", estimatedRecoverableBytes)
            val groupsArr = JsonArray()
            duplicateGroups.take(5).forEach { g ->
                groupsArr.add(JsonObject().apply {
                    addProperty("keep_best", g.keepBest.displayName)
                    addProperty("extras", g.extrasToReview.size)
                })
            }
            add("top_duplicate_groups", groupsArr)
        }
    }

    fun analyze(context: Context): HygieneReport {
        val items = GalleryIndexDao.getInstance(context).getRecent(limit = 400)
        return analyzeItems(items)
    }

    fun analyzeItems(items: List<GalleryIndexEntity>): HygieneReport {
        val groups = findDuplicateGroups(items)
        val duplicateExtraIds = groups.flatMap { g -> g.extrasToReview.map { it.mediaId } }.toSet()

        val blurry = items.filter {
            it.mediaId !in duplicateExtraIds &&
                !it.isScreenshot &&
                it.blurScore in 0.01f..BLURRY_THRESHOLD
        }
        val darkPocket = items.filter {
            it.mediaId !in duplicateExtraIds &&
                !it.isScreenshot &&
                it.brightnessScore in 0.01f..DARK_POCKET_THRESHOLD
        }
        val sensitive = items.filter {
            it.hasSensitiveText || containsSensitiveText(it.ocrText)
        }

        return HygieneReport(
            duplicateGroups = groups,
            blurryShots = blurry,
            darkPocketShots = darkPocket,
            sensitiveScreenshots = sensitive
        )
    }

    fun findDuplicateGroups(
        items: List<GalleryIndexEntity>,
        maxHamming: Int = DUPLICATE_HAMMING_THRESHOLD
    ): List<DuplicateGroup> {
        val hashed = items.filter { it.dHash.length == 16 }
        val visited = mutableSetOf<Long>()
        val groups = mutableListOf<DuplicateGroup>()

        for (i in hashed.indices) {
            val anchor = hashed[i]
            if (anchor.mediaId in visited) continue
            val cluster = mutableListOf(anchor)
            visited.add(anchor.mediaId)

            for (j in i + 1 until hashed.size) {
                val candidate = hashed[j]
                if (candidate.mediaId in visited) continue
                if (LocalPhotoIndexer.hammingDistance(anchor.dHash, candidate.dHash) <= maxHamming) {
                    cluster.add(candidate)
                    visited.add(candidate.mediaId)
                }
            }

            if (cluster.size >= 2) {
                val best = cluster.maxByOrNull { it.blurScore * 1.4f + it.brightnessScore * 0.2f } ?: cluster.first()
                val extras = cluster.filter { it.mediaId != best.mediaId }
                groups.add(DuplicateGroup(keepBest = best, extrasToReview = extras))
            }
        }
        return groups
    }

    fun containsSensitiveText(text: String): Boolean {
        if (text.isBlank()) return false
        return SENSITIVE_PATTERNS.any { it.containsMatchIn(text) }
    }
}

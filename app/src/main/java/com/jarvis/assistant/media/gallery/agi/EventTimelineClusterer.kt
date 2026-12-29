package com.jarvis.assistant.media.gallery.agi

import com.jarvis.assistant.media.gallery.data.GalleryIndexEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Groups photos into logical Event Clusters using:
 * - `dateTakenMs` proximity (`<= 4h` gap between consecutive shots)
 * - Optional coarse GPS bucket (0.05 deg ~ 5 km) when EXIF location exists
 * - Bucket name fallback for screenshots/WhatsApp
 */
object EventTimelineClusterer {

    const val MAX_GAP_MS: Long = 4L * 60L * 60L * 1000L // 4 hours

    data class EventCluster(
        val id: String,
        val title: String,
        val startTimeMs: Long,
        val endTimeMs: Long,
        val items: List<GalleryIndexEntity>,
        val bucketHint: String
    ) {
        val count: Int get() = items.size
    }

    fun cluster(items: List<GalleryIndexEntity>, maxGapMs: Long = MAX_GAP_MS): List<EventCluster> {
        if (items.isEmpty()) return emptyList()
        val sorted = items.sortedByDescending { it.dateTakenMs }
        val clusters = mutableListOf<EventCluster>()
        val dayFmt = SimpleDateFormat("dd MMM", Locale.getDefault())

        var current = mutableListOf<GalleryIndexEntity>()
        for (item in sorted) {
            if (current.isEmpty()) {
                current.add(item)
                continue
            }
            val prev = current.last()
            val gap = abs(prev.dateTakenMs - item.dateTakenMs)
            val sameGeo = isSameCoarseLocation(prev, item)
            val sameBucket = prev.bucketName.equals(item.bucketName, ignoreCase = true)

            if (gap <= maxGapMs && (sameGeo || sameBucket)) {
                current.add(item)
            } else {
                clusters.add(buildCluster(current, dayFmt))
                current = mutableListOf(item)
            }
        }
        if (current.isNotEmpty()) {
            clusters.add(buildCluster(current, dayFmt))
        }
        return clusters
    }

    private fun isSameCoarseLocation(a: GalleryIndexEntity, b: GalleryIndexEntity): Boolean {
        if (a.latitude == null || a.longitude == null || b.latitude == null || b.longitude == null) return false
        return abs(a.latitude - b.latitude) <= 0.05 && abs(a.longitude - b.longitude) <= 0.05
    }

    private fun buildCluster(items: List<GalleryIndexEntity>, dayFmt: SimpleDateFormat): EventCluster {
        val end = items.maxOf { it.dateTakenMs }
        val start = items.minOf { it.dateTakenMs }
        val topBucket = items.groupingBy { it.bucketName }.eachCount().maxByOrNull { it.value }?.key ?: "Photos"
        val dateLabel = dayFmt.format(Date(end))
        val title = "$dateLabel · $topBucket (${items.size})"
        return EventCluster(
            id = "${start}_${topBucket}",
            title = title,
            startTimeMs = start,
            endTimeMs = end,
            items = items,
            bucketHint = topBucket
        )
    }
}

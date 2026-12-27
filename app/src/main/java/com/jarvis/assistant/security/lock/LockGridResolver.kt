package com.jarvis.assistant.security.lock

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Universal lockscreen Pattern & PIN coordinate resolver.
 *
 * Strategy:
 * 1. Auto-detect real Pattern grid / PIN keypad button bounds from the live Accessibility tree.
 * 2. Fall back to OEM-calibrated default presets based on Build.MANUFACTURER (Xiaomi, Samsung,
 *    OnePlus/Oppo/Realme/Vivo, Pixel/Motorola, generic AOSP).
 * 3. Provide pure-Kotlin geometry helpers (segment hit interpolation, midpoint snapping,
 *    corner-dwell stroke schedule) shared by UI setup and unit tests.
 */
object LockGridResolver {

    data class OemCalibrationPreset(
        val label: String,
        val verticalOffsetFraction: Float,
        val gridSizeFraction: Float,
        val strokeSpeedMsPerSegment: Long
    )

    data class ResolvedPatternGrid(
        val points: List<PatternUnlockEngine.ScreenPoint>,
        val source: String,
        val isAutoDetected: Boolean
    )

    data class StrokeStep(
        val start: PatternUnlockEngine.ScreenPoint,
        val end: PatternUnlockEngine.ScreenPoint,
        val durationMs: Long,
        val isDwell: Boolean
    )

    /**
     * Realistic starting defaults per OEM so friends get close to their real lockscreen grid
     * even if their OS hides Accessibility lockscreen nodes.
     */
    fun presetForManufacturer(manufacturer: String? = null): OemCalibrationPreset {
        val m = (manufacturer ?: readManufacturerSafe()).lowercase()
        return when {
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> OemCalibrationPreset(
                label = "Xiaomi / HyperOS",
                verticalOffsetFraction = 0.70f,
                gridSizeFraction = 0.74f,
                strokeSpeedMsPerSegment = 210L
            )
            m.contains("samsung") -> OemCalibrationPreset(
                label = "Samsung One UI",
                verticalOffsetFraction = 0.71f,
                gridSizeFraction = 0.72f,
                strokeSpeedMsPerSegment = 200L
            )
            m.contains("oneplus") || m.contains("oppo") || m.contains("realme") -> OemCalibrationPreset(
                label = "OnePlus / ColorOS",
                verticalOffsetFraction = 0.69f,
                gridSizeFraction = 0.74f,
                strokeSpeedMsPerSegment = 200L
            )
            m.contains("vivo") || m.contains("iqoo") -> OemCalibrationPreset(
                label = "Vivo / FuntouchOS",
                verticalOffsetFraction = 0.71f,
                gridSizeFraction = 0.74f,
                strokeSpeedMsPerSegment = 200L
            )
            m.contains("google") || m.contains("pixel") || m.contains("motorola") -> OemCalibrationPreset(
                label = "Pixel / AOSP",
                verticalOffsetFraction = 0.68f,
                gridSizeFraction = 0.72f,
                strokeSpeedMsPerSegment = 190L
            )
            else -> OemCalibrationPreset(
                label = "Android Standard",
                verticalOffsetFraction = 0.69f,
                gridSizeFraction = 0.72f,
                strokeSpeedMsPerSegment = 200L
            )
        }
    }

    private fun readManufacturerSafe(): String = runCatching { Build.MANUFACTURER.orEmpty() }.getOrDefault("")

    /**
     * Converts a 3x3 pattern container rectangle (left, top, right, bottom) into exact dot centers
     * in row-major order (0..8 = top-left to bottom-right).
     */
    fun pointsFromRect(left: Float, top: Float, right: Float, bottom: Float): List<PatternUnlockEngine.ScreenPoint> {
        val w = (right - left).coerceAtLeast(1f)
        val h = (bottom - top).coerceAtLeast(1f)
        val cellW = w / 3f
        val cellH = h / 3f
        return (0..8).map { index ->
            val row = index / 3
            val col = index % 3
            PatternUnlockEngine.ScreenPoint(
                x = left + cellW * col + cellW / 2f,
                y = top + cellH * row + cellH / 2f
            )
        }
    }

    /**
     * Returns the skipped middle dot index when jumping straight across a row, column, or diagonal
     * on a 3x3 pattern grid (matching Android LockPatternView behavior).
     */
    fun midpointDot(from: Int, to: Int): Int? {
        if (from !in 0..8 || to !in 0..8 || from == to) return null
        val r1 = from / 3
        val c1 = from % 3
        val r2 = to / 3
        val c2 = to % 3
        val dr = r2 - r1
        val dc = c2 - c1
        if (dr % 2 == 0 && dc % 2 == 0) {
            val mr = r1 + dr / 2
            val mc = c1 + dc / 2
            return mr * 3 + mc
        }
        return null
    }

    /**
     * Interpolates between two drag positions so fast finger drags never skip over pattern dots.
     * Returns hit dot indices in exact traversal order.
     */
    fun interpolateSegmentHits(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        width: Float,
        height: Float,
        hitRadiusFractionOfMinDim: Float = 1f / 6f
    ): List<Int> {
        if (width <= 0f || height <= 0f) return emptyList()
        val threshold = minOf(width, height) * hitRadiusFractionOfMinDim
        val dist = hypot((toX - fromX).toDouble(), (toY - fromY).toDouble()).toFloat()
        val steps = max(1, (dist / (threshold * 0.35f)).roundToInt())
        val hits = mutableListOf<Int>()
        for (s in 0..steps) {
            val t = s.toFloat() / steps.toFloat()
            val px = fromX + (toX - fromX) * t
            val py = fromY + (toY - fromY) * t
            val hit = hitTestDot(px, py, width, height, threshold)
            if (hit != null && hits.lastOrNull() != hit) {
                hits.add(hit)
            }
        }
        return hits
    }

    fun hitTestDot(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        threshold: Float = minOf(width, height) / 6f
    ): Int? {
        for (i in 0..8) {
            val r = i / 3
            val c = i % 3
            val cx = width * (c + 0.5f) / 3f
            val cy = height * (r + 0.5f) / 3f
            if (hypot((x - cx).toDouble(), (y - cy).toDouble()).toFloat() <= threshold) return i
        }
        return null
    }

    /**
     * Formats 0-indexed dots (0..8) into human-friendly 1..9 sequence string (e.g. "6 → 9 → 8 → 5 → 4 → 7").
     */
    fun formatHumanSequence(sequence: List<Int>): String =
        sequence.filter { it in 0..8 }.joinToString(" → ") { (it + 1).toString() }

    /**
     * Builds a chained multi-segment stroke schedule with:
     * - Initial touch-down dwell on the first dot so LockPatternView cleanly registers touch start.
     * - Individual segment moves so Android preserves exact corner direction.
     * - Brief stationary dwell at every corner dot so sharp 90° turns (like 6→9→8→5→4→7) never skip.
     */
    fun buildStrokeSchedule(
        points: List<PatternUnlockEngine.ScreenPoint>,
        sequence: List<Int>,
        segmentDurationMs: Long,
        cornerDwellMs: Long = 50L,
        initialDwellMs: Long = 55L
    ): List<StrokeStep> {
        val valid = sequence.filter { it in points.indices }
        if (valid.size < 2) return emptyList()
        val moveMs = segmentDurationMs.coerceIn(100L, 450L)
        val steps = mutableListOf<StrokeStep>()

        val first = points[valid.first()]
        // Initial press dwell on first dot
        steps.add(StrokeStep(start = first, end = first, durationMs = initialDwellMs.coerceIn(30L, 120L), isDwell = true))

        for (i in 1 until valid.size) {
            val prev = points[valid[i - 1]]
            val cur = points[valid[i]]
            steps.add(StrokeStep(start = prev, end = cur, durationMs = moveMs, isDwell = false))
            // Dwell at intermediate corner dots AND lightly at the final dot so LockPatternView locks in
            val dwell = if (i == valid.lastIndex) 45L else cornerDwellMs.coerceIn(30L, 100L)
            steps.add(StrokeStep(start = cur, end = cur, durationMs = dwell, isDwell = true))
        }
        return steps
    }

    /**
     * Attempts to auto-detect the live lockscreen Pattern view rectangle from Accessibility windows.
     * Returns null if the OEM lockscreen hides internal pattern nodes.
     */
    fun findPatternGridBounds(
        service: AccessibilityService,
        screenWidth: Int,
        screenHeight: Int
    ): ResolvedPatternGrid? {
        val roots = collectRoots(service)
        try {
            var bestNodeRect: Rect? = null
            var bestChildPoints: List<PatternUnlockEngine.ScreenPoint>? = null
            var bestScore = Int.MIN_VALUE

            fun visit(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 14) return
                val cls = node.className?.toString().orEmpty().lowercase()
                val id = node.viewIdResourceName.orEmpty().lowercase()
                val desc = node.contentDescription?.toString().orEmpty().lowercase()

                val isCandidate =
                    cls.contains("lockpatternview") ||
                        cls.contains("patternview") ||
                        id.contains("lockpattern") ||
                        id.contains("pattern_view") ||
                        id.contains("patternview") ||
                        id.contains("lock_pattern") ||
                        desc.contains("pattern area") ||
                        desc.contains("lock pattern") ||
                        desc.contains("draw pattern") ||
                        desc.contains("pattern lock")

                if (isCandidate && node.isVisibleToUser) {
                    val rect = Rect()
                    node.getBoundsInScreen(rect)
                    if (isPlausiblePatternRect(rect, screenWidth, screenHeight)) {
                        var score = 0
                        if (cls.contains("lockpatternview")) score += 50
                        else if (cls.contains("patternview")) score += 35
                        if (id.contains("lockpattern") || id.contains("pattern_view")) score += 30
                        if (desc.contains("pattern")) score += 15
                        // Prefer roughly square boxes located in the lower half of the screen
                        val aspect = rect.width().toFloat() / rect.height().coerceAtLeast(1).toFloat()
                        if (aspect in 0.85f..1.18f) score += 20
                        if (rect.centerY() >= screenHeight * 0.45f) score += 10
                        if (score > bestScore) {
                            bestScore = score
                            bestNodeRect = rect
                            bestChildPoints = null
                        }
                    }
                }

                // Some OEMs expose a 3x3 container with 9 dot child nodes
                if (node.childCount == 9 && node.isVisibleToUser) {
                    val childPoints = extractNineDotChildren(node, screenWidth, screenHeight)
                    if (childPoints != null && bestScore < 60) {
                        val rect = Rect()
                        node.getBoundsInScreen(rect)
                        if (isPlausiblePatternRect(rect, screenWidth, screenHeight)) {
                            bestScore = 60
                            bestNodeRect = rect
                            bestChildPoints = childPoints
                        }
                    }
                }

                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    try {
                        visit(child, depth + 1)
                    } finally {
                        safeRecycle(child)
                    }
                }
            }

            for (root in roots) {
                visit(root, 0)
            }

            bestChildPoints?.let { pts ->
                return ResolvedPatternGrid(
                    points = pts,
                    source = "auto_detected_9_nodes",
                    isAutoDetected = true
                )
            }

            val rect = bestNodeRect ?: return null
            val pts = pointsFromRect(
                left = rect.left.toFloat(),
                top = rect.top.toFloat(),
                right = rect.right.toFloat(),
                bottom = rect.bottom.toFloat()
            )
            return ResolvedPatternGrid(
                points = pts,
                source = "auto_detected_rect(${rect.left},${rect.top},${rect.right},${rect.bottom})",
                isAutoDetected = true
            )
        } finally {
            roots.forEach(::safeRecycle)
        }
    }

    /**
     * Searches lockscreen Accessibility windows for a visible PIN keypad button matching the given digit ('0'..'9').
     * Works on most Android OEMs because TalkBack relies on labeled keypad buttons.
     */
    fun findPinDigitCenter(
        service: AccessibilityService,
        digit: Char,
        screenWidth: Int,
        screenHeight: Int
    ): PatternUnlockEngine.ScreenPoint? {
        if (!digit.isDigit()) return null
        val target = digit.toString()
        val roots = collectRoots(service)
        try {
            var bestPoint: PatternUnlockEngine.ScreenPoint? = null
            var bestScore = Int.MIN_VALUE

            fun visit(node: AccessibilityNodeInfo?, depth: Int) {
                if (node == null || depth > 14) return
                if (node.isVisibleToUser) {
                    val text = node.text?.toString()?.trim().orEmpty()
                    val desc = node.contentDescription?.toString()?.trim().orEmpty()
                    val id = node.viewIdResourceName.orEmpty().lowercase()

                    val exactTextMatch = text == target
                    val exactDescMatch = desc == target || desc.startsWith("$target ") || desc.startsWith("$target,")
                    val idMatch = id.endsWith("/key$target") || id.endsWith(":id/key$target") ||
                        id.endsWith("num_$target") || id.endsWith("digit_$target")

                    if (exactTextMatch || exactDescMatch || idMatch) {
                        val rect = Rect()
                        node.getBoundsInScreen(rect)
                        val minDim = minOf(rect.width(), rect.height())
                        val maxDim = maxOf(rect.width(), rect.height())
                        if (minDim >= 36 && maxDim <= screenWidth / 2 && rect.centerY() >= screenHeight * 0.25f) {
                            var score = 0
                            if (idMatch) score += 40
                            if (exactTextMatch) score += 25
                            if (exactDescMatch) score += 20
                            if (node.isClickable) score += 15
                            if (score > bestScore) {
                                bestScore = score
                                bestPoint = PatternUnlockEngine.ScreenPoint(
                                    x = rect.exactCenterX(),
                                    y = rect.exactCenterY()
                                )
                            }
                        }
                    }
                }
                val count = node.childCount
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    try {
                        visit(child, depth + 1)
                    } finally {
                        safeRecycle(child)
                    }
                }
            }

            for (root in roots) {
                visit(root, 0)
            }
            return bestPoint
        } finally {
            roots.forEach(::safeRecycle)
        }
    }

    private fun extractNineDotChildren(
        parent: AccessibilityNodeInfo,
        screenWidth: Int,
        screenHeight: Int
    ): List<PatternUnlockEngine.ScreenPoint>? {
        val pts = mutableListOf<PatternUnlockEngine.ScreenPoint>()
        for (i in 0 until 9) {
            val child = runCatching { parent.getChild(i) }.getOrNull() ?: return null
            try {
                if (!child.isVisibleToUser) return null
                val r = Rect()
                child.getBoundsInScreen(r)
                if (r.width() < 20 || r.height() < 20) return null
                if (r.centerX() < 0 || r.centerX() > screenWidth || r.centerY() < 0 || r.centerY() > screenHeight) return null
                pts.add(PatternUnlockEngine.ScreenPoint(r.exactCenterX(), r.exactCenterY()))
            } finally {
                safeRecycle(child)
            }
        }
        return pts.sortedWith(compareBy({ (it.y / (screenHeight / 12f)).toInt() }, { it.x }))
    }

    private fun isPlausiblePatternRect(rect: Rect, screenWidth: Int, screenHeight: Int): Boolean {
        val w = rect.width()
        val h = rect.height()
        if (w < screenWidth * 0.35f || h < screenWidth * 0.35f) return false
        if (w > screenWidth * 1.02f || h > screenHeight * 0.72f) return false
        if (rect.top < screenHeight * 0.12f || rect.bottom > screenHeight * 0.99f) return false
        val aspect = w.toFloat() / h.coerceAtLeast(1).toFloat()
        return aspect in 0.65f..1.45f
    }

    private fun collectRoots(service: AccessibilityService): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        runCatching {
            service.windows?.forEach { win ->
                val r = runCatching { win.root }.getOrNull()
                if (r != null) roots.add(r)
            }
        }
        if (roots.isEmpty()) {
            runCatching { service.rootInActiveWindow }.getOrNull()?.let { roots.add(it) }
        }
        return roots
    }

    @Suppress("DEPRECATION")
    private fun safeRecycle(node: AccessibilityNodeInfo) {
        runCatching { node.recycle() }
    }
}

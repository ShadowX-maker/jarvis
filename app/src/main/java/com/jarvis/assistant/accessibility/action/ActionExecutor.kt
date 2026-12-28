package com.jarvis.assistant.accessibility.action

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.jarvis.assistant.service.JarvisAccessibilityService
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Natural, human-paced gesture & multi-strategy action executor:
 * - Subtle pre-action jitter (80–160ms)
 * - Quadratic curved swipe paths for fluid scrolling
 * - Multi-strategy tap: ACTION_CLICK -> 180ms verify -> dispatchGesture bounds center
 * - One-shot harmless popup dismissal ("Not now", "Skip", "Maybe later", "Got it")
 */
object ActionExecutor {

    private val harmlessPopupLabels = listOf(
        "not now", "skip", "maybe later", "got it", "no thanks", "dismiss", "close"
    )

    fun humanJitter(minMs: Long = 80L, maxMs: Long = 160L) {
        val wait = Random.nextLong(minMs, maxMs + 1L)
        runCatching { Thread.sleep(wait) }
    }

    /**
     * Dispatches a smooth quadratic-curved swipe gesture mimicking a thumb flick.
     */
    fun dispatchCurvedSwipe(
        service: JarvisAccessibilityService,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long = 290L
    ): Boolean {
        val midX = (startX + endX) / 2f + Random.nextInt(-22, 23).toFloat()
        val midY = (startY + endY) / 2f
        val path = Path().apply {
            moveTo(startX, startY)
            quadTo(midX, midY, endX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(180L, 650L)))
            .build()
        return dispatchBlocking(service, gesture, 900L)
    }

    /**
     * Dispatches a human-paced tap at the center of [rect] with slight natural jitter.
     */
    fun dispatchCenterTap(service: JarvisAccessibilityService, rect: Rect): Boolean {
        val cx = rect.exactCenterX() + Random.nextInt(-3, 4).toFloat()
        val cy = rect.exactCenterY() + Random.nextInt(-3, 4).toFloat()
        if (cx <= 0f || cy <= 0f) return false
        val path = Path().apply { moveTo(cx, cy) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 65L))
            .build()
        return dispatchBlocking(service, gesture, 700L)
    }

    /**
     * Multi-strategy tap: tries node/parent ACTION_CLICK first, falling back to
     * bounds-center dispatchGesture if direct click returns false.
     */
    fun performMultiStrategyTap(
        service: JarvisAccessibilityService,
        node: AccessibilityNodeInfo
    ): Boolean {
        humanJitter()
        // Strategy 1: direct ACTION_CLICK on node or clickable ancestor
        var cur: AccessibilityNodeInfo? = node
        var hops = 0
        while (cur != null && hops < 4) {
            if (cur.isClickable) {
                val ok = runCatching { cur.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
                if (ok) {
                    UiSettler.waitForQuiet(180L, 900L)
                    return true
                }
                break
            }
            cur = cur.parent
            hops++
        }
        // Strategy 2: dispatchGesture at node bounds center
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val gestureOk = dispatchCenterTap(service, rect)
        if (gestureOk) UiSettler.waitForQuiet(180L, 900L)
        return gestureOk
    }

    /**
     * Attempts to silently dismiss a single harmless blocking prompt/ad dialog.
     * Never taps destructive, payment, or permission-grant buttons.
     */
    fun tryDismissHarmlessPopup(service: JarvisAccessibilityService): String? {
        val root = service.rootInActiveWindow ?: return null
        val target = findHarmlessPopupNode(root, 0) ?: return null
        val label = (target.text?.toString() ?: target.contentDescription?.toString()).orEmpty().trim()
        val ok = runCatching { target.performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
        return if (ok) {
            UiSettler.waitForQuiet(200L, 1_000L)
            label.ifBlank { "popup" }
        } else null
    }

    /**
     * Fuzzy-relocates an AccessibilityNodeInfo when a dynamic toast/banner shifted its index.
     * Uses NodeMatcher locally to avoid an extra LLM round-trip.
     */
    fun relocateNodeByLabel(
        root: AccessibilityNodeInfo?,
        expectedIndex: Int,
        expectedLabel: String,
        expectedRole: String = ""
    ): AccessibilityNodeInfo? {
        if (root == null || expectedLabel.isBlank()) return null
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        val candidates = mutableListOf<NodeMatcher.MatchCandidate>()
        collectMatchCandidates(root, 0, nodes, candidates)
        val match = NodeMatcher.findBest(expectedIndex, expectedLabel, expectedRole, candidates)
        val idx = match.candidate?.index ?: return null
        return nodes.getOrNull(idx)
    }

    private fun collectMatchCandidates(
        node: AccessibilityNodeInfo,
        depth: Int,
        outNodes: MutableList<AccessibilityNodeInfo>,
        outCandidates: MutableList<NodeMatcher.MatchCandidate>
    ) {
        if (depth > 14 || outNodes.size >= 80) return
        val label = (node.text?.toString() ?: node.contentDescription?.toString()).orEmpty().trim()
        if (label.isNotEmpty() && (node.isClickable || node.isEditable || node.isCheckable)) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val idx = outNodes.size
            val role = node.className?.toString()?.substringAfterLast('.')?.lowercase(Locale.US).orEmpty()
            outNodes.add(node)
            outCandidates.add(NodeMatcher.MatchCandidate(idx, label, role, rect.centerX(), rect.centerY()))
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectMatchCandidates(child, depth + 1, outNodes, outCandidates)
        }
    }

    private fun findHarmlessPopupNode(node: AccessibilityNodeInfo?, depth: Int): AccessibilityNodeInfo? {
        if (node == null || depth > 10) return null
        val txt = (node.text?.toString() ?: node.contentDescription?.toString()).orEmpty().trim().lowercase(Locale.US)
        if (node.isClickable && txt in harmlessPopupLabels) {
            return node
        }
        for (i in 0 until node.childCount) {
            val found = findHarmlessPopupNode(node.getChild(i), depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun dispatchBlocking(
        service: AccessibilityService,
        gesture: GestureDescription,
        timeoutMs: Long
    ): Boolean {
        val latch = CountDownLatch(1)
        var ok = false
        val started = runCatching {
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        ok = true
                        latch.countDown()
                    }
                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        ok = false
                        latch.countDown()
                    }
                },
                null
            )
        }.getOrDefault(false)
        if (!started) return false
        latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        return ok
    }
}

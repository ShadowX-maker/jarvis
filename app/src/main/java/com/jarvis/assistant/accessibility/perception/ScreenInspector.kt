package com.jarvis.assistant.accessibility.perception

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Skydive UI Agent — ScreenInspector.
 * Parses `rootInActiveWindow` into a compact, indexed node list filtering invisible
 * and zero-area noise, and produces a lightweight deterministic screen hash for
 * fast `DiffStallEscalator` stall detection and `ScreenWorkingMemory` loop checks.
 */
object ScreenInspector {

    data class InspectedNode(
        val id: Int,
        val className: String,
        val text: String,
        val contentDesc: String,
        val bounds: Rect,
        val clickable: Boolean,
        val editable: Boolean
    ) {
        val label: String get() = text.ifBlank { contentDesc }
    }

    data class ScreenSnapshot(
        val packageName: String,
        val nodes: List<InspectedNode>,
        val screenHash: Int,
        val compactSummary: String
    ) {
        fun findByLabel(query: String): InspectedNode? {
            val q = query.trim().lowercase()
            if (q.isEmpty()) return null
            return nodes.firstOrNull { it.label.lowercase() == q }
                ?: nodes.firstOrNull { it.label.lowercase().contains(q) }
        }
    }

    fun inspect(service: AccessibilityService, maxNodes: Int = 80): ScreenSnapshot {
        val root = service.rootInActiveWindow
            ?: return ScreenSnapshot(
                packageName = "",
                nodes = emptyList(),
                screenHash = 0,
                compactSummary = "No active window"
            )
        val pkg = root.packageName?.toString().orEmpty()
        val collected = mutableListOf<InspectedNode>()
        val scratchRect = Rect()
        var rollingHash = pkg.hashCode()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 14 || collected.size >= maxNodes) return
            if (node.isVisibleToUser) {
                node.getBoundsInScreen(scratchRect)
                val nonZero = scratchRect.width() > 4 && scratchRect.height() > 4
                val text = node.text?.toString()?.trim().orEmpty()
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                val meaningful = node.isClickable || node.isEditable || text.isNotBlank() || desc.isNotBlank()
                if (nonZero && meaningful) {
                    val idx = collected.size
                    val cls = node.className?.toString()?.substringAfterLast('.').orEmpty()
                    val t = text.take(80)
                    val d = desc.take(80)
                    collected.add(
                        InspectedNode(
                            id = idx,
                            className = cls,
                            text = t,
                            contentDesc = d,
                            bounds = Rect(scratchRect),
                            clickable = node.isClickable,
                            editable = node.isEditable
                        )
                    )
                    rollingHash = 31 * rollingHash + cls.hashCode()
                    rollingHash = 31 * rollingHash + t.hashCode()
                    rollingHash = 31 * rollingHash + d.hashCode()
                }
            }
            for (i in 0 until node.childCount) {
                if (collected.size >= maxNodes) break
                walk(node.getChild(i), depth + 1)
            }
        }

        walk(root, 0)
        val summary = collected
            .asSequence()
            .map { it.label }
            .filter { it.isNotBlank() }
            .distinct()
            .take(12)
            .joinToString(" · ")
            .ifBlank { "$pkg (${collected.size} interactive nodes)" }

        return ScreenSnapshot(
            packageName = pkg,
            nodes = collected,
            screenHash = rollingHash,
            compactSummary = summary
        )
    }

    /** Pure JVM-testable deterministic hash helper. */
    fun computeHash(packageName: String, signatures: List<String>): Int {
        var h = packageName.hashCode()
        signatures.forEach { sig ->
            h = 31 * h + sig.hashCode()
        }
        return h
    }
}

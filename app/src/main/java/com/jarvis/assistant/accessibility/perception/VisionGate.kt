package com.jarvis.assistant.accessibility.perception

import java.util.Locale

/**
 * Smart visual escalation gate preventing redundant `see_screen()` JPEG calls when
 * structured Accessibility nodes are already rich enough. Dynamically chooses JPEG
 * resolution & compression for UI checks vs detailed image/chart inspection.
 */
object VisionGate {

    data class EscalationDecision(
        val allowVision: Boolean,
        val reason: String,
        val maxDimensionPx: Int = 768,
        val jpegQuality: Int = 60
    )

    private val visualHints = listOf(
        "image", "photo", "picture", "chart", "graph", "color", "colour", "meme",
        "icon", "diagram", "qr", "screenshot", "look at", "dekho", "kaisa dikh", "kya dikh"
    )

    fun evaluate(
        meaningfulNodeCount: Int,
        unlabeledClickableCount: Int,
        question: String
    ): EscalationDecision {
        val qLower = question.lowercase(Locale.US)
        val explicitVisual = visualHints.any { qLower.contains(it) }

        if (explicitVisual) {
            return EscalationDecision(
                allowVision = true,
                reason = "explicit_visual_query",
                maxDimensionPx = 1024,
                jpegQuality = 72
            )
        }
        if (meaningfulNodeCount < 3) {
            return EscalationDecision(
                allowVision = true,
                reason = "sparse_tree",
                maxDimensionPx = 768,
                jpegQuality = 60
            )
        }
        if (unlabeledClickableCount >= 3) {
            return EscalationDecision(
                allowVision = true,
                reason = "unlabeled_icons",
                maxDimensionPx = 768,
                jpegQuality = 60
            )
        }
        return EscalationDecision(
            allowVision = false,
            reason = "text_tree_sufficient"
        )
    }
}

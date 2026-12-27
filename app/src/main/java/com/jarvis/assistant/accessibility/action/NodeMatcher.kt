package com.jarvis.assistant.accessibility.action

import com.jarvis.assistant.voice.accuracy.CommandIntentParser
import java.util.Locale

/**
 * Confidence-scored target matcher combining element index, fuzzy normalized label,
 * and semantic role so minor text/index shifts (e.g., toast/banner appearing) can be
 * relocated locally before failing back to the LLM.
 */
object NodeMatcher {

    data class MatchCandidate(
        val index: Int,
        val label: String,
        val role: String,
        val centerX: Int = 0,
        val centerY: Int = 0
    )

    data class MatchResult(
        val candidate: MatchCandidate?,
        val confidence: Float,
        val ambiguousCandidates: List<MatchCandidate> = emptyList()
    )

    fun score(
        expectedIndex: Int,
        expectedLabel: String,
        expectedRole: String,
        candidate: MatchCandidate
    ): Float {
        var total = 0f
        val normExp = expectedLabel.lowercase(Locale.US).trim()
        val normCand = candidate.label.lowercase(Locale.US).trim()

        if (normExp.isNotEmpty() && normCand.isNotEmpty()) {
            total += when {
                normExp == normCand -> 0.65f
                normCand.contains(normExp) || normExp.contains(normCand) -> 0.48f
                else -> 0.45f * CommandIntentParser.similarity(normExp, normCand)
            }
        }
        if (expectedIndex >= 0 && candidate.index == expectedIndex) {
            total += 0.25f
        }
        if (expectedRole.isNotBlank() && candidate.role.equals(expectedRole, ignoreCase = true)) {
            total += 0.15f
        }
        return total.coerceIn(0f, 1f)
    }

    fun findBest(
        expectedIndex: Int,
        expectedLabel: String,
        expectedRole: String = "",
        candidates: List<MatchCandidate>,
        minConfidence: Float = 0.42f
    ): MatchResult {
        if (candidates.isEmpty()) return MatchResult(null, 0f)
        val ranked = candidates.map { it to score(expectedIndex, expectedLabel, expectedRole, it) }
            .sortedByDescending { it.second }
        val top = ranked.first()
        if (top.second < minConfidence) return MatchResult(null, top.second)

        val closeMatches = ranked.filter { it.second >= minConfidence && (top.second - it.second) <= 0.08f }
            .map { it.first }
        return if (closeMatches.size >= 2 && expectedIndex !in closeMatches.map { it.index }) {
            MatchResult(top.first, top.second, closeMatches.take(3))
        } else {
            MatchResult(top.first, top.second)
        }
    }
}

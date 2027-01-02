package com.jarvis.assistant.core.v14

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.core.v12.SelfLearningEngine
import com.jarvis.assistant.core.v12.SupervisorCoordinator
import com.jarvis.assistant.core.v13.ExecutionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * F.R.I.D.A.Y. v14.0 — Cognitive Singularity Core.
 * Extends existing v11/v12/v13 engines with zero duplicates, zero extra deps,
 * zero private chain-of-thought leaks, and zero fake confidence metrics.
 */
enum class ThinkingMode(
    val label: String,
    val maxOutputTokens: Int,
    val allowMultiAgent: Boolean,
    val allowVision: Boolean
) {
    QUICK("Quick", 140, false, false),
    DEEP_THINK("Deep Think", 600, true, false),
    INVESTIGATE("Investigate", 520, true, true),
    STRATEGIST("Strategist", 500, true, false),
    GUARDIAN("Guardian", 280, true, false),
    PREDICTIVE("Predictive", 320, false, false),
    AUTONOMOUS("Autonomous", 420, true, true);

    companion object {
        fun fromString(raw: String?): ThinkingMode =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: QUICK
    }
}

object CognitiveModeController {
    private val _activeMode = MutableStateFlow(ThinkingMode.QUICK)
    val activeMode: StateFlow<ThinkingMode> = _activeMode.asStateFlow()

    fun setMode(mode: ThinkingMode): ThinkingMode {
        _activeMode.value = mode
        return mode
    }
}

/**
 * Metacognition Engine: estimates real confidence strictly from evidence count,
 * contradiction presence, and missing-data flags. Never manufactures certainty.
 */
object MetacognitionEngine {

    data class ConfidenceAssessment(
        val scorePercent: Int,
        val missingEvidence: Boolean,
        val hasContradiction: Boolean,
        val shouldAskUser: Boolean,
        val explanation: String
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("confidence_percent", scorePercent)
            addProperty("missing_evidence", missingEvidence)
            addProperty("has_contradiction", hasContradiction)
            addProperty("should_ask_user", shouldAskUser)
            addProperty("explanation", explanation)
        }
    }

    fun evaluate(
        evidenceCount: Int,
        contradictionCount: Int,
        requiredInputsMissing: Boolean = false
    ): ConfidenceAssessment {
        if (requiredInputsMissing) {
            return ConfidenceAssessment(20, true, contradictionCount > 0, true, "Required inputs are missing — ask Boss before acting.")
        }
        val base = when {
            evidenceCount <= 0 -> 15
            evidenceCount == 1 -> 48
            evidenceCount == 2 -> 68
            else -> 82
        }
        val penalty = contradictionCount * 22
        val finalScore = (base - penalty).coerceIn(5, 95)
        val hasContra = contradictionCount > 0
        val askUser = finalScore < 55 || hasContra
        val note = when {
            hasContra -> "Contradictory evidence detected ($contradictionCount); manual verification recommended."
            evidenceCount <= 0 -> "No verified evidence available; do not speculate."
            evidenceCount == 1 -> "Single-source evidence only; moderate uncertainty."
            else -> "Multiple supporting evidence items present."
        }
        return ConfidenceAssessment(finalScore, evidenceCount <= 0, hasContra, askUser, note)
    }
}

/**
 * Knowledge Synthesis: separates EVIDENCE, ASSUMPTION, HYPOTHESIS, and CONCLUSION
 * without leaking raw chain-of-thought.
 */
data class SynthesisBrief(
    val evidence: List<String>,
    val assumptions: List<String>,
    val hypotheses: List<String>,
    val conclusion: String,
    val confidence: MetacognitionEngine.ConfidenceAssessment
) {
    fun toJson(): JsonObject = JsonObject().apply {
        add("evidence", JsonArray().apply { evidence.forEach { add(it) } })
        add("assumptions", JsonArray().apply { assumptions.forEach { add(it) } })
        add("hypotheses", JsonArray().apply { hypotheses.forEach { add(it) } })
        addProperty("conclusion", conclusion)
        add("confidence", confidence.toJson())
    }
}

/**
 * Future Simulation Engine: compares candidate plans before complex execution.
 * Predictions are always labeled explicitly as estimates — never actual results.
 */
object FutureSimulationEngine {

    data class PlanOption(
        val id: String,
        val title: String,
        val estimatedCost: Int, // 0 = local/free, 1..10 = API/battery cost
        val failureRisk: Float, // 0.0..1.0
        val securityRisk: Float, // 0.0..1.0
        val reversible: Boolean,
        val requiresApproval: Boolean = false
    ) {
        val utilityScore: Float
            get() {
                val revBonus = if (reversible) 0.25f else 0f
                val costPenalty = estimatedCost * 0.03f
                return (1.0f - (failureRisk * 0.45f) - (securityRisk * 0.45f) - costPenalty + revBonus)
            }
    }

    data class SimulationResult(
        val recommended: PlanOption?,
        val ranked: List<PlanOption>,
        val isPredictionOnly: Boolean = true,
        val reason: String
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("prediction_only", isPredictionOnly)
            addProperty("recommended_id", recommended?.id.orEmpty())
            addProperty("recommended_title", recommended?.title.orEmpty())
            addProperty("reason", reason)
        }
    }

    fun simulate(options: List<PlanOption>): SimulationResult {
        if (options.isEmpty()) {
            return SimulationResult(null, emptyList(), true, "No candidate plans provided.")
        }
        val ranked = options.sortedByDescending { it.utilityScore }
        val best = ranked.first()
        val approvalNote = if (best.requiresApproval) " Requires explicit user confirmation." else ""
        return SimulationResult(
            recommended = best,
            ranked = ranked,
            isPredictionOnly = true,
            reason = "Selected '${best.title}' (cost=${best.estimatedCost}, failRisk=${best.failureRisk}, reversible=${best.reversible}).$approvalNote"
        )
    }
}

/**
 * Evidence-based Multi-Agent Deliberation (reuses SupervisorCoordinator.SpecialistRole).
 * Resolves disagreements strictly by supporting evidence count + reliability — NEVER majority vote.
 */
object MultiAgentDeliberation {

    data class AgentPosition(
        val role: SupervisorCoordinator.SpecialistRole,
        val stance: String,
        val evidenceStrength: Int, // 0..10
        val contradictsSafety: Boolean = false
    )

    fun resolveByEvidence(positions: List<AgentPosition>): AgentPosition? {
        if (positions.isEmpty()) return null
        val safePositions = positions.filterNot { it.contradictsSafety }
        val pool = if (safePositions.isNotEmpty()) safePositions else positions
        return pool.maxByOrNull { it.evidenceStrength }
    }
}

/**
 * Controlled Self-Evolution Advisor: reads recurring execution failures and emits
 * read-only candidate recommendations. NEVER modifies source code or policies silently.
 */
object ControlledSelfEvolutionAdvisor {

    fun buildUpgradeReport(): JsonObject {
        val recurring = SelfLearningEngine.getRecurringProblemActions(minFailures = 2)
        val recommendations = JsonArray().apply {
            recurring.forEach { add("Investigate recurring failure: $it (manual review & approval required).") }
            if (recurring.isEmpty()) {
                add("No recurring execution failures flagged. Keep charging/idle audits enabled.")
            }
        }
        return JsonObject().apply {
            addProperty("auto_modify_allowed", false)
            addProperty("requires_user_approval", true)
            addProperty("recurring_failure_count", recurring.size)
            add("recommendations", recommendations)
        }
    }
}

/**
 * Lightweight Mission State Tracker backed by v13 ExecutionStatus.
 */
object AutonomousMissionTracker {

    data class Mission(
        val id: String,
        val title: String,
        val status: ExecutionStatus,
        val updatedAtMs: Long = System.currentTimeMillis()
    )

    private val _activeMission = MutableStateFlow<Mission?>(null)
    val activeMission: StateFlow<Mission?> = _activeMission.asStateFlow()

    fun updateMission(id: String, title: String, status: ExecutionStatus) {
        _activeMission.value = Mission(id, title, status)
    }

    fun clearMission() {
        _activeMission.value = null
    }
}

package com.jarvis.assistant.core.v12

/**
 * #6 Autonomous Problem Solver.
 * Evaluates candidate solutions by safety risk and effectiveness, selecting the safest
 * non-destructive fix first and flagging when Boss confirmation is required.
 */
object AutonomousProblemSolver {

    data class CandidateSolution(
        val id: String,
        val description: String,
        val effectivenessScore: Int, // 0..100
        val riskLevel: Int,          // 0 (safe) .. 100 (destructive)
        val requiresConfirmation: Boolean = riskLevel >= 40
    )

    fun selectSafestSolution(candidates: List<CandidateSolution>): CandidateSolution? {
        if (candidates.isEmpty()) return null
        return candidates.maxByOrNull { c ->
            (c.effectivenessScore * 1.0) - (c.riskLevel * 1.4)
        }
    }
}

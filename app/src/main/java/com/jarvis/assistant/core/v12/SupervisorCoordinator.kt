package com.jarvis.assistant.core.v12

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.jarvis.assistant.core.v11.CognitiveIntent

/**
 * #4 Multi-Agent Supervisor Coordinator.
 * Single lightweight coordinator delegating to 5 specialist roles
 * (`RESEARCH`, `SECURITY`, `AUTOMATION`, `MEMORY`, `PLANNING`) with zero extra threads.
 */
object SupervisorCoordinator {

    enum class SpecialistRole {
        RESEARCH,
        SECURITY,
        AUTOMATION,
        MEMORY,
        PLANNING
    }

    data class DelegationPlan(
        val goal: String,
        val leadAgent: SpecialistRole,
        val supportingAgents: List<SpecialistRole>,
        val requiresSafetyReview: Boolean
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("goal", goal)
            addProperty("lead_agent", leadAgent.name)
            add("supporting_agents", JsonArray().apply { supportingAgents.forEach { add(it.name) } })
            addProperty("requires_safety_review", requiresSafetyReview)
        }
    }

    fun delegate(goal: String, intent: CognitiveIntent): DelegationPlan = when (intent) {
        CognitiveIntent.SECURITY_CHECK -> DelegationPlan(
            goal, SpecialistRole.SECURITY, listOf(SpecialistRole.MEMORY), requiresSafetyReview = true
        )
        CognitiveIntent.PLAN_PROJECT -> DelegationPlan(
            goal, SpecialistRole.PLANNING, listOf(SpecialistRole.MEMORY, SpecialistRole.AUTOMATION), requiresSafetyReview = false
        )
        CognitiveIntent.LOCAL_SYSTEM, CognitiveIntent.ROUTINE_CONTROL -> DelegationPlan(
            goal, SpecialistRole.AUTOMATION, listOf(SpecialistRole.SECURITY), requiresSafetyReview = true
        )
        CognitiveIntent.COMMS_REPLY, CognitiveIntent.COMMERCE_ORDER -> DelegationPlan(
            goal, SpecialistRole.AUTOMATION, listOf(SpecialistRole.SECURITY, SpecialistRole.MEMORY), requiresSafetyReview = true
        )
        CognitiveIntent.MEMORY_RECALL -> DelegationPlan(
            goal, SpecialistRole.MEMORY, emptyList(), requiresSafetyReview = false
        )
        CognitiveIntent.VISION_ANALYSIS, CognitiveIntent.GENERAL_CHAT -> DelegationPlan(
            goal, SpecialistRole.RESEARCH, listOf(SpecialistRole.MEMORY), requiresSafetyReview = false
        )
    }
}

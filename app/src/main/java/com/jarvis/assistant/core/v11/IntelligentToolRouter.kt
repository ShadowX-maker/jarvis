package com.jarvis.assistant.core.v11

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * Module #6: Intelligent Tool Router.
 * Dynamically maps a cognitive intent to local-first tools with cloud fallback chains
 * while respecting `AdaptiveResourceIntelligence` and `FridayOperatingMode`.
 */
object IntelligentToolRouter {

    data class RouteDecision(
        val intent: CognitiveIntent,
        val primaryTool: String,
        val fallbackTools: List<String>,
        val localZeroToken: Boolean,
        val cloudAllowed: Boolean,
        val reason: String
    ) {
        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("intent", intent.name)
            addProperty("primary_tool", primaryTool)
            add("fallback_tools", JsonArray().apply { fallbackTools.forEach { add(it) } })
            addProperty("local_zero_token", localZeroToken)
            addProperty("cloud_allowed", cloudAllowed)
            addProperty("reason", reason)
        }
    }

    fun route(plan: CognitivePlan): RouteDecision {
        val cloudAllowed = plan.activeMode.allowCloudHeavy && !plan.localFirst
        return when (plan.intent) {
            CognitiveIntent.LOCAL_SYSTEM -> RouteDecision(
                plan.intent, "manage_storage", listOf("manage_files", "manage_gallery"),
                localZeroToken = true, cloudAllowed = false,
                reason = "Handled 100% locally (0 API tokens)."
            )
            CognitiveIntent.SECURITY_CHECK -> RouteDecision(
                plan.intent, "check_trust_score", listOf("run_threat_hunt", "run_red_team_check"),
                localZeroToken = true, cloudAllowed = false,
                reason = "Local Sovereign Cyber Brain check (0 API tokens)."
            )
            CognitiveIntent.COMMS_REPLY -> RouteDecision(
                plan.intent, "draft_reply", listOf("list_pending_replies", "send_approved_reply"),
                localZeroToken = true, cloudAllowed = cloudAllowed,
                reason = "Tone-matched local draft with safety tier gate."
            )
            CognitiveIntent.COMMERCE_ORDER -> RouteDecision(
                plan.intent, "recommend_payment", listOf("order_food", "shop_product"),
                localZeroToken = true, cloudAllowed = cloudAllowed,
                reason = "Local comparison & payment router stopping at CheckoutApprovalSheet."
            )
            CognitiveIntent.MEMORY_RECALL -> RouteDecision(
                plan.intent, "recall_memory", listOf("search_gallery"),
                localZeroToken = true, cloudAllowed = false,
                reason = "Top-3 local relevance memory retrieval (0 API tokens)."
            )
            CognitiveIntent.VISION_ANALYSIS -> RouteDecision(
                plan.intent, if (plan.activeMode.allowVision) "see_camera" else "v11_cognitive_status",
                listOf("see_screen"),
                localZeroToken = !plan.activeMode.allowVision,
                cloudAllowed = plan.activeMode.allowVision,
                reason = if (plan.activeMode.allowVision) "Adaptive Vision enabled." else "Vision paused in ${plan.activeMode.label}."
            )
            CognitiveIntent.PLAN_PROJECT -> RouteDecision(
                plan.intent, "list_tasks", listOf("get_calendar_events", "v11_cognitive_status"),
                localZeroToken = false, cloudAllowed = plan.activeMode.allowCloudHeavy,
                reason = "Multi-step planning: Calendar + Tasks + Priority decomposition."
            )
            CognitiveIntent.ROUTINE_CONTROL -> RouteDecision(
                plan.intent, "get_active_context_mode", listOf("reset_context_mode"),
                localZeroToken = true, cloudAllowed = false,
                reason = "Instant local context mode control."
            )
            CognitiveIntent.GENERAL_CHAT -> RouteDecision(
                plan.intent, "v11_cognitive_status", listOf("tavily_search"),
                localZeroToken = !plan.activeMode.allowCloudHeavy,
                cloudAllowed = plan.activeMode.allowCloudHeavy,
                reason = "Balanced route via ApiGovernor."
            )
        }
    }
}

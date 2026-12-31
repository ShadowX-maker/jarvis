package com.jarvis.assistant.core.v11

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * F.R.I.D.A.Y. v11.0 Operating Modes (controls autonomy, resource budget & vision activation).
 */
enum class FridayOperatingMode(val label: String, val allowCloudHeavy: Boolean, val allowVision: Boolean) {
    ECO("Eco Mode", allowCloudHeavy = false, allowVision = false),
    BALANCED("Balanced Mode", allowCloudHeavy = true, allowVision = true),
    ADVANCED("Advanced Mode", allowCloudHeavy = true, allowVision = true),
    GUARDIAN("Guardian Mode", allowCloudHeavy = true, allowVision = false),
    AUTONOMOUS("Autonomous Mode", allowCloudHeavy = true, allowVision = true)
}

enum class CognitiveIntent {
    PLAN_PROJECT,
    LOCAL_SYSTEM,
    SECURITY_CHECK,
    COMMS_REPLY,
    COMMERCE_ORDER,
    MEMORY_RECALL,
    VISION_ANALYSIS,
    ROUTINE_CONTROL,
    GENERAL_CHAT
}

data class CognitivePlan(
    val query: String,
    val intent: CognitiveIntent,
    val confidence: Float,
    val priority: String, // LOW | NORMAL | HIGH | CRITICAL
    val localFirst: Boolean,
    val recommendedSteps: List<String>,
    val activeMode: FridayOperatingMode
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("query", query)
        addProperty("intent", intent.name)
        addProperty("confidence", confidence)
        addProperty("priority", priority)
        addProperty("local_first", localFirst)
        addProperty("active_mode", activeMode.name)
        add("recommended_steps", JsonArray().apply { recommendedSteps.forEach { add(it) } })
    }
}

/**
 * Module #1: Cognitive Intelligence Core.
 * Offline NLU intent detection, priority ranking, situation awareness, and multi-step decomposition.
 */
object CognitiveCore {

    private val _operatingMode = MutableStateFlow(FridayOperatingMode.BALANCED)
    val operatingMode: StateFlow<FridayOperatingMode> = _operatingMode.asStateFlow()

    fun setOperatingMode(mode: FridayOperatingMode) {
        _operatingMode.value = mode
    }

    fun setOperatingModeByName(name: String): FridayOperatingMode {
        val parsed = FridayOperatingMode.entries.firstOrNull {
            it.name.equals(name.trim(), ignoreCase = true) ||
                it.label.contains(name.trim(), ignoreCase = true)
        } ?: FridayOperatingMode.BALANCED
        _operatingMode.value = parsed
        return parsed
    }

    fun analyze(
        query: String,
        batteryPercent: Int = 100,
        isCharging: Boolean = false
    ): CognitivePlan {
        val lower = query.trim().lowercase(Locale.ROOT)
        val effectiveMode = if (!isCharging && batteryPercent in 1..15) {
            FridayOperatingMode.ECO
        } else {
            _operatingMode.value
        }

        val (intent, confidence, priority, localFirst, steps) = when {
            listOf("project", "complete", "finish", "plan", "schedule", "प्रोजेक्ट", "पूरा करना").any { lower.contains(it) } ->
                Quint(
                    CognitiveIntent.PLAN_PROJECT, 0.90f, "HIGH", false,
                    listOf(
                        "Check today's Calendar events & free blocks",
                        "Load pending project tasks from local store",
                        "Break goal into prioritized 45-min blocks",
                        "Present starting task for Boss confirmation"
                    )
                )
            listOf("security", "threat", "hack", "scam", "malware", "virus", "audit", "trust").any { lower.contains(it) } ->
                Quint(
                    CognitiveIntent.SECURITY_CHECK, 0.93f, "CRITICAL", true,
                    listOf("Check AdaptiveTrustEngine score", "Run local threat/scam inspection", "Report weakest link & 1-tap containment")
                )
            listOf("storage", "space", "clean", "battery", "file", "zip", "unzip", "gallery", "photo", "स्टोरेज").any { lower.contains(it) } ->
                Quint(
                    CognitiveIntent.LOCAL_SYSTEM, 0.95f, "NORMAL", true,
                    listOf("Route directly to local 0-token engine", "Return summary or confirm-gated cleanup plan")
                )
            listOf("whatsapp", "reply", "message", "call", "email", "mail", "मैसेज").any { lower.contains(it) } ->
                Quint(
                    CognitiveIntent.COMMS_REPLY, 0.88f, "HIGH", true,
                    listOf("Identify contact & relationship persona", "Prepare draft & safety tier", "Require confirmation before send", "Verify send outcome")
                )
            listOf("order", "zomato", "swiggy", "amazon", "flipkart", "blinkit", "buy", "food").any { lower.contains(it) } ->
                Quint(
                    CognitiveIntent.COMMERCE_ORDER, 0.89f, "NORMAL", true,
                    listOf("Compare net cart & coupons locally", "Recommend smartest payment method", "Pause at CheckoutApprovalSheet")
                )
            listOf("remember", "memory", "yaad", "last time", "pichli baar").any { lower.contains(it) } ->
                Quint(
                    CognitiveIntent.MEMORY_RECALL, 0.86f, "NORMAL", true,
                    listOf("Score relevant memories in AdvancedMemoryIntelligence", "Return top 3 concise matches")
                )
            listOf("camera", "lens", "see", "scan", "image", "dekh").any { lower.contains(it) } ->
                Quint(
                    CognitiveIntent.VISION_ANALYSIS, 0.87f, "NORMAL", false,
                    if (effectiveMode.allowVision) {
                        listOf("Capture downscaled frame (<=768px)", "Analyze via Gemini Vision fallback chain")
                    } else {
                        listOf("Vision paused in ${effectiveMode.label} to save battery/safety")
                    }
                )
            listOf("study mode", "focus mode", "routine", "driving mode", "mute").any { lower.contains(it) } ->
                Quint(
                    CognitiveIntent.ROUTINE_CONTROL, 0.92f, "NORMAL", true,
                    listOf("Apply ContextMode & Focus rules locally", "Record sequence in WorkflowLearningEngine")
                )
            else ->
                Quint(
                    CognitiveIntent.GENERAL_CHAT, 0.65f, "NORMAL", effectiveMode == FridayOperatingMode.ECO,
                    listOf(
                        if (effectiveMode == FridayOperatingMode.ECO) "Handle concisely via local response path"
                        else "Route through ApiGovernor cheapest capable provider"
                    )
                )
        }

        return CognitivePlan(
            query = query,
            intent = intent,
            confidence = confidence,
            priority = priority,
            localFirst = localFirst || !effectiveMode.allowCloudHeavy,
            recommendedSteps = steps,
            activeMode = effectiveMode
        )
    }

    private data class Quint<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}

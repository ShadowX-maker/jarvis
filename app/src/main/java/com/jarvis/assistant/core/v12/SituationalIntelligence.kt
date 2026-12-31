package com.jarvis.assistant.core.v12

import android.content.Context
import com.google.gson.JsonObject
import com.jarvis.assistant.context.engine.ContextOrchestrator
import com.jarvis.assistant.core.v11.AdaptiveResourceIntelligence
import com.jarvis.assistant.core.v11.CognitiveCore
import com.jarvis.assistant.core.v11.FridayOperatingMode
import com.jarvis.assistant.live.LiveSessionPersistence
import com.jarvis.assistant.security.agi.AdaptiveTrustEngine

/**
 * #1 Situational Intelligence.
 * Pure zero-polling synthesis combining device resources, active ContextMode,
 * security trust posture, voice continuity, and operating mode into one SituationFrame.
 */
object SituationalIntelligence {

    data class SituationFrame(
        val contextMode: String,
        val operatingMode: FridayOperatingMode,
        val trustScore: Int,
        val batteryPercent: Int,
        val isCharging: Boolean,
        val temperatureCelsius: Float,
        val screenOn: Boolean,
        val activeAppPackage: String,
        val postureSummary: String
    ) {
        val isConstrained: Boolean
            get() = (!isCharging && batteryPercent <= 15) || temperatureCelsius >= 42f || trustScore < 45

        fun toJson(): JsonObject = JsonObject().apply {
            addProperty("context_mode", contextMode)
            addProperty("operating_mode", operatingMode.name)
            addProperty("trust_score", trustScore)
            addProperty("battery_percent", batteryPercent)
            addProperty("is_charging", isCharging)
            addProperty("temperature_c", temperatureCelsius)
            addProperty("screen_on", screenOn)
            addProperty("active_app", activeAppPackage)
            addProperty("constrained", isConstrained)
            addProperty("summary", postureSummary)
        }
    }

    fun capture(context: Context): SituationFrame {
        val ctxMode = ContextOrchestrator.activeMode.value
        val opMode = CognitiveCore.operatingMode.value
        val trust = AdaptiveTrustEngine.state.value.score
        val res = AdaptiveResourceIntelligence.inspect(context)
        val live = LiveSessionPersistence.state.value

        val summary = buildString {
            append("Mode=$ctxMode/$opMode · Trust=$trust/100 · Battery=${res.batteryPercent}%")
            if (res.isCharging) append("⚡")
            append(" · ${res.temperatureCelsius}°C")
            if (live.activeAppPackage.isNotBlank()) append(" · App=${live.activeAppPackage}")
        }

        return SituationFrame(
            contextMode = ctxMode,
            operatingMode = opMode,
            trustScore = trust,
            batteryPercent = res.batteryPercent,
            isCharging = res.isCharging,
            temperatureCelsius = res.temperatureCelsius,
            screenOn = live.screenOn,
            activeAppPackage = live.activeAppPackage,
            postureSummary = summary
        )
    }
}

package com.jarvis.assistant.accessibility.macros

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.res.Resources
import com.jarvis.assistant.accessibility.action.ActionExecutor
import com.jarvis.assistant.core.governor.registry.ProviderRegistry
import com.jarvis.assistant.rides.RideFareComparisonHelper
import com.jarvis.assistant.rides.RideProvider
import com.jarvis.assistant.service.JarvisAccessibilityService
import java.util.Locale

/**
 * Zero-API local screen macros (0 LLM tokens).
 * Handles high-frequency deterministic actions directly and logs every hit as
 * `TIER0_LOCAL` inside the ApiGovernor telemetry database.
 */
object LocalScreenMacroEngine {

    data class MacroOutcome(
        val handled: Boolean,
        val summary: String = ""
    )

    fun tryExecute(context: Context, command: String): MacroOutcome {
        val lower = command.lowercase(Locale.US).trim()
        val service = JarvisAccessibilityService.instance
        val t0 = System.currentTimeMillis()

        val result = when {
            lower == "back" || lower == "go back" || lower == "peeche jao" -> {
                val ok = service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) ?: false
                MacroOutcome(ok, if (ok) "Went back." else "Accessibility unavailable.")
            }
            lower == "home" || lower == "go home" -> {
                val ok = service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) ?: false
                MacroOutcome(ok, if (ok) "Returned home." else "Accessibility unavailable.")
            }
            lower.contains("recents") || lower.contains("recent apps") -> {
                val ok = service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS) ?: false
                MacroOutcome(ok, if (ok) "Opened recents." else "Accessibility unavailable.")
            }
            lower.contains("notifications") || lower.contains("notification panel") -> {
                val ok = service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) ?: false
                MacroOutcome(ok, if (ok) "Opened notifications." else "Accessibility unavailable.")
            }
            lower.contains("quick settings") || lower.contains("control center") -> {
                val ok = service?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS) ?: false
                MacroOutcome(ok, if (ok) "Opened quick settings." else "Accessibility unavailable.")
            }
            lower.contains("dismiss popup") || lower.contains("skip popup") || lower.contains("close popup") -> {
                val dismissed = service?.let { ActionExecutor.tryDismissHarmlessPopup(it) }
                MacroOutcome(dismissed != null, dismissed?.let { "Dismissed \"$it\"." } ?: "No harmless popup found.")
            }
            lower.contains("scroll top") || lower.contains("upar jao") -> {
                val ok = service?.let { scrollVertical(it, down = false) } ?: false
                MacroOutcome(ok, if (ok) "Scrolled up." else "Scroll failed.")
            }
            lower.contains("scroll bottom") || lower.contains("niche jao") || lower.contains("neeche jao") -> {
                val ok = service?.let { scrollVertical(it, down = true) } ?: false
                MacroOutcome(ok, if (ok) "Scrolled down." else "Scroll failed.")
            }
            else -> MacroOutcome(false)
        }

        if (result.handled) {
            runCatching {
                ProviderRegistry.getInstance(context).recordCall(
                    providerId = "local_screen_macro",
                    tier = "TIER0_LOCAL",
                    latencyMs = System.currentTimeMillis() - t0,
                    estimatedTokens = 0,
                    success = true
                )
            }
        }
        return result
    }

    /** Pure regex helper scanning visible fare lines via RideFareComparisonHelper (0 API tokens). */
    fun extractRideFares(provider: RideProvider, visibleLines: List<String>) =
        RideFareComparisonHelper.extractEstimatesFromTexts(provider, visibleLines, "")

    private fun scrollVertical(service: JarvisAccessibilityService, down: Boolean): Boolean {
        val dm = Resources.getSystem().displayMetrics
        val x = dm.widthPixels / 2f
        val startY = if (down) dm.heightPixels * 0.78f else dm.heightPixels * 0.25f
        val endY = if (down) dm.heightPixels * 0.22f else dm.heightPixels * 0.78f
        return ActionExecutor.dispatchCurvedSwipe(service, x, startY, x, endY, 260L)
    }
}

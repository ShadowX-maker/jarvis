package com.jarvis.assistant.tools

import com.google.gson.JsonObject
import java.util.Locale

/**
 * #2 Self-Healing Tool Retry Engine.
 * Safely retries transient failures once for non-destructive tools and enriches
 * every failure payload with a crisp recovery_hint so Friday recovers cleanly.
 */
object ToolRetryEngine {

    private val NON_RETRYABLE_TOOLS: Set<String> = setOf(
        "call_contact",
        "whatsapp_call",
        "send_sms",
        "send_whatsapp_message",
        "delete_alarm",
        "delete_task",
        "delete_note",
        "forget_fact",
        "delete_skill",
        "delete_mode",
        "cancel_skill_schedule",
        "run_goal_chain",
        "tap",
        "type_text",
        "task_done"
    )

    private val TRANSIENT_ERROR_KEYS: Set<String> = setOf(
        "timeout",
        "tool_error",
        "weather_error",
        "search_error",
        "tavily_error",
        "network_error"
    )

    fun shouldRetry(toolName: String, result: JsonObject): Boolean {
        if (result.get("ok")?.asBoolean == true) return false
        if (toolName in NON_RETRYABLE_TOOLS) return false
        val err = result.get("error")?.asString.orEmpty().lowercase(Locale.US)
        if (err in TRANSIENT_ERROR_KEYS) return true
        return err.startsWith("weather_http_5") || err.contains("timeout") || err.contains("socket")
    }

    fun enrichFailure(toolName: String, result: JsonObject, retried: Boolean): JsonObject {
        if (result.get("ok")?.asBoolean == true) return result
        val err = result.get("error")?.asString.orEmpty().lowercase(Locale.US)
        val hint = when {
            err == "app_not_found" ->
                "Ask Boss if the app name is spelled differently or offer to search/open via browser."
            err == "contact_not_found" ->
                "Ask Boss for the exact contact name, nickname alias, or phone number."
            err == "ambiguous_contact" ->
                "Read the top matching contact names briefly and ask Boss which one to use."
            err == "permission_denied" ->
                "Tell Boss plainly which permission is missing and where to toggle it in Privacy Shield."
            err == "accessibility_off" ->
                "Explain that Phone Control (Accessibility) is off and offer a non-UI alternative if possible."
            err == "notification_access_off" ->
                "Tell Boss to enable Notification Access in Settings -> Notifications."
            err == "docs_folder_not_set" ->
                "Tell Boss to pick a Documents folder once in Settings -> Security Center."
            err == "location_unavailable" ->
                "Ask Boss which city or landmark they want instead of guessing."
            err == "needs_confirmation" ->
                "Briefly read the drafted action back and wait for Boss's explicit yes."
            err == "stuck" ->
                "Stop repeating the same step; explain briefly where it got stuck and suggest the next best option."
            retried ->
                "Already retried '$toolName' once without success — inform Boss honestly and suggest an alternative."
            else ->
                null
        }
        if (hint != null && !result.has("recovery_hint")) {
            result.addProperty("recovery_hint", hint)
        }
        if (retried) {
            result.addProperty("retried", true)
        }
        return result
    }
}

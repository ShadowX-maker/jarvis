package com.jarvis.assistant.core.governor.engine

import java.util.Locale

/**
 * Tier-3 token optimizer: attaches only the 3–6 domain-relevant tool names/schemas
 * per request instead of burning tokens on all 112 registered tools.
 */
object ToolSchemaPruner {

    private val domainTools = mapOf(
        "media" to listOf("control_music", "set_volume", "play_youtube"),
        "lock" to listOf("lock_phone", "lockdown_mode"),
        "sentry" to listOf("arm_sentry_guard", "disarm_sentry_guard", "sentry_status"),
        "agentic" to listOf("run_agentic_goal", "run_swarm"),
        "files" to listOf("find_local_file", "open_local_item", "find_and_send_whatsapp", "create_document"),
        "whatsapp" to listOf("send_whatsapp_message", "reply_whatsapp_quick", "summarize_whatsapp_unread", "find_and_send_whatsapp", "lookup_contact"),
        "google" to listOf("gmail_read", "gmail_draft_send", "drive_search", "drive_upload_file", "calendar_list_events", "calendar_create_event"),
        "rides" to listOf("prepare_ride", "get_current_location", "open_maps_directions", "search_maps_place"),
        "clock" to listOf("get_current_time", "set_alarm", "delete_alarm", "set_timer", "set_reminder", "list_reminders"),
        "weather" to listOf("get_weather", "get_current_location"),
        "security" to listOf(
            "check_scam_risk", "scan_phishing_url", "check_domain_osint", "check_app_integrity",
            "check_trust_score", "ask_forensic_copilot", "run_red_team_check",
            "analyze_scam_message", "get_predicted_risks", "run_threat_hunt",
            "explain_last_decision", "lockdown_mode"
        ),
        "research" to listOf("tavily_search", "research_and_create_document", "save_research_note", "search_memory"),
        "memory" to listOf("remember_fact", "search_memory", "get_recent_conversation", "save_note", "list_notes")
    )

    private val coreAlwaysTools = listOf("get_current_time", "search_memory", "run_swarm")

    /**
     * Compact 25-tool hands-free subset for Gemini Live sessions when Smart Driving Mode is active.
     * Cuts initial setup declaration payload by ~78% and blocks screen-control/document noise while driving.
     */
    val DRIVING_SAFE_TOOLS: Set<String> = setOf(
        "get_current_time",
        "get_weather",
        "get_device_status",
        "control_music",
        "set_volume",
        "set_driving_mode",
        "lock_phone",
        "arm_sentry_guard",
        "disarm_sentry_guard",
        "sentry_status",
        "prepare_ride",
        "get_current_location",
        "open_maps_directions",
        "search_maps_place",
        "reply_whatsapp_quick",
        "summarize_whatsapp_unread",
        "send_whatsapp_message",
        "call_contact",
        "lookup_contact",
        "get_notifications",
        "set_reminder",
        "set_alarm",
        "set_timer",
        "remember_fact",
        "get_daily_digest"
    )

    /**
     * Curated everyday subset for Normal-Mode Gemini Live sessions.
     * Preserves payload diet while exposing major voice, Cyber Brain, and Sovereign defense flows.
     */
    val CORE_LIVE_TOOLS: Set<String> = DRIVING_SAFE_TOOLS + setOf(
        "run_agentic_goal",
        "run_swarm",
        "gmail_read",
        "gmail_draft_send",
        "drive_search",
        "drive_upload_file",
        "calendar_list_events",
        "calendar_create_event",
        "find_local_file",
        "open_local_item",
        "find_and_send_whatsapp",
        "send_whatsapp_document",
        "tavily_search",
        "research_and_create_document",
        "create_document",
        "delete_alarm",
        "snooze_alarm",
        "dismiss_alarm",
        "list_reminders",
        "cancel_reminder",
        "search_memory",
        "forget_fact",
        "get_recent_conversation",
        "save_note",
        "list_notes",
        "add_task",
        "list_tasks",
        "complete_task",
        "send_sms",
        "set_flashlight",
        "open_app",
        "open_url",
        "play_youtube",
        "scan_phishing_url",
        "check_scam_risk",
        "check_trust_score",
        "ask_forensic_copilot",
        "run_red_team_check",
        "analyze_scam_message",
        "get_predicted_risks",
        "run_threat_hunt",
        "explain_last_decision",
        "lockdown_mode",
        "see_camera",
        "inspect_screen",
        "see_screen",
        "tap",
        "type_text",
        "scroll",
        "press_key",
        "wait",
        "task_done",
        "get_active_context_mode"
    )

    /**
     * Selects up to [maxTools] (clamped 3..6) most relevant tools for [prompt].
     * If [availableTools] is non-empty, restricts output strictly to tools present in it.
     */
    fun prune(prompt: String, availableTools: List<String> = emptyList(), maxTools: Int = 6): List<String> {
        val cap = maxTools.coerceIn(3, 6)
        val lower = prompt.lowercase(Locale.US)
        val picked = linkedSetOf<String>()

        fun addDomain(key: String) {
            domainTools[key].orEmpty().forEach { t ->
                if (picked.size < cap) picked.add(t)
            }
        }

        if (lower.contains("spotify") || lower.contains("music") || lower.contains("song") || lower.contains("gaana") || lower.contains("volume")) addDomain("media")
        if (lower.contains("lock") || lower.contains("lockdown")) addDomain("lock")
        if (lower.contains("sentry") || lower.contains("dhyaan") || lower.contains("guard") || lower.contains("chhuye") || lower.contains("sambhal")) addDomain("sentry")
        if (lower.contains("plan") || lower.contains("multi") || lower.contains("aur") || lower.contains("phir") || lower.contains("then")) addDomain("agentic")
        if (lower.contains("pdf") || lower.contains("file") || lower.contains("resume") || lower.contains("folder") || lower.contains("doc")) addDomain("files")
        if (lower.contains("whatsapp") || lower.contains("msg") || lower.contains("message")) addDomain("whatsapp")
        if (lower.contains("gmail") || lower.contains("mail") || lower.contains("drive") || lower.contains("calendar")) addDomain("google")
        if (lower.contains("uber") || lower.contains("ola") || lower.contains("rapido") || lower.contains("ride")) addDomain("rides")
        if (lower.contains("alarm") || lower.contains("timer") || lower.contains("remind") || lower.contains("time") || lower.contains("baje")) addDomain("clock")
        if (lower.contains("weather") || lower.contains("mausam") || lower.contains("rain") || lower.contains("aqi")) addDomain("weather")
        if (lower.contains("scam") || lower.contains("phish") || lower.contains("link") || lower.contains("osint") || lower.contains("hack")) addDomain("security")
        if (lower.contains("search") || lower.contains("news") || lower.contains("stock") || lower.contains("research")) addDomain("research")
        if (lower.contains("yaad") || lower.contains("remember") || lower.contains("note") || lower.contains("pehle")) addDomain("memory")

        coreAlwaysTools.forEach { t ->
            if (picked.size < cap) picked.add(t)
        }

        val filtered = if (availableTools.isNotEmpty()) {
            val allowed = availableTools.toSet()
            picked.filter { it in allowed }.ifEmpty { availableTools.take(cap) }
        } else picked.toList()

        return filtered.take(cap)
    }
}

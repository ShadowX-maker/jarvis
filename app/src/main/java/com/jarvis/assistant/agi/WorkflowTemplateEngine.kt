package com.jarvis.assistant.agi

import java.util.Locale

/**
 * #5 Deep Cross-App Workflow Templates (One-Command Multi-Step Chains).
 * Builds clean, deterministic natural-language goals executed by AutonomousLoopController
 * with confirmation gates enforced before any external send/booking action.
 */
object WorkflowTemplateEngine {

    data class WorkflowTemplate(
        val id: String,
        val title: String,
        val subtitle: String,
        val requiredParam: String? = null
    )

    val templates: List<WorkflowTemplate> = listOf(
        WorkflowTemplate(
            id = "morning_command",
            title = "Morning Command",
            subtitle = "Weather + Calendar + Urgent Emails + Triage Briefing + Top Tasks"
        ),
        WorkflowTemplate(
            id = "college_focus",
            title = "College / Work Mode",
            subtitle = "Mute media + Focus Mode + Next Calendar Event check"
        ),
        WorkflowTemplate(
            id = "research_to_whatsapp",
            title = "Research → PDF → WhatsApp",
            subtitle = "Web research, create formatted PDF, confirm before WhatsApp send",
            requiredParam = "topic"
        ),
        WorkflowTemplate(
            id = "meeting_prep",
            title = "Meeting Prep",
            subtitle = "Upcoming calendar event + related Gmail + Drive docs + Notes",
            requiredParam = "person_or_topic"
        )
    )

    fun resolveTemplate(templateIdRaw: String, param: String = ""): Pair<WorkflowTemplate, String>? {
        val key = templateIdRaw.lowercase(Locale.US).trim().replace(" ", "_").replace("-", "_")
        val template = templates.firstOrNull { it.id == key || it.title.lowercase(Locale.US).replace(" ", "_") == key }
            ?: templates.firstOrNull { key.contains(it.id.substringBefore("_")) }
            ?: return null

        val safeParam = param.trim().ifBlank { "today's priority" }
        val goal = when (template.id) {
            "morning_command" ->
                "Check today's weather, list today's calendar events, read unread urgent emails, get notification triage briefing, and list pending tasks."
            "college_focus" ->
                "Lower media volume, start focus mode for 45 minutes, and check next calendar event."
            "research_to_whatsapp" ->
                "Research '$safeParam', create a concise PDF summary report, and prepare a WhatsApp document draft for Boss confirmation."
            "meeting_prep" ->
                "Check calendar events for '$safeParam', search related Gmail messages, search Drive files, and search local RAG notes."
            else -> return null
        }
        return template to goal
    }
}

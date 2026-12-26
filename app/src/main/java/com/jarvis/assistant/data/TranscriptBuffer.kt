package com.jarvis.assistant.data

import java.util.ArrayDeque

/**
 * Thread-safe, strictly in-memory conversation transcript buffer.
 * Merges streaming partial chunks into the active turn so the UI stays clean and readable.
 * Never persisted to disk.
 */
class TranscriptBuffer(private val maxEntries: Int = MAX_DEFAULT_ENTRIES) {

    enum class Speaker {
        USER,
        JARVIS
    }

    data class TranscriptEntry(
        val id: Long,
        val speaker: Speaker,
        val text: String,
        val timestampMs: Long
    )

    private val entries = ArrayDeque<TranscriptEntry>(maxEntries)
    private var nextId = 1L
    private var turnOpen = false

    @Synchronized
    fun appendChunk(speaker: Speaker, rawChunk: String): List<TranscriptEntry> {
        val chunk = rawChunk.replace('\n', ' ')
        if (chunk.isBlank()) return snapshot()

        val last = entries.peekFirst()
        if (turnOpen && last != null && last.speaker == speaker) {
            val merged = mergeText(last.text, chunk).take(MAX_ENTRY_CHARS)
            entries.removeFirst()
            entries.addFirst(last.copy(text = merged, timestampMs = System.currentTimeMillis()))
        } else {
            val clean = chunk.trim().take(MAX_ENTRY_CHARS)
            if (clean.isEmpty()) return snapshot()
            while (entries.size >= maxEntries) {
                entries.removeLast()
            }
            entries.addFirst(
                TranscriptEntry(
                    id = nextId++,
                    speaker = speaker,
                    text = clean,
                    timestampMs = System.currentTimeMillis()
                )
            )
            turnOpen = true
        }
        return snapshot()
    }

    @Synchronized
    fun closeTurn() {
        turnOpen = false
    }

    @Synchronized
    fun clear(): List<TranscriptEntry> {
        entries.clear()
        turnOpen = false
        return emptyList()
    }

    @Synchronized
    fun snapshot(): List<TranscriptEntry> = entries.toList()

    private fun mergeText(existing: String, incoming: String): String {
        val trimmedIncoming = incoming.trim()
        if (trimmedIncoming.isEmpty()) return existing
        // Some Gemini Live frames emit cumulative text; others emit incremental deltas.
        if (trimmedIncoming.startsWith(existing)) return trimmedIncoming
        if (existing.endsWith(trimmedIncoming)) return existing
        val needsSpace = existing.isNotEmpty() &&
            !existing.endsWith(" ") &&
            !trimmedIncoming.startsWith(".") &&
            !trimmedIncoming.startsWith(",") &&
            !trimmedIncoming.startsWith("?") &&
            !trimmedIncoming.startsWith("!") &&
            !trimmedIncoming.startsWith("'")
        return if (needsSpace) "$existing $trimmedIncoming" else "$existing$trimmedIncoming"
    }

    companion object {
        private const val MAX_DEFAULT_ENTRIES = 60
        private const val MAX_ENTRY_CHARS = 500

        fun formatToolLabel(toolName: String): String {
            return when (toolName) {
                "inspect_screen" -> "reading screen"
                "see_screen" -> "seeing screen"
                "tap" -> "tapping"
                "type_text" -> "typing"
                "scroll" -> "scrolling"
                "press_key" -> "pressing key"
                "wait" -> "waiting"
                "open_app" -> "opening app"
                "open_url" -> "opening link"
                "media_control" -> "media control"
                "set_volume" -> "adjusting volume"
                "set_flashlight" -> "toggling flashlight"
                "set_alarm" -> "setting alarm"
                "delete_alarm" -> "deleting alarm"
                "snooze_alarm" -> "snoozing alarm"
                "dismiss_alarm" -> "dismissing alarm"
                "get_current_time" -> "checking live time"
                "set_timer" -> "starting timer"
                "open_maps_directions" -> "opening maps directions"
                "get_current_location" -> "checking live location"
                "search_maps_place" -> "searching maps"
                "call_contact" -> "calling contact"
                "set_voice" -> "switching voice"
                "get_device_status" -> "checking phone status"
                "open_settings_panel" -> "opening settings"
                "send_whatsapp_message" -> "opening whatsapp"
                "send_sms" -> "opening sms"
                "play_youtube" -> "opening youtube"
                "get_weather" -> "checking weather"
                "remember_fact" -> "saving memory"
                "forget_fact" -> "updating memory"
                "save_note" -> "saving note"
                "list_notes" -> "reading notes"
                "delete_note" -> "deleting note"
                "get_notifications" -> "reading notifications"
                "set_reminder" -> "setting reminder"
                "list_reminders" -> "checking reminders"
                "cancel_reminder" -> "cancelling reminder"
                "run_routine" -> "running routine"
                "save_skill" -> "saving skill"
                "list_skills" -> "listing skills"
                "run_skill" -> "running skill"
                "delete_skill" -> "deleting skill"
                "search_memory" -> "searching memory"
                "get_recent_conversation" -> "checking recent chat"
                "get_style_profile" -> "reading style profile"
                "set_style_preference" -> "updating style profile"
                "get_daily_digest" -> "building daily digest"
                "add_task" -> "adding task"
                "list_tasks" -> "checking tasks"
                "complete_task" -> "completing task"
                "delete_task" -> "removing task"
                "plan_goal" -> "planning goal"
                "schedule_skill" -> "scheduling skill"
                "list_skill_schedules" -> "checking schedules"
                "cancel_skill_schedule" -> "cancelling schedule"
                "get_calendar_events" -> "checking calendar"
                "search_files" -> "searching files"
                "get_clipboard_text" -> "reading clipboard"
                "lookup_contact" -> "looking up contact"
                "set_contact_alias" -> "saving alias"
                "list_contact_aliases" -> "listing aliases"
                "delete_contact_alias" -> "removing alias"
                "set_vip_contact" -> "adding vip caller"
                "remove_vip_contact" -> "removing vip caller"
                "list_vip_contacts" -> "listing vip callers"
                "get_call_log" -> "checking call log"
                "whatsapp_call" -> "whatsapp call"
                "see_camera" -> "capturing camera"
                "schedule_callback" -> "scheduling callback"
                "save_mode" -> "saving mode"
                "list_modes" -> "listing modes"
                "activate_mode" -> "switching mode"
                "delete_mode" -> "deleting mode"
                "start_focus_mode" -> "starting focus"
                "stop_focus_mode" -> "stopping focus"
                "check_focus_status" -> "checking focus"
                "run_diagnostics" -> "running diagnostics"
                "capture_brain_dump" -> "organizing brain dump"
                "save_research_note" -> "saving research sheet"
                "set_driving_mode" -> "toggling driving mode"
                "check_scam_risk" -> "scanning for scam risk"
                "tavily_search" -> "searching tavily"
                "task_done" -> "finishing"
                else -> toolName.replace('_', ' ')
            }
        }
    }
}

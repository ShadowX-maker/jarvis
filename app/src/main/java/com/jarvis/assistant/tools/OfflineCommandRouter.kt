package com.jarvis.assistant.tools

import com.google.gson.JsonObject
import java.util.Locale

/**
 * Deterministic local command parser used when offline or when the Gemini API quota is exhausted.
 * Never auto-sends messages or places calls.
 */
object OfflineCommandRouter {

    data class LocalAction(
        val tool: String,
        val args: JsonObject
    )

    fun parse(rawInput: String): LocalAction? {
        val text = rawInput.trim().lowercase(Locale.US).replace(Regex("""\s+"""), " ")
        if (text.isEmpty()) return null

        // Flashlight / torch
        if (text.contains("flashlight") || text.contains("torch")) {
            val turnOn = text.contains(" on") || text.contains("chalu") || text.contains("start") || text.contains("jala")
            val turnOff = text.contains(" off") || text.contains("band") || text.contains("stop")
            if (turnOn && !turnOff) {
                return LocalAction("set_flashlight", JsonObject().apply { addProperty("on", true) })
            }
            if (turnOff) {
                return LocalAction("set_flashlight", JsonObject().apply { addProperty("on", false) })
            }
        }

        // Mute / unmute / volume %
        if (text == "mute" || text == "silent" || text == "mute volume") {
            return LocalAction("set_volume", JsonObject().apply { addProperty("direction", "mute") })
        }
        if (text == "unmute" || text == "unmute volume") {
            return LocalAction("set_volume", JsonObject().apply { addProperty("direction", "unmute") })
        }
        Regex("""volume\s+(?:to\s+)?(\d{1,3})""").find(text)?.let { match ->
            val pct = match.groupValues[1].toIntOrNull()?.coerceIn(0, 100)
            if (pct != null) {
                return LocalAction("set_volume", JsonObject().apply { addProperty("percent", pct) })
            }
        }
        if (text.contains("volume up") || text.contains("louder")) {
            return LocalAction("set_volume", JsonObject().apply { addProperty("direction", "up") })
        }
        if (text.contains("volume down") || text.contains("quieter")) {
            return LocalAction("set_volume", JsonObject().apply { addProperty("direction", "down") })
        }

        // Device status / battery
        if (text.contains("battery") || text.contains("device status") || text.contains("phone status")) {
            return LocalAction("get_device_status", JsonObject())
        }

        // Timer
        Regex("""timer\s+(?:for\s+)?(\d{1,3})\s*(min|minute|minutes|sec|second|seconds|m|s)\b""").find(text)?.let { m ->
            val qty = m.groupValues[1].toIntOrNull()
            val unit = m.groupValues[2]
            if (qty != null && qty > 0) {
                val secs = if (unit.startsWith("m")) qty * 60 else qty
                return LocalAction("set_timer", JsonObject().apply { addProperty("seconds", secs) })
            }
        }

        // Routines
        if (text.contains("morning mode") || text.contains("morning briefing") || text == "morning") {
            return LocalAction("run_routine", JsonObject().apply { addProperty("routine", "morning_briefing") })
        }
        if (text.contains("study mode") || text == "study") {
            return LocalAction("run_routine", JsonObject().apply { addProperty("routine", "study_mode") })
        }
        if (text.contains("night mode") || text == "night") {
            return LocalAction("run_routine", JsonObject().apply { addProperty("routine", "night_mode") })
        }

        // Tasks / digest
        if (text == "tasks" || text == "list tasks" || text == "my tasks") {
            return LocalAction("list_tasks", JsonObject().apply { addProperty("include_done", false) })
        }
        if (text == "digest" || text == "daily digest" || text == "summary") {
            return LocalAction("get_daily_digest", JsonObject())
        }

        // Saved custom skill shortcut
        Regex("""^(?:run|start)\s+skill\s+(.+)$""").find(text)?.let { m ->
            val name = m.groupValues[1].trim()
            if (name.isNotEmpty()) {
                return LocalAction("run_skill", JsonObject().apply { addProperty("name", name) })
            }
        }

        // Open app
        Regex("""^open\s+(.+)$""").find(text)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty()) {
                return LocalAction("open_app", JsonObject().apply { addProperty("app_name", target) })
            }
        }

        return null
    }
}

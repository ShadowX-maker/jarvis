package com.jarvis.assistant.data

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.tools.BlockedApps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Local JSON-backed store for user-taught custom skills ("macros").
 * Enforces a strict safe-tool allowlist and blocks sensitive apps/actions.
 */
class JarvisSkillStore(context: Context) {

    data class SkillStep(
        val tool: String,
        val argsJson: String
    ) {
        fun parsedArgs(): JsonObject = runCatching {
            JsonParser.parseString(argsJson).asJsonObject
        }.getOrElse { JsonObject() }
    }

    data class SkillEntry(
        val name: String,
        val description: String,
        val steps: List<SkillStep>,
        val createdAtMs: Long
    )

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _skillsFlow = MutableStateFlow(loadSkills())
    val skillsFlow: StateFlow<List<SkillEntry>> = _skillsFlow.asStateFlow()

    @Synchronized
    fun getSkills(): List<SkillEntry> = _skillsFlow.value

    @Synchronized
    fun findSkill(rawName: String): SkillEntry? {
        val target = normalizeName(rawName)
        if (target.isEmpty()) return null
        return _skillsFlow.value.firstOrNull { normalizeName(it.name) == target }
            ?: _skillsFlow.value.firstOrNull { normalizeName(it.name).contains(target) }
    }

    @Synchronized
    fun saveSkill(
        rawName: String,
        rawDescription: String,
        steps: List<SkillStep>
    ): Result<SkillEntry> {
        val name = rawName.trim()
        val normalized = normalizeName(name)
        if (normalized.isEmpty()) {
            return Result.failure(IllegalArgumentException("Skill name is required."))
        }
        if (steps.isEmpty()) {
            return Result.failure(IllegalArgumentException("A skill needs at least 1 step."))
        }
        if (steps.size > MAX_STEPS_PER_SKILL) {
            return Result.failure(IllegalArgumentException("A skill can have at most $MAX_STEPS_PER_SKILL steps."))
        }
        for (step in steps) {
            val validationError = validateStep(step)
            if (validationError != null) {
                return Result.failure(IllegalArgumentException(validationError))
            }
        }

        val current = _skillsFlow.value.filterNot { normalizeName(it.name) == normalized }.toMutableList()
        if (current.size >= MAX_SKILLS) {
            return Result.failure(IllegalStateException("Maximum $MAX_SKILLS custom skills reached. Delete one first."))
        }

        val entry = SkillEntry(
            name = name.take(40),
            description = rawDescription.trim().take(120),
            steps = steps,
            createdAtMs = System.currentTimeMillis()
        )
        current.add(0, entry)
        saveSkills(current)
        _skillsFlow.value = current
        return Result.success(entry)
    }

    @Synchronized
    fun deleteSkill(rawName: String): Boolean {
        val target = normalizeName(rawName)
        if (target.isEmpty()) return false
        val current = _skillsFlow.value
        val kept = current.filterNot { normalizeName(it.name) == target }
        if (kept.size == current.size) return false
        saveSkills(kept)
        _skillsFlow.value = kept
        return true
    }

    @Synchronized
    fun clearAll() {
        prefs.edit().remove(KEY_SKILLS).apply()
        _skillsFlow.value = emptyList()
    }

    private fun loadSkills(): List<SkillEntry> {
        val raw = prefs.getString(KEY_SKILLS, null) ?: return emptyList()
        return runCatching {
            val arr = JsonParser.parseString(raw).asJsonArray
            arr.mapNotNull { el ->
                runCatching {
                    val obj = el.asJsonObject
                    val stepsArr = obj.getAsJsonArray("steps") ?: JsonArray()
                    val steps = stepsArr.mapNotNull { s ->
                        runCatching {
                            val so = s.asJsonObject
                            SkillStep(
                                tool = so.get("tool").asString,
                                argsJson = so.get("argsJson")?.asString ?: "{}"
                            )
                        }.getOrNull()
                    }
                    SkillEntry(
                        name = obj.get("name").asString,
                        description = obj.get("description")?.asString.orEmpty(),
                        steps = steps,
                        createdAtMs = obj.get("createdAtMs")?.asLong ?: 0L
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun saveSkills(skills: List<SkillEntry>) {
        val arr = JsonArray()
        for (skill in skills) {
            val stepsArr = JsonArray()
            for (step in skill.steps) {
                stepsArr.add(
                    JsonObject().apply {
                        addProperty("tool", step.tool)
                        addProperty("argsJson", step.argsJson)
                    }
                )
            }
            arr.add(
                JsonObject().apply {
                    addProperty("name", skill.name)
                    addProperty("description", skill.description)
                    addProperty("createdAtMs", skill.createdAtMs)
                    add("steps", stepsArr)
                }
            )
        }
        prefs.edit().putString(KEY_SKILLS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_skills"
        private const val KEY_SKILLS = "skills_json"
        private const val MAX_SKILLS = 30
        private const val MAX_STEPS_PER_SKILL = 8

        /**
         * Strict safe allowlist: never permits auto-sending, calling, deleting,
         * tapping/typing UI elements, or recursive skill execution inside saved macros.
         */
        val ALLOWED_TOOLS: Set<String> = setOf(
            "set_volume",
            "set_flashlight",
            "open_settings_panel",
            "set_timer",
            "set_alarm",
            "open_app",
            "open_url",
            "play_youtube",
            "media_control",
            "get_device_status",
            "get_weather",
            "list_notes",
            "list_reminders",
            "get_notifications"
        )

        internal fun normalizeName(raw: String): String {
            return raw.trim()
                .lowercase(Locale.US)
                .replace(Regex("""\s+"""), " ")
        }

        internal fun validateStep(step: SkillStep): String? {
            val tool = step.tool.trim()
            if (tool !in ALLOWED_TOOLS) {
                return "Tool '$tool' is not allowed inside a reusable skill for safety."
            }
            val args = runCatching {
                JsonParser.parseString(step.argsJson).asJsonObject
            }.getOrNull() ?: return "Invalid args JSON for tool '$tool'."

            if (tool == "open_app") {
                val appName = args.get("app_name")?.asString.orEmpty()
                if (BlockedApps.isBlockedAppOrPackage(null, appName)) {
                    return "Blocked financial or password app cannot be added to a skill."
                }
            }
            if (BlockedApps.isSensitiveTextInput(false, "", step.argsJson)) {
                return "Sensitive card number cannot be stored in a skill."
            }
            return null
        }
    }
}

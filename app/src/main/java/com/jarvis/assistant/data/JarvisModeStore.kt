package com.jarvis.assistant.data

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Local JSON-backed store for Place / Wi-Fi Modes (Home, College, Gym, Work, etc.).
 * Each mode can link an optional Wi-Fi SSID label, a saved custom skill, and Focus Mode.
 */
class JarvisModeStore(context: Context) {

    data class ModeProfile(
        val name: String,
        val wifiSsid: String = "",
        val skillName: String = "",
        val focusEnabled: Boolean = false
    )

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _modesFlow = MutableStateFlow(loadModes())
    val modesFlow: StateFlow<List<ModeProfile>> = _modesFlow.asStateFlow()

    private val _activeModeFlow = MutableStateFlow(prefs.getString(KEY_ACTIVE_MODE, "").orEmpty())
    val activeModeFlow: StateFlow<String> = _activeModeFlow.asStateFlow()

    @Synchronized
    fun getModes(): List<ModeProfile> = _modesFlow.value

    @Synchronized
    fun getActiveMode(): String = _activeModeFlow.value

    @Synchronized
    fun setActiveMode(rawName: String) {
        val clean = rawName.trim()
        prefs.edit().putString(KEY_ACTIVE_MODE, clean).apply()
        _activeModeFlow.value = clean
    }

    @Synchronized
    fun saveMode(
        rawName: String,
        rawWifiSsid: String = "",
        rawSkillName: String = "",
        focusEnabled: Boolean = false
    ): Result<ModeProfile> {
        val name = rawName.trim()
        if (name.isEmpty()) {
            return Result.failure(IllegalArgumentException("Mode name is required (e.g. Home, College, Gym, Work)."))
        }
        val cleanSsid = rawWifiSsid.trim().removeSurrounding("\"")
        val cleanSkill = rawSkillName.trim()
        val norm = normalize(name)
        val current = _modesFlow.value.filterNot { normalize(it.name) == norm }.toMutableList()
        if (current.size >= MAX_MODES) {
            return Result.failure(IllegalStateException("Maximum $MAX_MODES modes reached."))
        }
        val entry = ModeProfile(
            name = name.take(40),
            wifiSsid = cleanSsid.take(64),
            skillName = cleanSkill.take(60),
            focusEnabled = focusEnabled
        )
        current.add(0, entry)
        saveModes(current)
        _modesFlow.value = current
        return Result.success(entry)
    }

    @Synchronized
    fun findMode(rawName: String): ModeProfile? {
        val norm = normalize(rawName)
        if (norm.isEmpty()) return null
        return _modesFlow.value.firstOrNull { normalize(it.name) == norm }
            ?: _modesFlow.value.firstOrNull { normalize(it.name).contains(norm) }
    }

    @Synchronized
    fun findByWifiSsid(currentSsid: String): ModeProfile? {
        return _modesFlow.value.firstOrNull { matchesSsid(it.wifiSsid, currentSsid) }
    }

    @Synchronized
    fun deleteMode(rawName: String): Boolean {
        val norm = normalize(rawName)
        if (norm.isEmpty()) return false
        val current = _modesFlow.value
        val kept = current.filterNot { normalize(it.name) == norm }
        if (kept.size == current.size) return false
        saveModes(kept)
        _modesFlow.value = kept
        if (normalize(_activeModeFlow.value) == norm) {
            setActiveMode("")
        }
        return true
    }

    private fun loadModes(): List<ModeProfile> {
        val raw = prefs.getString(KEY_MODES_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JsonParser.parseString(raw).asJsonArray
            arr.mapNotNull { el ->
                runCatching {
                    val obj = el.asJsonObject
                    ModeProfile(
                        name = obj.get("name").asString.trim(),
                        wifiSsid = obj.get("wifiSsid")?.asString.orEmpty(),
                        skillName = obj.get("skillName")?.asString.orEmpty(),
                        focusEnabled = obj.get("focusEnabled")?.asBoolean ?: false
                    )
                }.getOrNull()?.takeIf { it.name.isNotEmpty() }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveModes(list: List<ModeProfile>) {
        val arr = JsonArray()
        for (m in list) {
            arr.add(
                JsonObject().apply {
                    addProperty("name", m.name)
                    addProperty("wifiSsid", m.wifiSsid)
                    addProperty("skillName", m.skillName)
                    addProperty("focusEnabled", m.focusEnabled)
                }
            )
        }
        prefs.edit().putString(KEY_MODES_JSON, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "jarvis_modes"
        private const val KEY_MODES_JSON = "modes_json"
        private const val KEY_ACTIVE_MODE = "active_mode"
        private const val MAX_MODES = 20

        internal fun normalize(raw: String): String {
            return raw.trim().lowercase(Locale.US).replace(Regex("""\s+"""), " ")
        }

        internal fun matchesSsid(configured: String, current: String): Boolean {
            val a = configured.trim().removeSurrounding("\"").lowercase(Locale.US)
            val b = current.trim().removeSurrounding("\"").lowercase(Locale.US)
            if (a.isEmpty() || b.isEmpty() || b == "<unknown ssid>") return false
            return a == b
        }
    }
}

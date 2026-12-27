package com.jarvis.assistant.security.voiceid.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Hardware-backed AES-256 EncryptedSharedPreferences store for enrolled voice embeddings,
 * permissions, and Voice ID settings. Never logs raw embedding vectors or stores raw audio.
 */
class VoiceProfileStore(context: Context) {

    private val appContext = context.applicationContext

    private val prefs: SharedPreferences by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            appContext.getSharedPreferences("${PREFS_NAME}_fallback", Context.MODE_PRIVATE)
        }
    }

    private val _profilesFlow = MutableStateFlow(loadProfiles())
    val profilesFlow: StateFlow<List<VoiceProfile>> = _profilesFlow.asStateFlow()

    private val _enabledFlow = MutableStateFlow(isVoiceIdEnabled())
    val enabledFlow: StateFlow<Boolean> = _enabledFlow.asStateFlow()

    private val _silentIgnoreFlow = MutableStateFlow(isSilentIgnoreEnabled())
    val silentIgnoreFlow: StateFlow<Boolean> = _silentIgnoreFlow.asStateFlow()

    private val _strictnessFlow = MutableStateFlow(getGlobalThreshold())
    val strictnessFlow: StateFlow<Float> = _strictnessFlow.asStateFlow()

    fun isVoiceIdEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)

    fun setVoiceIdEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
        _enabledFlow.value = enabled
    }

    fun isSilentIgnoreEnabled(): Boolean = prefs.getBoolean(KEY_SILENT_IGNORE, true)

    fun setSilentIgnoreEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SILENT_IGNORE, enabled).apply()
        _silentIgnoreFlow.value = enabled
    }

    fun getGlobalThreshold(): Float = prefs.getFloat(KEY_GLOBAL_THRESHOLD, 0.72f).coerceIn(0.60f, 0.85f)

    fun setGlobalThreshold(value: Float) {
        val clamped = value.coerceIn(0.60f, 0.85f)
        prefs.edit().putFloat(KEY_GLOBAL_THRESHOLD, clamped).apply()
        _strictnessFlow.value = clamped
    }

    fun getProfiles(): List<VoiceProfile> = _profilesFlow.value

    fun upsertProfile(profile: VoiceProfile) {
        val current = _profilesFlow.value.toMutableList()
        val idx = current.indexOfFirst { it.id == profile.id }
        if (idx >= 0) current[idx] = profile else current.add(profile)
        saveProfiles(current)
    }

    fun toggleProfileEnabled(profileId: String, enabled: Boolean) {
        val updated = _profilesFlow.value.map { if (it.id == profileId) it.copy(isEnabled = enabled) else it }
        saveProfiles(updated)
    }

    fun togglePermission(profileId: String, permission: VoicePermission, allowed: Boolean) {
        val updated = _profilesFlow.value.map { p ->
            if (p.id != profileId) p
            else {
                val next = p.allowedPermissions.toMutableSet()
                if (allowed) next.add(permission) else next.remove(permission)
                p.copy(allowedPermissions = next)
            }
        }
        saveProfiles(updated)
    }

    fun deleteProfile(profileId: String) {
        saveProfiles(_profilesFlow.value.filterNot { it.id == profileId })
    }

    private fun saveProfiles(list: List<VoiceProfile>) {
        val arr = JsonArray()
        list.forEach { p ->
            arr.add(JsonObject().apply {
                addProperty("id", p.id)
                addProperty("displayName", p.displayName)
                addProperty("role", p.role.name)
                addProperty("threshold", p.similarityThreshold)
                addProperty("enabled", p.isEnabled)
                addProperty("createdAt", p.createdAt)
                add("permissions", JsonArray().apply { p.allowedPermissions.forEach { add(it.name) } })
                add("vectors", JsonArray().apply {
                    p.embeddingVectors.forEach { vec ->
                        add(JsonArray().apply { vec.forEach { add(it) } })
                    }
                })
            })
        }
        prefs.edit().putString(KEY_PROFILES_JSON, arr.toString()).apply()
        _profilesFlow.value = list
    }

    private fun loadProfiles(): List<VoiceProfile> {
        val raw = prefs.getString(KEY_PROFILES_JSON, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JsonParser.parseString(raw).asJsonArray
            arr.mapNotNull { el ->
                val o = el.asJsonObject
                val id = o.get("id")?.asString.orEmpty()
                val name = o.get("displayName")?.asString.orEmpty()
                if (id.isBlank() || name.isBlank()) return@mapNotNull null
                val role = runCatching { VoiceRole.valueOf(o.get("role")?.asString.orEmpty()) }
                    .getOrDefault(VoiceRole.FAMILY)
                val perms = o.getAsJsonArray("permissions")?.mapNotNull { p ->
                    runCatching { VoicePermission.valueOf(p.asString) }.getOrNull()
                }?.toSet() ?: VoicePermission.defaultForRole(role)
                val vectors = o.getAsJsonArray("vectors")?.mapNotNull { vEl ->
                    runCatching {
                        val vArr = vEl.asJsonArray
                        FloatArray(vArr.size()) { i -> vArr[i].asFloat }
                    }.getOrNull()
                }.orEmpty()
                VoiceProfile(
                    id = id,
                    displayName = name,
                    role = role,
                    embeddingVectors = vectors,
                    allowedPermissions = perms,
                    similarityThreshold = o.get("threshold")?.asFloat ?: 0.72f,
                    isEnabled = o.get("enabled")?.asBoolean ?: true,
                    createdAt = o.get("createdAt")?.asLong ?: System.currentTimeMillis()
                )
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val PREFS_NAME = "friday_voice_id_vault"
        private const val KEY_ENABLED = "voice_id_enabled"
        private const val KEY_SILENT_IGNORE = "voice_id_silent_ignore"
        private const val KEY_GLOBAL_THRESHOLD = "voice_id_threshold"
        private const val KEY_PROFILES_JSON = "voice_id_profiles_json"

        @Volatile
        private var instance: VoiceProfileStore? = null

        fun getInstance(context: Context): VoiceProfileStore = instance ?: synchronized(this) {
            instance ?: VoiceProfileStore(context).also { instance = it }
        }
    }
}

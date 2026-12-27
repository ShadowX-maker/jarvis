package com.jarvis.assistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages user settings and stores the Gemini API key exclusively in EncryptedSharedPreferences.
 */
class JarvisPreferences(context: Context) {

    private val appContext = context.applicationContext

    private val securePrefs: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            SECURE_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(SETTINGS_PREFS_NAME, Context.MODE_PRIVATE)

    private val _maskedApiKeyFlow = MutableStateFlow(computeMaskedKey())
    val maskedApiKeyFlow: StateFlow<String> = _maskedApiKeyFlow.asStateFlow()

    private val _hasApiKeyFlow = MutableStateFlow(!getApiKey().isNullOrBlank())
    val hasApiKeyFlow: StateFlow<Boolean> = _hasApiKeyFlow.asStateFlow()

    private val _hasGroqApiKeyFlow = MutableStateFlow(!getGroqApiKey().isNullOrBlank())
    val hasGroqApiKeyFlow: StateFlow<Boolean> = _hasGroqApiKeyFlow.asStateFlow()

    private val _hasTavilyApiKeyFlow = MutableStateFlow(!getTavilyApiKey().isNullOrBlank())
    val hasTavilyApiKeyFlow: StateFlow<Boolean> = _hasTavilyApiKeyFlow.asStateFlow()

    private val _voiceFlow = MutableStateFlow(getVoice())
    val voiceFlow: StateFlow<String> = _voiceFlow.asStateFlow()

    private val _wakeWordEnabledFlow = MutableStateFlow(isWakeWordEnabled())
    val wakeWordEnabledFlow: StateFlow<Boolean> = _wakeWordEnabledFlow.asStateFlow()

    private val _isDarkThemeFlow = MutableStateFlow(isDarkTheme())
    val isDarkThemeFlow: StateFlow<Boolean> = _isDarkThemeFlow.asStateFlow()

    private val _userNameFlow = MutableStateFlow(getUserName())
    val userNameFlow: StateFlow<String> = _userNameFlow.asStateFlow()

    private val _languageFlow = MutableStateFlow(getLanguage())
    val languageFlow: StateFlow<String> = _languageFlow.asStateFlow()

    private val _personaFlow = MutableStateFlow(getPersona())
    val personaFlow: StateFlow<String> = _personaFlow.asStateFlow()

    private val _soundFxEnabledFlow = MutableStateFlow(isSoundFxEnabled())
    val soundFxEnabledFlow: StateFlow<Boolean> = _soundFxEnabledFlow.asStateFlow()

    private val _silenceTimeoutSecFlow = MutableStateFlow(getSilenceTimeoutSec())
    val silenceTimeoutSecFlow: StateFlow<Int> = _silenceTimeoutSecFlow.asStateFlow()

    private val _proactiveLowBatteryFlow = MutableStateFlow(isProactiveLowBatteryEnabled())
    val proactiveLowBatteryFlow: StateFlow<Boolean> = _proactiveLowBatteryFlow.asStateFlow()

    private val _proactiveMorningFlow = MutableStateFlow(isProactiveMorningEnabled())
    val proactiveMorningFlow: StateFlow<Boolean> = _proactiveMorningFlow.asStateFlow()

    private val _proactiveUrgentBurstFlow = MutableStateFlow(isProactiveUrgentBurstEnabled())
    val proactiveUrgentBurstFlow: StateFlow<Boolean> = _proactiveUrgentBurstFlow.asStateFlow()

    private val _proactiveQuietHoursFlow = MutableStateFlow(isProactiveQuietHoursEnabled())
    val proactiveQuietHoursFlow: StateFlow<Boolean> = _proactiveQuietHoursFlow.asStateFlow()

    private val _docsFolderUriFlow = MutableStateFlow(getDocsFolderUri())
    val docsFolderUriFlow: StateFlow<String?> = _docsFolderUriFlow.asStateFlow()

    private val _callBriefingEnabledFlow = MutableStateFlow(isCallBriefingEnabled())
    val callBriefingEnabledFlow: StateFlow<Boolean> = _callBriefingEnabledFlow.asStateFlow()

    private val _callAnnounceEnabledFlow = MutableStateFlow(isCallAnnounceEnabled())
    val callAnnounceEnabledFlow: StateFlow<Boolean> = _callAnnounceEnabledFlow.asStateFlow()

    private val _callVoiceAnswerEnabledFlow = MutableStateFlow(isCallVoiceAnswerEnabled())
    val callVoiceAnswerEnabledFlow: StateFlow<Boolean> = _callVoiceAnswerEnabledFlow.asStateFlow()

    private val _commuteModeEnabledFlow = MutableStateFlow(isCommuteModeEnabled())
    val commuteModeEnabledFlow: StateFlow<Boolean> = _commuteModeEnabledFlow.asStateFlow()

    private val _focusActiveFlow = MutableStateFlow(isFocusActive() && getFocusEndMs() > System.currentTimeMillis())
    val focusActiveFlow: StateFlow<Boolean> = _focusActiveFlow.asStateFlow()

    private val _focusLabelFlow = MutableStateFlow(getFocusLabel())
    val focusLabelFlow: StateFlow<String> = _focusLabelFlow.asStateFlow()

    private val _drivingModeEnabledFlow = MutableStateFlow(isDrivingModeEnabled())
    val drivingModeEnabledFlow: StateFlow<Boolean> = _drivingModeEnabledFlow.asStateFlow()

    fun getApiKey(): String? = securePrefs.getString(KEY_API_KEY, null)?.trim()?.ifBlank { null }

    fun setApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        if (cleaned.isEmpty()) {
            clearApiKey()
            return
        }
        securePrefs.edit().putString(KEY_API_KEY, cleaned).apply()
        refreshKeyFlows()
    }

    fun clearApiKey() {
        securePrefs.edit().remove(KEY_API_KEY).apply()
        refreshKeyFlows()
    }

    fun getGroqApiKey(): String? = securePrefs.getString(KEY_GROQ_API_KEY, null)?.trim()?.ifBlank { null }

    fun setGroqApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        if (cleaned.isEmpty()) {
            clearGroqApiKey()
            return
        }
        securePrefs.edit().putString(KEY_GROQ_API_KEY, cleaned).apply()
        _hasGroqApiKeyFlow.value = true
    }

    fun clearGroqApiKey() {
        securePrefs.edit().remove(KEY_GROQ_API_KEY).apply()
        _hasGroqApiKeyFlow.value = false
    }

    fun getTavilyApiKey(): String? = securePrefs.getString(KEY_TAVILY_API_KEY, null)?.trim()?.ifBlank { null }

    fun setTavilyApiKey(rawKey: String) {
        val cleaned = rawKey.trim()
        if (cleaned.isEmpty()) {
            clearTavilyApiKey()
            return
        }
        securePrefs.edit().putString(KEY_TAVILY_API_KEY, cleaned).apply()
        _hasTavilyApiKeyFlow.value = true
    }

    fun clearTavilyApiKey() {
        securePrefs.edit().remove(KEY_TAVILY_API_KEY).apply()
        _hasTavilyApiKeyFlow.value = false
    }

    fun getGeminiLiveModel(): String {
        val saved = prefs.getString(KEY_GEMINI_LIVE_MODEL, JarvisConstants.GEMINI_LIVE_MODEL_AUTO)
        val validIds = JarvisConstants.GEMINI_LIVE_MODELS.map { it.id }
        return if (saved != null && saved in validIds) saved else JarvisConstants.GEMINI_LIVE_MODEL_AUTO
    }

    fun setGeminiLiveModel(modelId: String) {
        val validIds = JarvisConstants.GEMINI_LIVE_MODELS.map { it.id }
        val normalized = if (modelId in validIds) modelId else JarvisConstants.GEMINI_LIVE_MODEL_AUTO
        prefs.edit().putString(KEY_GEMINI_LIVE_MODEL, normalized).apply()
    }

    fun isAutoModelFallbackEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_MODEL_FALLBACK, true)

    fun setAutoModelFallbackEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_MODEL_FALLBACK, enabled).apply()
    }

    fun getVoice(): String {
        val saved = prefs.getString(KEY_VOICE, JarvisConstants.DEFAULT_VOICE)
        return if (saved != null && saved in JarvisConstants.ALL_VOICES) {
            saved
        } else {
            JarvisConstants.DEFAULT_VOICE
        }
    }

    fun setVoice(voiceName: String) {
        if (voiceName !in JarvisConstants.ALL_VOICES) return
        prefs.edit().putString(KEY_VOICE, voiceName).apply()
        _voiceFlow.value = voiceName
    }

    fun isWakeWordEnabled(): Boolean = prefs.getBoolean(KEY_WAKE_WORD, true)

    fun setWakeWordEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WAKE_WORD, enabled).apply()
        _wakeWordEnabledFlow.value = enabled
    }

    fun isDarkTheme(): Boolean = prefs.getBoolean(KEY_DARK_THEME, true)

    fun setDarkTheme(isDark: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_THEME, isDark).apply()
        _isDarkThemeFlow.value = isDark
    }

    fun getUserName(): String = prefs.getString(KEY_USER_NAME, "")?.trim().orEmpty()

    fun setUserName(rawName: String) {
        val cleaned = rawName.trim()
        prefs.edit().putString(KEY_USER_NAME, cleaned).apply()
        _userNameFlow.value = cleaned
    }

    fun getLanguage(): String {
        val saved = prefs.getString(KEY_LANGUAGE, JarvisConstants.DEFAULT_LANGUAGE)?.trim().orEmpty()
        return if (saved in JarvisConstants.SUPPORTED_LANGUAGES) {
            saved
        } else {
            JarvisConstants.DEFAULT_LANGUAGE
        }
    }

    fun setLanguage(language: String) {
        val matched = JarvisConstants.SUPPORTED_LANGUAGES.firstOrNull {
            it.equals(language.trim(), ignoreCase = true)
        } ?: JarvisConstants.DEFAULT_LANGUAGE
        prefs.edit().putString(KEY_LANGUAGE, matched).apply()
        _languageFlow.value = matched
    }

    fun getPersona(): String {
        val saved = prefs.getString(KEY_PERSONA, JarvisConstants.DEFAULT_PERSONA)?.trim().orEmpty()
        return if (saved in JarvisConstants.SUPPORTED_PERSONAS) {
            saved
        } else {
            JarvisConstants.DEFAULT_PERSONA
        }
    }

    fun setPersona(persona: String) {
        val matched = JarvisConstants.SUPPORTED_PERSONAS.firstOrNull {
            it.equals(persona.trim(), ignoreCase = true)
        } ?: JarvisConstants.DEFAULT_PERSONA
        prefs.edit().putString(KEY_PERSONA, matched).apply()
        _personaFlow.value = matched
    }

    fun isSoundFxEnabled(): Boolean = prefs.getBoolean(KEY_SOUND_FX, true)

    fun setSoundFxEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SOUND_FX, enabled).apply()
        _soundFxEnabledFlow.value = enabled
    }

    fun getSilenceTimeoutSec(): Int {
        val saved = prefs.getInt(KEY_SILENCE_TIMEOUT, JarvisConstants.DEFAULT_SILENCE_TIMEOUT_SEC)
        return if (saved in JarvisConstants.SILENCE_TIMEOUT_OPTIONS_SEC) {
            saved
        } else {
            JarvisConstants.DEFAULT_SILENCE_TIMEOUT_SEC
        }
    }

    fun setSilenceTimeoutSec(seconds: Int) {
        val target = if (seconds in JarvisConstants.SILENCE_TIMEOUT_OPTIONS_SEC) {
            seconds
        } else {
            JarvisConstants.DEFAULT_SILENCE_TIMEOUT_SEC
        }
        prefs.edit().putInt(KEY_SILENCE_TIMEOUT, target).apply()
        _silenceTimeoutSecFlow.value = target
    }

    fun isProactiveLowBatteryEnabled(): Boolean = prefs.getBoolean(KEY_PROACTIVE_LOW_BATTERY, false)

    fun setProactiveLowBatteryEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PROACTIVE_LOW_BATTERY, enabled).apply()
        _proactiveLowBatteryFlow.value = enabled
    }

    fun isProactiveMorningEnabled(): Boolean = prefs.getBoolean(KEY_PROACTIVE_MORNING, false)

    fun setProactiveMorningEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PROACTIVE_MORNING, enabled).apply()
        _proactiveMorningFlow.value = enabled
    }

    fun isProactiveUrgentBurstEnabled(): Boolean = prefs.getBoolean(KEY_PROACTIVE_URGENT_BURST, false)

    fun setProactiveUrgentBurstEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PROACTIVE_URGENT_BURST, enabled).apply()
        _proactiveUrgentBurstFlow.value = enabled
    }

    fun isProactiveQuietHoursEnabled(): Boolean = prefs.getBoolean(KEY_PROACTIVE_QUIET_HOURS, true)

    fun setProactiveQuietHoursEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PROACTIVE_QUIET_HOURS, enabled).apply()
        _proactiveQuietHoursFlow.value = enabled
    }

    fun getDocsFolderUri(): String? = prefs.getString(KEY_DOCS_FOLDER_URI, null)?.trim()?.ifBlank { null }

    fun setDocsFolderUri(uri: String?) {
        val cleaned = uri?.trim()?.ifBlank { null }
        if (cleaned == null) {
            prefs.edit().remove(KEY_DOCS_FOLDER_URI).apply()
        } else {
            prefs.edit().putString(KEY_DOCS_FOLDER_URI, cleaned).apply()
        }
        _docsFolderUriFlow.value = cleaned
    }

    fun isCallBriefingEnabled(): Boolean = prefs.getBoolean(KEY_CALL_BRIEFING, false)

    fun setCallBriefingEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CALL_BRIEFING, enabled).apply()
        _callBriefingEnabledFlow.value = enabled
    }

    fun isCallAnnounceEnabled(): Boolean = prefs.getBoolean(KEY_CALL_ANNOUNCE, true)

    fun setCallAnnounceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CALL_ANNOUNCE, enabled).apply()
        _callAnnounceEnabledFlow.value = enabled
    }

    fun isCallVoiceAnswerEnabled(): Boolean = prefs.getBoolean(KEY_CALL_VOICE_ANSWER, true)

    fun setCallVoiceAnswerEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CALL_VOICE_ANSWER, enabled).apply()
        _callVoiceAnswerEnabledFlow.value = enabled
    }

    fun isCommuteModeEnabled(): Boolean = prefs.getBoolean(KEY_COMMUTE_MODE, false)

    fun setCommuteModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_COMMUTE_MODE, enabled).apply()
        _commuteModeEnabledFlow.value = enabled
    }

    fun isFocusActive(): Boolean = prefs.getBoolean(KEY_FOCUS_ACTIVE, false)

    fun getFocusLabel(): String = prefs.getString(KEY_FOCUS_LABEL, "").orEmpty()

    fun getFocusEndMs(): Long = prefs.getLong(KEY_FOCUS_END_MS, 0L)

    fun setFocusSession(active: Boolean, label: String, endMs: Long) {
        prefs.edit()
            .putBoolean(KEY_FOCUS_ACTIVE, active)
            .putString(KEY_FOCUS_LABEL, label)
            .putLong(KEY_FOCUS_END_MS, endMs)
            .apply()
        _focusActiveFlow.value = active && endMs > System.currentTimeMillis()
        _focusLabelFlow.value = label
    }

    fun isDrivingModeEnabled(): Boolean = prefs.getBoolean(KEY_DRIVING_MODE, false)

    fun setDrivingModeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DRIVING_MODE, enabled).apply()
        _drivingModeEnabledFlow.value = enabled
    }

    fun hasShownBatteryPrompt(): Boolean = prefs.getBoolean(KEY_BATTERY_PROMPT_SHOWN, false)

    fun markBatteryPromptShown() {
        prefs.edit().putBoolean(KEY_BATTERY_PROMPT_SHOWN, true).apply()
    }

    fun isOnboardingDone(): Boolean {
        return prefs.getBoolean(KEY_ONBOARDING_DONE, false) || !getApiKey().isNullOrBlank()
    }

    fun setOnboardingDone(done: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply()
    }

    private fun refreshKeyFlows() {
        _maskedApiKeyFlow.value = computeMaskedKey()
        _hasApiKeyFlow.value = !getApiKey().isNullOrBlank()
    }

    private fun computeMaskedKey(): String {
        val key = getApiKey() ?: return "not set"
        return if (key.length <= 4) {
            "........"
        } else {
            "........" + key.takeLast(4)
        }
    }

    companion object {
        private const val SECURE_PREFS_NAME = "jarvis_secure_prefs"
        private const val SETTINGS_PREFS_NAME = "jarvis_settings"
        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_GROQ_API_KEY = "groq_api_key"
        private const val KEY_TAVILY_API_KEY = "tavily_api_key"
        private const val KEY_GEMINI_LIVE_MODEL = "gemini_live_model"
        private const val KEY_AUTO_MODEL_FALLBACK = "auto_model_fallback"
        private const val KEY_VOICE = "selected_voice"
        private const val KEY_WAKE_WORD = "wake_word_enabled"
        private const val KEY_DARK_THEME = "dark_theme"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_PERSONA = "persona"
        private const val KEY_SOUND_FX = "sound_fx_enabled"
        private const val KEY_SILENCE_TIMEOUT = "silence_timeout_sec"
        private const val KEY_PROACTIVE_LOW_BATTERY = "proactive_low_battery"
        private const val KEY_PROACTIVE_MORNING = "proactive_morning"
        private const val KEY_PROACTIVE_URGENT_BURST = "proactive_urgent_burst"
        private const val KEY_PROACTIVE_QUIET_HOURS = "proactive_quiet_hours"
        private const val KEY_DOCS_FOLDER_URI = "docs_folder_uri"
        private const val KEY_CALL_BRIEFING = "call_briefing_enabled"
        private const val KEY_CALL_ANNOUNCE = "call_announce_enabled"
        private const val KEY_CALL_VOICE_ANSWER = "call_voice_answer_enabled"
        private const val KEY_COMMUTE_MODE = "commute_mode_enabled"
        private const val KEY_FOCUS_ACTIVE = "focus_active"
        private const val KEY_FOCUS_LABEL = "focus_label"
        private const val KEY_FOCUS_END_MS = "focus_end_ms"
        private const val KEY_DRIVING_MODE = "driving_mode_enabled"
        private const val KEY_BATTERY_PROMPT_SHOWN = "battery_prompt_shown"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
    }
}

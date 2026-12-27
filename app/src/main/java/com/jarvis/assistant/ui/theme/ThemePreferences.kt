package com.jarvis.assistant.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Zero-flash, zero-extra-dependency theme persistence store backed by SharedPreferences
 * + reactive StateFlows (avoids adding DataStore Gradle bloat while loading synchronously
 * before the first Compose frame so there is never a white flash on app launch).
 */
class ThemePreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _themeIdFlow = MutableStateFlow(readThemeId())
    val themeIdFlow: StateFlow<FridayThemeId> = _themeIdFlow.asStateFlow()

    private val _followSystemFlow = MutableStateFlow(prefs.getBoolean(KEY_FOLLOW_SYSTEM, false))
    val followSystemFlow: StateFlow<Boolean> = _followSystemFlow.asStateFlow()

    fun getThemeId(): FridayThemeId = _themeIdFlow.value

    fun setThemeId(themeId: FridayThemeId) {
        prefs.edit()
            .putString(KEY_THEME_ID, themeId.name)
            .putBoolean(KEY_FOLLOW_SYSTEM, false)
            .apply()
        _followSystemFlow.value = false
        _themeIdFlow.value = themeId
    }

    fun setFollowSystem(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FOLLOW_SYSTEM, enabled).apply()
        _followSystemFlow.value = enabled
    }

    fun resolveEffectiveTheme(systemIsDark: Boolean): FridayThemeId =
        if (_followSystemFlow.value) {
            if (systemIsDark) FridayThemeId.OBSIDIAN_CRIMSON else FridayThemeId.ARCTIC_LIGHT
        } else {
            _themeIdFlow.value
        }

    private fun readThemeId(): FridayThemeId =
        FridayThemeId.fromName(prefs.getString(KEY_THEME_ID, FridayThemeId.OBSIDIAN_CRIMSON.name))

    companion object {
        private const val PREFS_NAME = "friday_theme_prefs"
        private const val KEY_THEME_ID = "selected_theme_id"
        private const val KEY_FOLLOW_SYSTEM = "follow_system_dark_mode"

        @Volatile
        private var instance: ThemePreferences? = null

        fun getInstance(context: Context): ThemePreferences = instance ?: synchronized(this) {
            instance ?: ThemePreferences(context).also { instance = it }
        }
    }
}

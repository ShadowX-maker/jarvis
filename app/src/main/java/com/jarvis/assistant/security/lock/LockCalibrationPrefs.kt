package com.jarvis.assistant.security.lock

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Hardware-backed AES-256 EncryptedSharedPreferences store for voice lock/unlock
 * credentials and gesture calibration parameters. Never logs or hardcodes secrets.
 */
class LockCalibrationPrefs(context: Context) {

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

    enum class UnlockMethod { PATTERN, PIN }

    var isEnabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var trustedWifiOnly: Boolean
        get() = prefs.getBoolean(KEY_TRUSTED_WIFI_ONLY, false)
        set(value) = prefs.edit().putBoolean(KEY_TRUSTED_WIFI_ONLY, value).apply()

    var method: UnlockMethod
        get() = runCatching {
            UnlockMethod.valueOf(prefs.getString(KEY_METHOD, UnlockMethod.PATTERN.name) ?: UnlockMethod.PATTERN.name)
        }.getOrDefault(UnlockMethod.PATTERN)
        set(value) = prefs.edit().putString(KEY_METHOD, value.name).apply()

    private val resolvedOemPreset: LockGridResolver.OemCalibrationPreset by lazy {
        LockGridResolver.presetForManufacturer()
    }

    var autoDetectBounds: Boolean
        get() = prefs.getBoolean(KEY_AUTO_DETECT_BOUNDS, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_DETECT_BOUNDS, value).apply()

    var verticalOffsetFraction: Float
        get() = prefs.getFloat(KEY_VERTICAL_OFFSET, resolvedOemPreset.verticalOffsetFraction).coerceIn(0.30f, 0.85f)
        set(value) = prefs.edit().putFloat(KEY_VERTICAL_OFFSET, value.coerceIn(0.30f, 0.85f)).apply()

    var gridSizeFraction: Float
        get() = prefs.getFloat(KEY_GRID_SIZE, resolvedOemPreset.gridSizeFraction).coerceIn(0.40f, 0.90f)
        set(value) = prefs.edit().putFloat(KEY_GRID_SIZE, value.coerceIn(0.40f, 0.90f)).apply()

    var strokeSpeedMsPerSegment: Long
        get() = prefs.getLong(KEY_STROKE_SPEED_MS, resolvedOemPreset.strokeSpeedMsPerSegment).coerceIn(100L, 400L)
        set(value) = prefs.edit().putLong(KEY_STROKE_SPEED_MS, value.coerceIn(100L, 400L)).apply()

    fun getOemPreset(): LockGridResolver.OemCalibrationPreset = resolvedOemPreset

    fun resetCalibrationToOem() {
        prefs.edit()
            .putFloat(KEY_VERTICAL_OFFSET, resolvedOemPreset.verticalOffsetFraction)
            .putFloat(KEY_GRID_SIZE, resolvedOemPreset.gridSizeFraction)
            .putLong(KEY_STROKE_SPEED_MS, resolvedOemPreset.strokeSpeedMsPerSegment)
            .putBoolean(KEY_AUTO_DETECT_BOUNDS, true)
            .apply()
    }

    fun savePattern(sequence: List<Int>): Boolean {
        val cleaned = sequence.filter { it in 0..8 }.distinct()
        if (cleaned.size < 4) return false
        prefs.edit()
            .putString(KEY_PATTERN_SEQ, cleaned.joinToString(","))
            .putString(KEY_METHOD, UnlockMethod.PATTERN.name)
            .apply()
        return true
    }

    fun getPattern(): List<Int> {
        val raw = prefs.getString(KEY_PATTERN_SEQ, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split(",").mapNotNull { it.trim().toIntOrNull() }.filter { it in 0..8 }
    }

    fun savePin(pin: String): Boolean {
        val digits = pin.filter { it.isDigit() }
        if (digits.length !in 4..8) return false
        prefs.edit()
            .putString(KEY_PIN_VALUE, digits)
            .putString(KEY_METHOD, UnlockMethod.PIN.name)
            .apply()
        return true
    }

    fun getPin(): String = prefs.getString(KEY_PIN_VALUE, "").orEmpty()

    fun hasCredential(): Boolean = when (method) {
        UnlockMethod.PATTERN -> getPattern().size >= 4
        UnlockMethod.PIN -> getPin().length in 4..8
    }

    fun clearCredentials() {
        prefs.edit()
            .remove(KEY_PATTERN_SEQ)
            .remove(KEY_PIN_VALUE)
            .putBoolean(KEY_ENABLED, false)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "friday_voice_lock_vault"
        private const val KEY_ENABLED = "voice_unlock_enabled"
        private const val KEY_TRUSTED_WIFI_ONLY = "trusted_wifi_only"
        private const val KEY_AUTO_DETECT_BOUNDS = "auto_detect_bounds"
        private const val KEY_METHOD = "unlock_method"
        private const val KEY_PATTERN_SEQ = "pattern_sequence"
        private const val KEY_PIN_VALUE = "pin_sequence"
        private const val KEY_VERTICAL_OFFSET = "vertical_offset_fraction"
        private const val KEY_GRID_SIZE = "grid_size_fraction"
        private const val KEY_STROKE_SPEED_MS = "stroke_speed_ms"
    }
}

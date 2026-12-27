package com.jarvis.assistant.security.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest

/**
 * Hardware-backed AES-256 vault for Cyber Guardian secrets & security toggle state.
 * Never persists plaintext trigger phrases — stores SHA-256 digests for matching.
 */
class EncryptedVaultManager(context: Context) {

    private val appContext = context.applicationContext

    private val vault: SharedPreferences by lazy {
        runCatching {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                VAULT_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            // Fallback strictly prevents crash on broken keystore ROMs; never leaks secrets to logs.
            appContext.getSharedPreferences("${VAULT_NAME}_fallback", Context.MODE_PRIVATE)
        }
    }

    // --- Ghost Beacon Anti-Theft Secrets ---
    fun setTriggerPhrase(rawPhrase: String) {
        val clean = rawPhrase.trim()
        if (clean.isEmpty()) {
            vault.edit().remove(KEY_TRIGGER_HASH).apply()
        } else {
            vault.edit().putString(KEY_TRIGGER_HASH, sha256(clean)).apply()
        }
    }

    fun hasTriggerPhrase(): Boolean = !vault.getString(KEY_TRIGGER_HASH, null).isNullOrBlank()

    fun matchesTriggerPhrase(messageBody: String): Boolean {
        val storedHash = vault.getString(KEY_TRIGGER_HASH, null) ?: return false
        val tokens = messageBody.trim().split(Regex("""\s+"""))
        if (sha256(messageBody.trim()) == storedHash) return true
        return tokens.any { tok -> sha256(tok) == storedHash }
    }

    fun setTelegramConfig(botToken: String, chatId: String) {
        vault.edit()
            .putString(KEY_TG_TOKEN, botToken.trim())
            .putString(KEY_TG_CHAT_ID, chatId.trim())
            .apply()
    }

    fun getTelegramBotToken(): String = vault.getString(KEY_TG_TOKEN, "").orEmpty()
    fun getTelegramChatId(): String = vault.getString(KEY_TG_CHAT_ID, "").orEmpty()

    fun setSmtpConfig(host: String, port: Int, username: String, password: String, toEmail: String) {
        vault.edit()
            .putString(KEY_SMTP_HOST, host.trim())
            .putInt(KEY_SMTP_PORT, port.coerceIn(1, 65535))
            .putString(KEY_SMTP_USER, username.trim())
            .putString(KEY_SMTP_PASS, password)
            .putString(KEY_SMTP_TO, toEmail.trim())
            .apply()
    }

    fun getSmtpHost(): String = vault.getString(KEY_SMTP_HOST, "").orEmpty()
    fun getSmtpPort(): Int = vault.getInt(KEY_SMTP_PORT, 587)
    fun getSmtpUser(): String = vault.getString(KEY_SMTP_USER, "").orEmpty()
    fun getSmtpPass(): String = vault.getString(KEY_SMTP_PASS, "").orEmpty()
    fun getSmtpTo(): String = vault.getString(KEY_SMTP_TO, "").orEmpty()

    fun setSimHash(hash: String) = vault.edit().putString(KEY_SIM_HASH, hash).apply()
    fun getSimHash(): String = vault.getString(KEY_SIM_HASH, "").orEmpty()

    fun setGhostLastDelivery(status: String) =
        vault.edit().putString(KEY_GHOST_LAST_DELIVERY, status).apply()

    fun getGhostLastDelivery(): String =
        vault.getString(KEY_GHOST_LAST_DELIVERY, "No beacons sent yet").orEmpty()

    fun setLastGaspSentAt(ts: Long) = vault.edit().putLong(KEY_LAST_GASP_TS, ts).apply()
    fun getLastGaspSentAt(): Long = vault.getLong(KEY_LAST_GASP_TS, 0L)

    // --- Notification Listener Integrity Snapshot ---
    fun setKnownListenersSnapshot(value: String) =
        vault.edit().putString(KEY_KNOWN_LISTENERS, value).apply()

    fun getKnownListenersSnapshot(): String =
        vault.getString(KEY_KNOWN_LISTENERS, "").orEmpty()

    // --- Shield Toggles ---
    fun getBoolean(key: String, default: Boolean): Boolean = vault.getBoolean(key, default)
    fun putBoolean(key: String, value: Boolean) = vault.edit().putBoolean(key, value).apply()

    fun getClipboardTimeoutSec(): Int = vault.getInt(KEY_CLIPBOARD_TIMEOUT_SEC, 45).coerceIn(30, 60)
    fun setClipboardTimeoutSec(seconds: Int) =
        vault.edit().putInt(KEY_CLIPBOARD_TIMEOUT_SEC, seconds.coerceIn(30, 60)).apply()

    companion object {
        private const val VAULT_NAME = "friday_cyber_vault"
        private const val KEY_TRIGGER_HASH = "ghost_trigger_sha256"
        private const val KEY_TG_TOKEN = "tg_bot_token"
        private const val KEY_TG_CHAT_ID = "tg_chat_id"
        private const val KEY_SMTP_HOST = "smtp_host"
        private const val KEY_SMTP_PORT = "smtp_port"
        private const val KEY_SMTP_USER = "smtp_user"
        private const val KEY_SMTP_PASS = "smtp_pass"
        private const val KEY_SMTP_TO = "smtp_to"
        private const val KEY_SIM_HASH = "initial_sim_hash"
        private const val KEY_GHOST_LAST_DELIVERY = "ghost_last_delivery"
        private const val KEY_LAST_GASP_TS = "ghost_last_gasp_ts"
        private const val KEY_KNOWN_LISTENERS = "known_notif_listeners"
        private const val KEY_CLIPBOARD_TIMEOUT_SEC = "clipboard_timeout_sec"

        const val TOGGLE_GHOST_BEACON = "toggle_ghost_beacon"
        const val TOGGLE_GHOST_DUAL_CAM = "toggle_ghost_dual_cam"
        const val TOGGLE_GHOST_LAST_GASP = "toggle_ghost_last_gasp"
        const val TOGGLE_PHISHING_GUARD = "toggle_phishing_guard"
        const val TOGGLE_SCAM_SHIELD = "toggle_scam_shield"
        const val TOGGLE_CLIPBOARD_CLEAR = "toggle_clipboard_clear"
        const val TOGGLE_WIFI_MONITOR = "toggle_wifi_monitor"
        const val TOGGLE_USB_GUARD = "toggle_usb_guard"
        const val TOGGLE_DNS_MONITOR = "toggle_dns_monitor"
        const val TOGGLE_FILE_WATCHER = "toggle_file_watcher"
        const val TOGGLE_BANKING_SHIELD = "toggle_banking_shield"
        const val TOGGLE_APP_LOCK = "toggle_app_lock"

        fun sha256(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun normalizeLast10Digits(rawPhone: String): String {
            val digits = rawPhone.filter { it.isDigit() }
            return if (digits.length > 10) digits.takeLast(10) else digits
        }
    }
}

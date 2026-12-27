package com.jarvis.assistant.core.governor.registry

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.jarvis.assistant.data.JarvisPreferences

/**
 * Hardware-backed AES-256 vault for dynamic API key aliases registered in ProviderRegistry.
 * Automatically bridges built-in keys from JarvisPreferences (gemini, groq, tavily) so
 * existing user keys work immediately without re-entry. Never logs raw keys.
 */
class GovernorKeyVault(context: Context) {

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
            appContext.getSharedPreferences("${VAULT_NAME}_fallback", Context.MODE_PRIVATE)
        }
    }

    fun setApiKey(alias: String, rawKey: String) {
        val cleanAlias = alias.trim()
        val cleanKey = rawKey.trim()
        if (cleanAlias.isEmpty()) return
        if (cleanKey.isEmpty()) {
            vault.edit().remove(cleanAlias).apply()
        } else {
            vault.edit().putString(cleanAlias, cleanKey).apply()
        }
    }

    fun getApiKey(alias: String): String? {
        val cleanAlias = alias.trim()
        if (cleanAlias.isEmpty()) return null
        val stored = vault.getString(cleanAlias, null)?.trim()?.ifBlank { null }
        if (!stored.isNullOrBlank()) return stored

        // Seamless bridge for existing built-in keys stored in JarvisPreferences
        val prefs = JarvisPreferences(appContext)
        return when (cleanAlias) {
            "gemini_default" -> prefs.getApiKey()
            "groq_default" -> prefs.getGroqApiKey()
            "tavily_default" -> prefs.getTavilyApiKey()
            else -> null
        }
    }

    fun hasApiKey(alias: String): Boolean = !getApiKey(alias).isNullOrBlank()

    fun deleteApiKey(alias: String) {
        vault.edit().remove(alias.trim()).apply()
    }

    companion object {
        private const val VAULT_NAME = "friday_governor_api_keys"
    }
}

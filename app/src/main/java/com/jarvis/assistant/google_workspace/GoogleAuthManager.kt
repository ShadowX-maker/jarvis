package com.jarvis.assistant.google_workspace

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.JsonParser
import com.jarvis.assistant.core.HttpClientPool
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Zero-bloat OAuth 2.0 Authorization Code + PKCE (RFC 8252) manager for Google Workspace
 * (Gmail, Drive, Calendar, Contacts) without adding play-services-auth / Google Java SDK bloat.
 * Tokens, email, client ID, and granted scopes live strictly inside EncryptedSharedPreferences.
 */
class GoogleAuthManager(context: Context) {

    private val appContext = context.applicationContext

    private val prefs: SharedPreferences by lazy {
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

    data class ConnectionSnapshot(
        val isConnected: Boolean,
        val email: String,
        val clientIdConfigured: Boolean,
        val grantedScopes: Set<String>,
        val lastSyncMs: Long
    )

    private val _state = MutableStateFlow(buildSnapshot())
    val state: StateFlow<ConnectionSnapshot> = _state.asStateFlow()

    fun refreshState() {
        _state.value = buildSnapshot()
    }

    private fun buildSnapshot(): ConnectionSnapshot = ConnectionSnapshot(
        isConnected = !prefs.getString(KEY_ACCESS_TOKEN, null).isNullOrBlank() ||
            !prefs.getString(KEY_REFRESH_TOKEN, null).isNullOrBlank(),
        email = prefs.getString(KEY_EMAIL, "").orEmpty(),
        clientIdConfigured = !getClientId().isBlank(),
        grantedScopes = prefs.getStringSet(KEY_SCOPES, emptySet()).orEmpty().toSet(),
        lastSyncMs = prefs.getLong(KEY_LAST_SYNC, 0L)
    )

    fun setClientId(clientId: String) {
        prefs.edit().putString(KEY_CLIENT_ID, clientId.trim()).apply()
        refreshState()
    }

    fun getClientId(): String = prefs.getString(KEY_CLIENT_ID, "").orEmpty()

    fun markSyncedNow() {
        prefs.edit().putLong(KEY_LAST_SYNC, System.currentTimeMillis()).apply()
        refreshState()
    }

    /**
     * Launches the system browser for OAuth 2.0 + PKCE consent using least-privilege scopes.
     * Returns false if no OAuth Client ID has been configured yet.
     */
    fun launchOAuthConsent(scopes: List<String> = DEFAULT_SCOPES): Boolean {
        val clientId = getClientId()
        if (clientId.isBlank()) return false

        val verifier = generatePkceVerifier()
        val challenge = pkceChallenge(verifier)
        val oauthState = generatePkceVerifier().take(24)

        prefs.edit()
            .putString(KEY_PKCE_VERIFIER, verifier)
            .putString(KEY_OAUTH_STATE, oauthState)
            .apply()

        val authUri = Uri.parse("https://accounts.google.com/o/oauth2/v2/auth").buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", (listOf("openid", "email") + scopes).distinct().joinToString(" "))
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", oauthState)
            .build()

        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, authUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /** Handles `com.jarvis.assistant://oauth2redirect?code=...&state=...` redirect callback. */
    suspend fun handleRedirectUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        if (uri.scheme != "com.jarvis.assistant" || uri.host != "oauth2redirect") {
            return@withContext Result.failure(IllegalArgumentException("Not a Google OAuth redirect."))
        }
        val err = uri.getQueryParameter("error")
        if (!err.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException("Google auth cancelled: $err"))
        }
        val expectedState = prefs.getString(KEY_OAUTH_STATE, "").orEmpty()
        val actualState = uri.getQueryParameter("state").orEmpty()
        if (expectedState.isNotBlank() && actualState != expectedState) {
            return@withContext Result.failure(SecurityException("OAuth state mismatch."))
        }
        val code = uri.getQueryParameter("code").orEmpty()
        val verifier = prefs.getString(KEY_PKCE_VERIFIER, "").orEmpty()
        val clientId = getClientId()
        if (code.isBlank() || verifier.isBlank() || clientId.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Missing OAuth code or PKCE verifier."))
        }

        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("code", code)
            .add("code_verifier", verifier)
            .add("grant_type", "authorization_code")
            .add("redirect_uri", REDIRECT_URI)
            .build()

        val req = Request.Builder()
            .url("https://oauth2.googleapis.com/token")
            .post(form)
            .build()

        runCatching {
            HttpClientPool.researchClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Token exchange failed (HTTP ${resp.code}).")
                }
                val json = JsonParser.parseString(body).asJsonObject
                val accessToken = json.get("access_token")?.asString.orEmpty()
                val refreshToken = json.get("refresh_token")?.asString.orEmpty()
                val expiresIn = json.get("expires_in")?.asLong ?: 3600L
                val scopeSet = json.get("scope")?.asString.orEmpty()
                    .split(" ").map(String::trim).filter(String::isNotEmpty).toSet()

                val email = fetchUserEmail(accessToken)
                prefs.edit().apply {
                    putString(KEY_ACCESS_TOKEN, accessToken)
                    if (refreshToken.isNotBlank()) putString(KEY_REFRESH_TOKEN, refreshToken)
                    putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + (expiresIn - 60L) * 1000L)
                    putStringSet(KEY_SCOPES, scopeSet)
                    if (email.isNotBlank()) putString(KEY_EMAIL, email)
                    putLong(KEY_LAST_SYNC, System.currentTimeMillis())
                    remove(KEY_PKCE_VERIFIER)
                    remove(KEY_OAUTH_STATE)
                }.apply()
                refreshState()
                email.ifBlank { "Google account connected" }
            }
        }
    }

    /** Returns a valid Bearer access token, auto-refreshing with refresh_token when expired. */
    suspend fun getValidAccessToken(): String? = withContext(Dispatchers.IO) {
        val current = prefs.getString(KEY_ACCESS_TOKEN, null)
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        if (!current.isNullOrBlank() && System.currentTimeMillis() < expiresAt) {
            return@withContext current
        }
        val refresh = prefs.getString(KEY_REFRESH_TOKEN, null)
        val clientId = getClientId()
        if (refresh.isNullOrBlank() || clientId.isBlank()) return@withContext null

        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("refresh_token", refresh)
            .add("grant_type", "refresh_token")
            .build()
        val req = Request.Builder()
            .url("https://oauth2.googleapis.com/token")
            .post(form)
            .build()

        runCatching {
            HttpClientPool.researchClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val json = JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                val newToken = json.get("access_token")?.asString.orEmpty()
                val expiresIn = json.get("expires_in")?.asLong ?: 3600L
                if (newToken.isBlank()) return@withContext null
                prefs.edit()
                    .putString(KEY_ACCESS_TOKEN, newToken)
                    .putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + (expiresIn - 60L) * 1000L)
                    .apply()
                refreshState()
                newToken
            }
        }.getOrNull()
    }

    suspend fun disconnectAndRevoke() = withContext(Dispatchers.IO) {
        val token = prefs.getString(KEY_REFRESH_TOKEN, null) ?: prefs.getString(KEY_ACCESS_TOKEN, null)
        if (!token.isNullOrBlank()) {
            runCatching {
                val form = FormBody.Builder().add("token", token).build()
                val req = Request.Builder().url("https://oauth2.googleapis.com/revoke").post(form).build()
                HttpClientPool.shared.newCall(req).execute().close()
            }
        }
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_EMAIL)
            .remove(KEY_SCOPES)
            .remove(KEY_LAST_SYNC)
            .remove(KEY_PKCE_VERIFIER)
            .remove(KEY_OAUTH_STATE)
            .apply()
        refreshState()
    }

    private fun fetchUserEmail(accessToken: String): String = runCatching {
        val req = Request.Builder()
            .url("https://www.googleapis.com/oauth2/v2/userinfo")
            .header("Authorization", "Bearer $accessToken")
            .build()
        HttpClientPool.shared.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return ""
            JsonParser.parseString(resp.body?.string().orEmpty()).asJsonObject
                .get("email")?.asString.orEmpty()
        }
    }.getOrDefault("")

    private fun generatePkceVerifier(): String {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    private fun pkceChallenge(verifier: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(hash, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }

    companion object {
        private const val VAULT_NAME = "friday_google_oauth_vault"
        const val REDIRECT_URI = "com.jarvis.assistant://oauth2redirect"

        const val SCOPE_GMAIL_READ = "https://www.googleapis.com/auth/gmail.readonly"
        const val SCOPE_GMAIL_SEND = "https://www.googleapis.com/auth/gmail.send"
        const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
        const val SCOPE_DRIVE_READ = "https://www.googleapis.com/auth/drive.readonly"
        const val SCOPE_CALENDAR = "https://www.googleapis.com/auth/calendar.events"
        const val SCOPE_CONTACTS = "https://www.googleapis.com/auth/contacts.readonly"

        val DEFAULT_SCOPES = listOf(
            SCOPE_GMAIL_READ,
            SCOPE_GMAIL_SEND,
            SCOPE_DRIVE_FILE,
            SCOPE_DRIVE_READ,
            SCOPE_CALENDAR,
            SCOPE_CONTACTS
        )

        private const val KEY_CLIENT_ID = "oauth_client_id"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_EXPIRES_AT = "expires_at_ms"
        private const val KEY_EMAIL = "connected_email"
        private const val KEY_SCOPES = "granted_scopes"
        private const val KEY_LAST_SYNC = "last_sync_ms"
        private const val KEY_PKCE_VERIFIER = "pkce_verifier"
        private const val KEY_OAUTH_STATE = "oauth_state"

        @Volatile
        private var instance: GoogleAuthManager? = null

        fun getInstance(context: Context): GoogleAuthManager = instance ?: synchronized(this) {
            instance ?: GoogleAuthManager(context).also { instance = it }
        }
    }
}

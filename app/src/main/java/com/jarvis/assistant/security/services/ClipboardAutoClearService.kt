package com.jarvis.assistant.security.services

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.jarvis.assistant.security.data.local.EncryptedVaultManager
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.ui.SecurityViewModel

/**
 * Watches clipboard changes for sensitive tokens (OTPs, API keys, password-like strings)
 * and schedules automatic clearing after the configured 30–60s countdown.
 * Never logs or persists the raw clipboard secret.
 */
object ClipboardAutoClearService {

    private val OTP_CONTEXT_REGEX = Regex("""(?i)\b(otp|code|pin|passcode|verification)\b.{0,24}\b\d{4,8}\b""")
    private val BARE_OTP_REGEX = Regex("""^\d{4,8}$""")
    private val API_KEY_REGEX = Regex("""\b(AIza[0-9A-Za-z_\-]{20,}|gsk_[0-9A-Za-z]{20,}|tvly-[0-9A-Za-z_\-]{12,}|sk-[0-9A-Za-z]{20,})\b""")
    private val PASSWORD_HINT_REGEX = Regex("""^(?=.*[A-Z])(?=.*[a-z])(?=.*\d)(?=.*[^A-Za-z0-9])\S{10,}$""")

    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private var pendingClear: Runnable? = null
    private var listener: ClipboardManager.OnPrimaryClipChangedListener? = null
    @Volatile private var attached = false

    fun detectSensitiveKind(rawText: String): String? {
        val text = rawText.trim()
        if (text.isEmpty() || text.length > 512) return null
        return when {
            API_KEY_REGEX.containsMatchIn(text) -> "API key"
            OTP_CONTEXT_REGEX.containsMatchIn(text) || BARE_OTP_REGEX.matches(text) -> "OTP / verification code"
            PASSWORD_HINT_REGEX.matches(text) -> "password-like secret"
            else -> null
        }
    }

    fun start(context: Context, viewModel: SecurityViewModel) {
        if (attached) return
        val appContext = context.applicationContext
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val cb = ClipboardManager.OnPrimaryClipChangedListener {
            val enabled = viewModel.vault.getBoolean(EncryptedVaultManager.TOGGLE_CLIPBOARD_CLEAR, true)
            if (!enabled) return@OnPrimaryClipChangedListener
            val text = runCatching {
                cm.primaryClip?.getItemAt(0)?.coerceToText(appContext)?.toString().orEmpty()
            }.getOrDefault("")
            val kind = detectSensitiveKind(text) ?: return@OnPrimaryClipChangedListener
            val baseTimeoutSec = viewModel.vault.getClipboardTimeoutSec()
            val trustTimeoutSec = com.jarvis.assistant.security.agi.AdaptiveTrustEngine.state.value.posture.clipboardWipeSec
            val timeoutSec = minOf(baseTimeoutSec, trustTimeoutSec)
            scheduleClear(appContext, viewModel, kind, timeoutSec)
        }
        listener = cb
        runCatching {
            cm.addPrimaryClipChangedListener(cb)
            attached = true
        }
    }

    fun stop(context: Context) {
        val cb = listener ?: return
        val cm = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        runCatching { cm?.removePrimaryClipChangedListener(cb) }
        pendingClear?.let { mainHandler.removeCallbacks(it) }
        pendingClear = null
        listener = null
        attached = false
    }

    fun clearNow(context: Context): Boolean = runCatching {
        val cm = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            cm.clearPrimaryClip()
        } else {
            cm.setPrimaryClip(ClipData.newPlainText("", ""))
        }
        true
    }.getOrDefault(false)

    private fun scheduleClear(
        appContext: Context,
        viewModel: SecurityViewModel,
        kind: String,
        timeoutSec: Int
    ) {
        pendingClear?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            if (clearNow(appContext)) {
                viewModel.logEvent(
                    category = SecurityCategory.CLIPBOARD,
                    severity = SecuritySeverity.INFO,
                    title = "Clipboard auto-cleared",
                    details = "Removed detected $kind after ${timeoutSec}s timer."
                )
            }
            pendingClear = null
        }
        pendingClear = task
        mainHandler.postDelayed(task, timeoutSec * 1000L)
    }
}

package com.jarvis.assistant.security.services

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.ui.SecurityViewModel
import com.jarvis.assistant.service.JarvisAccessibilityService

/**
 * Panic "Lockdown Mode" handler triggerable from SecurityCenterScreen or voice command.
 * Respects Android 10+ OS limits (cannot silently toggle Wi-Fi/BT without user panel).
 */
object LockdownController {

    data class LockdownResult(
        val mediaSilenced: Boolean,
        val screenLocked: Boolean,
        val openedRadioPanel: Boolean,
        val summary: String
    )

    fun activate(context: Context, viewModel: SecurityViewModel): LockdownResult {
        val appContext = context.applicationContext

        // 1. Silence media volume + clear sensitive clipboard immediately
        val mediaSilenced = runCatching {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            am?.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
            ClipboardAutoClearService.clearNow(appContext)
            true
        }.getOrDefault(false)

        // 2. Lock screen immediately if AccessibilityService is enabled (Android 9+)
        val screenLocked = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                JarvisAccessibilityService.instance
                    ?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) == true
            }.getOrDefault(false)
        } else {
            false
        }

        // 3. If screen couldn't auto-lock, open Wireless/Internet Settings panel for quick disable
        val openedPanel = if (!screenLocked) {
            runCatching {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                } else {
                    Intent(Settings.ACTION_WIFI_SETTINGS)
                }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                appContext.startActivity(intent)
                true
            }.getOrDefault(false)
        } else false

        val summary = buildString {
            append("Lockdown Mode activated. ")
            if (mediaSilenced) append("Media silenced & clipboard cleared. ")
            if (screenLocked) append("Screen locked. ")
            else append("Opened connectivity panel to disable Wi-Fi/data manually.")
        }.trim()

        viewModel.logEvent(
            category = SecurityCategory.LOCKDOWN,
            severity = SecuritySeverity.CRITICAL,
            title = "LOCKDOWN MODE ACTIVATED",
            details = summary
        )
        return LockdownResult(mediaSilenced, screenLocked, openedPanel, summary)
    }
}

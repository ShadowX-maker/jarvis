package com.jarvis.assistant.security.services

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.telephony.TelephonyManager
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.ui.SecurityViewModel

/**
 * Monitors high-risk scam indicators:
 * 1) Known remote-access / screen-sharing apps (AnyDesk, TeamViewer, RustDesk)
 * 2) Unexpected new Notification Listener services gaining OTP-reading privileges
 */
object ScamShieldMonitor {

    val REMOTE_ACCESS_PACKAGES = mapOf(
        "com.anydesk.anydeskandroid" to "AnyDesk",
        "com.teamviewer.teamviewer.market.mobile" to "TeamViewer",
        "com.teamviewer.quicksupport.market" to "TeamViewer QuickSupport",
        "com.rustdesk.rustdesk" to "RustDesk",
        "com.splashtop.remote.pad.v2" to "Splashtop"
    )

    data class ScamAuditResult(
        val installedRemoteApps: List<String>,
        val callActive: Boolean,
        val newNotificationListeners: List<String>
    )

    fun isRemoteAccessPackage(pkg: String): Boolean = REMOTE_ACCESS_PACKAGES.containsKey(pkg)

    fun runAudit(context: Context, viewModel: SecurityViewModel): ScamAuditResult {
        val appContext = context.applicationContext
        val pm = appContext.packageManager

        val installedRemote = REMOTE_ACCESS_PACKAGES.entries.mapNotNull { (pkg, name) ->
            val exists = runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
            if (exists) name else null
        }

        val callActive = runCatching {
            val tm = appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            @Suppress("DEPRECATION")
            tm != null && tm.callState != TelephonyManager.CALL_STATE_IDLE
        }.getOrDefault(false)

        val currentListeners = readEnabledListeners(appContext)
        val prevRaw = viewModel.vault.getKnownListenersSnapshot()
        val prevSet = if (prevRaw.isBlank()) emptySet() else prevRaw.split(",").filter { it.isNotBlank() }.toSet()
        val newlyAdded = if (prevSet.isEmpty()) emptyList() else (currentListeners - prevSet).toList()

        // Always update baseline if empty or after alerting
        if (prevSet.isEmpty() || newlyAdded.isNotEmpty()) {
            viewModel.vault.setKnownListenersSnapshot(currentListeners.joinToString(","))
        }

        if (installedRemote.isNotEmpty() && callActive) {
            viewModel.logEvent(
                category = SecurityCategory.BANKING_SHIELD,
                severity = SecuritySeverity.CRITICAL,
                title = "Remote-access app during call!",
                details = "Active call detected while ${installedRemote.joinToString(", ")} is installed. Never share your screen for KYC/bank calls."
            )
        }
        if (newlyAdded.isNotEmpty()) {
            viewModel.logEvent(
                category = SecurityCategory.PERMISSION,
                severity = SecuritySeverity.HIGH,
                title = "New Notification Listener granted",
                details = "Newly enabled OTP/notification reader(s): ${newlyAdded.joinToString(", ")}"
            )
        }

        return ScamAuditResult(installedRemote, callActive, newlyAdded)
    }

    private fun readEnabledListeners(context: Context): Set<String> {
        val raw = runCatching {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
        }.getOrDefault("")
        return raw.split(":")
            .map { it.substringBefore("/").trim() }
            .filter { it.isNotBlank() && it != context.packageName }
            .toSet()
    }
}

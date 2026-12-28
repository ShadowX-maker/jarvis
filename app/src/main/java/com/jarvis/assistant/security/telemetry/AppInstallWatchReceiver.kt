package com.jarvis.assistant.security.telemetry

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecurityDatabase
import com.jarvis.assistant.security.data.local.SecurityLogEntity
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.domain.scanners.PermissionAuditor
import com.jarvis.assistant.security.sovereign.CyberBrainRuntime
import com.jarvis.assistant.security.ui.SecurityViewModel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Real-time ACTION_PACKAGE_ADDED monitor (zero polling, 0 tokens).
 * Delivered both dynamically from JarvisForegroundService (required on Android 8–15)
 * and via manifest fallback, with 15s per-package deduplication and update-noise filtering.
 */
class AppInstallWatchReceiver : BroadcastReceiver() {

    data class InstallAlertDecision(
        val shouldLog: Boolean,
        val severity: String,
        val category: String,
        val titlePrefix: String
    )

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_PACKAGE_ADDED) return
        val pkg = intent.data?.schemeSpecificPart?.trim().orEmpty()
        if (pkg.isBlank() || pkg == context.packageName) return
        if (!shouldProcessPackageEvent(pkg)) return

        val isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
        val pendingResult = runCatching { goAsync() }.getOrNull()
        val appContext = context.applicationContext
        executor.execute {
            try {
                inspectNewInstall(appContext, pkg, isReplacing)
            } finally {
                runCatching { pendingResult?.finish() }
            }
        }
    }

    private fun inspectNewInstall(context: Context, pkg: String, isReplacing: Boolean) {
        val installer = readInstallerPackage(context, pkg)
        val sideloaded = !isTrustedInstaller(installer)
        val audited = PermissionAuditor.auditSinglePackage(context, pkg)
        val riskScore = audited?.riskScore ?: 0
        val riskyPerms = audited?.riskyPermissions.orEmpty()
        val decision = evaluateInstallDecision(sideloaded, isReplacing, riskScore, riskyPerms)
        if (!decision.shouldLog) return

        val appLabel = audited?.appName ?: runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)

        val now = System.currentTimeMillis()
        val dao = SecurityDatabase.getInstance(context).dao
        val permsNote = if (riskyPerms.isNotEmpty()) {
            " Holds ${riskyPerms.joinToString(", ")} (risk $riskScore/100)."
        } else ""
        val sourceNote = if (sideloaded) {
            "Installed outside Play Store (installer=${installer ?: "sideload/unknown"})."
        } else {
            "Installer=$installer."
        }
        val tag = if (sideloaded) "sideload_apk" else "high_risk_apk"

        dao.insertLog(
            SecurityLogEntity(
                timestamp = now,
                category = decision.category,
                severity = decision.severity,
                title = "${decision.titlePrefix}: $appLabel",
                details = "Package $pkg. $sourceNote$permsNote ($tag)",
                isResolved = false
            )
        )

        runCatching { SecurityViewModel.getInstance(context).recomputeScore() }
        val signal = buildString {
            if (sideloaded) append("sideload_apk ")
            if ("Accessibility" in riskyPerms) append("accessibility")
        }.trim().ifBlank { "apk" }

        CyberBrainRuntime.refreshTrustAndCorrelateSync(
            context = context,
            extraSignalType = signal,
            extraDetail = "$appLabel ($pkg) installer=${installer ?: "unknown"} replacing=$isReplacing",
            extraSeverity = decision.severity
        )
    }

    companion object {
        private const val DEDUP_WINDOW_MS = 15_000L

        private val recentEvents = ConcurrentHashMap<String, Long>()
        private val executor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "friday-pkg-watch").apply { isDaemon = true }
        }

        private val TRUSTED_INSTALLERS = setOf(
            "com.android.vending",
            "com.google.android.feedback",
            "com.xiaomi.market",
            "com.xiaomi.mipicks",
            "com.sec.android.app.samsungapps"
        )

        fun isTrustedInstaller(installerPkg: String?): Boolean {
            val clean = installerPkg?.trim().orEmpty()
            return clean.isNotEmpty() && clean in TRUSTED_INSTALLERS
        }

        /** Deduplicates dual manifest/dynamic deliveries within a 15-second window. */
        fun shouldProcessPackageEvent(packageName: String, nowMs: Long = System.currentTimeMillis()): Boolean {
            val key = packageName.trim()
            if (key.isEmpty()) return false
            if (recentEvents.size > 64) {
                recentEvents.entries.removeIf { nowMs - it.value >= DEDUP_WINDOW_MS }
            }
            val prev = recentEvents[key]
            if (prev != null && nowMs - prev in 0L until DEDUP_WINDOW_MS) {
                return false
            }
            recentEvents[key] = nowMs
            return true
        }

        fun clearRecentEventsForTest() {
            recentEvents.clear()
        }

        /** Pure-Kotlin install risk policy safe for JVM unit tests. */
        fun evaluateInstallDecision(
            sideloaded: Boolean,
            isReplacing: Boolean,
            riskScore: Int,
            riskyPermissions: List<String>
        ): InstallAlertDecision {
            val actionWord = if (isReplacing) "updated" else "installed"
            if (sideloaded) {
                return InstallAlertDecision(
                    shouldLog = true,
                    severity = if (riskScore >= 60) SecuritySeverity.HIGH else SecuritySeverity.MEDIUM,
                    category = SecurityCategory.APK,
                    titlePrefix = "Sideloaded APK $actionWord"
                )
            }
            // For trusted stores, flag fresh high-risk installs OR updates that request Accessibility/Notif Listener/extreme perm combos
            val criticalPermAdded = "Accessibility" in riskyPermissions || "Notif Listener" in riskyPermissions
            val flagTrusted = if (isReplacing) {
                criticalPermAdded || riskScore >= 70
            } else {
                riskScore >= 55
            }
            return if (flagTrusted) {
                InstallAlertDecision(
                    shouldLog = true,
                    severity = SecuritySeverity.HIGH,
                    category = SecurityCategory.PERMISSION,
                    titlePrefix = if (isReplacing) "High-risk perms on update" else "High-risk permissions on"
                )
            } else {
                InstallAlertDecision(false, SecuritySeverity.INFO, SecurityCategory.APK, "")
            }
        }

        @Suppress("DEPRECATION")
        private fun readInstallerPackage(context: Context, pkg: String): String? = runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val info = pm.getInstallSourceInfo(pkg)
                info.installingPackageName ?: info.initiatingPackageName
            } else {
                pm.getInstallerPackageName(pkg)
            }
        }.getOrNull()
    }
}

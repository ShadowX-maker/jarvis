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
import java.util.concurrent.Executors

/**
 * Real-time ACTION_PACKAGE_ADDED monitor (zero polling, 0 tokens).
 * Detects newly installed sideloaded APKs and high-risk permission profiles immediately,
 * feeding H3 (Threat Hunt), ThreatCorrelationAgent (Spyware Chain), and AdaptiveTrustEngine.
 */
class AppInstallWatchReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_PACKAGE_ADDED) return
        val pkg = intent.data?.schemeSpecificPart?.trim().orEmpty()
        if (pkg.isBlank() || pkg == context.packageName) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        executor.execute {
            try {
                inspectNewInstall(appContext, pkg)
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    private fun inspectNewInstall(context: Context, pkg: String) {
        val installer = readInstallerPackage(context, pkg)
        val sideloaded = !isTrustedInstaller(installer)
        val audited = PermissionAuditor.auditSinglePackage(context, pkg)
        val appLabel = audited?.appName ?: runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)

        if (!sideloaded && (audited == null || audited.riskScore < 55)) return

        val now = System.currentTimeMillis()
        val dao = SecurityDatabase.getInstance(context).dao

        if (sideloaded) {
            val permsNote = audited?.let { " Holds ${it.riskyPermissions.joinToString(", ")} (risk ${it.riskScore}/100)." }.orEmpty()
            val sev = if ((audited?.riskScore ?: 0) >= 60) SecuritySeverity.HIGH else SecuritySeverity.MEDIUM
            dao.insertLog(
                SecurityLogEntity(
                    timestamp = now,
                    category = SecurityCategory.APK,
                    severity = sev,
                    title = "Sideloaded APK installed: $appLabel",
                    details = "Package $pkg installed outside Play Store (installer=${installer ?: "sideload/unknown"}).$permsNote (sideload_apk)",
                    isResolved = false
                )
            )
        } else if (audited != null && audited.riskScore >= 55) {
            dao.insertLog(
                SecurityLogEntity(
                    timestamp = now,
                    category = SecurityCategory.PERMISSION,
                    severity = SecuritySeverity.HIGH,
                    title = "High-risk permissions on $appLabel",
                    details = "Newly installed ${audited.packageName} holds ${audited.riskyPermissions.joinToString(", ")} (${audited.riskScore}/100).",
                    isResolved = false
                )
            )
        }

        runCatching { SecurityViewModel.getInstance(context).recomputeScore() }
        val signal = buildString {
            if (sideloaded) append("sideload_apk ")
            if (audited != null && "Accessibility" in audited.riskyPermissions) append("accessibility")
        }.trim().ifBlank { "apk" }

        CyberBrainRuntime.refreshTrustAndCorrelateSync(
            context = context,
            extraSignalType = signal,
            extraDetail = "$appLabel ($pkg) installer=${installer ?: "unknown"}",
            extraSeverity = SecuritySeverity.HIGH
        )
    }

    companion object {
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

package com.jarvis.assistant.security.domain.scanners

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

/**
 * Audits installed non-system apps holding risky dangerous permission combinations.
 */
object PermissionAuditor {

    data class AuditedApp(
        val packageName: String,
        val appName: String,
        val riskyPermissions: List<String>,
        val riskScore: Int // 0..100
    )

    private val HIGH_RISK_PERMS = mapOf(
        Manifest.permission.CAMERA to "Camera",
        Manifest.permission.RECORD_AUDIO to "Microphone",
        Manifest.permission.ACCESS_FINE_LOCATION to "Fine Location",
        Manifest.permission.READ_SMS to "Read SMS",
        Manifest.permission.READ_CALL_LOG to "Call Log",
        Manifest.permission.READ_CONTACTS to "Contacts",
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to "Accessibility",
        "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" to "Notif Listener"
    )

    fun auditInstalledApps(context: Context): List<AuditedApp> {
        val pm = context.packageManager
        val packages = runCatching {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        }.getOrDefault(emptyList())

        val results = mutableListOf<AuditedApp>()
        for (pi in packages) {
            inspectPackageInfo(pm, pi, context.packageName)?.let { results.add(it) }
        }
        return results.sortedByDescending { it.riskScore }
    }

    fun auditSinglePackage(context: Context, packageName: String): AuditedApp? {
        if (packageName.isBlank() || packageName == context.packageName) return null
        val pm = context.packageManager
        val pi = runCatching {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
        }.getOrNull() ?: return null
        return inspectPackageInfo(pm, pi, context.packageName)
    }

    private fun inspectPackageInfo(
        pm: PackageManager,
        pi: android.content.pm.PackageInfo,
        selfPackage: String
    ): AuditedApp? {
        val appInfo = pi.applicationInfo ?: return null
        if (pi.packageName == selfPackage) return null
        if ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return null

        val req = pi.requestedPermissions ?: return null
        val matched = req.mapNotNull { HIGH_RISK_PERMS[it] }.distinct()
        if (matched.isEmpty()) return null

        val score = (
            matched.size * 18 +
                (if ("Read SMS" in matched && "Contacts" in matched) 20 else 0) +
                (if ("Accessibility" in matched) 25 else 0)
        ).coerceIn(10, 100)

        val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pi.packageName)
        return AuditedApp(pi.packageName, label, matched, score)
    }
}

package com.jarvis.assistant.security.domain.scanners

import android.content.Context
import android.content.pm.PackageManager
import java.security.MessageDigest

/**
 * Inspects local .apk files before install: package name, version, dangerous permissions, and cert SHA-256.
 */
object ApkQuickInspector {

    data class ApkReport(
        val ok: Boolean,
        val packageName: String = "",
        val versionName: String = "",
        val permissions: List<String> = emptyList(),
        val certSha256: String = "",
        val riskLevel: String = "UNKNOWN",
        val error: String = ""
    )

    private val DANGEROUS_HINTS = listOf("SMS", "CALL", "ACCESSIBILITY", "RECORD_AUDIO", "CAMERA", "LOCATION", "INSTALL_PACKAGES")

    @Suppress("DEPRECATION")
    fun inspect(context: Context, apkPath: String): ApkReport {
        val pm = context.packageManager
        val info = runCatching {
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES)
        }.getOrNull() ?: return ApkReport(ok = false, error = "Could not parse APK file.")

        val perms = info.requestedPermissions?.filter { p -> DANGEROUS_HINTS.any { p.contains(it, ignoreCase = true) } }.orEmpty()
        val sigBytes = info.signatures?.firstOrNull()?.toByteArray()
        val certHash = if (sigBytes != null) {
            MessageDigest.getInstance("SHA-256").digest(sigBytes).joinToString(":") { "%02X".format(it) }
        } else "Unavailable"

        val risk = when {
            perms.any { it.contains("ACCESSIBILITY") || it.contains("READ_SMS") } -> "HIGH"
            perms.size >= 4 -> "MEDIUM"
            else -> "LOW"
        }

        return ApkReport(
            ok = true,
            packageName = info.packageName.orEmpty(),
            versionName = info.versionName.orEmpty(),
            permissions = perms,
            certSha256 = certHash,
            riskLevel = risk
        )
    }
}

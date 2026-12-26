package com.jarvis.assistant.security.hardening

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import com.jarvis.assistant.security.data.local.EncryptedVaultManager
import java.io.File
import java.security.MessageDigest

/**
 * Runtime tamper, anti-reverse-engineering & environment integrity guard:
 * 1) APK signing certificate SHA-256 verification against first-seen baseline
 * 2) Attached debugger detection (Debug.isDebuggerConnected)
 * 3) Common Frida / Xposed hooking indicator checks
 * 4) Root binary / test-keys build check
 */
object IntegrityGuard {

    data class IntegrityReport(
        val certSha256: String,
        val certBaselineMatched: Boolean,
        val debuggerAttached: Boolean,
        val hookingDetected: Boolean,
        val rootIndicatorsFound: Boolean,
        val tamperSignals: List<String>
    ) {
        val isClean: Boolean
            get() = certBaselineMatched && !debuggerAttached && !hookingDetected && !rootIndicatorsFound
    }

    private const val KEY_CERT_BASELINE = "apk_cert_sha256_baseline"

    private val ROOT_PATHS = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/system/app/Superuser.apk",
        "/system/xbin/daemonsu",
        "/data/local/su",
        "/data/local/bin/su"
    )

    private val HOOKING_LIBS = listOf("frida", "xposed", "substrate", "lsposed")

    fun verify(context: Context, vault: EncryptedVaultManager): IntegrityReport {
        val appContext = context.applicationContext
        val certHash = readSigningCertSha256(appContext)
        val storedBaseline = readStoredBaseline(appContext)

        val certOk = evaluateCertBaseline(storedBaseline, certHash)
        if (storedBaseline.isEmpty() && certHash.isNotEmpty() && certHash != "unavailable") {
            saveStoredBaseline(appContext, certHash)
        }

        val debugger = runCatching { Debug.isDebuggerConnected() || Debug.waitingForDebugger() }.getOrDefault(false)
        val hooking = detectHookingArtifacts()
        val rooted = detectRootIndicators()

        val signals = buildList {
            if (!certOk) add("APK signing certificate changed from trusted baseline")
            if (debugger) add("Debugger attached")
            if (hooking) add("Runtime hooking artifact detected (Frida/Xposed)")
            if (rooted) add("Root indicator detected")
        }

        return IntegrityReport(
            certSha256 = certHash,
            certBaselineMatched = certOk,
            debuggerAttached = debugger,
            hookingDetected = hooking,
            rootIndicatorsFound = rooted,
            tamperSignals = signals
        )
    }

    internal fun evaluateCertBaseline(storedBaseline: String, currentHash: String): Boolean {
        if (storedBaseline.isBlank() || currentHash.isBlank() || currentHash == "unavailable") return true
        return storedBaseline.equals(currentHash, ignoreCase = true)
    }

    private fun readStoredBaseline(context: Context): String {
        val prefs = context.getSharedPreferences("friday_integrity_guard", Context.MODE_PRIVATE)
        return prefs.getString(KEY_CERT_BASELINE, "").orEmpty()
    }

    private fun saveStoredBaseline(context: Context, hash: String) {
        val prefs = context.getSharedPreferences("friday_integrity_guard", Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CERT_BASELINE, hash).apply()
    }

    @Suppress("DEPRECATION")
    fun readSigningCertSha256(context: Context): String = runCatching {
        val pm = context.packageManager
        val sigBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val pi = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val si = pi.signingInfo
            val sigs = if (si?.hasMultipleSigners() == true) si.apkContentsSigners else si?.signingCertificateHistory
            sigs?.firstOrNull()?.toByteArray()
        } else {
            val pi = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            pi.signatures?.firstOrNull()?.toByteArray()
        }
        if (sigBytes == null) "unavailable"
        else MessageDigest.getInstance("SHA-256").digest(sigBytes).joinToString("") { "%02x".format(it) }
    }.getOrDefault("unavailable")

    private fun detectHookingArtifacts(): Boolean = runCatching {
        val mapsFile = File("/proc/self/maps")
        val mapsHit = if (mapsFile.canRead()) {
            mapsFile.useLines { lines ->
                lines.any { ln ->
                    val low = ln.lowercase()
                    HOOKING_LIBS.any { lib -> low.contains(lib) }
                }
            }
        } else false
        if (mapsHit) return@runCatching true
        val fridaDir = File("/data/local/tmp/frida-server")
        fridaDir.exists()
    }.getOrDefault(false)

    private fun detectRootIndicators(): Boolean = runCatching {
        if (Build.TAGS?.contains("test-keys") == true) return@runCatching true
        ROOT_PATHS.any { File(it).exists() }
    }.getOrDefault(false)
}

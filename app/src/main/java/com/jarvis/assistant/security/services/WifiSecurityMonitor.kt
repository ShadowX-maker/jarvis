package com.jarvis.assistant.security.services

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.data.local.TrustedWifiEntity
import com.jarvis.assistant.security.ui.SecurityViewModel

/**
 * Inspects active Wi-Fi connection for encryption strength, captive portal status,
 * and BSSID changes against TrustedWifiEntity to flag potential Evil Twin swaps.
 */
object WifiSecurityMonitor {

    data class WifiInspectionReport(
        val connected: Boolean,
        val ssid: String,
        val bssid: String,
        val encryptionType: String,
        val isCaptivePortal: Boolean,
        val isEvilTwinSuspected: Boolean,
        val riskLevel: String, // SAFE | MEDIUM | HIGH | UNKNOWN
        val summary: String
    )

    fun inspectCurrentWifi(context: Context, trustedList: List<TrustedWifiEntity>): WifiInspectionReport {
        val appContext = context.applicationContext
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNet = cm?.activeNetwork
        val caps = if (activeNet != null) cm.getNetworkCapabilities(activeNet) else null

        if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            return WifiInspectionReport(
                connected = false,
                ssid = "Not on Wi-Fi",
                bssid = "",
                encryptionType = "N/A",
                isCaptivePortal = false,
                isEvilTwinSuspected = false,
                riskLevel = "UNKNOWN",
                summary = "Device is currently offline or using mobile data."
            )
        }

        val captivePortal = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
        val wifiInfo: WifiInfo? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && caps.transportInfo is WifiInfo) {
                caps.transportInfo as WifiInfo
            } else {
                val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                wm?.connectionInfo
            }
        }.getOrNull()

        val rawSsid = wifiInfo?.ssid?.removeSurrounding("\"").orEmpty()
        val ssid = if (rawSsid.isBlank() || rawSsid == "<unknown ssid>") "Hidden / Location needed" else rawSsid
        val bssid = wifiInfo?.bssid?.takeIf { it != "02:00:00:00:00:00" }.orEmpty()

        val encryption = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            when (wifiInfo?.currentSecurityType) {
                WifiInfo.SECURITY_TYPE_OPEN -> "OPEN"
                WifiInfo.SECURITY_TYPE_WEP -> "WEP"
                WifiInfo.SECURITY_TYPE_PSK -> "WPA2-PSK"
                WifiInfo.SECURITY_TYPE_SAE -> "WPA3-SAE"
                WifiInfo.SECURITY_TYPE_EAP, WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE -> "WPA-Enterprise"
                else -> "Unknown"
            }
        } else {
            "WPA/Unknown"
        }

        val trusted = trustedList.firstOrNull { it.ssid.equals(ssid, ignoreCase = true) }
        val evilTwin = trusted != null &&
            bssid.isNotBlank() &&
            trusted.expectedBssid.isNotBlank() &&
            !trusted.expectedBssid.equals(bssid, ignoreCase = true)

        val (risk, summary) = evaluateRisk(encryption, captivePortal, evilTwin, ssid)
        return WifiInspectionReport(
            connected = true,
            ssid = ssid,
            bssid = bssid,
            encryptionType = encryption,
            isCaptivePortal = captivePortal,
            isEvilTwinSuspected = evilTwin,
            riskLevel = risk,
            summary = summary
        )
    }

    internal fun evaluateRisk(
        encryption: String,
        captivePortal: Boolean,
        evilTwin: Boolean,
        ssid: String
    ): Pair<String, String> = when {
        evilTwin -> "HIGH" to "Possible Evil Twin detected! Router BSSID for \"$ssid\" changed from trusted fingerprint."
        encryption == "OPEN" || encryption == "WEP" -> "HIGH" to "Insecure $encryption network. Avoid banking or sensitive logins without a VPN."
        captivePortal -> "MEDIUM" to "Captive portal detected on \"$ssid\". Treat traffic as untrusted until verified."
        encryption == "WPA3-SAE" || encryption == "WPA2-PSK" || encryption == "WPA-Enterprise" ->
            "SAFE" to "Connected to \"$ssid\" using $encryption."
        else -> "MEDIUM" to "Connected to \"$ssid\". Grant Location permission to inspect full SSID/BSSID."
    }

    fun inspectAndLog(context: Context, viewModel: SecurityViewModel): WifiInspectionReport {
        val report = inspectCurrentWifi(context, viewModel.trustedWifis.value)
        if (report.connected && (report.riskLevel == "HIGH" || report.riskLevel == "MEDIUM")) {
            viewModel.logEvent(
                category = SecurityCategory.WIFI,
                severity = if (report.riskLevel == "HIGH") SecuritySeverity.HIGH else SecuritySeverity.MEDIUM,
                title = if (report.isEvilTwinSuspected) "Evil Twin Wi-Fi warning" else "Wi-Fi security alert",
                details = report.summary
            )
        }
        return report
    }
}

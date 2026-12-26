package com.jarvis.assistant.security.domain.scanners

import com.jarvis.assistant.data.JarvisPreferences

/**
 * Safely classifies & pre-scans QR code payloads (URL, UPI, Wi-Fi, SMS/Tel, plain text)
 * WITHOUT ever auto-launching an Intent.
 */
object QrPreScanner {

    data class QrReport(
        val rawPayload: String,
        val payloadType: String, // URL | UPI | WIFI | SMS | TEXT
        val riskVerdict: String, // SAFE | SUSPICIOUS | DANGEROUS
        val summary: String
    )

    fun classify(rawPayload: String): String {
        val clean = rawPayload.trim()
        return when {
            clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true) -> "URL"
            clean.startsWith("upi://", ignoreCase = true) -> "UPI"
            clean.startsWith("WIFI:", ignoreCase = true) -> "WIFI"
            clean.startsWith("SMSTO:", ignoreCase = true) || clean.startsWith("sms:", ignoreCase = true) -> "SMS"
            else -> "TEXT"
        }
    }

    fun inspect(prefs: JarvisPreferences, rawPayload: String): QrReport {
        val clean = rawPayload.trim()
        val type = classify(clean)
        if (clean.isEmpty()) {
            return QrReport("", "TEXT", "SAFE", "No QR payload provided.")
        }

        return when (type) {
            "URL" -> {
                val phish = PhishingAnalyzer.analyze(prefs, clean)
                val summary = buildString {
                    append("URL target inspected safely (not opened).\n")
                    append("Score: ${phish.riskScore}/100\n")
                    append(phish.reason)
                    if (phish.action.isNotBlank()) append("\nAction: ${phish.action}")
                }
                QrReport(clean, type, phish.verdict, summary)
            }
            "UPI" -> {
                val pa = extractQueryParam(clean, "pa").orEmpty()
                val pn = extractQueryParam(clean, "pn").orEmpty()
                val am = extractQueryParam(clean, "am").orEmpty()
                val hasAmount = am.isNotBlank()
                val verdict = if (hasAmount) "SUSPICIOUS" else "SAFE"
                val summary = buildString {
                    append("UPI Payment QR (never pay to RECEIVE money!)\n")
                    append("Payee ID: ${pa.ifBlank { "Unknown" }}\n")
                    if (pn.isNotBlank()) append("Name: $pn\n")
                    append("Preset Amount: ${if (hasAmount) "₹$am (verify carefully!)" else "Not preset"}")
                }
                QrReport(clean, type, verdict, summary)
            }
            "WIFI" -> {
                val ssid = extractWifiField(clean, "S").ifBlank { "Unknown" }
                val auth = extractWifiField(clean, "T").ifBlank { "nopass" }
                val verdict = if (auth.equals("nopass", true) || auth.equals("WEP", true)) "SUSPICIOUS" else "SAFE"
                QrReport(clean, type, verdict, "Wi-Fi Config QR\nSSID: $ssid\nEncryption: $auth")
            }
            "SMS" -> QrReport(
                clean,
                type,
                "SUSPICIOUS",
                "SMS-sending QR detected. Verify recipient and message before sending:\n$clean"
            )
            else -> QrReport(clean, type, "SAFE", "Plain text QR payload:\n$clean")
        }
    }

    private fun extractQueryParam(uri: String, key: String): String? {
        val query = uri.substringAfter("?", missingDelimiterValue = "")
        return query.split("&").firstOrNull { it.startsWith("$key=", ignoreCase = true) }
            ?.substringAfter("=")
    }

    private fun extractWifiField(payload: String, field: String): String {
        val regex = Regex("""(?:^|[;:])$field:([^;]*)""")
        return regex.find(payload)?.groupValues?.getOrNull(1).orEmpty()
    }
}

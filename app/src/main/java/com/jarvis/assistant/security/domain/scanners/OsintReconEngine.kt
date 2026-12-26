package com.jarvis.assistant.security.domain.scanners

import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.tools.TavilySearchHelper
import java.net.InetAddress
import java.net.URL
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

/**
 * OSINT domain reconnaissance engine:
 * - DNS IP resolution via InetAddress
 * - Live SSL certificate issuer & expiry inspection via HttpsURLConnection
 * - Optional Tavily domain/breach reputation summary
 */
object OsintReconEngine {

    data class OsintReport(
        val domain: String,
        val resolvedIps: List<String>,
        val sslValid: Boolean,
        val sslIssuer: String,
        val sslExpires: String,
        val reputationSummary: String
    )

    fun normalizeDomain(raw: String): String =
        raw.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore(":")
            .lowercase(Locale.US)

    fun reconDomain(prefs: JarvisPreferences, rawTarget: String): OsintReport {
        val domain = normalizeDomain(rawTarget)
        if (domain.isBlank() || !domain.contains(".")) {
            return OsintReport(domain.ifBlank { rawTarget }, emptyList(), false, "", "", "Provide a valid domain name (e.g., example.com).")
        }

        val ips = runCatching {
            InetAddress.getAllByName(domain).mapNotNull { it.hostAddress }.distinct().take(6)
        }.getOrDefault(emptyList())

        var sslValid = false
        var sslIssuer = ""
        var sslExpires = ""

        runCatching {
            val conn = URL("https://$domain").openConnection() as HttpsURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.requestMethod = "HEAD"
            conn.connect()
            val cert = conn.serverCertificates.firstOrNull() as? X509Certificate
            if (cert != null) {
                cert.checkValidity()
                sslValid = true
                sslIssuer = cert.issuerX500Principal.name
                sslExpires = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cert.notAfter)
            }
            conn.disconnect()
        }

        val reputation = if (!prefs.getTavilyApiKey().isNullOrBlank()) {
            val tav = TavilySearchHelper.search(prefs, "\"$domain\" security reputation whois breach", includeImages = false)
            if (tav.get("ok")?.asBoolean == true) {
                tav.get("answer")?.asString?.take(360)
                    ?: tav.getAsJsonArray("results")?.take(2)?.joinToString(" | ") {
                        it.asJsonObject.get("snippet")?.asString.orEmpty()
                    }.orEmpty()
            } else ""
        } else {
            "Add Tavily API key in Settings for live web reputation & breach context."
        }

        return OsintReport(
            domain = domain,
            resolvedIps = ips,
            sslValid = sslValid,
            sslIssuer = sslIssuer,
            sslExpires = sslExpires,
            reputationSummary = reputation
        )
    }
}

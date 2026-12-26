package com.jarvis.assistant

import com.jarvis.assistant.security.domain.scanners.FileExtensionWatcher
import com.jarvis.assistant.security.domain.scanners.HashIntegrityChecker
import com.jarvis.assistant.security.domain.scanners.OsintReconEngine
import com.jarvis.assistant.security.domain.scanners.PasswordEntropyChecker
import com.jarvis.assistant.security.domain.scanners.PhishingAnalyzer
import com.jarvis.assistant.security.domain.scanners.QrPreScanner
import com.jarvis.assistant.security.services.ClipboardAutoClearService
import com.jarvis.assistant.security.services.ScamShieldMonitor
import com.jarvis.assistant.security.services.WifiSecurityMonitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File

class SecurityScannersTest {

    @Test
    fun passwordEntropyFlagsWeakAndRewardsStrong() {
        val weak = PasswordEntropyChecker.analyze("password")
        assertEquals("Weak", weak.strength)
        assertTrue(weak.warnings.isNotEmpty())

        val seq = PasswordEntropyChecker.analyze("Abcd1234!")
        assertTrue(seq.warnings.any { it.contains("sequence", ignoreCase = true) })

        val strong = PasswordEntropyChecker.analyze("Tr0ub4dor!9#XqZ2")
        assertTrue(strong.entropyBits >= 75.0)
        assertEquals("Very Strong", strong.strength)
    }

    @Test
    fun hashIntegrityMatchesExpectedAndDetectsMismatch() {
        val input = "friday-cyber-guardian".toByteArray(Charsets.UTF_8)
        val first = HashIntegrityChecker.compute(ByteArrayInputStream(input))
        assertEquals(64, first.sha256.length)
        assertEquals(32, first.md5.length)
        assertNull(first.matchesExpected)

        val matched = HashIntegrityChecker.compute(ByteArrayInputStream(input), first.sha256.uppercase())
        assertEquals(true, matched.matchesExpected)

        val mismatched = HashIntegrityChecker.compute(ByteArrayInputStream(input), "0".repeat(64))
        assertEquals(false, mismatched.matchesExpected)
    }

    @Test
    fun qrPreScannerClassifiesAllPayloadTypes() {
        assertEquals("URL", QrPreScanner.classify("https://example.com/login"))
        assertEquals("UPI", QrPreScanner.classify("upi://pay?pa=shop@upi&pn=Shop"))
        assertEquals("WIFI", QrPreScanner.classify("WIFI:T:WPA;S:HomeNet;P:secret;;"))
        assertEquals("SMS", QrPreScanner.classify("SMSTO:9999999999:Hi"))
        assertEquals("TEXT", QrPreScanner.classify("Hello World"))
    }

    @Test
    fun phishingAnalyzerExtractsUrlsAndParsesJson() {
        val urls = PhishingAnalyzer.extractUrls("Check http://evil.xyz/login and https://safe.org/help.")
        assertEquals(listOf("http://evil.xyz/login", "https://safe.org/help"), urls)

        val parsed = PhishingAnalyzer.parseAiJson(
            """```json
            {"riskScore":88,"verdict":"DANGEROUS","reason":"Phishing domain","action":"Do not open"}
            ```"""
        )
        assertNotNull(parsed)
        assertEquals(88, parsed!!.riskScore)
        assertEquals("DANGEROUS", parsed.verdict)
    }

    @Test
    fun osintNormalizesDomain() {
        assertEquals("example.com", OsintReconEngine.normalizeDomain("https://EXAMPLE.COM:443/path/to/page"))
    }

    @Test
    fun clipboardDetectorSpotsSensitiveTokens() {
        assertEquals("API key", ClipboardAutoClearService.detectSensitiveKind("AIzaSyA1234567890123456789012345"))
        assertEquals("OTP / verification code", ClipboardAutoClearService.detectSensitiveKind("Your OTP is 482913"))
        assertEquals("OTP / verification code", ClipboardAutoClearService.detectSensitiveKind("654321"))
        assertNull(ClipboardAutoClearService.detectSensitiveKind("hello boss"))
    }

    @Test
    fun wifiRiskDetectsEvilTwinAndOpenNetworks() {
        val (twinRisk, _) = WifiSecurityMonitor.evaluateRisk("WPA2-PSK", false, true, "HomeWiFi")
        assertEquals("HIGH", twinRisk)

        val (openRisk, _) = WifiSecurityMonitor.evaluateRisk("OPEN", false, false, "CafeFree")
        assertEquals("HIGH", openRisk)

        val (portalRisk, _) = WifiSecurityMonitor.evaluateRisk("WPA2-PSK", true, false, "Hotel")
        assertEquals("MEDIUM", portalRisk)

        val (safeRisk, _) = WifiSecurityMonitor.evaluateRisk("WPA3-SAE", false, false, "Office")
        assertEquals("SAFE", safeRisk)
    }

    @Test
    fun scamShieldRecognizesRemoteAccessPackages() {
        assertTrue(ScamShieldMonitor.isRemoteAccessPackage("com.anydesk.anydeskandroid"))
        assertTrue(ScamShieldMonitor.isRemoteAccessPackage("com.teamviewer.teamviewer.market.mobile"))
        assertFalse(ScamShieldMonitor.isRemoteAccessPackage("com.google.android.apps.maps"))
    }

    @Test
    fun fileExtensionWatcherFlagsDoubleExtensions() {
        val dir = createTempDir("friday_fw_test")
        try {
            val bad = File(dir, "invoice.pdf.apk").apply { writeText("x") }
            val risky = File(dir, "update.apk").apply { writeText("x") }
            val clean = File(dir, "notes.txt").apply { writeText("x") }
            val flagged = FileExtensionWatcher.evaluateFileNames(arrayOf(bad, risky, clean))
            assertEquals(2, flagged.size)
            assertEquals("HIGH", flagged.first { it.name == "invoice.pdf.apk" }.severity)
            assertEquals("MEDIUM", flagged.first { it.name == "update.apk" }.severity)
        } finally {
            dir.deleteRecursively()
        }
    }
}

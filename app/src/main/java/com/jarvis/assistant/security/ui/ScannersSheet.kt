package com.jarvis.assistant.security.ui

import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.jarvis.assistant.data.JarvisPreferences
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.domain.scanners.ApkQuickInspector
import com.jarvis.assistant.security.domain.scanners.ExifScrubber
import com.jarvis.assistant.security.domain.scanners.FileExtensionWatcher
import com.jarvis.assistant.security.domain.scanners.HashIntegrityChecker
import com.jarvis.assistant.security.domain.scanners.OsintReconEngine
import com.jarvis.assistant.security.domain.scanners.PasswordEntropyChecker
import com.jarvis.assistant.security.domain.scanners.PhishingAnalyzer
import com.jarvis.assistant.security.domain.scanners.QrPreScanner
import com.jarvis.assistant.security.services.WifiSecurityMonitor
import com.jarvis.assistant.ui.settings.JarvisCard
import com.jarvis.assistant.ui.settings.SettingsTopBar
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class ScannerTab(val label: String) {
    PHISHING("Link/SMS"),
    QR("QR Guard"),
    OSINT("OSINT"),
    APK("APK/Files"),
    HASH("Hash"),
    PASSWORD("Password"),
    EXIF("EXIF"),
    WIFI("Wi-Fi")
}

/**
 * Obsidian HUD Scanners Hub housing all Cyber Guardian local + cloud security utilities:
 * Phishing Link/SMS Analyzer, QR Pre-Scanner, OSINT Domain Recon, APK & File Watcher,
 * SHA-256/MD5 Hash Integrity Checker, 100% Offline Password Entropy Checker,
 * EXIF Metadata Scrubber, and Wi-Fi / Evil Twin Inspector.
 */
@Composable
fun ScannersSheet(
    viewModel: SecurityViewModel,
    prefs: JarvisPreferences,
    onBack: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val trustedWifis by viewModel.trustedWifis.collectAsState()

    var activeTab by remember { mutableStateOf(ScannerTab.PHISHING) }

    // Phishing state
    var phishInput by remember { mutableStateOf("") }
    var phishBusy by remember { mutableStateOf(false) }
    var phishResult by remember { mutableStateOf<PhishingAnalyzer.PhishingResult?>(null) }

    // QR state
    var qrInput by remember { mutableStateOf("") }
    var qrBusy by remember { mutableStateOf(false) }
    var qrReport by remember { mutableStateOf<QrPreScanner.QrReport?>(null) }

    // OSINT state
    var osintInput by remember { mutableStateOf("") }
    var osintBusy by remember { mutableStateOf(false) }
    var osintReport by remember { mutableStateOf<OsintReconEngine.OsintReport?>(null) }

    // APK / File Watcher state
    var apkReport by remember { mutableStateOf<ApkQuickInspector.ApkReport?>(null) }
    var fileAlerts by remember { mutableStateOf<List<FileExtensionWatcher.FlaggedFile>?>(null) }

    // Hash state
    var expectedHash by remember { mutableStateOf("") }
    var hashResult by remember { mutableStateOf<HashIntegrityChecker.HashResult?>(null) }
    var hashError by remember { mutableStateOf<String?>(null) }

    // Password state (NEVER sent to network or DB)
    var passwordInput by remember { mutableStateOf("") }
    val passwordReport = remember(passwordInput) { PasswordEntropyChecker.analyze(passwordInput) }

    // EXIF state
    var exifMessage by remember { mutableStateOf<String?>(null) }

    // Wi-Fi state
    var wifiReport by remember { mutableStateOf<WifiSecurityMonitor.WifiInspectionReport?>(null) }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val report = withContext(Dispatchers.IO) {
                runCatching {
                    val temp = File(context.cacheDir, "inspect_${System.currentTimeMillis()}.apk")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        temp.outputStream().use { out -> input.copyTo(out) }
                    }
                    val rep = ApkQuickInspector.inspect(context, temp.absolutePath)
                    temp.delete()
                    rep
                }.getOrElse { ApkQuickInspector.ApkReport(ok = false, error = it.message ?: "Failed to read APK.") }
            }
            apkReport = report
            if (report.ok) {
                viewModel.logEvent(
                    category = SecurityCategory.APK,
                    severity = when (report.riskLevel) {
                        "HIGH" -> SecuritySeverity.HIGH
                        "MEDIUM" -> SecuritySeverity.MEDIUM
                        else -> SecuritySeverity.INFO
                    },
                    title = "APK inspected: ${report.packageName}",
                    details = "Risk ${report.riskLevel} · ${report.permissions.size} dangerous permission(s)."
                )
            }
        }
    }

    val hashPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            hashError = null
            HashIntegrityChecker.hashUri(context, uri, expectedHash)
                .onSuccess { hashResult = it }
                .onFailure { hashError = it.message ?: "Hash calculation failed." }
        }
    }

    val exifPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                ExifScrubber.scrubToCleanCacheFile(context, uri)
            }
            res.onSuccess { cleanFile ->
                exifMessage = "EXIF stripped cleanly (${cleanFile.length() / 1024} KB). Ready to share."
                runCatching {
                    val shareUri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        cleanFile
                    )
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/jpeg"
                        putExtra(Intent.EXTRA_STREAM, shareUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share Clean Image"))
                }.onFailure {
                    exifMessage = "EXIF stripped to cache (${cleanFile.name}). FileProvider not configured for auto-share."
                }
            }.onFailure {
                exifMessage = "EXIF scrub failed: ${it.message}"
            }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = palette.divider,
        focusedTextColor = palette.primary,
        unfocusedTextColor = palette.primary,
        cursorColor = palette.accent
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp)
    ) {
        SettingsTopBar(title = "Security Scanners", backLabel = "back", onBack = onBack)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ScannerTab.entries.forEach { tab ->
                val active = activeTab == tab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (active) palette.accent else palette.surfaceVariant)
                        .border(1.dp, if (active) palette.accent else palette.divider, RoundedCornerShape(20.dp))
                        .clickable { activeTab = tab }
                        .padding(horizontal = 13.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = tab.label,
                        style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (active) palette.primary else palette.secondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        when (activeTab) {
            ScannerTab.PHISHING -> JarvisCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("PHISHING LINK & SMS ANALYZER", style = JarvisTypography.statusMono, color = palette.cyan)
                    OutlinedTextField(
                        value = phishInput,
                        onValueChange = { phishInput = it },
                        placeholder = { Text("Paste suspicious SMS, link, or email text", color = palette.textMuted) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        colors = fieldColors
                    )
                    ScannerActionButton(if (phishBusy) "Analyzing..." else "Scan Threat", palette.accent) {
                        if (phishBusy || phishInput.isBlank()) return@ScannerActionButton
                        phishBusy = true
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { PhishingAnalyzer.analyze(prefs, phishInput) }
                            phishResult = res
                            phishBusy = false
                            viewModel.logEvent(
                                category = SecurityCategory.PHISHING,
                                severity = when (res.verdict) {
                                    "DANGEROUS" -> SecuritySeverity.HIGH
                                    "SUSPICIOUS" -> SecuritySeverity.MEDIUM
                                    else -> SecuritySeverity.INFO
                                },
                                title = "Phishing scan: ${res.verdict} (${res.riskScore}/100)",
                                details = res.reason
                            )
                        }
                    }
                    phishResult?.let { res ->
                        val c = verdictColor(res.verdict, palette.success, palette.warning, palette.accent)
                        ResultBlock(res.verdict + " · " + res.riskScore + "/100", res.reason + "\n\nAction: " + res.action, c)
                        if (res.expandedUrls.isNotEmpty()) {
                            Text("Expanded URLs:\n" + res.expandedUrls.joinToString("\n"), style = JarvisTypography.statusMono.copy(fontSize = 10.sp), color = palette.textMuted)
                        }
                    }
                }
            }

            ScannerTab.QR -> JarvisCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("QR CODE PRE-SCANNER (SAFE INSPECT)", style = JarvisTypography.statusMono, color = palette.cyan)
                    Text(
                        "Paste decoded QR content to inspect URL/UPI/Wi-Fi payloads without auto-launching.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary
                    )
                    OutlinedTextField(
                        value = qrInput,
                        onValueChange = { qrInput = it },
                        placeholder = { Text("https://... or upi://pay?... or WIFI:T:WPA;...", color = palette.textMuted) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        colors = fieldColors
                    )
                    ScannerActionButton(if (qrBusy) "Inspecting..." else "Inspect QR Payload", palette.cyan) {
                        if (qrBusy || qrInput.isBlank()) return@ScannerActionButton
                        qrBusy = true
                        scope.launch {
                            qrReport = withContext(Dispatchers.IO) { QrPreScanner.inspect(prefs, qrInput) }
                            qrBusy = false
                        }
                    }
                    qrReport?.let { rep ->
                        val c = verdictColor(rep.riskVerdict, palette.success, palette.warning, palette.accent)
                        ResultBlock("TYPE: ${rep.payloadType} · ${rep.riskVerdict}", rep.summary, c)
                        if (rep.payloadType == "URL" && rep.riskVerdict != "DANGEROUS") {
                            ScannerActionButton("Open URL Explicitly", palette.warning) {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rep.rawPayload.trim())))
                                }
                            }
                        }
                    }
                }
            }

            ScannerTab.OSINT -> JarvisCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("OSINT DOMAIN & SSL RECON", style = JarvisTypography.statusMono, color = palette.cyan)
                    OutlinedTextField(
                        value = osintInput,
                        onValueChange = { osintInput = it },
                        placeholder = { Text("example.com or https://example.com", color = palette.textMuted) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = fieldColors
                    )
                    ScannerActionButton(if (osintBusy) "Querying..." else "Run Recon", palette.cyan) {
                        if (osintBusy || osintInput.isBlank()) return@ScannerActionButton
                        osintBusy = true
                        scope.launch {
                            val rep = withContext(Dispatchers.IO) { OsintReconEngine.reconDomain(prefs, osintInput) }
                            osintReport = rep
                            osintBusy = false
                            viewModel.logEvent(
                                category = SecurityCategory.OSINT,
                                severity = SecuritySeverity.INFO,
                                title = "OSINT recon: ${rep.domain}",
                                details = "IPs=${rep.resolvedIps.size} · SSL valid=${rep.sslValid}"
                            )
                        }
                    }
                    osintReport?.let { rep ->
                        val body = buildString {
                            append("IPs: ").append(if (rep.resolvedIps.isEmpty()) "Unresolved" else rep.resolvedIps.joinToString(", "))
                            append("\nSSL: ").append(if (rep.sslValid) "Valid" else "Invalid / Unavailable")
                            if (rep.sslIssuer.isNotBlank()) append("\nIssuer: ").append(rep.sslIssuer)
                            if (rep.sslExpires.isNotBlank()) append("\nExpires: ").append(rep.sslExpires)
                            if (rep.reputationSummary.isNotBlank()) append("\n\n").append(rep.reputationSummary)
                        }
                        ResultBlock(rep.domain, body, if (rep.sslValid) palette.success else palette.warning)
                    }
                }
            }

            ScannerTab.APK -> JarvisCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("APK INSPECTOR & DOWNLOAD WATCHER", style = JarvisTypography.statusMono, color = palette.cyan)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.weight(1f)) {
                            ScannerActionButton("Pick .APK", palette.accent) { apkPicker.launch("*/*") }
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            ScannerActionButton("Scan Downloads", palette.warning) {
                                scope.launch {
                                    fileAlerts = withContext(Dispatchers.IO) {
                                        FileExtensionWatcher.scanDownloads()
                                    }
                                }
                            }
                        }
                    }
                    apkReport?.let { rep ->
                        if (!rep.ok) {
                            ResultBlock("PARSE ERROR", rep.error, palette.error)
                        } else {
                            val c = verdictColor(
                                if (rep.riskLevel == "HIGH") "DANGEROUS" else if (rep.riskLevel == "MEDIUM") "SUSPICIOUS" else "SAFE",
                                palette.success, palette.warning, palette.accent
                            )
                            val body = "Version: ${rep.versionName}\nCert SHA-256: ${rep.certSha256}\nPermissions: ${rep.permissions.ifEmpty { listOf("None dangerous") }.joinToString(", ")}"
                            ResultBlock("${rep.packageName} · ${rep.riskLevel}", body, c)
                        }
                    }
                    fileAlerts?.let { list ->
                        if (list.isEmpty()) {
                            ResultBlock("DOWNLOADS CLEAN", "No suspicious double-extension or risky archive files found.", palette.success)
                        } else {
                            ResultBlock(
                                "${list.size} FILE ALERT(S)",
                                list.joinToString("\n") { "• ${it.name} (${it.severity}) — ${it.reason}" },
                                palette.warning
                            )
                        }
                    }
                }
            }

            ScannerTab.HASH -> JarvisCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("SHA-256 / MD5 INTEGRITY CHECKER", style = JarvisTypography.statusMono, color = palette.cyan)
                    OutlinedTextField(
                        value = expectedHash,
                        onValueChange = { expectedHash = it },
                        placeholder = { Text("Optional expected SHA-256 or MD5 hash", color = palette.textMuted) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = fieldColors
                    )
                    ScannerActionButton("Pick File & Hash", palette.cyan) { hashPicker.launch("*/*") }
                    hashError?.let { ResultBlock("ERROR", it, palette.error) }
                    hashResult?.let { hr ->
                        val status = when (hr.matchesExpected) {
                            true -> "MATCH" to palette.success
                            false -> "MISMATCH" to palette.accent
                            null -> "HASH COMPUTED" to palette.cyan
                        }
                        ResultBlock(status.first, "SHA-256:\n${hr.sha256}\n\nMD5:\n${hr.md5}", status.second)
                    }
                }
            }

            ScannerTab.PASSWORD -> JarvisCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("OFFLINE PASSWORD ENTROPY (LOCAL ONLY)", style = JarvisTypography.statusMono, color = palette.success)
                    Text(
                        "100% offline math. Never sent to Gemini, Groq, Tavily, or database.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary
                    )
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        placeholder = { Text("Test a password locally...", color = palette.textMuted) },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = fieldColors
                    )
                    val c = when (passwordReport.strength) {
                        "Very Strong", "Strong" -> palette.success
                        "Fair" -> palette.warning
                        else -> palette.accent
                    }
                    val detail = "Entropy: %.1f bits\nCrack estimate (10B/s GPU): %s".format(
                        passwordReport.entropyBits,
                        passwordReport.crackTimeEstimate
                    ) + if (passwordReport.warnings.isNotEmpty()) "\n\n• " + passwordReport.warnings.joinToString("\n• ") else ""
                    ResultBlock(passwordReport.strength.uppercase(), detail, c)
                }
            }

            ScannerTab.EXIF -> JarvisCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("EXIF METADATA SCRUBBER", style = JarvisTypography.statusMono, color = palette.cyan)
                    Text(
                        "Strips GPS coordinates, camera make/model, and capture timestamps into a clean cache copy before sharing.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary
                    )
                    ScannerActionButton("Pick Image & Scrub EXIF", palette.cyan) { exifPicker.launch("image/*") }
                    exifMessage?.let { ResultBlock("EXIF STATUS", it, palette.success) }
                }
            }

            ScannerTab.WIFI -> JarvisCard {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("WI-FI & EVIL TWIN INSPECTOR", style = JarvisTypography.statusMono, color = palette.cyan)
                    ScannerActionButton("Inspect Current Wi-Fi", palette.cyan) {
                        wifiReport = WifiSecurityMonitor.inspectAndLog(context, viewModel)
                    }
                    wifiReport?.let { rep ->
                        val c = verdictColor(
                            when (rep.riskLevel) {
                                "HIGH" -> "DANGEROUS"
                                "MEDIUM" -> "SUSPICIOUS"
                                else -> "SAFE"
                            },
                            palette.success, palette.warning, palette.accent
                        )
                        val body = "SSID: ${rep.ssid}\nBSSID: ${rep.bssid.ifBlank { "Hidden" }}\nEncryption: ${rep.encryptionType}\nCaptive Portal: ${rep.isCaptivePortal}\n\n${rep.summary}"
                        ResultBlock("RISK: ${rep.riskLevel}", body, c)
                        if (rep.connected && rep.bssid.isNotBlank() && !rep.isEvilTwinSuspected) {
                            ScannerActionButton("Trust This Router BSSID", palette.success) {
                                viewModel.trustWifi(rep.ssid, rep.bssid, rep.encryptionType)
                            }
                        }
                    }
                    if (trustedWifis.isNotEmpty()) {
                        Text(
                            "Trusted networks (${trustedWifis.size}): " + trustedWifis.joinToString(", ") { it.ssid },
                            style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                            color = palette.textMuted
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

private fun verdictColor(verdict: String, safe: Color, warn: Color, danger: Color): Color = when (verdict.uppercase()) {
    "SAFE", "LOW" -> safe
    "SUSPICIOUS", "MEDIUM" -> warn
    else -> danger
}

@Composable
private fun ScannerActionButton(label: String, color: Color, onClick: () -> Unit) {
    val palette = LocalJarvisPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp)
    ) {
        Text(label, style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = color)
    }
}

@Composable
private fun ResultBlock(header: String, body: String, color: Color) {
    val palette = LocalJarvisPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Text(header, style = JarvisTypography.statusMono.copy(fontWeight = FontWeight.Bold), color = color)
        Spacer(modifier = Modifier.height(6.dp))
        Text(body, style = JarvisTypography.bodySmall, color = palette.primary)
    }
}

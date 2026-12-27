package com.jarvis.assistant.security.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.net.VpnService
import android.os.BatteryManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvis.assistant.security.data.local.EncryptedVaultManager
import com.jarvis.assistant.security.data.local.SecurityCategory
import com.jarvis.assistant.security.data.local.SecuritySeverity
import com.jarvis.assistant.security.domain.scanners.FileExtensionWatcher
import com.jarvis.assistant.security.services.LocalDnsMonitorService
import com.jarvis.assistant.security.services.ScamShieldMonitor
import com.jarvis.assistant.security.services.WifiSecurityMonitor
import com.jarvis.assistant.ui.settings.HairlineDivider
import com.jarvis.assistant.ui.settings.JarvisCard
import com.jarvis.assistant.ui.settings.MonochromeSwitch
import com.jarvis.assistant.ui.settings.SettingsTopBar
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Upgraded Obsidian HUD Cyber Guardian / Security Center (replaces/enhances PrivacyShieldView).
 * Includes: circular score gauge, Panic Action Row, Ghost Beacon card, collapsible toggle groups,
 * 2FA checklist, SAF Documents folder, Diagnostics, and 7-day Incident Log Timeline.
 */
@Composable
fun SecurityCenterScreen(
    viewModel: SecurityViewModel,
    hasApiKey: Boolean,
    docsFolderUri: String?,
    onPickDocsFolder: () -> Unit,
    onClearDocsFolder: () -> Unit,
    onRunDiagnostics: () -> String,
    onBack: () -> Unit,
    onOpenScanners: () -> Unit = {},
    onOpenPermissionAudit: () -> Unit = {},
    onTriggerLockdown: () -> Unit = {},
    onOpenVoiceUnlock: () -> Unit = {},
    onOpenVoiceProfiles: () -> Unit = {},
    onOpenSentryGuard: () -> Unit = {}
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val score by viewModel.securityScore.collectAsState()
    val summary by viewModel.briefingSummary.collectAsState()
    val toggles by viewModel.toggles.collectAsState()
    val logs by viewModel.recentLogs.collectAsState()
    val vips by viewModel.vipContacts.collectAsState()
    val blockedApps by viewModel.blockedApps.collectAsState()
    val checklist by viewModel.checklist.collectAsState()

    var ghostSheetOpen by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var diagSummary by remember { mutableStateOf<String?>(null) }

    var expandThreat by remember { mutableStateOf(true) }
    var expandDevice by remember { mutableStateOf(false) }
    var expandNetwork by remember { mutableStateOf(false) }
    var expandBanking by remember { mutableStateOf(false) }
    var expandChecklist by remember { mutableStateOf(false) }

    val ghostPermissions = remember {
        arrayOf(
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.SEND_SMS,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.CAMERA,
            Manifest.permission.READ_PHONE_STATE
        )
    }
    val ghostPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.count { it.value }
        val total = results.size
        statusBanner = if (granted == total) {
            "Ghost Beacon permissions ready ($granted/$total)."
        } else {
            "Ghost Beacon enabled ($granted/$total perms granted). Grant missing perms in App Settings for full recovery."
        }
    }

    val vpnLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            runCatching {
                context.startService(Intent(context, LocalDnsMonitorService::class.java))
                viewModel.setToggle(EncryptedVaultManager.TOGGLE_DNS_MONITOR, true)
                statusBanner = "Local DNS Guard VPN started."
            }.onFailure {
                viewModel.setToggle(EncryptedVaultManager.TOGGLE_DNS_MONITOR, false)
                statusBanner = "Could not start Local DNS Guard: ${it.message}"
            }
        } else {
            viewModel.setToggle(EncryptedVaultManager.TOGGLE_DNS_MONITOR, false)
            statusBanner = "VPN permission cancelled — Local DNS Guard stayed off."
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            if (toggles.scamShieldEnabled) {
                runCatching { ScamShieldMonitor.runAudit(context, viewModel) }
            }
            if (toggles.wifiMonitorEnabled) {
                runCatching { WifiSecurityMonitor.inspectAndLog(context, viewModel) }
            }
            if (toggles.fileWatcherEnabled) {
                val flagged = runCatching { FileExtensionWatcher.scanDownloads() }.getOrDefault(emptyList())
                val high = flagged.filter { it.severity == "HIGH" }
                if (high.isNotEmpty()) {
                    viewModel.logEvent(
                        category = SecurityCategory.APK,
                        severity = SecuritySeverity.HIGH,
                        title = "${high.size} suspicious download(s) spotted",
                        details = high.take(3).joinToString(", ") { it.name }
                    )
                }
            }
        }
    }

    val scoreColor = when {
        score >= 80 -> palette.success
        score >= 55 -> palette.warning
        else -> palette.accent
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SettingsTopBar(title = "Cyber Guardian", backLabel = "back", onBack = onBack)

        // 1. Header Card — Circular Cyber Guardian Score Gauge
        JarvisCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(104.dp)) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val sw = 9.dp.toPx()
                        val inset = sw / 2f + 4.dp.toPx()
                        val sz = Size(size.width - inset * 2, size.height - inset * 2)
                        drawArc(palette.divider, -90f, 360f, false, Offset(inset, inset), sz, style = Stroke(sw, cap = StrokeCap.Round))
                        drawArc(
                            brush = Brush.sweepGradient(listOf(scoreColor, scoreColor.copy(alpha = 0.7f), scoreColor)),
                            startAngle = -90f,
                            sweepAngle = 360f * (score / 100f),
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = sz,
                            style = Stroke(sw, cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$score", style = JarvisTypography.displayTitle.copy(fontSize = 26.sp), color = palette.primary)
                        Text(summary.statusLabel.uppercase(), style = JarvisTypography.statusMono.copy(fontSize = 8.sp), color = scoreColor)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("SECURITY SCORE", style = JarvisTypography.statusMono, color = palette.cyan)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("${summary.activeShieldsCount}/${summary.totalShieldsCount} shields active", style = JarvisTypography.titleLight, color = palette.primary)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (summary.unresolvedCriticalOrHighCount > 0)
                            "${summary.unresolvedCriticalOrHighCount} high/critical alert(s) unresolved"
                        else
                            "No unresolved critical alerts",
                        style = JarvisTypography.bodySmall,
                        color = if (summary.unresolvedCriticalOrHighCount > 0) palette.accent else palette.success
                    )
                    Text(
                        text = if (hasApiKey) "AES-256 Vault sealed" else "Set Gemini key to enable AI scans",
                        style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                        color = palette.textMuted
                    )
                }
            }
        }

        if (statusBanner != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.accentContainer)
                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(statusBanner.orEmpty(), style = JarvisTypography.bodySmall, color = palette.cyan)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 2. Panic Action Row: Scan Link | App Audit | Lockdown Mode
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PanicPill("Scanners", palette.cyan, Modifier.weight(1f), onOpenScanners)
            PanicPill("App Audit", palette.warning, Modifier.weight(1f), onOpenPermissionAudit)
            PanicPill("Lockdown", palette.accent, Modifier.weight(1f)) {
                onTriggerLockdown()
                statusBanner = "Lockdown event logged. Use Settings panels to finish toggling radios."
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        JarvisCard(elevated = false) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenVoiceUnlock)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Voice Lock & Unlock Calibration",
                        color = palette.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Encrypted Pattern/PIN · MIUI/HyperOS gesture setup",
                        color = palette.secondary,
                        fontSize = 11.sp
                    )
                }
                Text("Open →", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        JarvisCard(elevated = false) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenVoiceProfiles)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Voice ID & Family Profiles",
                        color = palette.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Offline speaker verification · Role-based permissions",
                        color = palette.secondary,
                        fontSize = 11.sp
                    )
                }
                Text("Open →", color = palette.success, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        JarvisCard(elevated = false) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSentryGuard)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Sentry Guard (Anti-Touch)",
                        color = palette.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Motion · Charger Unplug · Silent intruder front photo",
                        color = palette.secondary,
                        fontSize = 11.sp
                    )
                }
                Text("Open →", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3. Ghost Beacon Card (Anti-Theft)
        JarvisCard(elevated = toggles.ghostBeaconEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { ghostSheetOpen = true }
                    .padding(15.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.accentContainer)
                            .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    ) {
                        Icon(JarvisIcons.Shield, contentDescription = null, tint = palette.accent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("Ghost Beacon (Anti-Theft)", style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold), color = palette.primary)
                        Text(
                            text = "${vips.size}/3 VIP numbers · Trigger ${if (viewModel.vault.hasTriggerPhrase()) "set" else "missing"}",
                            style = JarvisTypography.bodySmall,
                            color = palette.secondary
                        )
                    }
                }
                Text(
                    text = if (toggles.ghostBeaconEnabled) "ON" else "SETUP",
                    style = JarvisTypography.statusMono.copy(fontWeight = FontWeight.Bold),
                    color = if (toggles.ghostBeaconEnabled) palette.success else palette.cyan
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 4. Collapsible Toggle Sections
        CollapsibleHeader("THREAT & SCAM DEFENSE", expandThreat) { expandThreat = !expandThreat }
        if (expandThreat) {
            JarvisCard {
                SecurityToggleRow("Phishing Link & SMS Guard", toggles.phishingGuardEnabled) {
                    viewModel.setToggle(EncryptedVaultManager.TOGGLE_PHISHING_GUARD, it)
                }
                HairlineDivider()
                SecurityToggleRow("Banking & Payment App Shield", toggles.bankingShieldEnabled) {
                    viewModel.setToggle(EncryptedVaultManager.TOGGLE_BANKING_SHIELD, it)
                }
                HairlineDivider()
                SecurityToggleRow("Remote-Access Scam Shield", toggles.scamShieldEnabled) {
                    viewModel.setToggle(EncryptedVaultManager.TOGGLE_SCAM_SHIELD, it)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        CollapsibleHeader("DEVICE & PRIVACY GUARDS", expandDevice) { expandDevice = !expandDevice }
        if (expandDevice) {
            JarvisCard {
                SecurityToggleRow("Clipboard Auto-Clear (${toggles.clipboardTimeoutSec}s)", toggles.clipboardClearEnabled) {
                    viewModel.setToggle(EncryptedVaultManager.TOGGLE_CLIPBOARD_CLEAR, it)
                }
                if (toggles.clipboardClearEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(30, 45, 60).forEach { sec ->
                            val selected = toggles.clipboardTimeoutSec == sec
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) palette.accent.copy(alpha = 0.2f) else palette.background)
                                    .border(1.dp, if (selected) palette.accent else palette.divider, RoundedCornerShape(10.dp))
                                    .clickable { viewModel.setClipboardTimeoutSec(sec) }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${sec}s",
                                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                                    color = if (selected) palette.accent else palette.secondary
                                )
                            }
                        }
                    }
                }
                HairlineDivider()
                SecurityToggleRow("File Extension Watcher", toggles.fileWatcherEnabled) {
                    viewModel.setToggle(EncryptedVaultManager.TOGGLE_FILE_WATCHER, it)
                }
                HairlineDivider()
                SecurityToggleRow("USB Charging Data Guard", toggles.usbGuardEnabled) {
                    viewModel.setToggle(EncryptedVaultManager.TOGGLE_USB_GUARD, it)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        CollapsibleHeader("NETWORK & RF DEFENSE", expandNetwork) { expandNetwork = !expandNetwork }
        if (expandNetwork) {
            JarvisCard {
                SecurityToggleRow("Wi-Fi Security & Evil Twin Check", toggles.wifiMonitorEnabled) {
                    viewModel.setToggle(EncryptedVaultManager.TOGGLE_WIFI_MONITOR, it)
                }
                HairlineDivider()
                SecurityToggleRow("Local DNS Monitor (VPN)", toggles.dnsMonitorEnabled) { enabled ->
                    if (enabled) {
                        val prep = runCatching { VpnService.prepare(context) }.getOrNull()
                        if (prep != null) {
                            vpnLauncher.launch(prep)
                        } else {
                            runCatching {
                                context.startService(Intent(context, LocalDnsMonitorService::class.java))
                                viewModel.setToggle(EncryptedVaultManager.TOGGLE_DNS_MONITOR, true)
                                statusBanner = "Local DNS Guard VPN started."
                            }.onFailure {
                                statusBanner = "VPN service error: ${it.message}"
                            }
                        }
                    } else {
                        runCatching {
                            context.startService(Intent(context, LocalDnsMonitorService::class.java).apply {
                                action = LocalDnsMonitorService.ACTION_STOP
                            })
                        }
                        viewModel.setToggle(EncryptedVaultManager.TOGGLE_DNS_MONITOR, false)
                        statusBanner = "Local DNS Guard VPN stopped."
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        CollapsibleHeader("BANKING & UPI SHIELD APPS (${blockedApps.count { it.shieldEnabled }}/${blockedApps.size})", expandBanking) {
            expandBanking = !expandBanking
        }
        if (expandBanking) {
            JarvisCard {
                blockedApps.forEachIndexed { idx, app ->
                    SecurityToggleRow(app.appName, app.shieldEnabled) { enabled ->
                        viewModel.toggleBlockedApp(app.packageName, app.appName, enabled)
                    }
                    if (idx < blockedApps.lastIndex) HairlineDivider()
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        CollapsibleHeader("2FA & HYGIENE CHECKLIST (${checklist.count { it.isCompleted }}/${checklist.size})", expandChecklist) {
            expandChecklist = !expandChecklist
        }
        if (expandChecklist) {
            JarvisCard {
                checklist.forEachIndexed { idx, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.toggleChecklistItem(item.id, !item.isCompleted) }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(if (item.isCompleted) palette.success else Color.Transparent)
                                .border(1.5.dp, if (item.isCompleted) palette.success else palette.cyan, CircleShape)
                        ) {
                            if (item.isCompleted) Text("✓", style = JarvisTypography.statusMono.copy(fontSize = 10.sp), color = Color.Black)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(item.title, style = JarvisTypography.bodyLight, color = palette.primary)
                    }
                    if (idx < checklist.lastIndex) HairlineDivider(Modifier.padding(start = 46.dp))
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 4b. App Hardening & Integrity Status
        val integrityReport = remember {
            com.jarvis.assistant.security.hardening.IntegrityGuard.verify(context, viewModel.vault)
        }
        val lockReady = remember {
            com.jarvis.assistant.security.hardening.DeviceLockGate.isDeviceSecure(context)
        }
        JarvisCard {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("APP HARDENING & INTEGRITY", style = JarvisTypography.statusMono, color = palette.cyan)
                Text(
                    text = if (integrityReport.isClean) "Runtime Clean · Cert verified" else "Warning: ${integrityReport.tamperSignals.joinToString("; ")}",
                    style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = if (integrityReport.isClean) palette.success else palette.accent
                )
                Text(
                    text = "Cert SHA-256: ${integrityReport.certSha256.take(18)}... · HTTPS-Only · R8 Release",
                    style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                    color = palette.textMuted
                )
                Text(
                    text = "Debugger: ${integrityReport.debuggerAttached} · Hooking: ${integrityReport.hookingDetected} · Root: ${integrityReport.rootIndicatorsFound} · Lock: ${if (lockReady) "Ready" else "Unset"}",
                    style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                    color = palette.secondary
                )
                var appLockEnabled by remember {
                    mutableStateOf(viewModel.vault.getBoolean(EncryptedVaultManager.TOGGLE_APP_LOCK, false))
                }
                HairlineDivider()
                SecurityToggleRow("App & Vault Lock (Biometric/PIN)", appLockEnabled) { enabled ->
                    if (enabled && !lockReady) {
                        statusBanner = "Set a phone PIN/Fingerprint lock in Android Settings first."
                    } else {
                        viewModel.vault.putBoolean(EncryptedVaultManager.TOGGLE_APP_LOCK, enabled)
                        appLockEnabled = enabled
                        statusBanner = if (enabled) "Sensitive screens (API Keys & Security) locked." else "App & Vault Lock turned off."
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 5. SAF Documents Folder + Diagnostics
        JarvisCard {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(if (docsFolderUri != null) "Documents Folder Ready" else "Pick Documents Folder (SAF)", style = JarvisTypography.labelLarge, color = palette.primary)
                    Text("Powers Doc Brain RAG (no full storage perm)", style = JarvisTypography.bodySmall.copy(fontSize = 11.sp), color = palette.secondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (docsFolderUri != null) {
                        Text("Clear", style = JarvisTypography.labelMedium, color = palette.error, modifier = Modifier.clickable(onClick = onClearDocsFolder))
                    }
                    Text(
                        text = if (docsFolderUri != null) "Change" else "Pick",
                        style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.cyan,
                        modifier = Modifier.clickable(onClick = onPickDocsFolder)
                    )
                }
            }
            HairlineDivider()
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Device Diagnostics", style = JarvisTypography.labelLarge, color = palette.primary)
                    Text(diagSummary ?: "Thermals, RAM, storage & network check", style = JarvisTypography.bodySmall.copy(fontSize = 11.sp), color = palette.secondary)
                }
                Text(
                    text = "Run",
                    style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.cyan,
                    modifier = Modifier.clickable { diagSummary = onRunDiagnostics() }
                )
            }
            HairlineDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${context.packageName}")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            })
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Open Android App Settings", style = JarvisTypography.labelLarge, color = palette.primary)
                Icon(JarvisIcons.ChevronRight, contentDescription = null, tint = palette.iconInactive, modifier = Modifier.size(16.dp))
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 6. 7-Day Incident Log Timeline
        IncidentLogTimeline(
            logs = logs,
            onResolveLog = { id -> viewModel.resolveLog(id) },
            onExportJson = {
                val json = viewModel.exportLogsJson()
                clipboard.setText(AnnotatedString(json))
                statusBanner = "Copied ${logs.size} incident log(s) JSON to clipboard."
            },
            onClearLogs = { viewModel.clearLogs() }
        )

        Spacer(modifier = Modifier.height(20.dp))
    }

    if (ghostSheetOpen) {
        GhostBeaconSetupSheet(
            enabled = toggles.ghostBeaconEnabled,
            hasTriggerPhrase = viewModel.vault.hasTriggerPhrase(),
            vipContacts = vips,
            initialTelegramToken = viewModel.vault.getTelegramBotToken(),
            initialTelegramChatId = viewModel.vault.getTelegramChatId(),
            onToggleEnabled = { enable ->
                viewModel.setToggle(EncryptedVaultManager.TOGGLE_GHOST_BEACON, enable)
                if (enable) {
                    val missing = ghostPermissions.filter {
                        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                    }
                    if (missing.isNotEmpty()) {
                        ghostPermLauncher.launch(missing.toTypedArray())
                    } else {
                        statusBanner = "Ghost Beacon active — all recovery permissions granted."
                    }
                }
            },
            onAddVip = { name, phone -> viewModel.addVipContact(name, phone) },
            onRemoveVip = { id -> viewModel.removeVipContact(id) },
            onSaveTriggerPhrase = { phrase -> viewModel.saveGhostBeaconTrigger(phrase) },
            onSaveTelegram = { tok, chat -> viewModel.saveTelegramDelivery(tok, chat) },
            onDryRunTest = {
                val grantedCount = ghostPermissions.count {
                    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
                }
                val batIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val lvl = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val batPct = if (lvl >= 0 && scale > 0) ((lvl * 100f) / scale).toInt() else -1
                val hasLocPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                val gpsToggleOn = runCatching {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) lm.isLocationEnabled
                    else {
                        @Suppress("DEPRECATION")
                        lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                    }
                }.getOrDefault(false)
                val gpsCached = if (hasLocPerm) {
                    runCatching {
                        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                            .any { p -> lm.getLastKnownLocation(p) != null }
                    }.getOrDefault(false)
                } else false
                val details = "Perms=$grantedCount/${ghostPermissions.size} | Battery=$batPct% | GpsToggle=${if (gpsToggleOn) "ON" else "OFF"} | CachedGPS=$gpsCached | VIP=${vips.size} | TriggerHash=${viewModel.vault.hasTriggerPhrase()}"
                viewModel.logEvent(
                    category = SecurityCategory.GHOST_BEACON,
                    severity = SecuritySeverity.INFO,
                    title = "Dry-run readiness check",
                    details = details
                )
                statusBanner = "Dry-run OK (no SMS sent): $details"
                ghostSheetOpen = false
            },
            onDismiss = { ghostSheetOpen = false }
        )
    }
}

@Composable
private fun PanicPill(label: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalJarvisPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, color.copy(alpha = 0.48f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp)
    ) {
        Text(label, style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = color)
    }
}

@Composable
private fun CollapsibleHeader(title: String, expanded: Boolean, onToggle: () -> Unit) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = JarvisTypography.statusMono.copy(fontWeight = FontWeight.Bold), color = palette.cyan)
        Text(if (expanded) "−" else "+", style = JarvisTypography.titleLight, color = palette.secondary)
    }
}

@Composable
private fun SecurityToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = JarvisTypography.bodyLight, color = palette.primary, modifier = Modifier.weight(1f))
        MonochromeSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

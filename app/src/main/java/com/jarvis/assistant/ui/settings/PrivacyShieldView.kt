package com.jarvis.assistant.ui.settings

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jarvis.assistant.service.JarvisAccessibilityService
import com.jarvis.assistant.service.JarvisNotificationListener
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard

/**
 * Screen 26: Security Center / Cyber Guardian — rebuilt fresh matching v5.0 poster
 * with glowing crimson shield emblem, green active status dots, real permissions, SAF folder, and diagnostics.
 */
@Composable
fun PrivacyShieldView(
    hasApiKey: Boolean,
    docsFolderUri: String?,
    onPickDocsFolder: () -> Unit,
    onClearDocsFolder: () -> Unit,
    onRunDiagnostics: () -> String,
    onBack: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var refreshTick by remember { mutableIntStateOf(0) }
    var diagSummary by remember { mutableStateOf<String?>(null) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micGranted = remember(refreshTick) { hasPerm(context, Manifest.permission.RECORD_AUDIO) }
    val cameraGranted = remember(refreshTick) { hasPerm(context, Manifest.permission.CAMERA) }
    val contactsGranted = remember(refreshTick) { hasPerm(context, Manifest.permission.READ_CONTACTS) }
    val callGranted = remember(refreshTick) { hasPerm(context, Manifest.permission.CALL_PHONE) }
    val locationGranted = remember(refreshTick) { hasPerm(context, Manifest.permission.ACCESS_COARSE_LOCATION) }
    val calendarGranted = remember(refreshTick) { hasPerm(context, Manifest.permission.READ_CALENDAR) }
    val callLogGranted = remember(refreshTick) { hasPerm(context, Manifest.permission.READ_CALL_LOG) }
    val phoneStateGranted = remember(refreshTick) { hasPerm(context, Manifest.permission.READ_PHONE_STATE) }
    val usageStatsGranted = remember(refreshTick) { com.jarvis.assistant.tools.FocusCoachHelper.hasUsageStatsPermission(context) }
    val accessibilityOn = remember(refreshTick) { JarvisAccessibilityService.isEnabled(context) }
    val notificationsOn = remember(refreshTick) { JarvisNotificationListener.isEnabled(context) }
    val exactAlarmsOn = remember(refreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
        } else true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.62f)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SettingsTopBar(title = "Security Center", backLabel = "back", onBack = onBack)

        Spacer(modifier = Modifier.height(8.dp))

        // Hero Glowing Cyber Guardian Shield Emblem (matching Screen 26)
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(136.dp)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.accent.copy(alpha = 0.28f), palette.accent.copy(alpha = 0.08f), Color.Transparent)
                    )
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(92.dp)
                    .clip(CircleShape)
                    .background(palette.accentContainer)
                    .border(2.dp, palette.accent.copy(alpha = 0.72f), CircleShape)
            ) {
                Icon(JarvisIcons.Shield, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(44.dp))
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text("Cyber Guardian", style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold), color = palette.primary)
        Text("Code-enforced local privacy & fraud guards", style = JarvisTypography.bodySmall, color = palette.secondary)

        Spacer(modifier = Modifier.height(18.dp))

        Column(modifier = Modifier.fillMaxWidth()) {
            JarvisSectionHeader("ACTIVE SHIELDS")
            JarvisCard {
                GuardianStatusRow("Encryption Shield (AES-256)", if (hasApiKey) "Active" else "Key unset", active = hasApiKey)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("App Scanner (Banking / UPI Block)", "Active", active = true)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("Privacy Guard (Card Luhn Filter)", "Active", active = true)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("OTP Notification Scrub", "Active", active = true)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("Transcripts & Notifs", "Memory only", active = true)
            }

            Spacer(modifier = Modifier.height(18.dp))

            JarvisSectionHeader("DOCUMENTS FOLDER (SAF)")
            JarvisCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(if (docsFolderUri != null) "Folder selected" else "Not selected", style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium), color = palette.primary)
                        Text("Read-only search (no full storage permission).", style = JarvisTypography.bodySmall, color = palette.secondary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (docsFolderUri != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.background)
                                    .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                                    .clickable(onClick = onClearDocsFolder)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("Clear", style = JarvisTypography.labelMedium, color = palette.error)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.accent)
                                .clickable(onClick = onPickDocsFolder)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(if (docsFolderUri != null) "Change" else "Pick", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            JarvisSectionHeader("RUNTIME PERMISSIONS")
            JarvisCard {
                GuardianStatusRow("Microphone", if (micGranted) "Granted" else "Denied", micGranted)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("Camera (on-demand)", if (cameraGranted) "Granted" else "Ask on use", cameraGranted)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("Phone Control (Accessibility)", if (accessibilityOn) "On" else "Off", accessibilityOn)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("Notification & Media Access", if (notificationsOn) "On" else "Off", notificationsOn)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("Usage Access (Focus Coach)", if (usageStatsGranted) "Granted" else "Optional", usageStatsGranted)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("Calendar (read-only)", if (calendarGranted) "Granted" else "Ask on use", calendarGranted)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("Call Log / State", if (callLogGranted || phoneStateGranted) "Granted" else "Optional", callLogGranted || phoneStateGranted)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("Location (weather & maps)", if (locationGranted) "Granted" else "Ask on use", locationGranted)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("Contacts & Calls", if (contactsGranted && callGranted) "Granted" else "Ask on use", contactsGranted && callGranted)
                HairlineDivider(Modifier.padding(start = 34.dp))
                GuardianStatusRow("Exact Reminders", if (exactAlarmsOn) "Exact" else "Fallback", exactAlarmsOn)
            }

            Spacer(modifier = Modifier.height(18.dp))

            JarvisSectionHeader("DEVICE DIAGNOSTICS")
            JarvisCard {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(diagSummary ?: "Check battery thermals, RAM, storage, network, and noisy apps.", style = JarvisTypography.bodySmall, color = palette.secondary)
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.background)
                            .border(1.dp, palette.accent.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                            .clickable { diagSummary = onRunDiagnostics() }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text("Run Diagnostics", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.cyan)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .premiumGlassCard(cornerRadius = 14.dp)
                        .clickable { com.jarvis.assistant.tools.FocusCoachHelper.openUsageStatsSettings(context) }
                        .padding(vertical = 12.dp)
                ) {
                    Text("Usage Access", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.primary)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accent)
                        .clickable {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                })
                            }
                        }
                        .padding(vertical = 12.dp)
                ) {
                    Text("App Settings", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                }
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
    }
}

@Composable
private fun GuardianStatusRow(label: String, value: String, active: Boolean) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (active) palette.success else palette.textMuted)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(label, style = JarvisTypography.bodyLight, color = palette.primary)
        }
        Text(value, style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold), color = if (active) palette.success else palette.textMuted)
    }
}

private fun hasPerm(context: Context, permission: String): Boolean {
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

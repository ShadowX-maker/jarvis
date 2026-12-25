package com.jarvis.assistant.ui.settings

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Modern card-based Privacy Shield view summarizing code-enforced guards, Android permissions,
 * and the user-picked Documents folder (SAF).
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
    var diagSummary by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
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
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.canScheduleExactAlarms()
        } else {
            true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        SettingsTopBar(title = "Privacy Shield", backLabel = "back", onBack = onBack)

        Text(
            text = "Active protections enforced directly inside the app code.",
            style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
            color = palette.secondary
        )

        Spacer(modifier = Modifier.height(18.dp))

        JarvisSectionHeader("Protections")
        JarvisCard {
            ShieldRow("API key encryption", if (hasApiKey) "AES-256" else "Not set", positive = hasApiKey)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Banking / UPI block", "Active", positive = true)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Card number (Luhn) filter", "Active", positive = true)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("OTP notification scrub", "Active", positive = true)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Transcript & notif storage", "Memory only", positive = true)
        }

        Spacer(modifier = Modifier.height(20.dp))

        JarvisSectionHeader("Documents Folder (SAF File Search)")
        JarvisCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(
                        text = if (docsFolderUri != null) "Folder selected" else "Not selected",
                        style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                        color = palette.primary
                    )
                    Text(
                        text = "Read-only search for Friday (no full storage permission).",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary
                    )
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
                            .background(palette.accentBlue)
                            .clickable(onClick = onPickDocsFolder)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (docsFolderUri != null) "Change" else "Pick",
                            style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        JarvisSectionHeader("Permissions")
        JarvisCard {
            ShieldRow("Microphone", if (micGranted) "Granted" else "Denied", positive = micGranted)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Camera (on-demand)", if (cameraGranted) "Granted" else "Ask on use", positive = cameraGranted)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Phone control", if (accessibilityOn) "On" else "Off", positive = accessibilityOn)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Notification reader", if (notificationsOn) "On" else "Off", positive = notificationsOn)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Usage Access (Focus Coach)", if (usageStatsGranted) "Granted" else "Optional", positive = usageStatsGranted)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Calendar (read-only)", if (calendarGranted) "Granted" else "Ask on use", positive = calendarGranted)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Call log (missed calls)", if (callLogGranted) "Granted" else "Ask on use", positive = callLogGranted)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Call state (briefings)", if (phoneStateGranted) "Granted" else "Optional", positive = phoneStateGranted)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Location (weather)", if (locationGranted) "Granted" else "Ask on use", positive = locationGranted)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Contacts", if (contactsGranted) "Granted" else "Ask on use", positive = contactsGranted)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Phone calls", if (callGranted) "Granted" else "Ask on use", positive = callGranted)
            HairlineDivider(Modifier.padding(start = 16.dp))
            ShieldRow("Exact reminders", if (exactAlarmsOn) "Exact" else "Fallback", positive = exactAlarmsOn)
        }

        Spacer(modifier = Modifier.height(20.dp))

        JarvisSectionHeader("Device Diagnostics")
        JarvisCard {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = diagSummary ?: "Check battery thermals, RAM, storage, network, and noisy apps.",
                    style = JarvisTypography.bodySmall,
                    color = palette.secondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.background)
                        .clickable { diagSummary = onRunDiagnostics() }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Run Diagnostics",
                        style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.cyan
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceVariant)
                .clickable { com.jarvis.assistant.tools.FocusCoachHelper.openUsageStatsSettings(context) }
                .padding(vertical = 12.dp)
        ) {
            Text(
                text = "Open Usage Access Settings",
                style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.primary
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.accentBlue)
                .clickable {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }
                }
                .padding(vertical = 14.dp)
        ) {
            Text(
                text = "Open App Settings",
                style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun ShieldRow(label: String, value: String, positive: Boolean) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
            color = palette.primary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (positive) palette.success else palette.secondary
        )
    }
}

private fun hasPerm(context: Context, permission: String): Boolean {
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

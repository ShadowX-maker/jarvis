package com.jarvis.assistant.context.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.jarvis.assistant.context.data.local.ContextModes
import com.jarvis.assistant.context.engine.GeofenceManager
import com.jarvis.assistant.ui.settings.JarvisCard
import com.jarvis.assistant.ui.settings.MonochromeSwitch
import com.jarvis.assistant.ui.settings.SettingsTopBar
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.jarvis.assistant.ui.components.ambientScreenBackground

/**
 * Obsidian HUD Smart Context & Habit Engine screen:
 * 1. Active Context Banner + Override to Normal
 * 2. Permission Health Strip (Background Location, Bluetooth Connect, DND Access)
 * 3. Geo-Fenced Zones list + Add Zone button
 * 4. Bluetooth Triggers list + Add Bluetooth Rule button
 * 5. Recent Triggers Log (last 10 events)
 */
@Composable
fun ContextAutomationScreen(
    viewModel: ContextRulesViewModel,
    onBack: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val timeFmt = remember { SimpleDateFormat("MMM d · HH:mm", Locale.US) }

    val zones by viewModel.zones.collectAsState()
    val btRules by viewModel.bluetoothRules.collectAsState()
    val logs by viewModel.logs.collectAsState()
    val activeMode by viewModel.activeMode.collectAsState()
    val lastSource by viewModel.lastTriggerSource.collectAsState()

    var showAddZone by remember { mutableStateOf(false) }
    var showAddBt by remember { mutableStateOf(false) }
    var permRefresh by remember { mutableStateOf(0) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permRefresh++ }

    val hasFineLoc = remember(permRefresh) { GeofenceManager.hasLocationPermission(context) }
    val hasBgLoc = remember(permRefresh) { GeofenceManager.hasBackgroundLocationPermission(context) }
    val hasBt = remember(permRefresh) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }
    val hasDnd = remember(permRefresh) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.isNotificationPolicyAccessGranted == true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.62f)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsTopBar(title = "Smart Context", backLabel = "back", onBack = onBack)

        // 1. Active Context Banner
        JarvisCard(elevated = activeMode != ContextModes.NORMAL) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("ACTIVE CONTEXT", style = JarvisTypography.statusMono, color = palette.cyan)
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = activeMode,
                        style = JarvisTypography.displayTitle.copy(fontSize = 24.sp, fontWeight = FontWeight.Bold),
                        color = if (activeMode == ContextModes.NORMAL) palette.primary else palette.success
                    )
                    Text("Last source: $lastSource", style = JarvisTypography.bodySmall, color = palette.secondary)
                }
                if (activeMode != ContextModes.NORMAL) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.accentContainer)
                            .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .clickable { viewModel.overrideToNormal() }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text("Reset Normal", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.accent)
                    }
                }
            }
        }

        // 2. Permission Health Strip (only shown when something is missing)
        if (!hasFineLoc || !hasBgLoc || !hasBt || !hasDnd) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!hasFineLoc) {
                    PermChip("Grant Location", palette.warning) {
                        permLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                } else if (!hasBgLoc && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    PermChip("Bg Location", palette.warning) {
                        permLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                    }
                }
                if (!hasBt && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PermChip("Grant Bluetooth", palette.warning) {
                        permLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
                    }
                }
                if (!hasDnd) {
                    PermChip("DND Access", palette.cyan) {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            })
                        }
                    }
                }
            }
        }

        // 3. Geo-Fenced Zones Section
        SectionHeaderWithAction("GEO-FENCED ZONES (${zones.size})", "+ Add Zone") { showAddZone = true }
        if (zones.isEmpty()) {
            JarvisCard {
                Text(
                    "No geo-fence zones yet. Add Home, College, or Gym to auto-switch modes.",
                    style = JarvisTypography.bodySmall,
                    color = palette.secondary,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            zones.forEach { zone ->
                JarvisCard {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(zone.name, style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold), color = palette.primary)
                                MiniPill("${zone.radiusMeters.toInt()}m", palette.cyan)
                                MiniPill(zone.targetMode, palette.success)
                            }
                            Text(
                                text = listOfNotNull(
                                    if (zone.triggerOnEnter) "Enter" else null,
                                    if (zone.triggerOnExit) "Exit" else null,
                                    if (zone.enableDnd) "DND" else null
                                ).joinToString(" · "),
                                style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                                color = palette.textMuted
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            MonochromeSwitch(zone.isEnabled) { viewModel.toggleZone(zone, it) }
                            Text("×", style = JarvisTypography.titleLight, color = palette.stopFg, modifier = Modifier.clickable { viewModel.deleteZone(zone.id) })
                        }
                    }
                }
            }
        }

        // 4. Bluetooth Triggers Section
        SectionHeaderWithAction("BLUETOOTH TRIGGERS (${btRules.size})", "+ Add Rule") { showAddBt = true }
        if (btRules.isEmpty()) {
            JarvisCard {
                Text(
                    "No Bluetooth rules yet. Pair earbuds or car audio for instant Driving/Focus triggers.",
                    style = JarvisTypography.bodySmall,
                    color = palette.secondary,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            btRules.forEach { rule ->
                JarvisCard {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(rule.deviceName, style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold), color = palette.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                MiniPill(rule.targetMode, palette.accent)
                            }
                            Text(
                                text = "${rule.deviceAddress} · ${if (rule.triggerOnConnect) "Connect" else ""}${if (rule.triggerOnDisconnect) " / Disconnect" else ""}",
                                style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                                color = palette.textMuted
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            MonochromeSwitch(rule.isEnabled) { viewModel.toggleBluetoothRule(rule, it) }
                            Text("×", style = JarvisTypography.titleLight, color = palette.stopFg, modifier = Modifier.clickable { viewModel.deleteBluetoothRule(rule.id) })
                        }
                    }
                }
            }
        }

        // 5. Recent Triggers Log (last 10)
        SectionHeaderWithAction("RECENT TRIGGERS (${logs.size.coerceAtMost(10)})", if (logs.isNotEmpty()) "Clear" else "") {
            if (logs.isNotEmpty()) viewModel.clearLogs()
        }
        if (logs.isEmpty()) {
            JarvisCard {
                Text("No context triggers logged yet.", style = JarvisTypography.bodySmall, color = palette.secondary, modifier = Modifier.padding(14.dp))
            }
        } else {
            JarvisCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    logs.take(10).forEach { entry ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${entry.sourceType} · ${entry.event} · ${entry.sourceName}", style = JarvisTypography.labelMedium, color = palette.primary)
                                Text("${entry.actionsExecuted} (${entry.status})", style = JarvisTypography.statusMono.copy(fontSize = 9.sp), color = palette.textMuted)
                            }
                            Text(timeFmt.format(Date(entry.timestamp)), style = JarvisTypography.statusMono.copy(fontSize = 9.sp), color = palette.secondary)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }

    if (showAddZone) {
        AddZoneDialog(
            onReadCurrentLocation = { viewModel.readCurrentLocation() },
            onSave = { viewModel.saveZone(it) },
            onDismiss = { showAddZone = false }
        )
    }
    if (showAddBt) {
        AddBluetoothRuleSheet(
            pairedDevices = viewModel.getPairedBluetoothDevices(),
            onSave = { viewModel.saveBluetoothRule(it) },
            onDismiss = { showAddBt = false }
        )
    }
}

@Composable
private fun SectionHeaderWithAction(title: String, actionLabel: String, onAction: () -> Unit) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = JarvisTypography.statusMono.copy(fontWeight = FontWeight.Bold), color = palette.cyan)
        if (actionLabel.isNotEmpty()) {
            Text(
                text = actionLabel,
                style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.accent,
                modifier = Modifier.clickable(onClick = onAction)
            )
        }
    }
}

@Composable
private fun PermChip(label: String, color: Color, onClick: () -> Unit) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(label, style = JarvisTypography.statusMono.copy(fontSize = 10.sp), color = color)
    }
}

@Composable
private fun MiniPill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text, style = JarvisTypography.statusMono.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold), color = color)
    }
}

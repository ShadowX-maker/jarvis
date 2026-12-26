package com.jarvis.assistant.context.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jarvis.assistant.context.data.local.BluetoothRuleEntity
import com.jarvis.assistant.context.data.local.ContextModes
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Dialog listing real paired Bluetooth devices (name + MAC) to configure
 * connect/disconnect automation rules (e.g., Car Audio -> Driving Mode, Earbuds -> Focus/Media).
 */
@Composable
fun AddBluetoothRuleSheet(
    pairedDevices: List<ContextRulesViewModel.PairedBtDevice>,
    onSave: (BluetoothRuleEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalJarvisPalette.current

    var selected by remember { mutableStateOf(pairedDevices.firstOrNull()) }
    var targetMode by remember { mutableStateOf(ContextModes.DRIVING) }
    var onConnect by remember { mutableStateOf(true) }
    var onDisconnect by remember { mutableStateOf(true) }
    var autoRead by remember { mutableStateOf(true) }
    var autoMedia by remember { mutableStateOf(false) }
    var enableDnd by remember { mutableStateOf(false) }
    var speakBriefing by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Add Bluetooth Rule", style = JarvisTypography.titleLarge, color = palette.primary)
            Text("PAIRED DEVICES", style = JarvisTypography.statusMono, color = palette.cyan)

            if (pairedDevices.isEmpty()) {
                Text(
                    "No paired devices visible. Grant Bluetooth Connect permission and pair your earbuds/car audio in Android Settings.",
                    style = JarvisTypography.bodySmall,
                    color = palette.warning
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    pairedDevices.take(10).forEach { dev ->
                        val isSel = selected?.address == dev.address
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSel) palette.accentContainer else palette.background)
                                .border(1.dp, if (isSel) palette.accent else palette.divider, RoundedCornerShape(12.dp))
                                .clickable { selected = dev; errorMsg = null }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(dev.name, style = JarvisTypography.labelLarge, color = palette.primary)
                                Text(dev.address, style = JarvisTypography.statusMono.copy(fontSize = 9.sp), color = palette.textMuted)
                            }
                            if (isSel) Text("SELECTED", style = JarvisTypography.statusMono.copy(fontSize = 9.sp), color = palette.accent)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            Text("TARGET MODE ON CONNECT", style = JarvisTypography.statusMono, color = palette.cyan)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ContextModes.BT_MODES.forEach { m ->
                    val sel = targetMode == m
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (sel) palette.accent else palette.background)
                            .border(1.dp, if (sel) palette.accent else palette.divider, RoundedCornerShape(14.dp))
                            .clickable { targetMode = m }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(m, style = JarvisTypography.statusMono.copy(fontSize = 10.sp), color = if (sel) Color.White else palette.secondary)
                    }
                }
            }

            DialogSwitchRow("Trigger on Connect", onConnect) { onConnect = it }
            DialogSwitchRow("Revert to Normal on Disconnect", onDisconnect) { onDisconnect = it }
            DialogSwitchRow("Auto-read Unread WhatsApp", autoRead) { autoRead = it }
            DialogSwitchRow("Auto-resume Last Media", autoMedia) { autoMedia = it }
            DialogSwitchRow("Enable DND", enableDnd) { enableDnd = it }
            DialogSwitchRow("Speak Briefing", speakBriefing) { speakBriefing = it }

            if (errorMsg != null) {
                Text(errorMsg.orEmpty(), style = JarvisTypography.bodySmall, color = palette.error)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.background)
                        .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 10.dp)
                ) {
                    Text("Cancel", style = JarvisTypography.labelMedium, color = palette.secondary)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.accent)
                        .clickable {
                            val dev = selected
                            if (dev == null) {
                                errorMsg = "Select a paired Bluetooth device."
                            } else {
                                onSave(
                                    BluetoothRuleEntity(
                                        deviceName = dev.name,
                                        deviceAddress = dev.address,
                                        triggerOnConnect = onConnect,
                                        triggerOnDisconnect = onDisconnect,
                                        targetMode = targetMode,
                                        autoReadNotifications = autoRead,
                                        autoResumeMedia = autoMedia,
                                        enableDnd = enableDnd,
                                        speakBriefing = speakBriefing
                                    )
                                )
                                onDismiss()
                            }
                        }
                        .padding(vertical = 10.dp)
                ) {
                    Text("Save Rule", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                }
            }
        }
    }
}

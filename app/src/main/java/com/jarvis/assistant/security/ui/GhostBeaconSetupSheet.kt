package com.jarvis.assistant.security.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.jarvis.assistant.security.data.local.EncryptedVaultManager
import com.jarvis.assistant.security.data.local.VipContactEntity
import com.jarvis.assistant.security.services.GhostBeaconCommands
import com.jarvis.assistant.security.services.GhostBeaconService
import com.jarvis.assistant.security.services.GhostBeaconTelegram
import com.jarvis.assistant.ui.settings.MonochromeSwitch
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Ghost Beacon v2 Anti-Theft setup modal:
 * - Up to 3 VIP whitelist numbers
 * - SHA-256 hashed secret trigger phrase
 * - Dual Camera (FRONT + BACK) & Low-Battery Last Gasp toggles
 * - Remote SMS Multi-Command cheat-sheet (#LOCATE, #PHOTO, #RING, #LOCK, #LISTEN, #TRACK, #STOP)
 * - Telegram delivery config + Test Bot button + Last delivery badge + Offline queue flush
 */
@Composable
fun GhostBeaconSetupSheet(
    enabled: Boolean,
    hasTriggerPhrase: Boolean,
    vipContacts: List<VipContactEntity>,
    initialTelegramToken: String,
    initialTelegramChatId: String,
    onToggleEnabled: (Boolean) -> Unit,
    onAddVip: (name: String, phone: String) -> Result<Unit>,
    onRemoveVip: (Long) -> Unit,
    onSaveTriggerPhrase: (String) -> Unit,
    onSaveTelegram: (token: String, chatId: String) -> Unit,
    onDryRunTest: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vault = remember { EncryptedVaultManager(context) }

    var vipName by remember { mutableStateOf("") }
    var vipPhone by remember { mutableStateOf("") }
    var vipError by remember { mutableStateOf<String?>(null) }

    var triggerDraft by remember { mutableStateOf("") }
    var triggerSaved by remember { mutableStateOf(false) }

    var tgToken by remember(initialTelegramToken) { mutableStateOf(initialTelegramToken) }
    var tgChatId by remember(initialTelegramChatId) { mutableStateOf(initialTelegramChatId) }
    var tgSaved by remember { mutableStateOf(false) }

    var dualCam by remember { mutableStateOf(vault.getBoolean(EncryptedVaultManager.TOGGLE_GHOST_DUAL_CAM, true)) }
    var lastGasp by remember { mutableStateOf(vault.getBoolean(EncryptedVaultManager.TOGGLE_GHOST_LAST_GASP, true)) }
    var deliveryStatus by remember { mutableStateOf(vault.getGhostLastDelivery()) }
    var queuedCount by remember { mutableIntStateOf(GhostBeaconTelegram.pendingCount(context)) }
    var testingTg by remember { mutableStateOf(false) }
    var trackActive by remember { mutableStateOf(GhostBeaconService.isTrackActive()) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 650.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Ghost Beacon v2", style = JarvisTypography.titleLarge, color = palette.primary)
                    Text("Stealth SMS · Dual Cam · Trail · Last Gasp", style = JarvisTypography.bodySmall, color = palette.secondary)
                }
                MonochromeSwitch(checked = enabled, onCheckedChange = onToggleEnabled)
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Live Health / Delivery Badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.background)
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        deliveryStatus,
                        color = if (deliveryStatus.startsWith("OK") || deliveryStatus.startsWith("Delivered")) palette.success else palette.secondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    if (queuedCount > 0) {
                        Text(
                            "$queuedCount offline item(s) waiting for signal",
                            color = palette.warning,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                if (queuedCount > 0) {
                    Text(
                        "Retry",
                        color = palette.cyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            scope.launch {
                                val sent = withContext(Dispatchers.IO) { GhostBeaconTelegram.flushPending(context) }
                                queuedCount = GhostBeaconTelegram.pendingCount(context)
                                deliveryStatus = if (sent > 0) "Delivered $sent queued item(s)" else vault.getGhostLastDelivery()
                            }
                        }
                    )
                }
            }

            if (trackActive) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.accent.copy(alpha = 0.2f))
                        .border(1.dp, palette.accent, RoundedCornerShape(12.dp))
                        .clickable {
                            val stop = Intent(context, GhostBeaconService::class.java).apply {
                                putExtra(GhostBeaconService.EXTRA_COMMAND, GhostBeaconCommands.BeaconCommand.STOP.code)
                            }
                            runCatching { ContextCompat.startForegroundService(context, stop) }
                            trackActive = false
                            deliveryStatus = "Live trail stopped"
                        }
                        .padding(vertical = 8.dp)
                ) {
                    Text("LIVE TRAIL ACTIVE · Tap to Stop", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 1. Secret Trigger Phrase
            Text("SECRET TRIGGER PHRASE", style = JarvisTypography.statusMono, color = palette.cyan)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (hasTriggerPhrase) "Stored as SHA-256 hash. Enter a new phrase to rotate." else "Example: #FRIDAY_LOCATE or PROTOCOL_RED",
                style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                color = palette.secondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                VaultInputBox(
                    value = triggerDraft,
                    placeholder = "Secret phrase...",
                    masked = true,
                    onValueChange = {
                        triggerDraft = it
                        triggerSaved = false
                    },
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.accent)
                        .clickable {
                            if (triggerDraft.trim().length >= 5) {
                                onSaveTriggerPhrase(triggerDraft.trim())
                                triggerDraft = ""
                                triggerSaved = true
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 11.dp)
                ) {
                    Text(if (triggerSaved) "Saved" else "Hash", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 2. Upgraded Feature Toggles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Dual Camera (FRONT + BACK)", color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Captures both upright selfie + rear shot", color = palette.secondary, fontSize = 10.sp)
                }
                MonochromeSwitch(checked = dualCam, onCheckedChange = {
                    dualCam = it
                    vault.putBoolean(EncryptedVaultManager.TOGGLE_GHOST_DUAL_CAM, it)
                })
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Low-Battery Last Gasp", color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("Auto-sends GPS, Wi-Fi & photos on battery low", color = palette.secondary, fontSize = 10.sp)
                }
                MonochromeSwitch(checked = lastGasp, onCheckedChange = {
                    lastGasp = it
                    vault.putBoolean(EncryptedVaultManager.TOGGLE_GHOST_LAST_GASP, it)
                })
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 3. Remote SMS Multi-Command Cheat-Sheet
            Text("VIP SMS COMMANDS (SEND WITH PHRASE)", style = JarvisTypography.statusMono, color = palette.cyan)
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.background)
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                listOf(
                    "#LOCATE" to "GPS + accuracy + Wi-Fi + battery",
                    "#PHOTO" to "FRONT + BACK upright shots → Telegram",
                    "#RING" to "Max-vol siren + Friday voice (overrides silent)",
                    "#LOCK" to "Remote lock screen immediately",
                    "#LISTEN" to "10s silent ambient mic → Telegram",
                    "#TRACK / #STOP" to "Live GPS trail every 3 min"
                ).forEach { (cmd, desc) ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(cmd, color = palette.warning, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        Text(desc, color = palette.secondary, fontSize = 10.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 4. VIP Contacts (Max 3)
            Text("VIP WHITELIST (${vipContacts.size}/3)", style = JarvisTypography.statusMono, color = palette.cyan)
            Spacer(modifier = Modifier.height(6.dp))
            vipContacts.forEach { vip ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.background)
                        .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(vip.name, style = JarvisTypography.labelLarge, color = palette.primary)
                        Text(vip.phoneNumber, style = JarvisTypography.statusMono.copy(fontSize = 10.sp), color = palette.secondary)
                    }
                    Text(
                        text = "Remove",
                        style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                        color = palette.stopFg,
                        modifier = Modifier.clickable { onRemoveVip(vip.id) }
                    )
                }
            }

            if (vipContacts.size < 3) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VaultInputBox(vipName, "Name (e.g. Mom)", false, { vipName = it; vipError = null }, Modifier.weight(0.9f))
                    VaultInputBox(vipPhone, "+91 98...", false, { vipPhone = it; vipError = null }, Modifier.weight(1.1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .clickable {
                            onAddVip(vipName, vipPhone).onSuccess {
                                vipName = ""
                                vipPhone = ""
                                vipError = null
                            }.onFailure { err ->
                                vipError = err.message
                            }
                        }
                        .padding(vertical = 9.dp)
                ) {
                    Text("+ Add VIP Number", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.cyan)
                }
                if (vipError != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(vipError.orEmpty(), style = JarvisTypography.bodySmall, color = palette.error)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 5. Telegram Delivery + Test Button
            Text("TELEGRAM PHOTO & AUDIO DELIVERY", style = JarvisTypography.statusMono, color = palette.cyan)
            Spacer(modifier = Modifier.height(6.dp))
            VaultInputBox(tgToken, "Bot Token (123456:ABC...)", true, { tgToken = it; tgSaved = false }, Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(6.dp))
            VaultInputBox(tgChatId, "Chat ID", false, { tgChatId = it; tgSaved = false }, Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.background)
                        .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                        .clickable {
                            onSaveTelegram(tgToken, tgChatId)
                            tgSaved = true
                        }
                        .padding(vertical = 9.dp)
                ) {
                    Text(if (tgSaved) "Saved" else "Save", style = JarvisTypography.labelMedium, color = palette.primary)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.background)
                        .border(1.dp, palette.success.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .clickable(enabled = !testingTg) {
                            onSaveTelegram(tgToken, tgChatId)
                            testingTg = true
                            scope.launch {
                                val (_, msg) = withContext(Dispatchers.IO) { GhostBeaconTelegram.testConnection(context) }
                                deliveryStatus = msg
                                testingTg = false
                            }
                        }
                        .padding(vertical = 9.dp)
                ) {
                    Text(if (testingTg) "Testing..." else "Test Telegram", style = JarvisTypography.labelMedium, color = palette.success)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Bottom Actions: Dry-Run Test + Close
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accentContainer)
                        .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .clickable(onClick = onDryRunTest)
                        .padding(vertical = 11.dp)
                ) {
                    Text("Test Trigger", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = palette.cyan)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accent)
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 11.dp)
                ) {
                    Text("Done", style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun VaultInputBox(
    value: String,
    placeholder: String,
    masked: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.background)
            .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) {
            Text(placeholder, style = JarvisTypography.bodySmall, color = palette.textMuted)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = JarvisTypography.bodySmall.copy(color = palette.primary),
            cursorBrush = SolidColor(palette.accent),
            visualTransformation = if (masked) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

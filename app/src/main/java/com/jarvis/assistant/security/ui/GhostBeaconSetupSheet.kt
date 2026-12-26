package com.jarvis.assistant.security.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jarvis.assistant.security.data.local.VipContactEntity
import com.jarvis.assistant.ui.settings.MonochromeSwitch
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Ghost Beacon Anti-Theft setup modal:
 * - Up to 3 VIP whitelist numbers
 * - SHA-256 hashed secret trigger phrase (never stored plaintext)
 * - Optional Telegram Bot Token + Chat ID for silent photo delivery
 * - Dry-run "Test Trigger" action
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
    var vipName by remember { mutableStateOf("") }
    var vipPhone by remember { mutableStateOf("") }
    var vipError by remember { mutableStateOf<String?>(null) }

    var triggerDraft by remember { mutableStateOf("") }
    var triggerSaved by remember { mutableStateOf(false) }

    var tgToken by remember(initialTelegramToken) { mutableStateOf(initialTelegramToken) }
    var tgChatId by remember(initialTelegramChatId) { mutableStateOf(initialTelegramChatId) }
    var tgSaved by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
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
                    Text("Ghost Beacon Setup", style = JarvisTypography.titleLarge, color = palette.primary)
                    Text("Stealth SMS anti-theft recovery", style = JarvisTypography.bodySmall, color = palette.secondary)
                }
                MonochromeSwitch(checked = enabled, onCheckedChange = onToggleEnabled)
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

            Spacer(modifier = Modifier.height(16.dp))

            // 2. VIP Contacts (Max 3)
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

            Spacer(modifier = Modifier.height(16.dp))

            // 3. Optional Telegram Silent Photo Delivery
            Text("TELEGRAM PHOTO DELIVERY (OPTIONAL)", style = JarvisTypography.statusMono, color = palette.cyan)
            Spacer(modifier = Modifier.height(6.dp))
            VaultInputBox(tgToken, "Bot Token (123456:ABC...)", true, { tgToken = it; tgSaved = false }, Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(6.dp))
            VaultInputBox(tgChatId, "Chat ID", false, { tgChatId = it; tgSaved = false }, Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.background)
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .clickable {
                        onSaveTelegram(tgToken, tgChatId)
                        tgSaved = true
                    }
                    .padding(vertical = 9.dp)
            ) {
                Text(if (tgSaved) "Telegram Saved" else "Save Telegram Config", style = JarvisTypography.labelMedium, color = palette.primary)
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
            visualTransformation = if (masked) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            textStyle = JarvisTypography.bodySmall.copy(color = palette.primary),
            cursorBrush = SolidColor(palette.accent),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

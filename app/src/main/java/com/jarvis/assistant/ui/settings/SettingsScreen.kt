package com.jarvis.assistant.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jarvis.assistant.service.JarvisAccessibilityService
import com.jarvis.assistant.service.JarvisNotificationListener
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import com.jarvis.assistant.ui.components.ambientScreenBackground

/**
 * Grouped modern card-based Settings screen matching the Jarvis v2.1 design system.
 */
@Composable
fun SettingsScreen(
    maskedApiKey: String,
    selectedVoice: String,
    userName: String,
    selectedLanguage: String,
    selectedPersona: String,
    memorySummary: String,
    skillsSummary: String,
    historySummary: String,
    proactiveSummary: String,
    wakeWordEnabled: Boolean,
    soundFxEnabled: Boolean,
    silenceTimeoutSec: Int,
    isDarkTheme: Boolean,
    onBack: () -> Unit,
    onOpenApiKey: () -> Unit,
    onOpenVoicePicker: () -> Unit,
    onOpenUserName: () -> Unit,
    onCycleLanguage: () -> Unit,
    onCyclePersona: () -> Unit,
    onCycleSilenceTimeout: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenProactive: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onToggleSoundFx: (Boolean) -> Unit,
    callAnnounceEnabled: Boolean = true,
    onToggleCallAnnounce: (Boolean) -> Unit = {},
    callVoiceAnswerEnabled: Boolean = true,
    onToggleCallVoiceAnswer: (Boolean) -> Unit = {},
    onToggleTheme: (Boolean) -> Unit,
    activeThemeLabel: String = if (isDarkTheme) "Obsidian Crimson" else "Arctic Light",
    onOpenThemeSelector: () -> Unit = { onToggleTheme(!isDarkTheme) },
    onOpenPhoneControlExplainer: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit,
    onOpenProfile: () -> Unit = {},
    onOpenTelemetry: () -> Unit = {},
    onOpenConnectedApps: () -> Unit = {}
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var accessibilityOn by remember {
        mutableStateOf(JarvisAccessibilityService.isEnabled(context))
    }
    var notificationsOn by remember {
        mutableStateOf(JarvisNotificationListener.isEnabled(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityOn = JarvisAccessibilityService.isEnabled(context)
                notificationsOn = JarvisNotificationListener.isEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.62f)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Settings",
                style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.primary
            )
            Spacer(modifier = Modifier.height(18.dp))

            // 1. Profile & Personalization
            JarvisSectionHeader("Profile & Personalization")
            JarvisCard {
                JarvisListRow(
                    icon = JarvisIcons.Person,
                    label = "Profile & Preferences",
                    value = userName.ifBlank { "Boss" },
                    onClick = onOpenProfile
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.Key,
                    label = "API Keys",
                    value = maskedApiKey,
                    onClick = onOpenApiKey
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.SoundWave,
                    label = "Voice",
                    value = selectedVoice,
                    onClick = onOpenVoicePicker
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.Globe,
                    label = "Language",
                    value = selectedLanguage.replaceFirstChar { it.uppercase() },
                    onClick = onCycleLanguage
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.Proactive,
                    label = "Persona",
                    value = selectedPersona.replaceFirstChar { it.uppercase() },
                    onClick = onCyclePersona
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 2. Your Data (Local Only)
            JarvisSectionHeader("Your Data (Local Only)")
            JarvisCard {
                JarvisListRow(
                    icon = JarvisIcons.Memory,
                    label = "Memory",
                    value = memorySummary,
                    onClick = onOpenMemory
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.Skills,
                    label = "Skills",
                    value = skillsSummary,
                    onClick = onOpenSkills
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.History,
                    label = "History",
                    value = historySummary,
                    onClick = onOpenHistory
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 3. Preferences
            JarvisSectionHeader("Preferences")
            JarvisCard {
                SettingsToggleRow(
                    icon = JarvisIcons.Mic,
                    label = "Wake Word",
                    checked = wakeWordEnabled,
                    onCheckedChange = onToggleWakeWord
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.History,
                    label = "Silence Timeout",
                    value = "${silenceTimeoutSec} seconds",
                    onClick = onCycleSilenceTimeout
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                SettingsToggleRow(
                    icon = JarvisIcons.Speaker,
                    label = "Sound Effects",
                    checked = soundFxEnabled,
                    onCheckedChange = onToggleSoundFx
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                SettingsToggleRow(
                    icon = JarvisIcons.PhoneControl,
                    label = "Call Announce (TTS)",
                    checked = callAnnounceEnabled,
                    onCheckedChange = onToggleCallAnnounce
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                SettingsToggleRow(
                    icon = JarvisIcons.Mic,
                    label = "Voice Answer / Reject",
                    checked = callVoiceAnswerEnabled,
                    onCheckedChange = onToggleCallVoiceAnswer
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = if (isDarkTheme) JarvisIcons.Moon else JarvisIcons.Sun,
                    label = "Theme Studio",
                    value = activeThemeLabel,
                    onClick = onOpenThemeSelector
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            // 4. Permissions & Safety
            JarvisSectionHeader("Permissions & Safety")
            JarvisCard {
                JarvisListRow(
                    icon = JarvisIcons.PhoneControl,
                    label = "Phone Control (Accessibility)",
                    value = if (accessibilityOn) "On" else "Off",
                    valueColor = if (accessibilityOn) palette.success else palette.secondary,
                    onClick = onOpenPhoneControlExplainer
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.Bell,
                    label = "Notifications (Access)",
                    value = if (notificationsOn) "On" else "Off",
                    valueColor = if (notificationsOn) palette.success else palette.secondary,
                    onClick = {
                        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(intent) }
                    }
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.Proactive,
                    label = "Proactive",
                    value = proactiveSummary,
                    valueColor = if (proactiveSummary.startsWith("off", ignoreCase = true)) {
                        palette.secondary
                    } else {
                        palette.success
                    },
                    onClick = onOpenProactive
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.Shield,
                    label = "Privacy Shield",
                    onClick = onOpenPrivacy
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.Globe,
                    label = "Connected Apps",
                    onClick = onOpenConnectedApps
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.Bell,
                    label = "System Health",
                    onClick = onOpenTelemetry
                )
            }

            Spacer(modifier = Modifier.height(22.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.SETTINGS,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = label,
                style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                color = palette.primary
            )
        }
        MonochromeSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

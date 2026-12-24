package com.jarvis.assistant.ui.settings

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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jarvis.assistant.service.JarvisAccessibilityService
import com.jarvis.assistant.service.JarvisNotificationListener
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Full-screen left-aligned monochrome settings separated by 1 px hairlines.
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
    onToggleTheme: (Boolean) -> Unit,
    onOpenPhoneControlExplainer: () -> Unit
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
            .background(palette.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        SettingsTopBar(title = "settings", backLabel = "done", onBack = onBack)

        Spacer(modifier = Modifier.height(24.dp))

        HairlineDivider()

        // Row 1 - api key
        SettingsActionRow(
            label = "api key",
            value = maskedApiKey,
            onClick = onOpenApiKey
        )
        HairlineDivider()

        // Row 2 - voice
        SettingsActionRow(
            label = "voice",
            value = selectedVoice.lowercase(),
            onClick = onOpenVoicePicker
        )
        HairlineDivider()

        // Row 3 - user name
        SettingsActionRow(
            label = "name",
            value = userName.ifBlank { "not set" },
            onClick = onOpenUserName
        )
        HairlineDivider()

        // Row 4 - language
        SettingsActionRow(
            label = "language",
            value = selectedLanguage.lowercase(),
            onClick = onCycleLanguage
        )
        HairlineDivider()

        // Row 5 - persona
        SettingsActionRow(
            label = "persona",
            value = selectedPersona.lowercase(),
            onClick = onCyclePersona
        )
        HairlineDivider()

        // Row 6 - memory
        SettingsActionRow(
            label = "memory",
            value = memorySummary,
            onClick = onOpenMemory
        )
        HairlineDivider()

        // Row 7 - skills
        SettingsActionRow(
            label = "skills",
            value = skillsSummary,
            onClick = onOpenSkills
        )
        HairlineDivider()

        // Row 8 - history
        SettingsActionRow(
            label = "history",
            value = historySummary,
            onClick = onOpenHistory
        )
        HairlineDivider()

        // Row 9 - wake word
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onToggleWakeWord(!wakeWordEnabled) }
                .padding(vertical = 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "wake word",
                style = JarvisTypography.bodyLight,
                color = palette.primary
            )
            MonochromeSwitch(
                checked = wakeWordEnabled,
                onCheckedChange = onToggleWakeWord
            )
        }
        HairlineDivider()

        // Row 10 - silence timeout
        SettingsActionRow(
            label = "silence timeout",
            value = "${silenceTimeoutSec}s",
            onClick = onCycleSilenceTimeout
        )
        HairlineDivider()

        // Row 11 - sound fx
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onToggleSoundFx(!soundFxEnabled) }
                .padding(vertical = 22.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "sound fx",
                style = JarvisTypography.bodyLight,
                color = palette.primary
            )
            MonochromeSwitch(
                checked = soundFxEnabled,
                onCheckedChange = onToggleSoundFx
            )
        }
        HairlineDivider()

        // Row 12 - theme
        SettingsActionRow(
            label = "theme",
            value = if (isDarkTheme) "black" else "white",
            onClick = { onToggleTheme(!isDarkTheme) }
        )
        HairlineDivider()

        // Row 13 - phone control
        SettingsActionRow(
            label = "phone control",
            value = if (accessibilityOn) "on" else "off",
            onClick = onOpenPhoneControlExplainer
        )
        HairlineDivider()

        // Row 14 - notifications access
        SettingsActionRow(
            label = "notifications",
            value = if (notificationsOn) "on" else "off",
            onClick = {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }
            }
        )
        HairlineDivider()

        // Row 15 - proactive triggers
        SettingsActionRow(
            label = "proactive",
            value = proactiveSummary,
            onClick = onOpenProactive
        )
        HairlineDivider()

        // Row 16 - privacy shield
        SettingsActionRow(
            label = "privacy",
            value = "shield",
            onClick = onOpenPrivacy
        )
        HairlineDivider()
    }
}

@Composable
private fun SettingsActionRow(
    label: String,
    value: String,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 22.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = JarvisTypography.bodyLight,
            color = palette.primary
        )
        Text(
            text = value,
            style = JarvisTypography.statusMono,
            color = palette.secondary
        )
    }
}

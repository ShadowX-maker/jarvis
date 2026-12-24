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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Monochrome opt-in settings screen for Jarvis Proactive Context Triggers.
 */
@Composable
fun ProactiveView(
    lowBatteryEnabled: Boolean,
    morningEnabled: Boolean,
    urgentBurstEnabled: Boolean,
    quietHoursEnabled: Boolean,
    onToggleLowBattery: (Boolean) -> Unit,
    onToggleMorning: (Boolean) -> Unit,
    onToggleUrgentBurst: (Boolean) -> Unit,
    onToggleQuietHours: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalJarvisPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        SettingsTopBar(title = "proactive", backLabel = "back", onBack = onBack)

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "opt-in suggestions only. jarvis never auto-sends messages or places calls.",
            style = JarvisTypography.bodyLight,
            color = palette.secondary
        )

        Spacer(modifier = Modifier.height(24.dp))
        HairlineDivider()

        ProactiveToggleRow(
            label = "low battery alert",
            subtitle = "suggests power save below 15% when unplugged",
            checked = lowBatteryEnabled,
            onToggle = onToggleLowBattery
        )
        HairlineDivider()

        ProactiveToggleRow(
            label = "morning prompt",
            subtitle = "first unlock after 6 am (once per day)",
            checked = morningEnabled,
            onToggle = onToggleMorning
        )
        HairlineDivider()

        ProactiveToggleRow(
            label = "busy chat burst",
            subtitle = "3+ non-otp alerts from same app in 2 min",
            checked = urgentBurstEnabled,
            onToggle = onToggleUrgentBurst
        )
        HairlineDivider()

        ProactiveToggleRow(
            label = "quiet hours",
            subtitle = "silence battery & burst alerts 10 pm – 7 am",
            checked = quietHoursEnabled,
            onToggle = onToggleQuietHours
        )
        HairlineDivider()
    }
}

@Composable
private fun ProactiveToggleRow(
    label: String,
    subtitle: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val palette = LocalJarvisPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onToggle(!checked) }
            .padding(vertical = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp)
        ) {
            Text(
                text = label,
                style = JarvisTypography.bodyLight,
                color = palette.primary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = JarvisTypography.statusMono,
                color = palette.secondary
            )
        }
        MonochromeSwitch(
            checked = checked,
            onCheckedChange = onToggle
        )
    }
}

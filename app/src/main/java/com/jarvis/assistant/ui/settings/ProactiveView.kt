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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Modern card-based opt-in settings screen for Jarvis Proactive Context Triggers.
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
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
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
                text = "Proactive",
                style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Opt-in suggestions only. Jarvis never auto-sends messages or places calls.",
                style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                color = palette.secondary
            )

            Spacer(modifier = Modifier.height(20.dp))

            JarvisSectionHeader("Smart Triggers")
            JarvisCard {
                ProactiveToggleRow(
                    icon = JarvisIcons.Skills,
                    label = "Low Battery Alert",
                    subtitle = "Suggests power save below 15% when unplugged",
                    checked = lowBatteryEnabled,
                    onToggle = onToggleLowBattery
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                ProactiveToggleRow(
                    icon = JarvisIcons.Sun,
                    label = "Morning Prompt",
                    subtitle = "First unlock after 6 AM (once per day)",
                    checked = morningEnabled,
                    onToggle = onToggleMorning
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                ProactiveToggleRow(
                    icon = JarvisIcons.Bell,
                    label = "Busy Chat Burst",
                    subtitle = "3+ non-OTP alerts from same app in 2 min",
                    checked = urgentBurstEnabled,
                    onToggle = onToggleUrgentBurst
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            JarvisSectionHeader("Schedule Guard")
            JarvisCard {
                ProactiveToggleRow(
                    icon = JarvisIcons.Moon,
                    label = "Quiet Hours",
                    subtitle = "Silence battery & burst alerts 10 PM – 7 AM",
                    checked = quietHoursEnabled,
                    onToggle = onToggleQuietHours
                )
            }

            Spacer(modifier = Modifier.height(22.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.PROACTIVE,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun ProactiveToggleRow(
    icon: ImageVector,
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
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .padding(end = 14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) palette.accentBlue else palette.secondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text(
                    text = label,
                    style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                    color = palette.primary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = JarvisTypography.bodySmall,
                    color = palette.secondary
                )
            }
        }
        MonochromeSwitch(
            checked = checked,
            onCheckedChange = onToggle
        )
    }
}

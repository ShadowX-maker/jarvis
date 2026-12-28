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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.JarvisContactStore
import com.jarvis.assistant.data.JarvisModeStore
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import com.jarvis.assistant.ui.components.ambientScreenBackground

/**
 * Modern card-based opt-in settings screen for Friday Proactive Triggers,
 * Call Briefings, Commute Mode, Focus Coach, Place/Wi-Fi Modes, VIP Callers, and Aliases.
 */
@Composable
fun ProactiveView(
    lowBatteryEnabled: Boolean,
    morningEnabled: Boolean,
    urgentBurstEnabled: Boolean,
    quietHoursEnabled: Boolean,
    callBriefingEnabled: Boolean,
    commuteModeEnabled: Boolean,
    focusActive: Boolean,
    focusLabel: String,
    savedModes: List<JarvisModeStore.ModeProfile>,
    activeModeName: String,
    vipContacts: List<String>,
    contactAliases: List<JarvisContactStore.ContactAlias>,
    onToggleLowBattery: (Boolean) -> Unit,
    onToggleMorning: (Boolean) -> Unit,
    onToggleUrgentBurst: (Boolean) -> Unit,
    onToggleQuietHours: (Boolean) -> Unit,
    onToggleCallBriefing: (Boolean) -> Unit,
    onToggleCommuteMode: (Boolean) -> Unit,
    onToggleFocusSession: () -> Unit,
    onDeleteMode: (String) -> Unit,
    onRemoveVip: (String) -> Unit,
    onRemoveAlias: (String) -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current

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
                text = "Proactive",
                style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Opt-in suggestions only. Friday never auto-sends messages, auto-calls, or records calls.",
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
                HairlineDivider(Modifier.padding(start = 50.dp))
                ProactiveToggleRow(
                    icon = JarvisIcons.PhoneControl,
                    label = "Call Briefings",
                    subtitle = "Incoming caller context & post-call quick note",
                    checked = callBriefingEnabled,
                    onToggle = onToggleCallBriefing
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                ProactiveToggleRow(
                    icon = JarvisIcons.SoundWave,
                    label = "Commute Mode",
                    subtitle = "Quick briefing prompt on Bluetooth/earbuds connect",
                    checked = commuteModeEnabled,
                    onToggle = onToggleCommuteMode
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            JarvisSectionHeader("Focus Coach (Tokna Engine)")
            JarvisCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (focusActive) "Focus Active: ${focusLabel.ifBlank { "Deep Focus" }}" else "Start 45-min Focus Session",
                            style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                            color = if (focusActive) palette.success else palette.primary
                        )
                        Text(
                            text = if (focusActive) "Tap to stop focus coaching" else "Opt-in distraction alerts via Usage Access",
                            style = JarvisTypography.bodySmall,
                            color = palette.secondary
                        )
                    }
                    Text(
                        text = if (focusActive) "Stop" else "Start",
                        style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (focusActive) palette.error else palette.cyan,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onToggleFocusSession)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            JarvisSectionHeader("Place & Wi-Fi Modes (${savedModes.size})")
            JarvisCard {
                if (savedModes.isEmpty()) {
                    Text(
                        text = "Say \"Save College mode with Wi-Fi CampusNet\" to configure modes.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    savedModes.forEachIndexed { idx, mode ->
                        val isActive = activeModeName.equals(mode.name, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isActive) "${mode.name} · Active" else mode.name,
                                    style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                                    color = if (isActive) palette.success else palette.primary
                                )
                                val detail = listOfNotNull(
                                    mode.wifiSsid.takeIf { it.isNotBlank() }?.let { "Wi-Fi: $it" },
                                    mode.skillName.takeIf { it.isNotBlank() }?.let { "Skill: $it" },
                                    if (mode.focusEnabled) "Focus" else null
                                ).joinToString(" · ")
                                if (detail.isNotEmpty()) {
                                    Text(text = detail, style = JarvisTypography.bodySmall, color = palette.secondary)
                                }
                            }
                            Text(
                                text = "Remove",
                                style = JarvisTypography.labelMedium,
                                color = palette.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onDeleteMode(mode.name) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (idx < savedModes.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            JarvisSectionHeader("Schedule Guard")
            JarvisCard {
                ProactiveToggleRow(
                    icon = JarvisIcons.Moon,
                    label = "Quiet Hours",
                    subtitle = "Silence non-VIP alerts 10 PM – 7 AM",
                    checked = quietHoursEnabled,
                    onToggle = onToggleQuietHours
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            JarvisSectionHeader("VIP Priority Callers (${vipContacts.size})")
            JarvisCard {
                if (vipContacts.isEmpty()) {
                    Text(
                        text = "Say \"Add Mom to VIP callers\" — VIP calls bypass Quiet Hours.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    vipContacts.forEachIndexed { idx, name ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = name,
                                style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                                color = palette.primary
                            )
                            Text(
                                text = "Remove",
                                style = JarvisTypography.labelMedium,
                                color = palette.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onRemoveVip(name) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (idx < vipContacts.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            JarvisSectionHeader("Relationship Aliases (${contactAliases.size})")
            JarvisCard {
                if (contactAliases.isEmpty()) {
                    Text(
                        text = "Say \"Save alias Mom as Sunita Sharma\" to call naturally.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    contactAliases.forEachIndexed { idx, entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.alias,
                                    style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                                    color = palette.primary
                                )
                                Text(
                                    text = "→ ${entry.target}",
                                    style = JarvisTypography.bodySmall,
                                    color = palette.cyan
                                )
                            }
                            Text(
                                text = "Remove",
                                style = JarvisTypography.labelMedium,
                                color = palette.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onRemoveAlias(entry.alias) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (idx < contactAliases.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                }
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

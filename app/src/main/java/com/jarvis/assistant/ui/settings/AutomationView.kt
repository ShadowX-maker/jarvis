package com.jarvis.assistant.ui.settings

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.JarvisModeStore
import com.jarvis.assistant.data.JarvisSkillScheduleStore
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import com.jarvis.assistant.ui.components.ambientScreenBackground

/**
 * Screen 24: Automation Engine — IF / THEN visual rule cards backed by real
 * Proactive triggers, JarvisModeStore profiles, and JarvisSkillScheduleStore schedules.
 */
@Composable
fun AutomationView(
    lowBatteryEnabled: Boolean,
    morningEnabled: Boolean,
    commuteModeEnabled: Boolean,
    drivingModeEnabled: Boolean,
    quietHoursEnabled: Boolean,
    callBriefingEnabled: Boolean,
    savedModes: List<JarvisModeStore.ModeProfile>,
    activeModeName: String,
    schedules: List<JarvisSkillScheduleStore.SkillSchedule>,
    onToggleLowBattery: (Boolean) -> Unit,
    onToggleMorning: (Boolean) -> Unit,
    onToggleCommuteMode: (Boolean) -> Unit,
    onToggleDrivingMode: (Boolean) -> Unit,
    onToggleQuietHours: (Boolean) -> Unit,
    onToggleCallBriefing: (Boolean) -> Unit,
    onCancelSchedule: (Int) -> Unit,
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
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            SettingsTopBar(title = "Automation Engine", onBack = onBack)

            JarvisSectionHeader("IF / THEN SYSTEM RULES")

            AutomationRuleCard(
                trigger = "IF Battery drops below 15%",
                action = "THEN Speak low-battery alert & offer saver tips",
                enabled = lowBatteryEnabled,
                onToggle = onToggleLowBattery
            )
            Spacer(modifier = Modifier.height(10.dp))

            AutomationRuleCard(
                trigger = "IF Morning wake window opens",
                action = "THEN Prepare daily briefing summary",
                enabled = morningEnabled,
                onToggle = onToggleMorning
            )
            Spacer(modifier = Modifier.height(10.dp))

            AutomationRuleCard(
                trigger = "IF Car Bluetooth connects",
                action = "THEN Suggest switching to Commute / Driving Mode",
                enabled = commuteModeEnabled,
                onToggle = onToggleCommuteMode
            )
            Spacer(modifier = Modifier.height(10.dp))

            AutomationRuleCard(
                trigger = "IF Driving Mode is active",
                action = "THEN Voice-first replies, hands-free safety lock",
                enabled = drivingModeEnabled,
                onToggle = onToggleDrivingMode
            )
            Spacer(modifier = Modifier.height(10.dp))

            AutomationRuleCard(
                trigger = "IF Incoming call arrives",
                action = "THEN Brief caller context (VIP / recent notes)",
                enabled = callBriefingEnabled,
                onToggle = onToggleCallBriefing
            )
            Spacer(modifier = Modifier.height(10.dp))

            AutomationRuleCard(
                trigger = "IF Quiet Hours (10 PM – 7 AM)",
                action = "THEN Suppress proactive interruptions",
                enabled = quietHoursEnabled,
                onToggle = onToggleQuietHours
            )

            Spacer(modifier = Modifier.height(18.dp))
            JarvisSectionHeader("SCHEDULED ROUTINES (${schedules.size})")

            if (schedules.isEmpty()) {
                JarvisCard {
                    Text(
                        text = "No scheduled routines yet. Say \"schedule morning routine at 7:30 am weekdays\" to create one.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                JarvisCard {
                    schedules.forEachIndexed { idx, s ->
                        val timeText = String.format("%02d:%02d", s.hour, s.minute)
                        val daysText = JarvisSkillScheduleStore.formatDaysMask(s.daysMask)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "IF $timeText · $daysText",
                                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                                    color = palette.cyan
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "THEN Run \"${s.skillName}\"",
                                    style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                                    color = palette.primary
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.stopBg)
                                    .clickable { onCancelSchedule(s.id) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Remove",
                                    style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                                    color = palette.stopFg
                                )
                            }
                        }
                        if (idx < schedules.lastIndex) HairlineDivider()
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            JarvisSectionHeader("PLACE & WI-FI MODES (${savedModes.size})")

            if (savedModes.isEmpty()) {
                JarvisCard {
                    Text(
                        text = "No custom modes saved yet. Say \"create work mode with focus on\" to link Wi-Fi or routines.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                JarvisCard {
                    savedModes.forEachIndexed { idx, mode ->
                        val active = mode.name.equals(activeModeName, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.name,
                                    style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (active) palette.cyan else palette.primary
                                )
                                val detail = buildList {
                                    if (mode.wifiSsid.isNotBlank()) add("Wi-Fi: ${mode.wifiSsid}")
                                    if (mode.skillName.isNotBlank()) add("Skill: ${mode.skillName}")
                                    if (mode.focusEnabled) add("Focus ON")
                                }.joinToString(" · ").ifBlank { "Custom profile" }
                                Text(
                                    text = detail,
                                    style = JarvisTypography.bodySmall,
                                    color = palette.secondary
                                )
                            }
                            if (active) {
                                Text(
                                    text = "ACTIVE",
                                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                                    color = palette.success
                                )
                            }
                        }
                        if (idx < savedModes.lastIndex) HairlineDivider()
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.SKILLS,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun AutomationRuleCard(
    trigger: String,
    action: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surfaceVariant)
            .border(
                1.dp,
                if (enabled) palette.accent.copy(alpha = 0.42f) else palette.divider,
                shape
            )
            .padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = trigger,
                style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled) palette.primary else palette.secondary
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = action,
                style = JarvisTypography.bodySmall,
                color = palette.secondary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        MonochromeSwitch(checked = enabled, onCheckedChange = onToggle)
    }
}

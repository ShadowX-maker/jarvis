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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.JarvisSkillStore
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard

/**
 * Screen 18: Routines & Macros — exact chevron-card layout matching v5.0 poster
 * (Morning Boost, Driving Mode, Work/Focus Mode, Night Routine + custom saved skills).
 */
@Composable
fun RoutinesView(
    drivingModeEnabled: Boolean,
    focusActive: Boolean,
    savedSkills: List<JarvisSkillStore.SkillEntry>,
    onRunRoutine: (String) -> Unit,
    onToggleDrivingMode: () -> Unit,
    onOpenFocus: () -> Unit,
    onOpenAutomation: () -> Unit,
    onOpenSkills: () -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit,
    onOpenContextAutomation: () -> Unit = {}
) {
    val palette = LocalJarvisPalette.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.62f)
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
            ) {
                SettingsTopBar(title = "Routines", onBack = onBack)

                Spacer(modifier = Modifier.height(6.dp))
                JarvisSectionHeader("ONE-TAP ROUTINES")

                RoutineChevronCard(
                    icon = JarvisIcons.Sun,
                    title = "Morning Boost",
                    subtitle = "Battery, reminders, tasks & daily briefing",
                    badge = "RUN",
                    badgeColor = palette.cyan,
                    onClick = { onRunRoutine("morning_briefing") }
                )
                Spacer(modifier = Modifier.height(10.dp))

                RoutineChevronCard(
                    icon = JarvisIcons.Globe,
                    title = "Smart Context & Geo-Fences",
                    subtitle = "Location zones & Bluetooth auto-triggers",
                    badge = "AUTO",
                    badgeColor = palette.success,
                    onClick = onOpenContextAutomation
                )
                Spacer(modifier = Modifier.height(10.dp))

                RoutineChevronCard(
                    icon = JarvisIcons.PhoneControl,
                    title = "Driving Mode",
                    subtitle = "Hands-free safety voice replies",
                    badge = if (drivingModeEnabled) "ON" else "OFF",
                    badgeColor = if (drivingModeEnabled) palette.success else palette.textMuted,
                    onClick = onToggleDrivingMode
                )
                Spacer(modifier = Modifier.height(10.dp))

                RoutineChevronCard(
                    icon = JarvisIcons.Skills,
                    title = "Focus Mode",
                    subtitle = "Countdown ring & distraction coaching",
                    badge = if (focusActive) "ACTIVE" else "START",
                    badgeColor = if (focusActive) palette.success else palette.cyan,
                    onClick = onOpenFocus
                )
                Spacer(modifier = Modifier.height(10.dp))

                RoutineChevronCard(
                    icon = JarvisIcons.Proactive,
                    title = "Automation Rules",
                    subtitle = "IF / THEN triggers, schedules & Wi-Fi modes",
                    badge = "RULES",
                    badgeColor = palette.cyan,
                    onClick = onOpenAutomation
                )
                Spacer(modifier = Modifier.height(10.dp))

                RoutineChevronCard(
                    icon = JarvisIcons.Moon,
                    title = "Night Routine",
                    subtitle = "Wrap-up summary & calm night state",
                    badge = "RUN",
                    badgeColor = palette.cyan,
                    onClick = { onRunRoutine("night_mode") }
                )

                if (savedSkills.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(18.dp))
                    JarvisSectionHeader("CUSTOM SKILLS (${savedSkills.size})")
                    savedSkills.forEach { skill ->
                        RoutineChevronCard(
                            icon = JarvisIcons.Tool,
                            title = skill.name,
                            subtitle = "${skill.steps.size} step(s)",
                            badge = "SKILL",
                            badgeColor = palette.cyan,
                            onClick = onOpenSkills
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }
                Spacer(modifier = Modifier.height(70.dp))
            }

            JarvisBottomNav(
                selectedTab = JarvisNavTab.SKILLS,
                onSelectTab = onSelectNavTab
            )
        }

        // Floating crimson + button matching Screen 18
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 22.dp, bottom = 92.dp)
                .size(54.dp)
                .clip(CircleShape)
                .background(palette.accent)
                .border(1.5.dp, palette.cyan.copy(alpha = 0.7f), CircleShape)
                .clickable(onClick = onOpenAutomation)
        ) {
            Text(
                text = "+",
                style = JarvisTypography.displayTitle.copy(fontSize = 26.sp, fontWeight = FontWeight.Medium),
                color = Color.White
            )
        }
    }
}

@Composable
private fun RoutineChevronCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String,
    badgeColor: Color,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .premiumGlassCard(cornerRadius = 16.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.accentContainer)
                .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
        ) {
            Icon(icon, contentDescription = null, tint = palette.accent, modifier = Modifier.size(19.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold),
                color = palette.primary
            )
            Text(
                text = subtitle,
                style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                color = palette.secondary
            )
        }
        Text(
            text = badge,
            style = JarvisTypography.statusMono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
            color = badgeColor,
            modifier = Modifier.padding(end = 6.dp)
        )
        Icon(
            imageVector = JarvisIcons.ChevronRight,
            contentDescription = null,
            tint = palette.iconInactive,
            modifier = Modifier.size(16.dp)
        )
    }
}

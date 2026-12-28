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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.JarvisSkillScheduleStore
import com.jarvis.assistant.data.JarvisSkillStore
import com.jarvis.assistant.data.TranscriptBuffer
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.util.Locale
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard

/**
 * Modern card-based Skills view with segmented Skills | Activity tab bar,
 * recurring Scheduled Skills section, and bottom nav.
 */
@Composable
fun SkillsView(
    skills: List<JarvisSkillStore.SkillEntry>,
    schedules: List<JarvisSkillScheduleStore.SkillSchedule>,
    onDeleteSkill: (String) -> Unit,
    onCancelSchedule: (Int) -> Unit,
    onClearAll: () -> Unit,
    onOpenActivityTab: () -> Unit,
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
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Skills",
                style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        JarvisSegmentedTabs(
            leftLabel = "Skills",
            rightLabel = "Activity",
            leftSelected = true,
            onSelectLeft = {},
            onSelectRight = onOpenActivityTab
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Text(
                text = "Teach Friday custom macros by voice — e.g. \"When I say college mode, mute volume and set a 60 min timer.\" You can also ask her to schedule any saved skill.",
                style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                color = palette.secondary
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (skills.isEmpty()) {
                JarvisCard(modifier = Modifier.padding(vertical = 4.dp)) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp)
                    ) {
                        Icon(
                            imageVector = JarvisIcons.Skills,
                            contentDescription = null,
                            tint = palette.accentBlue,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No custom skills yet",
                            style = JarvisTypography.titleLight.copy(fontSize = 16.sp),
                            color = palette.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Only safe direct tools are permitted inside saved macros.",
                            style = JarvisTypography.bodySmall,
                            color = palette.secondary
                        )
                    }
                }
            } else {
                skills.forEach { skill ->
                    JarvisCard(modifier = Modifier.padding(bottom = 12.dp)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = JarvisIcons.Skills,
                                        contentDescription = null,
                                        tint = palette.warning,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = skill.name.replaceFirstChar { it.uppercase() },
                                        style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold),
                                        color = palette.primary
                                    )
                                }
                                Text(
                                    text = "Remove",
                                    style = JarvisTypography.labelMedium,
                                    color = palette.error,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onDeleteSkill(skill.name) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            if (skill.description.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = skill.description,
                                    style = JarvisTypography.bodySmall,
                                    color = palette.secondary
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            val stepLabels = skill.steps.joinToString(" · ") {
                                TranscriptBuffer.formatToolLabel(it.tool)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.accentContainer)
                                    .border(1.dp, palette.accent.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "${skill.steps.size} steps: $stepLabels",
                                    style = JarvisTypography.statusMono,
                                    color = palette.cyan
                                )
                            }
                        }
                    }
                }
            }

            if (schedules.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                JarvisSectionHeader("Scheduled Prompts (${schedules.size})")
                JarvisCard {
                    schedules.forEachIndexed { idx, sched ->
                        val timeStr = String.format(Locale.US, "%02d:%02d", sched.hour, sched.minute)
                        val daysStr = JarvisSkillScheduleStore.formatDaysMask(sched.daysMask)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sched.skillName.replaceFirstChar { it.uppercase() },
                                    style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                                    color = palette.primary
                                )
                                Text(
                                    text = "$timeStr · $daysStr",
                                    style = JarvisTypography.statusMono,
                                    color = palette.cyan
                                )
                            }
                            Text(
                                text = "Cancel",
                                style = JarvisTypography.labelMedium,
                                color = palette.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onCancelSchedule(sched.id) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        if (idx < schedules.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }
        }

        // Bottom summary + Clear bar
        HairlineDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.background)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${skills.size} saved · ${schedules.size} scheduled",
                style = JarvisTypography.bodySmall,
                color = palette.secondary
            )
            if (skills.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .premiumGlassCard(cornerRadius = 999.dp)
                        .clickable(onClick = onClearAll)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Clear",
                        style = JarvisTypography.labelMedium,
                        color = palette.accentBlue
                    )
                }
            }
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.SKILLS,
            onSelectTab = onSelectNavTab
        )
    }
}

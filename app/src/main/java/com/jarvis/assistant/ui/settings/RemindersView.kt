package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jarvis.assistant.data.JarvisReminderStore
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Screen 16: Reminders — real AlarmManager reminders backed by JarvisReminderStore
 * with quick presets (+15m, +30m, +1h, +3h, +1d) and instant cancellation.
 */
@Composable
fun RemindersView(
    reminders: List<JarvisReminderStore.ReminderEntry>,
    onAddReminder: (text: String, triggerAtMs: Long) -> Unit,
    onCancelReminder: (Int) -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val timeFmt = remember { SimpleDateFormat("EEE, h:mm a", Locale.US) }
    var dialogOpen by remember { mutableStateOf(false) }
    var textDraft by remember { mutableStateOf("") }
    var offsetMinutes by remember { mutableIntStateOf(30) }

    val presets = listOf(
        15 to "+15m",
        30 to "+30m",
        60 to "+1h",
        180 to "+3h",
        1440 to "+1d"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            SettingsTopBar(title = "Reminders", onBack = onBack)

            JarvisSectionHeader("UPCOMING (${reminders.size})")

            if (reminders.isEmpty()) {
                JarvisCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No active reminders",
                            style = JarvisTypography.labelLarge,
                            color = palette.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap + Add Reminder below or say \"30 minute baad yaad dilana\".",
                            style = JarvisTypography.bodySmall,
                            color = palette.secondary
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    reminders.forEach { entry ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.surfaceVariant)
                                .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 13.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(palette.accentContainer)
                                    .border(1.dp, palette.accent.copy(alpha = 0.6f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = JarvisIcons.Bell,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = timeFmt.format(Date(entry.triggerAtMs)),
                                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                    color = palette.cyan
                                )
                                Text(
                                    text = entry.text,
                                    style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                                    color = palette.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.stopBg)
                                    .clickable { onCancelReminder(entry.id) }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "Cancel",
                                    style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                                    color = palette.stopFg
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.accent)
                    .clickable {
                        textDraft = ""
                        offsetMinutes = 30
                        dialogOpen = true
                    }
                    .padding(vertical = 13.dp)
            ) {
                Text(
                    text = "+ Add Reminder",
                    style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.PROACTIVE,
            onSelectTab = onSelectNavTab
        )
    }

    if (dialogOpen) {
        Dialog(onDismissRequest = { dialogOpen = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                    .padding(20.dp)
            ) {
                Text(
                    text = "New Reminder",
                    style = JarvisTypography.titleLight,
                    color = palette.primary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.background)
                        .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (textDraft.isEmpty()) {
                        Text("What should Friday remind you?", style = JarvisTypography.bodyLight, color = palette.secondary)
                    }
                    BasicTextField(
                        value = textDraft,
                        onValueChange = { textDraft = it },
                        singleLine = true,
                        textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "WHEN",
                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                    color = palette.textMuted
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { (mins, label) ->
                        val active = offsetMinutes == mins
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) palette.accent else palette.background)
                                .border(1.dp, if (active) palette.accent else palette.divider, RoundedCornerShape(999.dp))
                                .clickable { offsetMinutes = mins }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = label,
                                style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                                color = if (active) Color.White else palette.primary
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.background)
                            .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                            .clickable { dialogOpen = false }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text("Cancel", style = JarvisTypography.labelMedium, color = palette.secondary)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.accent)
                            .clickable {
                                val clean = textDraft.trim()
                                if (clean.isNotEmpty()) {
                                    val triggerMs = System.currentTimeMillis() + offsetMinutes * 60_000L
                                    onAddReminder(clean, triggerMs)
                                    dialogOpen = false
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                    ) {
                        Text(
                            "Schedule",
                            style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

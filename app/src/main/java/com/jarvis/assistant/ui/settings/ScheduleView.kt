package com.jarvis.assistant.ui.settings

import android.content.Intent
import android.provider.CalendarContract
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.JarvisReminderStore
import com.jarvis.assistant.data.JarvisTaskStore
import com.jarvis.assistant.tools.CalendarHelper
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * F.R.I.D.A.Y. Screen 07 — Today's Schedule:
 * Read-only Calendar agenda, upcoming reminders, pending tasks, and quick crimson actions.
 */
@Composable
fun ScheduleView(
    reminders: List<JarvisReminderStore.ReminderEntry>,
    tasks: List<JarvisTaskStore.TaskItem>,
    onStartVoiceBriefing: () -> Unit,
    onToggleTask: (Int, Boolean) -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }
    val hasCalendarPerm = remember(refreshTick) { CalendarHelper.hasCalendarPermission(context) }
    val events = remember(refreshTick, hasCalendarPerm) {
        if (hasCalendarPerm) CalendarHelper.getEventsSilent(context, daysAhead = 2) else emptyList()
    }
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.US) }
    val dayFmt = remember { SimpleDateFormat("EEE, MMM d", Locale.US) }
    val pendingTasks = remember(tasks) { tasks.filterNot { it.done }.take(8) }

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
            SettingsTopBar(title = "Today's Schedule", backLabel = "back", onBack = onBack)

            // Quick action row echoing mockup panel 07 crimson action buttons.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ScheduleActionButton(
                    label = "Briefing",
                    primary = true,
                    onClick = onStartVoiceBriefing,
                    modifier = Modifier.weight(1f)
                )
                ScheduleActionButton(
                    label = "Open Calendar",
                    primary = false,
                    onClick = {
                        val calIntent = Intent(Intent.ACTION_VIEW).apply {
                            data = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(calIntent) }
                    },
                    modifier = Modifier.weight(1f)
                )
                ScheduleActionButton(
                    label = "Refresh",
                    primary = false,
                    onClick = { refreshTick++ }
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            JarvisSectionHeader("Calendar Timeline (${events.size})")
            JarvisCard {
                when {
                    !hasCalendarPerm -> Text(
                        text = "Calendar permission is off. Ask Friday \"What's on my calendar?\" to grant read-only access.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                    events.isEmpty() -> Text(
                        text = "Clear schedule for the next 48 hours.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                    else -> events.forEachIndexed { idx, ev ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (ev.allDay) {
                                        "${dayFmt.format(Date(ev.beginMs))} · All day"
                                    } else {
                                        "${timeFmt.format(Date(ev.beginMs))} – ${timeFmt.format(Date(ev.endMs))}"
                                    },
                                    style = JarvisTypography.statusMono,
                                    color = palette.cyan
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = ev.title,
                                    style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                                    color = palette.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (idx < events.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 36.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            JarvisSectionHeader("Upcoming Reminders (${reminders.size})")
            JarvisCard {
                if (reminders.isEmpty()) {
                    Text(
                        text = "No active reminders scheduled.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    reminders.forEachIndexed { idx, r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = r.text,
                                style = JarvisTypography.bodyLight,
                                color = palette.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${dayFmt.format(Date(r.triggerAtMs))} · ${timeFmt.format(Date(r.triggerAtMs))}",
                                style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                                color = palette.cyan
                            )
                        }
                        if (idx < reminders.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            JarvisSectionHeader("Action Items (${pendingTasks.size})")
            JarvisCard {
                if (pendingTasks.isEmpty()) {
                    Text(
                        text = "No pending tasks — you're all caught up, Boss.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                } else {
                    pendingTasks.forEachIndexed { idx, task ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleTask(task.id, true) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, palette.accent.copy(alpha = 0.8f), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.title,
                                    style = JarvisTypography.bodyLight,
                                    color = palette.primary
                                )
                                if (task.goal.isNotBlank()) {
                                    Text(
                                        text = task.goal,
                                        style = JarvisTypography.bodySmall,
                                        color = palette.secondary
                                    )
                                }
                            }
                        }
                        if (idx < pendingTasks.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 46.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.HOME,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun ScheduleActionButton(
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (primary) palette.accent else palette.surfaceVariant)
            .border(
                1.dp,
                if (primary) palette.accent else palette.divider,
                RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (primary) Color.White else palette.primary,
            maxLines = 1
        )
    }
}

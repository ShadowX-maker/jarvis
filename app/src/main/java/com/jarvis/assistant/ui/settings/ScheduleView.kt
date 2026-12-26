package com.jarvis.assistant.ui.settings

import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ScheduleFilter(val label: String) {
    ALL("All"),
    ALARMS("Alarms"),
    EVENTS("Events"),
    TASKS("Tasks")
}

private data class TimelineItem(
    val id: String,
    val timeText: String,
    val title: String,
    val subtitle: String,
    val kind: ScheduleFilter,
    val urgent: Boolean = false,
    val taskId: Int? = null,
    val taskDone: Boolean = false
)

/**
 * F.R.I.D.A.Y. v4.5 — Screen 06: Schedule & Tasks ("Action Automation & Routines").
 * Live date header, All/Alarms/Events/Tasks filter pills, and crisp vertical timeline list.
 */
@Composable
fun ScheduleView(
    reminders: List<JarvisReminderStore.ReminderEntry>,
    tasks: List<JarvisTaskStore.TaskItem>,
    onStartVoiceBriefing: () -> Unit,
    onToggleTask: (Int, Boolean) -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit,
    onOpenTasks: () -> Unit = {},
    onOpenReminders: () -> Unit = {}
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    var filter by remember { mutableStateOf(ScheduleFilter.ALL) }

    val hasCalendarPerm = remember { CalendarHelper.hasCalendarPermission(context) }
    val events = remember(hasCalendarPerm) {
        if (hasCalendarPerm) CalendarHelper.getEventsSilent(context, daysAhead = 7) else emptyList()
    }
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.US) }
    val todayHeader = remember { SimpleDateFormat("EEEE, MMM d", Locale.US).format(Date()) }
    val weekDays = remember {
        val cal = java.util.Calendar.getInstance()
        val dowFmt = SimpleDateFormat("EE", Locale.US)
        val dayFmt = SimpleDateFormat("d", Locale.US)
        (0..6).map { offset ->
            val c = (cal.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_YEAR, offset) }
            Triple(dowFmt.format(c.time).take(2).uppercase(), dayFmt.format(c.time), offset == 0)
        }
    }

    val allItems = remember(events, reminders, tasks) {
        buildList {
            reminders.forEach { r ->
                add(
                    TimelineItem(
                        id = "rem_${r.id}",
                        timeText = timeFmt.format(Date(r.triggerAtMs)),
                        title = r.text,
                        subtitle = "Voice Reminder",
                        kind = ScheduleFilter.ALARMS,
                        urgent = true
                    )
                )
            }
            events.forEach { ev ->
                add(
                    TimelineItem(
                        id = "ev_${ev.beginMs}_${ev.title}",
                        timeText = if (ev.allDay) "ALL DAY" else timeFmt.format(Date(ev.beginMs)),
                        title = ev.title,
                        subtitle = if (ev.allDay) "All-day Calendar Event" else "Calendar Event",
                        kind = ScheduleFilter.EVENTS,
                        urgent = false
                    )
                )
            }
            tasks.filterNot { it.done }.forEach { t ->
                add(
                    TimelineItem(
                        id = "task_${t.id}",
                        timeText = "TASK",
                        title = t.title,
                        subtitle = t.goal.ifBlank { "Pending Task" },
                        kind = ScheduleFilter.TASKS,
                        urgent = false,
                        taskId = t.id,
                        taskDone = t.done
                    )
                )
            }
        }
    }

    val filtered = remember(allItems, filter) {
        if (filter == ScheduleFilter.ALL) allItems else allItems.filter { it.kind == filter }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBack)
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            ) {
                Icon(
                    imageVector = JarvisIcons.Back,
                    contentDescription = "Back",
                    tint = palette.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Schedule & Tasks",
                        style = JarvisTypography.titleLight.copy(
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = palette.primary
                    )
                    Text(
                        text = todayHeader,
                        style = JarvisTypography.bodySmall.copy(fontSize = 12.sp),
                        color = palette.secondary
                    )
                }
            }

            // Quick Clock App shortcut
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .clickable {
                        runCatching {
                            context.startActivity(
                                Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "Clock",
                    style = JarvisTypography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = palette.cyan
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            // Compact 7-day calendar strip (Screen 17)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.accent.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                weekDays.forEach { (dow, dayNum, isToday) ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isToday) palette.accent else Color.Transparent)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = dow,
                            style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                            color = if (isToday) Color.White.copy(alpha = 0.85f) else palette.textMuted
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = dayNum,
                            style = JarvisTypography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                            color = if (isToday) Color.White else palette.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick open dedicated Tasks (15) & Reminders (16) engines
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenTasks)
                        .padding(vertical = 9.dp)
                ) {
                    Text(
                        text = "Tasks Engine (${tasks.count { !it.done }})",
                        style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.cyan
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenReminders)
                        .padding(vertical = 9.dp)
                ) {
                    Text(
                        text = "Reminders (${reminders.size})",
                        style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.cyan
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Filter Tab Pills: All (crimson active) | Alarms | Events | Tasks
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ScheduleFilter.entries.forEach { tab ->
                    val active = filter == tab
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (active) palette.accent else palette.surfaceVariant)
                            .border(1.dp, if (active) palette.accent else palette.divider, RoundedCornerShape(999.dp))
                            .clickable { filter = tab }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = tab.label,
                            style = JarvisTypography.labelMedium.copy(
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (active) Color.White else palette.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.divider, RoundedCornerShape(18.dp))
                        .padding(20.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Nothing scheduled here yet",
                            style = JarvisTypography.labelLarge,
                            color = palette.primary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Say \"Subah 6:30 ka alarm laga de\" or \"Add task finish notes\" to fill your timeline.",
                            style = JarvisTypography.bodySmall,
                            color = palette.secondary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(palette.accent)
                                    .clickable(onClick = onStartVoiceBriefing)
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = "Voice Briefing",
                                    style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                            if (hasCalendarPerm) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(palette.background)
                                        .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                                        .clickable {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Intent.ACTION_VIEW, CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()).apply {
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                )
                                            }
                                        }
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "Open Calendar",
                                        style = JarvisTypography.labelMedium,
                                        color = palette.primary
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    filtered.forEach { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(palette.surfaceVariant)
                                .border(
                                    1.dp,
                                    if (item.urgent) palette.accent.copy(alpha = 0.45f) else palette.divider,
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    if (item.taskId != null) {
                                        onToggleTask(item.taskId, !item.taskDone)
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(if (item.urgent) palette.accentContainer else palette.background)
                                    .border(
                                        1.dp,
                                        if (item.urgent) palette.accent else palette.divider,
                                        CircleShape
                                    )
                            ) {
                                Icon(
                                    imageVector = when (item.kind) {
                                        ScheduleFilter.ALARMS -> JarvisIcons.Bell
                                        ScheduleFilter.EVENTS -> JarvisIcons.Proactive
                                        else -> JarvisIcons.Skills
                                    },
                                    contentDescription = null,
                                    tint = if (item.urgent) palette.accent else palette.secondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.timeText,
                                    style = JarvisTypography.statusMono.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (item.urgent) palette.cyan else palette.secondary
                                )
                                Text(
                                    text = item.title,
                                    style = JarvisTypography.bodyLight.copy(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = palette.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.subtitle,
                                    style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                                    color = palette.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (item.kind == ScheduleFilter.ALARMS) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(palette.accentContainer)
                                        .border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "Active",
                                        style = JarvisTypography.statusMono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                        color = palette.cyan
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.PROACTIVE,
            onSelectTab = onSelectNavTab
        )
    }
}

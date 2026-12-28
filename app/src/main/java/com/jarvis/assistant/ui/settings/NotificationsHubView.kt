package com.jarvis.assistant.ui.settings

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.JarvisReminderStore
import com.jarvis.assistant.service.JarvisNotificationListener
import com.jarvis.assistant.tools.CalendarHelper
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard

/**
 * Screen 27: Notifications Hub — grouped real notifications, calendar alerts,
 * upcoming reminders, and proactive system notices.
 */
@Composable
fun NotificationsHubView(
    reminders: List<JarvisReminderStore.ReminderEntry>,
    drivingModeEnabled: Boolean,
    focusActive: Boolean,
    focusLabel: String,
    onOpenProactive: () -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.US) }

    val listenerOn = remember(context) { JarvisNotificationListener.isEnabled(context) }
    val recentNotifs = remember(listenerOn) {
        if (listenerOn) JarvisNotificationListener.getRecent(limit = 12) else emptyList()
    }
    val events = remember(context) {
        if (CalendarHelper.hasCalendarPermission(context)) {
            CalendarHelper.getEventsSilent(context, daysAhead = 2).take(4)
        } else emptyList()
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    SettingsTopBar(title = "Notifications Hub", onBack = onBack)
                }
                Text(
                    text = "Rules",
                    style = JarvisTypography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = palette.cyan,
                    modifier = Modifier
                        .premiumGlassCard(cornerRadius = 999.dp)
                        .clickable(onClick = onOpenProactive)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }

            // 1. System Status
            JarvisSectionHeader("SYSTEM")
            JarvisCard {
                HubRow(
                    icon = JarvisIcons.Shield,
                    title = if (listenerOn) "Notification Access Active" else "Notification Access Off",
                    body = if (listenerOn) "Privacy filter drops OTPs & banking alerts automatically." else "Tap to enable real notification & media tracking.",
                    time = if (listenerOn) "LIVE" else "OFF",
                    onClick = {
                        if (!listenerOn) {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                })
                            }
                        }
                    }
                )
                if (drivingModeEnabled) {
                    HairlineDivider(Modifier.padding(start = 50.dp))
                    HubRow(JarvisIcons.PhoneControl, "Driving Mode Active", "Hands-free voice safety triage is enabled.", "ON") {}
                }
                if (focusActive) {
                    HairlineDivider(Modifier.padding(start = 50.dp))
                    HubRow(JarvisIcons.Skills, "Focus: ${focusLabel.ifBlank { "Deep Focus" }}", "Active session running.", "ACTIVE") {}
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 2. Reminders
            JarvisSectionHeader("REMINDERS (${reminders.size})")
            if (reminders.isEmpty()) {
                JarvisCard {
                    Text(
                        text = "No upcoming reminders right now.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                JarvisCard {
                    reminders.take(5).forEachIndexed { idx, r ->
                        HubRow(
                            icon = JarvisIcons.Bell,
                            title = r.text,
                            body = "Scheduled reminder",
                            time = timeFmt.format(Date(r.triggerAtMs))
                        ) {}
                        if (idx < reminders.take(5).lastIndex) HairlineDivider(Modifier.padding(start = 50.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 3. Calendar
            JarvisSectionHeader("CALENDAR (${events.size})")
            if (events.isEmpty()) {
                JarvisCard {
                    Text(
                        text = "No upcoming calendar events in the next 48 hours.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                JarvisCard {
                    events.forEachIndexed { idx, ev ->
                        HubRow(
                            icon = JarvisIcons.History,
                            title = ev.title,
                            body = if (ev.allDay) "All-day event" else "Calendar event",
                            time = if (ev.allDay) "TODAY" else timeFmt.format(Date(ev.beginMs))
                        ) {}
                        if (idx < events.lastIndex) HairlineDivider(Modifier.padding(start = 50.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 4. Recent App Alerts (privacy-scrubbed in-memory listener)
            JarvisSectionHeader("APP ALERTS (${recentNotifs.size})")
            if (recentNotifs.isEmpty()) {
                JarvisCard {
                    Text(
                        text = if (listenerOn) "Inbox clear — no recent non-sensitive notifications." else "Enable Notification Access above to see recent alerts here.",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                JarvisCard {
                    recentNotifs.forEachIndexed { idx, n ->
                        HubRow(
                            icon = JarvisIcons.Proactive,
                            title = "${n.appName}: ${n.title.ifBlank { "Notification" }}",
                            body = n.text.ifBlank { "Tap to inspect in app" },
                            time = timeFmt.format(Date(n.postedAtMs))
                        ) {}
                        if (idx < recentNotifs.lastIndex) HairlineDivider(Modifier.padding(start = 50.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.HOME,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun HubRow(
    icon: ImageVector,
    title: String,
    body: String,
    time: String,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(19.dp))
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = JarvisTypography.bodyLight.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                color = palette.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = body,
                style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                color = palette.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = time,
            style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
            color = palette.textMuted
        )
    }
}

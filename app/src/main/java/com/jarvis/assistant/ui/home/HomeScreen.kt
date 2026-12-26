package com.jarvis.assistant.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jarvis.assistant.tools.CalendarHelper
import com.jarvis.assistant.tools.ClipboardHelper
import com.jarvis.assistant.ui.orb.JarvisOrb
import com.jarvis.assistant.ui.orb.OrbState
import com.jarvis.assistant.ui.settings.JarvisBottomNav
import com.jarvis.assistant.ui.settings.JarvisNavTab
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * F.R.I.D.A.Y. v5.0 Home Screen Dashboard (Screen 11):
 * Greeting header with drawer menu badge, Bell & Settings buttons, "Hey Friday..." hero title,
 * radar-ring mesh waveform orb, glowing crimson waveform CTA, Driving Mode safety banner,
 * Up Next Timeline row, 2x2 Today's Briefing Bento grid (Tasks, Battery, Status, Driving Mode),
 * Start My Day Routine card, Quick Actions, Smart Suggestions, real Mini Media Player bar,
 * Ambient Listening pill, and Floating Bottom Nav Pill.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    userName: String,
    orbState: OrbState,
    audioLevel: Float,
    sessionActive: Boolean,
    micMuted: Boolean,
    speakerEnabled: Boolean,
    hasApiKey: Boolean,
    transientError: String?,
    liveCaption: String,
    activeToolLabel: String?,
    sharedItem: ClipboardHelper.SharedItem?,
    drivingModeEnabled: Boolean,
    focusActiveLabel: String?,
    activeModeName: String,
    pendingTasksCount: Int,
    completedTodayCount: Int,
    upcomingRemindersCount: Int,
    onOrbTap: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onQuickRoutine: (String) -> Unit,
    onRunOfflineCommand: (String) -> Unit,
    onPullClipboard: () -> Unit,
    onSaveSharedNote: () -> Unit,
    onSaveSharedTask: () -> Unit,
    onDismissShared: () -> Unit,
    onToggleDrivingMode: () -> Unit,
    onToggleFocusQuick: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenKnowledgeGraph: () -> Unit,
    onOpenProactive: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit,
    activeModelLabel: String = "Live 1 · Auto",
    wakeWordEnabled: Boolean = true,
    onToggleWakeWord: () -> Unit = {},
    onOpenVision: () -> Unit = {},
    onOpenWorkflow: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onOpenFocus: () -> Unit = {},
    onOpenMedia: () -> Unit = {},
    onOpenTelemetry: () -> Unit = {},
    onOpenAutomation: () -> Unit = {},
    onOpenConnectedApps: () -> Unit = {},
    onMediaAction: (String) -> Unit = {},
    nextReminderTitle: String? = null,
    nextReminderTimeMs: Long? = null
) {
    val palette = LocalJarvisPalette.current
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current

    var debugVisible by remember { mutableStateOf(false) }
    var debugState by remember { mutableStateOf<OrbState?>(null) }
    var debugAudio by remember { mutableFloatStateOf(0.55f) }
    var offlineOpen by remember { mutableStateOf(false) }
    var offlineInput by remember { mutableStateOf("") }

    val effectiveState = debugState ?: orbState
    val effectiveAudio = if (debugVisible) debugAudio else audioLevel

    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greetingPrefix = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Hey"
    }
    val greeting = if (userName.isNotBlank()) "$greetingPrefix, $userName" else greetingPrefix

    val upcomingEvents = remember(pendingTasksCount) {
        if (CalendarHelper.hasCalendarPermission(context)) {
            CalendarHelper.getEventsSilent(context, daysAhead = 2).take(2)
        } else {
            emptyList()
        }
    }
    val nextEvent = upcomingEvents.firstOrNull()
    val batteryPct = remember(context, pendingTasksCount, sessionActive) {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else null
    }
    val isMusicActive = remember(context, sessionActive, orbState) {
        runCatching {
            (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).isMusicActive
        }.getOrDefault(false)
    }
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.US) }

    val statusSubtitle = when {
        transientError != null -> transientError
        !hasApiKey -> "Add API key in Settings"
        drivingModeEnabled -> "Friday AI • Driving Mode (Hands-Free)"
        effectiveState == OrbState.LISTENING && micMuted -> "Friday AI • Mic Muted"
        effectiveState == OrbState.LISTENING -> "Friday AI • Active & Listening"
        effectiveState == OrbState.THINKING -> "Friday AI • Thinking..."
        effectiveState == OrbState.SPEAKING -> "Friday AI • Speaking"
        !activeToolLabel.isNullOrBlank() -> "Friday AI • $activeToolLabel"
        else -> "Friday AI • Ready"
    }

    val statusColor = when {
        transientError != null -> palette.error
        !hasApiKey -> palette.warning
        effectiveState == OrbState.LISTENING || effectiveState == OrbState.SPEAKING -> palette.cyan
        effectiveState == OrbState.THINKING -> palette.accent
        else -> palette.cyan.copy(alpha = 0.85f)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .drawBehind {
                // Soft upper crimson radial ambient glow behind hero orb.
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            palette.accent.copy(alpha = if (palette.isDark) 0.14f else 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(size.width / 2f, size.height * 0.28f),
                        radius = size.width * 0.68f
                    ),
                    radius = size.width * 0.68f,
                    center = Offset(size.width / 2f, size.height * 0.28f)
                )
            }
            .statusBarsPadding()
    ) {
        // Top Header Bar (arc-ring badge | greeting + subtitle | bell + settings)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onOpenDrawer,
                        onLongClick = {
                            debugVisible = !debugVisible
                            if (!debugVisible) debugState = null
                        }
                    )
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                ) {
                    Canvas(modifier = Modifier.size(22.dp)) {
                        val r = size.minDimension / 2f
                        drawCircle(
                            color = palette.accent,
                            radius = r,
                            style = Stroke(width = 2.dp.toPx())
                        )
                        drawCircle(
                            color = palette.cyan.copy(alpha = 0.7f),
                            radius = r * 0.56f,
                            style = Stroke(width = 1.4.dp.toPx())
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = greeting,
                        style = JarvisTypography.titleLight.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = palette.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = statusSubtitle,
                        style = JarvisTypography.bodySmall.copy(fontSize = 12.sp),
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeaderIconButton(
                    icon = JarvisIcons.Bell,
                    showDot = upcomingRemindersCount > 0 || !focusActiveLabel.isNullOrBlank(),
                    contentDescription = "Proactive",
                    onClick = onOpenProactive
                )
                HeaderIconButton(
                    icon = JarvisIcons.Settings,
                    showDot = false,
                    contentDescription = "Settings",
                    onClick = onOpenSettings
                )
            }
        }

        // Scrollable body
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = if (sessionActive) "“Listening...”" else "“Hey Friday...”",
                style = JarvisTypography.displayTitle.copy(
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp
                ),
                color = palette.primary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .clickable(onClick = onOpenWorkflow)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = activeModelLabel,
                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                    color = palette.cyan
                )
            }

            // Hero radar-ring mesh waveform orb
            JarvisOrb(
                state = effectiveState,
                audioLevel = effectiveAudio,
                size = 216.dp,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onOrbTap()
                }
            )

            Text(
                text = when {
                    effectiveState == OrbState.LISTENING -> "Listening to your voice"
                    effectiveState == OrbState.SPEAKING -> "Friday is speaking"
                    effectiveState == OrbState.THINKING -> activeToolLabel ?: "Thinking..."
                    else -> "Tap or speak to start"
                },
                style = JarvisTypography.labelLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = palette.primary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = liveCaption.takeIf { it.isNotBlank() } ?: "Friday is ready for your command",
                style = JarvisTypography.bodySmall.copy(fontSize = 12.sp),
                color = palette.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Primary glowing crimson waveform pill CTA (matching mockup)
            if (sessionActive) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactVoiceChip(
                        icon = if (micMuted) JarvisIcons.MicOff else JarvisIcons.Mic,
                        highlighted = micMuted,
                        onClick = onToggleMute
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .height(42.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.stopBg)
                            .border(1.dp, palette.stopFg.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onOrbTap()
                            }
                            .padding(horizontal = 24.dp)
                    ) {
                        Icon(
                            imageVector = JarvisIcons.StopSquare,
                            contentDescription = "Stop",
                            tint = palette.stopFg,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Stop",
                            style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.stopFg
                        )
                    }
                    CompactVoiceChip(
                        icon = if (speakerEnabled) JarvisIcons.Speaker else JarvisIcons.SpeakerOff,
                        highlighted = !speakerEnabled,
                        onClick = onToggleSpeaker
                    )
                }
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(126.dp)
                        .height(42.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(palette.accent, palette.cyan)
                            )
                        )
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onOrbTap()
                        }
                ) {
                    WhiteWaveformGlyph()
                }
            }

            if (debugVisible) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OrbState.entries.forEach { stateOption ->
                            val selected = debugState == stateOption
                            Text(
                                text = stateOption.name.lowercase(),
                                style = JarvisTypography.statusMono,
                                color = if (selected) palette.accent else palette.secondary,
                                modifier = Modifier.clickable { debugState = stateOption }
                            )
                        }
                    }
                    Slider(
                        value = debugAudio,
                        onValueChange = { debugAudio = it },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.accent,
                            inactiveTrackColor = palette.divider
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Smart Driving Mode safety override banner (Module #8)
            if (drivingModeEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accentContainer)
                        .border(1.dp, palette.accent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                        .clickable(onClick = onToggleDrivingMode)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "DRIVING MODE · Hands-Free Active",
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                        color = palette.cyan
                    )
                    Text(
                        text = "Exit",
                        style = JarvisTypography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        color = palette.accent
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Interactive Co-Pilot Card for Shared / Clipboard items
            if (sharedItem != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.accentContainer)
                        .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${sharedItem.sourceLabel.uppercase()} CO-PILOT",
                            style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                            color = palette.cyan
                        )
                        Text(
                            text = "Dismiss",
                            style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                            color = palette.secondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onDismissShared)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = sharedItem.text,
                        style = JarvisTypography.bodyLight.copy(fontSize = 13.sp),
                        color = palette.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MiniCardChip("Save Note", palette.accent, onSaveSharedNote)
                        MiniCardChip("Add Task", palette.teal, onSaveSharedTask)
                        MiniCardChip("Ask Voice", palette.cyan, onOrbTap)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // UP NEXT TIMELINE (2 compact real cards from Calendar / Reminders)
            val upNextItems = buildList<Pair<String, String>> {
                upcomingEvents.forEach { ev ->
                    add(ev.title to timeFmt.format(Date(ev.beginMs)))
                }
                if (size < 2 && !nextReminderTitle.isNullOrBlank()) {
                    val rTime = nextReminderTimeMs?.let { timeFmt.format(Date(it)) } ?: "Reminder"
                    add(nextReminderTitle to rTime)
                }
                if (isEmpty()) {
                    add("Schedule clear" to "Tap to add")
                }
                if (size < 2) {
                    add("$pendingTasksCount pending task(s)" to "Tasks")
                }
            }.take(2)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "UP NEXT TIMELINE",
                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                    color = palette.textMuted
                )
                Text(
                    text = "Open >",
                    style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                    color = palette.cyan,
                    modifier = Modifier.clickable(onClick = onOpenSchedule)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                upNextItems.forEach { (title, timeLabel) ->
                    UpNextMiniCard(
                        title = title,
                        timeLabel = timeLabel,
                        onClick = onOpenSchedule,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // TODAY'S BRIEFING 2x2 BENTO GRID (100% real data)
            Text(
                text = "TODAY'S BRIEFING",
                style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                color = palette.textMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp, bottom = 8.dp)
            )
            val totalTasks = (pendingTasksCount + completedTodayCount).coerceAtLeast(0)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BentoStatTile(
                    icon = JarvisIcons.History,
                    label = "Tasks",
                    value = if (totalTasks > 0) "$completedTodayCount/$totalTasks" else "0",
                    sub = if (pendingTasksCount > 0) "$pendingTasksCount pending" else "All clear",
                    accentColor = palette.cyan,
                    active = pendingTasksCount > 0,
                    onClick = onOpenSchedule,
                    modifier = Modifier.weight(1f)
                )
                BentoStatTile(
                    icon = JarvisIcons.Shield,
                    label = "Battery",
                    value = batteryPct?.let { "$it%" } ?: "--",
                    sub = if ((batteryPct ?: 100) <= 20) "Low power" else "System Health",
                    accentColor = if ((batteryPct ?: 100) <= 20) palette.warning else palette.success,
                    active = (batteryPct ?: 100) <= 20,
                    onClick = onOpenTelemetry,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BentoStatTile(
                    icon = JarvisIcons.Skills,
                    label = if (!focusActiveLabel.isNullOrBlank()) "Focus" else "Mode",
                    value = if (!focusActiveLabel.isNullOrBlank()) "Active" else activeModeName.ifBlank { "Standby" },
                    sub = if (!focusActiveLabel.isNullOrBlank()) focusActiveLabel else "Tap for Focus",
                    accentColor = if (!focusActiveLabel.isNullOrBlank()) palette.success else palette.cyan,
                    active = !focusActiveLabel.isNullOrBlank(),
                    onClick = onOpenFocus,
                    modifier = Modifier.weight(1f)
                )
                BentoStatTile(
                    icon = JarvisIcons.PhoneControl,
                    label = "Driving Mode",
                    value = if (drivingModeEnabled) "Active" else "Off",
                    sub = if (drivingModeEnabled) "Hands-free ON" else "Tap to toggle",
                    accentColor = palette.accent,
                    active = drivingModeEnabled,
                    onClick = onToggleDrivingMode,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Crimson-glow START MY DAY ROUTINE card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(palette.accentContainer, palette.surfaceVariant)
                        )
                    )
                    .border(1.dp, palette.accent.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "START MY DAY ROUTINE",
                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                    color = palette.secondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (nextEvent != null) {
                        "Next: ${nextEvent.title} at ${timeFmt.format(Date(nextEvent.beginMs))}"
                    } else {
                        "Morning Briefing · Ready"
                    },
                    style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                    color = palette.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "✓ Battery ${batteryPct?.let { "$it%" } ?: "check"} · ✓ $upcomingRemindersCount reminders · ✓ $pendingTasksCount tasks",
                    style = JarvisTypography.bodySmall,
                    color = palette.secondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .clickable { onQuickRoutine("morning_briefing") }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Run Briefing",
                        style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // QUICK ACTIONS horizontal scrollable square cards
            Text(
                text = "QUICK ACTIONS",
                style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                color = palette.textMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp, bottom = 8.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickSquareCard(JarvisIcons.Sun, "Morning\nBriefing") { onQuickRoutine("morning_briefing") }
                QuickSquareCard(JarvisIcons.SoundWave, "Lens\nVision", onOpenVision)
                QuickSquareCard(JarvisIcons.Tool, "Agent\nWorkflow", onOpenWorkflow)
                QuickSquareCard(JarvisIcons.Skills, if (!focusActiveLabel.isNullOrBlank()) "Focus\nActive" else "Focus\nMode", onOpenFocus)
                QuickSquareCard(JarvisIcons.Speaker, "Media\nControl", onOpenMedia)
                QuickSquareCard(JarvisIcons.Proactive, "Auto\nRules", onOpenAutomation)
                QuickSquareCard(JarvisIcons.Globe, "Connected\nApps", onOpenConnectedApps)
                QuickSquareCard(JarvisIcons.Bell, "System\nHealth", onOpenTelemetry)
                QuickSquareCard(JarvisIcons.Memory, "Read\nClipboard", onPullClipboard)
                QuickSquareCard(JarvisIcons.Shield, "Offline\nControl") { offlineOpen = true }
                QuickSquareCard(JarvisIcons.Moon, "Night\nMode") { onQuickRoutine("night_mode") }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // SMART SUGGESTIONS horizontal quote pills
            Text(
                text = "SMART SUGGESTIONS",
                style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                color = palette.textMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 2.dp, bottom = 8.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SuggestionPill("“What's my schedule?”", onOpenSchedule)
                SuggestionPill("“Open Voice Chat”", onOpenHistory)
                SuggestionPill("“Multimodal Vision”", onOpenVision)
                SuggestionPill("“Agent Workflow”", onOpenWorkflow)
                SuggestionPill("“Knowledge Graph”", onOpenKnowledgeGraph)
                SuggestionPill("“All Screens Menu”", onOpenDrawer)
            }

            Spacer(modifier = Modifier.height(12.dp))

            // REAL MINI MEDIA PLAYER BAR (System Audio Output, tap to open Screen 20)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceVariant)
                    .border(
                        1.dp,
                        if (isMusicActive) palette.accent.copy(alpha = 0.4f) else palette.divider,
                        RoundedCornerShape(16.dp)
                    )
                    .clickable(onClick = onOpenMedia)
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.accentContainer)
                            .border(1.dp, palette.accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    ) {
                        Icon(
                            imageVector = JarvisIcons.Speaker,
                            contentDescription = null,
                            tint = palette.cyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (isMusicActive) "System Audio · Playing" else "Media Control",
                            style = JarvisTypography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                            color = palette.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isMusicActive) "Tap for full controls & volume" else "Tap to play or adjust volume",
                            style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                            color = palette.secondary,
                            maxLines = 1
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isMusicActive) JarvisIcons.StopSquare else JarvisIcons.SoundWave,
                        contentDescription = "Play/Pause",
                        tint = palette.cyan,
                        modifier = Modifier
                            .size(22.dp)
                            .clickable { onMediaAction("play_pause") }
                    )
                    Icon(
                        imageVector = JarvisIcons.ChevronRight,
                        contentDescription = "Next",
                        tint = palette.primary,
                        modifier = Modifier
                            .size(22.dp)
                            .clickable { onMediaAction("next") }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Ambient Listening pill bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceVariant)
                    .border(
                        1.dp,
                        if (wakeWordEnabled || sessionActive) palette.accent.copy(alpha = 0.45f) else palette.divider,
                        RoundedCornerShape(16.dp)
                    )
                    .clickable(onClick = onToggleWakeWord)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = JarvisIcons.SoundWave,
                        contentDescription = null,
                        tint = if (wakeWordEnabled || sessionActive) palette.accent else palette.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Ambient Listening",
                            style = JarvisTypography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                            color = palette.primary
                        )
                        Text(
                            text = if (sessionActive) "Active voice session" else if (wakeWordEnabled) "Wake word: Hey Friday" else "Paused · tap to enable",
                            style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                            color = palette.secondary
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(
                            if (sessionActive) palette.success
                            else if (wakeWordEnabled) palette.accent
                            else palette.secondary.copy(alpha = 0.4f)
                        )
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
        }

        // Floating pill bottom nav bar with elevated glowing crimson center Mic button
        JarvisBottomNav(
            selectedTab = JarvisNavTab.HOME,
            onSelectTab = onSelectNavTab,
            onCenterMicTap = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onOrbTap()
            },
            centerMicActive = sessionActive
        )
    }

    if (offlineOpen) {
        Dialog(onDismissRequest = { offlineOpen = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                    .padding(20.dp)
            ) {
                Text(
                    text = "Offline Command",
                    style = JarvisTypography.titleLight,
                    color = palette.primary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Works without internet: \"torch on\", \"volume 70\", \"battery\", \"time\", \"open youtube\", \"alarm 7 am\".",
                    style = JarvisTypography.bodySmall,
                    color = palette.secondary
                )
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.background)
                        .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (offlineInput.isEmpty()) {
                        Text(
                            text = "Type a command...",
                            style = JarvisTypography.bodyLight,
                            color = palette.secondary
                        )
                    }
                    BasicTextField(
                        value = offlineInput,
                        onValueChange = { offlineInput = it },
                        singleLine = true,
                        textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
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
                            .clickable { offlineOpen = false }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text("Cancel", style = JarvisTypography.labelMedium, color = palette.secondary)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.accent)
                            .clickable {
                                val cmd = offlineInput.trim()
                                if (cmd.isNotEmpty()) {
                                    onRunOfflineCommand(cmd)
                                    offlineInput = ""
                                    offlineOpen = false
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                    ) {
                        Text(
                            "Run",
                            style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderIconButton(
    icon: ImageVector,
    showDot: Boolean,
    contentDescription: String,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.divider, RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = palette.primary,
            modifier = Modifier.size(18.dp)
        )
        if (showDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(palette.accent)
            )
        }
    }
}

@Composable
private fun WhiteWaveformGlyph() {
    Canvas(modifier = Modifier.size(width = 48.dp, height = 18.dp)) {
        val heights = floatArrayOf(0.28f, 0.56f, 0.88f, 0.48f, 0.96f, 0.62f, 0.34f, 0.78f, 0.45f)
        val count = heights.size
        val gap = 2.6.dp.toPx()
        val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1.8.dp.toPx())
        for (i in 0 until count) {
            val h = size.height * heights[i]
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(i * (barW + gap), (size.height - h) / 2f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

@Composable
private fun CompactVoiceChip(
    icon: ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (highlighted) palette.accentContainer else palette.surfaceVariant)
            .border(1.dp, if (highlighted) palette.accent else palette.divider, CircleShape)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (highlighted) palette.accent else palette.primary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun QuickSquareCard(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Column(
        modifier = Modifier
            .width(88.dp)
            .height(86.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = palette.accent,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = JarvisTypography.labelMedium.copy(fontSize = 11.sp, lineHeight = 14.sp),
            color = palette.primary,
            maxLines = 2
        )
    }
}

@Composable
private fun SuggestionPill(
    label: String,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
            color = palette.secondary,
            maxLines = 1
        )
    }
}

@Composable
private fun StatusMiniPill(label: String, tint: Color) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.background)
            .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MiniCardChip(
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(palette.background)
            .border(1.dp, tint.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            style = JarvisTypography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
            color = tint
        )
    }
}

@Composable
private fun UpNextMiniCard(
    title: String,
    timeLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.accent.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Text(
            text = title,
            style = JarvisTypography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = palette.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = timeLabel,
            style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
            color = palette.cyan,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BentoStatTile(
    icon: ImageVector,
    label: String,
    value: String,
    sub: String,
    accentColor: Color,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) palette.accentContainer else palette.surfaceVariant)
            .border(
                1.dp,
                if (active) accentColor.copy(alpha = 0.5f) else palette.accent.copy(alpha = 0.14f),
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                color = palette.secondary,
                maxLines = 1
            )
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accentColor,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = value,
            style = JarvisTypography.titleLight.copy(fontWeight = FontWeight.Bold),
            color = palette.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = sub,
            style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
            color = if (active) accentColor else palette.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


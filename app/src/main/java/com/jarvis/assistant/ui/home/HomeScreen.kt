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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jarvis.assistant.data.AgentPlanTracker
import com.jarvis.assistant.data.VisualCardStore
import com.jarvis.assistant.tools.CalendarHelper
import com.jarvis.assistant.tools.ClipboardHelper
import com.jarvis.assistant.ui.orb.JarvisOrb
import com.jarvis.assistant.ui.orb.OrbState
import com.jarvis.assistant.ui.settings.JarvisBottomNav
import com.jarvis.assistant.ui.settings.JarvisNavTab
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * F.R.I.D.A.Y. v3.5 Home Screen dashboard:
 * Greeting header with arc-ring badge, Bell & Settings buttons, "Hey Friday..." hero title,
 * radar-ring mesh waveform orb, glowing crimson waveform CTA, auto-dismissing Visual Card,
 * Driving Mode safety override banner, live Today's Briefing card, Start My Day Routine / HUD card,
 * horizontal Quick Actions, Floating Suggestions, and floating pill bottom nav with center Mic button.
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
    hudPlan: AgentPlanTracker.PlanSnapshot?,
    visualCard: VisualCardStore.VisualCard?,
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
    onDismissHudPlan: () -> Unit,
    onDismissVisualCard: () -> Unit,
    onToggleDrivingMode: () -> Unit,
    onToggleFocusQuick: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenKnowledgeGraph: () -> Unit,
    onOpenProactive: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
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

    LaunchedEffect(visualCard?.createdAtMs) {
        val card = visualCard ?: return@LaunchedEffect
        delay(card.autoDismissSeconds * 1000L)
        onDismissVisualCard()
    }

    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greetingPrefix = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Hey"
    }
    val greeting = if (userName.isNotBlank()) "$greetingPrefix, $userName" else greetingPrefix

    val nextEvent = remember(pendingTasksCount) {
        if (CalendarHelper.hasCalendarPermission(context)) {
            CalendarHelper.getEventsSilent(context, daysAhead = 1).firstOrNull()
        } else {
            null
        }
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
                        onClick = {},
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
                        text = "DRIVING MODE · Hands-Free (Visual Cards Off)",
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

            // Structured Visual Card (suppressed during Driving Mode)
            if (!drivingModeEnabled && visualCard != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 13.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = visualCard.type.uppercase(),
                            style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                            color = palette.cyan
                        )
                        Text(
                            text = "Dismiss",
                            style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                            color = palette.secondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onDismissVisualCard)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = visualCard.title,
                        style = JarvisTypography.titleLight.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    if (visualCard.subtitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = visualCard.subtitle,
                            style = JarvisTypography.bodySmall,
                            color = palette.cyan
                        )
                    }
                    if (visualCard.keyPoints.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        visualCard.keyPoints.forEach { pt ->
                            Text(
                                text = "• $pt",
                                style = JarvisTypography.bodyLight.copy(fontSize = 13.sp),
                                color = palette.primary
                            )
                        }
                    }
                    if (visualCard.sourceName.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Source: ${visualCard.sourceName}",
                            style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                            color = palette.secondary
                        )
                    }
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

            // TODAY'S BRIEFING card (real calendar + reminders + tasks)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenSchedule)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "TODAY'S BRIEFING",
                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                    color = palette.secondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = JarvisIcons.History,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (nextEvent != null) {
                            "Next: ${nextEvent.title} at ${timeFmt.format(Date(nextEvent.beginMs))}"
                        } else if (upcomingRemindersCount > 0) {
                            "$upcomingRemindersCount upcoming reminder(s) today"
                        } else {
                            "No calendar conflicts today"
                        },
                        style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                        color = palette.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "$pendingTasksCount pending task(s) · $completedTodayCount done today",
                    style = JarvisTypography.bodySmall,
                    color = palette.secondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusMiniPill(
                        label = if (!focusActiveLabel.isNullOrBlank()) "Focus: $focusActiveLabel" else if (activeModeName.isNotBlank()) "Mode: $activeModeName" else "Tap to open schedule",
                        tint = if (!focusActiveLabel.isNullOrBlank()) palette.success else palette.warning
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Crimson-glow START MY DAY ROUTINE / Execution HUD card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(palette.accentContainer, palette.surfaceVariant)
                        )
                    )
                    .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (hudPlan != null && hudPlan.steps.isNotEmpty()) hudPlan.title.uppercase() else "START MY DAY ROUTINE",
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                        color = palette.secondary
                    )
                    if (hudPlan != null && hudPlan.steps.isNotEmpty()) {
                        Text(
                            text = "Clear",
                            style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                            color = palette.cyan,
                            modifier = Modifier.clickable(onClick = onDismissHudPlan)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                if (hudPlan != null && hudPlan.steps.isNotEmpty()) {
                    hudPlan.steps.take(4).forEach { step ->
                        val (mark, tint) = when (step.status) {
                            AgentPlanTracker.StepStatus.DONE -> "✓" to palette.success
                            AgentPlanTracker.StepStatus.RUNNING -> "▸" to palette.cyan
                            AgentPlanTracker.StepStatus.FAILED -> "✕" to palette.error
                            AgentPlanTracker.StepStatus.WAITING -> "○" to palette.secondary
                        }
                        Text(
                            text = "$mark ${step.label}",
                            style = JarvisTypography.bodySmall.copy(fontSize = 12.sp),
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Text(
                        text = "Morning Briefing · Ready",
                        style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "✓ Battery & status · ✓ $upcomingRemindersCount reminders · ✓ $pendingTasksCount tasks",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.surfaceVariant)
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
            }

            Spacer(modifier = Modifier.height(16.dp))

            // QUICK ACTIONS horizontal scrollable square cards
            Text(
                text = "QUICK ACTIONS",
                style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                color = palette.secondary,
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
                QuickSquareCard(JarvisIcons.History, "Today's\nSchedule", onOpenSchedule)
                QuickSquareCard(
                    JarvisIcons.PhoneControl,
                    if (drivingModeEnabled) "Exit\nDriving" else "Driving\nMode",
                    onToggleDrivingMode
                )
                QuickSquareCard(JarvisIcons.Skills, if (!focusActiveLabel.isNullOrBlank()) "Stop\nFocus" else "Focus\n45 Min", onToggleFocusQuick)
                QuickSquareCard(JarvisIcons.Memory, "Read\nClipboard", onPullClipboard)
                QuickSquareCard(JarvisIcons.Shield, "Offline\nControl") { offlineOpen = true }
                QuickSquareCard(JarvisIcons.Moon, "Night\nMode") { onQuickRoutine("night_mode") }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // FLOATING SUGGESTIONS horizontal quote pills
            Text(
                text = "FLOATING SUGGESTIONS",
                style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                color = palette.secondary,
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
                SuggestionPill("“Knowledge Graph”", onOpenKnowledgeGraph)
                SuggestionPill("“Check battery status”") { onQuickRoutine("morning_briefing") }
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

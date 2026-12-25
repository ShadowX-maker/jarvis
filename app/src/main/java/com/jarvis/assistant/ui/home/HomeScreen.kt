package com.jarvis.assistant.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jarvis.assistant.data.AgentPlanTracker
import com.jarvis.assistant.tools.ClipboardHelper
import com.jarvis.assistant.ui.orb.JarvisOrb
import com.jarvis.assistant.ui.orb.OrbState
import com.jarvis.assistant.ui.settings.JarvisBottomNav
import com.jarvis.assistant.ui.settings.JarvisInlineEqualizer
import com.jarvis.assistant.ui.settings.JarvisNavTab
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Modern Friday Home Screen: privacy pill, glowing 3D Fibonacci Orb, active tool chip,
 * interactive Co-Pilot card (Share / Clipboard), live multi-step Execution HUD card,
 * live transcript card, quick-action pills, Mute / Mic-or-Stop / Speaker voice controls,
 * hidden debug drawer, and 5-tab bottom nav bar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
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
    focusActiveLabel: String?,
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
    onOpenSchedule: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val haptics = LocalHapticFeedback.current

    var debugVisible by remember { mutableStateOf(false) }
    var debugState by remember { mutableStateOf<OrbState?>(null) }
    var debugAudio by remember { mutableFloatStateOf(0.45f) }
    var pulseEnabled by remember { mutableStateOf(true) }
    var offlineOpen by remember { mutableStateOf(false) }
    var offlineDraft by remember { mutableStateOf("") }

    val effectiveState = debugState ?: orbState
    val effectiveAudio = if (debugState != null) debugAudio else audioLevel
    val isLive = sessionActive || debugState != null

    val statusText = when {
        !transientError.isNullOrBlank() -> transientError
        debugState != null -> "${effectiveState.statusLabel()}..."
        !hasApiKey -> "add your api key in settings"
        effectiveState == OrbState.STANDBY -> "standby"
        else -> "${effectiveState.statusLabel()}..."
    }
    val statusColor = when {
        !transientError.isNullOrBlank() -> palette.error
        !hasApiKey -> palette.warning
        effectiveState == OrbState.SPEAKING -> palette.cyan
        effectiveState == OrbState.LISTENING -> palette.orbListening
        effectiveState == OrbState.THINKING -> palette.accent
        else -> palette.secondary
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .drawBehind {
                val traceColor = palette.accent.copy(alpha = if (palette.isDark) 0.16f else 0.10f)
                val dotColor = palette.cyan.copy(alpha = if (palette.isDark) 0.28f else 0.16f)
                val sw = 1.dp.toPx()
                val w = size.width
                val h = size.height
                // Top-left circuit trace
                drawLine(traceColor, Offset(0f, h * 0.08f), Offset(w * 0.16f, h * 0.08f), sw, StrokeCap.Round)
                drawLine(traceColor, Offset(w * 0.16f, h * 0.08f), Offset(w * 0.22f, h * 0.13f), sw, StrokeCap.Round)
                drawCircle(dotColor, radius = 2.5.dp.toPx(), center = Offset(w * 0.22f, h * 0.13f))
                // Top-right circuit trace
                drawLine(traceColor, Offset(w, h * 0.11f), Offset(w * 0.84f, h * 0.11f), sw, StrokeCap.Round)
                drawLine(traceColor, Offset(w * 0.84f, h * 0.11f), Offset(w * 0.78f, h * 0.16f), sw, StrokeCap.Round)
                drawCircle(dotColor, radius = 2.5.dp.toPx(), center = Offset(w * 0.78f, h * 0.16f))
                // Mid-left / mid-right orb framing brackets
                drawLine(traceColor, Offset(0f, h * 0.36f), Offset(w * 0.09f, h * 0.36f), sw, StrokeCap.Round)
                drawCircle(dotColor, radius = 2.dp.toPx(), center = Offset(w * 0.09f, h * 0.36f))
                drawLine(traceColor, Offset(w, h * 0.38f), Offset(w * 0.91f, h * 0.38f), sw, StrokeCap.Round)
                drawCircle(dotColor, radius = 2.dp.toPx(), center = Offset(w * 0.91f, h * 0.38f))
                // Subtle corner L-ticks near orb zone
                val m = 18.dp.toPx()
                val l = 16.dp.toPx()
                drawLine(dotColor, Offset(m, h * 0.22f), Offset(m + l, h * 0.22f), sw * 1.2f, StrokeCap.Round)
                drawLine(dotColor, Offset(m, h * 0.22f), Offset(m, h * 0.22f + l), sw * 1.2f, StrokeCap.Round)
                drawLine(dotColor, Offset(w - m, h * 0.22f), Offset(w - m - l, h * 0.22f), sw * 1.2f, StrokeCap.Round)
                drawLine(dotColor, Offset(w - m, h * 0.22f), Offset(w - m, h * 0.22f + l), sw * 1.2f, StrokeCap.Round)
            }
            .statusBarsPadding()
    ) {
        // Main content area above the bottom navigation bar.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            // Subtle in-memory privacy indicator pill.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = JarvisIcons.Lock,
                    contentDescription = null,
                    tint = palette.success,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "All data stays in-memory only",
                    style = JarvisTypography.bodySmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = palette.success
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Top bar: History | Jarvis + Status | Settings
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                TopIconAction(
                    icon = JarvisIcons.History,
                    label = "History",
                    onClick = onOpenHistory
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                            onLongClick = {
                                debugVisible = !debugVisible
                                if (!debugVisible) {
                                    debugState = null
                                }
                            }
                        )
                        .padding(horizontal = 12.dp)
                ) {
                    Text(
                        text = "Friday",
                        style = JarvisTypography.titleLarge.copy(
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = statusText,
                        style = JarvisTypography.labelLarge.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = statusColor,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                TopIconAction(
                    icon = JarvisIcons.Settings,
                    label = "Settings",
                    onClick = onOpenSettings
                )
            }

            // Centered Orb hero section.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                JarvisOrb(
                    state = effectiveState,
                    audioLevel = effectiveAudio,
                    pulseEnabled = pulseEnabled,
                    size = 216.dp,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onOrbTap()
                    }
                )
            }

            // Active tool pill when Friday is executing a tool.
            if (!activeToolLabel.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.accentBlue.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Icon(
                        imageVector = JarvisIcons.Tool,
                        contentDescription = null,
                        tint = palette.cyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "tool: $activeToolLabel...",
                        style = JarvisTypography.statusMono.copy(fontSize = 12.sp),
                        color = palette.cyan
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Interactive Co-Pilot Card for Shared / Clipboard items.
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
                            text = "${sharedItem.sourceLabel} Co-Pilot",
                            style = JarvisTypography.statusMono,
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
                        MiniCardChip("Save Note", palette.accentBlue, onSaveSharedNote)
                        MiniCardChip("Add Task", palette.teal, onSaveSharedTask)
                        MiniCardChip("Ask Voice", palette.cyan, onOrbTap)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Visible Multi-Step Execution HUD Card (#12)
            if (hudPlan != null && hudPlan.steps.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.cyan.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = hudPlan.title,
                            style = JarvisTypography.statusMono,
                            color = palette.cyan
                        )
                        Text(
                            text = "Clear",
                            style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                            color = palette.secondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onDismissHudPlan)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    hudPlan.steps.take(5).forEach { step ->
                        val (icon, tint) = when (step.status) {
                            AgentPlanTracker.StepStatus.DONE -> "✓" to palette.success
                            AgentPlanTracker.StepStatus.RUNNING -> "▸" to palette.cyan
                            AgentPlanTracker.StepStatus.FAILED -> "✕" to palette.error
                            AgentPlanTracker.StepStatus.WAITING -> "○" to palette.secondary
                        }
                        Text(
                            text = "$icon ${step.label}",
                            style = JarvisTypography.bodySmall.copy(fontSize = 12.sp),
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (!focusActiveLabel.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.success.copy(alpha = 0.14f))
                        .border(1.dp, palette.success.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Focus Active: $focusActiveLabel",
                        style = JarvisTypography.statusMono,
                        color = palette.success
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            // Rounded live transcript / idle prompt card.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceVariant)
                    .border(
                        1.dp,
                        if (isLive && liveCaption.isNotBlank()) palette.accentBlue.copy(alpha = 0.45f) else palette.divider,
                        RoundedCornerShape(16.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                if (liveCaption.isNotBlank() && transientError.isNullOrBlank()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = palette.cyan, fontWeight = FontWeight.SemiBold)) {
                                    append("Friday: ")
                                }
                                withStyle(SpanStyle(color = palette.primary)) {
                                    append(liveCaption)
                                }
                            },
                            style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            JarvisInlineEqualizer(
                                active = effectiveState == OrbState.SPEAKING || effectiveState == OrbState.LISTENING,
                                color = palette.cyan
                            )
                        }
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Tap mic or say \"Hey Friday\"",
                                style = JarvisTypography.bodyLight.copy(fontSize = 13.sp),
                                color = palette.secondary,
                                modifier = Modifier.weight(1f)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(palette.background)
                                        .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                                        .clickable(onClick = onOpenSchedule)
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "Plan",
                                        style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                                        color = palette.cyan
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(palette.background)
                                        .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                                        .clickable(onClick = onPullClipboard)
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "Clip",
                                        style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                                        color = palette.accent
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(palette.background)
                                        .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                                        .clickable { offlineOpen = true }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "Offline",
                                        style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                                        color = palette.secondary
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(palette.divider)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 4 Quick-Action Pill Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickActionChip(
                    icon = JarvisIcons.Sun,
                    iconTint = palette.warning,
                    label = "Morning",
                    onClick = { onQuickRoutine("morning_briefing") },
                    modifier = Modifier.weight(1f)
                )
                QuickActionChip(
                    icon = JarvisIcons.Book,
                    iconTint = palette.cyan,
                    label = "Study",
                    onClick = { onQuickRoutine("study_mode") },
                    modifier = Modifier.weight(1f)
                )
                QuickActionChip(
                    icon = JarvisIcons.Moon,
                    iconTint = palette.accent,
                    label = "Night",
                    onClick = { onQuickRoutine("night_mode") },
                    modifier = Modifier.weight(1f)
                )
                QuickActionChip(
                    icon = JarvisIcons.Skills,
                    iconTint = palette.warning,
                    label = "Skills",
                    onClick = { onSelectNavTab(JarvisNavTab.SKILLS) },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Voice Controls: Mute | Mic/Stop | Speaker
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                RoundVoiceButton(
                    icon = if (micMuted) JarvisIcons.MicOff else JarvisIcons.Mic,
                    label = if (micMuted) "Unmute" else "Mute",
                    highlighted = micMuted,
                    activeColor = palette.error,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleMute()
                    }
                )

                // Center primary action pill: Blue Mic when standby, Crimson Stop when live.
                if (sessionActive) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .width(124.dp)
                            .height(54.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(palette.stopBg)
                            .border(1.dp, palette.stopFg.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onOrbTap()
                            }
                    ) {
                        Icon(
                            imageVector = JarvisIcons.StopSquare,
                            contentDescription = "Stop",
                            tint = palette.stopFg,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Stop",
                            style = JarvisTypography.labelLarge.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = palette.stopFg
                        )
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(62.dp)
                            .clip(CircleShape)
                            .background(palette.accent)
                            .border(2.dp, palette.cyan.copy(alpha = 0.55f), CircleShape)
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onOrbTap()
                            }
                    ) {
                        Icon(
                            imageVector = JarvisIcons.Mic,
                            contentDescription = "Start voice",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                RoundVoiceButton(
                    icon = if (speakerEnabled) JarvisIcons.Speaker else JarvisIcons.SpeakerOff,
                    label = "Speaker",
                    highlighted = !speakerEnabled,
                    activeColor = palette.warning,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleSpeaker()
                    }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (debugVisible) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OrbState.entries.forEach { stateOption ->
                            val selected = effectiveState == stateOption
                            Text(
                                text = stateOption.statusLabel(),
                                style = JarvisTypography.statusMono,
                                color = if (selected) palette.cyan else palette.secondary,
                                modifier = Modifier
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        debugState = if (debugState == stateOption) null else stateOption
                                    }
                                    .padding(vertical = 4.dp)
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Slider(
                            value = debugAudio,
                            onValueChange = { debugAudio = it },
                            colors = SliderDefaults.colors(
                                thumbColor = palette.cyan,
                                activeTrackColor = palette.accentBlue,
                                inactiveTrackColor = palette.divider
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (pulseEnabled) "pulse:on" else "pulse:off",
                            style = JarvisTypography.statusMono,
                            color = palette.primary,
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { pulseEnabled = !pulseEnabled }
                                .padding(start = 10.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            } else {
                Text(
                    text = "Long press status for debug drawer",
                    style = JarvisTypography.bodySmall.copy(fontSize = 10.sp),
                    color = palette.secondary.copy(alpha = 0.65f)
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        // Persistent 5-tab Bottom Navigation Bar on Home (per user choice).
        JarvisBottomNav(
            selectedTab = JarvisNavTab.HOME,
            onSelectTab = onSelectNavTab
        )
    }

    if (offlineOpen) {
        Dialog(onDismissRequest = { offlineOpen = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, RoundedCornerShape(20.dp))
                    .padding(20.dp)
            ) {
                Text(
                    text = "Offline Command",
                    style = JarvisTypography.titleLight,
                    color = palette.primary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Works without internet or API quota (e.g. flashlight on, volume 40, battery, timer 5 min, study mode, open youtube).",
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
                    if (offlineDraft.isEmpty()) {
                        Text(
                            text = "Type a command...",
                            style = JarvisTypography.bodyLight,
                            color = palette.secondary
                        )
                    }
                    BasicTextField(
                        value = offlineDraft,
                        onValueChange = { offlineDraft = it },
                        singleLine = true,
                        textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                        cursorBrush = SolidColor(palette.accentBlue),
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
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text("Close", style = JarvisTypography.labelMedium, color = palette.secondary)
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.accentBlue)
                            .clickable {
                                val cmd = offlineDraft.trim()
                                if (cmd.isNotEmpty()) {
                                    onRunOfflineCommand(cmd)
                                    offlineDraft = ""
                                    offlineOpen = false
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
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
private fun TopIconAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = palette.secondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = JarvisTypography.bodySmall.copy(fontSize = 10.sp),
            color = palette.secondary
        )
    }
}

@Composable
private fun QuickActionChip(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(14.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = JarvisTypography.labelMedium.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            ),
            color = palette.primary,
            maxLines = 1
        )
    }
}

@Composable
private fun RoundVoiceButton(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val fg = if (highlighted) activeColor else palette.secondary
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (highlighted) activeColor.copy(alpha = 0.14f) else palette.surfaceVariant)
                .border(1.dp, if (highlighted) activeColor.copy(alpha = 0.5f) else palette.divider, CircleShape)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = JarvisTypography.bodySmall.copy(fontSize = 10.sp),
            color = fg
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

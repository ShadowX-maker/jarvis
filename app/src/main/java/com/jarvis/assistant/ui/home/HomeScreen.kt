package com.jarvis.assistant.ui.home

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.statusBarsPadding
import com.jarvis.assistant.ui.orb.FridayBrandMark
import com.jarvis.assistant.ui.responsive.LocalFridayDimens
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.R
import com.jarvis.assistant.tools.CalendarHelper
import com.jarvis.assistant.tools.ClipboardHelper
import com.jarvis.assistant.tools.MediaSessionBridge
import com.jarvis.assistant.tools.WeatherHelper
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.components.tactilePressScale
import com.jarvis.assistant.ui.orb.FridayV5Orb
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
 * BRAND-NEW F.R.I.D.A.Y. v5.3 Home Dashboard (Screen 11) — built fresh to match the v5.0 poster!
 * Clean, tight, single-screen layout:
 * 1. Top header: Greeting + Live City/Temp/AQI + Circular User Avatar
 * 2. Hero Centerpiece: BRAND-NEW FridayV5Orb (560-dot perspective Fibonacci mesh + neon ribbons)
 * 3. Glowing Status CTA pill: LISTENING · Live 1 · Auto (Tap to speak)
 * 4. Up Next Timeline (2 compact side-by-side real cards)
 * 5. Today's Briefing 2x2 Bento Grid (Tasks, Battery, Mode/Focus, Driving Mode)
 * 6. Smart Suggestions quote pills
 * 7. Real Mini Media Player bar (live MediaSession title/artist + media_stage art!)
 * 8. Floating Bottom Nav Pill (Home | Schedule | Mic | Knowledge | Settings)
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
    nextReminderTimeMs: Long? = null,
    onOpenProfile: () -> Unit = {},
    onOpenRoutines: () -> Unit = {},
    onOpenVoiceScreen: () -> Unit = {},
    securityScore: Int? = null,
    securityStatusLabel: String? = null,
    onOpenSecurity: () -> Unit = {},
    latestDocument: com.jarvis.assistant.documents.GeneratedDocument? = null,
    onOpenDocument: (com.jarvis.assistant.documents.GeneratedDocument) -> Unit = {},
    onShareDocument: (com.jarvis.assistant.documents.GeneratedDocument) -> Unit = {},
    onSendDocWhatsApp: (com.jarvis.assistant.documents.GeneratedDocument) -> Unit = {},
    onDismissDocument: () -> Unit = {},
    onOpenAgiHub: () -> Unit = {},
    onOpenHybridChat: () -> Unit = {},
    onOpenAssistOverlay: () -> Unit = {}
) {
    val palette = LocalJarvisPalette.current
    val dimens = LocalFridayDimens.current
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current

    var weather by remember { mutableStateOf(WeatherHelper.getCached(context)) }
    var nowPlaying by remember { mutableStateOf(MediaSessionBridge.readNowPlaying(context)) }

    LaunchedEffect(Unit) {
        weather = WeatherHelper.fetchLiveIfStale(context)
    }
    LaunchedEffect(Unit) {
        while (true) {
            nowPlaying = MediaSessionBridge.readNowPlaying(context)
            delay(2000L)
        }
    }

    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greetingPrefix = when (hour) {
        in 5..11 -> "Good morning,"
        in 12..16 -> "Good afternoon,"
        in 17..21 -> "Good evening,"
        else -> "Hey,"
    }
    val displayName = userName.ifBlank { "Boss" }

    val upcomingEvents = remember(pendingTasksCount) {
        if (CalendarHelper.hasCalendarPermission(context)) {
            CalendarHelper.getEventsSilent(context, daysAhead = 2).take(2)
        } else emptyList()
    }
    val batteryPct = remember(context, sessionActive, pendingTasksCount) {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else null
    }
    val isMusicActive = remember(context, nowPlaying) {
        nowPlaying.isPlaying || runCatching {
            (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).isMusicActive
        }.getOrDefault(false)
    }
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(
                glowCenterYFraction = 0.25f,
                glowIntensity = if (sessionActive) 1.35f else 1f
            )
            .statusBarsPadding()
            .displayCutoutPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = dimens.horizontalPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. RESPONSIVE TOP HEADER (Bespoke F.R.I.D.A.Y. Brand Logo + Greeting + Alerts + Avatar)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    // Bespoke Hexagonal Neural F.R.I.D.A.Y. Brand Emblem (opens drawer)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surfaceVariant)
                            .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenDrawer)
                    ) {
                        FridayBrandMark(
                            modifier = Modifier.size(30.dp),
                            primaryColor = palette.accent,
                            glowColor = palette.cyan,
                            coreBg = palette.background
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = greetingPrefix,
                            style = JarvisTypography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            color = palette.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = displayName,
                            style = JarvisTypography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 23.sp),
                            color = palette.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Bell dot (Notifications Hub)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(palette.surfaceVariant)
                            .border(1.dp, palette.divider, CircleShape)
                            .clickable(onClick = onOpenProactive)
                    ) {
                        Icon(JarvisIcons.Bell, contentDescription = "Alerts", tint = palette.primary, modifier = Modifier.size(16.dp))
                        if (upcomingRemindersCount > 0 || !focusActiveLabel.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(palette.accent)
                            )
                        }
                    }
                    // Circular Boss Avatar (opens Profile 29)
                    Image(
                        painter = painterResource(R.drawable.user_avatar),
                        contentDescription = "Profile",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .border(1.6.dp, palette.accent.copy(alpha = 0.75f), CircleShape)
                            .clickable(onClick = onOpenProfile)
                    )
                }
            }

            // Live City + Temp + AQI Row (exact poster strip!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = weather?.cityLabel?.takeIf { it.isNotBlank() }
                        ?: if (hasApiKey) "Location off · Tap drawer" else "Add Gemini key in Settings",
                    style = JarvisTypography.bodySmall.copy(fontSize = 12.sp),
                    color = if (!hasApiKey) palette.warning else palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (weather?.tempC != null) {
                        Text(
                            text = "${weather?.tempC}°C",
                            style = JarvisTypography.titleLight.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                            color = palette.primary
                        )
                    }
                    if (weather?.aqi != null) {
                        Text(
                            text = "AQI ${weather?.aqi}",
                            style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                            color = palette.textMuted
                        )
                    }
                }
            }

            // 2. BRAND-NEW v5.3 HOLOGRAPHIC ORB (centerpiece!)
            FridayV5Orb(
                state = orbState,
                audioLevel = audioLevel,
                size = dimens.orbSize,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (sessionActive) onOpenVoiceScreen() else onOrbTap()
                }
            )

            // 3. GLOWING STATUS CTA PILL: LISTENING · Live 1 · Auto (Tap to speak)
            val ctaInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .tactilePressScale(ctaInteraction, pressedScale = 0.975f)
                    .premiumGlassCard(
                        cornerRadius = 22.dp,
                        elevated = true,
                        accentHighlight = true,
                        activeGlow = sessionActive,
                        accentColor = if (transientError != null) palette.warning else palette.accent,
                        borderWidth = 1.2.dp
                    )
                    .combinedClickable(
                        interactionSource = ctaInteraction,
                        indication = null,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onOrbTap()
                        },
                        onLongClick = onOpenVoiceScreen
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (sessionActive) palette.success else palette.accent)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = when {
                                transientError != null -> transientError
                                sessionActive && micMuted -> "MIC MUTED · $activeModelLabel"
                                sessionActive -> "${orbState.name} · $activeModelLabel"
                                else -> "LISTENING · $activeModelLabel"
                            },
                            style = JarvisTypography.statusMono.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                            color = if (transientError != null) palette.warning else palette.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (sessionActive) {
                                liveCaption.ifBlank { "Tap to stop · hold for fullscreen" }
                            } else {
                                "Tap to speak"
                            },
                            style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (sessionActive) JarvisIcons.StopSquare else JarvisIcons.Mic,
                    contentDescription = "Voice",
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Shared Co-Pilot card (only appears when user actually shares text/image!)
            if (sharedItem != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accentContainer)
                        .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(sharedItem.sourceLabel.uppercase(), style = JarvisTypography.statusMono.copy(fontSize = 9.sp), color = palette.cyan)
                        Text(sharedItem.text, style = JarvisTypography.bodySmall, color = palette.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Note", style = JarvisTypography.labelMedium, color = palette.accent, modifier = Modifier.clickable(onClick = onSaveSharedNote))
                        Text("Task", style = JarvisTypography.labelMedium, color = palette.cyan, modifier = Modifier.clickable(onClick = onSaveSharedTask))
                        Text("×", style = JarvisTypography.labelLarge, color = palette.secondary, modifier = Modifier.clickable(onClick = onDismissShared))
                    }
                }
            }

            // Generated Document Preview Card (PDF / DOCX / XLSX / CSV / MD)
            if (latestDocument != null) {
                Spacer(modifier = Modifier.height(10.dp))
                com.jarvis.assistant.ui.components.DocumentPreviewCard(
                    doc = latestDocument,
                    onOpen = { onOpenDocument(latestDocument) },
                    onShare = { onShareDocument(latestDocument) },
                    onSendWhatsApp = { onSendDocWhatsApp(latestDocument) },
                    onDismiss = onDismissDocument
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 4. UP NEXT TIMELINE (2 compact side-by-side cards)
            val upNextItems = buildList<Pair<String, String>> {
                upcomingEvents.forEach { ev -> add(ev.title to timeFmt.format(Date(ev.beginMs))) }
                if (size < 2 && !nextReminderTitle.isNullOrBlank()) {
                    add(nextReminderTitle to (nextReminderTimeMs?.let { timeFmt.format(Date(it)) } ?: "Reminder"))
                }
                if (isEmpty()) add("No upcoming events" to "Tap to open")
                if (size < 2) add("$pendingTasksCount pending task(s)" to "Tasks Engine")
            }.take(2)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("UP NEXT TIMELINE", style = JarvisTypography.statusMono.copy(fontSize = 10.sp), color = palette.textMuted)
                Text(
                    text = if (upcomingRemindersCount > 0) "$upcomingRemindersCount alert(s)" else "Open >",
                    style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                    color = palette.cyan,
                    modifier = Modifier.clickable(onClick = onOpenSchedule)
                )
            }
            Spacer(modifier = Modifier.height(7.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                upNextItems.forEach { (title, tLabel) ->
                    PosterUpNextCard(title, tLabel, onOpenSchedule, Modifier.weight(1f))
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 5. TODAY'S BRIEFING 2x2 BENTO GRID
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "TODAY'S BRIEFING",
                    style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                    color = palette.textMuted
                )
                if (securityScore != null) {
                    val shieldColor = when {
                        securityScore >= 80 -> palette.success
                        securityScore >= 55 -> palette.warning
                        else -> palette.accent
                    }
                    Text(
                        text = "Shield $securityScore · ${securityStatusLabel ?: "Check"}",
                        style = JarvisTypography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        color = shieldColor,
                        modifier = Modifier.clickable(onClick = onOpenSecurity)
                    )
                }
            }
            val totalTasks = (pendingTasksCount + completedTodayCount).coerceAtLeast(0)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PosterBentoCard(
                    icon = JarvisIcons.Memory,
                    label = "Tasks",
                    value = if (totalTasks > 0) "$completedTodayCount/$totalTasks" else "0",
                    sub = if (pendingTasksCount > 0) "$pendingTasksCount pending" else "All done",
                    accentColor = palette.cyan,
                    active = false,
                    onClick = onOpenSchedule,
                    modifier = Modifier.weight(1f)
                )
                PosterBentoCard(
                    icon = JarvisIcons.Shield,
                    label = "Battery",
                    value = batteryPct?.let { "$it%" } ?: "--",
                    sub = if ((batteryPct ?: 100) <= 20) "Low power" else "System Health",
                    accentColor = if ((batteryPct ?: 100) <= 20) palette.warning else palette.success,
                    active = false,
                    onClick = onOpenTelemetry,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(9.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PosterBentoCard(
                    icon = JarvisIcons.Skills,
                    label = if (!focusActiveLabel.isNullOrBlank()) "Focus" else "Routines",
                    value = if (!focusActiveLabel.isNullOrBlank()) "Active" else activeModeName.ifBlank { "Ready" },
                    sub = focusActiveLabel ?: "Tap to run",
                    accentColor = if (!focusActiveLabel.isNullOrBlank()) palette.success else palette.cyan,
                    active = !focusActiveLabel.isNullOrBlank(),
                    onClick = onOpenRoutines,
                    modifier = Modifier.weight(1f)
                )
                PosterBentoCard(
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

            Spacer(modifier = Modifier.height(14.dp))

            // 6. SMART SUGGESTIONS horizontal pills
            Text(
                text = "SMART SUGGESTIONS",
                style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                color = palette.textMuted,
                modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PosterChip("Chat", onOpenHybridChat)
                PosterChip("Assist Bar", onOpenAssistOverlay)
                PosterChip("AGI Hub", onOpenAgiHub)
                PosterChip("Lens Vision", onOpenVision)
                PosterChip("Routines", onOpenRoutines)
                PosterChip("Focus Mode", onOpenFocus)
                PosterChip("Automation", onOpenAutomation)
                PosterChip("Connected Apps", onOpenConnectedApps)
                PosterChip("Voice History", onOpenHistory)
                PosterChip("All Menu", onOpenDrawer)
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 7. REAL MINI MEDIA PLAYER BAR (live MediaSession + media_stage art!)
            val mediaInteraction = remember { MutableInteractionSource() }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .tactilePressScale(mediaInteraction, pressedScale = 0.98f)
                    .premiumGlassCard(
                        cornerRadius = 16.dp,
                        elevated = isMusicActive,
                        accentHighlight = isMusicActive,
                        activeGlow = isMusicActive
                    )
                    .clickable(
                        interactionSource = mediaInteraction,
                        indication = null,
                        onClick = onOpenMedia
                    )
                    .padding(horizontal = 10.dp, vertical = 9.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Image(
                        painter = painterResource(R.drawable.media_stage),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = when {
                                nowPlaying.hasTrack -> nowPlaying.title
                                isMusicActive -> "Playing Audio"
                                else -> "Media Control"
                            },
                            style = JarvisTypography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                            color = palette.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                nowPlaying.hasTrack -> nowPlaying.artist.ifBlank { "Live Media Session" }
                                !nowPlaying.accessGranted -> "Tap for live track titles"
                                else -> "Tap to play or adjust volume"
                            },
                            style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isMusicActive) JarvisIcons.StopSquare else JarvisIcons.SoundWave,
                        contentDescription = "Play/Pause",
                        tint = palette.cyan,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable {
                                if (!MediaSessionBridge.dispatchAction(context, "play_pause")) onMediaAction("play_pause")
                            }
                    )
                    Icon(
                        imageVector = JarvisIcons.ChevronRight,
                        contentDescription = "Next",
                        tint = palette.primary,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable {
                                if (!MediaSessionBridge.dispatchAction(context, "next")) onMediaAction("next")
                            }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }

        // 8. FLOATING BOTTOM NAV PILL (Home | Schedule | Mic | Knowledge | Settings)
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
}

@Composable
private fun PosterUpNextCard(
    title: String,
    timeLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .tactilePressScale(interaction, pressedScale = 0.97f)
            .premiumGlassCard(
                cornerRadius = 14.dp,
                accentHighlight = true
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = title,
            style = JarvisTypography.labelLarge.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = palette.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = timeLabel,
            style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
            color = palette.cyan,
            maxLines = 1
        )
    }
}

@Composable
private fun PosterBentoCard(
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
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .tactilePressScale(interaction, pressedScale = 0.965f)
            .premiumGlassCard(
                cornerRadius = 15.dp,
                elevated = active,
                accentHighlight = active,
                activeGlow = active,
                accentColor = accentColor
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = if (active) 0.22f else 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(11.dp))
                }
                Text(label, style = JarvisTypography.labelMedium.copy(fontSize = 11.sp), color = palette.secondary, maxLines = 1)
            }
            Spacer(modifier = Modifier.height(5.dp))
            Text(value, style = JarvisTypography.titleLight.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold), color = palette.primary, maxLines = 1)
            Text(sub, style = JarvisTypography.bodySmall.copy(fontSize = 10.sp), color = if (active) accentColor else palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PosterChip(label: String, onClick: () -> Unit) {
    val palette = LocalJarvisPalette.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .tactilePressScale(interaction, pressedScale = 0.95f)
            .premiumGlassCard(cornerRadius = 999.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 13.dp, vertical = 7.dp)
    ) {
        Text(label, style = JarvisTypography.bodySmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium), color = palette.secondary, maxLines = 1)
    }
}

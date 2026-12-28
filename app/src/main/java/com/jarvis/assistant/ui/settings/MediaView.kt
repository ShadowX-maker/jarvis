package com.jarvis.assistant.ui.settings

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.R
import com.jarvis.assistant.tools.MediaSessionBridge
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.delay
import com.jarvis.assistant.ui.components.ambientScreenBackground

/**
 * Screen 20: Media & Entertainment — rebuilt fresh with real media_stage artwork,
 * live MediaSession metadata (title/artist/progress/seek), and real AudioManager volume slider.
 */
@Composable
fun MediaView(
    onMediaAction: (String) -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxVol = remember(audioManager) {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    }

    var nowPlaying by remember { mutableStateOf(MediaSessionBridge.readNowPlaying(context)) }
    var volumeFraction by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat())
    }

    LaunchedEffect(Unit) {
        while (true) {
            nowPlaying = MediaSessionBridge.readNowPlaying(context)
            volumeFraction = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat()
            delay(1000L)
        }
    }

    val effectivePlaying = nowPlaying.isPlaying || audioManager.isMusicActive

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
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SettingsTopBar(title = "Media Player", onBack = onBack)

            Spacer(modifier = Modifier.height(6.dp))

            // Large square crimson-noir stage artwork matching Screen 20
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.2.dp, palette.accent.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
            ) {
                Image(
                    painter = painterResource(R.drawable.media_stage),
                    contentDescription = "Media artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp)
                ) {
                    JarvisInlineEqualizer(active = effectivePlaying, color = palette.cyan)
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Real track title & artist (or honest status if no active MediaSession)
            Text(
                text = when {
                    nowPlaying.hasTrack -> nowPlaying.title
                    effectivePlaying -> "Playing Audio"
                    !nowPlaying.accessGranted -> "Enable Media Access"
                    else -> "No Active Track"
                },
                style = JarvisTypography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                color = palette.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = when {
                    nowPlaying.hasTrack -> listOf(nowPlaying.artist, nowPlaying.album).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Live Media Session" }
                    !nowPlaying.accessGranted -> "Tap below to grant Notification Access for live song titles"
                    else -> "Start Spotify, YouTube Music, or any player"
                },
                style = JarvisTypography.bodySmall.copy(fontSize = 13.sp),
                color = palette.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!nowPlaying.accessGranted) {
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.accentContainer)
                        .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .clickable {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                })
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Grant Media & Notification Access",
                        style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.cyan
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Real Scrubber Bar when duration is known
            if (nowPlaying.durationMs > 0L) {
                Slider(
                    value = nowPlaying.progressFraction,
                    onValueChange = { frac ->
                        val target = (frac * nowPlaying.durationMs).toLong()
                        MediaSessionBridge.seekTo(context, target)
                    },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.accent,
                        activeTrackColor = palette.accent,
                        inactiveTrackColor = palette.divider
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = MediaSessionBridge.formatMs(nowPlaying.positionMs),
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                        color = palette.textMuted
                    )
                    Text(
                        text = MediaSessionBridge.formatMs(nowPlaying.durationMs),
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                        color = palette.textMuted
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Exact 5-button Poster Transport Controls (Shuffle | Prev | Play-Pause | Next | Repeat)
            var shuffleOn by remember { mutableStateOf(false) }
            var repeatOn by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MediaSmallToggleBtn("Shuffle", active = shuffleOn) {
                    shuffleOn = !shuffleOn
                }
                MediaCircleBtn(JarvisIcons.Back, "Previous", large = false, accent = false) {
                    if (!MediaSessionBridge.dispatchAction(context, "previous")) onMediaAction("previous")
                }
                MediaCircleBtn(
                    icon = if (effectivePlaying) JarvisIcons.StopSquare else JarvisIcons.SoundWave,
                    label = if (effectivePlaying) "Pause" else "Play",
                    large = true,
                    accent = true
                ) {
                    if (!MediaSessionBridge.dispatchAction(context, "play_pause")) onMediaAction("play_pause")
                }
                MediaCircleBtn(JarvisIcons.ChevronRight, "Next", large = false, accent = false) {
                    if (!MediaSessionBridge.dispatchAction(context, "next")) onMediaAction("next")
                }
                MediaSmallToggleBtn("Repeat", active = repeatOn) {
                    repeatOn = !repeatOn
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Real Volume Slider
            JarvisCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (volumeFraction > 0.01f) JarvisIcons.Speaker else JarvisIcons.SpeakerOff,
                        contentDescription = null,
                        tint = palette.cyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Slider(
                        value = volumeFraction,
                        onValueChange = { v ->
                            volumeFraction = v
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (v * maxVol).toInt().coerceIn(0, maxVol), 0)
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = palette.accent,
                            activeTrackColor = palette.accent,
                            inactiveTrackColor = palette.divider
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${(volumeFraction * 100).toInt()}%",
                        style = JarvisTypography.statusMono.copy(fontSize = 11.sp),
                        color = palette.primary
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.HOME,
            onSelectTab = onSelectNavTab
        )
    }
}

@Composable
private fun MediaCircleBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    large: Boolean,
    accent: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val dim = if (large) 66.dp else 50.dp
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(dim)
            .clip(CircleShape)
            .background(if (accent) palette.accent else palette.surfaceVariant)
            .border(1.dp, if (accent) palette.cyan.copy(alpha = 0.72f) else palette.divider, CircleShape)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (accent) Color.White else palette.primary,
            modifier = Modifier.size(if (large) 26.dp else 20.dp)
        )
    }
}

@Composable
private fun MediaSmallToggleBtn(
    kind: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val tint = if (active) palette.accent else palette.iconInactive
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (active) palette.accentContainer else Color.Transparent)
            .clickable(onClick = onClick)
    ) {
        androidx.compose.foundation.Canvas(modifier = Modifier.size(18.dp)) {
            val w = size.width
            val h = size.height
            val sw = 1.8.dp.toPx()
            val cap = androidx.compose.ui.graphics.StrokeCap.Round
            if (kind == "Shuffle") {
                drawLine(tint, androidx.compose.ui.geometry.Offset(0f, h * 0.25f), androidx.compose.ui.geometry.Offset(w * 0.45f, h * 0.25f), sw, cap)
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.45f, h * 0.25f), androidx.compose.ui.geometry.Offset(w * 0.72f, h * 0.75f), sw, cap)
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.72f, h * 0.75f), androidx.compose.ui.geometry.Offset(w, h * 0.75f), sw, cap)
                drawLine(tint, androidx.compose.ui.geometry.Offset(0f, h * 0.75f), androidx.compose.ui.geometry.Offset(w * 0.45f, h * 0.75f), sw, cap)
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.45f, h * 0.75f), androidx.compose.ui.geometry.Offset(w * 0.72f, h * 0.25f), sw, cap)
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.72f, h * 0.25f), androidx.compose.ui.geometry.Offset(w, h * 0.25f), sw, cap)
            } else {
                drawRoundRect(
                    color = tint,
                    topLeft = androidx.compose.ui.geometry.Offset(w * 0.08f, h * 0.20f),
                    size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.60f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(sw)
                )
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.66f, h * 0.06f), androidx.compose.ui.geometry.Offset(w * 0.84f, h * 0.20f), sw, cap)
                drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.34f, h * 0.94f), androidx.compose.ui.geometry.Offset(w * 0.16f, h * 0.80f), sw, cap)
            }
        }
    }
}

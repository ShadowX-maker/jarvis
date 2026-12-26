package com.jarvis.assistant.ui.settings

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.delay

/**
 * Screen 20: Media & Entertainment — real system media key controls & AudioManager volume slider.
 * Shows honest system playback state without fabricating fake track metadata.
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

    var isPlaying by remember { mutableStateOf(audioManager.isMusicActive) }
    var volumeFraction by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat())
    }
    var lastAction by remember { mutableStateOf("Ready for playback commands") }

    LaunchedEffect(Unit) {
        while (true) {
            isPlaying = audioManager.isMusicActive
            volumeFraction = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVol.toFloat()
            delay(1500L)
        }
    }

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
                .padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SettingsTopBar(title = "Media Control", onBack = onBack)

            Spacer(modifier = Modifier.height(10.dp))

            // Obsidian holographic audio stage card
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(palette.accentContainer, palette.surfaceVariant)
                        )
                    )
                    .border(1.dp, palette.accent.copy(alpha = 0.28f), RoundedCornerShape(20.dp))
            ) {
                Canvas(modifier = Modifier.size(160.dp)) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = size.minDimension / 2f
                    drawCircle(
                        color = palette.accent.copy(alpha = if (isPlaying) 0.22f else 0.1f),
                        radius = r,
                        center = c
                    )
                    drawCircle(
                        color = palette.accent.copy(alpha = 0.6f),
                        radius = r * 0.72f,
                        center = c,
                        style = Stroke(width = 2.dp.toPx())
                    )
                    drawCircle(
                        color = palette.cyan.copy(alpha = 0.45f),
                        radius = r * 0.42f,
                        center = c,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    JarvisInlineEqualizer(active = isPlaying, color = palette.cyan)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (isPlaying) "Playing Now" else "Standby",
                        style = JarvisTypography.titleLight.copy(fontWeight = FontWeight.Bold),
                        color = palette.primary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "System Audio Output",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = lastAction,
                style = JarvisTypography.statusMono.copy(fontSize = 11.sp),
                color = if (isPlaying) palette.success else palette.textMuted
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Transport controls wired to real KeyEvent media dispatch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MediaCircleButton(
                    label = "Prev",
                    icon = JarvisIcons.Back,
                    large = false,
                    accent = false
                ) {
                    onMediaAction("previous")
                    lastAction = "Sent: Previous track"
                }
                MediaCircleButton(
                    label = if (isPlaying) "Pause" else "Play",
                    icon = if (isPlaying) JarvisIcons.StopSquare else JarvisIcons.SoundWave,
                    large = true,
                    accent = true
                ) {
                    onMediaAction("play_pause")
                    isPlaying = !isPlaying
                    lastAction = if (isPlaying) "Sent: Play" else "Sent: Pause"
                }
                MediaCircleButton(
                    label = "Next",
                    icon = JarvisIcons.ChevronRight,
                    large = false,
                    accent = false
                ) {
                    onMediaAction("next")
                    lastAction = "Sent: Next track"
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Real AudioManager STREAM_MUSIC volume slider
            JarvisCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (volumeFraction > 0.01f) JarvisIcons.Speaker else JarvisIcons.SpeakerOff,
                                contentDescription = null,
                                tint = palette.cyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "MEDIA VOLUME",
                                style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                                color = palette.secondary
                            )
                        }
                        Text(
                            text = "${(volumeFraction * 100).toInt()}%",
                            style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Slider(
                        value = volumeFraction,
                        onValueChange = { v ->
                            volumeFraction = v
                            val target = (v * maxVol).toInt().coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                        },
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

            Spacer(modifier = Modifier.height(14.dp))
            JarvisCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "VOICE TIP",
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                        color = palette.cyan
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Say \"pause music\", \"next song\", or \"volume 60\" anytime. Controls dispatch native media keys to your active player (Spotify, YouTube Music, etc.).",
                        style = JarvisTypography.bodySmall,
                        color = palette.secondary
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
private fun MediaCircleButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
            .border(
                1.dp,
                if (accent) palette.cyan.copy(alpha = 0.7f) else palette.divider,
                CircleShape
            )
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

package com.jarvis.assistant.ui.orb

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * F.R.I.D.A.Y. Crimson Waveform Sphere orb (2a):
 * Glowing radial halo, crisp circular HUD ring, deep obsidian core,
 * and reactive symmetric horizontal audio wave ribbons.
 */
@Composable
fun JarvisOrb(
    state: OrbState,
    audioLevel: Float,
    pulseEnabled: Boolean = true,
    size: Dp = 240.dp,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    val currentState by rememberUpdatedState(state)
    val currentAudio by rememberUpdatedState(audioLevel.coerceIn(0f, 1f))
    val currentPulse by rememberUpdatedState(pulseEnabled)

    var smoothedAudio by remember { mutableFloatStateOf(0f) }
    var elapsed by remember { mutableFloatStateOf(0f) }
    var glowStrength by remember { mutableFloatStateOf(0.32f) }
    var ringScale by remember { mutableFloatStateOf(1f) }
    var waveGain by remember { mutableFloatStateOf(0.24f) }

    val clipCircle = remember { Path() }
    val waveUpper = remember { Path() }
    val waveLower = remember { Path() }
    val waveLine = remember { Path() }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos == 0L) {
                    lastNanos = now
                    return@withFrameNanos
                }
                val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                elapsed += dt

                val audioDamp = 1f - exp(-15f * dt)
                smoothedAudio += (currentAudio - smoothedAudio) * audioDamp

                val activePulse = if (currentPulse) 1f else 0f
                val targetGlow: Float
                val targetRing: Float
                val targetWave: Float

                when (currentState) {
                    OrbState.STANDBY -> {
                        val breath = sin(elapsed * 1.4f) * 0.02f * activePulse
                        targetGlow = 0.28f + breath * 2f
                        targetRing = 0.96f + breath
                        targetWave = 0.19f + 0.05f * sin(elapsed * 1.8f) * activePulse
                    }
                    OrbState.LISTENING -> {
                        targetGlow = 0.56f + smoothedAudio * 0.34f
                        targetRing = 1.0f + smoothedAudio * 0.08f * activePulse
                        targetWave = 0.44f + smoothedAudio * 0.50f * activePulse
                    }
                    OrbState.THINKING -> {
                        val pulse = sin(elapsed * 4.8f) * 0.04f * activePulse
                        targetGlow = 0.48f + pulse * 3f
                        targetRing = 0.93f + pulse
                        targetWave = 0.36f + 0.14f * sin(elapsed * 5.2f) * activePulse
                    }
                    OrbState.SPEAKING -> {
                        targetGlow = 0.66f + smoothedAudio * 0.30f
                        targetRing = 1.02f + smoothedAudio * 0.10f * activePulse
                        targetWave = 0.56f + smoothedAudio * 0.44f * activePulse
                    }
                }

                val smooth = 1f - exp(-8f * dt)
                glowStrength += (targetGlow - glowStrength) * smooth
                ringScale += (targetRing - ringScale) * smooth
                waveGain += (targetWave - waveGain) * smooth
            }
        }
    }

    val primaryColor = when (state) {
        OrbState.STANDBY -> palette.orbStandby
        OrbState.LISTENING -> palette.orbListening
        OrbState.THINKING -> palette.orbThinking
        OrbState.SPEAKING -> lerp(palette.orbSpeakingStart, palette.orbSpeakingEnd, smoothedAudio * 0.55f)
    }
    val secondaryColor = when (state) {
        OrbState.STANDBY -> palette.accentContainer
        OrbState.LISTENING -> palette.cyan
        OrbState.THINKING -> palette.accent
        OrbState.SPEAKING -> palette.orbSpeakingEnd
    }
    val coreBg = if (palette.isDark) Color(0xFF0E0809) else Color(0xFFFFF5F5)

    val clickMod = if (onClick != null) {
        modifier.pointerInput(onClick) {
            detectTapGestures { onClick() }
        }
    } else {
        modifier
    }

    Canvas(modifier = clickMod.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val baseR = (this.size.minDimension / 2f) * 0.70f
        val r = baseR * ringScale

        // Ambient radial crimson halo behind the sphere.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = (glowStrength * 0.44f).coerceIn(0f, 0.58f)),
                    primaryColor.copy(alpha = (glowStrength * 0.14f).coerceIn(0f, 0.22f)),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = r * 1.65f
            ),
            radius = r * 1.65f,
            center = Offset(cx, cy)
        )

        // Subtle outer HUD dashed/tick ring.
        val outerR = r * 1.18f
        val tickCount = 36
        for (i in 0 until tickCount) {
            val angle = (i * (360f / tickCount) + elapsed * if (state == OrbState.THINKING) 28f else 6f) * (PI / 180.0)
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()
            val innerTick = outerR - if (i % 6 == 0) 7.dp.toPx() else 3.5.dp.toPx()
            drawLine(
                color = primaryColor.copy(alpha = if (i % 6 == 0) 0.55f else 0.18f),
                start = Offset(cx + cosA * innerTick, cy + sinA * innerTick),
                end = Offset(cx + cosA * outerR, cy + sinA * outerR),
                strokeWidth = if (i % 6 == 0) 1.6.dp.toPx() else 1.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Core obsidian sphere fill.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    lerp(coreBg, primaryColor, 0.18f),
                    coreBg
                ),
                center = Offset(cx, cy),
                radius = r
            ),
            radius = r,
            center = Offset(cx, cy)
        )

        // Clipped layered symmetric horizontal wave ribbons (matching F.R.I.D.A.Y. panel 01).
        clipCircle.reset()
        clipCircle.addOval(
            androidx.compose.ui.geometry.Rect(cx - r, cy - r, cx + r, cy + r)
        )

        clipPath(clipCircle) {
            val samples = 64
            val startX = cx - r
            val spanW = r * 2f
            val speed = when (state) {
                OrbState.STANDBY -> 1.8f
                OrbState.LISTENING -> 4.6f
                OrbState.THINKING -> 6.8f
                OrbState.SPEAKING -> 5.8f
            }

            // Outer translucent symmetric ribbon.
            waveUpper.reset()
            waveLower.reset()
            for (i in 0..samples) {
                val t = i.toFloat() / samples
                val x = startX + t * spanW
                val env = sin(t * PI).toFloat()
                val mod = 0.55f + 0.45f * sin(t * 7.5f * PI.toFloat() - elapsed * speed)
                val amp = r * 0.46f * waveGain * env * mod
                if (i == 0) {
                    waveUpper.moveTo(x, cy - amp)
                    waveLower.moveTo(x, cy + amp)
                } else {
                    waveUpper.lineTo(x, cy - amp)
                    waveLower.lineTo(x, cy + amp)
                }
            }
            waveUpper.lineTo(cx + r, cy)
            waveUpper.lineTo(cx - r, cy)
            waveUpper.close()
            waveLower.lineTo(cx + r, cy)
            waveLower.lineTo(cx - r, cy)
            waveLower.close()

            val ribbonBrush = Brush.horizontalGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.25f),
                    secondaryColor.copy(alpha = 0.72f),
                    primaryColor.copy(alpha = 0.85f),
                    secondaryColor.copy(alpha = 0.72f),
                    primaryColor.copy(alpha = 0.25f)
                ),
                startX = startX,
                endX = startX + spanW
            )
            drawPath(path = waveUpper, brush = ribbonBrush)
            drawPath(path = waveLower, brush = ribbonBrush)

            // Secondary crisp overlapping wave lines for Stark holographic depth.
            val layers = 3
            for (layer in 0 until layers) {
                val phase = layer * 1.45f
                val ampScale = 0.52f - layer * 0.11f
                waveLine.reset()
                for (i in 0..samples) {
                    val t = i.toFloat() / samples
                    val x = startX + t * spanW
                    val env = sin(t * PI).toFloat()
                    val yOff = sin(t * (5.2f + layer * 1.6f) * PI.toFloat() + elapsed * (speed + layer * 0.8f) + phase)
                    val y = cy + yOff * r * ampScale * waveGain * env
                    if (i == 0) waveLine.moveTo(x, y) else waveLine.lineTo(x, y)
                }
                drawPath(
                    path = waveLine,
                    color = lerp(primaryColor, Color.White, 0.35f - layer * 0.08f)
                        .copy(alpha = (0.90f - layer * 0.20f).coerceIn(0.3f, 0.95f)),
                    style = Stroke(width = (2.1f - layer * 0.45f).dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Center luminous horizon filament.
            drawLine(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.85f),
                        Color.Transparent
                    ),
                    startX = startX,
                    endX = startX + spanW
                ),
                start = Offset(startX, cy),
                end = Offset(startX + spanW, cy),
                strokeWidth = 1.4.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // Crisp inner sphere rim border.
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(
                    secondaryColor.copy(alpha = 0.82f),
                    primaryColor.copy(alpha = 0.45f),
                    secondaryColor.copy(alpha = 0.72f)
                ),
                start = Offset(cx - r, cy - r),
                end = Offset(cx + r, cy + r)
            ),
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = 1.8.dp.toPx())
        )
    }
}

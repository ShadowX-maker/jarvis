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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * F.R.I.D.A.Y. v3.4 Hero Orb:
 * Concentric fading crimson radar rings, luminous dotted Fibonacci mesh sphere,
 * and full-width sweeping horizontal crimson waveform ribbons.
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

    // Precompute dense unit sphere points once for zero per-frame allocations (exact v5.0 dot-matrix orb).
    val meshPoints = remember {
        val count = 420
        val goldenAngle = PI * (3.0 - sqrt(5.0))
        FloatArray(count * 3).also { arr ->
            for (i in 0 until count) {
                val y = 1.0 - (i.toDouble() / (count - 1)) * 2.0
                val r = sqrt((1.0 - y * y).coerceAtLeast(0.0))
                val theta = goldenAngle * i
                arr[i * 3] = (cos(theta) * r).toFloat()
                arr[i * 3 + 1] = y.toFloat()
                arr[i * 3 + 2] = (sin(theta) * r).toFloat()
            }
        }
    }

    var smoothedAudio by remember { mutableFloatStateOf(0f) }
    var elapsed by remember { mutableFloatStateOf(0f) }
    var angleY by remember { mutableFloatStateOf(0f) }
    var glowStrength by remember { mutableFloatStateOf(0.45f) }
    var sphereScale by remember { mutableFloatStateOf(1f) }
    var waveGain by remember { mutableFloatStateOf(0.32f) }

    val wavePath = remember { Path() }
    val fillUpper = remember { Path() }
    val fillLower = remember { Path() }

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
                val targetSpeed: Float
                val targetGlow: Float
                val targetScale: Float
                val targetWave: Float

                when (currentState) {
                    OrbState.STANDBY -> {
                        val breath = sin(elapsed * 1.4f) * 0.025f * activePulse
                        targetSpeed = 0.20f
                        targetGlow = 0.36f + breath * 2f
                        targetScale = 0.96f + breath
                        targetWave = 0.26f + 0.06f * sin(elapsed * 1.8f) * activePulse
                    }
                    OrbState.LISTENING -> {
                        targetSpeed = 0.45f + smoothedAudio * 0.35f
                        targetGlow = 0.62f + smoothedAudio * 0.30f
                        targetScale = 1.0f + smoothedAudio * 0.08f * activePulse
                        targetWave = 0.50f + smoothedAudio * 0.48f * activePulse
                    }
                    OrbState.THINKING -> {
                        val pulse = sin(elapsed * 4.8f) * 0.04f * activePulse
                        targetSpeed = 1.35f
                        targetGlow = 0.54f + pulse * 3f
                        targetScale = 0.93f + pulse
                        targetWave = 0.42f + 0.14f * sin(elapsed * 5.2f) * activePulse
                    }
                    OrbState.SPEAKING -> {
                        targetSpeed = 0.55f + smoothedAudio * 0.45f
                        targetGlow = 0.72f + smoothedAudio * 0.28f
                        targetScale = 1.03f + smoothedAudio * 0.09f * activePulse
                        targetWave = 0.64f + smoothedAudio * 0.36f * activePulse
                    }
                }

                angleY += targetSpeed * dt
                val smooth = 1f - exp(-8f * dt)
                glowStrength += (targetGlow - glowStrength) * smooth
                sphereScale += (targetScale - sphereScale) * smooth
                waveGain += (targetWave - waveGain) * smooth
            }
        }
    }

    val primaryColor = when (state) {
        OrbState.STANDBY -> palette.orbListening
        OrbState.LISTENING -> palette.orbListening
        OrbState.THINKING -> palette.orbThinking
        OrbState.SPEAKING -> lerp(palette.orbSpeakingStart, palette.orbSpeakingEnd, smoothedAudio * 0.5f)
    }
    val highlightColor = lerp(primaryColor, Color.White, 0.38f)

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
        val baseR = (this.size.minDimension / 2f) * 0.54f
        val r = baseR * sphereScale

        // Ambient radial crimson aura.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = (glowStrength * 0.42f).coerceIn(0f, 0.55f)),
                    primaryColor.copy(alpha = (glowStrength * 0.14f).coerceIn(0f, 0.22f)),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = r * 2.0f
            ),
            radius = r * 2.0f,
            center = Offset(cx, cy)
        )

        // Concentric fading crimson radar rings (matching mockup).
        val rings = 3
        for (k in 1..rings) {
            val pulseOff = ((elapsed * 0.32f + k * 0.33f) % 1f)
            val ringR = r * (1.16f + k * 0.28f + if (state == OrbState.LISTENING || state == OrbState.SPEAKING) pulseOff * 0.08f else 0f)
            val ringAlpha = (0.34f - k * 0.085f).coerceAtLeast(0.08f) * (0.75f + 0.25f * glowStrength)
            drawCircle(
                color = primaryColor.copy(alpha = ringAlpha),
                radius = ringR,
                center = Offset(cx, cy),
                style = Stroke(width = (1.3f - k * 0.2f).coerceAtLeast(0.7f).dp.toPx())
            )
        }

        // Translucent glowing crimson sphere core.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.28f),
                    primaryColor.copy(alpha = 0.10f),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = r * 1.06f
            ),
            radius = r * 1.06f,
            center = Offset(cx, cy)
        )

        // Dotted rotating Fibonacci mesh shell for holographic wireframe depth.
        val cosY = cos(angleY)
        val sinY = sin(angleY)
        val count = meshPoints.size / 3
        for (i in 0 until count) {
            val ox = meshPoints[i * 3]
            val oy = meshPoints[i * 3 + 1]
            val oz = meshPoints[i * 3 + 2]
            val rx = ox * cosY - oz * sinY
            val rz = ox * sinY + oz * cosY
            val depth = (rz + 1f) * 0.5f // 0..1 back..front
            val ripple = 1f + 0.06f * sin(oy * 5f + elapsed * 3.5f) * waveGain
            val px = cx + rx * r * ripple
            val py = cy + oy * r * ripple
            val alpha = (0.14f + depth * 0.68f) * (0.55f + 0.45f * glowStrength)
            val dotR = (0.85f + depth * 1.35f).dp.toPx()
            drawCircle(
                color = lerp(primaryColor, highlightColor, depth * 0.55f).copy(alpha = alpha.coerceIn(0f, 0.92f)),
                radius = dotR,
                center = Offset(px, py)
            )
        }

        // Sweeping full-width crimson horizontal waveform ribbons extending past the sphere!
        val spanW = this.size.width * 0.96f
        val startX = cx - spanW / 2f
        val samples = 72
        val speed = when (state) {
            OrbState.STANDBY -> 2.1f
            OrbState.LISTENING -> 5.0f
            OrbState.THINKING -> 6.8f
            OrbState.SPEAKING -> 6.2f
        }

        fillUpper.reset()
        fillLower.reset()
        for (i in 0..samples) {
            val t = i.toFloat() / samples
            val x = startX + t * spanW
            val centerDist = abs(t - 0.5f) * 2f
            val env = (1f - centerDist * centerDist).coerceAtLeast(0f)
            val mod = 0.50f + 0.50f * sin(t * 9.0f * PI.toFloat() - elapsed * speed)
            val amp = r * 0.62f * waveGain * env * mod
            if (i == 0) {
                fillUpper.moveTo(x, cy - amp)
                fillLower.moveTo(x, cy + amp)
            } else {
                fillUpper.lineTo(x, cy - amp)
                fillLower.lineTo(x, cy + amp)
            }
        }
        fillUpper.lineTo(startX + spanW, cy)
        fillUpper.lineTo(startX, cy)
        fillUpper.close()
        fillLower.lineTo(startX + spanW, cy)
        fillLower.lineTo(startX, cy)
        fillLower.close()

        val ribbonBrush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                primaryColor.copy(alpha = 0.30f),
                highlightColor.copy(alpha = 0.52f),
                primaryColor.copy(alpha = 0.30f),
                Color.Transparent
            ),
            startX = startX,
            endX = startX + spanW
        )
        drawPath(fillUpper, brush = ribbonBrush)
        drawPath(fillLower, brush = ribbonBrush)

        // Crisp layered sweeping wave lines across the orb horizon.
        for (layer in 0 until 4) {
            val phase = layer * 1.15f
            val ampFactor = 0.72f - layer * 0.14f
            wavePath.reset()
            for (i in 0..samples) {
                val t = i.toFloat() / samples
                val x = startX + t * spanW
                val centerDist = abs(t - 0.5f) * 2f
                val env = ((1f - centerDist * centerDist).coerceAtLeast(0f))
                val yWave = sin(t * (5.5f + layer * 1.8f) * PI.toFloat() + elapsed * (speed + layer * 0.6f) + phase)
                val y = cy + yWave * r * ampFactor * waveGain * env
                if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
            }
            drawPath(
                path = wavePath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        primaryColor.copy(alpha = (0.85f - layer * 0.14f).coerceAtLeast(0.25f)),
                        highlightColor.copy(alpha = (0.95f - layer * 0.16f).coerceAtLeast(0.30f)),
                        primaryColor.copy(alpha = (0.85f - layer * 0.14f).coerceAtLeast(0.25f)),
                        Color.Transparent
                    ),
                    startX = startX,
                    endX = startX + spanW
                ),
                style = Stroke(width = (1.7f - layer * 0.25f).dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Luminous horizon beam line.
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    primaryColor.copy(alpha = 0.48f),
                    Color.White.copy(alpha = 0.85f),
                    primaryColor.copy(alpha = 0.48f),
                    Color.Transparent
                ),
                startX = startX,
                endX = startX + spanW
            ),
            start = Offset(startX, cy),
            end = Offset(startX + spanW, cy),
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/**
 * Glowing 3D Fibonacci dot-sphere orb with state-aware color gradients,
 * ambient radial halo, and flanking live waveform bars.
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
    val sphere = remember { FibonacciSphere() }

    val currentState by rememberUpdatedState(state)
    val currentAudio by rememberUpdatedState(audioLevel.coerceIn(0f, 1f))
    val currentPulse by rememberUpdatedState(pulseEnabled)

    var angleY by remember { mutableFloatStateOf(0f) }
    var angleX by remember { mutableFloatStateOf(0.22f) }
    var smoothedAudio by remember { mutableFloatStateOf(0f) }
    var radiusScale by remember { mutableFloatStateOf(1f) }
    var dotScale by remember { mutableFloatStateOf(1f) }
    var orbAlpha by remember { mutableFloatStateOf(0.65f) }
    var glowStrength by remember { mutableFloatStateOf(0.28f) }
    var elapsedTime by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    return@withFrameNanos
                }
                val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = frameNanos
                elapsedTime += dt

                val audioDamp = (1f - exp(-14f * dt))
                smoothedAudio += (currentAudio - smoothedAudio) * audioDamp

                val activePulse = if (currentPulse) 1f else 0f
                val targetSpeedY: Float
                val targetRadiusScale: Float
                val targetDotScale: Float
                val targetAlpha: Float
                val targetGlow: Float

                when (currentState) {
                    OrbState.STANDBY -> {
                        val breath = sin(elapsedTime * 1.5f) * 0.025f * activePulse
                        targetSpeedY = 0.22f
                        targetRadiusScale = 0.96f + breath
                        targetDotScale = 0.92f
                        targetAlpha = 0.72f
                        targetGlow = 0.24f
                    }
                    OrbState.LISTENING -> {
                        val spread = smoothedAudio * 0.20f * activePulse
                        targetSpeedY = 0.58f + smoothedAudio * 0.35f
                        targetRadiusScale = 1.02f + spread
                        targetDotScale = 1.0f + smoothedAudio * 0.22f * activePulse
                        targetAlpha = 0.96f
                        targetGlow = 0.52f + smoothedAudio * 0.35f
                    }
                    OrbState.THINKING -> {
                        val subtle = sin(elapsedTime * 4.5f) * 0.03f * activePulse
                        targetSpeedY = 1.65f
                        targetRadiusScale = 0.88f + subtle
                        targetDotScale = 0.80f
                        targetAlpha = 0.90f
                        targetGlow = 0.45f
                    }
                    OrbState.SPEAKING -> {
                        val pulse = smoothedAudio * 0.24f * activePulse
                        targetSpeedY = 0.65f + smoothedAudio * 0.42f
                        targetRadiusScale = 1.05f + pulse
                        targetDotScale = 1.05f + smoothedAudio * 0.42f * activePulse
                        targetAlpha = 1.0f
                        targetGlow = 0.62f + smoothedAudio * 0.36f
                    }
                }

                val paramDamp = 1f - exp(-8f * dt)
                radiusScale += (targetRadiusScale - radiusScale) * paramDamp
                dotScale += (targetDotScale - dotScale) * paramDamp
                orbAlpha += (targetAlpha - orbAlpha) * paramDamp
                glowStrength += (targetGlow - glowStrength) * paramDamp

                angleY = (angleY + targetSpeedY * dt) % (2f * PI.toFloat())
                angleX = 0.22f + sin(elapsedTime * 0.4f) * 0.08f
            }
        }
    }

    val tapModifier = if (onClick != null) {
        Modifier.pointerInput(onClick) {
            detectTapGestures(onTap = { onClick() })
        }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .size(size)
            .then(tapModifier)
    ) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val sphereRadius = (this.size.minDimension * 0.34f) * radiusScale
        val baseDotPx = this.size.minDimension * 0.0074f * dotScale

        // Ambient radial glow behind the dot sphere.
        val haloPrimary = when (state) {
            OrbState.STANDBY -> palette.orbStandby
            OrbState.LISTENING -> palette.orbListening
            OrbState.THINKING -> palette.orbThinking
            OrbState.SPEAKING -> palette.orbSpeakingStart
        }
        val haloSecondary = when (state) {
            OrbState.SPEAKING -> palette.orbSpeakingEnd
            else -> haloPrimary
        }
        val glowAlpha = if (palette.isDark) glowStrength * 0.40f else glowStrength * 0.20f

        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to haloPrimary.copy(alpha = glowAlpha),
                    0.48f to haloSecondary.copy(alpha = glowAlpha * 0.45f),
                    1.0f to Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = this.size.minDimension * 0.56f
            ),
            radius = this.size.minDimension * 0.56f,
            center = Offset(cx, cy)
        )

        // Flanking live waveform bars when actively listening or speaking.
        if ((state == OrbState.SPEAKING || state == OrbState.LISTENING) && pulseEnabled) {
            val barCount = 5
            val barWidth = 3.dp.toPx()
            val barGap = 5.dp.toPx()
            val maxHeight = this.size.minDimension * 0.14f * (0.45f + smoothedAudio * 0.9f)
            val offsetFromCenter = sphereRadius + 14.dp.toPx()

            for (i in 0 until barCount) {
                val wave = abs(sin(elapsedTime * 5.2f + i * 0.9f))
                val h = (6.dp.toPx() + maxHeight * wave * (1f - i * 0.14f)).coerceAtLeast(6.dp.toPx())
                val barColor = if (state == OrbState.SPEAKING) {
                    lerp(palette.orbSpeakingEnd, palette.orbSpeakingStart, i / (barCount - 1f))
                } else {
                    palette.orbListening
                }.copy(alpha = (0.45f + 0.45f * wave).coerceIn(0.25f, 0.9f))

                val dx = offsetFromCenter + i * (barWidth + barGap)
                if (cx + dx + barWidth <= this.size.width + 24.dp.toPx()) {
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(cx + dx, cy - h / 2f),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(cx - dx - barWidth, cy - h / 2f),
                        size = Size(barWidth, h),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }
            }
        }

        val projected = ArrayList<FibonacciSphere.ProjectedPoint>(sphere.points.size)
        for (p in sphere.points) {
            projected.add(sphere.project(p, angleY, angleX, sphereRadius, cx, cy))
        }
        projected.sortBy { it.depth }

        val minX = cx - sphereRadius
        val widthSpan = (sphereRadius * 2f).coerceAtLeast(1f)

        for (pt in projected) {
            val depthNorm = ((pt.depth + 1f) * 0.5f).coerceIn(0f, 1f)
            val radius = baseDotPx * (0.48f + 0.88f * depthNorm) * pt.perspective
            val alpha = ((0.22f + 0.78f * depthNorm) * orbAlpha).coerceIn(0.08f, 1f)

            val dotColor = when (state) {
                OrbState.STANDBY -> palette.orbStandby
                OrbState.LISTENING -> lerp(palette.orbStandby, palette.orbListening, depthNorm)
                OrbState.THINKING -> lerp(palette.orbStandby, palette.orbThinking, depthNorm)
                OrbState.SPEAKING -> {
                    val t = ((pt.screenX - minX) / widthSpan).coerceIn(0f, 1f)
                    lerp(palette.orbSpeakingStart, palette.orbSpeakingEnd, t)
                }
            }

            drawCircle(
                color = dotColor.copy(alpha = alpha),
                radius = radius,
                center = Offset(pt.screenX, pt.screenY)
            )
        }
    }
}

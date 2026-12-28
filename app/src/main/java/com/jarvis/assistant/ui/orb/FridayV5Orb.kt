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
import androidx.compose.ui.graphics.drawscope.rotate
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
 * BRAND-NEW F.R.I.D.A.Y. v5.3 Holographic Orb (built from scratch for the v5.0 Obsidian Glass UI).
 * Features:
 * - True 3D perspective-projected Fibonacci dot-matrix sphere (560 particles)
 * - Volumetric layered crimson bloom & dark obsidian inner glass core
 * - Dual rotating diagonal orbital light arcs
 * - Sweeping 5-layer translucent crimson/white-hot horizontal waveform ribbons
 */
@Composable
fun FridayV5Orb(
    state: OrbState,
    audioLevel: Float,
    size: Dp = 250.dp,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    val currentState by rememberUpdatedState(state)
    val currentAudio by rememberUpdatedState(audioLevel.coerceIn(0f, 1f))

    // Precompute 560 Fibonacci sphere points for razor-sharp v5.0 particle matrix.
    val points = remember {
        val count = 560
        val golden = PI * (3.0 - sqrt(5.0))
        FloatArray(count * 3).also { arr ->
            for (i in 0 until count) {
                val y = 1.0 - (i.toDouble() / (count - 1)) * 2.0
                val rad = sqrt((1.0 - y * y).coerceAtLeast(0.0))
                val theta = golden * i
                arr[i * 3] = (cos(theta) * rad).toFloat()
                arr[i * 3 + 1] = y.toFloat()
                arr[i * 3 + 2] = (sin(theta) * rad).toFloat()
            }
        }
    }

    var t by remember { mutableFloatStateOf(0f) }
    var rotY by remember { mutableFloatStateOf(0f) }
    var rotX by remember { mutableFloatStateOf(0.24f) }
    var ampSmooth by remember { mutableFloatStateOf(0.1f) }
    var energy by remember { mutableFloatStateOf(0.45f) }

    val ribbonPath = remember { Path() }
    val fillPathTop = remember { Path() }
    val fillPathBot = remember { Path() }

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last == 0L) {
                    last = now
                    return@withFrameNanos
                }
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                t += dt

                ampSmooth += (currentAudio - ampSmooth) * (1f - exp(-14f * dt))
                val targetSpeed: Float
                val targetEnergy: Float
                when (currentState) {
                    OrbState.STANDBY -> {
                        targetSpeed = 0.22f
                        targetEnergy = 0.42f + 0.06f * sin(t * 1.6f)
                    }
                    OrbState.LISTENING -> {
                        targetSpeed = 0.52f + ampSmooth * 0.45f
                        targetEnergy = 0.68f + ampSmooth * 0.32f
                    }
                    OrbState.THINKING -> {
                        targetSpeed = 1.45f
                        targetEnergy = 0.64f + 0.14f * sin(t * 5.2f)
                    }
                    OrbState.SPEAKING -> {
                        targetSpeed = 0.65f + ampSmooth * 0.55f
                        targetEnergy = 0.78f + ampSmooth * 0.22f
                    }
                }
                rotY += targetSpeed * dt
                rotX = 0.22f + 0.10f * sin(t * 0.55f)
                energy += (targetEnergy - energy) * (1f - exp(-8f * dt))
            }
        }
    }

    val coreCrimson = when (state) {
        OrbState.THINKING -> palette.cyan
        OrbState.SPEAKING -> lerp(palette.accent, palette.cyan, 0.35f)
        else -> palette.accent
    }
    val hotCore = lerp(coreCrimson, Color.White, if (palette.isDark) 0.78f else 0.45f)
    val glassCenterTint = if (palette.isDark) {
        lerp(palette.background, coreCrimson, 0.24f)
    } else {
        lerp(palette.surfaceVariant, coreCrimson, 0.14f)
    }
    val glassEdgeTint = if (palette.isDark) {
        lerp(palette.background, Color.Black, 0.35f)
    } else {
        lerp(palette.background, coreCrimson, 0.08f)
    }

    val clickMod = if (onClick != null) {
        modifier.pointerInput(onClick) { detectTapGestures { onClick() } }
    } else modifier

    Canvas(modifier = clickMod.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val scale = if (state == OrbState.SPEAKING || state == OrbState.LISTENING) {
            1f + ampSmooth * 0.08f
        } else {
            1f + 0.02f * sin(t * 1.6f)
        }
        val radius = this.size.minDimension * 0.33f * scale

        // 1. 3-pass volumetric neon bloom (wide soft halo + mid warm glow + tight core light)
        val bloomScale = if (palette.isDark) 1f else 0.58f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    coreCrimson.copy(alpha = (0.16f * energy * bloomScale).coerceIn(0f, 0.28f)),
                    coreCrimson.copy(alpha = (0.06f * energy * bloomScale).coerceIn(0f, 0.12f)),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = radius * 2.25f
            ),
            radius = radius * 2.25f,
            center = Offset(cx, cy)
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    coreCrimson.copy(alpha = (0.42f * energy * bloomScale).coerceIn(0f, 0.58f)),
                    coreCrimson.copy(alpha = (0.18f * energy * bloomScale).coerceIn(0f, 0.28f)),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = radius * 1.65f
            ),
            radius = radius * 1.65f,
            center = Offset(cx, cy)
        )

        // 2. Dual diagonal rotating holographic orbital rings
        val orbitAlpha = (0.36f * energy + 0.12f).coerceIn(0.14f, 0.58f)
        rotate(degrees = 24f + sin(t * 0.4f) * 8f, pivot = Offset(cx, cy)) {
            drawOval(
                color = coreCrimson.copy(alpha = orbitAlpha * 0.35f),
                topLeft = Offset(cx - radius * 1.24f, cy - radius * 0.42f),
                size = androidx.compose.ui.geometry.Size(radius * 2.48f, radius * 0.84f),
                style = Stroke(width = 3.2.dp.toPx())
            )
            drawOval(
                color = coreCrimson.copy(alpha = orbitAlpha),
                topLeft = Offset(cx - radius * 1.24f, cy - radius * 0.42f),
                size = androidx.compose.ui.geometry.Size(radius * 2.48f, radius * 0.84f),
                style = Stroke(width = 1.2.dp.toPx())
            )
        }
        rotate(degrees = -28f + cos(t * 0.35f) * 7f, pivot = Offset(cx, cy)) {
            drawOval(
                color = palette.cyan.copy(alpha = orbitAlpha * 0.72f),
                topLeft = Offset(cx - radius * 1.15f, cy - radius * 0.36f),
                size = androidx.compose.ui.geometry.Size(radius * 2.30f, radius * 0.72f),
                style = Stroke(width = 1.0.dp.toPx())
            )
        }

        // 3. Theme-aware smoked glass inner sphere + internal hologram core light
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    glassCenterTint.copy(alpha = if (palette.isDark) 0.78f else 0.88f),
                    glassEdgeTint.copy(alpha = if (palette.isDark) 0.90f else 0.92f),
                    coreCrimson.copy(alpha = if (palette.isDark) 0.28f else 0.16f)
                ),
                center = Offset(cx - radius * 0.20f, cy - radius * 0.20f),
                radius = radius * 1.08f
            ),
            radius = radius * 1.02f,
            center = Offset(cx, cy)
        )
        // Subtle internal hologram core glow behind mesh
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    hotCore.copy(alpha = (0.22f * energy * bloomScale).coerceIn(0f, 0.32f)),
                    coreCrimson.copy(alpha = (0.14f * energy * bloomScale).coerceIn(0f, 0.22f)),
                    Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = radius * 0.74f
            ),
            radius = radius * 0.74f,
            center = Offset(cx, cy)
        )
        // Outer luminous glass rim + crisp top-left specular crescent highlight
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(
                    hotCore.copy(alpha = 0.58f),
                    coreCrimson.copy(alpha = 0.32f),
                    coreCrimson.copy(alpha = 0.16f)
                ),
                start = Offset(cx - radius, cy - radius),
                end = Offset(cx + radius, cy + radius)
            ),
            radius = radius * 1.02f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.25.dp.toPx())
        )

        // 4. Perspective 3D Fibonacci dot-matrix particle shell
        val cosY = cos(rotY)
        val sinY = sin(rotY)
        val cosX = cos(rotX)
        val sinX = sin(rotX)
        val fov = 2.8f
        val n = points.size / 3
        for (i in 0 until n) {
            val ox = points[i * 3]
            val oy = points[i * 3 + 1]
            val oz = points[i * 3 + 2]

            // Rotate Y then X
            val x1 = ox * cosY - oz * sinY
            val z1 = ox * sinY + oz * cosY
            val y2 = oy * cosX - z1 * sinX
            val z2 = oy * sinX + z1 * cosX

            val ripple = 1f + 0.055f * sin(oy * 6f - t * 3.8f) * energy
            val persp = fov / (fov + z2)
            val px = cx + x1 * radius * ripple * persp
            val py = cy + y2 * radius * ripple * persp
            val depth = ((1f - z2) * 0.5f).coerceIn(0f, 1f) // 1 = closest to viewer
            val dotR = (0.55f + depth * 1.65f).dp.toPx()
            val alpha = (0.08f + depth * depth * 0.88f) * (0.65f + 0.35f * energy)
            val col = lerp(coreCrimson, hotCore, depth * depth * 0.72f)
            drawCircle(
                color = col.copy(alpha = alpha.coerceIn(0f, 0.96f)),
                radius = dotR,
                center = Offset(px, py)
            )
        }

        // 5. Full-width sweeping neon waveform ribbons slicing through the sphere
        val spanW = this.size.width * 0.98f
        val startX = cx - spanW / 2f
        val samples = 92
        val speed = when (state) {
            OrbState.STANDBY -> 2.4f
            OrbState.LISTENING -> 5.6f
            OrbState.THINKING -> 7.2f
            OrbState.SPEAKING -> 6.8f
        }
        val waveHeight = radius * (0.56f * energy + ampSmooth * 0.42f)

        fillPathTop.reset()
        fillPathBot.reset()
        for (i in 0..samples) {
            val u = i.toFloat() / samples
            val x = startX + u * spanW
            val d = abs(u - 0.5f) * 2f
            val env = (1f - d * d).coerceAtLeast(0f) * (1f - d * 0.25f)
            val w = 0.45f + 0.55f * sin(u * 8.5f * PI.toFloat() - t * speed)
            val yOff = waveHeight * env * w * 0.65f
            if (i == 0) {
                fillPathTop.moveTo(x, cy - yOff)
                fillPathBot.moveTo(x, cy + yOff)
            } else {
                fillPathTop.lineTo(x, cy - yOff)
                fillPathBot.lineTo(x, cy + yOff)
            }
        }
        fillPathTop.lineTo(startX + spanW, cy)
        fillPathTop.lineTo(startX, cy)
        fillPathTop.close()
        fillPathBot.lineTo(startX + spanW, cy)
        fillPathBot.lineTo(startX, cy)
        fillPathBot.close()

        val glowRibbon = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                coreCrimson.copy(alpha = 0.22f),
                hotCore.copy(alpha = 0.42f),
                coreCrimson.copy(alpha = 0.22f),
                Color.Transparent
            ),
            startX = startX,
            endX = startX + spanW
        )
        drawPath(fillPathTop, brush = glowRibbon)
        drawPath(fillPathBot, brush = glowRibbon)

        for (layer in 0 until 5) {
            val phase = layer * 1.05f
            val layerGain = 0.92f - layer * 0.14f
            ribbonPath.reset()
            for (i in 0..samples) {
                val u = i.toFloat() / samples
                val x = startX + u * spanW
                val d = abs(u - 0.5f) * 2f
                val env = (1f - d * d).coerceAtLeast(0f)
                val s = sin(u * (5.2f + layer * 1.7f) * PI.toFloat() + t * (speed + layer * 0.45f) + phase)
                val y = cy + s * waveHeight * layerGain * env
                if (i == 0) ribbonPath.moveTo(x, y) else ribbonPath.lineTo(x, y)
            }
            drawPath(
                path = ribbonPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        coreCrimson.copy(alpha = (0.85f - layer * 0.13f).coerceAtLeast(0.22f)),
                        hotCore.copy(alpha = (0.98f - layer * 0.15f).coerceAtLeast(0.32f)),
                        coreCrimson.copy(alpha = (0.85f - layer * 0.13f).coerceAtLeast(0.22f)),
                        Color.Transparent
                    ),
                    startX = startX,
                    endX = startX + spanW
                ),
                style = Stroke(width = (1.95f - layer * 0.25f).coerceAtLeast(0.8f).dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // White-hot horizon laser core
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    coreCrimson.copy(alpha = 0.55f),
                    Color.White.copy(alpha = 0.92f),
                    coreCrimson.copy(alpha = 0.55f),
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
}

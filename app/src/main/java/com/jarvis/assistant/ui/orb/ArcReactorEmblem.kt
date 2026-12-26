package com.jarvis.assistant.ui.orb

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/**
 * Poster-accurate F.R.I.D.A.Y. crimson arc-reactor emblem:
 * - Deep radial crimson aura glow
 * - Outer machined ring with 10 glowing radial coil segments
 * - Crisp dark recessed ring + inner bright rim
 * - Inverted equilateral triangular Mark-style reactor core with radiant white-hot center
 */
@Composable
fun ArcReactorEmblem(
    sizeDp: Dp = 148.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = true
) {
    val palette = LocalJarvisPalette.current
    val transition = rememberInfiniteTransition(label = "arc_reactor")

    val pulse by if (animate) {
        transition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse"
        )
    } else remember { androidx.compose.runtime.mutableFloatStateOf(1f) }

    val spin by if (animate) {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 24_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "spin"
        )
    } else remember { androidx.compose.runtime.mutableFloatStateOf(0f) }

    val coreRed = palette.accent // #FF3B30
    val hotEdge = palette.cyan // #FF6B5E
    val whiteHot = Color(0xFFFFEDE8)

    Box(contentAlignment = Alignment.Center, modifier = modifier.size(sizeDp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = size.minDimension / 2f
            val center = Offset(cx, cy)

            // 1. Deep outer radial aura glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        coreRed.copy(alpha = 0.55f * pulse),
                        coreRed.copy(alpha = 0.22f * pulse),
                        Color(0xFF450B08).copy(alpha = 0.14f * pulse),
                        Color.Transparent
                    ),
                    center = center,
                    radius = r * 1.12f
                ),
                radius = r * 1.12f,
                center = center
            )

            // 2. Outer dark metallic housing circle + crisp crimson rim
            drawCircle(
                color = Color(0xFF14090A),
                radius = r * 0.72f,
                center = center
            )
            drawCircle(
                color = coreRed.copy(alpha = 0.92f),
                radius = r * 0.72f,
                center = center,
                style = Stroke(width = r * 0.045f)
            )
            drawCircle(
                color = hotEdge.copy(alpha = 0.45f * pulse),
                radius = r * 0.78f,
                center = center,
                style = Stroke(width = r * 0.015f)
            )

            // 3. Slowly rotating 10-segment reactor coil arcs + radial struts
            val segmentCount = 10
            val coilRadius = r * 0.60f
            val coilStroke = r * 0.095f
            val arcTopLeft = Offset(cx - coilRadius, cy - coilRadius)
            val arcSize = Size(coilRadius * 2f, coilRadius * 2f)

            rotate(degrees = spin, pivot = center) {
                for (i in 0 until segmentCount) {
                    val startAngle = i * (360f / segmentCount) + 4f
                    val sweep = (360f / segmentCount) - 8f

                    // Glowing arc wedge
                    drawArc(
                        brush = Brush.radialGradient(
                            colors = listOf(hotEdge, coreRed),
                            center = center,
                            radius = coilRadius + coilStroke
                        ),
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = coilStroke, cap = StrokeCap.Butt)
                    )

                    // Bright inner specular tick inside each wedge
                    drawArc(
                        color = whiteHot.copy(alpha = 0.52f * pulse),
                        startAngle = startAngle + 5f,
                        sweepAngle = (sweep - 10f).coerceAtLeast(4f),
                        useCenter = false,
                        topLeft = Offset(cx - coilRadius * 0.98f, cy - coilRadius * 0.98f),
                        size = Size(coilRadius * 1.96f, coilRadius * 1.96f),
                        style = Stroke(width = coilStroke * 0.24f, cap = StrokeCap.Round)
                    )
                }
            }

            // 4. Static radial divider struts (sharp mechanical facets like the poster)
            for (i in 0 until 6) {
                val angleRad = Math.toRadians((i * 60.0) - 90.0)
                val p1 = Offset(
                    cx + (r * 0.45f * cos(angleRad)).toFloat(),
                    cy + (r * 0.45f * sin(angleRad)).toFloat()
                )
                val p2 = Offset(
                    cx + (r * 0.72f * cos(angleRad)).toFloat(),
                    cy + (r * 0.72f * sin(angleRad)).toFloat()
                )
                drawLine(
                    color = Color(0xFF0A0B0E),
                    start = p1,
                    end = p2,
                    strokeWidth = r * 0.032f
                )
            }

            // 5. Recessed inner ring framing the triangular core
            drawCircle(
                color = Color(0xFF0F0A0B),
                radius = r * 0.50f,
                center = center
            )
            drawCircle(
                color = coreRed.copy(alpha = 0.85f),
                radius = r * 0.49f,
                center = center,
                style = Stroke(width = r * 0.025f)
            )

            // 6. Inverted triangular Mark-style Arc Reactor Core (top flat edge, bottom tip!)
            fun invertedTriangle(triRadius: Float, yShift: Float = 0f): Path {
                return Path().apply {
                    val topY = cy - triRadius * 0.52f + yShift
                    val halfW = triRadius * 0.92f
                    val bottomY = cy + triRadius * 0.92f + yShift
                    moveTo(cx - halfW, topY)
                    lineTo(cx + halfW, topY)
                    lineTo(cx, bottomY)
                    close()
                }
            }

            // Outer soft glow behind triangle
            drawPath(
                path = invertedTriangle(r * 0.41f, yShift = r * 0.02f),
                color = coreRed.copy(alpha = 0.45f * pulse),
                style = Stroke(width = r * 0.14f, join = StrokeJoin.Round, cap = StrokeCap.Round)
            )

            // Main luminous crimson triangle frame
            drawPath(
                path = invertedTriangle(r * 0.37f, yShift = r * 0.02f),
                brush = Brush.verticalGradient(
                    colors = listOf(whiteHot, hotEdge, coreRed),
                    startY = cy - r * 0.25f,
                    endY = cy + r * 0.42f
                ),
                style = Stroke(width = r * 0.075f, join = StrokeJoin.Round, cap = StrokeCap.Round)
            )

            // Dark inner cavity of the triangle
            drawPath(
                path = invertedTriangle(r * 0.23f, yShift = r * 0.03f),
                color = Color(0xFF1A0A0B)
            )

            // Inner white-hot triangular energy edge
            drawPath(
                path = invertedTriangle(r * 0.24f, yShift = r * 0.03f),
                color = whiteHot.copy(alpha = 0.90f * pulse),
                style = Stroke(width = r * 0.022f, join = StrokeJoin.Round, cap = StrokeCap.Round)
            )

            // Subtle white-hot center energy glint
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        whiteHot.copy(alpha = 0.85f * pulse),
                        hotEdge.copy(alpha = 0.35f * pulse),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy + r * 0.02f),
                    radius = r * 0.16f
                ),
                radius = r * 0.16f,
                center = Offset(cx, cy + r * 0.02f)
            )
        }
    }
}

/**
 * Clean full-screen launch splash matching F.R.I.D.A.Y. v5.0 poster Screen 01.
 * Displays the animated crimson arc-reactor emblem and auto-advances after [durationMs],
 * or immediately on tap.
 */
@Composable
fun FridaySplashScreen(
    durationMs: Long = 1_550L,
    onFinished: () -> Unit
) {
    val palette = LocalJarvisPalette.current

    LaunchedEffect(Unit) {
        delay(durationMs)
        onFinished()
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF210B0C),
                        palette.background,
                        palette.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onFinished
            )
            .padding(24.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            ArcReactorEmblem(sizeDp = 176.dp, animate = true)
            Spacer(modifier = Modifier.height(26.dp))
            Text(
                text = "F.R.I.D.A.Y.",
                style = JarvisTypography.displayTitle.copy(
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 4.sp
                ),
                color = palette.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Initializing systems...",
                style = JarvisTypography.bodyLight.copy(
                    fontSize = 13.sp,
                    letterSpacing = 0.6.sp
                ),
                color = palette.secondary
            )
        }
    }
}

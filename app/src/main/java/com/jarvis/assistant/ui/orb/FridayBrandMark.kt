package com.jarvis.assistant.ui.orb

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import com.jarvis.assistant.ui.theme.LocalFridayColors
import kotlin.math.cos
import kotlin.math.sin

/**
 * Bespoke geometric F.R.I.D.A.Y. brand emblem: a sharp hexagonal neural shield
 * framing an angled glowing "F" AI blade monogram with precision corner spark nodes.
 * Automatically adapts its colors to the active [LocalFridayColors] theme.
 */
@Composable
fun FridayBrandMark(
    modifier: Modifier = Modifier,
    primaryColor: Color = LocalFridayColors.current.primary,
    glowColor: Color = LocalFridayColors.current.orbGlow,
    coreBg: Color = LocalFridayColors.current.surface
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) * 0.45f

        // 1. Subtle radial aura behind the hex shield
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primaryColor.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(cx, cy),
                radius = r * 1.15f
            ),
            radius = r * 1.15f,
            center = Offset(cx, cy)
        )

        // 2. Pointed-top hexagonal neural shield
        val hex = Path().apply {
            for (i in 0 until 6) {
                val angle = Math.toRadians((i * 60 - 90).toDouble())
                val px = cx + r * cos(angle).toFloat()
                val py = cy + r * sin(angle).toFloat()
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
        drawPath(path = hex, color = coreBg)
        drawPath(
            path = hex,
            brush = Brush.linearGradient(
                colors = listOf(glowColor, primaryColor, glowColor.copy(alpha = 0.7f)),
                start = Offset(cx - r, cy - r),
                end = Offset(cx + r, cy + r)
            ),
            style = Stroke(width = maxOf(1.6f, w * 0.065f), join = StrokeJoin.Round)
        )

        // 3. Precision inner facet lines for depth
        val ir = r * 0.78f
        val innerHex = Path().apply {
            for (i in 0 until 6) {
                val angle = Math.toRadians((i * 60 - 90).toDouble())
                val px = cx + ir * cos(angle).toFloat()
                val py = cy + ir * sin(angle).toFloat()
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
        drawPath(
            path = innerHex,
            color = primaryColor.copy(alpha = 0.22f),
            style = Stroke(width = maxOf(0.8f, w * 0.025f))
        )

        // 4. Stylized futuristic "F" monogram blade inside the shield
        val stemX = cx - r * 0.24f
        val topY = cy - r * 0.36f
        val botY = cy + r * 0.40f
        val midY = cy + r * 0.02f

        val fBlade = Path().apply {
            // Vertical beveled spine
            moveTo(stemX, botY)
            lineTo(stemX, topY + r * 0.08f)
            lineTo(stemX + r * 0.14f, topY)
            lineTo(cx + r * 0.36f, topY)
        }
        drawPath(
            path = fBlade,
            color = Color.White.copy(alpha = 0.96f),
            style = Stroke(width = maxOf(2.0f, w * 0.10f), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Glowing angled middle crossbar of "F"
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(primaryColor, glowColor, Color.White),
                startX = stemX,
                endX = cx + r * 0.26f
            ),
            start = Offset(stemX, midY),
            end = Offset(cx + r * 0.24f, midY - r * 0.04f),
            strokeWidth = maxOf(1.8f, w * 0.085f),
            cap = StrokeCap.Round
        )

        // Precision corner neural spark dot
        drawCircle(
            color = glowColor,
            radius = maxOf(1.6f, w * 0.065f),
            center = Offset(cx + r * 0.32f, botY - r * 0.18f)
        )
    }
}

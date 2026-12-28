package com.jarvis.assistant.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Reusable GPU-friendly cinematic HUD modifiers for F.R.I.D.A.Y. v8.4.
 * Dynamically adapts to ALL 6 curated themes via [LocalJarvisPalette] — zero hardcoded colors
 * that would break light/blue/emerald/purple/AMOLED themes.
 */

/**
 * Layered ambient screen background with subtle vertical depth gradient and a soft radial
 * halo positioned behind the hero orb.
 */
fun Modifier.ambientScreenBackground(
    glowCenterYFraction: Float = 0.25f,
    glowIntensity: Float = 1f
): Modifier = composed {
    val palette = LocalJarvisPalette.current
    val topEdge = if (palette.isDark) lerp(palette.background, Color.Black, 0.22f) else palette.background
    val midTone = if (palette.isDark) lerp(palette.background, palette.accent, 0.045f) else lerp(palette.background, palette.accent, 0.025f)
    val bottomEdge = if (palette.isDark) lerp(palette.background, Color.Black, 0.16f) else lerp(palette.background, palette.divider, 0.18f)

    this
        .background(
            brush = Brush.verticalGradient(
                colors = listOf(topEdge, midTone, palette.background, bottomEdge)
            )
        )
        .drawBehind {
            val primaryAlpha = (if (palette.isDark) 0.19f else 0.09f) * glowIntensity
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.accent.copy(alpha = primaryAlpha),
                        palette.accent.copy(alpha = primaryAlpha * 0.32f),
                        Color.Transparent
                    ),
                    center = Offset(size.width / 2f, size.height * glowCenterYFraction),
                    radius = size.width * 0.78f
                ),
                radius = size.width * 0.78f,
                center = Offset(size.width / 2f, size.height * glowCenterYFraction)
            )
            // Subtle cool opposite-corner counter-glow for cinematic depth
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.cyan.copy(alpha = if (palette.isDark) 0.06f else 0.03f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.88f, size.height * 0.90f),
                    radius = size.width * 0.55f
                ),
                radius = size.width * 0.55f,
                center = Offset(size.width * 0.88f, size.height * 0.90f)
            )
        }
}

/**
 * 3-layer premium glass/metal card stack:
 * 1. Soft translucent top-left → bottom-right gradient fill
 * 2. 1.dp inner rim-light border (subtle bright edge top-left fading into divider bottom-right)
 * 3. Optional subtle outer ambient bloom when [activeGlow] is true
 */
fun Modifier.premiumGlassCard(
    cornerRadius: Dp = 16.dp,
    elevated: Boolean = false,
    accentHighlight: Boolean = false,
    activeGlow: Boolean = false,
    accentColor: Color? = null,
    borderWidth: Dp = 1.dp
): Modifier = composed {
    val palette = LocalJarvisPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val glow = accentColor ?: palette.accent

    val topFill = if (palette.isDark) {
        val base = if (elevated) palette.surfaceElevated else palette.surfaceVariant
        lerp(base, Color.White, if (elevated) 0.055f else 0.032f).copy(alpha = 0.94f)
    } else {
        palette.surfaceVariant.copy(alpha = 0.98f)
    }
    val bottomFill = if (palette.isDark) {
        val base = if (elevated) palette.surfaceVariant else lerp(palette.surfaceVariant, palette.background, 0.42f)
        base.copy(alpha = 0.90f)
    } else {
        lerp(palette.surfaceVariant, palette.background, 0.25f)
    }

    val topLeftRim = when {
        activeGlow -> glow.copy(alpha = if (palette.isDark) 0.62f else 0.45f)
        accentHighlight -> glow.copy(alpha = if (palette.isDark) 0.34f else 0.28f)
        palette.isDark -> Color.White.copy(alpha = 0.11f)
        else -> glow.copy(alpha = 0.18f)
    }
    val bottomRightRim = when {
        activeGlow -> glow.copy(alpha = 0.24f)
        palette.isDark -> palette.divider.copy(alpha = 0.72f)
        else -> palette.divider.copy(alpha = 0.95f)
    }

    val base = if (activeGlow) {
        this.bloomGlowBorder(cornerRadius = cornerRadius, glowColor = glow, active = true)
    } else {
        this
    }

    base
        .clip(shape)
        .background(
            brush = Brush.linearGradient(
                colors = listOf(topFill, bottomFill)
            )
        )
        .border(
            width = borderWidth,
            brush = Brush.linearGradient(
                colors = listOf(topLeftRim, bottomRightRim)
            ),
            shape = shape
        )
}

/**
 * GPU-friendly 3-pass layered neon bloom border drawn behind pills, hero buttons, or active cards.
 * Uses layered translucent strokes instead of expensive software BlurMaskFilters for smooth 60fps.
 */
fun Modifier.bloomGlowBorder(
    cornerRadius: Dp = 22.dp,
    glowColor: Color? = null,
    active: Boolean = true,
    intensity: Float = 1f
): Modifier = composed {
    val palette = LocalJarvisPalette.current
    val baseColor = glowColor ?: palette.accent
    if (!active) return@composed this

    val coreMixed = lerp(baseColor, Color.White, 0.35f)
    val darkScale = if (palette.isDark) 1f else 0.55f

    this.drawBehind {
        val r = cornerRadius.toPx()
        // Pass 1: Wide very soft outer bloom
        val pad1 = 3.5.dp.toPx()
        drawRoundRect(
            color = baseColor.copy(alpha = (0.12f * intensity * darkScale).coerceIn(0f, 0.28f)),
            topLeft = Offset(-pad1, -pad1),
            size = Size(size.width + pad1 * 2f, size.height + pad1 * 2f),
            cornerRadius = CornerRadius(r + pad1, r + pad1),
            style = Stroke(width = 7.dp.toPx())
        )
        // Pass 2: Medium warm glow
        val pad2 = 1.4.dp.toPx()
        drawRoundRect(
            color = baseColor.copy(alpha = (0.28f * intensity * darkScale).coerceIn(0f, 0.48f)),
            topLeft = Offset(-pad2, -pad2),
            size = Size(size.width + pad2 * 2f, size.height + pad2 * 2f),
            cornerRadius = CornerRadius(r + pad2, r + pad2),
            style = Stroke(width = 3.2.dp.toPx())
        )
        // Pass 3: Crisp luminous rim
        drawRoundRect(
            color = coreMixed.copy(alpha = (0.55f * intensity * darkScale).coerceIn(0f, 0.85f)),
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(r, r),
            style = Stroke(width = 1.2.dp.toPx())
        )
    }
}

/**
 * Tactile spring scale-down modifier driven by an existing [InteractionSource] so it never
 * steals click or long-press events from `clickable` / `combinedClickable`.
 */
@Composable
fun Modifier.tactilePressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.97f
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "tactileScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

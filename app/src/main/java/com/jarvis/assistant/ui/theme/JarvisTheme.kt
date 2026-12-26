package com.jarvis.assistant.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.jarvis.assistant.R

@Immutable
data class JarvisPalette(
    val background: Color,
    val surfaceVariant: Color,
    val primary: Color,          // High-contrast primary text (onSurface)
    val secondary: Color,        // Supporting text (onSurfaceVariant)
    val divider: Color,          // Subtle outline / hairline
    val accent: Color,           // Signature crimson accent (#FF3B30)
    val accentBlue: Color,       // Primary glow / active controls (#FF4D4D)
    val accentContainer: Color,  // Subtle tinted container fill
    val cyan: Color,             // Secondary highlight (#FF6B5E)
    val teal: Color,             // Tertiary warm highlight
    val error: Color,
    val stopBg: Color,           // Crimson stop button surface
    val stopFg: Color,           // Crimson stop icon/text
    val success: Color,
    val warning: Color,
    val orbStandby: Color,
    val orbListening: Color,
    val orbThinking: Color,
    val orbSpeakingStart: Color,
    val orbSpeakingEnd: Color,
    val isDark: Boolean,
    val surfaceElevated: Color = Color(0xFF1A1D26),
    val textMuted: Color = Color(0xFF6B7280),
    val iconInactive: Color = Color(0xFF8E95A2)
)

val DarkJarvisPalette = JarvisPalette(
    background = Color(0xFF0A0B0E),
    surfaceVariant = Color(0xFF13151B),
    primary = Color(0xFFF5F2F2),
    secondary = Color(0xFF9FA6B2),
    divider = Color(0xFF2A1B1D),
    accent = Color(0xFFFF3B30),
    accentBlue = Color(0xFFFF4D4D),
    accentContainer = Color(0xFF2B1215),
    cyan = Color(0xFFFF6B5E),
    teal = Color(0xFFFF8A65),
    error = Color(0xFFFFB74D),
    stopBg = Color(0xFF3B1317),
    stopFg = Color(0xFFFF5A52),
    success = Color(0xFF3DDC97),
    warning = Color(0xFFFFC857),
    orbStandby = Color(0xFFB3322E),
    orbListening = Color(0xFFFF3B30),
    orbThinking = Color(0xFFFF6B5E),
    orbSpeakingStart = Color(0xFFFF3B30),
    orbSpeakingEnd = Color(0xFFFF9A8B),
    isDark = true,
    surfaceElevated = Color(0xFF1A1D26),
    textMuted = Color(0xFF6B7280),
    iconInactive = Color(0xFF8E95A2)
)

val LightJarvisPalette = JarvisPalette(
    background = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF7F4F4),
    primary = Color(0xFF141112),
    secondary = Color(0xFF665D60),
    divider = Color(0xFFE6D6D8),
    accent = Color(0xFFD92D20),
    accentBlue = Color(0xFFE53935),
    accentContainer = Color(0xFFFEECEB),
    cyan = Color(0xFFFF5247),
    teal = Color(0xFFC2410C),
    error = Color(0xFFB45309),
    stopBg = Color(0xFFFDECEC),
    stopFg = Color(0xFFDC2626),
    success = Color(0xFF059669),
    warning = Color(0xFFD97706),
    orbStandby = Color(0xFFD9534F),
    orbListening = Color(0xFFE53935),
    orbThinking = Color(0xFFFF5A52),
    orbSpeakingStart = Color(0xFFD92D20),
    orbSpeakingEnd = Color(0xFFFF7A70),
    isDark = false,
    surfaceElevated = Color(0xFFEEE8E9),
    textMuted = Color(0xFF8B8285),
    iconInactive = Color(0xFF7D7477)
)

val LocalJarvisPalette = staticCompositionLocalOf { DarkJarvisPalette }

private val InterFamily = FontFamily(
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold)
)

private val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

object JarvisTypography {
    val displayTitle = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp
    )

    val titleLarge = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    )

    val titleLight = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    )

    val bodyLight = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )

    val bodySmall = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )

    val labelLarge = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )

    val labelMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )

    val statusMono = TextStyle(
        fontFamily = JetBrainsMonoFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.6.sp
    )
}

@Composable
fun JarvisTheme(
    isDark: Boolean,
    content: @Composable () -> Unit
) {
    val palette = if (isDark) DarkJarvisPalette else LightJarvisPalette
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            val bgArgb = palette.background.toArgb()
            window.statusBarColor = bgArgb
            window.navigationBarColor = bgArgb
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }
    }

    val materialColors = if (isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.accentContainer,
            background = palette.background,
            onBackground = palette.primary,
            surface = palette.background,
            onSurface = palette.primary,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.secondary,
            secondary = palette.cyan,
            tertiary = palette.teal,
            outline = palette.divider,
            error = palette.error
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.accentContainer,
            background = palette.background,
            onBackground = palette.primary,
            surface = palette.background,
            onSurface = palette.primary,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.secondary,
            secondary = palette.cyan,
            tertiary = palette.teal,
            outline = palette.divider,
            error = palette.error
        )
    }

    CompositionLocalProvider(LocalJarvisPalette provides palette) {
        MaterialTheme(
            colorScheme = materialColors,
            content = content
        )
    }
}

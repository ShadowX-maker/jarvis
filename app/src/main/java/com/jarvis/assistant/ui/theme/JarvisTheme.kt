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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

@Immutable
data class JarvisPalette(
    val background: Color,
    val surfaceVariant: Color,
    val primary: Color,          // High-contrast primary text (onSurface)
    val secondary: Color,        // Supporting text (onSurfaceVariant)
    val divider: Color,          // Subtle outline / hairline
    val accent: Color,           // Signature violet/indigo accent
    val accentBlue: Color,       // Active controls / mic pill / selected nav
    val accentContainer: Color,  // Subtle tinted container fill
    val cyan: Color,             // Listening / active tool highlight
    val teal: Color,             // Secondary positive highlight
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
    val isDark: Boolean
)

val DarkJarvisPalette = JarvisPalette(
    background = Color(0xFF0E1117),
    surfaceVariant = Color(0xFF161B22),
    primary = Color(0xFFE6E1FF),
    secondary = Color(0xFFA8B3C7),
    divider = Color(0xFF2A3442),
    accent = Color(0xFF7C5CFF),
    accentBlue = Color(0xFF3B6BFF),
    accentContainer = Color(0xFF1E173A),
    cyan = Color(0xFF00E5FF),
    teal = Color(0xFF7EF29A),
    error = Color(0xFFFF6B6B),
    stopBg = Color(0xFF471B20),
    stopFg = Color(0xFFFF6B6B),
    success = Color(0xFF3DDC97),
    warning = Color(0xFFFFC857),
    orbStandby = Color(0xFF5B9CFF),
    orbListening = Color(0xFF00E5FF),
    orbThinking = Color(0xFF7C5CFF),
    orbSpeakingStart = Color(0xFFB26BFF),
    orbSpeakingEnd = Color(0xFF00E5FF),
    isDark = true
)

val LightJarvisPalette = JarvisPalette(
    background = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF2F4F7),
    primary = Color(0xFF111318),
    secondary = Color(0xFF5F6B7A),
    divider = Color(0xFFD5DDE8),
    accent = Color(0xFF5B45E6),
    accentBlue = Color(0xFF2F5BFF),
    accentContainer = Color(0xFFEDE7FF),
    cyan = Color(0xFF0066FF),
    teal = Color(0xFF088F78),
    error = Color(0xFFE53935),
    stopBg = Color(0xFFFDECEC),
    stopFg = Color(0xFFDC2626),
    success = Color(0xFF059669),
    warning = Color(0xFFD97706),
    orbStandby = Color(0xFF3B82F6),
    orbListening = Color(0xFF0066FF),
    orbThinking = Color(0xFF5B45E6),
    orbSpeakingStart = Color(0xFF7C3AED),
    orbSpeakingEnd = Color(0xFF0EA5E9),
    isDark = false
)

val LocalJarvisPalette = staticCompositionLocalOf { DarkJarvisPalette }

object JarvisTypography {
    val displayTitle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.4).sp
    )

    val titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    )

    val titleLight = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    )

    val bodyLight = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    )

    val bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )

    val labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    )

    val labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )

    val statusMono = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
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

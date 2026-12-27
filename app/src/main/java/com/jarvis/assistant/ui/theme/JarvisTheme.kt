package com.jarvis.assistant.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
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
    val accent: Color,           // Signature theme accent
    val accentBlue: Color,       // Primary glow / active controls
    val accentContainer: Color,  // Subtle tinted container fill
    val cyan: Color,             // Secondary highlight
    val teal: Color,             // Tertiary highlight
    val error: Color,
    val stopBg: Color,           // Stop button surface
    val stopFg: Color,           // Stop icon/text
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

val DarkJarvisPalette = fridayColorsFor(FridayThemeId.OBSIDIAN_CRIMSON).toJarvisPalette()
val LightJarvisPalette = fridayColorsFor(FridayThemeId.ARCTIC_LIGHT).toJarvisPalette()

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
    themeId: FridayThemeId,
    content: @Composable () -> Unit
) {
    val extended = fridayColorsFor(themeId)
    val palette = extended.toJarvisPalette()
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            val bgArgb = extended.background.toArgb()
            window.statusBarColor = bgArgb
            window.navigationBarColor = bgArgb
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = extended.isLight
            controller.isAppearanceLightNavigationBars = extended.isLight
        }
    }

    CompositionLocalProvider(
        LocalFridayColors provides extended,
        LocalJarvisPalette provides palette
    ) {
        MaterialTheme(
            colorScheme = extended.toMaterialColorScheme(),
            content = content
        )
    }
}

/** Backward-compatible overload mapping dark/light boolean to default curated themes. */
@Composable
fun JarvisTheme(
    isDark: Boolean,
    content: @Composable () -> Unit
) {
    JarvisTheme(
        themeId = if (isDark) FridayThemeId.OBSIDIAN_CRIMSON else FridayThemeId.ARCTIC_LIGHT,
        content = content
    )
}

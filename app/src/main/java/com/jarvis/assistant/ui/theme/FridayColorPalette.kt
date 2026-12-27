package com.jarvis.assistant.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Complete semantic color tokens for each [FridayThemeId].
 * Bridges directly into both Material 3 [ColorScheme] and legacy [JarvisPalette]
 * so all 31+ existing screens re-theme instantaneously with zero regressions.
 */
@Immutable
data class FridayExtendedColors(
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val cardBorder: Color,
    val primary: Color,
    val primaryMuted: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val orbCore: Color,
    val orbGlow: Color,
    val isLight: Boolean
) {
    fun toMaterialColorScheme(): ColorScheme = if (isLight) {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primaryMuted,
            background = background,
            onBackground = textPrimary,
            surface = surface,
            onSurface = textPrimary,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = textSecondary,
            secondary = orbGlow,
            tertiary = primary,
            outline = cardBorder,
            error = error
        )
    } else {
        darkColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primaryMuted,
            background = background,
            onBackground = textPrimary,
            surface = surface,
            onSurface = textPrimary,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = textSecondary,
            secondary = orbGlow,
            tertiary = primary,
            outline = cardBorder,
            error = error
        )
    }

    fun toJarvisPalette(): JarvisPalette = JarvisPalette(
        background = background,
        surfaceVariant = surface,
        primary = textPrimary,
        secondary = textSecondary,
        divider = cardBorder,
        accent = primary,
        accentBlue = primary,
        accentContainer = primaryMuted,
        cyan = orbGlow,
        teal = orbGlow,
        error = error,
        stopBg = if (isLight) Color(0xFFFDECEC) else primaryMuted,
        stopFg = if (isLight) primary else orbGlow,
        success = success,
        warning = warning,
        orbStandby = primary.copy(alpha = 0.72f),
        orbListening = orbCore,
        orbThinking = orbGlow,
        orbSpeakingStart = orbCore,
        orbSpeakingEnd = orbGlow,
        isDark = !isLight,
        surfaceElevated = surfaceVariant,
        textMuted = textSecondary.copy(alpha = 0.72f),
        iconInactive = textSecondary
    )
}

fun fridayColorsFor(themeId: FridayThemeId): FridayExtendedColors = when (themeId) {
    FridayThemeId.OBSIDIAN_CRIMSON -> FridayExtendedColors(
        background = Color(0xFF0A0B0E),
        surface = Color(0xFF13151B),
        surfaceVariant = Color(0xFF1A1D26),
        cardBorder = Color(0xFF2A1B1D),
        primary = Color(0xFFFF3B30),
        primaryMuted = Color(0xFF2B1215),
        success = Color(0xFF3DDC97),
        warning = Color(0xFFFFC857),
        error = Color(0xFFFF6B5E),
        textPrimary = Color(0xFFF5F6FA),
        textSecondary = Color(0xFF9FA6B2),
        orbCore = Color(0xFFFF3B30),
        orbGlow = Color(0xFFFF6B5E),
        isLight = false
    )
    FridayThemeId.ARCTIC_LIGHT -> FridayExtendedColors(
        background = Color(0xFFF7F8FA),
        surface = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFECEFF4),
        cardBorder = Color(0xFFE2E5EC),
        primary = Color(0xFFD93025),
        primaryMuted = Color(0xFFFEECEB),
        success = Color(0xFF059669),
        warning = Color(0xFFD97706),
        error = Color(0xFFB42318),
        textPrimary = Color(0xFF121417),
        textSecondary = Color(0xFF5A6270),
        orbCore = Color(0xFFD93025),
        orbGlow = Color(0xFFFF6B5E),
        isLight = true
    )
    FridayThemeId.MIDNIGHT_BLUE -> FridayExtendedColors(
        background = Color(0xFF070C14),
        surface = Color(0xFF0E1624),
        surfaceVariant = Color(0xFF152236),
        cardBorder = Color(0xFF1C2E4A),
        primary = Color(0xFF00D4FF),
        primaryMuted = Color(0xFF0B2538),
        success = Color(0xFF34D399),
        warning = Color(0xFFFBBF24),
        error = Color(0xFFF87171),
        textPrimary = Color(0xFFEBF4FF),
        textSecondary = Color(0xFF8CA4C2),
        orbCore = Color(0xFF00D4FF),
        orbGlow = Color(0xFF60EFFF),
        isLight = false
    )
    FridayThemeId.AMOLED_PURE -> FridayExtendedColors(
        background = Color(0xFF000000),
        surface = Color(0xFF0D0D0F),
        surfaceVariant = Color(0xFF17171B),
        cardBorder = Color(0xFF1F1F24),
        primary = Color(0xFFFF3B30),
        primaryMuted = Color(0xFF280E10),
        success = Color(0xFF3DDC97),
        warning = Color(0xFFFFC857),
        error = Color(0xFFFF5A52),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFF9EA3AE),
        orbCore = Color(0xFFFF3B30),
        orbGlow = Color(0xFFFF7A70),
        isLight = false
    )
    FridayThemeId.EMERALD_CYBER -> FridayExtendedColors(
        background = Color(0xFF06100C),
        surface = Color(0xFF0C1B15),
        surfaceVariant = Color(0xFF132920),
        cardBorder = Color(0xFF1A3A2D),
        primary = Color(0xFF00E676),
        primaryMuted = Color(0xFF0B2E1E),
        success = Color(0xFF00E676),
        warning = Color(0xFFFFD54F),
        error = Color(0xFFFF6E6E),
        textPrimary = Color(0xFFE8FFF4),
        textSecondary = Color(0xFF8AB5A1),
        orbCore = Color(0xFF00E676),
        orbGlow = Color(0xFF69F0AE),
        isLight = false
    )
    FridayThemeId.ROYAL_SLATE -> FridayExtendedColors(
        background = Color(0xFF0C0B14),
        surface = Color(0xFF161426),
        surfaceVariant = Color(0xFF201D36),
        cardBorder = Color(0xFF2B2748),
        primary = Color(0xFFA78BFA),
        primaryMuted = Color(0xFF251D44),
        success = Color(0xFF34D399),
        warning = Color(0xFFFBBF24),
        error = Color(0xFFFB7185),
        textPrimary = Color(0xFFF2F0FF),
        textSecondary = Color(0xFFA5A0C4),
        orbCore = Color(0xFFA78BFA),
        orbGlow = Color(0xFFC4B5FD),
        isLight = false
    )
}

val LocalFridayColors = staticCompositionLocalOf { fridayColorsFor(FridayThemeId.OBSIDIAN_CRIMSON) }

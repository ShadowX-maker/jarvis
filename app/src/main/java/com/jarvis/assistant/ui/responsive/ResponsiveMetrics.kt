package com.jarvis.assistant.ui.responsive

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Semantic window width classes ensuring F.R.I.D.A.Y. renders cleanly on small 5.5" phones,
 * standard 6.5" phones, tall 20:9 displays, foldables, and tablets.
 */
enum class FridayWindowClass {
    COMPACT,   // < 360dp width
    MEDIUM,    // 360dp .. 599dp width
    EXPANDED   // >= 600dp width (tablet / unfolded)
}

@Immutable
data class FridayDimens(
    val windowClass: FridayWindowClass,
    val screenWidthDp: Int,
    val screenHeightDp: Int,
    val horizontalPadding: Dp,
    val cardPadding: Dp,
    val sectionGap: Dp,
    val orbSize: Dp,
    val iconSize: Dp,
    val buttonHeight: Dp,
    val cornerRadius: Dp
)

val DefaultFridayDimens = FridayDimens(
    windowClass = FridayWindowClass.MEDIUM,
    screenWidthDp = 392,
    screenHeightDp = 850,
    horizontalPadding = 16.dp,
    cardPadding = 14.dp,
    sectionGap = 14.dp,
    orbSize = 220.dp,
    iconSize = 20.dp,
    buttonHeight = 48.dp,
    cornerRadius = 16.dp
)

val LocalFridayDimens = staticCompositionLocalOf { DefaultFridayDimens }

/** Pure dimen computation directly testable on JVM without Android Configuration stubs. */
fun computeFridayDimens(screenWidthDp: Int, screenHeightDp: Int): FridayDimens {
    val wClass = when {
        screenWidthDp < 360 -> FridayWindowClass.COMPACT
        screenWidthDp >= 600 -> FridayWindowClass.EXPANDED
        else -> FridayWindowClass.MEDIUM
    }
    val orbDp = (screenWidthDp * 0.56f).coerceIn(180f, 300f)
    val maxOrbByHeight = (screenHeightDp * 0.30f).coerceIn(170f, 300f)
    val safeOrb = minOf(orbDp, maxOrbByHeight).dp

    return when (wClass) {
        FridayWindowClass.COMPACT -> FridayDimens(
            windowClass = wClass,
            screenWidthDp = screenWidthDp,
            screenHeightDp = screenHeightDp,
            horizontalPadding = 12.dp,
            cardPadding = 11.dp,
            sectionGap = 10.dp,
            orbSize = safeOrb,
            iconSize = 18.dp,
            buttonHeight = 44.dp,
            cornerRadius = 14.dp
        )
        FridayWindowClass.MEDIUM -> FridayDimens(
            windowClass = wClass,
            screenWidthDp = screenWidthDp,
            screenHeightDp = screenHeightDp,
            horizontalPadding = 16.dp,
            cardPadding = 14.dp,
            sectionGap = 14.dp,
            orbSize = safeOrb,
            iconSize = 20.dp,
            buttonHeight = 48.dp,
            cornerRadius = 16.dp
        )
        FridayWindowClass.EXPANDED -> FridayDimens(
            windowClass = wClass,
            screenWidthDp = screenWidthDp,
            screenHeightDp = screenHeightDp,
            horizontalPadding = 28.dp,
            cardPadding = 18.dp,
            sectionGap = 18.dp,
            orbSize = safeOrb,
            iconSize = 22.dp,
            buttonHeight = 52.dp,
            cornerRadius = 18.dp
        )
    }
}

/**
 * Provides responsive [LocalFridayDimens] AND safely clamps extreme system accessibility
 * font scaling to [0.85f..1.25f] so HUD cards, pills, and buttons never clip or shatter.
 */
@Composable
fun FridayScaledContent(content: @Composable () -> Unit) {
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val dimens = remember(config.screenWidthDp, config.screenHeightDp) {
        computeFridayDimens(config.screenWidthDp, config.screenHeightDp)
    }
    val clampedFontScale = density.fontScale.coerceIn(0.85f, 1.25f)
    val safeDensity = remember(density.density, clampedFontScale) {
        Density(density = density.density, fontScale = clampedFontScale)
    }

    // Touch WindowInsets references cleanly for callers needing inset awareness
    WindowInsets.statusBars
    WindowInsets.navigationBars
    WindowInsets.ime
    WindowInsets.displayCutout

    CompositionLocalProvider(
        LocalFridayDimens provides dimens,
        LocalDensity provides safeDensity,
        content = content
    )
}

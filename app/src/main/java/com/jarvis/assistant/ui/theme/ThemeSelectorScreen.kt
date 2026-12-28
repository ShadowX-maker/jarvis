package com.jarvis.assistant.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.responsive.LocalFridayDimens
import com.jarvis.assistant.ui.components.ambientScreenBackground

/**
 * Responsive 2-column Theme Switcher with live mini HUD preview swatches,
 * instant apply (no restart needed), and Follow System Dark/Light toggle.
 */
@Composable
fun ThemeSelectorScreen(
    themePrefs: ThemePreferences,
    activeThemeId: FridayThemeId,
    onBack: () -> Unit
) {
    val colors = LocalFridayColors.current
    val dimens = LocalFridayDimens.current
    val followSystem by themePrefs.followSystemFlow.collectAsState()
    val themes = FridayThemeId.entries

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.62f)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = dimens.horizontalPadding, vertical = 12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .border(1.dp, colors.cardBorder, CircleShape)
                    .clickable(onClick = onBack)
            ) {
                Icon(JarvisIcons.Back, contentDescription = "Back", tint = colors.textPrimary)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Theme Studio",
                    color = colors.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Live-apply · 6 Curated Palettes",
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(dimens.sectionGap))

        // Follow System Dark/Light Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .heightIn(min = 60.dp)
                .clip(RoundedCornerShape(dimens.cornerRadius))
                .background(colors.surface)
                .border(1.dp, colors.cardBorder, RoundedCornerShape(dimens.cornerRadius))
                .padding(horizontal = dimens.cardPadding, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    "Follow System Dark/Light",
                    color = colors.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "Auto-switches Obsidian Crimson ↔ Arctic Light",
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Switch(
                checked = followSystem,
                onCheckedChange = { themePrefs.setFollowSystem(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = colors.primary)
            )
        }

        Spacer(Modifier.height(dimens.sectionGap))

        // 2-Column Responsive Theme Preview Grid
        themes.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { themeId ->
                    ThemePreviewCard(
                        themeId = themeId,
                        selected = activeThemeId == themeId && !followSystem,
                        isEffective = activeThemeId == themeId,
                        onClick = { themePrefs.setThemeId(themeId) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ThemePreviewCard(
    themeId: FridayThemeId,
    selected: Boolean,
    isEffective: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val preview = fridayColorsFor(themeId)
    val hostColors = LocalFridayColors.current
    val corner = LocalFridayDimens.current.cornerRadius

    Column(
        modifier = modifier
            .wrapContentHeight()
            .clip(RoundedCornerShape(corner))
            .background(hostColors.surface)
            .border(
                width = if (isEffective) 1.8.dp else 1.dp,
                color = if (isEffective) preview.primary else hostColors.cardBorder,
                shape = RoundedCornerShape(corner)
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Mini Live HUD Mock Swatch
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(preview.background)
                .border(1.dp, preview.cardBorder, RoundedCornerShape(10.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(preview.primary)
                )
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(preview.textPrimary.copy(alpha = 0.7f))
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(preview.surface)
                    .border(0.8.dp, preview.cardBorder, RoundedCornerShape(7.dp))
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(preview.textSecondary.copy(alpha = 0.75f))
                )
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(preview.orbGlow)
                )
            }
        }

        // Theme Label + Active Checkmark Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    themeId.displayName,
                    color = hostColors.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    themeId.subtitle,
                    color = hostColors.textSecondary,
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isEffective || selected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(preview.primary)
                ) {
                    Text("✓", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

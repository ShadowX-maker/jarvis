package com.jarvis.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.accessibility.action.SpeculativeActionRunner
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Compact Obsidian HUD pill shown only during active multi-step `SpeculativeActionRunner` loops.
 * Displays current step (`2/4`), active mode (`LOCAL` / `VISION`), and 1-tap `STOP`.
 */
@Composable
fun SkydiveStatusPill(
    modifier: Modifier = Modifier
) {
    val state by SpeculativeActionRunner.status.collectAsState()
    if (!state.active) return

    val palette = LocalJarvisPalette.current
    val modeColor = if (state.mode == "VISION") palette.warning else palette.success

    Row(
        modifier = modifier
            .premiumGlassCard(cornerRadius = 999.dp, activeGlow = true, accentColor = modeColor)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "${state.currentStep}/${state.totalSteps}",
            color = palette.primary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = state.mode,
            color = modeColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "STOP",
            color = palette.error,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(palette.error.copy(alpha = 0.14f))
                .clickable { SpeculativeActionRunner.requestCancel() }
                .padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

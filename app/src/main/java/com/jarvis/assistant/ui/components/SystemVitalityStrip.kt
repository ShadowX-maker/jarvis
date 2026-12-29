package com.jarvis.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Compact 3-gauge System Vitality Strip for v10.0:
 * - Adaptive Trust Score (`0–100`)
 * - Storage Free / Flash Health
 * - Red-Team / Security Audit Status
 */
@Composable
fun SystemVitalityStrip(
    trustScore: Int,
    freePercent: Int,
    auditStatus: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    val trustColor = when {
        trustScore >= 75 -> palette.success
        trustScore >= 45 -> palette.warning
        else -> palette.error
    }
    val storageColor = when {
        freePercent >= 18 -> palette.success
        freePercent >= 10 -> palette.warning
        else -> palette.error
    }
    val auditColor = if (auditStatus.equals("OK", true) || auditStatus.equals("CLEAN", true)) {
        palette.success
    } else palette.warning

    Row(
        modifier = modifier
            .fillMaxWidth()
            .premiumGlassCard(cornerRadius = 14.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        VitalityCell("TRUST", "$trustScore/100", trustColor, Modifier.weight(1f))
        VitalityCell("STORAGE", "$freePercent% FREE", storageColor, Modifier.weight(1f))
        VitalityCell("AUDIT", auditStatus.uppercase(), auditColor, Modifier.weight(1f))
    }
}

@Composable
private fun VitalityCell(label: String, value: String, tint: Color, modifier: Modifier = Modifier) {
    val palette = LocalJarvisPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.10f))
            .border(1.dp, tint.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(label, color = palette.textMuted, fontSize = 9.sp)
    }
}

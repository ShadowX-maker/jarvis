package com.jarvis.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.documents.GeneratedDocument
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Inline Obsidian Glass Document Preview Card shown whenever F.R.I.D.A.Y. generates a
 * PDF, DOCX, XLSX, CSV, or MD file. Provides one-tap Open, Share, and Send on WhatsApp.
 */
@Composable
fun DocumentPreviewCard(
    doc: GeneratedDocument,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSendWhatsApp: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalJarvisPalette.current
    val sizeKb = (doc.sizeBytes / 1024L).coerceAtLeast(1L)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.accentContainer)
                        .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = doc.format.extension.uppercase(),
                        style = JarvisTypography.statusMono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = palette.accent
                    )
                }
                Spacer(modifier = Modifier.padding(horizontal = 5.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.title,
                        style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${doc.fileName} · ${sizeKb} KB",
                        style = JarvisTypography.statusMono.copy(fontSize = 9.sp),
                        color = palette.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = "×",
                style = JarvisTypography.titleLight,
                color = palette.secondary,
                modifier = Modifier
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 6.dp)
            )
        }

        if (doc.summary.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = doc.summary,
                style = JarvisTypography.bodySmall.copy(fontSize = 11.sp),
                color = palette.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DocActionChip("Open", palette.cyan, Modifier.weight(1f), onOpen)
            DocActionChip("Share", palette.primary, Modifier.weight(1f), onShare)
            DocActionChip("WhatsApp", palette.success, Modifier.weight(1.25f), onSendWhatsApp)
        }
    }
}

@Composable
private fun DocActionChip(label: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalJarvisPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(palette.background)
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp)
    ) {
        Text(
            text = label,
            style = JarvisTypography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = color
        )
    }
}

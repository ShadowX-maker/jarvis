package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.data.TranscriptBuffer
import com.jarvis.assistant.tools.ToolDispatcher
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Monochrome in-memory conversation transcript and privacy-safe tool activity screen.
 */
@Composable
fun ActivityView(
    transcript: List<TranscriptBuffer.TranscriptEntry>,
    auditLog: List<ToolDispatcher.AuditEntry>,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        SettingsTopBar(title = "history", backLabel = "back", onBack = onBack)

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "stored in memory only — clears when the app closes.",
            style = JarvisTypography.bodyLight,
            color = palette.secondary
        )

        Spacer(modifier = Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "transcript (${transcript.size})",
                style = JarvisTypography.statusMono,
                color = palette.secondary
            )
            if (transcript.isNotEmpty() || auditLog.isNotEmpty()) {
                Text(
                    text = "clear",
                    style = JarvisTypography.statusMono,
                    color = palette.primary,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onClear
                        )
                        .padding(vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        HairlineDivider()

        if (transcript.isEmpty()) {
            Text(
                text = "no voice turns yet.",
                style = JarvisTypography.bodyLight,
                color = palette.secondary,
                modifier = Modifier.padding(vertical = 18.dp)
            )
            HairlineDivider()
        } else {
            transcript.forEach { entry ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (entry.speaker == TranscriptBuffer.Speaker.USER) "you" else "jarvis",
                            style = JarvisTypography.statusMono,
                            color = if (entry.speaker == TranscriptBuffer.Speaker.USER) {
                                palette.primary
                            } else {
                                palette.secondary
                            }
                        )
                        Text(
                            text = timeFmt.format(Date(entry.timestampMs)).lowercase(),
                            style = JarvisTypography.statusMono,
                            color = palette.secondary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = entry.text,
                        style = JarvisTypography.bodyLight,
                        color = palette.primary
                    )
                }
                HairlineDivider()
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = "tool actions (${auditLog.size})",
            style = JarvisTypography.statusMono,
            color = palette.secondary
        )
        Spacer(modifier = Modifier.height(10.dp))
        HairlineDivider()

        if (auditLog.isEmpty()) {
            Text(
                text = "no tool actions recorded yet.",
                style = JarvisTypography.bodyLight,
                color = palette.secondary,
                modifier = Modifier.padding(vertical = 18.dp)
            )
            HairlineDivider()
        } else {
            auditLog.asReversed().forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = TranscriptBuffer.formatToolLabel(item.tool),
                        style = JarvisTypography.bodyLight,
                        color = palette.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${if (item.ok) "ok" else "failed"} · ${timeFmt.format(Date(item.timestampMs)).lowercase()}",
                        style = JarvisTypography.statusMono,
                        color = if (item.ok) palette.secondary else palette.primary
                    )
                }
                HairlineDivider()
            }
        }
    }
}

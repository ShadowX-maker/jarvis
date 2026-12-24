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
import com.jarvis.assistant.data.JarvisMemoryStore
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Minimal monochrome viewer for Jarvis remembered facts and saved quick notes.
 */
@Composable
fun MemoryView(
    facts: List<String>,
    notes: List<JarvisMemoryStore.NoteEntry>,
    onForgetFact: (String) -> Unit,
    onDeleteNote: (Int) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val dateFmt = remember { SimpleDateFormat("MMM d", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        SettingsTopBar(title = "memory", backLabel = "back", onBack = onBack)

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "facts saved here are loaded automatically when a voice call starts.",
            style = JarvisTypography.bodyLight,
            color = palette.secondary
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "remembered facts (${facts.size})",
            style = JarvisTypography.statusMono,
            color = palette.secondary
        )
        Spacer(modifier = Modifier.height(10.dp))
        HairlineDivider()

        if (facts.isEmpty()) {
            Text(
                text = "say \"remember that...\" during a call.",
                style = JarvisTypography.bodyLight,
                color = palette.secondary,
                modifier = Modifier.padding(vertical = 18.dp)
            )
            HairlineDivider()
        } else {
            facts.forEach { fact ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = fact,
                        style = JarvisTypography.bodyLight,
                        color = palette.primary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 16.dp)
                    )
                    Text(
                        text = "remove",
                        style = JarvisTypography.statusMono,
                        color = palette.secondary,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onForgetFact(fact) }
                            .padding(vertical = 2.dp)
                    )
                }
                HairlineDivider()
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = "quick notes (${notes.size})",
            style = JarvisTypography.statusMono,
            color = palette.secondary
        )
        Spacer(modifier = Modifier.height(10.dp))
        HairlineDivider()

        if (notes.isEmpty()) {
            Text(
                text = "say \"save a note...\" during a call.",
                style = JarvisTypography.bodyLight,
                color = palette.secondary,
                modifier = Modifier.padding(vertical = 18.dp)
            )
            HairlineDivider()
        } else {
            notes.forEach { note ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 16.dp)
                    ) {
                        Text(
                            text = note.text,
                            style = JarvisTypography.bodyLight,
                            color = palette.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "#${note.id} · ${dateFmt.format(Date(note.createdAtMs)).lowercase()}",
                            style = JarvisTypography.statusMono,
                            color = palette.secondary
                        )
                    }
                    Text(
                        text = "remove",
                        style = JarvisTypography.statusMono,
                        color = palette.secondary,
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onDeleteNote(note.id) }
                            .padding(vertical = 2.dp)
                    )
                }
                HairlineDivider()
            }
        }

        if (facts.isNotEmpty() || notes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(28.dp))
            Text(
                text = "clear all",
                style = JarvisTypography.statusMono,
                color = palette.secondary,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClearAll
                    )
                    .padding(vertical = 8.dp)
            )
        }
    }
}

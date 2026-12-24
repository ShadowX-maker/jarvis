package com.jarvis.assistant.ui.settings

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.JarvisMemoryStore
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Modern card-based Memory viewer for Jarvis remembered facts and quick notes.
 */
@Composable
fun MemoryView(
    facts: List<String>,
    notes: List<JarvisMemoryStore.NoteEntry>,
    onForgetFact: (String) -> Unit,
    onDeleteNote: (Int) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val dateFmt = remember { SimpleDateFormat("MMM d", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Memory",
                style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Facts saved here are loaded automatically when a voice call starts.",
                style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                color = palette.secondary
            )

            Spacer(modifier = Modifier.height(20.dp))

            JarvisSectionHeader("Remembered Facts (${facts.size})")
            JarvisCard {
                if (facts.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = JarvisIcons.Proactive,
                            contentDescription = null,
                            tint = palette.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "  Say \"remember that...\" during a call.",
                            style = JarvisTypography.bodySmall,
                            color = palette.secondary
                        )
                    }
                } else {
                    facts.forEachIndexed { idx, fact ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = fact,
                                style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                                color = palette.primary,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            )
                            Text(
                                text = "Remove",
                                style = JarvisTypography.labelMedium,
                                color = palette.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onForgetFact(fact) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (idx < facts.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            JarvisSectionHeader("Quick Notes (${notes.size})")
            JarvisCard {
                if (notes.isEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = JarvisIcons.Memory,
                            contentDescription = null,
                            tint = palette.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "  Say \"save a note...\" during a call.",
                            style = JarvisTypography.bodySmall,
                            color = palette.secondary
                        )
                    }
                } else {
                    notes.forEachIndexed { idx, note ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Text(
                                    text = note.text,
                                    style = JarvisTypography.bodyLight.copy(fontSize = 14.sp),
                                    color = palette.primary
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = "#${note.id} · ${dateFmt.format(Date(note.createdAtMs))}",
                                    style = JarvisTypography.statusMono,
                                    color = palette.secondary
                                )
                            }
                            Text(
                                text = "Remove",
                                style = JarvisTypography.labelMedium,
                                color = palette.error,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onDeleteNote(note.id) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (idx < notes.lastIndex) {
                            HairlineDivider(Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }

            if (facts.isNotEmpty() || notes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(18.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.surfaceVariant)
                        .border(1.dp, palette.divider, RoundedCornerShape(999.dp))
                        .clickable(onClick = onClearAll)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Clear All Memory",
                        style = JarvisTypography.labelMedium,
                        color = palette.error
                    )
                }
            }
            Spacer(modifier = Modifier.height(22.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.MEMORY,
            onSelectTab = onSelectNavTab
        )
    }
}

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
import com.jarvis.assistant.data.JarvisSkillStore
import com.jarvis.assistant.data.TranscriptBuffer
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Monochrome viewer for user-taught reusable custom skills.
 */
@Composable
fun SkillsView(
    skills: List<JarvisSkillStore.SkillEntry>,
    onDeleteSkill: (String) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalJarvisPalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        SettingsTopBar(title = "skills", backLabel = "back", onBack = onBack)

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "teach jarvis custom macros by voice — e.g. \"when i say college mode, mute volume and set a 60 min timer.\"",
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
                text = "saved skills (${skills.size})",
                style = JarvisTypography.statusMono,
                color = palette.secondary
            )
            if (skills.isNotEmpty()) {
                Text(
                    text = "clear",
                    style = JarvisTypography.statusMono,
                    color = palette.primary,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onClearAll
                        )
                        .padding(vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        HairlineDivider()

        if (skills.isEmpty()) {
            Text(
                text = "no custom skills yet.",
                style = JarvisTypography.bodyLight,
                color = palette.secondary,
                modifier = Modifier.padding(vertical = 18.dp)
            )
            HairlineDivider()
        } else {
            skills.forEach { skill ->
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
                            text = skill.name.lowercase(),
                            style = JarvisTypography.bodyLight,
                            color = palette.primary
                        )
                        if (skill.description.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = skill.description,
                                style = JarvisTypography.statusMono,
                                color = palette.secondary
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        val stepLabels = skill.steps.joinToString(" · ") {
                            TranscriptBuffer.formatToolLabel(it.tool)
                        }
                        Text(
                            text = "${skill.steps.size} steps: $stepLabels",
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
                            ) { onDeleteSkill(skill.name) }
                            .padding(vertical = 2.dp)
                    )
                }
                HairlineDivider()
            }
        }
    }
}

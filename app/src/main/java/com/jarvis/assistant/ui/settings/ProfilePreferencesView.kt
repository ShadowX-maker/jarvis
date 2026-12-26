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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Screen 29: Profile & Preferences — editable preferred name, quick toggles,
 * and Replay Onboarding action.
 */
@Composable
fun ProfilePreferencesView(
    userName: String,
    selectedLanguage: String,
    selectedPersona: String,
    selectedVoice: String,
    wakeWordEnabled: Boolean,
    soundFxEnabled: Boolean,
    isDarkTheme: Boolean,
    onSaveName: (String) -> Unit,
    onCycleLanguage: () -> Unit,
    onCyclePersona: () -> Unit,
    onOpenVoicePicker: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onToggleSoundFx: (Boolean) -> Unit,
    onToggleTheme: (Boolean) -> Unit,
    onReplayOnboarding: () -> Unit,
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    var nameDraft by remember(userName) { mutableStateOf(userName) }
    var savedNotice by remember { mutableStateOf(false) }

    val initials = userName.trim().takeIf { it.isNotEmpty() }?.first()?.uppercase() ?: "B"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SettingsTopBar(title = "Profile & Preferences", onBack = onBack)

            Spacer(modifier = Modifier.height(10.dp))

            // Circular Avatar
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(palette.accentContainer)
                    .border(2.dp, palette.accent.copy(alpha = 0.7f), CircleShape)
            ) {
                Text(
                    text = initials,
                    style = JarvisTypography.displayTitle.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold),
                    color = palette.cyan
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = userName.ifBlank { "Boss" },
                style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.primary
            )
            Text(
                text = "F.R.I.D.A.Y. Personal Profile",
                style = JarvisTypography.bodySmall,
                color = palette.secondary
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Preferred name input
            Column(modifier = Modifier.fillMaxWidth()) {
                JarvisSectionHeader("PREFERRED NAME")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.surfaceVariant)
                            .border(1.dp, palette.divider, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        if (nameDraft.isEmpty()) {
                            Text("e.g. Boss", style = JarvisTypography.bodyLight, color = palette.secondary)
                        }
                        BasicTextField(
                            value = nameDraft,
                            onValueChange = {
                                nameDraft = it
                                savedNotice = false
                            },
                            singleLine = true,
                            textStyle = JarvisTypography.bodyLight.copy(color = palette.primary),
                            cursorBrush = SolidColor(palette.accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.accent)
                            .clickable {
                                onSaveName(nameDraft.trim())
                                savedNotice = true
                            }
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = if (savedNotice) "Saved" else "Save",
                            style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            JarvisSectionHeader("ASSISTANT PREFERENCES")
            JarvisCard {
                JarvisListRow(
                    icon = JarvisIcons.SoundWave,
                    label = "Voice Persona",
                    value = selectedVoice,
                    onClick = onOpenVoicePicker
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.Globe,
                    label = "Language",
                    value = selectedLanguage.replaceFirstChar { it.uppercase() },
                    onClick = onCycleLanguage
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.Proactive,
                    label = "Tone / Persona",
                    value = selectedPersona.replaceFirstChar { it.uppercase() },
                    onClick = onCyclePersona
                )
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = if (isDarkTheme) JarvisIcons.Moon else JarvisIcons.Sun,
                    label = "Theme",
                    value = if (isDarkTheme) "Obsidian Dark" else "Light",
                    onClick = { onToggleTheme(!isDarkTheme) }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            JarvisSectionHeader("EXPERIENCE")
            JarvisCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(JarvisIcons.Mic, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(19.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Wake Word (Hey Friday)", style = JarvisTypography.bodyLight, color = palette.primary)
                    }
                    MonochromeSwitch(checked = wakeWordEnabled, onCheckedChange = onToggleWakeWord)
                }
                HairlineDivider(Modifier.padding(start = 50.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(JarvisIcons.Speaker, contentDescription = null, tint = palette.cyan, modifier = Modifier.size(19.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Sound Effects", style = JarvisTypography.bodyLight, color = palette.primary)
                    }
                    MonochromeSwitch(checked = soundFxEnabled, onCheckedChange = onToggleSoundFx)
                }
                HairlineDivider(Modifier.padding(start = 50.dp))
                JarvisListRow(
                    icon = JarvisIcons.Proactive,
                    label = "Replay Onboarding Wizard",
                    subtitle = "Walk through the 10-step setup flow",
                    onClick = onReplayOnboarding
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.SETTINGS,
            onSelectTab = onSelectNavTab
        )
    }
}

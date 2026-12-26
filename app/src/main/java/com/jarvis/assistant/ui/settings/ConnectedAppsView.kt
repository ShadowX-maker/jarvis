package com.jarvis.assistant.ui.settings

import android.content.Intent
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

private data class AppIntegrationSpec(
    val name: String,
    val pkg: String,
    val description: String,
    val letter: String
)

/**
 * Screen 23: Connected Apps & Integrations — checks REAL device install status via PackageManager.
 * Never displays fake "Connected" badges for uninstalled apps or missing OAuth integrations.
 */
@Composable
fun ConnectedAppsView(
    onBack: () -> Unit,
    onSelectNavTab: (JarvisNavTab) -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val pm = remember(context) { context.packageManager }

    val specs = remember {
        listOf(
            AppIntegrationSpec("Google", "com.google.android.googlequicksearchbox", "Search & assistant bridge", "G"),
            AppIntegrationSpec("WhatsApp", "com.whatsapp", "Confirmed message drafting", "W"),
            AppIntegrationSpec("WhatsApp Business", "com.whatsapp.w4b", "Business chat drafting", "B"),
            AppIntegrationSpec("YouTube", "com.google.android.youtube", "Video search & playback", "Y"),
            AppIntegrationSpec("Google Maps", "com.google.android.apps.maps", "Directions & nearby search", "M"),
            AppIntegrationSpec("Spotify", "com.spotify.music", "System media playback", "S"),
            AppIntegrationSpec("Telegram", "org.telegram.messenger", "Messaging launch support", "T"),
            AppIntegrationSpec("Notion", "notion.id", "Workspace launch support", "N"),
            AppIntegrationSpec("Google Calendar", "com.google.android.calendar", "Schedule & event reading", "C")
        )
    }

    val statuses = remember(pm) {
        specs.map { spec ->
            val launch = runCatching { pm.getLaunchIntentForPackage(spec.pkg) }.getOrNull()
            spec to launch
        }
    }
    val installedCount = statuses.count { it.second != null }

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
                .padding(horizontal = 18.dp)
        ) {
            SettingsTopBar(title = "Connected Apps", onBack = onBack)

            JarvisCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "DEVICE INTEGRATIONS",
                            style = JarvisTypography.statusMono.copy(fontSize = 10.sp),
                            color = palette.cyan
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "$installedCount of ${specs.size} apps detected on this phone",
                            style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.primary
                        )
                        Text(
                            text = "Tap any installed app to launch it directly.",
                            style = JarvisTypography.bodySmall,
                            color = palette.secondary
                        )
                    }
                    Icon(
                        imageVector = JarvisIcons.Globe,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            JarvisSectionHeader("INSTALLED STATUS")

            JarvisCard {
                statuses.forEachIndexed { idx, (spec, launchIntent) ->
                    val installed = launchIntent != null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = installed) {
                                launchIntent?.let { intent ->
                                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { context.startActivity(intent) }
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (installed) palette.accentContainer else palette.background)
                                    .border(
                                        1.dp,
                                        if (installed) palette.accent.copy(alpha = 0.45f) else palette.divider,
                                        RoundedCornerShape(10.dp)
                                    )
                            ) {
                                Text(
                                    text = spec.letter,
                                    style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = if (installed) palette.cyan else palette.textMuted
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = spec.name,
                                    style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.Medium),
                                    color = palette.primary
                                )
                                Text(
                                    text = spec.description,
                                    style = JarvisTypography.bodySmall,
                                    color = palette.secondary
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (installed) palette.success.copy(alpha = 0.14f)
                                    else palette.background
                                )
                                .border(
                                    1.dp,
                                    if (installed) palette.success.copy(alpha = 0.45f) else palette.divider,
                                    RoundedCornerShape(999.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (installed) palette.success else palette.textMuted)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (installed) "Installed" else "Not found",
                                style = JarvisTypography.labelMedium.copy(fontSize = 11.sp),
                                color = if (installed) palette.success else palette.textMuted
                            )
                        }
                    }
                    if (idx < statuses.lastIndex) HairlineDivider()
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        JarvisBottomNav(
            selectedTab = JarvisNavTab.SETTINGS,
            onSelectTab = onSelectNavTab
        )
    }
}

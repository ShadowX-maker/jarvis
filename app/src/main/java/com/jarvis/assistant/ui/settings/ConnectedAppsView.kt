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
import androidx.compose.ui.graphics.Color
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
    val badgeText: String,
    val brandBg: Color,
    val brandFg: Color
)

/**
 * Screen 23: Connected Apps & Integrations — crisp brand-colored tiles + REAL PackageManager status.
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
            AppIntegrationSpec("Google", "com.google.android.googlequicksearchbox", "Search & assistant bridge", "G", Color(0xFF4285F4), Color.White),
            AppIntegrationSpec("WhatsApp", "com.whatsapp", "Confirmed message drafting", "W", Color(0xFF25D366), Color(0xFF0A0B0E)),
            AppIntegrationSpec("WhatsApp Business", "com.whatsapp.w4b", "Business chat drafting", "WB", Color(0xFF128C7E), Color.White),
            AppIntegrationSpec("YouTube", "com.google.android.youtube", "Video search & playback", "▶", Color(0xFFFF0000), Color.White),
            AppIntegrationSpec("Google Maps", "com.google.android.apps.maps", "Directions & nearby search", "M", Color(0xFF34A853), Color.White),
            AppIntegrationSpec("Spotify", "com.spotify.music", "System media playback", "S", Color(0xFF1DB954), Color(0xFF0A0B0E)),
            AppIntegrationSpec("Telegram", "org.telegram.messenger", "Messaging launch support", "✈", Color(0xFF26A5E4), Color.White),
            AppIntegrationSpec("Notion", "notion.id", "Workspace launch support", "N", Color(0xFFF5F2F2), Color(0xFF0A0B0E)),
            AppIntegrationSpec("Google Calendar", "com.google.android.calendar", "Schedule & event reading", "31", Color(0xFF1A73E8), Color.White)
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
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (installed) spec.brandBg else palette.surfaceElevated)
                                    .border(
                                        1.dp,
                                        if (installed) spec.brandBg.copy(alpha = 0.6f) else palette.divider,
                                        RoundedCornerShape(12.dp)
                                    )
                            ) {
                                Text(
                                    text = spec.badgeText,
                                    style = JarvisTypography.labelLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = if (spec.badgeText.length > 1) 12.sp else 16.sp
                                    ),
                                    color = if (installed) spec.brandFg else palette.textMuted
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = spec.name,
                                    style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold),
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

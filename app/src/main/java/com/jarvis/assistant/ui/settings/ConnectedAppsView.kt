package com.jarvis.assistant.ui.settings

import android.content.Intent
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import com.jarvis.assistant.ui.components.ambientScreenBackground

private data class AppIntegrationSpec(
    val id: String,
    val name: String,
    val pkg: String,
    val description: String,
    val brandBg: Color
)

/**
 * Screen 23: Connected Apps & Integrations — crisp custom vector brand icons + REAL PackageManager status.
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
            AppIntegrationSpec("google", "Google", "com.google.android.googlequicksearchbox", "Search & assistant bridge", Color(0xFF1E2738)),
            AppIntegrationSpec("whatsapp", "WhatsApp", "com.whatsapp", "Confirmed message drafting", Color(0xFF25D366)),
            AppIntegrationSpec("whatsapp_b", "WhatsApp Business", "com.whatsapp.w4b", "Business chat drafting", Color(0xFF128C7E)),
            AppIntegrationSpec("youtube", "YouTube", "com.google.android.youtube", "Video search & playback", Color(0xFFFF0000)),
            AppIntegrationSpec("maps", "Google Maps", "com.google.android.apps.maps", "Directions & nearby search", Color(0xFF1B3A2A)),
            AppIntegrationSpec("spotify", "Spotify", "com.spotify.music", "System media playback", Color(0xFF1DB954)),
            AppIntegrationSpec("telegram", "Telegram", "org.telegram.messenger", "Messaging launch support", Color(0xFF26A5E4)),
            AppIntegrationSpec("notion", "Notion", "notion.id", "Workspace launch support", Color(0xFFF5F2F2)),
            AppIntegrationSpec("calendar", "Google Calendar", "com.google.android.calendar", "Schedule & event reading", Color(0xFF1A73E8))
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
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.62f)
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
                        Text("DEVICE INTEGRATIONS", style = JarvisTypography.statusMono, color = palette.cyan)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("$installedCount of ${specs.size} apps detected on this phone", style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold), color = palette.primary)
                        Text("Tap any installed app to launch it directly.", style = JarvisTypography.bodySmall, color = palette.secondary)
                    }
                    Icon(JarvisIcons.Globe, contentDescription = null, tint = palette.accent, modifier = Modifier.size(22.dp))
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            com.jarvis.assistant.google_workspace.GoogleConnectCard()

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
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (installed) spec.brandBg else palette.surfaceElevated)
                                    .border(1.dp, if (installed) Color.White.copy(alpha = 0.14f) else palette.divider, RoundedCornerShape(12.dp))
                            ) {
                                BrandVectorGlyph(id = spec.id, active = installed)
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(spec.name, style = JarvisTypography.bodyLight.copy(fontWeight = FontWeight.SemiBold), color = palette.primary)
                                Text(spec.description, style = JarvisTypography.bodySmall, color = palette.secondary)
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (installed) palette.success.copy(alpha = 0.14f) else palette.background)
                                .border(1.dp, if (installed) palette.success.copy(alpha = 0.45f) else palette.divider, RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(if (installed) palette.success else palette.textMuted))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (installed) "Installed" else "Not found", style = JarvisTypography.labelMedium.copy(fontSize = 11.sp), color = if (installed) palette.success else palette.textMuted)
                        }
                    }
                    if (idx < statuses.lastIndex) HairlineDivider()
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        JarvisBottomNav(selectedTab = JarvisNavTab.SETTINGS, onSelectTab = onSelectNavTab)
    }
}

@Composable
private fun BrandVectorGlyph(id: String, active: Boolean) {
    val muted = Color(0xFF6B7280)
    Canvas(modifier = Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        when (id) {
            "google" -> {
                val sw = 3.2.dp.toPx()
                val inset = sw / 2f + 1.dp.toPx()
                val s = Size(w - inset * 2, h - inset * 2)
                drawArc(if (active) Color(0xFFEA4335) else muted, -145f, 110f, false, Offset(inset, inset), s, style = Stroke(sw, cap = StrokeCap.Butt))
                drawArc(if (active) Color(0xFFFBBC05) else muted, 145f, 70f, false, Offset(inset, inset), s, style = Stroke(sw, cap = StrokeCap.Butt))
                drawArc(if (active) Color(0xFF34A853) else muted, 45f, 100f, false, Offset(inset, inset), s, style = Stroke(sw, cap = StrokeCap.Butt))
                drawArc(if (active) Color(0xFF4285F4) else muted, -10f, 55f, false, Offset(inset, inset), s, style = Stroke(sw, cap = StrokeCap.Butt))
                drawLine(if (active) Color(0xFF4285F4) else muted, Offset(w * 0.52f, h * 0.5f), Offset(w - inset + 0.5f, h * 0.5f), strokeWidth = sw)
            }
            "whatsapp", "whatsapp_b" -> {
                val fg = if (active) Color.White else muted
                drawCircle(fg, w * 0.38f, Offset(w * 0.5f, h * 0.48f), style = Stroke(2.dp.toPx()))
                val p = Path().apply {
                    moveTo(w * 0.25f, h * 0.72f)
                    lineTo(w * 0.16f, h * 0.88f)
                    lineTo(w * 0.36f, h * 0.80f)
                }
                drawPath(p, fg, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                drawArc(fg, 120f, 115f, false, Offset(w * 0.32f, h * 0.28f), Size(w * 0.36f, h * 0.40f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
            "youtube" -> {
                val fg = if (active) Color.White else muted
                val tri = Path().apply {
                    moveTo(w * 0.36f, h * 0.24f)
                    lineTo(w * 0.78f, h * 0.50f)
                    lineTo(w * 0.36f, h * 0.76f)
                    close()
                }
                drawPath(tri, fg)
            }
            "maps" -> {
                val pin = Path().apply {
                    moveTo(w * 0.5f, h * 0.9f)
                    cubicTo(w * 0.18f, h * 0.58f, w * 0.18f, h * 0.20f, w * 0.5f, h * 0.16f)
                    cubicTo(w * 0.82f, h * 0.20f, w * 0.82f, h * 0.58f, w * 0.5f, h * 0.9f)
                    close()
                }
                drawPath(pin, if (active) Color(0xFF34A853) else muted)
                drawCircle(if (active) Color(0xFF0A0B0E) else Color(0xFF1A1D26), w * 0.14f, Offset(w * 0.5f, h * 0.40f))
            }
            "spotify" -> {
                val fg = if (active) Color(0xFF0A0B0E) else muted
                drawArc(fg, -145f, 110f, false, Offset(w * 0.10f, h * 0.24f), Size(w * 0.80f, h * 0.65f), style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
                drawArc(fg, -145f, 110f, false, Offset(w * 0.18f, h * 0.42f), Size(w * 0.64f, h * 0.52f), style = Stroke(2.1.dp.toPx(), cap = StrokeCap.Round))
                drawArc(fg, -145f, 110f, false, Offset(w * 0.25f, h * 0.58f), Size(w * 0.50f, h * 0.40f), style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
            }
            "telegram" -> {
                val fg = if (active) Color.White else muted
                val plane = Path().apply {
                    moveTo(w * 0.12f, h * 0.48f)
                    lineTo(w * 0.88f, h * 0.18f)
                    lineTo(w * 0.72f, h * 0.84f)
                    lineTo(w * 0.48f, h * 0.62f)
                    lineTo(w * 0.12f, h * 0.48f)
                    close()
                }
                drawPath(plane, fg)
            }
            "notion" -> {
                val fg = if (active) Color(0xFF0A0B0E) else muted
                drawRoundRect(fg, Offset(w * 0.14f, h * 0.14f), Size(w * 0.72f, h * 0.72f), CornerRadius(3.dp.toPx()), style = Stroke(2.dp.toPx()))
                drawLine(fg, Offset(w * 0.34f, h * 0.72f), Offset(w * 0.34f, h * 0.28f), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(fg, Offset(w * 0.34f, h * 0.28f), Offset(w * 0.66f, h * 0.72f), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(fg, Offset(w * 0.66f, h * 0.72f), Offset(w * 0.66f, h * 0.28f), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
            }
            "calendar" -> {
                val fg = if (active) Color.White else muted
                drawRoundRect(fg, Offset(w * 0.14f, h * 0.20f), Size(w * 0.72f, h * 0.68f), CornerRadius(3.dp.toPx()), style = Stroke(2.dp.toPx()))
                drawLine(fg, Offset(w * 0.14f, h * 0.40f), Offset(w * 0.86f, h * 0.40f), strokeWidth = 2.dp.toPx())
                drawCircle(fg, 1.5.dp.toPx(), Offset(w * 0.36f, h * 0.58f))
                drawCircle(fg, 1.5.dp.toPx(), Offset(w * 0.52f, h * 0.58f))
                drawCircle(fg, 1.5.dp.toPx(), Offset(w * 0.68f, h * 0.58f))
            }
        }
    }
}

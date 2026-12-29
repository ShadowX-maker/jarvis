package com.jarvis.assistant.assist

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Gemini-style floating bottom Assist overlay:
 * - Row 1: Floating chip `[↑] Share screen with Live`
 * - Row 2: Sleek dark glass bottom pill: `+` | `Ask F.R.I.D.A.Y.` | `Mic` | `Live Wave`
 */
@Composable
fun FridayAssistOverlaySheet(
    onDismiss: () -> Unit,
    onShareScreenLive: () -> Unit,
    onOpenAttach: () -> Unit,
    onOpenTypingChat: () -> Unit,
    onQuickVoice: () -> Unit,
    onStartLive: () -> Unit
) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .clickable(onClick = onDismiss)
    ) {
        // Soft bottom ambient glow
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            palette.accent.copy(alpha = 0.16f),
                            palette.background.copy(alpha = 0.92f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Row 1: Share screen with Live chip
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .premiumGlassCard(cornerRadius = 999.dp, activeGlow = true, accentColor = palette.success)
                    .clickable(onClick = onShareScreenLive)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("↑", color = palette.success, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "Share screen with Live",
                    color = palette.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Row 2: Main floating glass pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(32.dp))
                    .premiumGlassCard(cornerRadius = 32.dp, activeGlow = true, accentColor = palette.accent)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceVariant)
                        .clickable(onClick = onOpenAttach),
                    contentAlignment = Alignment.Center
                ) {
                    Text("+", color = palette.primary, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Ask F.R.I.D.A.Y.",
                    color = palette.secondary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenTypingChat)
                        .padding(vertical = 8.dp)
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceVariant)
                        .clickable(onClick = onQuickVoice),
                    contentAlignment = Alignment.Center
                ) {
                    Text("🎙", fontSize = 16.sp)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        .clickable(onClick = onStartLive),
                    contentAlignment = Alignment.Center
                ) {
                    Text("≋", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Subtle helper link to bind Default Digital Assistant
            Text(
                text = "Set as Default Assistant",
                color = palette.textMuted,
                fontSize = 10.sp,
                modifier = Modifier.clickable {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            )
        }
    }
}

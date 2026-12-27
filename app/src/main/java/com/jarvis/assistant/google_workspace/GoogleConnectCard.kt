package com.jarvis.assistant.google_workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Obsidian HUD card for connecting Gmail, Google Drive, Calendar, and Contacts via
 * OAuth 2.0 + PKCE (zero extra SDK bloat).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoogleConnectCard(modifier: Modifier = Modifier) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { GoogleAuthManager.getInstance(context) }
    val snap by auth.state.collectAsState()

    var showClientIdField by remember { mutableStateOf(!snap.clientIdConfigured) }
    var clientIdInput by remember { mutableStateOf(auth.getClientId()) }
    var statusMsg by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (snap.isConnected) palette.success else palette.warning)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Google Workspace (OAuth 2.0)",
                        color = palette.primary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = if (snap.isConnected) snap.email.ifBlank { "Connected" } else "Not connected · Gmail, Drive, Calendar",
                    color = palette.secondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = "Client ID",
                color = palette.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { showClientIdField = !showClientIdField }
            )
        }

        // Scope Status Pills
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ScopePill("Gmail", snap.grantedScopes.any { it.contains("gmail") })
            ScopePill("Drive", snap.grantedScopes.any { it.contains("drive") })
            ScopePill("Calendar", snap.grantedScopes.any { it.contains("calendar") })
            ScopePill("Contacts", snap.grantedScopes.any { it.contains("contacts") })
        }

        if (showClientIdField) {
            OutlinedTextField(
                value = clientIdInput,
                onValueChange = { clientIdInput = it },
                label = { Text("Google OAuth Client ID", color = palette.secondary, fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    auth.setClientId(clientIdInput)
                    statusMsg = if (clientIdInput.isNotBlank()) "Client ID saved securely." else "Cleared Client ID."
                    showClientIdField = false
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.surfaceElevated),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Client ID", color = palette.primary, fontSize = 12.sp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    val ok = auth.launchOAuthConsent()
                    statusMsg = if (ok) "Complete sign-in in browser..." else "Add your Google OAuth Client ID first."
                    if (!ok) showClientIdField = true
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
            ) {
                Text(if (snap.isConnected) "Reconnect" else "Connect Google", color = Color.White, fontSize = 12.sp)
            }
            if (snap.isConnected) {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            auth.disconnectAndRevoke()
                            statusMsg = "Disconnected & revoked tokens."
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Disconnect", color = palette.primary, fontSize = 12.sp)
                }
            }
        }

        if (snap.lastSyncMs > 0L) {
            val fmt = remember(snap.lastSyncMs) {
                SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(snap.lastSyncMs))
            }
            Text("Last sync: $fmt", color = palette.textMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
        }
        if (statusMsg.isNotBlank()) {
            Text(statusMsg, color = palette.warning, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun ScopePill(label: String, granted: Boolean) {
    val palette = LocalJarvisPalette.current
    val tint = if (granted) palette.success else palette.textMuted
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = if (granted) "● $label" else "○ $label",
            color = tint,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

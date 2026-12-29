package com.jarvis.assistant.comms.autoreply.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.comms.autoreply.AutoReplyDispatcher
import com.jarvis.assistant.comms.autoreply.ReplyConfidenceRouter
import com.jarvis.assistant.comms.autoreply.ReplyTier
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Compact Obsidian HUD card showing pending `DRAFT_CONFIRM` / urgent reply drafts
 * with 1-tap `Send` (confirm-gated) and `Dismiss` actions.
 */
@Composable
fun AutoReplyHudCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current
    val drafts by AutoReplyDispatcher.pendingDrafts.collectAsState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .premiumGlassCard(cornerRadius = 16.dp, accentColor = if (drafts.any { it.isUrgent }) palette.error else palette.accent)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "AUTO-REPLY BRAIN",
                color = palette.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (ReplyConfidenceRouter.autoReplyEnabled) "ACTIVE" else "MANUAL",
                color = if (ReplyConfidenceRouter.autoReplyEnabled) palette.success else palette.textMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }

        if (drafts.isEmpty()) {
            Text(
                text = "No pending reply drafts right now.",
                color = palette.textMuted,
                fontSize = 12.sp
            )
        } else {
            drafts.take(3).forEach { draft ->
                val tierColor = when {
                    draft.isUrgent || draft.tier == ReplyTier.BLOCK_MANUAL -> palette.error
                    draft.tier == ReplyTier.AUTO_SAFE -> palette.success
                    else -> palette.warning
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceVariant)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(draft.contactName, color = palette.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (draft.isUrgent) "URGENT" else draft.tier.name,
                            color = tierColor,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "\"${draft.incomingSnippet}\"",
                        color = palette.textMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Draft: ${draft.proposedReply}",
                        color = palette.secondary,
                        fontSize = 11.sp
                    )
                    draft.attachedActionHint?.let { hint ->
                        Text(hint, color = palette.cyan, fontSize = 10.sp)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { AutoReplyDispatcher.dismissDraft(draft.id) }) {
                            Text("Dismiss", color = palette.secondary, fontSize = 11.sp)
                        }
                        Button(
                            onClick = { AutoReplyDispatcher.approveAndSend(context, draft.id, userConfirmed = true) },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                        ) {
                            Text("Send", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

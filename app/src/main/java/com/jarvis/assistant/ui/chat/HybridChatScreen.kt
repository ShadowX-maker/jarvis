package com.jarvis.assistant.ui.chat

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.core.chat.ChatHistoryStore
import com.jarvis.assistant.core.chat.ChatMessage
import com.jarvis.assistant.core.chat.ChatModality
import com.jarvis.assistant.core.chat.ChatRole
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.LocalJarvisPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Unified Hybrid Text Chat + Voice conversation screen.
 * Bottom docked pill composer matches the floating Assist overlay:
 * `+` | `"Ask F.R.I.D.A.Y..."` | `Mic` | `Live Wave`.
 */
@Composable
fun HybridChatScreen(
    onBack: () -> Unit,
    onStartVoiceTurn: () -> Unit,
    onStartLiveVision: () -> Unit,
    onSubmitText: (String) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current
    val scope = rememberCoroutineScope()
    val store = remember { ChatHistoryStore.getInstance(context) }
    val listState = rememberLazyListState()

    var messages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        messages = withContext(Dispatchers.IO) { store.getRecent(100) }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.88f, glowIntensity = 0.55f)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceVariant)
                    .border(1.dp, palette.divider, CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Text("←", color = palette.primary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("F.R.I.D.A.Y. Chat", color = palette.primary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = if (isThinking) "Thinking..." else "Hybrid Text · Voice · Vision",
                    color = if (isThinking) palette.cyan else palette.textMuted,
                    fontSize = 11.sp
                )
            }
            Text(
                text = "Clear",
                color = palette.secondary,
                fontSize = 12.sp,
                modifier = Modifier.clickable {
                    scope.launch {
                        withContext(Dispatchers.IO) { store.clear() }
                        messages = emptyList()
                    }
                }
            )
        }

        // Messages
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Type or tap Live Wave to talk with F.R.I.D.A.Y.",
                            color = palette.textMuted,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                items(messages, key = { it.id }) { msg ->
                    ChatBubble(msg)
                }
            }
            item { Spacer(modifier = Modifier.height(8.dp)) }
        }

        // Bottom Docked Glass Pill Composer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(32.dp))
                .premiumGlassCard(cornerRadius = 32.dp, activeGlow = draft.isNotBlank(), accentColor = palette.accent)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(palette.surfaceVariant)
                    .clickable(onClick = onStartLiveVision),
                contentAlignment = Alignment.Center
            ) {
                Text("+", color = palette.primary, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (draft.isEmpty()) {
                    Text("Ask F.R.I.D.A.Y...", color = palette.textMuted, fontSize = 14.sp)
                }
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    textStyle = TextStyle(color = palette.primary, fontSize = 14.sp),
                    cursorBrush = SolidColor(palette.accent),
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            if (draft.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .clickable {
                            if (isThinking) return@clickable
                            val text = draft.trim()
                            if (text.isEmpty()) return@clickable
                            draft = ""
                            val priorHistory = messages
                            val userMsg = ChatMessage(role = ChatRole.USER, modality = ChatModality.TEXT, text = text)
                            messages = messages + userMsg
                            isThinking = true
                            scope.launch {
                                withContext(Dispatchers.IO) { store.append(userMsg) }
                                onSubmitText(text)
                                val reply = com.jarvis.assistant.core.chat.HybridChatResponder.generateReply(
                                    context = context,
                                    userText = text,
                                    recentHistory = priorHistory
                                )
                                val botMsg = ChatMessage(role = ChatRole.ASSISTANT, modality = ChatModality.TEXT, text = reply)
                                withContext(Dispatchers.IO) { store.append(botMsg) }
                                messages = messages + botMsg
                                isThinking = false
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("↑", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceVariant)
                        .clickable(onClick = onStartVoiceTurn),
                    contentAlignment = Alignment.Center
                ) {
                    Text("🎙", fontSize = 15.sp)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(palette.accentContainer)
                        .border(1.dp, palette.accent.copy(alpha = 0.6f), CircleShape)
                        .clickable(onClick = onStartLiveVision),
                    contentAlignment = Alignment.Center
                ) {
                    Text("≋", color = palette.accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(msg: ChatMessage) {
    val palette = LocalJarvisPalette.current
    val isUser = msg.role == ChatRole.USER
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 290.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (isUser) palette.accentContainer else palette.surfaceVariant)
                .border(
                    1.dp,
                    if (isUser) palette.accent.copy(alpha = 0.45f) else palette.divider,
                    RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            msg.toolSummary?.let { summary ->
                Text(summary, color = palette.success, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Text(msg.text, color = palette.primary, fontSize = 13.sp)
            if (msg.modality != ChatModality.TEXT) {
                Text(msg.modality.name, color = palette.textMuted, fontSize = 9.sp)
            }
        }
    }
}

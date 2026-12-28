package com.jarvis.assistant.security.intel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.security.intel.CyberMentorEngine
import com.jarvis.assistant.security.intel.CyberNewsDao
import com.jarvis.assistant.security.intel.DailyCyberNewsEngine
import com.jarvis.assistant.ui.components.ambientScreenBackground
import com.jarvis.assistant.ui.components.premiumGlassCard
import com.jarvis.assistant.ui.theme.JarvisIcons
import com.jarvis.assistant.ui.theme.JarvisTypography
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Unified Glass HUD for Daily Threat Intel (6h cached) & Deep Cyber Mentor (Quick/Deep/Lab).
 */
@Composable
fun CyberIntelHubScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalJarvisPalette.current

    var tab by remember { mutableStateOf(0) } // 0 = Intel, 1 = Mentor
    var selectedCategory by remember { mutableStateOf("ALL") }
    var newsItems by remember {
        mutableStateOf(
            CyberNewsDao.getInstance(context).getAll("all", 15).ifEmpty {
                DailyCyberNewsEngine.curatedOfflineDefaults()
            }
        )
    }

    var selectedTopic by remember { mutableStateOf(CyberMentorEngine.quickTopics.first()) }
    var selectedDepth by remember { mutableStateOf(CyberMentorEngine.ExplainDepth.QUICK_VOICE) }

    val filteredNews = remember(newsItems, selectedCategory) {
        if (selectedCategory == "ALL") newsItems else newsItems.filter { it.category == selectedCategory }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .ambientScreenBackground(glowCenterYFraction = 0.14f, glowIntensity = 0.65f)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(onClick = onBack)) {
                Icon(JarvisIcons.Back, contentDescription = "Back", tint = palette.primary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text("Cyber Intel & Mentor", style = JarvisTypography.titleLarge.copy(fontWeight = FontWeight.Bold), color = palette.primary)
                    Text("6h cached threat briefings · offline mentor", style = JarvisTypography.bodySmall, color = palette.textMuted)
                }
            }
        }

        // Tabs
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            TabChip("Threat Intel", tab == 0, { tab = 0 }, Modifier.weight(1f))
            TabChip("Cyber Mentor", tab == 1, { tab = 1 }, Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (tab == 0) {
            val cats = listOf("ALL" to "All", "ZERO_DAY" to "Zero-Day", "ANDROID" to "Android", "INDIA_CERT" to "CERT-In")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                cats.forEach { (id, label) ->
                    FilterChipSmall(label, selectedCategory == id) { selectedCategory = id }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredNews, key = { it.id }) { item ->
                    val sevColor = when (item.severity) {
                        "CRITICAL" -> palette.error
                        "HIGH" -> palette.warning
                        else -> palette.cyan
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .premiumGlassCard(cornerRadius = 14.dp, accentHighlight = item.severity == "CRITICAL", accentColor = sevColor)
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${item.severity} · ${item.category}",
                                style = JarvisTypography.statusMono.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                color = sevColor
                            )
                            Text(
                                item.source,
                                style = JarvisTypography.bodySmall.copy(fontSize = 10.sp),
                                color = palette.textMuted,
                                maxLines = 1
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(item.title, style = JarvisTypography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = palette.primary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(item.shortSummary, style = JarvisTypography.bodySmall, color = palette.secondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Tip: ${item.whyItMatters}", style = JarvisTypography.bodySmall.copy(fontWeight = FontWeight.Medium), color = palette.success)
                    }
                }
                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CyberMentorEngine.quickTopics.forEach { topic ->
                        FilterChipSmall(topic, selectedTopic == topic) { selectedTopic = topic }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    CyberMentorEngine.ExplainDepth.values().forEach { d ->
                        TabChip(d.label, selectedDepth == d, { selectedDepth = d }, Modifier.weight(1f))
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .premiumGlassCard(cornerRadius = 16.dp, elevated = true, accentHighlight = true)
                        .padding(14.dp)
                ) {
                    Text(
                        "${selectedTopic.uppercase()} · ${selectedDepth.label.uppercase()}",
                        style = JarvisTypography.statusMono.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        color = palette.accent
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        CyberMentorEngine.explain(selectedTopic, selectedDepth),
                        style = JarvisTypography.bodyLight,
                        color = palette.primary
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun TabChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) palette.accentContainer else palette.surfaceVariant)
            .border(1.dp, if (selected) palette.accent.copy(alpha = 0.6f) else palette.divider, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = JarvisTypography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = if (selected) palette.accent else palette.secondary)
    }
}

@Composable
private fun FilterChipSmall(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) palette.accentContainer else palette.surfaceVariant)
            .border(1.dp, if (selected) palette.accent.copy(alpha = 0.6f) else palette.divider, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(label, style = JarvisTypography.labelMedium.copy(fontSize = 11.sp), color = if (selected) palette.accent else palette.secondary, maxLines = 1)
    }
}

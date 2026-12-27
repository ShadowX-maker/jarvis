package com.jarvis.assistant.core.governor.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jarvis.assistant.core.governor.registry.AdapterType
import com.jarvis.assistant.core.governor.registry.ApiProviderConfig
import com.jarvis.assistant.core.governor.registry.CostTier
import com.jarvis.assistant.core.governor.registry.ProviderCapability
import com.jarvis.assistant.core.governor.registry.ProviderHealthStatus
import com.jarvis.assistant.core.governor.registry.ProviderRegistry
import com.jarvis.assistant.core.governor.registry.ProviderUsageStats
import com.jarvis.assistant.ui.theme.LocalJarvisPalette

/**
 * Obsidian HUD Plug-and-Play API Cost & Token Governor Manager Card.
 * Displays ZERO-API/CACHED efficiency %, live usage bars across all registered APIs
 * (built-in + user-added NVIDIA/DeepSeek/OpenRouter/etc.), and "+ Add Custom API" dialog.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApiProviderManagerCard(modifier: Modifier = Modifier) {
    val palette = LocalJarvisPalette.current
    val context = LocalContext.current
    val registry = remember { ProviderRegistry.getInstance(context) }

    val providers by registry.providers.collectAsState()
    val usageMap by registry.usageStats.collectAsState()
    val efficiency by registry.efficiency.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceVariant)
            .border(1.dp, palette.divider, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Efficiency Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "SMART API GOVERNOR",
                    color = palette.cyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    "ZERO-API / CACHED: ${efficiency.zeroApiPct}%",
                    color = palette.primary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "${efficiency.callsSavedToday} calls saved today · T0:${efficiency.localTier0Calls} T1:${efficiency.cacheTier1Calls} T2:${efficiency.cloudTier2Calls}",
                    color = palette.secondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.accent)
                    .clickable { showAddDialog = true }
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Text("+ Add API", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Dynamic Provider List
        val nowMs = System.currentTimeMillis()
        providers.forEach { cfg ->
            val stats = usageMap[cfg.id] ?: ProviderUsageStats(cfg.id, "")
            val status = stats.healthStatus(cfg, nowMs)
            val hasKey = registry.keyVault.hasApiKey(cfg.apiKeyAlias)
            val progress = stats.quotaRatio(cfg.dailySoftLimitRequests).coerceIn(0f, 1f)
            val statusColor = when (status) {
                ProviderHealthStatus.ACTIVE -> if (hasKey) palette.success else palette.textMuted
                ProviderHealthStatus.WARN_80 -> palette.warning
                ProviderHealthStatus.COOLDOWN, ProviderHealthStatus.EXHAUSTED -> palette.accent
                ProviderHealthStatus.DISABLED -> palette.textMuted
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.background)
                    .border(1.dp, palette.divider, RoundedCornerShape(12.dp))
                    .padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Text(
                                cfg.displayName,
                                color = palette.primary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            MiniBadge(cfg.costTier.label, if (cfg.costTier == CostTier.FREE_CLOUD) palette.success else palette.warning)
                            MiniBadge(if (hasKey) status.label else "NO KEY", statusColor)
                        }
                        Text(
                            "${cfg.modelName} · ${stats.todayRequests}/${cfg.dailySoftLimitRequests} req",
                            color = palette.secondary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Switch(
                        checked = cfg.isEnabled,
                        onCheckedChange = { registry.toggleProvider(cfg.id, it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = palette.accent)
                    )
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = when {
                        progress >= 1f -> palette.accent
                        progress >= 0.8f -> palette.warning
                        else -> palette.success
                    },
                    trackColor = palette.surfaceElevated
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        cfg.capabilities.forEach { cap ->
                            MiniBadge(cap.name.replace("_", " "), palette.secondary)
                        }
                    }
                    if (!cfg.isBuiltIn) {
                        Text(
                            "Remove",
                            color = palette.accent,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.clickable { registry.removeProvider(cfg.id) }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddCustomProviderDialog(
            onDismiss = { showAddDialog = false },
            onSave = { config, apiKey ->
                registry.addOrUpdateProvider(config, apiKey)
                showAddDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddCustomProviderDialog(
    onDismiss: () -> Unit,
    onSave: (ApiProviderConfig, String) -> Unit
) {
    val palette = LocalJarvisPalette.current

    var displayName by remember { mutableStateOf("") }
    var adapterType by remember { mutableStateOf(AdapterType.OPENAI_COMPATIBLE) }
    var baseUrl by remember { mutableStateOf("https://integrate.api.nvidia.com") }
    var modelName by remember { mutableStateOf("meta/llama-3.1-8b-instruct") }
    var apiKey by remember { mutableStateOf("") }
    var costTier by remember { mutableStateOf(CostTier.FREE_CLOUD) }
    var softLimitText by remember { mutableStateOf("200") }
    val selectedCaps = remember {
        mutableStateListOf(ProviderCapability.FAST_JSON, ProviderCapability.GENERAL_CHAT)
    }
    var errorMsg by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(palette.surfaceVariant)
                .border(1.dp, palette.divider, RoundedCornerShape(18.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Add Custom API Provider", color = palette.primary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("Plug in NVIDIA NIM, DeepSeek, OpenRouter, Together, or any REST LLM.", color = palette.secondary, fontSize = 11.sp)

            // Quick Presets
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PresetChip("NVIDIA NIM") {
                    displayName = "NVIDIA NIM"
                    baseUrl = "https://integrate.api.nvidia.com"
                    modelName = "meta/llama-3.1-70b-instruct"
                    adapterType = AdapterType.OPENAI_COMPATIBLE
                }
                PresetChip("DeepSeek") {
                    displayName = "DeepSeek"
                    baseUrl = "https://api.deepseek.com"
                    modelName = "deepseek-chat"
                    adapterType = AdapterType.OPENAI_COMPATIBLE
                }
                PresetChip("OpenRouter") {
                    displayName = "OpenRouter"
                    baseUrl = "https://openrouter.ai/api"
                    modelName = "meta-llama/llama-3.1-8b-instruct:free"
                    adapterType = AdapterType.OPENAI_COMPATIBLE
                }
                PresetChip("Together AI") {
                    displayName = "Together AI"
                    baseUrl = "https://api.together.xyz"
                    modelName = "meta-llama/Meta-Llama-3.1-8B-Instruct-Turbo"
                    adapterType = AdapterType.OPENAI_COMPATIBLE
                }
            }

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("Display Name", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("Base URL (HTTPS)", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = modelName,
                onValueChange = { modelName = it },
                label = { Text("Model Name", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API Key (Stored AES-256 Encrypted)", fontSize = 12.sp) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = softLimitText,
                onValueChange = { if (it.all(Char::isDigit)) softLimitText = it },
                label = { Text("Daily Soft Limit (requests)", fontSize = 12.sp) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Adapter Type", color = palette.secondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AdapterType.entries.forEach { a ->
                    val on = adapterType == a
                    SelectableChip(a.label, on, palette.accent) { adapterType = a }
                }
            }

            Text("Cost Tier", color = palette.secondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CostTier.entries.filter { it != CostTier.LOCAL_FREE }.forEach { t ->
                    SelectableChip(t.label, costTier == t, palette.success) { costTier = t }
                }
            }

            Text("Capabilities", color = palette.secondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ProviderCapability.entries.forEach { cap ->
                    val on = selectedCaps.contains(cap)
                    SelectableChip(cap.name.replace("_", " "), on, palette.cyan) {
                        if (on && selectedCaps.size > 1) selectedCaps.remove(cap)
                        else if (!on) selectedCaps.add(cap)
                    }
                }
            }

            if (errorMsg.isNotBlank()) {
                Text(errorMsg, color = palette.accent, fontSize = 11.sp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text("Cancel", color = palette.primary)
                }
                Button(
                    onClick = {
                        if (displayName.isBlank() || !baseUrl.startsWith("https://") || modelName.isBlank() || apiKey.isBlank()) {
                            errorMsg = "Fill Name, HTTPS Base URL, Model, and API Key."
                            return@Button
                        }
                        val slug = displayName.trim().lowercase().replace(Regex("""[^a-z0-9]+"""), "_")
                        val cfg = ApiProviderConfig(
                            id = slug,
                            displayName = displayName.trim(),
                            adapterType = adapterType,
                            baseUrl = baseUrl.trim(),
                            modelName = modelName.trim(),
                            apiKeyAlias = "${slug}_api_key",
                            capabilities = selectedCaps.toSet(),
                            costTier = costTier,
                            priority = 40,
                            dailySoftLimitRequests = softLimitText.toIntOrNull()?.coerceIn(10, 100_000) ?: 200,
                            maxOutputTokens = 700,
                            isEnabled = true,
                            isBuiltIn = false
                        )
                        onSave(cfg, apiKey.trim())
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                ) {
                    Text("Save API", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun MiniBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    ) {
        Text(text, color = color, fontSize = 8.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun PresetChip(label: String, onClick: () -> Unit) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(palette.background)
            .border(1.dp, palette.divider, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(label, color = palette.primary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun SelectableChip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    val palette = LocalJarvisPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) color.copy(alpha = 0.22f) else palette.background)
            .border(1.dp, if (selected) color else palette.divider, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(label, color = if (selected) color else palette.secondary, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
    }
}

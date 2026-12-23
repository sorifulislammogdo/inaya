// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soriful.inaya.BuildConfig
import com.soriful.inaya.R
import com.soriful.inaya.config.RemoteConfigData
import com.soriful.inaya.data.AppSettings
import com.soriful.inaya.data.LLM_PRESETS
import com.soriful.inaya.data.ProviderKey
import com.soriful.inaya.data.LlmProvider
import com.soriful.inaya.data.VOICE_MODEL_PRESETS
import com.soriful.inaya.profiles.AppRule
import com.soriful.inaya.profiles.ContextProfile
import com.soriful.inaya.profiles.ForegroundAppTracker
import com.soriful.inaya.ui.theme.InayaBg
import com.soriful.inaya.ui.theme.InayaError
import com.soriful.inaya.ui.theme.InayaOnSurface
import com.soriful.inaya.ui.theme.InayaOnSurfaceDim
import com.soriful.inaya.ui.theme.InayaPeach
import com.soriful.inaya.ui.theme.InayaSage
import com.soriful.inaya.ui.theme.InayaSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onOpenMemories: () -> Unit,
    onOpenAutomation: () -> Unit = {},
    onOpenReadiness: () -> Unit = {},
    vm: SettingsViewModel = viewModel()
) {
    val settings by vm.settings.collectAsState()
    val keys by vm.keys.collectAsState()
    val keyPools by vm.keyPools.collectAsState()
    val modelLists by vm.modelLists.collectAsState()
    val routingTest by vm.routingTest.collectAsState()
    val voiceMessage by vm.voiceMessage.collectAsState()
    val voiceModels by vm.voiceModels.collectAsState()
    val elevenLabsPool by vm.elevenLabsPool.collectAsState()
    val groqSttModel by vm.groqSttModel.collectAsState()
    val showModels by vm.showModels.collectAsState()
    val modelsLoading by vm.modelsLoading.collectAsState()
    val storageMessage by vm.storageMessage.collectAsState()
    val busy by vm.busy.collectAsState()
    val memoryCount by vm.memoryCount.collectAsState()
    val messageCount by vm.messageCount.collectAsState()
    val appAwareEnabled by vm.appAwareEnabled.collectAsState()
    val defaultContextProfile by vm.defaultContextProfile.collectAsState()
    val appRules by vm.appRules.collectAsState()
    val foregroundPackage by ForegroundAppTracker.foregroundPackage.collectAsState()
    val remoteConfig by vm.remoteConfig.collectAsState()
    val remoteUrl by vm.remoteUrl.collectAsState()
    val remoteEnabled by vm.remoteEnabled.collectAsState()
    val remoteStatus by vm.remoteStatus.collectAsState()
    val remoteLoading by vm.remoteLoading.collectAsState()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.exportBackup(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importBackup(uri)
    }

    Scaffold(
        containerColor = InayaBg,
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = InayaBg,
                    titleContentColor = InayaOnSurface,
                    navigationIconContentColor = InayaOnSurface
                )
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            val tabs = listOf("LLM", "Voice", "Memory", "Avatar", "Automation", "About")
            ScrollableTabRow(
                selectedTabIndex = tab,
                containerColor = InayaBg,
                contentColor = InayaPeach,
                edgePadding = 8.dp
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        text = {
                            Text(
                                text = title,
                                fontWeight = if (tab == index) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (tab) {
                    0 -> LlmTab(
                        settings = settings,
                        keys = keys,
                        keyPools = keyPools,
                        modelLists = modelLists,
                        routingTest = routingTest,
                        vm = vm,
                        remoteConfig = remoteConfig,
                        remoteUrl = remoteUrl,
                        remoteEnabled = remoteEnabled,
                        remoteStatus = remoteStatus,
                        remoteLoading = remoteLoading
                    )
                    1 -> VoiceTab(settings, keys, elevenLabsPool, groqSttModel, voiceMessage, modelsLoading, vm)
                    2 -> MemoryTab(
                        memoryCount = memoryCount,
                        messageCount = messageCount,
                        busy = busy,
                        message = storageMessage,
                        onOpenMemories = onOpenMemories,
                        onExport = {
                            val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                            exportLauncher.launch("inaya-backup-$stamp.json")
                        },
                        onImport = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        onClearChat = { confirmClear = true }
                    )
                    3 -> AvatarTab(settings, vm)
                    4 -> AutomationTab(
                        onOpenAutomation = onOpenAutomation,
                        onOpenReadiness = onOpenReadiness,
                        appAwareEnabled = appAwareEnabled,
                        defaultProfileId = defaultContextProfile,
                        appRules = appRules,
                        foregroundPackage = foregroundPackage,
                        vm = vm
                    )
                    else -> AboutTab(
                        settings = settings,
                        keys = keys,
                        keyPools = keyPools,
                        elevenLabsPool = elevenLabsPool,
                        groqSttModel = groqSttModel
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showModels) {
        AlertDialog(
            onDismissRequest = vm::dismissModels,
            title = { Text("ElevenLabs models") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    voiceModels.forEach { model ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { vm.selectVoiceModel(model.id) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = settings.voiceModel == model.id, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(model.name, style = MaterialTheme.typography.bodyMedium, color = InayaOnSurface)
                                Text(model.id, style = MaterialTheme.typography.bodySmall, color = InayaOnSurfaceDim)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = vm::dismissModels) { Text("Close") }
            }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear chat history?") },
            text = { Text("This deletes all saved chat messages on this device. Your saved memories stay.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearChatHistory()
                    confirmClear = false
                }) { Text("Clear", color = InayaError) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}

// ---------------------------------------------------------------------------
// Tab 1: LLM keys & routing
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LlmTab(
    settings: com.soriful.inaya.data.AppSettings,
    keys: SettingsViewModel.Keys,
    keyPools: Map<com.soriful.inaya.data.LlmProvider, List<com.soriful.inaya.data.ProviderKey>>,
    modelLists: Map<com.soriful.inaya.data.LlmProvider, List<String>>,
    routingTest: SettingsViewModel.RoutingTest,
    vm: SettingsViewModel,
    remoteConfig: RemoteConfigData,
    remoteUrl: String,
    remoteEnabled: Boolean,
    remoteStatus: String,
    remoteLoading: Boolean
) {
    SectionCard("API keys", "Saved only on this device in encrypted storage. Multiple keys per provider are supported for failover.") {
        // Primary single-key fields kept for quick entry; they seed the key pool.
        SecretField("Google Gemini API key", keys.gemini, vm::onGeminiKey)
        SecretField("OpenRouter API key", keys.openrouter, vm::onOpenRouterKey)
        SecretField("Groq API key", keys.groq, vm::onGroqKey)
    }

    SectionCard("Key pools", "Add multiple keys per provider for automatic failover on 401/403/429/timeout. Toggle to enable or disable a key.") {
        LlmProvider.entries.forEach { provider ->
            Text(provider.label, color = InayaOnSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            val pool = keyPools[provider].orEmpty()
            pool.forEach { k ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(checked = k.enabled, onCheckedChange = { vm.toggleProviderKey(provider, k.id, it) })
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = maskKey(k.value),
                        color = InayaOnSurfaceDim,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { vm.removeProviderKey(provider, k.id) }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove key", tint = InayaError, modifier = Modifier.size(16.dp))
                    }
                }
            }
            var newKey by remember(provider) { mutableStateOf("") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newKey,
                    onValueChange = { newKey = it },
                    modifier = Modifier.weight(1f),
                    label = { Text("Add ${provider.label} key") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    visualTransformation = PasswordVisualTransformation()
                )
                Button(onClick = { vm.addProviderKey(provider, newKey); newKey = "" }, enabled = newKey.isNotBlank()) {
                    Text("Add")
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
        }
    }

    SectionCard("Routing", "Auto mode picks the best working provider and fails over on rate limits, timeouts or network errors.") {
        SwitchRow(
            title = "Manual override",
            subtitle = if (settings.manualRouting) "Inaya tries the selected provider first, then falls back to others." else "Auto mode is on.",
            checked = settings.manualRouting,
            onChange = vm::setManualRouting
        )
        if (settings.manualRouting) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LlmProvider.entries.forEach { provider ->
                    FilterChip(
                        selected = settings.manualProvider == provider.id,
                        onClick = { vm.setManualProvider(provider) },
                        label = { Text(provider.label) }
                    )
                }
            }
        }
    }

    LlmProvider.entries.forEach { provider ->
        SectionCard(provider.label, "Type any model ID. Presets are only shortcuts, so new models always work.") {
            OutlinedTextField(
                value = settings.modelFor(provider),
                onValueChange = { vm.setModel(provider, it) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Model ID") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
            )
            val savedModels = modelLists[provider].orEmpty()
            if (savedModels.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    savedModels.forEach { m ->
                        FilterChip(
                            selected = settings.modelFor(provider) == m,
                            onClick = { vm.setModel(provider, m) },
                            label = { Text(m, fontSize = 11.sp) },
                            trailingIcon = {
                                IconButton(onClick = { vm.removeProviderModel(provider, m) }, modifier = Modifier.size(16.dp)) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove model", modifier = Modifier.size(12.dp))
                                }
                            }
                        )
                    }
                }
            }
            val remoteModels = if (remoteEnabled) remoteConfig.models[provider].orEmpty() else emptyList()
            if (remoteModels.isNotEmpty()) {
                Text("Remote models", color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    remoteModels.forEach { m ->
                        FilterChip(
                            selected = settings.modelFor(provider) == m,
                            onClick = { vm.setModel(provider, m) },
                            label = { Text(m, fontSize = 11.sp) }
                        )
                    }
                }
            }
            var newModel by remember(provider) { mutableStateOf("") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newModel,
                    onValueChange = { newModel = it },
                    modifier = Modifier.weight(1f),
                    label = { Text("Add model ID") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                Button(onClick = { vm.addProviderModel(provider, newModel); newModel = "" }, enabled = newModel.isNotBlank()) {
                    Text("Add")
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LLM_PRESETS.filter { it.provider == provider }.forEach { preset ->
                    FilterChip(
                        selected = settings.modelFor(provider) == preset.model,
                        onClick = { vm.setModel(provider, preset.model) },
                        label = { Text(preset.label) }
                    )
                }
            }
        }
    }

    SectionCard("Connection test", "Sends a tiny prompt to each configured provider and remembers the first one that answers.") {
        Button(
            onClick = vm::testAndAutoSelect,
            enabled = routingTest !is SettingsViewModel.RoutingTest.Running,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            if (routingTest is SettingsViewModel.RoutingTest.Running) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF2B1606))
                Spacer(Modifier.width(8.dp))
                Text("Testing…")
            } else {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Test & Auto-Select")
            }
        }
        when (val r = routingTest) {
            is SettingsViewModel.RoutingTest.Done -> {
                val ok = r.outcome.picked != null
                Text(
                    text = r.outcome.message,
                    color = if (ok) InayaSage else InayaError,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                r.outcome.attempts.forEach { attempt ->
                    Text(
                        text = (if (attempt.ok) "✓ " else "✗ ") + "${attempt.provider} · ${attempt.model} — ${attempt.message} (${attempt.latencyMs} ms)",
                        color = InayaOnSurfaceDim,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            else -> Unit
        }
    }

    SectionCard(
        "Remote config (optional)",
        "Load model lists, prompt profiles and quota thresholds from a JSON URL without rebuilding the APK. The file must not contain API keys or other secrets."
    ) {
        SwitchRow(
            title = "Use remote config",
            subtitle = if (remoteEnabled) "On. Remote models, prompt profiles and quota thresholds apply. Local presets still work." else "Off. Local model presets and quota defaults apply.",
            checked = remoteEnabled,
            onChange = vm::setRemoteEnabled
        )
        OutlinedTextField(
            value = remoteUrl,
            onValueChange = vm::setRemoteUrl,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Config URL (https://…)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        OutlinedButton(
            onClick = vm::fetchRemoteConfig,
            enabled = !remoteLoading && remoteEnabled && remoteUrl.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            if (remoteLoading) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = InayaPeach)
                Spacer(Modifier.width(8.dp))
                Text("Fetching…")
            } else {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Fetch now")
            }
        }
        Text(remoteStatus, color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
        if (remoteEnabled) {
            val profiles = remoteConfig.promptProfiles
            if (profiles.isNotEmpty()) {
                Text("Prompt profile", color = InayaOnSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.promptProfileId.isBlank() || profiles.none { it.id == settings.promptProfileId },
                        onClick = { vm.setPromptProfile("") },
                        label = { Text("Default") }
                    )
                    profiles.forEach { p ->
                        FilterChip(
                            selected = settings.promptProfileId == p.id,
                            onClick = { vm.setPromptProfile(p.id) },
                            label = { Text(p.label) }
                        )
                    }
                }
                Text(
                    "A prompt profile adds optional instructions and a reply language preference to the system prompt.",
                    color = InayaOnSurfaceDim,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(
                "Quota thresholds: ElevenLabs ${remoteConfig.quota.elevenLabsMonthlyChars} chars/month · proactive reserve ${remoteConfig.quota.elevenLabsReserve} chars",
                color = InayaOnSurfaceDim,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Text(
            "JSON example: {\"version\":1,\"models\":{\"gemini\":[\"gemini-2.5-pro\"]},\"promptProfiles\":[{\"id\":\"concise\",\"label\":\"Concise\",\"instructions\":\"Keep replies short.\",\"replyLanguage\":\"Bangla\"}],\"quota\":{\"elevenLabsMonthlyChars\":12000,\"elevenLabsReserve\":400}}\n" +
                "Use a public HTTPS URL. Do not put keys or tokens in the URL.",
            color = InayaOnSurfaceDim,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

// ---------------------------------------------------------------------------
// Tab 2: Voice / TTS
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceTab(
    settings: com.soriful.inaya.data.AppSettings,
    keys: SettingsViewModel.Keys,
    elevenLabsPool: List<com.soriful.inaya.data.ProviderKey>,
    groqSttModel: String,
    voiceMessage: String?,
    modelsLoading: Boolean,
    vm: SettingsViewModel
) {
    SectionCard("ElevenLabs voice", "Add your own xi-api-key, a Bengali voice ID and a model ID. Any future model ID can be typed in.") {
        SecretField("ElevenLabs xi-api-key", keys.elevenlabs, vm::onElevenLabsKey)
        // Additional ElevenLabs keys for failover
        elevenLabsPool.forEach { k ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = k.enabled, onCheckedChange = { vm.toggleElevenLabsKey(k.id, it) })
                Spacer(Modifier.width(8.dp))
                Text(maskKey(k.value), color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.removeElevenLabsKey(k.id) }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Remove key", tint = InayaError, modifier = Modifier.size(16.dp))
                }
            }
        }
        var newElKey by remember { mutableStateOf("") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = newElKey,
                onValueChange = { newElKey = it },
                modifier = Modifier.weight(1f),
                label = { Text("Add ElevenLabs key") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                visualTransformation = PasswordVisualTransformation()
            )
            Button(onClick = { vm.addElevenLabsKey(newElKey); newElKey = "" }, enabled = newElKey.isNotBlank()) {
                Text("Add")
            }
        }
        OutlinedTextField(
            value = settings.voiceId,
            onValueChange = vm::setVoiceId,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Voice ID (e.g. a Bengali voice)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
        )
        OutlinedTextField(
            value = settings.voiceModel,
            onValueChange = vm::setVoiceModel,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Model ID") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii)
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VOICE_MODEL_PRESETS.forEach { preset ->
                FilterChip(
                    selected = settings.voiceModel.trim() == preset,
                    onClick = { vm.setVoiceModel(preset) },
                    label = { Text(preset, fontSize = 12.sp) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = vm::fetchModels,
                enabled = !modelsLoading,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (modelsLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text(if (modelsLoading) "Fetching…" else "Fetch Models", fontSize = 13.sp)
            }
            OutlinedButton(
                onClick = vm::testVoice,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Test voice", fontSize = 13.sp)
            }
        }
        if (!voiceMessage.isNullOrBlank()) {
            Text(voiceMessage, color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
        }
    }

    SectionCard("Groq speech-to-text", "Groq Whisper is used as primary STT when a Groq key is configured; otherwise the device recognizer is used.") {
        OutlinedTextField(
            value = groqSttModel,
            onValueChange = vm::setGroqSttModel,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Whisper model ID") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp)
        )
    }

    SectionCard("Playback options", "Voice never blocks the chat. If one engine fails, Inaya keeps talking.") {
        SwitchRow(
            title = "Emotion / delivery tags",
            subtitle = "Send tags like [confident] or [softly] to ElevenLabs. If the model rejects them, Inaya retries once with plain text and then falls back.",
            checked = settings.useEmotionTags,
            onChange = vm::setUseEmotionTags
        )
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        SwitchRow(
            title = "Local TTS fallback",
            subtitle = "When ElevenLabs quota ends, the key is missing or the network fails, use Android local TTS (Bangla / English).",
            checked = settings.localTtsFallback,
            onChange = vm::setLocalTtsFallback
        )
    }

    SectionCard(
        "Proactive conversation",
        "Inaya can greet you when the app opens and ask a short follow-up after a quiet pause. Limited to 4 messages per app session with a 30s cooldown and a 4-hour app-open greeting cooldown."
    ) {
        SwitchRow(
            title = "Proactive speech",
            subtitle = if (settings.proactiveEnabled) "On" else "Off",
            checked = settings.proactiveEnabled,
            onChange = vm::setProactiveEnabled
        )
        Text(
            text = "Idle follow-up delay",
            color = InayaOnSurface,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !settings.proactiveEnabled,
                onClick = { vm.setProactiveEnabled(false) },
                label = { Text("Off") }
            )
            listOf(45 to "45s", 120 to "2m", 300 to "5m").forEach { (seconds, label) ->
                FilterChip(
                    selected = settings.proactiveEnabled && settings.proactiveIdleSeconds == seconds,
                    onClick = {
                        vm.setProactiveIdleSeconds(seconds)
                        vm.setProactiveEnabled(true)
                    },
                    label = { Text(label) }
                )
            }
        }
        Text(
            text = "Proactive messages never interrupt recording, transcription or a reply. When muted or when the ElevenLabs quota is low, they stay text-only or use local TTS.",
            color = InayaOnSurfaceDim,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

// ---------------------------------------------------------------------------
// Tab 3: Memory & storage
// ---------------------------------------------------------------------------
@Composable
private fun MemoryTab(
    memoryCount: Int,
    messageCount: Int,
    busy: Boolean,
    message: String?,
    onOpenMemories: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onClearChat: () -> Unit
) {
    SectionCard("Local memory", "Chats and memories live only in the on-device database. Nothing is stored in the cloud. Facts about language, preferences and routines are saved automatically. Open Memory Manager to view, pin, edit or delete any memory.") {
        Text(
            text = "$memoryCount saved memories · $messageCount chat messages",
            color = InayaOnSurface,
            style = MaterialTheme.typography.bodyMedium
        )
        Button(onClick = onOpenMemories, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Icon(Icons.Rounded.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Open Memory Manager")
        }
    }

    SectionCard("Backup", "Export or import memories and chat history as a local JSON file.") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onExport, enabled = !busy, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                Text("Export JSON")
            }
            OutlinedButton(onClick = onImport, enabled = !busy, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) {
                Text("Import JSON")
            }
        }
        OutlinedButton(
            onClick = onClearChat,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = InayaError)
        ) {
            Text("Clear chat history")
        }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = InayaPeach)
                Spacer(Modifier.width(8.dp))
                Text("Working…", color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (!message.isNullOrBlank()) {
            Text(message, color = InayaSage, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ---------------------------------------------------------------------------
// Tab 4: Avatar & motion
// ---------------------------------------------------------------------------
@Composable
private fun AvatarTab(settings: com.soriful.inaya.data.AppSettings, vm: SettingsViewModel) {
    SectionCard("Avatar & motion", "Tune the live avatar. Lower values give smoother animation on slower phones.") {
        SliderRow(
            title = "Animation intensity",
            value = settings.animationIntensity,
            valueText = String.format(Locale.US, "%.2f×", settings.animationIntensity),
            range = 0f..1.5f,
            onChange = vm::setAnimationIntensity
        )
        SliderRow(
            title = "Lip-sync sensitivity",
            value = settings.lipSyncSensitivity,
            valueText = String.format(Locale.US, "%.2f×", settings.lipSyncSensitivity),
            range = 0.3f..2.2f,
            onChange = vm::setLipSyncSensitivity
        )
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        SwitchRow(
            title = "Idle sway",
            subtitle = "Gentle breathing, head tilt/nods, micro-framing sway and hair movement while Inaya is quiet.",
            checked = settings.idleSway,
            onChange = vm::setIdleSway
        )
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        SwitchRow(
            title = "Low-motion / battery saver",
            subtitle = "Caps animation to 20 fps, softens motion, and uses a simpler background. Good for low-end or battery-saver phones.",
            checked = settings.lowMotion,
            onChange = vm::setLowMotion
        )
    }

    SectionCard("Rig details", null) {
        Text(
            text = "Motion is code-driven: smooth value interpolation of SVG layers for blinking, lip-sync, breathing, hair sway, head tilt and hand gestures. No frame swapping. If the SVG asset is a plain image wrapper, the rig automatically falls back to gentle image motion.",
            color = InayaOnSurfaceDim,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

// ---------------------------------------------------------------------------
// Tab 5: Automation & awareness
// ---------------------------------------------------------------------------
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AutomationTab(
    onOpenAutomation: () -> Unit,
    onOpenReadiness: () -> Unit,
    appAwareEnabled: Boolean,
    defaultProfileId: String,
    appRules: List<AppRule>,
    foregroundPackage: String?,
    vm: SettingsViewModel
) {
    val context = LocalContext.current
    var showAddRule by remember { mutableStateOf(false) }
    SectionCard(
        "Automation & awareness",
        "Opt-in tools that let Inaya look at the screen when you ask, run safe UI actions, and fire saved tasks at a set time."
    ) {
        Text(
            text = "Screen awareness uses Android screen capture only after you grant consent. While active, a notification and a floating indicator show capture status, and you can stop it at any time. The action engine has a multi-step task planner with a dry-run preview, and it and scheduled tasks respect a kill switch, dry-run mode and explicit confirmation for destructive steps. Notification & clipboard intelligence is opt-in: it offers summarize, translate, draft reply and link check for allowed notifications and copied text, and always blocks OTPs, passwords, banking/payment content and sensitive notifications.",
            color = InayaOnSurfaceDim,
            style = MaterialTheme.typography.bodySmall
        )
        Button(onClick = onOpenAutomation, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Text("Open Automation & Tasks")
        }
        OutlinedButton(onClick = onOpenReadiness, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Text("Permission & OEM Readiness")
        }
    }

    SectionCard(
        "App-aware profiles",
        "When the Accessibility service is on, Inaya reads the foreground app package and switches context profiles. Unknown apps and Inaya itself use the safe default profile."
    ) {
        SwitchRow(
            title = "App-aware profiles",
            subtitle = if (appAwareEnabled) "On" else "Off. The default profile always applies.",
            checked = appAwareEnabled,
            onChange = vm::setAppAwareEnabled
        )
        Text(
            text = "Default profile (safe fallback)",
            color = InayaOnSurface,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ContextProfile.entries.forEach { profile ->
                FilterChip(
                    selected = defaultProfileId == profile.id,
                    onClick = { vm.setDefaultContextProfile(profile.id) },
                    label = { Text(profile.label) }
                )
            }
        }
        Text(
            text = ContextProfile.fromId(defaultProfileId).description,
            color = InayaOnSurfaceDim,
            style = MaterialTheme.typography.bodySmall
        )
        val fgLabel = foregroundPackage?.let { pkg ->
            runCatching {
                context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
        }
        val effective = resolveContextProfile(appAwareEnabled, defaultProfileId, appRules, foregroundPackage)
        Text(
            text = if (foregroundPackage == null) {
                "Detected app: none (Accessibility off or no app reported). Effective profile: ${effective.label}"
            } else {
                "Detected app: $fgLabel ($foregroundPackage). Effective profile: ${effective.label}"
            },
            color = InayaOnSurfaceDim,
            style = MaterialTheme.typography.bodySmall
        )
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        Text(
            text = "Per-app rules",
            color = InayaOnSurface,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        if (appRules.isEmpty()) {
            Text(
                text = "No per-app rules yet. Add a package name or app name, pick a profile, then use its toggle.",
                color = InayaOnSurfaceDim,
                style = MaterialTheme.typography.bodySmall
            )
        }
        appRules.forEach { rule ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = { vm.setAppRuleEnabled(rule.packageName, it) }
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(rule.label, color = InayaOnSurface, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${rule.packageName} · ${ContextProfile.fromId(rule.profileId).label}",
                        color = InayaOnSurfaceDim,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                IconButton(onClick = { vm.removeAppRule(rule.packageName) }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Remove app rule", tint = InayaError, modifier = Modifier.size(16.dp))
                }
            }
        }
        OutlinedButton(
            onClick = { showAddRule = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) { Text("Add app rule") }
    }

    if (showAddRule) {
        AddAppRuleDialog(
            onDismiss = { showAddRule = false },
            onSave = { pkg, label, profileId ->
                if (pkg.isBlank()) false else {
                    vm.addAppRule(pkg, label, profileId)
                    true
                }
            }
        )
    }
}

private fun resolveContextProfile(
    enabled: Boolean,
    defaultProfileId: String,
    rules: List<AppRule>,
    foregroundPackage: String?
): ContextProfile {
    if (!enabled) return ContextProfile.DEFAULT
    if (!foregroundPackage.isNullOrBlank()) {
        val rule = rules.firstOrNull {
            it.packageName.equals(foregroundPackage, ignoreCase = true) && it.enabled
        }
        if (rule != null) return ContextProfile.fromId(rule.profileId)
    }
    return ContextProfile.fromId(defaultProfileId)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddAppRuleDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Boolean
) {
    var pkg by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var profileId by remember { mutableStateOf(ContextProfile.DEFAULT.id) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add app rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = pkg,
                    onValueChange = { pkg = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Package name (e.g. com.android.chrome)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Display name (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
                Text("Profile", color = InayaOnSurface, style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ContextProfile.entries.forEach { profile ->
                        FilterChip(
                            selected = profileId == profile.id,
                            onClick = { profileId = profile.id },
                            label = { Text(profile.label) }
                        )
                    }
                }
                Text(
                    ContextProfile.fromId(profileId).description,
                    color = InayaOnSurfaceDim,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (onSave(pkg, label, profileId)) onDismiss()
            }, enabled = pkg.isNotBlank()) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

// ---------------------------------------------------------------------------
// Tab 6: About
// ---------------------------------------------------------------------------
@Composable
private fun AboutTab(
    settings: AppSettings,
    keys: SettingsViewModel.Keys,
    keyPools: Map<LlmProvider, List<ProviderKey>>,
    elevenLabsPool: List<ProviderKey>,
    groqSttModel: String
) {
    val versionName = BuildConfig.VERSION_NAME
    val versionCode = BuildConfig.VERSION_CODE
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_inaya_logo),
            contentDescription = "Inaya logo",
            modifier = Modifier.size(96.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text("Inaya", style = MaterialTheme.typography.headlineMedium, color = InayaOnSurface)
        Text(
            "Version $versionName (build $versionCode)",
            style = MaterialTheme.typography.bodyMedium,
            color = InayaOnSurfaceDim
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Created by Soriful Islam Mogdo · Mogdo Studio",
            style = MaterialTheme.typography.bodyMedium,
            color = InayaPeach,
            textAlign = TextAlign.Center
        )
    }

    val llmCapabilities = buildLlmCapabilitySummary(settings, keys, keyPools)
    val sttCapability = buildSttCapabilitySummary(keys, keyPools, groqSttModel)
    val ttsCapability = buildTtsCapabilitySummary(settings, keys, elevenLabsPool)

    SectionCard("Active capabilities", "Read from this build and your saved settings.") {
        CapabilityRow("Chat (LLM)", llmCapabilities)
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
        CapabilityRow("Speech-to-text (STT)", sttCapability)
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
        CapabilityRow("Text-to-speech (TTS)", ttsCapability)
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
        CapabilityRow(
            "Proactive conversation",
            if (settings.proactiveEnabled) {
                "On · app-open greeting + idle follow-up after ${proactiveIntervalLabel(settings.proactiveIdleSeconds)} · cap 4 per session, 30s cooldown"
            } else {
                "Off"
            }
        )
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
        CapabilityRow(
            "Avatar motion",
            "Intensity ${String.format(Locale.US, "%.2f", settings.animationIntensity)}× · lip-sync ${String.format(Locale.US, "%.2f", settings.lipSyncSensitivity)}× · idle sway ${if (settings.idleSway) "on" else "off"} · low-motion ${if (settings.lowMotion) "on (≤20 fps)" else "off"}"
        )
        HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
        CapabilityRow(
            "Voice messages",
            "Record, pause/resume, then tap Send to transcribe and send. Cancel discards the recording. No auto-stop on silence."
        )
    }

    SectionCard("Features in this build", null) {
        Text(
            "• App-aware context profiles: foreground app detection, safe default profile, per-app toggles, summary/translation bias and proactive suppression\n" +
            "• Proactive conversation: app-open greeting and idle follow-ups with session cap, cooldown, mute and quota guards\n" +
            "• Push-to-record voice messages with timer, pause/resume, Send and Cancel\n" +
            "• Groq Whisper STT with multi-key rotation; Google device recognizer fallback\n" +
            "• Multi-provider chat routing: Gemini, OpenRouter, Groq, with multi-key and multi-model failover\n" +
            "• ElevenLabs TTS with 10,000 chars/month quota guard, per-key failover and local TTS fallback\n" +
            "• Live avatar: breathing, head tilt/nods, micro-framing sway, mirrored dual-arm/hand speech gestures, playback-gated lip-sync and jaw motion\n" +
            "• Low-motion / battery saver avatar mode (20 fps cap, softer motion, simpler background)\n" +
            "• Local Room memory, memory manager and JSON backup/restore\n" +
            "• Opt-in screen awareness (MediaProjection with floating indicator and Stop)\n" +
            "• Safe accessibility action runner with kill switch and dry-run/confirmation guardrails\n" +
            "• Multi-step task planner with dry-run preview, retry caps, timeouts and loop abort\n" +
            "• Opt-in notification & clipboard quick actions (summarize, translate, draft reply, link check) with strict OTP/password/banking blocking and per-source allow/block\n" +
            "• Structured memory: language, preferences and routines; pin, edit or delete any memory in Memory Manager\n" +
            "• Optional remote JSON config for model lists, prompt profiles and quota thresholds (no secrets allowed)\n" +
            "• Scheduled tasks with target app launch and clear locked/blocked status logs\n" +
            "• Permission & OEM readiness screen\n" +
            "• Voice barge-in: active speech stops at once when you start recording or speaking\n" +
            "• Avatar moods: idle, thinking, warning and confirm posture mapped to app state without changing lip-sync or dual-hand symmetry\n" +
            "• Action & API Failure Timeline: last screen state, selector misses and 429/timeout errors with provider, model and masked key hint\n" +
            "• Thermal governor: lowers avatar FPS, pauses background check-ins and slows screen capture on low battery or high heat\n" +
            "• Chat UI: auto-scroll lock, scrolling viewport, sender/assistant bubbles, status/provider header " +
            "• Composer guards: live character counter, Send disabled while busy or over limit, retry on failed send, copy reply, clear draft\n" +
            "• Attachment picker: system file picker for small plain-text files with clear cancel/unsupported messages and focus return\n" +
            "• Plain-language quota/rate-limit banners with manual Retry\n" +
            "• Encrypted on-device API key storage (EncryptedSharedPreferences)",
            color = InayaOnSurfaceDim,
            style = MaterialTheme.typography.bodySmall
        )
    }

    SectionCard("Build metadata", null) {
        Text(
            "Package: ${BuildConfig.APPLICATION_ID}\n" +
            "Version: $versionName (versionCode $versionCode)\n" +
            "Build type: ${if (BuildConfig.DEBUG) "debug" else "release"}\n" +
            "Avatar asset: assets/avatar/inaya_avatar.svg",
            color = InayaOnSurfaceDim,
            style = MaterialTheme.typography.bodySmall
        )
    }

    SectionCard("Copyright & license", null) {
        Text(
            "Copyright © 2026 Soriful Islam Mogdo (Mogdo Studio).\nLicensed under the Apache License, Version 2.0. You may use, modify and share this app under the terms of that license.",
            color = InayaOnSurfaceDim,
            style = MaterialTheme.typography.bodySmall
        )
    }

    SectionCard("Privacy", null) {
        Text(
            "Inaya is bring-your-own-key (BYOK). API keys are stored only on this device in encrypted storage. Chats, memories and settings stay in the local database. Data leaves the device only when Inaya calls the AI provider you configured, when optional remote config fetches the HTTPS URL you enter, or when you export a backup yourself. Remote config never accepts or logs secrets. Inaya does not capture your screen or control other apps.",
            color = InayaOnSurfaceDim,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun CapabilityRow(title: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(title, color = InayaOnSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(value, color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
    }
}

private fun keyCount(
    provider: LlmProvider,
    keys: SettingsViewModel.Keys,
    keyPools: Map<LlmProvider, List<ProviderKey>>
): Int {
    val poolCount = keyPools[provider].orEmpty().count { it.enabled }
    val legacyPresent = when (provider) {
        LlmProvider.GEMINI -> keys.gemini.isNotBlank()
        LlmProvider.OPENROUTER -> keys.openrouter.isNotBlank()
        LlmProvider.GROQ -> keys.groq.isNotBlank()
    }
    return maxOf(poolCount, if (legacyPresent) 1 else 0)
}

private fun proactiveIntervalLabel(seconds: Int): String = when (seconds) {
    45 -> "45s"
    120 -> "2m"
    300 -> "5m"
    else -> "${seconds}s"
}

private fun buildLlmCapabilitySummary(
    settings: AppSettings,
    keys: SettingsViewModel.Keys,
    keyPools: Map<LlmProvider, List<ProviderKey>>
): String {
    val configured = LlmProvider.entries.mapNotNull { provider ->
        val count = keyCount(provider, keys, keyPools)
        if (count > 0) "${provider.label} (${if (count == 1) "1 key" else "$count keys"}, ${settings.modelFor(provider)})" else null
    }
    val routing = if (settings.manualRouting) {
        "Manual first: ${LlmProvider.fromId(settings.manualProvider).label}, then fallback"
    } else {
        "Auto routing with failover"
    }
    return if (configured.isEmpty()) {
        "No LLM key added yet · $routing"
    } else {
        configured.joinToString("\n") + "\n" + routing
    }
}

private fun buildSttCapabilitySummary(
    keys: SettingsViewModel.Keys,
    keyPools: Map<LlmProvider, List<ProviderKey>>,
    groqSttModel: String
): String {
    val groqKeys = keyCount(LlmProvider.GROQ, keys, keyPools)
    val model = groqSttModel.trim().ifEmpty { "whisper-large-v3" }
    return if (groqKeys > 0) {
        "Primary: Groq Whisper ($model) with ${if (groqKeys == 1) "1 key" else "$groqKeys keys"} rotation\nFallback: Google device speech recognizer"
    } else {
        "Primary: Google device speech recognizer\nAdd a Groq key to use Groq Whisper first"
    }
}

private fun buildTtsCapabilitySummary(
    settings: AppSettings,
    keys: SettingsViewModel.Keys,
    elevenLabsPool: List<ProviderKey>
): String {
    val poolCount = elevenLabsPool.count { it.enabled }
    val elCount = maxOf(poolCount, if (keys.elevenlabs.isNotBlank()) 1 else 0)
    val model = settings.voiceModel.trim().ifEmpty { "eleven_v4" }
    val eleven = if (elCount > 0) {
        "ElevenLabs: ${if (elCount == 1) "1 key" else "$elCount keys"}, model $model, voice ID ${if (settings.voiceId.isBlank()) "not set" else "set"}"
    } else {
        "ElevenLabs: no key added yet"
    }
    return "$eleven\nLocal TTS fallback: ${if (settings.localTtsFallback) "on" else "off"}"
}

// ---------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------
@Composable
private fun SectionCard(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = InayaSurface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.07f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = InayaOnSurface)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = InayaOnSurfaceDim)
            }
            content()
        }
    }
}

@Composable
private fun SecretField(label: String, value: String, onChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "Hide key" else "Show key"
                )
            }
        }
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = InayaOnSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(subtitle, color = InayaOnSurfaceDim, style = MaterialTheme.typography.bodySmall)
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SliderRow(
    title: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    var local by remember(value) { mutableFloatStateOf(value.coerceIn(range.start, range.endInclusive)) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = InayaOnSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(valueText, color = InayaPeach, style = MaterialTheme.typography.labelLarge)
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onChange(local) },
            valueRange = range
        )
    }
}

private fun maskKey(key: String): String {
    val t = key.trim()
    if (t.length <= 4) return "••••"
    return "••••" + t.takeLast(4)
}

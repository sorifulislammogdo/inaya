// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.soriful.inaya.InayaApp
import com.soriful.inaya.config.RemoteConfigData
import com.soriful.inaya.data.SettingsRepository
import com.soriful.inaya.data.LlmProvider
import com.soriful.inaya.data.ProviderKey
import com.soriful.inaya.llm.LlmEngine
import com.soriful.inaya.profiles.AppRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as InayaApp).container
    private val repo: SettingsRepository = container.settingsRepository

    val settings: StateFlow<com.soriful.inaya.data.AppSettings> = repo.settings

    val memoryCount: StateFlow<Int> = container.memoryRepository.memoryCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val messageCount: StateFlow<Int> = container.chatRepository.messageCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    data class Keys(val gemini: String = "", val openrouter: String = "", val groq: String = "", val elevenlabs: String = "")

    private val _keys = MutableStateFlow(loadKeys())
    val keys: StateFlow<Keys> = _keys.asStateFlow()

    private val _keyPools = MutableStateFlow(loadKeyPools())
    val keyPools: StateFlow<Map<LlmProvider, List<ProviderKey>>> = _keyPools.asStateFlow()

    private val _modelLists = MutableStateFlow(loadModelLists())
    val modelLists: StateFlow<Map<LlmProvider, List<String>>> = _modelLists.asStateFlow()

    private val _elevenLabsPool = MutableStateFlow(repo.elevenLabsKeyPool())
    val elevenLabsPool: StateFlow<List<ProviderKey>> = _elevenLabsPool.asStateFlow()

    private val _groqSttModel = MutableStateFlow(repo.groqSttModel())
    val groqSttModel: StateFlow<String> = _groqSttModel.asStateFlow()

    private val remote = container.remoteConfig
    val remoteConfig: StateFlow<RemoteConfigData> = remote.config
    val remoteUrl: StateFlow<String> = remote.url
    val remoteEnabled: StateFlow<Boolean> = remote.enabled
    val remoteStatus: StateFlow<String> = remote.status
    val remoteLoading: StateFlow<Boolean> = remote.loading

    private val saveJobs = HashMap<String, Job>()

    init {
        viewModelScope.launch {
            runCatching { remote.fetchIfStale() }
        }
    }

    sealed class RoutingTest {
        data object Idle : RoutingTest()
        data object Running : RoutingTest()
        data class Done(val outcome: LlmEngine.TestOutcome) : RoutingTest()
    }

    private val _routingTest = MutableStateFlow<RoutingTest>(RoutingTest.Idle)
    val routingTest: StateFlow<RoutingTest> = _routingTest.asStateFlow()

    data class VoiceModel(val id: String, val name: String)

    private val _voiceModels = MutableStateFlow<List<VoiceModel>>(emptyList())
    val voiceModels: StateFlow<List<VoiceModel>> = _voiceModels.asStateFlow()
    private val _showModels = MutableStateFlow(false)
    val showModels: StateFlow<Boolean> = _showModels.asStateFlow()
    private val _voiceMessage = MutableStateFlow<String?>(null)
    val voiceMessage: StateFlow<String?> = _voiceMessage.asStateFlow()
    private val _modelsLoading = MutableStateFlow(false)
    val modelsLoading: StateFlow<Boolean> = _modelsLoading.asStateFlow()

    private val _storageMessage = MutableStateFlow<String?>(null)
    val storageMessage: StateFlow<String?> = _storageMessage.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private fun loadKeys(): Keys = Keys(
        gemini = repo.getSecret(SettingsRepository.KEY_GEMINI),
        openrouter = repo.getSecret(SettingsRepository.KEY_OPENROUTER),
        groq = repo.getSecret(SettingsRepository.KEY_GROQ),
        elevenlabs = repo.getSecret(SettingsRepository.KEY_ELEVENLABS)
    )

    private fun loadKeyPools(): Map<LlmProvider, List<ProviderKey>> {
        return LlmProvider.entries.associateWith { repo.apiKeyPool(it) }
    }

    private fun loadModelLists(): Map<LlmProvider, List<String>> {
        return LlmProvider.entries.associateWith { repo.modelList(it) }
    }

    // ----- Keys (debounced encrypted save) -----
    fun onGeminiKey(value: String) = updateKey(SettingsRepository.KEY_GEMINI, value, _keys.value.copy(gemini = value))
    fun onOpenRouterKey(value: String) = updateKey(SettingsRepository.KEY_OPENROUTER, value, _keys.value.copy(openrouter = value))
    fun onGroqKey(value: String) = updateKey(SettingsRepository.KEY_GROQ, value, _keys.value.copy(groq = value))
    fun onElevenLabsKey(value: String) = updateKey(SettingsRepository.KEY_ELEVENLABS, value, _keys.value.copy(elevenlabs = value))

    // ----- Multi-key pool management -----
    fun addProviderKey(provider: LlmProvider, value: String) {
        val v = value.trim()
        if (v.isEmpty()) return
        val current = _keyPools.value[provider].orEmpty()
        val updated = current + ProviderKey(id = java.util.UUID.randomUUID().toString(), value = v, enabled = true)
        _keyPools.value = _keyPools.value + (provider to updated)
        persistKeyPool(provider, updated)
    }

    fun removeProviderKey(provider: LlmProvider, id: String) {
        val updated = _keyPools.value[provider].orEmpty().filter { it.id != id }
        _keyPools.value = _keyPools.value + (provider to updated)
        persistKeyPool(provider, updated)
    }

    fun toggleProviderKey(provider: LlmProvider, id: String, enabled: Boolean) {
        val updated = _keyPools.value[provider].orEmpty().map {
            if (it.id == id) it.copy(enabled = enabled) else it
        }
        _keyPools.value = _keyPools.value + (provider to updated)
        persistKeyPool(provider, updated)
    }

    private fun persistKeyPool(provider: LlmProvider, keys: List<ProviderKey>) {
        viewModelScope.launch(Dispatchers.IO) { repo.setApiKeyPool(provider, keys) }
    }

    // ----- Multi-model management -----
    fun addProviderModel(provider: LlmProvider, model: String) {
        val m = model.trim()
        if (m.isEmpty()) return
        repo.addModel(provider, m)
        _modelLists.value = _modelLists.value + (provider to repo.modelList(provider))
    }

    fun removeProviderModel(provider: LlmProvider, model: String) {
        repo.removeModel(provider, model)
        _modelLists.value = _modelLists.value + (provider to repo.modelList(provider))
    }

    // ----- ElevenLabs key pool -----
    fun addElevenLabsKey(value: String) {
        val v = value.trim()
        if (v.isEmpty()) return
        val updated = _elevenLabsPool.value + ProviderKey(id = java.util.UUID.randomUUID().toString(), value = v, enabled = true)
        _elevenLabsPool.value = updated
        viewModelScope.launch(Dispatchers.IO) { repo.setElevenLabsKeyPool(updated) }
    }

    fun removeElevenLabsKey(id: String) {
        val updated = _elevenLabsPool.value.filter { it.id != id }
        _elevenLabsPool.value = updated
        viewModelScope.launch(Dispatchers.IO) { repo.setElevenLabsKeyPool(updated) }
    }

    fun toggleElevenLabsKey(id: String, enabled: Boolean) {
        val updated = _elevenLabsPool.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
        _elevenLabsPool.value = updated
        viewModelScope.launch(Dispatchers.IO) { repo.setElevenLabsKeyPool(updated) }
    }

    private fun updateKey(secretName: String, value: String, newState: Keys) {
        _keys.value = newState
        saveJobs[secretName]?.cancel()
        saveJobs[secretName] = viewModelScope.launch {
            delay(350)
            withContext(Dispatchers.IO) { repo.setSecret(secretName, value.trim()) }
        }
    }

    // ----- Routing -----
    fun setManualRouting(enabled: Boolean) {
        repo.setManualRouting(enabled)
        _routingTest.value = RoutingTest.Idle
    }

    fun setManualProvider(provider: com.soriful.inaya.data.LlmProvider) = repo.setManualProvider(provider)

    fun setModel(provider: com.soriful.inaya.data.LlmProvider, model: String) = repo.setModel(provider, model)

    fun testAndAutoSelect() {
        if (_routingTest.value is RoutingTest.Running) return
        _routingTest.value = RoutingTest.Running
        viewModelScope.launch {
            // Make sure debounced keys are on disk first.
            delay(420)
            val outcome = container.llmEngine.testAndAutoSelect()
            _routingTest.value = RoutingTest.Done(outcome)
        }
    }

    // ----- Voice -----
    fun setUseEmotionTags(enabled: Boolean) = repo.setUseEmotionTags(enabled)
    fun setLocalTtsFallback(enabled: Boolean) = repo.setLocalTtsFallback(enabled)
    fun setVoiceModel(value: String) = repo.setVoiceModel(value)
    fun setGroqSttModel(value: String) {
        repo.setGroqSttModel(value)
        _groqSttModel.value = repo.groqSttModel()
    }
    fun setVoiceId(value: String) = repo.setVoiceId(value)

    fun fetchModels() {
        val key = repo.getSecret(SettingsRepository.KEY_ELEVENLABS).trim().ifEmpty { _keys.value.elevenlabs.trim() }
        if (key.isEmpty()) {
            _voiceMessage.value = "Add your ElevenLabs API key first."
            return
        }
        if (_modelsLoading.value) return
        _modelsLoading.value = true
        _voiceMessage.value = "Fetching models…"
        viewModelScope.launch {
            try {
                val models = withContext(Dispatchers.IO) {
                    val client = container.client.newBuilder()
                        .callTimeout(20, TimeUnit.SECONDS)
                        .readTimeout(20, TimeUnit.SECONDS)
                        .build()
                    val request = Request.Builder()
                        .url("https://api.elevenlabs.io/v1/models")
                        .header("xi-api-key", key)
                        .header("Accept", "application/json")
                        .get()
                        .build()
                    client.newCall(request).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: ${body.take(140)}")
                        val arr = JSONArray(body)
                        val list = ArrayList<VoiceModel>()
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val id = o.optString("model_id").ifBlank { o.optString("id") }
                            if (id.isBlank()) continue
                            list.add(VoiceModel(id, o.optString("name").ifBlank { id }))
                        }
                        list
                    }
                }
                _voiceModels.value = models
                if (models.isEmpty()) {
                    _voiceMessage.value = "ElevenLabs returned no models for this key."
                } else {
                    _voiceMessage.value = "${models.size} models available. Tap a model to use it."
                    _showModels.value = true
                }
            } catch (e: Exception) {
                _voiceMessage.value = "Could not fetch models: ${e.message ?: "network error"}"
            } finally {
                _modelsLoading.value = false
            }
        }
    }

    fun dismissModels() {
        _showModels.value = false
    }

    fun selectVoiceModel(id: String) {
        repo.setVoiceModel(id)
        _showModels.value = false
        _voiceMessage.value = "Model set to $id"
    }

    fun testVoice() {
        _voiceMessage.value = "Speaking test line…"
        viewModelScope.launch {
            try {
                container.ttsManager.speak("Hello! I am Inaya. আমি ইনায়া, তোমার সঙ্গী।", "happy")
                _voiceMessage.value = "Voice test finished."
            } catch (e: Exception) {
                _voiceMessage.value = "Voice test failed: ${e.message ?: "unknown error"}"
            }
        }
    }

    // ----- App-aware context profiles -----
    val appAwareEnabled: StateFlow<Boolean> = container.appProfiles.enabled
    val defaultContextProfile: StateFlow<String> = container.appProfiles.defaultProfileId
    val appRules: StateFlow<List<AppRule>> = container.appProfiles.rules

    fun setAppAwareEnabled(enabled: Boolean) = container.appProfiles.setEnabled(enabled)
    fun setDefaultContextProfile(profileId: String) = container.appProfiles.setDefaultProfile(profileId)
    fun addAppRule(packageName: String, label: String, profileId: String) =
        container.appProfiles.addOrUpdateRule(packageName, label, profileId)
    fun setAppRuleEnabled(packageName: String, enabled: Boolean) =
        container.appProfiles.setRuleEnabled(packageName, enabled)
    fun removeAppRule(packageName: String) = container.appProfiles.removeRule(packageName)

    // ----- Remote config (optional) -----
    fun setRemoteUrl(value: String) = remote.setUrl(value)
    fun setRemoteEnabled(enabled: Boolean) = remote.setEnabled(enabled)
    fun fetchRemoteConfig() {
        viewModelScope.launch { remote.fetchNow() }
    }
    fun setPromptProfile(id: String) = repo.setPromptProfileId(id)

    // ----- Proactive conversation -----
    fun setProactiveEnabled(enabled: Boolean) = repo.setProactiveEnabled(enabled)
    fun setProactiveIdleSeconds(seconds: Int) = repo.setProactiveIdleSeconds(seconds)

    // ----- Avatar -----
    fun setAnimationIntensity(value: Float) = repo.setAnimationIntensity(value)
    fun setLipSyncSensitivity(value: Float) = repo.setLipSyncSensitivity(value)
    fun setIdleSway(enabled: Boolean) = repo.setIdleSway(enabled)
    fun setLowMotion(enabled: Boolean) = repo.setLowMotion(enabled)

    // ----- Memory & storage -----
    fun clearChatHistory() {
        viewModelScope.launch {
            _busy.value = true
            try {
                withContext(Dispatchers.IO) { container.chatRepository.clearHistory() }
                _storageMessage.value = "Chat history cleared."
            } catch (e: Exception) {
                _storageMessage.value = "Could not clear history: ${e.message}"
            } finally {
                _busy.value = false
            }
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            _busy.value = true
            try {
                val json = withContext(Dispatchers.IO) { container.memoryRepository.exportJson() }
                withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    resolver.openOutputStream(uri)?.use { out -> out.write(json.toByteArray(Charsets.UTF_8)) }
                        ?: throw IllegalStateException("Cannot open the selected file")
                }
                _storageMessage.value = "Backup exported."
            } catch (e: Exception) {
                _storageMessage.value = "Export failed: ${e.message}"
            } finally {
                _busy.value = false
            }
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            _busy.value = true
            try {
                val text = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: throw IllegalStateException("Cannot read the selected file")
                }
                val (mems, msgs) = withContext(Dispatchers.IO) { container.memoryRepository.importJson(text) }
                _storageMessage.value = "Imported $mems memories and $msgs messages."
            } catch (e: Exception) {
                _storageMessage.value = "Import failed: ${e.message}"
            } finally {
                _busy.value = false
            }
        }
    }
}

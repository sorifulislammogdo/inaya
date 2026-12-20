// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.soriful.inaya.InayaApp
import com.soriful.inaya.data.db.MessageEntity
import com.soriful.inaya.data.ReplyParser
import com.soriful.inaya.llm.LlmException
import com.soriful.inaya.llm.PromptBuilder
import com.soriful.inaya.voice.TtsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CallViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as InayaApp).container
    private val settingsRepo = container.settingsRepository
    private val chatRepo = container.chatRepository
    private val memoryRepo = container.memoryRepository
    private val tts = container.ttsManager

    val avatar = AvatarController()

    enum class CallStatus(val label: String) {
        Online("Online"),
        Thinking("Thinking…"),
        Speaking("Speaking…"),
        Listening("Listening…")
    }

    data class UiState(
        val messages: List<MessageEntity> = emptyList(),
        val status: CallStatus = CallStatus.Online,
        val thinking: Boolean = false,
        val emotion: String = "neutral",
        val listening: Boolean = false,
        val muted: Boolean = false,
        val memoryCount: Int = 0,
        val provider: String? = null,
        val banner: String? = null
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var ttsJob: Job? = null
    private var bannerJob: Job? = null
    @Volatile
    private var avatarSpeaking = false
    private var lastSummaryAt = 0
    private var summarizing = false

    init {
        tts.listener = object : TtsManager.Listener {
            override fun onAmplitude(level: Float) {
                avatar.setAmplitude(level)
            }

            override fun onSpeakingChange(speaking: Boolean) {
                avatarSpeaking = speaking
                avatar.setSpeaking(speaking)
                refreshStatus()
            }
        }
        viewModelScope.launch {
            chatRepo.messages.collect { list -> _state.update { it.copy(messages = list) } }
        }
        viewModelScope.launch {
            memoryRepo.memoryCount.collect { count -> _state.update { it.copy(memoryCount = count) } }
        }
        viewModelScope.launch {
            settingsRepo.settings.collect { s ->
                avatar.setConfig(s.animationIntensity, s.lipSyncSensitivity, s.idleSway)
                _state.update { it.copy(muted = s.muted) }
            }
        }
    }

    private fun refreshStatus() {
        _state.update { st ->
            st.copy(
                status = when {
                    st.thinking -> CallStatus.Thinking
                    avatarSpeaking -> CallStatus.Speaking
                    st.listening -> CallStatus.Listening
                    else -> CallStatus.Online
                }
            )
        }
    }

    fun showBanner(message: String) {
        bannerJob?.cancel()
        _state.update { it.copy(banner = message) }
        bannerJob = viewModelScope.launch {
            delay(4500)
            _state.update { it.copy(banner = null) }
        }
    }

    fun clearBanner() {
        bannerJob?.cancel()
        _state.update { it.copy(banner = null) }
    }

    fun toggleMute() {
        val muted = !settingsRepo.value.muted
        settingsRepo.setMuted(muted)
        if (muted) {
            ttsJob?.cancel()
            tts.stop()
            avatarSpeaking = false
            avatar.setSpeaking(false)
            _state.update { it.copy(muted = true) }
            refreshStatus()
        } else {
            _state.update { it.copy(muted = false) }
        }
    }

    fun setListening(listening: Boolean) {
        avatar.setListening(listening)
        _state.update { it.copy(listening = listening) }
        refreshStatus()
    }

    fun onVoiceResult(text: String) {
        setListening(false)
        sendMessage(text)
    }

    /** Main chat entry point: user text or voice transcript. */
    fun sendMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        if (_state.value.thinking) {
            showBanner("Inaya is still answering…")
            return
        }
        if (rawText.length > 4000) {
            showBanner("Message is too long. Please shorten it.")
            return
        }
        // Stop any reply that is still being spoken.
        ttsJob?.cancel()
        tts.stop()
        avatarSpeaking = false
        avatar.setSpeaking(false)

        _state.update { it.copy(thinking = true, banner = null, listening = false, emotion = "thinking") }
        avatar.setListening(false)
        avatar.setEmotion("thinking")
        refreshStatus()

        viewModelScope.launch {
            try {
                val history = withContext(Dispatchers.IO) { chatRepo.recentDialogue(14) }
                withContext(Dispatchers.IO) {
                    chatRepo.addMessage("user", text)
                    runCatching { memoryRepo.extractFromUserText(text) }
                }
                val memoryContext = withContext(Dispatchers.IO) {
                    runCatching { memoryRepo.buildContext(text) }.getOrDefault("")
                }
                val system = PromptBuilder.system(memoryContext)
                val reply = container.llmEngine.generate(system, history, text)
                val (emotion, spokenWithTags) = ReplyParser.splitEmotion(reply.text)
                val displayText = ReplyParser.stripTags(spokenWithTags).ifEmpty { spokenWithTags.trim() }
                withContext(Dispatchers.IO) {
                    chatRepo.addMessage("assistant", displayText, emotion, reply.provider, reply.model)
                }
                _state.update {
                    it.copy(
                        thinking = false,
                        emotion = emotion,
                        provider = "${reply.provider} · ${reply.model}"
                    )
                }
                avatar.setEmotion(emotion)
                if (GREETING_REGEX.containsMatchIn(text)) avatar.wave()
                refreshStatus()
                speakReply(spokenWithTags, emotion)
                maybeSummarize()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = (e as? LlmException)?.message ?: e.message ?: "Something went wrong."
                withContext(Dispatchers.IO) { runCatching { chatRepo.addMessage("error", message) } }
                _state.update { it.copy(thinking = false, emotion = "neutral") }
                avatar.setEmotion("neutral")
                refreshStatus()
            }
        }
    }

    private fun speakReply(spokenWithTags: String, emotion: String) {
        if (settingsRepo.value.muted) {
            _state.update { it.copy(thinking = false) }
            refreshStatus()
            return
        }
        ttsJob?.cancel()
        ttsJob = viewModelScope.launch {
            _state.update { it.copy(thinking = false) }
            refreshStatus()
            try {
                tts.speak(spokenWithTags, emotion)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Voice problems never interrupt the chat.
            } finally {
                avatarSpeaking = false
                avatar.setSpeaking(false)
                refreshStatus()
            }
        }
    }

    /** Creates a local "summary" memory every ~10 dialogue lines. Runs in the background. */
    private fun maybeSummarize() {
        if (summarizing) return
        viewModelScope.launch {
            try {
                val count = withContext(Dispatchers.IO) { chatRepo.dialogueCount() }
                if (count < 12 || count - lastSummaryAt < 10) return@launch
                summarizing = true
                lastSummaryAt = count
                val recent = withContext(Dispatchers.IO) { chatRepo.recentDialogue(12) }
                if (recent.isEmpty()) return@launch
                val convo = recent.joinToString("\n") { line ->
                    (if (line.role == "user") "User" else "Inaya") + ": " + line.content
                }.take(6000)
                val summary = container.llmEngine.complete(
                    PromptBuilder.SUMMARY_SYSTEM,
                    "Summarize this conversation for the user's long-term memory:\n$convo",
                    260
                ) ?: return@launch
                val clean = ReplyParser.stripTags(summary).trim()
                if (clean.length >= 12) {
                    withContext(Dispatchers.IO) {
                        memoryRepo.add("Conversation summary: ${clean.take(600)}", "summary", "auto-summary")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // summaries are best-effort
            } finally {
                summarizing = false
            }
        }
    }

    override fun onCleared() {
        ttsJob?.cancel()
        tts.listener = null
        tts.stop()
        avatar.detach()
        super.onCleared()
    }

    companion object {
        private val GREETING_REGEX = Regex(
            "^\\s*(hi|hello|hey|hy|assalamu?\\s*alaikum|আসসালামু\\s*আলাইকুম|হাই|হ্যালো|হেই|কেমন\\s*আছ)",
            RegexOption.IGNORE_CASE
        )
    }
}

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
import android.media.MediaRecorder
import com.soriful.inaya.voice.GroqStt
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
    private val groqStt = GroqStt(getApplication(), settingsRepo, container.client)
    var onGoogleSttFallback: (() -> Unit)? = null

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
        val recording: Boolean = false,
        val muted: Boolean = false,
        val memoryCount: Int = 0,
        val provider: String? = null,
        val banner: String? = null,
        val lastUserText: String? = null,
        val retryable: Boolean = false,
        val lastLanguage: String = if (java.util.Locale.getDefault().language == "bn") "bn" else "en"
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var ttsJob: Job? = null
    private var recorder: MediaRecorder? = null
    private var recordingFile: java.io.File? = null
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
        tts.onQuotaExhausted = { showBanner("ElevenLabs quota reached; using local voice.") }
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

    fun groqSttAvailable(): Boolean = groqStt.isAvailable()

    fun sttLocale(): java.util.Locale {
        return if (_state.value.lastLanguage == "bn") java.util.Locale("bn", "BD") else java.util.Locale.US
    }

    /** Starts recording audio for Groq STT. Returns false if recording could not start. */
    fun startRecording(): Boolean {
        if (_state.value.recording) return false
        return try {
            val file = java.io.File(getApplication<Application>().cacheDir, "stt_${System.currentTimeMillis()}.m4a")
            recordingFile = file
            val mr = MediaRecorder()
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            _state.update { it.copy(recording = true, listening = true) }
            avatar.setListening(true)
            refreshStatus()
            true
        } catch (t: Throwable) {
            runCatching { recorder?.release() }
            recorder = null
            recordingFile = null
            false
        }
    }

    /** Stops recording and transcribes via Groq, then sends the result. Falls back notice on failure. */
    fun stopRecordingAndTranscribe() {
        val mr = recorder
        val file = recordingFile
        recorder = null
        recordingFile = null
        runCatching { mr?.stop() }
        runCatching { mr?.release() }
        _state.update { it.copy(recording = false) }
        avatar.setListening(false)
        refreshStatus()
        if (file == null || !file.exists() || file.length() <= 0L) {
            _state.update { it.copy(listening = false) }
            showBanner("No audio captured. Try again.")
            return
        }
        viewModelScope.launch {
            val transcript = groqStt.transcribe(file, if (_state.value.lastLanguage == "bn") "bn" else "en")
            runCatching { file.delete() }
            _state.update { it.copy(listening = false) }
            refreshStatus()
            if (transcript.isNullOrBlank()) {
                showBanner("Groq STT failed. Falling back to device speech recognition.")
                onGoogleSttFallback?.invoke()
            } else {
                sendMessage(transcript)
            }
        }
    }

    fun cancelRecording() {
        val mr = recorder
        val file = recordingFile
        recorder = null
        recordingFile = null
        runCatching { mr?.stop() }
        runCatching { mr?.release() }
        runCatching { file?.delete() }
        _state.update { it.copy(recording = false, listening = false) }
        avatar.setListening(false)
        refreshStatus()
    }

    fun onVoiceResult(text: String) {
        setListening(false)
        sendMessage(text)
    }

    fun retryLast() {
        val t = _state.value.lastUserText
        if (!t.isNullOrBlank()) sendMessage(t)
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
        val language = if (text.any { it.code in 0x0980..0x09FF }) "bn" else "en"
        // Stop any reply that is still being spoken.
        ttsJob?.cancel()
        tts.stop()
        avatarSpeaking = false
        avatar.setSpeaking(false)

        _state.update { it.copy(thinking = true, banner = null, listening = false, emotion = "thinking", lastUserText = text, retryable = false, lastLanguage = language) }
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
                val system = PromptBuilder.system(memoryContext, if (language == "bn") "Bangla" else "English")
                val reply = container.llmEngine.generate(system, history, text)
                val rawReply = reply.text.trim()
                if (rawReply.isBlank() || rawReply.equals("null", ignoreCase = true) || rawReply.equals("undefined", ignoreCase = true)) {
                    throw LlmException("Inaya did not send a reply. Please try again.")
                }
                val (emotion, spokenWithTags) = ReplyParser.splitEmotion(rawReply)
                val displayText = ReplyParser.stripTags(spokenWithTags).trim().ifEmpty { spokenWithTags.trim() }
                if (displayText.isBlank() || displayText.equals("null", ignoreCase = true) || displayText.equals("undefined", ignoreCase = true)) {
                    throw LlmException("Inaya did not send a reply. Please try again.")
                }
                withContext(Dispatchers.IO) {
                    chatRepo.addMessage("assistant", displayText, emotion, reply.provider, reply.model)
                }
                _state.update {
                    it.copy(
                        thinking = false,
                        emotion = emotion,
                        provider = "${reply.provider} · ${reply.model}",
                        retryable = false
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
                val message = (e as? LlmException)?.message ?: e.message ?: "Something went wrong. Please try again."
                val clean = if (message.isBlank() || message.equals("null", ignoreCase = true) || message.equals("undefined", ignoreCase = true)) "Something went wrong. Please try again." else message
                withContext(Dispatchers.IO) { runCatching { chatRepo.addMessage("error", clean) } }
                _state.update { it.copy(thinking = false, emotion = "neutral", retryable = true) }
                avatar.setEmotion("neutral")
                refreshStatus()
                showBanner(clean)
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

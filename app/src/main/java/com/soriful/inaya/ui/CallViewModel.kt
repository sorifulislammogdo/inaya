// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.soriful.inaya.InayaApp
import com.soriful.inaya.automation.AutomationLog
import com.soriful.inaya.data.db.MessageEntity
import com.soriful.inaya.debug.FailureTimeline
import com.soriful.inaya.power.ThermalGovernor
import com.soriful.inaya.data.ReplyParser
import com.soriful.inaya.llm.LlmException
import com.soriful.inaya.llm.PromptBuilder
import com.soriful.inaya.profiles.ContextProfile
import com.soriful.inaya.profiles.ForegroundAppTracker
import android.media.MediaRecorder
import android.os.SystemClock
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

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
        val recordingPaused: Boolean = false,
        val recordingElapsedMs: Long = 0L,
        val transcribing: Boolean = false,
        val muted: Boolean = false,
        val memoryCount: Int = 0,
        val provider: String? = null,
        val banner: String? = null,
        val lastUserText: String? = null,
        val retryable: Boolean = false,
        val lastLanguage: String = if (java.util.Locale.getDefault().language == "bn") "bn" else "en",
        val mood: String = "idle"
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var ttsJob: Job? = null
    private var recorder: MediaRecorder? = null
    private var recordingFile: java.io.File? = null
    private var recordingTimerJob: Job? = null
    private var transcribeJob: Job? = null
    private var recordingStartedAt: Long = 0L
    private var recordingPausedAt: Long = 0L
    private var recordingPausedAccum: Long = 0L
    private var bannerJob: Job? = null
    @Volatile
    private var avatarSpeaking = false
    private var lastSummaryAt = 0
    private var summarizing = false
    private var proactiveJob: Job? = null
    private var proactiveBusy = false
    private var proactiveCount = 0
    private val proactiveShown = ArrayList<String>()
    private var lastProactiveAt = 0L
    private var lastProactiveActivity = SystemClock.elapsedRealtime()
    private var observedProactiveEnabled = settingsRepo.value.proactiveEnabled
    private var observedProactiveIdle = settingsRepo.value.proactiveIdleSeconds
    private var avatarMood = "idle"
    private var warningMoodUntil = 0L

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
        tts.onQuotaExhausted = { showWarningBanner("ElevenLabs quota reached; using local voice.") }
        viewModelScope.launch {
            chatRepo.messages.collect { list -> _state.update { it.copy(messages = list) } }
        }
        viewModelScope.launch {
            memoryRepo.memoryCount.collect { count -> _state.update { it.copy(memoryCount = count) } }
        }
        viewModelScope.launch {
            ThermalGovernor.state.collect { applyAvatarConfig() }
        }
        viewModelScope.launch {
            settingsRepo.settings.collect { s ->
                applyAvatarConfig()
                _state.update { it.copy(muted = s.muted) }
                if (s.proactiveEnabled != observedProactiveEnabled || s.proactiveIdleSeconds != observedProactiveIdle) {
                    observedProactiveEnabled = s.proactiveEnabled
                    observedProactiveIdle = s.proactiveIdleSeconds
                    lastProactiveActivity = SystemClock.elapsedRealtime()
                    restartProactiveIdleTimer()
                }
            }
        }
        restartProactiveIdleTimer()
        viewModelScope.launch {
            delay(OPEN_GREETING_DELAY_MS)
            maybeOpenGreeting()
        }
    }

    // ------------------------------------------------------------------
    // Proactive / self-initiated conversation
    // ------------------------------------------------------------------

    /** Any user action (typing, recording, sending) resets the idle countdown. */
    fun noteUserActivity() {
        lastProactiveActivity = SystemClock.elapsedRealtime()
    }

    /** Applies avatar motion settings plus the thermal governor FPS cap. */
    private fun applyAvatarConfig() {
        val s = settingsRepo.value
        avatar.setConfig(
            intensity = s.animationIntensity,
            lipSyncSensitivity = s.lipSyncSensitivity,
            idleSway = s.idleSway,
            lowMotion = s.lowMotion,
            targetFps = ThermalGovernor.state.value.avatarFps
        )
    }

    private fun setAvatarMood(mood: String) {
        if (avatarMood == mood) return
        avatarMood = mood
        avatar.setMood(mood)
        _state.update { it.copy(mood = mood) }
    }

    /** thinking while replying/transcribing, confirm when retry waits for a tap, warning on failures. */
    private fun refreshAvatarMood() {
        val st = _state.value
        val mood = when {
            st.thinking || st.transcribing -> "thinking"
            st.retryable -> "confirm"
            warningMoodUntil > SystemClock.elapsedRealtime() -> "warning"
            else -> "idle"
        }
        setAvatarMood(mood)
    }

    /** Stops active speech at once, e.g. when the user starts speaking (barge-in). */
    fun bargeIn() {
        val wasActive = avatarSpeaking || ttsJob?.isActive == true
        ttsJob?.cancel()
        ttsJob = null
        tts.stop()
        avatarSpeaking = false
        avatar.setSpeaking(false)
        if (wasActive) {
            runCatching { AutomationLog.log(getApplication(), "Barge-in: active speech stopped") }
            refreshStatus()
        }
    }

    /** Active context profile from the detected foreground app (safe default when unknown). */
    private fun currentContextProfile(): ContextProfile =
        container.appProfiles.resolve(ForegroundAppTracker.foregroundPackage.value)

    private fun restartProactiveIdleTimer() {
        proactiveJob?.cancel()
        proactiveJob = null
        if (!settingsRepo.value.proactiveEnabled) return
        proactiveJob = viewModelScope.launch {
            while (isActive) {
                delay(1000)
                val s = settingsRepo.value
                if (!s.proactiveEnabled) break
                if (currentContextProfile().proactiveSuppressed) {
                    // Media / chat profile: keep check-ins quiet.
                    lastProactiveActivity = SystemClock.elapsedRealtime()
                    continue
                }
                if (ThermalGovernor.state.value.throttled) {
                    // Thermal governor: pause background check-ins.
                    lastProactiveActivity = SystemClock.elapsedRealtime()
                    continue
                }
                val st = _state.value
                if (st.thinking || st.recording || st.transcribing || st.listening || avatarSpeaking || proactiveBusy) {
                    lastProactiveActivity = SystemClock.elapsedRealtime()
                    continue
                }
                if (proactiveCount >= MAX_PROACTIVE_PER_SESSION) break
                val now = SystemClock.elapsedRealtime()
                if (now - lastProactiveActivity >= s.proactiveIdleSeconds.toLong() * 1000L &&
                    now - lastProactiveAt >= MIN_PROACTIVE_GAP_MS
                ) {
                    lastProactiveActivity = now
                    triggerProactive("idle")
                }
            }
        }
    }

    private fun maybeOpenGreeting() {
        val s = settingsRepo.value
        if (!s.proactiveEnabled) return
        if (ThermalGovernor.state.value.throttled) return
        if (currentContextProfile().proactiveSuppressed) return
        val st = _state.value
        if (st.thinking || st.recording || st.transcribing || st.listening || proactiveBusy) return
        if (proactiveCount >= MAX_PROACTIVE_PER_SESSION) return
        val now = System.currentTimeMillis()
        val last = settingsRepo.lastProactiveGreetingAt()
        if (last > 0L && now >= last && now - last < OPEN_GREETING_COOLDOWN_MS) return
        triggerProactive("greeting")
    }

    private fun isValidProactive(display: String): Boolean {
        val t = display.trim()
        if (t.isEmpty()) return false
        val lower = t.lowercase()
        if (lower == "null" || lower == "undefined" || lower == "none") return false
        if (t == "{}" || t == "[]") return false
        return true
    }

    private fun triggerProactive(kind: String) {
        if (proactiveBusy) return
        val st = _state.value
        if (st.thinking || st.recording || st.transcribing || st.listening) return
        val s = settingsRepo.value
        if (!s.proactiveEnabled) return
        if (ThermalGovernor.state.value.throttled) return
        if (currentContextProfile().proactiveSuppressed) return
        if (proactiveCount >= MAX_PROACTIVE_PER_SESSION) return
        val now = SystemClock.elapsedRealtime()
        if (kind == "idle" && now - lastProactiveAt < MIN_PROACTIVE_GAP_MS) return
        proactiveBusy = true
        lastProactiveAt = now
        lastProactiveActivity = now
        viewModelScope.launch {
            try {
                val raw = generateProactive(kind)
                if (raw.isNullOrBlank()) return@launch
                val (emotion, tagged) = ReplyParser.splitEmotion(raw)
                val display = ReplyParser.stripTags(tagged).trim().ifEmpty { tagged.trim() }
                if (!isValidProactive(display)) return@launch
                if (currentContextProfile().proactiveSuppressed) return@launch
                // Re-check guards: the user may have started recording or sent a message while we generated.
                val cur = _state.value
                if (cur.thinking || cur.recording || cur.transcribing || cur.listening) return@launch
                if (ThermalGovernor.state.value.throttled) return@launch
                val lastAssistant = cur.messages.asReversed().firstOrNull { it.role == "assistant" }?.content?.trim()
                val duplicate = proactiveShown.any { it.equals(display, ignoreCase = true) } ||
                    (!lastAssistant.isNullOrBlank() && lastAssistant.equals(display, ignoreCase = true))
                if (duplicate) return@launch
                withContext(Dispatchers.IO) {
                    runCatching {
                        chatRepo.addMessage(
                            role = "assistant",
                            content = display,
                            emotion = emotion,
                            provider = "proactive",
                            model = if (kind == "greeting") "app-open greeting" else "idle follow-up"
                        )
                    }
                }
                proactiveShown.add(display)
                proactiveCount++
                lastProactiveAt = SystemClock.elapsedRealtime()
                lastProactiveActivity = lastProactiveAt
                _state.update { it.copy(emotion = emotion) }
                avatar.setEmotion(emotion)
                if (kind == "greeting") {
                    avatar.wave()
                    settingsRepo.setLastProactiveGreetingAt(System.currentTimeMillis())
                }
                speakProactive(tagged, emotion)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Self-initiated messages are best-effort and never interrupt chat.
            } finally {
                proactiveBusy = false
            }
        }
    }

    private suspend fun generateProactive(kind: String): String? {
        val lang = if (_state.value.lastLanguage == "bn") "bn" else "en"
        val replyLanguage = if (lang == "bn") "Bangla" else "English"
        val avoid = proactiveShown.takeLast(6)
        val query = when (kind) {
            "greeting" -> "how is the day going"
            else -> _state.value.messages.lastOrNull { it.role == "user" }?.content?.take(120).orEmpty().ifBlank { "recent conversation" }
        }
        val memoryContext = withContext(Dispatchers.IO) {
            runCatching { memoryRepo.buildContext(query) }.getOrDefault("")
        }
        val system = PromptBuilder.proactiveSystem(
            baseSystem = PromptBuilder.system(
                memoryContext,
                replyLanguage,
                currentContextProfile().promptHint,
                container.remoteConfig.profileFor(settingsRepo.value.promptProfileId)
            ),
            kind = kind,
            avoid = avoid,
            replyLanguage = replyLanguage
        )
        if (container.llmEngine.hasAnyKey()) {
            val history = withContext(Dispatchers.IO) {
                runCatching { chatRepo.recentDialogue(6) }.getOrDefault(emptyList())
            }
            val reply = runCatching {
                container.llmEngine.generate(system, history, "Write your message now.", 180)
            }.getOrNull()
            val raw = reply?.text?.trim()
            if (!raw.isNullOrBlank()) {
                val (_, body) = ReplyParser.splitEmotion(raw)
                val display = ReplyParser.stripTags(body).trim().ifEmpty { body.trim() }
                val duplicate = display.isBlank() || proactiveShown.any { it.equals(display, ignoreCase = true) }
                if (!duplicate && isValidProactive(display)) return raw
            }
        }
        return fallbackProactive(kind, lang)
    }

    /** Local varied fallback used when no LLM key is configured or the model call fails. */
    private fun fallbackProactive(kind: String, lang: String): String? {
        val pool = when {
            kind == "greeting" && lang == "bn" -> GREETING_FALLBACK_BN
            kind == "greeting" -> GREETING_FALLBACK_EN
            lang == "bn" -> IDLE_FALLBACK_BN
            else -> IDLE_FALLBACK_EN
        }
        val unused = pool.filter { item ->
            val (_, body) = ReplyParser.splitEmotion(item)
            val display = ReplyParser.stripTags(body).trim()
            proactiveShown.none { it.equals(display, ignoreCase = true) }
        }
        if (unused.isEmpty()) return null
        return unused[Random.nextInt(unused.size)]
    }

    /** Speaks a proactive message only when allowed: respects mute and the ElevenLabs quota guard. */
    private suspend fun speakProactive(spokenWithTags: String, emotion: String) {
        if (settingsRepo.value.muted) return
        val plain = ReplyParser.stripTags(spokenWithTags).trim()
        if (!isValidProactive(plain)) return
        val remaining = settingsRepo.elevenLabsQuotaRemaining()
        // Keep a small reserve so proactive lines never drain the monthly quota.
        val allowElevenLabs = remaining > plain.length + settingsRepo.quotaThresholds().elevenLabsReserve
        ttsJob?.cancel()
        ttsJob = viewModelScope.launch {
            try {
                tts.speak(spokenWithTags, emotion, allowElevenLabs = allowElevenLabs)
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
        refreshAvatarMood()
    }

    fun showBanner(message: String) {
        bannerJob?.cancel()
        _state.update { it.copy(banner = message) }
        // A failed reply keeps its Retry action until the user retries or dismisses it.
        if (_state.value.retryable) return
        bannerJob = viewModelScope.launch {
            delay(4500)
            _state.update { it.copy(banner = null) }
            refreshAvatarMood()
        }
    }

    /** Shows a warning banner and puts the avatar in the warning mood for a few seconds. */
    fun showWarningBanner(message: String) {
        warningMoodUntil = SystemClock.elapsedRealtime() + 4500L
        showBanner(message)
        refreshAvatarMood()
    }

    fun clearBanner() {
        bannerJob?.cancel()
        _state.update { it.copy(banner = null, retryable = false) }
        refreshAvatarMood()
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
        if (listening) bargeIn()
        avatar.setListening(listening)
        _state.update { it.copy(listening = listening) }
        refreshStatus()
    }

    fun groqSttAvailable(): Boolean = groqStt.isAvailable()

    fun sttLocale(): java.util.Locale {
        return if (_state.value.lastLanguage == "bn") java.util.Locale("bn", "BD") else java.util.Locale.US
    }

    private fun currentRecordingElapsedMs(): Long {
        if (recordingStartedAt == 0L) return 0L
        val now = if (_state.value.recordingPaused) recordingPausedAt else SystemClock.elapsedRealtime()
        return (now - recordingStartedAt - recordingPausedAccum).coerceAtLeast(0L)
    }

    private fun stopTimer() {
        recordingTimerJob?.cancel()
        recordingTimerJob = null
    }

    /** Starts recording audio into a local file. Recording keeps going until the user taps Send or Cancel. */
    fun startRecording(): Boolean {
        if (_state.value.recording || _state.value.transcribing) return false
        noteUserActivity()
        // Barge-in: stop any reply that is still playing as soon as the user starts recording.
        bargeIn()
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
            recordingStartedAt = SystemClock.elapsedRealtime()
            recordingPausedAt = 0L
            recordingPausedAccum = 0L
            _state.update { it.copy(recording = true, recordingPaused = false, recordingElapsedMs = 0L, listening = true) }
            avatar.setListening(true)
            refreshStatus()
            stopTimer()
            recordingTimerJob = viewModelScope.launch {
                while (_state.value.recording) {
                    _state.update { it.copy(recordingElapsedMs = currentRecordingElapsedMs()) }
                    delay(200)
                }
            }
            true
        } catch (t: Throwable) {
            stopTimer()
            runCatching { recorder?.release() }
            recorder = null
            recordingFile = null
            recordingStartedAt = 0L
            _state.update { it.copy(recording = false, recordingPaused = false, recordingElapsedMs = 0L, listening = false) }
            false
        }
    }

    /** Pauses the active recording; the file stays open and resume continues in the same file. */
    fun pauseRecording() {
        val mr = recorder ?: return
        if (!_state.value.recording || _state.value.recordingPaused) return
        val ok = runCatching { mr.pause() }.isSuccess
        if (!ok) return
        recordingPausedAt = SystemClock.elapsedRealtime()
        _state.update { it.copy(recordingPaused = true, recordingElapsedMs = currentRecordingElapsedMs()) }
    }

    /** Resumes a paused recording without cutting off the audio. */
    fun resumeRecording() {
        val mr = recorder ?: return
        if (!_state.value.recording || !_state.value.recordingPaused) return
        val ok = runCatching { mr.resume() }.isSuccess
        if (!ok) return
        if (recordingPausedAt > 0L) recordingPausedAccum += SystemClock.elapsedRealtime() - recordingPausedAt
        recordingPausedAt = 0L
        _state.update { it.copy(recordingPaused = false) }
    }

    /** Stops recording, transcribes the finished file, then sends the transcript. */
    fun stopRecordingAndTranscribe() {
        val mr = recorder
        val file = recordingFile
        recorder = null
        recordingFile = null
        stopTimer()
        if (_state.value.recordingPaused) {
            runCatching { mr?.resume() }
        }
        runCatching { mr?.stop() }
        runCatching { mr?.release() }
        recordingStartedAt = 0L
        recordingPausedAt = 0L
        recordingPausedAccum = 0L
        _state.update { it.copy(recording = false, recordingPaused = false, recordingElapsedMs = 0L) }
        avatar.setListening(false)
        refreshStatus()
        if (file == null || !file.exists() || file.length() <= 0L) {
            _state.update { it.copy(listening = false) }
            showBanner("No audio captured. Try again.")
            return
        }
        transcribeJob?.cancel()
        transcribeJob = viewModelScope.launch {
            _state.update { it.copy(transcribing = true, listening = true) }
            refreshStatus()
            try {
                val transcript = groqStt.transcribe(file, if (_state.value.lastLanguage == "bn") "bn" else "en")
                runCatching { file.delete() }
                _state.update { it.copy(transcribing = false, listening = false) }
                refreshStatus()
                if (transcript.isNullOrBlank()) {
                    FailureTimeline.recordVoiceFailure("Groq STT returned no text; falling back to device speech recognition")
                    showWarningBanner("Groq STT failed. Falling back to device speech recognition.")
                    onGoogleSttFallback?.invoke()
                } else {
                    sendMessage(transcript)
                }
            } finally {
                if (_state.value.transcribing) {
                    _state.update { it.copy(transcribing = false, listening = false) }
                    refreshStatus()
                }
            }
        }
    }

    fun cancelRecording() {
        noteUserActivity()
        val mr = recorder
        val file = recordingFile
        recorder = null
        recordingFile = null
        stopTimer()
        transcribeJob?.cancel()
        transcribeJob = null
        if (_state.value.recordingPaused) {
            runCatching { mr?.resume() }
        }
        runCatching { mr?.stop() }
        runCatching { mr?.release() }
        runCatching { file?.delete() }
        recordingStartedAt = 0L
        recordingPausedAt = 0L
        recordingPausedAccum = 0L
        _state.update { it.copy(recording = false, recordingPaused = false, recordingElapsedMs = 0L, transcribing = false, listening = false) }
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
        if (rawText.length > MAX_MESSAGE_CHARS) {
            showBanner("Message is too long. Please shorten it.")
            return
        }
        val language = if (text.any { it.code in 0x0980..0x09FF }) "bn" else "en"
        noteUserActivity()
        // Stop any reply that is still being spoken (barge-in).
        bargeIn()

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
                val system = PromptBuilder.system(
                    memoryContext,
                    if (language == "bn") "Bangla" else "English",
                    currentContextProfile().promptHint,
                    container.remoteConfig.profileFor(settingsRepo.value.promptProfileId)
                )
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
                val plain = if (message.isBlank() || message.equals("null", ignoreCase = true) || message.equals("undefined", ignoreCase = true)) "Something went wrong. Please try again." else message
                val clean = plainErrorMessage(plain)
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
        proactiveJob?.cancel()
        stopTimer()
        transcribeJob?.cancel()
        val mr = recorder
        recorder = null
        recordingFile?.let { runCatching { it.delete() } }
        recordingFile = null
        runCatching { mr?.stop() }
        runCatching { mr?.release() }
        ttsJob?.cancel()
        tts.listener = null
        tts.stop()
        avatar.detach()
        super.onCleared()
    }

    /** Turns provider errors into short plain-language lines with a clear next step. */
    private fun plainErrorMessage(raw: String): String {
        val lower = raw.lowercase()
        return when {
            "rate limit" in lower || "429" in lower || "too many requests" in lower ||
                "quota" in lower || "overloaded" in lower || "resource exhausted" in lower ->
                "The AI service is temporarily busy or over its limit. Wait a moment, then tap Retry."
            "invalid api key" in lower || "401" in lower || "403" in lower || "api key" in lower ->
                "The AI service did not accept the API key. Check your key in Settings → LLM, then tap Retry."
            "no network" in lower || "timeout" in lower || "network error" in lower || "unknownhost" in lower ->
                "Inaya could not reach the internet. Check your connection, then tap Retry."
            else -> raw
        }
    }

    companion object {
        const val MAX_MESSAGE_CHARS = 4000
        private const val MAX_PROACTIVE_PER_SESSION = 4
        private const val MIN_PROACTIVE_GAP_MS = 30_000L
        private const val OPEN_GREETING_DELAY_MS = 1500L
        private const val OPEN_GREETING_COOLDOWN_MS = 4 * 60 * 60 * 1000L

        private val GREETING_FALLBACK_EN = listOf(
            "[happy] Hi! How is your day going so far?",
            "[happy] Hey, good to see you. How are you feeling today?",
            "[happy] Hello! I was hoping you would stop by. How has your day been?",
            "[happy] Hi there! What are you up to right now?"
        )
        private val GREETING_FALLBACK_BN = listOf(
            "[happy] হ্যালো! আজকের দিনটা কেমন যাচ্ছে তোমার?",
            "[happy] হাই! অনেকক্ষণ পর দেখা। আজ কেমন আছ?",
            "[happy] হ্যালো! আজকের দিনটা কেমন কাটছে বলো?",
            "[happy] হাই! এই মুহূর্তে কী করছ?"
        )
        private val IDLE_FALLBACK_EN = listOf(
            "[neutral] Still there? Want to tell me what you are thinking about?",
            "[neutral] Just checking in. How are things going?",
            "[happy] If you want, tell me one small thing that happened today.",
            "[neutral] I am here whenever you want to talk. What is on your mind?"
        )
        private val IDLE_FALLBACK_BN = listOf(
            "[neutral] তুমি কি এখনো আছো? কী ভাবছ বলবে?",
            "[neutral] শুধু খোঁজ নিচ্ছিলাম। সব ঠিক আছে তো?",
            "[happy] চাইলে আজকের একটা ছোট ঘটনা বলো।",
            "[neutral] আমি এখানেই আছি। মনের কথা কী আছে?"
        )

        private val GREETING_REGEX = Regex(
            "^\\s*(hi|hello|hey|hy|assalamu?\\s*alaikum|আসসালামু\\s*আলাইকুম|হাই|হ্যালো|হেই|কেমন\\s*আছ)",
            RegexOption.IGNORE_CASE
        )
    }
}

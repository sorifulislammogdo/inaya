// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.voice

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.soriful.inaya.data.AppSettings
import com.soriful.inaya.data.ReplyParser
import com.soriful.inaya.data.SettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.sin

/**
 * Voice output: ElevenLabs TTS with automatic fallback to Android local TTS.
 * Reports a 0..1 loudness level for lip-sync and speaking state changes.
 */
class TtsManager(
    context: Context,
    private val settings: SettingsRepository,
    private val client: OkHttpClient
) {
    interface Listener {
        fun onAmplitude(level: Float)
        fun onSpeakingChange(speaking: Boolean)
    }

    var listener: Listener? = null
    var onQuotaExhausted: (() -> Unit)? = null

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var localReady = false
    private val initLatch = CompletableDeferred<Boolean>()
    private var tts: TextToSpeech? = null
    @Volatile
    private var player: MediaPlayer? = null
    @Volatile
    private var utteranceDone: CompletableDeferred<Unit>? = null

    init {
        initLocalTts()
    }

    private fun initLocalTts() {
        try {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    try {
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                listener?.onSpeakingChange(true)
                            }
                            override fun onDone(utteranceId: String?) {
                                utteranceDone?.complete(Unit)
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                utteranceDone?.complete(Unit)
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                utteranceDone?.complete(Unit)
                            }

                            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                                utteranceDone?.complete(Unit)
                            }
                        })
                        localReady = true
                        initLatch.complete(true)
                    } catch (t: Throwable) {
                        initLatch.complete(false)
                    }
                } else {
                    initLatch.complete(false)
                }
            }
        } catch (t: Throwable) {
            initLatch.complete(false)
        }
    }

    /** Speaks the reply. Suspend until playback ends or is cancelled.
     *  When allowElevenLabs is false, ElevenLabs is skipped (local TTS fallback still applies). */
    suspend fun speak(spokenTextWithTags: String, emotion: String?, allowElevenLabs: Boolean = true) {
        val s = settings.value
        if (s.muted) return
        val plain = ReplyParser.stripTags(spokenTextWithTags).trim()
        if (plain.isBlank() || plain.equals("null", ignoreCase = true) || plain.equals("undefined", ignoreCase = true)) return
        // Speaking/lip-sync starts only when real playback starts (see playFile / onStart).
        try {
            var spoken = false
            val elevenKeys = settings.enabledElevenLabsKeys().ifEmpty {
                listOf(settings.getSecret(SettingsRepository.KEY_ELEVENLABS).trim()).filter { it.isNotEmpty() }
            }
            if (allowElevenLabs && elevenKeys.isNotEmpty() && s.voiceId.isNotBlank()) {
                val remaining = settings.elevenLabsQuotaRemaining()
                if (remaining < plain.length) {
                    onQuotaExhausted?.invoke()
                    spoken = false
                } else {
                    var quotaFailures = 0
                    for (ek in elevenKeys) {
                        val res = runCatching { tryElevenLabs(ek, plain, spokenTextWithTags, s) }
                            .getOrElse { SynthResult.Failed(it.message ?: "error") }
                        if (res is SynthResult.Ok) {
                            spoken = true
                            settings.addElevenLabsUsage(plain.length)
                            break
                        }
                        if (res is SynthResult.QuotaExhausted) quotaFailures++
                    }
                    if (!spoken && quotaFailures > 0 && quotaFailures >= elevenKeys.size) {
                        onQuotaExhausted?.invoke()
                    }
                }
            }
            if (!spoken && s.localTtsFallback) {
                runCatching { speakLocal(plain, emotion) }
            }
        } finally {
            stopPlayer()
            listener?.onAmplitude(0f)
            listener?.onSpeakingChange(false)
        }
    }

    /** Stops any current playback immediately. */
    fun stop() {
        stopPlayer()
        mainHandler.post {
            runCatching { tts?.stop() }
            utteranceDone?.complete(Unit)
        }
        listener?.onAmplitude(0f)
    }

    // ------------------------------------------------------------------
    // ElevenLabs
    // ------------------------------------------------------------------
    private sealed class SynthResult {
        object Ok : SynthResult()
        object TagRejected : SynthResult()
        object QuotaExhausted : SynthResult()
        data class Failed(val reason: String) : SynthResult()
    }

    private suspend fun tryElevenLabs(
        apiKey: String,
        plainText: String,
        taggedText: String,
        s: AppSettings
    ): SynthResult {
        val dir = File(appContext.cacheDir, "tts").apply { mkdirs() }
        val file = File(dir, "inaya_${System.currentTimeMillis()}.mp3")
        val modelId = s.voiceModel.trim().ifEmpty { "eleven_v4" }
        val useTags = s.useEmotionTags && taggedText.contains('[')

        var result = withContext(Dispatchers.IO) {
            requestTts(apiKey, s.voiceId.trim(), modelId, if (useTags) taggedText else plainText, file)
        }
        if (result is SynthResult.QuotaExhausted) {
            runCatching { file.delete() }
            return result
        }
        if (result is SynthResult.TagRejected) {
            // ElevenLabs rejected the inline tags: retry once with plain text.
            runCatching { file.delete() }
            result = withContext(Dispatchers.IO) {
                requestTts(apiKey, s.voiceId.trim(), modelId, plainText, file)
            }
        }
        if (result !is SynthResult.Ok || !file.exists() || file.length() <= 0L) {
            runCatching { file.delete() }
            return result as? SynthResult.Failed ?: SynthResult.Failed("empty audio")
        }
        val envelope = withContext(Dispatchers.IO) { PcmEnvelope.compute(file) }
        return if (playFile(file, envelope)) SynthResult.Ok else SynthResult.Failed("playback failed")
    }

    private fun requestTts(apiKey: String, voiceId: String, modelId: String, text: String, outFile: File): SynthResult {
        return try {
            val url = "https://api.elevenlabs.io/v1/text-to-speech/$voiceId?output_format=mp3_44100_128"
            val body = JSONObject()
                .put("text", text)
                .put("model_id", modelId)
                .put(
                    "voice_settings",
                    JSONObject()
                        .put("stability", 0.5)
                        .put("similarity_boost", 0.78)
                        .put("style", 0.35)
                        .put("use_speaker_boost", true)
                )
                .toString()
            val request = Request.Builder()
                .url(url)
                .header("xi-api-key", apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "audio/mpeg")
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
            client.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    val bytes = resp.body?.bytes()
                    if (bytes == null || bytes.isEmpty()) return SynthResult.Failed("empty audio")
                    outFile.writeBytes(bytes)
                    return SynthResult.Ok
                }
                val errorBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                if (resp.code == 401 || resp.code == 402 || resp.code == 403 || resp.code == 429) {
                    val lower = errorBody.lowercase()
                    if (lower.contains("quota") || lower.contains("limit") || lower.contains("credit") || resp.code == 402) {
                        return SynthResult.QuotaExhausted
                    }
                }
                if ((resp.code == 400 || resp.code == 422) && text.contains('[')) {
                    return SynthResult.TagRejected
                }
                SynthResult.Failed("HTTP ${resp.code}: ${errorBody.take(160)}")
            }
        } catch (t: Throwable) {
            SynthResult.Failed(t.message ?: "network error")
        }
    }

    private suspend fun playFile(file: File, envelope: FloatArray?): Boolean {
        val done = CompletableDeferred<Boolean>()
        val mp = MediaPlayer()
        player = mp
        try {
            try {
                mp.setDataSource(file.absolutePath)
                mp.setOnCompletionListener { done.complete(true) }
                mp.setOnErrorListener { _, _, _ ->
                    done.complete(false)
                    true
                }
                mp.prepare()
                mp.start()
                // Gate lip-sync on actual playback start.
                listener?.onSpeakingChange(true)
            } catch (t: Throwable) {
                done.complete(false)
                return false
            }
            val duration = runCatching { mp.duration }.getOrDefault(1).coerceAtLeast(1).toLong()
            val ampJob = CoroutineScope(Dispatchers.Default).launch {
                // Buffer/offset compensation: hold the mouth closed until audio is audible.
                delay(PLAYBACK_OFFSET_MS)
                val start = SystemClock.elapsedRealtime()
                while (isActive && !done.isCompleted) {
                    val elapsed = SystemClock.elapsedRealtime() - start
                    val idx = (elapsed / PcmEnvelope.WINDOW_MS).toInt()
                    val level = envelope?.getOrNull(idx) ?: syntheticLevel(elapsed, idx)
                    listener?.onAmplitude(level)
                    delay(PcmEnvelope.WINDOW_MS.toLong())
                }
                listener?.onAmplitude(0f)
            }
            val finished = withTimeoutOrNull(duration + 4000L) { done.await() } ?: false
            ampJob.cancel()
            listener?.onAmplitude(0f)
            return finished
        } finally {
            if (player === mp) player = null
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
            runCatching { file.delete() }
        }
    }

    private fun stopPlayer() {
        val mp = player
        player = null
        if (mp != null) {
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
    }

    // ------------------------------------------------------------------
    // Android local TTS fallback
    // ------------------------------------------------------------------
    private suspend fun speakLocal(text: String, emotion: String?) {
        val ok = withTimeoutOrNull(4000L) { initLatch.await() } ?: false
        val engine = tts
        if (!ok || engine == null) {
            listener?.onAmplitude(0f)
            return
        }
        val hasBangla = text.any { it.code in 0x0980..0x09FF }
        withContext(Dispatchers.Main.immediate) {
            try {
                val wanted = if (hasBangla) Locale("bn", "BD") else Locale.US
                val res = engine.setLanguage(wanted)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    // Bangla engine missing: fall back to English/default so the user still hears a voice.
                    engine.setLanguage(if (hasBangla) Locale.US else Locale.getDefault())
                }
                engine.setPitch(if (emotion == "shy") 1.12f else if (emotion == "happy") 1.08f else 1.02f)
                engine.setSpeechRate(0.97f)
            } catch (t: Throwable) {
                // keep defaults
            }
        }
        // Make sure an old utterance can not complete the new one.
        utteranceDone?.complete(Unit)
        val done = CompletableDeferred<Unit>()
        utteranceDone = done
        val utteranceId = "inaya_" + System.nanoTime()
        withContext(Dispatchers.Main.immediate) {
            runCatching { engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId) }
                .onFailure { done.complete(Unit) }
        }
        if (!done.isCompleted) {
            val ampJob = CoroutineScope(Dispatchers.Default).launch {
                delay(PLAYBACK_OFFSET_MS)
                val start = SystemClock.elapsedRealtime()
                var idx = 0
                while (isActive && !done.isCompleted) {
                    listener?.onAmplitude(syntheticLevel(SystemClock.elapsedRealtime() - start, idx++))
                    delay(PcmEnvelope.WINDOW_MS.toLong())
                }
                listener?.onAmplitude(0f)
            }
            withTimeoutOrNull(120_000L) { done.await() }
            ampJob.cancel()
        }
        listener?.onAmplitude(0f)
    }

    /** Syllable-like synthetic envelope used when no PCM envelope is available (local TTS). */
    private fun syntheticLevel(elapsedMs: Long, idx: Int): Float {
        val t = elapsedMs / 1000.0
        val syllable = (0.5 + 0.5 * sin(t * 13.0)) * (0.55 + 0.45 * sin(t * 4.3 + 0.7))
        val gate = if ((idx / 3) % 5 == 4) 0.15 else 1.0
        return (syllable * gate).toFloat().coerceIn(0.05f, 1f)
    }

    companion object {
        private const val PLAYBACK_OFFSET_MS = 90L
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}

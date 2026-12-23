// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.ui

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import java.lang.ref.WeakReference
import java.util.Locale
import kotlin.math.abs

/**
 * Talks to the avatar rig page (assets/avatar/rig.html + inaya_avatar.svg).
 * All calls are posted to the main thread and throttled.
 */
class AvatarController {
    private val main = Handler(Looper.getMainLooper())
    private var webView: WeakReference<WebView>? = null
    @Volatile
    private var ready = false

    private var lastAmplitude = -1f
    private var lastSpeaking: Boolean? = null
    private var lastListening: Boolean? = null
    private var lastEmotion: String? = null
    private var lastMood: String? = null
    private var lastConfig: String? = null

    fun attach(view: WebView) {
        if (webView?.get() !== view) {
            webView = WeakReference(view)
            ready = false
            lastAmplitude = -1f
            lastSpeaking = null
            lastListening = null
            lastEmotion = null
            lastMood = null
            lastConfig = null
        }
    }

    fun detach() {
        webView = null
        ready = false
    }

    /** Called from the page through the JavaScript bridge once the rig is running. */
    fun onRigReady() {
        ready = true
        lastAmplitude = -1f
        lastSpeaking?.let { v -> lastSpeaking = null; setSpeaking(v) }
        lastListening?.let { v -> lastListening = null; setListening(v) }
        lastEmotion?.let { v -> lastEmotion = null; setEmotion(v) }
        lastMood?.let { v -> lastMood = null; setMood(v) }
        lastConfig?.let { c -> lastConfig = null; postJs(c) }
    }

    fun setAmplitude(level: Float) {
        val v = level.coerceIn(0f, 1.5f)
        if (lastAmplitude >= 0f && abs(v - lastAmplitude) < 0.03f) return
        lastAmplitude = v
        postJs("InayaRig.setAmplitude(" + String.format(Locale.US, "%.3f", v) + ");")
    }

    fun setSpeaking(speaking: Boolean) {
        if (lastSpeaking == speaking) return
        lastSpeaking = speaking
        postJs("InayaRig.setSpeaking($speaking);")
    }

    fun setListening(listening: Boolean) {
        if (lastListening == listening) return
        lastListening = listening
        postJs("InayaRig.setListening($listening);")
    }

    fun setEmotion(emotion: String) {
        val clean = emotion.lowercase(Locale.US).filter { it.isLetter() }
        if (lastEmotion == clean) return
        lastEmotion = clean
        postJs("InayaRig.setEmotion('$clean');")
    }

    /** Sets the mood posture: idle, thinking, warning or confirm. Mood never changes lip-sync. */
    fun setMood(mood: String) {
        val clean = mood.lowercase(Locale.US).filter { it.isLetter() }
        if (clean !in MOODS) return
        if (lastMood == clean) return
        lastMood = clean
        postJs("InayaRig.setMood('$clean');")
    }

    fun wave() {
        postJs("InayaRig.wave();")
    }

    fun setConfig(
        intensity: Float,
        lipSyncSensitivity: Float,
        idleSway: Boolean,
        lowMotion: Boolean = false,
        targetFps: Int = 34
    ) {
        val fps = targetFps.coerceIn(12, 60)
        val code = String.format(
            Locale.US,
            "InayaRig.setConfig({intensity:%.3f, lipSensitivity:%.3f, idleSway:%s, lowMotion:%s, targetFps:%d});",
            intensity, lipSyncSensitivity, idleSway, lowMotion, fps
        )
        if (lastConfig == code) return
        lastConfig = code
        postJs(code)
    }

    companion object {
        private val MOODS = setOf("idle", "thinking", "warning", "confirm")
    }

    private fun postJs(code: String) {
        val wv = webView?.get() ?: return
        main.post {
            if (!ready) return@post
            runCatching {
                wv.evaluateJavascript("(function(){try{if(window.InayaRig){$code}}catch(e){}})()", null)
            }
        }
    }
}

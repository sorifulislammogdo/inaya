// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.data

/** Supported BYOK LLM providers. Never locked to a fixed list of models. */
enum class LlmProvider(val id: String, val label: String, val defaultModel: String) {
    GEMINI("gemini", "Google Gemini", "gemini-2.5-flash"),
    OPENROUTER("openrouter", "OpenRouter", "google/gemini-2.5-flash"),
    GROQ("groq", "Groq", "llama-3.3-70b-versatile");

    companion object {
        fun fromId(id: String?): LlmProvider = entries.firstOrNull { it.id == id } ?: GEMINI
    }
}

data class LlmPreset(val provider: LlmProvider, val model: String, val label: String)

/** Quick-pick chips only. Any custom model ID can still be typed in Settings. */
val LLM_PRESETS: List<LlmPreset> = listOf(
    LlmPreset(LlmProvider.GEMINI, "gemini-2.5-flash", "Gemini 2.5 Flash"),
    LlmPreset(LlmProvider.GEMINI, "gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite"),
    LlmPreset(LlmProvider.GEMINI, "gemini-2.0-flash", "Gemini 2.0 Flash"),
    LlmPreset(LlmProvider.OPENROUTER, "google/gemini-2.5-flash", "Gemini 2.5 Flash"),
    LlmPreset(LlmProvider.OPENROUTER, "openai/gpt-4o-mini", "GPT-4o mini"),
    LlmPreset(LlmProvider.OPENROUTER, "meta-llama/llama-3.3-70b-instruct", "Llama 3.3 70B"),
    LlmPreset(LlmProvider.OPENROUTER, "anthropic/claude-3.5-haiku", "Claude 3.5 Haiku"),
    LlmPreset(LlmProvider.GROQ, "llama-3.3-70b-versatile", "Llama 3.3 70B"),
    LlmPreset(LlmProvider.GROQ, "llama-3.1-8b-instant", "Llama 3.1 8B"),
    LlmPreset(LlmProvider.GROQ, "openai/gpt-oss-20b", "GPT-OSS 20B"),
    LlmPreset(LlmProvider.GROQ, "qwen/qwen3-32b", "Qwen3 32B")
)

val VOICE_MODEL_PRESETS: List<String> = listOf(
    "eleven_v4",
    "eleven_v3",
    "eleven_multilingual_v2",
    "eleven_flash_v2_5",
    "eleven_turbo_v2_5"
)

data class AppSettings(
    val manualRouting: Boolean = false,
    val manualProvider: String = LlmProvider.GEMINI.id,
    val modelGemini: String = "",
    val modelOpenRouter: String = "",
    val modelGroq: String = "",
    val lastGoodProvider: String = "",
    val lastGoodModel: String = "",
    val voiceId: String = "",
    val voiceModel: String = "eleven_v4",
    val useEmotionTags: Boolean = true,
    val localTtsFallback: Boolean = true,
    val animationIntensity: Float = 0.85f,
    val lipSyncSensitivity: Float = 1.0f,
    val idleSway: Boolean = true,
    val lowMotion: Boolean = false,
    val muted: Boolean = false,
    val proactiveEnabled: Boolean = true,
    val proactiveIdleSeconds: Int = 120,
    val promptProfileId: String = ""
) {
    fun modelFor(provider: LlmProvider): String = when (provider) {
        LlmProvider.GEMINI -> modelGemini
        LlmProvider.OPENROUTER -> modelOpenRouter
        LlmProvider.GROQ -> modelGroq
    }.trim().ifEmpty { provider.defaultModel }
}

/** One line of dialogue sent to an LLM. */
data class ChatMessage(val role: String, val content: String)

/** Parsed model reply. */
data class LlmReply(
    val text: String,
    val emotion: String,
    val provider: String,
    val model: String,
    val latencyMs: Long
)

/** Shared parser for emotion tags and inline delivery tags like [softly]. */
object ReplyParser {
    val EMOTIONS: List<String> = listOf("neutral", "happy", "shy", "thinking", "surprised")

    private val LEADING = Regex("^\\s*\\[\\s*([A-Za-z]{3,12})\\s*]\\s*")
    private val TAG = Regex("\\[\\s*[A-Za-z][A-Za-z _-]{0,24}\\s*]")

    /** Splits a leading emotion tag from the reply text. */
    fun splitEmotion(raw: String): Pair<String, String> {
        val trimmed = raw.trim()
        val match = LEADING.find(trimmed) ?: return "neutral" to trimmed
        val tag = match.groupValues[1].lowercase()
        if (tag !in EMOTIONS) return "neutral" to trimmed
        return tag to trimmed.substring(match.range.last + 1).trim()
    }

    /** Removes all bracket tags for display and local TTS. */
    fun stripTags(text: String): String = TAG.replace(text, "")
        .replace(Regex("\\s{2,}"), " ")
        .replace(Regex("\\s+([,.!?।;:])"), "$1")
        .trim()
}

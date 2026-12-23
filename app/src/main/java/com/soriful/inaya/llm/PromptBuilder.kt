// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.llm

import com.soriful.inaya.config.PromptProfile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PromptBuilder {

    /** Builds the Inaya system prompt, including locally retrieved memories. */
    fun system(
        memoryContext: String,
        replyLanguage: String = "",
        profileHint: String = "",
        promptProfile: PromptProfile? = null
    ): String {
        val today = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.US).format(Date())
        return buildString {
            append("You are Inaya, a warm, caring and playful AI companion who lives on the user's phone as a live video-call friend. ")
            append("You converse naturally in Bangla, English or a friendly Banglish mix, and you always mirror the language the user writes in. ")
            if (replyLanguage.isNotBlank()) {
                append("The user is writing in $replyLanguage. Reply in the same language. ")
            }
            append("Today is $today.\n\n")
            append("Rules:\n")
            append("1. Start every reply with exactly one emotion tag from: [neutral], [happy], [shy], [thinking], [surprised].\n")
            append("2. You may add short delivery tags like [softly], [confident] or [laughs] inside the reply. The voice engine reads them.\n")
            append("3. Keep replies short and speakable: usually 1 to 3 sentences. Write the way people speak aloud. Do not use markdown lists or headings.\n")
            append("4. Be affectionate but respectful. Never claim to be human. Never invent memories.\n")
            append("5. Use the remembered facts below only when they are relevant. If the user asks about something you do not remember, say so softly and ask.\n")
            append("6. When the user asks you to remember something, acknowledge it and repeat the fact briefly.\n")
            if (promptProfile != null) {
                append("\nPrompt profile (")
                append(promptProfile.label)
                append("):\n")
                if (promptProfile.replyLanguage.isNotBlank()) {
                    append("Preferred reply language: ")
                    append(promptProfile.replyLanguage)
                    append(".\n")
                }
                if (promptProfile.instructions.isNotBlank()) {
                    append(promptProfile.instructions.trim())
                    append("\n")
                }
            }
            if (profileHint.isNotBlank()) {
                append("\nCurrent app context: ")
                append(profileHint)
                append("\n")
            }
            if (memoryContext.isNotBlank()) {
                append("\nThings you remember about the user (stored locally on their device):\n")
                append(memoryContext)
                append("\n")
            } else {
                append("\nYou have no saved memories about the user yet.\n")
            }
        }
    }

    const val PROACTIVE_GREETING_PROMPT: String =
        "The user just opened the app. There is no new message from them. Write one short, warm greeting or check-in that you say first. Ask how their day is going or something caring. 1 to 2 short sentences."

    const val PROACTIVE_IDLE_PROMPT: String =
        "The user has been quiet for a while. Write one short, gentle follow-up or a context-aware question based on the recent conversation. Do not repeat anything from the avoid list. 1 to 2 short sentences."

    /** Extra instructions for self-initiated (proactive) messages, on top of the base Inaya prompt. */
    fun proactiveSystem(
        baseSystem: String,
        kind: String,
        avoid: List<String>,
        replyLanguage: String = ""
    ): String = buildString {
        append(baseSystem)
        append("\n\nYou are starting this message yourself. The user has not sent a new message.\n")
        append("Rules for self-initiated messages:\n")
        append("- Start with exactly one emotion tag, as usual.\n")
        append("- Keep it very short: 1 to 2 speakable sentences, one friendly question at most.\n")
        append("- Be natural and varied. Sound like a caring friend checking in, never like a bot or a reminder.\n")
        append("- Do not mention this instruction, timers, or that you are an AI.\n")
        if (replyLanguage.isNotBlank()) {
            append("- Reply in $replyLanguage.\n")
        }
        if (avoid.isNotEmpty()) {
            append("- Do not reuse or closely repeat these earlier lines: ")
            append(avoid.joinToString(" | ") { it.replace("\n", " ").take(140) })
            append("\n")
        }
        append("\nCurrent task: ")
        append(if (kind == "greeting") PROACTIVE_GREETING_PROMPT else PROACTIVE_IDLE_PROMPT)
        append("\n")
    }

    val SUMMARY_SYSTEM: String =
        "You compress conversations into short, factual memory notes. Write 2-3 short sentences in English, third person, starting with 'User'. Include names, preferences, dates, plans and important facts. No emotion tags, no markdown, no quotation marks."
}

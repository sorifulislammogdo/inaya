// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.data

import com.soriful.inaya.data.db.InayaDao
import com.soriful.inaya.data.db.MemoryEntity
import com.soriful.inaya.data.db.MemoryFts
import com.soriful.inaya.data.db.MessageEntity
import com.soriful.inaya.data.db.MessageFts
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.exp

/**
 * Local, on-device memory. Everything is stored in the Room database
 * (memories + chat messages) with FTS4 indexes for fast search.
 */
class MemoryRepository(private val dao: InayaDao) {

    val memories: Flow<List<MemoryEntity>> = dao.observeMemories()
    val memoryCount: Flow<Int> = dao.observeMemoryCount()

    // ------------------------------------------------------------------
    // CRUD
    // ------------------------------------------------------------------
    suspend fun add(content: String, category: String, source: String = "auto"): Long {
        val clean = content.trim().replace(Regex("\\s+"), " ").take(500)
        if (clean.length < 2) return -1
        val now = System.currentTimeMillis()
        val existing = dao.findMemoryByNormalized(clean.lowercase(Locale.ROOT))
        if (existing != null) {
            val updated = existing.copy(content = clean, updatedAt = now, source = source)
            dao.updateMemory(updated)
            dao.upsertMemoryFts(MemoryFts(updated.id, updated.content))
            return updated.id
        }
        val id = dao.insertMemory(
            MemoryEntity(content = clean, category = category, createdAt = now, updatedAt = now, source = source)
        )
        dao.upsertMemoryFts(MemoryFts(id, clean))
        return id
    }

    suspend fun update(id: Long, content: String, category: String) {
        val clean = content.trim().replace(Regex("\\s+"), " ").take(500)
        if (clean.length < 2) return
        val existing = dao.memoryById(id) ?: return
        val updated = existing.copy(content = clean, category = category, updatedAt = System.currentTimeMillis(), source = "user")
        dao.updateMemory(updated)
        dao.upsertMemoryFts(MemoryFts(id, clean))
    }

    suspend fun delete(id: Long) {
        dao.deleteMemoryById(id)
        dao.deleteMemoryFts(id)
    }

    suspend fun setPinned(id: Long, pinned: Boolean) {
        val existing = dao.memoryById(id) ?: return
        dao.updateMemory(existing.copy(pinned = pinned, updatedAt = System.currentTimeMillis()))
    }

    suspend fun clearAll() {
        dao.clearMemories()
        dao.clearMemoryFts()
    }

    // ------------------------------------------------------------------
    // Search + ranking
    // ------------------------------------------------------------------
    suspend fun search(query: String, limit: Int = 6): List<MemoryEntity> {
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return emptyList()
        val match = tokens.joinToString(" OR ") { "$it*" }
        var candidates = runCatching { dao.searchMemoryFts(match, 80) }.getOrDefault(emptyList())
        if (candidates.isEmpty()) {
            // Fallback for partial words and scripts the tokenizer splits oddly.
            val like = "%${tokens.first()}%"
            candidates = runCatching { dao.searchMemoryLike(like, 60) }.getOrDefault(emptyList())
        }
        val now = System.currentTimeMillis()
        return candidates
            .map { it to score(it, tokens, now) }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    suspend fun searchHistory(query: String, limit: Int = 60): List<MemoryEntity> = emptyList()

    /** Builds the MEMORY block injected into the LLM system prompt. Pinned facts come first. */
    suspend fun buildContext(query: String): String {
        val merged = LinkedHashMap<Long, MemoryEntity>()
        dao.pinnedMemories(8).forEach { merged[it.id] = it }
        search(query, 6).forEach { if (merged.size < 12) merged[it.id] = it }
        val core = ArrayList<MemoryEntity>()
        core.addAll(dao.memoriesByCategory("language", 2))
        core.addAll(dao.memoriesByCategory("identity", 4))
        core.addAll(dao.memoriesByCategory("pref", 4))
        core.addAll(dao.memoriesByCategory("routine", 3))
        core.addAll(dao.memoriesByCategory("explicit", 4))
        core.addAll(dao.memoriesByCategory("date", 3))
        core.sortedByDescending { it.updatedAt }.forEach { if (merged.size < 12 && !merged.containsKey(it.id)) merged[it.id] = it }
        if (merged.isEmpty()) return ""
        return merged.values.joinToString("\n") {
            val pin = if (it.pinned) " pinned" else ""
            "- [$pin${it.category}] ${it.content}"
        }
    }

    /** Recent conversation summaries, used as extra context. */
    suspend fun recentSummaries(limit: Int = 2): List<MemoryEntity> = dao.memoriesByCategory("summary", limit)

    private fun tokenize(text: String): List<String> {
        val raw = text.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+"))
        return raw.filter { it.length >= 2 && it !in STOP_WORDS }.distinct().take(12)
    }

    private fun score(m: MemoryEntity, tokens: List<String>, now: Long): Double {
        val content = m.content.lowercase(Locale.ROOT)
        var s = 0.0
        for (t in tokens) {
            if (content.contains(t)) s += 3.0
            else if (t.length >= 6 && content.contains(t.take(4))) s += 1.0
            if (m.category.lowercase(Locale.ROOT).contains(t)) s += 1.0
        }
        val ageDays = ((now - m.updatedAt).coerceAtLeast(0L)) / 86_400_000.0
        s += 1.2 * exp(-ageDays / 21.0)
        if (m.category == "identity" || m.category == "explicit") s += 0.4
        if (m.pinned) s += 1.5
        return s
    }

    // ------------------------------------------------------------------
    // Automatic fact extraction (runs locally after every user message)
    // ------------------------------------------------------------------
    private data class Rule(
        val regex: Regex,
        val category: String,
        val build: (MatchResult) -> String?
    )

    private val rules: List<Rule> = listOf(
        // Structured memory: language, preferences and routines.
        Rule(Regex("(?:\\bmy (?:preferred |primary )?language is|\\bi speak|\\bi talk in|\\bi prefer to (?:speak|talk|write) in)\\s+(Bangla|Bengali|English|Banglish|Hindi|Urdu|Arabic)\\b", RegexOption.IGNORE_CASE), "language") { m ->
            "User prefers to speak in ${clean(m.groupValues[1])}"
        },
        Rule(Regex("আমার\\s+ভাষা\\s+([^\\n।]{2,30})"), "language") { m ->
            "User prefers to speak in ${clean(m.groupValues[1])}"
        },
        Rule(Regex("আমি\\s+(বাংলায়|ইংরেজিতে|বাংলিশে|বাংলা|ইংরেজি|ইংলিশ)\\s*(?:কথা\\s*বলি|বলি|লিখি|কথা\\s*বলতে\\s*পছন্দ\\s*করি)?"), "language") { m ->
            "User prefers to speak in ${clean(m.groupValues[1])}"
        },
        Rule(Regex("(?:\\bevery (?:day|morning|evening|night)\\b|\\bdaily\\b|\\busually\\b|\\bnormally\\b)[,]?\\s*i\\s+([^\\n]{3,120})", RegexOption.IGNORE_CASE), "routine") { m ->
            "Routine: User ${sentence(m.groupValues[1])}"
        },
        Rule(Regex("\\bi\\s+(wake up|get up|go to bed|go to sleep|have breakfast|have lunch|have dinner|pray|exercise|walk)\\s+(?:at|around|by|early|late)\\b([^\\n]{0,60})", RegexOption.IGNORE_CASE), "routine") { m ->
            "Routine: User ${m.groupValues[1].lowercase(Locale.ROOT)} ${clean(m.groupValues[2])}".trim()
        },
        Rule(Regex("(?:প্রতিদিন|সাধারণত|সবসময়)\\s+আমি\\s+([^।\\n]{3,100})"), "routine") { m ->
            "Routine: User ${clean(m.groupValues[1])}"
        },
        Rule(Regex("\\bi prefer\\s+([^\\n]{2,80})", RegexOption.IGNORE_CASE), "pref") { m ->
            "User prefers ${clean(m.groupValues[1])}"
        },
        Rule(Regex("আমার\\s+নাম\\s+(?:হলো\\s+|হচ্ছে\\s+)?([^\\n,.;।!?]{2,40})"), "identity") { m ->
            "User's name is ${clean(m.groupValues[1])}".takeIf { validName(clean(m.groupValues[1])) }
        },
        Rule(Regex("আমাকে\\s+([^\\n,.;।!?]{2,40}?)\\s+(?:বলো|বলবেন|ডাকো|ডাকবেন)"), "identity") { m ->
            "User's name is ${clean(m.groupValues[1])}".takeIf { validName(clean(m.groupValues[1])) }
        },
        Rule(Regex("(?:amar\\s+nam|amar\\s+naam)\\s+(?:holo\\s+|hocche\\s+)?([^\\n,.;!?]{2,40})", RegexOption.IGNORE_CASE), "identity") { m ->
            "User's name is ${clean(m.groupValues[1])}".takeIf { validName(clean(m.groupValues[1])) }
        },
        Rule(Regex("\\bmy name is\\s+([^\\n]{2,60})", RegexOption.IGNORE_CASE), "identity") { m ->
            "User's name is ${clean(m.groupValues[1])}".takeIf { validName(clean(m.groupValues[1])) }
        },
        Rule(Regex("\\bcall me\\s+([^\\n]{2,40})", RegexOption.IGNORE_CASE), "identity") { m ->
            "User's name is ${clean(m.groupValues[1])}".takeIf { validName(clean(m.groupValues[1])) }
        },
        Rule(Regex("(?:মনে\\s+রাখো|মনে\\s+রেখো|মনে\\s+রাখবেন)[:,]?\\s*([^\\n]{4,200})"), "explicit") { m ->
            "Remember: ${sentence(m.groupValues[1])}"
        },
        Rule(Regex("\\b(?:remember|don't forget|do not forget)(?: that| this)?[:,\\s]+([^\\n]{4,200})", RegexOption.IGNORE_CASE), "explicit") { m ->
            "Remember: ${sentence(m.groupValues[1])}"
        },
        Rule(Regex("আমার\\s+প্রিয়\\s+([^\\n।]{2,30}?)\\s+(?:হলো|হচ্ছে|টি)\\s*([^\\n।]{2,60})"), "pref") { m ->
            "User's favorite ${clean(m.groupValues[1])} is ${clean(m.groupValues[2])}"
        },
        Rule(Regex("\\bmy favou?rite\\s+([a-z\\s]{2,24}?)\\s+is\\s+([^\\n]{2,60})", RegexOption.IGNORE_CASE), "pref") { m ->
            "User's favorite ${clean(m.groupValues[1]).lowercase(Locale.ROOT)} is ${clean(m.groupValues[2])}"
        },
        Rule(Regex("\\bmy birthday is\\s+(?:on\\s+)?([^\\n]{3,60})", RegexOption.IGNORE_CASE), "date") { m ->
            "User's birthday is ${clean(m.groupValues[1])}"
        },
        Rule(Regex("\\bi(?:'m| am) (\\d{1,3}) years old\\b", RegexOption.IGNORE_CASE), "fact") { m ->
            "User is ${m.groupValues[1]} years old"
        },
        Rule(Regex("\\bi (?:really |also )?(?:hate|dislike|don't like|do not like)\\s+([^\\n]{2,80})", RegexOption.IGNORE_CASE), "pref") { m ->
            "User dislikes ${clean(m.groupValues[1])}"
        },
        Rule(Regex("আমি\\s+([^\\n।]{2,60}?)\\s+পছন্দ\\s+করি\\s+না"), "pref") { m ->
            "User dislikes ${clean(m.groupValues[1])}"
        },
        Rule(Regex("\\bi (?:really |also )?(?:like|love|enjoy)\\s+([^\\n]{2,80})", RegexOption.IGNORE_CASE), "pref") { m ->
            "User likes ${clean(m.groupValues[1])}"
        },
        Rule(Regex("আমি\\s+([^\\n।]{2,60}?)\\s+(?:খুব\\s+|বেশ\\s+)?(?:পছন্দ\\s+করি|ভালোবাসি|ভালো\\s+লাগে)"), "pref") { m ->
            "User likes ${clean(m.groupValues[1])}"
        },
        Rule(Regex("\\bi live in\\s+([^\\n]{2,60})", RegexOption.IGNORE_CASE), "fact") { m ->
            "User lives in ${clean(m.groupValues[1])}"
        },
        Rule(Regex("\\bi(?:'m| am) from\\s+([^\\n]{2,60})", RegexOption.IGNORE_CASE), "fact") { m ->
            "User is from ${clean(m.groupValues[1])}"
        },
        Rule(Regex("\\bi work (as|at|for)\\s+([^\\n]{2,80})", RegexOption.IGNORE_CASE), "fact") { m ->
            "User works ${m.groupValues[1].lowercase(Locale.ROOT)} ${clean(m.groupValues[2])}"
        },
        Rule(Regex("\\bi study\\s+([^\\n]{2,80})", RegexOption.IGNORE_CASE), "fact") { m ->
            "User studies ${clean(m.groupValues[1])}"
        }
    )

    /** Extracts facts, preferences, names and dates from a user message. */
    suspend fun extractFromUserText(text: String): Int {
        if (text.isBlank() || text.length > 2000) return 0
        val sentences = text.split(Regex("(?<=[.!?।])\\s+|\\n+"))
            .map { it.trim() }
            .filter { it.length >= 5 }
        val found = LinkedHashMap<String, Pair<String, String>>()
        for (s in sentences) {
            if (s.endsWith("?") || s.endsWith("?")) continue
            for (rule in rules) {
                val m = rule.regex.find(s) ?: continue
                val built = rule.build(m)?.let { clean(it) }?.takeIf { it.length in 4..260 } ?: continue
                found.putIfAbsent(built.lowercase(Locale.ROOT), built to rule.category)
                break
            }
        }
        var added = 0
        for ((_, pair) in found) {
            val id = add(pair.first, pair.second, "auto")
            if (id > 0) added++
        }
        return added
    }

    private fun clean(s: String): String = s.trim()
        .trim('"', '\'', '“', '”', ' ', ',', ';', ':', '।')
        .replace(Regex("\\s+"), " ")

    private fun sentence(s: String): String {
        val c = clean(s)
        return c.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
    }

    private fun validName(s: String): Boolean {
        if (s.length !in 2..40) return false
        if (s.split(" ").size > 4) return false
        val lower = s.lowercase(Locale.ROOT)
        return lower !in NAME_BLACKLIST && !lower.contains("?")
    }

    // ------------------------------------------------------------------
    // Backup (export / import JSON)
    // ------------------------------------------------------------------
    suspend fun exportJson(): String {
        val mems = dao.allMemoriesOnce()
        val msgs = dao.allMessagesOnce()
        val root = JSONObject()
        root.put("app", "Inaya")
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("memories", JSONArray().apply {
            mems.forEach { m ->
                put(JSONObject()
                    .put("content", m.content)
                    .put("category", m.category)
                    .put("source", m.source)
                    .put("createdAt", m.createdAt)
                    .put("updatedAt", m.updatedAt)
                    .put("pinned", m.pinned))
            }
        })
        root.put("messages", JSONArray().apply {
            msgs.filter { it.role == "user" || it.role == "assistant" }.forEach { m ->
                put(JSONObject()
                    .put("role", m.role)
                    .put("content", m.content)
                    .put("emotion", m.emotion ?: JSONObject.NULL)
                    .put("provider", m.provider ?: JSONObject.NULL)
                    .put("model", m.model ?: JSONObject.NULL)
                    .put("createdAt", m.createdAt))
            }
        })
        return root.toString(2)
    }

    /** Returns (memories added, messages added). */
    suspend fun importJson(json: String): Pair<Int, Int> {
        val root = JSONObject(json)
        var memAdded = 0
        var msgAdded = 0
        val now = System.currentTimeMillis()
        val mems = root.optJSONArray("memories")
        if (mems != null) {
            for (i in 0 until mems.length()) {
                val o = mems.optJSONObject(i) ?: continue
                val content = o.optString("content").trim()
                if (content.length < 2) continue
                val category = o.optString("category", "note").ifBlank { "note" }
                val existing = dao.findMemoryByNormalized(content.lowercase(Locale.ROOT))
                if (existing == null) {
                    val id = dao.insertMemory(
                        MemoryEntity(
                            content = content,
                            category = category,
                            createdAt = o.optLong("createdAt", now),
                            updatedAt = o.optLong("updatedAt", now),
                            source = "import",
                            pinned = o.optBoolean("pinned", false)
                        )
                    )
                    dao.upsertMemoryFts(MemoryFts(id, content.take(4000)))
                    memAdded++
                }
            }
        }
        val msgs = root.optJSONArray("messages")
        if (msgs != null) {
            for (i in 0 until msgs.length()) {
                val o = msgs.optJSONObject(i) ?: continue
                val role = o.optString("role")
                if (role != "user" && role != "assistant") continue
                val content = o.optString("content").trim()
                if (content.isEmpty()) continue
                val id = dao.insertMessage(
                    MessageEntity(
                        role = role,
                        content = content,
                        emotion = o.optString("emotion").ifBlank { null },
                        provider = o.optString("provider").ifBlank { null },
                        model = o.optString("model").ifBlank { null },
                        createdAt = o.optLong("createdAt", now)
                    )
                )
                dao.upsertMessageFts(MessageFts(id, content.take(4000)))
                msgAdded++
            }
        }
        return memAdded to msgAdded
    }

    companion object {
        const val CATEGORIES = "identity,language,pref,routine,date,fact,explicit,summary,note"

        private val STOP_WORDS = setOf(
            "the", "and", "you", "your", "yours", "are", "was", "were", "have", "has", "had",
            "what", "when", "where", "who", "how", "why", "did", "does", "do", "is", "am", "to",
            "of", "in", "on", "at", "for", "with", "my", "me", "i", "a", "an", "it", "this",
            "that", "about", "tell", "remember", "know", "please", "can", "could", "would",
            "will", "from", "about", "our", "we", "they", "them", "he", "she", "his", "her",
            "এবং", "আমি", "তুমি", "কি", "কী", "করে", "হয়", "থেকে", "জন্য", "সাথে", "একটা", "আছে"
        )

        private val NAME_BLACKLIST = setOf(
            "sorry", "fine", "good", "ok", "okay", "here", "back", "not", "so", "very", "too",
            "happy", "sad", "tired", "hungry", "busy", "ready", "sure", "done", "home"
        )
    }
}

package io.github.mikamakescode.tudu.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.io.IOException
import java.time.Instant

/** One journal page: what was written on a day, and how it felt. See backend/app/journal_routes.py. */
@Serializable
data class JournalPage(
    val day: String,
    /** An emoji, or "my:<id>" for an own painted one; empty when not set. */
    val mood: String = "",
    val text: String = "",
    val created_at: String = "",
    val updated_at: String = "",
)

@Serializable
data class JournalDraft(val mood: String, val text: String)

/** How the day felt, from great to rough. Any other emoji can be picked too. */
val MOODS = listOf("😄" to "Great", "🙂" to "Good", "😐" to "Okay", "😕" to "Low", "😢" to "Rough")

/** Gentle things to write about, one picked for each day (same list as the web app). */
val JOURNAL_PROMPTS = listOf(
    "What made you smile today?",
    "Three small good things from today.",
    "What did you get done that you are proud of?",
    "What was hard today, and how did you handle it?",
    "Who did you talk to today, and what stayed with you?",
    "What are you looking forward to?",
    "What did you notice outside today?",
    "What would you like to remember about today in a year?",
    "What drained your energy today? What gave you energy?",
    "What did you learn today?",
    "What are you grateful for right now?",
    "How did you take care of yourself today?",
    "What is on your mind that you want to put down?",
    "What would make tomorrow a good day?",
    "Describe today in three words, then explain them.",
    "What did you eat today that was good?",
    "Something kind you did, or someone did for you.",
    "What is one thing you could let go of?",
    "What surprised you today?",
    "Where were you happiest today?",
    "What song, book or show fits your mood today?",
    "Write a short note to yourself a week from now.",
    "What did the weather, the plants or the pets get up to today?",
    "What are you worried about, and what can you actually do about it?",
)

fun journalPrompt(day: String, shift: Int = 0): String {
    var h = 0L
    for (c in day) h = (h * 31 + c.code) and 0xFFFFFFFFL
    return JOURNAL_PROMPTS[((h + shift) % JOURNAL_PROMPTS.size).toInt()]
}

fun wordCount(text: String): Int = text.split(Regex("\\s+")).count { it.isNotEmpty() }

/**
 * The journal, kept on the phone so it opens and can be written offline. Pages written
 * here wait in journal-unsent.json until the server has them.
 */
object Journal {
    private val _pages = MutableStateFlow<List<JournalPage>>(emptyList())
    val pages: StateFlow<List<JournalPage>> = _pages
    private val _unsent = MutableStateFlow<Map<String, JournalDraft>>(emptyMap())
    val unsent: StateFlow<Map<String, JournalDraft>> = _unsent
    private var file: File? = null
    private var unsentFile: File? = null
    private val lock = Mutex()
    private val pageList = ListSerializer(JournalPage.serializer())
    private val draftMap = MapSerializer(String.serializer(), JournalDraft.serializer())

    fun init(context: Context) {
        val f = File(context.filesDir, "journal.json").also { file = it }
        val u = File(context.filesDir, "journal-unsent.json").also { unsentFile = it }
        if (f.exists()) runCatching { _pages.value = json.decodeFromString(pageList, f.readText()) }
        if (u.exists()) runCatching { _unsent.value = json.decodeFromString(draftMap, u.readText()) }
    }

    fun page(day: String): JournalPage? = _pages.value.find { it.day == day }

    private fun savePages(list: List<JournalPage>) {
        _pages.value = list.sortedByDescending { it.day }
        file?.let { f -> runCatching { f.writeText(json.encodeToString(pageList, _pages.value)) } }
    }

    private fun saveUnsent(map: Map<String, JournalDraft>) {
        _unsent.value = map
        unsentFile?.let { f -> runCatching { if (map.isEmpty()) f.delete() else f.writeText(json.encodeToString(draftMap, map)) } }
    }

    /** The page as it is now, shown at once and sent with [flush]. */
    @Synchronized
    fun edit(day: String, mood: String, text: String) {
        val now = Instant.now().toString()
        val old = page(day)
        val rest = _pages.value.filter { it.day != day }
        savePages(if (mood.isBlank() && text.isBlank()) rest else rest + JournalPage(day, mood, text, old?.created_at ?: now, now))
        saveUnsent(_unsent.value + (day to JournalDraft(mood, text)))
    }

    /** Send waiting pages, then fetch them all. Returns an error message, or null. */
    suspend fun sync(api: Api): String? {
        flush(api)?.let { return it }
        return try {
            val fresh = api.journal()
            val waiting = _unsent.value
            val merged = fresh.filter { it.day !in waiting } +
                waiting.map { (day, d) -> JournalPage(day, d.mood, d.text, page(day)?.created_at ?: "", page(day)?.updated_at ?: "") }
            savePages(merged.filter { it.mood.isNotBlank() || it.text.isNotBlank() })
            null
        } catch (e: AuthException) {
            throw e
        } catch (e: Exception) {
            e.message ?: "Couldn't reach the server"
        }
    }

    /** Send the pages written here. Returns an error message, or null when all went. */
    suspend fun flush(api: Api): String? {
        lock.withLock {
            for ((day, d) in _unsent.value) {
            try {
                api.writeJournal(day, d.mood, d.text)
            } catch (e: AuthException) {
                throw e
            } catch (e: IOException) {
                return "Offline: kept on this phone, sent later"
            } catch (e: ServerException) {
                return e.message
            }
            // Forget it only if nothing newer was written while it was on its way.
            synchronized(this) { if (_unsent.value[day] == d) saveUnsent(_unsent.value - day) }
            }
        }
        return null
    }

    /** Replace the pages kept here (screenshots and tests). */
    fun set(list: List<JournalPage>) = savePages(list)

    /** On logout: a diary stays private to its account. */
    fun clear() {
        savePages(emptyList())
        saveUnsent(emptyMap())
    }
}

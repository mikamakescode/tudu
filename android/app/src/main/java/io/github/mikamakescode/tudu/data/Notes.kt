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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.time.Instant

@Serializable
data class NoteShare(val user_id: Long, val username: String = "", val can_edit: Boolean = false)

/** A note: a page of Markdown. See backend/app/note_routes.py. */
@Serializable
data class Note(
    val id: Long = 0,
    val uid: String,
    val title: String = "",
    val body: String = "",
    val icon: String = "",
    val notebook: String = "",
    val pinned: Boolean = false,
    val project_id: Long? = null,
    val version: Int = 1,
    val trashed: Boolean = false,
    val owner_id: Long = 0,
    val owner: String = "",
    val mine: Boolean = true,
    val can_edit: Boolean = true,
    val shares: List<NoteShare> = emptyList(),
    val updated_by: String = "",
    val created_at: String = "",
    val updated_at: String = "",
    val merge: String = "",
    val merged_with: String = "",
)

/** What was changed on this phone and not sent yet. Null fields are unchanged. */
@Serializable
data class NoteChange(
    val uid: String,
    val isNew: Boolean = false,
    /** The version the change was made from, so the server can merge others' writing in. */
    val base: Int? = null,
    val title: String? = null,
    val body: String? = null,
    val icon: String? = null,
    val notebook: String? = null,
    val pinned: Boolean? = null,
    /** 0 = no project. */
    val project_id: Long? = null,
)

/**
 * Notes, kept on the phone so they open at once and can be written offline. Changes wait in
 * notes-unsent.json and go to the server quietly in the background (and with every sync).
 * Nothing about syncing ever covers the screen.
 */
object Notes {
    private val _list = MutableStateFlow<List<Note>>(emptyList())
    val list: StateFlow<List<Note>> = _list
    private val _unsent = MutableStateFlow<Map<String, NoteChange>>(emptyMap())
    val unsent: StateFlow<Map<String, NoteChange>> = _unsent
    /** Set when someone else's words were merged into a note sent from here. */
    val merged = MutableStateFlow<String?>(null)
    private var file: File? = null
    private var unsentFile: File? = null
    private val lock = Mutex()
    private val noteList = ListSerializer(Note.serializer())
    private val changeMap = MapSerializer(String.serializer(), NoteChange.serializer())

    fun init(context: Context) {
        val f = File(context.filesDir, "notes.json").also { file = it }
        val u = File(context.filesDir, "notes-unsent.json").also { unsentFile = it }
        if (f.exists()) runCatching { _list.value = json.decodeFromString(noteList, f.readText()) }
        if (u.exists()) runCatching { _unsent.value = json.decodeFromString(changeMap, u.readText()) }
    }

    fun note(uid: String): Note? = _list.value.find { it.uid == uid }
    fun findByTitle(title: String): Note? = _list.value.find { it.title.trim().equals(title.trim(), ignoreCase = true) }
    fun notebooks(): List<String> = _list.value.filter { it.mine && it.notebook.isNotBlank() }.map { it.notebook }.distinct().sorted()
    fun backlinks(n: Note): List<Note> {
        val t = n.title.trim()
        if (t.isEmpty()) return emptyList()
        return _list.value.filter { it.uid != n.uid && linksOf(it.body).any { l -> l.equals(t, ignoreCase = true) } }
    }

    private fun saveList(list: List<Note>) {
        _list.value = list
        file?.let { f -> runCatching { f.writeText(json.encodeToString(noteList, list)) } }
    }

    private fun saveUnsent(map: Map<String, NoteChange>) {
        _unsent.value = map
        unsentFile?.let { f -> runCatching { if (map.isEmpty()) f.delete() else f.writeText(json.encodeToString(changeMap, map)) } }
    }

    private fun put(n: Note) {
        val list = _list.value
        val at = list.indexOfFirst { it.uid == n.uid }
        saveList(if (at >= 0) list.toMutableList().also { it[at] = n } else listOf(n) + list)
    }

    private fun applyTo(n: Note, c: NoteChange): Note = n.copy(
        title = c.title ?: n.title,
        body = c.body ?: n.body,
        icon = c.icon ?: n.icon,
        notebook = c.notebook ?: n.notebook,
        pinned = c.pinned ?: n.pinned,
        project_id = c.project_id?.let { if (it == 0L) null else it } ?: n.project_id,
    )

    private fun merge(old: NoteChange?, c: NoteChange): NoteChange = if (old == null) c else old.copy(
        title = c.title ?: old.title,
        body = c.body ?: old.body,
        icon = c.icon ?: old.icon,
        notebook = c.notebook ?: old.notebook,
        pinned = c.pinned ?: old.pinned,
        project_id = c.project_id ?: old.project_id,
    )

    private val random = SecureRandom()
    private fun newUid(): String = "a" + ByteArray(8).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /** A new note, there at once. */
    @Synchronized
    fun create(title: String = "", body: String = "", notebook: String = "", projectId: Long? = null): Note {
        val now = Instant.now().toString()
        val n = Note(uid = newUid(), title = title, body = body, notebook = notebook, project_id = projectId, created_at = now, updated_at = now)
        saveList(listOf(n) + _list.value)
        saveUnsent(_unsent.value + (n.uid to NoteChange(n.uid, isNew = true, title = title, body = body, notebook = notebook, project_id = projectId)))
        return n
    }

    /** Change a note here at once; [flush] sends it. */
    @Synchronized
    fun edit(uid: String, change: NoteChange) {
        val n = note(uid) ?: return
        val text = change.title != null || change.body != null
        put(applyTo(n, change).copy(updated_at = if (text) Instant.now().toString() else n.updated_at))
        val old = _unsent.value[uid] ?: NoteChange(uid, base = n.version)
        saveUnsent(_unsent.value + (uid to merge(old, change)))
    }

    /** Send what's waiting, then fetch all notes. Returns an error message, or null. */
    suspend fun sync(api: Api): String? {
        flush(api)?.let { return it }
        return try {
            val fresh = api.notes()
            val waiting = _unsent.value
            val merged = fresh.map { n -> waiting[n.uid]?.let { applyTo(n, it) } ?: n } +
                waiting.values.filter { c -> c.isNew && fresh.none { it.uid == c.uid } }.mapNotNull { note(it.uid) }
            saveList(merged)
            null
        } catch (e: AuthException) {
            throw e
        } catch (e: Exception) {
            e.message ?: "Couldn't reach the server"
        }
    }

    /** Fetch one open note again, so others' writing shows up. */
    suspend fun refreshOne(api: Api, uid: String) {
        val n = note(uid) ?: return
        if (n.id <= 0 || uid in _unsent.value) return
        runCatching { api.note(n.id) }.getOrNull()?.let { fresh -> if (uid !in _unsent.value) put(fresh) }
    }

    /** Send the changes made here. Returns an error message, or null when all went. */
    suspend fun flush(api: Api): String? {
        lock.withLock {
            for ((uid, c) in _unsent.value) {
                val local = note(uid)
                val fresh = try {
                    if (c.isNew || local == null || local.id <= 0) api.createNote(c)
                    else api.updateNote(local.id, c)
                } catch (e: AuthException) {
                    throw e
                } catch (e: IOException) {
                    return "Offline: kept on this phone, sent later"
                } catch (e: ServerException) {
                    return e.message
                }
                synchronized(this) {
                    val now = _unsent.value[uid]
                    if (now == c) {
                        saveUnsent(_unsent.value - uid)
                        put(fresh)
                        when (fresh.merge) {
                            "merged" -> merged.value = "${fresh.merged_with.ifEmpty { "Someone" }} was writing here too: both of your changes are kept."
                            "conflict" -> merged.value = "You and ${fresh.merged_with.ifEmpty { "someone" }} changed the same lines at once: both versions are kept, one under the other."
                        }
                    } else if (now != null) {
                        // More was written meanwhile: send that from the same starting point next.
                        saveUnsent(_unsent.value + (uid to now.copy(isNew = false, base = if (c.isNew) fresh.version else (c.base ?: fresh.version))))
                        put(applyTo(fresh, now))
                    }
                }
            }
        }
        return null
    }

    suspend fun remove(api: Api, uid: String): Note? {
        val n = note(uid) ?: return null
        val wasNew = _unsent.value[uid]?.isNew == true
        synchronized(this) {
            saveList(_list.value.filter { it.uid != uid })
            saveUnsent(_unsent.value - uid)
        }
        if (!wasNew && n.id > 0) api.deleteNote(n.id)
        return n
    }

    suspend fun restore(api: Api, id: Long) {
        put(api.restoreNote(id))
    }

    suspend fun share(api: Api, uid: String, shares: List<NoteShare>) {
        if (note(uid)?.id?.let { it <= 0 } == true) flush(api)
        val n = note(uid) ?: return
        val fresh = api.shareNote(n.id, shares)
        put(n.copy(shares = fresh.shares))
    }

    /** Replace the notes kept here (screenshots and tests). */
    fun set(list: List<Note>) = saveList(list)

    /** On logout: notes stay private to their account. */
    fun clear() {
        saveList(emptyList())
        saveUnsent(emptyMap())
    }
}

fun NoteChange.toJson(): JsonObject = buildJsonObject {
    title?.let { put("title", it) }
    body?.let { put("body", it) }
    icon?.let { put("icon", it) }
    notebook?.let { put("notebook", it) }
    pinned?.let { put("pinned", it) }
    project_id?.let { put("project_id", it) }
}

// ---------- Markdown helpers (the same rules as frontend/src/lib/markdown.ts) ----------

val CHECK_LINE = Regex("^(\\s*)[-*+] \\[( |x|X)\\] ?(.*)$")
val BULLET_LINE = Regex("^(\\s*)[-*+] (.*)$")
val NUMBER_LINE = Regex("^(\\s*)(\\d+)[.)] (.*)$")
val HEADING_LINE = Regex("^(#{1,3}) (.*)$")
val QUOTE_LINE = Regex("^> ?(.*)$")
private val TAG = Regex("(?:^|[\\s(])#([\\p{L}\\p{N}_-]*\\p{L}[\\p{L}\\p{N}_-]*)")
private val WIKI = Regex("\\[\\[([^\\]\\n]{1,300})\\]\\]")

fun tagsOf(text: String): List<String> = TAG.findAll(text).map { it.groupValues[1].lowercase() }.distinct().toList()
fun linksOf(text: String): List<String> = WIKI.findAll(text).map { it.groupValues[1].trim() }.toList()

/** Tick or untick the checklist item on [line]. */
fun toggleCheck(text: String, line: Int): String {
    val lines = text.split("\n").toMutableList()
    val m = CHECK_LINE.find(lines.getOrNull(line) ?: return text) ?: return text
    lines[line] = lines[line].replaceFirst(Regex("\\[( |x|X)\\]"), if (m.groupValues[2] == " ") "[x]" else "[ ]")
    return lines.joinToString("\n")
}

/** A line's words without its Markdown marks, e.g. for a task's title. */
fun plainLine(line: String): String {
    var s = line
    CHECK_LINE.find(s)?.let { s = it.groupValues[3] } ?: BULLET_LINE.find(s)?.let { s = it.groupValues[2] }
        ?: NUMBER_LINE.find(s)?.let { s = it.groupValues[3] } ?: HEADING_LINE.find(s)?.let { s = it.groupValues[2] }
        ?: QUOTE_LINE.find(s)?.let { s = it.groupValues[1] }
    return s.replace(WIKI) { it.groupValues[1] }
        .replace(Regex("\\[([^\\]]+)\\]\\([^)]+\\)")) { it.groupValues[1] }
        .replace(Regex("[*_~=`]"), "").trim()
}

fun noteSnippet(text: String, n: Int = 120): String {
    val flat = text.split("\n").filter { !it.startsWith("```") }.map(::plainLine).filter { it.isNotEmpty() }.joinToString(" · ")
    return if (flat.length > n) flat.take(n) + "…" else flat
}

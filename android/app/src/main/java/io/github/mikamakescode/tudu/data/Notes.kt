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
import io.github.mikamakescode.tudu.tr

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
    /** The text stays covered, here and in lists and previews, until someone asks to see it. */
    val hidden: Boolean = false,
    /** "" for a page, "canvas" for a board of cards (JSON Canvas in the body). */
    val kind: String = "",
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

/** Shown in place of the text of a note whose contents are hidden. */
val HIDDEN_TEXT = tr("🙈 Contents hidden")

/** What was changed on this phone and not sent yet. Null fields are unchanged. */
@Serializable
data class NoteChange(
    val uid: String,
    val isNew: Boolean = false,
    /** The version the change was made from, so the server can merge others' writing in. */
    val base: Int? = null,
    /** The same until everything is sent, so the server knows a later save continues an earlier one. */
    val writer: String? = null,
    val title: String? = null,
    val body: String? = null,
    val icon: String? = null,
    val notebook: String? = null,
    val pinned: Boolean? = null,
    val hidden: Boolean? = null,
    /** 0 = no project. */
    val project_id: Long? = null,
    /** Only when the note is made. */
    val kind: String? = null,
)

/** A picture or file attached to notes. See backend/app/note_vault.py. */
@Serializable
data class NoteFile(val id: Long, val name: String, val mime: String = "", val size: Long = 0, val owner_id: Long = 0)

const val DAILY_FOLDER = "Daily notes"
const val TEMPLATE_FOLDER = "Templates"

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
    /** Counts saves, and at which one each note was last sent: an answer asked for before that is old news. */
    @Volatile private var saves = 0
    private val savedAt = java.util.concurrent.ConcurrentHashMap<String, Int>()
    private val noteList = ListSerializer(Note.serializer())
    private val changeMap = MapSerializer(String.serializer(), NoteChange.serializer())

    fun init(context: Context) {
        val f = File(context.filesDir, "notes.json").also { file = it }
        val u = File(context.filesDir, "notes-unsent.json").also { unsentFile = it }
        if (f.exists()) runCatching { _list.value = json.decodeFromString(noteList, f.readText()) }
        if (u.exists()) runCatching { _unsent.value = json.decodeFromString(changeMap, u.readText()) }
    }

    /** Folder paths like "Home/Garden": saved ones plus every folder a note is in. */
    private val _folders = MutableStateFlow<List<String>>(emptyList())
    val folders: StateFlow<List<String>> = _folders
    /** Attached files by owner (0 = mine); a shared note's pictures are its owner's. */
    private val _files = MutableStateFlow<Map<Long, List<NoteFile>>>(emptyMap())
    val files: StateFlow<Map<Long, List<NoteFile>>> = _files

    fun note(uid: String): Note? = _list.value.find { it.uid == uid }

    /** The names a note answers to in [[links]]: its title, "Folder/Title" and its aliases. */
    fun namesOf(n: Note): List<String> {
        val t = n.title.trim()
        if (t.isEmpty()) return aliasesOf(n.body)
        return listOf(t) + (if (n.notebook.isNotEmpty()) listOf("${n.notebook}/$t") else emptyList()) + aliasesOf(n.body)
    }

    /** The note a [[link]] means: by title, by "Folder/Title", then by alias. */
    fun findByTitle(title: String): Note? {
        val t = title.trim().replace(Regex("\\.(md|canvas)$", RegexOption.IGNORE_CASE), "")
        if (t.isEmpty()) return null
        val live = _list.value.filter { !it.trashed }
        return live.find { it.title.trim().equals(t, ignoreCase = true) }
            ?: live.find { "${it.notebook}/${it.title}".equals(t, ignoreCase = true) }
            ?: live.find { n -> aliasesOf(n.body).any { it.equals(t, ignoreCase = true) } }
    }

    fun findFile(name: String, owner: Long = 0): NoteFile? {
        val want = name.trim().substringAfterLast('/')
        return _files.value[owner].orEmpty().find { it.name.equals(want, ignoreCase = true) }
    }

    fun notebooks(): List<String> {
        val all = _folders.value.toMutableSet()
        for (n in _list.value) if (n.mine && n.notebook.isNotBlank()) {
            val parts = n.notebook.split("/")
            for (k in 1..parts.size) all += parts.take(k).joinToString("/")
        }
        return all.sorted()
    }

    fun backlinks(n: Note): List<Note> {
        val names = namesOf(n).map { it.lowercase() }.toSet()
        if (names.isEmpty()) return emptyList()
        return _list.value.filter { it.uid != n.uid && !it.trashed && linksOf(it.body).any { l -> l.lowercase() in names } }
    }

    fun templates(): List<Note> = _list.value
        .filter { it.mine && !it.trashed && (it.notebook == TEMPLATE_FOLDER || it.notebook.startsWith("$TEMPLATE_FOLDER/")) }
        .sortedBy { it.title }

    /** The daily note for a day, made from the "Daily note" template when it isn't there yet. */
    fun daily(day: java.time.LocalDate): Note {
        val title = day.toString()
        _list.value.find { it.mine && !it.trashed && it.notebook == DAILY_FOLDER && it.title == title }?.let { return it }
        val tpl = templates().find { it.title.startsWith("daily", ignoreCase = true) }
        val at = day.atTime(java.time.LocalTime.now())
        val body = tpl?.let { fillTemplate(it.body, title, at) } ?: "## ${formatDate(at, "dddd D MMMM")}\n\n- [ ] "
        return create(title = title, body = body, notebook = DAILY_FOLDER, icon = tpl?.icon?.ifEmpty { null } ?: "🗓️")
    }

    /** After a note's title changed from [old], point every [[old]] link at the new title. */
    fun relink(uid: String, old: String): Int {
        val n = note(uid) ?: return 0
        val now = n.title.trim()
        val was = old.trim()
        if (was.isEmpty() || now.isEmpty() || was == now || findByTitle(was) != null) return 0
        var count = 0
        for (other in _list.value) {
            if (other.uid == uid || !other.can_edit || other.trashed) continue
            val body = renameLinks(other.body, was, now)
            if (body != other.body) { edit(other.uid, NoteChange(other.uid, body = body)); count++ }
        }
        return count
    }

    suspend fun refreshExtras(api: Api) {
        runCatching { api.noteFolders() }.onSuccess { _folders.value = it }
        runCatching { api.noteFiles() }.onSuccess { _files.value = _files.value + (0L to it) }
    }

    suspend fun refreshFiles(api: Api, owner: Long) {
        runCatching { api.noteFiles(owner) }.onSuccess { _files.value = _files.value + (owner to it) }
    }

    suspend fun addFolder(api: Api, path: String) {
        _folders.value = api.addNoteFolder(path)
    }

    suspend fun upload(api: Api, bytes: ByteArray, name: String, mime: String): NoteFile {
        val f = api.uploadNoteFile(bytes, name, mime)
        _files.value = _files.value + (0L to (listOf(f) + _files.value[0L].orEmpty()))
        return f
    }

    /** Pictures fetched once (they need the login), kept while the app runs. */
    private val pictures = java.util.concurrent.ConcurrentHashMap<Long, ByteArray>()
    suspend fun picture(api: Api, id: Long): ByteArray? = pictures[id] ?: api.noteFile(id)?.also { pictures[id] = it }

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
        hidden = c.hidden ?: n.hidden,
        project_id = c.project_id?.let { if (it == 0L) null else it } ?: n.project_id,
    )

    private fun merge(old: NoteChange?, c: NoteChange): NoteChange = if (old == null) c else old.copy(
        title = c.title ?: old.title,
        body = c.body ?: old.body,
        icon = c.icon ?: old.icon,
        notebook = c.notebook ?: old.notebook,
        pinned = c.pinned ?: old.pinned,
        hidden = c.hidden ?: old.hidden,
        project_id = c.project_id ?: old.project_id,
    )

    private val random = SecureRandom()
    private fun newUid(): String = "a" + ByteArray(8).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /** A new note, there at once. */
    @Synchronized
    fun create(title: String = "", body: String = "", notebook: String = "", projectId: Long? = null, kind: String = "", icon: String = ""): Note {
        val now = Instant.now().toString()
        val n = Note(uid = newUid(), title = title, body = body, notebook = notebook, project_id = projectId, kind = kind, icon = icon, created_at = now, updated_at = now)
        saveList(listOf(n) + _list.value)
        saveUnsent(_unsent.value + (n.uid to NoteChange(n.uid, isNew = true, writer = newUid(), title = title, body = body, notebook = notebook, project_id = projectId, kind = kind.ifEmpty { null }, icon = icon.ifEmpty { null })))
        return n
    }

    /** Change a note here at once; [flush] sends it. */
    @Synchronized
    fun edit(uid: String, change: NoteChange) {
        val n = note(uid) ?: return
        val text = change.title != null || change.body != null
        put(applyTo(n, change).copy(updated_at = if (text) Instant.now().toString() else n.updated_at))
        val old = _unsent.value[uid] ?: NoteChange(uid, base = n.version, writer = newUid())
        saveUnsent(_unsent.value + (uid to merge(old, change)))
    }

    /** Send what's waiting, then fetch all notes. Returns an error message, or null. */
    suspend fun sync(api: Api): String? {
        flush(api)?.let { return it }
        refreshExtras(api)
        return try {
            val asked = saves
            val fresh = api.notes()
            synchronized(this) {
                val waiting = _unsent.value
                val merged = fresh.map { got ->
                    // Saved while this list was on its way: the copy here is newer than the one in it.
                    val n = if ((savedAt[got.uid] ?: 0) > asked) note(got.uid) ?: got else got
                    waiting[n.uid]?.let { applyTo(n, it) } ?: n
                } + waiting.values.filter { c -> c.isNew && fresh.none { it.uid == c.uid } }.mapNotNull { note(it.uid) }
                saveList(merged)
            }
            null
        } catch (e: AuthException) {
            throw e
        } catch (e: Exception) {
            e.message ?: tr("Couldn't reach the server")
        }
    }

    /** Fetch one open note again, so others' writing shows up. */
    suspend fun refreshOne(api: Api, uid: String) {
        val n = note(uid) ?: return
        if (n.id <= 0 || uid in _unsent.value) return
        val asked = saves
        val fresh = runCatching { api.note(n.id) }.getOrNull() ?: return
        synchronized(this) { if (uid !in _unsent.value && (savedAt[uid] ?: 0) <= asked) put(fresh) }
    }

    /** Send the changes made here. Returns an error message, or null when all went. */
    suspend fun flush(api: Api): String? {
        lock.withLock {
            for ((uid, c) in _unsent.value) {
                val local = note(uid)
                val isNew = c.isNew || local == null || local.id <= 0
                val fresh = try {
                    if (local == null || isNew) api.createNote(c)
                    else api.updateNote(local.id, c)
                } catch (e: AuthException) {
                    throw e
                } catch (e: IOException) {
                    return tr("Offline: kept on this phone, sent later")
                } catch (e: ServerException) {
                    return e.message
                }
                synchronized(this) {
                    saves += 1
                    savedAt[uid] = saves
                    val now = _unsent.value[uid]
                    if (now == c) {
                        saveUnsent(_unsent.value - uid)
                        put(fresh)
                        when (fresh.merge) {
                            "merged" -> merged.value = tr("{merged_with} was writing here too: both of your changes are kept.", "merged_with" to fresh.merged_with.ifEmpty { tr("Someone") })
                            "conflict" -> merged.value = tr("You and {merged_with} changed the same lines at once: both versions are kept, one under the other.", "merged_with" to fresh.merged_with.ifEmpty { tr("someone") })
                        }
                    } else if (now != null) {
                        // More was written meanwhile: send that next, from the same starting point and as
                        // the same writer, so the server adds it to this save instead of keeping both.
                        saveUnsent(_unsent.value + (uid to now.copy(isNew = false, base = if (isNew) 1 else (c.base ?: fresh.version))))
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
        _folders.value = emptyList()
        _files.value = emptyMap()
        pictures.clear()
    }
}

fun NoteChange.toJson(): JsonObject = buildJsonObject {
    title?.let { put("title", it) }
    body?.let { put("body", it) }
    icon?.let { put("icon", it) }
    notebook?.let { put("notebook", it) }
    pinned?.let { put("pinned", it) }
    hidden?.let { put("hidden", it) }
    project_id?.let { put("project_id", it) }
    kind?.let { put("kind", it) }
}


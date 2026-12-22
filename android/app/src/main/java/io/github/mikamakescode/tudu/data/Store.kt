package io.github.mikamakescode.tudu.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** How the last sync went, for the little status line in the app. */
data class SyncStatus(
    val syncing: Boolean = false,
    val offline: Boolean = false,
    val error: String? = null,
    val needsLogin: Boolean = false,
)

/** Field names a task change may carry (the server's TaskUpdate). */
typealias Fields = Map<String, JsonElement>

/**
 * The tasks, projects and labels on this phone, plus the changes still to send.
 *
 * Every change shows up at once and is saved to a file, so the app works without a
 * connection. [sync] sends the waiting changes in order, then fetches everything
 * from the server so changes made on other devices arrive too.
 */
class Store(private val file: File, private val api: Api) {

    private val _data = MutableStateFlow(load())
    val data: StateFlow<Snapshot> = _data.asStateFlow()

    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    private val syncLock = Mutex()

    // ---------- Saving ----------

    private fun load(): Snapshot = try {
        if (file.exists()) json.decodeFromString(file.readText()) else Snapshot()
    } catch (_: Exception) {
        Snapshot()
    }

    @Synchronized
    private fun edit(block: (Snapshot) -> Snapshot) {
        _data.update(block)
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.encodeToString(Snapshot.serializer(), _data.value))
        tmp.renameTo(file)
    }

    fun clear() = edit { Snapshot() }

    /** Replace everything; for tests and screenshots. */
    fun seed(s: Snapshot) = edit { s }

    fun hasPending() = _data.value.outbox.isNotEmpty()

    // ---------- Tasks ----------

    fun task(id: Long): Task? = _data.value.tasks.find { it.id == id }

    /** Add a task. [fields] use the server's names (title, due_date, project_id, ...). */
    fun addTask(fields: Fields): Long {
        var newId = 0L
        edit { s ->
            newId = s.nextTempId
            val parent = fields["parent_id"]?.jsonPrimitive?.longOrNull
            val siblings = s.tasks.filter { it.parent_id == parent }
            // Subtasks go to the end of their list. Other new tasks start unordered,
            // so they sort by time and priority until dragged.
            val withOrder = if ("sort_order" in fields || parent == null) fields
            else fields + ("sort_order" to JsonPrimitive((siblings.maxOfOrNull { it.sort_order } ?: 0.0) + 1))
            val local = applyFields(
                Task(id = newId, title = "", created_at = Instant.now().toString()),
                withOrder,
            )
            s.copy(
                tasks = s.tasks + local,
                outbox = s.outbox + Change.CreateTask(newId, withOrder),
                nextTempId = newId - 1,
            )
        }
        return newId
    }

    /** Change a task. Moving it to another day moves its reminder along with it. */
    fun updateTask(id: Long, changes: Fields) {
        edit { s ->
            val before = s.tasks.find { it.id == id } ?: return@edit s
            var c = changes
            val newDate = c["due_date"]?.let { (it as? JsonPrimitive)?.contentOrNullSafe() }
            if (newDate != null && before.due_date != null && before.remind_at != null &&
                "remind_at" !in c && newDate != before.due_date
            ) {
                val days = ChronoUnit.DAYS.between(LocalDate.parse(before.due_date), LocalDate.parse(newDate))
                c = c + ("remind_at" to JsonPrimitive(Instant.parse(before.remind_at).plus(days, ChronoUnit.DAYS).toString()))
            }
            val done = c["done"]?.let { (it as? JsonPrimitive)?.content }
            var after = applyFields(before, c)
            if (done == "true" && !before.done) after = after.copy(done_at = Instant.now().toString(), timer_started_at = null)
            if (done == "false") after = after.copy(done_at = null)
            s.copy(
                tasks = s.tasks.map { if (it.id == id) after else it },
                outbox = mergeTaskChange(s.outbox, id, c),
            )
        }
    }

    fun setDone(id: Long, done: Boolean) = updateTask(id, mapOf("done" to JsonPrimitive(done)))

    /** Start a task's timer (stopping any other) or stop it. */
    fun setTimer(id: Long, start: Boolean) {
        val now = Instant.now()
        edit { s ->
            fun stopped(t: Task) = t.copy(time_spent_sec = t.spentSec(now).toInt(), timer_started_at = null)
            s.copy(
                tasks = s.tasks.map {
                    when {
                        it.id == id && start -> if (it.timer_started_at == null) it.copy(timer_started_at = now.toString()) else it
                        it.timer_started_at != null -> stopped(it)
                        else -> it
                    }
                },
                outbox = s.outbox + Change.Timer(id, start),
            )
        }
    }

    /**
     * Delete a task and its subtasks. The server only hears about it after a few
     * seconds, so [restore] can still bring it back.
     */
    fun deleteTask(id: Long): List<Task> {
        var gone = emptyList<Task>()
        edit { s ->
            gone = s.tasks.filter { it.id == id || it.parent_id == id }
            val rest = s.tasks - gone.toSet()
            val goneIds = gone.map { it.id }.toSet()
            // Changes to these tasks no longer matter; ones made offline are simply forgotten.
            var outbox = s.outbox.filterNot { c -> goneIds.any { gid -> c.touchesTask(gid) } }
            if (id > 0) outbox = outbox + Change.DeleteTask(id, after = System.currentTimeMillis() + UNDO_MS)
            s.copy(tasks = rest, outbox = outbox)
        }
        return gone
    }

    /** Undo a delete that hasn't been sent yet. */
    fun restore(tasks: List<Task>) {
        val main = tasks.firstOrNull { t -> tasks.none { it.id == t.parent_id } } ?: return
        edit { s ->
            val pending = s.outbox.any { it is Change.DeleteTask && it.id == main.id }
            if (main.id > 0 && !pending) return@edit s
            // Tasks made offline have to be created again; main task first.
            val recreate = tasks.filter { it.id < 0 }.sortedBy { if (it.id == main.id) 0 else 1 }
                .map { Change.CreateTask(it.id, taskFields(it)) }
            s.copy(
                tasks = s.tasks + tasks,
                outbox = s.outbox.filterNot { it is Change.DeleteTask && it.id == main.id } + recreate,
            )
        }
    }

    // ---------- Projects ----------

    fun addProject(name: String, color: String): Long {
        var newId = 0L
        edit { s ->
            newId = s.nextTempId
            s.copy(
                projects = s.projects + Project(newId, name, color),
                outbox = s.outbox + Change.CreateProject(newId, name, color),
                nextTempId = newId - 1,
            )
        }
        return newId
    }

    fun updateProject(id: Long, name: String? = null, color: String? = null, archived: Boolean? = null, icon: String? = null, showTasks: String? = null) {
        val fields = buildMap<String, JsonElement> {
            name?.let { put("name", JsonPrimitive(it)) }
            color?.let { put("color", JsonPrimitive(it)) }
            archived?.let { put("archived", JsonPrimitive(it)) }
            icon?.let { put("icon", JsonPrimitive(it)) }
            showTasks?.let { put("show_tasks", JsonPrimitive(it)) }
        }
        edit { s ->
            val outbox = s.outbox.toMutableList()
            val create = outbox.indexOfFirst { it is Change.CreateProject && it.tempId == id }
            if (create >= 0) {
                val c = outbox[create] as Change.CreateProject
                outbox[create] = c.copy(name = name ?: c.name, color = color ?: c.color)
                if (archived != null) outbox += Change.UpdateProject(id, mapOf("archived" to JsonPrimitive(archived)))
                if (icon != null) outbox += Change.UpdateProject(id, mapOf("icon" to JsonPrimitive(icon)))
                if (showTasks != null) outbox += Change.UpdateProject(id, mapOf("show_tasks" to JsonPrimitive(showTasks)))
            } else {
                outbox += Change.UpdateProject(id, fields)
            }
            s.copy(
                projects = s.projects.map {
                    if (it.id != id) it
                    else it.copy(name = name ?: it.name, color = color ?: it.color, archived = archived ?: it.archived, icon = icon ?: it.icon, show_tasks = showTasks ?: it.show_tasks)
                },
                outbox = outbox,
            )
        }
    }

    /** The project's own date and time; no date also means no time. */
    fun setProjectDate(id: Long, date: LocalDate?, time: LocalTime?) {
        val day = date?.toString()
        val at = if (date == null) null else time?.toString()?.take(5)
        edit { s ->
            s.copy(
                projects = s.projects.map { if (it.id == id) it.copy(deadline = day, deadline_time = at) else it },
                outbox = s.outbox + Change.UpdateProject(id, mapOf("deadline" to JsonPrimitive(day), "deadline_time" to JsonPrimitive(at))),
            )
        }
    }

    // ---------- Ideas, materials and pictures ----------

    fun addItem(projectId: Long, kind: String, text: String, amount: String = "") {
        edit { s ->
            val item = ProjectItem(s.nextTempId, projectId, kind, text, amount)
            s.copy(items = s.items + item, outbox = s.outbox + Change.CreateItem(item), nextTempId = s.nextTempId - 1)
        }
    }

    fun updateItem(item: ProjectItem) {
        edit { s ->
            if (s.items.none { it.id == item.id }) return@edit s
            val waiting = s.outbox.any { it.touchesItem(item.id) }
            s.copy(
                items = s.items.map { if (it.id == item.id) item else it },
                // One made offline just goes out as it is now; a waiting edit is replaced.
                outbox = if (waiting) s.outbox.map {
                    when {
                        !it.touchesItem(item.id) -> it
                        it is Change.CreateItem -> Change.CreateItem(item)
                        else -> Change.UpdateItem(item)
                    }
                } else s.outbox + Change.UpdateItem(item),
            )
        }
    }

    fun deleteItem(id: Long) {
        edit { s ->
            s.copy(
                items = s.items.filterNot { it.id == id },
                outbox = s.outbox.filterNot { it.touchesItem(id) } + if (id > 0) listOf(Change.DeleteItem(id)) else emptyList(),
            )
        }
    }

    /** A picture that was just added or captioned on the server. */
    fun putImage(image: ProjectImage) = edit { s ->
        s.copy(images = if (s.images.any { it.id == image.id }) s.images.map { if (it.id == image.id) image else it } else s.images + image)
    }

    fun forgetImage(id: Long) = edit { s -> s.copy(images = s.images.filterNot { it.id == id }) }

    /** Delete a project. Its tasks stay, without a project, like on the server. */
    fun deleteProject(id: Long) {
        edit { s ->
            // Its ideas and materials go with it, and so do changes to them still waiting here.
            val gone = s.items.filter { it.project_id == id }.map { it.id }
            val outbox = s.outbox.filterNot { c -> gone.any { c.touchesItem(it) } }
            s.copy(
                projects = s.projects.filterNot { it.id == id },
                tasks = s.tasks.map { if (it.project_id == id) it.copy(project_id = null) else it },
                items = s.items.filterNot { it.project_id == id },
                images = s.images.filterNot { it.project_id == id },
                outbox = if (id < 0) outbox.filterNot { it is Change.CreateProject && it.tempId == id || it is Change.UpdateProject && it.id == id }
                else outbox + Change.DeleteProject(id),
            )
        }
    }

    // ---------- Syncing ----------

    sealed interface Result {
        data object Done : Result
        data object Offline : Result
        data object LoggedOut : Result
        /** Some changes wait for their undo window; try again after this many ms. */
        data class Later(val ms: Long) : Result
    }

    suspend fun sync(): Result = syncLock.withLock {
        _status.update { it.copy(syncing = true) }
        val result = try {
            when (val pushed = push()) {
                Result.Done -> {
                    pull()
                    Result.Done
                }
                else -> pushed
            }
        } catch (e: AuthException) {
            Result.LoggedOut
        } catch (e: IOException) {
            Result.Offline
        } catch (e: ServerException) {
            _status.update { it.copy(error = e.message) }
            Result.Offline
        }
        _status.update {
            it.copy(
                syncing = false,
                offline = result == Result.Offline,
                needsLogin = result == Result.LoggedOut,
                error = if (result == Result.Done) null else it.error,
            )
        }
        result
    }

    /** Send waiting changes, oldest first. Stops at the first one that can't go yet. */
    private suspend fun push(): Result {
        while (true) {
            val change = _data.value.outbox.firstOrNull() ?: return Result.Done
            if (change is Change.DeleteTask && change.after > System.currentTimeMillis()) {
                return Result.Later(change.after - System.currentTimeMillis())
            }
            try {
                send(change)
            } catch (e: ServerException) {
                if (e.code >= 500) throw e
                // The server refused it for good (say, the task was deleted elsewhere): drop it.
                _status.update { it.copy(error = e.message) }
                edit { s -> s.copy(outbox = s.outbox.drop(1)) }
            }
        }
    }

    private suspend fun send(change: Change) {
        when (change) {
            is Change.CreateTask -> {
                val saved = api.createTask(JsonObject(change.fields))
                edit { s -> remapTask(s, change.tempId, saved).let { it.copy(outbox = it.outbox.drop(1)) } }
            }
            is Change.UpdateTask -> {
                val saved = api.updateTask(change.id, JsonObject(change.fields))
                edit { s ->
                    // Keep later local edits to the same task; they are still on their way.
                    val laterEdits = s.outbox.drop(1).any { it.touchesTask(change.id) }
                    s.copy(
                        tasks = if (laterEdits) s.tasks else s.tasks.map { if (it.id == saved.id) saved else it },
                        outbox = s.outbox.drop(1),
                    )
                }
            }
            is Change.Timer -> {
                try {
                    api.timer(change.id, change.start)
                } catch (e: ServerException) {
                    if (e.code != 404) throw e
                }
                edit { s -> s.copy(outbox = s.outbox.drop(1)) }
            }
            is Change.DeleteTask -> {
                try {
                    api.deleteTask(change.id)
                } catch (e: ServerException) {
                    if (e.code != 404) throw e
                }
                edit { s -> s.copy(outbox = s.outbox.drop(1)) }
            }
            is Change.CreateProject -> {
                val saved = api.createProject(change.name, change.color)
                edit { s -> remapProject(s, change.tempId, saved.id).let { it.copy(outbox = it.outbox.drop(1)) } }
            }
            is Change.UpdateProject -> {
                api.updateProject(change.id, JsonObject(change.fields))
                edit { s -> s.copy(outbox = s.outbox.drop(1)) }
            }
            is Change.DeleteProject -> {
                try {
                    api.deleteProject(change.id)
                } catch (e: ServerException) {
                    if (e.code != 404) throw e
                }
                edit { s -> s.copy(outbox = s.outbox.drop(1)) }
            }
            is Change.CreateItem -> {
                val saved = api.addProjectItem(change.item)
                edit { s -> itemSaved(s, change, saved) }
            }
            is Change.UpdateItem -> {
                api.updateProjectItem(change.item)
                // Edited again meanwhile: that newer edit is still to go.
                edit { s -> if (s.outbox.firstOrNull() == change) s.copy(outbox = s.outbox.drop(1)) else s }
            }
            is Change.DeleteItem -> {
                try {
                    api.deleteProjectItem(change.id)
                } catch (e: ServerException) {
                    if (e.code != 404) throw e
                }
                edit { s -> s.copy(outbox = s.outbox.drop(1)) }
            }
        }
    }

    /** Fetch everything. Anything changed on the phone meanwhile is kept as it is here. */
    private suspend fun pull() {
        val tasks = api.tasks()
        val projects = api.projects()
        val labels = api.labels()
        // A server from before ideas, materials and pictures doesn't know this address.
        val extras = try {
            api.projectExtras()
        } catch (e: ServerException) {
            if (e.code != 404) throw e
            null
        }
        edit { s ->
            val busyTasks = s.tasks.filter { t -> t.id < 0 || s.outbox.any { it.touchesTask(t.id) } }
            val deleted = s.outbox.filterIsInstance<Change.DeleteTask>().map { it.id }.toSet()
            val busyProjects = s.projects.filter { p -> p.id < 0 || s.outbox.any { it.touchesProject(p.id) } }
            val deletedProjects = s.outbox.filterIsInstance<Change.DeleteProject>().map { it.id }.toSet()
            val busyIds = busyTasks.map { it.id }.toSet()
            val busyProjectIds = busyProjects.map { it.id }.toSet()
            s.copy(
                tasks = tasks.filter { it.id !in busyIds && it.id !in deleted && it.parent_id !in deleted } + busyTasks,
                projects = projects.filter { it.id !in busyProjectIds && it.id !in deletedProjects } + busyProjects,
                items = extras?.let { x ->
                    val busy = s.items.filter { i -> i.id < 0 || s.outbox.any { it.touchesItem(i.id) } }
                    val skip = busy.map { it.id }.toSet() + s.outbox.filterIsInstance<Change.DeleteItem>().map { it.id }
                    x.items.filter { it.id !in skip && it.project_id !in deletedProjects } + busy
                } ?: s.items,
                images = extras?.images?.filter { it.project_id !in deletedProjects } ?: s.images,
                labels = labels,
                lastSync = System.currentTimeMillis(),
            )
        }
    }

    companion object {
        const val UNDO_MS = 6000L

        fun taskFields(t: Task): Fields {
            val all = json.encodeToJsonElement(t) as JsonObject
            return all.filterKeys { it in EDITABLE }
        }

        private val EDITABLE = setOf(
            "title", "notes", "due_date", "due_time", "duration_min", "priority", "project_id",
            "parent_id", "sort_order", "recurrence", "recur_every", "remind_at", "label_ids", "goal_id", "gathering_id",
        )

        fun applyFields(t: Task, fields: Fields): Task {
            val obj = (json.encodeToJsonElement(t) as JsonObject).toMutableMap()
            fields.forEach { (k, v) -> obj[k] = v }
            return json.decodeFromJsonElement(JsonObject(obj))
        }

        /** Fold a change into what's already waiting, so the server gets one request. */
        fun mergeTaskChange(outbox: List<Change>, id: Long, c: Fields): List<Change> {
            val list = outbox.toMutableList()
            val create = list.indexOfFirst { it is Change.CreateTask && it.tempId == id }
            if (create >= 0) {
                val cr = list[create] as Change.CreateTask
                // "done" isn't a create field: send it as an update right after.
                val (doneField, rest) = c.entries.partition { it.key == "done" }
                list[create] = cr.copy(fields = cr.fields + rest.associate { it.key to it.value })
                if (doneField.isNotEmpty()) return mergeUpdate(list, id, doneField.associate { it.key to it.value })
                return list
            }
            return mergeUpdate(list, id, c)
        }

        private fun mergeUpdate(list: MutableList<Change>, id: Long, c: Fields): List<Change> {
            val last = list.lastOrNull()
            if (last is Change.UpdateTask && last.id == id) {
                list[list.size - 1] = last.copy(fields = last.fields + c)
            } else {
                list += Change.UpdateTask(id, c)
            }
            return list
        }

        /** A task made offline got its real id: use it everywhere. */
        fun remapTask(s: Snapshot, tempId: Long, saved: Task): Snapshot {
            val real = saved.id
            fun fix(fields: Fields): Fields =
                if (fields["parent_id"]?.jsonPrimitive?.longOrNull == tempId) fields + ("parent_id" to JsonPrimitive(real)) else fields
            return s.copy(
                tasks = s.tasks.map {
                    when {
                        it.id == tempId -> if (s.outbox.drop(1).any { c -> c.touchesTask(tempId) }) it.copy(id = real) else saved
                        it.parent_id == tempId -> it.copy(parent_id = real)
                        else -> it
                    }
                },
                outbox = s.outbox.map {
                    when (it) {
                        is Change.CreateTask -> it.copy(fields = fix(it.fields))
                        is Change.UpdateTask -> if (it.id == tempId) it.copy(id = real, fields = fix(it.fields)) else it.copy(fields = fix(it.fields))
                        is Change.DeleteTask -> if (it.id == tempId) it.copy(id = real) else it
                        is Change.Timer -> if (it.id == tempId) it.copy(id = real) else it
                        else -> it
                    }
                },
            )
        }

        /** A new idea or material reached the server: use its real id from now on. */
        fun itemSaved(s: Snapshot, sent: Change.CreateItem, saved: ProjectItem): Snapshot {
            val temp = sent.item.id
            val local = s.items.find { it.id == temp }
            // Deleted here while it was on its way.
            if (local == null) return s.copy(outbox = s.outbox.filterNot { it.touchesItem(temp) } + Change.DeleteItem(saved.id))
            val now = local.copy(id = saved.id, project_id = saved.project_id)
            return s.copy(
                items = s.items.map { if (it.id == temp) now else it },
                // Edited while it was on its way: send that next.
                outbox = s.outbox.mapNotNull { c ->
                    if (!c.touchesItem(temp)) c else if (now != saved) Change.UpdateItem(now) else null
                },
            )
        }

        fun remapProject(s: Snapshot, tempId: Long, real: Long): Snapshot {
            fun fix(fields: Fields): Fields =
                if (fields["project_id"]?.jsonPrimitive?.longOrNull == tempId) fields + ("project_id" to JsonPrimitive(real)) else fields
            return s.copy(
                projects = s.projects.map { if (it.id == tempId) it.copy(id = real) else it },
                tasks = s.tasks.map { if (it.project_id == tempId) it.copy(project_id = real) else it },
                items = s.items.map { if (it.project_id == tempId) it.copy(project_id = real) else it },
                outbox = s.outbox.map {
                    when (it) {
                        is Change.CreateItem -> if (it.item.project_id == tempId) Change.CreateItem(it.item.copy(project_id = real)) else it
                        is Change.CreateTask -> it.copy(fields = fix(it.fields))
                        is Change.UpdateTask -> it.copy(fields = fix(it.fields))
                        is Change.UpdateProject -> if (it.id == tempId) it.copy(id = real) else it
                        is Change.DeleteProject -> if (it.id == tempId) it.copy(id = real) else it
                        else -> it
                    }
                },
            )
        }
    }
}

private fun JsonPrimitive.contentOrNullSafe(): String? = if (this is JsonNull) null else content

fun Change.touchesTask(id: Long): Boolean = when (this) {
    is Change.CreateTask -> tempId == id
    is Change.UpdateTask -> this.id == id
    is Change.DeleteTask -> this.id == id
    is Change.Timer -> this.id == id
    else -> false
}

fun Change.touchesItem(id: Long): Boolean = when (this) {
    is Change.CreateItem -> item.id == id
    is Change.UpdateItem -> item.id == id
    is Change.DeleteItem -> this.id == id
    else -> false
}

fun Change.touchesProject(id: Long): Boolean = when (this) {
    is Change.CreateProject -> tempId == id
    is Change.UpdateProject -> this.id == id
    is Change.DeleteProject -> this.id == id
    else -> false
}

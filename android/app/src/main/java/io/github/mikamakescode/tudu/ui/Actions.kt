package io.github.mikamakescode.tudu.ui

import android.content.Context
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Fields
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.parseQuick
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

fun jsonOf(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is String -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is LocalDate -> JsonPrimitive(v.toString())
    is JsonElement -> v
    is List<*> -> JsonArray(v.map { jsonOf(it) })
    else -> JsonPrimitive(v.toString())
}

fun fields(vararg pairs: Pair<String, Any?>): Fields = pairs.associate { (k, v) -> k to jsonOf(v) }

/** What the screens can do. Each change is saved on the phone, then synced. */
class Actions(private val context: Context) {
    private val store get() = Tudu.store

    /** Add from the quick-add line, understanding "Dentist 14:30 45m #health". */
    fun quickAdd(text: String, date: LocalDate? = null, projectId: Long? = null, parentId: Long? = null, goalId: Long? = null, gatheringId: Long? = null, picked: Picked = Picked()) {
        val p = parseQuick(text)
        val labels = store.data.value.labels
        val labelIds = p.labels.mapNotNull { name -> labels.find { it.name.equals(name, true) }?.id }
        // Labels the server doesn't know yet stay in the title as written.
        val unknown = p.labels.filter { name -> labels.none { it.name.equals(name, true) } }
        val title = (listOf(p.title) + unknown.map { "#$it" }).joinToString(" ")
        val f = buildMap {
            put("title", jsonOf(title))
            (date ?: picked.date)?.let { put("due_date", jsonOf(it)) }
            projectId?.let { put("project_id", jsonOf(it)) }
            parentId?.let { put("parent_id", jsonOf(it)) }
            goalId?.let { put("goal_id", jsonOf(it)) }
            gatheringId?.let { put("gathering_id", jsonOf(it)) }
            (picked.time ?: p.dueTime)?.let { put("due_time", jsonOf(it)) }
            (picked.minutes ?: p.durationMin)?.let { put("duration_min", jsonOf(it)) }
            if (labelIds.isNotEmpty()) put("label_ids", jsonOf(labelIds))
        }
        store.addTask(f)
        Tudu.syncSoon(context)
    }

    fun add(f: Fields): Long = store.addTask(f).also { Tudu.syncSoon(context) }

    fun toggle(t: Task) {
        store.setDone(t.id, !t.done)
        Tudu.syncSoon(context)
    }

    fun update(id: Long, f: Fields) {
        store.updateTask(id, f)
        Tudu.syncSoon(context)
    }

    fun timer(id: Long, start: Boolean) {
        store.setTimer(id, start)
        Tudu.syncSoon(context, 0)
    }

    fun move(id: Long, date: LocalDate?) = update(id, fields("due_date" to date))

    /**
     * Put tasks in this order, top first (after a drag). Only tasks whose place
     * changes are saved. [moved] also changes the dragged task [movedId], e.g. its day.
     */
    fun reorder(ids: List<Long>, movedId: Long? = null, moved: Fields = emptyMap()) {
        val tasks = store.data.value.tasks
        ids.forEachIndexed { i, id ->
            val t = tasks.find { it.id == id } ?: return@forEachIndexed
            val order = (i + 1).toDouble()
            val f = (if (t.sort_order != order) fields("sort_order" to order) else emptyMap()) +
                (if (id == movedId) moved else emptyMap())
            if (f.isNotEmpty()) store.updateTask(id, f)
        }
        Tudu.syncSoon(context)
    }

    fun delete(id: Long): List<Task> = store.deleteTask(id).also { Tudu.syncSoon(context, 0) }

    fun undoDelete(tasks: List<Task>) {
        store.restore(tasks)
        Tudu.syncSoon(context)
    }

    fun addProject(name: String, color: String) = store.addProject(name, color).also { Tudu.syncSoon(context) }
    fun renameProject(id: Long, name: String, color: String, icon: String? = null) {
        store.updateProject(id, name = name, color = color, icon = icon); Tudu.syncSoon(context)
    }
    /** Where a project's tasks show up: "dated", "everywhere" or "project". */
    fun showProjectTasks(id: Long, where: String) {
        store.updateProject(id, showTasks = where); Tudu.syncSoon(context)
    }
    fun archiveProject(id: Long, archived: Boolean) {
        store.updateProject(id, archived = archived); Tudu.syncSoon(context)
    }
    fun setProjectDate(id: Long, date: LocalDate?, time: java.time.LocalTime?) {
        store.setProjectDate(id, date, time); Tudu.syncSoon(context)
    }
    fun addItem(projectId: Long, kind: String, text: String, amount: String = "") {
        store.addItem(projectId, kind, text, amount); Tudu.syncSoon(context)
    }
    fun updateItem(item: io.github.mikamakescode.tudu.data.ProjectItem) {
        store.updateItem(item); Tudu.syncSoon(context)
    }
    fun deleteItem(id: Long) {
        store.deleteItem(id); Tudu.syncSoon(context)
    }
    fun deleteProject(id: Long) {
        store.deleteProject(id); Tudu.syncSoon(context)
    }
}

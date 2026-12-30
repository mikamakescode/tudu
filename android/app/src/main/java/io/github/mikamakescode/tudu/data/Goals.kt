package io.github.mikamakescode.tudu.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import io.github.mikamakescode.tudu.tr

/** A goal: steps to tick off (tasks with goal_id) or a number to reach. See backend/app/goal_routes.py. */
@Serializable
data class Goal(
    val id: Long,
    val title: String,
    val icon: String = "",
    val why: String = "",
    val target_date: String? = null,
    /** "steps" or "number" */
    val kind: String = "steps",
    val target: Double? = null,
    val unit: String = "",
    val project_id: Long? = null,
    val color: String = "",
    /** "active", "achieved" or "dropped" */
    val status: String = "active",
    val achieved_on: String? = null,
    val sort_order: Double = 0.0,
    val steps_total: Int = 0,
    val steps_done: Int = 0,
    val amount: Double = 0.0,
    val progress: Double = 0.0,
)

@Serializable
data class GoalEntry(val id: Long, val goal_id: Long, val day: String, val amount: Double, val note: String = "")

/** A line in a goal's history. See backend/app/goal_history.py. */
@Serializable
data class GoalEvent(val id: Long, val kind: String, val text: String, val at: String, val undone: Boolean = false, val can_undo: Boolean = false)

/** The goal's steps: its own tasks and those of a linked project, live from the task store. */
fun Goal.steps(tasks: List<Task>): List<Task> =
    tasks.filter { it.parent_id == null && (it.goal_id == id || (project_id != null && it.project_id == project_id)) }

/** Progress 0..1 and a short line such as "2 of 5 steps" or "17 of 24 books". */
fun Goal.progressOf(tasks: List<Task>): Pair<Float, String> {
    if (kind == "number") {
        val v = if (status == "achieved") 1f else if (target != null && target > 0) (amount / target).toFloat().coerceIn(0f, 1f) else 0f
        val of = target?.let { " " + tr("of {duration_min}", "duration_min" to num(it)) } ?: ""
        return v to "${num(amount)}$of${if (unit.isNotEmpty()) " $unit" else ""}"
    }
    val s = steps(tasks)
    val done = s.count { it.done }
    val v = if (status == "achieved") 1f else if (s.isEmpty()) 0f else done.toFloat() / s.size
    return v to if (s.isEmpty()) tr("No steps yet") else tr("{done} of {count} steps", "done" to done, "count" to s.size)
}

fun num(d: Double): String = if (d == Math.floor(d) && Math.abs(d) < 1e15) d.toLong().toString() else "%.2f".format(d).trimEnd('0').trimEnd('.')

/** Goals are fetched from the server and kept in a small file, so the tab opens offline. */
object Goals {
    private val _list = MutableStateFlow<List<Goal>>(emptyList())
    val list: StateFlow<List<Goal>> = _list
    private var file: File? = null

    /** What happened to each goal opened so far, newest first. */
    val history = MutableStateFlow<Map<Long, List<GoalEvent>>>(emptyMap())

    fun init(context: Context) {
        val f = File(context.filesDir, "goals.json")
        file = f
        if (f.exists()) runCatching { _list.value = json.decodeFromString(ListSerializer(Goal.serializer()), f.readText()) }
    }

    fun set(goals: List<Goal>) {
        _list.value = goals
        file?.let { f -> runCatching { f.writeText(json.encodeToString(ListSerializer(Goal.serializer()), goals)) } }
    }

    fun put(g: Goal) = set(if (_list.value.any { it.id == g.id }) _list.value.map { if (it.id == g.id) g else it } else listOf(g) + _list.value)

    fun remove(id: Long) = set(_list.value.filter { it.id != id })
}

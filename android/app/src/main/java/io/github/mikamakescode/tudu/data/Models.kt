package io.github.mikamakescode.tudu.data

import kotlinx.serialization.Serializable

/**
 * The same shapes the TUDU server sends (see backend/app/models.py).
 * Dates are "YYYY-MM-DD", times of day "HH:MM", moments ISO-8601 UTC ending in "Z".
 */
@Serializable
data class Task(
    val id: Long,
    val title: String,
    val notes: String = "",
    val due_date: String? = null,
    val due_time: String? = null,
    val duration_min: Int? = null,
    val priority: Int = 0,
    val project_id: Long? = null,
    val parent_id: Long? = null,
    val sort_order: Double = 0.0,
    val recurrence: String? = null,
    val recur_every: Int = 1,
    val remind_at: String? = null,
    val done: Boolean = false,
    val done_at: String? = null,
    val time_spent_sec: Int = 0,
    val timer_started_at: String? = null,
    val label_ids: List<Long> = emptyList(),
    val created_at: String? = null,
    val updated_at: String? = null,
    /** Care tasks made for a plant: which plant, and what kind of care (water, feed...). */
    val plant_id: Long? = null,
    val plant_care: String? = null,
    /** Reminders made for a Preparedness item. */
    val prep_item_id: Long? = null,
    /** A step towards this goal (see Goals). */
    val goal_id: Long? = null,
)

/** Seconds logged on a task, counting a timer that's running now. */
fun Task.spentSec(now: java.time.Instant = java.time.Instant.now()): Long =
    time_spent_sec + (timer_started_at?.let { runCatching { java.time.Duration.between(java.time.Instant.parse(it), now).seconds }.getOrNull() } ?: 0L).coerceAtLeast(0)

@Serializable
data class Project(
    val id: Long,
    val name: String,
    val color: String = "#6366f1",
    val archived: Boolean = false,
    val task_count: Int = 0,
    val done_count: Int = 0,
    /** "plants" or "prepare" for the projects behind Plants and Preparedness: not shown under Projects. */
    val kind: String = "",
    /** An emoji shown instead of the coloured dot, or "". */
    val icon: String = "",
)

@Serializable
data class Label(
    val id: Long,
    val name: String,
    val color: String = "#ffe36e",
)

/**
 * A change made on the phone that the server hasn't seen yet.
 * Ids below zero belong to tasks or projects made offline; they're swapped for the
 * server's ids once the create goes through.
 */
@Serializable
sealed interface Change {
    @Serializable
    data class CreateTask(val tempId: Long, val fields: Map<String, kotlinx.serialization.json.JsonElement>) : Change

    @Serializable
    data class UpdateTask(val id: Long, val fields: Map<String, kotlinx.serialization.json.JsonElement>) : Change

    @Serializable
    data class DeleteTask(val id: Long, val after: Long = 0) : Change

    /** Start or stop the task's timer (the server keeps one running at a time). */
    @Serializable
    data class Timer(val id: Long, val start: Boolean) : Change

    @Serializable
    data class CreateProject(val tempId: Long, val name: String, val color: String) : Change

    @Serializable
    data class UpdateProject(val id: Long, val fields: Map<String, kotlinx.serialization.json.JsonElement>) : Change

    @Serializable
    data class DeleteProject(val id: Long) : Change
}

/** Everything kept on the phone, saved as one small JSON file. */
@Serializable
data class Snapshot(
    val tasks: List<Task> = emptyList(),
    val projects: List<Project> = emptyList(),
    val labels: List<Label> = emptyList(),
    val outbox: List<Change> = emptyList(),
    val nextTempId: Long = -1,
    val lastSync: Long = 0,
)

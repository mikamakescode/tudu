package io.github.mikamakescode.tudu.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** When something is, as the helper in Today sends it. No day: someday. */
@Serializable
data class DaySpot(val day: String? = null, val time: String? = null, val minutes: Int? = null)

/** A change to the day that the helper in Today suggests. See backend/app/day_helper.py. */
@Serializable
data class DayProposal(
    /** "add", "change" or "done" */
    val op: String,
    /** "task" or "chore" */
    val kind: String = "task",
    val id: Long? = null,
    val title: String = "",
    val was: DaySpot = DaySpot(),
    val to: DaySpot = DaySpot(),
    /** The reminder that goes with the new time. */
    val remind_at: String? = null,
    val priority: Int = 0,
    val project_id: Long? = null,
    val repeat: String? = null,
    /** For something new: minutes before its time. */
    val remind_before: Int? = null,
    /** Something to watch out for, such as an appointment at the same time. */
    val note: String = "",
) {
    /** A new task, the way the server wants it. */
    fun newTask(): Fields = buildMap {
        put("title", JsonPrimitive(title))
        put("due_date", JsonPrimitive(to.day))
        put("due_time", JsonPrimitive(to.time))
        put("duration_min", JsonPrimitive(to.minutes))
        put("priority", JsonPrimitive(priority))
        put("project_id", JsonPrimitive(project_id))
        put("recurrence", JsonPrimitive(repeat))
        if (to.day != null && to.time != null && remind_before != null) {
            val at = LocalDate.parse(to.day).atTime(LocalTime.parse(to.time)).minusMinutes(remind_before.toLong())
            put("remind_at", JsonPrimitive(at.atZone(ZoneId.systemDefault()).toInstant().toString()))
        }
    }

    /** Only what gets another value. */
    fun changes(): Fields = buildMap {
        if (to.day != was.day) put("due_date", JsonPrimitive(to.day))
        if (to.time != was.time) put("due_time", JsonPrimitive(to.time))
        if (to.minutes != was.minutes) put("duration_min", JsonPrimitive(to.minutes))
        remind_at?.let { put("remind_at", JsonPrimitive(it)) }
    }

    /** What puts [t] back as it is now, after [changes]. */
    fun undo(t: Task): Fields = mapOf<String, JsonElement>(
        "due_date" to JsonPrimitive(t.due_date), "due_time" to JsonPrimitive(t.due_time),
        "duration_min" to JsonPrimitive(t.duration_min), "remind_at" to (t.remind_at?.let { JsonPrimitive(it) } ?: JsonNull),
    )
}

@Serializable
data class DayAnswer(val say: String = "", val proposals: List<DayProposal> = emptyList())

/** An appointment on one day, with the way there and back, so nothing is planned on top of it. */
@Serializable
data class BusyTime(val title: String, val day: String, val start: String = "", val end: String = "")

fun CalEvent.busyOn(day: LocalDate): BusyTime {
    if (all_day) return BusyTime(title, day.toString())
    fun clock(t: LocalDateTime) = "%02d:%02d".format(java.util.Locale.ROOT, t.hour, t.minute)
    val from = startLocal - Duration.ofMinutes(travel_before.toLong())
    val to = endLocal + Duration.ofMinutes(travel_after.toLong())
    return BusyTime(title, day.toString(), if (from.toLocalDate() < day) "00:00" else clock(from), if (to.toLocalDate() > day) "24:00" else clock(to))
}

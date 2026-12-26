package io.github.mikamakescode.tudu.data

import kotlinx.serialization.Serializable
import java.time.LocalDateTime

/** A reminder set on an appointment: a plain one, "prep" (get ready) or "leave" (time to go, on top of the travel time). */
@Serializable
data class EventAlarm(val kind: String = "remind", val minutes: Int = 0, val note: String = "")

/** A moment this phone rings for an appointment. [key] stays the same as long as the reminder does. */
data class Ring(val key: String, val event: CalEvent, val alarm: EventAlarm, val at: LocalDateTime)

/**
 * When to ring for an appointment: at its own reminders, or else [default] minutes before (-1 is never).
 * Reminders on someone else's calendar are theirs, so those use the default too.
 */
fun CalEvent.rings(default: Int): List<Ring> = when {
    status == "cancelled" || status == "done" || my_answer == "no" -> emptyList()
    source == "own" && alarms.isNotEmpty() -> alarms.map { a ->
        val before = a.minutes + if (a.kind == "leave") travel_before else 0
        Ring("$id|${a.kind}|$before", this, a, startLocal.minusMinutes(before.toLong()))
    }.distinctBy { it.key }
    default >= 0 && !all_day -> listOf(Ring(id, this, EventAlarm("remind", default), startLocal.minusMinutes(default.toLong())))
    else -> emptyList()
}

/**
 * "15 min before" and the like. An all-day appointment starts at midnight, so its reminders
 * are said as a day and a time: 900 minutes before is "The day before at 9:00".
 */
fun beforeWords(min: Int, allDay: Boolean = false): String {
    if (allDay && min % 1440 != 0) {
        val days = min / 1440 + 1
        val at = days * 1440 - min
        val time = Dates.time("%02d:%02d".format(at / 60, at % 60))
        return if (days == 1) "The day before at $time" else "$days days before at $time"
    }
    fun many(n: Int, unit: String) = "$n $unit${if (n == 1) "" else "s"} before"
    return when {
        min == 0 -> if (allDay) "At midnight, as the day starts" else "At the start"
        min % 10080 == 0 -> many(min / 10080, "week")
        min % 1440 == 0 -> many(min / 1440, "day")
        min % 60 == 0 -> many(min / 60, "hour")
        else -> Dates.duration(min) + " before"
    }
}

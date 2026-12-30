package io.github.mikamakescode.tudu.data

import kotlinx.serialization.Serializable
import java.time.LocalDateTime
import io.github.mikamakescode.tudu.tr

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
        return if (days == 1) tr("The day before at {time}", "time" to time) else tr("{days} days before at {time}", "days" to days, "time" to time)
    }
    return when {
        min == 0 -> if (allDay) tr("At midnight, as the day starts") else tr("At the start")
        min % 10080 == 0 -> (min / 10080).let { if (it == 1) tr("{n} week before", "n" to it) else tr("{n} weeks before", "n" to it) }
        min % 1440 == 0 -> (min / 1440).let { if (it == 1) tr("{n} day before", "n" to it) else tr("{n} days before", "n" to it) }
        min % 60 == 0 -> (min / 60).let { if (it == 1) tr("{min} hour before", "min" to it) else tr("{min} hours before", "min" to it) }
        else -> tr("{before_min} before", "before_min" to Dates.duration(min))
    }
}

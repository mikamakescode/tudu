package io.github.mikamakescode.tudu.data

import android.content.Context
import io.github.mikamakescode.tudu.listOfNames
import io.github.mikamakescode.tudu.listOfNames
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.time.LocalDate
import io.github.mikamakescode.tudu.tr

/** A chore is due again [every_days] after it was last done. See backend/app/cleaning_routes.py. */
@Serializable
data class Chore(
    val id: Long,
    val room_id: Long,
    val title: String,
    val every_days: Int = 7,
    /** What a tick puts in your jar. */
    val stars: Int = 1,
    val due: String,
    /** For the coming time only, gone once it's done: "HH:MM", and how long it takes. */
    val time: String? = null,
    val minutes: Int? = null,
    /** The latest days it was done, newest first. */
    val done: List<String> = emptyList(),
    /** Who did it on those days, when that wasn't you. */
    val done_by: Map<String, String> = emptyMap(),
    /** Accounts it is shared with by itself. Those the whole room is shared with are on the room. */
    val people: List<ChatPerson> = emptyList(),
) {
    fun daysLate(today: LocalDate = Dates.today()): Int = maxOf(0L, today.toEpochDay() - (Dates.parse(due) ?: today).toEpochDay()).toInt()

    fun dueText(today: LocalDate = Dates.today()): String {
        val late = daysLate(today)
        return if (late > 0) (if (late == 1) tr("{late} day late", "late" to late) else tr("{late} days late", "late" to late)) else Dates.parse(due)?.let { nextText(it, today) } ?: ""
    }

    fun lastText(today: LocalDate = Dates.today()): String {
        val last = Dates.parse(done.firstOrNull()) ?: return tr("not done yet")
        return when (val n = today.toEpochDay() - last.toEpochDay()) {
            in Long.MIN_VALUE..0L -> tr("done today")
            1L -> tr("done yesterday")
            else -> tr("done {n} days ago", "n" to n)
        } + (done_by[done.first()]?.let { " " + tr("by {name}", "name" to it) } ?: "")
    }

    /** Whether it belongs on this day's page: due (late ones wait in today), or done then. */
    fun isOn(day: LocalDate, today: LocalDate = Dates.today()): Boolean =
        day.toString() in done || (if (day == today) due <= day.toString() else day > today && due == day.toString())
}

/** "Tomorrow", "Friday" or "Jan 3"; the year only when it's a long way off. */
private fun nextText(d: LocalDate, today: LocalDate) =
    if (d > today.plusDays(6) && d < today.plusMonths(10)) Dates.shortMonthDay(d) else Dates.relative(d, today)

/** "Shared with Anna and Bob", or null when it isn't. */
fun sharedWith(people: List<ChatPerson>): String? {
    val names = people.map { it.username }
    return if (names.isEmpty()) null else tr("Shared with {names}", "names" to listOfNames(names))
}

/** 14 -> "Every 2 weeks" */
fun everyText(days: Int): String {
    val size = listOf(365, 30, 7, 1).first { days % it == 0 }
    return everyText(days / size, size)
}

/** The same with [n] periods of [size] days: a day, a week, a month (30) or a year. */
fun everyText(n: Int, size: Int): String = when (size) {
    365 -> if (n == 1) tr("Every year") else tr("Every {n} years", "n" to n)
    30 -> if (n == 1) tr("Every month") else tr("Every {n} months", "n" to n)
    7 -> if (n == 1) tr("Every week") else tr("Every {n} weeks", "n" to n)
    else -> if (n == 1) tr("Every day") else tr("Every {n} days", "n" to n)
}

@Serializable
data class Room(
    val id: Long, val name: String, val icon: String = "", val kind: String = "", val chores: List<Chore> = emptyList(),
    /** Whose room it is, when it's shared with you. "" for your own. */
    val owner: String = "",
    /** Accounts your own room is shared with. */
    val people: List<ChatPerson> = emptyList(),
) {
    /** Whoever ticked a shared chore keeps it; only they and the owner can take it away. */
    fun canUntick(c: Chore, day: String): Boolean = owner.isEmpty() || day !in c.done_by

    /** 1 just after cleaning, down to 0 when everything is due again. */
    fun fresh(today: LocalDate = Dates.today()): Float =
        if (chores.isEmpty()) 0f
        else chores.map { c -> (((Dates.parse(c.due) ?: today).toEpochDay() - today.toEpochDay()).toFloat() / c.every_days).coerceIn(0f, 1f) }.average().toFloat()

    fun late(today: LocalDate = Dates.today()): Int = chores.maxOfOrNull { it.daysLate(today) } ?: 0
    fun due(today: LocalDate = Dates.today()): Int = chores.count { it.due <= today.toString() }

    fun text(today: LocalDate = Dates.today()): String {
        val late = late(today)
        val due = due(today)
        return when {
            chores.isEmpty() -> tr("No chores yet")
            late > 0 -> if (late == 1) tr("{due} to do, up to {late} day late", "due" to due, "late" to late) else tr("{due} to do, up to {late} days late", "due" to due, "late" to late)
            due > 0 -> tr("{due} to do today", "due" to due)
            else -> tr("Fresh, next {next}", "next" to Dates.parse(chores.minOf { it.due })?.let { nextText(it, today) }.orEmpty().replace(tr("Tomorrow"), tr("tomorrow")))
        }
    }
}

@Serializable
data class CleaningPlan(val rooms: List<Room> = emptyList(), val stars: Int = 0) {
    /** The chores of a day with their rooms: those still to do first, and of those the ones with a time. */
    fun on(day: LocalDate, today: LocalDate = Dates.today()): List<Pair<Room, Chore>> =
        rooms.flatMap { r -> r.chores.filter { it.isOn(day, today) }.map { r to it } }
            .sortedWith(compareBy({ day.toString() in it.second.done }, { it.second.time ?: "99" }))

    /** How many minutes the chores still to do on a day take, as far as they were given a length. */
    fun minutesOn(day: LocalDate): Int = on(day).sumOf { (_, c) -> if (day.toString() in c.done) 0 else c.minutes ?: 0 }

    /** The same, with a chore done on a day, or not after all. */
    fun ticked(choreId: Long, day: String, on: Boolean): CleaningPlan {
        val c = rooms.firstNotNullOfOrNull { r -> r.chores.find { it.id == choreId } } ?: return this
        if ((day in c.done) == on) return this
        val done = if (on) (c.done + day).sortedDescending() else c.done - day
        // An unticked chore may have been moved by hand before; the server knows.
        val due = if (done.firstOrNull() == c.done.firstOrNull()) c.due
            else Dates.parse(done.firstOrNull())?.plusDays(c.every_days.toLong())?.toString() ?: day
        // A time was for that one time only.
        val same = done.firstOrNull() == c.done.firstOrNull()
        val new = c.copy(done = done, due = due, done_by = c.done_by - day, time = c.time.takeIf { same }, minutes = c.minutes.takeIf { same })
        return copy(
            rooms = rooms.map { r -> if (r.id == c.room_id) r.copy(chores = r.chores.map { if (it.id == choreId) new else it }) else r },
            // Someone else's tick put the stars in their jar.
            stars = stars + if (on) c.stars else if (day in c.done_by) 0 else -c.stars,
        )
    }
}

@Serializable
data class ChoreIdea(val title: String, val every_days: Int = 7, val stars: Int = 1)

/** A ready-made room with common chores. */
@Serializable
data class RoomIdea(val kind: String, val name: String, val icon: String = "", val chores: List<ChoreIdea> = emptyList())

/**
 * The cleaning schedule, kept on the phone so Today can show and tick chores offline. Ticks
 * made here wait in cleaning-unsent.json until the server has them (as in [Habits]).
 */
object Cleaning {
    private val _plan = MutableStateFlow(CleaningPlan())
    val plan: StateFlow<CleaningPlan> = _plan

    /** "chore|day" to done or not. */
    private val _unsent = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val unsent: StateFlow<Map<String, Boolean>> = _unsent
    private var file: File? = null
    private var unsentFile: File? = null
    private val sending = Mutex()
    private val ticks = MapSerializer(String.serializer(), Boolean.serializer())

    fun init(context: Context) {
        val f = File(context.filesDir, "cleaning.json").also { file = it }
        val u = File(context.filesDir, "cleaning-unsent.json").also { unsentFile = it }
        _plan.value = if (f.exists()) runCatching { json.decodeFromString(CleaningPlan.serializer(), f.readText()) }.getOrDefault(CleaningPlan()) else CleaningPlan()
        _unsent.value = if (u.exists()) runCatching { json.decodeFromString(ticks, u.readText()) }.getOrDefault(emptyMap()) else emptyMap()
    }

    private fun save(p: CleaningPlan) {
        _plan.value = p
        file?.let { runCatching { it.writeText(json.encodeToString(CleaningPlan.serializer(), p)) } }
    }

    private fun saveUnsent(map: Map<String, Boolean>) {
        _unsent.value = map
        unsentFile?.let { f -> runCatching { if (map.isEmpty()) f.delete() else f.writeText(json.encodeToString(ticks, map)) } }
    }

    /** Take the server's answer, with the ticks it hasn't had yet on top. */
    @Synchronized
    fun set(fresh: CleaningPlan) = save(_unsent.value.entries.fold(fresh) { p, (key, on) ->
        val (id, day) = key.split('|')
        p.ticked(id.toLong(), day, on)
    })

    /** Tick a chore, or untick it. Shown at once and sent with [flush]. */
    @Synchronized
    fun tick(choreId: Long, day: LocalDate, on: Boolean) {
        saveUnsent(_unsent.value + ("$choreId|$day" to on))
        save(_plan.value.ticked(choreId, day.toString(), on))
    }

    /** The server has this one, unless it was changed again in the meantime. */
    @Synchronized
    private fun sent(key: String, on: Boolean) {
        if (_unsent.value[key] == on) saveUnsent(_unsent.value - key)
    }

    /** Send the waiting ticks. Returns an error message, or null. */
    suspend fun flush(api: Api): String? = sending.withLock { sendAll(api) }

    private suspend fun sendAll(api: Api): String? {
        for ((key, on) in _unsent.value) {
            val (id, day) = key.split('|')
            try {
                val fresh = api.setChoreDay(id.toLong(), day, on)
                sent(key, on)
                set(fresh)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ServerException) {
                // The chore is gone, or the day too long ago: sending it again won't help.
                if (e.code !in listOf(400, 404, 409, 422)) return e.message
                sent(key, on)
            } catch (e: Exception) {
                return e.message ?: tr("Couldn't reach the server")
            }
        }
        return null
    }

    /** Send what waits, then fetch everything. Returns an error message, or null. */
    suspend fun sync(api: Api): String? = change(api) { api.cleaning() }

    /** Make a change on the server; every answer brings all rooms back. One at a time, after the ticks. */
    suspend fun change(api: Api, call: suspend () -> CleaningPlan): String? = sending.withLock {
        sendAll(api) ?: try {
            set(call())
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: tr("Couldn't reach the server")
        }
    }

    /** On logout: the rooms stay private to their account. */
    @Synchronized
    fun clear() {
        saveUnsent(emptyMap())
        _plan.value = CleaningPlan()
        file?.delete()
    }
}

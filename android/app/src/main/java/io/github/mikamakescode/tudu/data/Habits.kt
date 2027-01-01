package io.github.mikamakescode.tudu.data

import android.content.Context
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

/** Someone in the family. They need no account. See backend/app/habit_routes.py. */
@Serializable
data class Person(val id: Long, val name: String, val icon: String = "", val is_me: Boolean = false, val stars: Int = 0)

/** "24 of 30 days": days shown up, out of the days it was planned. */
@Serializable
data class HabitRate(val shown: Int = 0, val due: Int = 0) {
    val part: Float get() = if (due > 0) (shown.toFloat() / due).coerceAtMost(1f) else 0f
}

const val TARGET = "target"
const val FLOOR = "floor"

/** A part of a timed habit, with a bell when it is over. */
@Serializable
data class HabitStep(val name: String, val minutes: Int)

@Serializable
data class Habit(
    val id: Long,
    val person_id: Long,
    val title: String,
    val icon: String = "",
    /** What counts on a good day, and the least that still counts on a bad one. */
    val target: String = "",
    val floor: String = "",
    /** Weekdays, 0 = Monday, as in "024". With per_week, any day, that many times a week. */
    val days: String = "0123456",
    val per_week: Int = 0,
    /** Done with a Start button and a timer, such as meditation; 0 is just ticked. The sum of the steps, if any. */
    val minutes: Int = 0,
    /** Stopping early after this long counts as a bad day. 0: it doesn't. */
    val floor_minutes: Int = 0,
    val steps: List<HabitStep> = emptyList(),
    /** A guided recording or video, instead of bells. */
    val link: String = "",
    /** "07:30", or "" for no reminder. */
    val remind_at: String = "",
    val started_on: String = "",
    val paused: Boolean = false,
    val rate: HabitRate = HabitRate(),
    /** The last 100 days: day to [TARGET] or [FLOOR]. */
    val recent: Map<String, String> = emptyMap(),
) {
    fun level(day: LocalDate): String? = recent[day.toString()]

    /** Whether it belongs on this day's page. */
    fun isOn(day: LocalDate): Boolean {
        if (level(day) != null) return true
        if (paused || day.toString() < started_on) return false
        if (per_week == 0) return ('0' + (day.dayOfWeek.value - 1)) in days
        // "3 times a week" is done for the week after three days.
        val monday = day.minusDays(day.dayOfWeek.value - 1L)
        return (0L..6L).count { level(monday.plusDays(it)) != null } < per_week
    }

    val whenText: String
        get() = when {
            per_week == 1 -> tr("Once a week")
            per_week > 0 -> tr("{per_week} times a week", "per_week" to per_week)
            days == "0123456" -> tr("Every day")
            days == "01234" -> tr("Weekdays")
            days == "56" -> tr("Weekends")
            else -> days.map { WEEKDAYS[it - '0'] }.joinToString(", ")
        }

    val rateText: String get() = when {
        per_week > 0 -> tr("{done} of {due} times", "done" to rate.shown, "due" to rate.due)
        rate.due == 1 -> tr("{done} of {due} day", "done" to rate.shown, "due" to rate.due)
        else -> tr("{done} of {due} days", "done" to rate.shown, "due" to rate.due)
    }
}

val WEEKDAYS = listOf(tr("Mon"), tr("Tue"), tr("Wed"), tr("Thu"), tr("Fri"), tr("Sat"), tr("Sun"))

@Serializable
data class Reward(val id: Long, val person_id: Long, val title: String, val icon: String = "", val price: Int = 20, val trophy: String = "")

@Serializable
data class Trophy(val id: Long, val person_id: Long, val title: String, val icon: String = "", val reward: String = "", val day: String)

/** What went in or out of the jar. [trophy_id] is set on a reward that can still be handed back. */
@Serializable
data class StarLine(val id: Long, val amount: Int, val day: String, val text: String, val trophy_id: Long? = null)

@Serializable
data class HabitMonth(val month: String, val shown: Int = 0, val due: Int = 0)

@Serializable
data class HabitStats(val total: Int = 0, val target: Int = 0, val months: List<HabitMonth> = emptyList(), val weekdays: List<HabitRate> = emptyList())

@Serializable
data class Family(
    val people: List<Person> = emptyList(),
    val habits: List<Habit> = emptyList(),
    val rewards: List<Reward> = emptyList(),
    val trophies: List<Trophy> = emptyList(),
) {
    /** The same, with a day ticked for [level], or unticked (null). */
    fun ticked(habitId: Long, day: String, level: String?, today: LocalDate): Family {
        val h = habits.find { it.id == habitId } ?: return this
        val old = h.recent[day]
        if (old == level) return this
        val change = (if (level != null) 1 else 0) - (if (old != null) 1 else 0)
        val inWindow = day > today.minusDays(30).toString()
        val new = h.copy(
            recent = if (level == null) h.recent - day else h.recent + (day to level),
            rate = if (inWindow) h.rate.copy(shown = h.rate.shown + change) else h.rate,
        )
        return copy(
            habits = habits.map { if (it.id == habitId) new else it },
            people = people.map { if (it.id == h.person_id) it.copy(stars = it.stars + change) else it },
        )
    }
}

/**
 * Everyone's habits, kept on the phone so Today can show and tick them offline. Ticks made
 * here wait in habits-unsent.json until the server has them.
 */
object Habits {
    private val _family = MutableStateFlow(Family())
    val family: StateFlow<Family> = _family

    /** "habit|day" to the level, or empty for unticked. */
    private val _unsent = MutableStateFlow<Map<String, String>>(emptyMap())
    val unsent: StateFlow<Map<String, String>> = _unsent
    private var file: File? = null
    private var unsentFile: File? = null
    private val sending = Mutex()
    private val ticks = MapSerializer(String.serializer(), String.serializer())

    fun init(context: Context) {
        val f = File(context.filesDir, "habits.json").also { file = it }
        val u = File(context.filesDir, "habits-unsent.json").also { unsentFile = it }
        _family.value = if (f.exists()) runCatching { json.decodeFromString(Family.serializer(), f.readText()) }.getOrDefault(Family()) else Family()
        _unsent.value = if (u.exists()) runCatching { json.decodeFromString(ticks, u.readText()) }.getOrDefault(emptyMap()) else emptyMap()
    }

    private fun save(f: Family) {
        _family.value = f
        file?.let { runCatching { it.writeText(json.encodeToString(Family.serializer(), f)) } }
    }

    private fun saveUnsent(map: Map<String, String>) {
        _unsent.value = map
        unsentFile?.let { f -> runCatching { if (map.isEmpty()) f.delete() else f.writeText(json.encodeToString(ticks, map)) } }
    }

    /** Take the server's answer, with the ticks it hasn't had yet on top. */
    @Synchronized
    fun set(fresh: Family) {
        val today = Dates.today()
        save(_unsent.value.entries.fold(fresh) { f, (key, level) ->
            val (id, day) = key.split('|')
            f.ticked(id.toLong(), day, level.ifEmpty { null }, today)
        })
    }

    /** Tick a day, or untick it with null. Shown at once and sent with [flush]. */
    @Synchronized
    fun tick(habitId: Long, day: LocalDate, level: String?) {
        saveUnsent(_unsent.value + ("$habitId|$day" to level.orEmpty()))
        save(_family.value.ticked(habitId, day.toString(), level, Dates.today()))
    }

    /** The server has this one, unless it was changed again in the meantime. */
    @Synchronized
    private fun sent(key: String, level: String) {
        if (_unsent.value[key] == level) saveUnsent(_unsent.value - key)
    }

    /** Send the waiting ticks. Returns an error message, or null. */
    suspend fun flush(api: Api): String? = sending.withLock { sendAll(api) }

    private suspend fun sendAll(api: Api): String? {
        for ((key, level) in _unsent.value) {
            val (id, day) = key.split('|')
            try {
                val fresh = api.setHabitDay(id.toLong(), day, level.ifEmpty { null })
                sent(key, level)
                set(fresh)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ServerException) {
                // The habit is gone, or the day too long ago: sending it again won't help.
                if (e.code !in listOf(400, 404, 409, 422)) return e.message
                sent(key, level)
            } catch (e: Exception) {
                return e.message ?: tr("Couldn't reach the server")
            }
        }
        return null
    }

    /** Send what waits, then fetch everything. Returns an error message, or null. */
    suspend fun sync(api: Api): String? = change(api) { api.family() }

    /**
     * Make a change on the server; every answer brings the whole family back. One at a time, so
     * an older answer can't replace a newer one, and after the ticks, whose stars it may need.
     */
    suspend fun change(api: Api, call: suspend () -> Family): String? = sending.withLock {
        sendAll(api) ?: try {
            set(call())
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: tr("Couldn't reach the server")
        }
    }

    /** On logout: the family stays private to its account. */
    @Synchronized
    fun clear() {
        saveUnsent(emptyMap())
        _family.value = Family()
        file?.delete()
    }
}

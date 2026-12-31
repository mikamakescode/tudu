package io.github.mikamakescode.tudu.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.File
import java.time.LocalDate

private const val MIN = 60_000L

/** A timed habit being done right now, such as meditating. Times are milliseconds. */
@Serializable
data class Sitting(
    val habit: Long,
    val title: String,
    val icon: String = "",
    /** The day it was started on, which is the one it is ticked for. */
    val day: String,
    val minutes: Int,
    val floorMinutes: Int = 0,
    val steps: List<HabitStep> = emptyList(),
    /** A recording is playing: no bells through it. */
    val link: String = "",
    val startedAt: Long,
    val pausedAt: Long? = null,
    val pausedMs: Long = 0,
) {
    val total: Long get() = minutes * MIN
    fun spent(now: Long): Long = ((pausedAt ?: now) - startedAt - pausedMs).coerceIn(0, total)
    fun left(now: Long): Long = total - spent(now)

    /** When something happens, counted from the start: each step's end, and the end of it all. */
    val marks: List<Long> get() = steps.runningFold(0L) { at, s -> at + s.minutes * MIN }.drop(1).ifEmpty { listOf(total) }

    /** The step it is at, or -1 without steps. */
    fun stepAt(now: Long): Int = if (steps.isEmpty()) -1 else marks.indexOfFirst { spent(now) < it }.let { if (it < 0) steps.lastIndex else it }

    /** How long until the next mark, or null when there are none left (or it is paused). */
    fun untilNext(now: Long): Long? = if (pausedAt != null) null else marks.firstOrNull { it > spent(now) }?.minus(spent(now))
}

/** How it ended: [TARGET], [FLOOR], or too short to count (null). */
data class Ending(val title: String, val icon: String, val minutes: Int, val level: String?, val floorMinutes: Int, val day: String, val habit: Long, val link: String)

/** The one that is running, kept on the phone so it goes on when Android closes TUDU. */
object Sittings {
    private val _now = MutableStateFlow<Sitting?>(null)
    val now: StateFlow<Sitting?> = _now
    val ending = MutableStateFlow<Ending?>(null)

    /** The quiet page: closed (null), or open for this habit. */
    val open = MutableStateFlow<Long?>(null)
    private var file: File? = null

    fun init(context: Context) {
        val f = File(context.filesDir, "sitting.json").also { file = it }
        _now.value = if (f.exists()) runCatching { json.decodeFromString(Sitting.serializer(), f.readText()) }.getOrNull() else null
        // Starting afresh, no page is open.
        ending.value = null
        open.value = null
    }

    private fun keep(s: Sitting?) {
        _now.value = s
        file?.let { f -> runCatching { if (s == null) f.delete() else f.writeText(json.encodeToString(Sitting.serializer(), s)) } }
    }

    @Synchronized
    fun begin(h: Habit, at: Long, today: LocalDate) {
        ending.value = null
        keep(Sitting(h.id, h.title, h.icon, today.toString(), h.minutes, h.floor_minutes, h.steps, h.link, at))
    }

    @Synchronized
    fun pause(at: Long) = _now.value?.let { if (it.pausedAt == null) keep(it.copy(pausedAt = at)) }

    @Synchronized
    fun resume(at: Long) = _now.value?.let { s -> s.pausedAt?.let { keep(s.copy(pausedAt = null, pausedMs = s.pausedMs + at - it)) } }

    /** The time is up, or it is stopped early. Null when it had ended already, as the page and the alarm both look. */
    @Synchronized
    fun end(at: Long): Ending? {
        val s = _now.value ?: return null
        val spent = s.spent(at)
        val level = when {
            spent >= s.total -> TARGET
            s.floorMinutes > 0 && spent >= s.floorMinutes * MIN -> FLOOR
            else -> null
        }
        keep(null)
        return Ending(s.title, s.icon, (spent / MIN).toInt(), level, s.floorMinutes, s.day, s.habit, s.link).also { ending.value = it }
    }

    /** On logout. */
    @Synchronized
    fun clear() {
        keep(null)
        ending.value = null
        open.value = null
    }
}

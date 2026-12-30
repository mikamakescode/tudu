package io.github.mikamakescode.tudu.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import io.github.mikamakescode.tudu.tr

/** The evening close, the same on all of a person's devices. See /api/me/evening in backend/app/accounts.py. */
@Serializable
data class EveningState(
    /** From when Today offers it, "HH:MM", or "" for never. */
    val evening_from: String = "19:00",
    /** Minutes of tasks that make a full day. */
    val full_day_min: Int = 360,
    /** The last day that was closed. */
    val closed_day: String? = null,
)

/** What was changed on this phone; null is unchanged. */
@Serializable
data class EveningChange(val evening_from: String? = null, val full_day_min: Int? = null, val closed_day: String? = null) {
    val isEmpty get() = this == EveningChange()

    operator fun plus(o: EveningChange) =
        EveningChange(o.evening_from ?: evening_from, o.full_day_min ?: full_day_min, o.closed_day ?: closed_day)

    fun on(s: EveningState) =
        EveningState(evening_from ?: s.evening_from, full_day_min ?: s.full_day_min, listOfNotNull(closed_day, s.closed_day).maxOrNull())

    /** Only what changed is sent. */
    fun body(): JsonObject = buildJsonObject {
        evening_from?.let { put("evening_from", it) }
        full_day_min?.let { put("full_day_min", it) }
        closed_day?.let { put("closed_day", it) }
    }
}

/** Kept on the phone, so a day can be closed without a connection; changes wait until the server has them. */
object Evening {
    @Serializable
    private data class Saved(val state: EveningState = EveningState(), val unsent: EveningChange = EveningChange())

    /** The planner's day turns at four in the morning: closing at half past midnight still closes the day before. */
    private const val TURN_H = 4L

    private val _state = MutableStateFlow(EveningState())
    val state: StateFlow<EveningState> = _state
    var unsent = EveningChange()
        private set
    private var file: File? = null
    private val sending = Mutex()

    /** Tests set another time. */
    var now: () -> LocalDateTime = { LocalDateTime.now() }

    fun init(context: Context) {
        val f = File(context.filesDir, "evening.json").also { file = it }
        val saved = if (f.exists()) runCatching { json.decodeFromString(Saved.serializer(), f.readText()) }.getOrNull() else null
        _state.value = saved?.state ?: EveningState()
        unsent = saved?.unsent ?: EveningChange()
    }

    private fun save(s: EveningState, waiting: EveningChange) {
        _state.value = s
        unsent = waiting
        file?.let { runCatching { it.writeText(json.encodeToString(Saved.serializer(), Saved(s, waiting))) } }
    }

    /** The day that would be closed at [at]. */
    fun day(at: LocalDateTime = now()): LocalDate = at.minusHours(TURN_H).toLocalDate()

    fun closed(s: EveningState = state.value, at: LocalDateTime = now()) = (s.closed_day ?: "") >= day(at).toString()

    /** Late enough for Today to offer it. */
    fun late(s: EveningState = state.value, at: LocalDateTime = now()): Boolean {
        val from = runCatching { LocalTime.parse(s.evening_from) }.getOrNull() ?: return false
        return at.toLocalTime().minusHours(TURN_H) >= from.minusHours(TURN_H)
    }

    /** Shown at once and sent with [sync]. */
    @Synchronized
    fun change(c: EveningChange) = save(c.on(state.value), unsent + c)

    /** The server's answer, with what it hasn't had yet on top. */
    @Synchronized
    private fun set(fresh: EveningState, sent: EveningChange) {
        val waiting = if (unsent == sent) EveningChange() else unsent
        save(waiting.on(fresh), waiting)
    }

    /** Send what was changed here, else fetch. Returns an error message, or null. */
    suspend fun sync(api: Api): String? = sending.withLock {
        val mine = unsent
        try {
            set(if (mine.isEmpty) api.evening() else api.saveEvening(mine.body()), mine)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: ServerException) {
            // Refused for good: sending it again won't help. (404 is a server from before the evening close.)
            if (e.code == 422) save(state.value, EveningChange())
            e.message
        } catch (e: Exception) {
            e.message ?: tr("Couldn't reach the server")
        }
    }

    /** On logout: the next person has their own. */
    @Synchronized
    fun clear() = save(EveningState(), EveningChange())
}

/** Tasks still open at the end of a day, late ones included. */
fun Snapshot.leftOver(day: LocalDate): List<Task> = planned.filter { !it.done && it.due_date != null && it.due_date <= day.toString() }

/** Someday would lose these: they follow a rhythm, a plant or a best-before date. */
val Task.needsDay: Boolean get() = recurrence != null || plant_id != null || plant_care != null || prep_item_id != null

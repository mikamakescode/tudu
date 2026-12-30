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
import java.text.NumberFormat
import java.time.LocalDate
import kotlin.math.roundToInt
import io.github.mikamakescode.tudu.tr

/** Each kind of workout, and what is worth writing down about it. [km]: distance in km, or metres in the water. */
enum class WorkoutKind(val key: String, val label: String, val icon: String, val km: Boolean? = null, val link: Boolean = false, val exercises: Boolean = false) {
    Strength("strength", tr("Strength"), "🏋️", exercises = true),
    Run("run", tr("Run##workout"), "🏃", km = true),
    Rebounder("rebounder", tr("Rebounder"), "🤸", link = true, exercises = true),
    Yoga("yoga", tr("Yoga"), "🧘", link = true),
    Video("video", tr("YouTube class"), "📺", link = true),
    Vr("vr", tr("VR"), "🥽"),
    Swim("swim", tr("Swim"), "🏊", km = false),
    Other("other", tr("Something else"), "⭐", link = true, exercises = true);

    companion object {
        /** A kind this version doesn't know counts as something else. */
        fun of(key: String) = entries.find { it.key == key } ?: Other
    }
}

/** What a suggested plan can take into account: the server's key and the words on the button. */
val LEVELS = listOf("new" to tr("New to it"), "some" to tr("Some experience"), "experienced" to tr("Experienced"))
val GOALS = listOf("strength" to tr("Get stronger"), "stamina" to tr("Better stamina"), "flexibility" to tr("More flexible"), "weight" to tr("Lose weight"), "energy" to tr("More energy"), "moving" to tr("Just get moving"))
val EFFORTS = listOf("gentle" to tr("Gentle"), "moderate" to tr("Moderate"), "hard" to tr("Hard"))
const val NOTHING = "none"
val EQUIPMENT = listOf("dumbbells" to tr("Dumbbells"), "kettlebell" to tr("Kettlebell"), "bands" to tr("Bands"), "mat" to tr("Mat"), "pullup" to tr("Pull-up bar"), "gym" to tr("Gym"), NOTHING to tr("Nothing##equipment"))
val EASY_ON = listOf("knees" to tr("Knees"), "back" to tr("Back##body"), "shoulders" to tr("Shoulders"), "wrists" to tr("Wrists"), "impact" to tr("Low impact only"))

const val WEIGHT = "weight"
const val REPS = "reps"
const val TIME = "time"

/** One line of a routine. [measure] is what a set is counted in: [WEIGHT] (and reps), [REPS] or [TIME]. */
@Serializable
data class RoutineExercise(
    val name: String = "",
    val measure: String = WEIGHT,
    val sets: Int = 3,
    val reps: Int = 0,
    /** The weight to begin with; after that, last time's are used. */
    val weight: Double = 0.0,
    val seconds: Int = 0,
    val note: String = "",
)

/** See backend/app/workout_models.py. [id] 0: not saved yet. */
@Serializable
data class Routine(
    val id: Long = 0,
    val name: String = "",
    val icon: String = "",
    val kind: String = "strength",
    /** Weekdays, 0 = Monday, as in "024". Empty: no fixed day. */
    val days: String = "",
    /** What to aim for; 0 is nothing in particular. */
    val minutes: Int = 0,
    val metres: Int = 0,
    val link: String = "",
    val note: String = "",
    val exercises: List<RoutineExercise> = emptyList(),
) {
    val type get() = WorkoutKind.of(kind)
    val shownIcon get() = icon.ifEmpty { type.icon }

    val daysText: String
        get() = when (days) {
            "" -> tr("No fixed day")
            "0123456" -> tr("Every day")
            else -> days.map { WEEKDAYS[it - '0'] }.joinToString(", ")
        }

    val about: String
        get() = listOf(
            if (exercises.isEmpty()) "" else if (exercises.size == 1) tr("1 exercise") else tr("{count} exercises", "count" to exercises.size),
            if (metres > 0) distanceText(metres, type) else "",
            if (minutes > 0) tr("{duration_min} min", "duration_min" to minutes) else "",
        ).filter { it.isNotEmpty() }.joinToString(" · ")

    /** Without what this kind doesn't use, ready to be saved. */
    fun tidy() = copy(
        name = name.trim(), link = if (type.link) link.trim() else "", note = note.trim(), metres = if (type.km != null) metres else 0,
        exercises = if (!type.exercises) emptyList() else exercises.filter { it.name.isNotBlank() }.map {
            it.copy(
                name = it.name.trim(), sets = it.sets.coerceAtLeast(1), note = it.note.trim(),
                reps = if (it.measure == TIME) 0 else it.reps,
                weight = if (it.measure == WEIGHT) it.weight else 0.0,
                seconds = if (it.measure == TIME) it.seconds else 0,
            )
        },
    )

    companion object {
        /** A new routine of a kind. The rebounder comes with an easy first session, as a place to begin. */
        fun blank(kind: WorkoutKind) = if (kind != WorkoutKind.Rebounder) Routine(kind = kind.key) else {
            fun step(name: String, seconds: Int, note: String = "", sets: Int = 1) = RoutineExercise(name, TIME, sets, seconds = seconds, note = note)
            Routine(
                kind = kind.key, name = tr("First bounces"), minutes = 10,
                note = tr("Keep the jumps low, just a few centimetres, and press down into the mat. Stop if you feel faint or something hurts. When this gets easy, add a minute or two at a time."),
                exercises = listOf(
                    step(tr("Gentle bounce"), 120, tr("Feet stay on the mat. Soft knees.")),
                    step(tr("March on the spot"), 60),
                    step(tr("Low jumps"), 60, tr("Then march until your breath is back."), 2),
                    step(tr("Easy jog"), 60, tr("Back straight, knees only a little up."), 2),
                    step(tr("Gentle bounce to finish"), 120, tr("Slow down bit by bit before stepping off.")),
                ),
            )
        }
    }
}

@Serializable
data class WorkoutSet(val reps: Int = 0, val weight: Double = 0.0, val seconds: Int = 0, val done: Boolean = false)

@Serializable
data class WorkoutExercise(val name: String, val measure: String = WEIGHT, val note: String = "", val sets: List<WorkoutSet> = emptyList())

const val PLANNED = "planned"
const val STARTED = "started"
const val DONE = "done"
const val SKIPPED = "skipped"

@Serializable
data class Workout(
    val uid: String,
    val routine_id: Long? = null,
    /** The weekday it was planned for, also after it was moved to another day. */
    val planned_day: String? = null,
    val day: String,
    val status: String = PLANNED,
    val name: String,
    val icon: String = "",
    val kind: String = "strength",
    val seconds: Int = 0,
    val metres: Int = 0,
    /** 1 easy, 2 just right, 3 hard; 0 not said. */
    val feeling: Int = 0,
    val note: String = "",
    val exercises: List<WorkoutExercise> = emptyList(),
) {
    val type get() = WorkoutKind.of(kind)
    val shownIcon get() = icon.ifEmpty { type.icon }
    val begun get() = status == STARTED || status == DONE

    /** Time per kilometre, or per 100 metres in the water. */
    val pace: String
        get() {
            val km = type.km
            if (km == null || seconds == 0 || metres == 0) return ""
            return clockText((seconds.toDouble() / metres * if (km) 1000 else 100).roundToInt()) + if (km) " " + tr("per km") else " " + tr("per 100 m")
        }

    val doneText: String
        get() = listOf(if (seconds > 0) secondsText(seconds) else "", if (metres > 0) distanceText(metres, type) else "", pace)
            .filter { it.isNotEmpty() }.joinToString(" · ")

    /** Done. With no set ticked at all, everything was done as it stands. */
    fun finished(today: LocalDate): Workout {
        val none = exercises.none { e -> e.sets.any { it.done } }
        return copy(
            status = DONE,
            day = minOf(day, today.toString()),
            exercises = if (none) exercises.map { e -> e.copy(sets = e.sets.map { it.copy(done = true) }) } else exercises,
        )
    }
}

/** A place in the week: a routine on one of its days, or a workout already moved or done. */
@Serializable
data class WorkoutPlace(
    val uid: String,
    val routine_id: Long? = null,
    val planned_day: String? = null,
    val day: String,
    val status: String = PLANNED,
    val name: String,
    val icon: String = "",
    val kind: String = "strength",
    /** Its day went by, and the routine hasn't come round again. */
    val missed: Boolean = false,
) {
    val shownIcon get() = icon.ifEmpty { WorkoutKind.of(kind).icon }
}

@Serializable
data class LastTime(val uid: String, val day: String, val seconds: Int = 0, val metres: Int = 0, val sets: List<WorkoutSet> = emptyList())

/** What stays the same from one suggestion to the next. The server remembers it. */
@Serializable
data class WorkoutAbout(val levels: Map<String, String> = emptyMap(), val equipment: List<String> = emptyList(), val easy_on: List<String> = emptyList()) {
    fun withLevel(kind: String, level: String) = copy(levels = if (levels[kind] == level) levels - kind else levels + (kind to level))
    /** "Nothing" and the rest rule each other out. */
    fun withEquipment(key: String) = copy(equipment = equipment.filter { (it == NOTHING) == (key == NOTHING) }.toggled(key))
    fun withEasyOn(key: String) = copy(easy_on = easy_on.toggled(key))
}

fun List<String>.toggled(key: String) = if (key in this) this - key else this + key

@Serializable
data class WorkoutState(
    val routines: List<Routine> = emptyList(),
    val plan: List<WorkoutPlace> = emptyList(),
    val workouts: List<Workout> = emptyList(),
    /** The latest two times, by lower-case exercise name and by routine id. */
    val last_exercises: Map<String, List<LastTime>> = emptyMap(),
    val last_routines: Map<String, List<LastTime>> = emptyMap(),
    /** Whether the server has an AI to suggest a plan. */
    val ai: Boolean = false,
    val about: WorkoutAbout = WorkoutAbout(),
) {
    fun on(day: LocalDate) = day.toString().let { d -> plan.filter { it.day == d } }
    val missed get() = plan.filter { it.missed }
    fun routine(id: Long?) = routines.find { it.id == id }

    /** The last time before this workout that an exercise, or a routine, was done. */
    fun lastSets(name: String, uid: String, day: String) = last_exercises[keyOf(name)]?.find { it.uid != uid && it.day <= day }
    fun lastOf(routine: Long?, uid: String, day: String) = last_routines["$routine"]?.find { it.uid != uid && it.day <= day }

    /** The same, with this workout as it is now. */
    fun with(w: Workout) = copy(
        workouts = workouts.filter { it.uid != w.uid } + w,
        plan = WorkoutPlace(w.uid, w.routine_id, w.planned_day, w.day, w.status, w.name, w.icon, w.kind).let { p ->
            if (plan.any { it.uid == w.uid }) plan.map { if (it.uid == w.uid) p else it } else plan + p
        },
    )

    /** A workout to open: as written so far, or filled in from the routine and last time. */
    fun open(uid: String, today: LocalDate): Workout? {
        workouts.find { it.uid == uid }?.takeIf { it.begun }?.let { return it }
        val p = plan.find { it.uid == uid } ?: return null
        return filled(Workout(p.uid, p.routine_id, p.planned_day, p.day, p.status, p.name, p.icon, p.kind), today)
    }

    fun filled(w: Workout, today: LocalDate): Workout {
        val r = routine(w.routine_id) ?: return w
        // How long a class or a game takes is known beforehand; a run is timed.
        val timed = w.type == WorkoutKind.Strength || w.type.km != null
        return w.copy(
            seconds = if (timed) 0 else r.minutes * 60,
            exercises = r.exercises.map { e ->
                val last = lastSets(e.name, w.uid, today.toString())?.sets
                WorkoutExercise(e.name, e.measure, e.note, List(e.sets) { i ->
                    last?.getOrElse(i) { last.last() }?.copy(done = false) ?: WorkoutSet(e.reps, e.weight, e.seconds)
                })
            },
        )
    }
}

@Serializable
data class ExercisePoint(val day: String, val weight: Double = 0.0, val reps: Int = 0, val seconds: Int = 0)

@Serializable
data class ExerciseProgress(val name: String, val measure: String = WEIGHT, val points: List<ExercisePoint> = emptyList())

@Serializable
data class KindWeek(val monday: String, val count: Int = 0, val seconds: Int = 0, val metres: Int = 0)

@Serializable
data class KindProgress(val kind: String, val count: Int = 0, val seconds: Int = 0, val metres: Int = 0, val weeks: List<KindWeek> = emptyList())

@Serializable
data class WorkoutProgress(val exercises: List<ExerciseProgress> = emptyList(), val kinds: List<KindProgress> = emptyList())

/** What to ask the AI for. */
@Serializable
data class SuggestAsk(
    val kinds: List<String> = emptyList(),
    val goals: List<String> = emptyList(),
    val days: String = "024",
    val minutes: Int = 30,
    val effort: String = "",
    val about: WorkoutAbout = WorkoutAbout(),
    val wishes: String = "",
)

@Serializable
data class WorkoutSuggestion(val summary: String = "", val routines: List<Routine> = emptyList())

// ---------- In words ----------

fun keyOf(name: String) = name.lowercase().trim().split(Regex("\\s+")).joinToString(" ")
private fun number(n: Double) = NumberFormat.getInstance().apply { maximumFractionDigits = 2 }.format(n)
/** 95 -> "1:35", 3725 -> "1:02:05" */
fun clockText(s: Int): String = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
fun secondsText(s: Int): String = if (s < 60) "$s s" else if (s % 60 == 0) tr("{duration_min} min", "duration_min" to s / 60) else tr("{duration_min} min", "duration_min" to clockText(s))
fun distanceText(m: Int, kind: WorkoutKind): String = if (kind.km == false) "${number(m.toDouble())} m" else tr("{n} km", "n" to number(m / 1000.0))

fun setText(measure: String, reps: Int, weight: Double, seconds: Int): String = when {
    measure == TIME -> secondsText(seconds)
    measure == WEIGHT && weight > 0 -> tr("{reps} × {number} kg", "reps" to reps, "number" to number(weight))
    else -> tr("{reps} reps", "reps" to reps)
}

/** "3 sets of 8 × 20 kg" when they are all alike, otherwise each of them. */
fun setsText(sets: List<WorkoutSet>, measure: String): String {
    val all = sets.map { setText(measure, it.reps, it.weight, it.seconds) }
    return if (all.size > 1 && all.distinct().size == 1) tr("{count} sets of {all}", "count" to all.size, "all" to all[0]) else all.joinToString(", ")
}

/**
 * The person's workouts, kept on the phone so they can be opened and written without a connection.
 * What is written waits in workouts-unsent.json until the server has it.
 */
object Workouts {
    private val _state = MutableStateFlow(WorkoutState())
    val state: StateFlow<WorkoutState> = _state
    private val _unsent = MutableStateFlow<Map<String, Workout>>(emptyMap())
    val unsent: StateFlow<Map<String, Workout>> = _unsent
    /** Extra workouts opened but not written in yet. */
    private val drafts = mutableMapOf<String, Workout>()
    private var file: File? = null
    private var unsentFile: File? = null
    private val sending = Mutex()
    private val waiting = MapSerializer(String.serializer(), Workout.serializer())

    fun init(context: Context) {
        val f = File(context.filesDir, "workouts.json").also { file = it }
        val u = File(context.filesDir, "workouts-unsent.json").also { unsentFile = it }
        _state.value = if (f.exists()) runCatching { json.decodeFromString(WorkoutState.serializer(), f.readText()) }.getOrDefault(WorkoutState()) else WorkoutState()
        _unsent.value = if (u.exists()) runCatching { json.decodeFromString(waiting, u.readText()) }.getOrDefault(emptyMap()) else emptyMap()
    }

    private fun save(s: WorkoutState) {
        _state.value = s
        file?.let { runCatching { it.writeText(json.encodeToString(WorkoutState.serializer(), s)) } }
    }

    private fun saveUnsent(map: Map<String, Workout>) {
        _unsent.value = map
        unsentFile?.let { f -> runCatching { if (map.isEmpty()) f.delete() else f.writeText(json.encodeToString(waiting, map)) } }
    }

    /** Take the server's answer, with what it hasn't had yet on top. */
    @Synchronized
    fun set(fresh: WorkoutState) = save(_unsent.value.values.fold(fresh) { s, w -> s.with(w) })

    /** What was just said along with a question to the AI, which the server remembers. */
    @Synchronized
    fun remember(about: WorkoutAbout) = save(_state.value.copy(about = about))

    /** Write a workout as it is now. Shown at once and sent with [flush]. */
    @Synchronized
    fun write(w: Workout) {
        drafts.remove(w.uid)
        saveUnsent(_unsent.value + (w.uid to w))
        save(_state.value.with(w))
    }

    fun open(uid: String): Workout? = _state.value.open(uid, Dates.today()) ?: drafts[uid]

    /** Something outside the plan: a routine on another day, or just a kind. Returns its uid. */
    fun extra(routine: Routine?, kind: WorkoutKind = routine!!.type): String {
        val uid = "x" + java.util.UUID.randomUUID()
        val today = Dates.today()
        drafts[uid] = _state.value.filled(
            Workout(uid, routine?.id, null, today.toString(), PLANNED, routine?.name ?: kind.label, routine?.icon ?: "", kind.key), today,
        )
        return uid
    }

    /** What to write to move a planned workout, or to skip it. */
    fun moved(uid: String, day: LocalDate): Workout? = open(uid)?.let {
        // Not begun yet: leave the sets out, so they are filled in fresh on the day.
        if (it.begun) it.copy(day = day.toString()) else it.copy(day = day.toString(), status = PLANNED, exercises = emptyList(), seconds = 0)
    }
    fun skipped(uid: String): Workout? = open(uid)?.copy(status = SKIPPED, exercises = emptyList(), seconds = 0)

    /** The server has this one, unless it was changed again in the meantime. */
    @Synchronized
    private fun sent(w: Workout) {
        if (_unsent.value[w.uid] == w) saveUnsent(_unsent.value - w.uid)
    }

    /** Send what waits. Returns an error message, or null. */
    suspend fun flush(api: Api): String? = sending.withLock { sendAll(api) }

    private suspend fun sendAll(api: Api): String? {
        for (w in _unsent.value.values) {
            try {
                val fresh = api.writeWorkout(w)
                sent(w)
                set(fresh)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ServerException) {
                // Refused for good: sending it again won't help.
                if (e.code !in listOf(400, 404, 409, 422)) return e.message
                sent(w)
            } catch (e: Exception) {
                return e.message ?: tr("Couldn't reach the server")
            }
        }
        return null
    }

    /** Send what waits, then fetch everything. Returns an error message, or null. */
    suspend fun sync(api: Api): String? = change(api) { api.workouts() }

    /** Make a change on the server, one at a time; every answer brings everything back. */
    suspend fun change(api: Api, call: suspend () -> WorkoutState): String? = sending.withLock {
        sendAll(api) ?: try {
            set(call())
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: tr("Couldn't reach the server")
        }
    }

    /** Clear what was written. A planned workout goes back to its day in the plan. */
    suspend fun forget(api: Api, uid: String): String? {
        synchronized(this) { saveUnsent(_unsent.value - uid) }
        return change(api) { api.deleteWorkout(uid) }
    }

    /** On logout: workouts are private to their account. */
    @Synchronized
    fun clear() {
        saveUnsent(emptyMap())
        drafts.clear()
        _state.value = WorkoutState()
        file?.delete()
    }
}

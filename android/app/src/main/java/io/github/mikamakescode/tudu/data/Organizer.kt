package io.github.mikamakescode.tudu.data

import android.content.Context
import io.github.mikamakescode.tudu.N_
import io.github.mikamakescode.tudu.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import java.io.File
import java.text.Normalizer
import java.time.LocalDate

/** A room, or a spot inside another place: a closet, a shelf, a box. See backend/app/organizer_routes.py. */
@Serializable
data class StoragePlace(
    val id: Long,
    val parent_id: Long? = null,
    val name: String,
    val icon: String = "",
    val note: String = "",
    val width_cm: Int? = null,
    val height_cm: Int? = null,
    val depth_cm: Int? = null,
    /** Keys of [TRAITS]. */
    val traits: List<String> = emptyList(),
    /** A key of [FLOORS] for a room; empty for what is inside one. */
    val floor: String = "",
    /** A room's spot in the drawing of the house, see [Spot]; 0 for what is inside one. */
    val at_col: Int = 0,
    val at_row: Int = 0,
    val wide: Int = 0,
    val high: Int = 0,
    /** The day it was last gone through. */
    val tidied_on: String? = null,
    /** The day it is planned for, and that task, while it isn't done. */
    val planned_on: String? = null,
    val task_id: Long? = null,
) {
    /** Gone through this year: every year starts afresh. */
    fun isTidied(today: LocalDate = Dates.today()) = tidied_on?.take(4) == today.year.toString()

    fun facts(): String = listOfNotNull(
        width_cm?.let { tr("{n} cm wide", "n" to it) }, height_cm?.let { tr("{n} cm high", "n" to it) }, depth_cm?.let { tr("{n} cm deep", "n" to it) },
        *traits.mapNotNull { TRAITS[it]?.let { name -> tr(name) } }.toTypedArray(),
    ).joinToString(", ")
}

/** Where a room is in the house, from the roof down. */
val FLOORS = mapOf("attic" to N_("Attic"), "upstairs" to N_("Upstairs"), "ground" to N_("Ground floor"), "basement" to N_("Basement"), "outside" to N_("Outside"))

/** What matters about a place when choosing what to keep there. */
val TRAITS = mapOf(
    "damp" to N_("Damp"), "cold" to N_("Cold in winter"), "hot" to N_("Hot in summer"), "far" to N_("Hard to reach"), "safe" to N_("Out of reach of children and pets"),
)

/** The ways out of the house: key, icon and name. */
val LEAVING = listOf(Triple("give", "💝", N_("Donate")), Triple("sell", "💰", N_("Sell")), Triple("toss", "🗑️", N_("Toss")))

fun leavingText(key: String): String = tr(LEAVING.find { it.first == key }?.third ?: N_("Keep"))

@Serializable
data class StoredThing(
    val id: Long,
    /** null: no place yet. */
    val place_id: Long? = null,
    val name: String,
    val note: String = "",
    /** A key of [LEAVING], or "" when it stays. */
    val leaving: String = "",
    val lent_to: String = "",
    val lent_on: String? = null,
)

@Serializable
data class PlacePicture(val id: Long, val place_id: Long, val caption: String = "")

@Serializable
data class StorageIdea(val id: Long = 0, val place_id: Long = 0, val title: String, val text: String = "", val buy: String = "", val done: Boolean = false)

/** How many things left the house in a year. */
@Serializable
data class GoneCount(val year: Int = 0, val sell: Int = 0, val give: Int = 0, val toss: Int = 0)

@Serializable
data class HomeState(
    val places: List<StoragePlace> = emptyList(),
    val things: List<StoredThing> = emptyList(),
    val pictures: List<PlacePicture> = emptyList(),
    val ideas: List<StorageIdea> = emptyList(),
    val gone: GoneCount = GoneCount(),
    /** Whether an AI server is set up. */
    val ai: Boolean = false,
) {
    fun place(id: Long?): StoragePlace? = places.find { it.id == id }
    fun inside(id: Long?): List<StoragePlace> = places.filter { it.parent_id == id }
    fun thingsIn(id: Long?): List<StoredThing> = things.filter { it.place_id == id }

    /** From the room down to the place itself. */
    fun way(id: Long?): List<StoragePlace> {
        val out = ArrayDeque<StoragePlace>()
        var p = place(id)
        while (p != null && p !in out) {
            out.addFirst(p)
            p = place(p.parent_id)
        }
        return out
    }

    /** "Hallway › Closet › Blue box" */
    fun path(id: Long?): String = way(id).joinToString(" › ") { it.name }

    /** Every place in the order of the home with how deep it is: each room, followed by what is in it. */
    fun tree(): List<Pair<StoragePlace, Int>> {
        val byParent = places.groupBy { it.parent_id }
        fun under(id: Long?, depth: Int): List<Pair<StoragePlace, Int>> = byParent[id].orEmpty().flatMap { listOf(it to depth) + under(it.id, depth + 1) }
        return under(null, 0)
    }

    /** How many spots and things are in a place, with everything inside it. */
    fun count(id: Long): Pair<Int, Int> = inside(id).map { count(it.id) }.fold(inside(id).size to thingsIn(id).size) { a, b -> a.first + b.first to a.second + b.second }

    fun countText(id: Long): String {
        val (spots, n) = count(id)
        val things = if (n == 1) tr("1 thing") else tr("{n} things", "n" to n)
        return if (spots == 0) things else (if (spots == 1) tr("1 spot") else tr("{n} spots", "n" to spots)) + ", " + things
    }

    /** What the overhaul goes through: the rooms and the spots in them. A box counts with the spot it's in. */
    fun turns(): List<StoragePlace> = tree().filter { it.second < 2 }.map { it.first }

    /** Things and places with every word asked for in their name, note or the way there. Names come first. */
    fun search(text: String): Pair<List<StoredThing>, List<StoragePlace>> {
        val words = plain(text).split(Regex("\\s+")).filter { it.isNotEmpty() }
        fun has(s: String) = plain(s).let { p -> words.all { it in p } }
        return things.filter { has("${it.name} ${it.note} ${it.lent_to} ${path(it.place_id)}") }.sortedBy { !has(it.name) } to places.filter { has("${it.name} ${it.note}") }
    }

    /** Letters without accents, so "kokken" finds "Køkken". */
    private fun plain(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").replace("ø", "o").replace("æ", "ae")
}

@Serializable
data class NewPlace(val name: String, val icon: String = "", val floor: String = "")

@Serializable
data class HomeStarters(val rooms: List<NewPlace> = emptyList(), val spots: List<NewPlace> = emptyList())

/** Things the AI puts together, and where they go; [straight]: into that place without a new box. */
@Serializable
data class SortBox(
    val name: String, val icon: String = "📦", val thing_ids: List<Long>, val place_id: Long? = null, val straight: Boolean = false,
    val why: String = "", val tip: String = "",
) {
    val ready get() = place_id != null && thing_ids.isNotEmpty() && (straight || name.isNotBlank())
}

@Serializable
data class SortPlan(val summary: String = "", val boxes: List<SortBox> = emptyList(), val left: List<Long> = emptyList())

@Serializable
data class Verdict(val thing_id: Long, val leaving: String = "", val why: String = "")

@Serializable
data class Verdicts(val verdicts: List<Verdict> = emptyList())

@Serializable
data class FoundIdeas(val summary: String = "", val ideas: List<StorageIdea> = emptyList())

/** "Drill, tape measure" and several lines are several things. */
fun splitNames(text: String): List<String> = text.split(Regex("[,，、\n]+")).map { it.trim() }.filter { it.isNotEmpty() }

/** The home, kept on the phone so things can be found without a connection. Changes need the server. */
object Organizer {
    private val _home = MutableStateFlow(HomeState())
    val home: StateFlow<HomeState> = _home
    private var file: File? = null
    private val turn = Mutex()

    fun init(context: Context) {
        val f = File(context.filesDir, "organizer.json").also { file = it }
        _home.value = if (f.exists()) runCatching { json.decodeFromString(HomeState.serializer(), f.readText()) }.getOrDefault(HomeState()) else HomeState()
    }

    fun set(h: HomeState) {
        _home.value = h
        file?.let { runCatching { it.writeText(json.encodeToString(HomeState.serializer(), h)) } }
    }

    suspend fun sync(api: Api): String? = change { api.organizer() }

    /** Make a change on the server; every answer brings the whole home back. Returns an error message, or null. */
    suspend fun change(call: suspend () -> HomeState): String? = turn.withLock {
        try {
            set(call())
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: ServerException) {
            e.message
        } catch (_: java.io.IOException) {
            tr("Couldn't reach the server")
        } catch (e: Exception) {
            e.message ?: tr("That didn't work")
        }
    }

    /** On logout: the home stays private to its account. */
    fun clear() {
        _home.value = HomeState()
        file?.delete()
    }
}

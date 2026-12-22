package io.github.mikamakescode.tudu.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A party, dinner, trip or other event being planned. See backend/app/gather_routes.py. */
@Serializable
data class Gathering(
    val id: Long,
    val title: String,
    val icon: String = "",
    val kind: String = "party",
    val start_date: String? = null,
    /** Only for a gathering of more than one day. */
    val end_date: String? = null,
    val start_time: String? = null,
    val end_time: String? = null,
    val place: String = "",
    val notes: String = "",
    val budget: Double? = null,
    val currency: String = "",
    /** "planning" or "cancelled" */
    val status: String = "planning",
    val guests: List<GatheringGuest> = emptyList(),
    val supplies: List<GatheringSupply> = emptyList(),
    val moments: List<GatheringMoment> = emptyList(),
) {
    val iconOrKind: String get() = icon.ifEmpty { (GatheringKind.of(kind) ?: GatheringKind.Other).icon }
    val first: LocalDate? get() = Dates.parse(start_date)
    val last: LocalDate? get() = Dates.parse(end_date) ?: first
}

@Serializable
data class GatheringGuest(
    val id: Long,
    val name: String,
    /** How many people this is: more than 1 for a couple or a family. */
    val people: Int = 1,
    /** "" (not invited yet), "invited", "yes", "maybe" or "no" */
    val reply: String = "",
    val note: String = "",
)

/** Something to buy or bring. */
@Serializable
data class GatheringSupply(
    val id: Long,
    val title: String,
    /** Who brings it; empty = you. */
    val who: String = "",
    val cost: Double? = null,
    val done: Boolean = false,
)

/** A line in the programme. */
@Serializable
data class GatheringMoment(
    val id: Long,
    val title: String,
    /** Empty = the first day. */
    val day: String? = null,
    val time: String? = null,
    val note: String = "",
)

/** The kinds of gathering, with things to do that make a good start (the same lists as on the web). */
enum class GatheringKind(val key: String, val label: String, val icon: String, val tasks: List<String>) {
    Party("party", "Party", "🎉", listOf("Write the guest list", "Send invitations", "Plan food and drinks", "Make a playlist", "Get decorations", "Shop for the party", "Tidy up and decorate")),
    Dinner("dinner", "Dinner", "🍽️", listOf("Invite the guests", "Ask about allergies", "Plan the menu", "Shop for food", "Set the table")),
    Trip("trip", "Trip", "🧳", listOf("Book travel", "Book somewhere to stay", "Check passports and insurance", "Plan what to see", "Find someone to look after the home", "Pack")),
    Celebration("celebration", "Celebration", "🎂", listOf("Find a place", "Write the guest list", "Send invitations", "Order the cake", "Plan food and drinks", "Prepare a speech or a song", "Get a present")),
    Meetup("meetup", "Get-together", "☕", listOf("Agree on a day", "Choose a place", "Tell everyone")),
    Other("other", "Something else", "✨", emptyList());

    companion object {
        fun of(key: String) = entries.find { it.key == key }
    }
}

val GUEST_REPLIES = listOf("" to "Not invited yet", "invited" to "No answer yet", "yes" to "Coming", "maybe" to "Maybe", "no" to "Can't come")

fun Gathering.isPast(today: LocalDate = Dates.today()): Boolean = last?.let { it < today } == true

fun Gathering.isOn(day: LocalDate): Boolean {
    val from = first ?: return false
    return status != "cancelled" && day >= from && day <= last!!
}

/** "In 12 days", "Tomorrow", "On now", or when it was. */
fun Gathering.countdown(today: LocalDate = Dates.today()): String {
    if (status == "cancelled") return "Cancelled"
    val from = first ?: return "No date yet"
    val left = from.toEpochDay() - today.toEpochDay()
    return when {
        isPast(today) -> "Was ${Dates.monthDay(from)}"
        left < 0 -> "On now"
        left == 0L -> "Today!"
        left == 1L -> "Tomorrow"
        left < 60 -> "In $left days"
        else -> "In ${Math.round(left / 30.4)} months"
    }
}

private fun longDay(d: LocalDate, today: LocalDate): String =
    d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "EEE, MMM d" else "EEE, MMM d, yyyy", Locale.getDefault()))

/** The day or days, with the times. */
fun Gathering.whenText(today: LocalDate = Dates.today()): String {
    val from = first ?: return "No date yet"
    val until = last!!
    val start = Dates.time(start_time)?.let { ", $it" } ?: ""
    val end = Dates.time(end_time)
    return if (until != from) "${longDay(from, today)}$start – ${longDay(until, today)}${end?.let { ", $it" } ?: ""}"
    else "${longDay(from, today)}$start${end?.let { " – $it" } ?: ""}"
}

/** "8 coming · 2 maybe · 3 to answer", counting everyone in a couple or family. */
fun Gathering.guestLine(): String {
    fun n(reply: String) = guests.filter { it.reply == reply }.sumOf { it.people }
    return listOf(n("yes") to "coming", n("maybe") to "maybe", n("invited") to "to answer", n("") to "to invite", n("no") to "can't come")
        .filter { it.first > 0 }.joinToString(" · ") { "${it.first} ${it.second}" }
}

val Gathering.spent: Double get() = supplies.sumOf { it.cost ?: 0.0 }

fun Gathering.money(n: Double): String = num(n) + if (currency.isNotEmpty()) " $currency" else ""

/** Gatherings are fetched from the server and kept in a small file, so the tab opens offline. */
object Gather {
    private val _list = MutableStateFlow<List<Gathering>>(emptyList())
    val list: StateFlow<List<Gathering>> = _list
    private var file: File? = null

    fun init(context: Context) {
        val f = File(context.filesDir, "gatherings.json")
        file = f
        _list.value = if (f.exists()) runCatching { json.decodeFromString(ListSerializer(Gathering.serializer()), f.readText()) }.getOrDefault(emptyList()) else emptyList()
    }

    @Synchronized
    fun set(all: List<Gathering>) {
        _list.value = all
        file?.let { f -> runCatching { f.writeText(json.encodeToString(ListSerializer(Gathering.serializer()), all)) } }
    }

    suspend fun refresh(api: Api) = set(api.gatherings())

    fun put(g: Gathering) = set(if (_list.value.any { it.id == g.id }) _list.value.map { if (it.id == g.id) g else it } else _list.value + g)

    fun remove(id: Long) = set(_list.value.filter { it.id != id })

    /** On logging out: the next person on this phone mustn't see them. */
    fun clear() {
        _list.value = emptyList()
        file?.delete()
    }
}

package io.github.mikamakescode.tudu.data

import android.content.Context
import io.github.mikamakescode.tudu.N_
import io.github.mikamakescode.tudu.dateFormat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import io.github.mikamakescode.tudu.tr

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
    val lists: List<GatheringChecklist> = emptyList(),
    /** When the food is on the table; empty = when it starts. */
    val serve_time: String? = null,
    /** Who is inviting, as guests see it. Empty = the user name. */
    val invite_host: String = "",
    val invite_text: String = "",
    val invite_question: String = "",
    val answer_by: String? = null,
    val ask_people: Boolean = true,
    val ask_diet: Boolean = true,
    val show_guests: Boolean = false,
    val show_programme: Boolean = false,
    /** What this event has, switched on or off for itself (see [GatheringPart]). */
    val parts: List<String> = listOf("todo", "lists", "guests", "supplies", "programme", "notes"),
    /** Names of the people who share the costs. */
    val sharers: List<String> = emptyList(),
    /** False when someone else made it and you plan along. */
    val mine: Boolean = true,
    val members: List<GatheringMember> = emptyList(),
    val link: GatheringLink? = null,
    val costs: List<GatheringCost> = emptyList(),
    val dishes: List<GatheringDish> = emptyList(),
    val packing: List<GatheringPack> = emptyList(),
    val dates: List<GatheringDate> = emptyList(),
    /** Worked out by the server: when to start on what, what it costs, and who owes whom. */
    val cooking: List<CookingStep> = emptyList(),
    val totals: GatheringTotals = GatheringTotals(),
    val settle: List<Settlement> = emptyList(),
    /** Tasks of the others who plan along. */
    val others_tasks: List<OthersTask> = emptyList(),
) {
    fun has(part: GatheringPart) = part.key in parts
    /** The days of an event of more than one day (at most two months of them), otherwise none. */
    val days: List<LocalDate> get() {
        val from = first ?: return emptyList()
        val n = last!!.toEpochDay() - from.toEpochDay()
        return if (n <= 0) emptyList() else (0..minOf(n, 61)).map { from.plusDays(it) }
    }
    val others: List<String> get() = members.filter { !it.me }.map { it.username }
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
    /** What they don't eat: "vegetarian", "nuts"... (see [DIETS]). */
    val diet: List<String> = emptyList(),
    /** From the invitation: a message, and the answer to the host's question. */
    val message: String = "",
    val answer: String = "",
    val answered_at: String? = null,
    /** Goes after the # in this guest's own link to the invitation. */
    val key: String = "",
)

/** Something to buy or bring. */
@Serializable
data class GatheringSupply(
    val id: Long,
    val title: String,
    /** How much, in your own words. */
    val amount: String = "",
    /** Who brings it; empty = you. */
    val who: String = "",
    val cost: Double? = null,
    val done: Boolean = false,
    /** Guests can pick it on the invitation. */
    val wanted: Boolean = false,
    val paid_by: String = "",
)

/** A line in the programme; on a trip also a flight, a hotel or a place to see. */
@Serializable
data class GatheringMoment(
    val id: Long,
    val title: String,
    /** Empty = the first day. */
    val day: String? = null,
    val time: String? = null,
    val note: String = "",
    val kind: String = "",
    /** When you land, or check out. */
    val end_day: String? = null,
    val end_time: String? = null,
    val place: String = "",
    /** Booking number. */
    val ref: String = "",
    val url: String = "",
    /** Something you might do; not in the programme yet. */
    val idea: Boolean = false,
    /** How long it takes. The server keeps it in step with [end_time]. */
    val minutes: Int? = null,
    /** Who sees to it. */
    val who: String = "",
    val done: Boolean = false,
)

/** A checklist of your own, such as "The morning of". */
@Serializable
data class GatheringChecklist(val id: Long, val title: String, val checks: List<GatheringCheck> = emptyList())

@Serializable
data class GatheringCheck(
    val id: Long,
    val title: String,
    val list_id: Long = 0,
    val done: Boolean = false,
    val time: String? = null,
    val minutes: Int? = null,
    val who: String = "",
    val note: String = "",
    /** The order on the list. */
    val position: Double = 0.0,
)

/** A change to a plan that the helper suggests. */
@Serializable
data class Proposal(
    /** "add", "change" or "remove" */
    val op: String = "add",
    /** "event", "tasks", "checks", "moments"... */
    val part: String,
    val id: Long? = null,
    /** The name of the checklist it goes on. */
    val list: String = "",
    val day: Int? = null,
    val fields: JsonObject = JsonObject(emptyMap()),
    val text: String = "",
    val detail: String = "",
    val before: String = "",
)

/** What the helper knows about an event that isn't made yet; "" = not known. */
@Serializable
data class EventDraft(
    val title: String = "",
    val icon: String = "",
    val kind: String = "",
    val start_date: String = "",
    val end_date: String = "",
    val start_time: String = "",
    val end_time: String = "",
    val serve_time: String = "",
    val place: String = "",
)

@Serializable
data class HelperMessage(val me: Boolean, val text: String)

@Serializable
data class HelperAnswer(
    val say: String = "",
    val choices: List<String> = emptyList(),
    val enough: Boolean = false,
    val event: EventDraft = EventDraft(),
    val parts: List<String> = emptyList(),
    val proposals: List<Proposal> = emptyList(),
)

@Serializable
data class HelperState(val ready: Boolean = false)

@Serializable
data class AppliedProposals(val gathering: Gathering, val undo: List<Proposal> = emptyList())

/** A bigger cost, often something you book: the venue, the caterer. */
@Serializable
data class GatheringCost(
    val id: Long,
    val title: String,
    val category: String = "",
    val estimate: Double? = null,
    val actual: Double? = null,
    val deposit: Double? = null,
    val deposit_paid: Boolean = false,
    val paid: Boolean = false,
    val booked: Boolean = false,
    /** A task to pay it is made for this day. */
    val due_date: String? = null,
    val contact: String = "",
    val phone: String = "",
    val email: String = "",
    val url: String = "",
    val note: String = "",
    val paid_by: String = "",
) {
    /** What is still to be paid. */
    val left: Double get() = (actual ?: estimate ?: 0.0) - if (deposit_paid) deposit ?: 0.0 else 0.0
}

@Serializable
data class GatheringDish(
    val id: Long,
    val title: String,
    val course: String = "",
    val contains: List<String> = emptyList(),
    /** One per line. */
    val ingredients: String = "",
    val url: String = "",
    val note: String = "",
    val prep_min: Int? = null,
    val cook_min: Int? = null,
    val rest_min: Int? = null,
    /** Guests who can't eat it, and why. */
    val clashes: List<Clash> = emptyList(),
) {
    @Serializable
    data class Clash(val name: String, val avoids: List<String> = emptyList())
}

@Serializable
data class GatheringPack(val id: Long, val title: String, val who: String = "", val done: Boolean = false)

/** A day guests can vote for, with the names of who said what. */
@Serializable
data class GatheringDate(
    val id: Long,
    val day: String,
    val time: String? = null,
    val yes: List<String> = emptyList(),
    val maybe: List<String> = emptyList(),
    val no: List<String> = emptyList(),
)

@Serializable
data class GatheringMember(val user_id: Long, val username: String, val owner: Boolean = false, val me: Boolean = false)

/** The invitation's link; its url starts with / when it leads to this server. */
@Serializable
data class GatheringLink(val token: String = "", val url: String = "")

@Serializable
data class CookingStep(val before_min: Int = 0, val time: String? = null, val days_before: Int = 0, val text: String = "", val dish_id: Long = 0)

@Serializable
data class GatheringTotals(val expected: Double = 0.0, val paid: Double = 0.0, val categories: List<Category> = emptyList()) {
    @Serializable
    data class Category(val category: String = "", val expected: Double = 0.0, val estimate: Double = 0.0, val actual: Double = 0.0)
}

@Serializable
data class Settlement(val from_name: String, val to_name: String, val amount: Double)

@Serializable
data class OthersTask(val id: Long, val title: String, val done: Boolean = false, val due_date: String? = null, val user_id: Long = 0, val username: String = "")

/** A task in a template. [days] counts from the first day: -14 is two weeks before. */
@Serializable
data class PlanTask(val title: String, val days: Int? = null, val time: String? = null, val minutes: Int? = null)

/** Something to start from: a whole plan, or a packing list. */
@Serializable
data class GatheringTemplate(
    val key: String,
    val mine: Boolean = false,
    /** "plan" or "packing" */
    val what: String = "plan",
    val name: String = "",
    val icon: String = "",
    val kind: String = "other",
    val parts: List<String> = emptyList(),
    val plan: List<PlanTask> = emptyList(),
    val packing: List<String> = emptyList(),
)

/** What can be switched on and off for each event, in the order it is shown. */
enum class GatheringPart(val key: String, val label: String, val hint: String) {
    Todo("todo", tr("To do"), tr("Tasks that move along if the day does")),
    Lists("lists", tr("Checklists"), tr("Your own lists to tick off, with times and lengths")),
    Guests("guests", tr("Guests"), tr("Who's coming, and what they don't eat")),
    Invite("invite", tr("Invitation"), tr("A page guests answer on, without an account")),
    Trip("trip", tr("Travel and places"), tr("Bookings, hotels and places to see")),
    Programme("programme", tr("Programme"), tr("What happens when, how long it takes, and who does it")),
    Menu("menu", tr("Menu"), tr("Dishes, diets and a cooking plan")),
    Supplies("supplies", tr("To get and bring"), tr("A shopping list, and who brings what")),
    Packing("packing", tr("Packing list"), tr("With lists to use again")),
    Budget("budget", tr("Budget and bookings"), tr("What it costs, and when to pay")),
    Split("split", tr("Split the costs"), tr("Who paid, and who owes whom")),
    Notes("notes", tr("Notes"), tr("Anything else")),
}

val DIETS = linkedMapOf(
    "vegetarian" to tr("Vegetarian"), "vegan" to tr("Vegan"), "gluten" to tr("No gluten"), "milk" to tr("No milk"), "egg" to tr("No egg"), "nuts" to tr("No nuts"),
    "fish" to tr("No fish"), "shellfish" to tr("No shellfish"), "soy" to tr("No soy"), "sesame" to tr("No sesame"), "pork" to tr("No pork"), "alcohol" to tr("No alcohol"),
)

val CONTAINS = listOf("gluten", "milk", "egg", "nuts", "fish", "shellfish", "soy", "sesame", "meat", "pork", "alcohol")

val COURSES = listOf("snack" to tr("Snacks"), "starter" to tr("Starters"), "main" to tr("Mains"), "side" to tr("Sides"), "dessert" to tr("Dessert"), "drink" to tr("Drinks"), "" to tr("Other"))

enum class MomentKind(val key: String, val label: String, val icon: String) {
    Flight("flight", tr("Flight"), "✈️"), Train("train", tr("Train"), "🚆"), Bus("bus", tr("Bus"), "🚌"), Ferry("ferry", tr("Ferry"), "⛴️"), Car("car", tr("Car"), "🚗"),
    Stay("stay", tr("Place to stay"), "🛏️"), Place("place", tr("Place to see"), "📍"), Food("food", tr("Somewhere to eat"), "🍴");

    companion object {
        fun of(key: String) = entries.find { it.key == key }
    }
}

/** The kinds of gathering. */
enum class GatheringKind(val key: String, val label: String, val icon: String) {
    Party("party", tr("Party"), "🎉"),
    Dinner("dinner", tr("Dinner"), "🍽️"),
    Trip("trip", tr("Trip"), "🧳"),
    Celebration("celebration", tr("Celebration"), "🎂"),
    Meetup("meetup", tr("Get-together"), "☕"),
    Other("other", tr("Something else"), "✨");

    companion object {
        fun of(key: String) = entries.find { it.key == key }
    }
}

val GUEST_REPLIES = listOf("" to tr("Not invited yet"), "invited" to tr("No answer yet"), "yes" to tr("Coming"), "maybe" to tr("Maybe"), "no" to tr("Can't come"))

fun Gathering.isPast(today: LocalDate = Dates.today()): Boolean = last?.let { it < today } == true

fun Gathering.isOn(day: LocalDate): Boolean {
    val from = first ?: return false
    return status != "cancelled" && day >= from && day <= last!!
}

/** "In 12 days", "Tomorrow", "On now", or when it was. */
fun Gathering.countdown(today: LocalDate = Dates.today()): String {
    if (status == "cancelled") return tr("Cancelled")
    val from = first ?: return tr("No date yet")
    val left = from.toEpochDay() - today.toEpochDay()
    return when {
        isPast(today) -> tr("Was {start_date}", "start_date" to Dates.monthDay(from))
        left < 0 -> tr("On now")
        left == 0L -> tr("Today!")
        left == 1L -> tr("Tomorrow")
        left < 60 -> tr("In {left} days", "left" to left)
        else -> tr("In {left} months", "left" to Math.round(left / 30.4))
    }
}

private fun longDay(d: LocalDate, today: LocalDate): String =
    d.format(dateFormat(if (d.year == today.year) N_("EEE, MMM d##date") else N_("EEE, MMM d, yyyy##date")))

/** The day or days, with the times. */
fun Gathering.whenText(today: LocalDate = Dates.today()): String {
    val from = first ?: return tr("No date yet")
    val until = last!!
    val start = Dates.time(start_time)?.let { ", $it" } ?: ""
    val end = Dates.time(end_time)
    return if (until != from) "${longDay(from, today)}$start – ${longDay(until, today)}${end?.let { ", $it" } ?: ""}"
    else "${longDay(from, today)}$start${end?.let { " – $it" } ?: ""}"
}

/** "8 coming · 2 maybe · 3 to answer", counting everyone in a couple or family. */
fun Gathering.guestLine(): String {
    fun n(reply: String) = guests.filter { it.reply == reply }.sumOf { it.people }
    return listOf(n("yes") to tr("coming"), n("maybe") to tr("maybe"), n("invited") to tr("to answer"), n("") to tr("to invite"), n("no") to tr("can't come"))
        .filter { it.first > 0 }.joinToString(" · ") { "${it.first} ${it.second}" }
}

/** "45", "45m", "1h30" or "1 h 30 min" as minutes; null when it isn't a length. */
fun readLength(text: String): Int? {
    val t = text.lowercase().replace(Regex("\\s+"), "").replace(Regex("(?<=m)in(utes)?$|(?<=h)ours?$"), "")
    return (t.toIntOrNull() ?: parseDuration(t))?.takeIf { it in 1..1440 }
}

/** How much of everything that can be ticked off is done, with the person's own tasks: done and all. */
fun Gathering.progress(tasks: List<Task>): Pair<Int, Int> {
    val all = (if (has(GatheringPart.Todo)) tasks.filter { it.parent_id == null && it.gathering_id == id }.map { it.done } + others_tasks.map { it.done } else emptyList()) +
        (if (has(GatheringPart.Lists)) lists.flatMap { l -> l.checks.map { it.done } } else emptyList()) +
        (if (has(GatheringPart.Supplies)) supplies.map { it.done } else emptyList()) +
        (if (has(GatheringPart.Packing)) packing.map { it.done } else emptyList())
    return all.count { it } to all.size
}

/** What this person has paid so far. */
fun Gathering.paidBy(name: String): Double =
    costs.filter { it.paid_by == name }.sumOf { if (it.paid) it.actual ?: it.estimate ?: 0.0 else if (it.deposit_paid) it.deposit ?: 0.0 else 0.0 } +
        supplies.filter { it.paid_by == name }.sumOf { it.cost ?: 0.0 }

/** The invitation's address, for everyone or for one guest. */
fun Gathering.inviteUrl(server: String, guest: GatheringGuest? = null): String {
    val url = link?.url ?: return ""
    val full = if (url.startsWith("/")) Api.normalizeServer(server) + url else url
    return full + if (guest != null && guest.key.isNotEmpty()) "#${guest.key}" else ""
}

/** "3 weeks before", "On the day". */
fun daysText(days: Int?): String {
    if (days == null) return tr("No day")
    if (days == 0) return tr("On the day")
    val n = Math.abs(days)
    val before = days < 0
    if (n >= 60 && n % 30 == 0) return if (before) tr("{n} months before", "n" to n / 30) else tr("{n} months after", "n" to n / 30)
    if (n >= 7 && n % 7 == 0) return when (val w = n / 7) {
        1 -> if (before) tr("{n} week before", "n" to w) else tr("{n} week after", "n" to w)
        else -> if (before) tr("{n} weeks before", "n" to w) else tr("{n} weeks after", "n" to w)
    }
    if (n == 1) return if (before) tr("{n} day before", "n" to n) else tr("{n} day after", "n" to n)
    return if (before) tr("{n} days before", "n" to n) else tr("{n} days after", "n" to n)
}

/** "The day before, 16:00" or, with no time to serve at, "1 h 30 min before". */
fun CookingStep.whenText(): String {
    val at = Dates.time(time) ?: return tr("{before_min} before", "before_min" to Dates.duration(before_min))
    return when (days_before) { 0 -> ""; 1 -> tr("The day before,") + " "; else -> tr("{n} days before,", "n" to days_before) + " " } + at
}

fun Gathering.money(n: Double): String = num(n) + if (currency.isNotEmpty()) " $currency" else ""

/** Open this gathering, from a tapped notification. */
val requestedGathering = MutableStateFlow<Long?>(null)

/** Gatherings are fetched from the server and kept in a small file, so the tab opens offline. */
object Gather {
    private val _list = MutableStateFlow<List<Gathering>>(emptyList())
    val list: StateFlow<List<Gathering>> = _list
    private var file: File? = null

    /** Requests go one at a time: each answer holds the whole gathering, so a late one could undo a newer change. */
    private val oneAtATime = Mutex()

    suspend fun <T> inTurn(work: suspend () -> T): T = oneAtATime.withLock { work() }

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

    private val _templates = MutableStateFlow<List<GatheringTemplate>>(emptyList())
    val templates: StateFlow<List<GatheringTemplate>> = _templates

    fun setTemplates(all: List<GatheringTemplate>) {
        _templates.value = all
    }

    suspend fun loadTemplates(api: Api) = setTemplates(api.gatheringTemplates())

    /** Answers from the invitation that came in since the last look, newest last. The very first time: none. */
    fun freshAnswers(context: Context): List<Pair<Gathering, GatheringGuest>> {
        val seen = seen(context).getString("answered", null)
        if (seen == null) markSeen(context)
        return if (seen == null) emptyList()
        else _list.value.filter { it.mine }.flatMap { g -> g.guests.filter { (it.answered_at ?: "") > seen }.map { g to it } }.sortedBy { it.second.answered_at }
    }

    /** What came in until now needs no notification any more. */
    fun markSeen(context: Context) {
        val last = _list.value.flatMap { it.guests }.mapNotNull { it.answered_at }.maxOrNull() ?: ""
        val old = seen(context).getString("answered", null)
        if (old == null || last > old) seen(context).edit().putString("answered", last).apply()
    }

    private fun seen(context: Context) = context.getSharedPreferences("gather", Context.MODE_PRIVATE)

    suspend fun refresh(api: Api) = inTurn { set(api.gatherings()) }

    fun put(g: Gathering) = set(if (_list.value.any { it.id == g.id }) _list.value.map { if (it.id == g.id) g else it } else _list.value + g)

    fun remove(id: Long) = set(_list.value.filter { it.id != id })

    /** On logging out: the next person on this phone mustn't see them. */
    fun clear() {
        _list.value = emptyList()
        _templates.value = emptyList()
        file?.delete()
    }
}

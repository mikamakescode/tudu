package io.github.mikamakescode.tudu.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import io.github.mikamakescode.tudu.tr

@Serializable
data class CalendarInfo(
    val name: String,
    val url: String,
    val color: String = "#3b7fc4",
    val writable: Boolean = true,
    /** "own", "shared" (another TUDU user's), "subscribed" (a calendar address) or "events" (what people here invited them to). */
    val source: String = "own",
    /** Who shared it. */
    val owner: String = "",
) {
    /** "Personal · sam" for a calendar someone shared. */
    val label: String get() = if (owner.isNotBlank()) "$name · $owner" else name
}

@Serializable
data class CalendarStatus(
    val configured: Boolean = false,
    /** Has a calendar login of their own (needed to add appointments). */
    val own: Boolean = true,
    /** The person's address, which invitations are sent from. */
    val email: String = "",
    /** Who emails the guests of an appointment: "tudu", the connected "server" (Nextcloud), or nobody (""). */
    val guest_mail: String = "server",
    val calendars: List<CalendarInfo> = emptyList(),
    val error: String = "",
)

/** Someone invited to an appointment, and their answer: yes, no, maybe or waiting. */
@Serializable
data class Guest(
    val email: String,
    val name: String = "",
    val answer: String = "waiting",
)

/** Someone with an account here who is invited to an appointment, and their answer: yes, no, maybe or waiting. */
@Serializable
data class Invited(val id: Long, val username: String = "", val answer: String = "waiting")

/** One of this person's calendars, and someone here who can see it (and with can_edit, also change what's in it). */
@Serializable
data class CalendarShare(
    val id: Long, val calendar_url: String, val with_user_id: Long, val with_username: String = "", val can_edit: Boolean = false,
)

/** An appointment from Nextcloud (or any CalDAV server), as TUDU's server sends it. */
@Serializable
data class CalEvent(
    val id: String,
    val href: String,
    val etag: String = "",
    val uid: String = "",
    val recurring: Boolean = false,
    val occurrence: String? = null,
    val calendar: String = "",
    val calendar_url: String = "",
    val writable: Boolean = true,
    val color: String = "#3b7fc4",
    val title: String = "",
    val start: String,
    val end: String,
    val all_day: Boolean = false,
    val location: String = "",
    val description: String = "",
    val source: String = "own",
    val owner: String = "",
    /** Who sent the invitation; empty when nobody is invited. */
    val organizer: String = "",
    val attendees: List<Guest> = emptyList(),
    /** People with an account here who are invited to it (one's own appointments). */
    val shared_with: List<Invited> = emptyList(),
    /** Set when someone here invited this person to it: which invitation, and their answer. */
    val share_id: Long? = null,
    val my_answer: String = "",
    /** The repeat rule of the whole series ("FREQ=WEEKLY;BYDAY=MO"), or empty. See [Repeat]. */
    val rrule: String = "",
    val alarms: List<EventAlarm> = emptyList(),
    /** confirmed, tentative, cancelled or done. */
    val status: String = "confirmed",
    val priority: Int = 0,
    /** People the calendar is shared with only see "Busy". */
    @SerialName("private") val isPrivate: Boolean = false,
    /** Its own colour by name, and as it is drawn; empty when it has its calendar's. */
    val color_name: String = "",
    val event_color: String = "",
    val categories: List<String> = emptyList(),
    val icon: String = "",
    /** Minutes of travel there and back. */
    val travel_before: Int = 0,
    val travel_after: Int = 0,
    val url: String = "",
    val meeting: String = "",
    /** The time zone it was made in. */
    val tz: String = "",
) {
    /** Start in the phone's own time zone (all-day: midnight of the day). */
    val startLocal: LocalDateTime get() = parseMoment(start, all_day)
    val endLocal: LocalDateTime get() = parseMoment(end, all_day)

    /** The first and last day it takes place on. All-day ends are exclusive. */
    fun days(): Pair<LocalDate, LocalDate> {
        val first = startLocal.toLocalDate()
        var last = endLocal.toLocalDate()
        if (all_day) last = last.minusDays(1)
        else if (end != start && endLocal.toLocalTime() == LocalTime.MIDNIGHT) last = last.minusDays(1)
        if (last < first) last = first
        return first to last
    }

    /** [tz] when it's a name everyone knows; some calendar apps write their own, like "W. Europe Standard Time". */
    val zone: String? get() = tz.takeIf { it in ZoneId.getAvailableZoneIds() }

    fun on(day: LocalDate): Boolean = days().let { (a, b) -> day >= a && day <= b }

    companion object {
        fun parseMoment(v: String, allDay: Boolean): LocalDateTime {
            if (allDay || v.length <= 10) return LocalDate.parse(v.take(10)).atStartOfDay()
            return runCatching {
                OffsetDateTime.parse(v).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
            }.getOrElse {
                // No zone given ("floating" time): it means local time.
                LocalDateTime.parse(v.take(19))
            }
        }

        /** "2026-12-04T14:30:00+01:00" for a local date and time, the way the server wants it. */
        fun withOffset(date: LocalDate, time: LocalTime): String =
            ZonedDateTime.of(date, time, ZoneId.systemDefault()).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
    }
}

/** Which repeats of a repeating appointment a change is for. */
enum class RepeatScope { THIS, FOLLOWING, ALL }

/** What the appointment editor sends. */
data class EventInput(
    val title: String,
    val start: String,
    val end: String,
    val allDay: Boolean,
    val location: String,
    val description: String,
    /** Email addresses to invite; null keeps the guest list as it is. */
    val attendees: List<String>? = null,
    /** The time zone the server keeps it in; null is the phone's own. */
    val timezone: String? = null,
    /** The rest of the form; null keeps all of it as it is. */
    val extra: EventExtra? = null,
)

/** Everything about an appointment that the editor folds away. */
data class EventExtra(
    /** A new repeat rule, "" for no repeat, or null to leave the pattern (the server moves it along with the day). */
    val rrule: String?,
    val alarms: List<EventAlarm>,
    val status: String,
    val priority: Int,
    val isPrivate: Boolean,
    val color: String,
    val categories: List<String>,
    val icon: String,
    val travelBefore: Int,
    val travelAfter: Int,
    val url: String,
    val meeting: String,
)

@Serializable
private data class CalendarCache(
    val status: CalendarStatus = CalendarStatus(),
    val events: List<CalEvent> = emptyList(),
    val invitations: List<CalEvent> = emptyList(),
    val people: List<ChatPerson> = emptyList(),
    val from: String? = null,
    val to: String? = null,
    val ahead: List<CalEvent> = emptyList(),
)

data class CalendarState(
    val status: CalendarStatus = CalendarStatus(),
    val checked: Boolean = false,
    val events: List<CalEvent> = emptyList(),
    /** What people here invited this person to, still to answer. */
    val invitations: List<CalEvent> = emptyList(),
    /** The other people with an account here, to share with. */
    val people: List<ChatPerson> = emptyList(),
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    /** The coming weeks, kept while looking at a month far away, so reminders still ring. */
    val ahead: List<CalEvent> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
) {
    val writable get() = status.calendars.filter { it.writable }

    /** The calendars an appointment can be moved to: those of the same person. For a new one (null): all. */
    fun choices(e: CalEvent?) = if (e == null) writable else writable.filter { it.owner == e.owner }

    /** What reminders are set for: what is loaded, and the coming weeks. */
    val upcoming: List<CalEvent> get() = if (ahead.isEmpty()) events else (events + ahead).distinctBy { it.id }

    /** Tags used before, to suggest. */
    val knownTags: List<String> get() = events.flatMap { it.categories }.distinctBy { it.lowercase() }.sorted()

    /** With freshly loaded appointments for [from] to [to]. */
    fun loaded(events: List<CalEvent>, from: LocalDate, to: LocalDate, today: LocalDate = Dates.today()): CalendarState {
        val soon = today.plusWeeks(6)
        val kept = ahead.filter { e -> e.days().let { (a, b) -> b >= today && (b < from || a > to) } }
        return copy(
            events = events, from = from, to = to, loading = false, error = null,
            ahead = kept + events.filter { e -> e.days().let { (a, b) -> b >= today && a <= soon } },
        )
    }

    /** Addresses invited before, to suggest when inviting. */
    val knownGuests: List<String> get() =
        events.flatMap { e -> e.attendees.map { it.email } }.distinct().filter { it != status.email }.sorted()
}

/**
 * Appointments come straight from the calendar server through TUDU, like on the web.
 * The last ones loaded are kept on the phone so they still show without a connection;
 * adding or changing them needs a connection.
 */
class CalendarRepo(private val file: File, private val api: Api) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<CalendarState> = _state.asStateFlow()
    private val lock = Mutex()

    private fun load(): CalendarState = try {
        if (!file.exists()) CalendarState()
        else json.decodeFromString<CalendarCache>(file.readText()).let {
            CalendarState(
                status = it.status, events = it.events, invitations = it.invitations, people = it.people, checked = it.status.configured,
                from = it.from?.let(LocalDate::parse), to = it.to?.let(LocalDate::parse), ahead = it.ahead,
            )
        }
    } catch (_: Exception) {
        CalendarState()
    }

    private fun save() {
        val s = _state.value
        runCatching {
            file.writeText(json.encodeToString(CalendarCache.serializer(), CalendarCache(s.status, s.events, s.invitations, s.people, s.from?.toString(), s.to?.toString(), s.ahead)))
        }
    }

    /** Replace everything; for tests and screenshots. */
    fun seed(s: CalendarState) {
        _state.value = s
    }

    fun clear() {
        _state.value = CalendarState()
        file.delete()
    }

    fun eventsOn(day: LocalDate, hidden: Set<String>): List<CalEvent> =
        _state.value.events.filter { it.calendar_url !in hidden && it.on(day) }
            .sortedWith(compareBy({ !it.all_day }, { it.startLocal }))

    suspend fun checkStatus() {
        try {
            val s = api.calendarStatus()
            // Older servers have no invitations.
            val invitations = runCatching { api.invitations(Dates.today()) }.getOrElse { _state.value.invitations }
            val people = if (s.own) runCatching { api.calendarPeople() }.getOrElse { _state.value.people } else emptyList()
            _state.update {
                it.copy(
                    status = s, invitations = invitations, people = people, checked = true, error = s.error.ifEmpty { null },
                    // The only thing to see may have been an invitation that is gone now.
                    events = if (s.configured) it.events else emptyList(),
                    ahead = if (s.configured) it.ahead else emptyList(),
                )
            }
            save()
        } catch (e: IOException) {
            _state.update { it.copy(checked = true) }
        } catch (e: Exception) {
            _state.update { it.copy(checked = true, error = e.message) }
        }
    }

    /** Make sure the appointments around [day] are loaded: two weeks before to six after. */
    suspend fun ensure(day: LocalDate, force: Boolean = false) {
        val s = _state.value
        if (!s.status.configured) return
        val need = Dates.weekStart(day).minusWeeks(2) to Dates.weekStart(day).plusWeeks(6)
        if (!force && s.from != null && s.to != null && need.first >= s.from && need.second <= s.to) return
        loadRange(need.first, need.second)
    }

    suspend fun refresh() {
        checkStatus()
        val s = _state.value
        if (!s.status.configured) return
        if (s.from == null || s.to == null) {
            ensure(Dates.today(), true)
            return
        }
        // The widgets look two weeks ahead, so keep that loaded even when the app isn't opened for a while.
        val today = Dates.today()
        if (today >= s.from && today.plusWeeks(3) <= s.to) {
            loadRange(s.from, s.to)
            return
        }
        val from = minOf(s.from, Dates.weekStart(today).minusWeeks(2))
        val to = maxOf(s.to, Dates.weekStart(today).plusWeeks(6))
        if (java.time.temporal.ChronoUnit.DAYS.between(from, to) > 200) ensure(today, true) else loadRange(from, to)
    }

    private suspend fun loadRange(from: LocalDate, to: LocalDate) = lock.withLock {
        _state.update { it.copy(loading = true) }
        try {
            val events = api.events(from, to)
            _state.update { it.loaded(events, from, to) }
            save()
        } catch (e: IOException) {
            _state.update { it.copy(loading = false) }
        } catch (e: Exception) {
            _state.update { it.copy(loading = false, error = e.message) }
        }
    }

    /** Run a change, then reload. Returns an error message, or null when it worked. */
    private suspend fun change(block: suspend () -> Unit): String? = try {
        block()
        _state.value.let { s -> if (s.from != null && s.to != null) loadRange(s.from, s.to) }
        null
    } catch (e: IOException) {
        tr("No connection. Appointments can only be changed online.")
    } catch (e: Exception) {
        e.message ?: tr("Something went wrong")
    }

    /** Say whether this person is coming to something they were invited to here: yes, no or maybe. */
    suspend fun answer(e: CalEvent, answer: String) = change {
        api.answerInvitation(e.share_id!!, answer)
        _state.update { s -> s.copy(invitations = s.invitations.filter { it.share_id != e.share_id }) }
    }

    /** Take something they were invited to off their calendar. */
    suspend fun leave(e: CalEvent): String? = try {
        api.leaveInvitation(e.share_id!!)
        _state.update { s -> s.copy(events = s.events.filter { it.share_id != e.share_id }, ahead = s.ahead.filter { it.share_id != e.share_id }) }
        checkStatus()
        null
    } catch (e: IOException) {
        tr("No connection. Appointments can only be changed online.")
    } catch (e: Exception) {
        e.message ?: tr("Something went wrong")
    }

    /** Exactly who here is invited to an appointment. */
    suspend fun invite(e: CalEvent, people: List<Long>) = change { api.invitePeople(e.href, people) }

    suspend fun create(calendarUrl: String, input: EventInput, invited: List<Long> = emptyList()) =
        change { api.createEvent(calendarUrl, input, invited) }
    suspend fun update(e: CalEvent, input: EventInput, repeats: RepeatScope, calendarUrl: String? = null) =
        change { api.updateEvent(e, input, repeats, calendarUrl) }

    /** Move an appointment, or change its length, and nothing else. Of a repeating one, only this repeat. */
    suspend fun reschedule(e: CalEvent, start: LocalDateTime, end: LocalDateTime): String? = update(
        e,
        EventInput(
            e.title, CalEvent.withOffset(start.toLocalDate(), start.toLocalTime()), CalEvent.withOffset(end.toLocalDate(), end.toLocalTime()),
            false, e.location, e.description, timezone = e.zone,
        ),
        RepeatScope.THIS,
    )

    /** Put it back after [reschedule]. It was saved since, so look up how it is now. */
    suspend fun undoReschedule(e: CalEvent, movedTo: LocalDateTime): String? {
        val now = _state.value.events.find { it.uid == e.uid && it.startLocal == movedTo } ?: return tr("It was changed in the meantime, so it stays where it is.")
        return reschedule(now, e.startLocal, e.endLocal)
    }

    suspend fun delete(e: CalEvent, repeats: RepeatScope) = change { api.deleteEvent(e, repeats) }
}

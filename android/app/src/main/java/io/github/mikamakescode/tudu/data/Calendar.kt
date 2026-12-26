package io.github.mikamakescode.tudu.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
)

@Serializable
private data class CalendarCache(
    val status: CalendarStatus = CalendarStatus(),
    val events: List<CalEvent> = emptyList(),
    val invitations: List<CalEvent> = emptyList(),
    val people: List<ChatPerson> = emptyList(),
    val from: String? = null,
    val to: String? = null,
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
    val loading: Boolean = false,
    val error: String? = null,
) {
    val writable get() = status.calendars.filter { it.writable }

    /** The calendars an appointment can be moved to: those of the same person. For a new one (null): all. */
    fun choices(e: CalEvent?) = if (e == null) writable else writable.filter { it.owner == e.owner }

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
                from = it.from?.let(LocalDate::parse), to = it.to?.let(LocalDate::parse),
            )
        }
    } catch (_: Exception) {
        CalendarState()
    }

    private fun save() {
        val s = _state.value
        runCatching {
            file.writeText(json.encodeToString(CalendarCache.serializer(), CalendarCache(s.status, s.events, s.invitations, s.people, s.from?.toString(), s.to?.toString())))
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
            _state.update { it.copy(events = events, from = from, to = to, loading = false, error = null) }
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
        "No connection. Appointments can only be changed online."
    } catch (e: Exception) {
        e.message ?: "Something went wrong"
    }

    /** Say whether this person is coming to something they were invited to here: yes, no or maybe. */
    suspend fun answer(e: CalEvent, answer: String) = change {
        api.answerInvitation(e.share_id!!, answer)
        _state.update { s -> s.copy(invitations = s.invitations.filter { it.share_id != e.share_id }) }
    }

    /** Take something they were invited to off their calendar. */
    suspend fun leave(e: CalEvent): String? = try {
        api.leaveInvitation(e.share_id!!)
        _state.update { s -> s.copy(events = s.events.filter { it.share_id != e.share_id }) }
        checkStatus()
        null
    } catch (e: IOException) {
        "No connection. Appointments can only be changed online."
    } catch (e: Exception) {
        e.message ?: "Something went wrong"
    }

    /** Exactly who here is invited to an appointment. */
    suspend fun invite(e: CalEvent, people: List<Long>) = change { api.invitePeople(e.href, people) }

    suspend fun create(calendarUrl: String, input: EventInput, invited: List<Long> = emptyList()) =
        change { api.createEvent(calendarUrl, input, invited) }
    suspend fun update(e: CalEvent, input: EventInput, repeats: RepeatScope, calendarUrl: String? = null) =
        change { api.updateEvent(e, input, repeats, calendarUrl) }
    suspend fun delete(e: CalEvent, repeats: RepeatScope) = change { api.deleteEvent(e, repeats) }
}

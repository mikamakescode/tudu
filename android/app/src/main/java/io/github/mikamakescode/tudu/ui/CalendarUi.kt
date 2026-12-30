package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.CalendarShare
import io.github.mikamakescode.tudu.data.CalendarState
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.EventInput
import io.github.mikamakescode.tudu.data.Guest
import io.github.mikamakescode.tudu.data.Repeat
import io.github.mikamakescode.tudu.data.RepeatScope
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.SyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import io.github.mikamakescode.tudu.tr

/** What the appointment editor has open: an appointment, or a new one on a day. */
sealed interface EventEdit {
    data class Existing(val event: CalEvent) : EventEdit
    /** Something new on a day: an appointment, or a task when [task] is set. */
    data class New(val day: LocalDate, val task: Boolean = false, val time: LocalTime? = null) : EventEdit
}

fun eventTime(e: CalEvent, day: LocalDate? = null): String {
    if (e.all_day) return tr("All day")
    val (first, last) = e.days()
    val s = Dates.time(e.startLocal.toLocalTime().toString().take(5))
    val en = Dates.time(e.endLocal.toLocalTime().toString().take(5))
    return when {
        day != null && first < day && last > day -> tr("All day")
        day != null && first < day -> tr("until {text}", "text" to en)
        day != null && last > day -> tr("from {n}", "n" to s)
        else -> "$s – $en"
    }
}

/** One appointment line: a coloured tab, the time in pencil, then what and where. */
@Composable
fun EventRow(e: CalEvent, day: LocalDate?, onOpen: () -> Unit) {
    val paper = LocalPaper.current
    val color = eventColor(e, paper.prio[1])
    val (first, last) = e.days()
    val startT = Dates.time(e.startLocal.toLocalTime().toString().take(5))!!
    val endT = Dates.time(e.endLocal.toLocalTime().toString().take(5))!!
    val (top, bottom) = when {
        e.all_day || (day != null && first < day && last > day) -> tr("All day") to null
        day != null && first < day -> tr("until") to endT
        day != null && last > day -> startT to "…"
        else -> startT to endT
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = if (paper.dark) 0.16f else 0.11f))
            .clickable(onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(color))
        Column(Modifier.width(84.dp).padding(start = 10.dp, top = 7.dp, bottom = 7.dp)) {
            Text(top, style = Type.handSmall.copy(fontSize = 18.sp, lineHeight = 19.sp), color = paper.pen, maxLines = 1)
            if (bottom != null) Text(bottom, style = Type.handSmall.copy(fontSize = 16.sp, lineHeight = 17.sp), color = paper.muted, maxLines = 1)
        }
        Column(Modifier.weight(1f).padding(end = 12.dp, top = 7.dp, bottom = 7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (e.icon.isNotEmpty()) {
                    EmojiIcon(e.icon, Type.body.fontSize, style = Type.body)
                    Spacer(Modifier.width(5.dp))
                }
                EmojiText(e.title.ifBlank { tr("(no title)") }, style = Type.body, color = paper.text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (e.recurring) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Outlined.Repeat, tr("Repeats"), tint = paper.muted, modifier = Modifier.size(14.dp))
                }
            }
            val people = when {
                e.shared_with.isNotEmpty() -> tr("with {names}", "names" to e.shared_with.joinToString(tr(", ")) { it.username })
                e.share_id != null -> tr("from {owner}", "owner" to e.owner) + when (e.my_answer) { "waiting" -> " · " + tr("are you coming?"); "maybe" -> " · " + tr("maybe going"); "no" -> " · " + tr("not going"); else -> "" }
                else -> null
            }
            if (people != null) Text(people, style = Type.small, color = paper.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val notes = listOfNotNull(when (e.status) { "tentative" -> tr("Maybe"); "cancelled" -> tr("Cancelled"); "done" -> tr("Done"); else -> null }) + e.categories.map { "#$it" }
            if (notes.isNotEmpty()) Text(notes.joinToString("  "), style = Type.small, color = paper.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (e.location.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.LocationOn, null, tint = paper.muted, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(3.dp))
                    Text(e.location, style = Type.small, color = paper.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

fun LazyListScope.eventItems(events: List<CalEvent>, day: LocalDate, keyPrefix: String, onOpen: (CalEvent) -> Unit) {
    items(events, key = { keyPrefix + it.id }) { e -> EventRow(e, day) { onOpen(e) } }
}

// ---------- Sharing and invitations ----------

/** Going, maybe or not going, for something someone here invited you to. */
@Composable
private fun InviteAnswer(e: CalEvent, onLeft: (() -> Unit)? = null) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    var answer by remember(e.share_id) { mutableStateOf(e.my_answer) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun run(block: suspend () -> String?, done: () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            error = block()
            busy = false
            if (error == null) done()
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("yes" to tr("Going"), "maybe" to tr("Maybe"), "no" to tr("Not going")).forEach { (a, label) ->
            SmallChip(label, answer == a) { run({ Tudu.calendar.answer(e, a) }) { answer = a } }
        }
        if (onLeft != null) SmallChip(tr("Take it off my calendar")) { run({ Tudu.calendar.leave(e) }, onLeft) }
    }
    error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 6.dp)) }
}

@Composable
private fun Invitations(list: List<CalEvent>, onOpen: (CalEvent) -> Unit) {
    val paper = LocalPaper.current
    Column(
        Modifier.padding(bottom = 14.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(paper.surface)
            .border(BorderStroke(1.dp, paper.border), RoundedCornerShape(8.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(if (list.size == 1) tr("You are invited") else tr("{count} invitations", "count" to list.size), style = Type.heading, color = paper.text)
        list.forEach { e ->
            key(e.share_id) {
                Column {
                    Column(Modifier.fillMaxWidth().clickable { onOpen(e) }.padding(bottom = 8.dp)) {
                        EmojiText(e.title, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                        val d = e.startLocal.toLocalDate()
                        Text(tr("{dayName} {monthDay}, {eventTime} · from {owner}", "dayName" to Dates.dayTitle(d), "monthDay" to Dates.monthDay(d), "eventTime" to eventTime(e), "owner" to e.owner), style = Type.small, color = paper.muted)
                    }
                    InviteAnswer(e)
                }
            }
        }
    }
}

/** For each of your calendars, who here can see it. Each tap is saved straight away. */
@Composable
private fun ShareCalendarsDialog(cal: CalendarState, onDone: () -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    var shares by remember { mutableStateOf<List<CalendarShare>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun run(block: suspend () -> List<CalendarShare>) {
        if (busy) return
        busy = true
        error = null
        scope.launch(Dispatchers.Main) {
            try {
                shares = block()
            } catch (e: java.io.IOException) {
                error = tr("No connection. Calendars can only be shared online.")
            } catch (e: Exception) {
                error = e.message ?: tr("Something went wrong")
            }
            busy = false
        }
    }
    LaunchedEffect(Unit) { run { Tudu.api.calendarShares() } }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(tr("Share your calendars")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cal.people.isEmpty()) {
                    Text(tr("There's nobody else on your Tudu yet. An admin can add people in Settings on the web."), style = Type.small, color = paper.muted)
                } else {
                    Text(tr("Tap the people who may see a calendar. It shows in their own Tudu calendar."), style = Type.small, color = paper.muted)
                    shares?.let { all ->
                        cal.status.calendars.filter { it.source == "own" }.forEach { c ->
                            val shared = all.filter { it.calendar_url == c.url }
                            val now = shared.map { it.with_user_id }
                            val editors = shared.filter { it.can_edit }.map { it.with_user_id }
                            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(parseColor(c.color)))
                                Spacer(Modifier.width(8.dp))
                                Text(c.name, style = Type.label, color = paper.text)
                            }
                            Chips(cal.people.map { it.id.toString() to it.username }, now.map { it.toString() }) { picked ->
                                run { Tudu.api.shareCalendar(c.url, picked.map { it.toLong() }, editors) }
                            }
                            shared.forEach { s ->
                                SwitchLine(tr("{with_username} can add and change", "with_username" to s.with_username), s.can_edit) { on ->
                                    run { Tudu.api.shareCalendar(c.url, now, if (on) editors + s.with_user_id else editors - s.with_user_id) }
                                }
                            }
                        }
                    }
                    Text(tr("To share a single appointment, open it and pick people under Guests."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp))
                }
                error?.let { Text(it, style = Type.small, color = paper.danger) }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text(tr("Done")) } },
    )
}

// ---------- Calendar tab ----------

@Composable
fun CalendarScreen(
    data: Snapshot,
    status: SyncStatus,
    cal: CalendarState,
    h: RowHandlers,
    onEvent: (EventEdit) -> Unit,
    onSettings: () -> Unit,
    onQuickAdd: (String, LocalDate, Picked) -> Unit = { _, _, _ -> },
    /** Say something at the bottom of the screen, with Undo when there's something to undo. */
    say: (String, (() -> Unit)?) -> Unit = { _, _ -> },
) {
    val paper = LocalPaper.current
    val today = Dates.today()
    val hidden by Tudu.prefs.hiddenCalendars.collectAsState()
    var dayText by rememberSaveable { mutableStateOf(today.toString()) }
    val day = LocalDate.parse(dayText)
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    val month = YearMonth.parse(monthText)

    var view by rememberSaveable { mutableStateOf(Tudu.prefs.calendarView) }
    fun show(v: String) { view = v; Tudu.prefs.calendarView = v }
    val agenda = view == "agenda"
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    if (sharing) ShareCalendarsDialog(cal) { sharing = false }
    // In Day the month follows the day.
    fun pick(d: LocalDate) { dayText = d.toString(); monthText = YearMonth.from(d).toString() }
    LaunchedEffect(monthText, view == "day", if (view == "day") Dates.weekStart(day) else null) { Tudu.calendar.ensure(if (view == "day") day else month.atDay(15)) }

    val visible = cal.events.filter { it.calendar_url !in hidden }
    val dayEvents = visible.filter { it.on(day) }.sortedWith(compareBy({ !it.all_day }, { it.startLocal }))
    val dayTasks = sortTasks(data.planned.filter { it.due_date == day.toString() })

    val modes: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("day" to tr("Day"), "month" to tr("Month"), "agenda" to tr("Agenda")).forEach { (v, label) -> ViewButton(label, view == v) { show(v) } }
            Spacer(Modifier.weight(1f))
            if (cal.status.own) PaperButton(icon = Icons.Outlined.Share, contentDescription = tr("Share your calendars")) { sharing = true }
            PaperButton(icon = Icons.Outlined.Add, contentDescription = tr("New")) { onEvent(EventEdit.New(day)) }
        }
    }

    if (view == "day" && cal.status.configured) {
        DayView(
            day, data, visible, h, onDay = ::pick, onEvent = onEvent,
            onMove = { e, start, end ->
                val error = Tudu.calendar.reschedule(e, start, end)
                if (error != null) say(error, null)
                else say(tr("Moved “{title}”", "title" to e.title.take(40)) + if (e.recurring) ", " + tr("only this one") else "") {
                    scope.launch { Tudu.calendar.undoReschedule(e, start)?.let { say(it, null) } }
                }
            },
        ) {
            TopButtons(left = {
                PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = tr("Day before")) { pick(day.minusDays(1)) }
                PaperButton(tr("Today"), selected = day == today) { pick(today) }
                PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = tr("Next day")) { pick(day.plusDays(1)) }
            }, onSettings = onSettings)
            Box(Modifier.padding(top = 8.dp, bottom = 10.dp)) { TitleLine(Dates.dayTitle(day), Dates.monthDay(day)) }
            if (cal.invitations.isNotEmpty()) Text(
                if (cal.invitations.size == 1) tr("You have an invitation to answer") else tr("You have {invitations} invitations to answer", "invitations" to cal.invitations.size),
                style = Type.label, color = paper.pen, modifier = Modifier.clickable { show("month") }.padding(bottom = 10.dp),
            )
            modes()
            if (cal.error != null) Text(cal.error, style = Type.small, color = paper.danger, modifier = Modifier.padding(bottom = 8.dp))
        }
        return
    }

    Page(status, data.outbox.size) {
        item("top") {
            TopButtons(left = {
                PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = tr("Month before")) { monthText = month.minusMonths(1).toString() }
                PaperButton(tr("Today"), selected = month == YearMonth.from(today) && day == today) {
                    monthText = YearMonth.from(today).toString(); dayText = today.toString()
                }
                PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = tr("Next month")) { monthText = month.plusMonths(1).toString() }
            }, onSettings = onSettings)
        }
        item("head") {
            Box(Modifier.padding(top = 8.dp, bottom = 10.dp)) {
                TitleLine(month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).replaceFirstChar { it.uppercase() }, "${month.year}")
            }
        }
        if (cal.invitations.isNotEmpty()) item("invited") { Invitations(cal.invitations) { onEvent(EventEdit.Existing(it)) } }
        if (!cal.status.configured) {
            item("setup") {
                Column(
                    Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(paper.surface)
                        .border(BorderStroke(1.dp, paper.border), RoundedCornerShape(8.dp)).padding(18.dp),
                ) {
                    Icon(Icons.Outlined.EventBusy, null, tint = paper.muted)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (cal.checked) tr("Your calendar can't be opened right now.") else tr("Checking for your calendar…"),
                        style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text,
                    )
                    if (cal.checked) Text(
                        tr("Check your connection, and that your TUDU server is up to date."),
                        style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            return@Page
        }
        item("mode") { modes() }
        if (agenda) {
            // Everything coming up, day by day, from the first day of the shown month (or today).
            val from = maxOf(month.atDay(1), if (YearMonth.from(today) == month) today else month.atDay(1))
            val until = from.plusDays(60)
            var d = from
            var any = false
            while (d <= until) {
                val dd = d
                val evs = visible.filter { it.on(dd) }.sortedWith(compareBy({ !it.all_day }, { it.startLocal }))
                val tks = sortTasks(data.planned.filter { !it.done && it.due_date == dd.toString() })
                if (evs.isNotEmpty() || tks.isNotEmpty() || data.projectsOn(dd).isNotEmpty()) {
                    any = true
                    item("ah$dd") {
                        Row(Modifier.padding(top = 18.dp, bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
                            Text("${Dates.shortDay(dd)} ${dd.dayOfMonth}", style = Type.heading, color = paper.text,
                                modifier = if (dd == today) Modifier.background(paper.hlSoft, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp) else Modifier)
                            Spacer(Modifier.width(10.dp))
                            Text(Dates.relative(dd).let { if (it.first().isDigit() || it.length > 9) Dates.shortMonthDay(dd) else it }, style = Type.handSmall, color = paper.pen)
                        }
                    }
                    projectFlags(data, dd, "apf$dd")
                    eventItems(evs, dd, "a$dd") { onEvent(EventEdit.Existing(it)) }
                    taskItems(tks, data, h, keyPrefix = "at$dd")
                }
                d = d.plusDays(1)
            }
            if (!any) item("empty") { Text(tr("Nothing coming up"), style = Type.hand, color = paper.muted, modifier = Modifier.padding(vertical = 12.dp)) }
            return@Page
        }
        item("grid") {
            // No plus in each day box: it crowded the month. New appointments are added from the day below.
            MonthGrid(month, day, today, visible, data) { dayText = it.toString() }
        }
        if (cal.error != null) item("err") { Text(cal.error, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 8.dp)) }
        item("dayhead") {
            Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${Dates.dayTitle(day)}, ${Dates.monthDay(day)}", style = Type.heading, color = paper.text, modifier = Modifier.weight(1f))
                // A task can always be added; the sheet offers an appointment when there's a calendar for it.
                IconButton(onClick = { onEvent(EventEdit.New(day)) }) { Icon(Icons.Outlined.Add, tr("Add a task, appointment or plant care"), tint = paper.pen) }
            }
        }
        if (dayEvents.isEmpty() && dayTasks.isEmpty() && data.projectsOn(day).isEmpty()) {
            item("free") { Text(tr("Nothing planned"), style = Type.hand, color = paper.muted, modifier = Modifier.padding(vertical = 8.dp)) }
        }
        projectFlags(data, day, "pf")
        eventItems(dayEvents, day, "e") { onEvent(EventEdit.Existing(it)) }
        if (dayTasks.isNotEmpty()) {
            item("tasks") { SectionHead(tr("Tasks")) }
            taskItems(dayTasks, data, h, keyPrefix = "t")
        }
        item("add$day") { TaskQuickAdd(tr("Add a task for {dayName}", "dayName" to Dates.dayName(day))) { t, picked -> onQuickAdd(t, day, picked) } }
    }
}

/** Day, Month or Agenda: a little narrower than a [PaperButton], so all of them fit beside each other. */
@Composable
private fun ViewButton(text: String, selected: Boolean, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Box(
        Modifier.height(44.dp).clip(RoundedCornerShape(8.dp)).background(if (selected) paper.hlSoft else Color.Transparent)
            .border(BorderStroke(1.5.dp, if (selected) paper.text else paper.borderStrong), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 11.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.label.copy(fontSize = Type.body.fontSize), color = paper.text, maxLines = 1) }
}

@Composable
private fun MonthGrid(
    month: YearMonth, selected: LocalDate, today: LocalDate, events: List<CalEvent>, data: Snapshot,
    onPick: (LocalDate) -> Unit,
) {
    val paper = LocalPaper.current
    val first = Dates.weekStart(month.atDay(1))
    val weeks = ((month.atEndOfMonth().toEpochDay() - first.toEpochDay()) / 7 + 1).toInt()
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(paper.surface)
            .border(BorderStroke(1.dp, paper.border), RoundedCornerShape(8.dp)).padding(6.dp),
    ) {
        Row {
            for (i in 0..6) {
                val dow = DayOfWeek.MONDAY.plus(i.toLong())
                Text(
                    dow.getDisplayName(TextStyle.NARROW_STANDALONE, Locale.getDefault()),
                    style = Type.label, color = paper.muted, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                )
            }
        }
        for (w in 0 until weeks) {
            Row {
                for (i in 0..6) {
                    val d = first.plusDays((w * 7 + i).toLong())
                    val inMonth = YearMonth.from(d) == month
                    val dots = events.filter { it.on(d) }.map { eventColor(it, paper.prio[1]) }.distinct().take(3)
                    val tasks = data.planned.count { !it.done && it.due_date == d.toString() }
                    val isSel = d == selected
                    Box(
                        Modifier.weight(1f).aspectRatio(0.9f).padding(2.dp).clip(RoundedCornerShape(6.dp))
                            .background(if (isSel) paper.hlSoft else Color.Transparent)
                            .border(BorderStroke(if (isSel) 1.5.dp else 0.dp, if (isSel) paper.text else Color.Transparent), RoundedCornerShape(6.dp))
                            .clickable { onPick(d) },
                    ) {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(26.dp).clip(CircleShape).background(if (d == today) paper.pen else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${d.dayOfMonth}",
                                style = Type.label.copy(fontSize = 15.sp),
                                color = when {
                                    d == today -> paper.onPen
                                    inMonth -> paper.text
                                    else -> paper.muted.copy(alpha = 0.5f)
                                },
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            dots.forEach { c -> Box(Modifier.size(6.dp).clip(CircleShape).background(c)) }
                        }
                        if (tasks > 0) Text("$tasks", style = Type.small.copy(fontSize = 11.sp), color = paper.muted)
                    }
                    }
                }
            }
        }
    }
}

// ---------- Appointment editor ----------

private val EMAIL = Regex("^[^@\\s<>,;:\"]+@[^@\\s<>,;:\"]+\\.[^@\\s<>,;:\"]+$")

@Composable
private fun EvField(label: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 14.dp)) {
        Text(label, style = Type.handSmall, color = LocalPaper.current.muted)
        Spacer(Modifier.height(4.dp))
        content()
    }
}

private fun answerText(answer: String) = when (answer) { "yes" -> tr("going"); "no" -> tr("not going"); "maybe" -> tr("maybe"); else -> tr("not answered") }

@Composable
private fun SmallChip(text: String, selected: Boolean = false, onClick: () -> Unit) {
    PaperButton(text, selected = selected, onClick = onClick)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventEditor(
    edit: EventEdit,
    cal: CalendarState,
    onAddTask: (title: String, day: LocalDate, time: LocalTime?, notes: String) -> Unit,
    onSaid: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val existing = (edit as? EventEdit.Existing)?.event
    val readOnly = existing != null && !existing.writable
    // New things can be a task or an appointment; appointments need a calendar of one's own.
    var asTask by remember { mutableStateOf(existing == null && ((edit as EventEdit.New).task || cal.writable.isEmpty())) }
    var taskTime by remember { mutableStateOf((edit as? EventEdit.New)?.time) }
    /** Note watering or other plant care, also for an earlier day. */
    var plantCare by remember { mutableStateOf(false) }
    var guests by remember { mutableStateOf(existing?.attendees ?: emptyList()) }
    var guestText by remember { mutableStateOf("") }
    /** Accounts here that are invited, by id. */
    val invitedBefore = existing?.shared_with ?: emptyList()
    var invited by remember { mutableStateOf(invitedBefore.map { it.id }) }
    // Someone else sent this invitation: only they can change who is invited.
    val theirInvite = existing != null && existing.organizer.isNotBlank() && cal.status.email.isNotBlank() &&
        !existing.organizer.equals(cal.status.email, ignoreCase = true)

    val startInit = existing?.startLocal ?: (edit as EventEdit.New).day.atTime(
        edit.time ?: LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0).let { if (it.hour == 0) LocalTime.of(9, 0) else it },
    )
    val endInit = existing?.endLocal?.let { if (existing.all_day) it.minusDays(1) else it } ?: startInit.plusHours(1)

    var title by remember { mutableStateOf(existing?.title ?: "") }
    var allDay by remember { mutableStateOf(existing?.all_day ?: false) }
    var startDate by remember { mutableStateOf(startInit.toLocalDate()) }
    var startTime by remember { mutableStateOf(startInit.toLocalTime()) }
    var endDate by remember { mutableStateOf(endInit.toLocalDate().let { if (it < startInit.toLocalDate()) startInit.toLocalDate() else it }) }
    var endTime by remember { mutableStateOf(endInit.toLocalTime()) }
    var location by remember { mutableStateOf(existing?.location ?: "") }
    var notes by remember { mutableStateOf(existing?.description ?: "") }
    val defaultCal = cal.writable.find { it.name.equals("personal", true) } ?: cal.writable.firstOrNull()
    var calendarUrl by remember { mutableStateOf(existing?.calendar_url ?: defaultCal?.url ?: "") }
    /** Whose calendar it is in, when it's someone else's: only they can invite people to it. */
    val keeper = if (readOnly) "" else cal.writable.find { it.url == calendarUrl }?.owner ?: ""
    val guestsLocked = readOnly || theirInvite || keeper.isNotEmpty()
    var repeats by remember { mutableStateOf(RepeatScope.THIS) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val form = remember { EventForm(existing, startInit.toLocalDate()) }
    var pickingIcon by remember { mutableStateOf(false) }
    val defaultRemind by Tudu.prefs.eventRemind.collectAsState()

    fun input(): EventInput = EventInput(
        title = title.trim(),
        start = if (allDay) startDate.toString() else CalEvent.withOffset(startDate, startTime),
        end = if (allDay) endDate.plusDays(1).toString() else CalEvent.withOffset(endDate, endTime),
        allDay = allDay,
        location = location.trim(),
        description = notes,
        attendees = if (keeper.isEmpty()) guests.map { it.email } else null,
        timezone = existing?.zone,
        extra = form.extra(startDate),
    )

    /** What the form said when it was opened, to see whether anything but the invited people changed. */
    val opened = remember { input() to calendarUrl }

    /** Add the typed address(es). Returns false when one isn't an email. */
    fun addGuest(): Boolean {
        val parts = guestText.split(Regex("[\\s,;]+")).map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val bad = parts.firstOrNull { !EMAIL.matches(it) }
        if (bad != null) { error = tr("\"{bad}\" is not an email address.", "bad" to bad); return false }
        parts.filter { p -> p != cal.status.email.lowercase() && guests.none { it.email == p } }
            .forEach { guests = guests + Guest(it) }
        guestText = ""
        error = null
        return true
    }

    fun run(block: suspend () -> String?) {
        busy = true
        error = null
        scope.launch {
            val err = block()
            busy = false
            if (err == null) onDismiss() else error = err
        }
    }

    fun save() {
        if (title.isBlank()) { error = tr("Give it a title."); return }
        if (asTask) {
            onAddTask(title.trim(), startDate, taskTime, notes)
            onDismiss()
            return
        }
        if (guestText.isNotBlank() && !addGuest()) return
        form.addTags()
        if (existing?.recurring == true && repeats == RepeatScope.THIS && !form.samePattern) {
            error = tr("Choose “This and the following” or “All of them” above to change how it repeats.")
            return
        }
        if (form.repeat.freq != Repeat.Freq.NONE && form.repeat.ends == Repeat.Ends.ON && form.repeat.until?.isBefore(startDate) == true) {
            error = tr("The repeat must end after the first time.")
            return
        }
        if (!allDay && !endDate.atTime(endTime).isAfter(startDate.atTime(startTime))) { error = tr("The appointment must end after it starts."); return }
        run {
            if (existing == null) return@run Tudu.calendar.create(calendarUrl, input(), if (keeper.isEmpty()) invited else emptyList())
            if (invited.toSet() != invitedBefore.map { it.id }.toSet()) {
                Tudu.calendar.invite(existing, invited)?.let { return@run it }
                // Only inviting people leaves the appointment itself alone.
                if (input() to calendarUrl == opened) return@run null
            }
            Tudu.calendar.update(existing, input(), repeats, calendarUrl)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = paper.surface) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
        ) {
            if (existing == null) {
                Row(Modifier.padding(bottom = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallChip(tr("Task"), asTask && !plantCare) { asTask = true; plantCare = false }
                    if (cal.writable.isNotEmpty()) SmallChip(tr("Appointment"), !asTask && !plantCare) { asTask = false; plantCare = false }
                    SmallChip(tr("Plant care"), plantCare) { plantCare = true }
                }
            }
            if (plantCare) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Plant care"), style = Type.heading, color = paper.text, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, tr("Close"), tint = paper.muted) }
                }
                PlantCareForm((edit as EventEdit.New).day) { said -> onSaid(said); onDismiss() }
                return@Column
            }
            if (pickingIcon) EmojiPicker(form.icon, tr("Icon"), onPick = { form.icon = it; pickingIcon = false }, onDismiss = { pickingIcon = false })
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!asTask && (form.icon.isNotEmpty() || !readOnly)) {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).border(BorderStroke(1.dp, paper.border), RoundedCornerShape(8.dp))
                            .clickable(enabled = !readOnly, onClickLabel = tr("Choose an icon")) { pickingIcon = true },
                        contentAlignment = Alignment.Center,
                    ) { if (form.icon.isEmpty()) Icon(Icons.Outlined.Add, tr("Icon"), tint = paper.muted, modifier = Modifier.size(18.dp)) else EmojiIcon(form.icon, 20.sp) }
                    Spacer(Modifier.width(10.dp))
                }
                EmojiBasicField(
                    value = title,
                    onValueChange = { title = it.replace("\n", " ") },
                    readOnly = readOnly,
                    textStyle = Type.heading.copy(color = paper.text),
                    cursorBrush = SolidColor(paper.pen),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner -> Box { if (title.isEmpty()) Text(if (asTask) tr("New task") else tr("New appointment"), style = Type.heading, color = paper.muted); inner() } },
                )
                if (!readOnly) EmojiAddButton { title = withEmoji(title, it) }
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, tr("Close"), tint = paper.muted) }
            }
            if (asTask) {
                EvField(tr("Day")) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallChip(Dates.relative(startDate)) { pickDate(context, startDate) { startDate = it } }
                        SmallChip(taskTime?.let { Dates.time(it.toString().take(5))!! } ?: tr("No time")) {
                            pickTime(context, taskTime ?: LocalTime.of(9, 0)) { taskTime = it }
                        }
                        if (taskTime != null) SmallChip(tr("Clear time")) { taskTime = null }
                    }
                }
                EvField(tr("Notes")) {
                    EmojiBasicField(
                        value = notes, onValueChange = { notes = it },
                        textStyle = Type.body.copy(color = paper.text), cursorBrush = SolidColor(paper.pen),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(paper.surface2).padding(12.dp).height(80.dp),
                    )
                }
                if (error != null) Text(error!!, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 12.dp))
                HorizontalDivider(Modifier.padding(top = 20.dp), color = paper.border)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = ::save) { Text(tr("Add task"), style = Type.label, color = paper.text) }
                }
                return@Column
            }
            if (existing?.share_id != null) {
                Text(tr("{owner} invited you.", "owner" to existing.owner), style = Type.small, color = paper.muted, modifier = Modifier.padding(bottom = 8.dp))
                InviteAnswer(existing, onLeft = onDismiss)
            } else if (existing != null && existing.owner.isNotBlank()) Text(tr("Shared by {owner}.", "owner" to existing.owner) + if (readOnly) " " + tr("Read only.") else "", style = Type.small, color = paper.muted)
            else if (existing?.source == "subscribed") Text(tr("From a subscribed calendar. Read only."), style = Type.small, color = paper.muted)
            else if (readOnly) Text(tr("This calendar can't be changed from TUDU."), style = Type.small, color = paper.muted)

            if (!readOnly && cal.choices(existing).size > 1) {
                EvField(tr("Calendar")) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        cal.choices(existing).forEach { c -> SmallChip(c.label, calendarUrl == c.url) { calendarUrl = c.url } }
                    }
                    if (existing != null && calendarUrl != existing.calendar_url) {
                        Text(
                            when {
                                !existing.recurring -> tr("It moves to the new calendar when you save.")
                                repeats == RepeatScope.THIS -> tr("Only this repeat moves to the new calendar.")
                                repeats == RepeatScope.FOLLOWING -> tr("This and the following repeats move to the new calendar.")
                                else -> tr("Every repeat moves to the new calendar.")
                            },
                            style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            } else if (existing != null) {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(parseColor(existing.color)))
                    Spacer(Modifier.width(6.dp))
                    Text(existing.calendar, style = Type.small, color = paper.muted)
                }
            }

            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("All day"), style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
                Switch(
                    checked = allDay, onCheckedChange = { if (!readOnly) allDay = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = paper.accent, checkedThumbColor = paper.onAccent),
                )
            }
            EvField(tr("Starts")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallChip(Dates.relative(startDate)) {
                        if (!readOnly) pickDate(context, startDate) {
                            val len = endDate.toEpochDay() - startDate.toEpochDay()
                            startDate = it; endDate = it.plusDays(len)
                        }
                    }
                    if (!allDay) SmallChip(Dates.time(startTime.toString().take(5))!!) {
                        if (!readOnly) pickTime(context, startTime) {
                            val mins = java.time.Duration.between(startDate.atTime(startTime), endDate.atTime(endTime)).toMinutes()
                            startTime = it
                            val end = startDate.atTime(it).plusMinutes(mins.coerceAtLeast(15))
                            endDate = end.toLocalDate(); endTime = end.toLocalTime()
                        }
                    }
                }
            }
            EvField(tr("Ends")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallChip(Dates.relative(endDate)) { if (!readOnly) pickDate(context, endDate) { endDate = if (it < startDate) startDate else it } }
                    if (!allDay) SmallChip(Dates.time(endTime.toString().take(5))!!) { if (!readOnly) pickTime(context, endTime) { endTime = it } }
                }
            }
            RepeatFold(form, startDate, existing?.recurring == true && repeats == RepeatScope.THIS, readOnly)
            if (keeper.isEmpty()) ReminderFold(form, allDay, defaultRemind, readOnly)
            EvField(tr("Where")) {
                EmojiBasicField(
                    value = location, onValueChange = { location = it }, readOnly = readOnly, singleLine = true,
                    textStyle = Type.body.copy(color = paper.text), cursorBrush = SolidColor(paper.pen),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(paper.surface2).padding(12.dp),
                )
            }
            EvField(tr("Notes")) {
                EmojiBasicField(
                    value = notes, onValueChange = { notes = it }, readOnly = readOnly,
                    textStyle = Type.body.copy(color = paper.text), cursorBrush = SolidColor(paper.pen),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(paper.surface2).padding(12.dp).height(80.dp),
                )
            }
            LookFold(form, cal.status.calendars.find { it.url == calendarUrl }?.color ?: existing?.color ?: "", cal.knownTags, readOnly, mine = keeper.isEmpty())
            if (!allDay) TravelFold(form, readOnly)
            LinksFold(form, readOnly)
            if (keeper.isNotEmpty()) Text(
                tr("This is {keeper}'s calendar. Only {keeper} can invite people, set reminders or make it private.", "keeper" to keeper),
                style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 12.dp),
            )
            if (!readOnly && keeper.isEmpty() && cal.people.isNotEmpty()) {
                EvField(tr("Guests in Tudu")) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        cal.people.forEach { p ->
                            val on = p.id in invited
                            val answer = invitedBefore.find { it.id == p.id }?.answer?.takeIf { on }
                            SmallChip(p.username + if (answer != null) " · ${answerText(answer)}" else "", on) { invited = if (on) invited - p.id else invited + p.id }
                        }
                    }
                    Text(
                        tr("It shows in their own calendar when you save, and they can answer there. They can't change it.") +
                            if (existing?.recurring == true || form.repeat.freq != Repeat.Freq.NONE) " " + tr("They are invited to all its repeats.") else "",
                        style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            if (!guestsLocked || guests.isNotEmpty()) {
                EvField(if (!readOnly && keeper.isEmpty() && cal.people.isNotEmpty()) tr("Guests by email") else tr("Guests")) {
                    if (theirInvite) Text(tr("Invited by {organizer}. Only they can change who is invited.", "organizer" to existing?.organizer), style = Type.small, color = paper.muted)
                    guests.forEach { g ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(8.dp)).background(paper.surface2)
                                .padding(start = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(g.name.ifBlank { g.email }, style = Type.body, color = paper.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
                            Text(
                                answerText(g.answer),
                                style = Type.small,
                                color = when (g.answer) { "yes" -> paper.accent; "no" -> paper.danger; else -> paper.muted },
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                            if (!guestsLocked) IconButton(onClick = { guests = guests.filter { it.email != g.email } }) {
                                Icon(Icons.Outlined.Close, tr("Don't invite {email}", "email" to g.email), tint = paper.muted, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    if (!guestsLocked) {
                        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicTextField(
                                value = guestText, onValueChange = { guestText = it }, singleLine = true,
                                textStyle = Type.body.copy(color = paper.text), cursorBrush = SolidColor(paper.pen),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { addGuest() }),
                                modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(paper.surface2).padding(12.dp),
                                decorationBox = { inner -> Box { if (guestText.isEmpty()) Text(tr("Invite by email"), style = Type.body, color = paper.muted); inner() } },
                            )
                            Spacer(Modifier.width(8.dp))
                            SmallChip(tr("Invite")) { addGuest() }
                        }
                        val typed = guestText.trim().lowercase()
                        val ideas = if (typed.length < 1) emptyList() else cal.knownGuests.filter { it.contains(typed) && guests.none { g -> g.email == it } && it != typed }.take(3)
                        if (ideas.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ideas.forEach { a -> SmallChip(a) { guestText = a; addGuest() } }
                        }
                        if (guests.any { g -> existing?.attendees?.none { it.email == g.email } != false })
                            Text(
                                when (cal.status.guest_mail) {
                                    "tudu" -> tr("Tudu emails each new guest an invitation when you save.")
                                    "" -> tr("Guests are noted on the appointment, but get no email: this Tudu has no email account to send from.")
                                    else -> tr("Nextcloud emails each new guest an invitation when you save.")
                                },
                                style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            if (existing?.recurring == true && !readOnly) {
                EvField(tr("This appointment repeats")) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallChip(tr("Only this one"), repeats == RepeatScope.THIS) { repeats = RepeatScope.THIS }
                        SmallChip(tr("This and the following"), repeats == RepeatScope.FOLLOWING) { repeats = RepeatScope.FOLLOWING }
                        SmallChip(tr("All of them"), repeats == RepeatScope.ALL) { repeats = RepeatScope.ALL }
                    }
                }
            }
            if (error != null) Text(error!!, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 12.dp))
            if (!readOnly) {
                HorizontalDivider(Modifier.padding(top = 20.dp), color = paper.border)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (existing != null) {
                        TextButton(onClick = { run { Tudu.calendar.delete(existing, repeats) } }, enabled = !busy) {
                            Icon(Icons.Outlined.DeleteOutline, null, tint = paper.danger)
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Delete"), color = paper.danger, style = Type.label)
                        }
                    } else Spacer(Modifier.width(1.dp))
                    TextButton(onClick = ::save, enabled = !busy) { Text(if (busy) tr("Saving…") else tr("Save"), style = Type.label, color = paper.text) }
                }
            }
        }
    }
}

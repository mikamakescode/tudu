package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Cleaning
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Evening
import io.github.mikamakescode.tudu.data.EveningChange
import io.github.mikamakescode.tudu.data.EveningState
import io.github.mikamakescode.tudu.data.Habits
import io.github.mikamakescode.tudu.data.Journal
import io.github.mikamakescode.tudu.data.Kitchen
import io.github.mikamakescode.tudu.data.MOODS
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.Workouts
import io.github.mikamakescode.tudu.data.leftOver
import io.github.mikamakescode.tudu.data.needsDay
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import io.github.mikamakescode.tudu.tr

/** Opens the evening close. */
val LocalOpenEvening = compositionLocalOf<() -> Unit> { {} }

/** The time, looked at twice a minute, so the evening begins while the page is open. */
@Composable
fun rememberEveningTime(): State<LocalDateTime> = produceState(Evening.now()) {
    while (true) {
        delay(30_000)
        value = Evening.now()
    }
}

/** A gentle word when a day's tasks take longer than a full day. */
@Composable
fun TooMuch(minutes: Int, full: Int, cleaning: Boolean = false) {
    val paper = LocalPaper.current
    Text(
        tr("That's a lot for one day.") + " " +
                        (if (cleaning) tr("These tasks and the cleaning take {minutes}, and a full day for you is", "minutes" to Dates.duration(minutes)) else tr("These tasks take {minutes}, and a full day for you is", "minutes" to Dates.duration(minutes))) +
                        " ${Dates.duration(full)}. " + tr("What can wait?"),
        style = Type.small, color = paper.text,
        modifier = Modifier.padding(top = 10.dp, end = 8.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(paper.hlSoft).padding(12.dp),
    )
}

/** In the evening, on Today: the way into the evening close. */
@Composable
fun EveningCard(data: Snapshot, evening: EveningState, now: LocalDateTime) {
    val paper = LocalPaper.current
    val open = LocalOpenEvening.current
    val day = Evening.day(now)
    val closed = Evening.closed(evening, now)
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.padding(top = 12.dp, end = 8.dp).fillMaxWidth().clip(shape).background(paper.surface)
            .border(BorderStroke(1.dp, paper.borderStrong), shape).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiIcon("🌙", 24.sp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            if (closed) Text(tr("The day is closed. Sleep well."), style = Type.body, color = paper.text)
            else {
                val left = data.leftOver(day).size
                // After midnight it is still the evening of the day before.
                Text(if (day == now.toLocalDate()) tr("Close the day") else tr("Close {name}", "name" to Dates.dayName(day)), style = Type.label, color = paper.text)
                Text((if (left > 0) tr("{left} left over.", "left" to left) + " " else "") + tr("Look back, then see what's next."), style = Type.small, color = paper.muted)
            }
        }
        Spacer(Modifier.width(8.dp))
        PaperButton(if (closed) tr("Look again") else tr("Start"), selected = !closed, onClick = open)
    }
}

/** The evening close in three steps: look back, give what's left another day, and see what comes next. */
@Composable
fun EveningScreen(
    data: Snapshot,
    status: SyncStatus,
    actions: Actions,
    h: RowHandlers,
    onEvent: (EventEdit) -> Unit,
    say: (String, () -> Unit) -> Unit,
    onClose: () -> Unit,
    onJournal: (LocalDate) -> Unit,
) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val now by rememberEveningTime()
    val evening by Evening.state.collectAsState()
    val day = Evening.day(now)
    val next = day.plusDays(1)
    val nextName = Dates.relative(next, now.toLocalDate())
    var step by rememberSaveable { mutableIntStateOf(0) }
    val list = rememberLazyListState()
    LaunchedEffect(step) { list.scrollToItem(0) }

    val hiddenTabs by Tudu.prefs.hiddenTabs.collectAsState()
    val cleaning by Cleaning.plan.collectAsState()
    val kitchen by Kitchen.state.collectAsState()
    val family by Habits.family.collectAsState()
    val workouts by Workouts.state.collectAsState()
    val cal by Tudu.calendar.state.collectAsState()
    val showEvents by Tudu.prefs.showAppointments.collectAsState()
    val hidden by Tudu.prefs.hiddenCalendars.collectAsState()
    LaunchedEffect(day) { Tudu.calendar.ensure(day) }
    fun events(d: LocalDate) = if (!showEvents) emptyList() else
        cal.events.filter { it.calendar_url !in hidden && it.on(d) }.sortedWith(compareBy({ !it.all_day }, { it.startLocal }))

    // The mood goes on the day's page in the Journal. Fetch that page first, so words written elsewhere stay.
    val pages by Journal.pages.collectAsState()
    var journalReady by remember { mutableStateOf(false) }
    val journalOn = "journal" !in hiddenTabs
    LaunchedEffect(journalOn) {
        if (journalOn) { runCatching { Journal.sync(Tudu.api) }; journalReady = true }
    }

    val left = sortTasks(data.leftOver(day))
    val ahead = sortTasks(data.planned.filter { !it.done && it.due_date == next.toString() })

    fun move(tasks: List<Task>, to: LocalDate?, said: String) {
        tasks.forEach { actions.move(it.id, to) }
        say(said) { tasks.forEach { actions.update(it.id, fields("due_date" to it.due_date, "remind_at" to it.remind_at)) } }
    }
    fun moveOne(t: Task, to: LocalDate?) =
        move(listOf(t), to, if (to == null) tr("Moved to Someday") else tr("Moved to {day}", "day" to Dates.midSentence(to, now.toLocalDate())))
    fun close() = Tudu.changeEvening(context, EveningChange(closed_day = day.toString()))

    Page(status, data.outbox.size, state = list) {
        item("top") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back to Today"), onClick = onClose)
                Spacer(Modifier.width(16.dp))
                TitleLine(Dates.dayTitle(day), tr("Evening close"))
            }
        }
        item("steps") {
            FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(tr("Look back"), tr("Left over") + if (left.isEmpty()) "" else " · ${left.size}", nextName).forEachIndexed { i, name ->
                    Chip(name, selected = step == i) { step = i }
                }
            }
        }
        when (step) {
            0 -> {
                val done = data.planned.filter { it.done && it.done_at?.let { d -> Dates.localDateTime(d)?.toLocalDate() == day } == true }
                val been = events(day)
                item("did-head") { SectionHead(if (done.isEmpty()) tr("What you did") else if (done.size == 1) tr("You did 1 task") else tr("You did {n} tasks", "n" to done.size)) }
                item("did") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        been.forEach { e -> EmojiText("📅  ${e.title}", style = Type.body, color = paper.text) }
                        done.forEach { t ->
                            Row {
                                Text("✓  ", style = Type.body, color = paper.pen)
                                EmojiText(t.title, style = Type.body, color = paper.text)
                            }
                        }
                        if (been.isEmpty() && done.isEmpty()) Text(tr("Nothing is ticked off today. Resting counts too."), style = Type.body, color = paper.muted)
                    }
                }
                if ("cleaning" !in hiddenTabs) choreItems(cleaning, day)
                if ("goals" !in hiddenTabs) habitItems(family, day)
                if ("workouts" !in hiddenTabs) workoutItems(workouts, day)
                if (journalOn && journalReady) item("mood") {
                    val page = pages.find { it.day == day.toString() }
                    val mood = page?.mood ?: ""
                    Column(Modifier.padding(top = 18.dp)) {
                        Text(tr("How was the day?"), style = Type.hand, color = paper.muted)
                        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            val own = mood.takeIf { m -> m.isNotEmpty() && MOODS.none { it.first == m } }
                            (MOODS + listOfNotNull(own?.let { it to tr("Your own") })).forEach { (icon, label) ->
                                MoodButton(icon, label, mood == icon) {
                                    Journal.edit(day.toString(), if (mood == icon) "" else icon, page?.text ?: "")
                                    Tudu.scope.launch { runCatching { Journal.flush(Tudu.api) } }
                                }
                            }
                        }
                    }
                }
                item("go") { Foot { PaperButton(tr("Next"), selected = true) { step = 1 } } }
            }
            1 -> {
                item("left-head") { SectionHead(if (left.isEmpty()) tr("Nothing left over") else tr("{count} left over", "count" to left.size)) }
                item("left-text") {
                    Text(
                        if (left.isEmpty()) tr("Every task of the day has its place.") else tr("Tick it if you did it after all, or give it another day."),
                        style = Type.body, color = paper.muted,
                    )
                }
                if (left.size > 1) item("all") {
                    Box(Modifier.padding(top = 10.dp)) {
                        PaperButton(tr("Move all to {nextName}", "nextName" to nextName.lowercase())) { move(left, next, tr("Moved {count} tasks to {nextName}", "count" to left.size, "nextName" to nextName.lowercase())) }
                    }
                }
                items(left, key = { "l${it.id}" }) { t ->
                    EveningRow(t, data, day, h, {
                        actions.toggle(t)
                        // Ticking one that repeats makes its next copy, which an undo would leave behind.
                        if (!t.needsDay) say(tr("Ticked off")) { Tudu.store.data.value.tasks.find { it.id == t.id && it.done }?.let(actions::toggle) }
                    }) {
                        Chip(nextName, says = "${t.title}: $nextName") { moveOne(t, next) }
                        PickDay(t) { moveOne(t, it) }
                        if (!t.needsDay) Chip(tr("Someday"), says = tr("{title}: someday", "title" to t.title)) { moveOne(t, null) }
                    }
                }
                item("go") {
                    Foot {
                        PaperButton(tr("Back")) { step = 0 }
                        PaperButton(tr("Next"), selected = true) { step = 2 }
                    }
                }
            }
            else -> {
                val chores = if ("cleaning" in hiddenTabs) 0 else cleaning.minutesOn(next)
                val minutes = ahead.sumOf { it.duration_min ?: 0 } + chores
                val untimed = ahead.count { it.duration_min == null }
                if (minutes > evening.full_day_min) item("much") { TooMuch(minutes, evening.full_day_min, chores > 0) }
                projectFlags(data, next, "pf")
                val coming = events(next)
                if (coming.isNotEmpty()) {
                    item("ev-head") { SectionHead(tr("Appointments")) }
                    eventItems(coming, next, "e") { onEvent(EventEdit.Existing(it)) }
                }
                item("next-head") {
                    SectionHead(listOfNotNull(Dates.dayTitle(next), if (ahead.isEmpty()) null else if (ahead.size == 1) tr("1 task") else tr("{n} tasks", "n" to ahead.size), Dates.duration(minutes.takeIf { it > 0 })).joinToString(" · "))
                }
                item("add") { TaskQuickAdd(tr("Something else for {next}", "next" to nextName.lowercase())) { t, picked -> actions.quickAdd(t, date = next, picked = picked) } }
                items(ahead, key = { "n${it.id}" }) { t ->
                    val later = next.plusDays(1)
                    EveningRow(t, data, day, h, null) {
                        HowLong(t) { actions.update(t.id, fields("duration_min" to it)) }
                        val name = Dates.relative(later, now.toLocalDate()).let { if (it == tr("Tomorrow")) it else Dates.dayName(later) }
                        Chip(name, says = "${t.title}: $name") { moveOne(t, later) }
                        PickDay(t) { moveOne(t, it) }
                        if (!t.needsDay) Chip(tr("Someday"), says = tr("{title}: someday", "title" to t.title)) { moveOne(t, null) }
                    }
                }
                if (untimed > 0) item("untimed") {
                    Text(
                        if (untimed == ahead.size) tr("Give them a rough time, and you see if it all fits.")
                        else if (untimed == 1) tr("{untimed} without a time. Give it a rough time, and you see if it all fits.", "untimed" to untimed) else tr("{untimed} without a time. Give them a rough time, and you see if it all fits.", "untimed" to untimed),
                        style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if ("kitchen" !in hiddenTabs) dinnerItems(kitchen, next)
                if ("cleaning" !in hiddenTabs) choreItems(cleaning, next)
                if ("workouts" !in hiddenTabs) workoutItems(workouts, next)
                if (left.isNotEmpty()) item("still") {
                    Text(
                        if (left.size == 1) tr("1 task still left over. Look at it") else tr("{n} tasks still left over. Look at them", "n" to left.size),
                        style = Type.body, color = paper.pen, modifier = Modifier.padding(top = 14.dp).clickable { step = 1 }.padding(vertical = 8.dp),
                    )
                }
                item("go") {
                    Foot {
                        PaperButton(tr("Back")) { step = 1 }
                        PaperButton(tr("Close the day"), selected = !journalOn) { close(); onClose() }
                        if (journalOn) PaperButton(tr("Close and write in the Journal"), selected = true) { close(); onJournal(day) }
                    }
                }
            }
        }
    }
}

/** A smaller paper button, so a task's choices fit on one line. */
@Composable
private fun Chip(text: String? = null, icon: ImageVector? = null, says: String? = null, selected: Boolean = false, onClick: () -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.height(42.dp).clip(shape).background(if (selected) paper.hlSoft else Color.Transparent)
            .border(BorderStroke(1.dp, if (selected) paper.text else paper.borderStrong), shape)
            .clickable(onClick = onClick).padding(horizontal = 11.dp)
            .semantics { says?.let { contentDescription = it } },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = paper.text, modifier = Modifier.size(19.dp))
        if (text != null) Text(text, style = Type.label, color = paper.text)
    }
}

@Composable
private fun Foot(buttons: @Composable () -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 24.dp, end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { buttons() }
}

/** A task with everything it might need in reach. Without [onDone] there is nothing to tick yet. */
@Composable
private fun EveningRow(t: Task, data: Snapshot, day: LocalDate, h: RowHandlers, onDone: (() -> Unit)?, buttons: @Composable () -> Unit) {
    val paper = LocalPaper.current
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (onDone != null) Box(Modifier.semantics { contentDescription = tr("{title}: done", "title" to t.title) }) { TickBox(false, t.priority, onToggle = onDone) }
            Column(Modifier.weight(1f).clickable { h.open(t) }.padding(vertical = 6.dp, horizontal = 2.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Dates.time(t.due_time)?.let {
                        Text(it, style = Type.handSmall, color = paper.pen)
                        Spacer(Modifier.width(8.dp))
                    }
                    EmojiText(t.title, style = Type.body, color = paper.text)
                }
                val due = Dates.parse(t.due_date)
                val project = data.projects.find { it.id == t.project_id }
                val late = if (due != null && due < day) tr("from {day}", "day" to Dates.relative(due, Evening.now().toLocalDate()).replace(tr("Yesterday"), tr("yesterday"))) else null
                val about = listOfNotNull(if (onDone != null) Dates.duration(t.duration_min) else null, project?.let { listOf(it.icon, it.name).filter(String::isNotEmpty).joinToString(" ") }).joinToString(" · ")
                if (late != null || about.isNotEmpty()) Row {
                    if (late != null) Text(late + if (about.isEmpty()) "" else " · ", style = Type.small, color = paper.danger)
                    EmojiText(about, style = Type.small, color = paper.muted)
                }
            }
        }
        FlowRow(
            Modifier.padding(start = if (onDone != null) 44.dp else 2.dp, top = 2.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) { buttons() }
        HorizontalDivider(color = paper.rule)
    }
}

@Composable
private fun PickDay(t: Task, onPick: (LocalDate) -> Unit) {
    val context = LocalContext.current
    Chip(icon = Icons.Outlined.CalendarMonth, says = tr("{title}: pick a day", "title" to t.title)) { pickDate(context, Dates.today(), onPick) }
}

/** A rough time for a task. */
@Composable
private fun HowLong(t: Task, onPick: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Chip(Dates.duration(t.duration_min) ?: tr("How long?"), says = tr("{title}: how long it takes", "title" to t.title)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf(15, 30, 45, 60, 90, 120, 180, 240).forEach { m ->
                DropdownMenuItem(text = { Text(Dates.duration(m)!!) }, onClick = { open = false; onPick(m) })
            }
            if (t.duration_min != null) DropdownMenuItem(text = { Text(tr("No time")) }, onClick = { open = false; onPick(null) })
        }
    }
}

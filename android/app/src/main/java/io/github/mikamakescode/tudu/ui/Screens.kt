package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.foundation.border
import io.github.mikamakescode.tudu.data.spentSec
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Evening
import io.github.mikamakescode.tudu.data.isOn
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.Task
import kotlinx.coroutines.launch
import java.time.LocalDate
import io.github.mikamakescode.tudu.tr

/** What a list row needs to call back into the app. */
class RowHandlers(
    val toggle: (Task) -> Unit,
    val open: (Task) -> Unit,
    val date: (Task) -> Unit,
    val delete: (Task) -> Unit,
)

/** Open first, then the order set by dragging, then (never dragged) time, priority and age. */
fun sortTasks(list: List<Task>) = list.sortedWith(
    compareBy<Task>({ it.done }, { it.sort_order }, { it.due_time == null }, { it.due_time }, { -it.priority }, { it.id }),
)

/** A list whose open tasks can be held and dragged up or down. */
@Composable
fun rememberListDrag(state: LazyListState, prefix: String, open: List<Task>, actions: Actions): ListDrag {
    val drag = remember(state, prefix) { ListDrag(state, prefix) }
    drag.ids = open.map { it.id }
    drag.onEnd = { drag.drop()?.let { actions.reorder(it) } }
    return drag
}

fun LazyListScope.taskItems(
    tasks: List<Task>,
    data: Snapshot,
    h: RowHandlers,
    showDate: Boolean = false,
    showProject: Boolean = true,
    keyPrefix: String = "",
    rowModifier: @Composable (Task) -> Modifier = { Modifier },
) {
    items(tasks, key = { keyPrefix + it.id }) { t ->
        val subs = data.tasks.filter { it.parent_id == t.id }
        Box(rowModifier(t)) {
        TaskRow(
            task = t,
            project = data.projects.find { it.id == t.project_id },
            subtasks = if (subs.isEmpty()) null else subs.count { it.done } to subs.size,
            showDate = showDate,
            showProject = showProject,
            onToggle = { h.toggle(t) },
            onOpen = { h.open(t) },
            onDate = { h.date(t) },
            onDelete = { h.delete(t) },
        )
        }
    }
}

/** Pull down to sync, with a dotted page behind. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(
    status: SyncStatus,
    pending: Int,
    state: LazyListState = rememberLazyListState(),
    overlay: @Composable BoxScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            scope.launch {
                Tudu.syncNow(context)
                Tudu.calendar.refresh()
                refreshing = false
            }
        },
        modifier = Modifier.fillMaxSize().dottedPaper(paper),
    ) {
        val mascot = paper.mascot
        val scene = paper.scene
        val frame = paper.frame
        val side = frame?.let { borderSide(it) } ?: 0.dp
        val corners = when {
            mascot != null -> Modifier.mascotPage(mascot, paper.dark, state)
            scene != null -> Modifier.scenePage(scene, paper.bg, state)
            frame != null -> Modifier.borderPage(frame, state)
            else -> Modifier
        }
        LazyColumn(
            Modifier.fillMaxSize().then(corners), state = state,
            contentPadding = PaddingValues(
                start = 18.dp + side, end = 10.dp + side,
                top = mascot?.top ?: scene?.let { sceneTop() } ?: frame?.let { borderTop(it) } ?: 8.dp,
                bottom = mascot?.bottom ?: scene?.let { SCENE_BOTTOM } ?: frame?.let { borderBottom(it) } ?: 96.dp,
            ),
        ) {
            if (status.offline || status.error != null) {
                item("status") {
                    Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CloudOff, null, tint = paper.muted, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        val waiting = if (pending > 0) " · " + if (pending == 1) tr("1 change waiting") else tr("{n} changes waiting", "n" to pending) else ""
                        Text(
                            if (status.offline) tr("Offline{waiting}", "waiting" to waiting) else status.error ?: "",
                            style = Type.small, color = paper.muted,
                        )
                    }
                }
            }
            content()
        }
        overlay()
    }
}

@Composable
fun TopButtons(left: @Composable () -> Unit = {}, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) { left() }
        ChatButton()
        IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, tr("Settings"), tint = LocalPaper.current.text) }
    }
}

// ---------- Today ----------

private const val PAGES = 20000
private const val CENTER = PAGES / 2

/** Today, with the days before and after a swipe away. */
@Composable
fun TodayScreen(data: Snapshot, status: SyncStatus, actions: Actions, h: RowHandlers, onEvent: (EventEdit) -> Unit, say: (String, () -> Unit) -> Unit, onSettings: () -> Unit) {
    val today = Dates.today()
    val pager = rememberPagerState(initialPage = CENTER) { PAGES }
    val scope = rememberCoroutineScope()
    fun go(d: LocalDate) {
        scope.launch { pager.animateScrollToPage((CENTER + (d.toEpochDay() - today.toEpochDay())).toInt().coerceIn(0, PAGES - 1)) }
    }
    HorizontalPager(state = pager, beyondViewportPageCount = 0, key = { it }) { page ->
        val day = today.plusDays((page - CENTER).toLong())
        DayPage(day, data, status, actions, h, onEvent, say, onSettings, ::go)
    }
}

@Composable
private fun DayPage(
    day: LocalDate,
    data: Snapshot,
    status: SyncStatus,
    actions: Actions,
    h: RowHandlers,
    onEvent: (EventEdit) -> Unit,
    say: (String, () -> Unit) -> Unit,
    onSettings: () -> Unit,
    go: (LocalDate) -> Unit,
) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val today = Dates.today()
    val isToday = day == today
    val cal by Tudu.calendar.state.collectAsState()
    val showEvents by Tudu.prefs.showAppointments.collectAsState()
    val hidden by Tudu.prefs.hiddenCalendars.collectAsState()
    val gathered by io.github.mikamakescode.tudu.data.Gather.list.collectAsState()
    LaunchedEffect(day) { Tudu.calendar.ensure(day) }
    val cleaning by io.github.mikamakescode.tudu.data.Cleaning.plan.collectAsState()
    val kitchen by io.github.mikamakescode.tudu.data.Kitchen.state.collectAsState()
    val family by io.github.mikamakescode.tudu.data.Habits.family.collectAsState()
    val workouts by io.github.mikamakescode.tudu.data.Workouts.state.collectAsState()
    val hiddenTabs by Tudu.prefs.hiddenTabs.collectAsState()
    val evening by Evening.state.collectAsState()
    val now by rememberEveningTime()
    val events = if (showEvents) cal.events.filter { it.calendar_url !in hidden && it.on(day) }.sortedWith(compareBy({ !it.all_day }, { it.startLocal })) else emptyList()
    val top = data.planned
    val overdue = if (isToday) sortTasks(top.filter { !it.done && Dates.parse(it.due_date)?.let { d -> d < today } == true }) else emptyList()
    val todo = sortTasks(top.filter { !it.done && it.due_date == day.toString() })
    val done = top.filter { it.done && (it.due_date == day.toString() || (isToday && it.done_at?.let { d -> Dates.localDateTime(d)?.toLocalDate() == today } == true)) }
        .sortedByDescending { it.done_at }
    val chores = if ("cleaning" in hiddenTabs) 0 else cleaning.minutesOn(day)
    val planned = (overdue + todo).sumOf { it.duration_min ?: 0 } + chores
    val left = overdue.size + todo.size
    val listState = rememberLazyListState()
    val drag = rememberListDrag(listState, "t", todo, actions)

    // Tasks with no date and no project wait at the bottom of today's page.
    val someday = if (isToday) sortTasks(data.inbox.filter { !it.done }) else emptyList()
    val somedayOpen by Tudu.prefs.somedayOpen.collectAsState()
    val somedayDrag = rememberListDrag(listState, "s", someday, actions)

    Page(status, data.outbox.size, state = listState, overlay = { DragOverlay(drag, listState); DragOverlay(somedayDrag, listState) }) {
        item("top") {
            TopButtons(left = {
                PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = tr("Day before")) { go(day.minusDays(1)) }
                PaperButton(tr("Today"), selected = isToday) { go(today) }
                PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = tr("Next day")) { go(day.plusDays(1)) }
                PaperButton(icon = Icons.Outlined.CalendarMonth, contentDescription = tr("Pick a day")) { pickDate(context, day) { go(it) } }
            }, onSettings = onSettings)
        }
        item("head") {
            Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                TitleLine(Dates.dayTitle(day), Dates.monthDay(day))
                Spacer(Modifier.height(4.dp))
                Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (left == 0 && done.isNotEmpty()) tr("All done!") else tr("{left} to go", "left" to left), style = Type.handSmall, color = paper.pen)
                    Dates.duration(planned.takeIf { it > 0 })?.let {
                        Text(" · " + tr("{planned} planned", "planned" to it), style = Type.handSmall, color = paper.muted)
                    }
                    Spacer(Modifier.width(12.dp))
                    val total = left + done.size
                    LinearProgressIndicator(
                        progress = { if (total == 0) 0f else done.size.toFloat() / total },
                        modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = paper.hl, trackColor = paper.border, drawStopIndicator = {},
                    )
                }
            }
        }
        if (isToday) item("helper") { DayHelperPart(actions, say) }
        if (day >= Evening.day() && planned > evening.full_day_min) item("much") { TooMuch(planned, evening.full_day_min, chores > 0) }
        if (isToday && Evening.late(evening, now)) item("evening") { EveningCard(data, evening, now) }
        val gatherings = gathered.filter { it.isOn(day) }
        if (gatherings.isNotEmpty()) item("gatherings") { GatheringFlags(gatherings) }
        projectFlags(data, day, "pf")
        val timing = if (isToday) data.tasks.firstOrNull { it.timer_started_at != null && !it.done } else null
        if (timing != null) item("timer") { TimerBar(timing, actions) { h.open(timing) } }
        if (events.isNotEmpty()) {
            item("ev-head") { SectionHead(tr("Appointments")) }
            eventItems(events, day, "e") { onEvent(EventEdit.Existing(it)) }
        }
        item("add") { TaskQuickAdd(if (isToday) tr("Write a task for today") else tr("Write a task for {n}", "n" to Dates.dayName(day))) { t, picked -> actions.quickAdd(t, date = day, picked = picked) } }
        if (overdue.isNotEmpty()) {
            item("overdue-head") { SectionHead(tr("Overdue")) }
            taskItems(overdue, data, h, showDate = true, keyPrefix = "o")
        }
        if (overdue.isNotEmpty() && todo.isNotEmpty()) item("today-head") { SectionHead(if (isToday) tr("Today") else Dates.dayTitle(day)) }
        taskItems(todo, data, h, keyPrefix = "t", rowModifier = { Modifier.draggableTask(drag, it, "t${it.id}") })
        if ("kitchen" !in hiddenTabs) dinnerItems(kitchen, day)
        if ("cleaning" !in hiddenTabs) choreItems(cleaning, day)
        if ("goals" !in hiddenTabs) habitItems(family, day)
        if ("workouts" !in hiddenTabs) workoutItems(workouts, day)
        if (done.isNotEmpty()) {
            item("done-head") { SectionHead(tr("Done")) }
            taskItems(done, data, h, keyPrefix = "d")
        }
        if (isToday) {
            item("someday-head") {
                Row(
                    Modifier.padding(top = 18.dp).fillMaxWidth()
                        .clickable(onClickLabel = if (somedayOpen) tr("Fold") else tr("Unfold")) { Tudu.prefs.setSomedayOpen(!somedayOpen) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (somedayOpen) Icons.Outlined.KeyboardArrowDown else Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        null, tint = paper.muted, modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (someday.isEmpty()) tr("Someday") else tr("Someday · {someday}", "someday" to someday.size), style = Type.hand, color = paper.muted)
                }
            }
            if (somedayOpen) {
                item("someday-add") { TaskQuickAdd(tr("Write something down for later"), askDate = true) { t, picked -> actions.quickAdd(t, picked = picked) } }
                taskItems(someday, data, h, keyPrefix = "s", rowModifier = { Modifier.draggableTask(somedayDrag, it, "s${it.id}") })
            }
        }
        item("lines") { RuledLines(if (left + done.size + someday.size < 6) 4 else 1) }
    }
}

/** The running timer: what, how long (counting down the planned time, then up), and Stop. */
@Composable
fun TimerBar(t: Task, actions: Actions, onOpen: () -> Unit) {
    val paper = LocalPaper.current
    var now by remember { mutableStateOf(java.time.Instant.now()) }
    LaunchedEffect(t.timer_started_at) {
        while (true) {
            now = java.time.Instant.now()
            kotlinx.coroutines.delay(1000)
        }
    }
    val spent = t.spentSec(now)
    val planned = (t.duration_min ?: 0) * 60L
    val over = planned > 0 && spent > planned
    Row(
        Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(paper.surface)
            .border(1.dp, if (over) paper.pen else paper.borderStrong, RoundedCornerShape(10.dp))
            .clickable(onClick = onOpen)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Timer, null, tint = paper.pen, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            EmojiText(t.title, style = Type.label, color = paper.text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(
                when {
                    planned == 0L -> clock(spent)
                    over -> tr("+{time} over", "time" to clock(spent - planned))
                    else -> tr("{left} left", "left" to clock(planned - spent))
                },
                style = Type.handSmall, color = paper.pen,
            )
        }
        PaperButton(tr("Stop"), icon = Icons.Outlined.Stop) { actions.timer(t.id, false) }
    }
}

// ---------- Week ----------

@Composable
fun WeekScreen(data: Snapshot, status: SyncStatus, actions: Actions, h: RowHandlers, onEvent: (EventEdit) -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val today = Dates.today()
    var startText by rememberSaveable { mutableStateOf(Dates.weekStart(today).toString()) }
    val start = LocalDate.parse(startText)
    val end = start.plusDays(6)
    val top = data.planned
    val cal by Tudu.calendar.state.collectAsState()
    val showEvents by Tudu.prefs.showAppointments.collectAsState()
    val hidden by Tudu.prefs.hiddenCalendars.collectAsState()
    LaunchedEffect(startText) { Tudu.calendar.ensure(start) }
    val listState = rememberLazyListState()
    val drag = remember(listState) { WeekDrag(listState) }
    drag.onEnd = {
        val t = drag.task
        drag.drop(data.planned)?.let { (day, order) ->
            if (t != null) {
                val moved = if (t.due_date != day?.toString()) fields("due_date" to day) else emptyMap()
                actions.reorder(order, t.id, moved)
            }
        }
    }
    Page(status, data.outbox.size, state = listState, overlay = { DragOverlay(drag, listState) }) {
        item("top") {
            TopButtons(left = {
                PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = tr("Week before")) { startText = start.minusWeeks(1).toString() }
                PaperButton(tr("This week"), selected = start == Dates.weekStart(today)) { startText = Dates.weekStart(today).toString() }
                PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = tr("Next week")) { startText = start.plusWeeks(1).toString() }
            }, onSettings = onSettings)
        }
        item("head") {
            Box(Modifier.padding(top = 8.dp)) {
                TitleLine(tr("Week"), "${Dates.shortMonthDay(start)} – ${Dates.shortMonthDay(end)}")
            }
        }
        for (i in 0..6) {
            val d = start.plusDays(i.toLong())
            val list = sortTasks(top.filter { it.due_date == d.toString() })
            item("day$d") {
                Row(Modifier.padding(top = 22.dp, bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
                    val isToday = d == today
                    Text(
                        "${Dates.shortDay(d)} ${d.dayOfMonth}",
                        style = Type.heading,
                        color = paper.text,
                        modifier = if (isToday) Modifier.background(paper.hlSoft, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp) else Modifier,
                    )
                    Spacer(Modifier.width(10.dp))
                    val mins = list.filter { !it.done }.sumOf { it.duration_min ?: 0 }
                    Text(
                        listOfNotNull(if (isToday) tr("today") else null, Dates.duration(mins.takeIf { it > 0 })).joinToString(" · "),
                        style = Type.handSmall, color = paper.pen,
                    )
                }
            }
            projectFlags(data, d, "pf$d")
            if (showEvents) {
                val evs = cal.events.filter { it.calendar_url !in hidden && it.on(d) }.sortedWith(compareBy({ !it.all_day }, { it.startLocal }))
                eventItems(evs, d, "we$d") { onEvent(EventEdit.Existing(it)) }
            }
            taskItems(list, data, h, keyPrefix = "w$d", rowModifier = { Modifier.draggableTask(drag, it, "w$d${it.id}") })
            item("add$d") { TaskQuickAdd(tr("Add to {title}", "title" to Dates.dayName(d))) { t, picked -> actions.quickAdd(t, date = d, picked = picked) } }
        }
        val undated = sortTasks(top.filter { !it.done && it.due_date == null })
        if (undated.isNotEmpty() || drag.active) {
            item("nodate") { SectionHead(tr("No date — hold and drag a task onto a day")) }
            taskItems(undated, data, h, keyPrefix = "n", rowModifier = { Modifier.draggableTask(drag, it, "n${it.id}") })
        }
    }
}

// ---------- Projects ----------

val PROJECT_COLORS = listOf("#6366f1", "#3b7fc4", "#2e9e6a", "#d08a12", "#c0392b", "#b0553a", "#8e5cc4", "#7d7766")

@Composable
fun ProjectsScreen(data: Snapshot, status: SyncStatus, actions: Actions, onOpen: (Project) -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    var showArchived by rememberSaveable { mutableStateOf(false) }
    // Plant care has its own tab.
    val list = data.projects.filter { (showArchived || !it.archived) && it.kind.isEmpty() }.sortedBy { it.name.lowercase() }
    Page(status, data.outbox.size) {
        item("top") { TopButtons(left = { Highlighted(tr("Projects")) }, onSettings = onSettings) }
        item("add") { QuickAdd(tr("New project")) { actions.addProject(it.trim(), PROJECT_COLORS[data.projects.size % PROJECT_COLORS.size]) } }
        items(list, key = { "p" + it.id }) { p ->
            val tasks = data.tasks.filter { it.project_id == p.id && it.parent_id == null }
            val done = tasks.count { it.done }
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(p) }.padding(vertical = 14.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) { ProjectMark(p) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    EmojiText(p.name + if (p.archived) " " + tr("(archived)") else "", style = Type.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = paper.text)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { if (tasks.isEmpty()) 0f else done.toFloat() / tasks.size },
                        modifier = Modifier.fillMaxWidth(0.6f).height(5.dp).clip(RoundedCornerShape(3.dp)),
                        color = parseColor(p.color), trackColor = paper.border, drawStopIndicator = {},
                    )
                }
                Text(tr("{left} to go", "left" to tasks.size - done), style = Type.handSmall, color = paper.muted)
            }
        }
        if (data.projects.any { it.archived }) {
            item("arch") {
                Text(
                    if (showArchived) tr("Hide archived") else tr("Show archived"),
                    style = Type.handSmall, color = paper.muted,
                    modifier = Modifier.clickable { showArchived = !showArchived }.padding(12.dp),
                )
            }
        }
    }
}

@Composable
fun ProjectScreen(project: Project, data: Snapshot, status: SyncStatus, actions: Actions, h: RowHandlers, onBack: () -> Unit, onEdit: () -> Unit) {
    val paper = LocalPaper.current
    val tasks = data.tasks.filter { it.project_id == project.id && it.parent_id == null }
    // Dragged order first; tasks never dragged by date.
    val open = sortTasks(tasks.filter { !it.done }).sortedWith(compareBy({ it.sort_order }, { it.due_date ?: "9999" }))
    val done = tasks.filter { it.done }.sortedByDescending { it.done_at }
    var menu by remember { mutableStateOf(false) }
    val extras = rememberProjectExtras(project, data, actions)
    val listState = rememberLazyListState()
    val drag = rememberListDrag(listState, "o", open, actions)
    Page(status, data.outbox.size, state = listState, overlay = { DragOverlay(drag, listState) }) {
        item("top") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = onBack)
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, tr("More"), tint = paper.text) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(tr("Rename, emoji or colour")) }, onClick = { menu = false; onEdit() })
                        HorizontalDivider()
                        Text(tr("Tasks show in"), style = Type.small, color = paper.muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                        for ((value, label) in listOf("dated" to tr("Today, Week & Calendar"), "everywhere" to tr("Someday too (undated ones)"), "project" to tr("Only this project"))) {
                            DropdownMenuItem(
                                text = { Text(label) },
                                leadingIcon = { if (project.show_tasks == value) Icon(Icons.Outlined.Check, null, tint = paper.text) else Spacer(Modifier.size(24.dp)) },
                                onClick = { menu = false; actions.showProjectTasks(project.id, value) },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text(if (project.archived) tr("Bring back") else tr("Archive")) }, onClick = { menu = false; actions.archiveProject(project.id, !project.archived) })
                        DropdownMenuItem(text = { Text(tr("Delete project"), color = paper.danger) }, onClick = { menu = false; actions.deleteProject(project.id); onBack() })
                    }
                }
            }
        }
        item("head") {
            Column(Modifier.padding(top = 8.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (project.icon.isNotEmpty()) {
                        EmojiIcon(project.icon, Type.title.fontSize * 0.75f, Modifier.clickable(onClick = onEdit).padding(end = 10.dp), Type.title)
                    }
                    Highlighted(project.name, Type.title.copy(fontSize = Type.title.fontSize * 0.85f))
                }
                Spacer(Modifier.height(6.dp))
                Text(tr("{open} to go · {done} done", "open" to open.size, "done" to done.size), style = Type.hand, color = paper.pen)
                ProjectDate(project, actions)
            }
        }
        item("add") { TaskQuickAdd(tr("Add to {title}", "title" to project.name), askDate = true) { t, picked -> actions.quickAdd(t, projectId = project.id, picked = picked) } }
        taskItems(open, data, h, showDate = true, showProject = false, keyPrefix = "o", rowModifier = { Modifier.draggableTask(drag, it, "o${it.id}") })
        if (done.isNotEmpty()) {
            item("done") { SectionHead(tr("Done")) }
            taskItems(done, data, h, showProject = false, keyPrefix = "d")
        }
        projectExtras(extras)
        item("lines") { RuledLines(2) }
    }
}

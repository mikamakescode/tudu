package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.DONE
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.PLANNED
import io.github.mikamakescode.tudu.data.Routine
import io.github.mikamakescode.tudu.data.SKIPPED
import io.github.mikamakescode.tudu.data.STARTED
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.WorkoutKind
import io.github.mikamakescode.tudu.data.WorkoutPlace
import io.github.mikamakescode.tudu.data.WorkoutProgress
import io.github.mikamakescode.tudu.data.WorkoutState
import io.github.mikamakescode.tudu.data.Workouts
import java.time.LocalDate
import io.github.mikamakescode.tudu.tr

/** Opens a page of the Workouts tab (see [WorkoutPages]); null is its front page. */
val LocalOpenWorkout = compositionLocalOf<(String?) -> Unit> { {} }

private const val ROUTINE = "routine:"
private const val SUGGEST = "suggest"

/** The Workouts tab: its front page, a workout by its uid, "routine:5" (0 is a new one) or "suggest". */
@Composable
fun WorkoutPages(page: String?, status: SyncStatus, pending: Int, onOpen: (String?) -> Unit, onSettings: () -> Unit) {
    val back = { onOpen(null) }
    when {
        page == null -> WorkoutsScreen(status, pending, onOpen, onSettings)
        page == SUGGEST -> SuggestScreen(status, pending, back)
        page.startsWith(ROUTINE) -> RoutineScreen(page.removePrefix(ROUTINE).toLong(), status, pending, back)
        else -> WorkoutScreen(page, status, pending, back)
    }
}

@Composable
internal fun WorkoutCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier.fillMaxWidth().padding(end = 8.dp, bottom = 10.dp).clip(shape).background(paper.surface).border(BorderStroke(1.dp, paper.border), shape).padding(14.dp),
        content = content,
    )
}

// ---------- Today ----------

/** The workouts on a day, and on today's page the ones missed in the last days. */
@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.workoutItems(state: WorkoutState, day: LocalDate) {
    val today = Dates.today()
    val list = state.on(day).filter { it.status != SKIPPED }
    val missed = if (day == today) state.missed else emptyList()
    if (list.isEmpty() && missed.isEmpty()) return
    item("workouts-head") {
        val open = LocalOpenWorkout.current
        SectionHead(tr("Workouts") + if (list.isEmpty()) "" else " · " + tr("{done} of {count}", "done" to list.count { it.status == DONE }, "count" to list.size), Modifier.clickable { open(null) })
    }
    val (done, open) = list.partition { it.status == DONE }
    fun rows(rows: List<WorkoutPlace>, key: String) = items(rows, key = { key + it.uid }) { p ->
        val context = LocalContext.current
        val routine = state.routine(p.routine_id)
        val about = if (p.status == DONE) state.workouts.find { it.uid == p.uid }?.doneText.orEmpty() else routine?.about.orEmpty()
        PlaceRow(p, about) {
            // Without sets to fill in, it can be ticked off right here.
            if (p.status == PLANNED && day <= today && routine?.exercises.isNullOrEmpty()) PaperButton(tr("✓ Done")) {
                Workouts.open(p.uid)?.let { Tudu.writeWorkout(context, it.finished(today)) }
            }
            val open = LocalOpenWorkout.current
            if (p.status == DONE) Text(tr("✓ Done"), style = Type.label, color = LocalPaper.current.text)
            else PaperButton(if (p.status == STARTED) tr("Continue") else tr("Open"), selected = true) { open(p.uid) }
        }
    }
    rows(open, "w")
    items(missed, key = { "wm${it.uid}" }) { MissedRow(it) }
    rows(done, "w-done-")
}

/** A workout with its buttons, which move to a line of their own when there's no room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaceRow(p: WorkoutPlace, about: String, buttons: @Composable () -> Unit) {
    val paper = LocalPaper.current
    val open = LocalOpenWorkout.current
    Column(Modifier.fillMaxWidth()) {
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).heightIn(min = 44.dp).clickable { open(p.uid) }, verticalAlignment = Alignment.CenterVertically) {
                EmojiIcon(p.shownIcon, 19.sp)
                Spacer(Modifier.width(8.dp))
                Column {
                    EmojiText(p.name, style = Type.body, color = if (p.status == DONE) paper.muted else paper.text)
                    if (about.isNotEmpty()) Text(about, style = Type.small, color = paper.muted)
                }
            }
            buttons()
        }
        HorizontalDivider(color = paper.rule)
    }
}

@Composable
private fun MissedRow(p: WorkoutPlace, withDate: Boolean = false) {
    val context = LocalContext.current
    val today = Dates.today()
    fun move(day: LocalDate) = Workouts.moved(p.uid, day)?.let { Tudu.writeWorkout(context, it) }
    PlaceRow(p, tr("from {n}", "n" to Dates.parse(p.day)?.let(Dates::dayName).orEmpty())) {
        PaperButton(tr("Skip")) { Workouts.skipped(p.uid)?.let { Tudu.writeWorkout(context, it) } }
        if (withDate) PaperButton(tr("Move…")) { pickDate(context, today) { move(it) } }
        PaperButton(tr("Do today"), selected = withDate) { move(today) }
    }
}

// ---------- The front page ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkoutsScreen(status: SyncStatus, pending: Int, onOpen: (String?) -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val state by Workouts.state.collectAsState()
    val unsent by Workouts.unsent.collectAsState()
    val today = Dates.today()
    /** Weeks from this one; the plan reaches three whole weeks either way. */
    var week by rememberSaveable { mutableIntStateOf(0) }
    var logging by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<WorkoutProgress?>(null) }
    // Offline, what is kept on the phone will do.
    LaunchedEffect(Unit) { Workouts.sync(Tudu.api)?.let { if (state == WorkoutState()) error = it } }
    LaunchedEffect(state, unsent.isEmpty()) {
        if (unsent.isEmpty()) runCatching { progress = Tudu.api.workoutProgress() }
    }

    Page(status, pending) {
        item("top") { TopButtons(left = { Highlighted(tr("Workouts"), Type.heading) }, onSettings = onSettings) }
        error?.let { item("error") { Text(it, style = Type.small, color = paper.danger) } }
        if (state.missed.isNotEmpty()) item("missed") {
            Column(Modifier.padding(top = 8.dp)) { state.missed.forEach { MissedRow(it, withDate = true) } }
        }
        if (state.plan.isNotEmpty()) {
            val monday = Dates.weekStart(today).plusWeeks(week.toLong())
            item("week-head") {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp, end = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when (week) { 0 -> tr("This week"); 1 -> tr("Next week"); -1 -> tr("Last week"); else -> tr("Week of {monday}", "monday" to Dates.shortMonthDay(monday)) },
                        Modifier.weight(1f).clickable { week = 0 }, style = Type.hand, color = paper.muted,
                    )
                    if (week > -3) PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = tr("Week before")) { week-- }
                    Spacer(Modifier.width(8.dp))
                    if (week < 3) PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = tr("Next week")) { week++ }
                }
            }
            item("week") { WeekPlan(state, monday, today, onOpen) }
        }
        item("routines-head") { SectionHead(tr("Routines")) }
        if (state.routines.isEmpty()) item("none") {
            Text(
                tr("No routines yet. A routine is something you do again and again, such as “Strength A” or “Run”. The Rebounder one comes with an easy first session."),
                style = Type.small, color = paper.muted, modifier = Modifier.padding(end = 8.dp, bottom = 8.dp),
            )
        }
        items(state.routines, key = { "r${it.id}" }) { r ->
            WorkoutCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable(onClickLabel = tr("Change this routine")) { onOpen("$ROUTINE${r.id}") }, verticalAlignment = Alignment.CenterVertically) {
                        EmojiIcon(r.shownIcon, 24.sp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            EmojiText(r.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                            Text(listOf(r.daysText, r.about).filter { it.isNotEmpty() }.joinToString(" · "), style = Type.small, color = paper.muted)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    PaperButton(tr("Do now")) { onOpen(Workouts.extra(r)) }
                }
            }
        }
        item("buttons") {
            FlowRow(Modifier.padding(end = 8.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton(tr("+ Routine"), selected = true) { onOpen("${ROUTINE}0") }
                PaperButton(tr("Suggest a plan")) { onOpen(SUGGEST) }
                PaperButton(tr("Something extra"), selected = logging) { logging = !logging }
                if (logging) WorkoutKind.entries.forEach { k -> PaperButton("${k.icon} ${k.label}") { onOpen(Workouts.extra(null, k)) } }
            }
        }
        progress?.let { workoutProgress(it) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekPlan(state: WorkoutState, monday: LocalDate, today: LocalDate, onOpen: (String) -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().padding(end = 8.dp).clip(shape).background(paper.surface).border(BorderStroke(1.dp, paper.border), shape)) {
        for (n in 0L..6L) {
            val day = monday.plusDays(n)
            if (n > 0) HorizontalDivider(color = paper.rule)
            Row(
                Modifier.fillMaxWidth().background(if (day == today) paper.hlSoft else Color.Transparent).heightIn(min = 46.dp).padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${Dates.shortDay(day)} ${day.dayOfMonth}", Modifier.width(66.dp), style = Type.label, color = paper.text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.on(day).forEach { p ->
                        val done = p.status == DONE
                        val chip = RoundedCornerShape(8.dp)
                        Row(
                            Modifier.heightIn(min = 38.dp).clip(chip).background(if (done) paper.text else paper.surface)
                                .border(BorderStroke(1.dp, if (done) paper.text else paper.borderStrong), chip)
                                .clickable { onOpen(p.uid) }.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EmojiIcon(p.shownIcon, 15.sp)
                            Spacer(Modifier.width(6.dp))
                            EmojiText(
                                p.name + if (done) " ✓" else "",
                                style = Type.small.copy(textDecoration = if (p.status == SKIPPED) TextDecoration.LineThrough else null),
                                color = if (done) paper.bg else if (p.status == SKIPPED) paper.muted else paper.text,
                            )
                        }
                    }
                }
            }
        }
    }
}

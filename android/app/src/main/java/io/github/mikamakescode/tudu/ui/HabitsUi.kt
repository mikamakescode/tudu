package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.FLOOR
import io.github.mikamakescode.tudu.data.Family
import io.github.mikamakescode.tudu.data.Habit
import io.github.mikamakescode.tudu.data.HabitStats
import io.github.mikamakescode.tudu.data.Habits
import io.github.mikamakescode.tudu.data.Person
import io.github.mikamakescode.tudu.data.Reward
import io.github.mikamakescode.tudu.data.Sittings
import io.github.mikamakescode.tudu.data.StarLine
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.TARGET
import io.github.mikamakescode.tudu.data.Trophy
import io.github.mikamakescode.tudu.data.WEEKDAYS
import io.github.mikamakescode.tudu.reminders.Reminders
import io.github.mikamakescode.tudu.reminders.SitNotice
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import io.github.mikamakescode.tudu.tr

/** Opens the Habits page, with this habit unfolded (0 = none). */
val LocalOpenHabit = compositionLocalOf<(Long) -> Unit> { {} }

private val SHELF = Color(0xFF8A5A33)

/** The two halves of the Goals tab, in place of its heading. */
@Composable
fun GoalSwitch(habits: Boolean, onSwitch: () -> Unit) {
    PaperButton(tr("Goals"), selected = !habits) { if (habits) onSwitch() }
    PaperButton(tr("Habits"), selected = habits) { if (!habits) onSwitch() }
}

/** The two ways to tick a habit on a day: the target, or the bad-day floor. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitTicks(h: Habit, day: LocalDate, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val level = h.level(day)
    fun set(to: String) = Tudu.tickHabit(context, h.id, day, if (level == to) null else to)
    val sitting by Sittings.now.collectAsState()
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (day == Dates.today()) sitting.let { s ->
            if (s?.habit == h.id) {
                val left = sitClock(s.left(sitNow(s)))
                StartButton((if (s.pausedAt != null) "⏸ " else "▶ ") + left, tr("{title}: back to the timer", "title" to h.title)) { Sittings.open.value = h.id }
            }
            // One at a time: with another one running there is no Start here.
            else if (s == null && h.minutes > 0 && level == null && !h.paused) StartButton("▶ " + tr("Start"), tr("Start {title}", "title" to h.title)) {
                SitNotice.begin(context, h)
                Sittings.open.value = h.id
            }
        }
        Tick(h.target.ifEmpty { tr("Done") }, level == TARGET, dashed = false, "${h.title}: ${h.target.ifEmpty { tr("done") }}") { set(TARGET) }
        if (h.floor.isNotEmpty()) Tick(h.floor, level == FLOOR, dashed = true, tr("{title}, bad day: {floor}", "title" to h.title, "floor" to h.floor)) { set(FLOOR) }
    }
}

@Composable
private fun StartButton(text: String, about: String, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Row(
        Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(paper.hl).border(1.5.dp, paper.onHl, RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = about }.padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { Text(text, style = Type.label, color = paper.onHl) }
}

@Composable
private fun Tick(text: String, on: Boolean, dashed: Boolean, about: String, onClick: () -> Unit) {
    val paper = LocalPaper.current
    val edge = if (dashed) paper.borderStrong else paper.text
    Row(
        Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp))
            .background(if (on) paper.text else Color.Transparent)
            .drawBehind {
                if (!on) drawRoundRect(
                    edge, cornerRadius = CornerRadius(20.dp.toPx()),
                    style = Stroke(2.5.dp.toPx(), pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) else null),
                )
            }
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { contentDescription = about; selected = on }
            .padding(start = 10.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("✓", style = Type.label, color = if (on) paper.bg else paper.text.copy(alpha = 0.25f))
        Spacer(Modifier.width(6.dp))
        EmojiText(text, style = Type.small, color = if (on) paper.bg else paper.text)
    }
}

// ---------- Today ----------

/** The habits that belong on a day, for everyone in the family. */
fun LazyListScope.habitItems(family: Family, day: LocalDate) {
    val today = Dates.today()
    // Days to come can't be ticked yet, and ticks from long ago aren't kept at hand.
    if (day > today || day <= today.minusDays(90)) return
    val groups = family.people.map { p -> p to family.habits.filter { it.person_id == p.id && it.isOn(day) } }.filter { it.second.isNotEmpty() }
    if (groups.isEmpty()) return
    val all = groups.flatMap { it.second }
    item("habits-head") {
        val open = LocalOpenHabit.current
        SectionHead(tr("Habits · {done} of {all}", "done" to all.count { it.level(day) != null }, "all" to all.size), Modifier.clickable { open(0) })
    }
    groups.forEach { (person, list) ->
        // Just your own habits need no name above them.
        if (family.people.size > 1) item("hp${person.id}") {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (person.icon.isNotEmpty()) { EmojiIcon(person.icon, 16.sp); Spacer(Modifier.width(6.dp)) }
                EmojiText(person.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = LocalPaper.current.text)
                Spacer(Modifier.width(8.dp))
                EmojiText("⭐ ${person.stars}", style = Type.small, color = LocalPaper.current.muted)
            }
        }
        items(list.sortedBy { it.level(day) != null }, key = { tickKey("hh", it.id, it.level(day) != null) }) { h ->
            val paper = LocalPaper.current
            val open = LocalOpenHabit.current
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().clickable { open(h.id) }.padding(top = 8.dp, end = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    EmojiIcon(h.icon.ifEmpty { "🌱" }, 17.sp)
                    Spacer(Modifier.width(8.dp))
                    EmojiText(h.title, Modifier.weight(1f), style = Type.body, color = paper.text)
                    Spacer(Modifier.width(8.dp))
                    Text(h.rateText, style = Type.small, color = paper.muted)
                }
                HabitTicks(h, day, Modifier.padding(start = 30.dp, bottom = 10.dp, end = 8.dp))
                HorizontalDivider(color = paper.rule)
            }
        }
    }
}

// ---------- The Habits page ----------

@Composable
fun HabitsScreen(openHabit: Long, status: SyncStatus, pending: Int, onGoals: () -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    val family by Habits.family.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var shown by rememberSaveable(openHabit) { mutableStateOf(openHabit) }
    // What is being added or changed: (person, the thing itself or null for a new one).
    var habitEdit by remember { mutableStateOf<Pair<Person, Habit?>?>(null) }
    var rewardEdit by remember { mutableStateOf<Pair<Person, Reward?>?>(null) }
    var personEdit by remember { mutableStateOf<Pair<Person?, Unit>?>(null) }
    var jar by remember { mutableStateOf<Long?>(null) }
    // Offline, the habits kept on the phone will do.
    LaunchedEffect(Unit) { Habits.sync(Tudu.api)?.let { if (family.people.isEmpty()) error = it } }

    fun claim(r: Reward) {
        scope.launch { error = Habits.change(Tudu.api) { Tudu.api.claimReward(r.id) } }
    }

    val state = rememberLazyListState()
    // Coming from Today: bring that habit's person into view.
    LaunchedEffect(openHabit, family.people.isNotEmpty()) {
        val i = family.people.indexOfFirst { it.id == family.habits.find { h -> h.id == openHabit }?.person_id }
        if (i > 0) state.scrollToItem(i + 2)
    }

    Page(status, pending, state = state) {
        item("top") { TopButtons(left = { GoalSwitch(habits = true, onGoals) }, onSettings = onSettings) }
        item("head") {
            Column {
                Text(tr("Small things, often. A missed day takes a little away, never everything."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(bottom = 6.dp)) }
            }
        }
        items(family.people, key = { it.id }) { p ->
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 14.dp).clip(shape).background(paper.surface)
                    .border(BorderStroke(1.dp, paper.border), shape).padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable(onClickLabel = tr("Change name or icon")) { personEdit = p to Unit }, verticalAlignment = Alignment.CenterVertically) {
                        EmojiIcon(p.icon.ifEmpty { "🙂" }, 24.sp)
                        Spacer(Modifier.width(10.dp))
                        EmojiText(p.name, style = Type.title.copy(fontSize = 21.sp, lineHeight = 26.sp), color = paper.text)
                    }
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(GOLD_LIGHT.copy(alpha = 0.28f)).border(1.dp, GOLD, RoundedCornerShape(50))
                            .clickable(onClickLabel = tr("What went in and out of the jar")) { jar = p.id }.padding(horizontal = 14.dp, vertical = 8.dp),
                    ) { EmojiText("⭐ ${p.stars}", style = Type.label, color = paper.text) }
                }
                family.habits.filter { it.person_id == p.id }.sortedBy { it.level(Dates.today()) != null }.forEach { h ->
                    HabitCard(h, shown == h.id, onToggle = { shown = if (shown == h.id) 0 else h.id }, onEdit = { habitEdit = p to h }) { error = it }
                }
                TextButton(onClick = { habitEdit = p to null }) { Text(tr("+ Habit"), color = paper.text) }

                val rewards = family.rewards.filter { it.person_id == p.id }
                if (rewards.isNotEmpty()) Text(tr("Rewards"), style = Type.label, color = paper.muted, modifier = Modifier.padding(top = 6.dp))
                rewards.forEach { r ->
                    val left = r.price - p.stars
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clickable(onClickLabel = tr("Change this reward")) { rewardEdit = p to r }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            EmojiIcon(r.icon.ifEmpty { "🎁" }, 18.sp)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                EmojiText(r.title, style = Type.body, color = paper.text)
                                EmojiText("⭐ ${r.price}" + if (r.trophy.isNotEmpty()) " · " + tr("trophy “{trophy}”", "trophy" to r.trophy) else "", style = Type.small, color = paper.muted)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        if (left <= 0) PaperButton(tr("Use {price} stars", "price" to r.price), selected = true) { claim(r) }
                        else Text(tr("{left} to go", "left" to left), style = Type.small, color = paper.muted)
                    }
                }
                TextButton(onClick = { rewardEdit = p to null }) { Text(tr("+ Reward"), color = paper.text) }
                TrophyShelf(family.trophies.filter { it.person_id == p.id })
            }
        }
        item("someone") {
            Column {
                PaperButton(tr("+ Someone in the family")) { personEdit = null to Unit }
                Text(tr("They don't need an account. Only you see this page."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }

    habitEdit?.let { (p, h) -> HabitDialog(p, h) { habitEdit = null } }
    rewardEdit?.let { (p, r) -> RewardDialog(p, r) { rewardEdit = null } }
    personEdit?.let { (p, _) -> PersonDialog(p) { personEdit = null } }
    family.people.find { it.id == jar }?.let { p -> JarDialog(p) { jar = null } }
}

@Composable
private fun HabitCard(h: Habit, open: Boolean, onToggle: () -> Unit, onEdit: () -> Unit, onError: (String?) -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    val today = Dates.today()
    var stats by remember { mutableStateOf<HabitStats?>(null) }
    var picked by remember { mutableStateOf<LocalDate?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val unsent by Habits.unsent.collectAsState()
    // Look again once a tick has reached the server.
    LaunchedEffect(open, h, unsent.isEmpty()) {
        if (open && unsent.isEmpty()) runCatching { stats = Tudu.api.habitStats(h.id) }
    }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (open) tr("Fold") else tr("Unfold"), onClick = onToggle), verticalAlignment = Alignment.CenterVertically) {
            EmojiIcon(h.icon.ifEmpty { "🌱" }, 22.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                EmojiText(h.title, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                Text(if (h.paused) tr("Taking a break") else h.whenText + (Dates.time(h.remind_at.ifEmpty { null })?.let { " · ⏰ $it" } ?: ""), style = Type.small, color = paper.muted)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.width(104.dp), horizontalAlignment = Alignment.End) {
                Text(h.rateText, style = Type.small.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                GoalBar(h.rate.part, Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }
        if (!h.paused && h.isOn(today)) HabitTicks(h, today, Modifier.padding(start = 36.dp, top = 8.dp))

        if (open) {
            Column(Modifier.padding(top = 12.dp)) {
                HabitDays(h, today, picked) { picked = if (picked == it) null else it }
                val day = picked
                if (day != null) {
                    Text(Dates.monthDay(day), style = Type.small, color = paper.text, modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
                    HabitTicks(h, day)
                } else {
                    Text(
                        tr("Forgot one? Tap the day.") + if (h.floor.isNotEmpty()) " " + tr("Lighter days are the bad-day ones; they count just as much.") else "",
                        style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 8.dp),
                    )
                }
                stats?.let { s -> Statistics(h, s) }
                Row {
                    TextButton(onClick = onEdit) { Text(tr("Change"), color = paper.text) }
                    TextButton(onClick = {
                        scope.launch { onError(Habits.change(Tudu.api) { Tudu.api.saveInFamily("habits", h.id, body("paused" to !h.paused)) }) }
                    }) { Text(if (h.paused) tr("Start again") else tr("Take a break"), color = paper.text) }
                    TextButton(onClick = { deleting = true }) { Text(tr("Delete…"), color = paper.danger) }
                }
            }
        }
        HorizontalDivider(Modifier.padding(top = 10.dp), color = paper.rule)
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { EmojiText(tr("Delete “{h}”?", "h" to h.title)) },
        text = { Text(tr("Its days are deleted too. The stars stay in the jar. This can't be undone.")) },
        confirmButton = {
            TextButton(onClick = {
                deleting = false
                // Not the card's own scope: the card goes away with the habit.
                Tudu.scope.launch { onError(Habits.change(Tudu.api) { Tudu.api.deleteInFamily("habits", h.id) }) }
            }) { Text(tr("Delete"), color = paper.danger) }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(tr("Cancel")) } },
    )
}

/** The last five weeks, Monday to Sunday: gold for the target, light gold for the bad-day floor. */
@Composable
private fun HabitDays(h: Habit, today: LocalDate, picked: LocalDate?, onPick: (LocalDate) -> Unit) {
    val paper = LocalPaper.current
    val first = today.minusDays(today.dayOfWeek.value - 1L).minusWeeks(4)
    Row(Modifier.fillMaxWidth()) {
        WEEKDAYS.forEach { Text(it.take(1), Modifier.weight(1f), style = Type.small.copy(textAlign = TextAlign.Center), color = paper.muted) }
    }
    for (week in 0L..4L) Row(Modifier.fillMaxWidth()) {
        for (d in 0L..6L) {
            val day = first.plusDays(week * 7 + d)
            val level = h.level(day)
            val shape = RoundedCornerShape(8.dp)
            val about = "${Dates.monthDay(day)}: " + when {
                level == TARGET -> h.target.ifEmpty { tr("done") }
                level == FLOOR -> tr("{floor} (bad day)", "floor" to h.floor.ifEmpty { tr("done") })
                day > today -> tr("to come")
                h.isOn(day) -> tr("not done")
                else -> tr("not planned")
            }
            Box(
                Modifier.weight(1f).padding(2.dp).height(38.dp).clip(shape)
                    .background(when (level) { TARGET -> GOLD; FLOOR -> GOLD_LIGHT.copy(alpha = 0.38f); else -> Color.Transparent })
                    .border(
                        if (day == picked) BorderStroke(2.dp, paper.text)
                        else BorderStroke(1.dp, if (level != null) GOLD else if (h.isOn(day) && day <= today) paper.borderStrong else Color.Transparent),
                        shape,
                    )
                    .clickable(enabled = day <= today) { onPick(day) }
                    .semantics { contentDescription = about },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "${day.dayOfMonth}",
                    style = Type.small.copy(fontWeight = if (level == TARGET || day == today) FontWeight.Bold else FontWeight.Normal),
                    color = when { level == TARGET -> Color(0xFF2B1D00); level != null || (h.isOn(day) && day <= today) -> paper.text; else -> paper.muted.copy(alpha = 0.6f) },
                )
            }
        }
    }
}

@Composable
private fun Statistics(h: Habit, s: HabitStats) {
    val paper = LocalPaper.current
    val since = Dates.parse(h.started_on)?.let { " " + tr("since {monthDay}", "monthDay" to Dates.monthDay(it)) } ?: ""
    Text(
        "${if (s.total == 1) tr("{n} day", "n" to 1) else tr("{n} days", "n" to s.total)}$since" + if (h.floor.isNotEmpty() && s.total > 0) tr(", {target} of them on target", "target" to s.target) else "",
        style = Type.small, color = paper.text, modifier = Modifier.padding(top = 14.dp),
    )

    @Composable
    fun line(name: String, part: Float, text: String) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, style = Type.small, color = paper.text, modifier = Modifier.width(44.dp))
        GoalBar(part, Modifier.weight(1f))
        Text(text, style = Type.small.copy(textAlign = TextAlign.End), color = paper.text, modifier = Modifier.width(76.dp))
    }
    Text(tr("By month"), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
    s.months.forEach { m ->
        val name = YearMonth.parse(m.month).month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        line(name, if (m.due > 0) m.shown.toFloat() / m.due else 0f, tr("{done} of {count}", "done" to m.shown, "count" to m.due))
    }
    Text(tr("By weekday"), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
    // "Times a week" has no planned weekday, so the days are compared with each other.
    val most = s.weekdays.maxOfOrNull { it.shown }?.coerceAtLeast(1) ?: 1
    s.weekdays.forEachIndexed { i, w ->
        if (w.due > 0) line(WEEKDAYS[i], w.part, tr("{done} of {count}", "done" to w.shown, "count" to w.due))
        else if (w.shown > 0 || h.per_week > 0) line(WEEKDAYS[i], w.shown.toFloat() / most, "${w.shown}")
    }
}

/** The trophies someone won with stars, newest first, a shelf for each year. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrophyShelf(trophies: List<Trophy>) {
    val paper = LocalPaper.current
    trophies.groupBy { it.day.take(4) }.forEach { (year, list) ->
        Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    list.forEach { t ->
                        Column(Modifier.width(88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(48.dp).clip(CircleShape).background(GOLD_LIGHT.copy(alpha = 0.3f)).border(2.dp, GOLD, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { EmojiIcon(t.icon.ifEmpty { "🏆" }, 22.sp) }
                            EmojiText(t.title, Modifier.padding(top = 4.dp), style = Type.small.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center), color = paper.text)
                            Text(Dates.parse(t.day)?.format(DateTimeFormatter.ofPattern("LLLL", Locale.getDefault())) ?: "", style = Type.small, color = paper.muted)
                        }
                    }
                }
                Text(year, style = Type.small, color = paper.muted)
            }
            Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(7.dp).clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp)).background(SHELF))
        }
    }
}

// ---------- Dialogs ----------

/** A dialog that saves on the server, and stays open with the reason when that fails. */
@Composable
private fun SaveDialog(
    title: String, ok: Boolean, onDismiss: () -> Unit, save: suspend () -> Family,
    remove: Pair<String, suspend () -> Family>? = null, content: @Composable () -> Unit,
) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun go(call: suspend () -> Family) {
        busy = true
        scope.launch {
            error = Habits.change(Tudu.api, call)
            busy = false
            if (error == null) onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                content()
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = { TextButton(enabled = ok && !busy, onClick = { go(save) }) { Text(if (busy) tr("Saving…") else tr("Save")) } },
        dismissButton = {
            Row {
                remove?.let { (label, call) -> TextButton(enabled = !busy, onClick = { go(call) }) { Text(label, color = paper.danger) } }
                TextButton(onClick = onDismiss) { Text(tr("Cancel")) }
            }
        },
    )
}

/** An icon to tap and a name beside it. */
@Composable
internal fun IconAndName(icon: String, fallback: String, onIcon: (String) -> Unit, name: String, label: String, onName: (String) -> Unit) {
    val paper = LocalPaper.current
    var picking by remember { mutableStateOf(false) }
    if (picking) EmojiPicker(icon, tr("Icon"), onPick = { onIcon(it); picking = false }, onDismiss = { picking = false })
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.padding(end = 10.dp).size(52.dp).clip(RoundedCornerShape(12.dp)).background(paper.surface2).clickable(onClickLabel = tr("Choose an icon")) { picking = true },
            contentAlignment = Alignment.Center,
        ) { EmojiIcon(icon.ifEmpty { fallback }, 24.sp) }
        EmojiOutlinedField(
            name, { onName(it.take(120)) }, singleLine = true, label = { Text(label) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitDialog(person: Person, h: Habit?, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(h?.title ?: "") }
    var icon by remember { mutableStateOf(h?.icon ?: "") }
    var target by remember { mutableStateOf(h?.target ?: "") }
    var floor by remember { mutableStateOf(h?.floor ?: "") }
    var days by remember { mutableStateOf(h?.days ?: "0123456") }
    var weekly by remember { mutableStateOf((h?.per_week ?: 0) > 0) }
    var times by remember { mutableStateOf(h?.per_week?.takeIf { it > 0 } ?: 3) }
    // Done with a Start button and a timer, such as meditation.
    var timed by remember { mutableStateOf((h?.minutes ?: 0) > 0) }
    var minutes by remember { mutableStateOf("${h?.minutes?.takeIf { it > 0 } ?: 10}") }
    var floorMinutes by remember { mutableStateOf(h?.floor_minutes?.takeIf { it > 0 }?.toString() ?: "") }
    val steps = remember { mutableStateListOf<Pair<String, String>>().apply { h?.steps?.forEach { add(it.name to "${it.minutes}") } } }
    var link by remember { mutableStateOf(h?.link ?: "") }
    var remindAt by remember { mutableStateOf(h?.remind_at ?: "") }
    val whole = if (steps.isEmpty()) minutes.toIntOrNull() ?: 0 else steps.sumOf { it.second.toIntOrNull() ?: 0 }
    val least = (floorMinutes.toIntOrNull() ?: 0).coerceAtMost((whole - 1).coerceAtLeast(0))
    val timeOk = !timed || whole in 1..1440 && steps.all { (name, min) -> name.isNotBlank() && (min.toIntOrNull() ?: 0) in 1..240 } && (link.isBlank() || Regex("https?://.+").matches(link.trim()))
    val context = LocalContext.current
    val paper = LocalPaper.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val fields = body(
        "title" to title.trim(), "icon" to icon,
        // With a timer, its times are also what the habit is ticked with.
        "target" to if (timed) Dates.duration(whole) else target.trim(),
        "floor" to if (timed) (if (least > 0) Dates.duration(least) else "") else floor.trim(),
        "days" to days, "per_week" to if (weekly) times else 0,
        "minutes" to if (timed) whole else 0, "floor_minutes" to if (timed) least else 0,
        "steps" to if (timed) steps.map { (name, min) -> body("name" to name.trim(), "minutes" to (min.toIntOrNull() ?: 0)) } else emptyList<String>(),
        "link" to if (timed) link.trim() else "",
        "remind_at" to remindAt, "remind_tz" to if (remindAt.isEmpty()) "" else java.time.ZoneId.systemDefault().id,
    )
    SaveDialog(
        if (h == null) tr("New habit") else tr("Habit"), title.isNotBlank() && (weekly || days.isNotEmpty()) && timeOk, onDismiss,
        save = { Tudu.api.saveInFamily("habits", h?.id, if (h == null) kotlinx.serialization.json.JsonObject(fields + body("person_id" to person.id)) else fields) },
    ) {
        IconAndName(icon, "🌱", { icon = it }, title, tr("Habit, such as Read")) { title = it }
        if (h == null && title.isEmpty()) TextButton(onClick = {
            title = tr("Meditate"); icon = "🧘"; timed = true; minutes = "10"; floorMinutes = "3"
        }) { Text("🧘 " + tr("Fill in a meditation"), color = paper.text) }
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp).clickable(role = Role.Checkbox) {
                timed = !timed
                // "15 minutes" is a good guess at how long.
                if (timed && (h?.minutes ?: 0) == 0) {
                    target.takeWhile(Char::isDigit).ifEmpty { null }?.let { minutes = it }
                    floor.takeWhile(Char::isDigit).ifEmpty { null }?.let { floorMinutes = it }
                }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(timed, onCheckedChange = null, Modifier.padding(12.dp))
            Text(tr("With a Start button: a quiet timer that ticks it by itself"), style = Type.small, color = paper.text)
        }
        if (timed) {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberBox(if (steps.isEmpty()) minutes else "$whole", tr("Minutes"), Modifier.weight(1f), readOnly = steps.isNotEmpty()) { minutes = it }
                NumberBox(floorMinutes, tr("On a bad day"), Modifier.weight(1f)) { floorMinutes = it }
            }
            Text(tr("Steps, with a bell between them"), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 10.dp))
            steps.forEachIndexed { i, (name, min) ->
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EmojiOutlinedField(name, { steps[i] = it.take(80) to min }, Modifier.weight(1f), singleLine = true, label = { Text(tr("Step {n}", "n" to i + 1)) })
                    NumberBox(min, tr("min"), Modifier.width(72.dp)) { steps[i] = name to it }
                    TextButton(onClick = { steps.removeAt(i) }, Modifier.width(44.dp)) { Text("✕", color = paper.text, modifier = Modifier.semantics { contentDescription = tr("Remove step {n}", "n" to i + 1) }) }
                }
            }
            if (steps.size < 20) TextButton(onClick = { steps.add("" to if (steps.isEmpty()) minutes.ifEmpty { "10" } else "5") }) { Text(tr("+ Step"), color = paper.text) }
            OutlinedTextField(
                link, { link = it.take(500) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Or a guided recording. No bells ring through it.")) }, placeholder = { Text("https://") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
        } else {
        EmojiOutlinedField(target, { target = it.take(120) }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text(tr("Target, such as 15 minutes")) })
        EmojiOutlinedField(floor, { floor = it.take(120) }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text(tr("Counts too on a bad day")) })
        }
        Row(Modifier.padding(top = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(tr("On days"), selected = !weekly) { weekly = false }
            PaperButton(tr("Times a week"), selected = weekly) { weekly = true }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (weekly) (1..7).forEach { n -> PaperButton("$n", selected = n == times) { times = n } }
            else WEEKDAYS.forEachIndexed { i, name ->
                PaperButton(name, selected = '0' + i in days) { days = (if ('0' + i in days) days.filter { it != '0' + i } else days + i).toList().sorted().joinToString("") }
            }
        }
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Remind me at"), style = Type.body, color = paper.text)
            PaperButton(Dates.time(remindAt.ifEmpty { null }) ?: tr("Never"), selected = remindAt.isNotEmpty()) {
                pickTime(context, runCatching { java.time.LocalTime.parse(remindAt) }.getOrNull() ?: java.time.LocalTime.of(8, 0)) {
                    remindAt = it.toString().take(5)
                    if (android.os.Build.VERSION.SDK_INT >= 33 && !Reminders.allowed(context)) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            if (remindAt.isNotEmpty()) TextButton(onClick = { remindAt = "" }) { Text("✕", color = paper.text, modifier = Modifier.semantics { contentDescription = tr("No reminder") }) }
        }
    }
}

@Composable
private fun NumberBox(value: String, label: String, modifier: Modifier, readOnly: Boolean = false, onChange: (String) -> Unit) = OutlinedTextField(
    value, { onChange(it.filter(Char::isDigit).take(3)) }, modifier, readOnly = readOnly, singleLine = true, label = { Text(label, maxLines = 1) },
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
)

@Composable
private fun RewardDialog(person: Person, r: Reward?, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(r?.title ?: "") }
    var icon by remember { mutableStateOf(r?.icon ?: "") }
    var price by remember { mutableStateOf("${r?.price ?: 20}") }
    var trophy by remember { mutableStateOf(r?.trophy ?: "") }
    val stars = price.toIntOrNull()?.takeIf { it in 1..10000 }
    val fields = body("title" to title.trim(), "icon" to icon, "price" to (stars ?: 20), "trophy" to trophy.trim())
    SaveDialog(
        if (r == null) tr("New reward") else tr("Reward"), title.isNotBlank() && stars != null, onDismiss,
        save = { Tudu.api.saveInFamily("rewards", r?.id, if (r == null) kotlinx.serialization.json.JsonObject(fields + body("person_id" to person.id)) else fields) },
        remove = r?.let { tr("Delete") to { Tudu.api.deleteInFamily("rewards", it.id) } },
    ) {
        IconAndName(icon, "🎁", { icon = it }, title, tr("Choose the Friday film")) { title = it }
        OutlinedTextField(
            price, { price = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text(tr("Stars")) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        EmojiOutlinedField(trophy, { trophy = it.take(120) }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text(tr("Trophy with it, such as Cat Keeper")) })
    }
}

@Composable
private fun PersonDialog(p: Person?, onDismiss: () -> Unit) {
    val paper = LocalPaper.current
    var name by remember { mutableStateOf(p?.name ?: "") }
    var icon by remember { mutableStateOf(p?.icon ?: "") }
    var sure by remember { mutableStateOf(false) }
    if (sure && p != null) {
        SaveDialog(tr("Remove them?"), ok = false, onDismiss, save = { Tudu.api.family() }, remove = tr("Remove") to { Tudu.api.deleteInFamily("family", p.id) }) {
            EmojiText(tr("{name}'s habits, stars and trophies go too. This can't be undone.", "name" to p.name), style = Type.body, color = paper.text)
        }
        return
    }
    SaveDialog(if (p == null) tr("Someone in the family") else tr("Name and icon"), name.isNotBlank(), onDismiss, save = { Tudu.api.saveInFamily("family", p?.id, body("name" to name.trim(), "icon" to icon)) }) {
        IconAndName(icon, "🙂", { icon = it }, name, tr("Name")) { name = it.take(60) }
        if (p != null && !p.is_me) TextButton(onClick = { sure = true }) { Text(tr("Remove from the family…"), color = paper.danger) }
    }
}

/** What went in and out of someone's jar. A reward can be handed back here. */
@Composable
private fun JarDialog(p: Person, onDismiss: () -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf<List<StarLine>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(p) {
        try {
            lines = Tudu.api.stars(p.id)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: tr("Couldn't reach the server")
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { EmojiText("${p.name}: ⭐ ${p.stars}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                error?.let { Text(it, style = Type.small, color = paper.danger) }
                if (lines?.isEmpty() == true) Text(tr("Each habit or chore you tick puts a star in the jar."), style = Type.small, color = paper.muted)
                lines?.forEach { s ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            EmojiText(s.text, style = Type.body, color = paper.text)
                            Text(Dates.parse(s.day)?.let(Dates::monthDay) ?: "", style = Type.small, color = paper.muted)
                        }
                        s.trophy_id?.let { id ->
                            TextButton(onClick = { scope.launch { error = Habits.change(Tudu.api) { Tudu.api.undoTrophy(id) } } }) { Text(tr("↶ Undo"), color = paper.text) }
                        }
                        Text(if (s.amount > 0) "+${s.amount}" else "−${-s.amount}", style = Type.label, color = paper.text)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
    )
}

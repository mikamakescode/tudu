package io.github.mikamakescode.tudu.ui

import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.ChatPerson
import io.github.mikamakescode.tudu.data.Chore
import io.github.mikamakescode.tudu.data.ChoreIdea
import io.github.mikamakescode.tudu.data.Cleaning
import io.github.mikamakescode.tudu.data.CleaningPlan
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Room
import io.github.mikamakescode.tudu.data.RoomIdea
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.everyText
import io.github.mikamakescode.tudu.data.sharedWith
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import io.github.mikamakescode.tudu.tr

/** Opens the Cleaning tab. */
val LocalOpenCleaning = compositionLocalOf<() -> Unit> { {} }

internal val FRESH = Color(0xFF4F9A5B)

/** The same box as for a task. On the page of a day to come, a tick means it was done early: today. */
@Composable
private fun ChoreTick(room: Room, c: Chore, day: LocalDate) {
    val context = LocalContext.current
    val today = Dates.today()
    val on = day.toString() in c.done
    val ahead = day > today
    // Done today already, and due again on that day.
    val early = ahead && today.toString() in c.done
    TickBox(
        on, 0, Modifier.semantics { contentDescription = c.title + if (on) ", " + tr("done") else ""; selected = on },
        enabled = !early && room.canUntick(c, day.toString()),
    ) {
        Tudu.tickChore(context, c, if (ahead) today else day, !on)
        if (ahead) Toast.makeText(context, tr("Done today: {title}", "title" to MyEmoji.plainText(context, c.title)), Toast.LENGTH_SHORT).show()
    }
}

/** Move the coming time to another day. After that it follows its rhythm again. */
private fun moveChore(context: Context, c: Chore, to: LocalDate) {
    if (to.toString() == c.due) return
    Tudu.scope.launch {
        val error = Cleaning.change(Tudu.api) { Tudu.api.saveInCleaning("chores", c.id, body("due" to to.toString())) }
        launch(Dispatchers.Main) { Toast.makeText(context, error ?: tr("Moved to {day}", "day" to Dates.midSentence(to)), Toast.LENGTH_SHORT).show() }
    }
}

// ---------- Today ----------

/** The chores of a day: what's due (late ones wait in today), and what was done. */
fun LazyListScope.choreItems(plan: CleaningPlan, day: LocalDate) {
    val today = Dates.today()
    val list = plan.on(day, today)
    if (list.isEmpty()) return
    item("chores-head") {
        val open = LocalOpenCleaning.current
        val done = list.count { day.toString() in it.second.done }
        SectionHead(if (day > today) tr("Cleaning · {list}", "list" to list.size) else tr("Cleaning · {done} of {list}", "done" to done, "list" to list.size), Modifier.clickable { open() })
    }
    items(list, key = { tickKey("ch", it.second.id, day.toString() in it.second.done) }) { (room, c) ->
        val paper = LocalPaper.current
        val context = LocalContext.current
        val done = day.toString() in c.done
        var timing by remember { mutableStateOf(false) }
        if (timing) ChoreTimeDialog(c) { timing = false }
        var moving by remember { mutableStateOf(false) }
        if (moving) ChoreDaySheet(c.title, Dates.parse(c.due), { moveChore(context, c, it) }) { moving = false }
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ChoreTick(room, c, day)
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        if (!done) Dates.time(c.time)?.let {
                            Text(it, style = Type.handSmall, color = paper.pen)
                            Spacer(Modifier.width(8.dp))
                        }
                        EmojiText(c.title, style = Type.body, color = if (done) paper.muted else paper.text)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EmojiIcon(room.icon.ifEmpty { "🧹" }, 12.sp)
                        Spacer(Modifier.width(5.dp))
                        EmojiText(room.name, style = Type.small, color = paper.muted)
                        if (!done) Dates.duration(c.minutes)?.let { Text(" · $it", style = Type.small, color = paper.muted) }
                        val who = c.done_by[day.toString()]?.let { tr("done by {n}", "n" to it) } ?: room.owner.takeIf { it.isNotEmpty() }?.let { tr("shared by {owner}", "owner" to it) }
                        if (who != null) Text(" · $who", style = Type.small, color = paper.muted)
                        if (!done && day == today && c.daysLate(today) > 0) Text(" · ${c.dueText(today)}", style = Type.small, color = paper.danger)
                    }
                }
                if (!done) IconButton(onClick = { timing = true }) {
                    Icon(Icons.Outlined.Schedule, tr("{title}: time and how long it takes", "title" to c.title), tint = if (c.time == null && c.minutes == null) paper.muted else paper.pen, modifier = Modifier.size(20.dp))
                }
                if (!done) IconButton(onClick = { moving = true }) {
                    Icon(Icons.Outlined.CalendarMonth, tr("{title}: move to another day", "title" to c.title), tint = paper.muted, modifier = Modifier.size(20.dp))
                }
                if (day == today && !done) TextButton(
                    onClick = { moveChore(context, c, today.plusDays(1)) },
                    Modifier.semantics { contentDescription = tr("{title}: not today", "title" to c.title) },
                ) { Text(tr("Not today"), style = Type.small, color = paper.text) }
            }
            HorizontalDivider(color = paper.rule)
        }
    }
}

// ---------- The Cleaning tab ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CleaningScreen(status: SyncStatus, pending: Int, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val today = Dates.today()
    val plan by Cleaning.plan.collectAsState()
    val hiddenTabs by Tudu.prefs.hiddenTabs.collectAsState()
    val openHabits = LocalOpenHabit.current
    var error by remember { mutableStateOf<String?>(null) }
    var ideas by remember { mutableStateOf<List<RoomIdea>>(emptyList()) }
    // What is being added or changed.
    var choreEdit by remember { mutableStateOf<Pair<Room, Chore?>?>(null) }
    var roomEdit by remember { mutableStateOf<Room?>(null) }
    var roomNew by remember { mutableStateOf<RoomIdea?>(null) }
    var picking by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf<Room?>(null) }
    var leaving by remember { mutableStateOf<Room?>(null) }
    // Everyone else with an account here, to share with.
    var others by remember { mutableStateOf<List<ChatPerson>>(emptyList()) }
    LaunchedEffect(Unit) {
        try {
            val me = Tudu.api.me().id
            others = Tudu.api.chatPeople().filter { it.id != me }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Then there's just nobody to pick.
        }
    }
    LaunchedEffect(Unit) {
        // Offline, the rooms kept on the phone will do.
        Cleaning.sync(Tudu.api)?.let { if (plan.rooms.isEmpty()) error = it }
        runCatching { ideas = Tudu.api.roomIdeas() }
    }

    Page(status, pending) {
        item("top") {
            TopButtons(left = {
                Highlighted(tr("Cleaning"))
                if ("goals" !in hiddenTabs) Row(
                    Modifier.padding(top = 5.dp).clip(RoundedCornerShape(50)).background(GOLD_LIGHT.copy(alpha = 0.28f)).border(1.dp, GOLD, RoundedCornerShape(50))
                        .clickable(onClickLabel = tr("Your jar, with its rewards")) { openHabits(0) }.padding(horizontal = 12.dp, vertical = 6.dp),
                ) { EmojiText("⭐ ${plan.stars}", style = Type.label, color = paper.text, softWrap = false) }
            }, onSettings = onSettings)
        }
        item("head") {
            Column(Modifier.padding(top = 4.dp, bottom = 8.dp, end = 8.dp)) {
                val due = plan.rooms.sumOf { it.due(today) }
                val start = if (plan.rooms.all { it.chores.isEmpty() }) "" else if (due > 0) tr("{due} to do today.", "due" to due) + " " else tr("Nothing to do today.") + " "
                Text(tr("{start}Each chore counts from when it was last done, so nothing piles up.", "start" to start), style = Type.small, color = paper.muted)
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 6.dp)) }
            }
        }
        items(plan.rooms, key = { it.id }) { r -> RoomCard(r, today, onRoom = { roomEdit = r }, onShare = { sharing = r }.takeIf { others.isNotEmpty() }, onLeave = { leaving = r }) { choreEdit = r to it } }
        item("room") {
            Column(Modifier.padding(end = 8.dp)) {
                if (plan.rooms.isNotEmpty() && !picking) PaperButton(tr("+ Room")) { picking = true }
                else {
                    Text(if (plan.rooms.isEmpty()) tr("Which room do you want to start with?") else tr("Which room?"), style = Type.title.copy(fontSize = 19.sp, lineHeight = 24.sp), color = paper.text, modifier = Modifier.padding(vertical = 8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val had = plan.rooms.filter { it.owner.isEmpty() }.map { it.kind }.toSet()
                        ideas.sortedBy { it.kind in had }.forEach { i -> PaperButton("${i.icon} ${i.name}") { roomNew = i; picking = false } }
                        PaperButton(tr("✏️ Something else")) { roomNew = RoomIdea("", ""); picking = false }
                        if (plan.rooms.isNotEmpty()) TextButton(onClick = { picking = false }) { Text(tr("Cancel"), color = paper.text) }
                    }
                }
            }
        }
    }

    choreEdit?.let { (r, c) ->
        // A tick from inside the dialog changes the chore: show it as it is now.
        val now = plan.rooms.find { it.id == r.id } ?: r
        ChoreDialog(now, c?.let { old -> now.chores.find { it.id == old.id } ?: old }, ideas.find { it.kind == r.kind }, others) { choreEdit = null }
    }
    roomEdit?.let { r -> RoomDialog(r) { roomEdit = null } }
    roomNew?.let { i -> NewRoomDialog(i) { roomNew = null } }
    sharing?.let { r -> ShareRoomDialog(r, others) { sharing = null } }
    leaving?.let { r ->
        CleaningDialog(tr("Stop sharing?"), true, { leaving = null }, save = { Tudu.api.leaveRoom(r.id) }, label = tr("Stop sharing")) {
            EmojiText(tr("{r} leaves your Cleaning tab and Today. The stars you earned stay in your jar.", "r" to r.name), style = Type.body, color = paper.text)
        }
    }
}

@Composable
private fun RoomCard(r: Room, today: LocalDate, onRoom: () -> Unit, onShare: (() -> Unit)?, onLeave: () -> Unit, onChore: (Chore?) -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(12.dp)
    val theirs = r.owner.isNotEmpty()
    Column(
        Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 14.dp).clip(shape).background(paper.surface)
            .border(BorderStroke(1.dp, paper.border), shape).padding(14.dp),
    ) {
        Row(Modifier.fillMaxWidth().clickable(enabled = !theirs, onClickLabel = tr("Change name or icon"), onClick = onRoom), verticalAlignment = Alignment.CenterVertically) {
            EmojiIcon(r.icon.ifEmpty { "🧹" }, 24.sp)
            Spacer(Modifier.width(10.dp))
            EmojiText(r.name, Modifier.weight(1f), style = Type.title.copy(fontSize = 21.sp, lineHeight = 26.sp), color = paper.text)
        }
        (if (theirs) tr("{owner} shares this with you", "owner" to r.owner) else sharedWith(r.people))?.let {
            Text(it, style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
        }
        val late = r.late(today) > 0
        Row(Modifier.padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (r.chores.isNotEmpty()) {
                val color = if (late) paper.danger else if (r.due(today) > 0) GOLD else FRESH
                val bar = RoundedCornerShape(4.dp)
                Box(Modifier.width(110.dp).height(8.dp).clip(bar).background(paper.rule).border(1.dp, color, bar)) {
                    Box(Modifier.fillMaxWidth(r.fresh(today)).height(8.dp).background(color))
                }
                Spacer(Modifier.width(10.dp))
            }
            Text(r.text(today), style = Type.small, color = if (late) paper.danger else paper.muted)
        }
        val context = LocalContext.current
        var moving by remember { mutableStateOf<Chore?>(null) }
        moving?.let { c -> ChoreDaySheet(c.title, Dates.parse(c.due), { moveChore(context, c, it) }) { moving = null } }
        r.chores.sortedWith(compareBy({ today.toString() in it.done }, { it.due }, { it.id })).forEach { c ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ChoreTick(r, c, today)
                Row(Modifier.weight(1f).clickable(onClickLabel = tr("Change this chore")) { onChore(c) }.padding(start = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        EmojiText(c.title, style = Type.body, color = paper.text)
                        Text(listOfNotNull("${everyText(c.every_days)}, ${c.lastText(today)}", c.onceText(), sharedWith(c.people)).joinToString(" · "), style = Type.small, color = paper.muted)
                    }
                }
                // When it's due, and the way to another day.
                val now = c.due <= today.toString()
                val color = if (c.daysLate(today) > 0) paper.danger else if (now) paper.text else paper.muted
                Row(
                    Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = tr("Move to another day")) { moving = c }.heightIn(min = 44.dp).padding(start = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(c.dueText(today), style = Type.small.copy(fontWeight = if (now) FontWeight.SemiBold else FontWeight.Normal), color = color)
                    Spacer(Modifier.width(5.dp))
                    Icon(Icons.Outlined.CalendarMonth, tr("{title}: move to another day", "title" to c.title), tint = color, modifier = Modifier.size(16.dp))
                }
            }
            HorizontalDivider(color = paper.rule)
        }
        if (theirs) TextButton(onClick = onLeave) { Text(tr("Stop sharing…"), color = paper.text) }
        else Row {
            TextButton(onClick = { onChore(null) }) { Text(tr("+ Chore"), color = paper.text) }
            if (onShare != null) TextButton(onClick = onShare) { Text(tr("Share"), color = paper.text) }
        }
    }
}

// ---------- Dialogs ----------

/** A dialog that saves on the server, and stays open with the reason when that fails. */
@Composable
private fun CleaningDialog(
    title: String, ok: Boolean, onDismiss: () -> Unit, save: suspend () -> CleaningPlan,
    label: String = tr("Save"), remove: Pair<String, suspend () -> CleaningPlan>? = null, content: @Composable () -> Unit,
) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var sure by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun go(call: suspend () -> CleaningPlan) {
        busy = true
        scope.launch {
            error = Cleaning.change(Tudu.api, call)
            busy = false
            if (error == null) onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (sure) tr("Are you sure?") else title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (sure) Text(tr("{first} This can't be undone. The stars stay in the jar.", "first" to remove?.first)) else content()
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            if (sure) TextButton(enabled = !busy, onClick = { remove?.let { go(it.second) } }) { Text(tr("Delete"), color = paper.danger) }
            else TextButton(enabled = ok && !busy, onClick = { go(save) }) { Text(if (busy) tr("Saving…") else label) }
        },
        dismissButton = {
            Row {
                if (remove != null && !sure) TextButton(enabled = !busy, onClick = { sure = true }) { Text(tr("Delete…"), color = paper.danger) }
                TextButton(onClick = { if (sure) sure = false else onDismiss() }) { Text(tr("Cancel")) }
            }
        },
    )
}

/** What was set for the coming time only: "next at 14:30, for 45 min". */
private fun Chore.onceText(): String? =
    listOfNotNull(Dates.time(time)?.let { tr("at {time}", "time" to it) }, Dates.duration(minutes)?.let { tr("for {minutes}", "minutes" to it) }).takeIf { it.isNotEmpty() }?.joinToString(", ", tr("next") + " ")

@Composable
private fun OncePicks(time: String?, minutes: Int?, onTime: (String?) -> Unit, onMinutes: (Int?) -> Unit) {
    val paper = LocalPaper.current
    Column(Modifier.fillMaxWidth()) {
        Text(tr("Time"), style = Type.handSmall, color = paper.muted)
        TimeChips(time, onTime)
        Text(tr("How long it takes"), style = Type.handSmall, color = paper.muted)
        DurationChips(minutes, onMinutes)
        Text(tr("Just for this time. Once it's done, it's gone."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
    }
}

/** A time and a length for a chore, for the coming time only. */
@Composable
private fun ChoreTimeDialog(c: Chore, onDismiss: () -> Unit) {
    var time by remember { mutableStateOf(c.time) }
    var minutes by remember { mutableStateOf(c.minutes) }
    CleaningDialog(
        MyEmoji.plainText(LocalContext.current, c.title), true, onDismiss,
        save = { Tudu.api.saveInCleaning("chores", c.id, body("time" to time, "minutes" to minutes)) },
    ) { OncePicks(time, minutes, { time = it }, { minutes = it }) }
}

private val UNITS = listOf(1, 7, 30)

/** "every 2 weeks": tap − and + for the number, and the word to go from days to weeks to months. */
@Composable
private fun EveryPicker(name: String, days: Int, onChange: (Int) -> Unit) {
    val paper = LocalPaper.current
    // Kept apart from the number, so "7 days" can become "8 days" without turning into weeks.
    var size by remember(name) { mutableStateOf(UNITS.last { days % it == 0 }) }
    val n = (days / size).coerceAtLeast(1)
    @Composable
    fun step(text: String, about: String, to: Int) = Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(enabled = to in 1..(730 / size)) { onChange(to * size) }.semantics { contentDescription = "$name: $about" },
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.title.copy(fontSize = 20.sp), color = if (to in 1..(730 / size)) paper.text else paper.muted) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        step("−", tr("less time between"), n - 1)
        Text(
            everyText(n, size).replaceFirstChar { it.lowercase() }, style = Type.small, color = paper.text,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, paper.borderStrong, RoundedCornerShape(8.dp))
                .clickable(onClickLabel = tr("Change between days, weeks and months")) {
                    size = UNITS[(UNITS.indexOf(size) + 1) % UNITS.size]
                    onChange(n.coerceAtMost(730 / size) * size)
                }.padding(horizontal = 10.dp, vertical = 9.dp),
        )
        step("+", tr("more time between"), n + 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoreDialog(room: Room, c: Chore?, idea: RoomIdea?, others: List<ChatPerson>, onDismiss: () -> Unit) {
    val paper = LocalPaper.current
    // In someone else's room only the days can be changed.
    val theirs = room.owner.isNotEmpty()
    // Who doesn't share it already through the room.
    val more = if (c == null || theirs) emptyList() else others.filter { p -> room.people.none { it.id == p.id } }
    val sharers = c?.people.orEmpty().map { it.id }.toSet()
    var picked by remember { mutableStateOf(sharers) }
    val context = LocalContext.current
    val today = Dates.today()
    var title by remember { mutableStateOf(c?.title ?: "") }
    var every by remember { mutableStateOf(c?.every_days ?: 7) }
    var stars by remember { mutableStateOf(c?.stars ?: 1) }
    // Only a day picked here: otherwise it follows from the last time.
    var due by remember { mutableStateOf<LocalDate?>(null) }
    // These are for the coming time only. A tick in here changes which time that is.
    var time by remember(c?.time) { mutableStateOf(c?.time) }
    var minutes by remember(c?.minutes) { mutableStateOf(c?.minutes) }
    var ideaNo by remember { mutableStateOf(0) }
    val fields = body("title" to title.trim(), "every_days" to every, "stars" to stars)
    val next = (due?.let { body("due" to it.toString()) } ?: emptyMap()) +
        if (time != c?.time || minutes != c?.minutes) body("time" to time, "minutes" to minutes) else emptyMap()
    val all = JsonObject(fields + next + if (c == null) body("room_id" to room.id) else emptyMap())
    CleaningDialog(
        if (c == null) tr("New chore") else if (theirs) MyEmoji.plainText(context, c.title) else tr("Chore"), title.isNotBlank(), onDismiss,
        save = {
            if (theirs) if (next.isEmpty()) Cleaning.plan.value else Tudu.api.saveInCleaning("chores", c?.id, JsonObject(next))
            else {
                val saved = Tudu.api.saveInCleaning("chores", c?.id, all)
                if (c == null || picked == sharers) saved else Tudu.api.shareInCleaning("chores", c.id, picked.toList())
            }
        },
        remove = c?.takeIf { !theirs }?.let { tr("“{title}” is deleted.", "title" to it.title) to { Tudu.api.deleteInCleaning("chores", it.id) } },
    ) {
        val left = if (c != null) emptyList() else idea?.chores.orEmpty().filter { i -> room.chores.none { it.title == i.title } }
        if (left.isNotEmpty()) FlowRow(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            left.forEach { i -> PaperButton(i.title, selected = title == i.title) { title = i.title; every = i.every_days; ideaNo++ } }
        }
        if (!theirs) EmojiOutlinedField(
            title, { title = it.take(120) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("What needs cleaning?")) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        if (!theirs) Spacer(Modifier.height(8.dp))
        if (!theirs) EveryPicker(tr("Chore {ideaNo}", "ideaNo" to ideaNo), every) { every = it }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (c == null) tr("First time") else tr("Next time"), style = Type.small, color = paper.muted, modifier = Modifier.width(84.dp))
            val shown = due ?: Dates.parse(c?.due) ?: today
            PaperButton(Dates.relative(shown)) { pickDate(context, shown) { due = it } }
        }
        Spacer(Modifier.height(8.dp))
        OncePicks(time, minutes, { time = it }, { minutes = it })
        if (!theirs) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Stars"), style = Type.small, color = paper.muted, modifier = Modifier.width(60.dp))
            (0..5).forEach { n ->
                Box(
                    Modifier.weight(1f).heightIn(min = 44.dp).padding(2.dp).clip(RoundedCornerShape(8.dp)).background(if (n == stars) paper.hlSoft else Color.Transparent)
                        .border(1.dp, if (n == stars) paper.text else paper.borderStrong, RoundedCornerShape(8.dp)).clickable { stars = n }
                        .semantics { contentDescription = tr("{n} stars", "n" to n); selected = n == stars },
                    contentAlignment = Alignment.Center,
                ) { Text("$n", style = Type.label, color = paper.text) }
            }
        }
        if (c != null) {
            Text(if (c.done.isEmpty()) tr("Not done yet.") else tr("Done. Tap a day to take it away."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                c.done.mapNotNull(Dates::parse).forEach { d -> 
                    val day = d.toString()
                    val by = c.done_by[day]?.let { " $it" }.orEmpty()
                    if (room.canUntick(c, day)) PaperButton("${Dates.shortMonthDay(d)}$by ×") { Tudu.tickChore(context, c, d, false) }
                    else Text("${Dates.shortMonthDay(d)}$by", style = Type.small, color = paper.muted, modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp))
                }
                PaperButton(tr("Forgot to tick it?")) {
                    pickDate(context, today.minusDays(1)) {
                        if (it <= today && it > today.minusYears(1)) Tudu.tickChore(context, c, it, true)
                        else Toast.makeText(context, tr("Pick a day in the last year"), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (!theirs) sharedWith(room.people)?.let { Text(tr("{people}, like the whole room.", "people" to it), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 14.dp)) }
            if (more.isNotEmpty()) {
                Text(if (room.people.isEmpty()) tr("Share only this chore with") else tr("Share this chore with more people"), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                PeoplePick(more, picked) { picked = it }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeoplePick(people: List<ChatPerson>, picked: Set<Long>, onPick: (Set<Long>) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        people.forEach { p -> PaperButton(p.username, selected = p.id in picked) { onPick(if (p.id in picked) picked - p.id else picked + p.id) } }
    }
}

/** Pick who with an account here shares all chores in a room. */
@Composable
private fun ShareRoomDialog(r: Room, others: List<ChatPerson>, onDismiss: () -> Unit) {
    val paper = LocalPaper.current
    var picked by remember { mutableStateOf(r.people.map { it.id }.toSet()) }
    CleaningDialog(tr("Share {plainText} with", "plainText" to MyEmoji.plainText(LocalContext.current, r.name)), true, onDismiss, save = { Tudu.api.shareInCleaning("rooms", r.id, picked.toList()) }) {
        PeoplePick(others, picked) { picked = it }
        Text(
            tr("They see all chores in this room, in their own Cleaning tab and Today. Done by one is done for everyone, and the stars go to whoever did it. To share just one chore, open that chore."),
            style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun RoomDialog(r: Room, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(r.name) }
    var icon by remember { mutableStateOf(r.icon) }
    val chores = if (r.chores.isEmpty()) "" else " " + if (r.chores.size == 1) tr("with its chore") else tr("with its {n} chores", "n" to r.chores.size)
    CleaningDialog(
        tr("Room"), name.isNotBlank(), onDismiss,
        save = { Tudu.api.saveInCleaning("rooms", r.id, body("name" to name.trim(), "icon" to icon)) },
        remove = tr("{r} is deleted{chores}.", "r" to r.name, "chores" to chores) to { Tudu.api.deleteInCleaning("rooms", r.id) },
    ) { IconAndName(icon, "🧹", { icon = it }, name, tr("Name")) { name = it.take(60) } }
}

/** A new room, from a ready-made one with common chores or from nothing. */
@Composable
private fun NewRoomDialog(idea: RoomIdea, onDismiss: () -> Unit) {
    val paper = LocalPaper.current
    var name by remember { mutableStateOf(idea.name) }
    var icon by remember { mutableStateOf(idea.icon) }
    var list by remember { mutableStateOf(idea.chores.map { it to true }) }
    val chosen = list.filter { it.second }.map { it.first }
    fun change(i: Int, to: Pair<ChoreIdea, Boolean>) { list = list.toMutableList().also { it[i] = to } }
    CleaningDialog(
        tr("New room"), name.isNotBlank(), onDismiss, label = if (chosen.isEmpty()) tr("Add") else tr("Add with {chosen}", "chosen" to chosen.size),
        save = {
            val chores = JsonArray(chosen.map { body("title" to it.title, "every_days" to it.every_days, "stars" to it.stars) })
            Tudu.api.saveInCleaning("rooms", null, JsonObject(body("name" to name.trim(), "icon" to icon, "kind" to idea.kind) + ("chores" to chores)))
        },
    ) {
        IconAndName(icon, "🧹", { icon = it }, name, tr("Name")) { name = it.take(60) }
        if (list.isNotEmpty()) Text(
            tr("Take away what you don't need, and change how often. The first time for each is spread out, so it doesn't all land on today."),
            style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 8.dp),
        )
        list.forEachIndexed { i, (c, on) ->
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { change(i, c to !on) }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, { change(i, c to it) }, colors = CheckboxDefaults.colors(checkedColor = paper.text, checkmarkColor = paper.bg, uncheckedColor = paper.muted))
                    Text(c.title, style = Type.body, color = if (on) paper.text else paper.muted)
                }
                if (on) Box(Modifier.padding(start = 38.dp, bottom = 6.dp)) { EveryPicker(c.title, c.every_days) { change(i, c.copy(every_days = it) to true) } }
                HorizontalDivider(color = paper.rule)
            }
        }
    }
}

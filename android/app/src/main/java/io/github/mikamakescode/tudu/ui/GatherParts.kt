package io.github.mikamakescode.tudu.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Api
import io.github.mikamakescode.tudu.data.CONTAINS
import io.github.mikamakescode.tudu.data.COURSES
import io.github.mikamakescode.tudu.data.ChatPerson
import io.github.mikamakescode.tudu.data.DIETS
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Gather
import io.github.mikamakescode.tudu.data.Gathering
import io.github.mikamakescode.tudu.data.GatheringCheck
import io.github.mikamakescode.tudu.data.GatheringChecklist
import io.github.mikamakescode.tudu.data.GatheringCost
import io.github.mikamakescode.tudu.data.GatheringDate
import io.github.mikamakescode.tudu.data.GatheringDish
import io.github.mikamakescode.tudu.data.GatheringGuest
import io.github.mikamakescode.tudu.data.GatheringMoment
import io.github.mikamakescode.tudu.data.GatheringPack
import io.github.mikamakescode.tudu.data.GatheringPart
import io.github.mikamakescode.tudu.data.GatheringSupply
import io.github.mikamakescode.tudu.data.MomentKind
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.guestLine
import io.github.mikamakescode.tudu.data.inviteUrl
import io.github.mikamakescode.tudu.data.money
import io.github.mikamakescode.tudu.data.num
import io.github.mikamakescode.tudu.data.paidBy
import io.github.mikamakescode.tudu.data.parseQuick
import io.github.mikamakescode.tudu.data.readLength
import io.github.mikamakescode.tudu.data.whenText
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import io.github.mikamakescode.tudu.tr

/** A dialog over a plan: it gets the newest version of the plan, and how to close itself. */
internal typealias GatherDialog = @Composable (GatherEditor, () -> Unit) -> Unit

/** One plan, and everything its parts can do to it. Changes go to the server at once; there is no offline copy to edit. */
internal class GatherEditor(
    val g: Gathering,
    val data: Snapshot,
    val actions: Actions,
    val h: RowHandlers,
    /** Do some work on the server. True when it changes tasks too. */
    val run: (tasks: Boolean, work: suspend Api.() -> Gathering?) -> Unit,
    val show: (GatherDialog) -> Unit,
    val fail: (String) -> Unit,
) {
    fun change(vararg f: Pair<String, Any?>, tasks: Boolean = false) = run(tasks) { updateGathering(g.id, body(*f)) }

    /** Change a line, or add it when [partId] is 0. */
    fun put(part: String, partId: Long, vararg f: Pair<String, Any?>, tasks: Boolean = false) = run(tasks) {
        if (partId == 0L) addGatheringPart(g.id, part, body(*f)) else updateGatheringPart(g.id, part, partId, body(*f))
    }

    fun remove(part: String, partId: Long, tasks: Boolean = false) = run(tasks) { deleteGatheringPart(g.id, part, partId) }

    fun act(method: String, path: String, vararg f: Pair<String, Any?>, tasks: Boolean = false) =
        run(tasks) { gatheringAction(g.id, method, path, body(*f)) }

    fun openMap(context: Context, place: String) = open(context, "geo:0,0?q=" + Uri.encode(place), tr("No map app on this phone"))

    fun openWeb(context: Context, url: String) =
        open(context, if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(url)) url else "https://$url", tr("No browser on this phone"))

    fun open(context: Context, uri: String, otherwise: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }.onFailure { fail(otherwise) }
    }
}

// ---------- Small pieces ----------

/** Underlined text that opens something. */
@Composable
internal fun LinkText(text: String, does: String, style: TextStyle = Type.small, onClick: () -> Unit) = Text(
    text, style = style.copy(textDecoration = TextDecoration.Underline), color = LocalPaper.current.text,
    modifier = Modifier.clickable(onClickLabel = does, onClick = onClick).padding(vertical = 2.dp),
)

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text, style = Type.small, color = LocalPaper.current.muted, modifier = modifier.padding(vertical = 4.dp, horizontal = 6.dp))

/** A small label, such as "No nuts" or "Booked". */
@Composable
private fun Tag(text: String, color: Color = LocalPaper.current.borderStrong) {
    val shape = RoundedCornerShape(50)
    Text(
        text, style = Type.small, color = LocalPaper.current.text,
        modifier = Modifier.clip(shape).background(color.copy(alpha = 0.14f)).border(BorderStroke(1.dp, color), shape).padding(horizontal = 9.dp, vertical = 1.dp),
    )
}

@Composable
private fun Flow(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }

/** Pick any number of these. */
@Composable
internal fun Chips(options: List<Pair<String, String>>, picked: List<String>, onChange: (List<String>) -> Unit) = Flow {
    options.forEach { (key, label) ->
        PaperButton(label, selected = key in picked) { onChange(if (key in picked) picked - key else picked + key) }
    }
}

@Composable
internal fun SwitchLine(label: String, on: Boolean, hint: String? = null, onChange: (Boolean) -> Unit) {
    val paper = LocalPaper.current
    Row(Modifier.fillMaxWidth().clickable(role = Role.Switch) { onChange(!on) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(label, style = Type.body, color = paper.text)
            if (hint != null) Text(hint, style = Type.small, color = paper.muted)
        }
        Switch(checked = on, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = paper.accent, checkedThumbColor = paper.onAccent))
    }
}

/** A field with a list of likely answers next to it. */
@Composable
private fun FieldWithChoices(value: String, label: String, choices: List<String>, onChange: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        EventField(value, label, Modifier.weight(1f), onChange = onChange)
        if (choices.isNotEmpty()) Choice("", choices.map { it to it }, onChange)
    }
}

private val day: (LocalDate) -> String = { Dates.monthDay(it) }
private fun time(text: String?) = text?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
private fun shortDay(d: LocalDate) = "${Dates.dayName(d).take(3)} ${d.dayOfMonth}"

/** A time to pick or clear. */
@Composable
private fun TimeField(value: LocalTime?, empty: String, prefix: String, start: LocalTime, onChange: (LocalTime?) -> Unit) {
    val context = LocalContext.current
    Picked(value, empty, { "$prefix ${Dates.time(it.hhmm())}" }, onPick = { pickTime(context, value ?: start, onChange) }, onClear = { onChange(null) })
}

@Composable
private fun DateField(value: LocalDate?, empty: String, prefix: String, start: LocalDate?, onChange: (LocalDate?) -> Unit) {
    val context = LocalContext.current
    Picked(value, empty, { "$prefix ${day(it)}" }, onPick = { pickDate(context, value ?: start, onChange) }, onClear = { onChange(null) })
}

/** Ask for a name, to save something under. */
@Composable
private fun NameDialog(title: String, start: String, hint: String, close: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(start) }
    EditDialog(title, name.isNotBlank(), onSave = { onSave(name.trim()) }, onDismiss = close) {
        Hint(hint)
        EventField(name, tr("Name")) { name = it.take(100) }
    }
}

/** An "Add ..." button that opens a dialog. */
private fun LazyListScope.addButton(key: String, text: String, onClick: () -> Unit) = item(key) {
    Row(Modifier.padding(vertical = 4.dp)) { PaperButton(text, icon = Icons.Outlined.Add, onClick = onClick) }
}

private fun LazyListScope.heading(key: String, text: String) = item(key) {
    Text(text, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = LocalPaper.current.text, modifier = Modifier.padding(top = 12.dp, start = 6.dp))
}

// ---------- What it has, planning together, templates ----------

@Composable
internal fun PartsDialog(p: GatherEditor, close: () -> Unit) {
    // Kept here while the dialog is open, so that several quick taps all count.
    var parts by remember { mutableStateOf(p.g.parts) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(tr("What this event has")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                GatheringPart.entries.forEach { x ->
                    SwitchLine(x.label, x.key in parts, x.hint) { on ->
                        parts = GatheringPart.entries.map { it.key }.filter { if (it == x.key) on else it in parts }
                        p.change("parts" to parts)
                    }
                }
                Hint(tr("Switching something off hides it here; what you wrote is kept."))
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(tr("Done")) } },
    )
}

@Composable
internal fun SaveTemplateDialog(p: GatherEditor, close: () -> Unit) {
    val context = LocalContext.current
    NameDialog(tr("Save as a template"), p.g.title.take(100), tr("Keeps the tasks, programme, menu and lists to start from another time, without the guests and prices."), close) { name ->
        p.run(false) {
            gatheringSend(p.g.id, "template", body("name" to name))
            Toast.makeText(context, tr("Saved. Find it under Plan something"), Toast.LENGTH_LONG).show()
            null
        }
    }
}

@Composable
internal fun TogetherDialog(p: GatherEditor, close: () -> Unit, onLeft: () -> Unit) {
    val g = p.g
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var people by remember { mutableStateOf<List<ChatPerson>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    if (g.mine) LaunchedEffect(Unit) {
        try {
            people = Tudu.api.chatPeople()
        } catch (e: Exception) {
            error = said(e)
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(tr("Plan it together")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (g.mine) {
                    Text(tr("People on your Tudu who can see and change this plan. You can give them tasks."), style = Type.small, color = paper.muted)
                    val planning = g.members.filter { !it.owner }.map { it.user_id.toString() }
                    val others = people?.filter { x -> g.members.none { it.me && it.user_id == x.id } }
                    if (others != null && others.isEmpty()) Text(tr("There's nobody else on your Tudu yet. An admin can add people in Settings."), style = Type.small, color = paper.muted)
                    Chips(others.orEmpty().map { it.id.toString() to it.username }, planning) { ids ->
                        p.act("PUT", "members", "user_ids" to ids.map { it.toLong() }, tasks = true)
                    }
                } else Text(tr("{username} made this plan, and you plan along.", "username" to (g.members.find { it.owner }?.username ?: tr("Someone else"))) + " " + tr("If you leave, your tasks go back."), style = Type.body, color = paper.text)
                error?.let { Text(it, style = Type.small, color = paper.danger) }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(tr("Done")) } },
        dismissButton = {
            if (!g.mine) TextButton(onClick = {
                scope.launch {
                    try {
                        Gather.inTurn { Tudu.api.gatheringSend(g.id, "leave"); Gather.remove(g.id) }
                        Tudu.syncSoon(context, 0)
                        onLeft()
                    } catch (e: Exception) {
                        error = said(e)
                    }
                }
            }) { Text(tr("Leave"), color = paper.danger) }
        },
    )
}

// ---------- To do ----------

internal fun LazyListScope.todoPart(p: GatherEditor, showDone: Boolean, onShowDone: () -> Unit) {
    val g = p.g
    val tasks = p.data.tasks.filter { it.parent_id == null && it.gathering_id == g.id }
    // The plan is a time line: first what comes first.
    val open = sortTasks(tasks.filter { !it.done }).sortedBy { it.due_date ?: "9" }
    val done = tasks.filter { it.done }.sortedByDescending { it.done_at }
    val all = tasks.size + g.others_tasks.size
    item("todohead") { SectionHead(if (all == 0) tr("To do") else tr("To do · {done} of {all} done", "done" to done.size + g.others_tasks.count { it.done }, "all" to all)) }
    item("todoadd") { TaskQuickAdd(tr("Add something to do"), askDate = true) { t, picked -> p.actions.quickAdd(t, gatheringId = g.id, picked = picked) } }
    taskItems(open, p.data, p.h, showDate = true, showProject = false, keyPrefix = "o")
    if (done.isNotEmpty()) item("tododone") {
        Text(
            if (showDone) tr("Hide {count} done", "count" to done.size) else tr("Show {count} done", "count" to done.size), style = Type.handSmall, color = LocalPaper.current.muted,
            modifier = Modifier.clickable(onClick = onShowDone).padding(12.dp),
        )
    }
    if (showDone) taskItems(done, p.data, p.h, showProject = false, keyPrefix = "d")
    if (g.members.size < 2) return
    val people = g.members.map { it.user_id to if (it.me) tr("You") else it.username }
    if (g.others_tasks.isNotEmpty()) heading("othershead", tr("The others"))
    items(g.others_tasks.sortedBy { it.done }, key = { tickKey("ot", it.id, it.done) }) { t ->
        val paper = LocalPaper.current
        Line(onClick = {}) {
            TickBox(t.done, 0) { p.act("PATCH", "tasks/${t.id}", "done" to !t.done, tasks = true) }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                EmojiText(t.title, style = Type.body, color = if (t.done) paper.muted else paper.text)
                Dates.parse(t.due_date)?.let { Text(Dates.relative(it), style = Type.small, color = paper.muted) }
            }
            Choice(t.username, people) { p.act("PATCH", "tasks/${t.id}", "user_id" to it, tasks = true) }
        }
    }
    // A task that isn't on the server yet (id below 0) can't be given away.
    val mine = open.filter { it.id > 0 }
    if (mine.isNotEmpty()) item("give") {
        Row(Modifier.padding(vertical = 6.dp)) {
            PaperButton(tr("Give a task to someone…")) {
                p.show { e, close ->
                    var task by remember { mutableStateOf(mine.first()) }
                    var to by remember { mutableStateOf(e.g.members.first { !it.me }) }
                    EditDialog(tr("Give a task away"), true, onDismiss = close, onSave = { e.act("PATCH", "tasks/${task.id}", "user_id" to to.user_id, tasks = true) }) {
                        Choice(task.title.take(30), mine.map { it to it.title }) { task = it }
                        Choice(tr("To {to}", "to" to to.username), e.g.members.filter { !it.me }.map { it to it.username }) { to = it }
                    }
                }
            }
        }
    }
}

// ---------- Checklists ----------

/** Checklists of your own: "The morning of", "Ask the venue". */
internal fun LazyListScope.listsPart(p: GatherEditor) {
    val g = p.g
    item("listshead") { SectionHead(tr("Checklists")) }
    g.lists.forEach { l ->
        item("li${l.id}") {
            val paper = LocalPaper.current
            val left = l.checks.filter { !it.done }.sumOf { it.minutes ?: 0 }
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = tr("Change the checklist")) { p.show { e, close -> ChecklistDialog(e, l, close) } }.padding(top = 12.dp, bottom = 4.dp, start = 6.dp, end = 12.dp)) {
                EmojiText(l.title, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text, modifier = Modifier.weight(1f))
                Text(
                    listOfNotNull(tr("{done} of {count}", "done" to l.checks.count { it.done }, "count" to l.checks.size).takeIf { l.checks.isNotEmpty() }, tr("{l} left", "l" to Dates.duration(left)).takeIf { left > 0 }).joinToString(" · "),
                    style = Type.small, color = paper.muted,
                )
            }
        }
        items(l.checks.sortedBy { it.done }, key = { tickKey("ch", it.id, it.done) }) { c ->
            val paper = LocalPaper.current
            Line(onClick = { p.show { e, close -> CheckDialog(e, l, c, close) } }) {
                TickBox(c.done, 0) { p.put("checks", c.id, "done" to !c.done) }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    EmojiText(c.title, style = Type.body, color = if (c.done) paper.muted else paper.text)
                    val facts = listOf(Dates.duration(c.minutes), c.who, c.note).filter { !it.isNullOrBlank() }
                    if (facts.isNotEmpty()) EmojiText(facts.joinToString(" · "), style = Type.small, color = paper.muted)
                }
                Dates.time(c.time)?.let { Text(it, style = Type.handSmall, color = paper.pen, modifier = Modifier.padding(end = 10.dp)) }
            }
        }
        // "Put chairs out 10:00 20m", as with tasks.
        item("la${l.id}") {
            QuickAdd(tr("Put chairs out 10:00 20m")) {
                val x = parseQuick(it)
                p.put("checks", 0, "list_id" to l.id, "title" to (listOf(x.title) + x.labels.map { t -> "#$t" }).joinToString(" ").take(300), "time" to x.dueTime, "minutes" to x.durationMin)
            }
        }
    }
    addButton("listnew", tr("New checklist")) {
        p.show { e, close -> NameDialog(tr("New checklist"), "", tr("Such as “The morning of” or “Questions for the venue”."), close) { e.put("lists", 0, "title" to it) } }
    }
}

@Composable
private fun ChecklistDialog(p: GatherEditor, l: GatheringChecklist, close: () -> Unit) {
    var title by remember { mutableStateOf(l.title) }
    EditDialog(tr("Checklist"), title.isNotBlank(), onDismiss = close, onSave = { p.put("lists", l.id, "title" to title.trim()) }, onRemove = { p.remove("lists", l.id) }) {
        EventField(title, tr("Name")) { title = it.take(100) }
        if (l.checks.isNotEmpty()) Hint(if (l.checks.size == 1) tr("Remove takes its line away too.") else tr("Remove takes its {n} lines away too.", "n" to l.checks.size))
    }
}

/** How long something takes: 45, 45m or 1h30. */
@Composable
private fun LengthField(value: String, onChange: (String) -> Unit) = EventField(value, tr("How long, such as 45m or 1h30")) { onChange(it.take(12)) }

private fun okLength(text: String) = text.isBlank() || readLength(text) != null

private fun Gathering.people() = (members.map { it.username } + guests.map { it.name }).distinct()

@Composable
private fun CheckDialog(p: GatherEditor, l: GatheringChecklist, c: GatheringCheck, close: () -> Unit) {
    val g = p.g
    var title by remember { mutableStateOf(c.title) }
    var at by remember { mutableStateOf(time(c.time)) }
    var length by remember { mutableStateOf(Dates.duration(c.minutes) ?: "") }
    var who by remember { mutableStateOf(c.who) }
    var note by remember { mutableStateOf(c.note) }
    var on by remember { mutableStateOf(l) }
    EditDialog(
        l.title, title.isNotBlank() && okLength(length), onDismiss = close, onRemove = { p.remove("checks", c.id) },
        onSave = {
            p.put("checks", c.id, "title" to title.trim(), "time" to at?.hhmm(), "minutes" to readLength(length), "who" to who.trim(), "note" to note.trim(), "list_id" to on.id)
        },
    ) {
        EventField(title, tr("What")) { title = it.take(300) }
        TimeField(at, tr("Pick a time"), tr("At"), LocalTime.of(10, 0)) { at = it }
        LengthField(length) { length = it }
        FieldWithChoices(who, tr("Who does it"), g.people()) { who = it.take(200) }
        EventField(note, tr("Note")) { note = it.take(500) }
        if (g.lists.size > 1) Choice(tr("On {on}", "on" to on.title), g.lists.map { it to it.title }) { on = it }
        val now = g.lists.find { it.id == l.id }?.checks.orEmpty()
        val i = now.indexOfFirst { it.id == c.id }
        // Between the two lines it moves past.
        fun move(by: Int) {
            val past = now[i + by].position
            p.put("checks", c.id, "position" to (past + (now.getOrNull(i + 2 * by)?.position ?: (past + 2 * by))) / 2)
        }
        if (now.size > 1 && i >= 0) Flow {
            if (i > 0) PaperButton(tr("Move up")) { move(-1) }
            if (i < now.size - 1) PaperButton(tr("Move down")) { move(1) }
        }
    }
}

// ---------- Guests and the invitation ----------

internal fun LazyListScope.guestsPart(p: GatherEditor) {
    val g = p.g
    item("guesthead") { SectionHead(g.guestLine().let { if (it.isEmpty()) tr("Guests") else tr("Guests · {n}", "n" to it) }) }
    item("guestadd") { QuickAdd(tr("Add a guest")) { p.put("guests", 0, "name" to it.trim().take(200)) } }
    items(g.guests, key = { "gu" + it.id }) { x ->
        val paper = LocalPaper.current
        Line(onClick = { p.show { e, close -> GuestDialog(e, x, close) } }) {
            Column(Modifier.weight(1f).padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(if (x.people > 1) "${x.name}  × ${x.people}" else x.name, style = Type.body, color = if (x.reply == "no") paper.muted else paper.text)
                if (x.diet.isNotEmpty()) Flow { x.diet.forEach { Tag(DIETS[it] ?: it, paper.prio[2]) } }
                listOf(x.note, x.answer, if (x.message.isBlank()) "" else "“${x.message}”").filter { it.isNotBlank() }
                    .forEach { Text(it, style = Type.small, color = paper.muted) }
            }
            ReplyChip(x) { r -> p.put("guests", x.id, "reply" to r) }
            Spacer(Modifier.width(8.dp))
        }
    }
}

@Composable
private fun GuestDialog(p: GatherEditor, x: GatheringGuest, close: () -> Unit) {
    val g = p.g
    val context = LocalContext.current
    var name by remember { mutableStateOf(x.name) }
    var people by remember { mutableStateOf(x.people.toString()) }
    var note by remember { mutableStateOf(x.note) }
    var diet by remember { mutableStateOf(x.diet) }
    val n = people.trim().toIntOrNull()
    EditDialog(
        tr("Guest"), name.isNotBlank() && n != null && n in 1..500, onDismiss = close,
        onSave = { p.put("guests", x.id, "name" to name.trim(), "people" to n, "note" to note.trim(), "diet" to diet) },
        onRemove = { p.remove("guests", x.id) },
    ) {
        EventField(name, tr("Name")) { name = it.take(200) }
        EventField(people, tr("How many people"), number = true) { people = it }
        Chips(DIETS.toList(), diet) { diet = it }
        EventField(note, tr("Note")) { note = it.take(500) }
        if (g.link != null && g.has(GatheringPart.Invite) && x.key.isNotEmpty()) PaperButton(tr("Send their own link")) {
            shareLink(context, g.title, g.inviteUrl(Tudu.prefs.server, x))
        }
    }
}

/** The phone's own share menu. */
private fun shareLink(context: Context, title: String, url: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, url)
    context.startActivity(Intent.createChooser(send, title))
}

private fun copyLink(context: Context, title: String, url: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(title, url))
    Toast.makeText(context, tr("Link copied"), Toast.LENGTH_SHORT).show()
}

/** A link to a page that others open without an account: to copy, or to send from the phone's own share menu. */
@Composable
fun ShareLink(url: String, title: String, onSee: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
        Text(url, style = Type.small, color = paper.muted)
        Flow(Modifier.padding(top = 6.dp)) {
            PaperButton(tr("Send…")) { shareLink(context, title, url) }
            PaperButton(tr("Copy link")) { copyLink(context, title, url) }
            PaperButton(tr("See it"), onClick = onSee)
        }
    }
}

internal fun LazyListScope.invitePart(p: GatherEditor) {
    val g = p.g
    item("invhead") { SectionHead(tr("Invitation")) }
    item("invlink") {
        val context = LocalContext.current
        if (g.link != null) Column {
            val url = g.inviteUrl(Tudu.prefs.server)
            ShareLink(url, g.title) { p.openWeb(context, url) }
            Hint(tr("Anyone with this link can see the invitation and answer; the answers land in your guest list. To send a guest a link that knows who they are, tap their name."))
        } else Column {
            Hint(tr("Guests open a page without an account and answer there. Nothing is shared until you make the link."))
            PaperButton(tr("Make the link")) { p.act("POST", "link") }
        }
    }
    item("invtext") {
        val paper = LocalPaper.current
        Column(Modifier.fillMaxWidth().clickable(onClickLabel = tr("Change the invitation")) { p.show { e, close -> InviteDialog(e, close) } }.padding(6.dp)) {
            if (g.invite_host.isNotBlank()) Text(tr("From {owner}", "owner" to g.invite_host), style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
            Text(g.invite_text.ifBlank { tr("Write what the invitation says…") }, style = Type.body, color = if (g.invite_text.isBlank()) paper.muted else paper.text)
            val asks = listOfNotNull(
                Dates.parse(g.answer_by)?.let { tr("Answer by {day}", "day" to day(it)) }, tr("how many are coming").takeIf { g.ask_people }, tr("allergies").takeIf { g.ask_diet },
                g.invite_question.ifBlank { null }, tr("shows who's coming").takeIf { g.show_guests }, tr("shows the programme").takeIf { g.show_programme },
            )
            if (asks.isNotEmpty()) Text(asks.joinToString(" · "), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 2.dp))
        }
    }
    if (g.first == null) {
        heading("votehead", tr("Vote for a day"))
        item("votehint") { Hint(tr("Add a few days that suit you. Guests say which ones they can.")) }
        addButton("voteadd", tr("Add a day")) {
            p.show { e, close ->
                var d by remember { mutableStateOf<LocalDate?>(null) }
                var t by remember { mutableStateOf<LocalTime?>(null) }
                EditDialog(tr("A day to vote for"), d != null, onDismiss = close, onSave = { e.put("dates", 0, "day" to d, "time" to t?.hhmm()) }) {
                    DateField(d, tr("Pick a day"), "", null) { d = it }
                    TimeField(t, tr("A time, if you know it"), tr("At"), LocalTime.of(18, 0)) { t = it }
                }
            }
        }
        val most = g.dates.maxOfOrNull { it.yes.size } ?: 0
        items(g.dates, key = { "vo" + it.id }) { d -> VoteLine(p, d, best = most > 0 && d.yes.size == most) }
    }
}

@Composable
private fun VoteLine(p: GatherEditor, d: GatheringDate, best: Boolean) {
    val paper = LocalPaper.current
    val name = Dates.parse(d.day)?.let { "${shortDay(it).take(3)}, ${day(it)}" } ?: d.day
    Line(onClick = {
        p.show { e, close ->
            AlertDialog(
                onDismissRequest = close,
                title = { Text(name) },
                text = { Text(tr("Pick this day for {g}? The vote ends, and the tasks get their days.", "g" to e.g.title)) },
                confirmButton = { TextButton(onClick = { close(); e.act("POST", "dates/${d.id}/pick", tasks = true) }) { Text(tr("Pick this day")) } },
                dismissButton = {
                    Row {
                        TextButton(onClick = { close(); e.remove("dates", d.id) }) { Text(tr("Remove"), color = LocalPaper.current.danger) }
                        TextButton(onClick = close) { Text(tr("Cancel")) }
                    }
                },
            )
        }
    }) {
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(listOfNotNull(name, Dates.time(d.time)).joinToString(", "), style = Type.body, color = paper.text)
            listOf(tr("Yes") to d.yes, tr("Maybe") to d.maybe, tr("No") to d.no).filter { it.second.isNotEmpty() }
                .forEach { (word, names) -> Text("$word: ${names.joinToString(", ")}", style = Type.small, color = paper.muted) }
        }
        Tag(tr("{count} yes", "count" to d.yes.size), if (best) COMING else paper.borderStrong)
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
private fun InviteDialog(p: GatherEditor, close: () -> Unit) {
    val g = p.g
    var host by remember { mutableStateOf(g.invite_host) }
    var text by remember { mutableStateOf(g.invite_text) }
    var question by remember { mutableStateOf(g.invite_question) }
    var by by remember { mutableStateOf(Dates.parse(g.answer_by)) }
    var people by remember { mutableStateOf(g.ask_people) }
    var diet by remember { mutableStateOf(g.ask_diet) }
    var guests by remember { mutableStateOf(g.show_guests) }
    var programme by remember { mutableStateOf(g.show_programme) }
    var stopping by remember { mutableStateOf(false) }
    EditDialog(tr("The invitation"), true, onDismiss = close, onSave = {
        p.change(
            "invite_host" to host.trim(), "invite_text" to text.trim(), "invite_question" to question.trim(), "answer_by" to by,
            "ask_people" to people, "ask_diet" to diet, "show_guests" to guests, "show_programme" to programme,
        )
    }) {
        EventField(host, tr("Who is inviting")) { host = it.take(100) }
        EventField(text, tr("What it says"), lines = 3) { text = it.take(5000) }
        DateField(by, tr("Answer by…"), tr("Answer by"), g.first) { by = it }
        SwitchLine(tr("Ask how many are coming"), people) { people = it }
        SwitchLine(tr("Ask about allergies"), diet) { diet = it }
        SwitchLine(tr("Show who's coming"), guests) { guests = it }
        if (g.has(GatheringPart.Programme)) SwitchLine(tr("Show the programme"), programme) { programme = it }
        EventField(question, tr("A question of your own")) { question = it.take(300) }
        if (g.link != null) TextButton(onClick = { if (stopping) { close(); p.act("DELETE", "link") } else stopping = true }) {
            Text(if (stopping) tr("Tap again: the link stops for everyone") else tr("Stop the link…"), color = LocalPaper.current.danger)
        }
    }
}

// ---------- Programme, travel and places ----------

/** Programme and, for trips, travel and places. They share one list, so a flight stands between breakfast and the museum. */
internal fun LazyListScope.programmePart(p: GatherEditor) {
    val g = p.g
    val trip = g.has(GatheringPart.Trip)
    val days = g.days
    val (ideas, planned) = g.moments.partition { it.idea }
    item("proghead") { SectionHead(if (trip) tr("Day by day") else tr("Programme")) }
    addButton("progadd", if (trip) tr("Flight, hotel, museum…") else tr("Add to the programme")) {
        p.show { e, close -> MomentDialog(e, GatheringMoment(0, "", day = days.firstOrNull()?.toString()), close) }
    }
    planned.groupBy { if (days.isNotEmpty()) it.day ?: g.start_date.orEmpty() else "" }.toSortedMap().forEach { (key, list) ->
        Dates.parse(key)?.let { d ->
            // Where you sleep that night.
            val stay = planned.find { it.kind == "stay" && (it.day ?: g.start_date.orEmpty()) < key && (it.end_day ?: "") > key }
            heading("day$key", "${Dates.dayTitle(d)}, ${day(d)}" + (stay?.let { " · 🛏️ ${it.title}" } ?: ""))
        }
        items(list.sortedBy { it.done }, key = { tickKey("mo", it.id, it.done) }) { MomentLine(p, it) }
    }
    if (!trip) return
    heading("ideahead", tr("Ideas for the trip"))
    item("ideaadd") { QuickAdd(tr("Places to see and eat; pick a day later")) { p.put("moments", 0, "title" to it.trim().take(300), "kind" to "place", "idea" to true) } }
    items(ideas, key = { "mo" + it.id }) { MomentLine(p, it) }
}

@Composable
private fun MomentLine(p: GatherEditor, m: GatheringMoment) {
    val g = p.g
    val paper = LocalPaper.current
    val context = LocalContext.current
    Line(onClick = { p.show { e, close -> MomentDialog(e, m, close) } }) {
        if (!m.idea) TickBox(m.done, 0) { p.put("moments", m.id, "done" to !m.done) }
        if (!m.idea) Text(Dates.time(m.time) ?: "", style = Type.handSmall, color = paper.pen, modifier = Modifier.width(74.dp).padding(start = 2.dp))
        MomentKind.of(m.kind)?.let { EmojiIcon(it.icon, Type.body.fontSize, Modifier.padding(horizontal = 6.dp)) }
        Column(Modifier.weight(1f).padding(start = if (m.idea && m.kind.isEmpty()) 6.dp else 0.dp)) {
            EmojiText(m.title, style = Type.body, color = if (m.done) paper.muted else paper.text)
            val ends = listOfNotNull(
                m.end_day?.takeIf { it != (m.day ?: g.start_date) }?.let { Dates.parse(it) }?.let { shortDay(it) }, Dates.time(m.end_time),
            ).joinToString(", ")
            val facts = listOf(if (m.minutes != null && m.kind != "stay") Dates.duration(m.minutes)!! else if (ends.isEmpty()) "" else tr("until {text}", "text" to ends), m.who, if (m.ref.isBlank()) "" else tr("Booking {ref}", "ref" to m.ref), m.note).filter { it.isNotBlank() }
            if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = Type.small, color = paper.muted)
            if (m.place.isNotBlank() || m.url.isNotBlank()) Flow {
                if (m.place.isNotBlank()) LinkText(m.place, tr("Show on a map")) { p.openMap(context, m.place) }
                if (m.url.isNotBlank()) LinkText(tr("Link"), tr("Open the link")) { p.openWeb(context, m.url) }
            }
        }
        if (m.idea) {
            val days = g.days
            if (days.isEmpty()) PaperButton(tr("Do it")) { p.put("moments", m.id, "idea" to false) }
            else Choice(tr("Day"), days.map { it to shortDay(it) }) { p.put("moments", m.id, "idea" to false, "day" to it) }
        }
    }
}

@Composable
private fun MomentDialog(p: GatherEditor, m: GatheringMoment, close: () -> Unit) {
    val g = p.g
    val trip = g.has(GatheringPart.Trip)
    val days = g.days
    var title by remember { mutableStateOf(m.title) }
    var kind by remember { mutableStateOf(m.kind) }
    var on by remember { mutableStateOf(Dates.parse(m.day) ?: g.first) }
    var at by remember { mutableStateOf(time(m.time)) }
    var endDay by remember { mutableStateOf(Dates.parse(m.end_day)) }
    var endAt by remember { mutableStateOf(time(m.end_time)) }
    var length by remember { mutableStateOf(Dates.duration(m.minutes) ?: "") }
    var who by remember { mutableStateOf(m.who) }
    var place by remember { mutableStateOf(m.place) }
    var ref by remember { mutableStateOf(m.ref) }
    var url by remember { mutableStateOf(m.url) }
    var note by remember { mutableStateOf(m.note) }
    val stay = kind == "stay"
    // A flight or a stay ends on a day and at a time; everything else just takes a while.
    val away = trip && (stay || endDay != null || m.minutes == null && m.end_time != null)
    EditDialog(
        if (trip) tr("Travel and places") else tr("Programme"), title.isNotBlank() && (away || okLength(length)), onDismiss = close,
        onSave = {
            p.put(
                "moments", m.id, "title" to title.trim(), "kind" to kind, "time" to at?.hhmm(),
                "day" to if (days.isNotEmpty() && !m.idea) on else Dates.parse(m.day),
                "end_day" to endDay, "end_time" to if (away) endAt?.hhmm() else null, "minutes" to if (away) null else readLength(length), "who" to who.trim(), "place" to place.trim(), "ref" to ref.trim(), "url" to url.trim(), "note" to note.trim(),
            )
        },
        onRemove = if (m.id == 0L) null else ({ p.remove("moments", m.id) }),
    ) {
        if (trip) Choice(
            MomentKind.of(kind)?.let { "${it.icon} ${it.label}" } ?: tr("What is it"), MomentKind.entries.map { it.key to "${it.icon} ${it.label}" } + ("" to tr("Something else")),
        ) { kind = it }
        EventField(title, tr("What happens")) { title = it.take(300) }
        if (!m.idea) {
            if (days.isNotEmpty()) Choice(on?.let { shortDay(it) } ?: tr("Which day"), days.map { it to shortDay(it) }) { on = it }
            TimeField(at, tr("Pick a time"), tr("At"), LocalTime.of(18, 0)) { at = it }
            if (trip) DateField(endDay, if (stay) tr("Check out on…") else tr("Ends another day…"), if (stay) tr("Check out") else tr("Ends"), on) { endDay = it }
            if (!away) LengthField(length) { length = it }
            else TimeField(endAt, if (stay) tr("Check out at…") else tr("Ends at…"), if (stay) tr("Check out at") else tr("Ends at"), at ?: LocalTime.of(12, 0)) { endAt = it }
        }
        if (!m.idea) FieldWithChoices(who, tr("Who sees to it"), g.people()) { who = it.take(200) }
        EventField(place, tr("Where")) { place = it.take(300) }
        if (trip) EventField(ref, tr("Booking number")) { ref = it.take(100) }
        EventField(url, tr("Link")) { url = it.take(1000) }
        EventField(note, tr("Note")) { note = it.take(500) }
        if (m.time != null && !m.idea && m.id != 0L) {
            Hint(tr("Running late? Move this and what comes after:"))
            Flow {
                listOf(-15, 5, 15, 30, 60).forEach { n ->
                    PaperButton(if (n > 0) tr("+{n} min", "n" to n) else tr("−{n} min", "n" to -n)) { close(); p.act("POST", "moments/${m.id}/shift", "minutes" to n) }
                }
            }
        }
        if (trip && !m.idea && m.id != 0L) TextButton(onClick = { close(); p.put("moments", m.id, "idea" to true, "day" to null, "time" to null) }) { Text(tr("Back to ideas")) }
    }
}

// ---------- Menu ----------

internal fun LazyListScope.menuPart(p: GatherEditor) {
    val g = p.g
    item("menuhead") { SectionHead(tr("Menu")) }
    addButton("menuadd", tr("Add a dish")) { p.show { e, close -> DishDialog(e, GatheringDish(0, "", course = "main"), close) } }
    COURSES.forEach { (course, label) ->
        val dishes = g.dishes.filter { it.course == course }
        if (dishes.isEmpty()) return@forEach
        heading("course$course", label)
        items(dishes, key = { "di" + it.id }) { d ->
            val paper = LocalPaper.current
            val context = LocalContext.current
            Line(onClick = { p.show { e, close -> DishDialog(e, d, close) } }) {
                Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    EmojiText(d.title, style = Type.body, color = paper.text)
                    if (d.clashes.isNotEmpty()) Text(
                        tr("Not for") + " " + d.clashes.joinToString(", ") { "${it.name} (${it.avoids.joinToString(", ")})" }, style = Type.small, color = paper.danger,
                    )
                    if (d.note.isNotBlank()) Text(d.note, style = Type.small, color = paper.muted)
                }
                if (d.url.isNotBlank()) LinkText(tr("Recipe"), tr("Open the recipe")) { p.openWeb(context, d.url) }
                Spacer(Modifier.width(8.dp))
            }
        }
    }
    if (g.dishes.isEmpty()) return
    val notes = g.guests.filter { it.note.isNotBlank() && it.reply != "no" }
    if (notes.isNotEmpty()) item("menunotes") { Hint(tr("Also check what guests wrote themselves") + ": " + notes.joinToString(". ") { "${it.name}: ${it.note}" }) }
    item("menubuttons") {
        Flow(Modifier.padding(vertical = 8.dp)) {
            TimeField(time(g.serve_time), Dates.time(g.start_time)?.let { tr("Served at {n}", "n" to it) } ?: tr("Served at…"), tr("Served at"), time(g.start_time) ?: LocalTime.of(18, 0)) {
                p.change("serve_time" to it?.hhmm())
            }
            if (g.has(GatheringPart.Supplies) && g.dishes.any { it.ingredients.isNotBlank() }) PaperButton(tr("Ingredients to “To get and bring”")) { p.act("POST", "shopping") }
        }
    }
    if (g.cooking.isNotEmpty()) heading("cookhead", tr("In the kitchen"))
    itemsIndexed(g.cooking, key = { i, _ -> "co$i" }) { _, s ->
        val paper = LocalPaper.current
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp)) {
            Text(s.whenText(), style = Type.handSmall, color = paper.pen, modifier = Modifier.width(104.dp).padding(end = 8.dp))
            EmojiText(s.text, style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun DishDialog(p: GatherEditor, d: GatheringDish, close: () -> Unit) {
    var title by remember { mutableStateOf(d.title) }
    var course by remember { mutableStateOf(d.course) }
    var contains by remember { mutableStateOf(d.contains) }
    var prep by remember { mutableStateOf(d.prep_min?.toString() ?: "") }
    var cook by remember { mutableStateOf(d.cook_min?.toString() ?: "") }
    var rest by remember { mutableStateOf(d.rest_min?.toString() ?: "") }
    var ingredients by remember { mutableStateOf(d.ingredients) }
    var url by remember { mutableStateOf(d.url) }
    var note by remember { mutableStateOf(d.note) }
    fun minutes(text: String) = text.trim().toIntOrNull()?.takeIf { it in 0..2880 }
    val ok = listOf(prep, cook, rest).all { it.isBlank() || minutes(it) != null }
    EditDialog(
        tr("Dish"), title.isNotBlank() && ok, onDismiss = close,
        onSave = {
            p.put(
                "dishes", d.id, "title" to title.trim(), "course" to course, "contains" to contains, "prep_min" to minutes(prep), "cook_min" to minutes(cook),
                "rest_min" to minutes(rest), "ingredients" to ingredients.trim(), "url" to url.trim(), "note" to note.trim(),
            )
        },
        onRemove = if (d.id == 0L) null else ({ p.remove("dishes", d.id) }),
    ) {
        EventField(title, tr("Dish")) { title = it.take(200) }
        Choice(COURSES.toMap()[course] ?: tr("Other"), COURSES) { course = it }
        Text(tr("Contains"), style = Type.label, color = LocalPaper.current.text)
        Chips(CONTAINS.map { it to it }, contains) { contains = it }
        EventField(prep, tr("Work, minutes"), number = true) { prep = it }
        EventField(cook, tr("On the heat, minutes"), number = true) { cook = it }
        EventField(rest, tr("Rest or cool, minutes"), number = true) { rest = it }
        EventField(ingredients, tr("Ingredients, one per line"), lines = 3) { ingredients = it.take(5000) }
        EventField(url, tr("Recipe link")) { url = it.take(1000) }
        EventField(note, tr("Note")) { note = it.take(1000) }
    }
}

// ---------- To get and bring, and packing ----------

internal fun LazyListScope.suppliesPart(p: GatherEditor) {
    val g = p.g
    val total = g.supplies.sumOf { it.cost ?: 0.0 }
    val left = g.supplies.count { !it.done }
    val tally = listOfNotNull(tr("{l} left", "l" to left).takeIf { g.supplies.isNotEmpty() }, g.money(total).takeIf { total > 0 })
    item("supplyhead") { SectionHead((listOf(tr("To get and bring")) + tally).joinToString(" · ")) }
    item("supplyadd") { QuickAdd(tr("Food, drinks, decorations…")) { p.put("supplies", 0, "title" to it.trim().take(300)) } }
    items(g.supplies.sortedBy { it.done }, key = { tickKey("su", it.id, it.done) }) { s ->
        val paper = LocalPaper.current
        Line(onClick = { p.show { e, close -> SupplyDialog(e, s, close) } }) {
            TickBox(s.done, 0) { p.put("supplies", s.id, "done" to !s.done) }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                EmojiText(s.title, style = Type.body, color = if (s.done) paper.muted else paper.text)
                val facts = listOfNotNull(
                    s.amount.ifBlank { null },
                    tr("Brought by {who}", "who" to s.who).takeIf { s.who.isNotBlank() },
                    tr("🙋 Guests can pick this").takeIf { s.wanted && s.who.isBlank() && g.has(GatheringPart.Invite) },
                    tr("Paid by {paid_by}", "paid_by" to s.paid_by).takeIf { s.paid_by.isNotBlank() && g.has(GatheringPart.Split) },
                )
                if (facts.isNotEmpty()) EmojiText(facts.joinToString(" · "), style = Type.small, color = paper.muted)
            }
            s.cost?.let { Text(g.money(it), style = Type.small, color = paper.muted) }
            Spacer(Modifier.width(8.dp))
        }
    }
    // What someone brings needn't be bought.
    val buy = g.supplies.filter { !it.done && it.who.isBlank() }.map { io.github.mikamakescode.tudu.data.ShopLine(it.title, it.amount) }
    if (buy.isNotEmpty()) item("supplyshop") {
        ToShopping(buy, g.title, if (buy.size < left) tr("What nobody brings to the shopping list") else tr("These to the shopping list"), Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun SupplyDialog(p: GatherEditor, s: GatheringSupply, close: () -> Unit) {
    val g = p.g
    var title by remember { mutableStateOf(s.title) }
    var much by remember { mutableStateOf(s.amount) }
    var who by remember { mutableStateOf(s.who) }
    var cost by remember { mutableStateOf(s.cost?.let { num(it) } ?: "") }
    var wanted by remember { mutableStateOf(s.wanted) }
    var paidBy by remember { mutableStateOf(s.paid_by) }
    EditDialog(
        tr("To get or bring"), title.isNotBlank() && okAmount(cost), onDismiss = close,
        onSave = { p.put("supplies", s.id, "title" to title.trim(), "amount" to much.trim(), "who" to who.trim(), "cost" to amount(cost), "wanted" to wanted, "paid_by" to paidBy) },
        onRemove = { p.remove("supplies", s.id) },
    ) {
        EventField(title, tr("What")) { title = it.take(300) }
        EventField(much, tr("How much")) { much = it.take(60) }
        FieldWithChoices(who, tr("Who brings it"), g.guests.map { it.name }) { who = it.take(200) }
        EventField(cost, g.priced(tr("Cost")), number = true) { cost = it }
        PaidBy(g, paidBy) { paidBy = it }
        if (g.has(GatheringPart.Invite)) SwitchLine(tr("Guests can pick this"), wanted, tr("On the invitation")) { wanted = it }
    }
}

private fun okAmount(text: String) = text.isBlank() || amount(text) != null
private fun Gathering.priced(label: String) = if (currency.isEmpty()) label else "$label ($currency)"

/** Who of the people who share the costs paid for something. */
@Composable
private fun PaidBy(g: Gathering, value: String, onPick: (String) -> Unit) {
    if (g.has(GatheringPart.Split) && g.sharers.size > 1)
        Choice(if (value.isEmpty()) tr("Paid by…") else tr("Paid by {value}", "value" to value), listOf("" to tr("Nobody yet")) + g.sharers.map { it to it }, onPick)
}

internal fun LazyListScope.packingPart(p: GatherEditor) {
    val g = p.g
    val left = g.packing.count { !it.done }
    item("packhead") { SectionHead(tr("Packing list") + if (g.packing.isEmpty()) "" else if (left > 0) " · " + tr("{l} left", "l" to left) else " · " + tr("All packed")) }
    item("packadd") { QuickAdd(tr("Add something to pack")) { p.put("packing", 0, "title" to it.trim().take(200)) } }
    items(g.packing.sortedBy { it.done }, key = { tickKey("pa", it.id, it.done) }) { x ->
        val paper = LocalPaper.current
        Line(onClick = { p.show { e, close -> PackDialog(e, x, close) } }) {
            TickBox(x.done, 0) { p.put("packing", x.id, "done" to !x.done) }
            EmojiText(x.title, style = Type.body, color = if (x.done) paper.muted else paper.text, modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
            if (x.who.isNotBlank()) Text(x.who, style = Type.small, color = paper.muted)
            Spacer(Modifier.width(8.dp))
        }
    }
    item("packlists") {
        val context = LocalContext.current
        val lists by Gather.templates.collectAsState()
        Flow(Modifier.padding(vertical = 8.dp)) {
            val packing = lists.filter { it.what == "packing" }
            if (packing.isNotEmpty()) Choice(tr("Add a list"), packing.map { it.key to "${it.icon} ${it.name}${if (it.mine) " " + tr("(yours)") else ""}".trim() }) { p.act("POST", "packing/use", "key" to it) }
            if (g.packing.isNotEmpty()) PaperButton(tr("Save as a list")) {
                p.show { e, close ->
                    NameDialog(tr("Save as a list"), "", tr("Keeps this packing list for other trips."), close) { name ->
                        e.run(false) {
                            gatheringSend(e.g.id, "packing/save", body("name" to name))
                            Gather.loadTemplates(this)
                            Toast.makeText(context, tr("Saved for other trips"), Toast.LENGTH_SHORT).show()
                            null
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PackDialog(p: GatherEditor, x: GatheringPack, close: () -> Unit) {
    var title by remember { mutableStateOf(x.title) }
    var who by remember { mutableStateOf(x.who) }
    EditDialog(
        tr("To pack"), title.isNotBlank(), onDismiss = close,
        onSave = { p.put("packing", x.id, "title" to title.trim(), "who" to who.trim()) }, onRemove = { p.remove("packing", x.id) },
    ) {
        EventField(title, tr("What")) { title = it.take(200) }
        EventField(who, tr("Whose")) { who = it.take(100) }
    }
}

// ---------- Budget, bookings and who owes whom ----------

internal fun LazyListScope.budgetPart(p: GatherEditor) {
    val g = p.g
    val t = g.totals
    val over = g.budget != null && t.expected > g.budget
    item("budgethead") { SectionHead(tr("Budget and bookings")) }
    item("budget") {
        val paper = LocalPaper.current
        Column(Modifier.fillMaxWidth().clickable(onClickLabel = tr("Change the budget")) { p.show { e, close -> BudgetDialog(e, close) } }.padding(6.dp)) {
            if (g.budget == null && t.expected == 0.0) Text(tr("Set a budget…"), style = Type.body, color = paper.muted)
            else Text(
                g.money(t.expected) + (g.budget?.let { " " + tr("of {duration_min}", "duration_min" to g.money(it)) } ?: "") + if (t.paid > 0) " · " + tr("{g} paid", "g" to g.money(t.paid)) else "",
                style = Type.body, color = if (over) paper.danger else paper.text,
            )
            if (g.budget != null && g.budget > 0) Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(paper.border)) {
                Box(Modifier.fillMaxWidth((t.expected / g.budget).toFloat().coerceIn(0f, 1f)).height(6.dp).background(if (over) paper.danger else COMING))
            }
        }
    }
    addButton("costadd", tr("The venue, the caterer…")) { p.show { e, close -> CostDialog(e, GatheringCost(0, ""), close) } }
    items(g.costs, key = { "cs" + it.id }) { c ->
        val paper = LocalPaper.current
        val context = LocalContext.current
        Line(onClick = { p.show { e, close -> CostDialog(e, c, close) } }) {
            Column(Modifier.weight(1f).padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                EmojiText(c.title, style = Type.body, color = if (c.paid) paper.muted else paper.text)
                val due = Dates.parse(c.due_date)
                val tags = if (c.paid) listOf(tr("Paid") to COMING) else listOfNotNull(
                    (tr("Booked") to COMING).takeIf { c.booked },
                    c.deposit?.takeIf { it > 0 }?.let { (if (c.deposit_paid) tr("Deposit paid") else tr("Deposit {g}", "g" to g.money(it))) to paper.borderStrong },
                    due?.let { (if (c.left > 0) tr("{amount} due {day}", "amount" to g.money(c.left), "day" to day(it)) else tr("due {day}", "day" to day(it))) to if (it < Dates.today().plusDays(4)) paper.danger else paper.borderStrong },
                )
                if (tags.isNotEmpty()) Flow { tags.forEach { (text, color) -> Tag(text, color) } }
                if (c.contact.isNotBlank() || c.phone.isNotBlank()) Flow {
                    if (c.contact.isNotBlank()) Text(c.contact, style = Type.small, color = paper.muted)
                    if (c.phone.isNotBlank()) LinkText(c.phone, tr("Call")) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", c.phone, null))) }.onFailure { p.fail(tr("No phone app here")) }
                    }
                }
            }
            (c.actual?.let { g.money(it) } ?: c.estimate?.let { tr("about {g}", "g" to g.money(it)) })?.let { Text(it, style = Type.small, color = paper.muted) }
            Spacer(Modifier.width(8.dp))
        }
    }
    val rows = t.categories.filter { it.estimate > 0 || it.actual > 0 }
    if (rows.size > 1) item("costtable") {
        val paper = LocalPaper.current
        Column(Modifier.padding(horizontal = 6.dp, vertical = 10.dp)) {
            @Composable
            fun row(a: String, b: String, c: String, color: Color = paper.text) = Row(Modifier.padding(vertical = 2.dp)) {
                Text(a, style = Type.small, color = paper.text, modifier = Modifier.weight(1.4f))
                Text(b, style = Type.small, color = paper.text, modifier = Modifier.weight(1f))
                Text(c, style = Type.small, color = color, modifier = Modifier.weight(1f))
            }
            row("", tr("Estimate"), tr("Actual"))
            rows.forEach { c ->
                row(
                    c.category.ifEmpty { tr("Other") }, if (c.estimate > 0) g.money(c.estimate) else "", if (c.actual > 0) g.money(c.actual) else "",
                    if (c.estimate > 0 && c.actual > c.estimate) paper.danger else paper.text,
                )
            }
        }
    }
}

@Composable
private fun BudgetDialog(p: GatherEditor, close: () -> Unit) {
    var budget by remember { mutableStateOf(p.g.budget?.let { num(it) } ?: "") }
    var currency by remember { mutableStateOf(p.g.currency) }
    EditDialog(tr("Budget"), okAmount(budget), onDismiss = close, onSave = { p.change("budget" to amount(budget), "currency" to currency.trim()) }) {
        EventField(budget, tr("Budget"), number = true) { budget = it }
        EventField(currency, tr("Currency, such as kr")) { currency = it.take(10) }
    }
}

@Composable
private fun CostDialog(p: GatherEditor, c: GatheringCost, close: () -> Unit) {
    val g = p.g
    val context = LocalContext.current
    fun text(n: Double?) = n?.let { num(it) } ?: ""
    var title by remember { mutableStateOf(c.title) }
    var category by remember { mutableStateOf(c.category) }
    var estimate by remember { mutableStateOf(text(c.estimate)) }
    var actual by remember { mutableStateOf(text(c.actual)) }
    var deposit by remember { mutableStateOf(text(c.deposit)) }
    var due by remember { mutableStateOf(Dates.parse(c.due_date)) }
    var booked by remember { mutableStateOf(c.booked) }
    var depositPaid by remember { mutableStateOf(c.deposit_paid) }
    var paid by remember { mutableStateOf(c.paid) }
    var paidBy by remember { mutableStateOf(c.paid_by) }
    var contact by remember { mutableStateOf(c.contact) }
    var phone by remember { mutableStateOf(c.phone) }
    var email by remember { mutableStateOf(c.email) }
    var url by remember { mutableStateOf(c.url) }
    var note by remember { mutableStateOf(c.note) }
    EditDialog(
        tr("Cost"), title.isNotBlank() && listOf(estimate, actual, deposit).all { okAmount(it) }, onDismiss = close,
        onSave = {
            val f = arrayOf(
                "title" to title.trim(), "category" to category.trim(), "estimate" to amount(estimate), "actual" to amount(actual), "deposit" to amount(deposit),
                "booked" to booked, "deposit_paid" to depositPaid, "paid" to paid, "paid_by" to paidBy, "contact" to contact.trim(), "phone" to phone.trim(),
                "email" to email.trim(), "url" to url.trim(), "note" to note.trim(),
            )
            // Paying gets a task on that day, with a reminder at nine in the morning.
            val pay = if (due == Dates.parse(c.due_date)) emptyArray() else arrayOf(
                "due_date" to due,
                "remind_at" to due?.takeIf { it >= Dates.today() }?.atTime(9, 0)?.atZone(ZoneId.systemDefault())?.toInstant()?.toString(),
            )
            p.put("costs", c.id, *f, *pay, tasks = true)
        },
        onRemove = if (c.id == 0L) null else ({ p.remove("costs", c.id, tasks = true) }),
    ) {
        EventField(title, tr("What")) { title = it.take(200) }
        FieldWithChoices(category, tr("Category"), (listOf(tr("Venue"), tr("Food and drinks"), tr("Decorations"), tr("Entertainment"), tr("Travel"), tr("Stay##cost")) + g.costs.map { it.category }).filter { it.isNotBlank() }.distinct()) { category = it.take(60) }
        EventField(estimate, g.priced(tr("Estimate")), number = true) { estimate = it }
        EventField(actual, g.priced(tr("Actual price")), number = true) { actual = it }
        EventField(deposit, g.priced(tr("Deposit")), number = true) { deposit = it }
        DateField(due, tr("Pay by… (you get a task)"), tr("Pay by"), null) { due = it }
        SwitchLine(tr("Booked"), booked) { booked = it }
        SwitchLine(tr("Deposit paid"), depositPaid) { depositPaid = it }
        SwitchLine(tr("Paid in full"), paid) { paid = it }
        PaidBy(g, paidBy) { paidBy = it }
        EventField(contact, tr("Contact")) { contact = it.take(200) }
        EventField(phone, tr("Phone")) { phone = it.take(50) }
        EventField(email, tr("Email")) { email = it.take(200) }
        EventField(url, tr("Website")) { url = it.take(1000) }
        if (c.email.isNotBlank() || c.url.isNotBlank()) Flow {
            if (c.email.isNotBlank()) LinkText(tr("Write an email"), tr("Write an email"), Type.body) { p.open(context, "mailto:${Uri.encode(c.email, "@")}", tr("No mail app on this phone")) }
            if (c.url.isNotBlank()) LinkText(tr("Open the website"), tr("Open the website"), Type.body) { p.openWeb(context, c.url) }
        }
        EventField(note, tr("Note")) { note = it.take(1000) }
    }
}

internal fun LazyListScope.splitPart(p: GatherEditor) {
    val g = p.g
    item("splithead") { SectionHead(tr("Split the costs")) }
    item("splitadd") {
        QuickAdd(tr("Who shares the costs? You too")) { text ->
            p.change("sharers" to g.sharers + text.split(',').map { it.trim().take(100) }.filter { it.isNotEmpty() })
        }
    }
    val asGuests = g.guests.map { it.name }.filter { it !in g.sharers }
    if (asGuests.isNotEmpty()) item("splitguests") {
        Row(Modifier.padding(vertical = 6.dp)) { Choice(tr("Add a guest"), asGuests.map { it to it }) { p.change("sharers" to g.sharers + it) } }
    }
    items(g.sharers, key = { "sh$it" }) { n ->
        val paper = LocalPaper.current
        val paid = g.paidBy(n)
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(n, style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
            Text(if (paid > 0) tr("paid {g}", "g" to g.money(paid)) else tr("paid nothing yet"), style = Type.small, color = paper.muted)
            TextButton(onClick = { p.change("sharers" to g.sharers - n) }) { Text(tr("Take off")) }
        }
    }
    if (g.sharers.size < 2) item("splithint") { Hint(tr("Add everyone who shares, yourself too. Then note who paid for each thing.")) }
    else if (g.settle.isEmpty()) item("splithint") { Hint(if (g.sharers.any { g.paidBy(it) > 0 }) tr("All even.") else tr("Nothing paid yet. Tick what has been paid, and by whom.")) }
    else {
        heading("settlehead", tr("To make it even"))
        itemsIndexed(g.settle, key = { i, _ -> "se$i" }) { _, s ->
            val paper = LocalPaper.current
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                Text(tr("{from_name} pays {to_name}", "from_name" to s.from_name, "to_name" to s.to_name), style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
                Text(g.money(s.amount), style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
            }
        }
    }
}

// ---------- Notes ----------

internal fun LazyListScope.notesPart(p: GatherEditor) {
    val g = p.g
    item("notehead") { SectionHead(tr("Notes")) }
    item("note") {
        val paper = LocalPaper.current
        Text(
            g.notes.ifBlank { tr("Ideas, the wifi password, links…") }, style = Type.body, color = if (g.notes.isBlank()) paper.muted else paper.text,
            modifier = Modifier.fillMaxWidth().clickable(onClickLabel = tr("Write")) {
                p.show { e, close ->
                    var notes by remember { mutableStateOf(e.g.notes) }
                    EditDialog(tr("Notes"), true, onDismiss = close, onSave = { e.change("notes" to notes) }) {
                        EventField(notes, tr("Notes"), lines = 6) { notes = it.take(20000) }
                    }
                }
            }.padding(6.dp),
        )
    }
}

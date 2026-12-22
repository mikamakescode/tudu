package io.github.mikamakescode.tudu.ui

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tab
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Api
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.GUEST_REPLIES
import io.github.mikamakescode.tudu.data.Gather
import io.github.mikamakescode.tudu.data.Gathering
import io.github.mikamakescode.tudu.data.GatheringGuest
import io.github.mikamakescode.tudu.data.GatheringKind
import io.github.mikamakescode.tudu.data.GatheringMoment
import io.github.mikamakescode.tudu.data.GatheringSupply
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.countdown
import io.github.mikamakescode.tudu.data.guestLine
import io.github.mikamakescode.tudu.data.isPast
import io.github.mikamakescode.tudu.data.money
import io.github.mikamakescode.tudu.data.num
import io.github.mikamakescode.tudu.data.spent
import io.github.mikamakescode.tudu.data.whenText
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.time.LocalTime

private val GREEN = Color(0xFF3F9B5F)

/** Open a gathering from anywhere, such as its flag in Today. */
val LocalOpenGathering = compositionLocalOf<(Long) -> Unit> { {} }

/** Changes go one at a time: each answer holds the whole gathering, so a late one could undo a newer change. */
private val oneAtATime = Mutex()

private fun body(vararg pairs: Pair<String, Any?>) = JsonObject(fields(*pairs))

private fun amount(text: String): Double? = text.replace(',', '.').trim().toDoubleOrNull()?.takeIf { it >= 0 }

/** The gatherings on a day, as flags under its date. */
@Composable
fun GatheringFlags(list: List<Gathering>) {
    val paper = LocalPaper.current
    val open = LocalOpenGathering.current
    FlowRow(Modifier.padding(top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        list.forEach { g ->
            val shape = RoundedCornerShape(50)
            Row(
                Modifier.clip(shape).background(paper.pen.copy(alpha = 0.10f)).border(BorderStroke(1.5.dp, paper.pen), shape)
                    .clickable { open(g.id) }.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EmojiIcon(g.iconOrKind, 14.sp)
                Spacer(Modifier.width(6.dp))
                EmojiText(g.title, style = Type.small.copy(fontWeight = FontWeight.SemiBold), color = paper.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun GatherScreen(data: Snapshot, status: SyncStatus, onOpen: (Long) -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val all by Gather.list.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var showPast by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        error = try {
            oneAtATime.withLock { Gather.refresh(Tudu.api) }
            null
        } catch (e: Exception) {
            e.message ?: "Couldn't reach the server"
        }
    }
    val (over, ahead) = all.partition { it.status == "cancelled" || it.isPast() }
    val upcoming = ahead.sortedBy { it.start_date ?: "9" }
    val past = over.sortedByDescending { it.start_date ?: "" }

    Page(status, data.outbox.size) {
        item("top") { TopButtons(onSettings = onSettings) }
        item("head") {
            Column(Modifier.padding(top = 18.dp, bottom = 8.dp)) {
                Highlighted(Tab.Gather.title)
                Text("Parties, dinners and trips: who's coming, what to get, and how the day goes.", style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item("new") {
            Row(Modifier.padding(vertical = 6.dp)) { PaperButton("Plan something", icon = Icons.Outlined.Add) { adding = true } }
        }
        error?.let { e -> if (all.isEmpty()) item("err") { Text(e, style = Type.small, color = paper.danger) } }
        if (upcoming.isEmpty() && error == null) item("empty") {
            Text(
                "Nothing planned yet. Start with a birthday, a dinner with friends or a weekend away. The things to do show up in Today and Week once they have a day.",
                style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 12.dp),
            )
        }
        items(upcoming, key = { "g" + it.id }) { g -> GatheringCard(g, data) { onOpen(g.id) } }
        if (past.isNotEmpty()) {
            item("past") {
                Text(
                    "${if (showPast) "Hide" else "Show"} ${past.size} past or cancelled", style = Type.handSmall, color = paper.muted,
                    modifier = Modifier.clickable { showPast = !showPast }.padding(12.dp),
                )
            }
            if (showPast) items(past, key = { "p" + it.id }) { g -> GatheringCard(g, data) { onOpen(g.id) } }
        }
    }
    if (adding) NewGatheringDialog(onDismiss = { adding = false }, onCreated = { adding = false; onOpen(it) })
}

/** A leaf from a tear-off calendar. */
@Composable
private fun DateLeaf(d: LocalDate?) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.width(56.dp).clip(shape).background(paper.bg).border(BorderStroke(1.dp, paper.borderStrong), shape), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            d?.let { Dates.shortMonthDay(it).filter { c -> !c.isDigit() }.trim() } ?: " ", style = Type.small.copy(fontWeight = FontWeight.SemiBold), color = if (d != null) paper.onPen else paper.muted,
            textAlign = TextAlign.Center, maxLines = 1,
            modifier = Modifier.fillMaxWidth().background(if (d != null) paper.pen else paper.borderStrong).padding(vertical = 1.dp),
        )
        Text(d?.dayOfMonth?.toString() ?: "?", style = Type.title.copy(fontSize = 26.sp, lineHeight = 36.sp), color = if (d != null) paper.titleInk else paper.muted)
    }
}

@Composable
private fun GatheringCard(g: Gathering, data: Snapshot, onClick: () -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(12.dp)
    val todo = data.tasks.filter { it.parent_id == null && it.gathering_id == g.id }
    Row(
        Modifier.fillMaxWidth().padding(end = 8.dp, top = 6.dp, bottom = 6.dp).alpha(if (g.status == "cancelled" || g.isPast()) 0.7f else 1f)
            .clip(shape).background(paper.surface).border(BorderStroke(1.dp, paper.border), shape)
            .clickable(onClick = onClick).padding(14.dp),
    ) {
        DateLeaf(g.first)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EmojiIcon(g.iconOrKind, 17.sp)
                Spacer(Modifier.width(6.dp))
                EmojiText(g.title, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
            }
            Text(g.countdown(), style = Type.handSmall, color = paper.pen)
            listOf(
                listOfNotNull(g.whenText().takeIf { g.first != null }, g.place.ifBlank { null }).joinToString(" · "),
                g.guestLine(),
                if (todo.isEmpty()) "" else "${todo.count { it.done }} of ${todo.size} things done",
            ).filter { it.isNotEmpty() }.forEach { Text(it, style = Type.small, color = paper.muted) }
        }
    }
}

@Composable
private fun Field(
    value: String, label: String, modifier: Modifier = Modifier, number: Boolean = false, lines: Int = 1, onChange: (String) -> Unit,
) = OutlinedTextField(
    value, onChange, label = { Text(label) }, singleLine = lines == 1, minLines = lines,
    keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    modifier = modifier.fillMaxWidth(),
)

/** A button that shows the picked day or time, with a way to clear it. */
@Composable
private fun <T> Picked(value: T?, empty: String, show: (T) -> String, onPick: () -> Unit, onClear: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PaperButton(value?.let(show) ?: empty, onClick = onPick)
        if (value != null) TextButton(onClick = onClear) { Text("Clear") }
    }
}

/** The day and time fields, shared by the new and the edit dialog. */
private class WhenState(g: Gathering? = null) {
    var first by mutableStateOf(g?.first)
    var last by mutableStateOf(Dates.parse(g?.end_date))
    var start by mutableStateOf(g?.start_time?.let { runCatching { LocalTime.parse(it) }.getOrNull() })
    var end by mutableStateOf(g?.end_time?.let { runCatching { LocalTime.parse(it) }.getOrNull() })
}

private fun LocalTime.hhmm() = "%02d:%02d".format(java.util.Locale.ROOT, hour, minute)

@Composable
private fun WhenFields(w: WhenState) {
    val context = LocalContext.current
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Picked(w.first, "Pick a day", { Dates.monthDay(it) }, onPick = {
            pickDate(context, w.first) { d ->
                // The last day keeps its distance from the first.
                val from = w.first
                w.last = w.last?.let { l -> if (from != null) l.plusDays(d.toEpochDay() - from.toEpochDay()) else l }?.takeIf { it > d }
                w.first = d
            }
        }, onClear = { w.first = null; w.last = null })
        if (w.first != null) {
            Picked(w.last, "Last day, if more than one", { "Until ${Dates.monthDay(it)}" }, onPick = {
                pickDate(context, w.last ?: w.first!!.plusDays(1)) { d -> w.last = d.takeIf { it > w.first!! } }
            }, onClear = { w.last = null })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Picked(w.start, "Starts at", { "From ${Dates.time(it.hhmm())}" }, onPick = { pickTime(context, w.start ?: LocalTime.of(18, 0)) { w.start = it } }, onClear = { w.start = null })
            Picked(w.end, "Ends at", { "To ${Dates.time(it.hhmm())}" }, onPick = { pickTime(context, w.end ?: LocalTime.of(22, 0)) { w.end = it } }, onClear = { w.end = null })
        }
    }
}

@Composable
private fun NewGatheringDialog(onDismiss: () -> Unit, onCreated: (Long) -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(GatheringKind.Party) }
    var place by remember { mutableStateOf("") }
    var tasks by remember { mutableStateOf(GatheringKind.Party.tasks.joinToString("\n")) }
    val w = remember { WhenState() }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    if (picking) EmojiPicker(icon, "Icon", onPick = { icon = it; picking = false }, onDismiss = { picking = false })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Plan something") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.padding(end = 10.dp).size(52.dp).clip(RoundedCornerShape(12.dp)).background(paper.surface2).clickable { picking = true },
                        contentAlignment = Alignment.Center,
                    ) { EmojiIcon(icon.ifEmpty { kind.icon }, 26.sp) }
                    Field(title, "What are you planning?") { title = it.take(200) }
                }
                FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GatheringKind.entries.forEach { k ->
                        PaperButton(k.label, selected = kind == k) {
                            // Another kind brings its own list to start from, unless the list was changed by hand.
                            if (tasks == kind.tasks.joinToString("\n")) tasks = k.tasks.joinToString("\n")
                            kind = k
                        }
                    }
                }
                WhenFields(w)
                Field(place, "Where", Modifier.padding(top = 6.dp)) { place = it.take(300) }
                Field(tasks, "Things to do, one per line", Modifier.padding(top = 8.dp), lines = 3) { tasks = it }
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val g = oneAtATime.withLock {
                            Tudu.api.createGathering(body(
                                "title" to title.trim(), "icon" to icon, "kind" to kind.key, "place" to place.trim(),
                                "start_date" to w.first, "end_date" to w.last, "start_time" to w.start?.hhmm(), "end_time" to w.end?.hhmm(),
                                "currency" to (Gather.list.value.lastOrNull { it.currency.isNotEmpty() }?.currency ?: ""),
                                "tasks" to tasks.lines().map { it.trim() }.filter { it.isNotEmpty() },
                            )).also { Gather.put(it) }
                        }
                        Tudu.syncNow(context)
                        onCreated(g.id)
                    } catch (e: Exception) {
                        error = e.message ?: "Couldn't reach the server"
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (busy) "Saving…" else "Start planning") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A ruled line in one of the lists; tap to change it. */
@Composable
private fun Line(onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val paper = LocalPaper.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .drawBehind { drawLine(paper.rule, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )
}

@Composable
private fun ReplyChip(guest: GatheringGuest, onPick: (String) -> Unit) {
    val paper = LocalPaper.current
    var open by remember { mutableStateOf(false) }
    val color = when (guest.reply) {
        "yes" -> GREEN
        "maybe", "invited" -> paper.prio[2]
        else -> paper.borderStrong
    }
    val shape = RoundedCornerShape(50)
    Box {
        Text(
            GUEST_REPLIES.toMap()[guest.reply] ?: guest.reply, style = Type.small, color = paper.text,
            modifier = Modifier.clip(shape).background(color.copy(alpha = 0.14f)).border(BorderStroke(1.5.dp, color), shape)
                .clickable(onClickLabel = "Change the answer") { open = true }.padding(horizontal = 12.dp, vertical = 7.dp),
        )
        DropdownMenu(open, onDismissRequest = { open = false }) {
            GUEST_REPLIES.forEach { (key, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; if (key != guest.reply) onPick(key) })
            }
        }
    }
}

/** A dialog with Save, Cancel and, for something that exists, Remove. */
@Composable
private fun EditDialog(title: String, ok: Boolean, onSave: () -> Unit, onRemove: (() -> Unit)? = null, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() } },
        confirmButton = { TextButton(enabled = ok, onClick = { onSave(); onDismiss() }) { Text("Save") } },
        dismissButton = {
            Row {
                if (onRemove != null) TextButton(onClick = { onRemove(); onDismiss() }) { Text("Remove", color = LocalPaper.current.danger) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
fun GatheringScreen(id: Long, data: Snapshot, status: SyncStatus, actions: Actions, h: RowHandlers, onBack: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val all by Gather.list.collectAsState()
    val g = all.find { it.id == id }
    var error by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var budgeting by remember { mutableStateOf(false) }
    var noting by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var guest by remember { mutableStateOf<GatheringGuest?>(null) }
    var supply by remember { mutableStateOf<GatheringSupply?>(null) }
    var moment by remember { mutableStateOf<GatheringMoment?>(null) }

    fun save(work: suspend Api.() -> Gathering) {
        scope.launch {
            error = try {
                oneAtATime.withLock { Gather.put(Tudu.api.work()) }
                null
            } catch (e: Exception) {
                e.message ?: "Couldn't reach the server"
            }
        }
    }
    LaunchedEffect(id) { runCatching { oneAtATime.withLock { Gather.refresh(Tudu.api) } } }

    if (g == null) {
        Page(status, data.outbox.size) {
            item("top") { PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", onClick = onBack) }
            item("gone") { Text("This plan no longer exists.", style = Type.body, color = paper.muted, modifier = Modifier.padding(top = 20.dp)) }
        }
        return
    }
    val tasks = data.tasks.filter { it.parent_id == null && it.gathering_id == id }
    val open = sortTasks(tasks.filter { !it.done })
    val done = tasks.filter { it.done }.sortedByDescending { it.done_at }
    val manyDays = g.first != null && g.last != g.first
    val overBudget = g.budget != null && g.spent > g.budget

    Page(status, data.outbox.size) {
        item("top") {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", onClick = onBack)
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More", tint = paper.text) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; editing = true })
                        DropdownMenuItem(text = { Text("Change icon") }, onClick = { menu = false; picking = true })
                        DropdownMenuItem(text = { Text("Budget") }, onClick = { menu = false; budgeting = true })
                        val off = g.status == "cancelled"
                        DropdownMenuItem(text = { Text(if (off) "It's on again" else "Cancel this plan") }, onClick = {
                            menu = false
                            save { updateGathering(id, body("status" to if (off) "planning" else "cancelled")) }
                        })
                        DropdownMenuItem(text = { Text("Delete", color = paper.danger) }, onClick = { menu = false; deleting = true })
                    }
                }
            }
        }
        item("head") {
            Column(Modifier.padding(top = 14.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiIcon(g.iconOrKind, 34.sp, Modifier.clickable { picking = true }.padding(end = 10.dp))
                    Highlighted(g.title, Type.title.copy(fontSize = Type.title.fontSize * 0.75f, lineHeight = Type.title.lineHeight * 0.8f))
                }
                Text(g.countdown(), style = Type.hand, color = paper.pen, modifier = Modifier.padding(top = 8.dp))
                if (g.first != null) Text(g.whenText(), style = Type.body, color = paper.text, modifier = Modifier.clickable { editing = true })
                else Row(Modifier.padding(top = 6.dp)) { PaperButton("Pick a day") { editing = true } }
                if (g.place.isNotBlank()) Text(
                    g.place, style = Type.body.copy(textDecoration = TextDecoration.Underline), color = paper.text,
                    modifier = Modifier.clickable(onClickLabel = "Show on a map") {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(g.place)))) }
                            .onFailure { error = "No map app on this phone" }
                    },
                )
            }
        }
        error?.let { e -> item("err") { Text(e, style = Type.small, color = paper.danger) } }

        item("todohead") { SectionHead(if (tasks.isEmpty()) "To do" else "To do · ${done.size} of ${tasks.size} done") }
        item("todoadd") { QuickAdd("Add something to do") { actions.quickAdd(it, gatheringId = id) } }
        taskItems(open, data, h, showDate = true, showProject = false, keyPrefix = "o")
        taskItems(done, data, h, showProject = false, keyPrefix = "d")

        item("guesthead") { SectionHead(g.guestLine().let { if (it.isEmpty()) "Guests" else "Guests · $it" }) }
        item("guestadd") { QuickAdd("Add a guest") { name -> save { addGatheringPart(id, "guests", body("name" to name.trim().take(200))) } } }
        items(g.guests, key = { "gu" + it.id }) { x ->
            Line(onClick = { guest = x }) {
                Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    Text(if (x.people > 1) "${x.name}  × ${x.people}" else x.name, style = Type.body, color = if (x.reply == "no") paper.muted else paper.text)
                    if (x.note.isNotBlank()) Text(x.note, style = Type.small, color = paper.muted)
                }
                ReplyChip(x) { r -> save { updateGatheringPart(id, "guests", x.id, body("reply" to r)) } }
                Spacer(Modifier.width(8.dp))
            }
        }

        item("supplyhead") { SectionHead("To get and bring") }
        if (g.budget != null || g.spent > 0) item("budget") {
            Column(Modifier.clickable { budgeting = true }.padding(bottom = 4.dp, end = 8.dp)) {
                Text(
                    g.money(g.spent) + (g.budget?.let { " of ${g.money(it)}" } ?: ""), style = Type.small, color = if (overBudget) paper.danger else paper.muted,
                )
                if (g.budget != null && g.budget > 0) Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(paper.border)) {
                    Box(Modifier.fillMaxWidth((g.spent / g.budget).toFloat().coerceIn(0f, 1f)).height(6.dp).background(if (overBudget) paper.danger else GREEN))
                }
            }
        }
        item("supplyadd") { QuickAdd("Food, drinks, decorations…") { t -> save { addGatheringPart(id, "supplies", body("title" to t.trim().take(300))) } } }
        items(g.supplies, key = { "su" + it.id }) { s ->
            Line(onClick = { supply = s }) {
                TickBox(s.done, 0) { save { updateGatheringPart(id, "supplies", s.id, body("done" to !s.done)) } }
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    EmojiText(s.title, style = Type.body, color = if (s.done) paper.muted else paper.text)
                    if (s.who.isNotBlank()) Text("Brought by ${s.who}", style = Type.small, color = paper.muted)
                }
                s.cost?.let { Text(g.money(it), style = Type.small, color = paper.muted) }
                Spacer(Modifier.width(8.dp))
            }
        }

        item("proghead") { SectionHead("Programme") }
        item("progadd") {
            Row(Modifier.padding(vertical = 4.dp)) { PaperButton("Add to the programme", icon = Icons.Outlined.Add) { moment = GatheringMoment(0, "", day = if (manyDays) g.start_date else null) } }
        }
        val byDay = g.moments.groupBy { if (manyDays) it.day ?: g.start_date.orEmpty() else "" }.toSortedMap()
        byDay.forEach { (day, list) ->
            if (day.isNotEmpty()) item("day$day") {
                val d = Dates.parse(day)
                Text(d?.let { "${Dates.dayName(it)}, ${Dates.monthDay(it)}" } ?: day, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text, modifier = Modifier.padding(top = 12.dp, start = 6.dp))
            }
            items(list, key = { "mo" + it.id }) { m ->
                Line(onClick = { moment = m }) {
                    Text(Dates.time(m.time) ?: "", style = Type.handSmall, color = paper.pen, modifier = Modifier.width(84.dp).padding(start = 6.dp))
                    EmojiText(m.title, style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
                }
            }
        }

        item("notehead") { SectionHead("Notes") }
        item("note") {
            Text(
                g.notes.ifBlank { "Ideas, the menu, the wifi password, links…" }, style = Type.body, color = if (g.notes.isBlank()) paper.muted else paper.text,
                modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Write") { noting = true }.padding(6.dp),
            )
        }
    }

    if (picking) EmojiPicker(g.icon, "Icon", onPick = { icon -> picking = false; save { updateGathering(id, body("icon" to icon)) } }, onDismiss = { picking = false })
    if (editing) {
        var title by remember { mutableStateOf(g.title) }
        var place by remember { mutableStateOf(g.place) }
        val w = remember { WhenState(g) }
        EditDialog("Edit", title.isNotBlank(), onDismiss = { editing = false }, onSave = {
            save {
                updateGathering(id, body(
                    "title" to title.trim(), "place" to place.trim(), "start_date" to w.first, "end_date" to w.last,
                    "start_time" to w.start?.hhmm(), "end_time" to w.end?.hhmm(),
                ))
            }
        }) {
            Field(title, "Name") { title = it.take(200) }
            Field(place, "Where") { place = it.take(300) }
            WhenFields(w)
        }
    }
    if (budgeting) {
        var budget by remember { mutableStateOf(g.budget?.let { num(it) } ?: "") }
        var currency by remember { mutableStateOf(g.currency) }
        EditDialog("Budget", budget.isBlank() || amount(budget) != null, onDismiss = { budgeting = false }, onSave = {
            save { updateGathering(id, body("budget" to amount(budget), "currency" to currency.trim())) }
        }) {
            Field(budget, "Budget", number = true) { budget = it }
            Field(currency, "Currency, such as kr") { currency = it.take(10) }
        }
    }
    if (noting) {
        var notes by remember { mutableStateOf(g.notes) }
        EditDialog("Notes", true, onDismiss = { noting = false }, onSave = { save { updateGathering(id, body("notes" to notes.trimEnd())) } }) {
            Field(notes, "Notes", lines = 6) { notes = it.take(20000) }
        }
    }
    guest?.let { x ->
        var name by remember { mutableStateOf(x.name) }
        var people by remember { mutableStateOf(x.people.toString()) }
        var note by remember { mutableStateOf(x.note) }
        val n = people.trim().toIntOrNull()
        EditDialog("Guest", name.isNotBlank() && n != null && n in 1..500, onDismiss = { guest = null },
            onSave = { save { updateGatheringPart(id, "guests", x.id, body("name" to name.trim(), "people" to n, "note" to note.trim())) } },
            onRemove = { save { deleteGatheringPart(id, "guests", x.id) } },
        ) {
            Field(name, "Name") { name = it.take(200) }
            Field(people, "How many people", number = true) { people = it }
            Field(note, "Note, such as allergies") { note = it.take(500) }
        }
    }
    supply?.let { s ->
        var title by remember { mutableStateOf(s.title) }
        var who by remember { mutableStateOf(s.who) }
        var cost by remember { mutableStateOf(s.cost?.let { num(it) } ?: "") }
        EditDialog("To get or bring", title.isNotBlank() && (cost.isBlank() || amount(cost) != null), onDismiss = { supply = null },
            onSave = { save { updateGatheringPart(id, "supplies", s.id, body("title" to title.trim(), "who" to who.trim(), "cost" to amount(cost))) } },
            onRemove = { save { deleteGatheringPart(id, "supplies", s.id) } },
        ) {
            Field(title, "What") { title = it.take(300) }
            Field(who, "Who brings it") { who = it.take(200) }
            Field(cost, if (g.currency.isEmpty()) "Cost" else "Cost (${g.currency})", number = true) { cost = it }
        }
    }
    moment?.let { m ->
        var title by remember { mutableStateOf(m.title) }
        var time by remember { mutableStateOf(m.time?.let { runCatching { LocalTime.parse(it) }.getOrNull() }) }
        var day by remember { mutableStateOf(Dates.parse(m.day) ?: g.first) }
        EditDialog("Programme", title.isNotBlank(), onDismiss = { moment = null },
            onSave = {
                val f = body("title" to title.trim(), "time" to time?.hhmm(), "day" to if (manyDays) day else Dates.parse(m.day))
                save { if (m.id == 0L) addGatheringPart(id, "moments", f) else updateGatheringPart(id, "moments", m.id, f) }
            },
            onRemove = if (m.id == 0L) null else ({ save { deleteGatheringPart(id, "moments", m.id) } }),
        ) {
            Field(title, "What happens") { title = it.take(300) }
            Picked(time, "Pick a time", { Dates.time(it.hhmm()) ?: "" }, onPick = { pickTime(context, time ?: LocalTime.of(18, 0)) { time = it } }, onClear = { time = null })
            if (manyDays) PaperButton(day?.let { Dates.monthDay(it) } ?: "Pick a day") { pickDate(context, day) { day = it } }
        }
    }
    if (deleting) {
        fun delete(keep: Boolean) {
            deleting = false
            scope.launch {
                try {
                    oneAtATime.withLock { Tudu.api.deleteGathering(id, keep); Gather.remove(id) }
                    Tudu.syncNow(context)
                    onBack()
                } catch (e: Exception) {
                    error = e.message ?: "Couldn't reach the server"
                }
            }
        }
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete “${g.title}”?") },
            text = { Text(if (tasks.isEmpty()) "This can't be undone." else "Its tasks can be deleted with it, or kept as ordinary tasks.") },
            confirmButton = { TextButton(onClick = { delete(false) }) { Text(if (tasks.isEmpty()) "Delete" else "Delete with tasks", color = paper.danger) } },
            dismissButton = {
                Row {
                    if (tasks.isNotEmpty()) TextButton(onClick = { delete(true) }) { Text("Keep tasks") }
                    TextButton(onClick = { deleting = false }) { Text("Cancel") }
                }
            },
        )
    }
}

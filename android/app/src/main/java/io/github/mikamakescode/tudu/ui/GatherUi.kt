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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tab
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.GUEST_REPLIES
import io.github.mikamakescode.tudu.data.Gather
import io.github.mikamakescode.tudu.data.Gathering
import io.github.mikamakescode.tudu.data.GatheringGuest
import io.github.mikamakescode.tudu.data.GatheringKind
import io.github.mikamakescode.tudu.data.GatheringPart
import io.github.mikamakescode.tudu.data.GatheringTemplate
import io.github.mikamakescode.tudu.data.PlanTask
import io.github.mikamakescode.tudu.data.daysText
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.countdown
import io.github.mikamakescode.tudu.data.guestLine
import io.github.mikamakescode.tudu.data.isPast
import io.github.mikamakescode.tudu.data.progress
import io.github.mikamakescode.tudu.data.whenText
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate
import java.time.LocalTime
import io.github.mikamakescode.tudu.tr

/** "Coming", "Booked" and "Paid". */
internal val COMING = Color(0xFF3F9B5F)

/** Open a gathering from anywhere, such as its flag in Today. */
val LocalOpenGathering = compositionLocalOf<(Long) -> Unit> { {} }

internal fun body(vararg pairs: Pair<String, Any?>) = JsonObject(fields(*pairs))

internal fun amount(text: String): Double? = text.replace(',', '.').trim().toDoubleOrNull()?.takeIf { it >= 0 }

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
    val context = LocalContext.current
    val all by Gather.list.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var showPast by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var notSaved by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { HelperTalk.load() }
    LaunchedEffect(Unit) {
        error = try {
            Gather.refresh(Tudu.api)
            Gather.markSeen(context)
            null
        } catch (e: Exception) {
            said(e)
        }
    }
    val (over, ahead) = all.partition { it.status == "cancelled" || it.isPast() }
    val upcoming = ahead.sortedBy { it.start_date ?: "9" }
    val past = over.sortedByDescending { it.start_date ?: "" }

    Page(status, data.outbox.size) {
        item("top") { TopButtons(left = { Highlighted(Tab.Gather.title) }, onSettings = onSettings) }
        item("head") {
            Text(tr("Parties, dinners and trips: who's coming, what to get, and how the day goes."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        }
        val talk = HelperTalk.start
        if (HelperTalk.ready == true) startPart(talk, saving, onMyself = { adding = true }) {
            saving = true
            notSaved = null
            scope.launch {
                try {
                    val g = createFrom(talk)
                    talk.restart()
                    Tudu.syncNow(context)
                    onOpen(g.id)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    notSaved = said(e)
                }
                saving = false
            }
        }
        notSaved?.let { e -> item("notsaved") { Text(e, style = Type.small, color = paper.danger) } }
        if (HelperTalk.ready != true) item("new") {
            Row(Modifier.padding(vertical = 6.dp)) { PaperButton(tr("Plan something"), icon = Icons.Outlined.Add) { adding = true } }
        }
        error?.let { e -> if (all.isEmpty()) item("err") { Text(e, style = Type.small, color = paper.danger) } }
        if (upcoming.isEmpty() && error == null) item("empty") {
            Text(
                tr("Nothing planned yet. Start with a birthday, a dinner with friends or a weekend away. The things to do show up in Today and Week once they have a day."),
                style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 12.dp),
            )
        }
        items(upcoming, key = { "g" + it.id }) { g -> GatheringCard(g, data) { onOpen(g.id) } }
        if (past.isNotEmpty()) {
            item("past") {
                Text(
                    if (showPast) tr("Hide {count} past or cancelled", "count" to past.size) else tr("Show {count} past or cancelled", "count" to past.size), style = Type.handSmall, color = paper.muted,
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
            d?.let { it.format(java.time.format.DateTimeFormatter.ofPattern("LLL", java.util.Locale.getDefault())) } ?: " ", style = Type.small.copy(fontWeight = FontWeight.SemiBold), color = if (d != null) paper.onPen else paper.muted,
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
                if (todo.isEmpty()) "" else tr("{count} of {count2} things done", "count" to todo.count { it.done }, "count2" to todo.size),
                if (g.others.isEmpty()) "" else tr("With {members}", "members" to g.others.joinToString(tr(", "))),
            ).filter { it.isNotEmpty() }.forEach { Text(it, style = Type.small, color = paper.muted) }
        }
    }
}

@Composable
internal fun EventField(
    value: String, label: String, modifier: Modifier = Modifier, number: Boolean = false, lines: Int = 1, onChange: (String) -> Unit,
) = EmojiOutlinedField(
    value, onChange, label = { Text(label) }, singleLine = lines == 1, minLines = lines,
    keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    modifier = modifier.fillMaxWidth(),
)

/** A button that shows the picked day or time, with a way to clear it. */
@Composable
internal fun <T> Picked(value: T?, empty: String, show: (T) -> String, onPick: () -> Unit, onClear: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PaperButton(value?.let(show) ?: empty, onClick = onPick)
        if (value != null) TextButton(onClick = onClear) { Text(tr("Clear")) }
    }
}

/** The day and time fields, shared by the new and the edit dialog. */
private class WhenState(g: Gathering? = null) {
    var first by mutableStateOf(g?.first)
    var last by mutableStateOf(Dates.parse(g?.end_date))
    var start by mutableStateOf(g?.start_time?.let { runCatching { LocalTime.parse(it) }.getOrNull() })
    var end by mutableStateOf(g?.end_time?.let { runCatching { LocalTime.parse(it) }.getOrNull() })
}

internal fun LocalTime.hhmm() = "%02d:%02d".format(java.util.Locale.ROOT, hour, minute)

@Composable
private fun WhenFields(w: WhenState) {
    val context = LocalContext.current
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Picked(w.first, tr("Pick a day"), { Dates.monthDay(it) }, onPick = {
            pickDate(context, w.first) { d ->
                // The last day keeps its distance from the first.
                val from = w.first
                w.last = w.last?.let { l -> if (from != null) l.plusDays(d.toEpochDay() - from.toEpochDay()) else l }?.takeIf { it > d }
                w.first = d
            }
        }, onClear = { w.first = null; w.last = null })
        if (w.first != null) {
            Picked(w.last, tr("Last day, if more than one"), { tr("Until {end}", "end" to Dates.monthDay(it)) }, onPick = {
                pickDate(context, w.last ?: w.first!!.plusDays(1)) { d -> w.last = d.takeIf { it > w.first!! } }
            }, onClear = { w.last = null })
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Picked(w.start, tr("Starts at"), { tr("From {start}", "start" to Dates.time(it.hhmm())) }, onPick = { pickTime(context, w.start ?: LocalTime.of(18, 0)) { w.start = it } }, onClear = { w.start = null })
            Picked(w.end, tr("Ends at"), { tr("To {hhmm}", "hhmm" to Dates.time(it.hhmm())) }, onPick = { pickTime(context, w.end ?: LocalTime.of(22, 0)) { w.end = it } }, onClear = { w.end = null })
        }
    }
}

/** How far from the day a task of the plan can be. */
private val PLAN_DAYS = listOf(null, -360, -270, -180, -120, -90, -60, -42, -28, -21, -14, -10, -7, -5, -3, -2, -1, 0, 1, 2, 3, 7, 14, 21, 30)

@Composable
private fun NewGatheringDialog(onDismiss: () -> Unit, onCreated: (Long) -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val templates by Gather.templates.collectAsState()
    var title by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<GatheringTemplate?>(null) }
    var plan by remember { mutableStateOf<List<PlanTask>>(emptyList()) }
    var showPlan by remember { mutableStateOf(false) }
    var place by remember { mutableStateOf("") }
    val w = remember { WhenState() }
    var picking by remember { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { Gather.loadTemplates(Tudu.api) }.onFailure { error = said(it) }
    }

    if (picking) EmojiPicker(icon, tr("Icon"), onPick = { icon = it; picking = false }, onDismiss = { picking = false })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Plan something")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.padding(end = 10.dp).size(52.dp).clip(RoundedCornerShape(12.dp)).background(paper.surface2).clickable { picking = true },
                        contentAlignment = Alignment.Center,
                    ) { EmojiIcon(icon.ifEmpty { chosen?.icon?.ifEmpty { null } ?: "🎉" }, 26.sp) }
                    EventField(title, tr("What are you planning?")) { title = it.take(200) }
                }
                FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    templates.filter { it.what == "plan" }.forEach { t ->
                        PaperButton("${t.icon.ifEmpty { "⭐" }} ${t.name}", selected = chosen?.key == t.key) {
                            chosen = t
                            plan = t.plan
                            forgetting = false
                        }
                    }
                }
                chosen?.takeIf { it.mine }?.let { t ->
                    TextButton(onClick = {
                        if (!forgetting) forgetting = true
                        else scope.launch {
                            runCatching { Tudu.api.deleteGatheringTemplate(t.key); Gather.loadTemplates(Tudu.api) }
                                .onSuccess { chosen = null; plan = emptyList() }
                                .onFailure { error = said(it) }
                        }
                    }) { Text(if (forgetting) tr("Tap again to forget this template") else tr("Your own template. Forget it…"), color = if (forgetting) paper.danger else paper.muted) }
                }
                WhenFields(w)
                EventField(place, tr("Where"), Modifier.padding(top = 6.dp)) { place = it.take(300) }
                if (plan.isNotEmpty()) {
                    Row(Modifier.padding(top = 12.dp)) {
                        PaperButton(tr("{n} things to do", "n" to plan.size) + if (showPlan) " ▴" else " ▾") { showPlan = !showPlan }
                    }
                    Text(
                        if (w.first != null) tr("Spread out up to the day; they move along if the day does.") else tr("They get their days once you've picked the event's."),
                        style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (showPlan) {
                    plan.forEachIndexed { i, t ->
                        Column(Modifier.padding(top = 8.dp)) {
                            EventField(t.title, tr("Task")) { v -> plan = plan.mapIndexed { n, x -> if (n == i) x.copy(title = v.take(500)) else x } }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Choice(daysText(t.days), (PLAN_DAYS + t.days).distinct().sortedBy { it ?: Int.MIN_VALUE }.map { it to daysText(it) }) { d ->
                                    plan = plan.mapIndexed { n, x -> if (n == i) x.copy(days = d) else x }
                                }
                                TextButton(onClick = { plan = plan.filterIndexed { n, _ -> n != i } }) { Text(tr("Leave out")) }
                            }
                        }
                    }
                    TextButton(onClick = { plan = plan + PlanTask("") }) { Text(tr("Add a task")) }
                }
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val t = chosen
                        val g = Gather.inTurn {
                            Tudu.api.createGathering(body(
                                "title" to title.trim(), "icon" to icon, "kind" to (t?.kind ?: "other"), "place" to place.trim(),
                                "start_date" to w.first, "end_date" to w.last, "start_time" to w.start?.hhmm(), "end_time" to w.end?.hhmm(),
                                "currency" to (Gather.list.value.lastOrNull { it.currency.isNotEmpty() }?.currency ?: ""),
                                "template" to (t?.key ?: ""),
                                "parts" to (t?.parts ?: listOf("todo", "lists", "guests", "supplies", "programme", "notes")),
                                "plan" to plan.filter { it.title.isNotBlank() }.map { body("title" to it.title.trim(), "days" to it.days, "time" to it.time, "minutes" to it.minutes) },
                            )).also { Gather.put(it) }
                        }
                        Tudu.syncNow(context)
                        onCreated(g.id)
                    } catch (e: Exception) {
                        error = said(e)
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (busy) tr("Saving…") else tr("Start planning")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

/** A button that shows what is chosen, and opens a list to choose from. */
@Composable
internal fun <T> Choice(label: String, options: List<Pair<T, String>>, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        PaperButton("$label ▾") { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { (key, text) -> DropdownMenuItem(text = { EmojiText(text, style = Type.body) }, onClick = { open = false; onPick(key) }) }
        }
    }
}

/** A ruled line in one of the lists; tap to change it. */
@Composable
internal fun Line(onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val paper = LocalPaper.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .drawBehind { drawLine(paper.rule, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )
}

@Composable
internal fun ReplyChip(guest: GatheringGuest, onPick: (String) -> Unit) {
    val paper = LocalPaper.current
    var open by remember { mutableStateOf(false) }
    val color = when (guest.reply) {
        "yes" -> COMING
        "maybe", "invited" -> paper.prio[2]
        else -> paper.borderStrong
    }
    val shape = RoundedCornerShape(50)
    Box {
        Text(
            GUEST_REPLIES.toMap()[guest.reply] ?: guest.reply, style = Type.small, color = paper.text,
            modifier = Modifier.clip(shape).background(color.copy(alpha = 0.14f)).border(BorderStroke(1.5.dp, color), shape)
                .clickable(onClickLabel = tr("Change the answer")) { open = true }.padding(horizontal = 12.dp, vertical = 7.dp),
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
internal fun EditDialog(title: String, ok: Boolean, onSave: () -> Unit, onRemove: (() -> Unit)? = null, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() } },
        confirmButton = { TextButton(enabled = ok, onClick = { onSave(); onDismiss() }) { Text(tr("Save")) } },
        dismissButton = {
            Row {
                if (onRemove != null) TextButton(onClick = { onRemove(); onDismiss() }) { Text(tr("Remove"), color = LocalPaper.current.danger) }
                TextButton(onClick = onDismiss) { Text(tr("Cancel")) }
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
    var showDone by rememberSaveable(id) { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<GatherDialog?>(null) }

    LaunchedEffect(id) {
        runCatching { Gather.refresh(Tudu.api) }
        Gather.markSeen(context)
        runCatching { Gather.loadTemplates(Tudu.api) }
    }
    LaunchedEffect(Unit) { HelperTalk.load() }

    if (g == null) {
        Page(status, data.outbox.size) {
            item("top") { PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = onBack) }
            item("gone") { Text(tr("This plan no longer exists."), style = Type.body, color = paper.muted, modifier = Modifier.padding(top = 20.dp)) }
        }
        return
    }
    val p = GatherEditor(
        g, data, actions, h,
        run = { tasks, work ->
            scope.launch {
                error = try {
                    Gather.inTurn { Tudu.api.work()?.let { Gather.put(it) } }
                    // Its tasks changed too.
                    if (tasks) Tudu.syncNow(context)
                    null
                } catch (e: Exception) {
                    said(e)
                }
            }
        },
        show = { dialog = it },
        fail = { error = it },
    )

    Page(status, data.outbox.size) {
        item("top") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = onBack)
                Spacer(Modifier.weight(1f))
                PaperButton(tr("What it has")) { p.show { e, close -> PartsDialog(e, close) } }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, tr("More"), tint = paper.text) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        @Composable
                        fun entry(text: String, color: Color = Color.Unspecified, onClick: () -> Unit) =
                            DropdownMenuItem(text = { Text(text, color = color) }, onClick = { menu = false; onClick() })
                        entry(tr("Edit")) { p.show { e, close -> EditGatheringDialog(e, close) } }
                        entry(tr("Change icon")) { picking = true }
                        entry(tr("Plan it together")) { p.show { e, close -> TogetherDialog(e, close, onLeft = onBack) } }
                        entry(tr("Save as a template")) { p.show { e, close -> SaveTemplateDialog(e, close) } }
                        val off = g.status == "cancelled"
                        entry(if (off) tr("It's on again") else tr("Cancel this plan")) { p.change("status" to if (off) "planning" else "cancelled") }
                        if (g.mine) entry(tr("Delete"), paper.danger) { p.show { e, close -> DeleteGatheringDialog(e, close, onGone = onBack) } }
                    }
                }
            }
        }
        item("head") {
            Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiIcon(g.iconOrKind, 34.sp, Modifier.clickable { picking = true }.padding(end = 10.dp))
                    Highlighted(g.title, Type.title.copy(fontSize = Type.title.fontSize * 0.75f, lineHeight = Type.title.lineHeight * 0.8f))
                }
                val edit = { p.show { e, close -> EditGatheringDialog(e, close) } }
                Text(g.countdown(), style = Type.hand, color = paper.pen, modifier = Modifier.padding(top = 8.dp))
                if (g.first != null) Text(g.whenText(), style = Type.body, color = paper.text, modifier = Modifier.clickable { edit() })
                else Row(Modifier.padding(top = 6.dp)) { PaperButton(tr("Pick a day")) { edit() } }
                if (g.place.isNotBlank()) LinkText(g.place, tr("Show on a map"), Type.body) { p.openMap(context, g.place) }
                if (g.others.isNotEmpty()) Text(tr("With {members}", "members" to g.others.joinToString(tr(", "))), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
        error?.let { e -> item("err") { Text(e, style = Type.small, color = paper.danger) } }

        val (done, total) = g.progress(data.tasks)
        if (total > 0) item("progress") {
            Column(Modifier.padding(top = 6.dp, bottom = 8.dp, end = 8.dp)) {
                val shape = RoundedCornerShape(4.dp)
                Box(Modifier.fillMaxWidth().height(8.dp).clip(shape).background(paper.surface2)) {
                    Box(Modifier.fillMaxWidth(done.toFloat() / total).height(8.dp).background(COMING))
                }
                Text(if (done == total) tr("Everything is ticked off.") else tr("{done} of {all} ticked off", "done" to done, "all" to total), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (HelperTalk.ready == true) helperPart(p, HelperTalk.about(g.id))

        if (g.has(GatheringPart.Todo)) todoPart(p, showDone) { showDone = !showDone }
        if (g.has(GatheringPart.Lists)) listsPart(p)
        if (g.has(GatheringPart.Guests)) guestsPart(p)
        if (g.has(GatheringPart.Invite)) invitePart(p)
        if (g.has(GatheringPart.Programme) || g.has(GatheringPart.Trip)) programmePart(p)
        if (g.has(GatheringPart.Menu)) menuPart(p)
        if (g.has(GatheringPart.Supplies)) suppliesPart(p)
        if (g.has(GatheringPart.Packing)) packingPart(p)
        if (g.has(GatheringPart.Budget)) budgetPart(p)
        if (g.has(GatheringPart.Split)) splitPart(p)
        if (g.has(GatheringPart.Notes)) notesPart(p)
    }

    if (picking) EmojiPicker(g.icon, tr("Icon"), onPick = { icon -> picking = false; p.change("icon" to icon) }, onDismiss = { picking = false })
    // Always the newest version of the plan, also while the dialog is open.
    dialog?.let { show -> show(p) { dialog = null } }
}

@Composable
private fun EditGatheringDialog(p: GatherEditor, close: () -> Unit) {
    val g = p.g
    var title by remember { mutableStateOf(g.title) }
    var kind by remember { mutableStateOf(GatheringKind.of(g.kind) ?: GatheringKind.Other) }
    var place by remember { mutableStateOf(g.place) }
    val w = remember { WhenState(g) }
    EditDialog(tr("Edit"), title.isNotBlank(), onDismiss = close, onSave = {
        p.change(
            "title" to title.trim(), "kind" to kind.key, "place" to place.trim(), "start_date" to w.first, "end_date" to w.last,
            "start_time" to w.start?.hhmm(), "end_time" to w.end?.hhmm(), tasks = true,
        )
    }) {
        EventField(title, tr("Name")) { title = it.take(200) }
        Choice("${kind.icon} ${kind.label}", GatheringKind.entries.map { it to "${it.icon} ${it.label}" }) { kind = it }
        WhenFields(w)
        EventField(place, tr("Where")) { place = it.take(300) }
    }
}

@Composable
private fun DeleteGatheringDialog(p: GatherEditor, close: () -> Unit, onGone: () -> Unit) {
    val g = p.g
    val none = p.data.tasks.none { it.gathering_id == g.id }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun delete(keep: Boolean) {
        busy = true
        scope.launch {
            try {
                Gather.inTurn { Tudu.api.deleteGathering(g.id, keep); Gather.remove(g.id) }
                Tudu.syncSoon(context, 0)
                onGone()
            } catch (e: Exception) {
                p.fail(said(e))
                close()
            }
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(tr("Delete “{g}”?", "g" to g.title)) },
        text = { Text(if (none) tr("This can't be undone.") else tr("Its tasks can be deleted with it, or kept as ordinary tasks.")) },
        confirmButton = { TextButton(enabled = !busy, onClick = { delete(false) }) { Text(if (none) tr("Delete") else tr("Delete with tasks"), color = LocalPaper.current.danger) } },
        dismissButton = {
            Row {
                if (!none) TextButton(enabled = !busy, onClick = { delete(true) }) { Text(tr("Keep tasks")) }
                TextButton(onClick = close) { Text(tr("Cancel")) }
            }
        },
    )
}

package io.github.mikamakescode.tudu.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Goal
import io.github.mikamakescode.tudu.data.GoalEntry
import io.github.mikamakescode.tudu.data.GoalEvent
import io.github.mikamakescode.tudu.data.Goals
import io.github.mikamakescode.tudu.data.Habits
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.num
import io.github.mikamakescode.tudu.data.progressOf
import io.github.mikamakescode.tudu.data.steps
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate
import io.github.mikamakescode.tudu.tr

internal val GOLD = Color(0xFFE0A526)
internal val GOLD_LIGHT = Color(0xFFF3C74F)

/** Fetch the goals again (and the tasks, which hold their steps). */
private suspend fun reloadGoals(): String? = try {
    Goals.set(Tudu.api.goals())
    null
} catch (e: Exception) {
    e.message ?: tr("Couldn't reach the server")
}

@Composable
internal fun GoalBar(value: Float, modifier: Modifier = Modifier) {
    val paper = LocalPaper.current
    Box(modifier.height(7.dp).clip(RoundedCornerShape(4.dp)).background(paper.border)) {
        Box(
            Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(7.dp).clip(RoundedCornerShape(4.dp))
                .background(Brush.horizontalGradient(listOf(GOLD, GOLD_LIGHT))),
        )
    }
}

private fun whenLabel(g: Goal): String {
    val d = Dates.parse(g.target_date) ?: return ""
    val left = d.toEpochDay() - Dates.today().toEpochDay()
    return when {
        left == 0L -> tr("target today")
        left < 0 -> tr("target was {monthDay}", "monthDay" to Dates.monthDay(d))
        left < 60 -> if (left == 1L) tr("{left} day left", "left" to left) else tr("{left} days left", "left" to left)
        else -> tr("by {done_by}", "done_by" to Dates.monthDay(d))
    }
}

@Composable
fun GoalsScreen(data: Snapshot, status: SyncStatus, onOpen: (Long) -> Unit, onHabits: () -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val goals by Goals.list.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    // From a card's menu, such as a delete that didn't go through.
    var failed by remember { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var showDropped by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { error = reloadGoals() }
    val family by Habits.family.collectAsState()
    val winners = family.people.filter { p -> family.trophies.any { it.person_id == p.id } }
    LaunchedEffect(Unit) { Habits.sync(Tudu.api) }

    val active = goals.filter { it.status == "active" }
    val achieved = goals.filter { it.status == "achieved" }.sortedByDescending { it.achieved_on ?: "" }
    val dropped = goals.filter { it.status == "dropped" }

    Page(status, data.outbox.size) {
        item("top") { TopButtons(left = { GoalSwitch(habits = false) { onHabits() } }, onSettings = onSettings) }
        item("head") {
            Text(tr("The bigger things you're working towards, one step at a time."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        }
        item("new") {
            Row(Modifier.padding(vertical = 6.dp)) { PaperButton(tr("New goal"), icon = Icons.Outlined.Add) { adding = true } }
        }
        error?.let { e -> if (goals.isEmpty()) item("err") { Text(e, style = Type.small, color = paper.danger) } }
        failed?.let { e -> item("failed") { Text(e, style = Type.small, color = paper.danger) } }
        if (goals.isEmpty() && error == null) {
            item("empty") {
                Text(
                    tr("No goals yet. Pick something you'd love to have done in a few months, and break it into small steps. The steps show up in Today and Week once they have a day."),
                    style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
        items(active, key = { "g" + it.id }) { g -> GoalCard(g, data, { failed = it }) { onOpen(g.id) } }
        if (achieved.isNotEmpty() || winners.isNotEmpty()) {
            item("shelf") { SectionHead(tr("🏆 Trophy shelf")) }
            items(achieved, key = { "a" + it.id }) { g -> GoalCard(g, data, { failed = it }) { onOpen(g.id) } }
            // What was won with stars from habits.
            items(winners, key = { "w" + it.id }) { p ->
                Column(Modifier.padding(end = 8.dp, top = 12.dp)) {
                    EmojiText(p.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                    TrophyShelf(family.trophies.filter { it.person_id == p.id })
                }
            }
        }
        if (dropped.isNotEmpty()) {
            item("drop") {
                Text(
                    if (showDropped) tr("Hide {count} set aside", "count" to dropped.size) else tr("Show {count} set aside", "count" to dropped.size),
                    style = Type.handSmall, color = paper.muted,
                    modifier = Modifier.clickable { showDropped = !showDropped }.padding(12.dp),
                )
            }
            if (showDropped) items(dropped, key = { "d" + it.id }) { g -> GoalCard(g, data, { failed = it }) { onOpen(g.id) } }
        }
    }
    if (adding) NewGoalDialog(data, onDismiss = { adding = false }, onCreated = { adding = false; onOpen(it) })
}

@Composable
private fun GoalCard(g: Goal, data: Snapshot, onError: (String?) -> Unit, onClick: () -> Unit) {
    val paper = LocalPaper.current
    val (value, label) = g.progressOf(data.tasks)
    val won = g.status == "achieved"
    val shape = RoundedCornerShape(12.dp)
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    if (deleting) DeleteGoalDialog(g, data, onDismiss = { deleting = false }, onDeleted = {}, onError = onError)
    Row(
        Modifier.fillMaxWidth().padding(end = 8.dp, top = 6.dp, bottom = 6.dp).clip(shape)
            .background(if (won) GOLD_LIGHT.copy(alpha = 0.16f).compositeOver(paper.surface) else paper.surface)
            .border(BorderStroke(1.dp, if (won) GOLD.copy(alpha = 0.6f) else paper.border), shape)
            .clickable(onClick = onClick).padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiIcon(g.icon.ifEmpty { "🏆" }, 32.sp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            EmojiText(g.title, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
            GoalBar(value, Modifier.fillMaxWidth().padding(vertical = 6.dp))
            val extra = if (won && g.achieved_on != null) " · " + tr("achieved {achieved_on}", "achieved_on" to Dates.monthDay(Dates.parse(g.achieved_on)!!)) else whenLabel(g).let { if (it.isEmpty()) "" else " · $it" }
            Text(label + extra, style = Type.small, color = paper.muted)
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, tr("Options for {title}", "title" to g.title), tint = paper.muted) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (won) UndoAchievedItems(g, { menu = false }, onError)
                DropdownMenuItem(text = { Text(tr("Delete goal"), color = paper.danger) }, onClick = { menu = false; deleting = true })
            }
        }
    }
}

internal fun Color.compositeOver(bg: Color): Color = Color(
    red = red * alpha + bg.red * (1 - alpha),
    green = green * alpha + bg.green * (1 - alpha),
    blue = blue * alpha + bg.blue * (1 - alpha),
)

@Composable
private fun NewGoalDialog(data: Snapshot, onDismiss: () -> Unit, onCreated: (Long) -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("") }
    var number by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf("") }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val targetValue = target.replace(',', '.').toDoubleOrNull()
    val ok = title.isNotBlank() && (!number || (targetValue != null && targetValue > 0))

    if (picking) EmojiPicker(icon, tr("Goal icon"), onPick = { icon = it; picking = false }, onDismiss = { picking = false })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("New goal")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.padding(end = 10.dp).size(52.dp).clip(RoundedCornerShape(12.dp)).background(paper.surface2).clickable { picking = true },
                        contentAlignment = Alignment.Center,
                    ) { Text(icon.ifEmpty { "🏆" }, fontSize = 26.sp) }
                    EmojiOutlinedField(
                        title, { title = it }, singleLine = true, label = { Text(tr("What do you want to achieve?")) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperButton(tr("Steps"), selected = !number) { number = false }
                    PaperButton(tr("A number"), selected = number) { number = true }
                }
                if (number) {
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(target, { target = it }, singleLine = true, label = { Text(tr("Target")) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                        EmojiOutlinedField(unit, { unit = it.take(30) }, singleLine = true, label = { Text(tr("Unit")) }, modifier = Modifier.weight(1f))
                    }
                } else {
                    EmojiOutlinedField(
                        steps, { steps = it }, label = { Text(tr("First steps, one per line")) }, minLines = 3,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperButton(date?.let { tr("By {target_date}", "target_date" to Dates.monthDay(it)) } ?: tr("Target date")) { pickDate(context, date ?: Dates.today().plusMonths(3)) { date = it } }
                    if (date != null) TextButton(onClick = { date = null }) { Text(tr("Clear")) }
                }
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = ok && !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val g = Tudu.api.createGoal(buildJsonObject {
                            put("title", title.trim())
                            put("icon", icon)
                            put("kind", if (number) "number" else "steps")
                            if (number) { put("target", targetValue); put("unit", unit.trim()) }
                            put("target_date", date?.toString()?.let { JsonPrimitive(it) } ?: JsonNull)
                            if (!number) put("steps", buildJsonArray { steps.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(JsonPrimitive(it)) } })
                        })
                        Goals.put(g)
                        Tudu.syncNow(context)
                        onCreated(g.id)
                    } catch (e: Exception) {
                        error = e.message ?: tr("Couldn't reach the server")
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (busy) tr("Saving…") else tr("Create")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

@Composable
fun GoalScreen(goalId: Long, data: Snapshot, status: SyncStatus, actions: Actions, h: RowHandlers, onBack: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val goals by Goals.list.collectAsState()
    val g = goals.find { it.id == goalId }
    var menu by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<GoalEntry>>(emptyList()) }
    var amount by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var cheer by remember { mutableStateOf(false) }

    fun change(fields: JsonObject, then: (Goal) -> Unit = {}) = scope.launch {
        try {
            val saved = Tudu.api.updateGoal(goalId, fields)
            Goals.put(saved)
            then(saved)
        } catch (e: Exception) {
            error = e.message ?: tr("Couldn't reach the server")
        }
    }

    // Undoing something or a reset changes the amounts too.
    LaunchedEffect(goalId, g?.kind, g?.amount) {
        if (g?.kind == "number") runCatching { entries = Tudu.api.goalEntries(goalId) }
    }
    val history = Goals.history.collectAsState().value[goalId].orEmpty()
    var allHistory by rememberSaveable { mutableStateOf(false) }
    // Look again once a tick has reached the server, and after every change to the goal.
    LaunchedEffect(goalId, g, status.syncing, data.outbox.size) {
        if (!status.syncing && data.outbox.isEmpty()) runCatching {
            val events = Tudu.api.goalHistory(goalId)
            Goals.history.update { it + (goalId to events) }
        }
    }
    LaunchedEffect(g?.status) { if (g?.status == "active" && g.kind == "steps") cheer = false }

    if (g == null) {
        Page(status, data.outbox.size) {
            item("top") { PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = onBack) }
            item("gone") { Text(tr("This goal no longer exists."), style = Type.body, color = paper.muted, modifier = Modifier.padding(top = 20.dp)) }
        }
        return
    }
    val steps = g.steps(data.tasks)
    val open = sortTasks(steps.filter { !it.done })
    val done = steps.filter { it.done }.sortedByDescending { it.done_at }
    val (value, label) = g.progressOf(data.tasks)

    Page(status, data.outbox.size) {
        item("top") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = onBack)
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, tr("More"), tint = paper.text) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(tr("Rename")) }, onClick = { menu = false; editing = true })
                        DropdownMenuItem(text = { Text(tr("Change icon")) }, onClick = { menu = false; picking = true })
                        DropdownMenuItem(text = { Text(if (g.target_date == null) tr("Set a target date") else tr("Change target date")) }, onClick = {
                            menu = false
                            pickDate(context, Dates.parse(g.target_date) ?: Dates.today().plusMonths(3)) { d -> change(buildJsonObject { put("target_date", d.toString()) }) }
                        })
                        if (g.target_date != null) DropdownMenuItem(text = { Text(tr("Clear target date")) }, onClick = { menu = false; change(buildJsonObject { put("target_date", JsonNull) }) })
                        if (g.status == "active") {
                            DropdownMenuItem(text = { Text(tr("🏆 Achieved")) }, onClick = { menu = false; change(buildJsonObject { put("status", "achieved") }) { cheer = true } })
                            DropdownMenuItem(text = { Text(tr("Set aside")) }, onClick = { menu = false; change(buildJsonObject { put("status", "dropped") }) })
                        } else if (g.status == "achieved") {
                            UndoAchievedItems(g, { menu = false }) { error = it }
                        } else {
                            DropdownMenuItem(text = { Text(tr("Work on it again")) }, onClick = { menu = false; change(buildJsonObject { put("status", "active") }) })
                        }
                        DropdownMenuItem(text = { Text(tr("Delete goal"), color = paper.danger) }, onClick = { menu = false; confirmDelete = true })
                    }
                }
            }
        }
        item("head") {
            Column(Modifier.padding(top = 8.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiIcon(g.icon.ifEmpty { "🏆" }, 34.sp, Modifier.clickable { picking = true }.padding(end = 10.dp))
                    Highlighted(g.title, Type.title.copy(fontSize = Type.title.fontSize * 0.75f, lineHeight = Type.title.lineHeight * 0.8f))
                }
                if (g.why.isNotBlank()) Text(g.why, style = Type.body, color = paper.text, modifier = Modifier.padding(top = 8.dp))
                GoalBar(value, Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp, end = 8.dp))
                val extra = if (g.status == "achieved" && g.achieved_on != null) " · " + tr("achieved {achieved_on} 🏆", "achieved_on" to Dates.monthDay(Dates.parse(g.achieved_on)!!)) else whenLabel(g).let { if (it.isEmpty()) "" else " · $it" }
                Text(label + extra, style = Type.hand, color = paper.pen)
                if (g.status == "achieved") UndoAchieved(g, Modifier.padding(top = 8.dp)) { error = it }
            }
        }
        error?.let { e -> item("err") { Text(e, style = Type.small, color = paper.danger) } }
        if (cheer || (g.status == "active" && value >= 1f && (g.kind == "number" || steps.isNotEmpty()))) {
            item("cheer") {
                val shape = RoundedCornerShape(12.dp)
                Row(
                    Modifier.fillMaxWidth().padding(end = 8.dp, top = 6.dp, bottom = 6.dp).clip(shape)
                        .background(GOLD_LIGHT.copy(alpha = 0.2f).compositeOver(paper.surface))
                        .border(BorderStroke(1.dp, GOLD.copy(alpha = 0.6f)), shape).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("🏆", fontSize = 30.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (g.status == "achieved") tr("Goal achieved!") else tr("Everything's done."), style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                        Text(if (g.status == "achieved") tr("It's on the trophy shelf. Well done.") else tr("Ready to call it achieved?"), style = Type.small, color = paper.muted)
                    }
                    if (g.status == "active") TextButton(onClick = { change(buildJsonObject { put("status", "achieved") }) { cheer = true } }) { Text(tr("Achieved")) }
                    else TextButton(onClick = { cheer = false }) { Text(tr("Close")) }
                }
            }
        }
        if (g.kind == "number") {
            if (g.status == "active") item("amount") {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 0.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        amount, { amount = it }, singleLine = true,
                        label = { Text(if (g.unit.isNotEmpty()) tr("Add {unit}", "unit" to g.unit) else tr("Add")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    val n = amount.replace(',', '.').toDoubleOrNull()
                    PaperButton(tr("Add")) {
                        if (n == null || n == 0.0) return@PaperButton
                        scope.launch {
                            try {
                                val before = g.amount
                                val saved = Tudu.api.addGoalEntry(goalId, n)
                                Goals.put(saved)
                                amount = ""
                                entries = Tudu.api.goalEntries(goalId)
                                if (saved.target != null && before < saved.target && saved.amount >= saved.target) cheer = true
                            } catch (e: Exception) {
                                error = e.message ?: tr("Couldn't reach the server")
                            }
                        }
                    }
                }
            }
            if (entries.isEmpty()) item("noentries") {
                Text(tr("Nothing added yet. Each time you make progress, add it here."), style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 8.dp))
            }
            items(entries, key = { "e" + it.id }) { e ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(Dates.parse(e.day)?.let { Dates.monthDay(it) } ?: e.day, style = Type.small, color = paper.muted, modifier = Modifier.width(80.dp))
                    Text((if (e.amount > 0) "+" else "") + num(e.amount) + if (g.unit.isNotEmpty()) " ${g.unit}" else "", style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                    Text(e.note, style = Type.small, color = paper.muted, modifier = Modifier.weight(1f).padding(start = 10.dp))
                    TextButton(onClick = {
                        scope.launch {
                            runCatching { Goals.put(Tudu.api.deleteGoalEntry(goalId, e.id)); entries = entries.filter { it.id != e.id } }
                                .onFailure { error = it.message }
                        }
                    }) { Text("✕", color = paper.muted) }
                }
            }
        } else {
            item("stepshead") { SectionHead(tr("Steps")) }
            item("add") { TaskQuickAdd(tr("Add a step"), askDate = true) { t, picked -> actions.quickAdd(t, goalId = goalId, picked = picked) } }
            taskItems(open, data, h, showDate = true, keyPrefix = "o")
            if (open.isEmpty()) item("nosteps") {
                Text(tr("No open steps. Add the next small thing you can do."), style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 8.dp))
            }
            if (done.isNotEmpty()) {
                item("done") { SectionHead(tr("Done")) }
                taskItems(done, data, h, keyPrefix = "d")
            }
        }
        if (history.isNotEmpty()) {
            item("history") { SectionHead(tr("History")) }
            items(if (allHistory) history else history.take(8), key = { "h" + it.id }) { e -> HistoryRow(g, e) { error = it } }
            if (history.size > 8) item("morehistory") {
                TextButton(onClick = { allHistory = !allHistory }) { Text(if (allHistory) tr("Show less") else tr("Show all {count}", "count" to history.size), color = paper.muted) }
            }
        }
        item("lines") { RuledLines(2) }
    }

    if (picking) EmojiPicker(g.icon, tr("Goal icon"), onPick = { icon -> picking = false; change(buildJsonObject { put("icon", icon) }) }, onDismiss = { picking = false })
    if (editing) {
        var title by remember { mutableStateOf(g.title) }
        var why by remember { mutableStateOf(g.why) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(tr("Goal")) },
            text = {
                Column {
                    EmojiOutlinedField(title, { title = it }, singleLine = true, label = { Text(tr("Goal")) })
                    EmojiOutlinedField(why, { why = it }, label = { Text(tr("Why it matters")) }, minLines = 2, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (title.isNotBlank()) change(buildJsonObject { put("title", title.trim()); put("why", why.trim()) })
                    editing = false
                }) { Text(tr("Save")) }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(tr("Cancel")) } },
        )
    }
    if (confirmDelete) DeleteGoalDialog(g, data, onDismiss = { confirmDelete = false }, onDeleted = onBack, onError = { error = it })
}

/**
 * Do something to a goal on the server that also changes its steps. Ticks still waiting
 * on the phone go first, so they can't arrive afterwards and undo it.
 */
private suspend fun changeSteps(context: Context, call: suspend () -> Goal): String? = try {
    if (Tudu.store.hasPending()) Tudu.syncNow(context)
    Goals.put(call())
    Tudu.syncNow(context)
    null
} catch (e: Exception) {
    e.message ?: tr("Couldn't reach the server")
}

/** The two ways to take a goal off the trophy shelf. */
@Composable
private fun UndoAchievedItems(g: Goal, onPicked: () -> Unit, onError: (String?) -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val number = g.kind == "number"

    @Composable
    fun item(title: String, about: String, action: suspend () -> Goal) = DropdownMenuItem(
        text = {
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(title)
                Text(about, style = Type.small, color = paper.muted)
            }
        },
        // Not the screen's own scope: the card this menu sits on moves out of the shelf.
        onClick = { onPicked(); Tudu.scope.launch { onError(changeSteps(context, action)) } },
    )
    item(tr("Only undo Achieved"), if (number) tr("Keeps the amounts you added") else tr("Keeps your ticked boxes")) {
        Tudu.api.updateGoal(g.id, buildJsonObject { put("status", "active") })
    }
    item(tr("Reset the whole goal"), if (number) tr("Removes every amount and starts over") else tr("Unticks every box and starts over")) {
        Tudu.api.resetGoal(g.id)
    }
}

@Composable
private fun UndoAchieved(g: Goal, modifier: Modifier = Modifier, onError: (String?) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        PaperButton(tr("↶ Undo Achieved ▾")) { menu = true }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) { UndoAchievedItems(g, { menu = false }, onError) }
    }
}

@Composable
private fun HistoryRow(g: Goal, e: GoalEvent, onError: (String?) -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    val at = Dates.localDateTime(e.at)
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            EmojiText(
                e.text, style = if (e.undone) Type.body.copy(textDecoration = TextDecoration.LineThrough) else Type.body,
                color = if (e.undone) paper.muted else paper.text,
            )
            val time = at?.let { "${Dates.relative(it.toLocalDate())} ${Dates.time(it.toLocalTime().withSecond(0).withNano(0).toString()) ?: ""}" } ?: ""
            Text(if (e.undone) tr("{time} · undone", "time" to time) else time, style = Type.small, color = paper.muted)
        }
        if (e.can_undo && e.kind == "achieved") UndoAchieved(g, onError = onError)
        else if (e.can_undo) TextButton(enabled = !busy, onClick = {
            busy = true
            Tudu.scope.launch { onError(changeSteps(context) { Tudu.api.undoGoalEvent(g.id, e.id) }); busy = false }
        }) { Text(tr("↶ Undo"), color = paper.text) }
    }
}

@Composable
private fun DeleteGoalDialog(g: Goal, data: Snapshot, onDismiss: () -> Unit, onDeleted: () -> Unit, onError: (String?) -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val own = g.steps(data.tasks).any { it.goal_id == g.id }

    fun delete(keepSteps: Boolean) {
        busy = true
        scope.launch {
            try {
                if (Tudu.store.hasPending()) Tudu.syncNow(context)
                Tudu.api.deleteGoal(g.id, keepSteps)
                Tudu.scope.launch { Tudu.syncNow(context) }
                onDismiss()
                onDeleted()
                Goals.remove(g.id)
            } catch (e: Exception) {
                onDismiss()
                onError(e.message ?: tr("Couldn't reach the server"))
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Delete “{g}”?", "g" to g.title)) },
        text = { Text((if (own) tr("Its steps can be deleted with it, or kept as ordinary tasks.") + " " else "") + tr("This can't be undone.")) },
        confirmButton = { TextButton(enabled = !busy, onClick = { delete(false) }) { Text(if (own) tr("Delete with steps") else tr("Delete"), color = paper.danger) } },
        dismissButton = {
            Row {
                if (own) TextButton(enabled = !busy, onClick = { delete(true) }) { Text(tr("Keep steps")) }
                TextButton(onClick = onDismiss) { Text(tr("Cancel")) }
            }
        },
    )
}

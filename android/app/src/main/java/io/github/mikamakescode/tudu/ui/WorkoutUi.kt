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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.DONE
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.EASY_ON
import io.github.mikamakescode.tudu.data.EFFORTS
import io.github.mikamakescode.tudu.data.EQUIPMENT
import io.github.mikamakescode.tudu.data.GOALS
import io.github.mikamakescode.tudu.data.LEVELS
import io.github.mikamakescode.tudu.data.REPS
import io.github.mikamakescode.tudu.data.Routine
import io.github.mikamakescode.tudu.data.RoutineExercise
import io.github.mikamakescode.tudu.data.SKIPPED
import io.github.mikamakescode.tudu.data.STARTED
import io.github.mikamakescode.tudu.data.SuggestAsk
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.TIME
import io.github.mikamakescode.tudu.data.WEEKDAYS
import io.github.mikamakescode.tudu.data.WEIGHT
import io.github.mikamakescode.tudu.data.Workout
import io.github.mikamakescode.tudu.data.WorkoutExercise
import io.github.mikamakescode.tudu.data.WorkoutKind
import io.github.mikamakescode.tudu.data.WorkoutSet
import io.github.mikamakescode.tudu.data.WorkoutSuggestion
import io.github.mikamakescode.tudu.data.Workouts
import io.github.mikamakescode.tudu.data.clockText
import io.github.mikamakescode.tudu.data.json
import io.github.mikamakescode.tudu.data.setText
import io.github.mikamakescode.tudu.data.setsText
import io.github.mikamakescode.tudu.data.toggled
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt
import io.github.mikamakescode.tudu.tr

private val SENTENCES = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)

// ---------- Numbers to type ----------

private enum class Num { Whole, Decimal, Seconds, Minutes }

private fun shownNumber(n: Double, kind: Num): String = when {
    n == 0.0 -> ""
    kind == Num.Minutes && n % 60 == 0.0 -> "${(n / 60).toInt()}"
    kind == Num.Minutes || (kind == Num.Seconds && n >= 60) -> clockText(n.toInt())
    n % 1 == 0.0 -> "${n.toLong()}"
    else -> "$n"
}

/** "22,5" and "22.5" are the same, and times may be "24:30". Null when it isn't a number. */
internal fun readNumber(text: String, minutes: Boolean = false, clock: Boolean = minutes): Double? {
    val s = text.trim().replace(',', '.')
    if (s.isEmpty()) return 0.0
    if (clock && Regex("""\d{1,4}(:[0-5]?\d){1,2}""").matches(s)) return s.split(':').fold(0) { sum, x -> sum * 60 + x.toInt() }.toDouble()
    if (!Regex("""\d{1,6}(\.\d*)?|\.\d+""").matches(s)) return null
    return s.toDouble() * if (minutes) 60 else 1
}

/** A small box for a number. Zero shows as empty; touching it selects what is there. */
@Composable
private fun NumberBox(value: Double, kind: Num, about: String, max: Int = 1000, width: Dp = 66.dp, hint: String = "", onChange: (Double) -> Unit) {
    val paper = LocalPaper.current
    var typed by remember { mutableStateOf<TextFieldValue?>(null) }
    fun read(s: String): Double? = readNumber(s, minutes = kind == Num.Minutes, clock = kind == Num.Minutes || kind == Num.Seconds)
        ?.let { if (kind == Num.Decimal) (it * 100).roundToInt() / 100.0 else it.roundToInt().toDouble() }?.takeIf { it <= max }
    val text = typed ?: TextFieldValue(shownNumber(value, kind))
    val shape = RoundedCornerShape(8.dp)
    BasicTextField(
        text,
        onValueChange = { new ->
            val before = typed?.text
            typed = new
            if (new.text != before) read(new.text)?.let { if (it != value) onChange(it) }
        },
        Modifier.width(width).onFocusChanged {
            typed = if (it.isFocused) shownNumber(value, kind).let { s -> TextFieldValue(s, TextRange(0, s.length)) } else null
        }.semantics { contentDescription = about },
        singleLine = true,
        textStyle = Type.body.copy(color = paper.text, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(paper.pen),
        keyboardOptions = KeyboardOptions(keyboardType = when (kind) { Num.Whole -> KeyboardType.Number; Num.Decimal -> KeyboardType.Decimal; else -> KeyboardType.Text }),
    ) { inner ->
        Box(
            Modifier.heightIn(min = 44.dp).clip(shape).background(paper.surface)
                .border(BorderStroke(1.dp, if (typed != null && read(text.text) == null) paper.danger else paper.borderStrong), shape).padding(horizontal = 4.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (text.text.isEmpty()) Text(hint, style = Type.body, color = paper.muted)
            inner()
        }
    }
}

@Composable
private fun BackRow(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = tr("Back"), onClick = onBack)
        Spacer(Modifier.width(12.dp))
        EmojiText(title, style = Type.heading, color = LocalPaper.current.titleInk)
    }
}

private val MEASURES = listOf(WEIGHT to tr("Weight"), REPS to tr("Reps"), TIME to tr("Time##length"))

// ---------- One workout ----------

/** Tick off the sets, or write down the time and distance. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkoutScreen(uid: String, status: SyncStatus, pending: Int, onBack: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val today = Dates.today()
    val state by Workouts.state.collectAsState()
    var shown by remember(uid) { mutableStateOf(Workouts.open(uid)) }
    var clearing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf("") }
    var measure by remember { mutableStateOf(WEIGHT) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // Also follows another device; what is typed here is already in the state.
    LaunchedEffect(state) { shown = Workouts.open(uid) }

    val w = shown
    if (w == null) {
        Page(status, pending) {
            item("top") { BackRow(tr("Workout"), onBack) }
            item("gone") { Text(tr("This workout isn't here any more."), style = Type.body, color = paper.muted, modifier = Modifier.padding(top = 12.dp)) }
        }
        return
    }
    val routine = state.routine(w.routine_id)
    val known = state.plan.any { it.uid == uid }

    /** Something was written: the workout has begun, and so it is on a day that has come. */
    fun change(new: Workout) {
        val next = if (new.begun) new else new.copy(status = STARTED, day = today.toString())
        shown = next
        Tudu.writeWorkout(context, next)
    }
    fun changeExercise(i: Int, e: WorkoutExercise) = change(w.copy(exercises = w.exercises.toMutableList().also { it[i] = e }))
    fun changeSet(i: Int, n: Int, s: WorkoutSet) = changeExercise(i, w.exercises[i].let { e -> e.copy(sets = e.sets.toMutableList().also { it[n] = s }) })
    fun setDay(day: LocalDate) {
        if (w.begun) change(w.copy(day = minOf(day, today).toString()))
        else if (known) Workouts.moved(uid, day)?.let { Tudu.writeWorkout(context, it) }
    }

    Page(status, pending) {
        item("top") { BackRow(w.name, onBack) }
        item("head") {
            Column(Modifier.padding(end = 8.dp, top = 8.dp, bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiIcon(w.shownIcon, 24.sp)
                    Spacer(Modifier.width(10.dp))
                    val day = Dates.parse(w.day) ?: today
                    Text(
                        (when (w.status) { DONE -> tr("Done") + " · "; SKIPPED -> tr("Skipped") + " · "; else -> "" }) + Dates.relative(day),
                        Modifier.weight(1f), style = Type.hand, color = paper.pen,
                    )
                    if (known || w.begun) PaperButton(if (w.begun) tr("Another day") else tr("Move…")) { pickDate(context, day, ::setDay) }
                }
                if (routine != null && routine.note.isNotEmpty()) EmojiText(routine.note, Modifier.padding(top = 8.dp), style = Type.body, color = paper.text)
                if (routine != null && routine.link.isNotEmpty()) PaperButton(tr("▶ Open the video"), selected = true, modifier = Modifier.padding(top = 10.dp)) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(routine.link))) }
                }
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 8.dp)) }
            }
        }
        itemsIndexed(w.exercises, key = { i, _ -> "x$i" }) { i, e ->
            val last = state.lastSets(e.name, uid, w.day)
            WorkoutCard {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        EmojiText(e.name, style = Type.heading.copy(fontSize = 19.sp, lineHeight = 24.sp), color = paper.text)
                        if (e.note.isNotEmpty()) EmojiText(e.note, style = Type.small, color = paper.muted)
                        Text(
                            last?.let { tr("Last time ({day}): {sets}", "day" to Dates.parse(it.day)?.let(Dates::shortMonthDay), "sets" to setsText(it.sets, e.measure)) } ?: tr("First time"),
                            style = Type.small, color = paper.muted,
                        )
                    }
                    IconButton(onClick = { change(w.copy(exercises = w.exercises.filterIndexed { n, _ -> n != i })) }) {
                        Icon(Icons.Outlined.Close, tr("Leave out {name} today", "name" to e.name), tint = paper.muted, modifier = Modifier.size(20.dp))
                    }
                }
                e.sets.forEachIndexed { n, s ->
                    val about = tr("{e}, set {n}", "e" to e.name, "n" to n + 1)
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${n + 1}", Modifier.width(20.dp), style = Type.small, color = paper.muted)
                        if (e.measure == WEIGHT) {
                            NumberBox(s.weight, Num.Decimal, tr("{about}: kilos", "about" to about), hint = "0") { changeSet(i, n, s.copy(weight = it)) }
                            Text(" " + tr("kg ×") + " ", style = Type.body, color = paper.text)
                        }
                        if (e.measure == TIME) {
                            NumberBox(s.seconds.toDouble(), Num.Seconds, tr("{about}: seconds", "about" to about), max = 7200, hint = "0") { changeSet(i, n, s.copy(seconds = it.toInt())) }
                            Text(if (s.seconds < 60) " " + tr("seconds") else " " + tr("min"), style = Type.body, color = paper.text)
                        } else {
                            NumberBox(s.reps.toDouble(), Num.Whole, tr("{about}: repetitions", "about" to about), width = 56.dp, hint = "0") { changeSet(i, n, s.copy(reps = it.toInt())) }
                            Text(" " + tr("reps"), style = Type.body, color = paper.text)
                        }
                        Spacer(Modifier.weight(1f))
                        Box(
                            Modifier.size(46.dp).clip(CircleShape).background(if (s.done) paper.text else Color.Transparent)
                                .border(BorderStroke(2.dp, if (s.done) paper.text else paper.borderStrong), CircleShape)
                                .clickable(role = Role.Checkbox) { changeSet(i, n, s.copy(done = !s.done)) }
                                .semantics { contentDescription = tr("{about} done", "about" to about); selected = s.done },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Outlined.Check, null, tint = if (s.done) paper.bg else paper.borderStrong, modifier = Modifier.size(22.dp)) }
                    }
                    HorizontalDivider(color = paper.rule)
                }
                Row {
                    TextButton(onClick = { changeExercise(i, e.copy(sets = e.sets + (e.sets.lastOrNull() ?: WorkoutSet(reps = 10, seconds = 30)).copy(done = false))) }) { Text(tr("+ Set"), color = paper.text) }
                    if (e.sets.size > 1) TextButton(onClick = { changeExercise(i, e.copy(sets = e.sets.dropLast(1))) }) { Text(tr("− Set"), color = paper.text) }
                }
            }
        }
        if (w.type.exercises) item("add") {
            Column(Modifier.padding(end = 8.dp, bottom = 12.dp)) {
                EmojiOutlinedField(adding, { adding = it.take(80) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Another exercise")) }, keyboardOptions = SENTENCES)
                if (adding.isNotBlank()) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MEASURES.forEach { (key, name) -> PaperButton(name, selected = measure == key) { measure = key } }
                    PaperButton(tr("Add")) {
                        val sets = state.lastSets(adding, uid, w.day)?.sets?.map { it.copy(done = false) }
                            ?: listOf(if (measure == TIME) WorkoutSet(seconds = 30) else WorkoutSet(reps = 10))
                        change(w.copy(exercises = w.exercises + WorkoutExercise(adding.trim(), measure, sets = sets)))
                        adding = ""
                    }
                }
            }
        }
        item("rest") {
            WorkoutCard {
                state.lastOf(w.routine_id, uid, w.day)?.let { l ->
                    val text = w.copy(seconds = l.seconds, metres = l.metres).doneText
                    if (text.isNotEmpty()) Text(tr("Last time ({day}): {sets}", "day" to Dates.parse(l.day)?.let(Dates::shortMonthDay), "sets" to text), style = Type.small, color = paper.muted, modifier = Modifier.padding(bottom = 8.dp))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NumberBox(w.seconds.toDouble(), Num.Minutes, tr("Time in minutes, such as 25 or 24:30"), max = 86_400, width = 84.dp, hint = routine?.minutes?.takeIf { it > 0 }?.toString() ?: "0") { change(w.copy(seconds = it.toInt())) }
                        Text(" " + tr("min"), style = Type.body, color = paper.text)
                    }
                    w.type.km?.let { km ->
                        val unit = if (km) 1000 else 1
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            NumberBox(
                                w.metres.toDouble() / unit, if (km) Num.Decimal else Num.Whole, if (km) tr("Distance in kilometres") else tr("Distance in metres"), max = if (km) 500 else 100_000, width = 84.dp,
                                hint = routine?.metres?.takeIf { it > 0 }?.let { shownNumber(it.toDouble() / unit, Num.Decimal) } ?: "0",
                            ) { change(w.copy(metres = (it * unit).roundToInt())) }
                            Text(if (km) " " + tr("km") else " m", style = Type.body, color = paper.text)
                        }
                    }
                }
                if (w.pace.isNotEmpty()) Text(w.pace, style = Type.label, color = paper.text, modifier = Modifier.padding(top = 8.dp))
                Text(tr("How did it feel?"), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(tr("Easy"), tr("Just right"), tr("Hard")).forEachIndexed { n, name ->
                        PaperButton(name, selected = w.feeling == n + 1) { change(w.copy(feeling = if (w.feeling == n + 1) 0 else n + 1)) }
                    }
                }
                EmojiOutlinedField(
                    w.note, { change(w.copy(note = it.take(2000))) }, Modifier.fillMaxWidth().padding(top = 10.dp),
                    label = { Text(if (w.type == WorkoutKind.Vr) tr("Which songs, what score?") else tr("Anything for next time?")) }, keyboardOptions = SENTENCES,
                )
            }
        }
        item("end") {
            Column(Modifier.imePadding()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (w.status != DONE) {
                        PaperButton(tr("✓ Done"), selected = true) { Tudu.writeWorkout(context, w.finished(today)); onBack() }
                        if (known && w.status != SKIPPED) PaperButton(tr("Skip")) { Workouts.skipped(uid)?.let { Tudu.writeWorkout(context, it) }; onBack() }
                    }
                    if (w.begun) TextButton(onClick = { clearing = true }) { Text(if (w.planned_day != null) tr("Clear…") else tr("Delete…"), color = paper.danger) }
                }
                if (w.status != DONE && w.exercises.isNotEmpty()) Text(tr("If you tick no sets, Done counts them all as they stand."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
    if (clearing) AlertDialog(
        onDismissRequest = { clearing = false },
        title = { Text(if (w.planned_day != null) tr("Clear what you wrote?") else tr("Delete this workout?")) },
        text = { Text(if (w.planned_day != null) tr("The workout goes back to its day in the plan.") else tr("This can't be undone.")) },
        confirmButton = {
            TextButton(onClick = {
                clearing = false
                scope.launch { error = Workouts.forget(Tudu.api, uid); if (error == null) onBack() }
            }) { Text(if (w.planned_day != null) tr("Clear") else tr("Delete"), color = paper.danger) }
        },
        dismissButton = { TextButton(onClick = { clearing = false }) { Text(tr("Cancel")) } },
    )
}

// ---------- A routine ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayPicker(days: String, onChange: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        WEEKDAYS.forEachIndexed { i, name ->
            val d = '0' + i
            PaperButton(name, selected = d in days) { onChange((if (d in days) days.filter { it != d } else days + d).toList().sorted().joinToString("")) }
        }
    }
}

private val routineSaver = Saver<Routine, String>(
    save = { json.encodeToString(Routine.serializer(), it) },
    restore = { json.decodeFromString(Routine.serializer(), it) },
)

/** Making a routine ([id] 0), or changing one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RoutineScreen(id: Long, status: SyncStatus, pending: Int, onBack: () -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    val start = remember { Workouts.state.value.routine(id) ?: Routine.blank(WorkoutKind.Strength) }
    var r by rememberSaveable(stateSaver = routineSaver) { mutableStateOf(start) }
    var picking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val badLink = r.type.link && r.link.isNotBlank() && !Regex("""https?://\S+""").matches(r.link.trim())
    if (picking) EmojiPicker(r.icon, tr("Icon"), onPick = { r = r.copy(icon = it); picking = false }, onDismiss = { picking = false })

    fun change(i: Int, x: RoutineExercise) { r = r.copy(exercises = r.exercises.toMutableList().also { it[i] = x }) }
    fun setKind(k: WorkoutKind) {
        // Nothing written yet: begin with what suits the kind.
        val untouched = id == 0L && r.copy(days = "", icon = "") == Routine.blank(r.type)
        r = if (untouched) Routine.blank(k).copy(days = r.days, icon = r.icon) else r.copy(kind = k.key)
    }
    fun save() {
        busy = true
        scope.launch {
            error = Workouts.change(Tudu.api) { r.tidy().let { if (id == 0L) Tudu.api.addRoutines(listOf(it)) else Tudu.api.updateRoutine(id, it) } }
            busy = false
            if (error == null) onBack()
        }
    }

    Page(status, pending) {
        item("top") { BackRow(if (id == 0L) tr("New routine") else tr("Routine"), onBack) }
        item("kind") {
            FlowRow(Modifier.padding(top = 12.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                WorkoutKind.entries.forEach { k -> PaperButton("${k.icon} ${k.label}", selected = r.type == k) { setKind(k) } }
            }
        }
        item("name") {
            Row(Modifier.padding(top = 12.dp, end = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.padding(end = 10.dp).size(52.dp).clip(RoundedCornerShape(12.dp)).background(paper.surface2).clickable(onClickLabel = tr("Choose an icon")) { picking = true },
                    contentAlignment = Alignment.Center,
                ) { EmojiIcon(r.shownIcon, 24.sp) }
                EmojiOutlinedField(r.name, { r = r.copy(name = it.take(80)) }, Modifier.weight(1f), singleLine = true, label = { Text(tr("Name, such as {name}", "name" to if (r.type == WorkoutKind.Strength) tr("Strength A") else r.type.label)) }, keyboardOptions = SENTENCES)
            }
        }
        item("days") { DayPicker(r.days) { r = r.copy(days = it) } }
        item("aims") {
            FlowRow(Modifier.padding(top = 12.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(tr("Aim for"), style = Type.body, color = paper.text)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NumberBox(r.minutes.toDouble(), Num.Whole, tr("Minutes to aim for"), max = 1440) { r = r.copy(minutes = it.toInt()) }
                    Text(" " + tr("min"), style = Type.body, color = paper.text)
                }
                r.type.km?.let { km ->
                    val unit = if (km) 1000 else 1
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NumberBox(r.metres.toDouble() / unit, if (km) Num.Decimal else Num.Whole, if (km) tr("Kilometres to aim for") else tr("Metres to aim for"), max = if (km) 500 else 100_000) { r = r.copy(metres = (it * unit).roundToInt()) }
                        Text(if (km) " " + tr("km") else " m", style = Type.body, color = paper.text)
                    }
                }
            }
        }
        if (r.type.link) item("link") {
            Column(Modifier.padding(end = 8.dp)) {
                EmojiOutlinedField(r.link, { r = r.copy(link = it.take(500)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Link to the video")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), suggest = false)
                if (badLink) Text(tr("The link must start with https://"), style = Type.small, color = paper.danger)
            }
        }
        if (r.type.exercises) {
            item("ex-head") { SectionHead(tr("Exercises")) }
            itemsIndexed(r.exercises, key = { i, _ -> "x$i" }) { i, x ->
                WorkoutCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EmojiOutlinedField(x.name, { change(i, x.copy(name = it.take(80))) }, Modifier.weight(1f), singleLine = true, label = { Text(tr("Exercise {n}", "n" to i + 1)) }, keyboardOptions = SENTENCES)
                        if (i > 0) IconButton(onClick = { r = r.copy(exercises = r.exercises.toMutableList().also { it.add(i - 1, it.removeAt(i)) }) }) { Icon(Icons.Outlined.KeyboardArrowUp, tr("Move {name} up", "name" to x.name), tint = paper.muted) }
                        IconButton(onClick = { r = r.copy(exercises = r.exercises.filterIndexed { n, _ -> n != i }) }) { Icon(Icons.Outlined.Close, tr("Remove {title}", "title" to x.name), tint = paper.muted) }
                    }
                    FlowRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MEASURES.forEach { (key, name) -> PaperButton(name, selected = x.measure == key) { change(i, x.copy(measure = key)) } }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            NumberBox(x.sets.toDouble(), Num.Whole, tr("Sets"), max = 20, width = 46.dp) { change(i, x.copy(sets = it.toInt())) }
                            Text(" " + tr("sets of"), style = Type.body, color = paper.text)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (x.measure == TIME) NumberBox(x.seconds.toDouble(), Num.Seconds, tr("Seconds"), max = 7200, width = 60.dp) { change(i, x.copy(seconds = it.toInt())) }
                            else NumberBox(x.reps.toDouble(), Num.Whole, tr("Repetitions"), width = 50.dp) { change(i, x.copy(reps = it.toInt())) }
                            Text(if (x.measure != TIME) " " + tr("reps") else if (x.seconds < 60) " " + tr("seconds") else " " + tr("min"), style = Type.body, color = paper.text)
                        }
                        if (x.measure == WEIGHT) Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(tr("from") + " ", style = Type.body, color = paper.text)
                            NumberBox(x.weight, Num.Decimal, tr("Kilos to begin with"), width = 60.dp) { change(i, x.copy(weight = it)) }
                            Text(" " + tr("kg"), style = Type.body, color = paper.text)
                        }
                    }
                    EmojiOutlinedField(x.note, { change(i, x.copy(note = it.take(300))) }, Modifier.fillMaxWidth().padding(top = 6.dp), label = { Text(tr("A tip to yourself")) }, keyboardOptions = SENTENCES)
                }
            }
            item("ex-add") {
                PaperButton(tr("+ Exercise")) {
                    r = r.copy(exercises = r.exercises + if (r.type == WorkoutKind.Rebounder) RoutineExercise(measure = TIME, sets = 1, seconds = 60) else RoutineExercise(reps = 10))
                }
            }
        }
        item("note") { EmojiOutlinedField(r.note, { r = r.copy(note = it.take(2000)) }, Modifier.fillMaxWidth().padding(end = 8.dp, top = 12.dp), label = { Text(tr("Notes")) }, keyboardOptions = SENTENCES) }
        item("end") {
            Column(Modifier.imePadding().padding(top = 14.dp)) {
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(bottom = 6.dp)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PaperButton(if (busy) tr("Saving…") else tr("Save"), selected = true) { if (!busy && !badLink) { if (r.name.isBlank()) error = tr("Give it a name first") else save() } }
                    PaperButton(tr("Cancel"), onClick = onBack)
                    if (id != 0L) TextButton(onClick = { deleting = true }) { Text(tr("Delete…"), color = paper.danger) }
                }
            }
        }
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { EmojiText(tr("Delete “{r}”?", "r" to r.name)) },
        text = { Text(tr("What you already did stays in your progress.")) },
        confirmButton = {
            TextButton(onClick = {
                deleting = false
                scope.launch { error = Workouts.change(Tudu.api) { Tudu.api.deleteRoutine(id) }; if (error == null) onBack() }
            }) { Text(tr("Delete"), color = paper.danger) }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(tr("Cancel")) } },
    )
}

// ---------- A suggested plan ----------

/** A question with answers to tap, none of them needed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(label: String, list: List<Pair<String, String>>, on: (String) -> Boolean, pick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = Type.small, color = LocalPaper.current.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            list.forEach { (key, text) -> PaperButton(text, selected = on(key)) { pick(key) } }
        }
    }
}

/** Ask your own AI for a week of routines, and add the ones you like. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuggestScreen(status: SyncStatus, pending: Int, onBack: () -> Unit, found: WorkoutSuggestion? = null) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Workouts.state.collectAsState()
    var kinds by rememberSaveable { mutableStateOf(listOf<String>()) }
    var days by rememberSaveable { mutableStateOf("024") }
    var minutes by rememberSaveable { mutableStateOf(30) }
    var wishes by rememberSaveable { mutableStateOf("") }
    var goals by rememberSaveable { mutableStateOf(listOf<String>()) }
    var effort by rememberSaveable { mutableStateOf("") }
    // Filled in from last time.
    var about by remember { mutableStateOf(state.about) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var answer by remember { mutableStateOf(found) }
    var left by remember { mutableStateOf(setOf<Int>()) }
    // The suggestion being swapped, and the names turned down in each place.
    var swapping by remember { mutableStateOf<Int?>(null) }
    var turnedDown by remember { mutableStateOf(mapOf<Int, List<String>>()) }

    fun wanted() = SuggestAsk(kinds, goals, days, minutes.coerceAtLeast(5), effort, about, wishes)
    fun swap(i: Int) {
        val plan = answer ?: return
        swapping = i
        error = null
        scope.launch {
            try {
                val other = Tudu.api.swapWorkout(wanted(), plan.routines, i, turnedDown[i].orEmpty().takeLast(20))
                turnedDown = turnedDown + (i to turnedDown[i].orEmpty() + plan.routines[i].name)
                answer = plan.copy(routines = plan.routines.mapIndexed { n, r -> if (n == i) other else r })
                left = left - i
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("Couldn't reach the server")
            }
            swapping = null
        }
    }
    fun ask() {
        busy = true
        error = null
        scope.launch {
            try {
                Workouts.remember(about)
                answer = Tudu.api.suggestWorkouts(wanted())
                left = emptySet()
                turnedDown = emptyMap()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("Couldn't reach the server")
            }
            busy = false
        }
    }
    fun add(list: List<Routine>) {
        busy = true
        scope.launch {
            error = Workouts.change(Tudu.api) { Tudu.api.addRoutines(list) }
            busy = false
            if (error == null) onBack()
        }
    }

    Page(status, pending) {
        item("top") { BackRow(tr("Suggest a plan"), onBack) }
        val a = answer
        if (!state.ai) item("no-ai") {
            Text(tr("Suggestions come from your own AI server. Add TUDU_AI_URL to the server's .env file to use them."), style = Type.body, color = paper.text, modifier = Modifier.padding(top = 12.dp, end = 8.dp))
        } else if (a == null) item("ask") {
            Column(Modifier.padding(top = 12.dp, end = 8.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("What would you like to do?"), style = Type.small, color = paper.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WorkoutKind.entries.filter { it != WorkoutKind.Other }.forEach { k ->
                        PaperButton("${k.icon} ${k.label}", selected = k.key in kinds) { kinds = if (k.key in kinds) kinds - k.key else kinds + k.key }
                    }
                }
                WorkoutKind.entries.filter { it.key in kinds }.forEach { k ->
                    Choices(tr("Your level: {label}", "label" to k.label), LEVELS, { about.levels[k.key] == it }) { about = about.withLevel(k.key, it) }
                }
                Choices(tr("What is it for?"), GOALS, { it in goals }) { goals = goals.toggled(it) }
                Text(tr("On which days?"), style = Type.small, color = paper.muted)
                DayPicker(days) { days = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NumberBox(minutes.toDouble(), Num.Whole, tr("Minutes each time"), max = 240) { minutes = it.toInt() }
                    Text(" " + tr("minutes each time"), style = Type.body, color = paper.text)
                }
                Choices(tr("How hard?"), EFFORTS, { it == effort }) { effort = if (effort == it) "" else it }
                Choices(tr("What do you have?"), EQUIPMENT, { it in about.equipment }) { about = about.withEquipment(it) }
                Choices(tr("Go easy on"), EASY_ON, { it in about.easy_on }) { about = about.withEasyOn(it) }
                Text(tr("Only the days are needed. Your levels, what you have and what to go easy on are remembered for next time."), style = Type.small, color = paper.muted)
                EmojiOutlinedField(wishes, { wishes = it.take(2000) }, Modifier.fillMaxWidth(), minLines = 2, label = { Text(tr("Anything it should know?")) }, placeholder = { Text(tr("I'd like the evenings free, and I get bored of long runs.")) }, keyboardOptions = SENTENCES)
                error?.let { Text(it, style = Type.small, color = paper.danger) }
                PaperButton(if (busy) tr("Thinking… this can take a minute or two") else tr("Suggest a plan"), selected = true) { if (!busy && days.isNotEmpty()) ask() }
            }
        } else {
            item("summary") { Text(a.summary, style = Type.body, color = paper.text, modifier = Modifier.padding(top = 12.dp, end = 8.dp, bottom = 10.dp)) }
            itemsIndexed(a.routines) { i, r ->
                WorkoutCard {
                    Row(Modifier.fillMaxWidth().clickable { left = if (i in left) left - i else left + i }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(i !in left, onCheckedChange = { left = if (it) left - i else left + i })
                        EmojiIcon(r.shownIcon, 20.sp)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(r.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                            Text(listOf(r.daysText, r.about).filter { it.isNotEmpty() }.joinToString(" · "), style = Type.small, color = paper.muted)
                        }
                    }
                    if (r.note.isNotEmpty()) Text(r.note, style = Type.small, color = paper.text, modifier = Modifier.padding(vertical = 4.dp))
                    r.exercises.forEach { x ->
                        Text("${x.name}: ${if (x.sets > 1) "${x.sets} × " else ""}${setText(x.measure, x.reps, x.weight, x.seconds)}${if (x.note.isNotEmpty()) ". ${x.note}" else ""}", style = Type.small, color = paper.muted)
                    }
                    if (r.link.isNotEmpty()) TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.link))) } }) { Text(tr("Look for videos on YouTube"), color = paper.text) }
                    PaperButton(if (swapping == i) tr("Finding another…") else tr("Swap this one"), modifier = Modifier.padding(top = 6.dp)) { if (swapping == null && !busy) swap(i) }
                }
            }
            item("add") {
                Column(Modifier.padding(end = 8.dp)) {
                    Text(tr("This comes from an AI, so use your own judgement. You can change everything after adding it, and the routines you already have stay."), style = Type.small, color = paper.muted, modifier = Modifier.padding(bottom = 10.dp))
                    error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(bottom = 6.dp)) }
                    val chosen = a.routines.filterIndexed { i, _ -> i !in left }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (chosen.isNotEmpty()) PaperButton(if (busy) tr("Adding…") else if (chosen.size == 1) tr("Add this routine") else tr("Add these {count}", "count" to chosen.size), selected = true) { if (!busy && swapping == null) add(chosen) }
                        PaperButton(tr("Ask again")) { if (swapping == null) { answer = null; error = null } }
                    }
                }
            }
        }
    }
}

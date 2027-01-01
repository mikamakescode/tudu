package io.github.mikamakescode.tudu.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.NextPlan
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.Weekend
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.data.Dates
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import io.github.mikamakescode.tudu.data.spentSec
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.Task
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import io.github.mikamakescode.tudu.tr

fun pickDate(context: Context, start: LocalDate?, onPick: (LocalDate) -> Unit) = pickDate(context, start, null, onPick)

/** [from]: the first day that can be picked. */
fun pickDate(context: Context, start: LocalDate?, from: LocalDate?, onPick: (LocalDate) -> Unit) {
    val d = start ?: Dates.today()
    DatePickerDialog(context, { _, y, m, day -> onPick(LocalDate.of(y, m + 1, day)) }, d.year, d.monthValue - 1, d.dayOfMonth).apply {
        if (from != null) datePicker.minDate = from.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.show()
}

fun pickTime(context: Context, start: LocalTime?, onPick: (LocalTime) -> Unit) {
    val t = start ?: LocalTime.of(9, 0)
    TimePickerDialog(context, { _, h, m -> onPick(LocalTime.of(h, m)) }, t.hour, t.minute, DateFormat.is24HourFormat(context)).show()
}

@Composable
private fun MenuLine(icon: ImageVector, text: String, hint: String? = null, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = paper.text)
        Spacer(Modifier.width(16.dp))
        Text(text, style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
        if (hint != null) Text(hint, style = Type.small, color = paper.muted)
    }
}

/** The days to move something to with one tap. [after]: the day it has now, for "One day later". */
@Composable
private fun DayLines(after: LocalDate?, go: (LocalDate) -> Unit) {
    val today = Dates.today()
    MenuLine(Icons.Outlined.Today, tr("Today"), Dates.shortDay(today)) { go(today) }
    MenuLine(Icons.Outlined.WbSunny, tr("Tomorrow"), Dates.shortDay(today.plusDays(1))) { go(today.plusDays(1)) }
    MenuLine(Icons.Outlined.Weekend, tr("This weekend"), Dates.shortMonthDay(Dates.nextSaturday(today))) { go(Dates.nextSaturday(today)) }
    MenuLine(Icons.Outlined.NextPlan, tr("Next week"), Dates.shortMonthDay(Dates.nextMonday(today))) { go(Dates.nextMonday(today)) }
    if (after != null) MenuLine(Icons.Outlined.Redo, tr("One day later"), Dates.shortMonthDay(after.plusDays(1))) { go(after.plusDays(1)) }
}

/** Another day for a chore's coming time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChoreDaySheet(title: String, due: LocalDate?, onMove: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val today = Dates.today()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = LocalPaper.current.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
            EmojiText(title, style = Type.heading, color = LocalPaper.current.text, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp), maxLines = 2)
            fun go(d: LocalDate) { onMove(d); onDismiss() }
            DayLines(due?.takeIf { it >= today }, ::go)
            MenuLine(Icons.Outlined.CalendarMonth, tr("Pick a date…")) { pickDate(context, due?.takeIf { it >= today } ?: today, today) { go(it) } }
        }
    }
}

/** Quick date changes: today, tomorrow, the weekend, next week, a day later, someday. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DateSheet(
    task: Task,
    onMove: (LocalDate?) -> Unit,
    onChange: (io.github.mikamakescode.tudu.data.Fields) -> Unit,
    onDismiss: () -> Unit,
    onSnooze: ((Int) -> Unit)? = null,
    onPlant: (() -> Unit)? = null,
    /** For a care round: the plants in it, and how to push one of them on. */
    roundPlants: List<Task> = emptyList(),
    onSnoozeOne: ((Task) -> Unit)? = null,
) {
    val context = LocalContext.current
    val due = Dates.parse(task.due_date)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = LocalPaper.current.surface) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
            EmojiText(task.title, style = Type.heading, color = LocalPaper.current.text, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp), maxLines = 2)
            fun go(d: LocalDate?) { onMove(d); onDismiss() }
            DayLines(due, ::go)
            MenuLine(Icons.Outlined.Inbox, tr("Someday"), tr("No date")) { go(null) }
            MenuLine(Icons.Outlined.CalendarMonth, tr("Pick a date…")) { pickDate(context, due) { go(it) } }
            Column(Modifier.padding(horizontal = 24.dp, vertical = 6.dp)) {
                Text(tr("Time"), style = Type.handSmall, color = LocalPaper.current.muted)
                TimeChips(task.due_time) { onChange(fields("due_time" to it)) }
                Text(tr("How long it takes"), style = Type.handSmall, color = LocalPaper.current.muted)
                DurationChips(task.duration_min) { onChange(fields("duration_min" to it)) }
            }
            if (roundPlants.isNotEmpty() && !task.done && onSnoozeOne != null) {
                Text(tr("Skip one, soil still wet? (+2 days)"), style = Type.handSmall, color = LocalPaper.current.muted, modifier = Modifier.padding(start = 24.dp, top = 10.dp))
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                ) {
                    roundPlants.forEach { k -> PaperChip(k.title.substringAfter(' '), false) { onSnoozeOne(k); onDismiss() } }
                }
            }
            if ((task.plant_id != null || task.plant_care?.startsWith("round-") == true) && !task.done) {
                // Plant care: the soil is still wet, so ask again in a few days.
                Text(tr("Soil still wet?"), style = Type.handSmall, color = LocalPaper.current.muted, modifier = Modifier.padding(start = 24.dp, top = 10.dp))
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                ) {
                    listOf(1, 2, 3, 5).forEach { d -> PaperChip(if (d == 1) tr("+1 day") else tr("+{day} days", "day" to d), false) { onSnooze?.invoke(d); onDismiss() } }
                    if (onPlant != null) PaperChip(tr("🌱 Plant"), false) { onPlant(); onDismiss() }
                }
            }
        }
    }
}

@Composable
internal fun PaperChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val paper = LocalPaper.current
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text, style = Type.label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = paper.hlSoft,
            selectedLabelColor = paper.text,
            labelColor = paper.text,
            containerColor = paper.surface,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true, selected = selected,
            borderColor = paper.borderStrong, selectedBorderColor = paper.text,
        ),
    )
}

@Composable
private fun Field(label: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 14.dp)) {
        Text(label, style = Type.handSmall, color = LocalPaper.current.muted)
        Spacer(Modifier.height(4.dp))
        content()
    }
}

private fun isoReminder(date: LocalDate, time: LocalTime): String =
    LocalDateTime.of(date, time).atZone(ZoneId.systemDefault()).toInstant().toString()

/**
 * Everything about a task on one sheet. Changes are saved when the sheet closes.
 */
/** "4:05" or "1:02:30". */
fun clock(sec: Long): String {
    val h = sec / 3600
    val m = sec % 3600 / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditor(
    task: Task,
    projects: List<Project>,
    subtasks: List<Task>,
    actions: Actions,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val paper = LocalPaper.current
    var title by remember { mutableStateOf(task.title) }
    var notes by remember { mutableStateOf(task.notes) }
    var date by remember { mutableStateOf(Dates.parse(task.due_date)) }
    var time by remember { mutableStateOf(task.due_time?.let { runCatching { LocalTime.parse(it) }.getOrNull() }) }
    var duration by remember { mutableStateOf(task.duration_min) }
    var priority by remember { mutableStateOf(task.priority) }
    var project by remember { mutableStateOf(task.project_id) }
    var repeat by remember { mutableStateOf(task.recurrence) }
    var remind by remember { mutableStateOf(task.remind_at) }
    var newSub by remember { mutableStateOf("") }

    fun save() {
        val f = buildMap {
            if (title.isNotBlank() && title.trim() != task.title) put("title", jsonOf(title.trim()))
            if (notes != task.notes) put("notes", jsonOf(notes))
            if (date?.toString() != task.due_date) put("due_date", jsonOf(date))
            val t = time?.format(DateTimeFormatter.ofPattern("HH:mm"))
            if (t != task.due_time) put("due_time", jsonOf(t))
            if (duration != task.duration_min) put("duration_min", jsonOf(duration))
            if (priority != task.priority) put("priority", jsonOf(priority))
            if (project != task.project_id) put("project_id", jsonOf(project))
            if (repeat != task.recurrence) put("recurrence", jsonOf(repeat))
            if (remind != task.remind_at) put("remind_at", jsonOf(remind))
        }
        if (f.isNotEmpty()) actions.update(task.id, f)
    }

    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = { save(); onDismiss() }, sheetState = sheet, containerColor = paper.surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EmojiBasicField(
                    value = title,
                    onValueChange = { title = it.replace("\n", " ") },
                    textStyle = Type.heading.copy(color = paper.text),
                    cursorBrush = SolidColor(paper.pen),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.weight(1f),
                )
                EmojiAddButton { title = withEmoji(title, it) }
                IconButton(onClick = { save(); onDismiss() }) { Icon(Icons.Outlined.Close, tr("Close"), tint = paper.muted) }
            }

            Field(tr("When")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val today = Dates.today()
                    PaperChip(tr("No date"), date == null) { date = null; time = null }
                    PaperChip(tr("Today"), date == today) { date = today }
                    PaperChip(tr("Tomorrow"), date == today.plusDays(1)) { date = today.plusDays(1) }
                    val other = date != null && date != today && date != today.plusDays(1)
                    PaperChip(if (other) Dates.relative(date!!) else tr("Pick a date…"), other) { pickDate(context, date) { date = it } }
                }
            }
            Field(tr("Time")) {
                TimeChips(time?.toString()?.take(5)) { t ->
                    time = t?.let { LocalTime.parse(it) }
                    // A time needs a day: today, until another is picked.
                    if (t != null && date == null) date = Dates.today()
                }
            }
            Field(tr("How long it takes")) { DurationChips(duration) { duration = it } }
            Field(tr("Timer")) {
                val all by Tudu.store.data.collectAsState()
                val live = all.tasks.find { it.id == task.id } ?: task
                val running = live.timer_started_at != null
                var now by remember { mutableStateOf(java.time.Instant.now()) }
                if (running) LaunchedEffect(live.timer_started_at) {
                    while (true) {
                        now = java.time.Instant.now()
                        kotlinx.coroutines.delay(1000)
                    }
                }
                val spent = live.spentSec(now)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (running) PaperChip(tr("Stop timer"), true) { actions.timer(task.id, false) }
                    else PaperChip(if (spent > 0) tr("Start again") else tr("Start timer"), false) { actions.timer(task.id, true) }
                    if (spent > 0 || running) {
                        Text(
                            clock(spent) + (live.duration_min?.let { " " + tr("of {duration_min}", "duration_min" to Dates.duration(it)) } ?: ""),
                            style = Type.handSmall, color = paper.pen,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                }
            }
            Field(tr("Reminder")) {
                val at = Dates.localDateTime(remind)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperChip(tr("None"), remind == null) { remind = null }
                    val d = date
                    val t = time
                    if (d != null && t != null) {
                        listOf(0L to tr("At the time"), 10L to tr("10 min before"), 30L to tr("30 min before"), 60L to tr("1 h before")).forEach { (before, label) ->
                            val iso = isoReminder(d, t.minusMinutes(before))
                            PaperChip(label, remind != null && Instant.parse(remind).toString() == iso) { remind = iso }
                        }
                    }
                    PaperChip(
                        at?.let { "${Dates.relative(it.toLocalDate())} ${Dates.time(it.toLocalTime().toString().take(5))}" } ?: tr("Pick a time…"),
                        remind != null && (d == null || t == null),
                    ) {
                        pickDate(context, at?.toLocalDate() ?: d) { day -> pickTime(context, at?.toLocalTime() ?: t) { tm -> remind = isoReminder(day, tm) } }
                    }
                }
            }
            Field(tr("Priority")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(tr("None"), tr("Low"), tr("Medium"), tr("High")).forEachIndexed { i, label -> PaperChip(label, priority == i) { priority = i } }
                }
            }
            Field(tr("Project")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperChip(tr("None"), project == null) { project = null }
                    projects.filter { !it.archived || it.id == project }.forEach { p ->
                        PaperChip(p.name, project == p.id) { project = p.id }
                    }
                }
            }
            Field(tr("Repeat")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf(null to tr("Never"), "daily" to tr("Daily"), "weekdays" to tr("Weekdays"), "weekly" to tr("Weekly"), "monthly" to tr("Monthly"), "yearly" to tr("Yearly")) +
                        // Set on the web: N times a week on any days. Shown so it can be kept or changed.
                        (if (task.recurrence == "perweek") listOf("perweek" to tr("{every}× a week", "every" to task.recur_every)) else emptyList()))
                        .forEach { (v, label) -> PaperChip(label, repeat == v) { repeat = v } }
                }
            }
            Field(tr("Notes")) {
                EmojiBasicField(
                    value = notes,
                    onValueChange = { notes = it },
                    textStyle = Type.body.copy(color = paper.text),
                    cursorBrush = SolidColor(paper.pen),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(paper.surface2)
                        .padding(12.dp)
                        .height(96.dp),
                )
            }
            if (task.parent_id == null) {
                Field(tr("Steps")) {
                    Column {
                        subtasks.forEach { s ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TickBox(s.done, 0) { actions.toggle(s) }
                                Text(s.title, style = Type.body, color = if (s.done) paper.muted else paper.text, modifier = Modifier.weight(1f))
                                IconButton(onClick = { actions.delete(s.id) }) { Icon(Icons.Outlined.Close, tr("Remove step"), tint = paper.muted, modifier = Modifier.size(18.dp)) }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.padding(horizontal = 15.dp).size(14.dp).clip(CircleShape).background(paper.border))
                            EmojiBasicField(
                                value = newSub,
                                onValueChange = {
                                    if (it.endsWith("\n")) {
                                        if (newSub.isNotBlank()) actions.quickAdd(newSub, parentId = task.id)
                                        newSub = ""
                                    } else newSub = it
                                },
                                textStyle = Type.body.copy(color = paper.text),
                                cursorBrush = SolidColor(paper.pen),
                                modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                                decorationBox = { inner -> Box { if (newSub.isEmpty()) Text(tr("Add a step"), style = Type.body, color = paper.muted); inner() } },
                            )
                            if (newSub.isNotBlank()) TextButton(onClick = { actions.quickAdd(newSub, parentId = task.id); newSub = "" }) { Text(tr("Add")) }
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(top = 20.dp), color = paper.border)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { onDelete(); onDismiss() }) {
                    Icon(Icons.Outlined.DeleteOutline, null, tint = paper.danger)
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Delete"), color = paper.danger, style = Type.label)
                }
                TextButton(onClick = { save(); onDismiss() }) { Text(tr("Done"), style = Type.label, color = paper.text) }
            }
        }
    }
}

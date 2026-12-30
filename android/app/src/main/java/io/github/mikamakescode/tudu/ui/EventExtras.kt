package io.github.mikamakescode.tudu.ui

import android.content.ActivityNotFoundException
import android.content.Context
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.EventAlarm
import io.github.mikamakescode.tudu.data.EventExtra
import io.github.mikamakescode.tudu.data.Repeat
import io.github.mikamakescode.tudu.data.beforeWords
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import io.github.mikamakescode.tudu.tr

/** The colours an appointment can have, by their iCalendar names. The same ones as on the web. */
val EVENT_COLORS = listOf(
    "tomato" to "#ff6347", "orange" to "#ffa500", "goldenrod" to "#daa520", "olivedrab" to "#6b8e23",
    "seagreen" to "#2e8b57", "teal" to "#008080", "steelblue" to "#4682b4", "slateblue" to "#6a5acd",
    "mediumorchid" to "#ba55d3", "palevioletred" to "#db7093", "sienna" to "#a0522d", "slategray" to "#708090",
)

/** An appointment's own colour, or else its calendar's. */
fun eventColor(e: CalEvent, fallback: Color = Color(0xFF6366F1)): Color =
    if (e.event_color.isBlank()) parseColor(e.color, fallback) else parseColor(e.event_color, parseColor(e.color, fallback))

private val STATUSES = listOf("confirmed" to tr("Confirmed"), "tentative" to tr("Maybe"), "done" to tr("Done"), "cancelled" to tr("Cancelled"))
private val PRIORITIES = listOf(tr("None"), tr("Low"), tr("Medium"), tr("High"))

/** The parts of the appointment form that are folded away until they're wanted. */
class EventForm(e: CalEvent?, day: LocalDate) {
    private val openedOn = day
    private val openedRule = e?.rrule.orEmpty()
    private val repeats = e?.recurring == true
    var repeat by mutableStateOf(Repeat.parse(openedRule, day))
    var alarms by mutableStateOf(e?.alarms ?: emptyList())
    var status by mutableStateOf(e?.status ?: "confirmed")
    var priority by mutableIntStateOf(e?.priority ?: 0)
    var isPrivate by mutableStateOf(e?.isPrivate ?: false)
    var color by mutableStateOf(e?.color_name ?: "")
    var tags by mutableStateOf(e?.categories ?: emptyList())
    var tagText by mutableStateOf("")
    var icon by mutableStateOf(e?.icon ?: "")
    var travelBefore by mutableIntStateOf(e?.travel_before ?: 0)
    var travelAfter by mutableIntStateOf(e?.travel_after ?: 0)
    var url by mutableStateOf(e?.url ?: "")
    var meeting by mutableStateOf(e?.meeting ?: "")

    /** The pattern is still the one the appointment had when it was opened. */
    val samePattern get() = repeats && repeat == Repeat.parse(openedRule, openedOn)

    /** The pattern as it will be saved: when a repeat moves to another day, the weekdays of the others move along. */
    fun shownRepeat(day: LocalDate, onlyThis: Boolean) = if (!onlyThis && samePattern) repeat.moved(openedOn, day) else repeat

    fun addTags() {
        for (t in tagText.split(",").map { it.trim().removePrefix("#").take(60) }) {
            if (t.isNotEmpty() && tags.none { it.equals(t, ignoreCase = true) }) tags = tags + t
        }
        tagText = ""
    }

    fun extra(day: LocalDate) = EventExtra(
        rrule = if (samePattern) null else repeat.rule(day),
        alarms = alarms, status = status, priority = priority, isPrivate = isPrivate, color = color, categories = tags, icon = icon,
        travelBefore = travelBefore, travelAfter = travelAfter, url = url.trim(), meeting = meeting.trim(),
    )
}

/** A line that unfolds: what it is, and in short what it is set to. */
@Composable
private fun Fold(label: String, summary: String, startOpen: Boolean = false, content: @Composable () -> Unit) {
    val paper = LocalPaper.current
    var open by rememberSaveable(label) { mutableStateOf(startOpen) }
    Column(Modifier.padding(top = 6.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = if (open) tr("Fold") else tr("Unfold")) { open = !open }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = Type.handSmall, color = paper.muted)
                Text(summary, style = Type.body, color = paper.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(if (open) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, tint = paper.muted)
        }
        if (open) Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
        HorizontalDivider(color = paper.border)
    }
}

@Composable
private fun Choices(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
private fun Label(text: String) = Text(text, style = Type.small, color = LocalPaper.current.muted)

/** A small number to type, or to change with − and +. */
@Composable
private fun Number(value: Int, what: String, range: IntRange, step: Int = 1, onChange: (Int) -> Unit) {
    val paper = LocalPaper.current
    var text by remember(value) { mutableStateOf(value.toString()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange((value - step).coerceIn(range)) }) { Icon(Icons.Outlined.Remove, tr("Less: {what}", "what" to what), tint = paper.text) }
        BasicTextField(
            value = text,
            onValueChange = { v ->
                text = v.filter(Char::isDigit).take(5)
                text.toIntOrNull()?.takeIf { it in range }?.let(onChange)
            },
            singleLine = true, textStyle = Type.body.copy(color = paper.text, textAlign = TextAlign.Center), cursorBrush = SolidColor(paper.pen),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            modifier = Modifier.width(56.dp).clip(RoundedCornerShape(8.dp)).background(paper.surface2).padding(vertical = 10.dp)
                .semantics { contentDescription = what },
        )
        IconButton(onClick = { onChange((value + step).coerceIn(range)) }) { Icon(Icons.Outlined.Add, tr("More: {what}", "what" to what), tint = paper.text) }
    }
}

@Composable
fun RepeatFold(form: EventForm, day: LocalDate, onlyThis: Boolean, readOnly: Boolean) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val r = form.shownRepeat(day, onlyThis)
    if (readOnly) {
        if (r.freq != Repeat.Freq.NONE) Text(r.words(day), style = Type.body, color = paper.text, modifier = Modifier.padding(top = 14.dp))
        return
    }
    fun set(next: Repeat) { form.repeat = next }
    Fold(tr("Repeat"), r.words(day)) {
        Choices {
            listOf(Repeat.Freq.NONE to tr("Never"), Repeat.Freq.DAILY to tr("Daily"), Repeat.Freq.WEEKLY to tr("Weekly"), Repeat.Freq.MONTHLY to tr("Monthly"), Repeat.Freq.YEARLY to tr("Yearly")).forEach { (f, label) ->
                PaperButton(label, selected = r.freq == f) { set(r.copy(freq = f)) }
            }
        }
        if (r.freq == Repeat.Freq.NONE) return@Fold
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Every"), style = Type.body, color = paper.text)
            Number(r.interval, tr("Repeat every"), 1..999) { set(r.copy(interval = it)) }
            Text(r.freq.unit + if (r.interval == 1) "" else "s", style = Type.body, color = paper.text)
        }
        if (r.freq == Repeat.Freq.WEEKLY) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            DayOfWeek.entries.forEach { d ->
                val on = d in r.days
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(if (on) paper.hlSoft else Color.Transparent)
                        .border(BorderStroke(1.5.dp, if (on) paper.text else paper.borderStrong), CircleShape)
                        .clickable(role = Role.Checkbox) {
                            val days = if (on) r.days - d else r.days + d
                            if (days.isNotEmpty()) set(r.copy(days = days))
                        }
                        .semantics { selected = on; contentDescription = d.getDisplayName(TextStyle.FULL, Locale.getDefault()) },
                    contentAlignment = Alignment.Center,
                ) { Text(d.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(2), style = Type.label, color = paper.text) }
            }
        }
        if (r.freq == Repeat.Freq.MONTHLY) Choices {
            val weekday = Dates.dayName(day)
            PaperButton(tr("On the {ordinal}", "ordinal" to Repeat.ordinal(day.dayOfMonth)), selected = r.monthly == Repeat.Monthly.DATE) { set(r.copy(monthly = Repeat.Monthly.DATE)) }
            PaperButton(tr("On the {nth} {weekday}", "nth" to Repeat.ORDER[Repeat.nth(day)], "weekday" to weekday), selected = r.monthly == Repeat.Monthly.WEEKDAY) { set(r.copy(monthly = Repeat.Monthly.WEEKDAY)) }
            if (Repeat.isLast(day) || r.monthly == Repeat.Monthly.LAST)
                PaperButton(tr("On the last {weekday}", "weekday" to weekday), selected = r.monthly == Repeat.Monthly.LAST) { set(r.copy(monthly = Repeat.Monthly.LAST)) }
        }
        Label(tr("Ends"))
        Choices {
            PaperButton(tr("Never"), selected = r.ends == Repeat.Ends.NEVER) { set(r.copy(ends = Repeat.Ends.NEVER)) }
            PaperButton(if (r.ends == Repeat.Ends.ON && r.until != null) tr("On {relative}", "relative" to Dates.relative(r.until)) else tr("On a date"), selected = r.ends == Repeat.Ends.ON) {
                pickDate(context, r.until ?: day.plusMonths(3)) { set(r.copy(ends = Repeat.Ends.ON, until = maxOf(it, day))) }
            }
            PaperButton(tr("After a number of times"), selected = r.ends == Repeat.Ends.AFTER) { set(r.copy(ends = Repeat.Ends.AFTER)) }
        }
        if (r.ends == Repeat.Ends.AFTER) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("After"), style = Type.body, color = paper.text)
            Number(r.count, tr("How many times"), 1..5000) { set(r.copy(count = it)) }
            Text(if (r.count == 1) tr("time") else tr("times"), style = Type.body, color = paper.text)
        }
    }
}

private fun alarmWords(a: EventAlarm, allDay: Boolean) = when (a.kind) {
    "prep" -> tr("Get ready") + ": " + beforeWords(a.minutes, allDay).replaceFirstChar { it.lowercase() }
    "leave" -> if (a.minutes == 0) tr("When it's time to leave") else tr("{beforeWords} it's time to leave", "beforeWords" to beforeWords(a.minutes))
    else -> beforeWords(a.minutes, allDay)
}

/** [default] is what this phone does for appointments without reminders of their own (-1 is nothing). */
@Composable
fun ReminderFold(form: EventForm, allDay: Boolean, default: Int, readOnly: Boolean) {
    val paper = LocalPaper.current
    if (readOnly && form.alarms.isEmpty()) return
    var kind by remember { mutableStateOf("remind") }
    var other by remember { mutableStateOf(false) }
    fun add(a: EventAlarm) {
        if (form.alarms.none { it.kind == a.kind && it.minutes == a.minutes }) form.alarms = (form.alarms + a).sortedByDescending { it.minutes }
    }
    val summary = when {
        form.alarms.isNotEmpty() -> form.alarms.joinToString(", ") { alarmWords(it, allDay) }
        default < 0 || allDay -> tr("None")
        else -> tr("{beforeWords}, as in Settings", "beforeWords" to beforeWords(default))
    }
    Fold(tr("Reminders"), summary) {
        form.alarms.forEach { a ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(paper.surface2).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    Text(alarmWords(a, allDay), style = Type.body, color = paper.text)
                    if (a.note.isNotBlank()) EmojiText(a.note, style = Type.small, color = paper.muted)
                }
                if (!readOnly) IconButton(onClick = { form.alarms = form.alarms - a }) {
                    Icon(Icons.Outlined.Close, tr("Remove: {alarmWords}", "alarmWords" to alarmWords(a, allDay)), tint = paper.muted, modifier = Modifier.size(18.dp))
                }
            }
        }
        if (readOnly) return@Fold
        Choices {
            listOf("remind" to tr("Remind me"), "prep" to tr("Get ready"), "leave" to tr("Time to leave")).forEach { (k, label) -> PaperButton(label, selected = kind == k) { kind = k } }
        }
        Label(if (kind == "leave") tr("Counted from when you need to set off (see Travel time)") else tr("Tap to add"))
        val times = when {
            kind == "leave" -> listOf(0, 5, 10, 15, 30)
            // The evening before, the morning before, two days and a week before: an all-day appointment starts at midnight.
            allDay -> listOf(360, 900, 2340, 9540)
            else -> listOf(0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10080)
        }.filter { m -> form.alarms.none { it.kind == kind && it.minutes == m } }
        Choices {
            times.forEach { m ->
                PaperButton(if (kind == "leave" && m == 0) tr("When it's time") else beforeWords(m, allDay && kind != "leave")) { add(EventAlarm(kind, m)) }
            }
            PaperButton(tr("Other…")) { other = true }
        }
    }
    if (other) OtherReminder(onAdd = { minutes, note -> add(EventAlarm(kind, minutes, note)); other = false }) { other = false }
}

@Composable
private fun OtherReminder(onAdd: (Int, String) -> Unit, onDismiss: () -> Unit) {
    var n by remember { mutableIntStateOf(3) }
    var unit by remember { mutableIntStateOf(1440) }
    var note by remember { mutableStateOf("") }
    // The phone knows the coming weeks, so a reminder further ahead than that would come late.
    val most = 28 * 1440 / unit
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Remind me")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Number(n, tr("How long before"), 1..most) { n = it }
                Choices {
                    listOf(1 to tr("minutes"), 60 to tr("hours"), 1440 to tr("days"), 10080 to tr("weeks")).forEach { (u, label) ->
                        PaperButton(label, selected = unit == u) { unit = u; n = n.coerceAtMost(28 * 1440 / u) }
                    }
                }
                FormLine(note, tr("Note (optional)")) { note = it }
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(n * unit, note.trim().take(200)) }) { Text(tr("Add")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

@Composable
private fun FormLine(
    value: String, hint: String, modifier: Modifier = Modifier.fillMaxWidth(), readOnly: Boolean = false, link: Boolean = false,
    onDone: () -> Unit = {}, onChange: (String) -> Unit,
) {
    val paper = LocalPaper.current
    BasicTextField(
        value = value, onValueChange = onChange, singleLine = true, readOnly = readOnly,
        textStyle = Type.body.copy(color = paper.text), cursorBrush = SolidColor(paper.pen),
        keyboardOptions = KeyboardOptions(
            capitalization = if (link) KeyboardCapitalization.None else KeyboardCapitalization.Sentences,
            keyboardType = if (link) KeyboardType.Uri else KeyboardType.Text, imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(paper.surface2).padding(12.dp),
        decorationBox = { inner -> Box { if (value.isEmpty()) Text(hint, style = Type.body, color = paper.muted); inner() } },
    )
}

@Composable
private fun Swatch(color: Color, name: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Box(
        Modifier.size(40.dp).clip(CircleShape).border(BorderStroke(2.dp, if (on) paper.text else Color.Transparent), CircleShape).padding(5.dp)
            .clip(CircleShape).background(color).clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name; selected = on },
        contentAlignment = Alignment.Center,
    ) { if (on) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
}

@Composable
fun LookFold(form: EventForm, calendarColor: String, knownTags: List<String>, readOnly: Boolean, mine: Boolean = true) {
    val paper = LocalPaper.current
    val summary = listOfNotNull(
        form.color.ifBlank { null }?.let { c -> if (EVENT_COLORS.any { it.first == c }) tr("Own colour") else c },
        STATUSES.find { it.first == form.status }?.second?.takeIf { form.status != "confirmed" },
        form.priority.takeIf { it > 0 }?.let { listOf("", tr("high priority"), tr("medium priority"), tr("low priority"))[it] },
        tr("Private").takeIf { form.isPrivate },
    ) + form.tags.map { "#$it" }
    if (readOnly && summary.isEmpty()) return
    Fold(tr("Colour, tags and status"), summary.joinToString(", ").ifEmpty { tr("The calendar's colour, no tags") }) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Swatch(parseColor(calendarColor), tr("The calendar's colour"), form.color.isBlank(), !readOnly) { form.color = "" }
            EVENT_COLORS.forEach { (name, hex) -> Swatch(parseColor(hex), name, form.color == name, !readOnly) { form.color = name } }
        }
        Label(tr("Tags"))
        if (form.tags.isNotEmpty()) Choices {
            form.tags.forEach { t ->
                PaperButton(t, icon = if (readOnly) null else Icons.Outlined.Close, contentDescription = tr("Remove"), selected = true) { if (!readOnly) form.tags = form.tags - t }
            }
        }
        if (!readOnly) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FormLine(form.tagText, tr("Add a tag, e.g. Work or Family"), Modifier.weight(1f), onDone = form::addTags) { form.tagText = it }
                Spacer(Modifier.width(8.dp))
                PaperButton(tr("Add"), onClick = form::addTags)
            }
            val typed = form.tagText.trim()
            val ideas = knownTags.filter { k -> k.contains(typed, ignoreCase = true) && form.tags.none { it.equals(k, ignoreCase = true) } }.take(6)
            if (ideas.isNotEmpty()) Choices { ideas.forEach { t -> PaperButton(t) { form.tagText = t; form.addTags() } } }
        }
        Label(tr("Status"))
        Choices { STATUSES.forEach { (key, label) -> PaperButton(label, selected = form.status == key) { if (!readOnly) form.status = key } } }
        Label(tr("Priority"))
        Choices { PRIORITIES.forEachIndexed { i, label -> PaperButton(label, selected = form.priority == i) { if (!readOnly) form.priority = i } } }
        if (mine) SwitchLine(tr("Private"), form.isPrivate, tr("People you share this calendar with only see “Busy”, unless you invite them.")) { if (!readOnly) form.isPrivate = it }
    }
}

@Composable
fun TravelFold(form: EventForm, readOnly: Boolean) {
    val none = form.travelBefore == 0 && form.travelAfter == 0
    if (readOnly && none) return
    val words = listOfNotNull(
        Dates.duration(form.travelBefore.takeIf { it > 0 })?.let { tr("{n} there", "n" to it) },
        Dates.duration(form.travelAfter.takeIf { it > 0 })?.let { tr("{n} back", "n" to it) },
    ).joinToString(", ").ifEmpty { tr("None") }
    if (readOnly) {
        Text(tr("Travel time: {words}", "words" to words), style = Type.small, color = LocalPaper.current.muted, modifier = Modifier.padding(top = 14.dp))
        return
    }
    Fold(tr("Travel time"), words) {
        listOf(true, false).forEach { there ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (there) tr("To get there") else tr("To get back"), style = Type.body, color = LocalPaper.current.text, modifier = Modifier.weight(1f))
                Number(if (there) form.travelBefore else form.travelAfter, if (there) tr("Minutes to get there") else tr("Minutes to get back"), 0..1440, 5) {
                    if (there) form.travelBefore = it else form.travelAfter = it
                }
                Text(tr("min"), style = Type.body, color = LocalPaper.current.text)
            }
        }
        Label(tr("Shown before and after the appointment in Day. A “Time to leave” reminder counts from when you need to set off."))
    }
}

private fun openLink(context: Context, raw: String) {
    val link = raw.trim().let { if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(it)) it else "https://$it" }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No browser on this phone.
    }
}

@Composable
fun LinksFold(form: EventForm, readOnly: Boolean) {
    val context = LocalContext.current
    val words = listOfNotNull(tr("Video call").takeIf { form.meeting.isNotBlank() }, tr("Web page").takeIf { form.url.isNotBlank() })
    if (readOnly && words.isEmpty()) return
    // A link that is there is there to be tapped.
    Fold(tr("Links"), words.joinToString(", ").ifEmpty { tr("None") }, startOpen = words.isNotEmpty()) {
        if (!readOnly || form.meeting.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FormLine(form.meeting, tr("Video meeting link"), Modifier.weight(1f), readOnly, link = true) { form.meeting = it }
            if (form.meeting.isNotBlank()) PaperButton(tr("Join")) { openLink(context, form.meeting) }
        }
        if (!readOnly || form.url.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FormLine(form.url, tr("Web page"), Modifier.weight(1f), readOnly, link = true) { form.url = it }
            if (form.url.isNotBlank()) PaperButton(tr("Open")) { openLink(context, form.url) }
        }
    }
}

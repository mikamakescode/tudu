package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import io.github.mikamakescode.tudu.N_
import io.github.mikamakescode.tudu.dateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Journal
import io.github.mikamakescode.tudu.data.JournalPage
import io.github.mikamakescode.tudu.data.MOODS
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.journalPrompt
import io.github.mikamakescode.tudu.data.wordCount
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import io.github.mikamakescode.tudu.tr

private val LINE = 30.sp

/** The Journal tab: one diary page per day, with a mood, kept on the phone and synced. */
@Composable
fun JournalScreen(data: Snapshot, status: SyncStatus, onSettings: () -> Unit, startDay: LocalDate? = null) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val today = Dates.today()
    var day by rememberSaveable { mutableStateOf((startDay ?: today).toString()) }
    val date = LocalDate.parse(day)
    val isToday = date == today
    val pages by Journal.pages.collectAsState()
    val unsent by Journal.unsent.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { error = runCatching { Journal.sync(Tudu.api) }.getOrElse { it.message } }

    // The open page. It follows the saved copy until something is typed here.
    var mood by remember(day) { mutableStateOf(Journal.page(day)?.mood ?: "") }
    var text by remember(day) { mutableStateOf(Journal.page(day)?.text ?: "") }
    var touched by remember(day) { mutableStateOf(false) }
    LaunchedEffect(pages, day) {
        if (!touched) Journal.page(day).let { mood = it?.mood ?: ""; text = it?.text ?: "" }
    }
    // Send a moment after the last key.
    LaunchedEffect(day, mood, text) {
        if (touched) {
            delay(1200)
            error = runCatching { Journal.flush(Tudu.api) }.getOrElse { it.message }
        }
    }
    fun change(m: String, t: String) {
        mood = m; text = t; touched = true
        Journal.edit(day, m, t)
    }
    fun open(d: LocalDate) { day = (if (d > today) today else d).toString() }

    var picking by remember { mutableStateOf(false) }
    var shift by remember(day) { mutableIntStateOf(0) }
    var search by rememberSaveable { mutableStateOf("") }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var month by remember(day) { mutableStateOf(YearMonth.from(date)) }

    // What happened that day, to jog the memory.
    val cal by Tudu.calendar.state.collectAsState()
    val showEvents by Tudu.prefs.showAppointments.collectAsState()
    val hidden by Tudu.prefs.hiddenCalendars.collectAsState()
    LaunchedEffect(day) { Tudu.calendar.ensure(date) }
    val events = if (showEvents) cal.events.filter { it.calendar_url !in hidden && it.on(date) }.sortedWith(compareBy({ !it.all_day }, { it.startLocal })) else emptyList()
    val done = data.tasks.filter { it.parent_id == null && it.done && it.done_at?.let { d -> Dates.localDateTime(d)?.toLocalDate() == date } == true }

    val onThisDay = pages.filter { it.day != day && it.day.substring(5) == day.substring(5) }
    val words = search.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val found = pages.filter { it.day != day && words.all { w -> it.text.lowercase().contains(w) } }
    val listed = if (showAll || words.isNotEmpty()) found.take(200) else found.take(12)

    Page(status, data.outbox.size) {
        item("top") {
            TopButtons(left = {
                PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = tr("Day before")) { open(date.minusDays(1)) }
                PaperButton(tr("Today"), selected = isToday) { open(today) }
                if (!isToday) PaperButton(icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = tr("Next day")) { open(date.plusDays(1)) }
                PaperButton(icon = Icons.Outlined.CalendarMonth, contentDescription = tr("Pick a day")) { pickDate(context, date) { open(it) } }
            }, onSettings = onSettings)
        }
        item("head") {
            Box(Modifier.padding(top = 8.dp, bottom = 10.dp)) {
                TitleLine(Dates.dayTitle(date), date.format(dateFormat(N_("MMMM d, yyyy##date"))))
            }
        }
        item("page") {
            val shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 12.dp, bottomEnd = 12.dp)
            Column(
                Modifier.fillMaxWidth().padding(end = 8.dp).clip(shape).background(paper.surface)
                    .border(BorderStroke(1.dp, paper.border), shape)
                    .drawBehind {
                        // The red margin line of a diary page.
                        val x = 20.dp.toPx()
                        drawLine(paper.pen.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                    }
                    .padding(start = 32.dp, end = 14.dp, top = 12.dp, bottom = 10.dp),
            ) {
                Text(tr("How was the day?"), style = Type.handSmall, color = paper.muted)
                Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    MOODS.forEach { (icon, label) ->
                        MoodButton(icon, label, mood == icon) { change(if (mood == icon) "" else icon, text) }
                    }
                    val other = mood.takeIf { m -> m.isNotEmpty() && MOODS.none { it.first == m } }
                    MoodButton(other ?: "+", tr("Another emoji"), other != null) { picking = true }
                }
                val prompt = journalPrompt(day, shift)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)) {
                    Text(
                        "✎ $prompt", style = Type.handSmall, color = paper.pen,
                        modifier = Modifier.weight(1f).clickable {
                            change(mood, if (text.isBlank()) "$prompt\n" else text.trimEnd() + "\n\n$prompt\n")
                        }.padding(vertical = 4.dp),
                    )
                    Text("↻", style = Type.body, color = paper.muted, modifier = Modifier.clickable { shift++ }.padding(10.dp).semantics { contentDescription = tr("Another idea") })
                }
                val lh = LINE
                EmojiBasicField(
                    value = text,
                    onValueChange = { change(mood, it) },
                    textStyle = Type.body.copy(color = paper.text, fontSize = 17.sp, lineHeight = lh),
                    cursorBrush = SolidColor(paper.text),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp).drawBehind {
                        val step = lh.toPx()
                        var y = step
                        while (y <= size.height) {
                            drawLine(paper.rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                            y += step
                        }
                    },
                    decorationBox = { inner ->
                        Box {
                            if (text.isEmpty()) Text(
                                if (isToday) tr("Dear diary…") else tr("What happened this day?"),
                                style = Type.body.copy(fontSize = 17.sp, lineHeight = lh), color = paper.muted.copy(alpha = 0.7f),
                            )
                            inner()
                        }
                    },
                )
                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    val n = wordCount(text)
                    Text(if (n == 0) "" else if (n == 1) tr("{words} word", "words" to n) else tr("{words} words", "words" to n), style = Type.small, color = paper.muted, modifier = Modifier.weight(1f))
                    val waiting = day in unsent
                    Text(
                        when {
                            waiting -> tr("Kept on this phone, not sent yet")
                            text.isNotBlank() || mood.isNotBlank() -> tr("Saved")
                            else -> ""
                        },
                        style = Type.small, color = if (waiting) paper.pen else paper.muted,
                    )
                }
            }
        }
        error?.let { e -> if (unsent.isNotEmpty() || pages.isEmpty()) item("err") { Text(e, style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 8.dp)) } }

        if (onThisDay.isNotEmpty()) {
            item("otd-head") { SectionHead(tr("On this day")) }
            onThisDay.forEach { p ->
                item("otd" + p.day) {
                    val years = date.year - p.day.substring(0, 4).toInt()
                    PastCard(p, if (years > 0) p.day.substring(0, 4) + " · " + (if (years == 1) tr("{n} year ago", "n" to years) else tr("{n} years ago", "n" to years)) else p.day.substring(0, 4)) { open(LocalDate.parse(p.day)) }
                }
            }
        }

        if (events.isNotEmpty() || done.isNotEmpty()) {
            item("day-head") { SectionHead(if (isToday) tr("Your day") else tr("That day")) }
            item("day") {
                Column(Modifier.padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    events.forEach { e ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(eventColor(e)))
                            Spacer(Modifier.width(8.dp))
                            if (!e.all_day) Text(e.startLocal.toLocalTime().toString().take(5) + "  ", style = Type.small, color = paper.muted)
                            Text(e.title, style = Type.body, color = paper.text)
                        }
                    }
                    done.forEach { t ->
                        Row {
                            Text("✓  ", style = Type.body, color = paper.muted)
                            Text(t.title, style = Type.body, color = paper.text)
                        }
                    }
                }
            }
        }

        item("month") { MoodMonth(month, day, today, pages, onMonth = { month = it }, onOpen = { open(it) }) }

        item("past-head") { SectionHead(tr("Past pages")) }
        item("search") {
            EmojiOutlinedField(
                value = search, onValueChange = { search = it }, singleLine = true, suggest = false,
                placeholder = { Text(tr("Search your journal"), style = Type.body) },
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 6.dp),
            )
        }
        if (found.isEmpty()) {
            item("none") {
                Text(if (words.isNotEmpty()) tr("Nothing found.") else tr("Your earlier pages will be listed here."), style = Type.small, color = paper.muted)
            }
        }
        listed.forEach { p ->
            item("p" + p.day) {
                val d = LocalDate.parse(p.day)
                val pattern = if (d.year == today.year) N_("EEE, MMM d##date") else N_("EEE, MMM d, yyyy##date")
                PastCard(p, d.format(dateFormat(pattern))) { open(d) }
            }
        }
        if (!showAll && words.isEmpty() && found.size > listed.size) {
            item("all") {
                Text(tr("Show all {count}", "count" to found.size), style = Type.handSmall, color = paper.muted, modifier = Modifier.clickable { showAll = true }.padding(12.dp))
            }
        }
    }

    if (picking) EmojiPicker(mood, tr("How was the day?"), onPick = { change(it, text); picking = false }, onDismiss = { picking = false })
}

@Composable
fun MoodButton(icon: String, label: String, selected: Boolean, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Box(
        Modifier.size(42.dp).clip(CircleShape)
            .background(if (selected) paper.hlSoft else androidx.compose.ui.graphics.Color.Transparent)
            .then(if (selected) Modifier.border(1.dp, paper.borderStrong, CircleShape) else Modifier)
            .clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (icon == "+") Text("+", style = Type.body.copy(fontSize = 22.sp), color = paper.muted)
        else EmojiIcon(icon, 24.sp, Modifier.alpha(if (selected) 1f else 0.6f))
    }
}

@Composable
private fun PastCard(p: JournalPage, title: String, onClick: () -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().padding(end = 8.dp, top = 4.dp, bottom = 4.dp).clip(shape).background(paper.surface)
            .border(BorderStroke(1.dp, paper.border), shape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = Type.label, color = paper.text)
            if (p.mood.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                EmojiIcon(p.mood, 16.sp)
            }
        }
        val flat = p.text.replace(Regex("\\s+"), " ").trim()
        Text(
            if (flat.isEmpty()) tr("No words, just a mood.") else if (flat.length > 140) flat.take(140) + "…" else flat,
            style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/** The month as a little calendar, with each written day's mood. */
@Composable
private fun MoodMonth(month: YearMonth, open: String, today: LocalDate, pages: List<JournalPage>, onMonth: (YearMonth) -> Unit, onOpen: (LocalDate) -> Unit) {
    val paper = LocalPaper.current
    val byDay = pages.associateBy { it.day }
    val first = month.atDay(1).let { it.minusDays((it.dayOfWeek.value - 1).toLong()) }
    val shape = RoundedCornerShape(12.dp)
    val written = pages.count { it.day.startsWith(month.toString()) }
    Column(
        Modifier.fillMaxWidth().padding(end = 8.dp, top = 18.dp).clip(shape).background(paper.surface)
            .border(BorderStroke(1.dp, paper.border), shape).padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹", style = Type.heading, color = paper.muted, modifier = Modifier.clickable { onMonth(month.minusMonths(1)) }.padding(horizontal = 12.dp).semantics { contentDescription = tr("Previous month") })
            Text(
                month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()).replaceFirstChar { it.uppercase() } + " ${month.year}",
                style = Type.hand, color = paper.muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
            )
            val canNext = month < YearMonth.from(today)
            Text("›", style = Type.heading, color = paper.muted.copy(alpha = if (canNext) 1f else 0.3f),
                modifier = Modifier.clickable(enabled = canNext) { onMonth(month.plusMonths(1)) }.padding(horizontal = 12.dp).semantics { contentDescription = tr("Next month") })
        }
        Row(Modifier.padding(top = 6.dp)) {
            (0 until 7).forEach { i ->
                Text(
                    first.plusDays(i.toLong()).dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = Type.small.copy(fontSize = 11.sp), color = paper.muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
        }
        var d = first
        while (d <= month.atEndOfMonth()) {
            Row {
                repeat(7) {
                    val cell = d
                    val p = byDay[cell.toString()]
                    val inMonth = YearMonth.from(cell) == month
                    val future = cell > today
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (cell.toString() == open) paper.hlSoft else if (p != null) paper.surface2 else androidx.compose.ui.graphics.Color.Transparent)
                            .then(if (cell.toString() == open) Modifier.border(1.dp, paper.text, RoundedCornerShape(8.dp)) else Modifier)
                            .clickable(enabled = !future) { onOpen(cell) }
                            .alpha(if (!inMonth || future) 0.35f else 1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (p != null && p.mood.isNotEmpty()) EmojiIcon(p.mood, 16.sp)
                        else Text(
                            "${cell.dayOfMonth}",
                            style = Type.small.copy(
                                fontWeight = if (p != null) FontWeight.Bold else FontWeight.Normal,
                                textDecoration = if (p != null) TextDecoration.Underline else null,
                            ),
                            color = paper.text,
                        )
                    }
                    d = d.plusDays(1)
                }
            }
        }
        Text(
            if (written == 0) tr("No pages yet this month") else if (written == 1) tr("{written} page written", "written" to written) else tr("{written} pages written", "written" to written),
            style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

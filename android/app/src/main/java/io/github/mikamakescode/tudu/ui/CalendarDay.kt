package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.roundToInt
import io.github.mikamakescode.tudu.tr

private val HOUR = 56.dp
private val GUTTER = 50.dp
private const val DAY = 24 * 60
/** Dragging goes by quarters of an hour. */
private const val SNAP = 15
/** Shorter than this and the words don't fit, so it is drawn (and makes room) as if it lasted this long. */
private const val SHORTEST = 25

/** Something with a time on a day: minutes from midnight, and which of [cols] columns it has when things overlap. */
data class DayBlock(val start: Int, val end: Int, val event: CalEvent? = null, val task: Task? = null, val col: Int = 0, val cols: Int = 1) {
    val key get() = event?.id ?: "task${task?.id}"
}

/** The day's timed appointments and tasks, side by side where they overlap. */
fun dayBlocks(day: LocalDate, events: List<CalEvent>, tasks: List<Task>): List<DayBlock> {
    fun minute(t: LocalDateTime) = when {
        t.toLocalDate() < day -> 0
        t.toLocalDate() > day -> DAY
        else -> t.hour * 60 + t.minute
    }
    fun block(from: Int, to: Int, e: CalEvent?, t: Task?): DayBlock {
        val start = from.coerceAtMost(DAY - SHORTEST)
        return DayBlock(start, to.coerceIn(start + SHORTEST, DAY), e, t)
    }
    val all = (events.filter { !it.wholeDay(day) && it.on(day) }.map { block(minute(it.startLocal), minute(it.endLocal), it, null) } +
        tasks.mapNotNull { t ->
            val at = t.due_time?.let { runCatching { LocalTime.parse(it) }.getOrNull() }?.takeIf { t.due_date == day.toString() } ?: return@mapNotNull null
            val from = at.hour * 60 + at.minute
            block(from, from + (t.duration_min ?: 30), null, t)
        }).sortedWith(compareBy({ it.start }, { -it.end }))
    val out = mutableListOf<DayBlock>()
    var cluster = mutableListOf<DayBlock>()
    fun flush() {
        val cols = (cluster.maxOfOrNull { it.col } ?: 0) + 1
        cluster.forEach { out += it.copy(cols = cols) }
        cluster = mutableListOf()
    }
    for (b in all) {
        if (cluster.isNotEmpty() && b.start >= cluster.maxOf { it.end }) flush()
        val taken = cluster.filter { it.end > b.start }.map { it.col }
        cluster += b.copy(col = generateSequence(0) { it + 1 }.first { it !in taken })
    }
    flush()
    return out
}

/** All day, or over the whole of this day and on both sides of it. */
fun CalEvent.wholeDay(day: LocalDate) = all_day || days().let { (first, last) -> first < day && last > day }

/** One day by the hour: swipe for the day before or after, tap an empty time to add, hold an appointment to move it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayView(
    day: LocalDate,
    data: Snapshot,
    events: List<CalEvent>,
    h: RowHandlers,
    onDay: (LocalDate) -> Unit,
    onEvent: (EventEdit) -> Unit,
    onMove: suspend (CalEvent, LocalDateTime, LocalDateTime) -> Unit,
    header: @Composable () -> Unit,
) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val hourPx = with(LocalDensity.current) { HOUR.toPx() }
    // Start a little before now, or before the first appointment when it is earlier.
    var placed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(scroll.maxValue) {
        if (placed || scroll.maxValue == 0 || scroll.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        placed = true
        val now = LocalTime.now().let { it.hour * 60 + it.minute } - 60
        val first = dayBlocks(day, events, data.planned).firstOrNull()?.start?.minus(15)
        val at = if (day == Dates.today()) now else minOf(first ?: (8 * 60), 8 * 60)
        scroll.scrollTo((at.coerceAtLeast(0) / 60f * hourPx).roundToInt())
    }
    // Pages are days since 1970, so any day can be swiped to.
    val pager = rememberPagerState(initialPage = day.toEpochDay().toInt()) { 100_000 }
    val shown by rememberUpdatedState(day)
    LaunchedEffect(day) { if (pager.currentPage != day.toEpochDay().toInt()) pager.scrollToPage(day.toEpochDay().toInt()) }
    LaunchedEffect(pager.settledPage) {
        val settled = LocalDate.ofEpochDay(pager.settledPage.toLong())
        if (settled != shown) onDay(settled)
    }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            scope.launch {
                Tudu.syncNow(context)
                Tudu.calendar.refresh()
                refreshing = false
            }
        },
        modifier = Modifier.fillMaxSize().dottedPaper(paper),
    ) {
        BoxWithConstraints {
            // On a phone lying on its side the buttons scroll away with the hours.
            val low = maxHeight < 480.dp
            Column(Modifier.fillMaxSize().then(if (low) Modifier.verticalScroll(scroll) else Modifier)) {
                Column(Modifier.padding(start = 18.dp, end = 10.dp, top = 8.dp)) { header() }
                HorizontalPager(pager, if (low) Modifier else Modifier.weight(1f), key = { it }, verticalAlignment = Alignment.Top) { page ->
                    val d = LocalDate.ofEpochDay(page.toLong())
                    val of = events.filter { it.on(d) }
                    Column(if (low) Modifier else Modifier.fillMaxSize()) {
                        AllDay(d, data, of.filter { it.wholeDay(d) }, h, onEvent)
                        Timeline(d, dayBlocks(d, of, data.planned), if (low) null else scroll, h, onEvent, onMove)
                    }
                }
            }
        }
    }
}

/** What has no time, above the hours: all-day appointments, project dates and tasks. */
@Composable
private fun AllDay(day: LocalDate, data: Snapshot, events: List<CalEvent>, h: RowHandlers, onEvent: (EventEdit) -> Unit) {
    val paper = LocalPaper.current
    val openProject = LocalOpenProject.current
    val projects = data.projectsOn(day)
    val tasks = sortTasks(data.planned.filter { !it.done && it.due_date == day.toString() && it.due_time == null })
    if (events.isEmpty() && projects.isEmpty() && tasks.isEmpty()) return
    FlowRow(
        Modifier.fillMaxWidth().heightIn(max = 132.dp).verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 10.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        projects.forEach { p -> AllDayChip("⚑", p.name, parseColor(p.color)) { openProject(p.id) } }
        events.forEach { e ->
            AllDayChip(e.icon, e.title.ifBlank { tr("(no title)") }, eventColor(e, paper.prio[1]), faded = e.status == "cancelled") { onEvent(EventEdit.Existing(e)) }
        }
        tasks.forEach { t -> AllDayChip("☐", t.title, paper.pen) { h.open(t) } }
    }
}

@Composable
private fun AllDayChip(mark: String, text: String, color: Color, faded: Boolean = false, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Row(
        Modifier.alpha(if (faded) 0.55f else 1f).clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = if (paper.dark) 0.26f else 0.16f))
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mark.isNotEmpty()) {
            EmojiIcon(mark, 14.sp, style = Type.label.copy(color = paper.text))
            Spacer(Modifier.width(5.dp))
        }
        EmojiText(text, style = Type.label, color = paper.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The 24 hours. With [scroll] null it lies in something that scrolls already. */
@Composable
private fun Timeline(
    day: LocalDate, blocks: List<DayBlock>, scroll: ScrollState?, h: RowHandlers,
    onEvent: (EventEdit) -> Unit, onMove: suspend (CalEvent, LocalDateTime, LocalDateTime) -> Unit,
) {
    val paper = LocalPaper.current
    val add by rememberUpdatedState(onEvent)
    BoxWithConstraints(
        Modifier.fillMaxWidth().then(if (scroll != null) Modifier.verticalScroll(scroll) else Modifier)
            .padding(start = 8.dp, end = 10.dp, top = 10.dp, bottom = 24.dp).height(HOUR * 24)
            .semantics { contentDescription = tr("Hours of {dayName}", "dayName" to Dates.dayName(day)) }
            .drawBehind {
                val left = GUTTER.toPx()
                for (i in 0..24) {
                    val y = i * HOUR.toPx()
                    drawLine(paper.border, Offset(left, y), Offset(size.width, y), 1.dp.toPx())
                    if (i < 24) drawLine(
                        paper.border.copy(alpha = 0.5f), Offset(left, y + HOUR.toPx() / 2), Offset(size.width, y + HOUR.toPx() / 2), 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 5.dp.toPx())),
                    )
                }
            }
            .pointerInput(day) {
                detectTapGestures { at ->
                    val half = (at.y / HOUR.toPx() * 2).toInt().coerceIn(0, 47)
                    add(EventEdit.New(day, time = LocalTime.of(half / 2, half % 2 * 30)))
                }
            },
    ) {
        for (i in 1..23) Text(
            Dates.time("%02d:00".format(i))!!, style = Type.small.copy(fontSize = 12.sp, lineHeight = 14.sp), color = paper.muted, textAlign = TextAlign.End, maxLines = 1,
            modifier = Modifier.offset(y = HOUR * i - 7.dp).width(GUTTER - 6.dp),
        )
        val width = maxWidth - GUTTER
        blocks.forEach { b ->
            androidx.compose.runtime.key(b.key) { Block(day, b, width / b.cols, h, onEvent, onMove) }
        }
        if (day == Dates.today()) NowLine()
    }
}

@Composable
private fun NowLine() {
    val paper = LocalPaper.current
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = LocalTime.now()
        }
    }
    Row(Modifier.offset(x = GUTTER - 5.dp, y = HOUR * ((now.hour * 60 + now.minute) / 60f) - 5.dp).zIndex(1f), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(paper.danger))
        Box(Modifier.fillMaxWidth().height(2.dp).background(paper.danger))
    }
}

private fun minutes(n: Int): Dp = HOUR * (n / 60f)
private fun clock(min: Int) = Dates.time("%02d:%02d".format(min / 60 % 24, min % 60))

@Composable
private fun Block(day: LocalDate, b: DayBlock, width: Dp, h: RowHandlers, onEvent: (EventEdit) -> Unit, onMove: suspend (CalEvent, LocalDateTime, LocalDateTime) -> Unit) {
    val paper = LocalPaper.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val e = b.event
    val color = if (e != null) eventColor(e, paper.prio[1]) else paper.pen
    val faded = e?.status == "cancelled" || e?.status == "done" || b.task?.done == true
    val left = GUTTER + width * b.col + 2.dp

    // Travel there and back, hatched before and after.
    if (e != null) listOf(b.start - e.travel_before to b.start, b.end to b.end + e.travel_after).forEach { (from, to) ->
        val a = from.coerceIn(0, DAY)
        val z = to.coerceIn(0, DAY)
        if (z > a) Box(
            Modifier.offset(left, minutes(a)).size(width - 4.dp, minutes(z - a)).clip(RoundedCornerShape(4.dp)).drawBehind {
                val step = 7.dp.toPx()
                var x = -size.height
                while (x < size.width) {
                    drawLine(color.copy(alpha = 0.4f), Offset(x, size.height), Offset(x + size.height, 0f), 1.5.dp.toPx())
                    x += step
                }
            }.semantics { contentDescription = tr("Travel time") },
        )
    }

    /** Null, or what is being dragged: the whole of it, or its end. */
    var resizing by remember { mutableStateOf<Boolean?>(null) }
    var dragged by remember { mutableFloatStateOf(0f) }
    val block by rememberUpdatedState(b)
    val move by rememberUpdatedState(onMove)
    val hourPx = with(LocalDensity.current) { HOUR.toPx() }
    val by = (dragged / hourPx * 60 / SNAP).roundToInt() * SNAP
    fun startNow(d: Int) = if (resizing == false) (block.start + d).coerceIn(0, DAY - SNAP) else block.start
    fun endNow(d: Int) = when (resizing) {
        false -> startNow(d) + block.end - block.start
        true -> (block.end + d).coerceIn(block.start + SNAP, DAY)
        null -> block.end
    }
    val start = startNow(by)
    val end = endNow(by)

    // This box stays where it is while its inside follows the finger, so the finger is measured from a fixed place.
    Box(
        Modifier.offset(left, minutes(b.start)).size(width - 4.dp, minutes(b.end - b.start)).zIndex(if (resizing != null) 2f else 0f)
            .testTag("block-${b.key}")
            .clickable { if (e != null) onEvent(EventEdit.Existing(e)) else b.task?.let(h.open) }
            .then(if (e?.writable != true) Modifier else Modifier.pointerInput(b.key) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { at ->
                        // The bottom edge changes how long it is, unless it's too small to have one.
                        resizing = size.height > 40.dp.toPx() && at.y > size.height - 16.dp.toPx()
                        dragged = 0f
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDrag = { change, amount -> change.consume(); dragged += amount.y },
                    onDragCancel = { resizing = null; dragged = 0f },
                    onDragEnd = {
                        val now = (dragged / hourPx * 60 / SNAP).roundToInt() * SNAP
                        val event = block.event
                        val moved = (startNow(now) - block.start).toLong()
                        val longer = (endNow(now) - block.end).toLong()
                        scope.launch {
                            // It stays where it was dropped until the calendar has it there.
                            if (event != null && (moved != 0L || longer != 0L)) {
                                val from = event.startLocal.plusMinutes(moved)
                                move(event, from, maxOf(event.endLocal.plusMinutes(longer), from.plusMinutes(SNAP.toLong())))
                            }
                            resizing = null
                            dragged = 0f
                        }
                    },
                )
            }),
    ) {
        val fill = color.copy(alpha = if (paper.dark) 0.30f else 0.20f).compositeOver(paper.surface)
        Row(
            Modifier.wrapContentHeight(Alignment.Top, unbounded = true).offset(y = minutes(start - b.start)).fillMaxWidth().height(minutes(end - start) - 2.dp)
                .alpha(if (faded) 0.55f else 1f)
                .then(if (resizing != null) Modifier.shadow(8.dp, RoundedCornerShape(6.dp)) else Modifier)
                .clip(RoundedCornerShape(6.dp)).background(fill)
                .then(if (b.task != null || e?.status == "tentative") Modifier.border(BorderStroke(1.dp, color), RoundedCornerShape(6.dp)) else Modifier),
        ) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(color))
            val room = end - start
            val title = listOfNotNull("☐".takeIf { b.task?.done == false }, "☑".takeIf { b.task?.done == true }, (e?.title ?: b.task?.title).orEmpty().ifBlank { tr("(no title)") }).joinToString(" ")
            val time = when {
                resizing != null -> "${clock(start)} – ${clock(end)}"
                e != null -> eventTime(e, day)
                else -> Dates.time(b.task?.due_time).orEmpty()
            }
            val words = listOfNotNull(time, tr("Maybe").takeIf { e?.status == "tentative" }, tr("Cancelled").takeIf { e?.status == "cancelled" }, e?.location?.ifBlank { null }).joinToString(" · ")
            Column(Modifier.padding(horizontal = 7.dp, vertical = if (room < 60) 2.dp else 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!e?.icon.isNullOrEmpty()) {
                        EmojiIcon(e!!.icon, 14.sp, style = Type.label)
                        Spacer(Modifier.width(4.dp))
                    }
                    val style = Type.label.copy(lineHeight = 18.sp)
                    EmojiText(title, style = style, color = paper.text, maxLines = if (room >= 75) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (room < 45 && (b.cols == 1 || resizing != null)) Text("  $time", style = Type.small.copy(lineHeight = 18.sp), color = paper.muted, maxLines = 1)
                }
                if (room >= 45) Text(words, style = Type.small.copy(lineHeight = 17.sp), color = paper.muted, maxLines = if (room >= 90) 2 else 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

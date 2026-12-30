package io.github.mikamakescode.tudu.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import io.github.mikamakescode.tudu.MainActivity
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.CalendarState
import io.github.mikamakescode.tudu.data.Dates
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import io.github.mikamakescode.tudu.tr

/** What the calendar widget shows: this month's grid and the appointments coming up. */
data class Agenda(
    val today: LocalDate,
    val configured: Boolean,
    /** Days of this month's grid that have something on. */
    val busy: Set<LocalDate>,
    val days: List<Pair<LocalDate, List<CalEvent>>>,
) {
    val todayCount get() = days.firstOrNull { it.first == today }?.second?.size ?: 0

    companion object {
        /** How far ahead the list looks. */
        const val DAYS = 14

        fun of(cal: CalendarState, hidden: Set<String>, today: LocalDate = Dates.today()): Agenda {
            val visible = cal.events.filter { it.calendar_url !in hidden }
            fun on(d: LocalDate) = visible.filter { it.on(d) }.sortedWith(compareBy({ !it.all_day }, { it.startLocal }))
            val month = YearMonth.from(today)
            return Agenda(
                today = today,
                configured = cal.status.configured,
                busy = (1..month.lengthOfMonth()).map { month.atDay(it) }.filter { d -> visible.any { it.on(d) } }.toSet(),
                days = (0 until DAYS).map { today.plusDays(it.toLong()) }.map { it to on(it) }.filter { it.second.isNotEmpty() },
            )
        }
    }
}

class CalendarWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Tudu.init(context)
        provideContent {
            val cal by Tudu.calendar.state.collectAsState()
            val hidden by Tudu.prefs.hiddenCalendars.collectAsState()
            val token by Tudu.prefs.tokenFlow.collectAsState()
            CalendarContent(Agenda.of(cal, hidden), loggedIn = token.isNotEmpty())
        }
    }
}

class CalendarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CalendarWidget()
}

/** The month grid only shows when the widget is tall enough to still list a few appointments. */
private const val GRID_MIN_HEIGHT = 330

@Composable
fun CalendarContent(a: Agenda, loggedIn: Boolean, scrolling: Boolean = true, size: DpSize = LocalSize.current) {
    val context = LocalContext.current
    val open = actionStartActivity(
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tr("Calendar")).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    Column(cardBackground().fillMaxSize().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 6.dp)) {
        // Header: "December" in the planner's serif, today and how busy it is beside it.
        Column(GlanceModifier.fillMaxWidth().clickable(open)) {
            Text(
                a.today.format(DateTimeFormatter.ofPattern("LLLL", Locale.getDefault())).replaceFirstChar { it.titlecase(Locale.getDefault()) },
                style = TextStyle(color = W.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif),
                maxLines = 1,
            )
            val count = when (a.todayCount) {
                0 -> ""
                1 -> " · " + tr("1 appointment")
                else -> " · " + tr("{todayCount} appointments", "todayCount" to a.todayCount)
            }
            Text(
                Dates.dayTitle(a.today) + " " + a.today.dayOfMonth + count,
                style = TextStyle(color = W.muted, fontSize = 13.sp),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.height(6.dp))
        Box(GlanceModifier.fillMaxWidth().height(1.dp).padding(end = 8.dp).background(W.rule)) {}

        val note = when {
            !loggedIn -> tr("Open TUDU and log in to see your calendar here.")
            !a.configured -> tr("Open TUDU to see your appointments here.")
            else -> null
        }
        if (note != null) {
            Text(note, style = TextStyle(color = W.muted, fontSize = 14.sp), modifier = GlanceModifier.padding(top = 10.dp).clickable(open))
            return@Column
        }

        if (size.height >= GRID_MIN_HEIGHT.dp) {
            MonthGrid(a)
            Box(GlanceModifier.fillMaxWidth().height(1.dp).padding(end = 8.dp).background(W.rule)) {}
        }

        if (a.days.isEmpty()) {
            Text(
                tr("Nothing in the next two weeks."),
                style = TextStyle(color = W.muted, fontSize = 14.sp),
                modifier = GlanceModifier.padding(top = 10.dp).clickable(open),
            )
            return@Column
        }

        if (!scrolling) {
            // Screenshots can't draw Android's scrolling lists, so they get a plain column.
            Column(GlanceModifier.fillMaxSize()) {
                a.days.forEach { (day, events) ->
                    DayHead(day, a.today)
                    events.forEach { EventLine(it, day) }
                }
            }
            return@Column
        }
        LazyColumn(GlanceModifier.fillMaxSize()) {
            a.days.forEach { (day, events) ->
                item(itemId = day.toEpochDay() or (1L shl 44)) { DayHead(day, a.today) }
                items(events, itemId = { (it.id.hashCode().toLong() and 0xFFFFFFFFL) or (day.toEpochDay() shl 32) }) { e -> EventLine(e, day) }
            }
        }
    }
}

/** "Today · December 5", "Tomorrow · ...", "Monday · December 8". */
@Composable
private fun DayHead(day: LocalDate, today: LocalDate) {
    Text(
        when (day.toEpochDay() - today.toEpochDay()) {
            0L -> tr("Today")
            1L -> tr("Tomorrow")
            else -> Dates.dayTitle(day)
        } + " · " + Dates.monthDay(day),
        style = TextStyle(color = if (day == today) W.pen else W.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold),
        modifier = GlanceModifier.padding(top = 8.dp, bottom = 0.dp),
        maxLines = 1,
    )
}

/** This month as a little diary grid: today circled in pen, days with appointments in bold with a dot. */
@Composable
private fun MonthGrid(a: Agenda) {
    val context = LocalContext.current
    val open = actionStartActivity(
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tr("Calendar")).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    val month = YearMonth.from(a.today)
    val first = Dates.weekStart(month.atDay(1))
    val weeks = ((month.atEndOfMonth().toEpochDay() - first.toEpochDay()) / 7 + 1).toInt()
    Column(GlanceModifier.fillMaxWidth().padding(end = 8.dp, top = 4.dp, bottom = 4.dp).clickable(open)) {
        Row(GlanceModifier.fillMaxWidth()) {
            (0 until 7).forEach { i ->
                Text(
                    Dates.shortDay(first.plusDays(i.toLong())).take(2),
                    style = TextStyle(color = W.muted, fontSize = 11.sp, textAlign = TextAlign.Center),
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1,
                )
            }
        }
        (0 until weeks).forEach { w ->
            Row(GlanceModifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
                (0 until 7).forEach { i ->
                    val d = first.plusDays((w * 7 + i).toLong())
                    DayCell(d, inMonth = d.month == month.month, today = d == a.today, busy = d in a.busy)
                }
            }
        }
    }
}

@Composable
private fun androidx.glance.layout.RowScope.DayCell(d: LocalDate, inMonth: Boolean, today: Boolean, busy: Boolean) {
    Box(GlanceModifier.defaultWeight().height(28.dp), contentAlignment = Alignment.Center) {
        if (!inMonth) return@Box
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                (if (today) GlanceModifier.background(W.pen).cornerRadius(11.dp) else GlanceModifier).size(22.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    d.dayOfMonth.toString(),
                    style = TextStyle(
                        color = if (today) W.paper else if (busy) W.ink else W.muted,
                        fontSize = 12.sp,
                        fontWeight = if (busy || today) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                    ),
                    maxLines = 1,
                )
            }
            Box(GlanceModifier.size(4.dp).cornerRadius(2.dp).background(if (busy && !today) W.pen else W.paper)) {}
        }
    }
}

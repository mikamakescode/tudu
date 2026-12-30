package io.github.mikamakescode.tudu.widget

import io.github.mikamakescode.tudu.ui.MyEmoji
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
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
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.mikamakescode.tudu.MainActivity
import io.github.mikamakescode.tudu.QuickAddActivity
import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.CalendarState
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.SyncWork
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.reminders.Reminders
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import io.github.mikamakescode.tudu.tr

/** The paper colours, light and dark, as the widget needs them. */
internal object W {
    val paper = ColorProvider(Color(0xFFFFFDF8), Color(0xFF1A202C))
    val ink = ColorProvider(Color(0xFF23324A), Color(0xFFE9E4D8))
    val muted = ColorProvider(Color(0xFF7D7766), Color(0xFF9A9A9A))
    val pen = ColorProvider(Color(0xFFB0553A), Color(0xFFF0957A))
    val rule = ColorProvider(Color(0xFFEBE4D4), Color(0xFF262D3B))
    val prio = listOf(
        ink,
        ColorProvider(Color(0xFF3B7FC4), Color(0xFF7AB4EC)),
        ColorProvider(Color(0xFFD08A12), Color(0xFFF0B54A)),
        ColorProvider(Color(0xFFC0392B), Color(0xFFF07A6A)),
    )
}

/** What the widget shows for one day: the same lists as the Today screen. */
data class TodayList(
    val day: LocalDate,
    val events: List<CalEvent>,
    val overdue: List<Task>,
    val todo: List<Task>,
    val done: List<Task>,
) {
    val left get() = overdue.size + todo.size

    companion object {
        fun of(data: Snapshot, cal: CalendarState, showEvents: Boolean, hidden: Set<String>, day: LocalDate = Dates.today()): TodayList {
            val top = data.planned
            fun sorted(l: List<Task>) = l.sortedWith(compareBy({ it.sort_order }, { it.due_time == null }, { it.due_time }, { -it.priority }, { it.id }))
            return TodayList(
                day = day,
                events = if (showEvents) cal.events.filter { it.calendar_url !in hidden && it.on(day) }
                    .sortedWith(compareBy({ !it.all_day }, { it.startLocal })) else emptyList(),
                overdue = sorted(top.filter { !it.done && Dates.parse(it.due_date)?.let { d -> d < day } == true }),
                todo = sorted(top.filter { !it.done && it.due_date == day.toString() }),
                done = top.filter {
                    it.done && (it.due_date == day.toString() || it.done_at?.let { d -> Dates.localDateTime(d)?.toLocalDate() == day } == true)
                }.sortedByDescending { it.done_at },
            )
        }
    }
}

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Tudu.init(context)
        provideContent {
            val data by Tudu.store.data.collectAsState()
            val cal by Tudu.calendar.state.collectAsState()
            val show by Tudu.prefs.showAppointments.collectAsState()
            val hidden by Tudu.prefs.hiddenCalendars.collectAsState()
            val token by Tudu.prefs.tokenFlow.collectAsState()
            TodayContent(TodayList.of(data, cal, show, hidden), loggedIn = token.isNotEmpty())
        }
    }

    companion object {
        /** Redraw every TUDU widget on the home screen. */
        suspend fun refresh(context: Context) {
            runCatching { TodayWidget().updateAll(context) }
            runCatching { CalendarWidget().updateAll(context) }
            runCatching { ProjectsWidget().updateAll(context) }
            Midnight.schedule(context)
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // A new day (or the clock changed): show the new day's list.
        if (intent.action == Midnight.ACTION) {
            val pending = goAsync()
            Tudu.init(context)
            Tudu.scope.launch {
                try {
                    TodayWidget.refresh(context)
                } finally {
                    pending.finish()
                }
            }
        }
    }
}

/** Ticks a task off (or back on) from the widget. */
class TickAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Tudu.init(context)
        val id = parameters[TASK] ?: return
        val done = parameters[DONE] ?: true
        Tudu.store.setDone(id, done)
        // The app may not be running, so let Android send it once there's a connection.
        SyncWork.whenOnline(context, 1500)
        Reminders.reschedule(context, Tudu.store.data.value.tasks)
        TodayWidget.refresh(context)
    }

    companion object {
        val TASK = ActionParameters.Key<Long>("task")
        val DONE = ActionParameters.Key<Boolean>("done")
    }
}

/** Wakes the widget just after midnight so it moves on to the new day. */
object Midnight {
    const val ACTION = "io.github.mikamakescode.tudu.NEW_DAY"

    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val next = LocalDateTime.of(Dates.today().plusDays(1), java.time.LocalTime.of(0, 0, 30))
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(
            context, 0x7D0D,
            Intent(context, TodayWidgetReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // A minute or two late is fine, and it lets the phone sleep.
        am.setWindow(AlarmManager.RTC, next, 2 * 60_000L, pi)
    }
}

@Composable
fun TodayContent(list: TodayList, loggedIn: Boolean, scrolling: Boolean = true) {
    val context = LocalContext.current
    val open = actionStartActivity(Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    Column(
        cardBackground().fillMaxSize().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
    ) {
        // Header: "Friday" in the planner's serif, the date and what's left beside it.
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight().clickable(open)) {
                Text(
                    Dates.dayTitle(list.day),
                    style = TextStyle(color = W.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif),
                    maxLines = 1,
                )
                val left = when (list.left) {
                    0 -> if (list.done.isEmpty()) "" else " · " + tr("all done")
                    1 -> " · " + tr("1 to do")
                    else -> " · " + tr("{left} to do", "left" to list.left)
                }
                Text(
                    Dates.monthDay(list.day) + left,
                    style = TextStyle(color = W.muted, fontSize = 13.sp),
                    maxLines = 1,
                )
            }
            if (loggedIn) {
                Box(
                    GlanceModifier.size(44.dp).cornerRadius(22.dp)
                        .clickable(actionStartActivity(Intent(context, QuickAddActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(ImageProvider(R.drawable.widget_add), contentDescription = tr("Add a task"), modifier = GlanceModifier.size(24.dp))
                }
            }
        }
        Spacer(GlanceModifier.height(6.dp))
        Box(GlanceModifier.fillMaxWidth().height(1.dp).padding(end = 8.dp).background(W.rule)) {}

        if (!loggedIn) {
            Text(
                tr("Open TUDU and log in to see your day here."),
                style = TextStyle(color = W.muted, fontSize = 14.sp),
                modifier = GlanceModifier.padding(top = 10.dp).clickable(open),
            )
            return@Column
        }
        if (list.events.isEmpty() && list.left == 0 && list.done.isEmpty()) {
            Text(
                tr("Nothing planned. Enjoy the day."),
                style = TextStyle(color = W.muted, fontSize = 14.sp),
                modifier = GlanceModifier.padding(top = 10.dp).clickable(open),
            )
            return@Column
        }

        if (!scrolling) {
            // Screenshots can't draw Android's scrolling lists, so they get a plain column.
            Column(GlanceModifier.fillMaxSize()) {
                list.events.forEach { EventLine(it, list.day) }
                (list.overdue + list.todo).forEach { TaskLine(it, overdue = it in list.overdue) }
                if (list.done.isNotEmpty()) DoneHead()
                list.done.forEach { TaskLine(it, overdue = false) }
            }
            return@Column
        }
        LazyColumn(GlanceModifier.fillMaxSize()) {
            items(list.events, itemId = { (it.id.hashCode().toLong() and 0xFFFFFFFFL) or (1L shl 40) }) { e -> EventLine(e, list.day) }
            items(list.overdue + list.todo, itemId = { it.id }) { t -> TaskLine(t, overdue = t in list.overdue) }
            if (list.done.isNotEmpty()) {
                item(itemId = 1L shl 42) { DoneHead() }
                items(list.done, itemId = { it.id + (1L shl 41) }) { t -> TaskLine(t, overdue = false) }
            }
        }
    }
}

/** The paper card every TUDU widget sits on. */
internal fun cardBackground(): GlanceModifier = (if (Build.VERSION.SDK_INT >= 31) {
    GlanceModifier.background(W.paper).cornerRadius(20.dp)
} else GlanceModifier.background(ImageProvider(R.drawable.widget_bg))).appWidgetBackground()

@Composable
internal fun DoneHead() {
    Text(
        tr("Done"),
        style = TextStyle(color = W.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold),
        modifier = GlanceModifier.padding(top = 8.dp, bottom = 2.dp),
    )
}

/** Just the start ("9:00", "All day", "until 11:00") so it fits beside the title. */
internal fun shortTime(e: CalEvent, day: LocalDate): String {
    if (e.all_day) return tr("All day")
    val (first, last) = e.days()
    return when {
        first < day && last > day -> tr("All day")
        first < day -> tr("until {text}", "text" to Dates.time(e.endLocal.toLocalTime().toString().take(5)))
        else -> Dates.time(e.startLocal.toLocalTime().toString().take(5)) ?: ""
    }
}

@Composable
internal fun EventLine(e: CalEvent, day: LocalDate) {
    val context = LocalContext.current
    val color = io.github.mikamakescode.tudu.ui.eventColor(e, Color(0xFF3B7FC4))
    Row(
        GlanceModifier.fillMaxWidth().height(36.dp)
            .clickable(actionStartActivity(Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tr("Calendar")).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.width(4.dp).height(20.dp).cornerRadius(2.dp).background(ColorProvider(color, color))) {}
        Spacer(GlanceModifier.width(8.dp))
        Text(
            shortTime(e, day),
            style = TextStyle(color = W.pen, fontSize = 13.sp),
            modifier = GlanceModifier.width(70.dp),
            maxLines = 1,
        )
        Text(
            MyEmoji.plain(e.title).ifBlank { tr("(no title)") },
            style = TextStyle(color = W.ink, fontSize = 15.sp),
            modifier = GlanceModifier.defaultWeight(),
            maxLines = 1,
        )
    }
}

@Composable
internal fun TaskLine(
    t: Task,
    overdue: Boolean,
    side: String? = when {
        overdue -> Dates.parse(t.due_date)?.let { Dates.relative(it) }
        !t.done -> Dates.time(t.due_time)
        else -> null
    },
) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            GlanceModifier.size(width = 34.dp, height = 40.dp).cornerRadius(8.dp)
                .clickable(actionRunCallback<TickAction>(actionParametersOf(TickAction.TASK to t.id, TickAction.DONE to !t.done))),
            contentAlignment = Alignment.CenterStart,
        ) {
            Image(
                ImageProvider(if (t.done) R.drawable.widget_box_done else R.drawable.widget_box),
                contentDescription = if (t.done) tr("Not done") else tr("Done"),
                modifier = GlanceModifier.size(22.dp),
                colorFilter = if (!t.done && t.priority > 0) ColorFilter.tint(W.prio[t.priority.coerceIn(0, 3)]) else null,
            )
        }
        val openTask = actionStartActivity(
            Intent(context, MainActivity::class.java)
                .putExtra(Reminders.EXTRA_TASK, t.id)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        Text(
            MyEmoji.plain(t.title),
            style = TextStyle(color = if (t.done) W.muted else W.ink, fontSize = 15.sp),
            modifier = GlanceModifier.defaultWeight().clickable(openTask),
            maxLines = 1,
        )
        if (side != null) {
            Text(
                side,
                style = TextStyle(color = if (overdue) W.pen else W.muted, fontSize = 13.sp),
                modifier = GlanceModifier.padding(start = 6.dp, end = 8.dp),
                maxLines = 1,
            )
        }
    }
}

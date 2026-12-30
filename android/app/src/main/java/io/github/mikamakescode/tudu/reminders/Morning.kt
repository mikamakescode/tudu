package io.github.mikamakescode.tudu.reminders

import io.github.mikamakescode.tudu.ui.MyEmoji
import io.github.mikamakescode.tudu.listOfNames
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.mikamakescode.tudu.MainActivity
import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.widget.TodayList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import io.github.mikamakescode.tudu.tr

/** Once a day, at the time set in Settings, a note with the day's appointments and tasks. */
object Morning {
    const val CHANNEL = "morning"
    private const val ID = 0x3A11
    private const val ACTION = "io.github.mikamakescode.tudu.MORNING"

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, tr("Morning summary"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("Your day, each morning")
            },
        )
    }

    private fun pending(context: Context) = PendingIntent.getBroadcast(
        context, ID, Intent(context, MorningReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Set (or clear) the alarm for the next morning summary. */
    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val time = Tudu.prefs.morning.value.let { runCatching { LocalTime.parse(it) }.getOrNull() }
        if (time == null || !Tudu.loggedIn) {
            am.cancel(pending(context))
            return
        }
        var next = LocalDateTime.of(Dates.today(), time)
        if (!next.isAfter(LocalDateTime.now())) next = next.plusDays(1)
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // Within a couple of minutes is fine, and kinder to the battery.
        am.setWindow(AlarmManager.RTC_WAKEUP, at, 2 * 60_000L, pending(context))
    }

    /** The text of the summary: a title and one line per thing. */
    fun content(list: TodayList): Pair<String, List<String>> {
        val parts = buildList {
            if (list.events.isNotEmpty()) add(if (list.events.size == 1) tr("1 appointment") else tr("{events} appointments", "events" to list.events.size))
            if (list.left > 0) add(if (list.left == 1) tr("1 task") else tr("{n} tasks", "n" to list.left))
        }
        val title = Dates.dayTitle(list.day) + ": " + (listOfNames(parts).ifEmpty { tr("nothing planned") })
        val lines = list.events.map { e ->
            val t = if (e.all_day) tr("All day") else Dates.time(e.startLocal.toLocalTime().toString().take(5))
            "$t  ${MyEmoji.plain(e.title)}"
        } + list.overdue.map { tr("☐ {plain} (from {day})", "plain" to MyEmoji.plain(it.title), "day" to Dates.relative(Dates.parse(it.due_date)!!, list.day)) } +
            list.todo.map { t -> "☐ " + listOfNotNull(Dates.time(t.due_time), MyEmoji.plain(t.title)).joinToString("  ") }
        return title to lines
    }

    fun show(context: Context) {
        if (!Reminders.allowed(context)) return
        val list = TodayList.of(
            Tudu.store.data.value, Tudu.calendar.state.value,
            Tudu.prefs.showAppointments.value, Tudu.prefs.hiddenCalendars.value,
        )
        val (title, lines) = content(list)
        val open = PendingIntent.getActivity(
            context, ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val style = NotificationCompat.InboxStyle()
        lines.take(7).forEach { style.addLine(it) }
        if (lines.size > 7) style.setSummaryText(tr("and {n} more", "n" to lines.size - 7))
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF6E4126.toInt())
            .setContentTitle(title)
            .setContentText(lines.firstOrNull() ?: tr("Enjoy the day."))
            .setStyle(style)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID, n)
        } catch (_: SecurityException) {
        }
    }
}

class MorningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Tudu.init(context)
        val done = goAsync()
        Tudu.scope.launch {
            try {
                // Fresh news first, if the server answers quickly.
                withTimeoutOrNull(8_000) {
                    Tudu.syncNow(context)
                    Tudu.calendar.refresh()
                }
                Morning.show(context)
            } finally {
                Morning.schedule(context)
                done.finish()
            }
        }
    }
}

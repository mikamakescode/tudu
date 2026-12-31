package io.github.mikamakescode.tudu.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.mikamakescode.tudu.MainActivity
import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Family
import io.github.mikamakescode.tudu.data.Habit
import io.github.mikamakescode.tudu.data.Habits
import io.github.mikamakescode.tudu.tr
import io.github.mikamakescode.tudu.ui.MyEmoji
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Reminders of habits, at the time chosen for each. One alarm for the next one, set again after it rings. */
object HabitNotice {
    private const val ID = 0x4AB1
    private const val ACTION = "io.github.mikamakescode.tudu.HABIT"
    private const val LATE_MIN = 15L

    private fun pending(context: Context) = PendingIntent.getBroadcast(
        context, ID, Intent(context, HabitReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun Habit.time(): LocalTime? = remind_at.ifEmpty { null }?.let { runCatching { LocalTime.parse(it) }.getOrNull() }

    /** Planned for that day, and not done yet. */
    private fun Habit.wanted(day: LocalDate) = level(day) == null && isOn(day)

    /** When the next reminder is due, after [now]. */
    fun next(family: Family, now: LocalDateTime): LocalDateTime? = family.habits.mapNotNull { h ->
        val time = h.time() ?: return@mapNotNull null
        (0L..7L).map { now.toLocalDate().plusDays(it) }.filter { h.wanted(it) }.map { it.atTime(time) }.firstOrNull { it > now }
    }.minOrNull()

    /** The habits to remind of at [now]. */
    fun due(family: Family, now: LocalDateTime): List<Habit> = family.habits.filter { h ->
        val at = h.time()?.let { now.toLocalDate().atTime(it) }
        at != null && at <= now && at > now.minusMinutes(LATE_MIN) && h.wanted(now.toLocalDate())
    }

    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val next = if (Tudu.loggedIn && Tudu.prefs.showsTab("goals")) next(Habits.family.value, LocalDateTime.now()) else null
        if (next == null) return am.cancel(pending(context))
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context))
    }

    fun show(context: Context) {
        if (!Reminders.allowed(context) || !Tudu.loggedIn || !Tudu.prefs.showsTab("goals")) return
        val family = Habits.family.value
        for (h in due(family, LocalDateTime.now())) {
            val who = family.people.find { it.id == h.person_id && !it.is_me }?.let { it.name + ": " } ?: ""
            // A timed one opens on its Start page, the others on the Habits page.
            val open = if (h.minutes > 0) SitNotice.openIntent(context, h.id) else PendingIntent.getActivity(
                context, ID + h.id.toInt(),
                Intent(context, MainActivity::class.java).setAction("habit-${h.id}").putExtra(MainActivity.EXTRA_HABIT, h.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(context, Reminders.CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF6E4126.toInt())
                .setContentTitle(MyEmoji.plain(who + h.title))
                .setContentText(MyEmoji.plain(h.target).ifBlank { tr("Reminder") })
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify("habit", h.id.toInt(), n)
            } catch (_: SecurityException) {
            }
        }
    }
}

class HabitReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Tudu.init(context)
        HabitNotice.show(context)
        HabitNotice.schedule(context)
    }
}

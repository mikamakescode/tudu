package io.github.mikamakescode.tudu.reminders

import io.github.mikamakescode.tudu.ui.MyEmoji
import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.mikamakescode.tudu.MainActivity
import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.SyncWork
import io.github.mikamakescode.tudu.data.Task
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.ZoneId

/**
 * Reminders as ordinary Android notifications. Each task's reminder time is handed to
 * Android's alarm clock, so it rings even when TUDU is closed or the phone is offline.
 */
object Reminders {
    const val CHANNEL = "reminders"
    private const val MAX_ALARMS = 200
    private const val ACTION_FIRE = "io.github.mikamakescode.tudu.REMIND"
    const val ACTION_DONE = "io.github.mikamakescode.tudu.DONE"
    const val ACTION_SNOOZE = "io.github.mikamakescode.tudu.SNOOZE"
    const val EXTRA_TASK = "task"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "A task's reminder time has come"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    const val EXTRA_EVENT = "event"
    private const val ACTION_EVENT = "io.github.mikamakescode.tudu.EVENT"

    /** Request code for an appointment's alarm, kept apart from tasks' ids. */
    private fun eventCode(id: String) = (id.hashCode() and 0x3FFFFFFF) or 0x40000000

    private fun eventIntent(context: Context, id: String): PendingIntent =
        PendingIntent.getBroadcast(
            context, eventCode(id),
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_EVENT).putExtra(EXTRA_EVENT, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun fireIntent(context: Context, id: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context, id.toInt(),
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_TASK, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Set an alarm for every upcoming reminder and cancel the ones no longer needed. */
    fun reschedule(context: Context, tasks: List<Task>, events: List<CalEvent> = Tudu.calendar.state.value.events) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()
        val exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
        fun set(at: Long, pi: PendingIntent) {
            if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
        val upcoming = tasks
            .filter { !it.done && it.remind_at != null }
            .mapNotNull { t -> runCatching { t to Instant.parse(t.remind_at).toEpochMilli() }.getOrNull() }
            .filter { it.second > now }
            .sortedBy { it.second }
            .take(MAX_ALARMS)
        for ((task, at) in upcoming) set(at, fireIntent(context, task.id))
        val keep = upcoming.map { it.first.id.toString() }.toMutableSet()

        val before = Tudu.prefs.eventRemind.value
        val hidden = Tudu.prefs.hiddenCalendars.value
        if (before >= 0 && Tudu.loggedIn) {
            events.asSequence()
                .filter { !it.all_day && it.calendar_url !in hidden && it.my_answer != "no" }
                .map { it to it.startLocal.minusMinutes(before.toLong()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
                .filter { it.second > now }
                .sortedBy { it.second }
                .take(MAX_ALARMS)
                .forEach { (e, at) ->
                    set(at, eventIntent(context, e.id))
                    keep += "e:" + e.id
                }
        }
        for (old in Tudu.prefs.scheduledReminders - keep) {
            if (old.startsWith("e:")) alarms.cancel(eventIntent(context, old.removePrefix("e:")))
            else old.toLongOrNull()?.let { alarms.cancel(fireIntent(context, it)) }
        }
        Tudu.prefs.scheduledReminders = keep
    }

    fun showEvent(context: Context, e: CalEvent) {
        if (!allowed(context)) return
        val code = eventCode(e.id)
        val open = PendingIntent.getActivity(
            context, code,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val start = Dates.time(e.startLocal.toLocalTime().toString().take(5))
        val body = listOf("At $start", e.location).filter { it.isNotBlank() }.joinToString(" · ")
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF6E4126.toInt())
            .setContentTitle(MyEmoji.plain(e.title).ifBlank { "Appointment" })
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(code, n)
        } catch (_: SecurityException) {
        }
    }

    fun show(context: Context, task: Task) {
        if (!allowed(context)) return
        val id = task.id.toInt()
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_TASK, task.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun action(action: String) = PendingIntent.getBroadcast(
            context, id,
            Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(EXTRA_TASK, task.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val body = listOfNotNull(
            task.due_time?.let { "At ${Dates.time(it)}" },
            Dates.duration(task.duration_min),
        ).joinToString(" · ").ifEmpty { "Reminder" }
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF6E4126.toInt())
            .setContentTitle(MyEmoji.plain(task.title))
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Done", action(ACTION_DONE))
            .addAction(0, "In 10 min", action(ACTION_SNOOZE))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, n)
        } catch (_: SecurityException) {
            // Notifications were turned off for TUDU.
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Tudu.init(context)
        intent.getStringExtra(Reminders.EXTRA_EVENT)?.let { eid ->
            Tudu.calendar.state.value.events.find { it.id == eid }?.let { Reminders.showEvent(context, it) }
            return
        }
        val id = intent.getLongExtra(Reminders.EXTRA_TASK, 0)
        val task = Tudu.store.task(id) ?: return
        when (intent.action) {
            Reminders.ACTION_DONE -> {
                Tudu.store.setDone(id, true)
                NotificationManagerCompat.from(context).cancel(id.toInt())
                SyncWork.whenOnline(context)
            }
            Reminders.ACTION_SNOOZE -> {
                val later = Instant.now().plusSeconds(600).toString()
                Tudu.store.updateTask(id, mapOf("remind_at" to JsonPrimitive(later)))
                NotificationManagerCompat.from(context).cancel(id.toInt())
                Reminders.reschedule(context, Tudu.store.data.value.tasks)
                SyncWork.whenOnline(context)
            }
            else -> {
                // Still wanted? It may have been ticked off or moved since the alarm was set.
                val at = task.remind_at?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: return
                if (!task.done && kotlin.math.abs(at - System.currentTimeMillis()) < 15 * 60_000) Reminders.show(context, task)
            }
        }
    }
}

/** Alarms are forgotten when the phone restarts, so set them again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Tudu.init(context)
        Reminders.reschedule(context, Tudu.store.data.value.tasks)
        TimerNotice.update(context, Tudu.store.data.value.tasks)
        Morning.schedule(context)
        EveningNotice.schedule(context)
        if (Tudu.loggedIn) SyncWork.schedulePeriodic(context)
    }
}

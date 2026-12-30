package io.github.mikamakescode.tudu.reminders

import io.github.mikamakescode.tudu.ui.MyEmoji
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
import io.github.mikamakescode.tudu.data.SyncWork
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.spentSec
import java.time.Instant
import io.github.mikamakescode.tudu.tr

/**
 * While a task's timer runs, a notification that can't be swiped away shows the clock
 * (counting down the planned time, then up), with Stop and Done. When the planned time
 * is up, a second notification rings.
 */
object TimerNotice {
    const val CHANNEL = "timer"
    private const val ID = 0x71AE
    private const val UP_ID = 0x71AF
    const val ACTION_STOP = "io.github.mikamakescode.tudu.TIMER_STOP"
    const val ACTION_DONE = "io.github.mikamakescode.tudu.TIMER_DONE"
    const val ACTION_UP = "io.github.mikamakescode.tudu.TIMER_UP"

    fun createChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, tr("Timer"), NotificationManager.IMPORTANCE_LOW).apply {
                description = tr("The running timer, while it runs")
                setShowBadge(false)
            },
        )
    }

    fun running(tasks: List<Task>) = tasks.firstOrNull { it.timer_started_at != null && !it.done }

    private fun intent(context: Context, action: String, id: Long) = PendingIntent.getBroadcast(
        context, action.hashCode(),
        Intent(context, TimerReceiver::class.java).setAction(action).putExtra(Reminders.EXTRA_TASK, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun update(context: Context, tasks: List<Task>) {
        val nm = NotificationManagerCompat.from(context)
        val am = context.getSystemService(AlarmManager::class.java)
        val t = running(tasks)
        if (t == null) {
            nm.cancel(ID)
            am?.cancel(intent(context, ACTION_UP, 0))
            return
        }
        if (!Reminders.allowed(context)) return
        val now = Instant.now()
        val spent = t.spentSec(now)
        val planned = (t.duration_min ?: 0) * 60L
        val countDown = planned > 0 && spent < planned
        val nowMs = now.toEpochMilli()
        val open = PendingIntent.getActivity(
            context, ID,
            Intent(context, MainActivity::class.java).putExtra(Reminders.EXTRA_TASK, t.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF6E4126.toInt())
            .setContentTitle(MyEmoji.plain(t.title))
            .setContentText(
                when {
                    countDown -> tr("Left of {duration}", "duration" to Dates.duration(t.duration_min))
                    planned > 0 -> tr("Over the planned {duration}", "duration" to Dates.duration(t.duration_min))
                    else -> tr("Timing")
                },
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setUsesChronometer(true)
            .setChronometerCountDown(countDown)
            .setShowWhen(true)
            .setWhen(if (countDown) nowMs + (planned - spent) * 1000 else nowMs - spent * 1000)
            .setContentIntent(open)
            .addAction(0, tr("Stop"), intent(context, ACTION_STOP, t.id))
            .addAction(0, tr("Done"), intent(context, ACTION_DONE, t.id))
            .build()
        try {
            nm.notify(ID, n)
        } catch (_: SecurityException) {
        }
        // Ring when the planned time is up.
        val up = intent(context, ACTION_UP, t.id)
        if (countDown && am != null) {
            val at = nowMs + (planned - spent) * 1000
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, up)
            } catch (_: SecurityException) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, up)
            }
        } else am?.cancel(up)
    }

    fun timesUp(context: Context, t: Task) {
        if (!Reminders.allowed(context)) return
        val n = NotificationCompat.Builder(context, Reminders.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF6E4126.toInt())
            .setContentTitle(tr("Time's up: {title}", "title" to MyEmoji.plain(t.title)))
            .setContentText(tr("You planned {time}. The timer keeps counting.", "time" to Dates.duration(t.duration_min)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .addAction(0, tr("Stop"), intent(context, ACTION_STOP, t.id))
            .addAction(0, tr("Done"), intent(context, ACTION_DONE, t.id))
            .build()
        try {
            NotificationManagerCompat.from(context).notify(UP_ID, n)
        } catch (_: SecurityException) {
        }
    }
}

class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Tudu.init(context)
        val id = intent.getLongExtra(Reminders.EXTRA_TASK, 0)
        val store = Tudu.store
        when (intent.action) {
            TimerNotice.ACTION_STOP -> if (id != 0L) store.setTimer(id, false)
            TimerNotice.ACTION_DONE -> if (id != 0L) store.setDone(id, true)
            TimerNotice.ACTION_UP -> {
                store.task(id)?.takeIf { it.timer_started_at != null }?.let { TimerNotice.timesUp(context, it) }
                TimerNotice.update(context, store.data.value.tasks)
                return
            }
            else -> return
        }
        NotificationManagerCompat.from(context).cancel(0x71AF)
        SyncWork.whenOnline(context, 1500)
        TimerNotice.update(context, store.data.value.tasks)
    }
}

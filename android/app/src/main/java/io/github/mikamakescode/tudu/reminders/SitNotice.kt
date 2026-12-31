package io.github.mikamakescode.tudu.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.mikamakescode.tudu.MainActivity
import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Ending
import io.github.mikamakescode.tudu.data.Habit
import io.github.mikamakescode.tudu.data.Habits
import io.github.mikamakescode.tudu.data.Sitting
import io.github.mikamakescode.tudu.data.Sittings
import io.github.mikamakescode.tudu.data.SyncWork
import io.github.mikamakescode.tudu.data.TARGET
import io.github.mikamakescode.tudu.tr
import io.github.mikamakescode.tudu.ui.MyEmoji
import java.time.LocalDate

/**
 * A timed habit, such as meditating, while it runs. Android's alarm clock wakes the phone for each
 * bell, also when it is locked and asleep. With TUDU on screen the bell is played by TUDU; otherwise
 * it is the sound of a notification, as Android 17 keeps apps in the background silent
 * (https://developer.android.com/about/versions/17/changes/bg-audio).
 */
object SitNotice {
    private const val CHANNEL = "bell"
    private const val ID = 0x51E1
    private const val BELL_ID = 0x51E2
    private const val ACTION_MARK = "io.github.mikamakescode.tudu.SIT_MARK"
    const val ACTION_STOP = "io.github.mikamakescode.tudu.SIT_STOP"

    /** Bells follow the alarm volume, so they ring on a phone that is set to silent. */
    private val bellSound: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, tr("Bell"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = tr("The bell of a habit with a timer, such as meditation")
                // By name: the number of a resource changes from one version to the next.
                setSound(Uri.parse("android.resource://${context.packageName}/raw/bell"), bellSound)
                enableVibration(false)
            },
        )
    }

    private fun onScreen() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    /** Held on to while it rings, or Android may tidy it away halfway. */
    private var player: MediaPlayer? = null

    private fun play(context: Context) {
        runCatching {
            val session = context.getSystemService(AudioManager::class.java).generateAudioSessionId()
            player = MediaPlayer.create(context.applicationContext, R.raw.bell, bellSound, session)?.apply {
                setOnCompletionListener { it.release(); if (player === it) player = null }
                start()
            }
        }
    }

    private fun intent(context: Context, action: String) = PendingIntent.getBroadcast(
        context, ID, Intent(context, SitReceiver::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun openIntent(context: Context, habit: Long): PendingIntent = PendingIntent.getActivity(
        context, ID + habit.toInt(),
        Intent(context, MainActivity::class.java).setAction("sit-$habit").putExtra(MainActivity.EXTRA_SIT, habit)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    // ---------- What the page does ----------

    fun begin(context: Context, h: Habit) {
        Sittings.begin(h, System.currentTimeMillis(), Dates.today())
        NotificationManagerCompat.from(context).cancel(BELL_ID)
        if (h.link.isEmpty()) play(context)
        update(context)
    }

    fun pause(context: Context) {
        Sittings.pause(System.currentTimeMillis())
        update(context)
    }

    fun resume(context: Context) {
        Sittings.resume(System.currentTimeMillis())
        update(context)
    }

    /** End it, now or because the time is up, and tick the habit if it was long enough. */
    fun end(context: Context) {
        val now = System.currentTimeMillis()
        val s = Sittings.now.value ?: return
        val late = now - s.startedAt - s.pausedMs - s.total
        val e = Sittings.end(now) ?: return
        val day = LocalDate.parse(e.day)
        val h = Habits.family.value.habits.find { it.id == e.habit }
        // A second, shorter time doesn't take the target away.
        if (h != null && e.level != null && h.level(day) != TARGET && h.level(day) != e.level) Tudu.tickHabit(context, e.habit, day, e.level)
        update(context)
        // Found long after, such as when the phone was off: no bell then.
        if (e.level == TARGET && late < 60_000) ring(context, tr("Well done") + ": " + MyEmoji.plain(e.title), tr("{time}. Ticked for today.", "time" to Dates.duration(e.minutes)), e.habit, e.link.isNotEmpty(), passing = false)
    }

    /** A mark has come: the next step, or the end. */
    fun mark(context: Context) {
        val now = System.currentTimeMillis()
        val s = Sittings.now.value ?: return
        if (s.pausedAt != null) return
        if (s.left(now) <= 0) return end(context)
        val step = s.stepAt(now)
        // Only right after a mark; an alarm that comes early just waits for the next.
        val since = s.spent(now) - (s.marks.getOrNull(step - 1) ?: Long.MIN_VALUE / 2)
        if (step > 0 && since < 60_000 && s.link.isEmpty()) ring(context, MyEmoji.plain(s.steps[step].name), MyEmoji.plain(s.title), s.habit, silent = false, passing = true)
        update(context)
    }

    private fun ring(context: Context, title: String, text: String, habit: Long, silent: Boolean, passing: Boolean) {
        if (onScreen() || !Reminders.allowed(context)) {
            if (!silent) play(context)
            return
        }
        val n = NotificationCompat.Builder(context, if (silent) TimerNotice.CHANNEL else CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF6E4126.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openIntent(context, habit))
            .setAutoCancel(true)
            // Longer than the sound, which stops with the note.
            .apply { if (passing) setTimeoutAfter(15_000) }
            .build()
        try {
            NotificationManagerCompat.from(context).notify(BELL_ID, n)
        } catch (_: SecurityException) {
        }
    }

    /** Set the alarm for the next mark, and show the time that is left. */
    fun update(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        val nm = NotificationManagerCompat.from(context)
        val s: Sitting? = Sittings.now.value
        val now = System.currentTimeMillis()
        val next = s?.untilNext(now)
        if (s == null || s.pausedAt != null) {
            am?.cancel(intent(context, ACTION_MARK))
            nm.cancel(ID)
            return
        }
        val at = now + (next ?: 0)
        try {
            am?.setAlarmClock(AlarmManager.AlarmClockInfo(at, openIntent(context, s.habit)), intent(context, ACTION_MARK))
        } catch (_: SecurityException) {
            am?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(context, ACTION_MARK))
        }
        if (!Reminders.allowed(context)) return
        val n = NotificationCompat.Builder(context, TimerNotice.CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF6E4126.toInt())
            .setContentTitle(MyEmoji.plain(s.title))
            .setContentText(MyEmoji.plain(s.steps.getOrNull(s.stepAt(now))?.name ?: ""))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setShowWhen(true)
            .setWhen(now + s.left(now))
            .setContentIntent(openIntent(context, s.habit))
            .addAction(0, tr("Stop"), intent(context, ACTION_STOP))
            .build()
        try {
            nm.notify(ID, n)
        } catch (_: SecurityException) {
        }
    }
}

class SitReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Tudu.init(context)
        if (intent.action == SitNotice.ACTION_STOP) SitNotice.end(context) else SitNotice.mark(context)
        // Ticked while TUDU is closed: Android sends it on.
        if (Sittings.now.value == null && Tudu.loggedIn) SyncWork.whenOnline(context, 1500)
    }
}

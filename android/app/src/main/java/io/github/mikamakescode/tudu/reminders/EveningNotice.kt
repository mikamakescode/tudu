package io.github.mikamakescode.tudu.reminders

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
import io.github.mikamakescode.tudu.data.Evening
import io.github.mikamakescode.tudu.data.leftOver
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import io.github.mikamakescode.tudu.tr

/** Once a day, at the time the evening close begins, a note that opens it. Not when the day is already closed. */
object EveningNotice {
    const val CHANNEL = "evening"
    private const val ID = 0x3A12
    private const val ACTION = "io.github.mikamakescode.tudu.EVENING"

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, tr("Evening close"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("When it's time to look back at the day")
            },
        )
    }

    private fun pending(context: Context) = PendingIntent.getBroadcast(
        context, ID, Intent(context, EveningReceiver::class.java).setAction(ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Set (or clear) the alarm for the next evening. */
    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val time = runCatching { LocalTime.parse(Evening.state.value.evening_from) }.getOrNull()
        if (time == null || !Tudu.prefs.eveningNote.value || !Tudu.loggedIn) {
            am.cancel(pending(context))
            return
        }
        var next = LocalDateTime.of(Dates.today(), time)
        if (!next.isAfter(LocalDateTime.now())) next = next.plusDays(1)
        am.setWindow(AlarmManager.RTC_WAKEUP, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 2 * 60_000L, pending(context))
    }

    /** The title and text of the note, or null when the day is already closed. */
    fun content(): Pair<String, String>? {
        if (Evening.closed()) return null
        val day = Evening.day()
        val left = Tudu.store.data.value.leftOver(day).size
        return tr("Time to close {dayName}", "dayName" to Dates.dayName(day)) to
            (if (left > 0) tr("{left} left over.", "left" to left) + " " else "") + tr("Look back, then see what's next.")
    }

    fun show(context: Context) {
        if (!Reminders.allowed(context)) return
        val (title, text) = content() ?: return
        val open = PendingIntent.getActivity(
            context, ID,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_EVENING, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF6E4126.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID, n)
        } catch (_: SecurityException) {
        }
    }
}

class EveningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Tudu.init(context)
        val done = goAsync()
        Tudu.scope.launch {
            try {
                // Closed or ticked off somewhere else? Ask first, if the server answers quickly.
                withTimeoutOrNull(8_000) { Tudu.syncNow(context) }
                EveningNotice.show(context)
            } finally {
                EveningNotice.schedule(context)
                done.finish()
            }
        }
    }
}

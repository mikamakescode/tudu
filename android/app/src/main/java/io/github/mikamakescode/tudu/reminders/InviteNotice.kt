package io.github.mikamakescode.tudu.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.mikamakescode.tudu.MainActivity
import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.CalendarState
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.ui.MyEmoji
import io.github.mikamakescode.tudu.ui.eventTime
import io.github.mikamakescode.tudu.tr

/** A note when someone here invites you to an appointment or answers yours, checked with each background sync. */
object InviteNotice {
    const val CHANNEL = "invitations"
    private const val BASE_ID = 0x7E00

    data class Note(val key: String, val title: String, val text: String)

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, tr("Calendar invitations"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("When someone on your Tudu invites you to an appointment, or answers your invitation")
            },
        )
    }

    fun invitation(e: CalEvent) = Note(
        "in${e.share_id}", e.title,
        tr("{owner} invited you · {day} {date}, {time}", "owner" to e.owner, "day" to Dates.dayTitle(e.startLocal.toLocalDate()), "date" to Dates.monthDay(e.startLocal.toLocalDate()), "time" to eventTime(e)),
    )

    /** What there is to tell: invitations still to answer, and answers to one's own. */
    fun notes(s: CalendarState): List<Note> =
        s.invitations.map(::invitation) +
            s.events.distinctBy { it.href }.flatMap { e ->
                fun note(id: Any, name: String, answer: String): Note? {
                    val said = when (answer) { "waiting" -> return null; "yes" -> tr("{name} is going", "name" to name); "no" -> tr("{name} is not going", "name" to name); else -> tr("{name} may be going", "name" to name) }
                    return Note("out${e.href}#$id#$answer", e.title, said)
                }
                e.shared_with.mapNotNull { note(it.id, it.username, it.answer) } +
                    // Guests by email, for appointments this person made.
                    if (e.source == "own" && e.organizer.isNotEmpty() && e.organizer.equals(s.status.email, true))
                        e.attendees.mapNotNull { note(it.email, it.name.ifBlank { it.email }, it.answer) }
                    else emptyList()
            }

    /** The ones that weren't told before. The first time, answers from before this version stay quiet. */
    fun fresh(context: Context, s: CalendarState): List<Note> {
        val prefs = context.getSharedPreferences("invitations", Context.MODE_PRIVATE)
        val told = prefs.getStringSet("told", null)
        val all = notes(s)
        prefs.edit().putStringSet("told", told.orEmpty() + all.map { it.key }).apply()
        return all.filter { if (told == null) it.key.startsWith("in") else it.key !in told }
    }

    fun show(context: Context, s: CalendarState) {
        val fresh = fresh(context, s)
        if (!Reminders.allowed(context)) return
        for (note in fresh) {
            val id = BASE_ID + Math.floorMod(note.key.hashCode(), 0x100)
            val open = PendingIntent.getActivity(
                context, id,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(MainActivity.EXTRA_TAB, tr("Calendar")),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF6E4126.toInt())
                .setContentTitle(MyEmoji.plain(note.title).ifBlank { tr("Appointment") })
                .setContentText(note.text)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(id, n)
            } catch (_: SecurityException) {
            }
        }
    }
}

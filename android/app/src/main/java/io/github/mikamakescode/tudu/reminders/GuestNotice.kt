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
import io.github.mikamakescode.tudu.data.Gather
import io.github.mikamakescode.tudu.data.GatheringGuest

/** A note when a guest answers an invitation, checked with each background sync. */
object GuestNotice {
    const val CHANNEL = "guests"
    private const val BASE_ID = 0x6C00

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Answers to invitations", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When a guest answers the invitation to one of your events"
            },
        )
    }

    /** "Anna (2 people) is coming" */
    fun line(x: GatheringGuest): String = x.name + when (x.reply) {
        "yes" -> (if (x.people > 1) " (${x.people} people)" else "") + " is coming"
        "maybe" -> " might come"
        "no" -> " can't come"
        else -> " voted for a day"
    }

    /** One note per event, with everyone who answered since the last one. */
    fun show(context: Context) {
        val fresh = Gather.freshAnswers(context)
        Gather.markSeen(context)
        if (fresh.isEmpty() || !Reminders.allowed(context)) return
        for ((g, answers) in fresh.groupBy({ it.first }, { it.second })) {
            val id = (BASE_ID + g.id % 0x1000).toInt()
            val open = PendingIntent.getActivity(
                context, id,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(MainActivity.EXTRA_GATHERING, g.id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val lines = answers.map { x -> line(x) + if (x.message.isNotBlank()) ": “${x.message}”" else "" }
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF6E4126.toInt())
                .setContentTitle(g.title)
                .setContentText(lines.joinToString(", "))
                .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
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

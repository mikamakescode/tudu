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
import io.github.mikamakescode.tudu.data.Chat
import io.github.mikamakescode.tudu.data.ChatRoom

/** A note when someone writes in a chat room, checked with each background sync. */
object ChatNotice {
    const val CHANNEL = "chat"
    private const val BASE_ID = 0x4C00

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Chat", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "New messages in your chat rooms"
            },
        )
    }

    /** Notify about rooms with new messages since the last note (each room once per new message). */
    fun show(context: Context, rooms: List<ChatRoom>) {
        val news = Chat.news(context, rooms)
        if (news.isEmpty() || !Reminders.allowed(context)) return
        for (r in news) {
            val m = r.last_message ?: continue
            val open = PendingIntent.getActivity(
                context, (BASE_ID + r.id).toInt(),
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(MainActivity.EXTRA_CHAT_ROOM, r.id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val title = if (r.is_default) m.author else "${m.author} in ${r.name}"
            val more = if (r.unread > 1) "${r.unread} new messages" else null
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF6E4126.toInt())
                .setContentTitle(title)
                .setContentText(m.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(m.body).setSummaryText(more))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify((BASE_ID + r.id).toInt(), n)
            } catch (_: SecurityException) {
            }
            Chat.markNotified(context, r)
        }
    }
}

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
import io.github.mikamakescode.tudu.data.Forum
import io.github.mikamakescode.tudu.data.ForumTopic
import io.github.mikamakescode.tudu.tr

/** A note when someone writes in a chat room, checked with each background sync. */
object ChatNotice {
    const val CHANNEL = "chat"
    private const val BASE_ID = 0x4C00
    private const val TOPIC_BASE_ID = 0x5C00

    fun createChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, tr("Pigeon Post"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("New messages in your chat rooms; new topics, replies and @mentions on the boards")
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
            val title = if (r.mentioned) tr("{author} mentioned you", "author" to m.author) + (if (r.is_default) "" else " " + tr("in {r}", "r" to r.name))
                else if (r.is_default) m.author else tr("{author} in {room}", "author" to m.author, "room" to r.name)
            val more = if (r.unread > 1) tr("{unread} new messages", "unread" to r.unread) else null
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

    /** Notify about new topics, replies in your topics and @mentions since the last note (the server picks them, see /forum/news). */
    fun showTopics(context: Context, news: List<ForumTopic>) {
        val fresh = Forum.fresh(context, news)
        if (fresh.isEmpty() || !Reminders.allowed(context)) return
        for (t in fresh) {
            val last = t.last ?: continue
            val id = (TOPIC_BASE_ID + t.id % 0x1000).toInt()
            val open = PendingIntent.getActivity(
                context, id,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(MainActivity.EXTRA_TOPIC, t.id)
                    .putExtra(MainActivity.EXTRA_BOARD, t.board_id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val (title, text) = when (t.reason) {
                "mention" -> tr("{author} mentioned you in “{title}”", "author" to last.author, "title" to t.title) to
                    (if (t.unread > 1) tr("{unread} new posts", "unread" to t.unread) else tr("Tap to read it"))
                "new_topic" -> tr("New topic: “{t}”", "t" to t.title) to
                    ("${t.author}: ${t.excerpt}".takeIf { t.excerpt.isNotBlank() } ?: tr("Started by {author}", "author" to t.author))
                else -> tr("{author} in “{title}”", "author" to last.author, "title" to t.title) to
                    (if (t.unread > 1) tr("{unread} new replies", "unread" to t.unread) else tr("New reply from {author}", "author" to last.author))
            }
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(0xFF6E4126.toInt())
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(id, n)
            } catch (_: SecurityException) {
            }
            Forum.markNotified(context, t)
        }
    }
}

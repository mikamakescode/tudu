package io.github.mikamakescode.tudu.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import io.github.mikamakescode.tudu.tr

/** Message boards, the forum side of Chat. See backend/app/forum_routes.py. */
@Serializable
data class ForumLast(
    val topic_id: Long,
    val topic_title: String = "",
    val post_id: Long = 0,
    val author: String = "",
    val mine: Boolean = false,
    val created_at: String = "",
)

@Serializable
data class ForumBoard(
    val id: Long,
    val name: String,
    val icon: String = "",
    val description: String = "",
    val everyone: Boolean = true,
    val is_default: Boolean = false,
    val created_by: Long? = null,
    val last_at: String = "",
    val members: List<ChatPerson> = emptyList(),
    val topics: Int = 0,
    val posts: Int = 0,
    val unread_topics: Int = 0,
    val last: ForumLast? = null,
    val can_manage: Boolean = false,
    /** How much you hear from this board: all, topics (the default), mine or off. */
    val notify: String = "topics",
) {
    val shownIcon: String get() = icon.ifEmpty { "📋" }
}

@Serializable
data class ForumTopic(
    val id: Long,
    val board_id: Long,
    val user_id: Long? = null,
    val author: String = "",
    val title: String = "",
    val pinned: Boolean = false,
    val locked: Boolean = false,
    val created_at: String = "",
    val last_at: String = "",
    val replies: Int = 0,
    val unread: Int = 0,
    val last_read_id: Long = 0,
    val last: ForumLast? = null,
    val excerpt: String = "",
    val muted: Boolean = false,
    val following: Boolean = false,
    val mine: Boolean = false,
    val can_edit: Boolean = false,
    val can_moderate: Boolean = false,
    /** In the news list: why it is there ("mention", "new_topic" or "reply"). */
    val reason: String = "",
)

@Serializable
data class ForumQuote(val id: Long, val author: String = "", val body: String = "", val deleted: Boolean = false)

@Serializable
data class ForumPost(
    val id: Long,
    val topic_id: Long,
    val user_id: Long? = null,
    val author: String = "",
    val body: String = "",
    val reply_to: ForumQuote? = null,
    val created_at: String = "",
    val edited_at: String? = null,
    val deleted: Boolean = false,
    val mine: Boolean = false,
    val reactions: List<Reaction> = emptyList(),
)

/** The boards, and topics with replies for you, kept in memory and asked for again every so often. */
object Forum {
    private val _boards = MutableStateFlow<List<ForumBoard>>(emptyList())
    val boards: StateFlow<List<ForumBoard>> = _boards

    /** Topics with unread posts you'd be told about: new topics, replies in your topics, @mentions. */
    private val _news = MutableStateFlow<List<ForumTopic>>(emptyList())
    val news: StateFlow<List<ForumTopic>> = _news

    /** A topic to open (board id to topic id), e.g. from a tapped notification. */
    val requested = MutableStateFlow<Pair<Long, Long>?>(null)

    /** The last topics and posts seen, so they open at once (and offline). */
    val topicCache = mutableMapOf<Long, List<ForumTopic>>()
    val postCache = mutableMapOf<Long, List<ForumPost>>()

    fun set(boards: List<ForumBoard>, news: List<ForumTopic> = _news.value) {
        _boards.value = boards
        _news.value = news
    }

    fun putBoard(b: ForumBoard) {
        _boards.value = if (_boards.value.any { it.id == b.id }) _boards.value.map { if (it.id == b.id) b else it } else _boards.value + b
    }

    fun removeBoard(id: Long) {
        _boards.value = _boards.value.filter { it.id != id }
        _news.value = _news.value.filter { it.board_id != id }
    }

    /** A topic changed (read, muted...): keep the news list right. */
    fun seen(t: ForumTopic) {
        _news.value = if (t.unread > 0 && !t.muted) _news.value.map { if (it.id == t.id) t.copy(reason = it.reason) else it } else _news.value.filter { it.id != t.id }
    }

    /** Fetch the boards and news again. Null when it worked, else what went wrong. */
    suspend fun refresh(api: Api): String? = try {
        set(api.forumBoards(), api.forumNews())
        null
    } catch (e: Exception) {
        e.message ?: tr("Couldn't reach the server")
    }

    /** The choices for a board's notifications, with what each means. */
    val notifyLevels = listOf(
        Triple("all", tr("Everything"), tr("Every new topic and every reply")),
        Triple("topics", tr("New topics and my topics"), tr("New topics, and replies where I wrote or follow")),
        Triple("mine", tr("Only my topics"), tr("Replies where I wrote or follow")),
        Triple("off", tr("Nothing"), tr("Only when someone writes @me")),
    )

    // ---------- What has been shown as a notification ----------

    private fun sp(context: Context) = context.getSharedPreferences("tudu-forum", Context.MODE_PRIVATE)

    /** Topics with replies newer than the last notification about them. */
    fun fresh(context: Context, news: List<ForumTopic>): List<ForumTopic> {
        val sp = sp(context)
        return news.filter { t -> val last = t.last; last != null && !last.mine && last.post_id > sp.getLong("n${t.id}", 0) }
    }

    fun markNotified(context: Context, t: ForumTopic) {
        t.last?.let { sp(context).edit().putLong("n${t.id}", it.post_id).apply() }
    }
}

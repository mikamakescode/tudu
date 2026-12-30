package io.github.mikamakescode.tudu.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import io.github.mikamakescode.tudu.tr

/** Chat rooms for everyone on the server. See backend/app/chat_routes.py. */
@Serializable
data class ChatPerson(val id: Long, val username: String)

/** An emoji people put on a chat message or a post: an ordinary one, or "my:<id>" for a painted one. */
@Serializable
data class Reaction(val emoji: String, val people: List<String> = emptyList(), val mine: Boolean = false)

@Serializable
data class ChatMessage(
    val id: Long,
    val room_id: Long,
    val user_id: Long? = null,
    val author: String = "",
    val body: String = "",
    val created_at: String = "",
    val edited_at: String? = null,
    val deleted: Boolean = false,
    val mine: Boolean = false,
    val reactions: List<Reaction> = emptyList(),
)

@Serializable
data class ChatRoom(
    val id: Long,
    val name: String,
    val icon: String = "",
    val everyone: Boolean = false,
    val is_default: Boolean = false,
    val created_by: Long? = null,
    val last_at: String = "",
    val members: List<ChatPerson> = emptyList(),
    val unread: Int = 0,
    val last_read_id: Long = 0,
    val last_message: ChatMessage? = null,
    val muted: Boolean = false,
    /** Some unread messages @mention you (these come through when muted). */
    val mentioned: Boolean = false,
    val can_manage: Boolean = false,
) {
    val shownIcon: String get() = icon.ifEmpty { if (everyone) "💬" else "👥" }

    /** "sofie: See you then", or who's in it when nothing has been said yet. */
    val preview: String
        get() {
            val m = last_message ?: return if (everyone) tr("Everyone here") else members.joinToString(", ") { it.username }
            val text = if (m.deleted) tr("Message deleted") else m.body.replace(Regex("\\s+"), " ")
            return "${if (m.mine) tr("You") else m.author}: $text"
        }
}

/** The room list, kept in memory and asked for again every so often. */
object Chat {
    private val _rooms = MutableStateFlow<List<ChatRoom>>(emptyList())
    val rooms: StateFlow<List<ChatRoom>> = _rooms

    /** A room to open, e.g. from a tapped notification (0 = the room list). */
    val requested = MutableStateFlow<Long?>(null)

    /** The last messages seen in each room, so a room opens at once (and offline). */
    val cache = mutableMapOf<Long, List<ChatMessage>>()

    val unread: Int get() = _rooms.value.sumOf { if (it.muted && !it.mentioned) 0 else it.unread }

    fun set(list: List<ChatRoom>) {
        _rooms.value = list
    }

    fun put(r: ChatRoom) {
        _rooms.value = if (_rooms.value.any { it.id == r.id }) _rooms.value.map { if (it.id == r.id) r else it } else _rooms.value + r
    }

    fun remove(id: Long) {
        _rooms.value = _rooms.value.filter { it.id != id }
    }

    /** Fetch the rooms again. Null when it worked, else what went wrong. */
    suspend fun refresh(api: Api): String? = try {
        set(api.chatRooms())
        null
    } catch (e: Exception) {
        e.message ?: tr("Couldn't reach the server")
    }

    // ---------- What has been shown as a notification ----------

    private fun sp(context: Context) = context.getSharedPreferences("tudu-chat", Context.MODE_PRIVATE)

    /** Rooms with messages newer than the last notification about them (muted rooms only for an @mention). */
    fun news(context: Context, rooms: List<ChatRoom>): List<ChatRoom> {
        val sp = sp(context)
        return rooms.filter { r ->
            val last = r.last_message
            (!r.muted || r.mentioned) && r.unread > 0 && last != null && !last.mine && last.id > sp.getLong("n${r.id}", 0)
        }
    }

    fun markNotified(context: Context, room: ChatRoom) {
        room.last_message?.let { sp(context).edit().putLong("n${room.id}", it.id).apply() }
    }
}

/** "13:05" today, "Yesterday", or "Dec 18", in the phone's time zone. */
object ChatTime {
    private fun local(utc: String): java.time.ZonedDateTime? =
        runCatching { java.time.Instant.parse(utc).atZone(java.time.ZoneId.systemDefault()) }.getOrNull()

    fun day(utc: String): java.time.LocalDate? = local(utc)?.toLocalDate()

    fun clock(utc: String): String = local(utc)?.toLocalTime()?.let { Dates.time(it.toString().take(5)) } ?: ""

    fun stamp(utc: String): String {
        val d = day(utc) ?: return ""
        val today = Dates.today()
        return when (d) {
            today -> clock(utc)
            today.minusDays(1) -> tr("Yesterday")
            else -> Dates.monthDay(d)
        }
    }

    fun dayLabel(d: java.time.LocalDate): String {
        val today = Dates.today()
        return when (d) {
            today -> tr("Today")
            today.minusDays(1) -> tr("Yesterday")
            else -> Dates.dayTitle(d) + ", " + Dates.monthDay(d)
        }
    }
}

package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.pigeonIcon
import io.github.mikamakescode.tudu.data.Chat
import io.github.mikamakescode.tudu.data.ChatMessage
import io.github.mikamakescode.tudu.data.ChatPerson
import io.github.mikamakescode.tudu.data.ChatRoom
import io.github.mikamakescode.tudu.data.ChatTime
import io.github.mikamakescode.tudu.data.Forum
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.time.Instant
import io.github.mikamakescode.tudu.tr

/** Opens the chat (the room list) from any page's top buttons. */
val LocalOpenChat = staticCompositionLocalOf<(() -> Unit)?> { null }

/** The pigeon next to Settings, with the number of unread messages. */
@Composable
fun ChatButton() {
    val open = LocalOpenChat.current ?: return
    val hidden by io.github.mikamakescode.tudu.Tudu.prefs.hiddenTabs.collectAsState()
    if ("chat" in hidden) return
    val paper = LocalPaper.current
    val rooms by Chat.rooms.collectAsState()
    val news by Forum.news.collectAsState()
    // Unread chat messages, and topics you take part in with new replies.
    val unread = rooms.sumOf { if (it.muted) 0 else it.unread } + news.size
    val width = if (paper.bigTabs) 36.dp else 30.dp
    IconButton(onClick = open, modifier = (if (paper.bigTabs) Modifier.size(48.dp) else Modifier).semantics { contentDescription = if (unread > 0) tr("Pigeon Post, {chatUnread} unread", "chatUnread" to unread) else tr("Pigeon Post") }) {
        BadgedBox(badge = { if (unread > 0) Badge(containerColor = paper.pen, contentColor = paper.onPen) { Text("$unread") } }) {
            Image(
                painterResource(pigeonIcon(paper)), null,
                Modifier.padding(horizontal = 5.dp, vertical = 3.75.dp).size(width = width, height = width * 13 / 12),
            )
        }
    }
}

/** The room list or one room ([roomId]); or the boards side: the board list, one board, or one topic. */
@Composable
fun ChatScreen(roomId: Long?, onOpen: (Long?) -> Unit, onClose: () -> Unit) {
    var boards by rememberSaveable { mutableStateOf(false) }
    var boardId by rememberSaveable { mutableStateOf<Long?>(null) }
    var topicId by rememberSaveable { mutableStateOf<Long?>(null) }
    val asked by Forum.requested.collectAsState()
    LaunchedEffect(asked) {
        asked?.let { (b, t) ->
            boards = true; boardId = b.takeIf { it > 0 }; topicId = t.takeIf { it > 0 }; onOpen(null)
            Forum.requested.value = null
        }
    }
    BackHandler(enabled = roomId == null && boards && (boardId != null || topicId != null)) {
        if (topicId != null) topicId = null else boardId = null
    }
    when {
        roomId != null -> ChatRoomView(roomId, onBack = { onOpen(null) })
        !boards -> ChatList(onOpen = { onOpen(it) }, onClose = onClose, onBoards = { boards = true })
        topicId != null -> TopicView(topicId!!, onBack = { topicId = null })
        boardId != null -> BoardView(boardId!!, onBack = { boardId = null }, onOpen = { topicId = it })
        else -> BoardList(onRooms = { boards = false }, onOpen = { boardId = it }, onClose = onClose)
    }
}

@Composable
private fun ChatList(onOpen: (Long) -> Unit, onClose: () -> Unit, onBoards: () -> Unit) {
    val paper = LocalPaper.current
    val rooms by Chat.rooms.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(rooms.isNotEmpty()) }
    var adding by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            error = Chat.refresh(Tudu.api)
            loaded = true
            delay(15_000)
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().dottedPaper(paper),
        contentPadding = PaddingValues(start = 18.dp, end = 10.dp, top = 8.dp, bottom = 40.dp),
    ) {
        item("top") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = onClose)
                Spacer(Modifier.width(16.dp))
                Highlighted(tr("Pigeon Post"))
            }
        }
        item("head") {
            Text(tr("Chat rooms: quick talk, with everyone or just the people you invite."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        }
        item("sides") { ChatSides(boards = false) { if (it) onBoards() } }
        item("new") {
            Row(Modifier.padding(vertical = 6.dp)) { PaperButton(tr("New room"), icon = Icons.Outlined.Add) { adding = true } }
        }
        error?.let { e -> if (rooms.isEmpty()) item("err") { Text(e, style = Type.small, color = paper.danger) } }
        if (!loaded) item("loading") { Text(tr("Loading…"), style = Type.small, color = paper.muted) }
        items(rooms, key = { "r" + it.id }) { r -> RoomRow(r) { onOpen(r.id) } }
    }
    if (adding) RoomDialog(null, onDismiss = { adding = false }, onSaved = { adding = false; onOpen(it.id) })
}

@Composable
private fun RoomRow(r: ChatRoom, onClick: () -> Unit) {
    val paper = LocalPaper.current
    val bold = r.unread > 0 && !r.muted
    Row(
        Modifier.fillMaxWidth().padding(end = 8.dp, top = 3.dp, bottom = 3.dp).clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiIcon(r.shownIcon, 28.sp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (r.everyone) "" else "🔒 ") + r.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                r.last_message?.let { Text(ChatTime.stamp(it.created_at), style = Type.small.copy(fontSize = 12.sp), color = paper.muted) }
            }
            Text(
                r.preview, style = Type.small.copy(fontWeight = if (bold) FontWeight.Medium else FontWeight.Normal),
                color = if (bold) paper.text else paper.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (r.muted) Text("🔕", fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
        else if (r.unread > 0) {
            Box(Modifier.padding(start = 8.dp).clip(CircleShape).background(paper.pen).padding(horizontal = 7.dp, vertical = 1.dp)) {
                Text("${r.unread}", color = paper.onPen, style = Type.label.copy(fontSize = 12.sp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatRoomView(roomId: Long, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    val rooms by Chat.rooms.collectAsState()
    val room = rooms.find { it.id == roomId }
    var messages by remember(roomId) { mutableStateOf(Chat.cache[roomId] ?: emptyList()) }
    var hasOlder by remember(roomId) { mutableStateOf(false) }
    var loaded by remember(roomId) { mutableStateOf(Chat.cache.containsKey(roomId)) }
    var error by remember(roomId) { mutableStateOf<String?>(null) }
    var text by remember(roomId) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var editRoom by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var acting by remember { mutableStateOf<ChatMessage?>(null) }
    var editing by remember { mutableStateOf<ChatMessage?>(null) }
    val list = rememberLazyListState((messages.size - 1).coerceAtLeast(0))
    val isAdmin = rooms.any { it.is_default && it.can_manage }

    // Whether you're at the newest message, and so want to see the next one too. Set it to go there.
    var follow by remember(roomId) { mutableStateOf(true) }

    // Follow along when anything changes height: new messages, reactions, the writing box, the keyboard.
    // Only scrolling up lets go. Told by message id, as the index moves when older messages load.
    // All following happens here: the list can't take two scrolls before it's first drawn.
    LaunchedEffect(roomId) {
        var seen = Long.MIN_VALUE to 0
        snapshotFlow {
            val first = list.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? Long
            Triple(first?.let { it to list.firstVisibleItemScrollOffset }, list.canScrollForward to follow, list.layoutInfo)
        }.collect { (now, state) ->
            if (now == null) return@collect
            val (more, following) = state
            val up = now.first < seen.first || (now.first == seen.first && now.second < seen.second)
            seen = now
            if (!more) follow = true
            else if (up) follow = false
            else if (following) try {
                list.scrollToItem(list.layoutInfo.totalItemsCount - 1)
                // On to its end, when it's taller than the screen.
                list.scrollBy(100_000f)
            } catch (_: CancellationException) {
                // A finger took over the list; stop only if the room was closed.
                currentCoroutineContext().ensureActive()
            }
        }
    }

    fun merge(more: List<ChatMessage>) {
        if (more.isEmpty()) return
        val byId = LinkedHashMap<Long, ChatMessage>()
        (messages + more).forEach { byId[it.id] = it }
        messages = byId.values.sortedBy { it.id }
        Chat.cache[roomId] = messages.takeLast(200)
    }

    suspend fun markRead() {
        val last = messages.lastOrNull()?.id ?: return
        val r = Chat.rooms.value.find { it.id == roomId }
        if (r != null && r.last_read_id >= last && r.unread == 0) return
        runCatching { Chat.put(Tudu.api.chatRead(roomId, lastReadId = last)) }
    }

    LaunchedEffect(roomId) {
        if (room == null) Chat.refresh(Tudu.api)
        var checkedAt = Instant.now().toString()
        try {
            val first = Tudu.api.chatMessages(roomId)
            messages = first
            Chat.cache[roomId] = first
            hasOlder = first.size >= 60
            loaded = true
            follow = true
            markRead()
        } catch (e: Exception) {
            error = e.message ?: tr("Couldn't reach the server")
            loaded = true
        }
        // New messages, and edits or deletes, every few seconds while the room is open.
        while (true) {
            delay(4_000)
            try {
                val since = checkedAt
                checkedAt = Instant.now().toString()
                val last = messages.lastOrNull()?.id
                val fresh = Tudu.api.chatMessages(roomId, after = last)
                val changed = Tudu.api.chatChanges(roomId, since)
                merge(changed)
                merge(fresh)
                error = null
                if (fresh.any { !it.mine }) markRead()
            } catch (_: Exception) {
                // Try again on the next round.
            }
        }
    }

    // Near the top: fetch older messages.
    LaunchedEffect(list.firstVisibleItemIndex, hasOlder) {
        if (hasOlder && loaded && list.firstVisibleItemIndex == 0 && messages.isNotEmpty()) {
            runCatching {
                val older = Tudu.api.chatMessages(roomId, before = messages.first().id)
                hasOlder = older.size >= 60
                val keep = list.firstVisibleItemIndex
                merge(older)
                list.scrollToItem(keep + older.size)
            }
        }
    }

    fun send() {
        val body = text.trim()
        if (body.isEmpty() || sending) return
        sending = true
        scope.launch {
            try {
                val m = Tudu.api.sendChat(roomId, body)
                merge(listOf(m))
                text = ""
                room?.let { Chat.put(it.copy(last_message = m, last_at = m.created_at, last_read_id = m.id)) }
                follow = true
            } catch (e: Exception) {
                error = e.message ?: tr("Couldn't send")
            } finally {
                sending = false
            }
        }
    }

    fun react(m: ChatMessage, emoji: String, on: Boolean) {
        scope.launch {
            try {
                merge(listOf(Tudu.api.reactChat(roomId, m.id, emoji, on)))
            } catch (e: Exception) {
                android.widget.Toast.makeText(context, e.message ?: tr("Couldn't reach the server"), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    // The page already keeps clear of the navigation bar; the keyboard pushes the box up the rest of the way.
    Column(Modifier.fillMaxSize().background(paper.bg).windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars))) {
        // Header
        Row(
            Modifier.fillMaxWidth().background(paper.surface).padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr("All rooms"), tint = paper.text) }
            EmojiIcon(room?.shownIcon ?: "💬", 26.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(room?.name ?: tr("Chat"), style = Type.heading.copy(fontSize = 20.sp, lineHeight = 24.sp), color = paper.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                room?.let { r ->
                    Text(
                        if (r.everyone) tr("Everyone · {members} people", "members" to r.members.size) else tr("🔒 Private") + " · " + r.members.joinToString(", ") { it.username },
                        style = Type.small.copy(fontSize = 13.sp), color = paper.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (room != null) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, tr("Room options"), tint = paper.text) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (room.muted) tr("🔔 Turn notifications on") else tr("🔕 Mute notifications")) },
                        onClick = { menu = false; scope.launch { runCatching { Chat.put(Tudu.api.chatRead(roomId, muted = !room.muted)) } } },
                    )
                    if (room.can_manage) DropdownMenuItem(text = { Text(tr("✏️ Name and who's invited")) }, onClick = { menu = false; editRoom = true })
                    if (!room.everyone) DropdownMenuItem(text = { Text(tr("🚪 Leave room")) }, onClick = {
                        menu = false
                        scope.launch {
                            try {
                                Tudu.api.leaveChatRoom(roomId); Chat.remove(roomId); onBack()
                            } catch (e: Exception) {
                                error = e.message
                            }
                        }
                    })
                    if (room.can_manage && !room.is_default) DropdownMenuItem(text = { Text(tr("🗑️ Delete room"), color = paper.danger) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(paper.border))

        // Messages
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().dottedPaper(paper),
            state = list,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (loaded && messages.isEmpty()) {
                item("empty") {
                    Text(error ?: tr("No messages yet. Say hello! 👋"), style = Type.body, color = if (error != null) paper.danger else paper.muted,
                        modifier = Modifier.fillMaxWidth().padding(top = 40.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            items(messages.size, key = { messages[it].id }) { i ->
                val m = messages[i]
                val prev = messages.getOrNull(i - 1)
                val day = ChatTime.day(m.created_at)
                val newDay = prev == null || ChatTime.day(prev.created_at) != day
                val cont = !newDay && prev != null && prev.user_id == m.user_id && prev.author == m.author && !prev.deleted
                Column(Modifier.fillMaxWidth()) {
                    if (newDay && day != null) {
                        Text(
                            ChatTime.dayLabel(day), style = Type.handSmall, color = paper.pen,
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                    Bubble(
                        m, cont,
                        onLongPress = if (!m.deleted) ({ acting = m }) else null,
                        onReact = { e, on -> react(m, e, on) },
                    )
                }
            }
        }

        // Composer
        Row(
            Modifier.fillMaxWidth().background(paper.surface).padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { picking = true }) { Text("☺", fontSize = 22.sp, color = paper.muted) }
            EmojiOutlinedField(
                text, { text = it.take(4000) },
                textStyle = Type.message,
                placeholder = { Text(tr("Message {name}", "name" to (room?.name ?: "")).trim(), style = Type.message) },
                maxLines = 5,
                shape = RoundedCornerShape(22.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = ::send, enabled = text.isNotBlank() && !sending) {
                Icon(Icons.AutoMirrored.Outlined.Send, tr("Send"), tint = if (text.isNotBlank()) paper.text else paper.muted)
            }
        }
    }

    if (picking) EmojiPicker("", tr("Emoji"), several = true, onPick = { e ->
        // Own painted emoji go in as the ordinary emoji they stand for, or ":name:".
        if (e.isNotEmpty()) text += MyEmoji.textFor(context, e)
    }, onDismiss = { picking = false })

    acting?.let { m ->
        ReactDialog(m.body, messages.find { it.id == m.id }?.reactions.orEmpty(), { e, on -> react(m, e, on) }, onDismiss = { acting = null }) {
            if (m.mine) TextButton(onClick = { acting = null; editing = m }) { Text(tr("Edit")) }
            if (m.mine || isAdmin) TextButton(onClick = {
                acting = null
                scope.launch { runCatching { merge(listOf(Tudu.api.deleteChat(roomId, m.id))) } }
            }) { Text(tr("Delete"), color = paper.danger) }
        }
    }
    editing?.let { m ->
        var t by remember(m.id) { mutableStateOf(m.body) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(tr("Edit message")) },
            text = { EmojiOutlinedField(t, { t = it.take(4000) }, textStyle = Type.message, maxLines = 8, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(enabled = t.isNotBlank(), onClick = {
                    editing = null
                    scope.launch { runCatching { merge(listOf(Tudu.api.editChat(roomId, m.id, t.trim()))) } }
                }) { Text(tr("Save")) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(tr("Cancel")) } },
        )
    }
    if (editRoom && room != null) RoomDialog(room, onDismiss = { editRoom = false }, onSaved = { editRoom = false })
    if (confirmDelete && room != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("Delete “{room}”?", "room" to room.name)) },
            text = { Text(tr("All its messages go too, for everyone in it.")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        try {
                            Tudu.api.deleteChatRoom(roomId); Chat.remove(roomId); onBack()
                        } catch (e: Exception) {
                            error = e.message
                        }
                    }
                }) { Text(tr("Delete"), color = paper.danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("Cancel")) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(m: ChatMessage, cont: Boolean, onLongPress: (() -> Unit)?, onReact: (String, Boolean) -> Unit) {
    val paper = LocalPaper.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val big = remember(m.body, m.deleted) { !m.deleted && MyEmoji.sizeOf(context, m.body) != MyEmoji.Size.Regular }
    val shape = if (m.mine) RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp) else RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp)
    Column(
        Modifier.fillMaxWidth().padding(top = if (cont) 2.dp else 8.dp),
        horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start,
    ) {
        if (!m.mine && !cont) Text(m.author, style = Type.label.copy(fontSize = 12.sp), color = paper.muted, modifier = Modifier.padding(start = 10.dp, bottom = 2.dp))
        val bg = when {
            big || m.deleted -> Color.Transparent
            m.mine -> paper.accent
            else -> paper.surface2
        }
        val fg = if (m.mine && !big && !m.deleted) paper.onAccent else paper.text
        Column(
            Modifier.widthIn(max = 300.dp).clip(shape).background(bg)
                .then(if (!m.mine && !big && !m.deleted) Modifier.border(BorderStroke(1.dp, paper.border), shape) else Modifier)
                .then(if (m.deleted) Modifier.border(BorderStroke(1.dp, paper.border), shape) else Modifier)
                .then(if (onLongPress != null) Modifier.combinedClickable(onClick = {}, onLongClick = onLongPress) else Modifier)
                .padding(horizontal = if (big) 2.dp else 12.dp, vertical = 7.dp),
        ) {
            if (m.deleted) Text(tr("Message deleted"), style = Type.message.copy(fontStyle = FontStyle.Italic), color = paper.muted)
            else MessageText(m.body, color = fg)
            Text(
                ChatTime.clock(m.created_at) + if (m.edited_at != null && !m.deleted) " · " + tr("edited") else "",
                style = Type.small.copy(fontSize = 11.sp, lineHeight = 13.sp), color = fg.copy(alpha = 0.65f),
                modifier = Modifier.align(Alignment.End),
            )
        }
        if (onLongPress != null) Reactions(m.reactions, onReact, onAdd = onLongPress, modifier = Modifier.widthIn(max = 300.dp).padding(top = 4.dp, bottom = 2.dp))
    }
}

/** Make a room, or change its name, icon and people. */
@Composable
private fun RoomDialog(room: ChatRoom?, onDismiss: () -> Unit, onSaved: (ChatRoom) -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(room?.name ?: "") }
    var icon by remember { mutableStateOf(room?.icon ?: "") }
    var everyone by remember { mutableStateOf(room?.everyone ?: false) }
    var members by remember { mutableStateOf(room?.members?.map { it.id }?.toSet() ?: emptySet()) }
    var people by remember { mutableStateOf<List<ChatPerson>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { runCatching { people = Tudu.api.chatPeople() }.onFailure { error = it.message } }

    if (picking) EmojiPicker(icon, tr("Room icon"), onPick = { icon = it; picking = false }, onDismiss = { picking = false })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (room == null) tr("New room") else tr("Change room")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.padding(end = 10.dp).size(52.dp).clip(RoundedCornerShape(12.dp)).background(paper.surface2).clickable { picking = true },
                        contentAlignment = Alignment.Center,
                    ) { EmojiIcon(icon.ifEmpty { "💬" }, 26.sp) }
                    EmojiOutlinedField(
                        name, { name = it.take(80) }, singleLine = true, label = { Text(tr("Room name")) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperButton(tr("Everyone"), selected = everyone) { everyone = true }
                    PaperButton(tr("🔒 Private"), selected = !everyone) { everyone = false }
                }
                if (everyone) {
                    Text(tr("Everyone with an account here, also people added later."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 10.dp))
                } else {
                    Column(Modifier.padding(top = 6.dp)) {
                        people.forEach { p ->
                            Row(
                                Modifier.fillMaxWidth().clickable { members = if (p.id in members) members - p.id else members + p.id },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(p.id in members, { on -> members = if (on) members + p.id else members - p.id })
                                Text(p.username, style = Type.body, color = paper.text)
                            }
                        }
                        Text(tr("Invite only: just these people can see this room. You're always in your own rooms."), style = Type.small, color = paper.muted)
                    }
                }
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val saved = if (room == null) Tudu.api.createChatRoom(name.trim(), icon, everyone, members.toList())
                        else Tudu.api.updateChatRoom(room.id, name.trim(), icon, everyone, members.toList())
                        Chat.put(saved)
                        onSaved(saved)
                    } catch (e: Exception) {
                        error = e.message ?: tr("Couldn't reach the server")
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (room == null) tr("Create room") else tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

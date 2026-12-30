package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Chat
import io.github.mikamakescode.tudu.data.ChatTime
import io.github.mikamakescode.tudu.data.Forum
import io.github.mikamakescode.tudu.data.ForumBoard
import io.github.mikamakescode.tudu.data.ForumPost
import io.github.mikamakescode.tudu.data.ForumTopic
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import io.github.mikamakescode.tudu.tr

/** "Chat rooms | Boards": the two sides of Chat, each with its own unread count. */
@Composable
fun ChatSides(boards: Boolean, onPick: (Boolean) -> Unit) {
    val paper = LocalPaper.current
    val rooms by Chat.rooms.collectAsState()
    val news by Forum.news.collectAsState()
    val roomsUnread = rooms.sumOf { if (it.muted && !it.mentioned) 0 else it.unread }
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp, end = 8.dp).clip(RoundedCornerShape(8.dp))
            .border(BorderStroke(1.dp, paper.borderStrong), RoundedCornerShape(8.dp)),
    ) {
        listOf(false to (tr("Chat rooms") to roomsUnread), true to (tr("Boards") to news.size)).forEach { (side, label) ->
            val on = side == boards
            Row(
                Modifier.weight(1f).background(if (on) paper.accent else Color.Transparent).clickable { onPick(side) }.padding(vertical = 9.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label.first, style = Type.label, color = if (on) paper.onAccent else paper.muted)
                if (label.second > 0) {
                    Box(Modifier.padding(start = 6.dp).clip(CircleShape).background(paper.pen).padding(horizontal = 6.dp)) {
                        Text("${label.second}", color = paper.onPen, style = Type.label.copy(fontSize = 11.sp, lineHeight = 15.sp))
                    }
                }
            }
        }
    }
}


private fun stamp(utc: String): String {
    val d = ChatTime.day(utc) ?: return ""
    return if (d == io.github.mikamakescode.tudu.data.Dates.today()) ChatTime.clock(utc) else ChatTime.stamp(utc)
}

private fun sortTopics(list: List<ForumTopic>) =
    list.sortedWith(compareByDescending<ForumTopic> { it.pinned }.thenByDescending { it.last_at }.thenByDescending { it.id })

// ---------- The board list ----------

@Composable
fun BoardList(onRooms: () -> Unit, onOpen: (Long) -> Unit, onClose: () -> Unit) {
    val paper = LocalPaper.current
    val boards by Forum.boards.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(boards.isNotEmpty()) }
    var adding by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            error = Forum.refresh(Tudu.api)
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
            Text(tr("Message boards: topics with replies, for longer talks."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        }
        item("sides") { ChatSides(boards = true) { if (!it) onRooms() } }
        item("new") {
            Row(Modifier.padding(vertical = 6.dp)) { PaperButton(tr("New board"), icon = Icons.Outlined.Add) { adding = true } }
        }
        error?.let { e -> if (boards.isEmpty()) item("err") { Text(e, style = Type.small, color = paper.danger) } }
        if (!loaded) item("loading") { Text(tr("Loading…"), style = Type.small, color = paper.muted) }
        items(boards, key = { "b" + it.id }) { b -> BoardRow(b) { onOpen(b.id) } }
    }
    if (adding) BoardDialog(null, onDismiss = { adding = false }, onSaved = { adding = false; onOpen(it.id) })
}

@Composable
private fun BoardRow(b: ForumBoard, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Row(
        Modifier.fillMaxWidth().padding(end = 8.dp, top = 3.dp, bottom = 3.dp).clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiIcon(b.shownIcon, 28.sp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text((if (b.everyone) "" else "🔒 ") + b.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (b.description.isNotBlank()) {
                Text(b.description, style = Type.small, color = paper.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                listOfNotNull(
                    if (b.topics == 1) tr("1 topic") else tr("{n} topics", "n" to b.topics), if (b.posts == 1) tr("1 post") else tr("{n} posts", "n" to b.posts),
                    b.last?.let { stamp(it.created_at) }).joinToString(" · "),
                style = Type.small.copy(fontSize = 12.sp), color = paper.muted,
            )
        }
        if (b.unread_topics > 0) Count("${b.unread_topics}")
    }
}

@Composable
private fun Count(text: String) {
    val paper = LocalPaper.current
    Box(Modifier.padding(start = 8.dp).clip(CircleShape).background(paper.pen).padding(horizontal = 7.dp, vertical = 1.dp)) {
        Text(text, color = paper.onPen, style = Type.label.copy(fontSize = 12.sp))
    }
}

// ---------- One board: its topics ----------

@Composable
fun BoardView(boardId: Long, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    val boards by Forum.boards.collectAsState()
    val board = boards.find { it.id == boardId }
    var topics by remember(boardId) { mutableStateOf(Forum.topicCache[boardId] ?: emptyList()) }
    var loaded by remember(boardId) { mutableStateOf(Forum.topicCache.containsKey(boardId)) }
    var error by remember(boardId) { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }

    LaunchedEffect(boardId) {
        if (board == null) Forum.refresh(Tudu.api)
        while (true) {
            try {
                topics = Tudu.api.forumTopics(boardId)
                Forum.topicCache[boardId] = topics
                error = null
            } catch (e: Exception) {
                error = e.message ?: tr("Couldn't reach the server")
            }
            loaded = true
            delay(15_000)
        }
    }

    Column(Modifier.fillMaxSize().background(paper.bg)) {
        Row(
            Modifier.fillMaxWidth().background(paper.surface).padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr("All boards"), tint = paper.text) }
            EmojiIcon(board?.shownIcon ?: "📋", 26.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                val bell = when (board?.notify) { "off" -> " 🔕"; "all" -> " 🔔"; else -> "" }
                Text((board?.name ?: tr("Board")) + bell, style = Type.heading.copy(fontSize = 20.sp, lineHeight = 24.sp), color = paper.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                board?.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = Type.small.copy(fontSize = 13.sp), color = paper.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                board?.takeIf { !it.everyone }?.let { b ->
                    Text(tr("🔒 Private") + " · " + b.members.joinToString(", ") { it.username }, style = Type.small.copy(fontSize = 13.sp), color = paper.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (board != null) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, tr("Board options"), tint = paper.text) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(tr("✔️ Mark all as read")) }, onClick = {
                        menu = false
                        scope.launch {
                            runCatching {
                                Forum.putBoard(Tudu.api.boardRead(boardId))
                                topics = topics.map { it.copy(unread = 0) }
                                topics.forEach { Forum.seen(it) }
                            }
                        }
                    })
                    HorizontalDivider()
                    Text(tr("NOTIFY ME ABOUT"), style = Type.small.copy(fontSize = 11.sp), color = paper.muted, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 2.dp))
                    for ((level, label, hint) in Forum.notifyLevels) {
                        val on = board.notify == level
                        DropdownMenuItem(
                            leadingIcon = { Text(if (on) "✓" else "", color = paper.accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(14.dp)) },
                            text = {
                                Column {
                                    Text(label, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                                    Text(hint, style = Type.small.copy(fontSize = 12.sp), color = paper.muted)
                                }
                            },
                            onClick = {
                                menu = false
                                scope.launch {
                                    runCatching {
                                        Forum.putBoard(Tudu.api.setBoardNotify(boardId, level))
                                        Forum.refresh(Tudu.api)
                                    }
                                }
                            },
                        )
                    }
                    if (board.can_manage) {
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text(tr("✏️ Name, description and who's invited")) }, onClick = { menu = false; editing = true })
                        if (!board.is_default) DropdownMenuItem(text = { Text(tr("🗑️ Delete board"), color = paper.danger) }, onClick = { menu = false; confirmDelete = true })
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(paper.border))
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().dottedPaper(paper),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 40.dp),
        ) {
            item("new") { Row(Modifier.padding(bottom = 8.dp)) { PaperButton(tr("New topic"), icon = Icons.Outlined.Add) { writing = true } } }
            if (loaded && topics.isEmpty()) {
                item("empty") {
                    Text(error ?: tr("No topics yet. Start the first one! ✍️"), style = Type.body, color = if (error != null) paper.danger else paper.muted,
                        modifier = Modifier.fillMaxWidth().padding(top = 40.dp), textAlign = TextAlign.Center)
                }
            }
            if (!loaded) item("loading") { Text(tr("Loading…"), style = Type.small, color = paper.muted) }
            items(topics, key = { "t" + it.id }) { t -> TopicRow(t) { onOpen(t.id) } }
        }
    }

    if (writing && board != null) TopicDialog(board, onDismiss = { writing = false }, onSaved = { t ->
        writing = false
        topics = sortTopics(topics + t)
        scope.launch { Forum.refresh(Tudu.api) }
        onOpen(t.id)
    })
    if (editing && board != null) BoardDialog(board, onDismiss = { editing = false }, onSaved = { editing = false })
    if (confirmDelete && board != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("Delete “{board}”?", "board" to board.name)) },
            text = { Text(tr("All its topics and posts go too, for everyone.")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        try {
                            Tudu.api.deleteBoard(boardId); Forum.removeBoard(boardId); onBack()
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

@Composable
private fun TopicRow(t: ForumTopic, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val flags = (if (t.pinned) "📌 " else "") + (if (t.locked) "🔒 " else "") +
                    (if (t.following) "🔔 " else if (t.muted) "🔇 " else "")
                EmojiText(
                    flags + t.title,
                    style = Type.body.copy(fontWeight = if (t.unread > 0) FontWeight.Bold else FontWeight.Medium),
                    color = paper.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (t.excerpt.isNotBlank()) {
                    EmojiText(t.excerpt, style = Type.small, color = paper.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val last = t.last?.takeIf { t.replies > 0 }?.let { " · " + if (it.mine) tr("last reply from you {created_at}", "created_at" to stamp(it.created_at)) else tr("last reply by {author} {created_at}", "author" to it.author, "created_at" to stamp(it.created_at)) } ?: ""
                Text(
                    "${if (t.mine) tr("You") else t.author} · ${stamp(t.created_at)}$last",
                    style = Type.small.copy(fontSize = 12.sp), color = paper.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Column(Modifier.padding(start = 10.dp).widthIn(min = 44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${t.replies}", style = Type.body.copy(fontWeight = FontWeight.Bold), color = paper.text)
                Text(if (t.replies == 1) tr("reply") else tr("replies"), style = Type.small.copy(fontSize = 11.sp, lineHeight = 13.sp), color = paper.muted)
            }
            if (t.unread > 0) Count(tr("{unread} new", "unread" to t.unread))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(paper.border))
    }
}

// ---------- One topic: posts and a reply box ----------

@Composable
fun TopicView(topicId: Long, onBack: () -> Unit) {
    val context = LocalContext.current
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    val boards by Forum.boards.collectAsState()
    var topic by remember(topicId) {
        mutableStateOf(Forum.topicCache.values.flatten().find { it.id == topicId } ?: Forum.news.value.find { it.id == topicId })
    }
    val board = boards.find { it.id == topic?.board_id }
    var posts by remember(topicId) { mutableStateOf(Forum.postCache[topicId] ?: emptyList()) }
    var loaded by remember(topicId) { mutableStateOf(Forum.postCache.containsKey(topicId)) }
    var error by remember(topicId) { mutableStateOf<String?>(null) }
    var firstUnread by remember(topicId) { mutableStateOf<Long?>(null) }
    var text by remember(topicId) { mutableStateOf("") }
    var replyTo by remember(topicId) { mutableStateOf<ForumPost?>(null) }
    var sending by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ForumPost?>(null) }
    var reacting by remember { mutableStateOf<ForumPost?>(null) }
    val list = rememberLazyListState()

    fun merge(more: List<ForumPost>) {
        if (more.isEmpty()) return
        val byId = LinkedHashMap<Long, ForumPost>()
        (posts + more).forEach { byId[it.id] = it }
        posts = byId.values.sortedBy { it.id }
        Forum.postCache[topicId] = posts
    }

    fun put(t: ForumTopic) {
        topic = t
        Forum.seen(t)
        Forum.topicCache[t.board_id]?.let { l -> Forum.topicCache[t.board_id] = l.map { if (it.id == t.id) t else it } }
    }

    suspend fun markRead() {
        val last = posts.lastOrNull()?.id ?: return
        val t = topic
        if (t != null && t.last_read_id >= last && t.unread == 0) return
        runCatching { put(Tudu.api.topicRead(topicId, lastReadId = last)) }
    }

    LaunchedEffect(topicId) {
        var checkedAt = Instant.now().toString()
        try {
            val t = Tudu.api.forumTopic(topicId)
            val all = mutableListOf<ForumPost>()
            for (round in 0 until 25) {
                val page = Tudu.api.forumPosts(topicId, after = all.lastOrNull()?.id)
                all += page
                if (page.size < 100) break
            }
            posts = all.distinctBy { it.id }
            Forum.postCache[topicId] = posts
            topic = t
            loaded = true
            // Open where you left off: at the first post you haven't read.
            val first = posts.indexOfFirst { it.id > t.last_read_id && !it.mine }
            if (first > 0) {
                firstUnread = posts[first].id
                list.scrollToItem(first)
            }
            markRead()
        } catch (e: Exception) {
            error = e.message ?: tr("Couldn't reach the server")
            loaded = true
        }
        while (true) {
            delay(6_000)
            try {
                val since = checkedAt
                checkedAt = Instant.now().toString()
                val fresh = Tudu.api.forumPosts(topicId, after = posts.lastOrNull()?.id)
                merge(Tudu.api.forumChanges(topicId, since))
                merge(fresh)
                error = null
                if (fresh.any { !it.mine }) markRead()
            } catch (_: Exception) {
                // Try again on the next round.
            }
        }
    }

    fun react(p: ForumPost, emoji: String, on: Boolean) {
        scope.launch {
            try {
                merge(listOf(Tudu.api.reactPost(topicId, p.id, emoji, on)))
            } catch (e: Exception) {
                android.widget.Toast.makeText(context, e.message ?: tr("Couldn't reach the server"), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    val canReply = topic != null && (!topic!!.locked || topic!!.can_moderate)

    fun send() {
        val body = text.trim()
        if (body.isEmpty() || sending) return
        sending = true
        scope.launch {
            try {
                val p = Tudu.api.createPost(topicId, body, replyTo?.id)
                merge(listOf(p))
                text = ""
                replyTo = null
                topic?.let { put(it.copy(replies = it.replies + 1, last_read_id = p.id, unread = 0)) }
                list.animateScrollToItem(posts.size - 1)
            } catch (e: Exception) {
                error = e.message ?: tr("Couldn't send")
            } finally {
                sending = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(paper.bg).windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars))) {
        Row(
            Modifier.fillMaxWidth().background(paper.surface).padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr("Back to the board"), tint = paper.text) }
            Column(Modifier.weight(1f)) {
                board?.let { Text(it.name, style = Type.small.copy(fontSize = 12.sp, lineHeight = 14.sp), color = paper.muted, maxLines = 1) }
                val flags = (if (topic?.pinned == true) "📌 " else "") + (if (topic?.locked == true) "🔒 " else "")
                EmojiText(
                    flags + (topic?.title ?: ""), style = Type.heading.copy(fontSize = 19.sp, lineHeight = 23.sp), color = paper.text,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            topic?.let { t ->
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, tr("Topic options"), tint = paper.text) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (!t.muted && !t.mine) DropdownMenuItem(
                            text = { Text(if (t.following) tr("🔕 Stop following") else tr("🔔 Follow (tell me about every reply)")) },
                            onClick = { menu = false; scope.launch { runCatching { put(Tudu.api.topicRead(topicId, following = !t.following)) } } },
                        )
                        DropdownMenuItem(
                            text = { Text(if (t.muted) tr("🔔 Unmute replies") else tr("🔇 Mute replies (only @mentions come through)")) },
                            onClick = { menu = false; scope.launch { runCatching { put(Tudu.api.topicRead(topicId, muted = !t.muted)) } } },
                        )
                        if (t.can_edit) DropdownMenuItem(text = { Text(tr("✏️ Rename topic")) }, onClick = { menu = false; renaming = true })
                        if (t.can_moderate) {
                            DropdownMenuItem(text = { Text(if (t.pinned) tr("📌 Unpin") else tr("📌 Pin to the top")) }, onClick = {
                                menu = false; scope.launch { runCatching { put(Tudu.api.updateTopic(topicId, pinned = !t.pinned)) } }
                            })
                            DropdownMenuItem(text = { Text(if (t.locked) tr("🔓 Open for replies") else tr("🔒 Lock (no new replies)")) }, onClick = {
                                menu = false; scope.launch { runCatching { put(Tudu.api.updateTopic(topicId, locked = !t.locked)) } }
                            })
                        }
                        if (t.can_moderate || (t.mine && t.replies == 0)) {
                            DropdownMenuItem(text = { Text(tr("🗑️ Delete topic"), color = paper.danger) }, onClick = { menu = false; confirmDelete = true })
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(paper.border))

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().dottedPaper(paper),
            state = list,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (loaded && posts.isEmpty()) {
                item("empty") {
                    Text(error ?: tr("This topic is gone."), style = Type.body, color = paper.muted,
                        modifier = Modifier.fillMaxWidth().padding(top = 40.dp), textAlign = TextAlign.Center)
                }
            }
            items(posts.size, key = { posts[it].id }) { i ->
                val p = posts[i]
                Column {
                    if (p.id == firstUnread) {
                        Text(tr("New since you were here"), style = Type.handSmall.copy(fontSize = 17.sp), color = paper.pen,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp), textAlign = TextAlign.Center)
                    }
                    PostCard(
                        p, first = i == 0,
                        onReact = { e, on -> react(p, e, on) },
                        onAddReaction = { reacting = p },
                        onReply = if (canReply) ({ replyTo = p }) else null,
                        onEdit = if (p.mine) ({ editing = p }) else null,
                        onDelete = if (i > 0 && (p.mine || topic?.can_moderate == true)) ({
                            scope.launch { runCatching { merge(listOf(Tudu.api.deletePost(topicId, p.id))) } }
                        }) else null,
                        onQuote = { id -> posts.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let { scope.launch { list.animateScrollToItem(it) } } },
                    )
                }
            }
        }

        if (canReply) {
            Column(Modifier.fillMaxWidth().background(paper.surface).padding(horizontal = 6.dp, vertical = 6.dp)) {
                replyTo?.let { r ->
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Replying to {author}: {text}", "author" to r.author, "text" to r.body.replace(Regex("\\s+"), " ")), style = Type.small, color = paper.muted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        IconButton(onClick = { replyTo = null }) { Icon(Icons.Outlined.Close, tr("Don't quote"), tint = paper.muted) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { picking = true }) { Text("☺", fontSize = 22.sp, color = paper.muted) }
                    EmojiOutlinedField(
                        text, { text = it.take(10000) },
                        textStyle = Type.message,
                        placeholder = { Text(tr("Write a reply (@name tells someone)"), style = Type.message) },
                        minLines = 2, maxLines = 7,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = ::send, enabled = text.isNotBlank() && !sending) {
                        Icon(Icons.AutoMirrored.Outlined.Send, tr("Reply"), tint = if (text.isNotBlank()) paper.text else paper.muted)
                    }
                }
            }
        } else if (topic?.locked == true) {
            Text(tr("🔒 This topic is locked, so there are no new replies."), style = Type.small, color = paper.muted,
                modifier = Modifier.fillMaxWidth().background(paper.surface).padding(16.dp))
        }
    }

    if (picking) EmojiPicker("", tr("Emoji"), onPick = { e ->
        picking = false
        if (e.isNotEmpty()) text += MyEmoji.textFor(context, e)
    }, onDismiss = { picking = false })

    reacting?.let { p ->
        ReactDialog(p.body, posts.find { it.id == p.id }?.reactions.orEmpty(), { e, on -> react(p, e, on) }, onDismiss = { reacting = null })
    }
    editing?.let { p ->
        var t by remember(p.id) { mutableStateOf(p.body) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(tr("Edit post")) },
            text = { EmojiOutlinedField(t, { t = it.take(10000) }, textStyle = Type.message, minLines = 4, maxLines = 12, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(enabled = t.isNotBlank(), onClick = {
                    editing = null
                    scope.launch { runCatching { merge(listOf(Tudu.api.editPost(topicId, p.id, t.trim()))) } }
                }) { Text(tr("Save")) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(tr("Cancel")) } },
        )
    }
    if (renaming) topic?.let { tp ->
        var t by remember { mutableStateOf(tp.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(tr("Rename topic")) },
            text = { EmojiOutlinedField(t, { t = it.take(160) }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(enabled = t.isNotBlank(), onClick = {
                    renaming = false
                    scope.launch { runCatching { put(Tudu.api.updateTopic(topicId, title = t.trim())) } }
                }) { Text(tr("Save")) }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(tr("Cancel")) } },
        )
    }
    if (confirmDelete) topic?.let { tp ->
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("Delete “{tp}”?", "tp" to tp.title)) },
            text = { Text(tr("The whole topic goes, with all its replies.")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        try {
                            Tudu.api.deleteTopic(topicId)
                            Forum.seen(tp.copy(unread = 0))
                            Forum.topicCache[tp.board_id]?.let { l -> Forum.topicCache[tp.board_id] = l.filter { it.id != topicId } }
                            onBack()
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

@Composable
private fun PostCard(
    p: ForumPost,
    first: Boolean,
    onReact: (String, Boolean) -> Unit,
    onAddReaction: () -> Unit,
    onReply: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onQuote: (Long) -> Unit,
) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(paper.surface)
            .border(BorderStroke(1.dp, if (first) paper.borderStrong else paper.border), shape),
    ) {
        // The first post (what the topic is about) has a highlighter stripe.
        Row(Modifier.height(IntrinsicSize.Min)) {
            if (first) Box(Modifier.width(4.dp).fillMaxHeight().background(paper.hl))
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(28.dp).clip(CircleShape).background(if (p.mine) paper.accent else paper.surface2)
                            .border(BorderStroke(1.dp, if (p.mine) paper.accent else paper.border), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(p.author.trim().take(1).uppercase().ifEmpty { "?" }, style = Type.label.copy(fontSize = 13.sp), color = if (p.mine) paper.onAccent else paper.text)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(p.author, style = Type.label, color = paper.text)
                    if (first) Text(" " + tr(" started the topic"), style = Type.small.copy(fontSize = 12.sp), color = paper.muted)
                    Spacer(Modifier.weight(1f))
                    Text(
                        stamp(p.created_at) + if (p.edited_at != null && !p.deleted) " · " + tr("edited") else "",
                        style = Type.small.copy(fontSize = 12.sp), color = paper.muted,
                    )
                }
                p.reply_to?.let { q ->
                    Row(
                        Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(paper.surface2)
                            .clickable { onQuote(q.id) },
                    ) {
                        Box(Modifier.width(3.dp).height(34.dp).background(paper.borderStrong))
                        Text(
                            if (q.deleted) tr("{author}: post deleted", "author" to q.author) else "${q.author}: ${q.body.replace(Regex("\\s+"), " ")}",
                            style = Type.small.copy(fontSize = 13.sp), color = paper.muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
                if (p.deleted) Text(tr("Post deleted"), style = Type.message.copy(fontStyle = FontStyle.Italic), color = paper.muted, modifier = Modifier.padding(vertical = 6.dp))
                else MessageText(p.body, color = paper.text, modifier = Modifier.padding(vertical = 6.dp))
                if (!p.deleted) {
                    Reactions(p.reactions, onReact, onAdd = onAddReaction)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onAddReaction) { Text(tr("☺\uFE0E React"), style = Type.small, color = paper.muted) }
                        onReply?.let { TextButton(onClick = it) { Text(tr("↩ Reply"), style = Type.small, color = paper.muted) } }
                        onEdit?.let { TextButton(onClick = it) { Text(tr("Edit"), style = Type.small, color = paper.muted) } }
                        onDelete?.let { TextButton(onClick = it) { Text(tr("Delete"), style = Type.small, color = paper.muted) } }
                    }
                }
            }
        }
    }
}

// ---------- Dialogs ----------

/** Make a board, or change its name, icon and description. */
@Composable
private fun BoardDialog(board: ForumBoard?, onDismiss: () -> Unit, onSaved: (ForumBoard) -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(board?.name ?: "") }
    var icon by remember { mutableStateOf(board?.icon ?: "") }
    var description by remember { mutableStateOf(board?.description ?: "") }
    var everyone by remember { mutableStateOf(board?.everyone ?: true) }
    var members by remember { mutableStateOf(board?.members?.map { it.id }?.toSet() ?: emptySet()) }
    var people by remember { mutableStateOf<List<io.github.mikamakescode.tudu.data.ChatPerson>>(emptyList()) }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { runCatching { people = Tudu.api.chatPeople() } }

    if (picking) EmojiPicker(icon, tr("Board icon"), onPick = { icon = it; picking = false }, onDismiss = { picking = false })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (board == null) tr("New board") else tr("Change board")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.padding(end = 10.dp).size(52.dp).clip(RoundedCornerShape(12.dp)).background(paper.surface2).clickable { picking = true },
                        contentAlignment = Alignment.Center,
                    ) { EmojiIcon(icon.ifEmpty { "📋" }, 26.sp) }
                    EmojiOutlinedField(
                        name, { name = it.take(80) }, singleLine = true, label = { Text(tr("Board name")) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                }
                EmojiOutlinedField(
                    description, { description = it.take(300) }, label = { Text(tr("What is it for? (optional)")) }, maxLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
                if (board?.is_default != true) {
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperButton(tr("Everyone"), selected = everyone) { everyone = true }
                        PaperButton(tr("🔒 Private"), selected = !everyone) { everyone = false }
                    }
                }
                if (everyone) {
                    Text(
                        tr("Everyone on this TUDU can read and write here. You (and admins) can pin, lock and remove topics."),
                        style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 10.dp),
                    )
                } else {
                    Column(Modifier.padding(top = 6.dp)) {
                        people.forEach { p ->
                            Row(
                                Modifier.fillMaxWidth().clickable { members = if (p.id in members) members - p.id else members + p.id },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.compose.material3.Checkbox(p.id in members, { on -> members = if (on) members + p.id else members - p.id })
                                Text(p.username, style = Type.body, color = paper.text)
                            }
                        }
                        Text(tr("Invite only: just these people can see this board. You're always in your own boards."), style = Type.small, color = paper.muted)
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
                        val saved = if (board == null) Tudu.api.createBoard(name.trim(), icon, description.trim(), everyone, members.toList())
                        else Tudu.api.updateBoard(board.id, name.trim(), icon, description.trim(), everyone, members.toList())
                        Forum.putBoard(saved)
                        onSaved(saved)
                    } catch (e: Exception) {
                        error = e.message ?: tr("Couldn't reach the server")
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (board == null) tr("Create board") else tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

/** Start a topic: a title and the first post. */
@Composable
private fun TopicDialog(board: ForumBoard, onDismiss: () -> Unit, onSaved: (ForumTopic) -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("New topic in {name}", "name" to board.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                EmojiOutlinedField(
                    title, { title = it.take(160) }, singleLine = true, label = { Text(tr("Title")) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth(),
                )
                EmojiOutlinedField(
                    body, { body = it.take(10000) }, textStyle = Type.message, label = { Text(tr("First post")) }, minLines = 5, maxLines = 12,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && body.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        onSaved(Tudu.api.createTopic(board.id, title.trim(), body.trim()))
                    } catch (e: Exception) {
                        error = e.message ?: tr("Couldn't reach the server")
                    } finally {
                        busy = false
                    }
                }
            }) { Text(tr("Post topic")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.People
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.BULLET_LINE
import io.github.mikamakescode.tudu.data.CHECK_LINE
import io.github.mikamakescode.tudu.data.ChatPerson
import io.github.mikamakescode.tudu.data.HEADING_LINE
import io.github.mikamakescode.tudu.data.NUMBER_LINE
import io.github.mikamakescode.tudu.data.Note
import io.github.mikamakescode.tudu.data.NoteChange
import io.github.mikamakescode.tudu.data.NoteShare
import io.github.mikamakescode.tudu.data.Notes
import io.github.mikamakescode.tudu.data.QUOTE_LINE
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.noteSnippet
import io.github.mikamakescode.tudu.data.plainLine
import io.github.mikamakescode.tudu.data.tagsOf
import io.github.mikamakescode.tudu.data.toggleCheck
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LINE_H = 28.sp

/** The Notes tab: the list, or the open note. */
@Composable
fun NotesScreen(data: Snapshot, status: SyncStatus, actions: Actions, open: String?, onOpen: (String?) -> Unit, onSettings: () -> Unit) {
    // Fetched quietly when the tab opens; the list on the phone shows straight away.
    LaunchedEffect(Unit) { runCatching { Notes.sync(Tudu.api) } }
    if (open != null) NoteScreen(open, data, status, actions, onBack = { onOpen(null) }, onOpen = onOpen, onSettings = onSettings)
    else NoteList(data, status, onOpen, onSettings)
}

fun ago(iso: String): String {
    val t = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    val s = Duration.between(t, Instant.now()).seconds
    return when {
        s < 60 -> "just now"
        s < 3600 -> "${s / 60} min ago"
        s < 86400 -> "${s / 3600} h ago"
        else -> t.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteList(data: Snapshot, status: SyncStatus, onOpen: (String?) -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val list by Notes.list.collectAsState()
    val unsent by Notes.unsent.collectAsState()
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    var tag by rememberSaveable { mutableStateOf("") }
    val notebooks = list.filter { it.mine && it.notebook.isNotBlank() }.map { it.notebook }.distinct().sorted()
    val words = search.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val shown = list
        .filter {
            when {
                filter == "pinned" -> it.pinned
                filter == "shared" -> !it.mine || it.shares.isNotEmpty()
                filter.startsWith("nb:") -> it.mine && it.notebook == filter.removePrefix("nb:")
                else -> true
            }
        }
        .filter { tag.isEmpty() || tag in tagsOf(it.body) }
        .filter { n -> words.all { w -> (n.title + "\n" + n.body).lowercase().contains(w) } }
        .sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updated_at })

    fun newNote() {
        val n = Notes.create(notebook = filter.removePrefix("nb:").takeIf { filter.startsWith("nb:") } ?: "")
        onOpen(n.uid)
    }

    Page(status, data.outbox.size) {
        item("top") { TopButtons(left = { PaperButton("+ New note") { newNote() } }, onSettings = onSettings) }
        item("head") { Column(Modifier.padding(top = 18.dp, bottom = 12.dp)) { Highlighted("Notes") } }
        item("search") {
            OutlinedTextField(
                value = search, onValueChange = { search = it }, singleLine = true,
                placeholder = { Text("Search notes", style = Type.body) },
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
            )
        }
        item("chips") {
            FlowRow(Modifier.padding(top = 10.dp, bottom = 4.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("All", filter == "all") { filter = "all" }
                Chip("📌 Pinned", filter == "pinned") { filter = "pinned" }
                Chip("👥 Shared", filter == "shared") { filter = "shared" }
                notebooks.forEach { nb -> Chip("📓 $nb", filter == "nb:$nb") { filter = "nb:$nb" } }
            }
            if (tag.isNotEmpty()) {
                Text("Tagged #$tag  ·  show all", style = Type.small, color = paper.pen, modifier = Modifier.clickable { tag = "" }.padding(vertical = 8.dp))
            } else {
                val tags = list.flatMap { tagsOf(it.body) }.distinct().sorted().take(12)
                if (tags.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { t ->
                        Text("#$t", style = Type.small, color = paper.muted, modifier = Modifier.clip(CircleShape).background(paper.surface2).clickable { tag = t }.padding(horizontal = 9.dp, vertical = 3.dp))
                    }
                }
            }
        }
        if (shown.isEmpty()) {
            item("empty") {
                Column(Modifier.padding(vertical = 20.dp)) {
                    if (words.isNotEmpty() || tag.isNotEmpty() || filter != "all") Text("Nothing here.", style = Type.small, color = paper.muted)
                    else {
                        Text("A fresh stack of paper.", style = Type.hand, color = paper.pen)
                        Spacer(Modifier.size(6.dp))
                        Text("Notes are private to you. Share one when you want others to read along or write with you.", style = Type.small, color = paper.muted)
                    }
                }
            }
        }
        shown.forEach { n ->
            item("n" + n.uid) { NoteCard(n, n.uid in unsent) { onOpen(n.uid) } }
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(50)
    Text(
        text, style = Type.small.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal), color = paper.text,
        modifier = Modifier.clip(shape).background(if (selected) paper.hlSoft else Color.Transparent)
            .border(1.dp, if (selected) paper.text else paper.borderStrong, shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun NoteCard(n: Note, waiting: Boolean, onClick: () -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().padding(end = 8.dp, top = 4.dp, bottom = 4.dp).clip(shape).background(paper.surface)
            .border(BorderStroke(1.dp, paper.border), shape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NoteMark(n.icon, 18.sp)
            Spacer(Modifier.width(8.dp))
            Text(n.title.ifBlank { "Untitled" }, style = Type.label.copy(fontSize = Type.body.fontSize), color = paper.text, maxLines = 1, modifier = Modifier.weight(1f))
            if (n.pinned) Text("📌", fontSize = 12.sp)
        }
        val snip = noteSnippet(n.body)
        Text(snip.ifEmpty { "Empty note" }, style = Type.small, color = paper.muted, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
        val meta = buildList {
            add(ago(n.updated_at))
            if (!n.mine) add("from ${n.owner}" + if (!n.can_edit) " · read only" else "")
            else if (n.shares.isNotEmpty()) add("👥 ${n.shares.size}")
            if (n.mine && n.notebook.isNotBlank()) add(n.notebook)
            if (waiting) add("not sent yet")
        }
        Text(meta.joinToString(" · "), style = Type.small.copy(fontSize = 12.sp), color = if (waiting) paper.pen else paper.muted, modifier = Modifier.padding(top = 2.dp))
    }
}

/** The note's emoji, or a tiny ruled page. */
@Composable
private fun NoteMark(icon: String, size: androidx.compose.ui.unit.TextUnit) {
    val paper = LocalPaper.current
    if (icon.isNotEmpty()) EmojiIcon(icon, size)
    else Box(
        Modifier.size(width = (size.value * 0.8f).dp, height = size.value.dp).border(1.5.dp, paper.muted, RoundedCornerShape(2.dp))
            .drawBehind {
                val step = this.size.height / 5
                for (i in 1..3) drawLine(paper.muted.copy(alpha = 0.7f), Offset(3.dp.toPx(), step * (i + 0.5f)), Offset(this.size.width - 3.dp.toPx(), step * (i + 0.5f)), 1.dp.toPx())
            },
    )
}

// ---------- The open note ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteScreen(uid: String, data: Snapshot, status: SyncStatus, actions: Actions, onBack: () -> Unit, onOpen: (String?) -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list by Notes.list.collectAsState()
    val unsent by Notes.unsent.collectAsState()
    val mergedNote by Notes.merged.collectAsState()
    val note = list.find { it.uid == uid }
    if (note == null) {
        Page(status, data.outbox.size) {
            item("top") { TopButtons(left = { PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to notes", onClick = onBack) }, onSettings = onSettings) }
            item("gone") { Text("This note is gone, or no longer shared with you.", style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 20.dp)) }
        }
        return
    }
    val canEdit = note.can_edit && !note.trashed
    var editing by rememberSaveable(uid) { mutableStateOf(canEdit && note.body.isBlank()) }
    var field by remember(uid) { mutableStateOf(TextFieldValue(note.body)) }
    var title by remember(uid) { mutableStateOf(note.title) }
    var menu by remember { mutableStateOf(false) }
    var pickingIcon by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var filing by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val titleFocus = remember { FocusRequester() }

    // Others' writing arriving: put it in the box, keeping the cursor where it was.
    LaunchedEffect(note.body) {
        if (note.body != field.text) {
            val old = field.text
            var same = 0
            while (same < old.length && same < note.body.length && old[same] == note.body[same]) same++
            val shift = note.body.length - old.length
            fun move(i: Int) = (if (i > same) i + shift else i).coerceIn(0, note.body.length)
            field = TextFieldValue(note.body, TextRange(move(field.selection.start), move(field.selection.end)))
        }
    }
    LaunchedEffect(note.title) { if (note.title != title && uid !in unsent) title = note.title }
    // Send a moment after the last key; check for others' writing every few seconds.
    LaunchedEffect(note.body, note.title, note.icon, note.pinned, note.notebook) {
        if (uid in Notes.unsent.value) {
            delay(1200)
            runCatching { Notes.flush(Tudu.api) }
        }
    }
    LaunchedEffect(uid) {
        while (true) {
            delay(5000)
            runCatching { Notes.refreshOne(Tudu.api, uid) }
        }
    }
    LaunchedEffect(editing) { if (editing) { delay(80); runCatching { if (note.title.isBlank()) titleFocus.requestFocus() else focus.requestFocus() } } }

    fun setBody(v: TextFieldValue) {
        val next = continueList(field, v)
        field = next
        if (next.text != note.body) Notes.edit(uid, NoteChange(uid, body = next.text))
    }

    fun makeTask(line: Int) {
        val title0 = plainLine(note.body.split("\n").getOrElse(line) { "" })
        if (title0.isBlank()) return
        actions.add(io.github.mikamakescode.tudu.ui.fields(
            "title" to title0,
            "project_id" to note.project_id,
            "notes" to "From the note “${note.title.ifBlank { "Untitled" }}”",
        ))
        android.widget.Toast.makeText(context, if (note.project_id != null) "Added to the project" else "Added to the Inbox", android.widget.Toast.LENGTH_SHORT).show()
    }

    fun openLink(t: String) {
        val found = Notes.findByTitle(t)
        onOpen((found ?: Notes.create(title = t, notebook = note.notebook)).uid)
    }

    fun startAt(line: Int) {
        if (!canEdit) return
        val lines = note.body.split("\n")
        var at = 0
        for (i in 0 until line.coerceAtMost(lines.size)) at += lines[i].length + 1
        at = (at + (lines.getOrNull(line)?.length ?: 0)).coerceAtMost(note.body.length)
        field = TextFieldValue(note.body, TextRange(at))
        editing = true
    }

    Page(status, data.outbox.size) {
        item("top") {
            TopButtons(left = {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to notes", onClick = onBack)
                if (canEdit) PaperButton(if (editing) "Done" else "Write", icon = if (editing) Icons.Outlined.Check else Icons.Outlined.Edit, selected = editing) { editing = !editing }
                if (note.mine) PaperButton(icon = Icons.Outlined.People, contentDescription = if (note.shares.isEmpty()) "Share" else "Shared with ${note.shares.size}") { sharing = true }
                Box {
                    PaperButton(icon = Icons.Outlined.MoreVert, contentDescription = "More") { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (note.mine) {
                            DropdownMenuItem(text = { Text(if (note.pinned) "Unpin" else "📌 Pin to the top") }, onClick = { menu = false; Notes.edit(uid, NoteChange(uid, pinned = !note.pinned)) })
                            DropdownMenuItem(text = { Text("📓 Notebook and project") }, onClick = { menu = false; filing = true })
                            DropdownMenuItem(text = { Text("Emoji") }, onClick = { menu = false; pickingIcon = true })
                        }
                        DropdownMenuItem(
                            text = { Text(if (note.mine) "🗑 Move to the trash" else "Take off my list", color = paper.danger) },
                            onClick = {
                                menu = false
                                scope.launch {
                                    runCatching { Notes.remove(Tudu.api, uid) }
                                    onBack()
                                }
                            },
                        )
                    }
                }
            }, onSettings = onSettings)
        }
        item("status") {
            val waiting = uid in unsent
            Text(
                if (waiting) "Kept on this phone, sent in the background" else "Saved",
                style = Type.small, color = if (waiting) paper.pen else paper.muted, modifier = Modifier.padding(top = 6.dp),
            )
        }
        item("sheet") {
            val shape = RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 12.dp, bottomEnd = 12.dp)
            Column(
                Modifier.fillMaxWidth().padding(end = 8.dp, top = 8.dp).clip(shape).background(paper.surface)
                    .border(BorderStroke(1.dp, paper.border), shape)
                    .drawBehind {
                        val x = 20.dp.toPx()
                        drawLine(paper.pen.copy(alpha = 0.45f), Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                    }
                    .padding(start = 32.dp, end = 14.dp, top = 14.dp, bottom = 10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).clickable(enabled = note.mine) { pickingIcon = true }
                            .semantics { contentDescription = "Note emoji" },
                        contentAlignment = Alignment.Center,
                    ) { NoteMark(note.icon, 26.sp) }
                    Spacer(Modifier.width(8.dp))
                    if (canEdit) BasicTextField(
                        value = title,
                        onValueChange = { title = it; Notes.edit(uid, NoteChange(uid, title = it)) },
                        textStyle = Type.heading.copy(color = paper.titleInk, fontSize = 26.sp, lineHeight = 30.sp),
                        cursorBrush = SolidColor(paper.text),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.weight(1f).focusRequester(titleFocus),
                        decorationBox = { inner ->
                            Box {
                                if (title.isEmpty()) Text("Untitled", style = Type.heading.copy(fontSize = 26.sp), color = paper.muted.copy(alpha = 0.6f))
                                inner()
                            }
                        },
                    ) else Text(note.title.ifBlank { "Untitled" }, style = Type.heading.copy(fontSize = 26.sp, lineHeight = 30.sp), color = paper.titleInk, modifier = Modifier.weight(1f))
                }
                FlowRow(Modifier.padding(top = 6.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!note.mine) MetaChip("Shared by ${note.owner} · ${if (note.can_edit) "you can write" else "read only"}")
                    if (note.mine && note.notebook.isNotBlank()) MetaChip("📓 ${note.notebook}") { filing = true }
                    data.projects.find { it.id == note.project_id }?.let { p -> MetaChip((p.icon.ifEmpty { "●" }) + " " + p.name) }
                    if (note.mine && note.shares.isNotEmpty()) MetaChip("👥 " + note.shares.joinToString(", ") { it.username + if (it.can_edit) "" else " (reads)" }) { sharing = true }
                    Text(
                        "Edited ${ago(note.updated_at)}" + if (note.updated_by.isNotEmpty() && note.updated_by != note.owner) " by ${note.updated_by}" else "",
                        style = Type.small.copy(fontSize = 12.sp), color = paper.muted, modifier = Modifier.padding(vertical = 3.dp),
                    )
                }
                mergedNote?.let { m ->
                    Text(
                        "$m  OK", style = Type.small, color = paper.text,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(8.dp)).background(paper.hlSoft)
                            .clickable { Notes.merged.value = null }.padding(10.dp),
                    )
                }
                if (editing && canEdit) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Tool("H") { setBody(linePrefix(field, "## ")) }
                        Tool("B", bold = true) { setBody(wrap(field, "**")) }
                        Tool("•") { setBody(linePrefix(field, "- ")) }
                        Tool("☐") { setBody(linePrefix(field, "- [ ] ")) }
                        Tool("❝") { setBody(linePrefix(field, "> ")) }
                        Tool("[[ ]]") { setBody(wrap(field, "[[", "]]")) }
                        Tool("+ task") { makeTask(field.text.take(field.selection.start).count { it == '\n' }) }
                    }
                    val hl = highlighter(paper)
                    BasicTextField(
                        value = field,
                        onValueChange = { setBody(it) },
                        textStyle = Type.body.copy(color = paper.text, fontSize = 17.sp, lineHeight = LINE_H),
                        cursorBrush = SolidColor(paper.text),
                        visualTransformation = hl,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp).focusRequester(focus).drawBehind {
                            val step = LINE_H.toPx()
                            var y = step
                            while (y <= size.height) {
                                drawLine(paper.rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                                y += step
                            }
                        },
                        decorationBox = { inner ->
                            Box {
                                if (field.text.isEmpty()) Text(
                                    "Start writing. - [ ] makes a checklist, ## a heading, [[Name]] links another note, #word a tag.",
                                    style = Type.body.copy(fontSize = 16.sp, lineHeight = LINE_H), color = paper.muted.copy(alpha = 0.7f),
                                )
                                inner()
                            }
                        },
                    )
                } else {
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 200.dp).clickable(enabled = canEdit) { startAt(note.body.split("\n").size - 1) },
                    ) {
                        if (note.body.isBlank()) Text(if (canEdit) "Tap here to start writing…" else "Nothing written yet.", style = Type.body.copy(fontStyle = FontStyle.Italic), color = paper.muted)
                        else Reading(note.body, canEdit,
                            onTick = { line -> Notes.edit(uid, NoteChange(uid, body = toggleCheck(note.body, line))) },
                            onTask = ::makeTask,
                            onLine = ::startAt,
                            onWiki = ::openLink,
                        )
                    }
                }
                if (canEdit && note.body.isBlank()) {
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TEMPLATES.forEach { (label, body) ->
                            Chip(label, false) {
                                Notes.edit(uid, NoteChange(uid, body = body, title = if (label.contains("Shopping") && note.title.isBlank()) "Shopping list" else null))
                                field = TextFieldValue(body, TextRange(body.length))
                                if (label.contains("Shopping") && note.title.isBlank()) title = "Shopping list"
                                editing = true
                            }
                        }
                    }
                }
                val words = note.body.split(Regex("\\s+")).count { it.isNotEmpty() }
                Text(if (words > 0) "$words word${if (words == 1) "" else "s"}" else "", style = Type.small.copy(fontSize = 12.sp), color = paper.muted,
                    modifier = Modifier.align(Alignment.End).padding(top = 8.dp))
            }
        }
        val back = Notes.backlinks(note)
        if (back.isNotEmpty()) {
            item("back-head") { SectionHead("Linked from") }
            back.forEach { b -> item("b" + b.uid) { NoteCard(b, false) { onOpen(b.uid) } } }
        }
    }

    if (pickingIcon) EmojiPicker(note.icon, "Note emoji", onPick = { Notes.edit(uid, NoteChange(uid, icon = it)); pickingIcon = false }, onDismiss = { pickingIcon = false })
    if (sharing) ShareDialog(note) { sharing = false }
    if (filing) FilingDialog(note, data) { filing = false }
}

private val TEMPLATES = listOf(
    "☑ Checklist" to "- [ ] ",
    "🗓 Meeting" to "## Who\n\n## Notes\n\n## To do\n- [ ] ",
    "💡 Idea" to "## The idea\n\n## Why\n\n## Next steps\n- [ ] ",
    "🛒 Shopping" to "- [ ] ",
)

@Composable
private fun MetaChip(text: String, onClick: (() -> Unit)? = null) {
    val paper = LocalPaper.current
    Text(
        text, style = Type.small.copy(fontSize = 13.sp), color = paper.text, maxLines = 1,
        modifier = Modifier.clip(CircleShape).background(paper.surface2)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

@Composable
private fun Tool(text: String, bold: Boolean = false, onClick: () -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.heightIn(min = 40.dp).clip(shape).border(1.dp, paper.border, shape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.body.copy(fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal), color = paper.text) }
}

// ---------- Reading: the note laid out like a page ----------

private sealed interface Block {
    val line: Int
    data class Heading(override val line: Int, val level: Int, val text: String) : Block
    data class Check(override val line: Int, val depth: Int, val done: Boolean, val text: String) : Block
    data class Bullet(override val line: Int, val depth: Int, val mark: String, val text: String) : Block
    data class Quote(override val line: Int, val text: String) : Block
    data class Code(override val line: Int, val text: String) : Block
    data class Para(override val line: Int, val text: String) : Block
    data class Rule(override val line: Int) : Block
}

private fun blocks(text: String): List<Block> {
    val lines = text.split("\n")
    val out = mutableListOf<Block>()
    var i = 0
    while (i < lines.size) {
        val l = lines[i]
        when {
            l.isBlank() -> i++
            l.startsWith("```") -> {
                val start = i
                val code = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].startsWith("```")) code += lines[i++]
                i++
                out += Block.Code(start, code.joinToString("\n"))
            }
            HEADING_LINE.matches(l) -> HEADING_LINE.find(l)!!.let { out += Block.Heading(i, it.groupValues[1].length, it.groupValues[2]); i++ }
            Regex("^(-{3,}|\\*{3,}|_{3,})\\s*$").matches(l) -> { out += Block.Rule(i); i++ }
            CHECK_LINE.matches(l) -> CHECK_LINE.find(l)!!.let { out += Block.Check(i, it.groupValues[1].length, it.groupValues[2] != " ", it.groupValues[3]); i++ }
            BULLET_LINE.matches(l) -> BULLET_LINE.find(l)!!.let { out += Block.Bullet(i, it.groupValues[1].length, "•", it.groupValues[2]); i++ }
            NUMBER_LINE.matches(l) -> NUMBER_LINE.find(l)!!.let { out += Block.Bullet(i, it.groupValues[1].length, it.groupValues[2] + ".", it.groupValues[3]); i++ }
            QUOTE_LINE.matches(l) -> {
                val start = i
                val q = mutableListOf<String>()
                while (i < lines.size && QUOTE_LINE.matches(lines[i])) q += QUOTE_LINE.find(lines[i++])!!.groupValues[1]
                out += Block.Quote(start, q.joinToString("\n"))
            }
            else -> {
                val start = i
                val p = mutableListOf<String>()
                while (i < lines.size && lines[i].isNotBlank() && !lines[i].startsWith("```") &&
                    listOf(HEADING_LINE, CHECK_LINE, BULLET_LINE, NUMBER_LINE, QUOTE_LINE).none { it.matches(lines[i]) }
                ) p += lines[i++]
                if (p.isEmpty()) p += lines[i++]
                out += Block.Para(start, p.joinToString("\n"))
            }
        }
    }
    return out
}

private val INLINE = Regex("`([^`\\n]+)`|\\[\\[([^\\]\\n]{1,300})\\]\\]|\\*\\*([^*\\n]+)\\*\\*|~~([^~\\n]+)~~|==([^=\\n]+)==|(?<![*\\w])\\*([^*\\n]+)\\*(?!\\w)|(https?://[^\\s)]+[^\\s).,!?;:'\"])|(?<=^|[\\s(])(#[\\p{L}\\p{N}_-]*\\p{L}[\\p{L}\\p{N}_-]*)")

private fun inline(text: String, paper: Paper, onWiki: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (m in INLINE.findAll(text)) {
        append(text.substring(at, m.range.first))
        val g = m.groupValues
        when {
            g[1].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = paper.surface2, fontSize = 15.sp)) { append(g[1]) }
            g[2].isNotEmpty() -> {
                val t = g[2].trim()
                pushLink(LinkAnnotation.Clickable("note:$t") { onWiki(t) })
                withStyle(SpanStyle(color = paper.pen, textDecoration = TextDecoration.Underline)) { append(t) }
                pop()
            }
            g[3].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(g[3]) }
            g[4].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = paper.muted)) { append(g[4]) }
            g[5].isNotEmpty() -> withStyle(SpanStyle(background = paper.hlSoft)) { append(g[5]) }
            g[6].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(g[6]) }
            g[7].isNotEmpty() -> {
                pushLink(LinkAnnotation.Url(g[7]))
                withStyle(SpanStyle(color = paper.pen, textDecoration = TextDecoration.Underline)) { append(g[7]) }
                pop()
            }
            g[8].isNotEmpty() -> withStyle(SpanStyle(color = paper.muted, background = paper.surface2)) { append(g[8]) }
        }
        at = m.range.last + 1
    }
    append(text.substring(at))
}

@Composable
private fun Reading(text: String, canEdit: Boolean, onTick: (Int) -> Unit, onTask: (Int) -> Unit, onLine: (Int) -> Unit, onWiki: (String) -> Unit) {
    val paper = LocalPaper.current
    val body = Type.body.copy(color = paper.text, fontSize = 17.sp, lineHeight = LINE_H)
    Column {
        blocks(text).forEach { b ->
            val tap = Modifier.fillMaxWidth().clickable(enabled = canEdit) { onLine(b.line) }
            when (b) {
                is Block.Heading -> Text(
                    inline(b.text, paper, onWiki),
                    style = Type.heading.copy(fontSize = if (b.level == 1) 23.sp else if (b.level == 2) 20.sp else 18.sp, lineHeight = 28.sp),
                    color = paper.titleInk, modifier = tap.padding(top = 12.dp, bottom = 2.dp),
                )
                is Block.Check -> Row(tap.padding(start = (b.depth / 2 * 18).dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)).clickable(enabled = canEdit) { onTick(b.line) }, contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(20.dp).border(2.dp, paper.text, RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center,
                        ) { if (b.done) Icon(Icons.Outlined.Check, if (b.done) "Done" else "Not done", tint = paper.pen, modifier = Modifier.size(18.dp)) }
                    }
                    Text(inline(b.text, paper, onWiki), style = body, color = if (b.done) paper.muted else paper.text, modifier = Modifier.weight(1f).padding(start = 4.dp))
                    if (canEdit && !b.done && b.text.isNotBlank()) Text(
                        "+ task", style = Type.small.copy(fontSize = 12.sp), color = paper.muted,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).border(1.dp, paper.border, RoundedCornerShape(6.dp))
                            .clickable { onTask(b.line) }.padding(horizontal = 8.dp, vertical = 4.dp)
                            .semantics { contentDescription = "Add to your tasks" },
                    )
                }
                is Block.Bullet -> Row(tap.padding(start = (8 + b.depth / 2 * 18).dp, top = 1.dp, bottom = 1.dp)) {
                    Text(b.mark, style = body, color = paper.pen, modifier = Modifier.width(22.dp))
                    Text(inline(b.text, paper, onWiki), style = body, modifier = Modifier.weight(1f))
                }
                is Block.Quote -> Row(tap.padding(vertical = 4.dp)) {
                    Box(Modifier.width(3.dp).heightIn(min = 24.dp).background(paper.borderStrong))
                    Text(inline(b.text, paper, onWiki), style = body.copy(fontStyle = FontStyle.Italic), color = paper.muted, modifier = Modifier.padding(start = 12.dp))
                }
                is Block.Code -> Text(
                    b.text, style = body.copy(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp),
                    modifier = tap.padding(vertical = 4.dp).clip(RoundedCornerShape(8.dp)).background(paper.surface2).padding(10.dp),
                )
                is Block.Rule -> Box(tap.padding(vertical = 12.dp).heightIn(min = 1.dp, max = 1.dp).background(paper.borderStrong))
                is Block.Para -> Text(inline(b.text, paper, onWiki), style = body, modifier = tap.padding(vertical = 4.dp))
            }
        }
    }
}

// ---------- Writing helpers ----------

/** Colours the Markdown as it is typed: marks faded, headings and bold picked out. Offsets stay the same. */
private fun highlighter(paper: Paper) = VisualTransformation { t ->
    val s = t.text
    val out = buildAnnotatedString {
        append(s)
        var start = 0
        for (line in s.split("\n")) {
            val end = start + line.length
            val faded = SpanStyle(color = paper.muted.copy(alpha = 0.7f))
            HEADING_LINE.find(line)?.let {
                val m = it.groupValues[1].length + 1
                addStyle(faded, start, start + m)
                addStyle(SpanStyle(fontWeight = FontWeight.Bold, background = paper.hlSoft), start + m, end)
            } ?: CHECK_LINE.find(line)?.let {
                val markEnd = line.indexOf(']') + 1
                addStyle(faded, start, start + markEnd)
                if (it.groupValues[2] != " ") {
                    addStyle(SpanStyle(color = paper.pen, fontWeight = FontWeight.Bold), start + line.indexOf('[') + 1, start + line.indexOf(']'))
                    addStyle(SpanStyle(color = paper.muted, textDecoration = TextDecoration.LineThrough), (start + markEnd).coerceAtMost(end), end)
                }
            } ?: BULLET_LINE.find(line)?.let {
                addStyle(SpanStyle(color = paper.pen), start, start + it.groupValues[1].length + 1)
            } ?: NUMBER_LINE.find(line)?.let {
                addStyle(SpanStyle(color = paper.pen), start, start + it.groupValues[1].length + it.groupValues[2].length + 1)
            } ?: QUOTE_LINE.find(line)?.let {
                addStyle(faded, start, start + 1)
                addStyle(SpanStyle(color = paper.muted, fontStyle = FontStyle.Italic), start + 1, end)
            }
            Regex("\\*\\*([^*\\n]+)\\*\\*").findAll(line).forEach { m ->
                addStyle(faded, start + m.range.first, start + m.range.first + 2)
                addStyle(SpanStyle(fontWeight = FontWeight.Bold), start + m.range.first + 2, start + m.range.last - 1)
                addStyle(faded, start + m.range.last - 1, start + m.range.last + 1)
            }
            Regex("\\[\\[([^\\]\\n]+)\\]\\]").findAll(line).forEach { m ->
                addStyle(SpanStyle(color = paper.pen, textDecoration = TextDecoration.Underline), start + m.range.first, start + m.range.last + 1)
            }
            Regex("(?<=^|[\\s(])#[\\p{L}\\p{N}_-]*\\p{L}[\\p{L}\\p{N}_-]*").findAll(line).forEach { m ->
                addStyle(SpanStyle(color = paper.muted, background = paper.surface2), start + m.range.first, start + m.range.last + 1)
            }
            start = end + 1
        }
    }
    TransformedText(out, OffsetMapping.Identity)
}

private fun lineBounds(v: TextFieldValue): Pair<Int, Int> {
    val t = v.text
    val a = v.selection.start.coerceIn(0, t.length)
    val s = t.lastIndexOf('\n', (a - 1).coerceAtLeast(0)).let { if (a == 0) 0 else it + 1 }
    val e = t.indexOf('\n', a).let { if (it < 0) t.length else it }
    return s to e
}

/** Make the cursor's line a heading, list item, checklist item or quote (or plain again). */
private fun linePrefix(v: TextFieldValue, prefix: String): TextFieldValue {
    val (s, e) = lineBounds(v)
    val line = v.text.substring(s, e)
    val stripped = line.replaceFirst(Regex("^(#{1,3} |[-*+] \\[[ xX]\\] |[-*+] |\\d+[.)] |> )"), "")
    val next = if (line.startsWith(prefix)) stripped else prefix + stripped
    val text = v.text.substring(0, s) + next + v.text.substring(e)
    return TextFieldValue(text, TextRange(s + next.length))
}

private fun wrap(v: TextFieldValue, before: String, after: String = before): TextFieldValue {
    val a = v.selection.min
    val b = v.selection.max
    val sel = v.text.substring(a, b)
    val text = v.text.substring(0, a) + before + sel + after + v.text.substring(b)
    return TextFieldValue(text, if (sel.isEmpty()) TextRange(a + before.length) else TextRange(a + before.length, a + before.length + sel.length))
}

/** Enter at the end of a list item starts the next one; Enter on an empty item ends the list. */
private fun continueList(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
    val o = old.text
    val n = new.text
    val at = new.selection.start
    if (n.length != o.length + 1 || at < 1 || n[at - 1] != '\n' || !new.selection.collapsed) return new
    if (n.substring(0, at - 1) + n.substring(at) != o) return new
    val lineStart = n.lastIndexOf('\n', at - 2).let { if (at < 2) 0 else it + 1 }
    val line = n.substring(lineStart, at - 1)
    val m = Regex("^(\\s*)([-*+] \\[[ xX]\\] |[-*+] |(\\d+)([.)]) )(.*)$").find(line) ?: return new
    if (m.groupValues[5].isBlank()) {
        // An empty item: take its mark away instead of starting another.
        val text = n.substring(0, lineStart) + n.substring(at)
        return TextFieldValue(text, TextRange(lineStart))
    }
    val marker = if (m.groupValues[3].isNotEmpty()) "${m.groupValues[3].toInt() + 1}${m.groupValues[4]} " else m.groupValues[2].replace(Regex("\\[[xX]\\]"), "[ ]")
    val add = m.groupValues[1] + marker
    return TextFieldValue(n.substring(0, at) + add + n.substring(at), TextRange(at + add.length))
}

// ---------- Dialogs ----------

@Composable
private fun ShareDialog(note: Note, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var people by remember { mutableStateOf<List<ChatPerson>?>(null) }
    val access = remember { mutableStateMapOf<Long, String>().apply { note.shares.forEach { put(it.user_id, if (it.can_edit) "write" else "read") } } }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        people = runCatching { Tudu.api.chatPeople() }.getOrElse { error = "Couldn't reach the server"; emptyList() }
            .filter { it.id != note.owner_id && it.username != note.owner && it.username != Tudu.prefs.username }
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Share “${note.title.ifBlank { "Untitled" }}”") },
        text = {
            Column {
                Text("Notes are private until you share them. People who can write in it see each other's words within seconds.", style = Type.small, color = LocalPaper.current.muted)
                Spacer(Modifier.size(10.dp))
                error?.let { Text(it, style = Type.small, color = LocalPaper.current.danger) }
                when {
                    people == null -> Text("Loading…", style = Type.small)
                    people!!.isEmpty() && error == null -> Text("No one else has an account here yet.", style = Type.small)
                    else -> people!!.forEach { p ->
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(p.username, style = Type.label)
                            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Chip("Not shared", access[p.id] == null) { access.remove(p.id) }
                                Chip("Can read", access[p.id] == "read") { access[p.id] = "read" }
                                Chip("Can write", access[p.id] == "write") { access[p.id] = "write" }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    runCatching { Notes.share(Tudu.api, note.uid, access.map { (id, a) -> NoteShare(id, can_edit = a == "write") }) }
                        .onSuccess { onDone() }
                        .onFailure { error = it.message ?: "Couldn't save the sharing" }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilingDialog(note: Note, data: Snapshot, onDone: () -> Unit) {
    var notebook by remember { mutableStateOf(note.notebook) }
    var project by remember { mutableStateOf(note.project_id ?: 0L) }
    val notebooks = Notes.notebooks()
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Where it belongs") },
        text = {
            Column {
                OutlinedTextField(notebook, { notebook = it }, singleLine = true, label = { Text("Notebook") }, placeholder = { Text("None, or type a new one") })
                if (notebooks.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    notebooks.forEach { nb -> Chip(nb, notebook == nb) { notebook = nb } }
                }
                Text("Project", style = Type.label, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("No project", project == 0L) { project = 0L }
                    data.projects.filter { !it.archived && it.kind.isEmpty() }.forEach { p -> Chip(p.name, project == p.id) { project = p.id } }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { Notes.edit(note.uid, NoteChange(note.uid, notebook = notebook.trim(), project_id = project)); onDone() }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

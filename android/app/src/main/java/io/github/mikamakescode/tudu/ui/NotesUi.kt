package io.github.mikamakescode.tudu.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import io.github.mikamakescode.tudu.N_
import io.github.mikamakescode.tudu.dateFormat
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.text.style.TextAlign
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
import io.github.mikamakescode.tudu.data.HIDDEN_TEXT
import io.github.mikamakescode.tudu.data.Notes
import io.github.mikamakescode.tudu.data.QUOTE_LINE
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.noteSnippet
import io.github.mikamakescode.tudu.data.plainLine
import io.github.mikamakescode.tudu.data.tagsOf
import io.github.mikamakescode.tudu.data.ticksLast
import io.github.mikamakescode.tudu.data.toggleCheck
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import io.github.mikamakescode.tudu.data.PlantsRepo
import io.github.mikamakescode.tudu.data.DAILY_FOLDER
import io.github.mikamakescode.tudu.data.TEMPLATE_FOLDER
import io.github.mikamakescode.tudu.data.frontMatter
import io.github.mikamakescode.tudu.data.headingsOf
import io.github.mikamakescode.tudu.data.parseLink
import io.github.mikamakescode.tudu.data.mentions
import io.github.mikamakescode.tudu.data.linkMention
import io.github.mikamakescode.tudu.data.fillTemplate
import io.github.mikamakescode.tudu.data.aliasesOf
import io.github.mikamakescode.tudu.data.fuzzy
import io.github.mikamakescode.tudu.data.sectionOf
import io.github.mikamakescode.tudu.data.CALLOUT_HEAD
import io.github.mikamakescode.tudu.data.TABLE_ROW
import io.github.mikamakescode.tudu.data.TABLE_SEP
import io.github.mikamakescode.tudu.data.EMBED_LINE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.mikamakescode.tudu.tr

private val LINE_H = 28.sp

/** The Notes tab: the list, the open note, or the graph ("graph"); "daily" opens today's daily note. */
@Composable
fun NotesScreen(data: Snapshot, status: SyncStatus, actions: Actions, open: String?, onOpen: (String?) -> Unit, onSettings: () -> Unit) {
    // Fetched quietly when the tab opens; the list on the phone shows straight away.
    LaunchedEffect(Unit) { runCatching { Notes.sync(Tudu.api) } }
    when {
        open == "graph" -> GraphPage(status, data, onOpen, onSettings)
        open == "daily" -> LaunchedEffect(Unit) { onOpen(Notes.daily(java.time.LocalDate.now()).uid) }
        open != null -> NoteScreen(open, data, status, actions, onBack = { onOpen(null) }, onOpen = onOpen, onSettings = onSettings)
        else -> NoteList(data, status, onOpen, onSettings)
    }
}

@Composable
private fun GraphPage(status: SyncStatus, data: Snapshot, onOpen: (String?) -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    Column(Modifier.fillMaxSize().background(paper.bg).padding(start = 18.dp, end = 10.dp)) {
        TopButtons(left = { PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back to notes")) { onOpen(null) }; Highlighted(tr("Graph")) }, onSettings = onSettings)
        Text(tr("Every note, and the links between them. Tap a dot to open it."), style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 6.dp))
        NoteGraph(null, onOpen = { onOpen(it) }, modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = 90.dp))
    }
}

fun ago(iso: String): String {
    val t = runCatching { Instant.parse(iso) }.getOrNull() ?: return ""
    val s = Duration.between(t, Instant.now()).seconds
    return when {
        s < 60 -> tr("just now")
        s < 3600 -> tr("{n} min ago", "n" to s / 60)
        s < 86400 -> tr("{n} h ago", "n" to s / 3600)
        else -> t.atZone(ZoneId.systemDefault()).format(dateFormat(N_("d MMM##date")))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteList(data: Snapshot, status: SyncStatus, onOpen: (String?) -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    val list by Notes.list.collectAsState()
    val unsent by Notes.unsent.collectAsState()
    val savedFolders by Notes.folders.collectAsState()
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    var tag by rememberSaveable { mutableStateOf("") }
    var pane by rememberSaveable { mutableStateOf("recent") }
    var folder by rememberSaveable { mutableStateOf("") }
    var closed by rememberSaveable { mutableStateOf(setOf<String>()) }
    var switcher by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf<String?>(null) }
    val live = list.filter { !it.trashed }
    val folders = remember(list, savedFolders) { Notes.notebooks() }
    fun hasTag(n: Note, t: String) = tagsOf(n.body).any { it == t || it.startsWith("$t/") }
    val words = search.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val shown = live
        .filter {
            when (filter) {
                "pinned" -> it.pinned
                "shared" -> !it.mine || it.shares.isNotEmpty()
                else -> true
            }
        }
        .filter { tag.isEmpty() || hasTag(it, tag) }
        .filter { n ->
            words.all { w ->
                when {
                    w.startsWith("#") && w.length > 1 -> hasTag(n, w.drop(1))
                    w.startsWith("tag:") -> hasTag(n, w.removePrefix("tag:").removePrefix("#"))
                    w.startsWith("path:") -> n.notebook.lowercase().contains(w.removePrefix("path:"))
                    else -> (n.title + "\n" + aliasesOf(n.body).joinToString(" ") + "\n" + n.body).lowercase().contains(w)
                }
            }
        }
        .sortedWith(compareByDescending<Note> { it.pinned }.thenByDescending { it.updated_at })

    fun newNote(kind: String = "") {
        val n = Notes.create(notebook = if (pane == "folders") folder else "", kind = kind, body = if (kind == "canvas") "{\"nodes\":[],\"edges\":[]}" else "")
        onOpen(n.uid)
    }

    Page(status, data.outbox.size) {
        item("top") { TopButtons(left = { Highlighted(tr("Notes")) }, onSettings = onSettings) }
        item("ribbon") {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(tr("+ New note")) { newNote() }
                Chip(tr("🗓️ Today"), false) { onOpen(Notes.daily(java.time.LocalDate.now()).uid) }
                Chip(tr("🔎 Jump to"), false) { switcher = true }
                Chip(tr("🕸️ Graph"), false) { onOpen("graph") }
                Chip(tr("▦ Canvas"), false) { newNote("canvas") }
            }
        }
        item("search") {
            EmojiOutlinedField(
                value = search, onValueChange = { search = it; if (it.isNotEmpty()) pane = "recent" }, singleLine = true, suggest = false,
                placeholder = { Text(tr("Search notes (#tag, path:folder)"), style = Type.body) },
                modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
            )
        }
        item("panes") {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, end = 8.dp)) {
                listOf("recent" to tr("Recent"), "folders" to tr("Folders"), "tags" to tr("Tags")).forEach { (id, label) ->
                    Column(Modifier.weight(1f).clickable { pane = id }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, style = Type.label.copy(fontWeight = if (pane == id) FontWeight.SemiBold else FontWeight.Normal), color = if (pane == id) paper.text else paper.muted, modifier = Modifier.padding(vertical = 8.dp))
                        Box(Modifier.fillMaxWidth().height(2.dp).background(if (pane == id) paper.pen else paper.border))
                    }
                }
            }
        }
        when (pane) {
            "folders" -> {
                item("fhead") {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (folder.isNotEmpty()) tr("New notes go in {folder}", "folder" to folder) else tr("Tap a folder to open it"), style = Type.small, color = paper.muted, modifier = Modifier.weight(1f))
                        Chip("+ 📁", false) { newFolder = if (folder.isNotEmpty()) "$folder/" else "" }
                    }
                }
                fun visible(path: String): Boolean {
                    val parts = path.split("/")
                    return (1 until parts.size).none { parts.take(it).joinToString("/") in closed }
                }
                // Folders in order, each followed by its notes; then the notes not in a folder.
                folders.filter(::visible).forEach { f ->
                    val depth = f.count { it == '/' }
                    item("f:$f") {
                        Row(
                            Modifier.fillMaxWidth().padding(start = (depth * 16).dp, end = 8.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (folder == f) paper.hlSoft else Color.Transparent)
                                .clickable { closed = if (f in closed) closed - f else closed + f; folder = f }
                                .padding(vertical = 9.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(if (f in closed) "📁" else "📂", fontSize = 16.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(f.substringAfterLast('/'), style = Type.label, color = paper.text, modifier = Modifier.weight(1f))
                            val count = live.count { it.mine && (it.notebook == f || it.notebook.startsWith("$f/")) }
                            if (count > 0) Text("$count", style = Type.small, color = paper.muted)
                        }
                    }
                    if (f !in closed) live.filter { it.mine && it.notebook == f }.sortedBy { it.title.lowercase() }.forEach { n ->
                        item("fn:" + n.uid) { TreeNote(n, depth + 1) { onOpen(n.uid) } }
                    }
                }
                live.filter { !it.mine || it.notebook.isEmpty() }.sortedBy { it.title.lowercase() }.forEach { n ->
                    item("fn:" + n.uid) { TreeNote(n, 0) { onOpen(n.uid) } }
                }
            }
            "tags" -> {
                val counts = sortedMapOf<String, Int>()
                live.forEach { n ->
                    tagsOf(n.body).forEach { t ->
                        val parts = t.split("/")
                        for (i in 1..parts.size) parts.take(i).joinToString("/").let { counts[it] = (counts[it] ?: 0) + 1 }
                    }
                }
                if (counts.isEmpty()) item("notags") { Text(tr("No tags yet. Write #word in a note, or #home/garden for a tag inside a tag."), style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 16.dp)) }
                counts.forEach { (t, c) ->
                    item("t:$t") {
                        Row(
                            Modifier.fillMaxWidth().padding(start = (t.count { it == '/' } * 16).dp, end = 8.dp).clip(RoundedCornerShape(8.dp))
                                .clickable { tag = t; pane = "recent" }.padding(vertical = 10.dp, horizontal = 6.dp),
                        ) {
                            Text("#" + t.substringAfterLast('/'), style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
                            Text("$c", style = Type.small, color = paper.muted)
                        }
                    }
                }
            }
            else -> {
                item("chips") {
                    FlowRow(Modifier.padding(top = 10.dp, bottom = 4.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip(tr("All"), filter == "all") { filter = "all" }
                        Chip(tr("📌 Pinned"), filter == "pinned") { filter = "pinned" }
                        Chip(tr("👥 Shared"), filter == "shared") { filter = "shared" }
                    }
                    if (tag.isNotEmpty()) Text(tr("Tagged #{tag}  ·  show all", "tag" to tag), style = Type.small, color = paper.pen, modifier = Modifier.clickable { tag = "" }.padding(vertical = 8.dp))
                }
                if (shown.isEmpty()) {
                    item("empty") {
                        Column(Modifier.padding(vertical = 20.dp)) {
                            if (words.isNotEmpty() || tag.isNotEmpty() || filter != "all") Text(tr("Nothing here."), style = Type.small, color = paper.muted)
                            else {
                                Text(tr("A fresh stack of paper."), style = Type.hand, color = paper.pen)
                                Spacer(Modifier.size(6.dp))
                                Text(tr("Notes are private to you. Share one when you want others to read along or write with you."), style = Type.small, color = paper.muted)
                            }
                        }
                    }
                }
                shown.forEach { n ->
                    item("n" + n.uid) { NoteCard(n, n.uid in unsent) { onOpen(n.uid) } }
                }
            }
        }
    }

    if (switcher) QuickSwitcher(onDismiss = { switcher = false }, onPick = { switcher = false; onOpen(it) })
    newFolder?.let { start ->
        var value by remember { mutableStateOf(start) }
        AlertDialog(
            onDismissRequest = { newFolder = null },
            title = { Text(tr("New folder")) },
            text = { EmojiOutlinedField(value, { value = it }, singleLine = true, suggest = false, label = { Text(tr("Folder (Home/Garden for one inside another)")) }) },
            confirmButton = {
                TextButton(enabled = value.trim('/', ' ').isNotEmpty(), onClick = {
                    val path = value.trim('/', ' ')
                    newFolder = null
                    folder = path
                    scope.launch { runCatching { Notes.addFolder(Tudu.api, path) } }
                }) { Text(tr("Make")) }
            },
            dismissButton = { TextButton(onClick = { newFolder = null }) { Text(tr("Cancel")) } },
        )
    }
}

@Composable
private fun TreeNote(n: Note, depth: Int, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Row(
        Modifier.fillMaxWidth().padding(start = (depth * 16 + 6).dp, end = 8.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (n.kind == "canvas" && n.icon.isEmpty()) Text("▦", color = paper.muted, fontSize = 15.sp) else NoteMark(n.icon, 15.sp)
        Spacer(Modifier.width(8.dp))
        Text(n.title.ifBlank { tr("Untitled") }, style = Type.body, color = paper.text, maxLines = 1, modifier = Modifier.weight(1f))
        if (!n.mine) Text(n.owner, style = Type.small, color = paper.muted)
    }
}

/** Jump to a note by typing a bit of its name (or an alias); or make one by that name. */
@Composable
private fun QuickSwitcher(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val paper = LocalPaper.current
    val list by Notes.list.collectAsState()
    var q by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(100); runCatching { focus.requestFocus() } }
    val hits = list.filter { !it.trashed }.mapNotNull { n ->
        val title = n.title.ifBlank { tr("Untitled") }
        val s = fuzzy(q, title).takeIf { it >= 0 } ?: aliasesOf(n.body).map { fuzzy(q, it) }.filter { it >= 0 }.minOrNull()?.plus(1)
        s?.let { n to it }
    }.sortedWith(compareBy<Pair<Note, Int>> { it.second }.thenByDescending { it.first.updated_at }).take(30)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Jump to a note")) },
        text = {
            Column {
                EmojiOutlinedField(q, { q = it }, singleLine = true, suggest = false, placeholder = { Text(tr("Type a name…")) }, modifier = Modifier.fillMaxWidth().focusRequester(focus))
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
                    hits.forEach { (n, _) ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(n.uid) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            NoteMark(n.icon, 16.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(n.title.ifBlank { tr("Untitled") }, style = Type.body, color = paper.text, maxLines = 1, modifier = Modifier.weight(1f))
                            if (n.notebook.isNotEmpty()) Text(n.notebook, style = Type.small, color = paper.muted, maxLines = 1)
                        }
                    }
                    if (q.isNotBlank() && Notes.findByTitle(q) == null) Text(
                        tr("+ Make a new note “{trim}”", "trim" to q.trim()), style = Type.body, color = paper.pen,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(Notes.create(title = q.trim()).uid) }.padding(vertical = 10.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
    )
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
            Text(n.title.ifBlank { tr("Untitled") }, style = Type.label.copy(fontSize = Type.body.fontSize), color = paper.text, maxLines = 1, modifier = Modifier.weight(1f))
            if (n.pinned) Text("📌", fontSize = 12.sp)
        }
        val snip = if (n.hidden) HIDDEN_TEXT else noteSnippet(n.body)
        Text(snip.ifEmpty { tr("Empty note") }, style = Type.small, color = paper.muted, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
        val meta = buildList {
            add(ago(n.updated_at))
            if (!n.mine) add(tr("from {owner}", "owner" to n.owner) + if (!n.can_edit) " · " + tr("read only") else "")
            else if (n.shares.isNotEmpty()) add("👥 ${n.shares.size}")
            if (n.mine && n.notebook.isNotBlank()) add(n.notebook)
            if (waiting) add(tr("not sent yet"))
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
            item("top") { TopButtons(left = { PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back to notes"), onClick = onBack) }, onSettings = onSettings) }
            item("gone") { Text(tr("This note is gone, or no longer shared with you."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 20.dp)) }
        }
        return
    }
    val canEdit = note.can_edit && !note.trashed
    val isCanvas = note.kind == "canvas"
    // Hidden contents stay covered until asked for, and are covered again on leaving the note.
    var uncovered by remember(uid) { mutableStateOf(false) }
    val covered = note.hidden && !uncovered
    val canWrite = canEdit && !isCanvas && !covered
    val owner = if (note.mine) 0L else note.owner_id
    var editing by rememberSaveable(uid) { mutableStateOf(canEdit && !isCanvas && note.body.isBlank()) }
    var picking by remember { mutableStateOf(false) }
    var insertBlockAtCaret by remember { mutableStateOf<String?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var titleAtFocus by remember(uid) { mutableStateOf(note.title) }
    LaunchedEffect(uid) { if (!note.mine && Notes.files.value[owner] == null) Notes.refreshFiles(Tudu.api, owner) }
    val attach = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            uploading = true
            try {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { PlantsRepo.shrink(it, 2000) }
                } ?: return@launch
                val name = tr("Photo") + " " + java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss")) + ".jpg"
                val f = Notes.upload(Tudu.api, bytes, name, "image/jpeg")
                insertBlockAtCaret = "![[${f.name}]]\n"
            } catch (e: Exception) {
                android.widget.Toast.makeText(context, e.message ?: tr("Couldn't attach the picture"), android.widget.Toast.LENGTH_SHORT).show()
            } finally {
                uploading = false
            }
        }
    }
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
        // The newest text, not the one last drawn: a letter may have been typed since.
        val body = Notes.note(uid)?.body ?: note.body
        if (body != field.text) {
            val old = field.text
            var same = 0
            while (same < old.length && same < body.length && old[same] == body[same]) same++
            val shift = body.length - old.length
            fun move(i: Int) = (if (i > same) i + shift else i).coerceIn(0, body.length)
            field = TextFieldValue(body, TextRange(move(field.selection.start), move(field.selection.end)))
        }
    }
    LaunchedEffect(note.title) { if (note.title != title && uid !in unsent) title = note.title }
    // Send a moment after the last key; check for others' writing every few seconds.
    LaunchedEffect(note.body, note.title, note.icon, note.pinned, note.hidden, note.notebook) {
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
            "notes" to tr("From the note “{title}”", "title" to note.title.ifBlank { tr("Untitled") }),
        ))
        android.widget.Toast.makeText(context, if (note.project_id != null) tr("Added to the project") else tr("Added to Someday, under Today"), android.widget.Toast.LENGTH_SHORT).show()
    }

    fun openLink(t: String) {
        if (t.isEmpty()) return
        val found = Notes.findByTitle(t)
        if (found != null) return onOpen(found.uid)
        if (Notes.findFile(t, owner) != null) return
        val cut = t.lastIndexOf('/')
        onOpen(Notes.create(title = if (cut >= 0) t.substring(cut + 1) else t, notebook = if (cut >= 0) t.substring(0, cut) else note.notebook).uid)
    }

    /** Put text in at the cursor on a line of its own (switching to writing when reading). */
    fun insertBlock(text: String) {
        val v = if (editing) field else TextFieldValue(note.body, TextRange(note.body.length))
        val a = v.selection.min.coerceIn(0, v.text.length)
        val pre = if (a > 0 && v.text[a - 1] != '\n') "\n" else ""
        val next = v.text.substring(0, a) + pre + text + v.text.substring(v.selection.max.coerceIn(a, v.text.length))
        val at = a + pre.length + text.length
        field = TextFieldValue(next, TextRange(at))
        Notes.edit(uid, NoteChange(uid, body = next))
        editing = true
    }
    LaunchedEffect(insertBlockAtCaret) { insertBlockAtCaret?.let { insertBlock(it); insertBlockAtCaret = null } }

    val dailyDay = if (note.notebook == DAILY_FOLDER) runCatching { java.time.LocalDate.parse(note.title) }.getOrNull() else null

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
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back to notes"), onClick = onBack)
                if (dailyDay != null) {
                    PaperButton("‹") { onOpen(Notes.daily(dailyDay.minusDays(1)).uid) }
                    PaperButton("›") { onOpen(Notes.daily(dailyDay.plusDays(1)).uid) }
                }
                if (canWrite) PaperButton(if (editing) tr("Done") else tr("Write"), icon = if (editing) Icons.Outlined.Check else Icons.Outlined.Edit, selected = editing) { editing = !editing }
                if (note.mine) PaperButton(icon = Icons.Outlined.People, contentDescription = if (note.shares.isEmpty()) tr("Share") else tr("Shared with {names}", "names" to note.shares.size)) { sharing = true }
                Box {
                    PaperButton(icon = Icons.Outlined.MoreVert, contentDescription = tr("More")) { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (note.mine) {
                            DropdownMenuItem(text = { Text(if (note.pinned) tr("Unpin") else tr("📌 Pin to the top")) }, onClick = { menu = false; Notes.edit(uid, NoteChange(uid, pinned = !note.pinned)) })
                            DropdownMenuItem(text = { Text(if (note.hidden) tr("👁 Stop hiding the contents") else tr("🙈 Hide the contents")) }, onClick = {
                                menu = false
                                uncovered = false
                                Notes.edit(uid, NoteChange(uid, hidden = !note.hidden))
                            })
                            DropdownMenuItem(text = { Text(tr("📂 Folder and project")) }, onClick = { menu = false; filing = true })
                            DropdownMenuItem(text = { Text(tr("Emoji")) }, onClick = { menu = false; pickingIcon = true })
                        }
                        if (canWrite) {
                            DropdownMenuItem(text = { Text(tr("📄 Insert a template")) }, onClick = { menu = false; picking = true })
                            DropdownMenuItem(text = { Text(tr("📎 Attach a picture")) }, onClick = { menu = false; attach.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                        }
                        DropdownMenuItem(text = { Text(tr("🕸️ Graph of all notes")) }, onClick = { menu = false; onOpen("graph") })
                        DropdownMenuItem(
                            text = { Text(if (note.mine) tr("🗑 Move to the trash") else tr("Take off my list"), color = paper.danger) },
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
                if (uploading) tr("Attaching the picture…") else if (waiting) tr("Kept on this phone, sent in the background") else tr("Saved"),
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
                            .semantics { contentDescription = tr("Note emoji") },
                        contentAlignment = Alignment.Center,
                    ) { NoteMark(note.icon, 26.sp) }
                    Spacer(Modifier.width(8.dp))
                    if (canEdit) EmojiBasicField(
                        value = title,
                        onValueChange = { title = it; Notes.edit(uid, NoteChange(uid, title = it)) },
                        singleLine = true,
                        textStyle = Type.heading.copy(color = paper.titleInk, fontSize = 26.sp, lineHeight = 30.sp),
                        cursorBrush = SolidColor(paper.text),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.weight(1f).focusRequester(titleFocus).onFocusChanged { f ->
                            if (f.isFocused) titleAtFocus = note.title
                            else if (titleAtFocus != note.title) {
                                val n = Notes.relink(uid, titleAtFocus)
                                if (n > 0) android.widget.Toast.makeText(context, if (n == 1) tr("Updated the links in {changed} other note", "changed" to n) else tr("Updated the links in {changed} other notes", "changed" to n), android.widget.Toast.LENGTH_SHORT).show()
                                titleAtFocus = note.title
                            }
                        },
                        decorationBox = { inner ->
                            Box {
                                if (title.isEmpty()) Text(tr("Untitled"), style = Type.heading.copy(fontSize = 26.sp), color = paper.muted.copy(alpha = 0.6f))
                                inner()
                            }
                        },
                    ) else EmojiText(note.title.ifBlank { tr("Untitled") }, style = Type.heading.copy(fontSize = 26.sp, lineHeight = 30.sp), color = paper.titleInk, modifier = Modifier.weight(1f))
                }
                FlowRow(Modifier.padding(top = 6.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (note.hidden && !covered) MetaChip(tr("🙈 Hide")) { uncovered = false }
                    if (!note.mine) MetaChip(tr("Shared by {owner}", "owner" to note.owner) + " · " + if (note.can_edit) tr("you can write in it") else tr("read only"))
                    if (note.mine && note.notebook.isNotBlank()) MetaChip("📂 ${note.notebook}") { filing = true }
                    data.projects.find { it.id == note.project_id }?.let { p -> MetaChip((p.icon.ifEmpty { "●" }) + " " + p.name) }
                    if (note.mine && note.shares.isNotEmpty()) MetaChip("👥 " + note.shares.joinToString(", ") { it.username + if (it.can_edit) "" else " " + tr("(reads)") }) { sharing = true }
                    Text(
                        if (note.updated_by.isNotEmpty() && note.updated_by != note.owner) tr("Edited {updated_at} by {updated_by}", "updated_at" to ago(note.updated_at), "updated_by" to note.updated_by)
                        else tr("Edited {updated_at}", "updated_at" to ago(note.updated_at)),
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
                if (covered) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 240.dp).padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                    ) {
                        Text("🙈", fontSize = 36.sp)
                        Text(tr("The contents are hidden."), style = Type.hand, color = paper.pen)
                        PaperButton(tr("Show the contents")) { uncovered = true }
                        Text(tr("They are covered again when you leave the note."), style = Type.small, color = paper.muted, textAlign = TextAlign.Center)
                    }
                } else if (isCanvas) {
                    CanvasBoard(note.body, canEdit, owner, onChange = { Notes.edit(uid, NoteChange(uid, body = it)) }, onOpen = ::openLink)
                } else if (editing && canEdit) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Tool("H") { setBody(linePrefix(field, "## ")) }
                        Tool("B", bold = true) { setBody(wrap(field, "**")) }
                        Tool("•") { setBody(linePrefix(field, "- ")) }
                        Tool("☐") { setBody(linePrefix(field, "- [ ] ")) }
                        Tool("❝") { setBody(linePrefix(field, "> ")) }
                        Tool("[[ ]]") { setBody(wrap(field, "[[", "]]")) }
                        Tool("📎") { attach.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        Tool("ℹ") { insertBlock(tr("> [!note] Title\n>") + " ") }
                        Tool("▦") { insertBlock(tr("| Column | Column |\n| --- | --- |\n|  |  |\n")) }
                        Tool("📄") { picking = true }
                        Tool(tr("+ task")) { makeTask(field.text.take(field.selection.start).count { it == '\n' }) }
                    }
                    // Typing [[ offers the notes to link to.
                    val before = field.text.take(field.selection.start.coerceIn(0, field.text.length))
                    Regex("\\[\\[([^\\]\\n\\[|#]*)$").find(before.takeLast(200))?.let { m ->
                        val q = m.groupValues[1]
                        val hits = list.filter { !it.trashed && it.uid != uid && it.title.isNotBlank() && fuzzy(q, it.title) >= 0 }
                            .sortedBy { fuzzy(q, it.title) }.take(6)
                        if (hits.isNotEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            hits.forEach { h ->
                                Chip(h.title, false) {
                                    val a = field.selection.start - q.length
                                    val after = field.text.substring(field.selection.start)
                                    val close = if (after.startsWith("]]")) 2 else 0
                                    val text = field.text.substring(0, a) + h.title + "]]" + after.substring(close)
                                    setBody(TextFieldValue(text, TextRange(a + h.title.length + 2)))
                                }
                            }
                        }
                    }
                    val hl = highlighter(paper)
                    EmojiBasicField(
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
                                    tr("Start writing. - [ ] makes a checklist, ## a heading, [[Name]] links another note, #word a tag."),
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
                        if (note.body.isBlank()) Text(if (canEdit) tr("Tap here to start writing…") else tr("Nothing written yet."), style = Type.body.copy(fontStyle = FontStyle.Italic), color = paper.muted)
                        else Reading(note.body, canEdit, owner,
                            onTick = { line -> Notes.edit(uid, NoteChange(uid, body = toggleCheck(note.body, line))) },
                            onTask = ::makeTask,
                            onLine = ::startAt,
                            onWiki = ::openLink,
                        )
                    }
                }
                if (canWrite && note.body.isBlank()) {
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TEMPLATES.forEach { (label, body) ->
                            Chip(label, false) {
                                Notes.edit(uid, NoteChange(uid, body = body, title = if (label.contains("Shopping") && note.title.isBlank()) tr("Shopping list") else null))
                                field = TextFieldValue(body, TextRange(body.length))
                                if (label.contains("Shopping") && note.title.isBlank()) title = tr("Shopping list")
                                editing = true
                            }
                        }
                    }
                }
                val words = if (isCanvas || covered) 0 else note.body.split("\n").drop(frontMatter(note.body).lines).joinToString(" ").split(Regex("\\s+")).count { it.isNotEmpty() }
                Text(if (words == 0) "" else if (words == 1) tr("{words} word", "words" to words) else tr("{words} words", "words" to words), style = Type.small.copy(fontSize = 12.sp), color = paper.muted,
                    modifier = Modifier.align(Alignment.End).padding(top = 8.dp))
            }
        }
        val outline = if (isCanvas || covered) emptyList() else headingsOf(note.body)
        if (outline.size > 1) {
            item("outline-head") { SectionHead(tr("Outline")) }
            item("outline") {
                Column(Modifier.padding(end = 8.dp)) {
                    outline.forEach { h ->
                        Text(h.text, style = Type.body, color = paper.text, maxLines = 1,
                            modifier = Modifier.fillMaxWidth().clickable { startAt(h.line) }.padding(start = ((h.level - 1) * 14).dp, top = 6.dp, bottom = 6.dp))
                    }
                }
            }
        }
        val back = Notes.backlinks(note)
        val names = Notes.namesOf(note).map { it.lowercase() }
        if (back.isNotEmpty()) {
            item("back-head") { SectionHead(tr("Linked from")) }
            back.forEach { b ->
                item("b" + b.uid) {
                    val line = b.body.split("\n").firstOrNull { l -> Regex("\\[\\[([^\\]\\n]+)\\]\\]").findAll(l).any { parseLink(it.groupValues[1]).target.lowercase() in names } }
                    LinkCard(b.title.ifBlank { tr("Untitled") }, line?.takeIf { !b.hidden }?.let(::plainLine)) { onOpen(b.uid) }
                }
            }
        }
        if (!isCanvas && note.title.isNotBlank()) {
            val plain = Notes.namesOf(note).filter { '/' !in it }
            val unlinked = list.filter { !it.trashed && it.uid != uid && it.kind != "canvas" && !it.hidden }.mapNotNull { n -> mentions(n.body, plain).takeIf { it.isNotEmpty() }?.let { n to it } }.take(20)
            if (unlinked.isNotEmpty()) {
                item("ment-head") { SectionHead(tr("Mentioned in")) }
                unlinked.forEach { (n, hits) ->
                    item("m" + n.uid) {
                        LinkCard(n.title.ifBlank { tr("Untitled") }, hits.first().second, action = if (n.can_edit) tr("Link") else null,
                            onAction = { Notes.edit(n.uid, NoteChange(n.uid, body = linkMention(n.body, hits.first().first, note.title.trim()))) }) { onOpen(n.uid) }
                    }
                }
            }
        }
        if (!isCanvas) {
            item("graph-head") { SectionHead(tr("Nearby")) }
            item("graph") {
                NoteGraph(uid, onOpen = { onOpen(it) }, modifier = Modifier.fillMaxWidth().padding(end = 8.dp).height(240.dp).clip(RoundedCornerShape(12.dp))
                    .background(paper.surface).border(1.dp, paper.border, RoundedCornerShape(12.dp)))
            }
        }
    }

    if (pickingIcon) EmojiPicker(note.icon, tr("Note emoji"), onPick = { Notes.edit(uid, NoteChange(uid, icon = it)); pickingIcon = false }, onDismiss = { pickingIcon = false })
    if (sharing) ShareDialog(note) { sharing = false }
    if (filing) FilingDialog(note, data) { filing = false }
    if (picking) TemplatePicker(onDismiss = { picking = false }) { body ->
        picking = false
        val filled = fillTemplate(body, note.title)
        if (note.body.isBlank()) {
            Notes.edit(uid, NoteChange(uid, body = filled))
            field = TextFieldValue(filled, TextRange(filled.length))
            editing = true
        } else insertBlock(filled)
    }
}

@Composable
private fun LinkCard(title: String, line: String?, action: String? = null, onAction: () -> Unit = {}, onClick: () -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().padding(end = 8.dp, top = 3.dp, bottom = 3.dp).clip(shape).background(paper.surface).border(1.dp, paper.border, shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.label, color = paper.text, maxLines = 1)
            if (!line.isNullOrBlank()) Text(line, style = Type.small, color = paper.muted, maxLines = 2)
        }
        if (action != null) Chip(action, false, onAction)
    }
}

@Composable
private fun TemplatePicker(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val paper = LocalPaper.current
    val own = Notes.templates()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Insert a template")) },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                own.forEach { t ->
                    Text("📄 " + t.title.ifBlank { tr("Untitled") }, style = Type.body, color = paper.text, modifier = Modifier.fillMaxWidth().clickable { onPick(t.body) }.padding(vertical = 10.dp))
                }
                TEMPLATES.forEach { (label, body) ->
                    Text(label, style = Type.body, color = paper.text, modifier = Modifier.fillMaxWidth().clickable { onPick(body) }.padding(vertical = 10.dp))
                }
                Text(tr("Make your own: put notes in a folder called “{TEMPLATE_FOLDER}”. {{date}}, {{time}} and {{title}} are filled in.", "TEMPLATE_FOLDER" to TEMPLATE_FOLDER), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
    )
}

private val TEMPLATES = listOf(
    tr("☑ Checklist") to "- [ ] ",
    tr("🗓 Meeting") to tr("## Who\n\n## Notes\n\n## To do\n- [ ]") + " ",
    tr("💡 Idea") to tr("## The idea\n\n## Why\n\n## Next steps\n- [ ]") + " ",
    tr("🛒 Shopping") to "- [ ] ",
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
    data class Props(override val line: Int, val props: Map<String, List<String>>) : Block
    data class Heading(override val line: Int, val level: Int, val text: String) : Block
    data class Check(override val line: Int, val depth: Int, val mark: String, val text: String) : Block
    data class Bullet(override val line: Int, val depth: Int, val mark: String, val text: String) : Block
    data class Quote(override val line: Int, val text: String) : Block
    data class Callout(override val line: Int, val type: String, val title: String, val body: String, val fold: String) : Block
    data class Table(override val line: Int, val head: List<String>, val rows: List<List<String>>) : Block
    data class Embed(override val line: Int, val target: String) : Block
    data class Code(override val line: Int, val text: String) : Block
    data class Para(override val line: Int, val text: String) : Block
    data class Rule(override val line: Int) : Block
}

private fun cells(row: String): List<String> = row.trim().removePrefix("|").removeSuffix("|").split(Regex("(?<!\\\\)\\|")).map { it.trim().replace("\\|", "|") }

private fun blocks(text: String, withProps: Boolean = true): List<Block> {
    val lines = text.split("\n")
    val out = mutableListOf<Block>()
    val fm = frontMatter(text)
    if (withProps && fm.props.isNotEmpty()) out += Block.Props(0, fm.props)
    var i = fm.lines
    val starts = listOf(HEADING_LINE, CHECK_LINE, BULLET_LINE, NUMBER_LINE, QUOTE_LINE, EMBED_LINE)
    while (i < lines.size) {
        val l = lines[i]
        when {
            l.isBlank() -> i++
            l.trimStart().startsWith("%%") && !Regex("%%.*%%").containsMatchIn(l) -> {
                i++
                while (i < lines.size && !lines[i].contains("%%")) i++
                i++
            }
            l.startsWith("```") -> {
                val start = i
                val code = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].startsWith("```")) code += lines[i++]
                i++
                out += Block.Code(start, code.joinToString("\n"))
            }
            EMBED_LINE.matches(l) -> { out += Block.Embed(i, EMBED_LINE.find(l)!!.groupValues[1]); i++ }
            HEADING_LINE.matches(l) -> HEADING_LINE.find(l)!!.let { out += Block.Heading(i, it.groupValues[1].length, it.groupValues[2]); i++ }
            Regex("^(-{3,}|\\*{3,}|_{3,})\\s*$").matches(l) -> { out += Block.Rule(i); i++ }
            TABLE_ROW.matches(l) && i + 1 < lines.size && TABLE_SEP.matches(lines[i + 1]) -> {
                val start = i
                val head = cells(l)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && TABLE_ROW.matches(lines[i])) rows += cells(lines[i++])
                out += Block.Table(start, head, rows)
            }
            CHECK_LINE.matches(l) -> CHECK_LINE.find(l)!!.let { out += Block.Check(i, it.groupValues[1].length, it.groupValues[2], it.groupValues[3]); i++ }
            BULLET_LINE.matches(l) -> BULLET_LINE.find(l)!!.let { out += Block.Bullet(i, it.groupValues[1].length, "•", it.groupValues[2]); i++ }
            NUMBER_LINE.matches(l) -> NUMBER_LINE.find(l)!!.let { out += Block.Bullet(i, it.groupValues[1].length, it.groupValues[2] + ".", it.groupValues[3]); i++ }
            QUOTE_LINE.matches(l) -> {
                val start = i
                val q = mutableListOf<String>()
                while (i < lines.size && QUOTE_LINE.matches(lines[i])) q += QUOTE_LINE.find(lines[i++])!!.groupValues[1]
                val c = CALLOUT_HEAD.find(q.first())
                out += if (c != null) Block.Callout(start, c.groupValues[1].lowercase(), c.groupValues[3].ifBlank { c.groupValues[1].replaceFirstChar { it.uppercase() } }, q.drop(1).joinToString("\n"), c.groupValues[2])
                else Block.Quote(start, q.joinToString("\n"))
            }
            else -> {
                val start = i
                val p = mutableListOf<String>()
                while (i < lines.size && lines[i].isNotBlank() && !lines[i].startsWith("```") && starts.none { it.matches(lines[i]) } &&
                    !(TABLE_ROW.matches(lines[i]) && i + 1 < lines.size && TABLE_SEP.matches(lines[i + 1]))
                ) p += lines[i++]
                if (p.isEmpty()) p += lines[i++]
                val t = p.joinToString("\n").replace(Regex("%%.*?%%"), "").trim()
                if (t.isNotEmpty()) out += Block.Para(start, t)
            }
        }
    }
    return out
}

/** The blocks as the page shows them: in each list, ticked boxes at the bottom. */
private fun ticksDown(blocks: List<Block>, lines: List<String>): List<Block> {
    // An indented line right under an item belongs to it.
    fun more(b: Block) = b is Block.Para && lines.drop(b.line).takeWhile { it.isNotBlank() && !CHECK_LINE.matches(it) && !BULLET_LINE.matches(it) && !NUMBER_LINE.matches(it) }.all { it.startsWith("  ") }
    val out = mutableListOf<Block>()
    val run = mutableListOf<Block>()
    fun flush() {
        out += ticksLast(run, { (it as? Block.Check)?.depth ?: (it as? Block.Bullet)?.depth ?: Int.MAX_VALUE }) { b -> (b as? Block.Check)?.let { it.mark != " " && it.mark != "/" } }
        run.clear()
    }
    for (b in blocks) {
        val item = b is Block.Check || b is Block.Bullet
        // A blank line ends the list.
        if (run.isNotEmpty() && (lines[b.line - 1].isBlank() || !item && !more(b))) flush()
        if (item || run.isNotEmpty()) run += b else out += b
    }
    flush()
    return out
}

private val INLINE = Regex("`([^`\\n]+)`|!?\\[\\[([^\\]\\n]{1,300})\\]\\]|\\*\\*([^*\\n]+)\\*\\*|~~([^~\\n]+)~~|==([^=\\n]+)==|(?<![*\\w])\\*([^*\\n]+)\\*(?!\\w)|\\[([^\\]\\n]+)\\]\\((https?://[^\\s)]+)\\)|(https?://[^\\s)]+[^\\s).,!?;:'\"])|(?<=^|[\\s(])(#[\\p{L}\\p{N}_/-]*\\p{L}[\\p{L}\\p{N}_/-]*)")

@Composable
private fun inline(text: String, paper: Paper, onWiki: (String) -> Unit): AnnotatedString =
    paintEmoji(LocalContext.current, inlineStyles(text, paper, onWiki)).text

private fun inlineStyles(text: String, paper: Paper, onWiki: (String) -> Unit): AnnotatedString = buildAnnotatedString {
    val src = text.replace(Regex("%%.*?%%"), "").replace(Regex("\\s\\^[\\w-]+\\s*$"), "")
    var at = 0
    for (m in INLINE.findAll(src)) {
        append(src.substring(at, m.range.first))
        val g = m.groupValues
        when {
            g[1].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = paper.surface2, fontSize = 15.sp)) { append(g[1]) }
            g[2].isNotEmpty() -> {
                val l = parseLink(g[2])
                val shown = l.shown ?: if (l.heading != null) listOf(l.target, l.heading).filter { it.isNotEmpty() }.joinToString(" › ") else l.target
                val missing = l.target.isNotEmpty() && Notes.findByTitle(l.target) == null
                pushLink(LinkAnnotation.Clickable("note:${l.target}") { onWiki(l.target) })
                withStyle(SpanStyle(color = if (missing) paper.pen.copy(alpha = 0.6f) else paper.pen, textDecoration = TextDecoration.Underline)) { append(shown) }
                pop()
            }
            g[3].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(g[3]) }
            g[4].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = paper.muted)) { append(g[4]) }
            g[5].isNotEmpty() -> withStyle(SpanStyle(background = paper.hlSoft)) { append(g[5]) }
            g[6].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(g[6]) }
            g[7].isNotEmpty() -> {
                pushLink(LinkAnnotation.Url(g[8]))
                withStyle(SpanStyle(color = paper.pen, textDecoration = TextDecoration.Underline)) { append(g[7]) }
                pop()
            }
            g[9].isNotEmpty() -> {
                pushLink(LinkAnnotation.Url(g[9]))
                withStyle(SpanStyle(color = paper.pen, textDecoration = TextDecoration.Underline)) { append(g[9]) }
                pop()
            }
            g[10].isNotEmpty() -> withStyle(SpanStyle(color = paper.muted, background = paper.surface2)) { append(g[10]) }
        }
        at = m.range.last + 1
    }
    append(src.substring(at))
}

private val CALLOUT_COLOURS = mapOf(
    "tip" to Color(0xFF2A9D8F), "hint" to Color(0xFF2A9D8F), "important" to Color(0xFF2A9D8F),
    "success" to Color(0xFF3C9A4C), "check" to Color(0xFF3C9A4C), "done" to Color(0xFF3C9A4C),
    "question" to Color(0xFFD08A1E), "help" to Color(0xFFD08A1E), "faq" to Color(0xFFD08A1E),
    "warning" to Color(0xFFD08A1E), "caution" to Color(0xFFD08A1E), "attention" to Color(0xFFD08A1E),
    "failure" to Color(0xFFD04A3A), "fail" to Color(0xFFD04A3A), "missing" to Color(0xFFD04A3A),
    "danger" to Color(0xFFD04A3A), "error" to Color(0xFFD04A3A), "bug" to Color(0xFFD04A3A),
    "example" to Color(0xFF8A5CC4), "quote" to Color(0xFF888888), "cite" to Color(0xFF888888),
)
private val CALLOUT_ICONS = mapOf(
    "tip" to "💡", "hint" to "💡", "important" to "❗", "success" to "✓", "check" to "✓", "done" to "✓", "question" to "?", "help" to "?",
    "faq" to "?", "warning" to "⚠", "caution" to "⚠", "attention" to "⚠", "failure" to "✗", "fail" to "✗", "missing" to "✗",
    "danger" to "⚡", "error" to "⚡", "bug" to "🐞", "example" to "☰", "quote" to "❝", "cite" to "❝", "todo" to "☐",
)

/** An attached picture, fetched with the login. */
@Composable
internal fun NotePicture(id: Long, name: String, width: Int? = null) {
    val paper = LocalPaper.current
    var img by remember(id) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        val bytes = runCatching { Notes.picture(Tudu.api, id) }.getOrNull()
        img = bytes?.let { withContext(Dispatchers.Default) { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
        failed = img == null
    }
    val i = img
    if (i != null) androidx.compose.foundation.Image(
        i, name, contentScale = ContentScale.FillWidth,
        modifier = (if (width != null) Modifier.widthIn(max = width.dp) else Modifier.fillMaxWidth()).padding(vertical = 6.dp).clip(RoundedCornerShape(8.dp)),
    )
    else Text(if (failed) "📎 $name" else tr("Loading {name}…", "name" to name), style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 6.dp))
}

/** A note's text laid out for reading, with nothing to tap (cards on a canvas, embeds). */
@Composable
internal fun NoteText(text: String, owner: Long, depth: Int = 1) {
    Reading(text, canEdit = false, owner = owner, onTick = {}, onTask = {}, onLine = {}, onWiki = {}, depth = depth, small = true)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Reading(
    text: String, canEdit: Boolean, owner: Long, onTick: (Int) -> Unit, onTask: (Int) -> Unit, onLine: (Int) -> Unit, onWiki: (String) -> Unit,
    depth: Int = 0, small: Boolean = false,
) {
    val paper = LocalPaper.current
    val fontSz = if (small) 14.sp else 17.sp
    val body = Type.body.copy(color = paper.text, fontSize = fontSz, lineHeight = if (small) 20.sp else LINE_H)
    Column {
        ticksDown(blocks(text, withProps = depth == 0), text.split("\n")).forEach { b ->
            val tap = Modifier.fillMaxWidth().clickable(enabled = canEdit) { onLine(b.line) }
            when (b) {
                is Block.Props -> Column(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, paper.border, RoundedCornerShape(8.dp))
                        .background(paper.surface2.copy(alpha = 0.5f)).padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    b.props.forEach { (k, v) ->
                        Row(Modifier.padding(vertical = 2.dp)) {
                            Text(k, style = Type.small, color = paper.muted, modifier = Modifier.width(96.dp))
                            Text(v.joinToString(", ") { if (k == "tags" || k == "tag") "#" + it.removePrefix("#") else it }, style = Type.small, color = paper.text)
                        }
                    }
                }
                is Block.Heading -> Text(
                    inline(b.text, paper, onWiki),
                    style = Type.heading.copy(fontSize = (if (b.level == 1) 23f else if (b.level == 2) 20f else 18f).let { if (small) it - 4 else it }.sp, lineHeight = if (small) 22.sp else 28.sp),
                    color = paper.titleInk, modifier = tap.padding(top = if (small) 4.dp else 12.dp, bottom = 2.dp),
                )
                is Block.Check -> Row(tap.padding(start = (b.depth / 2 * 18).dp), verticalAlignment = Alignment.CenterVertically) {
                    val done = b.mark != " "
                    Box(Modifier.size(if (small) 26.dp else 36.dp).clip(RoundedCornerShape(6.dp)).clickable(enabled = canEdit) { onTick(b.line) }, contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(if (small) 16.dp else 20.dp).border(2.dp, paper.text, RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            when (b.mark) {
                                " " -> {}
                                "/" -> Box(Modifier.size(width = 6.dp, height = 12.dp).align(Alignment.CenterStart).padding(start = 1.dp).background(paper.pen))
                                "-" -> Box(Modifier.size(width = 12.dp, height = 2.dp).background(paper.muted))
                                else -> Icon(Icons.Outlined.Check, tr("Done"), tint = paper.pen, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    Text(
                        inline(b.text, paper, onWiki), style = body.copy(textDecoration = if (b.mark == "-") TextDecoration.LineThrough else null),
                        color = if (done) paper.muted else paper.text, modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                    if (canEdit && !done && b.text.isNotBlank()) Text(
                        tr("+ task"), style = Type.small.copy(fontSize = 12.sp), color = paper.muted,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).border(1.dp, paper.border, RoundedCornerShape(6.dp))
                            .clickable { onTask(b.line) }.padding(horizontal = 8.dp, vertical = 4.dp)
                            .semantics { contentDescription = tr("Add to your tasks") },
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
                is Block.Callout -> {
                    val c = CALLOUT_COLOURS[b.type] ?: Color(0xFF4A7FC1)
                    var open by remember(b.line, b.fold) { mutableStateOf(b.fold != "-") }
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
                            .background(c.copy(alpha = 0.1f)).drawBehind { drawRect(c, size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height)) }
                            .padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = b.fold.isNotEmpty()) { open = !open },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(CALLOUT_ICONS[b.type] ?: "✎", color = c, style = body)
                            Spacer(Modifier.width(8.dp))
                            Text(inline(b.title, paper, onWiki), style = body.copy(fontWeight = FontWeight.SemiBold), color = c, modifier = Modifier.weight(1f))
                            if (b.fold.isNotEmpty()) Text(if (open) "▾" else "▸", color = c)
                        }
                        if (open && b.body.isNotBlank()) Reading(b.body, false, owner, onTick, onTask, onLine, onWiki, depth = depth + 1, small = small)
                    }
                }
                is Block.Table -> Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
                    // Columns as wide as their widest cell.
                    val cols = b.head.indices
                    Row(Modifier.border(1.dp, paper.borderStrong)) {
                        cols.forEach { ci ->
                            Column(Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max)) {
                                (listOf(b.head) + b.rows).forEachIndexed { ri, r ->
                                    Text(
                                        inline(r.getOrElse(ci) { "" }, paper, onWiki),
                                        style = body.copy(fontWeight = if (ri == 0) FontWeight.SemiBold else FontWeight.Normal, lineHeight = 22.sp),
                                        modifier = Modifier.fillMaxWidth().background(if (ri == 0) paper.surface2 else Color.Transparent)
                                            .border(0.5.dp, paper.border).padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                is Block.Embed -> {
                    val l = parseLink(b.target)
                    val target = Notes.findByTitle(l.target)
                    val file = if (target == null) Notes.findFile(l.target, owner) else null
                    when {
                        file != null && (file.mime.startsWith("image/") || Regex("\\.(png|jpe?g|gif|webp|bmp)$", RegexOption.IGNORE_CASE).containsMatchIn(file.name)) ->
                            NotePicture(file.id, file.name, l.shown?.toIntOrNull())
                        file != null -> Text("📎 ${file.name}", style = body, color = paper.pen, modifier = Modifier.padding(vertical = 4.dp))
                        target != null && depth < 2 -> Column(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp))
                                .background(paper.hlSoft.copy(alpha = 0.35f)).drawBehind { drawRect(paper.pen.copy(alpha = 0.6f), size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
                                .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        ) {
                            Text(listOfNotNull(target.title, l.heading).joinToString(" › "), style = Type.small, color = paper.muted, modifier = Modifier.clickable { onWiki(target.title) })
                            if (target.hidden) Text(HIDDEN_TEXT, style = Type.small, color = paper.muted)
                            else if (target.kind == "canvas") Text(tr("A canvas"), style = Type.small, color = paper.muted)
                            else Reading(sectionOf(target.body, l), false, owner, onTick, onTask, onLine, onWiki, depth = depth + 1, small = small)
                        }
                        else -> Text(inline("[[${b.target}]]", paper, onWiki), style = body, modifier = Modifier.padding(vertical = 4.dp))
                    }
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
    val stripped = line.replaceFirst(Regex("^(#{1,6} |[-*+] \\[[ xX/-]\\] |[-*+] |\\d+[.)] |> )"), "")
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
        people = runCatching { Tudu.api.chatPeople() }.getOrElse { error = tr("Couldn't reach the server"); emptyList() }
            .filter { it.id != note.owner_id && it.username != note.owner && it.username != Tudu.prefs.username }
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(tr("Share “{title}”", "title" to note.title.ifBlank { tr("Untitled") })) },
        text = {
            Column {
                Text(tr("Notes are private until you share them. People who can write in it see each other's words within seconds."), style = Type.small, color = LocalPaper.current.muted)
                Spacer(Modifier.size(10.dp))
                error?.let { Text(it, style = Type.small, color = LocalPaper.current.danger) }
                when {
                    people == null -> Text(tr("Loading…"), style = Type.small)
                    people!!.isEmpty() && error == null -> Text(tr("No one else has an account here yet."), style = Type.small)
                    else -> people!!.forEach { p ->
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(p.username, style = Type.label)
                            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Chip(tr("Not shared"), access[p.id] == null) { access.remove(p.id) }
                                Chip(tr("Can read"), access[p.id] == "read") { access[p.id] = "read" }
                                Chip(tr("Can write"), access[p.id] == "write") { access[p.id] = "write" }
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
                        .onFailure { error = it.message ?: tr("Couldn't save the sharing") }
                }
            }) { Text(tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(tr("Cancel")) } },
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
        title = { Text(tr("Where it belongs")) },
        text = {
            Column {
                EmojiOutlinedField(notebook, { notebook = it }, singleLine = true, suggest = false, label = { Text(tr("Folder")) }, placeholder = { Text(tr("None, or type one (Home/Garden)")) })
                if (notebooks.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    notebooks.forEach { nb -> Chip(nb, notebook == nb) { notebook = nb } }
                }
                Text(tr("Project"), style = Type.label, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip(tr("No project"), project == 0L) { project = 0L }
                    data.projects.filter { !it.archived && it.kind.isEmpty() }.forEach { p -> Chip(p.name, project == p.id) { project = p.id } }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { Notes.edit(note.uid, NoteChange(note.uid, notebook = notebook.trim().trim('/'), project_id = project)); onDone() }) { Text(tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(tr("Cancel")) } },
    )
}

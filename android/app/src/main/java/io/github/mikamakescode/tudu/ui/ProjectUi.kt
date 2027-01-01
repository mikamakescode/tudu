package io.github.mikamakescode.tudu.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Note
import io.github.mikamakescode.tudu.data.Notes
import io.github.mikamakescode.tudu.data.PictureCache
import io.github.mikamakescode.tudu.data.PlantsRepo
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.ProjectImage
import io.github.mikamakescode.tudu.data.ProjectItem
import io.github.mikamakescode.tudu.data.ProjectPictures
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.HIDDEN_TEXT
import io.github.mikamakescode.tudu.data.noteSnippet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import io.github.mikamakescode.tudu.tr

/** Opens a project's page, or a note, from anywhere in the app. */
val LocalOpenProject = staticCompositionLocalOf<(Long) -> Unit> { {} }
val LocalOpenNote = staticCompositionLocalOf<(String) -> Unit> { {} }

// ---------- The project's date ----------

/** Projects whose own date is this day, as small flags above the day's list. */
fun LazyListScope.projectFlags(data: Snapshot, day: LocalDate, key: String) {
    items(data.projectsOn(day), key = { key + it.id }) { p ->
        val paper = LocalPaper.current
        val open = LocalOpenProject.current
        val color = parseColor(p.color)
        Row(
            Modifier
                .padding(top = 8.dp)
                .clip(RoundedCornerShape(50))
                .background(color.copy(alpha = 0.12f))
                .border(1.5.dp, color, RoundedCornerShape(50))
                .clickable { open(p.id) }
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("⚑", style = Type.label, color = color)
            Spacer(Modifier.width(6.dp))
            EmojiText(
                listOfNotNull(p.name, Dates.time(p.deadline_time)).joinToString(" · "),
                style = Type.label, color = paper.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The project's date and time under its name: tap to choose them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectDate(project: Project, actions: Actions) {
    val context = LocalContext.current
    val date = Dates.parse(project.deadline)
    val time = project.deadline_time?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaperChip(date?.let { Dates.relative(it) } ?: tr("Set a date"), date != null) {
            pickDate(context, date) { actions.setProjectDate(project.id, it, time) }
        }
        if (date != null) {
            PaperChip(Dates.time(project.deadline_time) ?: tr("Set a time"), time != null) {
                pickTime(context, time) { actions.setProjectDate(project.id, date, it) }
            }
            // Takes the time off first, then the date.
            PaperChip(if (time != null) tr("No time") else tr("No date"), false) {
                actions.setProjectDate(project.id, if (time != null) date else null, null)
            }
        }
    }
}

// ---------- Materials, ideas, notes and pictures ----------

/** What the lower half of a project's page shows and does. */
class ProjectExtrasUi(
    val project: String,
    val materials: List<ProjectItem>,
    val ideas: List<ProjectItem>,
    val notes: List<Note>,
    val images: List<ProjectImage>,
    val adding: Boolean,
    val add: (kind: String, text: String) -> Unit,
    val tick: (ProjectItem) -> Unit,
    val edit: (ProjectItem) -> Unit,
    val newNote: () -> Unit,
    val addPictures: () -> Unit,
    val openPicture: (ProjectImage) -> Unit,
)

@Composable
fun rememberProjectExtras(project: Project, data: Snapshot, actions: Actions): ProjectExtrasUi {
    val context = LocalContext.current
    val openNote = LocalOpenNote.current
    val notes by Notes.list.collectAsState()
    var editing by remember(project.id) { mutableStateOf<ProjectItem?>(null) }
    var picture by remember(project.id) { mutableStateOf<ProjectImage?>(null) }
    var adding by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
        // Not tied to this page, so leaving it doesn't stop an upload halfway.
        if (uris.isNotEmpty()) Tudu.scope.launch(Dispatchers.Main) {
            adding = true
            val error = upload(context, project.id, uris)
            adding = false
            if (error != null) Toast.makeText(context, error, Toast.LENGTH_LONG).show()
        }
    }

    // Notes and pictures hang on the project's number, which the server gives it.
    fun whenSaved(block: () -> Unit) {
        if (project.id > 0) block()
        else Toast.makeText(context, tr("This works once the new project has reached the server"), Toast.LENGTH_LONG).show()
    }

    editing?.let { item ->
        ItemSheet(
            item,
            onSave = { actions.updateItem(it); editing = null },
            onDelete = { actions.deleteItem(item.id); editing = null },
            onTask = {
                actions.add(fields("title" to item.text, "project_id" to project.id))
                actions.deleteItem(item.id)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
    picture?.let { img ->
        PictureSheet(
            ProjectPictures, img.id, img.caption,
            save = { Tudu.store.putImage(Tudu.api.captionProjectImage(img.id, it)) },
            delete = {
                Tudu.api.deleteProjectImage(img.id)
                Tudu.store.forgetImage(img.id)
            },
        ) { picture = null }
    }

    val mine = data.items.filter { it.project_id == project.id }
    return ProjectExtrasUi(
        project = project.name,
        // What's still missing first.
        materials = mine.filter { it.kind == "material" }.sortedBy { it.done },
        ideas = mine.filter { it.kind == "idea" },
        notes = notes.filter { it.project_id == project.id && !it.trashed },
        images = data.images.filter { it.project_id == project.id },
        adding = adding,
        add = { kind, text ->
            // "Gravel, 3 bags": what follows the last comma is the amount when it starts with a number.
            val (what, amount) = if (kind == "material") splitAmount(text) else text.trim() to ""
            actions.addItem(project.id, kind, what, amount)
        },
        tick = { actions.updateItem(it.copy(done = !it.done)) },
        edit = { editing = it },
        newNote = { whenSaved { openNote(Notes.create(projectId = project.id).uid) } },
        addPictures = { whenSaved { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
        openPicture = { picture = it },
    )
}

/** "Gravel, 3 bags" -> ("Gravel", "3 bags"); anything else has no amount. */
fun splitAmount(text: String): Pair<String, String> {
    val t = text.trim()
    val m = Regex("""^(.+),\s+(\d.{0,59})$""").find(t) ?: return t to ""
    return m.groupValues[1].trim() to m.groupValues[2].trim()
}

/** Sends the chosen pictures, made smaller first. Returns an error message, or null. */
private suspend fun upload(context: Context, projectId: Long, uris: List<Uri>): String? {
    for (uri in uris) {
        try {
            val jpeg = readPicture(context, uri, 2000) ?: return tr("Couldn't read the picture")
            val saved = Tudu.api.addProjectImage(projectId, jpeg)
            withContext(Dispatchers.IO) { ProjectPictures.save(context, saved.id, jpeg) }
            Tudu.store.putImage(saved)
        } catch (e: java.io.IOException) {
            return tr("Pictures need a connection to your server. Try again when you're online.")
        } catch (e: Exception) {
            return e.message ?: tr("Couldn't add the picture")
        }
    }
    return null
}

fun LazyListScope.projectExtras(x: ProjectExtrasUi) {
    item("mat-head") {
        SectionHead(if (x.materials.isEmpty()) tr("Materials") else tr("Materials · {done} of {materials} ready", "done" to x.materials.count { it.done }, "materials" to x.materials.size))
    }
    items(x.materials, key = { tickKey("mat", it.id, it.done) }) { ItemRow(it, x) }
    item("mat-add") { QuickAdd(tr("Something you need, 2 m")) { x.add("material", it) } }
    if (x.materials.any { !it.done }) item("mat-shop") {
        ToShopping(x.materials.filter { !it.done }.map { io.github.mikamakescode.tudu.data.ShopLine(it.text, it.amount) }, x.project, tr("What's missing to the shopping list"), Modifier.padding(top = 10.dp))
    }

    item("idea-head") { SectionHead(tr("Ideas")) }
    items(x.ideas, key = { "idea${it.id}" }) { ItemRow(it, x) }
    item("idea-add") { QuickAdd(tr("Jot down an idea")) { x.add("idea", it) } }

    item("note-head") { HeadWithButton(tr("Notes"), tr("+ Note"), x.newNote) }
    items(x.notes, key = { "note${it.uid}" }) { n ->
        val paper = LocalPaper.current
        val open = LocalOpenNote.current
        Column(
            Modifier.padding(end = 8.dp, bottom = 8.dp).fillMaxWidth()
                .clip(RoundedCornerShape(10.dp)).background(paper.surface).border(1.dp, paper.border, RoundedCornerShape(10.dp))
                .clickable { open(n.uid) }.padding(12.dp),
        ) {
            EmojiText(n.title.ifBlank { tr("Untitled") }, style = Type.label, color = paper.text)
            Text(if (n.hidden) HIDDEN_TEXT else noteSnippet(n.body, 90).ifBlank { tr("Empty note") }, style = Type.small, color = paper.muted)
        }
    }

    item("pic-head") { HeadWithButton(tr("Pictures"), if (x.adding) tr("Adding…") else tr("+ Picture")) { if (!x.adding) x.addPictures() } }
    items(x.images.chunked(3), key = { "pic${it.first().id}" }) { row ->
        Row(Modifier.padding(end = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { img -> Thumb(ProjectPictures, img.id, img.caption, Modifier.weight(1f)) { x.openPicture(img) } }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
internal fun HeadWithButton(title: String, button: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionHead(title, Modifier.weight(1f))
        PaperButton(button, onClick = onClick)
    }
}

/** One material or idea; tap it to change or delete it. */
@Composable
private fun ItemRow(i: ProjectItem, x: ProjectExtrasUi) {
    val paper = LocalPaper.current
    val ink = if (i.done) paper.muted else paper.text
    Row(
        Modifier.fillMaxWidth().clickable { x.edit(i) }
            .drawBehind { drawLine(paper.rule, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
            .heightIn(min = 48.dp).padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (i.kind == "material") TickBox(i.done, 0) { x.tick(i) }
        else Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) { Text("✦", style = Type.body, color = paper.pen) }
        EmojiText(i.text, style = Type.body, color = ink, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
        if (i.amount.isNotEmpty()) {
            Spacer(Modifier.width(10.dp))
            Text(i.amount, style = Type.handSmall, color = if (i.done) paper.muted else paper.pen)
        }
    }
}

@Composable
private fun ItemSheet(item: ProjectItem, onSave: (ProjectItem) -> Unit, onDelete: () -> Unit, onTask: () -> Unit, onDismiss: () -> Unit) {
    val paper = LocalPaper.current
    val material = item.kind == "material"
    var text by remember(item.id) { mutableStateOf(item.text) }
    var amount by remember(item.id) { mutableStateOf(item.amount) }
    ProjectSheet(onDismiss) {
        Text(if (material) tr("Material") else tr("Idea"), style = Type.heading, color = paper.text)
        EmojiOutlinedField(text, { text = it.take(1000) }, label = { Text(if (material) tr("What") else tr("Idea")) }, modifier = Modifier.padding(top = 8.dp).fillMaxWidth())
        if (material) EmojiOutlinedField(amount, { amount = it.take(60) }, singleLine = true, label = { Text(tr("Amount")) }, modifier = Modifier.padding(top = 8.dp).fillMaxWidth())
        Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PaperButton(tr("Save"), selected = true) {
                if (text.isNotBlank()) onSave(item.copy(text = text.trim(), amount = amount.trim()))
            }
            if (!material) PaperButton(tr("Make it a task"), onClick = onTask)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDelete) { Text(tr("Delete"), color = paper.danger) }
        }
    }
}

/** A sheet from the bottom of the screen, like the task editor's. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProjectSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = LocalPaper.current.surface,
    ) {
        Column(
            Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
            content = content,
        )
    }
}

// ---------- Pictures ----------

private sealed interface Loaded {
    data object Waiting : Loaded
    data object Failed : Loaded
    data class Ready(val bitmap: ImageBitmap) : Loaded
}

/** The picture, read no larger than about [max] pixels so a page full of them stays light. */
@Composable
private fun rememberPicture(from: PictureCache, id: Long, max: Int): Loaded {
    val context = LocalContext.current
    var state by remember(id) { mutableStateOf<Loaded>(Loaded.Waiting) }
    LaunchedEffect(id) {
        val bytes = from.bytes(context, Tudu.api, id)
        state = withContext(Dispatchers.Default) {
            bytes?.let {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(it, 0, it.size, o)
                var sample = 1
                while (minOf(o.outWidth, o.outHeight) / (sample * 2) >= max) sample *= 2
                BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }?.let { Loaded.Ready(it.asImageBitmap()) } ?: Loaded.Failed
        }
    }
    return state
}

@Composable
internal fun Thumb(from: PictureCache, id: Long, caption: String, modifier: Modifier, onOpen: () -> Unit) {
    val paper = LocalPaper.current
    Box(
        modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(paper.surface2)
            .border(1.dp, paper.border, RoundedCornerShape(10.dp)).clickable(onClickLabel = tr("Open picture"), onClick = onOpen),
        contentAlignment = Alignment.Center,
    ) {
        when (val p = rememberPicture(from, id, 360)) {
            is Loaded.Ready -> Image(p.bitmap, caption.ifEmpty { tr("Picture") }, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            Loaded.Failed -> Text(tr("Not loaded"), style = Type.small, color = paper.muted)
            Loaded.Waiting -> {}
        }
        if (caption.isNotEmpty()) Text(
            caption, style = Type.small, color = paper.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(paper.surface.copy(alpha = 0.88f)).padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}

/** A picture up close, with its caption and a way to delete it. */
@Composable
internal fun PictureSheet(
    from: PictureCache, id: Long, captionNow: String, save: suspend (caption: String) -> Unit, delete: suspend () -> Unit, onDismiss: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var caption by remember(id) { mutableStateOf(captionNow) }
    var confirm by remember(id) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun send(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
                onDismiss()
            } catch (e: java.io.IOException) {
                Toast.makeText(context, tr("Couldn't reach your server"), Toast.LENGTH_SHORT).show()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: tr("That didn't work"), Toast.LENGTH_SHORT).show()
            } finally {
                busy = false
            }
        }
    }

    ProjectSheet(onDismiss) {
        when (val p = rememberPicture(from, id, 1200)) {
            is Loaded.Ready -> Image(
                p.bitmap, captionNow.ifEmpty { tr("Picture") }, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp).clip(RoundedCornerShape(8.dp)),
            )
            Loaded.Failed -> Text(tr("This picture needs a connection the first time it's shown."), style = Type.body, color = paper.muted)
            Loaded.Waiting -> Text(tr("Loading…"), style = Type.body, color = paper.muted)
        }
        EmojiOutlinedField(caption, { caption = it.take(300) }, label = { Text(tr("Caption")) }, modifier = Modifier.padding(top = 10.dp).fillMaxWidth())
        Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            PaperButton(tr("Done"), selected = true) {
                if (caption.trim() == captionNow) onDismiss()
                else send { save(caption.trim()) }
            }
            Spacer(Modifier.weight(1f))
            TextButton(enabled = !busy, onClick = {
                if (!confirm) confirm = true
                else send {
                    delete()
                    from.forget(context, id)
                }
            }) { Text(if (confirm) tr("Tap again to delete") else tr("Delete"), color = paper.danger) }
        }
    }
}

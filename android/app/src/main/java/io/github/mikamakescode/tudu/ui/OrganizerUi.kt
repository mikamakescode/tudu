package io.github.mikamakescode.tudu.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.COLUMNS
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.FLOORS
import io.github.mikamakescode.tudu.data.FoundIdeas
import io.github.mikamakescode.tudu.data.HomeStarters
import io.github.mikamakescode.tudu.data.HomeState
import io.github.mikamakescode.tudu.data.LEAVING
import io.github.mikamakescode.tudu.data.NARROWEST
import io.github.mikamakescode.tudu.data.NewPlace
import io.github.mikamakescode.tudu.data.Organizer
import io.github.mikamakescode.tudu.data.PlacePicture
import io.github.mikamakescode.tudu.data.PlacePictures
import io.github.mikamakescode.tudu.data.SortBox
import io.github.mikamakescode.tudu.data.SortPlan
import io.github.mikamakescode.tudu.data.StorageIdea
import io.github.mikamakescode.tudu.data.StoragePlace
import io.github.mikamakescode.tudu.data.StoredThing
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.TALLEST
import io.github.mikamakescode.tudu.data.TRAITS
import io.github.mikamakescode.tudu.data.Verdict
import io.github.mikamakescode.tudu.data.leavingText
import io.github.mikamakescode.tudu.data.splitNames
import io.github.mikamakescode.tudu.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The page of the Organizer tab that goes through the whole house. Otherwise a page is a place's id, or null for the home. */
const val OVERHAUL = "overhaul"

/** A short message at the bottom of the screen, from any thread. */
private fun say(context: Context, text: String) {
    Tudu.scope.launch(Dispatchers.Main) { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
}

/** Something to do on the server, with the reason shown when it fails. */
private class Doing(private val context: Context, private val scope: CoroutineScope) {
    fun run(call: suspend () -> HomeState, then: () -> Unit = {}) {
        scope.launch {
            val error = Organizer.change(call)
            if (error == null) then() else say(context, error)
        }
    }

    fun send(method: String, path: String, vararg fields: Pair<String, Any?>, then: () -> Unit = {}) =
        run({ Tudu.api.organize(method, path, if (fields.isEmpty()) null else body(*fields)) }, then)
}

@Composable
private fun rememberDoing(): Doing {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember { Doing(context, scope) }
}

@Composable
fun OrganizerPages(
    page: String?, status: SyncStatus, pending: Int, actions: Actions,
    sayUndo: (String, () -> Unit) -> Unit, onOpen: (String?) -> Unit, onSettings: () -> Unit,
) {
    val home by Organizer.home.collectAsState()
    var starters by remember { mutableStateOf(HomeStarters()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        // Offline, the home kept on the phone will do.
        error = Organizer.sync(Tudu.api)
        runCatching { starters = Tudu.api.homeStarters() }
    }
    val offline = error.takeIf { home.places.isEmpty() && home.things.isEmpty() }
    val place = page?.toLongOrNull()?.let(home::place)
    when {
        page == OVERHAUL -> OverhaulPage(home, status, pending, sayUndo, onOpen, onSettings)
        // A new page for every place, so nothing half-written follows along.
        place != null -> androidx.compose.runtime.key(place.id) { PlacePage(home, place, starters.spots, status, pending, actions, onOpen) }
        else -> HomePage(home, starters.rooms, offline, status, pending, onOpen, onSettings)
    }
}

/** The two halves of the tab, in place of its heading. */
@Composable
private fun OrganizerSwitch(overhaul: Boolean, onOpen: (String?) -> Unit) {
    PaperButton(tr("The home"), selected = !overhaul) { onOpen(null) }
    PaperButton(tr("Overhaul"), selected = overhaul) { onOpen(OVERHAUL) }
}

// ---------- The home ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomePage(home: HomeState, ideas: List<NewPlace>, error: String?, status: SyncStatus, pending: Int, onOpen: (String?) -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val doing = rememberDoing()
    var query by rememberSaveable { mutableStateOf("") }
    var adding by remember { mutableStateOf<NewPlace?>(null) }
    var picking by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf<StoredThing?>(null) }
    val sorter = rememberSorter()
    val rooms = home.inside(null)
    val loose = home.thingsIn(null).filter { it.leaving.isEmpty() }
    val lent = home.things.filter { it.lent_to.isNotEmpty() }

    var arranger by remember { mutableStateOf<Arranger?>(null) }
    val list = rememberLazyListState()
    BackHandler(arranger != null) { arranger = null }

    Page(status, pending, list, overlay = {
        arranger?.let { a ->
            ArrangeBar(a, home, onCancel = { arranger = null }) {
                doing.run({ Tudu.api.arrangeHouse(a.spots.filter { home.place(it.id) != null }) }) { arranger = null }
            }
        }
    }) {
        // Arranging needs the whole page for the house.
        arranger?.let { a ->
            item("house") { Box(Modifier.padding(top = ARRANGE_TOP)) { House(home, rooms, a, list) {} } }
            return@Page
        }
        item("top") { TopButtons(left = { OrganizerSwitch(false, onOpen) }, onSettings = onSettings) }
        item("head") {
            Column(Modifier.padding(top = 4.dp, bottom = 8.dp, end = 8.dp)) {
                if (home.places.isEmpty() && home.things.isEmpty()) Text(tr("Where everything in the house is, and where it could go."), style = Type.small, color = paper.muted)
                else OutlinedTextField(query, { query = it.take(80) }, label = { Text(tr("Where is…")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 6.dp)) }
            }
        }
        if (query.isNotBlank()) {
            val (things, places) = home.search(query)
            if (things.isEmpty() && places.isEmpty()) item("none") { Text(tr("Nothing found. Is it written down under another name?"), style = Type.body, color = paper.muted) }
            items(things.take(60), key = { "f${it.id}" }) { ThingRow(it, home, where = true) { changing = it } }
            if (places.isNotEmpty()) item("fp") { SectionHead(tr("Places")) }
            items(places.take(30), key = { "fp${it.id}" }) { p -> PlaceRow(p, home.path(p.id), home.countText(p.id)) { onOpen("${p.id}") } }
            return@Page
        }
        if (rooms.isNotEmpty()) item("house") { House(home, rooms, onOpen = { onOpen("${it.id}") }) }
        item("room") {
            if (rooms.isNotEmpty() && !picking) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton(tr("+ Room")) { picking = true }
                PaperButton(tr("Arrange rooms")) { arranger = Arranger(rooms) }
            }
            else Column(Modifier.padding(end = 8.dp)) {
                Text(if (rooms.isEmpty()) tr("Which room do you want to start with?") else tr("Which room?"), style = Type.title.copy(fontSize = 19.sp, lineHeight = 24.sp), color = paper.text, modifier = Modifier.padding(vertical = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ideas.filter { i -> rooms.none { it.name.equals(i.name, ignoreCase = true) } }.forEach { i -> PaperButton("${i.icon} ${i.name}") { adding = i; picking = false } }
                    PaperButton(tr("✏️ Something else")) { adding = NewPlace(""); picking = false }
                    if (rooms.isNotEmpty()) TextButton(onClick = { picking = false }) { Text(tr("Cancel"), color = paper.text) }
                }
            }
        }
        item("loose") {
            Column(Modifier.padding(end = 8.dp)) {
                SectionHead(if (loose.isEmpty()) tr("No place yet") else tr("No place yet · {n}", "n" to loose.size))
                Text(tr("Write down what lies around, with a comma between things. Then sort it: what goes in the same box, and where that box goes."), style = Type.small, color = paper.muted)
                AddThings(doing, null)
                if (loose.isNotEmpty() && !sorter.open) {
                    if (home.ai) PaperButton(tr("✨ Sort into boxes"), selected = true) { sorter.start() }
                    else Text(tr("Sorting into boxes needs your AI server. Until then, tap a thing to give it a place."), style = Type.small, color = paper.muted)
                }
            }
        }
        boxPlan(sorter, loose, home, doing)
        items(loose, key = { "t${it.id}" }) { ThingRow(it, home) { changing = it } }
        if (lent.isNotEmpty()) item("lent") { SectionHead(tr("Lent out")) }
        items(lent, key = { "l${it.id}" }) { ThingRow(it, home, where = true) { changing = it } }
    }
    adding?.let { PlaceDialog(home, null, null, it) { adding = null } }
    changing?.let { ThingDialog(it, home) { changing = null } }
}

/** Over the house while its rooms are arranged: what to do with the chosen room, and Save. */
@Composable
private fun ArrangeBar(a: Arranger, home: HomeState, onCancel: () -> Unit, onSave: () -> Unit) {
    val paper = LocalPaper.current
    val s = a.picked
    Column(
        Modifier.padding(8.dp).widthIn(max = 640.dp).fillMaxWidth().shadow(6.dp, RoundedCornerShape(12.dp)).background(paper.surface).clickable(enabled = false) {}.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmojiText(home.place(s?.id)?.name ?: tr("Arrange rooms"), style = Type.title.copy(fontSize = 18.sp, lineHeight = 22.sp), color = paper.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text(tr("Cancel"), color = paper.text) }
            TextButton(onClick = onSave) { Text(tr("Save"), color = paper.accent) }
        }
        if (s == null) Text(tr("Hold a room and drag it to where it is. Drag its corner to change the size, or tap the room and type it."), style = Type.small, color = paper.muted)
        else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Step(tr("Width"), tr("Width, {from} to {to}", "from" to NARROWEST, "to" to COLUMNS), tr("Narrower"), tr("Wider"), s.wide, NARROWEST..COLUMNS, { a.resize(s, it, 0) }) { a.size(s, it, s.high) }
            Step(tr("Height"), tr("Height, {from} to {to}", "from" to 1, "to" to TALLEST), tr("Less tall"), tr("Taller"), s.high, 1..TALLEST, { a.resize(s, 0, it) }) { a.size(s, s.wide, it) }
            Spacer(Modifier.weight(1f))
            Box {
                var open by remember { mutableStateOf(false) }
                TextButton(onClick = { open = true }) { Text(tr(FLOORS.getValue(s.floor)) + " ▾", color = paper.text, maxLines = 1) }
                DropdownMenu(open, onDismissRequest = { open = false }) {
                    FLOORS.forEach { (key, label) -> DropdownMenuItem(text = { Text(tr(label), style = Type.body) }, onClick = { open = false; a.toFloor(s, key) }) }
                }
            }
        }
    }
}

/** A number to type, with − and + beside it. */
@Composable
private fun Step(label: String, name: String, less: String, more: String, value: Int, sizes: IntRange, onStep: (Int) -> Unit, onType: (Int) -> Unit) {
    val paper = LocalPaper.current
    @Composable
    fun Sign(sign: String, name: String, can: Boolean, onClick: () -> Unit) = Box(
        Modifier.size(34.dp, 36.dp).clip(RoundedCornerShape(8.dp)).clickable(can, onClick = onClick).semantics { contentDescription = name }, contentAlignment = Alignment.Center,
    ) { Text(sign, style = Type.title.copy(fontSize = 22.sp), color = if (can) paper.text else paper.muted.copy(alpha = 0.5f)) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = Type.small, color = paper.muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Sign("−", less, value > sizes.first) { onStep(-1) }
            // One digit: what is typed takes the place of what was there.
            BasicTextField(
                TextFieldValue("$value", TextRange(1)),
                { new -> new.text.filter(Char::isDigit).let { if (it.length > 1) it.replaceFirst("$value", "") else it }.toIntOrNull()?.takeIf { it in sizes && it != value }?.let(onType) },
                singleLine = true, textStyle = Type.title.copy(fontSize = 17.sp, color = paper.text, textAlign = TextAlign.Center), cursorBrush = SolidColor(paper.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(32.dp).border(1.dp, paper.borderStrong, RoundedCornerShape(6.dp)).padding(vertical = 5.dp).semantics { contentDescription = name },
            )
            Sign("+", more, value < sizes.last) { onStep(1) }
        }
    }
}

// ---------- One place ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlacePage(home: HomeState, place: StoragePlace, ideas: List<NewPlace>, status: SyncStatus, pending: Int, actions: Actions, onOpen: (String?) -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val doing = rememberDoing()
    val id = place.id
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var through by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf<NewPlace?>(null) }
    var picking by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf<StoredThing?>(null) }
    var picture by remember { mutableStateOf<PlacePicture?>(null) }
    var sending by remember { mutableStateOf(false) }
    val sorter = rememberSorter()
    val decider = rememberQuestion<List<Verdict>>()
    // What was decided to stay, this time round.
    var kept by rememberSaveable { mutableStateOf(listOf<Long>()) }
    val finder = rememberQuestion<FoundIdeas>()
    val asker = remember { IdeaAsker(finder) }
    val spots = home.inside(id)
    val things = home.thingsIn(id)
    val pictures = home.pictures.filter { it.place_id == id }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        // Not tied to this page, so leaving it doesn't stop an upload halfway.
        if (uris.isNotEmpty()) Tudu.scope.launch(Dispatchers.Main) {
            sending = true
            for (uri in uris) {
                val error = readPicture(context, uri, 2000)?.let { jpeg -> Organizer.change { Tudu.api.addPlacePicture(id, jpeg) } ?: "" } ?: tr("Couldn't read the picture")
                if (error.isNotEmpty()) {
                    say(context, error)
                    break
                }
            }
            sending = false
        }
    }
    fun up() = onOpen(place.parent_id?.toString())
    fun toTask(i: StorageIdea) {
        val notes = listOfNotNull(i.text.ifEmpty { null }, i.buy.ifEmpty { null }?.let { tr("To get: {buy}", "buy" to it) }).joinToString("\n\n")
        actions.add(fields("title" to "${i.title} (${home.path(id)})", "notes" to notes))
        say(context, tr("It is a task now, under Someday in Today"))
    }

    Page(status, pending) {
        item("top") {
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = ::up)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    place.parent_id?.let { EmojiText(home.path(it), style = Type.small, color = paper.muted) }
                    EmojiText(place.icon.ifEmpty { if (place.parent_id == null) "🚪" else "📦" } + " " + place.name, style = Type.title.copy(fontSize = 24.sp, lineHeight = 29.sp), color = paper.text)
                }
            }
        }
        item("head") {
            Column(Modifier.padding(top = 6.dp, end = 8.dp)) {
                val facts = place.facts()
                if (facts.isNotEmpty()) Text(facts, style = Type.small, color = paper.muted)
                if (place.note.isNotEmpty()) EmojiText(place.note, style = Type.body, color = paper.text)
                val tidied = place.isTidied()
                if (tidied) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("✓ " + tr("Gone through on {day}", "day" to shortDay(place.tidied_on)), style = Type.small, color = paper.muted)
                    TextButton(onClick = { doing.send("PUT", "places/$id/tidied", "done" to false) { Tudu.syncSoon(context) } }) { Text(tr("Not done after all"), style = Type.small, color = paper.text) }
                } else if (place.planned_on != null) Text(tr("Planned for {day}", "day" to shortDay(place.planned_on)), style = Type.small, color = paper.muted)
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!tidied && !through) PaperButton(tr("Go through it"), selected = true) { through = true }
                    if (home.ai && !asker.open) PaperButton(tr("✨ Storage ideas")) { asker.open = true }
                    PaperButton(tr("Change")) { editing = true }
                    PaperButton(tr("Delete…")) { deleting = true }
                }
            }
        }
        if (through) goThrough(
            home, things, kept, decider, doing, id,
            choose = { t, to ->
                kept = if (to.isEmpty()) (kept - t.id) + t.id else kept - t.id
                if (t.leaving != to) doing.send("PATCH", "things/${t.id}", "leaving" to to)
            },
            onLater = { through = false },
        ) {
            doing.send("PUT", "places/$id/tidied", "done" to true) {
                through = false
                Tudu.syncSoon(context)
                say(context, tr("{place} is done. Well done!", "place" to MyEmoji.plainText(context, home.path(id))))
            }
        }
        storageIdeas(home, id, asker, pictures.isNotEmpty(), doing, ::toTask)
        item("spots") {
            Column(Modifier.padding(end = 8.dp)) {
                HeadWithButton(tr("Spots and boxes in it"), tr("+ Spot or box")) { picking = !picking }
                if (picking) FlowRow(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ideas.forEach { i -> PaperButton("${i.icon} ${i.name}") { adding = i; picking = false } }
                    PaperButton(tr("✏️ Something else")) { adding = NewPlace(""); picking = false }
                }
            }
        }
        items(spots, key = { "s${it.id}" }) { s -> PlaceRow(s, s.name, home.countText(s.id) + if (s.isTidied()) " · ✓" else "") { onOpen("${s.id}") } }
        if (!through) {
            item("things") {
                Column(Modifier.padding(end = 8.dp)) {
                    val title = if (things.isEmpty()) tr("What is in it") else tr("What is in it · {n}", "n" to things.size)
                    if (things.size > 1 && home.ai && !sorter.open) HeadWithButton(title, tr("✨ Sort into boxes")) { sorter.start() } else SectionHead(title)
                    AddThings(doing, id)
                }
            }
            boxPlan(sorter, things, home, doing)
            items(things, key = { "t${it.id}" }) { ThingRow(it, home) { changing = it } }
        }
        item("pictures") { HeadWithButton(tr("Pictures"), if (sending) tr("Adding…") else tr("+ Picture")) { if (!sending) pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
        items(pictures.chunked(3), key = { "pic${it.first().id}" }) { row ->
            Row(Modifier.padding(end = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { img -> Thumb(PlacePictures, img.id, img.caption, Modifier.weight(1f)) { picture = img } }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    if (editing) PlaceDialog(home, place, place.parent_id, null) { editing = false }
    adding?.let { PlaceDialog(home, null, id, it) { adding = null } }
    changing?.let { ThingDialog(it, home) { changing = null } }
    if (deleting) {
        val where = place.parent_id?.let { tr("What is in it moves to {place}.", "place" to home.path(it)) } ?: tr("What is in it stays in Tudu, without a place.")
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { EmojiText(tr("Delete {name}?", "name" to place.name)) },
            text = { EmojiText(where + " " + tr("Its pictures and ideas are deleted. This can't be undone.")) },
            confirmButton = { TextButton(onClick = { deleting = false; doing.send("DELETE", "places/$id") { up() } }) { Text(tr("Delete"), color = paper.danger) } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(tr("Cancel")) } },
        )
    }
    picture?.let { img ->
        // The sheet says why when something goes wrong.
        suspend fun change(call: suspend () -> HomeState) = Organizer.change(call)?.let { throw IllegalStateException(it) } ?: Unit
        PictureSheet(
            PlacePictures, img.id, img.caption,
            save = { change { Tudu.api.organize("PATCH", "pictures/${img.id}", body("caption" to it)) } },
            delete = { change { Tudu.api.organize("DELETE", "pictures/${img.id}") } },
        ) { picture = null }
    }
}

// ---------- Going through a place ----------

/** Every thing in the place stays, or is donated, sold or tossed. */
@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.goThrough(
    home: HomeState, things: List<StoredThing>, kept: List<Long>, decider: Question<List<Verdict>>, doing: Doing, place: Long,
    choose: (StoredThing, String) -> Unit, onLater: () -> Unit, onDone: () -> Unit,
) {
    item("go-head") {
        val paper = LocalPaper.current
        Column(Modifier.padding(end = 8.dp)) {
            SectionHead(tr("Go through it"))
            listOf(
                tr("Take everything out and wipe the place clean."),
                tr("Write down what you find, and choose for each thing."),
                tr("Put back only what stays. The rest goes to its pile in Overhaul."),
            ).forEachIndexed { i, step -> Text("${i + 1}. $step", style = Type.body, color = paper.text, modifier = Modifier.padding(bottom = 4.dp)) }
            AddThings(doing, place, placeholder = tr("What do you find? Scarves, old phone, batteries"))
        }
    }
    items(things, key = { "go${it.id}" }) { t ->
        val paper = LocalPaper.current
        val now = t.leaving.ifEmpty { if (t.id in kept) "keep" else "" }
        val hint = decider.answer?.find { it.thing_id == t.id }.takeIf { now.isEmpty() }
        Column(Modifier.fillMaxWidth().padding(top = 10.dp, end = 8.dp)) {
            EmojiText(t.name, style = Type.body, color = paper.text)
            hint?.let { Text("✨ ${leavingText(it.leaving)}. ${it.why}", style = Type.small, color = paper.muted) }
            StayOrGo(now) { choose(t, it) }
            HorizontalDivider(Modifier.padding(top = 8.dp), color = paper.rule)
        }
    }
    item("go-end") {
        val paper = LocalPaper.current
        val open = things.filter { it.leaving.isEmpty() && it.id !in kept }
        Column(Modifier.padding(top = 10.dp, end = 8.dp)) {
            decider.error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(bottom = 8.dp)) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (home.ai && open.isNotEmpty()) PaperButton(if (decider.busy) tr("Thinking… this can take a minute or two") else tr("✨ Help me decide")) {
                    val before = decider.answer.orEmpty()
                    // The newest opinion on a thing counts.
                    decider.ask { Tudu.api.decideThings(body("thing_ids" to open.map { it.id }, "wish" to "")).verdicts + before }
                }
                PaperButton(tr("This place is done"), selected = true, onClick = onDone)
                PaperButton(tr("Later"), onClick = onLater)
            }
        }
    }
}

/** Keep, donate, sell or toss. [now] is "keep", one of [LEAVING], or "" while nothing is chosen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StayOrGo(now: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PaperChip("🏠 " + tr("Keep"), now == "keep") { onPick("") }
        LEAVING.forEach { (key, icon, label) -> PaperChip("$icon ${tr(label)}", now == key) { onPick(key) } }
    }
}

// ---------- Asking the AI ----------

/** One question to the person's own AI: busy while it thinks, then the answer or what went wrong. */
private class Question<T>(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var answer by mutableStateOf<T?>(null)

    fun ask(call: suspend () -> T) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                answer = call()
            } catch (e: CancellationException) {
                throw e
            } catch (_: java.io.IOException) {
                error = tr("Couldn't reach the server")
            } catch (e: Exception) {
                error = e.message ?: tr("That didn't work")
            } finally {
                busy = false
            }
        }
    }
}

@Composable
private fun <T> rememberQuestion(): Question<T> {
    val scope = rememberCoroutineScope()
    return remember { Question(scope) }
}

/** What goes in the same box, and where that box goes. Nothing moves until the person says so. */
private class Sorter(private val scope: CoroutineScope, val asking: Question<SortPlan>) {
    var open by mutableStateOf(false)
    var wish by mutableStateOf("")
    var busy by mutableStateOf(false)

    fun start() {
        open = true
        asking.answer = null
        asking.error = null
    }

    fun put(i: Int, box: SortBox?) {
        val plan = asking.answer ?: return
        val boxes = if (box == null) plan.boxes.filterIndexed { n, _ -> n != i } else plan.boxes.mapIndexed { n, b -> if (n == i) box else b }
        asking.answer = plan.copy(boxes = boxes)
        if (boxes.isEmpty()) open = false
    }

    /** Puts these boxes where they go, one after the other, until one fails. */
    fun accept(boxes: List<SortBox>, onError: (String) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            for (b in boxes) {
                val fields = if (b.straight) body("thing_ids" to b.thing_ids, "into" to b.place_id)
                else body("thing_ids" to b.thing_ids, "name" to b.name.trim(), "icon" to b.icon, "note" to b.tip, "parent_id" to b.place_id)
                val error = Organizer.change { Tudu.api.organize("POST", "pack", fields) }
                if (error != null) {
                    onError(error)
                    break
                }
                asking.answer?.boxes?.indexOf(b)?.takeIf { it >= 0 }?.let { put(it, null) }
            }
            busy = false
        }
    }
}

@Composable
private fun rememberSorter(): Sorter {
    val scope = rememberCoroutineScope()
    val asking = rememberQuestion<SortPlan>()
    return remember { Sorter(scope, asking) }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.boxPlan(s: Sorter, things: List<StoredThing>, home: HomeState, doing: Doing) {
    if (!s.open) return
    val plan = s.asking.answer
    fun ask() = s.asking.ask { Tudu.api.sortThings(body("thing_ids" to things.map { it.id }, "wish" to s.wish)) }
    item("sort-head") {
        val paper = LocalPaper.current
        if (plan == null) PaperCard {
            CardTitle(tr("What goes together, and where?"))
            Text(
                if (things.size == 1) tr("Your AI finds a place for it, among the places you wrote down.")
                else tr("Your AI sorts {n} things into boxes and picks where each box goes, among the places you wrote down. Nothing moves until you say so.", "n" to things.size),
                style = Type.small, color = paper.muted,
            )
            EmojiOutlinedField(
                s.wish, { s.wish = it.take(1000) }, label = { Text(tr("Anything it should know?")) },
                placeholder = { Text(tr("We use the camping things every month. Nothing heavy in the attic.")) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
            s.asking.error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(bottom = 8.dp)) }
            if (s.asking.busy) Text(tr("Thinking… this can take a minute or two"), style = Type.body, color = paper.muted, modifier = Modifier.padding(vertical = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!s.asking.busy) PaperButton(tr("Sort them"), selected = true) { if (things.isNotEmpty()) ask() }
                PaperButton(tr("Cancel")) { s.open = false }
            }
        } else Column(Modifier.padding(top = 10.dp, bottom = 8.dp, end = 8.dp)) {
            CardTitle(tr("What goes together, and where?"))
            if (plan.summary.isNotEmpty()) Text(plan.summary, style = Type.body, color = paper.text)
        }
    }
    if (plan == null) return
    plan.boxes.forEachIndexed { i, b ->
        item("box$i") {
            val paper = LocalPaper.current
            val context = LocalContext.current
            PaperCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiIcon(b.icon, 24.sp)
                    Spacer(Modifier.width(10.dp))
                    if (b.straight) CardTitle(b.name)
                    else EmojiOutlinedField(b.name, { s.put(i, b.copy(name = it.take(80))) }, label = { Text(tr("Name of the box")) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                FlowRow(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    b.thing_ids.forEach { id ->
                        val name = home.things.find { it.id == id }?.name ?: ""
                        Pill(null, "$name ×", Modifier.semantics { contentDescription = tr("Leave out {name}", "name" to name) }) { s.put(i, b.copy(thing_ids = b.thing_ids - id)) }
                    }
                }
                val how = listOf(false to tr("In a new box, which goes in"), true to tr("Straight into"))
                Choice(how.first { it.first == b.straight }.second, how) { s.put(i, b.copy(straight = it)) }
                Spacer(Modifier.height(8.dp))
                PlacePick(home, b.place_id, none = tr("Pick a place")) { s.put(i, b.copy(place_id = it)) }
                if (b.why.isNotEmpty()) Text(b.why, style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 8.dp))
                if (b.tip.isNotEmpty()) EmojiText("💡 ${b.tip}", style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (b.ready) PaperButton(tr("Do this"), selected = true) {
                        s.accept(listOf(b)) { say(context, it) }
                    }
                    PaperButton(tr("No thanks")) { s.put(i, null) }
                }
            }
        }
    }
    item("sort-end") {
        val paper = LocalPaper.current
        val context = LocalContext.current
        Column(Modifier.padding(bottom = 12.dp, end = 8.dp)) {
            val left = plan.left.size
            if (left > 0) Text(if (left == 1) tr("It left 1 thing out. That one stays where it is.") else tr("It left {n} things out. Those stay where they are.", "n" to left), style = Type.small, color = paper.muted, modifier = Modifier.padding(bottom = 8.dp))
            s.asking.error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(bottom = 8.dp)) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (plan.boxes.count { it.ready } > 1) PaperButton(tr("Do all of it"), selected = true) {
                    s.accept(plan.boxes.filter { it.ready }) { say(context, it) }
                }
                PaperButton(if (s.asking.busy) tr("Thinking…") else tr("Try again")) { ask() }
                PaperButton(tr("Close")) { s.open = false }
            }
        }
    }
}

// ---------- Storage ideas ----------

private class IdeaAsker(val asking: Question<FoundIdeas>) {
    var open by mutableStateOf(false)
    var wish by mutableStateOf("")
    var budget by mutableStateOf("little")
    var look by mutableStateOf(true)

    fun drop(i: StorageIdea) {
        asking.answer = asking.answer?.let { it.copy(ideas = it.ideas - i) }
    }
}

/** The ideas that were kept for a place, and new ones from the person's own AI. */
@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.storageIdeas(home: HomeState, place: Long, a: IdeaAsker, pictures: Boolean, doing: Doing, toTask: (StorageIdea) -> Unit) {
    val kept = home.ideas.filter { it.place_id == place }.sortedBy { it.done }
    if (kept.isEmpty() && !a.open) return
    item("ideas") { SectionHead(tr("Storage ideas")) }
    items(kept, key = { tickKey("idea", it.id, it.done) }) { i ->
        val paper = LocalPaper.current
        Row(Modifier.fillMaxWidth().padding(end = 8.dp)) {
            TickBox(i.done, 0, Modifier.semantics { contentDescription = i.title }) { doing.send("PATCH", "ideas/${i.id}", "done" to !i.done) }
            Column(Modifier.weight(1f).padding(start = 4.dp, top = 10.dp, bottom = 6.dp)) {
                EmojiText(i.title, style = Type.body, color = if (i.done) paper.muted else paper.text)
                if (!i.done) {
                    EmojiText(i.text, style = Type.small, color = paper.muted)
                    if (i.buy.isNotEmpty()) Text(tr("To get: {buy}", "buy" to i.buy), style = Type.small, color = paper.text, modifier = Modifier.padding(top = 4.dp))
                }
                Row {
                    if (!i.done) TextButton(onClick = { toTask(i) }) { Text(tr("Make it a task"), style = Type.small, color = paper.text) }
                    TextButton(onClick = { doing.send("DELETE", "ideas/${i.id}") }) { Text(tr("Delete"), style = Type.small, color = paper.danger) }
                }
            }
        }
    }
    if (!a.open) return
    item("ask-ideas") {
        val paper = LocalPaper.current
        PaperCard {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("free" to tr("With what I have"), "little" to tr("A few cheap things"), "any" to tr("Bigger changes too")).forEach { (key, label) -> PaperChip(label, a.budget == key) { a.budget = key } }
            }
            EmojiOutlinedField(
                a.wish, { a.wish = it.take(1000) }, label = { Text(tr("What bothers you about it?")) },
                placeholder = { Text(tr("Shoes everywhere, and I rent, so no drilling.")) }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            )
            if (pictures) PaperChip(tr("Look at my newest picture of it"), a.look) { a.look = !a.look }
            else Text(tr("With a picture and the size of the place, the ideas fit better."), style = Type.small, color = paper.muted)
            a.asking.error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 6.dp)) }
            if (a.asking.busy) Text(tr("Thinking… this can take a minute or two"), style = Type.body, color = paper.muted, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!a.asking.busy) PaperButton(if (a.asking.answer?.ideas.isNullOrEmpty()) tr("Give me ideas") else tr("More ideas"), selected = true) {
                    a.asking.ask { Tudu.api.storageIdeas(body("place_id" to place, "wish" to a.wish, "budget" to a.budget, "look" to (pictures && a.look))) }
                }
                PaperButton(tr("Close")) { a.open = false; a.asking.answer = null }
            }
        }
    }
    val found = a.asking.answer?.ideas.orEmpty()
    if (found.isNotEmpty()) a.asking.answer?.summary?.takeIf { it.isNotEmpty() }?.let { item("ideas-sum") { Text(it, style = Type.body, color = LocalPaper.current.text, modifier = Modifier.padding(bottom = 10.dp, end = 8.dp)) } }
    items(found) { i ->
        val paper = LocalPaper.current
        PaperCard {
            CardTitle(i.title)
            EmojiText(i.text, style = Type.body, color = paper.text)
            if (i.buy.isNotEmpty()) Text(tr("To get: {buy}", "buy" to i.buy), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton(tr("Keep"), selected = true) { doing.send("POST", "ideas", "place_id" to place, "title" to i.title, "text" to i.text, "buy" to i.buy) { a.drop(i) } }
                PaperButton(tr("Make it a task")) { toTask(i); a.drop(i) }
                PaperButton(tr("No thanks")) { a.drop(i) }
            }
        }
    }
}

// ---------- The overhaul ----------

@Composable
private fun OverhaulPage(home: HomeState, status: SyncStatus, pending: Int, sayUndo: (String, () -> Unit) -> Unit, onOpen: (String?) -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val doing = rememberDoing()
    val today = Dates.today()
    var planning by remember { mutableStateOf(false) }
    val turns = home.turns()
    val done = turns.count { it.isTidied(today) }
    // What is planned comes first, by its day; what is done last.
    val list = turns.sortedWith(compareBy({ it.isTidied(today) }, { it.planned_on ?: "9999" }))
    fun gone(ids: List<Long>) = doing.send("POST", "gone", "thing_ids" to ids, "gone" to true) {
        sayUndo(if (ids.size == 1) tr("Out of the house!") else tr("{n} things out of the house!", "n" to ids.size)) { doing.send("POST", "gone", "thing_ids" to ids, "gone" to false) }
    }

    Page(status, pending) {
        item("top") { TopButtons(left = { OrganizerSwitch(true, onOpen) }, onSettings = onSettings) }
        item("head") {
            Column(Modifier.padding(top = 4.dp, end = 8.dp)) {
                Text(tr("The whole house, one place at a time: what stays, and what is donated, sold or tossed."), style = Type.small, color = paper.muted, modifier = Modifier.padding(bottom = 10.dp))
                if (turns.isEmpty()) {
                    Text(tr("Start with the rooms and the closets and cupboards in them."), style = Type.body, color = paper.text, modifier = Modifier.padding(bottom = 8.dp))
                    PaperButton(tr("The home"), selected = true) { onOpen(null) }
                }
            }
        }
        if (turns.isNotEmpty()) {
            item("bar") {
                PaperCard {
                    CardTitle(tr("Overhaul {year}", "year" to today.year))
                    Text(tr("{done} of {all} places gone through", "done" to done, "all" to turns.size), style = Type.body, color = paper.text)
                    val bar = RoundedCornerShape(6.dp)
                    Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(12.dp).clip(bar).background(paper.rule).border(1.dp, paper.borderStrong, bar)) {
                        Box(Modifier.fillMaxWidth(done / turns.size.toFloat()).height(12.dp).background(FRESH))
                    }
                    Text(tr("Out of the house this year: {give} donated, {sell} sold, {toss} tossed.", "give" to home.gone.give, "sell" to home.gone.sell, "toss" to home.gone.toss), style = Type.small, color = paper.muted)
                }
            }
            item("places") {
                Box(Modifier.padding(end = 8.dp)) { if (done < turns.size) HeadWithButton(tr("Places"), tr("Plan them")) { planning = true } else SectionHead(tr("Places")) }
            }
            items(list, key = { "p${it.id}" }) { p ->
                val late = !p.isTidied(today) && (p.planned_on ?: "9999") < today.toString()
                val day = if (p.isTidied(today)) "✓ " + shortDay(p.tidied_on) else Dates.parse(p.planned_on)?.let { Dates.relative(it) } ?: ""
                PlaceRow(p, home.path(p.id), day, if (late) paper.danger else paper.muted) { onOpen("${p.id}") }
            }
        }
        LEAVING.forEach { (key, icon, label) ->
            val pile = home.things.filter { it.leaving == key }
            item("pile-$key") {
                Column(Modifier.padding(end = 8.dp)) {
                    val title = "$icon ${tr(label)}" + if (pile.isEmpty()) "" else " · ${pile.size}"
                    if (pile.size > 1) HeadWithButton(title, tr("All of it is gone")) { gone(pile.map { it.id }) } else SectionHead(title)
                    if (key == "toss") Text(tr("Batteries, electronics, paint and chemicals go to the recycling station, old medicine to the pharmacy."), style = Type.small, color = paper.muted)
                    AddThings(doing, null, key, tr("Bag of clothes, old lamp"))
                }
            }
            items(pile, key = { "g${it.id}" }) { t ->
                Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TickBox(false, 0, Modifier.semantics { contentDescription = tr("{name} is out of the house", "name" to t.name) }) { gone(listOf(t.id)) }
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        EmojiText(t.name, style = Type.body, color = paper.text)
                        if (t.place_id != null) EmojiText(home.path(t.place_id), style = Type.small, color = paper.muted)
                    }
                    TextButton(onClick = { doing.send("PATCH", "things/${t.id}", "leaving" to "") }) { Text(tr("Keep it after all"), style = Type.small, color = paper.text) }
                }
                HorizontalDivider(Modifier.padding(end = 8.dp), color = paper.rule)
            }
        }
    }
    if (planning) PlanDialog(home, turns.filter { !it.isTidied(today) }) { planning = false }
}

/** Spreads the places out over the coming days, each as a task on its own day. */
@Composable
private fun PlanDialog(home: HomeState, open: List<StoragePlace>, onDismiss: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    var picked by remember { mutableStateOf(open.filter { it.planned_on == null }.ifEmpty { open }.map { it.id }.toSet()) }
    var start by remember { mutableStateOf(Dates.today()) }
    var every by remember { mutableStateOf(7) }
    val chosen = open.map { it.id }.filter { it in picked }
    val last = start.plusDays((chosen.size - 1L) * every)
    HomeDialog(
        tr("Plan them"), chosen.isNotEmpty(), onDismiss, label = if (chosen.size == 1) tr("Plan 1 place") else tr("Plan {n} places", "n" to chosen.size),
        save = {
            Tudu.api.organize("POST", "plan", body("place_ids" to chosen, "start" to start, "every_days" to every)).also {
                Tudu.syncSoon(context)
                say(context, if (chosen.size == 1) tr("Planned. It shows up in Today on its day.") else tr("Planned. Each shows up in Today on its day."))
            }
        },
    ) {
        Text(tr("Each place becomes a task on its own day, in this order."), style = Type.small, color = paper.muted)
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("First one on"), style = Type.body, color = paper.text)
            PaperButton(Dates.relative(start)) { pickDate(context, start) { start = maxOf(it, Dates.today()) } }
        }
        Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("Then one"), style = Type.body, color = paper.text)
            val rhythms = listOf(1 to tr("Every day"), 3 to tr("Every {n} days", "n" to 3), 7 to tr("Every week"), 14 to tr("Every {n} weeks", "n" to 2), 30 to tr("Every {n} days", "n" to 30))
            Choice(rhythms.first { it.first == every }.second, rhythms) { every = it }
        }
        if (chosen.size > 1) Text(tr("The last one is on {day}.", "day" to "${Dates.shortMonthDay(last)} ${last.year}"), style = Type.small, color = paper.muted)
        open.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val path = home.path(p.id)
                TickBox(p.id in picked, 0, Modifier.semantics { contentDescription = path }) { picked = if (p.id in picked) picked - p.id else picked + p.id }
                EmojiText(path, style = Type.body, color = paper.text)
            }
        }
    }
}

// ---------- Small parts ----------

private fun shortDay(s: String?): String = Dates.parse(s)?.let { Dates.shortMonthDay(it) } ?: ""

@Composable
private fun CardTitle(text: String) = EmojiText(text, style = Type.title.copy(fontSize = 19.sp, lineHeight = 24.sp), color = LocalPaper.current.text)

@Composable
private fun PaperCard(content: @Composable ColumnScope.() -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 12.dp).clip(shape).background(paper.surface).border(BorderStroke(1.dp, paper.border), shape).padding(14.dp),
        content = content,
    )
}

/** A small rounded button for a name. */
@Composable
private fun Pill(icon: String?, text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(50)
    Row(modifier.clip(shape).border(1.dp, paper.borderStrong, shape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            EmojiIcon(icon, 14.sp)
            Spacer(Modifier.width(6.dp))
        }
        EmojiText(text, style = Type.label, color = paper.text)
    }
}

@Composable
private fun PlaceRow(p: StoragePlace, name: String, sub: String, subColor: androidx.compose.ui.graphics.Color = LocalPaper.current.muted, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Column(Modifier.fillMaxWidth().padding(end = 8.dp).clickable(onClick = onClick)) {
        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            EmojiIcon(p.icon.ifEmpty { if (p.parent_id == null) "🚪" else "📦" }, 20.sp)
            Spacer(Modifier.width(10.dp))
            EmojiText(name, Modifier.weight(1f), style = Type.body, color = paper.text)
            if (sub.isNotEmpty()) Text(sub, style = Type.small, color = subColor, modifier = Modifier.padding(start = 8.dp))
        }
        HorizontalDivider(color = paper.rule)
    }
}

/** One thing; tap it to change, move, lend or part with it. [where]: say also where it is. */
@Composable
private fun ThingRow(t: StoredThing, home: HomeState, where: Boolean = false, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Column(Modifier.fillMaxWidth().padding(end = 8.dp).clickable(onClickLabel = tr("Change or move"), onClick = onClick)) {
        Row(Modifier.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                EmojiText(t.name, style = Type.body, color = paper.text)
                if (where) EmojiText(if (t.place_id == null) tr("No place yet") else home.path(t.place_id), style = Type.small, color = paper.muted)
                if (t.note.isNotEmpty()) EmojiText(t.note, style = Type.small, color = paper.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (t.lent_to.isNotEmpty()) Text(
                    if (t.lent_on == null) tr("Lent to {name}", "name" to t.lent_to) else tr("Lent to {name} on {day}", "name" to t.lent_to, "day" to shortDay(t.lent_on)),
                    style = Type.small, color = paper.danger,
                )
            }
            LEAVING.find { it.first == t.leaving }?.let { (_, icon, label) -> Text("$icon ${tr(label)}", style = Type.small, color = paper.muted, modifier = Modifier.padding(start = 8.dp)) }
        }
        HorizontalDivider(color = paper.rule)
    }
}

/** A line to write things down, several at once with a comma between them. What is written stays until it is saved. */
@Composable
private fun AddThings(doing: Doing, place: Long?, leaving: String = "", placeholder: String = tr("Drill, tape measure, picture hooks")) {
    var text by rememberSaveable { mutableStateOf("") }
    val said = tr("Add things, with a comma between them")
    fun add() {
        val names = splitNames(text)
        val sent = text
        if (names.isNotEmpty()) doing.send("POST", "things", "names" to names, "place_id" to place, "leaving" to leaving) { if (text == sent) text = "" }
    }
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EmojiOutlinedField(
            text, { text = it.take(2000) }, placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            modifier = Modifier.weight(1f).semantics { contentDescription = said },
        )
        PaperButton(tr("Add"), onClick = ::add)
    }
}

/** Any place in the home, each under the one it's in. [not]: this place and what is inside it can't be picked. */
@Composable
private fun PlacePick(home: HomeState, value: Long?, none: String = tr("No place yet"), not: Long? = null, onPick: (Long?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        PaperButton((home.path(value).ifEmpty { none }) + " ▾") { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(none, style = Type.body) }, onClick = { open = false; onPick(null) })
            home.tree().filter { (p, _) -> not == null || home.way(p.id).none { it.id == not } }.forEach { (p, depth) ->
                DropdownMenuItem(
                    text = { EmojiText(p.icon.ifEmpty { if (depth == 0) "🚪" else "📦" } + " " + p.name, Modifier.padding(start = (depth * 18).dp), style = Type.body) },
                    onClick = { open = false; onPick(p.id) },
                )
            }
        }
    }
}

/** A dialog that saves on the server, and stays open with the reason when that fails. */
@Composable
private fun HomeDialog(
    title: String, ok: Boolean, onDismiss: () -> Unit, save: suspend () -> HomeState, label: String = tr("Save"),
    delete: (suspend () -> HomeState)? = null, sure: String = "", content: @Composable ColumnScope.() -> Unit,
) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun go(call: suspend () -> HomeState) {
        busy = true
        scope.launch {
            error = Organizer.change(call)
            busy = false
            if (error == null) onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (asking) tr("Are you sure?") else title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (asking) EmojiText(sure) else content()
                error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = {
            if (asking) TextButton(enabled = !busy, onClick = { delete?.let(::go) }) { Text(tr("Delete"), color = paper.danger) }
            else TextButton(enabled = ok && !busy, onClick = { go(save) }) { Text(if (busy) tr("Saving…") else label) }
        },
        dismissButton = {
            Row {
                if (delete != null && !asking) TextButton(enabled = !busy, onClick = { asking = true }) { Text(tr("Delete…"), color = paper.danger) }
                TextButton(onClick = { if (asking) asking = false else onDismiss() }) { Text(tr("Cancel")) }
            }
        },
    )
}

@Composable
private fun ThingDialog(t: StoredThing, home: HomeState, onDismiss: () -> Unit) {
    val paper = LocalPaper.current
    var name by remember { mutableStateOf(t.name) }
    var note by remember { mutableStateOf(t.note) }
    var lent by remember { mutableStateOf(t.lent_to) }
    var leaving by remember { mutableStateOf(t.leaving) }
    var place by remember { mutableStateOf(t.place_id) }
    HomeDialog(
        tr("Change or move"), name.isNotBlank(), onDismiss,
        save = { Tudu.api.organize("PATCH", "things/${t.id}", body("name" to name.trim(), "note" to note.trim(), "leaving" to leaving, "lent_to" to lent.trim(), "place_id" to place)) },
        delete = { Tudu.api.organize("DELETE", "things/${t.id}") }, sure = tr("Delete “{title}”? This can't be undone.", "title" to t.name),
    ) {
        EmojiOutlinedField(name, { name = it.take(120) }, label = { Text(tr("Name")) }, singleLine = true)
        Text(tr("Where it is"), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
        PlacePick(home, place) { place = it }
        Spacer(Modifier.height(8.dp))
        StayOrGo(leaving.ifEmpty { "keep" }) { leaving = it }
        EmojiOutlinedField(note, { note = it.take(1000) }, label = { Text(tr("Note")) }, placeholder = { Text(tr("What helps you find or recognise it")) })
        EmojiOutlinedField(lent, { lent = it.take(80) }, label = { Text(tr("Lent to")) }, placeholder = { Text(tr("Nobody")) }, singleLine = true, modifier = Modifier.padding(top = 6.dp))
    }
}

/** A new place inside [parent] (null: a room), made from [idea], or changing [place]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaceDialog(home: HomeState, place: StoragePlace?, parent: Long?, idea: NewPlace?, onDismiss: () -> Unit) {
    val paper = LocalPaper.current
    var inside by remember { mutableStateOf(parent) }
    var name by remember { mutableStateOf(place?.name ?: idea?.name ?: "") }
    var icon by remember { mutableStateOf(place?.icon ?: idea?.icon ?: "") }
    var note by remember { mutableStateOf(place?.note ?: "") }
    var width by remember { mutableStateOf(place?.width_cm?.toString() ?: "") }
    var height by remember { mutableStateOf(place?.height_cm?.toString() ?: "") }
    var depth by remember { mutableStateOf(place?.depth_cm?.toString() ?: "") }
    var traits by remember { mutableStateOf(place?.traits.orEmpty()) }
    var floor by remember { mutableStateOf(place?.floor ?: idea?.floor ?: "") }
    var more by remember { mutableStateOf(place != null) }
    fun size(s: String) = s.toIntOrNull()?.takeIf { it > 0 }
    HomeDialog(
        if (place != null) tr("Change") else if (parent == null) tr("New room") else tr("New spot or box"), name.isNotBlank(), onDismiss, label = if (place == null) tr("Add") else tr("Save"),
        save = {
            val f = body("name" to name.trim(), "icon" to icon, "note" to note.trim(), "traits" to traits, "parent_id" to inside, "width_cm" to size(width), "height_cm" to size(height), "depth_cm" to size(depth), *(if (inside == null && floor.isNotEmpty()) arrayOf("floor" to floor) else emptyArray()))
            if (place == null) Tudu.api.organize("POST", "places", f) else Tudu.api.organize("PATCH", "places/${place.id}", f)
        },
    ) {
        IconAndName(icon, if (inside == null) "🚪" else "📦", { icon = it }, name, tr("Name")) { name = it.take(80) }
        if (inside == null) {
            Text(tr("Where in the house?"), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FLOORS.forEach { (key, label) -> PaperChip(tr(label), floor == key) { floor = key } }
            }
        }
        if (!more) TextButton(onClick = { more = true }) { Text(tr("Size and more"), color = paper.text) }
        else {
            listOf(Triple(tr("Width in cm"), width) { s: String -> width = s }, Triple(tr("Height in cm"), height) { s: String -> height = s }, Triple(tr("Depth in cm"), depth) { s: String -> depth = s }).forEach { (label, value, set) ->
                EmojiOutlinedField(value, { set(it.filter(Char::isDigit).take(4)) }, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.padding(top = 6.dp))
            }
            Text(tr("The space inside. Storage ideas use it, so what they suggest fits."), style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TRAITS.forEach { (key, label) -> PaperChip(tr(label), key in traits) { traits = if (key in traits) traits - key else traits + key } }
            }
            EmojiOutlinedField(note, { note = it.take(1000) }, label = { Text(tr("Note")) })
            if (place != null) {
                Text(tr("It is in"), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                PlacePick(home, inside, none = tr("Nothing, it is a room"), not = place.id) { inside = it }
            }
        }
    }
}

package io.github.mikamakescode.tudu.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.CarePlan
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Identified
import io.github.mikamakescode.tudu.data.Plant
import io.github.mikamakescode.tudu.data.PlantLogEntry
import io.github.mikamakescode.tudu.data.PlantText
import io.github.mikamakescode.tudu.data.PlantsRepo
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.Fit
import io.github.mikamakescode.tudu.data.Suggestion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

private val GREEN = Color(0xFF4F8A4B)
private val WATER = Color(0xFF3B7FC4)

private fun waterDue(p: Plant): LocalDate? = Dates.parse(p.next.find { it.kind == "water" }?.due_date)

/** Run a call to the server, showing its error if it fails, and pull tasks afterwards. */
private fun CoroutineScope.plantCall(
    context: android.content.Context,
    onError: (String) -> Unit,
    busy: (Boolean) -> Unit = {},
    block: suspend () -> Unit,
) = launch {
    busy(true)
    try {
        block()
        Tudu.syncNow(context)
    } catch (e: Exception) {
        onError(e.message ?: "Something went wrong")
    } finally {
        busy(false)
    }
}

@Composable
private fun PlantPhoto(p: Plant, photos: Map<String, ImageBitmap>, modifier: Modifier, emoji: Int = 30) {
    val paper = LocalPaper.current
    LaunchedEffect(p.id, p.photo_version) { Tudu.plants.photo(p) }
    val img = photos[Tudu.plants.key(p)]
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(paper.border), contentAlignment = Alignment.Center) {
        if (img != null) Image(img, p.name, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        else Text("🌿", fontSize = emoji.sp)
    }
}

@Composable
private fun Pill(text: String, strong: Boolean = false) {
    val paper = LocalPaper.current
    Text(
        text,
        style = if (strong) Type.label else Type.small,
        color = if (strong) paper.text else paper.muted,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (strong) WATER.copy(alpha = 0.18f) else paper.border.copy(alpha = 0.6f))
            .padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

// ---------- The list ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlantsScreen(status: SyncStatus, outbox: Int, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list by Tudu.plants.list.collectAsState()
    val photos by Tudu.plants.photos.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var prefill by remember { mutableStateOf<Suggestion?>(null) }
    val home by Tudu.plants.home.collectAsState()
    val ai by Tudu.plants.ai.collectAsState()
    var suggesting by remember { mutableStateOf(false) }
    var ideaRoom by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { runCatching { Tudu.plants.load() }.onFailure { if (list.isEmpty() && home == null) error = it.message } }
    val today = Dates.today()
    val thirsty = list.count { p -> waterDue(p)?.let { it <= today } == true }
    val rooms = list.groupBy { it.room.ifBlank { "Other" } }.toSortedMap(compareBy({ it == "Other" }, { it }))

    Page(status, outbox) {
        item("top") {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", onClick = onBack)
                Spacer(Modifier.weight(1f))
                PaperButton(text = "+ Add a plant", onClick = { adding = true })
            }
        }
        item("head") {
            Column(Modifier.padding(top = 18.dp, bottom = 8.dp)) {
                Highlighted("Plants")
                Spacer(Modifier.height(6.dp))
                Text(
                    when {
                        list.isEmpty() -> "Add a plant and Tudu plans its care."
                        thirsty > 0 -> "$thirsty ${if (thirsty == 1) "plant needs" else "plants need"} water today"
                        else -> "Everyone's watered"
                    },
                    style = Type.hand, color = paper.pen,
                )
            }
        }
        error?.let { e -> item("err") { Text(e, style = Type.small, color = paper.danger, modifier = Modifier.padding(vertical = 8.dp)) } }
        rooms.forEach { (room, plants) ->
            item("r$room") { SectionHead(room) }
            items(plants, key = { "p" + it.id }) { p ->
                val due = waterDue(p)
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(p.id) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlantPhoto(p, photos, Modifier.size(64.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                        if (p.species.isNotBlank() && p.species != p.name)
                            Text(p.species, style = Type.small.copy(fontStyle = FontStyle.Italic), color = paper.muted, maxLines = 1)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            when {
                                due != null && due < today -> Pill("💧 Water: ${Dates.relative(due).lowercase()}", true)
                                due != null && due == today -> Pill("💧 Water today", true)
                                due != null -> Pill("💧 Water ${Dates.relative(due).lowercase()}")
                                p.care == null -> Pill("No care plan yet")
                                p.plan.isEmpty() -> Pill("Not on the calendar")
                            }
                            p.next.filter { it.kind != "water" && Dates.parse(it.due_date)?.let { d -> d <= today } == true }
                                .forEach { Pill(PlantText.icon(it.kind), true) }
                        }
                    }
                    if (p.plan.isNotEmpty()) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(WATER.copy(alpha = 0.15f)).clickable {
                                scope.plantCall(context, { error = it }) {
                                    Tudu.plants.put(Tudu.api.logCare(p.id, "water"))
                                }
                            },
                            contentAlignment = Alignment.Center,
                        ) { Text("💧", fontSize = 20.sp) }
                    }
                }
            }
        }
        item("ideashead") { SectionHead("Ideas for your home", Modifier.padding(top = 10.dp)) }
        val h = home
        item("ideasintro") {
            Column(Modifier.padding(vertical = 4.dp)) {
                if (h == null || h.rooms.isEmpty())
                    Text("Describe your rooms and windows on the web (Plants › Your home) and Tudu suggests plants that suit them.",
                        style = Type.small, color = paper.muted)
                else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallChip("Whole home", ideaRoom == "") { ideaRoom = "" }
                        h.rooms.forEach { r ->
                            val w = if (r.windows.isEmpty()) "" else " · " + r.windows.joinToString("/")
                            SmallChip(r.name + w, ideaRoom == r.name) { ideaRoom = r.name }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PaperButton(text = if (h.suggestions.isEmpty()) "Suggest plants" else "New ideas", selected = h.suggestions.isEmpty()) {
                            if (!suggesting) scope.plantCall(context, { error = it }, { suggesting = it }) {
                                Tudu.plants.setHome(Tudu.api.suggest(ideaRoom))
                            }
                        }
                        if (suggesting) {
                            Spacer(Modifier.width(10.dp))
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = paper.text)
                            Spacer(Modifier.width(8.dp))
                            Text("Asking ${ai.model.ifBlank { "your AI" }}…", style = Type.small, color = paper.muted)
                        }
                    }
                    if (h.pets.isNotBlank()) Text("Pet-safe plants first (${h.pets}).", style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        if (h != null) items(h.suggestions, key = { "s" + it.name + it.room }) { s -> IdeaCard(s) { prefill = s; adding = true } }
        item("lines") { RuledLines(2) }
    }
    if (adding) AddPlantSheet(
        rooms = (list.map { it.room } + (home?.rooms?.map { it.name } ?: emptyList())).filter { it.isNotBlank() }.distinct(),
        onDismiss = { adding = false; prefill = null },
        onAdded = { adding = false; prefill = null; onOpen(it) },
        start = prefill,
    )
}

// ---------- Adding a plant ----------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddPlantSheet(rooms: List<String>, onDismiss: () -> Unit, onAdded: (Long) -> Unit, start: Suggestion? = null) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ai by Tudu.plants.ai.collectAsState()
    var name by remember { mutableStateOf(start?.name ?: "") }
    var species by remember { mutableStateOf(start?.species ?: "") }
    var room by remember { mutableStateOf(start?.room ?: "") }
    var light by remember { mutableStateOf(start?.light?.takeIf { l -> PlantText.LIGHTS.any { it.first == l } } ?: "") }
    var pot by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var guess by remember { mutableStateOf<Identified?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { PlantsRepo.shrink(it) }
            } ?: return@launch
            photo = bytes
            preview = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            guess = null
        }
    }

    fun save() {
        if (name.isBlank()) return
        error = null
        scope.launch {
            try {
                busy = "Saving…"
                var p = Tudu.api.createPlant(buildJsonObject {
                    put("name", name.trim()); put("species", species.trim()); put("room", room.trim()); put("light", light)
                    start?.let { s -> listOf(s.spot, s.setup).filter { it.isNotBlank() }.joinToString(" ").takeIf { it.isNotBlank() }?.let { put("notes", it) } }
                    pot.toIntOrNull()?.let { put("pot_cm", it) }
                })
                photo?.let { p = Tudu.api.uploadPlantPhoto(p.id, it) }
                Tudu.plants.put(p)
                busy = if (ai.configured) "Asking ${ai.model.ifBlank { "your AI" }} for care advice… this can take a minute." else "Writing a care plan…"
                runCatching { Tudu.api.makeCare(p.id) }.onSuccess { Tudu.plants.put(it) }
                onAdded(p.id)
            } catch (e: Exception) {
                error = e.message
            } finally {
                busy = null
            }
        }
    }

    ModalBottomSheet(onDismissRequest = { if (busy == null) onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = paper.surface) {
        Column(Modifier.navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp)) {
            Text("New plant", style = Type.heading, color = paper.text)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(96.dp).clip(RoundedCornerShape(12.dp)).background(paper.border)
                        .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    contentAlignment = Alignment.Center,
                ) {
                    preview?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
                        ?: Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("📷", fontSize = 28.sp)
                            Text("Photo", style = Type.small, color = paper.muted)
                        }
                }
                Spacer(Modifier.width(14.dp))
                if (photo != null && ai.configured) {
                    PaperButton(text = "Which plant is this?") {
                        scope.launch {
                            busy = "Looking at the photo…"
                            error = null
                            try {
                                val g = Tudu.api.identifyPlant(photo!!)
                                guess = g
                                species = g.species
                                if (name.isBlank()) name = g.common_name.ifBlank { g.species }
                                if (light.isEmpty()) light = g.light
                            } catch (e: Exception) {
                                error = e.message
                            } finally {
                                busy = null
                            }
                        }
                    }
                }
            }
            guess?.let { g ->
                Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(GREEN.copy(alpha = 0.14f)).padding(10.dp)) {
                    Text("Looks like ${g.common_name.ifBlank { g.species }} (${g.species}), ${g.confidence} confidence.", style = Type.small, color = paper.text)
                    if (g.alternatives.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Or:", style = Type.small, color = paper.muted)
                        g.alternatives.forEach { a -> Text(a, style = Type.small, color = paper.text, modifier = Modifier.clickable { species = a }) }
                    }
                }
            }
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
            OutlinedTextField(species, { species = it }, label = { Text("Species (if you know it)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            Row(Modifier.padding(top = 6.dp)) {
                OutlinedTextField(room, { room = it }, label = { Text("Room") }, singleLine = true, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(pot, { pot = it.filter(Char::isDigit).take(3) }, label = { Text("Pot cm") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(100.dp))
            }
            if (rooms.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rooms.forEach { r -> SmallChip(r, room == r) { room = r } }
            }
            Text("Light where it stands", style = Type.handSmall, color = paper.muted, modifier = Modifier.padding(top = 12.dp))
            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlantText.LIGHTS.forEach { (v, label) -> SmallChip(label, light == v) { light = if (light == v) "" else v } }
            }
            error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 10.dp)) }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (busy != null) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = paper.text)
                    Spacer(Modifier.width(10.dp))
                    Text(busy!!, style = Type.small, color = paper.muted, modifier = Modifier.weight(1f))
                } else Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                PaperButton(text = "Add plant", selected = true) { if (busy == null) save() }
            }
        }
    }
}

@Composable
private fun SmallChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Text(
        text,
        style = Type.label,
        color = if (selected) paper.bg else paper.text,
        modifier = Modifier.padding(vertical = 3.dp).clip(RoundedCornerShape(8.dp))
            .background(if (selected) paper.text else Color.Transparent)
            .border(BorderStroke(1.dp, paper.borderStrong), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

// ---------- One plant ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlantScreen(id: Long, status: SyncStatus, outbox: Int, onBack: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val list by Tudu.plants.list.collectAsState()
    val photos by Tudu.plants.photos.collectAsState()
    val ai by Tudu.plants.ai.collectAsState()
    val p = list.find { it.id == id }
    var log by remember { mutableStateOf<List<PlantLogEntry>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var guide by remember { mutableStateOf(p?.plan?.ifEmpty { "best" } ?: "best") }
    var menu by remember { mutableStateOf(false) }

    suspend fun reload() {
        Tudu.plants.put(Tudu.api.plant(id))
        log = Tudu.api.plantLog(id)
    }
    LaunchedEffect(id) { runCatching { reload() }.onFailure { if (p == null) error = it.message } }

    fun act(label: String?, block: suspend () -> Unit) = scope.plantCall(context, { error = it }, { busy = if (it) label ?: "" else null }) {
        block()
        reload()
    }

    if (p == null) {
        Page(status, outbox) {
            item("top") { PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", onClick = onBack, modifier = Modifier.padding(top = 8.dp)) }
            item("msg") { Text(error ?: "Loading…", style = Type.body, color = paper.muted, modifier = Modifier.padding(top = 20.dp)) }
        }
        return
    }
    val care = p.care
    val today = Dates.today()

    Page(status, outbox) {
        item("top") {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", onClick = onBack)
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More", tint = paper.text) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(if (ai.configured) "Ask for new advice" else "Make the plan again") }, onClick = {
                            menu = false
                            act("Asking ${ai.model.ifBlank { "your AI" }}… this can take a minute.") { Tudu.plants.put(Tudu.api.makeCare(id)) }
                        })
                        if (p.plan.isNotEmpty()) DropdownMenuItem(text = { Text("Take off calendar") }, onClick = { menu = false; act(null) { Tudu.api.stopPlan(id) } })
                        DropdownMenuItem(text = { Text("It's gone (keep the log)") }, onClick = {
                            menu = false
                            act(null) { Tudu.api.updatePlant(id, buildJsonObject { put("archived", true) }); Tudu.plants.remove(id); onBack() }
                        })
                        DropdownMenuItem(text = { Text("Delete plant", color = paper.danger) }, onClick = {
                            menu = false
                            act(null) { Tudu.api.deletePlant(id); Tudu.plants.remove(id); onBack() }
                        })
                    }
                }
            }
        }
        item("hero") {
            Row(Modifier.padding(top = 12.dp)) {
                PlantPhoto(p, photos, Modifier.width(112.dp).aspectRatio(0.75f), emoji = 40)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = Type.heading.copy(fontSize = 28.sp, lineHeight = 32.sp), color = paper.text)
                    val sub = listOf(p.species, care?.common_name?.takeIf { it != p.name && it.isNotBlank() } ?: "").filter { it.isNotBlank() }
                    if (sub.isNotEmpty()) Text(sub.joinToString(" · "), style = Type.small.copy(fontStyle = FontStyle.Italic), color = paper.muted)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (p.room.isNotBlank()) Text("📍 ${p.room}", style = Type.small, color = paper.text)
                        PlantText.LIGHTS.find { it.first == p.light }?.let { Text("☀️ ${it.second}", style = Type.small, color = paper.text) }
                        p.pot_cm?.let { Text("🌿 $it cm", style = Type.small, color = paper.text) }
                        Dates.parse(p.last_watered)?.let { Text("💧 ${Dates.relative(it)}", style = Type.small, color = paper.text) }
                    }
                    if (p.notes.isNotBlank()) Text(p.notes, style = Type.handSmall, color = paper.pen, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        item("acts") {
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton(text = "💧 Watered today", selected = true) {
                    act(null) { Tudu.plants.put(Tudu.api.logCare(id, "water")) }
                }
            }
        }
        busy?.takeIf { it.isNotEmpty() }?.let { b -> item("busy") {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = paper.text)
                Spacer(Modifier.width(10.dp))
                Text(b, style = Type.small, color = paper.muted)
            }
        } }
        error?.let { e -> item("err") { Text(e, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 10.dp)) } }

        if (care == null) {
            item("nocare") {
                Column(Modifier.padding(top = 18.dp)) {
                    Text("No care plan yet.", style = Type.body, color = paper.text)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperButton(text = if (ai.configured) "Get care advice" else "Make a care plan", selected = true) {
                            act(if (ai.configured) "Asking ${ai.model.ifBlank { "your AI" }}… this can take a minute." else "") { Tudu.plants.put(Tudu.api.makeCare(id)) }
                        }
                        if (ai.configured) PaperButton(text = "Simple plan") { act("") { Tudu.plants.put(Tudu.api.makeCare(id, basic = true)) } }
                    }
                }
            }
        } else {
            if (care.about.isNotBlank() || care.toxicity.isNotBlank()) item("about") {
                Column(Modifier.padding(top = 16.dp)) {
                    if (care.about.isNotBlank()) Text(care.about, style = Type.body, color = paper.text)
                    if (care.toxicity.isNotBlank()) Text("⚠️ ${care.toxicity}", style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
                }
            }
            care.fit?.takeIf { it.verdict.isNotBlank() || it.notes.isNotEmpty() }?.let { f -> item("fit") { FitBox(f) } }
            if (p.next.isNotEmpty()) {
                item("nexthead") { SectionHead("Coming up", Modifier.padding(top = 10.dp)) }
                items(p.next, key = { "n" + it.task_id }) { n ->
                    val d = Dates.parse(n.due_date)
                    val late = d != null && d <= today
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${PlantText.icon(n.kind)}  ${PlantText.label(n.kind)}", style = Type.body, color = paper.text, modifier = Modifier.width(150.dp))
                        Text(d?.let { Dates.relative(it) } ?: "", style = Type.body.copy(fontWeight = if (late) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (late) paper.pen else paper.muted, modifier = Modifier.weight(1f))
                        if (late) Text("Still wet +2", style = Type.label, color = paper.text,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).border(BorderStroke(1.dp, paper.borderStrong), RoundedCornerShape(8.dp))
                                .clickable { act(null) { Tudu.api.snooze(n.task_id, 2) } }.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
            }
            item("planshead") { SectionHead("Care plans", Modifier.padding(top = 10.dp)) }
            listOf("best" to "Best", "good" to "Good enough").forEach { (which, title) ->
                item("plan$which") {
                    val plan = if (which == "best") care.plans.best else care.plans.good
                    PlanCard(title, plan, chosen = p.plan == which, hasPlan = p.plan.isNotEmpty()) {
                        guide = which
                        act("Putting it on your calendar…") { Tudu.plants.put(Tudu.api.choosePlan(id, which)) }
                    }
                }
            }
            item("guidehead") {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { SectionHead("Care guide") }
                    SmallChip("Best", guide == "best") { guide = "best" }
                    Spacer(Modifier.width(6.dp))
                    SmallChip("Good enough", guide == "good") { guide = "good" }
                }
            }
            val advice = (if (guide == "good") care.plans.good else care.plans.best).advice
            PlantText.ADVICE.forEach { (k, label) ->
                val text = advice[k] ?: care.plans.best.advice[k]
                if (!text.isNullOrBlank()) item("adv$k") {
                    Column(Modifier.padding(vertical = 5.dp)) {
                        Text(label, style = Type.label, color = paper.text)
                        Text(text, style = Type.body, color = paper.text)
                    }
                }
            }
            if (care.problems.isNotEmpty()) {
                item("probhead") { SectionHead("If something looks wrong", Modifier.padding(top = 10.dp)) }
                items(care.problems) { pr -> Text("• $pr", style = Type.body, color = paper.text, modifier = Modifier.padding(vertical = 3.dp)) }
            }
            item("source") {
                Text(
                    when (care.source) { "ai" -> "Advice from ${care.model.ifBlank { "your AI" }}."; "basic" -> "A general houseplant plan."; else -> "Your own plan." },
                    style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        item("loghead") { SectionHead("Care log", Modifier.padding(top = 10.dp)) }
        if (log.isEmpty()) item("lognone") { Text("Ticking off a care task, or pressing Watered, writes it here.", style = Type.small, color = paper.muted) }
        items(log, key = { "l" + it.id }) { e ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Text(Dates.parse(e.day)?.let { Dates.relative(it) } ?: e.day, style = Type.small, color = paper.muted, modifier = Modifier.width(100.dp))
                Text("${PlantText.icon(e.kind)} ${PlantText.label(e.kind)}" + if (e.note.isNotBlank()) " · ${e.note}" else "", style = Type.body, color = paper.text)
            }
        }
        item("lines") { RuledLines(1) }
    }
}

@Composable
private fun PlanCard(title: String, plan: CarePlan, chosen: Boolean, hasPlan: Boolean, onChoose: () -> Unit) {
    val paper = LocalPaper.current
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(paper.surface)
            .border(BorderStroke(if (chosen) 2.dp else 1.dp, if (chosen) GREEN else paper.border), RoundedCornerShape(12.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = Type.heading.copy(fontSize = 20.sp), color = paper.text, modifier = Modifier.weight(1f))
            if (chosen) Text("✓ On your calendar", style = Type.label, color = GREEN)
        }
        if (plan.summary.isNotBlank()) Text(plan.summary, style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
        plan.tasks.forEach { t ->
            Column(Modifier.padding(top = 8.dp)) {
                Text("${PlantText.icon(t.kind)} ${PlantText.label(t.kind)}", style = Type.label, color = paper.text)
                val extra = buildList {
                    t.winter_every_days?.let { add("winter: " + PlantText.every(it).lowercase()) }
                    if (t.months.isNotEmpty()) add(PlantText.months(t.months))
                }
                Text((listOf(PlantText.every(t.every_days)) + extra).joinToString(" · "), style = Type.small, color = paper.text)
                if (t.how.isNotBlank()) Text(t.how, style = Type.small, color = paper.muted)
            }
        }
        if (!chosen) Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Spacer(Modifier.weight(1f))
            PaperButton(text = if (hasPlan) "Switch to this plan" else "Use this plan", selected = true, onClick = onChoose)
        }
    }
}

@Composable
private fun FitBox(f: Fit) {
    val paper = LocalPaper.current
    val (head, tint) = when (f.verdict) {
        "good" -> "Fits here well" to GREEN
        "poor" -> "Not a great spot" to paper.danger
        else -> "Fits here, with care" to Color(0xFFC49A3B)
    }
    Column(
        Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.12f))
            .border(BorderStroke(1.dp, tint.copy(alpha = 0.5f)), RoundedCornerShape(10.dp)).padding(12.dp),
    ) {
        Text(head, style = Type.label, color = paper.text)
        f.notes.forEach { Text("• $it", style = Type.small, color = paper.text, modifier = Modifier.padding(top = 4.dp)) }
        if (f.better_spot.isNotBlank()) Text("Better spot: ${f.better_spot}", style = Type.small, color = paper.text, modifier = Modifier.padding(top = 6.dp))
        if (f.setup.isNotBlank()) Text("Set-up: ${f.setup}", style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdeaCard(s: Suggestion, onAdd: () -> Unit) {
    val paper = LocalPaper.current
    Column(
        Modifier.padding(vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .border(BorderStroke(1.dp, paper.border), RoundedCornerShape(10.dp)).padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                if (s.species.isNotBlank()) Text(s.species, style = Type.small.copy(fontStyle = FontStyle.Italic), color = paper.muted)
            }
            PaperButton(text = "+ Add", onClick = onAdd)
        }
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (s.pet_safe) Pill("🐾 Pet-safe", true) else Pill("⚠️ Out of reach only", true)
            if (s.room.isNotBlank()) Pill("📍 ${s.room}")
            if (s.difficulty.isNotBlank()) Pill(s.difficulty.replaceFirstChar { it.uppercase() })
        }
        if (s.spot.isNotBlank()) Text(s.spot, style = Type.small, color = paper.text, modifier = Modifier.padding(top = 6.dp))
        if (s.why.isNotBlank()) Text(s.why, style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
        if (s.setup.isNotBlank()) Text("Set-up: ${s.setup}", style = Type.small, color = paper.text, modifier = Modifier.padding(top = 4.dp))
        if (s.companions.isNotBlank()) Text("Goes well with: ${s.companions}", style = Type.handSmall, color = paper.pen, modifier = Modifier.padding(top = 4.dp))
    }
}

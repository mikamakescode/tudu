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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Settings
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
import kotlinx.coroutines.delay
import io.github.mikamakescode.tudu.data.PetWarning
import io.github.mikamakescode.tudu.R
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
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
import io.github.mikamakescode.tudu.tr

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
        onError(e.message ?: tr("Something went wrong"))
    } finally {
        busy(false)
    }
}

@Composable
internal fun PlantPhoto(p: Plant, photos: Map<String, ImageBitmap>, modifier: Modifier, emoji: Int = 30) {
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
fun PlantsScreen(status: SyncStatus, outbox: Int, onOpen: (Long) -> Unit, onSettings: () -> Unit) {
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
    val rooms = list.groupBy { it.room.ifBlank { tr("Other") } }.toSortedMap(compareBy({ it == "Other" }, { it }))
    var roomTab by remember { mutableStateOf("") }
    val shown = if (roomTab.isEmpty()) rooms else rooms.filterKeys { it == roomTab }
    val catHome = home?.pets?.contains(Regex("cat|kat", RegexOption.IGNORE_CASE)) == true

    Page(status, outbox) {
        item("top") {
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(text = tr("+ Add a plant"), onClick = { adding = true }, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(glassColor(paper)))
                Spacer(Modifier.weight(1f))
                Box(Modifier.padding(end = 6.dp).clip(CircleShape).background(glassColor(paper))) { ChatButton() }
                IconButton(onClick = onSettings, modifier = Modifier.clip(CircleShape).background(glassColor(paper))) {
                    Icon(Icons.Outlined.Settings, tr("Settings"), tint = paper.text)
                }
            }
        }
        item("head") {
            Column(Modifier.glass(paper)) {
                Text(tr("Plants"), style = Type.heading.copy(fontSize = 40.sp, lineHeight = 44.sp), color = plum())
                Text(
                    when {
                        list.isEmpty() -> tr("Add a plant and Tudu plans its care.")
                        thirsty > 0 -> if (thirsty == 1) tr("{thirsty} plant needs water today.", "thirsty" to thirsty) else tr("{thirsty} plants need water today.", "thirsty" to thirsty)
                        else -> tr("Everyone's watered")
                    },
                    style = Type.hand, color = paper.pen,
                )
                if (rooms.size > 1) Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    (listOf("") + rooms.keys).forEach { r ->
                        val sel = roomTab == r
                        Column(Modifier.clickable { roomTab = r }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(r.ifEmpty { tr("All") }, style = Type.hand.copy(fontSize = 22.sp), color = if (sel) paper.text else paper.muted)
                            Box(Modifier.width(24.dp).height(2.dp).background(if (sel) leaf() else Color.Transparent))
                        }
                    }
                }
            }
        }
        error?.let { e -> item("err") { Text(e, style = Type.small, color = paper.danger, modifier = Modifier.glass(paper)) } }
        shown.forEach { (room, plants) ->
            item("r$room") { Box(Modifier.glass(paper, G.Top)) { PanelHead(room) } }
            itemsIndexed(plants, key = { _, it -> "p" + it.id }) { i, p ->
                val due = waterDue(p)
                Row(
                    Modifier.glass(paper, if (i == plants.lastIndex) G.Bottom else G.Mid).clickable { onOpen(p.id) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlantPhoto(p, photos, Modifier.size(64.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                        if (p.species.isNotBlank() && p.species != p.name)
                            Text(p.species, style = Type.small.copy(fontStyle = FontStyle.Italic), color = paper.muted, maxLines = 1)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            p.pet_warning?.let { w ->
                                Text(w.title, style = Type.label, color = paper.danger,
                                    modifier = Modifier.clip(RoundedCornerShape(50)).background(paper.danger.copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 3.dp))
                            }
                            when {
                                due != null && due < today -> Pill(tr("💧 Water: {lowercase}", "lowercase" to Dates.relative(due).lowercase()), true)
                                due != null && due == today -> Pill(tr("💧 Water today"), true)
                                due != null -> Pill(tr("💧 Water {lowercase}", "lowercase" to Dates.relative(due).lowercase()))
                                p.care == null -> Pill(tr("No care plan yet"))
                                p.plan.isEmpty() -> Pill(tr("Not on the calendar"))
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
        val h = home
        item("ideashead") { Box(Modifier.glass(paper, G.Top)) { PanelHead(tr("Ideas for your home")) } }
        item("ideasintro") {
            Column(Modifier.glass(paper, if (h?.suggestions.isNullOrEmpty()) G.Bottom else G.Mid)) {
                if (h == null || h.rooms.isEmpty())
                    Text(tr("Describe your rooms and windows on the web (Plants › Your home) and Tudu suggests plants that suit them."),
                        style = Type.small, color = paper.muted)
                else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallChip(tr("Whole home"), ideaRoom == "") { ideaRoom = "" }
                        h.rooms.forEach { r ->
                            val w = if (r.windows.isEmpty()) "" else " · " + r.windows.joinToString("/")
                            SmallChip(r.name + w, ideaRoom == r.name) { ideaRoom = r.name }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PaperButton(text = if (h.suggestions.isEmpty()) tr("Suggest plants") else tr("New ideas"), selected = h.suggestions.isEmpty()) {
                            if (!suggesting) scope.plantCall(context, { error = it }, { suggesting = it }) {
                                Tudu.plants.setHome(Tudu.api.suggest(ideaRoom))
                            }
                        }
                        if (suggesting) {
                            Spacer(Modifier.width(10.dp))
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = paper.text)
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Asking {model}…", "model" to ai.model.ifBlank { tr("your AI") }), style = Type.small, color = paper.muted)
                        }
                    }
                    if (catHome) Text(tr("Only cat-safe plants are suggested."), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp))
                    else if (h.pets.isNotBlank()) Text(tr("Only plants safe for {pets} are suggested.", "pets" to h.pets), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        if (h != null) itemsIndexed(h.suggestions, key = { _, it -> "s" + it.name + it.room }) { i, s ->
            Box(Modifier.glass(paper, if (i == h.suggestions.lastIndex) G.Bottom else G.Mid)) {
                IdeaCard(s, catHome) { prefill = s; adding = true }
            }
        }
        item("night") { NightFooter() }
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
    var petWarning by remember { mutableStateOf<PetWarning?>(null) }
    // Is it poisonous to cats? Checked as you type.
    LaunchedEffect(name, species) {
        if (name.isBlank() && species.isBlank()) { petWarning = null; return@LaunchedEffect }
        delay(400)
        runCatching { Tudu.api.petCheck(name.trim(), species.trim()) }.onSuccess { petWarning = it }
    }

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
                busy = tr("Saving…")
                var p = Tudu.api.createPlant(buildJsonObject {
                    put("name", name.trim()); put("species", species.trim()); put("room", room.trim()); put("light", light)
                    start?.let { s -> listOf(s.spot, s.setup).filter { it.isNotBlank() }.joinToString(" ").takeIf { it.isNotBlank() }?.let { put("notes", it) } }
                    pot.toIntOrNull()?.let { put("pot_cm", it) }
                })
                photo?.let { p = Tudu.api.uploadPlantPhoto(p.id, it) }
                Tudu.plants.put(p)
                busy = if (ai.configured) tr("Asking {model} for care advice… this can take a minute.", "model" to ai.model.ifBlank { tr("your AI") }) else tr("Writing a care plan…")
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
            Text(tr("New plant"), style = Type.heading, color = paper.text)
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
                            Text(tr("Photo"), style = Type.small, color = paper.muted)
                        }
                }
                Spacer(Modifier.width(14.dp))
                if (photo != null && ai.configured) {
                    PaperButton(text = tr("Which plant is this?")) {
                        scope.launch {
                            busy = tr("Looking at the photo…")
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
                    Text(tr("Looks like {species} ({species2}), {confidence} confidence.", "species" to g.common_name.ifBlank { g.species }, "species2" to g.species, "confidence" to g.confidence), style = Type.small, color = paper.text)
                    if (g.alternatives.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(tr("Or:"), style = Type.small, color = paper.muted)
                        g.alternatives.forEach { a -> Text(a, style = Type.small, color = paper.text, modifier = Modifier.clickable { species = a }) }
                    }
                }
            }
            EmojiOutlinedField(name, { name = it }, label = { Text(tr("Name")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
            EmojiOutlinedField(species, { species = it }, label = { Text(tr("Species (if you know it)")) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            petWarning?.let { PoisonBox(it, Modifier.padding(top = 10.dp), tr("Not one for a home with a cat.")) }
            Row(Modifier.padding(top = 6.dp)) {
                EmojiOutlinedField(room, { room = it }, label = { Text(tr("Room")) }, singleLine = true, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(pot, { pot = it.filter(Char::isDigit).take(3) }, label = { Text(tr("Pot cm")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(100.dp))
            }
            if (rooms.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                rooms.forEach { r -> SmallChip(r, room == r) { room = r } }
            }
            Text(tr("Light where it stands"), style = Type.handSmall, color = paper.muted, modifier = Modifier.padding(top = 12.dp))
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
                PaperButton(text = tr("Add plant"), selected = true) { if (busy == null) save() }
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
            item("top") { PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = onBack, modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).background(glassColor(paper))) }
            item("msg") { Text(error ?: tr("Loading…"), style = Type.body, color = paper.muted, modifier = Modifier.padding(top = 20.dp)) }
        }
        return
    }
    val care = p.care
    val today = Dates.today()

    Page(status, outbox) {
        item("top") {
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = onBack, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(glassColor(paper)))
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.clip(CircleShape).background(glassColor(paper))) { Icon(Icons.Outlined.MoreVert, tr("More"), tint = paper.text) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(if (ai.configured) tr("Ask for new advice") else tr("Make the plan again")) }, onClick = {
                            menu = false
                            act(tr("Asking {model} for care advice… this can take a minute.", "model" to ai.model.ifBlank { tr("your AI") })) { Tudu.plants.put(Tudu.api.makeCare(id)) }
                        })
                        if (p.plan.isNotEmpty()) DropdownMenuItem(text = { Text(tr("Take off calendar")) }, onClick = { menu = false; act(null) { Tudu.api.stopPlan(id) } })
                        DropdownMenuItem(text = { Text(tr("It's gone (keep the log)")) }, onClick = {
                            menu = false
                            act(null) { Tudu.api.updatePlant(id, buildJsonObject { put("archived", true) }); Tudu.plants.remove(id); onBack() }
                        })
                        DropdownMenuItem(text = { Text(tr("Delete plant"), color = paper.danger) }, onClick = {
                            menu = false
                            act(null) { Tudu.api.deletePlant(id); Tudu.plants.remove(id); onBack() }
                        })
                    }
                }
            }
        }
        item("hero") {
            Row(Modifier.glass(paper, G.Top)) {
                Box(Modifier.width(112.dp)) {
                    PlantPhoto(p, photos, Modifier.fillMaxWidth().aspectRatio(0.75f), emoji = 40)
                    if (p.photo_credit.isNotBlank()) PhotoCredit(p.photo_credit, p.photo_credit_url, Modifier.align(Alignment.BottomCenter))
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = Type.heading.copy(fontSize = 28.sp, lineHeight = 32.sp), color = plum())
                    val sub = listOf(p.species, care?.common_name?.takeIf { it != p.name && it.isNotBlank() } ?: "").filter { it.isNotBlank() }
                    if (sub.isNotEmpty()) Text(sub.joinToString(" · "), style = Type.small.copy(fontStyle = FontStyle.Italic), color = paper.muted)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (p.room.isNotBlank()) Text("📍 ${p.room}", style = Type.small, color = paper.text)
                        PlantText.LIGHTS.find { it.first == p.light }?.let { Text("☀️ ${it.second}", style = Type.small, color = paper.text) }
                        p.pot_cm?.let { Text(tr("🌿 {n} cm", "n" to it), style = Type.small, color = paper.text) }
                        Dates.parse(p.last_watered)?.let { Text("💧 ${Dates.relative(it)}", style = Type.small, color = paper.text) }
                    }
                    if (p.notes.isNotBlank()) Text(p.notes, style = Type.handSmall, color = paper.pen, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        item("acts") {
            Row(Modifier.glass(paper, G.Bottom).padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton(text = tr("💧 Watered today"), selected = true) {
                    act(null) { Tudu.plants.put(Tudu.api.logCare(id, "water")) }
                }
            }
        }
        val cats = p.cat_status
        if (p.pet_warning != null) item("poison") { PoisonBox(p.pet_warning, Modifier.padding(top = 12.dp, end = 8.dp)) }
        else if (cats?.verdict == "safe") item("catok") {
            val uri = LocalUriHandler.current
            Text(tr("🐈 Non-toxic to cats, according to the ASPCA ↗"), style = Type.small.copy(fontWeight = FontWeight.SemiBold), color = leaf(),
                modifier = Modifier.glass(paper).clickable(enabled = cats.url.isNotBlank()) { uri.openUri(cats.url) })
        }
        else if (cats?.verdict == "unknown") item("catunknown") {
            Text(tr("❔ Not on the ASPCA's list, so Tudu can't confirm it's safe for cats."), style = Type.small, color = Color(0xFFB07D12),
                modifier = Modifier.glass(paper))
        }
        busy?.takeIf { it.isNotEmpty() }?.let { b -> item("busy") {
            Row(Modifier.glass(paper), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = paper.text)
                Spacer(Modifier.width(10.dp))
                Text(b, style = Type.small, color = paper.muted)
            }
        } }
        error?.let { e -> item("err") { Text(e, style = Type.small, color = paper.danger, modifier = Modifier.glass(paper)) } }

        if (care == null) {
            item("nocare") {
                Column(Modifier.glass(paper)) {
                    Text(tr("No care plan yet."), style = Type.body, color = paper.text)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperButton(text = if (ai.configured) tr("Get care advice") else tr("Make a care plan"), selected = true) {
                            act(if (ai.configured) tr("Asking {model} for care advice… this can take a minute.", "model" to ai.model.ifBlank { tr("your AI") }) else "") { Tudu.plants.put(Tudu.api.makeCare(id)) }
                        }
                        if (ai.configured) PaperButton(text = tr("Simple plan")) { act("") { Tudu.plants.put(Tudu.api.makeCare(id, basic = true)) } }
                    }
                }
            }
        } else {
            // The ASPCA verdict above wins: the AI's own toxicity note only shows when the ASPCA has no answer.
            val tox = if (cats?.verdict == "safe" || cats?.verdict == "toxic") "" else care.toxicity
            if (care.about.isNotBlank() || tox.isNotBlank()) item("about") {
                Column(Modifier.glass(paper)) {
                    if (care.about.isNotBlank()) Text(care.about, style = Type.body, color = paper.text)
                    if (tox.isNotBlank()) Text("⚠️ $tox", style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
                }
            }
            care.fit?.takeIf { it.verdict.isNotBlank() || it.notes.isNotEmpty() }?.let { f -> item("fit") { Box(Modifier.glass(paper)) { FitBox(f) } } }
            if (p.next.isNotEmpty()) {
                item("nexthead") { Box(Modifier.glass(paper, G.Top)) { PanelHead(tr("Coming up")) } }
                itemsIndexed(p.next, key = { _, it -> "n" + it.task_id }) { i, n ->
                    val d = Dates.parse(n.due_date)
                    val late = d != null && d <= today
                    Row(Modifier.glass(paper, if (i == p.next.lastIndex) G.Bottom else G.Mid).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${PlantText.icon(n.kind)}  ${PlantText.label(n.kind)}", style = Type.body, color = paper.text, modifier = Modifier.width(150.dp))
                        Text(d?.let { Dates.relative(it) } ?: "", style = Type.body.copy(fontWeight = if (late) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (late) paper.pen else paper.muted, modifier = Modifier.weight(1f))
                        if (late) Text(tr("Still wet +2"), style = Type.label, color = paper.text,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).border(BorderStroke(1.dp, paper.borderStrong), RoundedCornerShape(8.dp))
                                .clickable { act(null) { Tudu.api.snooze(n.task_id, 2) } }.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
            }
            item("planshead") { Box(Modifier.glass(paper, G.Top)) { PanelHead(tr("Care plans")) } }
            listOf("best" to tr("Best"), "good" to tr("Good enough")).forEach { (which, title) ->
                item("plan$which") {
                    val plan = if (which == "best") care.plans.best else care.plans.good
                    Box(Modifier.glass(paper, if (which == "best") G.Mid else G.Bottom)) { PlanCard(title, plan, chosen = p.plan == which, hasPlan = p.plan.isNotEmpty()) {
                        guide = which
                        act(tr("Putting it on your calendar…")) { Tudu.plants.put(Tudu.api.choosePlan(id, which)) }
                    } }
                }
            }
            item("guidehead") {
                Row(Modifier.glass(paper, G.Top), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { PanelHead(tr("Care guide")) }
                    SmallChip(tr("Best"), guide == "best") { guide = "best" }
                    Spacer(Modifier.width(6.dp))
                    SmallChip(tr("Good enough"), guide == "good") { guide = "good" }
                }
            }
            val advice = (if (guide == "good") care.plans.good else care.plans.best).advice
            PlantText.ADVICE.forEach { (k, label) ->
                val text = advice[k] ?: care.plans.best.advice[k]
                if (!text.isNullOrBlank()) item("adv$k") {
                    Column(Modifier.glass(paper, G.Mid).padding(vertical = 5.dp)) {
                        Text(label, style = Type.label, color = paper.text)
                        Text(text, style = Type.body, color = paper.text)
                    }
                }
            }
            if (care.problems.isNotEmpty()) {
                item("probhead") { Box(Modifier.glass(paper, G.Mid).padding(top = 8.dp)) { PanelHead(tr("If something looks wrong")) } }
                items(care.problems) { pr -> Text("• $pr", style = Type.body, color = paper.text, modifier = Modifier.glass(paper, G.Mid).padding(vertical = 3.dp)) }
            }
            item("source") {
                Text(
                    when (care.source) { "ai" -> tr("Advice from {model}.", "model" to care.model.ifBlank { tr("your AI") }); "basic" -> tr("A general houseplant plan."); else -> tr("Your own plan.") },
                    style = Type.small, color = paper.muted, modifier = Modifier.glass(paper, G.Bottom).padding(top = 12.dp),
                )
            }
            if (care.sources.isNotEmpty()) {
                item("srchead") { Box(Modifier.glass(paper, G.Top)) { PanelHead(tr("Sources")) } }
                itemsIndexed(care.sources, key = { i, _ -> "src$i" }) { i, src ->
                    val uri = LocalUriHandler.current
                    Text("${i + 1}. ${src.title} ↗", style = Type.small, color = paper.text,
                        modifier = Modifier.glass(paper, G.Mid).clickable { uri.openUri(src.url) }.padding(vertical = 5.dp))
                }
                item("srcend") {
                    Text(
                        tr("Numbers like [1] in the advice point to these.") +
                            if (!care.searched) " " + tr("Web search isn't set up, so only iNaturalist, Wikipedia and the ASPCA were checked.") else "",
                        style = Type.small, color = paper.muted, modifier = Modifier.glass(paper, G.Bottom).padding(top = 6.dp),
                    )
                }
            } else if (care.source == "ai") item("nosrc") {
                Text(tr("⚠️ This advice was written without sources (they couldn't be reached). Ask for new advice to check it."),
                    style = Type.small, color = paper.muted, modifier = Modifier.glass(paper))
            }
        }
        item("loghead") { Box(Modifier.glass(paper, G.Top)) { PanelHead(tr("Care log")) } }
        if (log.isEmpty()) item("lognone") { Text(tr("Ticking off a care task, or pressing Watered, writes it here."), style = Type.small, color = paper.muted, modifier = Modifier.glass(paper, G.Mid)) }
        items(log, key = { "l" + it.id }) { e ->
            Row(Modifier.glass(paper, G.Mid).padding(vertical = 5.dp)) {
                Text(Dates.parse(e.day)?.let { Dates.relative(it) } ?: e.day, style = Type.small, color = paper.muted, modifier = Modifier.width(100.dp))
                Text("${PlantText.icon(e.kind)} ${PlantText.label(e.kind)}" + if (e.note.isNotBlank()) " · ${e.note}" else "", style = Type.body, color = paper.text)
            }
        }
        item("logend") { Box(Modifier.glass(paper, G.Bottom)) }
        item("night") { NightFooter() }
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
            if (chosen) Text(tr("✓ On your calendar"), style = Type.label, color = GREEN)
        }
        if (plan.summary.isNotBlank()) Text(plan.summary, style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
        plan.tasks.forEach { t ->
            Column(Modifier.padding(top = 8.dp)) {
                Text("${PlantText.icon(t.kind)} ${PlantText.label(t.kind)}", style = Type.label, color = paper.text)
                val extra = buildList {
                    t.winter_every_days?.let { add(tr("winter") + ": " + PlantText.every(it).lowercase()) }
                    if (t.months.isNotEmpty()) add(PlantText.months(t.months))
                }
                Text((listOf(PlantText.every(t.every_days)) + extra).joinToString(" · "), style = Type.small, color = paper.text)
                if (t.how.isNotBlank()) Text(t.how, style = Type.small, color = paper.muted)
            }
        }
        if (!chosen) Row(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Spacer(Modifier.weight(1f))
            PaperButton(text = if (hasPlan) tr("Switch to this plan") else tr("Use this plan"), selected = true, onClick = onChoose)
        }
    }
}

@Composable
private fun FitBox(f: Fit) {
    val paper = LocalPaper.current
    val (head, tint) = when (f.verdict) {
        "good" -> tr("Fits here well") to GREEN
        "poor" -> tr("Not a great spot") to paper.danger
        else -> tr("Fits here, with care") to Color(0xFFC49A3B)
    }
    Column(
        Modifier.padding(top = 4.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.12f))
            .border(BorderStroke(1.dp, tint.copy(alpha = 0.5f)), RoundedCornerShape(10.dp)).padding(12.dp),
    ) {
        Text(head, style = Type.label, color = paper.text)
        f.notes.forEach { Text("• $it", style = Type.small, color = paper.text, modifier = Modifier.padding(top = 4.dp)) }
        if (f.better_spot.isNotBlank()) Text(tr("Better spot: {better_spot}", "better_spot" to f.better_spot), style = Type.small, color = paper.text, modifier = Modifier.padding(top = 6.dp))
        if (f.setup.isNotBlank()) Text(tr("Set-up: {setup}", "setup" to f.setup), style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdeaCard(s: Suggestion, catHome: Boolean, onAdd: () -> Unit) {
    val paper = LocalPaper.current
    val uri = LocalUriHandler.current
    val photos by Tudu.plants.photos.collectAsState()
    Column(
        Modifier.padding(vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .border(BorderStroke(1.dp, paper.border), RoundedCornerShape(10.dp)).padding(12.dp),
    ) {
        s.photo?.let { ph ->
            LaunchedEffect(ph.url) { Tudu.plants.webPhoto(ph.url) }
            Box(Modifier.fillMaxWidth().aspectRatio(1.5f).clip(RoundedCornerShape(8.dp)).background(paper.border).padding(bottom = 0.dp)) {
                photos[ph.url]?.let { Image(it, s.name, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize()) }
                PhotoCredit(ph.credit + " · " + tr("iNaturalist"), ph.page, Modifier.align(Alignment.BottomCenter))
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(s.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                if (s.species.isNotBlank()) Text(s.species, style = Type.small.copy(fontStyle = FontStyle.Italic), color = paper.muted)
            }
            PaperButton(text = tr("+ Add"), onClick = onAdd)
        }
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val cats = s.cats
            if (cats?.verdict == "safe") Text(tr("🐈 Non-toxic to cats (ASPCA) ↗"), style = Type.label, color = leaf(),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(leaf().copy(alpha = 0.14f))
                    .clickable { if (cats.url.isNotBlank()) uri.openUri(cats.url) }.padding(horizontal = 9.dp, vertical = 3.dp))
            else if (s.pet_safe) Pill(if (catHome) tr("🐈 Cat-safe") else tr("🐾 Pet-safe"), true) else Pill(tr("⚠️ Poisonous to pets"), true)
            if (s.room.isNotBlank()) Pill("📍 ${s.room}")
            if (s.difficulty.isNotBlank()) Pill(s.difficulty.replaceFirstChar { it.uppercase() })
        }
        if (s.spot.isNotBlank()) Text(s.spot, style = Type.small, color = paper.text, modifier = Modifier.padding(top = 6.dp))
        if (s.why.isNotBlank()) Text(s.why, style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp))
        if (s.setup.isNotBlank()) Text(tr("Set-up: {setup}", "setup" to s.setup), style = Type.small, color = paper.text, modifier = Modifier.padding(top = 4.dp))
        if (s.companions.isNotBlank()) Text(tr("Goes well with: {companions}", "companions" to s.companions), style = Type.handSmall, color = paper.pen, modifier = Modifier.padding(top = 4.dp))
        if (s.sources.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("Sources:"), style = Type.small, color = paper.muted)
            s.sources.forEach { src ->
                Text(src.title.substringBefore(":") + " ↗", style = Type.small, color = paper.text,
                    modifier = Modifier.clickable { uri.openUri(src.url) })
            }
        }
    }
}

/** Who took a reference photo, over its bottom edge; opens the photo's page. */
@Composable
private fun PhotoCredit(text: String, url: String, modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    Text(
        "📷 $text", fontSize = 9.sp, lineHeight = 11.sp, color = Color.White, maxLines = 2,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000))))
            .clickable(enabled = url.isNotBlank()) { uri.openUri(url) }
            .padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
    )
}

// ---------- The botanical look ----------

/** Where an item sits in a frosted panel made of several list items. */
private enum class G { Solo, Top, Mid, Bottom }

private fun glassColor(paper: Paper) = when {
    paper.analogue -> Color(0xC2F0DEB4)
    paper.black -> paper.surface
    paper.dark -> Color(0xDB141A16)
    else -> paper.surface.copy(alpha = 0.88f)
}

/** A frosted paper panel, so text stays easy to read over the drawings. Consecutive items join into one panel. */
private fun Modifier.glass(paper: Paper, g: G = G.Solo): Modifier {
    val r = 16.dp
    val shape = when (g) {
        G.Solo -> RoundedCornerShape(r)
        G.Top -> RoundedCornerShape(topStart = r, topEnd = r)
        G.Bottom -> RoundedCornerShape(bottomStart = r, bottomEnd = r)
        G.Mid -> RectangleShape
    }
    return this
        .padding(top = if (g == G.Solo || g == G.Top) 12.dp else 0.dp, end = 8.dp)
        .fillMaxWidth()
        .clip(shape)
        .background(glassColor(paper))
        .padding(
            start = 14.dp, end = 14.dp,
            top = if (g == G.Solo || g == G.Top) 10.dp else 0.dp,
            bottom = if (g == G.Solo || g == G.Bottom) 12.dp else 0.dp,
        )
}

private val LEAF_LIGHT = Color(0xFF4F7A45)
private val LEAF_DARK = Color(0xFF8FBF7F)
private val PLUM = Color(0xFF5B2D5E)
private val PLUM_DARK = Color(0xFFD1A6D4)

@Composable
private fun leaf() = LocalPaper.current.let { if (it.analogue) Color(0xFF4D5A27) else if (it.black) it.pen else if (it.dark) LEAF_DARK else LEAF_LIGHT }

@Composable
private fun plum() = LocalPaper.current.let { if (it.analogue) Color(0xFF5A2A2A) else if (it.black) it.text else if (it.dark) PLUM_DARK else PLUM }

/** A section heading in a panel: handwritten, leaf green. */
@Composable
private fun PanelHead(text: String) {
    Text(text, style = Type.hand.copy(fontSize = 26.sp), color = leaf(), modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
}

private val catIcon: ImageVector by lazy {
    ImageVector.Builder("cat", 120.dp, 112.dp, 120f, 112f).apply {
        addPath(addPathNodes("M44 6 L52 26 Q60 22 68 26 L76 6 L82 30 Q88 42 82 54 Q96 66 96 86 Q96 104 84 108 L42 108 Q30 104 32 86 Q32 66 46 56 Q38 44 42 30 Z"), fill = SolidColor(Color(0xFF1D1A22)))
        addPath(addPathNodes("M90 104 Q114 104 112 84 Q110 70 100 72 Q96 74 100 78 Q106 84 102 92 Q98 98 86 98 Z"), fill = SolidColor(Color(0xFF1D1A22)))
        addPath(addPathNodes("M51.6 40 a2.4 2.4 0 1 0 4.8 0 a2.4 2.4 0 1 0 -4.8 0 Z M67.6 40 a2.4 2.4 0 1 0 4.8 0 a2.4 2.4 0 1 0 -4.8 0 Z"), fill = SolidColor(Color(0xFFE8C45A)))
    }.build()
}

private val moonIcon: ImageVector by lazy {
    ImageVector.Builder("moon", 40.dp, 40.dp, 40f, 40f).apply {
        addPath(addPathNodes("M26 4a17 17 0 1 0 10 27A14 14 0 0 1 26 4z"), fill = SolidColor(Color(0xFFD9B45A)))
    }.build()
}

/** A cat under the moon, at the foot of the page. */
@Composable
private fun NightFooter() {
    val black = LocalPaper.current.black
    val grey = if (black) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) else null
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, end = 12.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.Bottom) {
        Image(rememberVectorPainter(moonIcon), null, colorFilter = grey, modifier = Modifier.padding(bottom = 36.dp).size(26.dp))
        Text("✦ · ✧ · ✦", color = if (black) Color(0xFFA6A6A6) else Color(0xFFD9B45A), fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 48.dp))
        Image(rememberVectorPainter(catIcon), null, colorFilter = grey, modifier = Modifier.size(62.dp, 58.dp))
    }
}

@Composable
private fun PoisonBox(w: PetWarning, modifier: Modifier = Modifier, text: String = tr("Not safe to keep in a home with cats.")) {
    val paper = LocalPaper.current
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (paper.dark) Color(0xF23A2224) else Color(0xF5F8E2DC))
            .border(BorderStroke(2.dp, paper.danger.copy(alpha = 0.6f)), RoundedCornerShape(14.dp))
            .padding(12.dp),
    ) {
        Text(w.title, style = Type.label.copy(fontSize = 16.sp), color = paper.danger)
        Text("${w.why}. $text", style = Type.small, color = paper.text, modifier = Modifier.padding(top = 2.dp))
        if (w.url.isNotBlank()) {
            val uri = LocalUriHandler.current
            Text(tr("Source: {source} ↗", "source" to w.source.ifBlank { "ASPCA" }), style = Type.small, color = paper.danger,
                modifier = Modifier.padding(top = 4.dp).clickable { uri.openUri(w.url) })
        }
    }
}

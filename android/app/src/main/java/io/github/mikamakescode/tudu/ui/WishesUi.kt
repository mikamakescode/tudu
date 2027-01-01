package io.github.mikamakescode.tudu.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mikamakescode.tudu.Tab
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Api
import io.github.mikamakescode.tudu.data.ChatPerson
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.PictureFound
import io.github.mikamakescode.tudu.data.PlantsRepo
import io.github.mikamakescode.tudu.data.ShopChoices
import io.github.mikamakescode.tudu.data.ShopFound
import io.github.mikamakescode.tudu.data.ShopPlace
import io.github.mikamakescode.tudu.data.SyncStatus
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.Wish
import io.github.mikamakescode.tudu.data.WishList
import io.github.mikamakescode.tudu.data.Wishes
import io.github.mikamakescode.tudu.data.num
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import io.github.mikamakescode.tudu.tr

/** Changes go one at a time: each answer holds the whole list, so a late one could undo a newer change. */
private val oneAtATime = Mutex()

internal fun said(e: Throwable) = if (e is java.io.IOException) tr("Couldn't reach the server") else e.message ?: tr("Something went wrong")

/** [onOpen] gets the list's id; for someone else's list it's below zero, see [WishListScreen]. */
@Composable
fun WishesScreen(status: SyncStatus, pending: Int, onOpen: (Long) -> Unit, onSettings: () -> Unit) {
    val paper = LocalPaper.current
    val lists by Wishes.lists.collectAsState()
    val shared by Wishes.shared.collectAsState()
    var error by remember { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        error = try {
            oneAtATime.withLock { Wishes.refresh(Tudu.api) }
            null
        } catch (e: Exception) {
            said(e)
        }
    }
    Page(status, pending) {
        item("top") { TopButtons(left = { Highlighted(Tab.Wishes.title) }, onSettings = onSettings) }
        item("head") {
            Text(
                tr("Write down what you'd like, and share it with whoever asks. They can reserve a gift without you finding out."),
                style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp, end = 8.dp),
            )
        }
        item("new") { Row(Modifier.padding(vertical = 6.dp)) { PaperButton(tr("New wish list"), icon = Icons.Outlined.Add) { adding = true } } }
        error?.let { e -> if (lists.isEmpty()) item("err") { Text(e, style = Type.small, color = paper.danger) } }
        if (lists.isEmpty() && error == null) item("empty") {
            Text(
                tr("No wish lists yet. Make one for your birthday or Christmas, or just to remember what you'd like."),
                style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 12.dp),
            )
        }
        items(lists, key = { it.id }) { w ->
            Card(onClick = { onOpen(w.id) }) {
                EmojiIcon(w.icon.ifEmpty { "🎁" }, 28.sp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    EmojiText(w.title, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                    val n = w.open.size
                    Text(listOfNotNull(if (n == 1) tr("1 wish") else tr("{count} wishes", "count" to n), w.date?.let { Dates.monthDay(it) }).joinToString(" · "), style = Type.small, color = paper.muted)
                    Text(w.sharedText, style = Type.small, color = paper.muted)
                }
            }
        }
        if (shared.isNotEmpty()) item("sharedhead") { SectionHead(tr("Shared with you")) }
        items(shared, key = { "s" + it.id }) { w ->
            Card(onClick = { onOpen(-w.id) }) {
                EmojiIcon(w.icon.ifEmpty { "🎁" }, 28.sp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    EmojiText(w.title, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
                    Text(listOfNotNull(tr("From {owner}", "owner" to w.owner), w.date?.let { Dates.monthDay(it) }).joinToString(" · "), style = Type.small, color = paper.muted)
                    val giving = w.mine.count { it.gone.isEmpty() }
                    Text((if (w.wishes.size == 1) tr("1 wish") else tr("{count} wishes", "count" to w.wishes.size)) + if (giving > 0) " · " + tr("you're giving {giving}", "giving" to giving) else "", style = Type.small, color = paper.muted)
                }
            }
        }
    }
    if (adding) ListDialog(null, onDismiss = { adding = false }, onSaved = { adding = false; onOpen(it.id) })
}

@Composable
private fun Card(onClick: () -> Unit, faded: Boolean = false, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().padding(end = 8.dp, top = 5.dp, bottom = 5.dp).alpha(if (faded) 0.7f else 1f).clip(shape)
            .background(paper.surface).border(BorderStroke(1.dp, paper.border), shape).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )
}

@Composable
private fun Field(value: String, label: String, modifier: Modifier = Modifier, type: KeyboardType = KeyboardType.Text, lines: Int = 1, onChange: (String) -> Unit) =
    EmojiOutlinedField(
        value, onChange, label = { Text(label) }, singleLine = lines == 1, minLines = lines,
        keyboardOptions = if (type == KeyboardType.Text) KeyboardOptions(capitalization = KeyboardCapitalization.Sentences) else KeyboardOptions(keyboardType = type),
        modifier = modifier.fillMaxWidth(),
    )

/** A new list, or the name, day and note of one. */
@Composable
private fun ListDialog(list: WishList?, onDismiss: () -> Unit, onSaved: (WishList) -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(list?.title ?: "") }
    var icon by remember { mutableStateOf(list?.icon ?: "") }
    var note by remember { mutableStateOf(list?.note ?: "") }
    var day by remember { mutableStateOf(list?.date) }
    var picking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    if (picking) EmojiPicker(icon, tr("Icon"), onPick = { icon = it; picking = false }, onDismiss = { picking = false })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (list == null) tr("New wish list") else tr("Edit")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.padding(end = 10.dp).size(52.dp).clip(RoundedCornerShape(12.dp)).background(paper.surface2).clickable { picking = true },
                        contentAlignment = Alignment.Center,
                    ) { EmojiIcon(icon.ifEmpty { "🎁" }, 26.sp) }
                    Field(title, tr("Name, such as My birthday")) { title = it.take(200) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PaperButton(day?.let { Dates.monthDay(it) } ?: tr("Pick a day")) { pickDate(context, day) { day = it } }
                    if (day != null) TextButton(onClick = { day = null }) { Text(tr("Clear")) }
                }
                Field(note, tr("A note to your guests: sizes, colours…"), lines = 3) { note = it.take(4000) }
                error?.let { Text(it, style = Type.small, color = paper.danger) }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val fields = body(
                            "title" to title.trim(), "icon" to icon, "note" to note.trim(), "day" to day,
                            "prioritized" to (list?.prioritized ?: true),
                        )
                        onSaved(oneAtATime.withLock { (if (list == null) Tudu.api.createWishList(fields) else Tudu.api.updateWishList(list.id, fields)).also { Wishes.put(it) } })
                    } catch (e: Exception) {
                        error = said(e)
                    }
                    busy = false
                }
            }) { Text(if (busy) tr("Saving…") else if (list == null) tr("Make the list") else tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

/** Bytes as a picture, read no larger than about 360 pixels. */
/** [least] is how many pixels the shorter side keeps, if it has them. */
private suspend fun decode(bytes: ByteArray?, least: Int = 360): ImageBitmap? = withContext(Dispatchers.Default) {
    bytes?.let {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(it, 0, it.size, o)
        var sample = 1
        while (minOf(o.outWidth, o.outHeight) / (sample * 2) >= least) sample *= 2
        BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }
}

@Composable
private fun Picture(bitmap: ImageBitmap?, side: Int, onLarger: (() -> Unit)? = null) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.size(side.dp).clip(shape).background(if (bitmap != null) Color.White else paper.surface2).border(1.dp, paper.border, shape)
            .then(if (bitmap != null && onLarger != null) Modifier.clickable(onClickLabel = tr("See it larger"), onClick = onLarger) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) Image(bitmap, null, contentScale = ContentScale.Fit, modifier = Modifier.matchParentSize())
        else Box(Modifier.alpha(0.5f)) { EmojiIcon("🎁", 24.sp) }
    }
}

/** A picture as large as the screen: pinch to look closer, tap to close. [small] is shown until [load] is done. */
@Composable
internal fun LargePicture(title: String, small: ImageBitmap, load: suspend () -> ByteArray?, onDismiss: () -> Unit) {
    var bitmap by remember { mutableStateOf(small) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(Unit) { decode(runCatching { load() }.getOrNull(), 1080)?.let { bitmap = it } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = tr("Close"), onClick = onDismiss)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, by, _ ->
                        zoom = (zoom * by).coerceIn(1f, 5f)
                        // Not further than its own edges.
                        val x = size.width * (zoom - 1) / 2
                        val y = size.height * (zoom - 1) / 2
                        shift = Offset((shift.x + pan.x).coerceIn(-x, x), (shift.y + pan.y).coerceIn(-y, y))
                    }
                }.padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap, title.ifBlank { tr("Picture") }, contentScale = ContentScale.Fit,
                modifier = Modifier.graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = shift.x; translationY = shift.y }
                    // As wide as the screen, or as high for a tall one.
                    .aspectRatio(bitmap.width.toFloat() / bitmap.height)
                    .clip(RoundedCornerShape(8.dp)).background(Color.White),
            )
        }
    }
}

@Composable
private fun rememberWishPicture(wish: Wish?, sharedList: Long? = null): ImageBitmap? {
    var bitmap by remember(wish?.image) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(wish?.image) { if (wish != null && wish.image.isNotEmpty()) bitmap = decode(Wishes.picture(Tudu.api, wish, sharedList)) }
    return bitmap
}

/** One list. An [id] below zero is that of a list someone else shares: their ids and one's own share the same numbers. */
@Composable
fun WishListScreen(id: Long, status: SyncStatus, pending: Int, onBack: () -> Unit) {
    if (id < 0) return SharedWishListScreen(-id, status, pending, onBack)
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lists by Wishes.lists.collectAsState()
    val w = lists.find { it.id == id }
    var error by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    // Sharing is something you do once, so it's folded away whenever the list is opened.
    var showSharing by rememberSaveable(id) { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var wish by remember { mutableStateOf<Wish?>(null) }
    var showGot by rememberSaveable { mutableStateOf(false) }
    var asking by remember { mutableStateOf<Ask?>(null) }

    fun run(work: suspend Api.() -> Unit) {
        scope.launch {
            error = try {
                oneAtATime.withLock { Tudu.api.work() }
                null
            } catch (e: Exception) {
                said(e)
            }
        }
    }
    LaunchedEffect(id) { runCatching { oneAtATime.withLock { Wishes.refresh(Tudu.api) } } }

    if (w == null) {
        Page(status, pending) {
            item("top") { PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = onBack) }
            item("gone") { Text(tr("This list no longer exists."), style = Type.body, color = paper.muted, modifier = Modifier.padding(top = 20.dp)) }
        }
        return
    }
    val address = w.address(Tudu.prefs.server)
    val listState = rememberLazyListState()
    val drag = remember(listState) { ListDrag(listState, "w") }
    drag.ids = w.open.map { it.id }
    drag.onEnd = {
        drag.drop()?.let { ids ->
            Wishes.put(w.inOrder(ids)) // shows at once
            run {
                try {
                    Wishes.put(orderWishes(id, ids))
                } catch (e: Exception) {
                    Wishes.lists.value.find { it.id == id }?.let { now -> Wishes.put(now.inOrder(w.wishes.map { it.id })) }
                    throw e
                }
            }
        }
    }

    Page(status, pending, state = listState, overlay = { DragOverlay(drag, listState) }) {
        item("top") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = onBack)
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, tr("More"), tint = paper.text) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(tr("Edit")) }, onClick = { menu = false; editing = true })
                        if (w.link != null) DropdownMenuItem(text = { Text(tr("Stop sharing")) }, onClick = {
                            menu = false
                            asking = Ask(tr("Stop sharing?"), tr("The link stops working for everyone who has it."), tr("Stop sharing")) { run { Wishes.put(shareWishList(id, false)) } }
                        })
                        DropdownMenuItem(text = { Text(tr("Clear all reservations")) }, onClick = {
                            menu = false
                            asking = Ask(tr("Clear all reservations?"), tr("This frees every gift anyone may have reserved, so the list can be used again. It can't be undone."), tr("Clear")) { run { startWishListOver(id) } }
                        })
                        DropdownMenuItem(text = { Text(tr("Delete the list"), color = paper.danger) }, onClick = {
                            menu = false
                            asking = Ask(tr("Delete the list?"), tr("Its wishes and its link go too."), tr("Delete")) { run { deleteWishList(id); Wishes.remove(id); onBack() } }
                        })
                    }
                }
            }
        }
        item("head") {
            Column(Modifier.padding(top = 8.dp, bottom = 4.dp, end = 8.dp).clickable(onClickLabel = tr("Edit")) { editing = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiIcon(w.icon.ifEmpty { "🎁" }, 32.sp, Modifier.padding(end = 10.dp))
                    Highlighted(w.title, Type.title.copy(fontSize = Type.title.fontSize * 0.75f, lineHeight = Type.title.lineHeight * 0.8f))
                }
                w.date?.let { Text(Dates.monthDay(it), style = Type.hand, color = paper.pen, modifier = Modifier.padding(top = 8.dp)) }
                if (w.note.isNotBlank()) EmojiText(w.note, style = Type.body, color = paper.text, modifier = Modifier.padding(top = 4.dp))
            }
        }
        error?.let { e -> item("err") { Text(e, style = Type.small, color = paper.danger) } }
        item("sharing") {
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp)
                    .clickable(onClickLabel = if (showSharing) tr("Close") else tr("Open")) { showSharing = !showSharing }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (showSharing) Icons.Outlined.KeyboardArrowDown else Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null, tint = paper.muted,
                )
                Text(tr("Sharing"), style = Type.hand, color = paper.muted, modifier = Modifier.padding(start = 4.dp, end = 10.dp))
                Text(w.sharedText, style = Type.small, color = paper.muted, modifier = Modifier.weight(1f))
            }
        }
        if (showSharing) item("share") {
            Column(Modifier.padding(end = 8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperButton(tr("Share with people here")) { sharing = true }
                    if (address == null) PaperButton(tr("Make a link to share")) { run { Wishes.put(shareWishList(id, true)) } }
                    else {
                        PaperButton(tr("Send the link")) {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, address)
                            context.startActivity(Intent.createChooser(send, null))
                        }
                        PaperButton(tr("Copy")) {
                            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(tr("Wish list"), address))
                        }
                    }
                }
                Text(
                    if (address == null) tr("People can open the list without an account and reserve a gift. Tudu never tells you which.")
                    else tr("Anyone with the link can reserve a gift. Tudu never tells you what is reserved. To keep the surprise, don't open the link yourself."),
                    style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        item("wishhead") { SectionHead(if (w.open.size == 1) tr("1 wish") else tr("{count} wishes", "count" to w.open.size)) }
        item("add") { Row(Modifier.padding(bottom = 6.dp)) { PaperButton(tr("Add a wish"), icon = Icons.Outlined.Add) { adding = true } } }
        if (w.open.isNotEmpty()) item("order") {
            SwitchLine(
                tr("In order of priority"), w.prioritized,
                if (w.prioritized) tr("The one you want the most comes first. Hold a wish and drag it to its place. Whoever sees the list sees the numbers.")
                else tr("Off, so the list says “Not prioritized” to whoever sees it."),
            ) { on -> run { Wishes.put(updateWishList(id, body("prioritized" to on))) } }
        }
        itemsIndexed(w.open, key = { _, x -> "w" + x.id }) { i, x ->
            Box(if (w.prioritized) Modifier.draggableTask(drag, Task(x.id, x.title), "w${x.id}") else Modifier) {
                WishCard(x, place = if (w.prioritized) i + 1 else null, onClick = { wish = x })
            }
        }
        if (w.got.isNotEmpty()) {
            item("got") {
                Text(
                    if (showGot) tr("Hide {count} you've got", "count" to w.got.size) else tr("Show {count} you've got", "count" to w.got.size), style = Type.handSmall, color = paper.muted,
                    modifier = Modifier.clickable { showGot = !showGot }.padding(12.dp),
                )
            }
            if (showGot) items(w.got, key = { "g" + it.id }) { x -> WishCard(x, onClick = { wish = x }) }
        }
    }

    if (sharing) PeopleDialog(w) { sharing = false }
    if (editing) ListDialog(w, onDismiss = { editing = false }, onSaved = { editing = false })
    if (adding) WishDialog(w, null) { adding = false }
    wish?.let { x ->
        WishDialog(w, x, onDelete = {
            wish = null
            asking = Ask(tr("Delete this wish?"), x.title, tr("Delete")) { run { Wishes.put(deleteWish(x.id)) } }
        }) { wish = null }
    }
    asking?.let { a ->
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(a.title) },
            text = { EmojiText(a.text) },
            confirmButton = { TextButton(onClick = { asking = null; a.go() }) { Text(a.yes, color = paper.danger) } },
            dismissButton = { TextButton(onClick = { asking = null }) { Text(tr("Cancel")) } },
        )
    }
}

/** Pick who with an account here can see a list and reserve from it. */
@Composable
private fun PeopleDialog(w: WishList, onDone: () -> Unit) {
    val paper = LocalPaper.current
    val scope = rememberCoroutineScope()
    var people by remember { mutableStateOf<List<ChatPerson>?>(null) }
    var picked by remember { mutableStateOf(w.people.map { it.id.toString() }) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            val me = Tudu.api.me().id
            people = Tudu.api.chatPeople().filter { it.id != me }
        } catch (e: Exception) {
            error = said(e)
        }
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(tr("Share with people here")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("They find the list in their own Wishes tab and can reserve a gift there. Tudu never tells you what is reserved."), style = Type.small, color = paper.muted)
                if (people?.isEmpty() == true) Text(tr("There's nobody else on your Tudu yet. An admin can add people in Settings."), style = Type.small, color = paper.muted)
                Chips(people.orEmpty().map { it.id.toString() to it.username }, picked) { picked = it }
                error?.let { Text(it, style = Type.small, color = paper.danger) }
            }
        },
        confirmButton = {
            TextButton(enabled = people != null && !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        oneAtATime.withLock { Wishes.put(Tudu.api.setWishListPeople(w.id, picked.map { it.toLong() })) }
                        onDone()
                    } catch (e: Exception) {
                        error = said(e)
                    }
                    busy = false
                }
            }) { Text(if (busy) tr("Saving…") else tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onDone) { Text(tr("Cancel")) } },
    )
}

/** Someone else's list: see what is still free, and reserve it. */
@Composable
private fun SharedWishListScreen(id: Long, status: SyncStatus, pending: Int, onBack: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lists by Wishes.shared.collectAsState()
    val w = lists.find { it.id == id }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun give(wish: Long, count: Int) {
        if (busy) return
        busy = true
        scope.launch {
            error = try {
                oneAtATime.withLock { Wishes.putShared(Tudu.api.giveWish(id, wish, count)) }
                null
            } catch (e: Exception) {
                // Someone else may have been first, or the wish may be gone.
                runCatching { oneAtATime.withLock { Wishes.refresh(Tudu.api) } }
                said(e)
            }
            busy = false
        }
    }
    LaunchedEffect(id) { runCatching { oneAtATime.withLock { Wishes.refresh(Tudu.api) } } }

    Page(status, pending) {
        item("top") { PaperButton(icon = Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = tr("Back"), onClick = onBack) }
        if (w == null) {
            item("gone") { Text(tr("This list is no longer shared with you."), style = Type.body, color = paper.muted, modifier = Modifier.padding(top = 20.dp)) }
            return@Page
        }
        item("head") {
            Column(Modifier.padding(top = 8.dp, bottom = 8.dp, end = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EmojiIcon(w.icon.ifEmpty { "🎁" }, 32.sp, Modifier.padding(end = 10.dp))
                    Highlighted(w.title, Type.title.copy(fontSize = Type.title.fontSize * 0.75f, lineHeight = Type.title.lineHeight * 0.8f))
                }
                Text(listOfNotNull(tr("From {owner}", "owner" to w.owner), w.date?.let { Dates.monthDay(it) }).joinToString(" · "), style = Type.hand, color = paper.pen, modifier = Modifier.padding(top = 8.dp))
                if (w.note.isNotBlank()) EmojiText(w.note, style = Type.body, color = paper.text, modifier = Modifier.padding(top = 4.dp))
                Text(
                    tr("Reserve what you'd like to give, so nobody else buys it too. {owner} isn't told that it's reserved, and nobody is told that it was you.", "owner" to w.owner),
                    style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        error?.let { e -> item("err") { Text(e, style = Type.small, color = paper.danger) } }
        items(w.mine.filter { it.gone.isNotEmpty() }, key = { "gone" + it.wish_id }) { m ->
            Card(onClick = { give(m.wish_id, 0) }) {
                EmojiText(
                    tr("You reserved “{m}”, but", "m" to m.title) + " " + (if (m.gone == "received") tr("it's been marked as received.") else tr("it's no longer on the list.")),
                    style = Type.body, color = paper.text, modifier = Modifier.weight(1f),
                )
                PaperButton("OK") { give(m.wish_id, 0) }
            }
        }
        if (w.wishes.isEmpty()) item("empty") { Text(tr("There's nothing on this list right now."), style = Type.body, color = paper.muted) }
        else item("order") { Text(w.orderText, style = Type.small, color = paper.muted, modifier = Modifier.padding(vertical = 4.dp)) }
        items(w.sorted, key = { "w" + it.id }) { x ->
            val mine = w.giving(x)
            val left = w.left(x)
            WishCard(x, w.id, faded = left == 0 && mine == 0, place = w.place(x), onClick = { if (x.url.isNotEmpty()) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(x.url))) } }) {
                if (mine > 0) Text(tr("You're giving {n}", "n" to if (x.quantity == 1) tr("this") else if (mine == 1) tr("one") else "$mine"), style = Type.handSmall, color = paper.pen)
                if (left == 0 && mine == 0) Text(tr("Someone is already giving this"), style = Type.small, color = paper.muted)
                else if (x.quantity > 1) Text(tr("{w} of {quantity} still free", "w" to left, "quantity" to x.quantity), style = Type.small, color = paper.muted)
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (left > 0) PaperButton(if (mine > 0) tr("One more") else tr("I'll give this")) { give(x.id, mine + 1) }
                    if (mine > 0) PaperButton(tr("Change my mind")) { give(x.id, 0) }
                }
            }
        }
    }
}

/** Something to confirm first. */
private class Ask(val title: String, val text: String, val yes: String, val go: () -> Unit)

@Composable
private fun WishCard(x: Wish, sharedList: Long? = null, faded: Boolean = x.received, place: Int? = null, onClick: () -> Unit, more: @Composable () -> Unit = {}) {
    val paper = LocalPaper.current
    Card(onClick, faded = faded) {
        val picture = rememberWishPicture(x, sharedList)
        var larger by remember { mutableStateOf(false) }
        Picture(picture, 76) { larger = true }
        if (larger && picture != null) LargePicture(x.title, picture, { Wishes.picture(Tudu.api, x, sharedList) }) { larger = false }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row {
                if (place != null) Text(
                    "$place", style = Type.small.copy(fontWeight = FontWeight.SemiBold), color = paper.surface, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(end = 8.dp).background(paper.text, RoundedCornerShape(12.dp)).widthIn(min = 24.dp).padding(horizontal = 6.dp, vertical = 2.dp),
                )
                EmojiText(if (x.quantity > 1) "${x.title}  × ${x.quantity}" else x.title, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
            }
            if (x.favourite && place == null) Text(tr("Wished for the most"), style = Type.handSmall, color = paper.pen)
            if (x.note.isNotBlank()) EmojiText(x.note, style = Type.small, color = paper.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (x.facts.isNotEmpty()) Text(x.facts, style = Type.small, color = paper.muted)
            more()
        }
    }
}

/** The picture copied last, in the browser or another app; null when something else was copied. */
internal fun copiedPicture(context: Context): Uri? {
    val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip ?: return null
    return (0 until clip.itemCount).firstNotNullOfOrNull { clip.getItemAt(it).uri?.takeIf { uri -> uri.scheme == "content" } }
}

/** A picture chosen on the phone, no side longer than [side]. */
internal suspend fun readPicture(context: Context, uri: Uri, side: Int = 1280): ByteArray? = withContext(Dispatchers.IO) {
    runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { PlantsRepo.shrink(it, side) } }.getOrNull()
}

/** Add a wish, or change one. A link to a shop fills in the rest. */
@Composable
private fun WishDialog(list: WishList, wish: Wish?, onDelete: (() -> Unit)? = null, onDone: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(wish?.url ?: "") }
    var title by remember { mutableStateOf(wish?.title ?: "") }
    var note by remember { mutableStateOf(wish?.note ?: "") }
    var price by remember { mutableStateOf(wish?.price?.let { num(it) } ?: "") }
    var currency by remember { mutableStateOf(wish?.currency ?: list.wishes.lastOrNull { it.currency.isNotEmpty() }?.currency ?: "") }
    var quantity by remember { mutableStateOf((wish?.quantity ?: 1).toString()) }
    var favourite by remember { mutableStateOf(wish?.favourite ?: false) }
    /** The picture on the shop's page, or a photo from the phone. */
    var found by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var photoShown by remember { mutableStateOf<ImageBitmap?>(null) }
    var noPicture by remember { mutableStateOf(false) }
    var looking by remember { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    val pictures = remember { PictureFinder() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var shopping by remember { mutableStateOf(false) }
    var shopHint by remember { mutableStateOf("") }
    /** Children's accounts can't search for shops, and older servers don't know how. */
    var canFindShops by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { canFindShops = runCatching { Tudu.api.me().is_child == false }.getOrDefault(false) }
    val kept = rememberWishPicture(wish)

    suspend fun use(jpeg: ByteArray?) {
        val shown = decode(jpeg)
        if (jpeg == null || shown == null) error = tr("Couldn't read the picture")
        else { photo = jpeg; photoShown = shown; found = ""; noPicture = false; error = null }
    }

    fun use(uri: Uri) {
        scope.launch { use(readPicture(context, uri)) }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? -> if (uri != null) use(uri) }

    fun paste() {
        val uri = copiedPicture(context)
        if (uri == null) error = tr("There's no picture to paste. Copy one first.") else use(uri)
    }

    fun look() {
        looking = true
        error = null
        scope.launch {
            try {
                val p = Tudu.api.previewWish(url.trim())
                // What was written by hand stays.
                if (title.isBlank()) title = p.title
                if (price.isBlank() && p.price != null) { price = num(p.price); currency = p.currency.ifEmpty { currency } }
                if (p.image_url.isNotEmpty() && photo == null && wish?.image.isNullOrEmpty()) found = p.image_url
                if (p.hint.isNotEmpty()) error = p.hint
                else if (p.title.isEmpty() && p.image_url.isEmpty()) error = tr("That page doesn't say what it sells, so fill in the rest yourself.")
            } catch (e: Exception) {
                error = said(e)
            }
            looking = false
        }
    }

    fun save() {
        busy = true
        error = null
        scope.launch {
            try {
                oneAtATime.withLock {
                    val pairs = arrayOf<Pair<String, Any?>>(
                        "title" to title.trim(), "note" to note.trim(), "url" to url.trim(),
                        "price" to price.replace(',', '.').trim().toDoubleOrNull()?.takeIf { it >= 0 }, "currency" to currency.trim(),
                        "quantity" to (quantity.trim().toIntOrNull() ?: 1).coerceIn(1, 99), "favourite" to favourite, "image_url" to found,
                    )
                    val before = Wishes.lists.value.find { it.id == list.id }?.wishes.orEmpty().map { it.id }.toSet()
                    var saved = if (wish == null) Tudu.api.addWish(list.id, body(*pairs)) else Tudu.api.updateWish(wish.id, body(*pairs))
                    Wishes.put(saved)
                    val id = wish?.id ?: saved.wishes.find { it.id !in before }?.id
                    if (id != null) {
                        photo?.let { saved = Tudu.api.setWishPicture(id, it) }
                        if (noPicture && !wish?.image.isNullOrEmpty()) saved = Tudu.api.deleteWishPicture(id)
                    }
                    Wishes.put(saved)
                }
                onDone()
            } catch (e: Exception) {
                error = said(e)
            }
            busy = false
        }
    }

    if (shopping) ShopSearchDialog(title, onDismiss = { shopping = false }) { s ->
        // Its link and price replace what was there, the rest only fills gaps.
        shopping = false
        error = null
        url = s.url
        if (title.isBlank()) title = s.title.take(300)
        s.price?.let { price = num(it); currency = s.currency.ifEmpty { currency } }
        if (s.image_url.isNotEmpty() && photo == null && wish?.image.isNullOrEmpty()) found = s.image_url
        shopHint = if (s.price != null) tr("Link and price are from {site} now.", "site" to s.site) else tr("The link goes to {site} now. Check the price there.", "site" to s.site)
    }
    if (finding) PictureSearchDialog(pictures.also { it.start(title) }, onDismiss = { finding = false }) { jpeg, words ->
        finding = false
        if (title.isBlank()) title = words
        scope.launch { use(jpeg) }
    }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (wish == null) tr("Add a wish") else tr("Wish")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(url, tr("Link to a shop, if you have one"), type = KeyboardType.Uri) { url = it.take(2000) }
                if (url.isNotBlank()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (url.trim() != wish?.url) PaperButton(if (looking) tr("Looking…") else tr("Fill in from the shop")) { if (!looking) look() }
                    else PaperButton(tr("Open the shop")) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(wish.url))) } }
                }
                if (canFindShops) PaperButton(tr("Find a shop")) { if (!looking) shopping = true }
                if (shopHint.isNotEmpty()) Text(shopHint, style = Type.small, color = paper.muted)
                Field(title, tr("What do you wish for?")) { title = it.take(300) }
                Field(note, tr("Size, colour, anything they should know"), lines = 2) { note = it.take(2000) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(price, tr("Price"), Modifier.weight(1.2f), KeyboardType.Decimal) { price = it.take(15) }
                    Field(currency, tr("Currency"), Modifier.weight(1f)) { currency = it.take(10) }
                    Field(quantity, tr("How many"), Modifier.weight(1f), KeyboardType.Number) { quantity = it.take(2) }
                }
                // In a list in order of priority the first one says it already.
                if (!list.prioritized) Row(Modifier.fillMaxWidth().clickable { favourite = !favourite }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(favourite, { favourite = it })
                    Text(tr("Wished for the most"), style = Type.body, color = paper.text)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    val shown = photoShown ?: kept.takeIf { !noPicture }
                    if (shown != null) {
                        var larger by remember { mutableStateOf(false) }
                        Picture(shown, 64) { larger = true }
                        if (larger) LargePicture(title, shown, { photo ?: wish?.let { Wishes.picture(Tudu.api, it) } }) { larger = false }
                    }
                    PaperButton(if (shown != null) tr("Change") else tr("Add a picture")) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    PaperButton(if (shown != null && pictures.searched.isNotEmpty()) tr("Find another") else tr("Find a picture")) { finding = true }
                    PaperButton(tr("Paste picture")) { paste() }
                    if (shown != null) TextButton(onClick = { photo = null; photoShown = null; noPicture = true }) { Text(tr("Remove")) }
                }
                if (found.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("The shop's picture comes along."), style = Type.small, color = paper.muted, modifier = Modifier.weight(1f))
                    TextButton(onClick = { found = "" }) { Text(tr("Don't")) }
                }
                if (wish != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperButton(if (wish.received) tr("Wish for it again") else tr("I've got it")) {
                        if (!busy) {
                            busy = true
                            scope.launch {
                                try {
                                    oneAtATime.withLock { Wishes.put(Tudu.api.updateWish(wish.id, body("received" to !wish.received))) }
                                    onDone()
                                } catch (e: Exception) {
                                    error = said(e)
                                }
                                busy = false
                            }
                        }
                    }
                    if (onDelete != null) TextButton(onClick = onDelete) { Text(tr("Delete"), color = paper.danger) }
                }
                error?.let { Text(it, style = Type.small, color = paper.danger) }
            }
        },
        confirmButton = { TextButton(enabled = title.isNotBlank() && !busy && !looking, onClick = ::save) { Text(if (busy) tr("Saving…") else tr("Save")) } },
        dismissButton = { TextButton(onClick = onDone) { Text(tr("Cancel")) } },
    )
}

/** Search shops for a wish, in a country, anywhere or only in saved shops, and pick one. */
@Composable
private fun ShopSearchDialog(query: String, onDismiss: () -> Unit, onPick: (ShopFound) -> Unit) {
    val scope = rememberCoroutineScope()
    var words by remember { mutableStateOf(query.trim()) }
    var found by remember { mutableStateOf<List<ShopFound>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var say by remember { mutableStateOf("") }
    var choices by remember { mutableStateOf(ShopChoices(listOf(ShopPlace("dk", tr("Denmark (.dk)"))), "dk")) }
    var where by remember { mutableStateOf("dk") }
    var managing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var shopSay by remember { mutableStateOf("") }
    var asked by remember { mutableStateOf(0) }

    fun search() {
        if (words.isBlank()) return
        val mine = ++asked
        busy = true
        say = tr("Looking in the shops. This can take a little while.")
        found = emptyList()
        scope.launch {
            val (shops, text) = try {
                val r = Tudu.api.findShops(words.trim().take(300), where)
                r to if (r.isEmpty()) tr("Nothing found. Try other words, the name in that country's language, or another place.") else tr("Tap the right one. Check that it's the same thing.")
            } catch (e: Exception) {
                emptyList<ShopFound>() to said(e)
            }
            // Another place may have been chosen meanwhile.
            if (mine != asked) return@launch
            found = shops
            say = text
            busy = false
        }
    }

    fun change(done: () -> Unit = {}, action: suspend () -> ShopChoices) {
        if (saving) return
        saving = true
        shopSay = ""
        scope.launch {
            try {
                choices = action()
                where = choices.keep(where)
                done()
            } catch (e: Exception) {
                shopSay = said(e)
            }
            saving = false
        }
    }

    LaunchedEffect(Unit) {
        runCatching { Tudu.api.shopChoices() }.onSuccess { choices = it; where = it.place }
        search()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Find a shop")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(words, tr("What are you looking for?")) { words = it.take(300) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice(choices.nameOf(where), choices.options) { where = it; search() }
                    PaperButton(tr("My shops"), selected = managing) { managing = !managing }
                    PaperButton(if (busy) tr("Searching…") else tr("Search")) { if (!busy) search() }
                }
                if (managing) MyShops(choices, onAdd = { url, done -> change(done) { Tudu.api.saveShop(url) } }) { id -> change { Tudu.api.forgetShop(id) } }
                if (shopSay.isNotEmpty()) Text(shopSay, style = Type.small, color = LocalPaper.current.danger)
                ShopResults(found, say, saved = choices.shops.map { it.site }.toSet(), onSave = { s -> change { Tudu.api.saveShop(s.url) } }, onPick = onPick)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

/** The saved shops: add one, or take one away. */
@Composable
internal fun MyShops(choices: ShopChoices, onAdd: (String, () -> Unit) -> Unit, onRemove: (Long) -> Unit) {
    val paper = LocalPaper.current
    var address by remember { mutableStateOf("") }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(address, tr("shop.dk, or a link to it"), Modifier.weight(1f), KeyboardType.Uri) { address = it.take(2000) }
            TextButton(enabled = address.isNotBlank(), onClick = { onAdd(address.trim()) { address = "" } }) { Text(tr("Save shop")) }
        }
        if (choices.shops.isEmpty()) Text(tr("No shops saved yet. Add one here, or tap Save shop under one you find."), style = Type.small, color = paper.muted)
        choices.shops.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.site, style = Type.body, color = paper.text, modifier = Modifier.weight(1f))
                TextButton(onClick = { onRemove(s.id) }) { Text(tr("Remove"), color = paper.danger) }
            }
        }
    }
}

@Composable
internal fun ShopResults(
    found: List<ShopFound>, say: String, saved: Set<String>, load: suspend (String) -> ByteArray? = { Tudu.api.webImage(it) },
    onSave: (ShopFound) -> Unit, onPick: (ShopFound) -> Unit,
) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    if (say.isNotEmpty()) Text(say, style = Type.small, color = paper.muted)
    Column {
        found.forEach { s ->
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = tr("Use this shop")) { onPick(s) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.Top,
            ) {
                var bitmap by remember(s.image_url) { mutableStateOf<ImageBitmap?>(null) }
                LaunchedEffect(s.image_url) { if (s.image_url.startsWith("https://")) bitmap = decode(runCatching { load(s.image_url) }.getOrNull()) }
                Picture(bitmap, 48)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = Type.small, color = paper.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(s.facts, style = Type.small, color = paper.muted)
                    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperButton(tr("Look")) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(s.url))) } }
                        if (s.site in saved) Text(tr("Saved"), style = Type.small, color = paper.muted, modifier = Modifier.align(Alignment.CenterVertically)) else PaperButton(tr("Save shop")) { onSave(s) }
                    }
                }
            }
        }
    }
}

/** A search for pictures. It outlives its dialog, so a wrong pick is easily swapped for another. */
internal class PictureFinder(private val find: suspend (String, Int) -> List<PictureFound> = { words, page -> Tudu.api.findPictures(words, page) }) {
    var words by mutableStateOf("")
    /** The words the pictures are for: the field may have been changed since. */
    var searched by mutableStateOf("")
        private set
    var found by mutableStateOf<List<PictureFound>>(emptyList())
        private set
    var say by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    /** Whether there may be more for the same words. */
    var more by mutableStateOf(false)
        private set
    private var page = 1

    fun start(title: String) {
        if (searched.isEmpty() && words.isEmpty()) words = title.trim()
    }

    suspend fun search() = ask {
        searched = words.trim().take(300)
        found = emptyList()
        more = false
        page = 1
        found = find(searched, 1).distinctBy { it.image_url }
        more = found.isNotEmpty()
        if (found.isEmpty()) tr("No pictures found. Try other words.") else tr("Tap the one that fits, or search again with other words.")
    }

    suspend fun next() = ask {
        val before = found.size
        found = (found + find(searched, page + 1)).distinctBy { it.image_url }
        page++
        more = found.size > before
        if (more) "" else tr("That's all for these words. Try other words above.")
    }

    private suspend fun ask(what: suspend () -> String) {
        if (busy) return
        busy = true
        say = ""
        try {
            say = what()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            say = said(e)
        } finally {
            busy = false
        }
    }
}

/** Search the web for a picture of a wish, and pick one. */
@Composable
private fun PictureSearchDialog(finder: PictureFinder, onDismiss: () -> Unit, onPick: (ByteArray, String) -> Unit) {
    val scope = rememberCoroutineScope()
    var copying by remember { mutableStateOf(false) }

    fun search() {
        if (finder.words.isNotBlank() && !copying) scope.launch { finder.search() }
    }

    fun take(p: PictureFound) {
        if (copying) return
        copying = true
        scope.launch {
            // Some sites don't let anyone copy the full picture; the small one is better than none.
            var jpeg: ByteArray? = null
            for (url in listOf(p.image_url, p.thumb_url)) {
                if (jpeg == null) jpeg = runCatching { Tudu.api.fetchPicture(url) }.getOrNull()
            }
            copying = false
            val picture = jpeg?.let { withContext(Dispatchers.Default) { runCatching { PlantsRepo.shrink(it, 1280) }.getOrNull() } }
            if (picture != null) onPick(picture, finder.searched) else finder.say = tr("That site didn't let Tudu copy the picture. Pick another one.")
        }
    }

    LaunchedEffect(Unit) { if (finder.found.isEmpty()) search() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Find a picture")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(finder.words, tr("What should be in the picture?")) { finder.words = it.take(300) }
                PaperButton(if (finder.busy) tr("Searching…") else tr("Search")) { search() }
                PictureGrid(
                    finder.found, if (copying) tr("Copying the picture…") else finder.say,
                    onMore = if (finder.more) ({ if (!copying) scope.launch { finder.next() } }) else null, onPick = ::take,
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

@Composable
internal fun PictureGrid(
    found: List<PictureFound>, say: String, load: suspend (String) -> ByteArray? = { Tudu.api.webImage(it) }, onMore: (() -> Unit)? = null, onPick: (PictureFound) -> Unit,
) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(8.dp)
    if (say.isNotEmpty()) Text(say, style = Type.small, color = paper.muted)
    LazyVerticalGrid(
        GridCells.Fixed(3), Modifier.heightIn(max = 360.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(found, key = { it.image_url }) { p ->
            var bitmap by remember { mutableStateOf<ImageBitmap?>(null) }
            LaunchedEffect(p.thumb_url) { bitmap = decode(runCatching { load(p.thumb_url) }.getOrNull()) }
            Box(
                Modifier.aspectRatio(1f).clip(shape).background(if (bitmap != null) Color.White else paper.surface2).border(1.dp, paper.border, shape)
                    .clickable(onClickLabel = tr("Use this picture")) { onPick(p) },
            ) { bitmap?.let { Image(it, p.title.ifEmpty { tr("Picture") }, contentScale = ContentScale.Fit, modifier = Modifier.matchParentSize()) } }
        }
        // After the last picture, where someone looks who hasn't found the right one.
        if (onMore != null) item(key = "more", span = { GridItemSpan(maxLineSpan) }) { Box(contentAlignment = Alignment.Center) { PaperButton(tr("More pictures")) { onMore() } } }
    }
}

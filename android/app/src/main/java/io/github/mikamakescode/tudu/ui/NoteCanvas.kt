package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.data.HIDDEN_TEXT
import io.github.mikamakescode.tudu.data.Notes
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import io.github.mikamakescode.tudu.tr

// JSON Canvas (jsoncanvas.org), the format Obsidian's canvas files use.

@Serializable
data class CanvasNode(
    val id: String,
    val type: String = "text",
    val x: Double = 0.0,
    val y: Double = 0.0,
    val width: Double = 260.0,
    val height: Double = 120.0,
    val text: String? = null,
    val file: String? = null,
    val subpath: String? = null,
    val url: String? = null,
    val label: String? = null,
    val color: String? = null,
)

@Serializable
data class CanvasEdge(
    val id: String,
    val fromNode: String,
    val toNode: String,
    val fromSide: String? = null,
    val toSide: String? = null,
    val fromEnd: String? = null,
    val toEnd: String? = null,
    val label: String? = null,
    val color: String? = null,
)

@Serializable
data class CanvasData(val nodes: List<CanvasNode> = emptyList(), val edges: List<CanvasEdge> = emptyList())

private val canvasJson = Json { ignoreUnknownKeys = true; explicitNulls = false; prettyPrint = true }

fun parseCanvas(text: String): CanvasData = runCatching { canvasJson.decodeFromString(CanvasData.serializer(), text.ifBlank { "{}" }) }.getOrDefault(CanvasData())

/** Whole numbers stay whole, as Obsidian writes them. */
fun canvasText(d: CanvasData): String = canvasJson.encodeToString(CanvasData.serializer(), d).replace(Regex("(\"(?:x|y|width|height)\": -?\\d+)\\.0\\b"), "$1")

private val CANVAS_COLOURS = mapOf(
    "1" to Color(0xFFE0533D), "2" to Color(0xFFE8912D), "3" to Color(0xFFE0C431),
    "4" to Color(0xFF47A35A), "5" to Color(0xFF3FA7B5), "6" to Color(0xFF8D5CC4),
)

private fun colourOf(c: String?): Color? = c?.let { CANVAS_COLOURS[it] ?: runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() }

/**
 * A canvas note: cards on a board, with lines between them. Pinch to zoom, drag the board to
 * move around, drag a card to move it, tap a card to pick it (then edit, colour, connect or
 * delete it from the bar), tap a note card twice to open the note.
 */
@Composable
fun CanvasBoard(body: String, canEdit: Boolean, owner: Long, onChange: (String) -> Unit, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val paper = LocalPaper.current
    val density = LocalDensity.current
    var board by remember { mutableStateOf(parseCanvas(body)) }
    var lastSent by remember { mutableStateOf(body) }
    LaunchedEffect(body) { if (body != lastSent) { board = parseCanvas(body); lastSent = body } }
    fun save(d: CanvasData) {
        board = d
        lastSent = canvasText(d)
        onChange(lastSent)
    }

    var k by remember { mutableFloatStateOf(0.6f) }
    var tx by remember { mutableFloatStateOf(0f) }
    var ty by remember { mutableFloatStateOf(0f) }
    var boxW by remember { mutableFloatStateOf(1f) }
    var boxH by remember { mutableFloatStateOf(1f) }
    var fitted by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<String?>(null) }
    var connecting by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CanvasNode?>(null) }
    val px = with(density) { 1.dp.toPx() }

    fun fit() {
        val ns = board.nodes
        if (ns.isEmpty()) { k = 0.8f; tx = boxW / 2; ty = boxH / 3; return }
        val x0 = ns.minOf { it.x }; val y0 = ns.minOf { it.y }
        val x1 = ns.maxOf { it.x + it.width }; val y1 = ns.maxOf { it.y + it.height }
        k = minOf(1.2f, maxOf(0.15f, minOf((boxW - 40) / ((x1 - x0) * px).toFloat(), (boxH - 40) / ((y1 - y0) * px).toFloat())))
        tx = boxW / 2 - (((x0 + x1) / 2) * px * k).toFloat()
        ty = boxH / 2 - (((y0 + y1) / 2) * px * k).toFloat()
    }
    LaunchedEffect(boxW, boxH) { if (!fitted && boxW > 1) { fit(); fitted = true } }

    fun centre(): Pair<Double, Double> = (((boxW / 2 - tx) / k) / px).toDouble() to (((boxH / 2 - ty) / k) / px).toDouble()
    fun newId() = java.util.UUID.randomUUID().toString().replace("-", "").take(16)

    Column(modifier) {
        if (canEdit) Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            val sel = board.nodes.find { it.id == selected }
            if (sel == null) {
                BoardTool(tr("+ Card")) {
                    val (cx, cy) = centre()
                    val n = CanvasNode(newId(), "text", (cx - 130).roundToInt().toDouble(), (cy - 60).roundToInt().toDouble(), 260.0, 120.0, text = "")
                    save(board.copy(nodes = board.nodes + n))
                    editing = n
                }
                BoardTool(tr("Fit")) { fit() }
            } else {
                if (sel.type == "text" || sel.type == "group") BoardTool(if (sel.type == "group") tr("Name") else tr("Edit")) { editing = sel }
                BoardTool(if (connecting) tr("Tap a card…") else tr("Connect")) { connecting = !connecting }
                CANVAS_COLOURS.forEach { (key, c) ->
                    Box(Modifier.size(28.dp).clip(CircleShape).background(c).clickable {
                        save(board.copy(nodes = board.nodes.map { if (it.id == sel.id) it.copy(color = if (it.color == key) null else key) else it }))
                    })
                }
                BoardTool(tr("Delete"), danger = true) {
                    save(CanvasData(board.nodes.filter { it.id != sel.id }, board.edges.filter { it.fromNode != sel.id && it.toNode != sel.id }))
                    selected = null
                }
                BoardTool("✕") { selected = null; connecting = false }
            }
        }
        Box(
            Modifier.fillMaxWidth().height(520.dp).clip(RoundedCornerShape(10.dp))
                .border(1.dp, paper.border, RoundedCornerShape(10.dp)).background(paper.surface).clipToBounds()
                .onSizeChanged { boxW = it.width.toFloat(); boxH = it.height.toFloat() }
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val nk = (k * zoom).coerceIn(0.1f, 2.5f)
                        tx = centroid.x - (centroid.x - tx) * (nk / k) + pan.x
                        ty = centroid.y - (centroid.y - ty) * (nk / k) + pan.y
                        k = nk
                    }
                }
                .pointerInput(Unit) { detectTapGestures { selected = null; connecting = false } }
                .drawBehind {
                    // Dots on the board, moving with it.
                    val step = 24 * px * k
                    if (step > 6) {
                        var x = tx % step
                        while (x < size.width) {
                            var y = ty % step
                            while (y < size.height) {
                                drawCircle(paper.muted.copy(alpha = 0.35f), 1.2f * px, Offset(x, y))
                                y += step
                            }
                            x += step
                        }
                    }
                },
        ) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    translationX = tx; translationY = ty; scaleX = k; scaleY = k
                    transformOrigin = TransformOrigin(0f, 0f)
                },
            ) {
                // The lines, under the cards.
                Box(Modifier.fillMaxSize().drawBehind {
                    for (e in board.edges) {
                        val a = board.nodes.find { it.id == e.fromNode } ?: continue
                        val b = board.nodes.find { it.id == e.toNode } ?: continue
                        val (fs, ts) = sides(a, b, e)
                        val p = anchor(a, fs, px)
                        val q = anchor(b, ts, px)
                        val len = maxOf(40f * px, hypot(q.x - p.x, q.y - p.y) / 2.5f)
                        val path = Path().apply {
                            moveTo(p.x, p.y)
                            cubicTo(p.x + dir(fs).x * len, p.y + dir(fs).y * len, q.x + dir(ts).x * len, q.y + dir(ts).y * len, q.x, q.y)
                        }
                        val c = colourOf(e.color) ?: paper.text.copy(alpha = 0.55f)
                        drawPath(path, c, style = Stroke(2.5f * px))
                        if (e.toEnd != "none") {
                            val d = dir(ts)
                            val tip = Path().apply {
                                moveTo(q.x, q.y)
                                lineTo(q.x + d.x * 12 * px - d.y * 6 * px, q.y + d.y * 12 * px + d.x * 6 * px)
                                lineTo(q.x + d.x * 12 * px + d.y * 6 * px, q.y + d.y * 12 * px - d.x * 6 * px)
                                close()
                            }
                            drawPath(tip, c)
                        }
                    }
                })
                val ordered = board.nodes.sortedBy { if (it.type == "group") 0 else 1 }
                for (n in ordered) {
                    val c = colourOf(n.color)
                    val isSel = n.id == selected
                    val shape = RoundedCornerShape(10.dp)
                    Box(
                        Modifier
                            .offset { IntOffset((n.x * px).roundToInt(), (n.y * px).roundToInt()) }
                            .size(n.width.dp, n.height.dp)
                            .then(if (n.type == "group") Modifier.background((c ?: paper.muted).copy(alpha = 0.08f), shape) else Modifier.background(paper.surface, shape))
                            .border(if (isSel) 3.dp else 2.dp, if (isSel) paper.pen else c ?: paper.borderStrong, shape)
                            .pointerInput(n.id, canEdit) {
                                detectTapGestures(
                                    onTap = {
                                        val s = selected
                                        if (connecting && s != null && s != n.id) {
                                            save(board.copy(edges = board.edges + CanvasEdge(newId(), s, n.id)))
                                            connecting = false
                                            selected = n.id
                                        } else if (s == n.id && n.type == "file" && n.file != null) onOpen(n.file.removeSuffix(".md"))
                                        else selected = n.id
                                    },
                                    onDoubleTap = {
                                        if (n.type == "file" && n.file != null) onOpen(n.file.removeSuffix(".md"))
                                        else if (canEdit && n.type == "text") editing = n
                                    },
                                )
                            }
                            .then(if (canEdit) Modifier.pointerInput(n.id) {
                                var moved = Offset.Zero
                                detectDragGestures(
                                    onDragStart = { moved = Offset.Zero; selected = n.id },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        moved += amount
                                        // Move what's inside a group along with it.
                                        val inside = if (n.type == "group") board.nodes.filter { m -> m.id != n.id && m.x >= n.x && m.y >= n.y && m.x + m.width <= n.x + n.width && m.y + m.height <= n.y + n.height }.map { it.id }.toSet() else emptySet()
                                        val dx = amount.x / px
                                        val dy = amount.y / px
                                        board = board.copy(nodes = board.nodes.map { m -> if (m.id == n.id || m.id in inside) m.copy(x = m.x + dx, y = m.y + dy) else m })
                                    },
                                    onDragEnd = {
                                        if (abs(moved.x) + abs(moved.y) > 2) save(board.copy(nodes = board.nodes.map { m -> m.copy(x = (m.x / 10).roundToInt() * 10.0, y = (m.y / 10).roundToInt() * 10.0) }))
                                    },
                                )
                            } else Modifier),
                    ) {
                        CardContent(n, owner)
                    }
                }
            }
            if (board.nodes.isEmpty()) Text(
                if (canEdit) tr("Tap “+ Card” to start. Pick a card, then “Connect” and tap another card to draw a line.") else tr("This canvas is empty."),
                style = Type.small, color = paper.muted, modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        }
    }

    editing?.let { n ->
        var text by remember(n.id) { mutableStateOf(if (n.type == "group") n.label.orEmpty() else n.text.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (n.type == "group") tr("Group name") else tr("Card")) },
            text = { EmojiOutlinedField(text, { text = it }, minLines = if (n.type == "group") 1 else 4, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = {
                    save(board.copy(nodes = board.nodes.map { if (it.id == n.id) (if (n.type == "group") it.copy(label = text) else it.copy(text = text)) else it }))
                    editing = null
                }) { Text(tr("Save")) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(tr("Cancel")) } },
        )
    }
}

@Composable
private fun CardContent(n: CanvasNode, owner: Long) {
    val paper = LocalPaper.current
    when (n.type) {
        "group" -> Text(n.label.orEmpty(), style = Type.label, color = paper.text, modifier = Modifier.offset(y = (-26).dp).padding(start = 4.dp))
        "text" -> Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).clipToBounds()) {
            if (n.text.isNullOrBlank()) Text(tr("Empty card"), style = Type.small, color = paper.muted)
            else NoteText(n.text, owner)
        }
        "file" -> {
            val name = n.file.orEmpty().removeSuffix(".md")
            val target = Notes.findByTitle(name) ?: Notes.findByTitle(name.substringAfterLast('/'))
            Column(Modifier.clipToBounds()) {
                Text(target?.title?.ifBlank { tr("Untitled") } ?: name.substringAfterLast('/'), style = Type.label.copy(fontSize = 14.sp), color = if (target != null) paper.pen else paper.muted,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp))
                Box(Modifier.fillMaxWidth().heightIn(min = 1.dp, max = 1.dp).background(paper.border))
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    when {
                        target?.hidden == true -> Text(HIDDEN_TEXT, style = Type.small, color = paper.muted)
                        target != null && target.kind != "canvas" -> NoteText(target.body, owner)
                        target != null -> Text(tr("A canvas"), style = Type.small, color = paper.muted)
                        else -> Notes.findFile(n.file.orEmpty(), owner)?.let { NotePicture(it.id, it.name) }
                    }
                }
            }
        }
        "link" -> Text("🔗 ${n.url.orEmpty()}", style = Type.small, color = paper.pen, modifier = Modifier.padding(12.dp))
    }
}

@Composable
private fun BoardTool(text: String, danger: Boolean = false, onClick: () -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(8.dp)
    Text(
        text, style = Type.small, color = if (danger) paper.danger else paper.text,
        modifier = Modifier.clip(shape).border(1.dp, paper.border, shape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
    )
}

private fun sides(a: CanvasNode, b: CanvasNode, e: CanvasEdge): Pair<String, String> {
    if (e.fromSide != null && e.toSide != null) return e.fromSide to e.toSide
    val dx = b.x + b.width / 2 - (a.x + a.width / 2)
    val dy = b.y + b.height / 2 - (a.y + a.height / 2)
    return if (abs(dx) > abs(dy)) (if (dx > 0) "right" to "left" else "left" to "right") else (if (dy > 0) "bottom" to "top" else "top" to "bottom")
}

private fun anchor(n: CanvasNode, side: String, px: Float): Offset = when (side) {
    "top" -> Offset(((n.x + n.width / 2) * px).toFloat(), (n.y * px).toFloat())
    "bottom" -> Offset(((n.x + n.width / 2) * px).toFloat(), ((n.y + n.height) * px).toFloat())
    "left" -> Offset((n.x * px).toFloat(), ((n.y + n.height / 2) * px).toFloat())
    else -> Offset(((n.x + n.width) * px).toFloat(), ((n.y + n.height / 2) * px).toFloat())
}

private fun dir(side: String): Offset = when (side) {
    "top" -> Offset(0f, -1f)
    "bottom" -> Offset(0f, 1f)
    "left" -> Offset(-1f, 0f)
    else -> Offset(1f, 0f)
}

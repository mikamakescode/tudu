package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.data.Notes
import io.github.mikamakescode.tudu.data.linksOf
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import io.github.mikamakescode.tudu.tr

private class GNode(val id: String, var label: String, val missing: Boolean, var x: Float, var y: Float) {
    var vx = 0f
    var vy = 0f
    var deg = 0
}

/**
 * Notes as dots and their [[links]] as lines, laid out by a small force simulation.
 * With [focus], only the notes around that one (the local graph). Pinch to zoom, drag to
 * move around, tap a dot to open the note.
 */
@Composable
fun NoteGraph(focus: String?, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val paper = LocalPaper.current
    val list by Notes.list.collectAsState()
    val measurer = rememberTextMeasurer()
    val nodes = remember { mutableMapOf<String, GNode>() }
    var edges by remember { mutableStateOf<List<Pair<GNode, GNode>>>(emptyList()) }
    var frame by remember { mutableIntStateOf(0) }
    var k by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var auto by remember { mutableStateOf(true) }

    LaunchedEffect(list, focus) {
        val live = list.filter { !it.trashed }
        val links = mutableListOf<Pair<String, String>>()
        val labels = linkedMapOf<String, Pair<String, Boolean>>()
        live.forEach { labels[it.uid] = it.title.ifBlank { tr("Untitled") } to false }
        for (n in live) for (t in linksOf(n.body)) {
            val hit = Notes.findByTitle(t)
            if (hit != null) { if (hit.uid != n.uid) links += n.uid to hit.uid }
            else if (Notes.findFile(t, if (n.mine) 0 else n.owner_id) == null) {
                val id = "missing:" + t.lowercase()
                labels.putIfAbsent(id, t to true)
                links += n.uid to id
            }
        }
        var keep: Set<String> = labels.keys
        if (focus != null) {
            val near = mutableSetOf(focus)
            for ((a, b) in links) if (a == focus || b == focus) { near += a; near += b }
            keep = near
        }
        nodes.keys.retainAll(keep)
        var i = nodes.size
        for (id in keep) {
            val (label, missing) = labels[id] ?: continue
            val old = nodes[id]
            if (old != null) old.label = label
            else {
                val r = 30f + 12f * sqrt(i.toFloat())
                nodes[id] = GNode(id, label, missing, cos(i * 2.399f) * r, sin(i * 2.399f) * r)
                i++
            }
        }
        nodes.values.forEach { it.deg = 0 }
        val seen = mutableSetOf<String>()
        edges = links.mapNotNull { (a, b) ->
            val key = if (a < b) "$a|$b" else "$b|$a"
            val na = nodes[a]
            val nb = nodes[b]
            if (na == null || nb == null || !seen.add(key)) null else { na.deg++; nb.deg++; na to nb }
        }
        focus?.let { nodes[it] }?.let { it.x = 0f; it.y = 0f }
        // Run the layout for a few seconds, drawing as it settles.
        var alpha = 1f
        while (alpha > 0.02f) {
            withFrameNanos { }
            val ns = nodes.values.toList()
            for (a in ns.indices) for (b in a + 1 until ns.size) {
                val p = ns[a]
                val q = ns[b]
                var dx = p.x - q.x
                var dy = p.y - q.y
                var d2 = dx * dx + dy * dy
                if (d2 < 0.01f) { dx = 0.5f; dy = 0.3f; d2 = 0.34f }
                if (d2 > 160000f) continue
                val f = 900f / d2 * alpha
                p.vx += dx * f; p.vy += dy * f; q.vx -= dx * f; q.vy -= dy * f
            }
            for ((p, q) in edges) {
                val dx = q.x - p.x
                val dy = q.y - p.y
                val d = hypot(dx, dy).coerceAtLeast(1f)
                val f = (d - 70f) / d * 0.06f * alpha
                p.vx += dx * f; p.vy += dy * f; q.vx -= dx * f; q.vy -= dy * f
            }
            for (p in ns) {
                p.vx -= p.x * 0.012f * alpha
                p.vy -= p.y * 0.012f * alpha
                p.vx *= 0.6f; p.vy *= 0.6f
                p.x += p.vx.coerceIn(-30f, 30f)
                p.y += p.vy.coerceIn(-30f, 30f)
            }
            alpha *= 0.985f
            frame++
        }
    }

    Box(modifier.clipToBounds()) {
        Canvas(
            Modifier.matchParentSize()
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, p, zoom, _ ->
                        auto = false
                        val c = centroid - Offset(size.width / 2f, size.height / 2f)
                        val nk = (k * zoom).coerceIn(0.2f, 4f)
                        pan = c - (c - pan) * (nk / k) + p
                        k = nk
                    }
                }
                .pointerInput(focus) {
                    detectTapGestures { at ->
                        val c = at - Offset(size.width / 2f, size.height / 2f)
                        val w = (c - pan) / (k * density)
                        nodes.values.filter { !it.missing }.minByOrNull { hypot(it.x - w.x, it.y - w.y) }
                            ?.takeIf { hypot(it.x - w.x, it.y - w.y) < 24f / k }?.let { onOpen(it.id) }
                    }
                },
        ) {
            frame.let { }
            val d = density
            if (auto && nodes.isNotEmpty()) {
                val xs = nodes.values.map { it.x }
                val ys = nodes.values.map { it.y }
                val w = (xs.max() - xs.min()).coerceAtLeast(1f) * d
                val h = (ys.max() - ys.min()).coerceAtLeast(1f) * d
                k = min(1.4f, min((size.width - 120 * d) / w, (size.height - 60 * d) / h)).coerceIn(0.2f, 1.4f)
                pan = Offset(-(xs.max() + xs.min()) / 2 * d * k, -(ys.max() + ys.min()) / 2 * d * k)
            }
            val o = Offset(size.width / 2f, size.height / 2f) + pan
            fun pos(n: GNode) = o + Offset(n.x * d * k, n.y * d * k)
            for ((p, q) in edges) drawLine(paper.borderStrong, pos(p), pos(q), 1.dp.toPx())
            for (n in nodes.values) {
                val r = (if (n.missing) 3.5f else 4f + min(10f, sqrt(n.deg.toFloat()) * 2.2f)) * d * k.coerceAtMost(1.5f)
                if (n.missing) drawCircle(paper.muted, r, pos(n), style = Stroke(1.5f * d))
                else drawCircle(if (n.id == focus) paper.pen else paper.text, r, pos(n))
                if (k > 0.5f || n.id == focus || nodes.size < 30) {
                    val label = if (n.label.length > 24) n.label.take(23) + "…" else n.label
                    val t = measurer.measure(label, TextStyle(fontSize = 11.sp, color = paper.text))
                    drawText(t, topLeft = pos(n) + Offset(-t.size.width / 2f, r + 2 * d))
                }
            }
        }
        if (edges.isEmpty() && nodes.size <= 1) Text(tr("No links yet. Write [[a note's name]] in a note to link them."), style = Type.small, color = paper.muted,
            modifier = Modifier.align(Alignment.Center).padding(16.dp))
    }
}

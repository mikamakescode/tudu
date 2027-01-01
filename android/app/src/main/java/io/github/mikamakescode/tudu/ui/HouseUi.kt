package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.data.HomeState
import io.github.mikamakescode.tudu.data.StoragePlace
import io.github.mikamakescode.tudu.tr

// The rooms are painted in light colours in every theme, so what is written on them stays dark.
private val WOOD = Color(0xFF4A2E18)
private val INK = Color(0xFF23324A)
private val INK_SOFT = Color(0xFF5D5849)
private val GRASS = Color(0xFF5E7D3C)
private val EARTH = Color(0xFF8C6B45)
private val TINTS = listOf(0xFFCFE0D6, 0xFFF6E3AE, 0xFFF0D3C4, 0xFFCDDCEA, 0xFFE2D6EA, 0xFFDFE3BD).map { Color(it) }
private val WALL = 4.dp

/** The house, cut open: the attic under the roof, the basement in the ground, and what stands outside beside it. */
@Composable
fun House(home: HomeState, rooms: List<StoragePlace>, onOpen: (StoragePlace) -> Unit) {
    fun on(floor: String) = rooms.filter { it.floor.ifEmpty { "ground" } == floor }
    val attic = on("attic")
    // Under the slope there is only space for one.
    val gable = attic.singleOrNull()

    @Composable
    fun Room(r: StoragePlace, modifier: Modifier, height: Dp = 122.dp, under: Boolean = false) {
        val tint = TINTS[rooms.indexOf(r) % TINTS.size]
        RoomBox(home, r, modifier.background(if (under) lerp(tint, Color(0xFFA9A390), 0.38f) else tint).clickable { onOpen(r) }.heightIn(min = height).padding(horizontal = 11.dp, vertical = 9.dp))
    }

    @Composable
    fun Floor(list: List<StoragePlace>, perRow: Int, height: Dp = 122.dp, under: Boolean = false) {
        list.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(WALL)) {
                row.forEach { Room(it, Modifier.weight(1f).fillMaxHeight(), height, under) }
            }
        }
    }

    BoxWithConstraints(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(end = 8.dp, bottom = 14.dp)) {
        val perRow = ((maxWidth - 44.dp) / 140.dp).toInt().coerceIn(1, 4)
        val walls = Modifier.padding(horizontal = 22.dp).fillMaxWidth().background(WOOD)
        Column {
            Box(Modifier.fillMaxWidth().heightIn(min = if (gable == null) 92.dp else 150.dp), contentAlignment = Alignment.BottomCenter) {
                Canvas(Modifier.matchParentSize().padding(top = 10.dp, start = 9.dp, end = 9.dp)) {
                    val roof = Path().apply {
                        moveTo(0f, size.height - 3.dp.toPx())
                        lineTo(size.width / 2, 0f)
                        lineTo(size.width, size.height - 3.dp.toPx())
                    }
                    drawPath(Path().apply { addPath(roof); lineTo(size.width, size.height); lineTo(0f, size.height); close() }, Color(0xFFF2D49A))
                    drawPath(roof, WOOD, style = Stroke(19.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(roof, Color(0xFFC2563D), style = Stroke(12.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                if (gable != null) RoomBox(home, gable, Modifier.fillMaxWidth(0.54f).clickable { onOpen(gable) }.padding(top = 52.dp, bottom = 12.dp), middle = true)
                else Window(Modifier.padding(bottom = 10.dp))
            }
            Column(walls.padding(start = WALL, end = WALL, top = WALL), verticalArrangement = Arrangement.spacedBy(WALL)) {
                if (gable == null) Floor(attic, perRow)
                Floor(on("upstairs"), perRow)
                Floor(on("ground"), perRow)
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)).background(EARTH)) {
                Box(Modifier.fillMaxWidth().height(6.dp).background(GRASS))
                val below = on("basement")
                if (below.isNotEmpty()) Column(walls.padding(start = WALL, end = WALL, bottom = WALL), verticalArrangement = Arrangement.spacedBy(WALL)) { Floor(below, perRow, 92.dp, under = true) }
                Spacer(Modifier.height(12.dp))
            }
            val outside = on("outside")
            outside.chunked(perRow).forEach { row ->
                Row(
                    Modifier.padding(top = 16.dp).fillMaxWidth().height(IntrinsicSize.Min)
                        .drawBehind { drawLine(GRASS, Offset(0f, size.height), Offset(size.width, size.height), 6.dp.toPx()) }.padding(start = 10.dp, end = 10.dp, bottom = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    row.forEach { r ->
                        Column(Modifier.widthIn(max = 220.dp).weight(1f).fillMaxHeight().clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp)).background(WOOD)) {
                            Box(Modifier.fillMaxWidth().height(12.dp).background(Color(0xFF7C8B6A)))
                            Room(r, Modifier.padding(horizontal = WALL).fillMaxWidth().weight(1f), 96.dp)
                        }
                    }
                }
            }
        }
    }
}

/** A room with its name, how much is in it, and a picture for the room and each spot in it. */
@Composable
private fun RoomBox(home: HomeState, r: StoragePlace, modifier: Modifier, middle: Boolean = false) {
    // Under the roof there is no space to say it.
    val lent = home.things.count { it.lent_to.isNotEmpty() && home.way(it.place_id).firstOrNull()?.id == r.id }
    Column(modifier, horizontalAlignment = if (middle) Alignment.CenterHorizontally else Alignment.Start) {
        EmojiText(
            r.name + if (r.isTidied()) " ✓" else "", style = Type.title.copy(fontSize = 17.sp, lineHeight = 21.sp, textAlign = if (middle) TextAlign.Center else TextAlign.Start),
            color = INK, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        androidx.compose.material3.Text(
            home.countText(r.id) + if (lent > 0 && !middle) " · " + tr("{n} lent out", "n" to lent) else "", style = Type.small, color = INK_SOFT, textAlign = if (middle) TextAlign.Center else TextAlign.Start,
        )
        if (!middle) Spacer(Modifier.weight(1f))
        // As many as fit beside each other.
        Pictures((listOf(r.icon.ifEmpty { "🚪" }) + home.inside(r.id).map { it.icon.ifEmpty { "📦" } }).distinct().take(if (middle) 3 else 6))
    }
}

/** Pictures side by side; those that don't fit are left out. */
@Composable
private fun Pictures(icons: List<String>) {
    androidx.compose.ui.layout.Layout(
        content = { icons.forEach { EmojiIcon(it, 23.sp) } }, modifier = Modifier.padding(top = 8.dp),
    ) { children, limits ->
        val gap = 7.dp.roundToPx()
        val own = androidx.compose.ui.unit.Constraints()
        var used = 0
        val shown = children.map { it.measure(own) }.takeWhile { p -> (used + p.width <= limits.maxWidth).also { if (it) used += p.width + gap } }
        layout((used - gap).coerceIn(0, limits.maxWidth), shown.maxOfOrNull { it.height } ?: 0) {
            var x = 0
            shown.forEach { p -> p.placeRelative(x, 0); x += p.width + gap }
        }
    }
}

@Composable
private fun Window(modifier: Modifier) {
    Canvas(modifier.size(32.dp).clip(CircleShape).background(Color(0xFFBFE0EA)).border(4.dp, WOOD, CircleShape)) {
        val w = 3.dp.toPx()
        drawLine(WOOD, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), w)
        drawLine(WOOD, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), w)
    }
}

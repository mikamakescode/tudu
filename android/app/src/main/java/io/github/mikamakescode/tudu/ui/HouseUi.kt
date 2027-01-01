package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.mikamakescode.tudu.data.COLUMNS
import io.github.mikamakescode.tudu.data.FLOORS
import io.github.mikamakescode.tudu.data.HomeState
import io.github.mikamakescode.tudu.data.NARROWEST
import io.github.mikamakescode.tudu.data.Spot
import io.github.mikamakescode.tudu.data.StoragePlace
import io.github.mikamakescode.tudu.data.moveRoom
import io.github.mikamakescode.tudu.data.resizeRoom
import io.github.mikamakescode.tudu.data.rowsOf
import io.github.mikamakescode.tudu.data.sizeRoom
import io.github.mikamakescode.tudu.data.spotsOf
import io.github.mikamakescode.tudu.tr
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.ceil
import kotlin.math.roundToInt

// The rooms are painted in light colours in every theme, so what is written on them stays dark.
private val WOOD = Color(0xFF4A2E18)
private val INK = Color(0xFF23324A)
private val INK_SOFT = Color(0xFF5D5849)
private val GRASS = Color(0xFF5E7D3C)
private val EARTH = Color(0xFF8C6B45)
private val TINTS = listOf(0xFFCFE0D6, 0xFFF6E3AE, 0xFFF0D3C4, 0xFFCDDCEA, 0xFFE2D6EA, 0xFFDFE3BD).map { Color(it) }
private val WALL = 4.dp

/** A row while arranging. */
private val ROW = 108.dp

/** The rooms while they are being moved about and resized. Nothing is kept before Save. */
class Arranger(rooms: List<StoragePlace>) {
    var spots by mutableStateOf(spotsOf(rooms))
        private set
    var chosen by mutableStateOf<Long?>(null)

    /** The room under the finger. */
    var held by mutableStateOf<Long?>(null)
        private set

    /** How many rows each floor had then: a floor that shrinks would move everything away from the finger. */
    private var rows = emptyMap<String, Int>()
    private var from = spots
    private var resizing = false
    private var start = Offset.Zero
    private var grab = Offset.Zero

    /** In the window, so it stays put when the house scrolls. */
    internal var finger by mutableStateOf(Offset.Zero)
        private set
    internal var house: LayoutCoordinates? = null
    internal val floors = mutableMapOf<String, LayoutCoordinates>()

    val picked get() = spots.find { it.id == chosen }
    fun rows(floor: String) = maxOf(1, spots.rowsOf(floor), if (held != null) rows[floor] ?: 0 else 0)
    fun resize(s: Spot, wider: Int, taller: Int) { spots = spots.resizeRoom(s.id, s.wide + wider, s.high + taller) }
    fun size(s: Spot, wide: Int, high: Int) { spots = spots.sizeRoom(s.id, wide, high) }
    fun toFloor(s: Spot, floor: String) { if (floor != s.floor) spots = spots.moveRoom(s.id, floor, s.at_col, spots.rowsOf(floor)) }

    private fun bounds(): Map<String, Rect> = house?.takeIf { it.isAttached }?.let { h -> floors.filterValues { it.isAttached }.mapValues { h.localBoundingBoxOf(it.value, clipBounds = false) } }.orEmpty()

    /** The room at a point in the house, and whether that is on the corner that changes its size. */
    internal fun at(p: Offset, row: Float, gap: Float, corner: Float): Pair<Spot, Boolean>? {
        val (floor, box) = bounds().entries.find { it.value.contains(p) } ?: return null
        val column = (box.width + gap) / COLUMNS
        val s = spots.find { it.floor == floor && ((p.x - box.left) / column).toInt() in it.at_col until it.at_col + it.wide && ((p.y - box.top) / row).toInt() in it.at_row until it.at_row + it.high } ?: return null
        val left = box.left + s.at_col * column
        val top = box.top + s.at_row * row
        grab = p - Offset(left, top)
        val low = p.y > top + s.high * row - gap - corner
        return s to (low && if (s.leftWall) p.x < left + corner else p.x > left + s.wide * column - gap - corner)
    }

    internal fun hold(s: Spot, p: Offset, size: Boolean) {
        from = spots
        rows = FLOORS.keys.associateWith { spots.rowsOf(it) }
        resizing = size
        start = p
        finger = house?.localToRoot(p) ?: p
        chosen = s.id
        held = s.id
    }

    /** The finger is at [root] now, or the house scrolled under it. */
    internal fun follow(row: Float, gap: Float, root: Offset = finger) {
        finger = root
        val s = from.find { it.id == held } ?: return
        val p = house?.takeIf { it.isAttached }?.let { it.localToRoot(Offset.Zero).let { zero -> root - zero } } ?: return
        val all = bounds()
        if (all.isEmpty()) return
        val column = (all.values.first().width + gap) / COLUMNS
        if (resizing) {
            val wider = ((p.x - start.x) / column).roundToInt()
            spots = from.resizeRoom(s.id, s.wide + if (s.leftWall) -wider else wider, s.high + ((p.y - start.y) / row).roundToInt())
            return
        }
        val (floor, box) = all.entries.minBy { (_, b) -> maxOf(b.top - p.y, p.y - b.bottom, 0f) }
        // Held over the lower half of a room, it goes below it.
        spots = from.moveRoom(s.id, floor, ((p.x - grab.x - box.left) / column).roundToInt(), ceil((p.y - grab.y - box.top) / row - 0.4f).toInt())
    }

    internal fun isMoving() = held != null && !resizing
    internal fun drop() { held = null }
}

/** Hold a room to move it, or take its corner to change its size. */
private fun Modifier.arranging(a: Arranger, haptics: HapticFeedback): Modifier = onGloballyPositioned { a.house = it }.pointerInput(a) {
    val gap = WALL.toPx()
    val row = ROW.toPx() + gap
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val (room, corner) = a.at(down.position, row, gap, 40.dp.toPx()) ?: return@awaitEachGesture
        // A finger on a room may also be scrolling the page, so it has to hold; the corner needs no waiting.
        if (corner) down.consume() else if (awaitLongPressOrCancellation(down.id) == null) return@awaitEachGesture
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        a.hold(room, down.position, corner)
        try {
            drag(down.id) { change ->
                change.consume()
                a.house?.let { a.follow(row, gap, it.localToRoot(change.position)) }
            }
        } finally {
            a.drop()
        }
    }
}

/** The house, cut open: the attic under the roof, the basement in the ground, and what stands outside beside it. */
@Composable
fun House(home: HomeState, rooms: List<StoragePlace>, arranger: Arranger? = null, list: LazyListState? = null, onOpen: (StoragePlace) -> Unit) {
    val byId = rooms.associateBy { it.id }
    // A room that was added or deleted meanwhile, on another device, is left as it is.
    val spots = (arranger?.spots ?: spotsOf(rooms)).filter { it.id in byId }
    fun on(floor: String) = spots.filter { it.floor == floor }
    // Under the slope there is only space for one.
    val gable = if (arranger == null) on("attic").singleOrNull()?.let { byId[it.id] } else null

    @Composable
    fun Room(s: Spot, under: Boolean, outside: Boolean) {
        val r = byId.getValue(s.id)
        val tint = TINTS[rooms.indexOf(r) % TINTS.size]
        val held = arranger?.held == s.id
        val shape = if (outside) RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp) else RectangleShape
        Column(
            // The walls are drawn around the room, in the space between it and the next.
            Modifier.zIndex(if (held) 1f else 0f).then(if (outside) Modifier.padding(horizontal = WALL) else Modifier)
                .then(if (held) Modifier.shadow(12.dp) else Modifier)
                .drawBehind { val w = WALL.toPx(); drawRoundRect(WOOD, Offset(-w, -w), Size(size.width + 2 * w, size.height + 2 * w), CornerRadius(if (outside) 9.dp.toPx() else 0f)) }
                .clip(shape).background(if (under) lerp(tint, Color(0xFFA9A390), 0.38f) else tint)
                .then(if (arranger?.chosen == s.id) Modifier.border(3.dp, INK) else Modifier)
                .clickable { if (arranger != null) arranger.chosen = s.id else onOpen(r) },
        ) {
            if (outside) Box(Modifier.fillMaxWidth().height(12.dp).background(Color(0xFF7C8B6A)))
            Box(Modifier.fillMaxWidth().weight(1f)) {
                val tight = s.wide == NARROWEST
                // While arranging, the pictures leave the corner free.
                val corner = if (arranger != null) 22.dp else 0.dp
                RoomBox(home, r, Modifier.fillMaxSize().padding(horizontal = if (tight) 7.dp else 11.dp, vertical = 9.dp), tight = tight, aside = PaddingValues(start = if (s.leftWall) corner else 0.dp, end = if (s.leftWall) 0.dp else corner))
                if (arranger != null) Canvas(Modifier.align(if (s.leftWall) Alignment.BottomStart else Alignment.BottomEnd).padding(9.dp).size(14.dp)) {
                    val side = if (s.leftWall) 0f else size.width
                    drawLine(INK, Offset(side, 0f), Offset(side, size.height), 4.dp.toPx(), StrokeCap.Round)
                    drawLine(INK, Offset(0f, size.height), Offset(size.width, size.height), 4.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }

    @Composable
    fun Floor(floor: String, height: Dp = 122.dp, wall: Color = Color(0xFFE6DAC2), outside: Boolean = false) {
        val here = on(floor)
        if (here.isEmpty() && arranger == null) return
        Box(Modifier.fillMaxWidth().background(wall).onGloballyPositioned { arranger?.floors?.put(floor, it) }, contentAlignment = Alignment.Center) {
            if (here.isEmpty()) Text(tr(FLOORS.getValue(floor)), style = Type.body, color = if (outside) LocalPaper.current.muted else INK)
            FloorGrid(here, arranger?.rows(floor) ?: here.rowsOf(floor), if (arranger != null) ROW else height, grow = arranger == null) {
                here.forEach { s -> key(s.id) { Room(s, floor == "basement", outside) } }
            }
        }
    }

    if (arranger != null && list != null && arranger.held != null) {
        val density = LocalDensity.current
        LaunchedEffect(arranger) {
            // Near the top or the bottom the page comes along, as far as it goes.
            snapshotFlow { arranger.finger }.collectLatest {
                while (arranger.isMoving()) with(density) {
                    val seen = arranger.house?.takeIf { it.isAttached }?.boundsInRoot() ?: return@collectLatest
                    val y = arranger.finger.y
                    val over = minOf(y - maxOf(seen.top, ARRANGE_TOP.toPx()) - 70.dp.toPx(), 0f) + maxOf(y - seen.bottom + 70.dp.toPx(), 0f)
                    if (over == 0f || list.dispatchRawDelta(over / 8) == 0f) return@collectLatest
                    withFrameNanos { }
                    arranger.follow(ROW.toPx() + WALL.toPx(), WALL.toPx())
                }
            }
        }
    }

    val haptics = LocalHapticFeedback.current
    Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(end = 8.dp, bottom = 14.dp).then(if (arranger != null) Modifier.arranging(arranger, haptics) else Modifier)) {
        val walls = Modifier.padding(horizontal = 22.dp).fillMaxWidth().background(WOOD)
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
            if (gable == null) Floor("attic")
            Floor("upstairs")
            Floor("ground")
        }
        Column(Modifier.fillMaxWidth().background(EARTH, RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))) {
            Box(Modifier.fillMaxWidth().height(6.dp).background(GRASS))
            if (arranger != null || on("basement").isNotEmpty()) Box(walls.padding(start = WALL, end = WALL, bottom = WALL)) { Floor("basement", 92.dp, Color(0xFFB3A58A)) }
            Spacer(Modifier.height(12.dp))
        }
        if (arranger != null || on("outside").isNotEmpty()) Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 20.dp)) {
            Floor("outside", 108.dp, Color.Transparent, outside = true)
            Box(Modifier.fillMaxWidth().height(6.dp).background(GRASS))
        }
    }
}

/** How much of the screen the buttons cover while arranging. */
val ARRANGE_TOP = 132.dp

/** The rooms of a floor, each on its [spots]. Rows [grow] with what is written in the rooms. */
@Composable
private fun FloorGrid(spots: List<Spot>, rows: Int, rowHeight: Dp, grow: Boolean, content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxWidth()) { children, limits ->
        val gap = WALL.roundToPx()
        fun left(col: Int) = (limits.maxWidth + gap) * col / COLUMNS
        fun width(s: Spot) = left(s.at_col + s.wide) - gap - left(s.at_col)
        val heights = IntArray(rows) { rowHeight.roundToPx() }
        if (grow) spots.forEachIndexed { i, s ->
            val short = children[i].minIntrinsicHeight(width(s)) - gap * (s.high - 1) - (s.at_row until s.at_row + s.high).sumOf { heights[it] }
            if (short > 0) heights[s.at_row + s.high - 1] += short
        }
        fun top(row: Int) = (0 until row).sumOf { heights[it] + gap }
        val placed = children.mapIndexed { i, child -> spots[i].let { s -> child.measure(Constraints.fixed(width(s), top(s.at_row + s.high) - gap - top(s.at_row))) } }
        layout(limits.maxWidth, (top(rows) - gap).coerceAtLeast(0)) { placed.forEachIndexed { i, p -> p.place(left(spots[i].at_col), top(spots[i].at_row)) } }
    }
}

/** A room with its name, how much is in it, and a picture for the room and each spot in it. */
@Composable
private fun RoomBox(home: HomeState, r: StoragePlace, modifier: Modifier, middle: Boolean = false, tight: Boolean = false, aside: PaddingValues = PaddingValues()) {
    // Under the roof there is no space to say it.
    val lent = home.things.count { it.lent_to.isNotEmpty() && home.way(it.place_id).firstOrNull()?.id == r.id }
    Column(modifier, horizontalAlignment = if (middle) Alignment.CenterHorizontally else Alignment.Start) {
        EmojiText(
            r.name + if (r.isTidied()) " ✓" else "", style = Type.title.copy(fontSize = if (tight) 14.5.sp else 17.sp, lineHeight = if (tight) 18.sp else 21.sp, textAlign = if (middle) TextAlign.Center else TextAlign.Start),
            color = INK, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(
            home.countText(r.id) + if (lent > 0 && !middle) " · " + tr("{n} lent out", "n" to lent) else "", style = Type.small, color = INK_SOFT, textAlign = if (middle) TextAlign.Center else TextAlign.Start,
        )
        if (!middle) Spacer(Modifier.weight(1f))
        // As many as fit beside each other.
        Pictures((listOf(r.icon.ifEmpty { "🚪" }) + home.inside(r.id).map { it.icon.ifEmpty { "📦" } }).distinct().take(if (middle) 3 else 6), Modifier.padding(aside))
    }
}

/** Pictures side by side; those that don't fit are left out. */
@Composable
private fun Pictures(icons: List<String>, modifier: Modifier = Modifier) {
    Layout(
        content = { icons.forEach { EmojiIcon(it, 23.sp) } }, modifier = modifier.padding(top = 8.dp),
    ) { children, limits ->
        val gap = 7.dp.roundToPx()
        val own = Constraints()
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

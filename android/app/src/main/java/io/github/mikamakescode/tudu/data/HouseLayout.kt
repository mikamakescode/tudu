package io.github.mikamakescode.tudu.data

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** A floor is this many columns wide; a room takes at least [NARROWEST] of them. */
const val COLUMNS = 6
const val NARROWEST = 2
const val TALLEST = 3

/** Where a room is in the drawing of the house, and how big. Rows count from the top of its floor. */
@Serializable
data class Spot(val id: Long, val floor: String, val at_col: Int, val at_row: Int, val wide: Int, val high: Int) {
    fun overlaps(o: Spot) = floor == o.floor && at_col < o.at_col + o.wide && o.at_col < at_col + wide && at_row < o.at_row + o.high && o.at_row < at_row + high

    /** The wall that moves when the room gets another width is the right one, unless that is the end of the house. */
    val leftWall get() = at_col > 0 && at_col + wide == COLUMNS
}

/** The spots the server gave the rooms. A server from before that gives none: then they go two by two. */
fun spotsOf(rooms: List<StoragePlace>): List<Spot> =
    if (rooms.all { it.wide > 0 }) rooms.map { Spot(it.id, it.floor.ifEmpty { "ground" }, it.at_col, it.at_row, it.wide, it.high) }
    else rooms.groupBy { it.floor.ifEmpty { "ground" } }.flatMap { (floor, here) -> here.mapIndexed { i, r -> Spot(r.id, floor, i % 2 * 3, i / 2, if (i % 2 == 0 && i == here.lastIndex && floor != "outside") COLUMNS else 3, 1) } }

fun List<Spot>.rowsOf(floor: String): Int = filter { it.floor == floor }.maxOfOrNull { it.at_row + it.high } ?: 0

// The same as frontend/src/lib/house.ts: nothing overlaps and nothing hangs in the air.

/** One room after the other, each as high up as it can go in its own columns, or pushed [aside] when something is there. */
private fun List<Spot>.placed(aside: Boolean): List<Spot> = fold(emptyList()) { done, s ->
    val columns = (0..COLUMNS - s.wide).sortedBy { abs(it - s.at_col) }
    done + generateSequence(0) { it + 1 }.firstNotNullOf { row ->
        (if (aside && row >= s.at_row) columns else listOf(s.at_col)).map { s.copy(at_col = it, at_row = row) }.find { new -> done.none(new::overlaps) }
    }
}

/** Make everything fit. The room that was just [moved] goes first, or last when it moves [down] past the others. */
private fun List<Spot>.settled(moved: Long, down: Boolean = false): List<Spot> {
    val done = sortedWith(compareBy({ it.at_row + if (it.id != moved) 0.0 else if (down) 0.5 else -0.5 }, { it.at_col })).placed(aside = true)
        .sortedWith(compareBy({ it.at_row }, { it.at_col })).placed(aside = false).associateBy { it.id }
    return map { done.getValue(it.id) }
}

fun List<Spot>.moveRoom(id: Long, floor: String, col: Int, row: Int): List<Spot> {
    val old = first { it.id == id }
    val to = old.copy(floor = floor, at_col = col.coerceIn(0, COLUMNS - old.wide), at_row = row.coerceAtLeast(0))
    return map { if (it.id == id) to else it }.settled(id, down = floor == old.floor && to.at_row > old.at_row)
}

/** Another size. The room on the other side of the wall gives the space, or gets it. */
fun List<Spot>.resizeRoom(id: Long, wide: Int, high: Int): List<Spot> {
    val old = first { it.id == id }
    val left = old.leftWall
    val end = old.at_col + old.wide
    val width = wide.coerceIn(NARROWEST, if (left) end else COLUMNS - old.at_col)
    val to = old.copy(wide = width, high = high.coerceIn(1, TALLEST), at_col = if (left) end - width else old.at_col)
    val wall = if (left) to.at_col else to.at_col + width
    val was = if (left) old.at_col else end
    return map { s ->
        val until = s.at_col + s.wide
        when {
            s.id == id -> to
            s.floor != to.floor || s.at_row >= to.at_row + to.high || s.at_row + s.high <= to.at_row -> s
            if (left) until > was else s.at_col < was -> s
            else -> {
                val squeezed = if (left) until > wall else s.at_col < wall
                val follows = (if (left) until else s.at_col) == was && s.at_row >= old.at_row && s.at_row + s.high <= old.at_row + old.high
                val own = if (left) wall - s.at_col else until - wall
                if ((squeezed || follows) && own >= NARROWEST) s.copy(at_col = if (left) s.at_col else wall, wide = own) else s
            }
        }
    }.settled(id)
}

/** A size in numbers. What doesn't fit on one side of the room is taken on the other. */
fun List<Spot>.sizeRoom(id: Long, wide: Int, high: Int): List<Spot> = resizeRoom(id, wide, high).resizeRoom(id, wide, high)

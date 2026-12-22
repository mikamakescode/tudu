package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.data.Task
import kotlinx.coroutines.delay
import java.time.LocalDate

/** Where a dragged task would land: a day (null = no date), and before which task. */
data class DropSpot(val day: LocalDate?, val beforeTask: Long?, val lineY: Float)

/**
 * Long-press a task and drag it. Positions are read from the list's own layout, by item key.
 * Subclasses decide where the task would land.
 */
@Stable
abstract class TaskDrag(protected val list: LazyListState) {
    var task by mutableStateOf<Task?>(null)
        protected set
    /** Finger position, in pixels from the top of the list's viewport. */
    var y by mutableFloatStateOf(0f)
        private set
    private var grabOffset = 0f

    val active get() = task != null

    /** Called when the finger lifts; the screen saves the move. */
    var onEnd: (() -> Unit)? = null

    fun start(t: Task, key: String, localY: Float, haptics: HapticFeedback) {
        val item = list.layoutInfo.visibleItemsInfo.find { it.key == key } ?: return
        task = t
        grabOffset = localY
        y = item.offset + localY
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun move(dy: Float) {
        y += dy
    }

    fun cancel() {
        task = null
    }

    /** Top of the floating card, so it stays where it was grabbed. */
    val cardTop get() = y - grabOffset

    /** Where the "lands here" line is drawn, or null when it can't land here. */
    abstract fun lineY(): Float?
}

/**
 * Hold a task in a plain list (Today, Someday, a project) and drag it up or down.
 * Rows are keyed [prefix] + task id; [ids] is the list's open tasks, top first.
 */
@Stable
class ListDrag(list: LazyListState, private val prefix: String) : TaskDrag(list) {
    var ids: List<Long> = emptyList()

    private fun rowId(i: LazyListItemInfo): Long? {
        val k = i.key as? String ?: return null
        if (!k.startsWith(prefix)) return null
        return k.substring(prefix.length).toLongOrNull()?.takeIf { it in ids }
    }

    /** The task the dragged one would sit above (null = the end), and where to draw the line. */
    fun spot(): Pair<Long?, Float>? {
        val dragged = task ?: return null
        val rows = list.layoutInfo.visibleItemsInfo.filter { rowId(it).let { id -> id != null && id != dragged.id } }
        if (rows.isEmpty()) return null
        val before = rows.firstOrNull { y < it.offset + it.size / 2f }
        return if (before != null) rowId(before) to before.offset.toFloat()
        else {
            val last = rows.last()
            // Below the last visible row: the end, unless more rows are scrolled out of view.
            val lastId = rowId(last)
            val after = ids.getOrNull(ids.indexOf(lastId) + 1)?.takeIf { it != dragged.id }
            after to (last.offset + last.size).toFloat()
        }
    }

    override fun lineY() = spot()?.second

    /** Finish: the new order, or null if nothing changes. */
    fun drop(): List<Long>? {
        val t = task ?: return null
        val s = spot()
        task = null
        s ?: return null
        val order = placed(ids, t.id, s.first)
        return order.takeIf { it != ids }
    }
}

/** [list] with [id] moved to sit above [beforeId] (null = the end). */
fun placed(list: List<Long>, id: Long, beforeId: Long?): List<Long> {
    val rest = list.filter { it != id }.toMutableList()
    val at = beforeId?.let { rest.indexOf(it) } ?: -1
    if (at < 0) rest += id else rest.add(at, id)
    return rest
}

/**
 * Long-press a task in Week and drag it to another day, or up and down to reorder.
 * Item keys: "day<date>" heading, "we<date><id>" appointment, "w<date><id>" task, "add<date>" quick add,
 * "nodate" and "n<id>" the undated tasks at the bottom.
 */
@Stable
class WeekDrag(list: LazyListState) : TaskDrag(list) {
    override fun lineY() = spot()?.lineY

    fun spot(): DropSpot? {
        val dragged = task ?: return null
        val items = list.layoutInfo.visibleItemsInfo
        val over = items.lastOrNull { it.offset <= y } ?: return null
        val key = over.key as? String ?: return null
        val lower = y > over.offset + over.size / 2f

        fun dayOf(i: LazyListItemInfo): Pair<LocalDate?, Boolean>? {
            val k = i.key as? String ?: return null
            return when {
                k.startsWith("day") -> LocalDate.parse(k.substring(3, 13)) to true
                k.startsWith("we") -> LocalDate.parse(k.substring(2, 12)) to true
                k.startsWith("add") -> LocalDate.parse(k.substring(3, 13)) to true
                k.startsWith("w") -> LocalDate.parse(k.substring(1, 11)) to true
                k == "nodate" || k.startsWith("n") && k.drop(1).toLongOrNull() != null -> null to true
                else -> null
            }
        }

        fun taskId(k: String): Long? = when {
            k.startsWith("w") && !k.startsWith("we") -> k.substring(11).toLongOrNull()
            k.startsWith("n") -> k.drop(1).toLongOrNull()
            else -> null
        }

        val (day, ok) = dayOf(over) ?: return null
        if (!ok) return null
        val id = taskId(key)
        return when {
            // Over a task: go above or below it.
            id != null -> {
                if (!lower) DropSpot(day, id, over.offset.toFloat())
                else {
                    val next = items.getOrNull(items.indexOf(over) + 1)
                    val nextId = (next?.key as? String)?.let(::taskId)
                    DropSpot(day, nextId, (over.offset + over.size).toFloat())
                }
            }
            // The quick-add line ends a day: drop at the end of it.
            key.startsWith("add") -> DropSpot(day, null, over.offset.toFloat())
            // A heading or appointment: first task of that day.
            else -> {
                val firstTask = items.drop(items.indexOf(over) + 1)
                    .firstOrNull { (it.key as? String)?.let { k -> taskId(k) != null || k.startsWith("add") || k.startsWith("day") } == true }
                val fid = (firstTask?.key as? String)?.let(::taskId)
                val lineY = (firstTask?.offset ?: (over.offset + over.size)).toFloat()
                DropSpot(day, fid?.takeIf { it != dragged.id }, lineY)
            }
        }
    }

    /** Finish: the new day and that day's open tasks in their new order, or null if nothing changes. */
    fun drop(all: List<Task>): Pair<LocalDate?, List<Long>>? {
        val t = task ?: return null
        val s = spot()
        task = null
        s ?: return null
        val dayIds = sortTasks(all.filter { it.parent_id == null && !it.done && it.due_date == s.day?.toString() }).map { it.id }
        val order = placed(dayIds, t.id, s.beforeTask)
        if (s.day?.toString() == t.due_date && order == dayIds) return null
        return s.day to order
    }
}

/** Long press then drag; the row fades while its copy follows the finger. */
@Composable
fun Modifier.draggableTask(drag: TaskDrag, t: Task, key: String): Modifier {
    val haptics = LocalHapticFeedback.current
    return this
        .alpha(if (drag.task?.id == t.id) 0.3f else 1f)
        .pointerInput(t.id, key) {
            detectDragGesturesAfterLongPress(
                onDragStart = { drag.start(t, key, it.y, haptics) },
                onDrag = { change, amount ->
                    change.consume()
                    drag.move(amount.y)
                },
                onDragEnd = { drag.onEnd?.invoke() },
                onDragCancel = { drag.cancel() },
            )
        }
}

/** The floating card and the line showing where it will land, plus scrolling near the edges. */
@Composable
fun BoxScope.DragOverlay(drag: TaskDrag, list: LazyListState) {
    val paper = LocalPaper.current
    val t = drag.task ?: return
    val density = LocalDensity.current
    val edge = with(density) { 90.dp.toPx() }
    LaunchedEffect(t.id) {
        while (drag.active) {
            val h = list.layoutInfo.viewportSize.height
            val speed = when {
                drag.y < edge -> -(edge - drag.y) / 6f
                drag.y > h - edge -> (drag.y - (h - edge)) / 6f
                else -> 0f
            }
            if (speed != 0f) list.scrollBy(speed)
            delay(16)
        }
    }
    drag.lineY()?.let { lineY ->
        Box(
            Modifier
                .offset { IntOffset(0, lineY.toInt() - 2) }
                .padding(start = 18.dp, end = 10.dp)
                .fillMaxWidth()
                .height(3.dp)
                .background(paper.pen, RoundedCornerShape(2.dp)),
        )
    }
    Box(
        Modifier
            .offset { IntOffset(0, drag.cardTop.toInt()) }
            .padding(start = 26.dp, end = 18.dp)
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(10.dp))
            .background(paper.surface, RoundedCornerShape(10.dp))
            .border(1.dp, paper.borderStrong, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        EmojiText(t.title, style = Type.body, color = paper.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

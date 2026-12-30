package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.I18n
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.Task
import kotlin.math.roundToInt
import io.github.mikamakescode.tudu.tr

fun parseColor(hex: String, fallback: Color = Color(0xFF6366F1)): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (_: Exception) {
    fallback
}

/** A big day or page name with a highlighter stroke under its lower half. */
@Composable
fun Highlighted(text: String, style: TextStyle = Type.title) {
    val paper = LocalPaper.current
    val mark = paper.mascot?.let { ImageBitmap.imageResource(it.mark) }
    // The names of the tabs are longer in most other languages, and one word can't go on two lines.
    val longest = text.split(" ").maxOf { it.length }
    val fits = if (I18n.lang == "en" || longest <= 8) 1f else maxOf(0.62f, 8f / longest)
    EmojiText(
        text,
        style = if (fits == 1f) style else style.copy(fontSize = style.fontSize * fits, lineHeight = style.lineHeight * fits),
        color = paper.titleInk,
        modifier = if (paper.analogue) Modifier else (if (mark == null) Modifier else Modifier.titleMark(mark)).drawBehind {
            val top = size.height * 0.48f
            drawRect(paper.hl.copy(alpha = if (paper.dark) 0.32f else 1f), Offset(-6.dp.toPx(), top), size.copy(width = size.width + 12.dp.toPx(), height = size.height * 0.42f))
        },
    )
}

/** A small picture after a title, with room for it. */
private fun Modifier.titleMark(img: ImageBitmap) = this.drawBehind {
    val side = 28.dp.toPx()
    val scale = side / maxOf(img.width, img.height)
    val w = (img.width * scale).roundToInt()
    val h = (img.height * scale).roundToInt()
    drawImage(img, dstOffset = IntOffset((size.width - side + (side - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()), dstSize = IntSize(w, h))
}.padding(end = 40.dp)

/** A page's name with its date or year beside it; on a narrow screen the date moves to the next line. */
@Composable
fun TitleLine(title: String, beside: String) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Highlighted(title)
        Text(beside, style = Type.hand, color = LocalPaper.current.pen, modifier = Modifier.align(Alignment.Bottom).padding(bottom = 3.dp))
    }
}

@Composable
fun SectionHead(text: String, modifier: Modifier = Modifier) {
    Text(text, style = Type.hand, color = LocalPaper.current.headInk, modifier = modifier.padding(top = 18.dp, bottom = 4.dp))
}

/**
 * The key of a line with a box in a list where ticked lines go to the bottom.
 * It changes with the tick: a list keeps its first line in view by its key,
 * so with one key it would scroll down along with a line just ticked.
 */
fun tickKey(list: String, id: Any, done: Boolean) = if (done) "$list-done-$id" else "$list$id"

/** The square tick box from the paper planner. */
@Composable
fun TickBox(done: Boolean, priority: Int, modifier: Modifier = Modifier, enabled: Boolean = true, onToggle: () -> Unit) {
    val paper = LocalPaper.current
    val edge = if (priority > 0) paper.prio[priority] else paper.text.copy(alpha = 0.75f)
    Box(
        modifier
            .size(44.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, role = Role.Checkbox, onClickLabel = if (done) tr("Not done") else tr("Done"), onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (done) paper.text else if (priority > 0) edge.copy(alpha = 0.10f) else Color.Transparent)
                .border(BorderStroke(1.6.dp, edge), RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Outlined.Check, null, tint = paper.bg, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun Meta(icon: ImageVector?, text: String, color: Color = LocalPaper.current.muted) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, style = Type.small, color = color)
    }
}

/** A project's emoji, or its coloured dot when it has none. */
@Composable
fun ProjectMark(project: Project, size: androidx.compose.ui.unit.Dp = 14.dp) {
    if (project.icon.isNotEmpty()) EmojiIcon(project.icon, (size.value * 1.45f).sp, style = Type.body.copy(lineHeight = (size.value * 1.7f).sp))
    else Box(Modifier.size(size).clip(CircleShape).background(parseColor(project.color)))
}

/** One line on the page: tick box, time, title and little notes under it. */
@Composable
fun TaskRow(
    task: Task,
    project: Project?,
    subtasks: Pair<Int, Int>? = null,
    showDate: Boolean = false,
    showProject: Boolean = true,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    onDate: () -> Unit,
    onDelete: () -> Unit,
) {
    val paper = LocalPaper.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .drawBehind {
                drawLine(paper.rule, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        TickBox(task.done, task.priority, onToggle = onToggle)
        Column(Modifier.weight(1f).padding(top = 10.dp, bottom = 8.dp, start = 2.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                val time = Dates.time(task.due_time)
                if (time != null && !task.done) {
                    Text(time, style = Type.handSmall, color = paper.pen)
                    Spacer(Modifier.width(8.dp))
                }
                EmojiText(
                    task.title,
                    style = Type.body,
                    color = if (task.done) paper.muted else paper.text,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val due = Dates.parse(task.due_date)
            val overdue = due != null && !task.done && due < Dates.today()
            val metas = buildList<@Composable () -> Unit> {
                if (task.plant_id != null || task.plant_care != null) add { Text("🌱", style = Type.small) }
                if (showDate && due != null) add { Meta(Icons.Outlined.CalendarToday, Dates.relative(due), if (overdue) paper.danger else paper.muted) }
                Dates.duration(task.duration_min)?.let { add { Meta(Icons.Outlined.Schedule, it) } }
                if (task.remind_at != null && !task.done) add { Meta(Icons.Outlined.NotificationsNone, Dates.localDateTime(task.remind_at)?.let { Dates.time("%02d:%02d".format(it.hour, it.minute)) } ?: "") }
                if (task.recurrence != null) add { Meta(Icons.Outlined.Repeat, if (task.recurrence == "perweek") tr("{every}× a week", "every" to task.recur_every) else when (task.recurrence) {
                    "daily" -> tr("Daily")
                    "weekdays" -> tr("Weekdays")
                    "weekly" -> tr("Weekly")
                    "monthly" -> tr("Monthly")
                    "yearly" -> tr("Yearly")
                    else -> task.recurrence.replaceFirstChar { it.uppercase() }
                }) }
                if (task.notes.isNotBlank()) add { Meta(Icons.Outlined.Notes, tr("Notes")) }
                subtasks?.let { (done, all) -> if (all > 0) add { Meta(Icons.Outlined.Check, "$done/$all") } }
                if (showProject && project != null) add {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProjectMark(project, 9.dp)
                        Spacer(Modifier.width(5.dp))
                        EmojiText(project.name, style = Type.small, color = paper.muted)
                    }
                }
                if (showProject && task.gathering_id != null) {
                    io.github.mikamakescode.tudu.data.Gather.list.value.find { it.id == task.gathering_id }?.let { g ->
                        add {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                EmojiIcon(g.iconOrKind, Type.small.fontSize, style = Type.small)
                                EmojiText(" ${g.title}", style = Type.small, color = paper.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (showProject && task.goal_id != null) {
                    io.github.mikamakescode.tudu.data.Goals.list.value.find { it.id == task.goal_id }?.let { g ->
                        add {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                EmojiIcon(g.icon.ifEmpty { "🏆" }, Type.small.fontSize, style = Type.small)
                                EmojiText(" ${g.title}", style = Type.small, color = paper.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if (metas.isNotEmpty()) {
                FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    metas.forEach { it() }
                }
            }
        }
        if (!task.done) {
            IconButton(onClick = onDate) { Icon(Icons.Outlined.CalendarToday, tr("Change date"), tint = paper.muted.copy(alpha = 0.7f), modifier = Modifier.size(20.dp)) }
        }
        IconButton(onClick = onDelete) { Icon(Icons.Outlined.DeleteOutline, tr("Delete"), tint = paper.muted.copy(alpha = 0.7f), modifier = Modifier.size(21.dp)) }
    }
}

/** "+ Write a task" line at the top of a list. */
@Composable
fun QuickAdd(
    placeholder: String,
    /** Something at the end of the line, given what's written so far. */
    end: (@Composable (String) -> Unit)? = null,
    /** Something under the line. */
    below: (@Composable (String) -> Unit)? = null,
    onAdded: () -> Unit = {},
    onAdd: (String) -> Unit,
) {
    val paper = LocalPaper.current
    var text by remember { mutableStateOf("") }
    fun submit() {
        if (text.isNotBlank()) {
            onAdd(text)
            onAdded()
        }
        text = ""
    }
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                drawLine(
                    paper.borderStrong, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
                )
            }
            .padding(vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::submit) { Icon(Icons.Outlined.Add, tr("Add"), tint = paper.pen) }
            EmojiBasicField(
                value = text,
                onValueChange = { v ->
                    // Several lines pasted at once become several tasks.
                    if (v.contains('\n')) {
                        v.lines().filter { it.isNotBlank() }.forEach(onAdd)
                        onAdded()
                        text = ""
                    } else text = v
                },
                textStyle = Type.body.copy(color = paper.text),
                cursorBrush = SolidColor(paper.pen),
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                decorationBox = { inner ->
                    Box {
                        if (text.isEmpty()) Text(placeholder, style = Type.body, color = paper.muted)
                        inner()
                    }
                },
            )
            end?.invoke(text)
        }
        below?.let { Box(Modifier.padding(start = 12.dp, end = 4.dp, bottom = 6.dp)) { it(text) } }
    }
}

/** A rounded outlined button like the web app's paper buttons. */
@Composable
fun PaperButton(
    text: String? = null,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val paper = LocalPaper.current
    Row(
        modifier
            .height(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) paper.hlSoft else Color.Transparent)
            .border(BorderStroke(1.5.dp, if (selected) paper.text else paper.borderStrong), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = if (text != null) 16.dp else 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) Icon(icon, contentDescription, tint = paper.text, modifier = Modifier.size(20.dp))
        if (icon != null && text != null) Spacer(Modifier.width(6.dp))
        if (text != null) EmojiText(text, style = Type.label.copy(fontSize = Type.body.fontSize), color = paper.text)
    }
}

/** Empty ruled lines under a short list, so the page still looks like a planner. */
@Composable
fun RuledLines(count: Int = 4) {
    val paper = LocalPaper.current
    repeat(count) {
        Box(
            Modifier.fillMaxWidth().height(56.dp).drawBehind {
                drawLine(paper.rule, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            },
        )
    }
}

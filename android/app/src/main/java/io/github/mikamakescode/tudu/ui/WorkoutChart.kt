package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.ExerciseProgress
import io.github.mikamakescode.tudu.data.KindProgress
import io.github.mikamakescode.tudu.data.KindWeek
import io.github.mikamakescode.tudu.data.TIME
import io.github.mikamakescode.tudu.data.WorkoutKind
import io.github.mikamakescode.tudu.data.WorkoutProgress
import io.github.mikamakescode.tudu.data.distanceText
import io.github.mikamakescode.tudu.data.secondsText
import io.github.mikamakescode.tudu.data.setText
import java.time.LocalDate
import kotlin.math.abs
import io.github.mikamakescode.tudu.tr

private data class ChartPoint(val day: LocalDate, val whenText: String, val value: Double, val text: String)

/** A small chart of one thing over time: a line of best sets, or a bar for each week. Touch it for the numbers. */
@Composable
private fun WorkoutChart(points: List<ChartPoint>, bars: Boolean, about: String) {
    if (points.isEmpty()) return
    val paper = LocalPaper.current
    var at by remember(points) { mutableStateOf<Int?>(null) }
    val shown = at ?: points.lastIndex
    val first = points.first().day.toEpochDay()
    val span = (points.last().day.toEpochDay() - first).coerceAtLeast(1)
    /** How far along, 0 to 1. */
    fun along(i: Int): Float = when {
        bars -> (i + 0.5f) / points.size
        points.size == 1 -> 0.5f
        else -> 0.03f + 0.94f * (points[i].day.toEpochDay() - first) / span
    }
    fun find(x: Float, width: Int) { at = points.indices.minBy { abs(along(it) - x / width) } }

    Canvas(
        Modifier.fillMaxWidth().height(72.dp)
            .semantics { contentDescription = "$about. ${points[shown].whenText}: ${points[shown].text}" }
            .pointerInput(points) { detectTapGestures { find(it.x, size.width) } }
            .pointerInput(points) { detectHorizontalDragGestures { change, _ -> find(change.position.x, size.width) } },
    ) {
        val pad = 8.dp.toPx()
        val floor = size.height - pad
        val top = points.maxOf { it.value }.takeIf { it > 0 } ?: 1.0
        // Bars stand on zero. A line may start higher, so small steps up can be seen.
        val low = if (bars) 0.0 else points.minOf { it.value } * 0.9
        fun y(v: Double) = floor - ((v - low) / (top - low).takeIf { it > 0 }.let { it ?: 1.0 }).toFloat() * (floor - pad)
        drawLine(paper.borderStrong, Offset(0f, floor), Offset(size.width, floor), 1.dp.toPx())
        if (bars) points.forEachIndexed { i, p ->
            if (p.value > 0) {
                val width = 14.dp.toPx().coerceAtMost(size.width / points.size - 2.dp.toPx())
                val tall = (floor - y(p.value)).coerceAtLeast(3.dp.toPx())
                drawRoundRect(
                    paper.text.copy(alpha = if (i == shown) 1f else 0.55f), Offset(along(i) * size.width - width / 2, floor - tall), Size(width, tall), CornerRadius(3.dp.toPx()),
                )
            }
        } else {
            val spot = Offset(along(shown) * size.width, y(points[shown].value))
            if (at != null) drawLine(paper.borderStrong, Offset(spot.x, 0f), Offset(spot.x, floor), 1.dp.toPx())
            val line = Path().apply {
                points.forEachIndexed { i, p -> (along(i) * size.width).let { x -> if (i == 0) moveTo(x, y(p.value)) else lineTo(x, y(p.value)) } }
            }
            drawPath(line, paper.text, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(paper.surface, 7.dp.toPx(), spot)
            drawCircle(paper.text, 5.dp.toPx(), spot)
        }
    }
    Row(Modifier.padding(top = 2.dp)) {
        Text("${points[shown].whenText}: ", style = Type.small, color = paper.muted)
        Text(points[shown].text, style = Type.small.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
    }
}

private fun dayOf(s: String): LocalDate = Dates.parse(s) ?: Dates.today()

@Composable
private fun KindCard(k: KindProgress) {
    val paper = LocalPaper.current
    val kind = WorkoutKind.of(k.kind)
    // Distance where there is one, otherwise time. Strength is about showing up, and is rarely timed.
    val distance = k.metres > 0
    val time = !distance && k.seconds > 0 && kind != WorkoutKind.Strength
    fun text(w: KindWeek) = if (w.count == 0) tr("none") else listOf(
        if (w.count == 1) tr("once") else tr("{n} times", "n" to w.count),
        if (w.metres > 0) distanceText(w.metres, kind) else "",
        if (w.seconds >= 30) secondsText((w.seconds + 30) / 60 * 60) else "",
    ).filter { it.isNotEmpty() }.joinToString(" · ")
    WorkoutCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EmojiIcon(kind.icon, 17.sp)
            Spacer(Modifier.width(8.dp))
            Text(kind.label, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
        }
        Text((if (distance) tr("Distance") else if (time) tr("Time##length") else tr("Times")) + " " + tr("each week"), style = Type.small, color = paper.muted)
        WorkoutChart(k.weeks.map { w ->
            ChartPoint(dayOf(w.monday), tr("Week of {monday}", "monday" to Dates.shortMonthDay(dayOf(w.monday))), (if (distance) w.metres else if (time) w.seconds else w.count).toDouble(), text(w))
        }, bars = true, tr("{label}, week by week", "label" to kind.label))
    }
}

@Composable
private fun ExerciseCard(e: ExerciseProgress) {
    val paper = LocalPaper.current
    // The line follows the weight, or the repetitions as long as no weight is used.
    val weighed = e.points.any { it.weight > 0 }
    val points = e.points.map { p ->
        val value = if (e.measure == TIME) p.seconds.toDouble() else if (weighed) p.weight else p.reps.toDouble()
        ChartPoint(dayOf(p.day), Dates.shortMonthDay(dayOf(p.day)), value, setText(e.measure, p.reps, p.weight, p.seconds))
    }
    WorkoutCard {
        EmojiText(e.name, style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = paper.text)
        Text(tr("Best set each time"), style = Type.small, color = paper.muted)
        WorkoutChart(points, bars = false, e.name)
        if (points.size > 1) Text(tr("Started at {points}", "points" to points.first().text), style = Type.small, color = paper.muted)
    }
}

fun LazyListScope.workoutProgress(p: WorkoutProgress) {
    if (p.kinds.isEmpty()) return
    item("progress-head") { SectionHead(tr("Progress"), Modifier.padding(bottom = 4.dp)) }
    items(p.kinds, key = { "k${it.kind}" }) { KindCard(it) }
    items(p.exercises, key = { "e${it.name}" }) { ExerciseCard(it) }
}

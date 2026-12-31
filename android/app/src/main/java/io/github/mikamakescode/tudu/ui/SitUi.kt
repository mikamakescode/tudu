package io.github.mikamakescode.tudu.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Habits
import io.github.mikamakescode.tudu.data.Sitting
import io.github.mikamakescode.tudu.data.Sittings
import io.github.mikamakescode.tudu.data.TARGET
import io.github.mikamakescode.tudu.reminders.Reminders
import io.github.mikamakescode.tudu.reminders.SitNotice
import io.github.mikamakescode.tudu.tr
import kotlinx.coroutines.delay

/** 450 seconds as "7:30". */
fun sitClock(ms: Long): String {
    val s = (ms + 999) / 1000
    val rest = "%02d".format(s % 60)
    return if (s >= 3600) "${s / 3600}:${"%02d".format(s / 60 % 60)}:$rest" else "${s / 60}:$rest"
}

/** The time by the clock, looked at again each second while [s] runs. Ends it when the time is up. */
@Composable
fun sitNow(s: Sitting?): Long {
    val context = LocalContext.current
    var now by remember(s) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s) {
        while (s != null && s.pausedAt == null) {
            now = System.currentTimeMillis()
            if (s.left(now) <= 0) return@LaunchedEffect SitNotice.end(context)
            delay(s.left(now) % 1000 + 1)
        }
    }
    return now
}

/** The quiet page of a timed habit, over everything else. Closing it lets the time run on. */
@Composable
fun SitScreen(habit: Long) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val s by Sittings.now.collectAsState()
    val ending by Sittings.ending.collectAsState()
    val family by Habits.family.collectAsState()
    val h = family.habits.find { it.id == habit }
    val running = s
    val e = ending.takeIf { running == null }
    fun close() {
        Sittings.ending.value = null
        Sittings.open.value = null
    }
    BackHandler { close() }
    val now = sitNow(running)
    // With the phone locked, the bell is a notification's sound.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { SitNotice.update(context) }
    LaunchedEffect(running != null) {
        if (running != null && Build.VERSION.SDK_INT >= 33 && !Reminders.allowed(context)) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Box(
        // Taps don't go through to the page behind.
        Modifier.fillMaxSize().background(paper.bg).clickable(remember { MutableInteractionSource() }, indication = null) {}.safeDrawingPadding(),
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EmojiIcon((running?.icon ?: e?.icon ?: h?.icon).orEmpty().ifEmpty { "🧘" }, 26.sp)
                Spacer(Modifier.width(10.dp))
                EmojiText(running?.title ?: e?.title ?: h?.title ?: "", style = Type.heading, color = paper.text)
            }
            Spacer(Modifier.height(28.dp))
            Round(
                part = running?.let { it.spent(now).toFloat() / it.total },
                breathing = running != null && running.pausedAt == null,
                text = when {
                    running != null -> sitClock(running.left(now))
                    e != null -> if (e.level != null) "✓" else "0:00"
                    else -> sitClock((h?.minutes ?: 0) * 60_000L)
                },
            )
            Spacer(Modifier.height(24.dp))
            val centred = Type.small.copy(textAlign = TextAlign.Center)
            when {
                running != null -> {
                    val i = running.stepAt(now)
                    EmojiText(if (running.pausedAt != null) tr("Paused") else running.steps.getOrNull(i)?.name ?: " ", style = Type.hand, color = paper.text)
                    val next = running.steps.getOrNull(i + 1).takeIf { i >= 0 }
                    EmojiText(
                        next?.let { tr("Then: {name}, in {time}", "name" to it.name, "time" to sitClock(running.marks[i] - running.spent(now))) } ?: " ",
                        style = centred, color = paper.muted,
                    )
                }
                e != null -> {
                    Text(if (e.level == TARGET) tr("Well done") else if (e.level != null) tr("That counts too") else tr("Stopped"), style = Type.hand, color = paper.text)
                    Text(
                        when {
                            e.level != null -> tr("{time}. Ticked for today.", "time" to Dates.duration(e.minutes))
                            e.floorMinutes > 0 -> tr("It counts from {time}. Nothing was ticked.", "time" to Dates.duration(e.floorMinutes))
                            else -> tr("Nothing was ticked. You can still do that yourself.")
                        },
                        style = centred, color = paper.muted,
                    )
                }
                h != null -> {
                    h.steps.forEach { EmojiText("${it.name}  ${Dates.duration(it.minutes)}", style = Type.body, color = paper.text) }
                    if (h.level(Dates.today()) != null) Text(tr("Ticked for today."), style = centred, color = paper.muted)
                }
            }
            val link = (running?.link ?: h?.link).orEmpty()
            if (link.isNotEmpty() && e == null) TextButton(onClick = {
                runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link))) }
            }) { Text(tr("▶ Open the recording"), color = paper.text) }
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    running != null -> {
                        if (running.pausedAt != null) PaperButton(tr("Go on")) { SitNotice.resume(context) } else PaperButton(tr("Pause")) { SitNotice.pause(context) }
                        PaperButton(tr("Stop")) { SitNotice.end(context) }
                    }
                    e != null -> PaperButton(tr("Close"), selected = true) { close() }
                    h != null -> PaperButton(tr("Start"), selected = true) { SitNotice.begin(context, h) }
                }
            }
        }
        PaperButton(
            icon = Icons.Outlined.Close, contentDescription = if (running != null) tr("Close, and let the time run on") else tr("Close"),
            modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
        ) { close() }
    }
}

/** A circle that breathes in and out about six times a minute, in a ring that fills up. */
@Composable
private fun Round(part: Float?, breathing: Boolean, text: String) {
    val paper = LocalPaper.current
    val size = if (breathing) {
        val t = rememberInfiniteTransition(label = "breath")
        t.animateFloat(0.62f, 0.84f, infiniteRepeatable(tween(5000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath").value
    } else 0.74f
    Box(Modifier.size(270.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2
            val inner = paper.hl.copy(alpha = if (paper.dark) 0.4f else 0.55f).compositeOver(paper.surface)
            val outer = paper.hl.copy(alpha = 0.16f).compositeOver(paper.surface)
            drawCircle(Brush.radialGradient(listOf(inner, outer), radius = r * size), radius = r * size)
            if (part != null) {
                val w = 5.dp.toPx()
                drawCircle(paper.borderStrong, radius = r - w / 2, style = Stroke(w / 2))
                drawArc(paper.text, -90f, 360f * part, useCenter = false, topLeft = Offset(w / 2, w / 2), size = Size(2 * r - w, 2 * r - w), style = Stroke(w, cap = StrokeCap.Round))
            }
        }
        Text(text, style = Type.title.copy(fontSize = 54.sp, lineHeight = 60.sp, fontFeatureSettings = "tnum"), color = paper.text)
    }
}

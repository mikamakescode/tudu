package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import kotlinx.coroutines.launch
import java.time.LocalDate
import io.github.mikamakescode.tudu.listOfNames
import io.github.mikamakescode.tudu.tr

/** The kinds of care that can be noted, with the same pictures as the web app. */
val CARE_KINDS = listOf(
    "water" to tr("💧 Water"), "feed" to tr("🧪 Feed"), "mist" to tr("💦 Mist"), "rotate" to tr("🔄 Turn"),
    "clean" to tr("🧽 Dust leaves"), "prune" to tr("✂️ Prune"), "repot" to tr("🪴 Repot"), "check" to tr("🔍 Check"),
)

/**
 * Note plant care that was done, also on an earlier day ("watered on Tuesday, forgot to tick it").
 * Care on the calendar then counts on from that day.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlantCareForm(startDay: LocalDate, onDone: (String) -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val plants by Tudu.plants.list.collectAsState()
    val photos by Tudu.plants.photos.collectAsState()
    val today = Dates.today()
    var day by remember { mutableStateOf(minOf(startDay, today)) }
    var kind by remember { mutableStateOf("water") }
    var picked by remember { mutableStateOf(setOf<Long>()) }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(plants.isNotEmpty()) }
    LaunchedEffect(Unit) {
        runCatching { Tudu.plants.load() }.onFailure { if (plants.isEmpty()) error = tr("Couldn't reach the server") }
        loaded = true
    }
    val list = plants.filter { !it.archived }

    Text(tr("Done but not ticked off? Note it here. Care on the calendar counts on from the day you pick."), style = Type.small, color = paper.muted)
    Text(tr("What"), style = Type.handSmall, color = paper.muted, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CARE_KINDS.forEach { (k, label) -> PaperButton(label, selected = kind == k) { kind = k } }
    }
    Text(tr("Day it was done"), style = Type.handSmall, color = paper.muted, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaperButton(Dates.relative(day)) { pickDate(context, day) { day = minOf(it, today) } }
        if (day != today) PaperButton(tr("Today")) { day = today }
    }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Which plants"), style = Type.handSmall, color = paper.muted, modifier = Modifier.weight(1f))
        if (list.size > 1) TextButton(onClick = { picked = if (picked.size == list.size) emptySet() else list.map { it.id }.toSet() }) {
            Text(if (picked.size == list.size) tr("None") else tr("All"), style = Type.label, color = paper.text)
        }
    }
    when {
        !loaded && list.isEmpty() -> Text(tr("Loading…"), style = Type.small, color = paper.muted)
        list.isEmpty() -> Text(tr("No plants yet. Add them in the Plants tab."), style = Type.small, color = paper.muted)
        else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            list.forEach { p ->
                val on = p.id in picked
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(if (on) paper.hl.copy(alpha = 0.35f) else paper.surface)
                        .border(1.dp, if (on) paper.accent else paper.border, RoundedCornerShape(10.dp))
                        .clickable { picked = if (on) picked - p.id else picked + p.id }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(on, { picked = if (on) picked - p.id else picked + p.id })
                    PlantPhoto(p, photos, Modifier.size(36.dp), emoji = 18)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = Type.body, color = paper.text)
                        if (p.room.isNotEmpty()) Text(p.room, style = Type.small, color = paper.muted)
                    }
                }
            }
        }
    }
    EmojiOutlinedField(note, { note = it }, singleLine = true, placeholder = { Text(tr("Note (optional)")) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
    error?.let { Text(it, style = Type.small, color = paper.danger, modifier = Modifier.padding(top = 10.dp)) }
    HorizontalDivider(Modifier.padding(top = 16.dp), color = paper.border)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
        TextButton(
            enabled = picked.isNotEmpty() && !busy,
            onClick = {
                busy = true
                error = null
                scope.launch {
                    try {
                        picked.forEach { id -> Tudu.plants.put(Tudu.api.logCare(id, kind, note.trim(), day)) }
                        Tudu.syncNow(context)
                        val names = list.filter { it.id in picked }.map { it.name }
                        val what = CARE_KINDS.first { it.first == kind }.second.substringAfter(' ')
                        onDone("$what: ${if (names.size > 2) tr("{n} plants", "n" to names.size) else listOfNames(names)}, ${Dates.relative(day).lowercase()}")
                    } catch (e: Exception) {
                        error = e.message ?: tr("Couldn't save")
                    } finally {
                        busy = false
                    }
                }
            },
        ) { Text(if (busy) tr("Saving…") else tr("Save"), style = Type.label, color = paper.text) }
    }
}

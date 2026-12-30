package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.parseQuick
import java.time.LocalDate
import java.time.LocalTime
import io.github.mikamakescode.tudu.tr

/** What was picked for a new task with the buttons. A pick wins over what's typed ("14:30 45m"). */
data class Picked(val date: LocalDate? = null, val time: String? = null, val minutes: Int? = null)

private val DURATIONS = listOf(5, 10, 15, 30, 45, 60, 90, 120, 180)

private fun localTime(hhmm: String?) = hhmm?.let { runCatching { LocalTime.parse(it) }.getOrNull() }

/** "Any time" or a time of day, as "HH:MM". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimeChips(time: String?, onPick: (String?) -> Unit) {
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaperChip(tr("Any time"), time == null) { onPick(null) }
        PaperChip(Dates.time(time) ?: tr("Set a time…"), time != null) { pickTime(context, localTime(time)) { onPick(it.toString().take(5)) } }
    }
}

/** How long a task takes: the usual lengths, or any number of minutes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DurationChips(minutes: Int?, onPick: (Int?) -> Unit) {
    var asking by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaperChip("—", minutes == null) { onPick(null) }
        DURATIONS.forEach { m -> PaperChip(Dates.duration(m)!!, minutes == m) { onPick(if (minutes == m) null else m) } }
        val other = minutes?.takeIf { it !in DURATIONS }
        PaperChip(Dates.duration(other) ?: tr("Other…"), other != null) { asking = true }
    }
    if (asking) {
        val paper = LocalPaper.current
        var text by remember { mutableStateOf(minutes?.toString() ?: "") }
        fun done() {
            text.toIntOrNull()?.let { onPick(it.takeIf { m -> m > 0 }?.coerceAtMost(24 * 60)) }
            asking = false
        }
        AlertDialog(
            onDismissRequest = { asking = false },
            containerColor = paper.surface,
            title = { Text(tr("How many minutes?"), style = Type.heading, color = paper.text) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() }.take(4) },
                    singleLine = true,
                    textStyle = Type.body.copy(color = paper.text),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { done() }),
                )
            },
            confirmButton = { TextButton(onClick = ::done) { Text(tr("Set##save"), style = Type.label, color = paper.text) } },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(tr("Cancel"), style = Type.label, color = paper.muted) } },
        )
    }
}

/** The time and length of a task being written, showing what's typed until something else is picked. */
@Composable
fun WhenPicks(text: String, picked: Picked, onPick: (Picked) -> Unit, askDate: Boolean = false) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    val typed = parseQuick(text)
    Column(Modifier.fillMaxWidth()) {
        if (askDate) {
            Text(tr("Date"), style = Type.handSmall, color = paper.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperChip(tr("No date"), picked.date == null) { onPick(picked.copy(date = null)) }
                PaperChip(picked.date?.let { Dates.relative(it) } ?: tr("Pick a date…"), picked.date != null) {
                    pickDate(context, picked.date) { onPick(picked.copy(date = it)) }
                }
            }
        }
        Text(tr("Time"), style = Type.handSmall, color = paper.muted)
        TimeChips(picked.time ?: typed.dueTime) { onPick(picked.copy(time = it)) }
        Text(tr("How long it takes"), style = Type.handSmall, color = paper.muted)
        DurationChips(picked.minutes ?: typed.durationMin) { onPick(picked.copy(minutes = it)) }
    }
}

/** The "+ Write a task" line, with a clock button to set the time and how long it takes. */
@Composable
fun TaskQuickAdd(
    placeholder: String,
    /** The list has no day of its own, so offer a date too. */
    askDate: Boolean = false,
    onAdd: (String, Picked) -> Unit,
) {
    val paper = LocalPaper.current
    var picked by remember { mutableStateOf(Picked()) }
    var open by remember { mutableStateOf(false) }
    QuickAdd(
        placeholder,
        end = { text ->
            val typed = parseQuick(text)
            val says = listOfNotNull(
                picked.date?.let { Dates.relative(it) },
                Dates.time(picked.time ?: typed.dueTime),
                Dates.duration(picked.minutes ?: typed.durationMin),
            ).joinToString(" · ")
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (says.isNotEmpty()) Text(says, style = Type.small, color = paper.pen)
                IconButton(onClick = { open = !open }) {
                    Icon(Icons.Outlined.Schedule, tr("Set a time and how long it takes"), tint = if (says.isEmpty()) paper.muted else paper.pen)
                }
            }
        },
        below = if (open) ({ text -> WhenPicks(text, picked, { picked = it }, askDate) }) else null,
        onAdded = { picked = Picked(); open = false },
    ) { onAdd(it, picked) }
}

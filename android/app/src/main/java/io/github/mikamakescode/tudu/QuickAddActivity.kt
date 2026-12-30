package io.github.mikamakescode.tudu

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.splitLines
import io.github.mikamakescode.tudu.ui.EmojiBasicField
import io.github.mikamakescode.tudu.ui.Actions
import io.github.mikamakescode.tudu.ui.LocalPaper
import io.github.mikamakescode.tudu.ui.PaperButton
import io.github.mikamakescode.tudu.ui.Picked
import io.github.mikamakescode.tudu.ui.WhenPicks
import io.github.mikamakescode.tudu.ui.TuduTheme
import io.github.mikamakescode.tudu.ui.Type

/**
 * A small sheet over whatever is on screen for jotting down a task, opened from the
 * widget's +, a long press on the app icon, or the quick settings tile.
 */
class QuickAddActivity : ComponentActivity() {
    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(I18n.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tudu.init(this)
        if (!Tudu.loggedIn) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
            return
        }
        // From the Projects widget: the task goes into that project.
        val projectId = intent.getLongExtra(EXTRA_PROJECT, 0L).takeIf { it != 0L }
        val project = projectId?.let { id -> Tudu.store.data.value.projects.find { it.id == id } }
        setContent {
            val mode by Tudu.prefs.theme.collectAsState()
            val hl by Tudu.prefs.highlighter.collectAsState()
            TuduTheme(mode, hl) {
                QuickAddSheet(
                    onAdd = { text, day, picked ->
                        val actions = Actions(this)
                        val lines = splitLines(text)
                        lines.forEach { actions.quickAdd(it, day, project?.id, picked = picked) }
                        Toast.makeText(this, if (lines.size == 1) tr("Added") else tr("Added {count} tasks", "count" to lines.size), Toast.LENGTH_SHORT).show()
                        finish()
                    },
                    onClose = ::finish,
                    project = project?.name,
                )
            }
        }
    }

    companion object {
        /** Add the task to this project (from the Projects widget). */
        const val EXTRA_PROJECT = "project"
    }
}

enum class AddTo(val label: String) { Today(tr("Today")), Tomorrow(tr("Tomorrow")), Someday(tr("Someday")) }

@Composable
fun QuickAddSheet(
    onAdd: (String, java.time.LocalDate?, Picked) -> Unit,
    onClose: () -> Unit,
    autoFocus: Boolean = true,
    /** Adding to a project: no date unless one is picked, and the title says where it goes. */
    project: String? = null,
) {
    val paper = LocalPaper.current
    var text by rememberSaveable { mutableStateOf("") }
    var to by rememberSaveable { mutableStateOf(if (project != null) AddTo.Someday else AddTo.Today) }
    var picked by remember { mutableStateOf(Picked()) }
    val focus = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun submit() {
        if (text.isBlank()) return
        val day = when (to) {
            AddTo.Today -> Dates.today()
            AddTo.Tomorrow -> Dates.today().plusDays(1)
            AddTo.Someday -> null
        }
        onAdd(text, day, picked)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(paper.surface, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                // Taps on the sheet itself shouldn't close it.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Text(if (project != null) tr("Add to {title}", "title" to project) else tr("Add a task"), style = Type.heading, color = paper.text)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .background(paper.bg, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                if (text.isEmpty()) Text(tr("Dentist 14:30 45m"), style = Type.body, color = paper.muted)
                EmojiBasicField(
                    value = text,
                    onValueChange = { text = it },
                    textStyle = Type.body.copy(color = paper.text),
                    cursorBrush = SolidColor(paper.pen),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
                Spacer(Modifier.width(8.dp))
                PaperButton(icon = Icons.Outlined.Add, contentDescription = tr("Add"), selected = text.isNotBlank()) { submit() }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AddTo.entries.forEach {
                    val label = if (it == AddTo.Someday && project != null) tr("No date") else it.label
                    PaperButton(label, selected = to == it) { to = it }
                }
            }
            Spacer(Modifier.height(10.dp))
            WhenPicks(text, picked, { picked = it })
        }
    }
}

/** The "Add task" tile in the phone's quick settings. */
class QuickAddTile : TileService() {
    override fun onClick() {
        super.onClick()
        val intent = Intent(this, QuickAddActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}

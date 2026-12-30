package io.github.mikamakescode.tudu.widget

import io.github.mikamakescode.tudu.ui.MyEmoji
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.mikamakescode.tudu.MainActivity
import io.github.mikamakescode.tudu.QuickAddActivity
import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.tr

/** One project and its tasks, as the widget shows them. */
data class ProjectGroup(val project: Project, val todo: List<Task>, val done: List<Task>)

/**
 * What the Projects widget shows: one project ([chosen]), or all of them when nothing
 * is chosen. Ticked tasks move down to Done, like in the app.
 */
data class ProjectsList(
    val projects: List<Project>,
    val chosen: Project?,
    val groups: List<ProjectGroup>,
    /** All projects: what was ticked off today. One project: its done tasks, newest first. */
    val done: List<Task>,
) {
    val left get() = groups.sumOf { it.todo.size }

    /** The project before and after the shown one; 0 is "All projects". */
    fun neighbours(): Pair<Long, Long> {
        val ids = listOf(0L) + projects.map { it.id }
        val i = ids.indexOf(chosen?.id ?: 0L).coerceAtLeast(0)
        return ids[(i - 1 + ids.size) % ids.size] to ids[(i + 1) % ids.size]
    }

    companion object {
        /** Done tasks shown for one project; older ones are in the app. */
        private const val DONE_SHOWN = 8

        fun of(data: Snapshot, chosenId: Long): ProjectsList {
            val projects = data.projects.filter { !it.archived && it.kind.isEmpty() }
            val chosen = projects.find { it.id == chosenId }
            val top = data.tasks.filter { it.parent_id == null }
            fun todo(p: Project) = top.filter { it.project_id == p.id && !it.done }
                .sortedWith(compareBy({ it.sort_order }, { it.id }))
            val today = Dates.today()
            return if (chosen != null) {
                val done = top.filter { it.project_id == chosen.id && it.done }.sortedByDescending { it.done_at }.take(DONE_SHOWN)
                ProjectsList(projects, chosen, listOf(ProjectGroup(chosen, todo(chosen), done)), done)
            } else {
                val ids = projects.map { it.id }.toSet()
                ProjectsList(
                    projects, null,
                    projects.map { ProjectGroup(it, todo(it), emptyList()) }.filter { it.todo.isNotEmpty() },
                    top.filter { it.done && it.project_id in ids && it.done_at?.let { d -> Dates.localDateTime(d)?.toLocalDate() == today } == true }
                        .sortedByDescending { it.done_at },
                )
            }
        }
    }
}

class ProjectsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Tudu.init(context)
        provideContent {
            val data by Tudu.store.data.collectAsState()
            val token by Tudu.prefs.tokenFlow.collectAsState()
            val chosen = currentState<Preferences>()[PROJECT] ?: 0L
            ProjectsContent(ProjectsList.of(data, chosen), loggedIn = token.isNotEmpty())
        }
    }

    companion object {
        /** The project this widget shows; each widget on the home screen keeps its own. */
        val PROJECT = longPreferencesKey("project")
    }
}

class ProjectsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ProjectsWidget()
}

/** Shows another project in this widget (the arrows, or a project's name in the all-projects list). */
class ShowProjectAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[PROJECT] ?: 0L
        updateAppWidgetState(context, glanceId) { it[ProjectsWidget.PROJECT] = id }
        ProjectsWidget().update(context, glanceId)
    }

    companion object {
        val PROJECT = ActionParameters.Key<Long>("project")
    }
}

private fun show(id: Long): Action = actionRunCallback<ShowProjectAction>(actionParametersOf(ShowProjectAction.PROJECT to id))

private fun colorOf(p: Project) = run {
    val c = runCatching { Color(android.graphics.Color.parseColor(p.color)) }.getOrDefault(Color(0xFF6366F1))
    ColorProvider(c, c)
}

@Composable
fun ProjectsContent(list: ProjectsList, loggedIn: Boolean, scrolling: Boolean = true) {
    val context = LocalContext.current
    val open = actionStartActivity(
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tr("Projects")).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    Column(cardBackground().fillMaxSize().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 6.dp)) {
        // Header: the project's name in the planner's serif, with arrows to flip to the next one.
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (list.chosen != null) {
                Box(GlanceModifier.size(width = 4.dp, height = 34.dp).cornerRadius(2.dp).background(colorOf(list.chosen))) {}
                Spacer(GlanceModifier.width(8.dp))
            }
            Column(GlanceModifier.defaultWeight().clickable(open)) {
                Text(
                    list.chosen?.name?.let(MyEmoji::plain) ?: tr("Projects"),
                    style = TextStyle(color = W.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif),
                    maxLines = 1,
                )
                val sub = when (list.left) {
                    0 -> if (list.done.isEmpty()) tr("Nothing to do") else tr("All done")
                    1 -> tr("1 to do")
                    else -> tr("{left} to do", "left" to list.left)
                }
                Text(sub, style = TextStyle(color = W.muted, fontSize = 13.sp), maxLines = 1)
            }
            if (loggedIn && list.projects.isNotEmpty()) {
                val (prev, next) = list.neighbours()
                HeaderButton(R.drawable.widget_prev, tr("Previous project"), show(prev))
                HeaderButton(R.drawable.widget_next, tr("Next project"), show(next))
            }
            if (loggedIn) {
                val add = Intent(context, QuickAddActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                list.chosen?.let { add.putExtra(QuickAddActivity.EXTRA_PROJECT, it.id) }
                HeaderButton(R.drawable.widget_add, tr("Add a task"), actionStartActivity(add))
            }
        }
        Spacer(GlanceModifier.height(6.dp))
        Box(GlanceModifier.fillMaxWidth().height(1.dp).padding(end = 8.dp).background(W.rule)) {}

        val note = when {
            !loggedIn -> tr("Open TUDU and log in to see your projects here.")
            list.projects.isEmpty() -> tr("No projects yet. Make one in TUDU.")
            list.left == 0 && list.done.isEmpty() -> if (list.chosen != null) tr("Nothing to do here.") else tr("Nothing to do in any project.")
            else -> null
        }
        if (note != null) {
            Text(note, style = TextStyle(color = W.muted, fontSize = 14.sp), modifier = GlanceModifier.padding(top = 10.dp).clickable(open))
            return@Column
        }

        val all = list.chosen == null
        if (!scrolling) {
            // Screenshots can't draw Android's scrolling lists, so they get a plain column.
            Column(GlanceModifier.fillMaxSize()) {
                list.groups.forEach { g ->
                    if (all) GroupHead(g)
                    g.todo.forEach { ProjectTask(it) }
                }
                if (list.done.isNotEmpty()) DoneHead()
                list.done.forEach { ProjectTask(it) }
            }
            return@Column
        }
        LazyColumn(GlanceModifier.fillMaxSize()) {
            list.groups.forEach { g ->
                if (all) item(itemId = (g.project.id and 0xFFFFFFFFL) or (1L shl 43)) { GroupHead(g) }
                items(g.todo, itemId = { it.id }) { ProjectTask(it) }
            }
            if (list.done.isNotEmpty()) {
                item(itemId = 1L shl 42) { DoneHead() }
                items(list.done, itemId = { it.id + (1L shl 41) }) { ProjectTask(it) }
            }
        }
    }
}

@Composable
private fun HeaderButton(icon: Int, label: String, action: Action) {
    Box(GlanceModifier.size(40.dp).cornerRadius(20.dp).clickable(action), contentAlignment = Alignment.Center) {
        Image(ImageProvider(icon), contentDescription = label, modifier = GlanceModifier.size(22.dp))
    }
}

/** A project's name in the all-projects list; tapping it shows just that project. */
@Composable
private fun GroupHead(g: ProjectGroup) {
    Row(
        GlanceModifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp).clickable(show(g.project.id)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.size(width = 4.dp, height = 14.dp).cornerRadius(2.dp).background(colorOf(g.project))) {}
        Spacer(GlanceModifier.width(6.dp))
        Text(
            MyEmoji.plain(g.project.name),
            style = TextStyle(color = W.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold),
            modifier = GlanceModifier.defaultWeight(),
            maxLines = 1,
        )
        Text(
            g.todo.size.toString(),
            style = TextStyle(color = W.muted, fontSize = 12.sp),
            modifier = GlanceModifier.padding(end = 8.dp),
            maxLines = 1,
        )
    }
}

/** A task with its tick box; the due day ("Tomorrow", "Dec 12") sits on the right, in pen when it's late. */
@Composable
private fun ProjectTask(t: Task) {
    val due = Dates.parse(t.due_date)
    val overdue = !t.done && due != null && due < Dates.today()
    TaskLine(t, overdue = overdue, side = if (t.done || due == null) null else Dates.relative(due))
}

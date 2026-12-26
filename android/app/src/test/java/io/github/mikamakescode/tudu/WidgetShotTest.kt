package io.github.mikamakescode.tudu

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.compose
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.ui.TuduTheme
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.widget.Agenda
import io.github.mikamakescode.tudu.widget.CalendarContent
import io.github.mikamakescode.tudu.widget.ProjectsContent
import io.github.mikamakescode.tudu.widget.ProjectsList
import io.github.mikamakescode.tudu.widget.TodayContent
import io.github.mikamakescode.tudu.widget.TodayList
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real widget's content, with a plain column instead of a scrolling list. */
class ShotWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: android.content.Context, id: GlanceId) {
        val list = TodayList.of(Tudu.store.data.value, Tudu.calendar.state.value, true, emptySet())
        provideContent { TodayContent(list, loggedIn = true, scrolling = false) }
    }
}

class ShotCalendar : GlanceAppWidget() {
    override suspend fun provideGlance(context: android.content.Context, id: GlanceId) {
        val a = Agenda.of(Tudu.calendar.state.value, emptySet())
        provideContent { CalendarContent(a, loggedIn = true, scrolling = false) }
    }
}

class ShotProjects(private val project: Long) : GlanceAppWidget() {
    override suspend fun provideGlance(context: android.content.Context, id: GlanceId) {
        val list = ProjectsList.of(Tudu.store.data.value, project)
        provideContent { ProjectsContent(list, loggedIn = true, scrolling = false) }
    }
}

/** Pictures of the home-screen widget and the quick add sheet, with the same sample day. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class WidgetShotTest {
    @get:Rule val compose = createComposeRule()

    private val dir = "build/screenshots"

    private fun seed() = ScreenshotTest().seed()

    /** A few more project tasks than the app screenshots need. */
    private fun moreProjectTasks() {
        val now = Instant.now().toString()
        val d = Tudu.store.data.value
        Tudu.store.seed(
            d.copy(
                tasks = d.tasks + listOf(
                    Task(20, "Fix the roof felt", project_id = 1, sort_order = 1.0, priority = 2),
                    Task(21, "Paint the shed", project_id = 1, done = true, done_at = now),
                    Task(22, "Reply to Anna about the budget", project_id = 2, sort_order = 1.0),
                    Task(23, "Pack the bag", project_id = 3, sort_order = 1.0),
                ),
            ),
        )
    }

    private fun shootWidget(name: String, widget: GlanceAppWidget = ShotWidget(), w: Int = 340, h: Int = 380) = runBlocking {
        seed()
        moreProjectTasks()
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val d = activity.resources.displayMetrics.density
        val views = widget.compose(activity, size = DpSize(w.dp, h.dp))
        // A plain "wallpaper" behind it, like a home screen.
        val wall = FrameLayout(activity).apply {
            setBackgroundColor(if (name.contains("dark")) 0xFF2B3440.toInt() else 0xFF9DB4A0.toInt())
            setPadding((24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt())
        }
        val host = FrameLayout(activity)
        wall.addView(host, FrameLayout.LayoutParams((w * d).toInt(), (h * d).toInt()))
        activity.setContentView(wall, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val view: android.view.View = views.apply(activity, host)
        host.addView(view)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        wall.captureRoboImage("$dir/$name.png")
    }

    @Test fun widget() = shootWidget("widget")

    @Test @Config(qualifiers = "+night") fun widgetDark() = shootWidget("widget-dark")

    @Test fun calendar() = shootWidget("calendar-widget", ShotCalendar(), h = 520)

    @Test @Config(qualifiers = "+night") fun calendarDark() = shootWidget("calendar-widget-dark", ShotCalendar(), h = 520)

    @Test fun calendarSmall() = shootWidget("calendar-widget-small", ShotCalendar(), h = 260)

    @Test fun projectsAll() = shootWidget("projects-widget-all", ShotProjects(0), h = 460)

    @Test fun projectsOne() = shootWidget("projects-widget-one", ShotProjects(1))

    @Test @Config(qualifiers = "+night") fun projectsDark() = shootWidget("projects-widget-dark", ShotProjects(1))

    @Test fun quickAddProject() {
        seed()
        compose.setContent {
            TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) {
                QuickAddSheet(onAdd = { _, _ -> }, onClose = {}, autoFocus = false, project = "Garden shed")
            }
        }
        compose.onRoot().captureRoboImage("$dir/quick-add-project.png")
    }

    @Test fun quickAdd() {
        seed()
        compose.setContent {
            TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) {
                QuickAddSheet(onAdd = { _, _ -> }, onClose = {}, autoFocus = false)
            }
        }
        compose.onRoot().captureRoboImage("$dir/quick-add.png")
    }
}

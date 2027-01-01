package io.github.mikamakescode.tudu

import android.app.Application
import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.ui.TuduTheme
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every tab on a phone with a status bar (the other screenshots have none): the page starts
 * right under the bar, with no second gap for it. Pictures go to app/build/screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class TopSpaceTest {
    @get:Rule val compose = createComposeRule()

    private val statusBar = 40
    private val navBar = 24

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        val today = Dates.today()
        Tudu.store.seed(
            Snapshot(
                projects = listOf(Project(1, "Garden shed", "#2e9e6a"), Project(2, "Work", "#3b7fc4")),
                tasks = listOf(
                    Task(1, "Morning run", due_date = "$today", due_time = "07:30", duration_min = 30),
                    Task(2, "Call the plumber", due_date = "$today", due_time = "11:00", priority = 3),
                    Task(3, "Write the quarterly report", due_date = "$today", duration_min = 90, project_id = 2),
                    Task(4, "Water the plants", due_date = "$today", done = true),
                    Task(5, "Sand the door", project_id = 1),
                ),
                lastSync = System.currentTimeMillis(),
            ),
        )
    }

    private fun check(name: String, tab: Tab = Tab.Today, mode: ThemeMode = ThemeMode.Auto, project: Long? = null, chat: Long? = null, first: String = "Settings") {
        lateinit var view: View
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            view = LocalView.current
            TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0, project = project, chat = chat) }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            val px = view.resources.displayMetrics.density
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (statusBar * px).toInt(), 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (navBar * px).toInt()))
                .build()
            ViewCompat.dispatchApplyWindowInsets(view.parent as View, insets)
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/top-$name.png")
        val top = compose.onAllNodesWithContentDescription(first).onFirst().getUnclippedBoundsInRoot().top
        println("TOP $name $top")
        assertTrue("$name starts at $top, under the ${statusBar}dp status bar", top >= statusBar.dp)
        assertTrue("$name starts at $top, leaving a gap under the ${statusBar}dp status bar", top <= (statusBar + 20).dp)
    }

    @Test fun today() = check("today")
    @Test fun todayAnalogue() = check("today-analogue", mode = ThemeMode.Analogue)
    @Test fun todayBotanical() = check("today-botanical", mode = ThemeMode.Botanical)
    @Test fun week() = check("week", Tab.Week)
    @Test fun calendar() = check("calendar", Tab.Calendar)
    @Test fun projects() = check("projects", Tab.Projects)
    @Test fun project() = check("project", Tab.Projects, project = 1, first = "Back")
    @Test fun kitchen() = check("kitchen", Tab.Kitchen)
    @Test fun plants() = check("plants", Tab.Plants)
    @Test fun cleaning() = check("cleaning", Tab.Cleaning)
    @Test fun organizer() = check("organizer", Tab.Organizer)
    @Test fun goals() = check("goals", Tab.Goals)
    @Test fun journal() = check("journal", Tab.Journal)
    @Test fun notes() = check("notes", Tab.Notes)
    @Test fun gather() = check("gather", Tab.Gather)
    @Test fun wishes() = check("wishes", Tab.Wishes)
    @Test fun prepared() = check("prepared", Tab.Prepared)
    @Test fun chatRooms() = check("chat", chat = 0, first = "Back")
}

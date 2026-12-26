package io.github.mikamakescode.tudu

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Note
import io.github.mikamakescode.tudu.data.Notes
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.ProjectImage
import io.github.mikamakescode.tudu.data.ProjectItem
import io.github.mikamakescode.tudu.data.ProjectPictures
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.ui.TuduTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/** Pictures of a project's page, saved to app/build/screenshots/project. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class ProjectShotTest {
    @get:Rule val compose = createComposeRule()

    private val dir = "build/screenshots/project"

    @Before fun seed() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Tudu.init(app, fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        Tudu.store.seed(
            Snapshot(
                projects = listOf(Project(1, "Garden shed", "#2e9e6a", icon = "🛖", deadline = "${Dates.today()}", deadline_time = "14:00")),
                tasks = listOf(Task(1, "Measure the plot", project_id = 1), Task(2, "Order the planks", project_id = 1)),
                items = listOf(
                    ProjectItem(1, 1, "material", "Planks, 22 mm", "14"),
                    ProjectItem(2, 1, "material", "Gravel", "3 bags", done = true),
                    ProjectItem(3, 1, "material", "Wood screws", "200"),
                    ProjectItem(4, 1, "idea", "Green roof with sedum"),
                    ProjectItem(5, 1, "idea", "Old window from the attic as a skylight"),
                ),
                images = listOf(ProjectImage(1, 1, "Behind the hedge"), ProjectImage(2, 1), ProjectImage(3, 1, "Cladding"), ProjectImage(4, 1)),
                lastSync = System.currentTimeMillis(),
            ),
        )
        Notes.clear()
        Notes.set(listOf(Note(id = 1, uid = "rules", title = "Building rules", body = "Keep 2.5 m from the neighbour.", project_id = 1)))
        listOf("#7fa66b", "#6d8fb3", "#b98a5a", "#8e6c8a").forEachIndexed { i, c -> ProjectPictures.save(app, i + 1L, shed(c)) }
    }

    private fun shed(background: String): ByteArray {
        val b = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        val g = Canvas(b)
        g.drawColor(Color.parseColor(background))
        g.drawRect(200f, 280f, 600f, 500f, Paint().apply { color = Color.parseColor("#c9a77a") })
        g.drawRect(160f, 220f, 640f, 280f, Paint().apply { color = Color.parseColor("#5a3b28") })
        return ByteArrayOutputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 85, it); it.toByteArray() }
    }

    private fun show(mode: ThemeMode, tab: Tab = Tab.Projects, project: Long? = 1) {
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0, project = project) }
        }
        compose.waitForIdle()
    }

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasText(text))
        compose.waitForIdle()
    }

    /** Pictures are read in the background: give them a moment. */
    private fun settle() {
        repeat(20) {
            Thread.sleep(50)
            compose.waitForIdle()
        }
    }

    @Test fun top() {
        show(ThemeMode.Planner)
        compose.onRoot().captureRoboImage("$dir/project.png")
    }

    private fun bottom(name: String, mode: ThemeMode) {
        show(mode)
        scrollTo("Pictures")
        scrollTo("Cladding")
        settle()
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    @Test fun pictures() = bottom("project-pictures", ThemeMode.Planner)
    @Test @Config(qualifiers = "+night") fun picturesDark() = bottom("project-pictures-dark", ThemeMode.Planner)
    @Test fun picturesAnalogue() = bottom("project-pictures-analogue", ThemeMode.Analogue)

    @Test fun editMaterial() {
        show(ThemeMode.Planner)
        scrollTo("Wood screws")
        compose.onNodeWithText("Wood screws").performClick()
        compose.waitForIdle()
        captureScreenRoboImage("$dir/project-material.png")
    }

    @Test fun openPicture() {
        show(ThemeMode.Planner)
        scrollTo("Pictures")
        scrollTo("Cladding")
        settle()
        compose.onNodeWithText("Cladding").performClick()
        settle()
        captureScreenRoboImage("$dir/project-picture.png")
    }

    /** The project's own date shows on that day. */
    @Test fun flagInToday() {
        show(ThemeMode.Planner, Tab.Today, project = null)
        compose.onNodeWithText("Garden shed", substring = true).assertExists()
        compose.onRoot().captureRoboImage("$dir/today-flag.png")
    }
}

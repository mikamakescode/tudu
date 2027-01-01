package io.github.mikamakescode.tudu

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Fields
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.ui.Actions
import io.github.mikamakescode.tudu.ui.DateSheet
import io.github.mikamakescode.tudu.ui.LocalPaper
import io.github.mikamakescode.tudu.ui.Picked
import io.github.mikamakescode.tudu.ui.TaskQuickAdd
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.ui.TuduTheme
import io.github.mikamakescode.tudu.ui.fields
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Setting the time and length of a task with the buttons, when adding it and later. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class WhenPicksTest {
    @get:Rule val compose = createComposeRule()

    @Before fun start() = Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)

    @Test fun pickedWhileAdding() {
        val added = mutableListOf<Pair<String, Picked>>()
        compose.setContent {
            TuduTheme(ThemeMode.Light, Tudu.prefs.highlighter.value) {
                Box(Modifier.background(LocalPaper.current.bg).padding(12.dp)) {
                    TaskQuickAdd("Write a task") { t, p -> added += t to p }
                }
            }
        }
        compose.onNode(hasSetTextAction()).performTextInput("Call the dentist 10:30")
        compose.onNodeWithContentDescription("Set a time and how long it takes").performClick()
        compose.onNodeWithText("45 min").performClick()
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/quick-add-when.png")
        compose.onNodeWithContentDescription("Add").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Plain")
        compose.onNodeWithContentDescription("Add").performClick()
        // The picks belong to one task only.
        assertEquals(listOf("Call the dentist 10:30" to Picked(minutes = 45), "Plain" to Picked()), added)
    }

    @Test fun picksWinOverWhatIsTyped() {
        val day = Dates.today().plusDays(3)
        Actions(ApplicationProvider.getApplicationContext())
            .quickAdd("Bake 14:30 1h", picked = Picked(date = day, time = "16:00"))
        val t = Tudu.store.data.value.tasks.single()
        assertEquals(listOf("Bake", "$day", "16:00", 60), listOf(t.title, t.due_date, t.due_time, t.duration_min))
    }

    @Test fun lengthFromTheDateSheet() {
        val changes = mutableListOf<Fields>()
        compose.setContent {
            TuduTheme(ThemeMode.Light, Tudu.prefs.highlighter.value) {
                DateSheet(Task(1, "Dentist", due_date = "${Dates.today()}", due_time = "14:30"), onMove = {}, onChange = { changes += it }, onDismiss = {})
            }
        }
        compose.waitForIdle()
        captureScreenRoboImage("build/screenshots/date-sheet.png")
        compose.onNodeWithText("30 min").performClick()
        compose.onNodeWithText("Any time").performClick()
        assertEquals(listOf(fields("duration_min" to 30), fields("due_time" to null)), changes)
    }
}

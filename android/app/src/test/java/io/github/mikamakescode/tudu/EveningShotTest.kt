package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.Api
import io.github.mikamakescode.tudu.data.Chore
import io.github.mikamakescode.tudu.data.Cleaning
import io.github.mikamakescode.tudu.data.CleaningPlan
import io.github.mikamakescode.tudu.data.Evening
import io.github.mikamakescode.tudu.data.EveningChange
import io.github.mikamakescode.tudu.data.EveningState
import io.github.mikamakescode.tudu.data.Habits
import io.github.mikamakescode.tudu.data.Journal
import io.github.mikamakescode.tudu.data.JournalPage
import io.github.mikamakescode.tudu.data.Kitchen
import io.github.mikamakescode.tudu.data.KitchenState
import io.github.mikamakescode.tudu.data.Meal
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.Room
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.reminders.EveningNotice
import io.github.mikamakescode.tudu.ui.TuduTheme
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalDateTime

/** The evening close: pictures (saved to app/build/screenshots/evening), and closing without a connection. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h1300dp-xhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class EveningShotTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.now()
    private fun day(n: Int) = today.plusDays(n.toLong()).toString()
    private val noon = java.time.ZonedDateTime.of(today, java.time.LocalTime.NOON, java.time.ZoneId.systemDefault()).toInstant().toString()

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Evening.clear()
        Evening.now = { today.atTime(20, 30) }
        Habits.clear()
        Cleaning.clear()
        Journal.clear()
        Tudu.prefs.server = "http://127.0.0.1:1"
        // Nothing is sent, so Android's background work isn't needed here.
        Tudu.prefs.token = ""
        Tudu.store.seed(
            Snapshot(
                tasks = listOf(
                    Task(1, "Water the ferns", due_date = day(0), done = true, done_at = noon),
                    Task(2, "Send the invitations", due_date = day(0), done = true, done_at = noon),
                    Task(3, "Call the plumber", due_date = day(-2), duration_min = 15),
                    Task(4, "Cut the last quilt squares", due_date = day(0), duration_min = 90, project_id = 1),
                    Task(5, "Vitamins", due_date = day(0), recurrence = "daily"),
                    Task(6, "Bake a cake", due_date = day(1), duration_min = 120),
                    Task(7, "Clean out the shed", due_date = day(1), duration_min = 240),
                    Task(8, "Post the parcel", due_date = day(1), due_time = "10:00"),
                ),
                projects = listOf(Project(1, "Quilt", icon = "🧵")),
                lastSync = System.currentTimeMillis(),
            ),
        )
        Cleaning.set(CleaningPlan(listOf(Room(1, "Kitchen", "🍳", "kitchen", listOf(Chore(1, 1, "Wipe the counters", 1, 1, day(0)))))))
        Kitchen.set(KitchenState(connected = true, meals = listOf(Meal("m1", day(1), title = "Leek and potato soup", minutes = 35))))
        Journal.set(listOf(JournalPage(day(0), "", "Snow this morning.")))
    }

    @After fun clock() { Evening.now = { LocalDateTime.now() } }

    private fun show(mode: ThemeMode = ThemeMode.Planner) {
        Tudu.prefs.setTheme(mode)
        compose.setContent { TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0) } }
        compose.waitForIdle()
    }

    private fun shoot(name: String) = compose.onRoot().captureRoboImage("build/screenshots/evening/$name.png")
    private fun task(id: Long) = Tudu.store.data.value.tasks.first { it.id == id }
    private fun press(text: String) { compose.onNodeWithText(text).performClick(); compose.waitForIdle() }

    @Test fun closeTheDay() {
        show()
        shoot("today")
        press("Start")
        // The mood waits for the Journal's page.
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("How was the day?")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("You did 2 tasks").assertExists()
        compose.onNodeWithContentDescription("Good").performClick()
        compose.waitForIdle()
        assertEquals("🙂" to "Snow this morning.", Journal.page(day(0))!!.let { it.mood to it.text })
        shoot("1-look-back")

        press("Next")
        shoot("2-left-over")
        // A repeating task keeps its rhythm, so it has no Someday.
        compose.onNodeWithContentDescription("Call the plumber: someday").assertExists()
        compose.onNodeWithContentDescription("Vitamins: someday").assertDoesNotExist()
        press("Move all to tomorrow")
        assertEquals(listOf(day(1), day(1), day(1)), listOf(3L, 4L, 5L).map { task(it).due_date })
        compose.onNodeWithText("Nothing left over").assertExists()
        press("Undo")
        assertEquals(listOf(day(-2), day(0), day(0)), listOf(3L, 4L, 5L).map { task(it).due_date })
        compose.onNodeWithContentDescription("Cut the last quilt squares: Tomorrow").performClick()
        compose.onNodeWithContentDescription("Call the plumber: someday").performClick()
        compose.waitForIdle()
        assertEquals(day(1), task(4).due_date)
        assertNull(task(3).due_date)

        press("Next")
        // 2 h + 4 h + 1 h 30 is more than the 6 h of a full day.
        compose.onNodeWithText("That's a lot for one day.", substring = true).assertExists()
        compose.onNodeWithText("Leek and potato soup", substring = true).assertExists()
        shoot("3-tomorrow")
        press("Close and write in the Journal")
        compose.onNodeWithText("Snow this morning.").assertExists()
        assertTrue(Evening.closed())
        compose.onAllNodesWithText("Today").onFirst().assertExists()
    }

    @Test @Config(qualifiers = "+night") fun dark() {
        show(ThemeMode.Planner)
        press("Start")
        press("Left over · 3")
        shoot("2-left-over-dark")
    }

    @Test fun offeredInTheEveningOnly() {
        Evening.now = { today.atTime(12, 0) }
        show()
        compose.onAllNodesWithText("Start").assertCountEquals(0)
    }

    @Test fun theDayTurnsAtFour() {
        val s = EveningState("19:00")
        assertFalse(Evening.late(s, today.atTime(18, 59)))
        assertTrue(Evening.late(s, today.atTime(19, 0)))
        // Half past midnight still belongs to the day before, half past four doesn't.
        assertTrue(Evening.late(s, today.atTime(0, 30)))
        assertEquals(today.minusDays(1), Evening.day(today.atTime(0, 30)))
        assertFalse(Evening.late(s, today.atTime(4, 30)))
        assertEquals(today, Evening.day(today.atTime(4, 30)))
        assertFalse(Evening.late(EveningState(""), today.atTime(23, 0)))
        assertTrue(Evening.closed(EveningState(closed_day = day(-1)), today.atTime(0, 30)))
        assertFalse(Evening.closed(EveningState(closed_day = day(-1)), today.atTime(20, 0)))
    }

    @Test fun theNote() {
        assertEquals("3 left over. Look back, then see what's next.", EveningNotice.content()!!.second)
        Evening.change(EveningChange(closed_day = day(0)))
        assertNull(EveningNotice.content())
    }

    @Test fun closingWaitsForAConnection() = runBlocking {
        Evening.change(EveningChange(closed_day = day(0)))
        assertNotNull(Evening.sync(Api({ "http://127.0.0.1:1" }, { "t" })))
        // A restart doesn't lose it.
        Evening.init(ApplicationProvider.getApplicationContext())
        assertTrue(Evening.closed())
        assertEquals(day(0), Evening.unsent.closed_day)
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"evening_from":"21:00","full_day_min":240,"closed_day":"${day(0)}"}"""))
            server.start()
            assertNull(Evening.sync(Api({ server.url("/").toString() }, { "t" })))
            val sent = server.takeRequest()
            assertEquals("PATCH /api/me/evening", "${sent.method} ${sent.path}")
            assertEquals("""{"closed_day":"${day(0)}"}""", sent.body.readUtf8())
        }
        assertTrue(Evening.unsent.isEmpty)
        assertEquals(EveningState("21:00", 240, day(0)), Evening.state.value)
    }
}

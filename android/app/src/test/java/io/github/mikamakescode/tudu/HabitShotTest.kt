package io.github.mikamakescode.tudu

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.Api
import io.github.mikamakescode.tudu.data.Family
import io.github.mikamakescode.tudu.data.Goals
import io.github.mikamakescode.tudu.data.Habit
import io.github.mikamakescode.tudu.data.HabitRate
import io.github.mikamakescode.tudu.data.Habits
import io.github.mikamakescode.tudu.data.Person
import io.github.mikamakescode.tudu.data.Reward
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.Trophy
import io.github.mikamakescode.tudu.data.json
import io.github.mikamakescode.tudu.ui.TuduTheme
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import java.time.LocalDate

/** Habits: pictures (saved to app/build/screenshots/habits), and ticking without a connection. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h1500dp-xhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class HabitShotTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.now()
    private fun days(vararg skip: Int) = (1..40).filter { it !in skip }.associate { today.minusDays(it.toLong()).toString() to if (it % 4 == 0) "floor" else "target" }

    private val family = Family(
        people = listOf(Person(1, "Me", is_me = true, stars = 3), Person(2, "Anna", "🦊", stars = 26), Person(3, "Bea", "🐱", stars = 8)),
        habits = listOf(
            Habit(1, 1, "Go for a run", "🏃", "30 minutes", "Around the block", per_week = 3, started_on = "2026-01-01", rate = HabitRate(9, 13)),
            Habit(2, 2, "Read", "📚", "15 minutes", "One page", started_on = "2026-01-01", rate = HabitRate(25, 30), recent = days(2, 9, 10, 17)),
            Habit(3, 3, "Feed the cats", "🐈", started_on = "2026-01-01", rate = HabitRate(27, 30), recent = days(5, 6) + (today.toString() to "target")),
        ),
        rewards = listOf(Reward(1, 2, "Choose the Friday film", "🎬", 20, "Bookworm"), Reward(2, 3, "Bake a cake", "🍰", 25, "Cat Keeper")),
        trophies = listOf(Trophy(2, 3, "Cat Keeper", "🍰", "Bake a cake", "2026-11-20"), Trophy(1, 2, "Bookworm", "🎬", "Choose the Friday film", "2026-10-02")),
    )

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Habits.clear()
        Tudu.prefs.server = "http://127.0.0.1:1"
        Tudu.prefs.token = "screenshot"
        Tudu.store.seed(Snapshot(tasks = listOf(Task(1, "Buy cat food", due_date = today.toString())), lastSync = System.currentTimeMillis()))
        Goals.set(emptyList())
        Habits.set(family)
    }

    private fun show(tab: Tab, mode: ThemeMode = ThemeMode.Planner, habits: Long? = null) {
        Tudu.prefs.setTheme(mode)
        compose.setContent { TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0, habits = habits) } }
        compose.waitForIdle()
    }

    private fun shoot(name: String) = compose.onRoot().captureRoboImage("build/screenshots/habits/$name.png")

    private fun step() = repeat(20) {
        compose.mainClock.advanceTimeBy(50)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
    }

    @Test fun page() { show(Tab.Goals, habits = 2); shoot("habits") }
    @Test @Config(qualifiers = "+night") fun pageDark() { show(Tab.Goals, ThemeMode.Planner, habits = 0); shoot("habits-dark") }
    @Test fun shelf() { show(Tab.Goals); shoot("goals-shelf") }

    @Test fun tickInToday() {
        // Nothing is sent, so Android's background work isn't needed here.
        Tudu.prefs.token = ""
        show(Tab.Today)
        compose.onNodeWithContentDescription("Read, bad day: One page").performClick()
        compose.waitForIdle()
        shoot("today")
        val read = Habits.family.value.habits.first { it.id == 2L }
        assertEquals("floor", read.level(today))
        assertEquals("26 of 30 days", read.rateText)
        assertEquals(27, Habits.family.value.people[1].stars)
        // From Today to the habit itself.
        compose.onNodeWithText("Read").performClick()
        compose.onNodeWithText("Take a break").assertExists()
    }

    @Test fun newHabit() {
        show(Tab.Goals, habits = 0)
        // A dialog with text fields never comes to rest here, so its clock is moved by hand, and only its picture is taken.
        compose.mainClock.autoAdvance = false
        compose.onAllNodes(hasText("+ Habit"))[0].performClick()
        step()
        captureScreenRoboImage("build/screenshots/habits/new-habit.png")
    }

    @Test fun belongsOnDays() {
        val monday = LocalDate.of(2026, 12, 21)
        val h = Habit(9, 1, "Piano", days = "02", started_on = "2026-12-01")
        assertTrue(h.isOn(monday))
        assertFalse(h.isOn(monday.plusDays(1)))
        assertFalse(h.isOn(LocalDate.of(2026, 11, 30)))
        assertFalse(h.copy(paused = true).isOn(monday))
        // Twice a week: gone from the page after two days, still on the days themselves.
        val w = h.copy(per_week = 2, recent = mapOf("2026-12-21" to "target", "2026-12-22" to "floor"))
        assertTrue(w.isOn(monday))
        assertFalse(w.isOn(monday.plusDays(3)))
        assertTrue(w.isOn(monday.plusDays(7)))
        assertEquals("Mon, Wed", h.whenText)
    }

    @Test fun ticksWaitForAConnection() = runBlocking {
        val offline = Api({ "http://127.0.0.1:1" }, { "t" })
        Habits.tick(2, today, "target")
        Habits.tick(2, today.minusDays(2), "floor")
        assertNotNull(Habits.flush(offline))
        assertEquals(2, Habits.unsent.value.size)
        // An answer from before the ticks doesn't take them away.
        Habits.set(family)
        assertEquals("target", Habits.family.value.habits.first { it.id == 2L }.level(today))
        // They are still there after a restart.
        Habits.init(ApplicationProvider.getApplicationContext())
        assertEquals(2, Habits.unsent.value.size)

        MockWebServer().use { server ->
            val answer = json.encodeToString(Family.serializer(), family.ticked(2, today.toString(), "target", today))
            server.enqueue(MockResponse().setBody(answer))
            // The second one is refused for good: it isn't tried for ever.
            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"detail":"Habit not found"}"""))
            server.start()
            assertNull(Habits.flush(Api({ server.url("/").toString() }, { "t" })))
            val put = server.takeRequest()
            assertEquals("PUT /api/habits/2/days/$today", "${put.method} ${put.path}")
            assertEquals("""{"level":"target"}""", put.body.readUtf8())
        }
        assertTrue(Habits.unsent.value.isEmpty())
    }
}

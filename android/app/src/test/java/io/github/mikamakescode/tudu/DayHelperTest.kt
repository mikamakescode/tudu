package io.github.mikamakescode.tudu

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.Cleaning
import io.github.mikamakescode.tudu.data.Evening
import io.github.mikamakescode.tudu.data.Habits
import io.github.mikamakescode.tudu.data.Kitchen
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.busyOn
import io.github.mikamakescode.tudu.ui.DayHelper
import io.github.mikamakescode.tudu.ui.TuduTheme
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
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
import java.time.LocalDate
import java.time.LocalDateTime

/** The helper in Today: what it asks the server, and doing and undoing what it suggests. Pictures go to app/build/screenshots/day-helper. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h1100dp-xhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class DayHelperTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.now()
    private fun day(n: Int) = today.plusDays(n.toLong()).toString()
    private val server = MockWebServer()
    @Volatile private var answer = ""
    @Volatile private var asked = ""

    @Before fun seed() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path != "/api/day-helper" -> MockResponse().setResponseCode(404)
                request.method == "GET" -> MockResponse().setBody("""{"ready": true}""")
                else -> { asked = request.body.readUtf8(); MockResponse().setBody(answer) }
            }
        }
        server.start()
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = server.url("").toString().trimEnd('/')
        Tudu.prefs.token = ""
        Evening.clear()
        Evening.now = { today.atTime(14, 10) }
        Habits.clear(); Cleaning.clear(); Kitchen.clear()
        DayHelper.reset()
        Tudu.store.seed(Snapshot(tasks = listOf(
            Task(1, "Write the report", due_date = day(0), due_time = "14:30", duration_min = 60, priority = 3, remind_at = "${day(0)}T12:00:00Z"),
            Task(2, "Return library books", due_date = day(-1), duration_min = 20),
            Task(3, "Fix the bike", due_date = day(0), duration_min = 45),
        ), lastSync = System.currentTimeMillis()))
    }

    @After fun stop() {
        DayHelper.reset()
        Evening.now = { LocalDateTime.now() }
        server.shutdown()
    }

    private fun shoot(name: String) = compose.onRoot().captureRoboImage("build/screenshots/day-helper/$name.png")
    private fun press(text: String) { compose.onNodeWithText(text).performClick(); compose.waitForIdle() }
    private fun waitFor(text: String) = compose.waitUntil(10_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
    /** Looking at the data doesn't let the app's main thread work on, as looking at the screen does, so an answer from the server would never arrive. */
    private fun waitUntilData(ready: () -> Boolean) = compose.waitUntil(10_000) { shadowOf(Looper.getMainLooper()).idle(); ready() }
    private fun task(id: Long) = Tudu.store.data.value.tasks.first { it.id == id }
    private fun spot(d: Int, time: String?, minutes: Int?) = """{"day": "${day(d)}", "time": ${time?.let { "\"$it\"" }}, "minutes": $minutes}"""

    private fun show(mode: ThemeMode = ThemeMode.Auto) {
        Tudu.prefs.setTheme(mode)
        compose.setContent { TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0) } }
        compose.waitForIdle()
        shoot("closed")
        compose.onNodeWithText("Help me with today", substring = true).performClick()
        waitFor("Send")
    }

    @Test fun runningLate() {
        answer = """{"say": "Everything with a time moves along.", "proposals": [
            {"op": "change", "id": 1, "title": "Write the report", "was": ${spot(0, "14:30", 60)}, "to": ${spot(0, "15:00", 60)}, "remind_at": "${day(0)}T12:30:00Z", "note": "At the same time as Dentist"},
            {"op": "change", "id": 2, "title": "Return library books", "was": ${spot(-1, null, 20)}, "to": ${spot(1, null, 20)}},
            {"op": "change", "id": 3, "title": "Fix the bike", "was": ${spot(0, null, 45)}, "to": ${spot(1, null, 45)}}]}"""
        show()
        press("Running late")
        press("30 min")
        waitFor("Do these 3")
        assertTrue(asked, "\"quick\":\"later\"" in asked && "\"minutes\":30" in asked && "\"now\":\"14:10\"" in asked)
        shoot("late")
        // Untick the last one.
        DayHelper.left = setOf(2)
        compose.waitForIdle()
        press("Do these 2")
        assertEquals("15:00" to "${day(0)}T12:30:00Z", task(1).let { it.due_time to it.remind_at })
        assertEquals(day(1), task(2).due_date)
        assertEquals(day(0), task(3).due_date)
        waitFor("2 changes made")
        press("Undo")
        waitUntilData { task(1).due_time == "14:30" }
        assertEquals("${day(0)}T12:00:00Z", task(1).remind_at)
        assertEquals(day(-1), task(2).due_date)
    }

    @Test @Config(qualifiers = "+night") fun inYourOwnWords() {
        answer = """{"say": "The bank is on tomorrow. Well done with the bike!", "proposals": [
            {"op": "done", "id": 3, "title": "Fix the bike", "was": ${spot(0, null, 45)}},
            {"op": "add", "title": "Buy milk", "to": ${spot(0, null, null)}},
            {"op": "add", "title": "Call the bank", "to": ${spot(1, "10:00", 15)}, "remind_before": 10, "priority": 2}]}"""
        show()
        compose.onNode(hasSetTextAction() and hasText("Milk, bank tomorrow at 10…")).performTextInput("Bike is fixed. Milk, bank tomorrow at 10")
        press("Send")
        waitFor("Do these 3")
        assertTrue(asked, "Bike is fixed" in asked && "\"quick\"" !in asked)
        shoot("words-dark")
        press("Do these 3")
        assertTrue(task(3).done)
        val bank = Tudu.store.data.value.tasks.first { it.title == "Call the bank" }
        assertEquals(listOf(day(1), "10:00", 15, 2), listOf(bank.due_date, bank.due_time, bank.duration_min, bank.priority))
        assertEquals(today.plusDays(1).atTime(9, 50).atZone(java.time.ZoneId.systemDefault()).toInstant(), java.time.Instant.parse(bank.remind_at))
        waitFor("3 changes made")
        press("Undo")
        waitUntilData { !task(3).done }
        assertNull(Tudu.store.data.value.tasks.find { it.title == "Buy milk" || it.title == "Call the bank" })
    }

    @Test fun appointmentsAreCutAtMidnight() {
        fun at(d: Int, h: Int) = today.plusDays(d.toLong()).atTime(h, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toString()
        val e = CalEvent("a", "a", title = "Party", start = at(0, 20), end = at(1, 2), travel_before = 30, travel_after = 15)
        assertEquals("19:30" to "24:00", e.busyOn(today).let { it.start to it.end })
        assertEquals("00:00" to "02:15", e.busyOn(today.plusDays(1)).let { it.start to it.end })
        assertEquals("", CalEvent("b", "b", start = day(0), end = day(1), all_day = true).busyOn(today).start)
    }
}

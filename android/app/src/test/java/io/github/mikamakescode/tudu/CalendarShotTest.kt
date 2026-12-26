package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.CalendarInfo
import io.github.mikamakescode.tudu.data.CalendarState
import io.github.mikamakescode.tudu.data.CalendarStatus
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.EventAlarm
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.json
import io.github.mikamakescode.tudu.ui.EventEdit
import io.github.mikamakescode.tudu.ui.EventEditor
import io.github.mikamakescode.tudu.ui.TuduTheme
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalTime
import java.util.concurrent.CopyOnWriteArrayList

/** The day by the hour and the appointment form: pictures (app/build/screenshots/calendar), and what is sent. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class CalendarShotTest {
    @get:Rule val compose = createComposeRule()

    /** Tomorrow, so the picture doesn't depend on the time it is taken. */
    private val day = Dates.today().plusDays(1)
    private fun event(id: String, title: String, from: String, to: String) = CalEvent(
        id, "/$id.ics", uid = id, title = title, calendar = "Personal", calendar_url = "p", color = "#c0504d",
        start = CalEvent.withOffset(day, LocalTime.parse(from)), end = CalEvent.withOffset(day, LocalTime.parse(to)),
    )
    private val dentist = event("dentist", "Dentist", "09:00", "09:45").copy(
        location = "Main Street 4", icon = "🦷", event_color = "#2e8b57", color_name = "seagreen", travel_before = 30, travel_after = 20,
        categories = listOf("Health"), tz = "W. Europe Standard Time", alarms = listOf(EventAlarm("leave", 10), EventAlarm("remind", 1440)), uid = "dentist",
    )
    private val events = listOf(
        dentist,
        event("lunch", "Lunch with Bo", "12:00", "13:30").copy(location = "Café Noir"),
        event("call", "Call the bank", "12:30", "12:45").copy(event_color = "#4682b4"),
        event("yoga", "Yoga", "17:00", "18:00").copy(recurring = true, occurrence = "o", rrule = "FREQ=WEEKLY;BYDAY=${day.dayOfWeek.name.take(2)}", status = "tentative"),
        CalEvent("bday", "/b.ics", title = "Mum's birthday", icon = "🎂", calendar_url = "p", color = "#7a6bb0", start = "$day", end = "${day.plusDays(1)}", all_day = true),
    )
    private val state = CalendarState(
        CalendarStatus(configured = true, calendars = listOf(CalendarInfo("Personal", "p", "#c0504d"))), checked = true, events = events,
        from = day.minusDays(60), to = day.plusDays(60),
    )
    private val server = MockWebServer()
    private val sent = CopyOnWriteArrayList<Pair<String, JsonObject>>()

    @Before fun seed() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method != "GET") sent += request.path!! to json.parseToJsonElement(request.body.readUtf8()).jsonObject
                return MockResponse().setResponseCode(if (request.method == "GET") 503 else 204)
            }
        }
        server.start()
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = server.url("/").toString()
        Tudu.prefs.token = "t"
        Tudu.prefs.calendarView = "month"
        Tudu.store.seed(
            Snapshot(
                tasks = listOf(
                    Task(id = 1, title = "Water the plants", due_date = "$day", due_time = "15:00", duration_min = 30),
                    Task(id = 2, title = "Buy a card", due_date = "$day"),
                ),
                lastSync = System.currentTimeMillis(),
            ),
        )
        Tudu.calendar.seed(state)
    }

    @After fun stop() {
        server.shutdown()
        Tudu.prefs.calendarView = "month"
    }

    private fun shoot(name: String) = captureScreenRoboImage("build/screenshots/calendar/$name.png")
    private fun tab(theme: ThemeMode = ThemeMode.Light, low: Boolean = false) {
        compose.setContent { TuduTheme(theme, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Calendar, 0) } }
        compose.onNodeWithText("Day").performClick()
        // On its side the buttons have scrolled away with the hours.
        if (low) compose.onNodeWithContentDescription("Next day").performScrollTo()
        compose.onNodeWithContentDescription("Next day").performClick()
        compose.waitForIdle()
    }
    private fun editor(edit: EventEdit) =
        compose.setContent { TuduTheme(ThemeMode.Light, Tudu.prefs.highlighter.value) { EventEditor(edit, state, onAddTask = { _, _, _, _ -> }) {} } }
    private fun tap(text: String) = compose.onAllNodesWithText(text).onFirst().performScrollTo().performClick()
    private fun waitSent(): Pair<String, JsonObject> {
        compose.waitUntil(10_000) { sent.isNotEmpty() }
        return sent[0]
    }
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    @Test fun dayByTheHour() {
        tab()
        compose.onNodeWithTag("block-dentist").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Mum's birthday").assertIsDisplayed()
        shoot("day")
        // The view is remembered for next time.
        assertEquals("day", Tudu.prefs.calendarView)
    }

    @Test fun dayInTheDark() {
        tab(ThemeMode.Dark)
        compose.onNodeWithTag("block-lunch").performScrollTo()
        shoot("day-dark")
    }

    @Test @Config(qualifiers = "w800dp-h360dp-xhdpi") fun dayOnItsSide() {
        tab(low = true)
        compose.onNodeWithTag("block-lunch").assertExists()
        // The hours scroll together with the buttons above them.
        compose.onNodeWithContentDescription("Hours of ${Dates.dayName(day)}").performTouchInput { swipe(Offset(centerX, 100f), Offset(centerX, -300f)) }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Next day").assertIsNotDisplayed()
        compose.waitForIdle()
        shoot("day-landscape")
    }

    @Test fun swipeToTheNextDay() {
        tab()
        compose.onNodeWithContentDescription("Hours of ${Dates.dayName(day)}").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        shoot("day-swiped")
        compose.onNodeWithText(Dates.dayName(day.plusDays(1))).assertIsDisplayed()
    }

    @Test fun holdAndDragMovesIt() {
        tab()
        val block = compose.onNodeWithTag("block-lunch")
        block.performScrollTo()
        block.performTouchInput {
            down(Offset(centerX, 20f))
            advanceEventTime(700)
            // An hour is 56 dp, and there are 2 pixels to a dp.
            repeat(8) { moveBy(Offset(0f, 14f)) }
        }
        compose.waitForIdle()
        shoot("day-dragging")
        block.performTouchInput { up() }
        val (path, body) = waitSent()
        assertEquals("/api/calendar/events/update", path)
        assertEquals(CalEvent.withOffset(day, LocalTime.of(13, 0)), body.text("start"))
        assertEquals(CalEvent.withOffset(day, LocalTime.of(14, 30)), body.text("end"))
        // Only the times: everything else is left out, so it stays as it is.
        assertTrue(listOf("rrule", "alarms", "color", "attendees").none { it in body })
    }

    @Test fun dragTheBottomEdgeMakesItLonger() {
        tab()
        val block = compose.onNodeWithTag("block-lunch")
        block.performScrollTo()
        block.performTouchInput {
            down(Offset(centerX, height - 10f))
            advanceEventTime(700)
            repeat(4) { moveBy(Offset(0f, 14f)) }
            up()
        }
        val body = waitSent().second
        assertEquals(CalEvent.withOffset(day, LocalTime.of(12, 0)), body.text("start"))
        assertEquals(CalEvent.withOffset(day, LocalTime.of(14, 0)), body.text("end"))
    }

    @Test fun repeatingWithReminderColourAndTag() {
        editor(EventEdit.New(day, time = LocalTime.of(18, 0)))
        compose.onAllNodesWithText("New appointment").onFirst().assertIsDisplayed()
        compose.onAllNodes(hasSetTextAction()).onFirst().performTextInput("Choir")
        tap("Doesn't repeat")
        tap("Weekly")
        compose.onNodeWithContentDescription("More: Repeat every").performScrollTo().performClick()
        tap("15 min before, as in Settings")
        tap("1 hour before")
        tap("1 day before")
        shoot("editor-repeat")
        tap("The calendar's colour, no tags")
        compose.onNodeWithContentDescription("teal").performScrollTo().performClick()
        compose.onNodeWithText("Health").performScrollTo().performClick()
        compose.onNodeWithText("Private").performScrollTo()
        shoot("editor-look")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        val (path, body) = waitSent()
        assertEquals("/api/calendar/events", path)
        assertEquals("FREQ=WEEKLY;INTERVAL=2;BYDAY=${day.dayOfWeek.name.take(2)}", body.text("rrule"))
        assertEquals("""[{"kind":"remind","minutes":1440,"note":""},{"kind":"remind","minutes":60,"note":""}]""", body.getValue("alarms").toString())
        assertEquals("teal", body.text("color"))
        assertEquals("""["Health"]""", body.getValue("categories").toString())
        assertEquals(CalEvent.withOffset(day, LocalTime.of(18, 0)), body.text("start"))
    }

    @Test fun keepsWhatItHad() {
        editor(EventEdit.Existing(dentist))
        compose.waitForIdle()
        shoot("editor-existing")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        val body = waitSent().second
        assertEquals("seagreen", body.text("color"))
        assertEquals(java.time.ZoneId.systemDefault().id, body.text("timezone"))
        assertEquals("30", body.text("travel_before"))
        assertEquals("🦷", body.text("icon"))
        assertEquals("""[{"kind":"leave","minutes":10,"note":""},{"kind":"remind","minutes":1440,"note":""}]""", body.getValue("alarms").toString())
    }

    @Test fun newPatternIsForMoreThanOne() {
        editor(EventEdit.Existing(events[3]))
        tap("Every week on ${Dates.dayName(day)}")
        tap("Daily")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(sent.isEmpty())
        tap("All of them")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals("FREQ=DAILY", waitSent().second.text("rrule"))
    }

    @Test fun untouchedPatternIsNotSent() {
        editor(EventEdit.Existing(events[3]))
        tap("All of them")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        assertFalse("rrule" in waitSent().second)
    }
}

package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.CalendarInfo
import io.github.mikamakescode.tudu.data.CalendarState
import io.github.mikamakescode.tudu.data.CalendarStatus
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.json
import io.github.mikamakescode.tudu.ui.EventEdit
import io.github.mikamakescode.tudu.ui.EventEditor
import io.github.mikamakescode.tudu.ui.TuduTheme
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/** Changing a repeating appointment: only this one, this and the following, or all of them. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class RepeatEditTest {
    @get:Rule val compose = createComposeRule()

    private val start = CalEvent.withOffset(Dates.today(), LocalTime.of(18, 0))
    private val yoga = CalEvent(
        id = "y", href = "/y.ics", title = "Yoga", start = start, end = CalEvent.withOffset(Dates.today(), LocalTime.of(19, 0)),
        calendar = "Personal", calendar_url = "p", recurring = true, occurrence = start,
    )

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.token = "t"
        Tudu.calendar.seed(
            CalendarState(CalendarStatus(configured = true, calendars = listOf(CalendarInfo("Personal", "p", "#0082c9"))), checked = true),
        )
    }

    /** Pick which repeats, tap the button, and see what the server is asked: (path, only_this, following). */
    private fun tap(choice: String, button: String, picture: String? = null): Triple<String?, Boolean, Boolean> = MockWebServer().use { server ->
        server.enqueue(MockResponse().setResponseCode(204))
        server.start()
        Tudu.prefs.server = server.url("/").toString()
        compose.setContent {
            TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) {
                EventEditor(EventEdit.Existing(yoga), Tudu.calendar.state.value, onAddTask = { _, _, _, _ -> }) {}
            }
        }
        compose.onNodeWithText(choice).performScrollTo().performClick()
        compose.waitForIdle()
        if (picture != null) captureScreenRoboImage("build/screenshots/$picture.png")
        compose.onNodeWithText(button).performScrollTo().performClick()
        compose.waitForIdle()
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        val body = json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(start, body.getValue("occurrence").jsonPrimitive.content)
        Triple(request.path, body.getValue("only_this").jsonPrimitive.boolean, body.getValue("following").jsonPrimitive.boolean)
    }

    @Test fun onlyThis() = assertEquals(Triple("/api/calendar/events/update", true, false), tap("Only this one", "Save"))
    @Test fun thisAndFollowing() = assertEquals(Triple("/api/calendar/events/update", false, true), tap("This and the following", "Save", "event-repeats"))
    @Test fun all() = assertEquals(Triple("/api/calendar/events/update", false, false), tap("All of them", "Save"))
    @Test fun deleteThisAndFollowing() = assertEquals(Triple("/api/calendar/events/delete", false, true), tap("This and the following", "Delete"))
}

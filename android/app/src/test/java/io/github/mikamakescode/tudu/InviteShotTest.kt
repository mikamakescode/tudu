package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
import io.github.mikamakescode.tudu.data.ChatPerson
import io.github.mikamakescode.tudu.data.Guest
import io.github.mikamakescode.tudu.data.Invited
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.reminders.InviteNotice
import io.github.mikamakescode.tudu.ui.EventEdit
import io.github.mikamakescode.tudu.ui.EventEditor
import io.github.mikamakescode.tudu.ui.TuduTheme
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList

/** Sharing calendars and inviting people here: pictures (app/build/screenshots/invite), and what is sent. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h1100dp-xhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class InviteShotTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.now()
    private val personal = CalendarInfo("Personal", "http://c/personal/", "#c0504d")
    private val family = CalendarInfo("Family", "http://c/family/", "#5b8c5a")
    private val people = listOf(ChatPerson(2, "freja"), ChatPerson(3, "oscar"))
    private val zoo = CalEvent(
        "z", "http://c/family/zoo.ics", title = "Trip to the zoo", start = "${today}T10:00:00", end = "${today}T14:00:00",
        calendar = "Family", calendar_url = family.url, color = family.color, shared_with = listOf(Invited(2, "freja", "yes")),
    )
    private val invitation = zoo.copy(
        calendar = "Invitations", calendar_url = "tudu:invitations", color = "#7a6bb0", source = "shared", owner = "m",
        writable = false, shared_with = emptyList(), share_id = 7, my_answer = "waiting",
    )
    private val mine = CalendarState(CalendarStatus(true, true, calendars = listOf(personal, family)), true, listOf(zoo), people = people, from = today.minusDays(60), to = today.plusDays(60))
    private val theirs = CalendarState(
        CalendarStatus(true, false, calendars = listOf(CalendarInfo("Invitations", "tudu:invitations", "#7a6bb0", false, "events"))),
        true, listOf(invitation), listOf(invitation), from = today.minusDays(60), to = today.plusDays(60),
    )

    private val server = MockWebServer()
    private val sent = CopyOnWriteArrayList<String>()
    /** What the server says when the app asks again: nothing is left, unless a test says otherwise. */
    @Volatile private var status = """{"configured":false,"own":false,"email":"","calendars":[],"error":""}"""

    @Before fun seed() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!.removePrefix("/api")
                if (request.method != "GET") sent += "${request.method} $path ${request.body.readUtf8()}".trim()
                return when {
                    path == "/calendar/shares" -> MockResponse().setBody("""[{"id":1,"calendar_url":"${family.url}","calendar_name":"Family","with_user_id":2,"with_username":"freja","can_edit":true}]""")
                    path == "/calendar" -> MockResponse().setBody(status)
                    path == "/calendar/people" -> MockResponse().setBody("""[{"id":2,"username":"freja"},{"id":3,"username":"oscar"}]""")
                    request.method == "GET" -> MockResponse().setBody("[]")
                    else -> MockResponse().setResponseCode(204)
                }
            }
        }
        server.start()
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = server.url("/").toString()
        Tudu.prefs.token = ""
        Tudu.store.seed(Snapshot(lastSync = System.currentTimeMillis()))
    }

    @After fun stop() = server.shutdown()

    private fun shoot(name: String) = captureScreenRoboImage("build/screenshots/invite/$name.png")
    private fun tab() = compose.setContent { TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Calendar, 0) } }
    private fun editor(e: CalEvent, s: CalendarState) =
        compose.setContent { TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) { EventEditor(EventEdit.Existing(e), s, onAddTask = { _, _, _, _ -> }) {} } }
    private fun waitSent(n: Int) = compose.waitUntil(10_000) { compose.waitForIdle(); sent.size >= n }

    @Test fun shareCalendar() {
        // The app may ask for the calendars again while the dialog is open.
        status = Json.encodeToString(CalendarStatus.serializer(), mine.status)
        Tudu.calendar.seed(mine)
        tab()
        compose.onNodeWithContentDescription("Share your calendars").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("oscar").fetchSemanticsNodes().size == 2 }
        shoot("share-calendars")
        compose.onAllNodesWithText("oscar")[1].performClick()
        waitSent(1)
        assertEquals("""PUT /calendar/shares {"calendar_url":"${family.url}","user_ids":[2,3],"editor_ids":[2]}""", sent[0])
        // A tap does nothing until the answer to the last one is in.
        compose.waitUntil(10_000) { compose.onNodeWithText("freja can add and change").performClick(); compose.waitForIdle(); sent.size >= 2 }
        assertEquals("""PUT /calendar/shares {"calendar_url":"${family.url}","user_ids":[2],"editor_ids":[]}""", sent[1])
    }

    @Test fun invite() {
        Tudu.calendar.seed(mine)
        editor(zoo, mine)
        compose.onNodeWithText("freja · going").assertExists()
        compose.onNodeWithText("oscar").performScrollTo().performClick()
        compose.waitForIdle()
        shoot("invite")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        waitSent(1)
        compose.waitForIdle()
        // Only the people changed, so the appointment itself isn't written again.
        assertEquals(listOf("""PUT /calendar/event-shares {"href":"${zoo.href}","user_ids":[2,3]}"""), sent.toList())
    }

    /** Someone else's calendar that this person may change: everything but who is invited. */
    @Test fun changeSomeoneElses() {
        val hers = family.copy(source = "shared", owner = "m")
        val s = mine.copy(status = mine.status.copy(calendars = listOf(personal, hers)))
        val e = zoo.copy(source = "shared", owner = "m", shared_with = emptyList())
        Tudu.calendar.seed(s)
        editor(e, s)
        compose.onNodeWithText("Shared by m.").assertIsDisplayed()
        compose.onNodeWithText("Guests in Tudu").assertDoesNotExist()
        compose.onNodeWithText("Guests").assertDoesNotExist()
        compose.onNodeWithText("Reminders").assertDoesNotExist()
        shoot("change-shared")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        waitSent(1)
        assertTrue(sent[0], sent[0].startsWith("POST /calendar/events/update") && "attendees" !in sent[0])
    }

    @Test fun answerInTheCalendar() {
        Tudu.calendar.seed(theirs)
        tab()
        compose.waitForIdle()
        compose.onNodeWithText("You are invited").assertIsDisplayed()
        shoot("invited")
        compose.onNodeWithText("Going").performClick()
        waitSent(1)
        assertEquals("""PUT /calendar/event-shares/7/answer {"answer":"yes"}""", sent[0])
        compose.waitUntil(10_000) { Tudu.calendar.state.value.invitations.isEmpty() }
    }

    @Test fun takeItOff() {
        Tudu.calendar.seed(theirs)
        editor(invitation, theirs)
        compose.waitForIdle()
        shoot("invitation")
        compose.onNodeWithText("Take it off my calendar").performClick()
        waitSent(1)
        assertEquals("DELETE /calendar/event-shares/7", sent[0])
        compose.waitUntil(10_000) { Tudu.calendar.state.value.events.isEmpty() }
    }

    @Test fun tellsOnce() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        context.getSharedPreferences("invitations", 0).edit().clear().commit()
        assertTrue(InviteNotice.fresh(context, mine).isEmpty()) // answered before this version
        val both = mine.copy(events = listOf(zoo.copy(shared_with = zoo.shared_with + Invited(3, "oscar", "no"))), invitations = listOf(invitation))
        assertEquals(listOf("in7", "oscar is not going"), InviteNotice.fresh(context, both).map { if (it.key == "in7") it.key else it.text })
        assertTrue(InviteNotice.fresh(context, both).isEmpty())
        // A guest by email who answers; not someone else's guests.
        val dinner = zoo.copy(href = "d", title = "Dinner", shared_with = emptyList(), organizer = "m@example.com", attendees = listOf(Guest("bo@example.com", answer = "yes"), Guest("kim@example.com")))
        val mail = both.copy(status = both.status.copy(email = "M@example.com"), events = listOf(dinner, dinner.copy(href = "o", organizer = "lee@example.com")))
        assertEquals(listOf("bo@example.com is going"), InviteNotice.fresh(context, mail).map { it.text })
    }
}

package io.github.mikamakescode.tudu

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.Api
import io.github.mikamakescode.tudu.data.ChatPerson
import io.github.mikamakescode.tudu.data.Chore
import io.github.mikamakescode.tudu.data.Cleaning
import io.github.mikamakescode.tudu.data.CleaningPlan
import io.github.mikamakescode.tudu.data.Family
import io.github.mikamakescode.tudu.data.Goals
import io.github.mikamakescode.tudu.data.Habits
import io.github.mikamakescode.tudu.data.Room
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.everyText
import io.github.mikamakescode.tudu.data.json
import io.github.mikamakescode.tudu.data.sharedWith
import io.github.mikamakescode.tudu.ui.TuduTheme
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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

/** Cleaning: pictures (saved to app/build/screenshots/cleaning), and ticking without a connection. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h1300dp-xhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class CleaningShotTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.now()
    private fun day(n: Int) = today.plusDays(n.toLong()).toString()
    private fun chore(id: Long, room: Long, title: String, every: Int, last: Int, stars: Int = 1) = Chore(id, room, title, every, stars, day(every - last), done = listOf(day(-last)))

    private val plan = CleaningPlan(
        listOf(
            Room(1, "Bathroom", "🛁", "bathroom", listOf(chore(1, 1, "Clean the toilet", 7, 10, stars = 2), chore(2, 1, "Clean the sink and mirror", 7, 7), chore(3, 1, "Scrub the shower or bath", 14, 4))),
            Room(2, "Living room", "🛋️", "living", listOf(chore(4, 2, "Vacuum", 7, 2), chore(5, 2, "Clean the windows", 90, 20))),
            Room(3, "Cats", "🐈", "cats", listOf(chore(6, 3, "Scoop the litter box", 1, 0), chore(7, 3, "Change all the litter and wash the box", 14, 14))),
        ),
        stars = 16,
    )

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Habits.clear()
        Cleaning.clear()
        Tudu.prefs.server = "http://127.0.0.1:1"
        // Nothing is sent, so Android's background work isn't needed here.
        Tudu.prefs.token = ""
        Tudu.store.seed(Snapshot(tasks = listOf(Task(1, "Buy cat food", due_date = today.toString())), lastSync = System.currentTimeMillis()))
        Goals.set(emptyList())
        Habits.set(Family())
        Cleaning.set(plan)
    }

    private fun show(tab: Tab, mode: ThemeMode = ThemeMode.Auto) {
        Tudu.prefs.setTheme(mode)
        compose.setContent { TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0) } }
        compose.waitForIdle()
    }

    private fun shoot(name: String) = compose.onRoot().captureRoboImage("build/screenshots/cleaning/$name.png")

    /** A dialog with text fields never comes to rest here, so its clock is moved by hand, and only its picture is taken. */
    private fun shootDialog(name: String) {
        repeat(20) {
            compose.mainClock.advanceTimeBy(50)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        }
        captureScreenRoboImage("build/screenshots/cleaning/$name.png")
    }

    @Test fun page() { show(Tab.Cleaning); shoot("cleaning") }
    @Test @Config(qualifiers = "+night") fun pageDark() { show(Tab.Cleaning, ThemeMode.Auto); shoot("cleaning-dark") }

    @Test fun tickInToday() {
        show(Tab.Today)
        compose.onNodeWithText("Cleaning · 1 of 4").assertExists()
        compose.onNodeWithContentDescription("Clean the toilet").performClick()
        compose.waitForIdle()
        shoot("today")
        compose.onNodeWithText("Cleaning · 2 of 4").assertExists()
        val now = Cleaning.plan.value
        assertEquals(18, now.stars)
        assertEquals(day(7), now.rooms[0].chores[0].due)
        // From Today to the tab.
        compose.onNodeWithText("Cleaning · 2 of 4").performClick()
        compose.onAllNodesWithText("+ Chore")[0].assertExists()
    }

    @Test fun aTimeJustOnce() {
        MockWebServer().use { server ->
            val sent = java.util.concurrent.LinkedBlockingQueue<String>()
            val timed = plan.copy(rooms = plan.rooms.map { r -> r.copy(chores = r.chores.map { if (it.id == 2L) it.copy(time = "14:30", minutes = 45) else it }) })
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.method != "GET") sent.add("${request.method} ${request.path} ${request.body.readUtf8()}")
                    return MockResponse().setBody(json.encodeToString(CleaningPlan.serializer(), timed))
                }
            }
            server.start()
            Tudu.prefs.server = server.url("/").toString()
            show(Tab.Today)
            compose.onNodeWithContentDescription("Clean the sink and mirror: time and how long it takes").performClick()
            compose.onNodeWithText("45 min").performClick()
            compose.waitForIdle()
            captureScreenRoboImage("build/screenshots/cleaning/time.png")
            compose.onNodeWithText("Save").performClick()
            assertEquals("""PATCH /api/cleaning/chores/2 {"time":null,"minutes":45}""", sent.poll(10, java.util.concurrent.TimeUnit.SECONDS))
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Save").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithText(" · 45 min").assertExists()
            shoot("today-timed")
            // The one with a time comes first, and its length counts until it's done.
            assertEquals(2L, timed.on(today)[0].second.id)
            assertEquals(45, timed.minutesOn(today))
            val done = timed.ticked(2, day(0), true)
            assertEquals(0, done.minutesOn(today))
            assertNull(done.rooms[0].chores[1].time)
        }
    }

    @Test fun moveFromAnywhere() {
        MockWebServer().use { server ->
            val sent = java.util.concurrent.LinkedBlockingQueue<String>()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.method != "GET") sent.add("${request.method} ${request.path} ${request.body.readUtf8()}")
                    return MockResponse().setBody(if (request.path!!.endsWith("ideas")) "[]" else json.encodeToString(CleaningPlan.serializer(), plan))
                }
            }
            server.start()
            Tudu.prefs.server = server.url("/").toString()
            // In the tab, one that isn't due for months.
            show(Tab.Cleaning)
            compose.onNodeWithContentDescription("Clean the windows: move to another day").performClick()
            compose.waitForIdle()
            captureScreenRoboImage("build/screenshots/cleaning/move.png")
            compose.onNodeWithText("Next week").performClick()
            val monday = io.github.mikamakescode.tudu.data.Dates.nextMonday(today)
            assertEquals("""PATCH /api/cleaning/chores/5 {"due":"$monday"}""", sent.poll(10, java.util.concurrent.TimeUnit.SECONDS))
        }
    }

    @Test fun moveFromADayToCome() {
        show(Tab.Today)
        repeat(5) { compose.onNodeWithContentDescription("Next day").performClick() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Vacuum: move to another day").performClick()
        compose.onNodeWithText("One day later").assertExists()
    }

    @Test fun doneEarlyFromADayToCome() {
        show(Tab.Today)
        repeat(5) { compose.onNodeWithContentDescription("Next day").performClick() }
        compose.waitForIdle()
        shoot("day-to-come")
        compose.onNodeWithContentDescription("Vacuum").performClick()
        compose.waitForIdle()
        val vacuum = Cleaning.plan.value.rooms[1].chores[0]
        assertEquals(day(0), vacuum.done[0])
        assertEquals(day(7), vacuum.due)
    }

    @Test fun changeChore() {
        show(Tab.Cleaning)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Clean the toilet").performClick()
        shootDialog("chore")
    }

    /** Your bathroom shared with Anna, and Bob's kitchen shared with you. */
    private val shared = CleaningPlan(
        listOf(
            plan.rooms[0].let { r -> r.copy(people = listOf(ChatPerson(2, "anna")), chores = r.chores.mapIndexed { i, c -> if (i == 2) c.copy(done_by = mapOf(c.done[0] to "anna")) else c }) },
            plan.rooms[1].let { r -> r.copy(chores = r.chores.mapIndexed { i, c -> if (i == 0) c.copy(people = listOf(ChatPerson(2, "anna"), ChatPerson(3, "bob"))) else c }) },
            Room(9, "Kitchen", "🍳", "kitchen", listOf(chore(20, 9, "Wipe the counters", 1, 0).copy(done_by = mapOf(day(0) to "bob")), chore(21, 9, "Take out the bins", 3, 3)), owner = "bob"),
        ),
        stars = 16,
    )

    @Test fun sharing() {
        MockWebServer().use { server ->
            val sent = java.util.concurrent.LinkedBlockingQueue<String>()
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path!!.substringBefore("?")
                    if (request.method != "GET") sent.add("${request.method} $path ${request.body.readUtf8()}")
                    return MockResponse().setBody(when {
                        path.endsWith("/me") && request.method == "GET" -> """{"id":1,"username":"m"}"""
                        path.endsWith("/chat/people") -> """[{"id":1,"username":"m"},{"id":2,"username":"anna"},{"id":3,"username":"bob"}]"""
                        path.endsWith("/ideas") -> "[]"
                        else -> json.encodeToString(CleaningPlan.serializer(), shared)
                    })
                }
            }
            server.start()
            Tudu.prefs.server = server.url("/").toString()
            Cleaning.set(shared)
            show(Tab.Cleaning)
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Share").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Shared with anna").assertExists()
            compose.onNodeWithText("bob shares this with you").assertExists()
            shoot("shared")
            compose.onAllNodesWithText("Share")[0].performClick()
            compose.waitForIdle()
            captureScreenRoboImage("build/screenshots/cleaning/share-room.png")
            compose.onNodeWithText("bob").performClick()
            compose.onNodeWithText("Save").performClick()
            assertEquals("""PUT /api/cleaning/rooms/1/people {"user_ids":[2,3]}""", sent.poll(10, java.util.concurrent.TimeUnit.SECONDS))
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Save").fetchSemanticsNodes().isEmpty() }
            compose.mainClock.autoAdvance = false
            compose.onNodeWithText("Vacuum").performClick()
            shootDialog("share-chore")
        }
    }

    @Test fun sharedInToday() {
        Cleaning.set(shared)
        show(Tab.Today)
        compose.onNodeWithText(" · done by bob").assertExists()
        // Bob's tick is his: tapping it does nothing.
        compose.onNodeWithContentDescription("Wipe the counters, done").performClick()
        compose.waitForIdle()
        assertTrue(Cleaning.unsent.value.isEmpty())
        shoot("today-shared")
    }

    @Test fun someoneElsesStars() {
        // The owner can untick what Anna did; the stars leave her jar, not mine.
        val now = shared.ticked(3, day(-4), false)
        assertEquals(16, now.stars)
        assertTrue(now.rooms[0].chores[2].done_by.isEmpty())
        assertEquals("done 4 days ago by anna", shared.rooms[0].chores[2].lastText(today))
        assertEquals("Shared with anna and bob", sharedWith(shared.rooms[1].chores[0].people))
    }

    @Test fun newRoom() {
        MockWebServer().use { server ->
            val ideas = """[{"kind":"kitchen","name":"Kitchen","icon":"🍳","chores":[{"title":"Wipe the counters and table","every_days":1},{"title":"Take out the bins","every_days":3},{"title":"Wash the floor","every_days":7},{"title":"Clear out the fridge","every_days":14},{"title":"Clean the oven","every_days":90}]},{"kind":"bathroom","name":"Bathroom","icon":"🛁","chores":[]},{"kind":"bedroom","name":"Bedroom","icon":"🛏️","chores":[]}]"""
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = MockResponse().setBody(if (request.path!!.endsWith("ideas")) ideas else """{"rooms":[],"stars":0}""")
            }
            server.start()
            Tudu.prefs.server = server.url("/").toString()
            show(Tab.Cleaning)
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Kitchen", substring = true).fetchSemanticsNodes().isNotEmpty() }
            shoot("start")
            compose.mainClock.autoAdvance = false
            compose.onNodeWithText("Kitchen", substring = true).performClick()
            shootDialog("new-room")
        }
    }

    @Test fun roomsAndDays() {
        val (bath, living, cats) = plan.rooms
        assertEquals("2 to do, up to 3 days late", bath.text(today))
        assertTrue(living.text(today).startsWith("Fresh, next "))
        assertEquals("1 to do today", cats.text(today))
        assertEquals(listOf("Every day", "Every 2 weeks", "Every 3 months", "Every year", "Every 10 days"), listOf(1, 14, 90, 365, 10).map(::everyText))
        val toilet = bath.chores[0]
        assertEquals("done 10 days ago", toilet.lastText(today))
        // Late: in today only. Coming up: on its day. Done: on the day it was done.
        assertTrue(toilet.isOn(today))
        assertFalse(toilet.isOn(today.plusDays(1)))
        assertFalse(toilet.isOn(today.minusDays(3)))
        assertTrue(toilet.isOn(today.minusDays(10)))
        assertTrue(living.chores[0].isOn(today.plusDays(5)))
        // Unticking gives the earlier day back.
        assertEquals(plan, plan.ticked(1, day(0), true).ticked(1, day(0), false))
    }

    @Test fun ticksWaitForAConnection() = runBlocking {
        Cleaning.tick(1, today, true)
        Cleaning.tick(2, today, true)
        assertNotNull(Cleaning.flush(Api({ "http://127.0.0.1:1" }, { "t" })))
        // An answer from before the ticks doesn't take them away, and neither does a restart.
        Cleaning.set(plan)
        Cleaning.init(ApplicationProvider.getApplicationContext())
        assertEquals(2, Cleaning.unsent.value.size)
        assertEquals(day(0), Cleaning.plan.value.rooms[0].chores[0].done[0])

        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(json.encodeToString(CleaningPlan.serializer(), plan.ticked(1, day(0), true))))
            // The second one is refused for good: it isn't tried for ever.
            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"detail":"Chore not found"}"""))
            server.start()
            assertNull(Cleaning.flush(Api({ server.url("/").toString() }, { "t" })))
            val put = server.takeRequest()
            assertEquals("PUT /api/cleaning/chores/1/days/$today", "${put.method} ${put.path}")
            assertEquals("""{"done":true}""", put.body.readUtf8())
        }
        assertTrue(Cleaning.unsent.value.isEmpty())
    }
}

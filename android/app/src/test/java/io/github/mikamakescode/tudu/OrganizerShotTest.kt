package io.github.mikamakescode.tudu

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.sizeRoom
import io.github.mikamakescode.tudu.data.spotsOf
import io.github.mikamakescode.tudu.data.resizeRoom
import io.github.mikamakescode.tudu.data.moveRoom
import io.github.mikamakescode.tudu.data.Spot
import io.github.mikamakescode.tudu.data.GoneCount
import io.github.mikamakescode.tudu.data.HomeState
import io.github.mikamakescode.tudu.data.Organizer
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.StorageIdea
import io.github.mikamakescode.tudu.data.StoragePlace
import io.github.mikamakescode.tudu.data.StoredThing
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.json
import io.github.mikamakescode.tudu.data.splitNames
import io.github.mikamakescode.tudu.ui.OVERHAUL
import io.github.mikamakescode.tudu.ui.TuduTheme
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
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
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** The Organizer: pictures (saved to app/build/screenshots/organizer), and what is sent to the server. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h1300dp-xhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class OrganizerShotTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.now()
    private val home = HomeState(
        places = listOf(
            StoragePlace(1, null, "Hallway", "🚪", tidied_on = today.toString()),
            StoragePlace(2, 1, "Closet", "🧥", "The top shelf is empty", 90, 200, 60, listOf("far"), planned_on = today.plusDays(2).toString()),
            StoragePlace(3, 2, "Blue box", "📦"),
            StoragePlace(4, null, "Attic", "🏠", traits = listOf("cold", "hot"), floor = "attic"),
            StoragePlace(5, null, "Kitchen", "🍳"),
            StoragePlace(6, 5, "Corner cupboard", "🗄️", planned_on = today.minusDays(1).toString()),
        ),
        things = listOf(
            StoredThing(1, 3, "Drill", "With the bits in the lid"), StoredThing(2, 2, "Winter scarves"), StoredThing(3, 2, "Old phone", leaving = "toss"),
            StoredThing(4, null, "Tent"), StoredThing(5, null, "Sleeping bags"), StoredThing(6, null, "Christmas lights"),
            StoredThing(7, 4, "Bread maker", leaving = "give"), StoredThing(8, 4, "Ski boots", lent_to = "Anna", lent_on = today.minusDays(20).toString()),
        ),
        ideas = listOf(
            StorageIdea(1, 2, "Shoe rack on the door", "Hang it on the inside, so the floor is free.", "Over-door rack, 55 cm wide", done = true),
            StorageIdea(2, 2, "Clear boxes on the top shelf", "Two boxes of 40 cm fit next to each other. Put a label on the front."),
        ),
        gone = GoneCount(today.year, 1, 6, 4),
        ai = true,
    )
    private val server = MockWebServer()
    private val sent = LinkedBlockingQueue<String>()
    private val answers = mapOf(
        "/organizer/starters" to """{"rooms":[{"name":"Hallway","icon":"🚪"},{"name":"Basement","icon":"🔦"}],"spots":[{"name":"Shelf","icon":"📚"},{"name":"Drawer","icon":"🗄️"}]}""",
        "/organizer/sort" to """{"summary":"The camping things belong together.","boxes":[{"name":"Camping","icon":"🏕️","thing_ids":[4,5],"place_id":4,"straight":false,"why":"You take them out together.","tip":"Keep the sleeping bags loose, not rolled."},{"name":"Christmas lights","icon":"🎄","thing_ids":[6],"place_id":null,"straight":true,"why":"Used once a year.","tip":""}],"left":[]}""",
        "/organizer/decide" to """{"verdicts":[{"thing_id":2,"leaving":"give","why":"You have six of them."}]}""",
        "/organizer/suggest" to """{"summary":"The door is free.","ideas":[{"title":"Hooks inside the door","text":"Six hooks at two heights.","buy":"6 hooks"}]}""",
    )

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path!!.substringAfter("/api")
                if (request.method != "GET") sent.add("${request.method} $path ${request.body.readUtf8()}")
                if (!path.startsWith("/organizer")) return MockResponse().setResponseCode(404).setBody("{}")
                return MockResponse().setBody(answers[path] ?: json.encodeToString(HomeState.serializer(), home))
            }
        }
        server.start()
        Tudu.prefs.server = server.url("/").toString()
        Tudu.prefs.token = ""
        Tudu.store.seed(Snapshot(lastSync = System.currentTimeMillis()))
        Organizer.set(home)
    }

    @After fun stop() {
        server.shutdown()
        Organizer.clear()
    }

    private fun show(place: String? = null, mode: ThemeMode = ThemeMode.Light) {
        Tudu.prefs.setTheme(mode)
        compose.setContent { TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Organizer, 0, place = place) } }
        compose.waitForIdle()
    }

    private fun shoot(name: String) = compose.onRoot().captureRoboImage("build/screenshots/organizer/$name.png")
    private fun request() = sent.poll(10, TimeUnit.SECONDS)
    private fun await(text: String) = compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun scrollTo(text: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))

    /** A dialog with text fields never comes to rest here, so its clock is moved by hand, and only its picture is taken. */
    private fun shootDialog(name: String) {
        repeat(20) {
            compose.mainClock.advanceTimeBy(50)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        }
        captureScreenRoboImage("build/screenshots/organizer/$name.png")
    }

    @Test fun homePage() {
        show()
        compose.onNodeWithText("Hallway ✓").assertExists()
        compose.onNodeWithText("Lent to Anna on", substring = true).assertExists()
        shoot("home")
    }

    @Test fun aWholeHouse() {
        val more = listOf("Living room" to "ground", "Bedroom" to "upstairs", "Children's room" to "upstairs", "Basement" to "basement", "Garage" to "outside", "Shed" to "outside")
            .mapIndexed { i, (name, floor) -> StoragePlace(20L + i, null, name, listOf("🛋️", "🛏️", "🧸", "🔦", "🚗", "🛠️")[i], floor = floor) }
        val big = home.copy(places = home.places + more + StoragePlace(30, 20, "Bookcase", "📚") + StoragePlace(31, 4, "Christmas", "🎄"))
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse().setBody(if (request.path!!.endsWith("starters")) answers.getValue("/organizer/starters") else json.encodeToString(HomeState.serializer(), big))
        }
        Organizer.set(big)
        show()
        shoot("house")
        compose.onNodeWithText("Garage").performClick()
        compose.onNodeWithText("Spots and boxes in it").assertExists()
    }

    @Test fun arrangeRooms() {
        show()
        compose.onNodeWithText("Arrange rooms").performClick()
        shoot("arrange")
        // Hold the kitchen and drag it up to the hallway's side.
        val to = compose.onNodeWithText("Hallway ✓").fetchSemanticsNode().positionInRoot
        val from = compose.onNodeWithText("Kitchen").fetchSemanticsNode().positionInRoot
        compose.onRoot().performTouchInput {
            down(from + Offset(60f, 60f))
            advanceEventTime(800)
            repeat(10) { moveBy((to - from) / 10f) }
        }
        compose.waitForIdle()
        shoot("arrange-drag")
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        // Its corner makes it a column wider and a row taller at once; the hallway gives the space.
        compose.onRoot().performTouchInput {
            down(Offset(187.dp.toPx(), 555.dp.toPx()))
            repeat(10) { moveBy(Offset(5.5.dp.toPx(), 11.dp.toPx())) }
            up()
        }
        // The same in writing.
        compose.onNodeWithContentDescription("Narrower").performClick()
        compose.onNodeWithContentDescription("Width, 2 to 6").performTextInput("4")
        compose.onNodeWithContentDescription("Height, 1 to 3").performTextInput("3")
        compose.onNodeWithContentDescription("Height, 1 to 3").performTextInput("9")
        compose.onNodeWithContentDescription("Less tall").performClick()
        compose.onNodeWithText("Hallway ✓").performClick()
        compose.onNodeWithText("Ground floor ▾").performClick()
        compose.onAllNodesWithText("Upstairs").onLast().performClick()
        compose.waitForIdle()
        shoot("arranged")
        compose.onNodeWithText("Save").performClick()
        assertEquals(
            """PUT /organizer/house {"rooms":[{"id":1,"floor":"upstairs","at_col":4,"at_row":0,"wide":2,"high":1},""" +
                """{"id":5,"floor":"ground","at_col":0,"at_row":0,"wide":4,"high":2},{"id":4,"floor":"attic","at_col":0,"at_row":0,"wide":6,"high":1}]}""",
            request(),
        )
        await("+ Room")
    }

    @Test fun houseLayout() {
        fun List<Spot>.text() = joinToString(" ") { "${it.id}:${it.floor.first()}${it.at_col},${it.at_row} ${it.wide}x${it.high}" }
        // From a server that doesn't know about spots yet.
        val rooms = spotsOf(listOf(StoragePlace(1, name = "A"), StoragePlace(2, name = "B"), StoragePlace(3, name = "C")))
        assertEquals("1:g0,0 3x1 2:g3,0 3x1 3:g0,1 6x1", rooms.text())
        assertEquals("1:g3,0 3x1 2:g0,0 3x1 3:g0,1 6x1", rooms.moveRoom(2, "ground", 0, 0).text())
        assertEquals("1:g0,1 3x1 2:g3,1 3x1 3:g0,0 6x1", rooms.moveRoom(3, "ground", 0, 0).text())
        assertEquals("1:a0,0 3x1 2:g3,0 3x1 3:g0,1 6x1", rooms.moveRoom(1, "attic", 0, 0).text())
        // The neighbour gives the space, until it would get too small: then it goes below.
        assertEquals("1:g0,0 4x1 2:g4,0 2x1 3:g0,1 6x1", rooms.resizeRoom(1, 4, 1).text())
        assertEquals("1:g0,0 5x1 2:g3,1 3x1 3:g0,2 6x1", rooms.resizeRoom(1, 5, 1).text())
        // In writing it gets what it asks for, on both sides if need be.
        assertEquals("1:g0,1 3x1 2:g0,0 6x1 3:g0,2 6x1", rooms.sizeRoom(2, 6, 1).text())
        assertEquals("1:g0,1 3x1 2:g0,0 6x1 3:g0,2 6x1", rooms.moveRoom(1, "attic", 0, 0).moveRoom(2, "ground", 1, 0).moveRoom(1, "ground", 0, 1).sizeRoom(2, 6, 1).text())
        // At the end of the house the left wall moves.
        assertEquals("1:g0,0 4x1 2:g4,0 2x1 3:g0,1 6x1", rooms.resizeRoom(2, 2, 1).text())
        assertEquals("1:g0,0 3x2 2:g3,0 3x1 3:g0,2 6x1", rooms.resizeRoom(1, 3, 2).text())
    }

    @Test fun homeDark() { show(mode = ThemeMode.Dark); shoot("home-dark") }

    @Test fun whereIsTheDrill() {
        show()
        compose.onNodeWithText("Where is…").performTextInput("dril")
        compose.onNodeWithText("Hallway › Closet › Blue box").assertExists()
        shoot("search")
    }

    @Test fun sortIntoBoxes() {
        show()
        compose.onNodeWithText("Sort into boxes", substring = true).performClick()
        compose.onNodeWithText("Sort them").performClick()
        assertEquals("""POST /organizer/sort {"thing_ids":[4,5,6],"wish":""}""", request())
        await("Name of the box")
        scrollTo("Try again")
        // The second one has no place yet, so it can't be done.
        assertEquals(1, compose.onAllNodesWithText("Do this").fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription("Leave out Sleeping bags").performClick()
        shoot("sort")
        compose.onNodeWithText("Do this").performClick()
        assertEquals("""POST /organizer/pack {"thing_ids":[4],"name":"Camping","icon":"🏕️","note":"Keep the sleeping bags loose, not rolled.","parent_id":4}""", request())
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Name of the box").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun place() {
        show("2")
        compose.onNodeWithText("90 cm wide, 200 cm high, 60 cm deep, Hard to reach").assertExists()
        shoot("place")
        compose.onAllNodesWithText("Storage ideas", substring = true)[0].performClick()
        compose.onNodeWithText("Give me ideas").performClick()
        assertEquals("""POST /organizer/suggest {"place_id":2,"wish":"","budget":"little","look":false}""", request())
        await("Hooks inside the door")
        shoot("ideas")
        scrollTo("Hooks inside the door")
        compose.onNodeWithText("Keep").performClick()
        assertEquals("""POST /organizer/ideas {"place_id":2,"title":"Hooks inside the door","text":"Six hooks at two heights.","buy":"6 hooks"}""", request())
    }

    @Test fun goThroughIt() {
        show("2")
        compose.onNodeWithText("Go through it").performClick()
        compose.onNodeWithText("Help me decide", substring = true).performClick()
        assertEquals("""POST /organizer/decide {"thing_ids":[2],"wish":""}""", request())
        await("✨ Donate. You have six of them.")
        shoot("go-through")
        compose.onAllNodesWithText("💝 Donate")[0].performClick()
        assertEquals("""PATCH /organizer/things/2 {"leaving":"give"}""", request())
        compose.onNodeWithText("This place is done").performClick()
        assertEquals("""PUT /organizer/places/2/tidied {"done":true}""", request())
    }

    @Test fun overhaul() {
        show(OVERHAUL)
        compose.onNodeWithText("1 of 5 places gone through").assertExists()
        shoot("overhaul")
        compose.onNodeWithContentDescription("Bread maker is out of the house").performClick()
        assertEquals("""POST /organizer/gone {"thing_ids":[7],"gone":true}""", request())
        await("Undo")
        compose.onNodeWithText("Undo").performClick()
        assertEquals("""POST /organizer/gone {"thing_ids":[7],"gone":false}""", request())
        compose.onNodeWithText("Plan them").performClick()
        compose.waitForIdle()
        captureScreenRoboImage("build/screenshots/organizer/plan.png")
        compose.onNodeWithText("Plan 2 places").performClick()
        assertEquals("""POST /organizer/plan {"place_ids":[4,5],"start":"$today","every_days":7}""", request())
    }

    @Test fun addSeveralAtOnce() {
        show("4")
        compose.onNode(hasSetTextAction()).performTextInput("Sledge, skis")
        compose.onNodeWithText("Add").performClick()
        assertEquals("""POST /organizer/things {"names":["Sledge","skis"],"place_id":4,"leaving":""}""", request())
        // Back leads to the home, and a dialog changes one thing.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Ski boots").performClick()
        shootDialog("thing")
    }

    @Test fun newRoom() {
        Organizer.set(HomeState())
        answerEmpty()
        show()
        await("🔦 Basement")
        shoot("start")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("🔦 Basement").performClick()
        shootDialog("new-room")
    }

    private fun answerEmpty() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse().setBody(if (request.path!!.endsWith("starters")) answers.getValue("/organizer/starters") else json.encodeToString(HomeState.serializer(), HomeState()))
        }
    }

    @Test fun finding() {
        assertEquals("Marcellus", Tab.Organizer.title)
        assertEquals(listOf("Drill", "tape measure", "hooks"), splitNames("Drill, tape measure\nhooks, "))
        assertEquals("Hallway › Closet › Blue box", home.path(3))
        assertEquals(listOf(1L, 2L, 4L, 5L, 6L), home.turns().map { it.id })
        // By where it is, by its note, and without accents.
        assertEquals(listOf(1L), home.search("closet drill").first.map { it.id })
        assertEquals(listOf(1L), home.search("bits").first.map { it.id })
        assertEquals(1, HomeState(places = listOf(StoragePlace(1, null, "Køkken"))).search("kokken").second.size)
        // Kept on the phone, so things can be found without a connection.
        Organizer.init(ApplicationProvider.getApplicationContext())
        assertEquals(home, Organizer.home.value)
    }
}

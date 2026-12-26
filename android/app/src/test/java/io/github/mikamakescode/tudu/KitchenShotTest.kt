package io.github.mikamakescode.tudu

import androidx.compose.ui.test.ExperimentalTestApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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
import io.github.mikamakescode.tudu.data.Cleaning
import io.github.mikamakescode.tudu.data.Family
import io.github.mikamakescode.tudu.data.Goals
import io.github.mikamakescode.tudu.data.Habits
import io.github.mikamakescode.tudu.data.Kitchen
import io.github.mikamakescode.tudu.data.KitchenState
import io.github.mikamakescode.tudu.data.Meal
import io.github.mikamakescode.tudu.data.ShopItem
import io.github.mikamakescode.tudu.data.ShopLine
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.json
import io.github.mikamakescode.tudu.ui.TuduTheme
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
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

/** Kitchen: pictures (saved to app/build/screenshots/kitchen), and shopping without a connection. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h1300dp-xhdpi")
@OptIn(ExperimentalRoborazziApi::class, ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class KitchenShotTest {
    // Answers from the test server are taken up on the test's own thread. By default they carry on where they arrive,
    // on a network thread, which now and then changed the page while it was being drawn.
    @get:Rule val compose = createComposeRule(StandardTestDispatcher())

    private val today = LocalDate.now()
    private fun day(n: Int) = today.plusDays(n.toLong()).toString()

    private val kitchen = KitchenState(
        connected = true,
        url = "http://127.0.0.1:1",
        meals = listOf(
            Meal("m1", day(0), "dinner", "Lentil soup", "http://127.0.0.1:1/recipes/1", 35, missing = listOf("Red lentils", "Coconut milk", "Carrots")),
            Meal("m2", day(1), "dinner", "Pancakes", minutes = 20, note = "Eat early", missing = listOf("milk")),
            Meal("m3", day(1), "lunch", "Rye bread with egg"),
            Meal("m4", day(3), "dinner", "Pasta with spinach", minutes = 25),
        ),
        items = listOf(
            ShopItem("i1", "Milk", "2 l", store = "Netto"),
            ShopItem("i2", "Carrots", "500 g", note = "Lentil soup"),
            ShopItem("i3", "Paper lanterns", "12", note = "Garden party"),
            ShopItem("i4", "Bread", checked = true),
        ),
    )

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Habits.clear()
        Cleaning.clear()
        Kitchen.clear()
        Tudu.prefs.server = "http://127.0.0.1:1"
        // Nothing is sent, so Android's background work isn't needed here.
        Tudu.prefs.token = ""
        Tudu.store.seed(Snapshot(tasks = listOf(Task(1, "Buy cat food", due_date = today.toString())), lastSync = System.currentTimeMillis()))
        Goals.set(emptyList())
        Habits.set(Family())
        Kitchen.set(kitchen)
    }

    private fun show(tab: Tab, mode: ThemeMode = ThemeMode.Planner) {
        Tudu.prefs.setTheme(mode)
        compose.setContent { TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0) } }
        compose.waitForIdle()
    }

    private fun shoot(name: String) = compose.onRoot().captureRoboImage("build/screenshots/kitchen/$name.png")

    /** A dialog with text fields never comes to rest here, so its clock is moved by hand, and only its picture is taken. */
    private fun shootDialog(name: String) {
        repeat(20) {
            compose.mainClock.advanceTimeBy(50)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        }
        captureScreenRoboImage("build/screenshots/kitchen/$name.png")
    }

    /** Opens the tab with a server that answers with [state]. */
    private fun withServer(state: KitchenState, block: () -> Unit) = MockWebServer().use { server ->
        repeat(3) { server.enqueue(MockResponse().setBody(json.encodeToString(KitchenState.serializer(), state))) }
        server.start()
        Tudu.prefs.server = server.url("/").toString()
        block()
    }

    @Test fun page() = withServer(kitchen) {
        show(Tab.Kitchen)
        compose.onNodeWithText("Shopping list · 3 to buy").assertExists()
        compose.onNodeWithContentDescription("Got Milk").assertExists()
        shoot("kitchen")
    }

    @Test @Config(qualifiers = "+night") fun pageDark() = withServer(kitchen) { show(Tab.Kitchen, ThemeMode.Planner); shoot("kitchen-dark") }

    @Test fun notConnected() = withServer(KitchenState()) {
        Kitchen.clear()
        show(Tab.Kitchen)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("PantryNanny isn't connected yet", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shoot("not-connected")
    }

    @Test fun changeLine() {
        show(Tab.Kitchen)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Milk").performClick()
        shootDialog("change")
    }

    @Test fun dinnerInToday() {
        show(Tab.Today)
        compose.onNodeWithText("Lentil soup").assertExists()
        // Carrots are on the list already.
        compose.onNodeWithText("Not in the house: Red lentils, Coconut milk").assertExists()
        shoot("today")
        // From Today to the list.
        compose.onNodeWithText("🛒 3 to buy").performClick()
        compose.onNodeWithText("Shopping list · 3 to buy").assertExists()
    }

    @Test fun todayWithoutPantryNanny() {
        Kitchen.set(KitchenState())
        show(Tab.Today)
        compose.onNodeWithText("Dinner").assertDoesNotExist()
    }

    @Test fun whatIsShownAndSaid() {
        assertEquals(listOf("Red lentils", "Coconut milk"), kitchen.toBuy(kitchen.meals[0]))
        assertEquals(emptyList<String>(), kitchen.toBuy(kitchen.meals[1]))
        assertEquals("2 l Milk", kitchen.items[0].text)
        assertEquals("Milk is on the shopping list", kitchen.copy(added = listOf("Milk")).told())
        assertEquals("They are on the list already", kitchen.copy(skipped = listOf("Milk", "Bread")).told())
        // While PantryNanny can't be reached, the lists from last time stay.
        Kitchen.set(KitchenState(connected = true, problem = "PantryNanny doesn't answer."))
        assertEquals(kitchen.items, Kitchen.state.value.items)
        assertEquals("PantryNanny doesn't answer.", Kitchen.state.value.problem)
    }

    @Test fun shoppingWaitsForAConnection() = runBlocking {
        Kitchen.tick("i1", true)
        Kitchen.tick("i2", true)
        Kitchen.add(listOf(ShopLine("Candles", "4")), "SHTF")
        assertNotNull(Kitchen.flush(Api({ "http://127.0.0.1:1" }, { "t" })))
        // An answer from before the ticks doesn't take them away, and neither does a restart.
        Kitchen.set(kitchen)
        Kitchen.init(ApplicationProvider.getApplicationContext())
        assertEquals(2, Kitchen.unsent.value.ticks.size)
        assertEquals(listOf("Paper lanterns"), Kitchen.state.value.open.map { it.name })

        MockWebServer().use { server ->
            val body = json.encodeToString(KitchenState.serializer(), kitchen)
            server.enqueue(MockResponse().setBody(body))
            // Someone took the second one off the list: it isn't tried for ever.
            server.enqueue(MockResponse().setResponseCode(404).setBody("""{"detail":"It isn't on the list any more"}"""))
            // PantryNanny itself is down for the third: that one is kept.
            server.enqueue(MockResponse().setResponseCode(502).setBody("""{"detail":"PantryNanny doesn't answer."}"""))
            server.enqueue(MockResponse().setResponseCode(201).setBody(body))
            server.start()
            val api = Api({ server.url("/").toString() }, { "t" })
            assertEquals("PantryNanny doesn't answer.", Kitchen.flush(api))
            assertTrue(Kitchen.unsent.value.ticks.isEmpty())
            assertEquals(1, Kitchen.unsent.value.adds.size)
            assertNull(Kitchen.flush(api))
            val tick = server.takeRequest()
            assertEquals("PATCH /api/kitchen/items/i1", "${tick.method} ${tick.path}")
            assertEquals("""{"checked":true}""", tick.body.readUtf8())
            repeat(2) { server.takeRequest() }
            val add = server.takeRequest()
            assertEquals("POST /api/kitchen/items", "${add.method} ${add.path}")
            assertEquals("""{"items":[{"text":"Candles","amount":"4"}],"source":"SHTF"}""", add.body.readUtf8())
        }
        assertTrue(Kitchen.unsent.value.isEmpty)
    }
}

package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.Gather
import io.github.mikamakescode.tudu.data.Gathering
import io.github.mikamakescode.tudu.data.GatheringGuest
import io.github.mikamakescode.tudu.data.GatheringMoment
import io.github.mikamakescode.tudu.data.GatheringSupply
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.countdown
import io.github.mikamakescode.tudu.data.guestLine
import io.github.mikamakescode.tudu.data.isOn
import io.github.mikamakescode.tudu.data.isPast
import io.github.mikamakescode.tudu.data.money
import io.github.mikamakescode.tudu.data.spent
import io.github.mikamakescode.tudu.ui.TuduTheme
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
import java.time.LocalDate

/** Pictures of the Gather tab, saved to app/build/screenshots/gather. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class GatherShotTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.now()

    private val birthday = Gathering(
        1, "Freja's 40th birthday", kind = "celebration", start_date = today.plusDays(25).toString(), start_time = "18:00", end_time = "23:30",
        place = "Village hall, Nygade 4", budget = 4000.0, currency = "kr", notes = "Hall key is with Lars, pick it up the day before.",
        guests = listOf(
            GatheringGuest(1, "Anna and Per", 2, "yes", "Anna: no nuts"),
            GatheringGuest(2, "Grandma", 1, "yes", "Needs a lift home"),
            GatheringGuest(3, "The Holm family", 4, "maybe"),
            GatheringGuest(4, "Jonas", 1, "invited"),
            GatheringGuest(5, "Mikkel"),
        ),
        supplies = listOf(
            GatheringSupply(1, "Birthday cake", cost = 650.0, done = true),
            GatheringSupply(2, "Drinks and ice", cost = 900.0),
            GatheringSupply(3, "Salads", who = "Anna and Per"),
        ),
        moments = listOf(
            GatheringMoment(1, "Guests arrive", time = "18:00"),
            GatheringMoment(2, "Dinner is served", time = "19:00"),
            GatheringMoment(3, "Cake", time = "21:00"),
        ),
    )
    private val trip = Gathering(
        2, "Long weekend in Berlin", kind = "trip", start_date = today.minusDays(1).toString(), end_date = today.plusDays(2).toString(), place = "Berlin",
        moments = listOf(GatheringMoment(4, "Museum Island", today.toString(), "10:00"), GatheringMoment(5, "Flea market", today.plusDays(1).toString())),
    )
    private val list = listOf(birthday, trip, Gathering(3, "Summer garden party"), Gathering(4, "Christmas lunch", kind = "dinner", start_date = "2020-12-12"))

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        Tudu.store.seed(
            Snapshot(
                tasks = listOf(
                    Task(1, "Book the hall", gathering_id = 1, done = true),
                    Task(2, "Order the cake", gathering_id = 1, due_date = today.toString()),
                    Task(3, "Make a playlist", gathering_id = 1),
                ),
                lastSync = System.currentTimeMillis(),
            ),
        )
        Gather.set(list)
    }

    private fun shoot(name: String, tab: Tab = Tab.Gather, mode: ThemeMode = ThemeMode.Light, gathering: Long? = null, scrollTo: Int = 0) {
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0, gathering = gathering) }
        }
        compose.waitForIdle()
        if (scrollTo > 0) {
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(scrollTo)
            compose.waitForIdle()
        }
        compose.onRoot().captureRoboImage("build/screenshots/gather/$name.png")
    }

    @Test fun gather() = shoot("gather")
    @Test fun gatherDark() = shoot("gather-dark", mode = ThemeMode.Dark)
    @Test fun plan() = shoot("plan", gathering = 1)
    @Test fun planBelow() = shoot("plan-below", gathering = 1, scrollTo = 14)
    @Test fun planAnalogue() = shoot("plan-analogue", mode = ThemeMode.Analogue, gathering = 1)
    @Test fun trip() = shoot("trip", gathering = 2)
    @Test fun todayFlag() = shoot("today", Tab.Today)

    @Test fun words() {
        assertEquals("3 coming · 4 maybe · 1 to answer · 1 to invite", birthday.guestLine())
        assertEquals("1550 kr", birthday.money(birthday.spent))
        assertEquals("In 25 days", birthday.countdown())
        assertEquals("On now", trip.countdown())
        assertEquals("No date yet", list[2].countdown())
        assertTrue(trip.isOn(today) && !trip.isOn(today.plusDays(3)) && !list[2].isOn(today))
        assertFalse(trip.copy(status = "cancelled").isOn(today))
        assertTrue(list[3].isPast() && !trip.isPast())
    }

    @Test fun tasksStayOutOfTheInbox() = assertTrue(Tudu.store.data.value.inbox.isEmpty())
}

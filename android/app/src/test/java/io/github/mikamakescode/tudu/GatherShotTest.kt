package io.github.mikamakescode.tudu

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.EventDraft
import io.github.mikamakescode.tudu.data.GatheringCheck
import io.github.mikamakescode.tudu.data.GatheringChecklist
import io.github.mikamakescode.tudu.data.GatheringMoment
import io.github.mikamakescode.tudu.data.HelperAnswer
import io.github.mikamakescode.tudu.data.HelperMessage
import io.github.mikamakescode.tudu.data.Proposal
import io.github.mikamakescode.tudu.data.progress
import io.github.mikamakescode.tudu.data.readLength
import io.github.mikamakescode.tudu.ui.HelperTalk
import org.junit.After
import io.github.mikamakescode.tudu.data.Gather
import io.github.mikamakescode.tudu.data.Gathering
import io.github.mikamakescode.tudu.data.GatheringGuest
import io.github.mikamakescode.tudu.data.GatheringLink
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.countdown
import io.github.mikamakescode.tudu.data.isOn
import io.github.mikamakescode.tudu.data.isPast
import io.github.mikamakescode.tudu.data.inviteUrl
import io.github.mikamakescode.tudu.data.json
import io.github.mikamakescode.tudu.data.daysText
import io.github.mikamakescode.tudu.data.whenText
import io.github.mikamakescode.tudu.reminders.GuestNotice
import io.github.mikamakescode.tudu.data.money
import io.github.mikamakescode.tudu.ui.TuduTheme
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

/** Pictures of the Gather tab, saved to app/build/screenshots/gather. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class GatherShotTest {
    @get:Rule val compose = createComposeRule()

    private val today = LocalDate.now()

    /** Answers of the real server (see resources/gather.json); "{day+25}" is a day from now. */
    private val answers = Regex("\\{day([+-]\\d+)\\}").replace(javaClass.getResource("/gather.json")!!.readText()) { today.plusDays(it.groupValues[1].toLong()).toString() }
        .let { json.parseToJsonElement(it).jsonObject }
    private val planned: List<Gathering> = json.decodeFromJsonElement(answers.getValue("gatherings"))
    private val birthday = planned.first { it.id == 1L }
    private val trip = planned.first { it.id == 2L }
    private val undecided = planned.first { it.id == 3L }.copy(start_date = null, start_time = null)
    private val list = planned.filter { it.id != 3L } + undecided + Gathering(4, "Christmas lunch", kind = "dinner", start_date = "2020-12-12")

    private fun check(id: Long, title: String, time: String? = null, minutes: Int? = null, who: String = "", done: Boolean = false) = GatheringCheck(id, title, 1, done, time, minutes, who)
    private val party = birthday.copy(
        lists = listOf(
            GatheringChecklist(1, "Setting up", listOf(check(1, "Move the furniture", "11:30", 20, "Lars", done = true), check(2, "Hang up balloons and flags", "12:00", 30), check(3, "Set the table for 16", "12:30", 20))),
            GatheringChecklist(2, "Before they go home", listOf(check(4, "Hand out party bags", "16:50"), check(5, "Look for lost mittens"))),
        ),
        moments = listOf(
            GatheringMoment(1, "Children arrive, presents", time = "14:00", end_time = "14:20", minutes = 20, done = true),
            GatheringMoment(2, "Treasure hunt", time = "14:20", end_time = "15:00", minutes = 40, who = "Lars"), GatheringMoment(3, "Cake and singing", time = "15:00"),
        ),
    )
    private fun line(part: String, text: String, detail: String, list: String = "", op: String = "add", before: String = "") = Proposal(op, part, 1, list, null, text = text, detail = detail, before = before)
    private val draft = HelperAnswer(
        say = "The party runs from two to five, with games first and cake at three.", parts = listOf("todo", "lists", "programme"),
        event = EventDraft("Ida turns 8", "🎂", "party", "2027-02-06", "", "14:00", "17:00", "", "At home"),
        proposals = listOf(
            line("tasks", "Send the invitations", "3 weeks before · 30 min"), line("tasks", "Order the cake", "2 weeks before · 20 min"),
            line("checks", "Hang up balloons", "12:00 · 30 min", "Setting up"), line("moments", "Treasure hunt", "14:20 · 40 min · Lars"),
        ),
    )
    private val advice = HelperAnswer(
        say = "The timing nearly holds, but the children need ten quiet minutes after the cake.", choices = listOf("What if it rains?"),
        proposals = listOf(
            line("moments", "Treasure hunt", "14:30 · 35 min", op = "change", before = "14:20 · 40 min"), line("moments", "Quiet drawing corner", "15:30 · 10 min"),
            line("checks", "Look for lost mittens", "", "Before they go home", op = "remove"),
        ),
    )

    @After fun forget() = HelperTalk.clear()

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
        Gather.setTemplates(json.decodeFromJsonElement(answers.getValue("templates")))
    }

    private fun shoot(name: String, tab: Tab = Tab.Gather, mode: ThemeMode = ThemeMode.Planner, gathering: Long? = null, scrollTo: Int = 0, tap: List<String> = emptyList()) {
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0, gathering = gathering) }
        }
        compose.waitForIdle()
        if (scrollTo > 0) {
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(scrollTo)
            compose.waitForIdle()
        }
        // A dialog with a text field never comes to rest (its cursor blinks), so step the clock by hand.
        compose.mainClock.autoAdvance = tap.isEmpty()
        tap.forEach { compose.onAllNodesWithText(it, substring = true).onFirst().performClick(); step() }
        if (tap.isEmpty()) compose.onRoot().captureRoboImage("build/screenshots/gather/$name.png")
        else captureScreenRoboImage("build/screenshots/gather/$name.png")
    }

    private fun step() = repeat(20) {
        compose.mainClock.advanceTimeBy(50)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
    }

    @Test fun gather() = shoot("gather")
    @Test @Config(qualifiers = "+night") fun gatherDark() = shoot("gather-dark", mode = ThemeMode.Planner)
    @Test fun plan() = shoot("plan", gathering = 1)
    @Test fun plan2() = shoot("plan-2", gathering = 1, scrollTo = 8)
    @Test fun plan3() = shoot("plan-3", gathering = 1, scrollTo = 22)
    @Test fun plan4() = shoot("plan-4", gathering = 1, scrollTo = 36)
    @Test fun plan5() = shoot("plan-5", gathering = 1, scrollTo = 50)
    @Test fun planAnalogue() = shoot("plan-analogue", mode = ThemeMode.Analogue, gathering = 1)
    @Test @Config(qualifiers = "+night") fun trip() = shoot("trip", mode = ThemeMode.Planner, gathering = 2)
    @Test fun trip2() = shoot("trip-2", gathering = 2, scrollTo = 10)
    @Test fun trip3() = shoot("trip-3", gathering = 2, scrollTo = 30)
    @Test fun vote() = shoot("vote", gathering = 3, scrollTo = 4)
    @Test fun parts() = shoot("parts", gathering = 1, tap = listOf("What it has"))
    @Test fun new() = shoot("new", tap = listOf("Plan something"))
    @Test fun guest() = shoot("guest", gathering = 1, scrollTo = 8, tap = listOf("Anna and Per"))
    @Test fun todayFlag() = shoot("today", Tab.Today)

    @Test fun checklists() { Gather.set(listOf(party)); shoot("checklists", gathering = 1, scrollTo = 8) }
    @Test @Config(qualifiers = "+night") fun programme() { Gather.set(listOf(party.copy(parts = listOf("programme", "supplies")))); shoot("programme", mode = ThemeMode.Planner, gathering = 1) }
    @Test fun check() { Gather.set(listOf(party.copy(parts = listOf("lists")))); shoot("check", gathering = 1, tap = listOf("Hang up balloons")) }
    @Test fun moment() { Gather.set(listOf(party.copy(parts = listOf("programme")))); shoot("moment", gathering = 1, tap = listOf("Treasure hunt")) }
    @Test fun helperAsks() {
        HelperTalk.ready = true
        HelperTalk.start.apply {
            messages = messages + HelperMessage(true, "My daughter Ida turns 8 and wants a party")
            assertFalse(take(HelperAnswer("How lovely! When is it?", listOf("Saturday 6 February", "I don't know yet")), false))
        }
        shoot("helper-asks")
    }
    @Test @Config(qualifiers = "+night") fun helperStart() { HelperTalk.ready = true; shoot("helper-start", mode = ThemeMode.Planner) }
    @Test fun helperDraft() { drafted(); shoot("helper-draft") }
    @Test fun helperDraft2() { drafted(); shoot("helper-draft-2", scrollTo = 4) }
    @Test fun helperAdvice() {
        HelperTalk.ready = true
        Gather.set(listOf(party))
        HelperTalk.about(1).apply {
            messages = listOf(HelperMessage(true, "Does the timing hold?"))
            take(advice, false)
            // Taking something away is never the default.
            assertEquals(listOf("Treasure hunt", "Quiet drawing corner"), chosen.map { it.text })
        }
        shoot("helper-advice", gathering = 1, scrollTo = 3)
    }

    private fun drafted() {
        HelperTalk.ready = true
        HelperTalk.start.apply {
            messages = messages + HelperMessage(true, "My daughter Ida turns 8 and wants a party")
            assertTrue(take(HelperAnswer("Thank you, that's all I need.", enough = true), false))
            take(draft, true)
        }
    }

    @Test fun lengths() {
        assertEquals(listOf(45, 45, 90, 90, 60, null, null, null), listOf("45", "45 min", "1h30", "1 h 30 min", "1 hour", "a while", "0", "").map { readLength(it) })
        assertEquals(2 to 9, party.copy(parts = listOf("todo", "lists")).progress(Tudu.store.data.value.tasks))
    }

    @Test fun words() {
        assertEquals("In 25 days", birthday.countdown())
        assertEquals("No date yet", undecided.countdown())
        val away = Gathering(9, "Berlin", start_date = today.minusDays(1).toString(), end_date = today.plusDays(2).toString())
        assertEquals("On now", away.countdown())
        assertTrue(away.isOn(today) && !away.isOn(today.plusDays(3)) && !undecided.isOn(today))
        assertFalse(away.copy(status = "cancelled").isOn(today))
        assertTrue(list.last().isPast() && !trip.isPast())
        assertEquals("1550 kr", birthday.money(1550.0))
        assertEquals(listOf("3 weeks before", "On the day", "1 day after", "2 months before", "No day"), listOf(-21, 0, 1, -60, null).map { daysText(it) })
        assertEquals(4, away.days.size)
    }

    /** What the server works out arrives, and the links lead where they should. */
    @Test fun readsTheServer() {
        assertTrue(birthday.dishes.any { it.clashes.isNotEmpty() })
        assertTrue(birthday.cooking.isNotEmpty() && birthday.cooking.all { it.whenText().isNotBlank() })
        assertTrue(birthday.totals.expected > 0)
        assertTrue(undecided.dates.any { it.yes.isNotEmpty() })
        val guest = birthday.guests.first()
        assertTrue(birthday.inviteUrl("tudu.example.com/").startsWith("https://tudu.example.com/open/"))
        assertTrue(birthday.inviteUrl("tudu.example.com", guest).endsWith("#" + guest.key))
        assertEquals("https://guests.example.com/open/x", birthday.copy(link = GatheringLink("x", "https://guests.example.com/open/x")).inviteUrl("tudu.example.com"))
    }

    /** A note for each new answer, but not for the ones from before, and once each. */
    @Test fun freshAnswers() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        fun answered(at: String?) = birthday.copy(guests = listOf(GatheringGuest(1, "Anna", 2, "yes", answered_at = "2026-01-01T10:00:00Z"), GatheringGuest(2, "Jonas", reply = "no", answered_at = at)))
        Gather.set(listOf(answered(null)))
        assertTrue(Gather.freshAnswers(app).isEmpty())
        Gather.set(listOf(answered("2026-01-02T10:00:00Z")))
        assertEquals(listOf("Jonas can't come"), Gather.freshAnswers(app).map { GuestNotice.line(it.second) })
        Gather.markSeen(app)
        assertTrue(Gather.freshAnswers(app).isEmpty())
    }

    @Test fun tasksStayOutOfTheInbox() = assertTrue(Tudu.store.data.value.inbox.isEmpty())
}

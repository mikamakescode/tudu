package io.github.mikamakescode.tudu

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.FLOOR
import io.github.mikamakescode.tudu.data.Family
import io.github.mikamakescode.tudu.data.Goals
import io.github.mikamakescode.tudu.data.Habit
import io.github.mikamakescode.tudu.data.HabitRate
import io.github.mikamakescode.tudu.data.HabitStep
import io.github.mikamakescode.tudu.data.Habits
import io.github.mikamakescode.tudu.data.Person
import io.github.mikamakescode.tudu.data.Sitting
import io.github.mikamakescode.tudu.data.Sittings
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.TARGET
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.reminders.HabitNotice
import io.github.mikamakescode.tudu.reminders.SitNotice
import io.github.mikamakescode.tudu.reminders.SitReceiver
import io.github.mikamakescode.tudu.ui.TuduTheme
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
import java.time.LocalDateTime

/** Timed habits, such as meditating: the clock, the bells' alarms, the tick at the end, and pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class SittingTest {
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val today = LocalDate.now()
    private val steps = listOf(HabitStep("Breathing", 2), HabitStep("Body scan", 5), HabitStep("Silence", 3))
    private val habit = Habit(1, 1, "Meditate", "🧘", "10 min", "3 min", minutes = 10, floor_minutes = 3, steps = steps, remind_at = "20:30", started_on = "2026-01-01", rate = HabitRate(24, 30))
    private val min = 60_000L

    @Before fun seed() {
        Tudu.init(context, fresh = true)
        Habits.clear()
        Sittings.clear()
        Tudu.prefs.server = "http://127.0.0.1:1"
        // Nothing is sent, so Android's background work isn't needed here.
        Tudu.prefs.token = ""
        Tudu.store.seed(Snapshot(lastSync = System.currentTimeMillis()))
        Goals.set(emptyList())
        Habits.set(Family(people = listOf(Person(1, "Me", is_me = true, stars = 3)), habits = listOf(habit)))
        SitNotice.createChannel(context)
    }

    /** As if it had begun [ago] milliseconds ago. */
    private fun begun(ago: Long, h: Habit = habit) = Sittings.begin(h, System.currentTimeMillis() - ago, today)
    private fun level() = Habits.family.value.habits[0].level(today)
    private fun alarms() = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
    private fun notes() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.map { it.channelId to it.extras.getString("android.title") }

    @Test fun clock() {
        val s = Sitting(1, "Meditate", day = "2026-12-31", minutes = 10, steps = steps, startedAt = 1000)
        assertEquals(listOf(2 * min, 7 * min, 10 * min), s.marks)
        assertEquals(0, s.stepAt(1000))
        assertEquals(1, s.stepAt(1000 + 2 * min))
        assertEquals(5 * min, s.untilNext(1000 + 2 * min))
        assertEquals(2, s.stepAt(1000 + 60 * min))
        assertEquals(0, s.left(1000 + 60 * min))
        assertNull(s.untilNext(1000 + 10 * min))
        // A minute's pause moves everything by a minute.
        val p = s.copy(pausedAt = 1000 + min)
        assertEquals(min, p.spent(1000 + 9 * min))
        assertNull(p.untilNext(1000 + 9 * min))
        assertEquals(min, s.copy(pausedMs = min).untilNext(1000 + 2 * min))
        assertEquals(listOf(10 * min), s.copy(steps = emptyList()).marks)
    }

    @Test fun ticksWhatWasReached() {
        begun(2 * min); SitNotice.end(context)
        assertNull(level())
        begun(4 * min); SitNotice.end(context)
        assertEquals(FLOOR, level())
        begun(10 * min); SitNotice.end(context)
        assertEquals(TARGET, level())
        // A shorter one afterwards leaves it.
        begun(4 * min); SitNotice.end(context)
        assertEquals(TARGET, level())
        assertEquals(4, Habits.family.value.people[0].stars)
    }

    @Test fun ringsWithThePhoneLocked() {
        shadowOf(context as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        begun(2 * min + 50)
        SitReceiver().onReceive(context, Intent())
        assertTrue(notes().toString(), "bell" to "Body scan" in notes())
        val alarm = alarms().single { it.alarmClockInfo != null }
        assertEquals(5.0 * min, (alarm.alarmClockInfo!!.triggerTime - System.currentTimeMillis()).toDouble(), 2000.0)
        // Still going after TUDU was closed by Android.
        Sittings.init(context)
        assertNotNull(Sittings.now.value)
        begun(10 * min + 50)
        SitReceiver().onReceive(context, Intent())
        assertEquals(TARGET, level())
        assertEquals(listOf("bell" to "Well done: Meditate"), notes())
        assertTrue(alarms().none { it.alarmClockInfo != null })
    }

    @Test fun quietThroughARecording() {
        shadowOf(context as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        begun(2 * min + 50, habit.copy(link = "https://example.org/a"))
        SitNotice.mark(context)
        assertTrue(notes().none { it.first == "bell" })
    }

    @Test fun remindsOnPlannedDaysUntilDone() {
        val thursday = LocalDate.of(2026, 12, 31)
        fun family(h: Habit) = Family(habits = listOf(h))
        val h = habit.copy(days = "36", recent = emptyMap())
        assertEquals(thursday.atTime(20, 30), HabitNotice.next(family(h), thursday.atTime(9, 0)))
        assertEquals(LocalDateTime.of(2027, 1, 3, 20, 30), HabitNotice.next(family(h), thursday.atTime(20, 30)))
        assertEquals(LocalDateTime.of(2027, 1, 3, 20, 30), HabitNotice.next(family(h.copy(recent = mapOf("$thursday" to TARGET))), thursday.atTime(9, 0)))
        assertNull(HabitNotice.next(family(h.copy(paused = true)), thursday.atTime(9, 0)))
        assertNull(HabitNotice.next(family(h.copy(remind_at = "")), thursday.atTime(9, 0)))
        assertEquals(1, HabitNotice.due(family(h), thursday.atTime(20, 31)).size)
        assertEquals(0, HabitNotice.due(family(h), thursday.atTime(21, 0)).size)
        assertEquals(0, HabitNotice.due(family(h), thursday.plusDays(1).atTime(20, 31)).size)
    }

    // ---------- Pictures (build/screenshots/sitting) ----------

    private fun show(tab: Tab, mode: ThemeMode = ThemeMode.Auto, habits: Long? = null) {
        Tudu.prefs.token = "screenshot"
        Tudu.prefs.setTheme(mode)
        compose.mainClock.autoAdvance = false
        compose.setContent { TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0, habits = habits) } }
        step()
    }
    private fun step() = repeat(20) {
        compose.mainClock.advanceTimeBy(50)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
    }
    private fun shoot(name: String) = compose.onRoot().captureRoboImage("build/screenshots/sitting/$name.png")

    @Test fun startFromToday() {
        show(Tab.Today)
        shoot("today")
        compose.onNodeWithContentDescription("Start Meditate").performScrollTo().performClick()
        step()
        compose.onNodeWithText("Breathing").assertExists()
        assertNotNull(Sittings.now.value)
        // Closing the page lets it run on; its time shows on the button.
        compose.onNodeWithContentDescription("Close, and let the time run on").performClick()
        step()
        compose.onNodeWithContentDescription("Meditate: back to the timer").assertExists()
    }

    @Test fun running() { begun(150_000); Sittings.open.value = 1; show(Tab.Today); shoot("running") }
    @Test @Config(qualifiers = "+night") fun runningDark() { begun(150_000); Sittings.open.value = 1; show(Tab.Today); shoot("running-dark") }
    @Test fun ready() { Sittings.open.value = 1; show(Tab.Today); shoot("ready") }
    @Test fun done() { begun(10 * min + 50); SitNotice.end(context); Sittings.open.value = 1; show(Tab.Today); shoot("done") }

    @Test @Config(qualifiers = "w400dp-h1200dp-xhdpi") fun changing() {
        show(Tab.Goals, habits = 1)
        // A dialog with text fields never comes to rest here, so only its picture is taken.
        compose.onNodeWithText("Change").performClick()
        step()
        captureScreenRoboImage("build/screenshots/sitting/change.png")
    }
}

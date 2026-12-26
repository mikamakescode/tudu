package io.github.mikamakescode.tudu

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.CalendarState
import io.github.mikamakescode.tudu.data.EventAlarm
import io.github.mikamakescode.tudu.data.Repeat
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.beforeWords
import io.github.mikamakescode.tudu.data.rings
import io.github.mikamakescode.tudu.reminders.ReminderReceiver
import io.github.mikamakescode.tudu.reminders.Reminders
import io.github.mikamakescode.tudu.ui.dayBlocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

/** Repeat rules, reminders and how a day is laid out. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class CalendarRulesTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    /** The fourth and last Saturday of December. */
    private val sat = LocalDate.of(2026, 12, 26)

    @Before fun setUp() {
        Locale.setDefault(Locale.UK)
        Tudu.init(context, fresh = true)
        Tudu.prefs.token = "t"
    }

    private fun event(id: String, day: LocalDate, from: String, to: String) = CalEvent(
        id, "/$id.ics", uid = id, title = id, start = CalEvent.withOffset(day, LocalTime.parse(from)), end = CalEvent.withOffset(day, LocalTime.parse(to)),
    )

    @Test fun rulesThereAndBack() {
        for (rule in listOf(
            "", "FREQ=DAILY", "FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE", "FREQ=MONTHLY", "FREQ=MONTHLY;BYDAY=4SA", "FREQ=MONTHLY;BYDAY=-1SA",
            "FREQ=YEARLY;COUNT=5", "FREQ=DAILY;UNTIL=20270131",
        )) assertEquals(rule, Repeat.parse(rule, sat).rule(sat))
        // Weekly without days, as other calendar apps write it, is the day itself.
        assertEquals("FREQ=WEEKLY;BYDAY=SA", Repeat.parse("FREQ=WEEKLY", sat).rule(sat))
    }

    @Test fun lastDayIsReadInLocalTime() {
        val before = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Copenhagen"))
            assertEquals(LocalDate.of(2027, 1, 31), Repeat.parse("FREQ=DAILY;UNTIL=20270131T225959Z", sat).until)
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            assertEquals(LocalDate.of(2027, 1, 31), Repeat.parse("FREQ=DAILY;UNTIL=20270201T045959Z", sat).until)
        } finally {
            TimeZone.setDefault(before)
        }
    }

    @Test fun inWords() {
        fun words(rule: String) = Repeat.parse(rule, sat).words(sat)
        assertEquals("Doesn't repeat", words(""))
        assertEquals("Every weekday", words("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"))
        assertEquals("Every 2 weeks on Monday and Wednesday, 10 times", words("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE;COUNT=10"))
        assertEquals("Every month on the 26th", words("FREQ=MONTHLY"))
        assertEquals("Every month on the fourth Saturday", words("FREQ=MONTHLY;BYDAY=4SA"))
        assertEquals("Every month on the last Saturday", words("FREQ=MONTHLY;BYDAY=-1SA"))
    }

    @Test fun weekdaysMoveAlong() {
        val r = Repeat.parse("FREQ=WEEKLY;BYDAY=TU,SA", sat)
        assertEquals(setOf(DayOfWeek.WEDNESDAY, DayOfWeek.SUNDAY), r.moved(sat, sat.plusDays(1)).days)
    }

    @Test fun whenToRing() {
        val e = event("a", sat, "14:00", "15:00")
        fun at(e: CalEvent, default: Int = 15) = e.rings(default).map { it.at.toString().takeLast(5) }
        assertEquals(listOf("13:45"), at(e))
        assertEquals(emptyList<String>(), at(e, -1))
        // Its own reminders replace the usual one, and leaving counts from the travel time.
        val own = e.copy(alarms = listOf(EventAlarm("remind", 60), EventAlarm("leave", 10)), travel_before = 30)
        assertEquals(listOf("13:00", "13:20"), at(own))
        assertEquals(listOf("13:00", "13:20"), at(own, -1))
        // Someone else's reminders are theirs.
        assertEquals(listOf("13:45"), at(own.copy(source = "shared")))
        assertEquals(emptyList<String>(), at(own.copy(status = "cancelled")))
        val day = CalEvent("d", "/d.ics", start = "$sat", end = "${sat.plusDays(1)}", all_day = true)
        assertEquals(emptyList<String>(), at(day))
        assertEquals("2026-12-25T09:00", day.copy(alarms = listOf(EventAlarm("remind", 900))).rings(15).single().at.toString())
        assertEquals(listOf("The day before at 09:00", "2 days before at 09:00", "1 week before"), listOf(900, 2340, 10080).map { beforeWords(it, true) })
    }

    @Test fun phoneRingsAndSnoozes() {
        val tomorrow = LocalDate.now().plusDays(1)
        val e = event("a", tomorrow, "14:00", "15:00").copy(alarms = listOf(EventAlarm("remind", 60), EventAlarm("prep", 120, "Bring the papers")), location = "Town hall")
        Tudu.calendar.seed(CalendarState(events = listOf(e)))
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        fun millis(t: String) = tomorrow.atTime(LocalTime.parse(t)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        Reminders.reschedule(context, emptyList())
        assertEquals(setOf(millis("13:00"), millis("12:00")), alarms.scheduledAlarms.map { it.triggerAtMs }.toSet())
        // One is taken off: only the other is left.
        Tudu.calendar.seed(CalendarState(events = listOf(e.copy(alarms = e.alarms.drop(1)))))
        Reminders.reschedule(context, emptyList())
        assertEquals(listOf(millis("12:00")), alarms.scheduledAlarms.map { it.triggerAtMs })

        val ring = Reminders.ring("a|prep|120")!!
        assertEquals("Time to get ready · At 14:00 · Town hall\nBring the papers", Reminders.ringText(ring, tomorrow))
        assertNull(Reminders.ring("a|remind|60"))
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        Reminders.createChannel(context)
        Reminders.showEvent(context, ring)
        val notes = shadowOf(context.getSystemService(NotificationManager::class.java))
        assertEquals(1, notes.size())
        // Snoozed: the note goes, an alarm comes, and setting the alarms again leaves it alone.
        val snooze = shadowOf(notes.allNotifications.single().actions.single().actionIntent).savedIntent
        ReminderReceiver().onReceive(context, Intent(snooze))
        assertEquals(0, notes.size())
        Reminders.reschedule(context, emptyList())
        assertEquals(2, alarms.scheduledAlarms.size)
        val again = alarms.scheduledAlarms.minBy { it.triggerAtMs }
        ReminderReceiver().onReceive(context, Intent(shadowOf(again.operation).savedIntent))
        assertEquals(1, notes.size())
    }

    @Test fun lookingFarAheadKeepsReminders() {
        val soon = event("soon", sat.plusDays(3), "10:00", "11:00")
        val far = event("far", sat.plusDays(200), "10:00", "11:00")
        val near = CalendarState().loaded(listOf(soon), sat.minusDays(20), sat.plusDays(40), sat)
        val away = near.loaded(listOf(far), sat.plusDays(180), sat.plusDays(240), sat)
        assertEquals(listOf("far"), away.events.map { it.id })
        assertEquals(setOf("soon", "far"), away.upcoming.map { it.id }.toSet())
        // Deleted meanwhile: gone once the coming weeks are loaded again.
        assertTrue(away.loaded(emptyList(), sat.minusDays(20), sat.plusDays(40), sat).upcoming.isEmpty())
    }

    @Test fun overlapsGoSideBySide() {
        val events = listOf(
            event("long", sat, "09:00", "12:00"), event("a", sat, "09:30", "10:00"), event("b", sat, "10:30", "11:00"),
            event("alone", sat, "13:00", "14:00"), event("tiny", sat, "23:50", "23:55"),
            CalEvent("all", "/all", start = "$sat", end = "${sat.plusDays(1)}", all_day = true),
        )
        val task = Task(id = 1, title = "Call", due_date = "$sat", due_time = "13:30")
        val b = dayBlocks(sat, events, listOf(task)).associateBy { it.key }
        assertEquals(setOf("long", "a", "b", "alone", "tiny", "task1"), b.keys)
        assertEquals(listOf(0 to 2, 1 to 2, 1 to 2), listOf("long", "a", "b").map { b.getValue(it).col to b.getValue(it).cols })
        assertEquals(1 to 2, b.getValue("task1").let { it.col to it.cols })
        assertEquals(24 * 60, b.getValue("tiny").end)
        // Past midnight: the evening here, the rest on the next day.
        val party = CalEvent("p", "/p", start = CalEvent.withOffset(sat, LocalTime.of(20, 0)), end = CalEvent.withOffset(sat.plusDays(1), LocalTime.of(2, 0)))
        assertEquals(20 * 60 to 24 * 60, dayBlocks(sat, listOf(party), emptyList()).single().let { it.start to it.end })
        assertEquals(0 to 120, dayBlocks(sat.plusDays(1), listOf(party), emptyList()).single().let { it.start to it.end })
    }
}

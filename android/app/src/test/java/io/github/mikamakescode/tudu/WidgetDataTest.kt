package io.github.mikamakescode.tudu

import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.CalendarInfo
import io.github.mikamakescode.tudu.data.CalendarState
import io.github.mikamakescode.tudu.data.CalendarStatus
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.widget.Agenda
import io.github.mikamakescode.tudu.widget.ProjectsList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class WidgetDataTest {
    private val data = Snapshot(
        projects = listOf(Project(1, "Shed"), Project(2, "Work"), Project(3, "Old", archived = true)),
        tasks = listOf(
            Task(1, "Sand", project_id = 1, sort_order = 2.0),
            Task(2, "Measure", project_id = 1, sort_order = 1.0),
            Task(3, "Paint", project_id = 1, done = true, done_at = Instant.now().toString()),
            Task(4, "Report", project_id = 2),
            Task(5, "Sub", project_id = 1, parent_id = 1),
            Task(6, "Archived", project_id = 3),
            Task(7, "Inbox"),
        ),
    )

    @Test fun oneProjectListsOpenTasksThenDone() {
        val l = ProjectsList.of(data, 1)
        assertEquals("Shed", l.chosen?.name)
        assertEquals(listOf(2L, 1L), l.groups.single().todo.map { it.id })
        assertEquals(listOf(3L), l.done.map { it.id })
        assertEquals(2, l.left)
    }

    @Test fun allProjectsSkipsArchivedAndInbox() {
        val l = ProjectsList.of(data, 0)
        assertNull(l.chosen)
        assertEquals(listOf("Shed", "Work"), l.groups.map { it.project.name })
        assertEquals(listOf(3L), l.done.map { it.id })
    }

    @Test fun aMissingProjectFallsBackToAll() {
        assertNull(ProjectsList.of(data, 99).chosen)
    }

    @Test fun arrowsWrapAround() {
        assertEquals(2L to 1L, ProjectsList.of(data, 0).neighbours())
        assertEquals(1L to 0L, ProjectsList.of(data, 2).neighbours())
    }

    @Test fun agendaGroupsByDayAndHidesHiddenCalendars() {
        val today = LocalDate.of(2026, 12, 5)
        fun ev(id: String, day: LocalDate, cal: String = "p") =
            CalEvent(id = id, href = id, title = id, start = "$day", end = "${day.plusDays(1)}", all_day = true, calendar_url = cal)
        val cal = CalendarState(
            status = CalendarStatus(configured = true, calendars = listOf(CalendarInfo("P", "p", "#000000"))),
            events = listOf(ev("a", today), ev("b", today.plusDays(2)), ev("c", today.plusDays(2), "hidden"), ev("d", today.plusDays(30))),
        )
        val a = Agenda.of(cal, setOf("hidden"), today)
        assertEquals(listOf(today, today.plusDays(2)), a.days.map { it.first })
        assertEquals(listOf("b"), a.days[1].second.map { it.id })
        assertEquals(setOf(today, today.plusDays(2)), a.busy)
        assertEquals(1, a.todayCount)
    }
}

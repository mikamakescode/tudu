package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.CalEvent
import io.github.mikamakescode.tudu.data.CalendarInfo
import io.github.mikamakescode.tudu.data.CalendarState
import io.github.mikamakescode.tudu.data.CalendarStatus
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Guest
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import io.github.mikamakescode.tudu.ui.EventEdit
import io.github.mikamakescode.tudu.ui.EventEditor
import io.github.mikamakescode.tudu.ui.LoginScreen
import io.github.mikamakescode.tudu.ui.TuduTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Pictures of the main screens with sample tasks, saved to app/build/screenshots.
 * Run with: ./gradlew :app:testDebugUnitTest --tests '*ScreenshotTest*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val dir = "build/screenshots"

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        Tudu.prefs.setHiddenTabs(emptySet(), changed = false)
        val today = Dates.today()
        val remind = LocalDateTime.of(today, java.time.LocalTime.of(10, 50)).atZone(ZoneId.systemDefault()).toInstant().toString()
        Tudu.store.seed(
            Snapshot(
                projects = listOf(
                    Project(1, "Garden shed", "#2e9e6a"),
                    Project(2, "Work", "#3b7fc4"),
                    Project(3, "Trip to Aarhus", "#d08a12"),
                ),
                tasks = listOf(
                    Task(1, "Morning run", due_date = "$today", due_time = "07:30", duration_min = 30),
                    Task(2, "Call the plumber", due_date = "$today", due_time = "11:00", remind_at = remind, priority = 3),
                    Task(3, "Write the quarterly report", due_date = "$today", duration_min = 90, project_id = 2,
                        time_spent_sec = 1200, timer_started_at = Instant.now().minusSeconds(1500).toString()),
                    Task(4, "Water the plants", due_date = "$today", recurrence = "weekly", done = true, done_at = Instant.now().toString()),
                    Task(5, "Order paint samples", due_date = "${today.minusDays(1)}", project_id = 1),
                    Task(6, "Buy wood screws", due_date = "${today.plusDays(1)}", project_id = 1, duration_min = 20),
                    Task(7, "Book train tickets", due_date = "${today.plusDays(2)}", project_id = 3, priority = 2),
                    Task(8, "Dentist", due_date = "${today.plusDays(3)}", due_time = "14:30", duration_min = 45),
                    Task(9, "Ideas for the birthday", notes = "Something handmade?"),
                    Task(10, "Sand the door", project_id = 1),
                    Task(11, "Measure the walls", project_id = 1, done = true),
                    Task(12, "Pick a colour", parent_id = 3),
                ),
                lastSync = System.currentTimeMillis(),
            ),
        )
        fun at(d: java.time.LocalDate, h: Int, m: Int = 0) = CalEvent.withOffset(d, java.time.LocalTime.of(h, m))
        val cals = listOf(
            CalendarInfo("Personal", "p", "#0082c9"), CalendarInfo("Family", "f", "#c0392b"),
            CalendarInfo("Work", "w", "#8e6c8a", writable = false, source = "shared", owner = "sam"),
        )
        val guests = listOf(Guest("ida@example.com", "Ida", "yes"), Guest("ole@example.com", answer = "waiting"))
        fun ev(id: String, title: String, start: String, end: String, cal: Int = 0, allDay: Boolean = false, loc: String = "", people: List<Guest> = emptyList()) =
            CalEvent(id = id, href = id, title = title, start = start, end = end, all_day = allDay, location = loc,
                calendar = cals[cal].name, calendar_url = cals[cal].url, color = cals[cal].color,
                writable = cals[cal].writable, source = cals[cal].source, owner = cals[cal].owner,
                organizer = if (people.isEmpty()) "" else "me@example.com", attendees = people)
        Tudu.calendar.seed(
            CalendarState(
                status = CalendarStatus(configured = true, email = "me@example.com", calendars = cals),
                checked = true,
                from = today.minusWeeks(4), to = today.plusWeeks(8),
                events = listOf(
                    ev("1", "Team stand-up", at(today, 9), at(today, 9, 30), loc = "Video call"),
                    ev("2", "Lunch with Ida", at(today, 12), at(today, 13), cal = 1, loc = "Café Europa", people = guests),
                    ev("7", "Sam: client visit", at(today, 15), at(today, 16), cal = 2),
                    ev("3", "Mum's birthday", "${today.plusDays(2)}", "${today.plusDays(3)}", cal = 1, allDay = true),
                    ev("4", "Dentist", at(today.plusDays(3), 14, 30), at(today.plusDays(3), 15, 15)),
                    ev("5", "Climbing", at(today.plusDays(1), 18), at(today.plusDays(1), 20)),
                    ev("6", "Weekend in Aarhus", "${today.plusDays(8)}", "${today.plusDays(10)}", cal = 1, allDay = true),
                ),
            ),
        )
    }

    private fun shoot(name: String, mode: ThemeMode = ThemeMode.Auto, tab: Tab = Tab.Today, editTask: Long = 0) {
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            TuduTheme(mode, Tudu.prefs.highlighter.value) {
                TuduAppForShots(tab, editTask)
            }
        }
        compose.waitForIdle()
        if (editTask != 0L) captureScreenRoboImage("$dir/$name.png") else compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    @Test fun today() = shoot("today")
    @Test @Config(qualifiers = "+night") fun todayDark() = shoot("today-dark", ThemeMode.Auto)
    @Test fun week() = shoot("week", tab = Tab.Week)
    @Test fun plantsTab() = shoot("more-tab-open", tab = Tab.Plants)

    /** Today's page scrolled down to Someday, where undated tasks wait. */
    @Test fun someday() {
        Tudu.prefs.setTheme(ThemeMode.Auto)
        compose.setContent { TuduTheme(ThemeMode.Auto, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0) } }
        compose.waitForIdle()
        compose.onNode(hasScrollToNodeAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasText("Ideas for the birthday"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/today-someday.png")
    }

    @Test fun moreSheet() {
        Tudu.prefs.setTheme(ThemeMode.Auto)
        compose.setContent { TuduTheme(ThemeMode.Auto, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0) } }
        compose.waitForIdle()
        compose.onNodeWithText("More").performClick()
        compose.waitForIdle()
        captureScreenRoboImage("$dir/more-sheet.png")
        // Picking one closes the sheet and opens the tab.
        compose.onNodeWithText("Goals").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Choose which tabs to show").assertDoesNotExist()
    }

    @Test fun tabSettings() {
        Tudu.prefs.setHiddenTabs(setOf("plants", "prepare"), changed = false)
        Tudu.prefs.setTheme(ThemeMode.Auto)
        compose.setContent { TuduTheme(ThemeMode.Auto, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0) } }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitForIdle()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Tabs"))
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/settings-tabs.png")
    }

    @Test fun fewTabs() {
        Tudu.prefs.setHiddenTabs(setOf("week", "projects", "plants", "prepare", "chat", "gather", "wishes"), changed = false)
        shoot("few-tabs")
    }

    @Test fun tabsSplit() {
        val (bar, more) = io.github.mikamakescode.tudu.ui.splitTabs(emptySet())
        org.junit.Assert.assertEquals(listOf(Tab.Today, Tab.Week, Tab.Calendar, Tab.Projects), bar)
        org.junit.Assert.assertEquals(Tab.entries.drop(4), more)
        // Five or fewer need no More, and Today can't go.
        val few = io.github.mikamakescode.tudu.ui.splitTabs(setOf("today", "week", "projects", "kitchen", "plants", "cleaning", "organizer", "workouts", "prepare", "gather", "wishes"))
        org.junit.Assert.assertEquals(listOf(Tab.Today, Tab.Calendar, Tab.Goals, Tab.Journal, Tab.Notes) to emptyList<Tab>(), few)
    }

    @Test fun projects() = shoot("projects", tab = Tab.Projects)
    @Test fun editor() = shoot("editor", editTask = 2)
    @Test fun calendar() = shoot("calendar", tab = Tab.Calendar)
    @Test @Config(qualifiers = "+night") fun calendarDark() = shoot("calendar-dark", ThemeMode.Auto, tab = Tab.Calendar)

    @Test fun todayBlack() = shoot("today-black", ThemeMode.Black)
    @Test fun weekBlack() = shoot("week-black", ThemeMode.Black, tab = Tab.Week)
    @Test fun calendarBlack() = shoot("calendar-black", ThemeMode.Black, tab = Tab.Calendar)

    @Test fun todaySteampunk() = shoot("today-steampunk", ThemeMode.Steampunk)
    @Test fun weekSteampunk() = shoot("week-steampunk", ThemeMode.Steampunk, tab = Tab.Week)
    @Test fun todayMoonstone() = shoot("today-moonstone", ThemeMode.Moonstone)

    /** Looks with tab pictures of their own: every tab has one, and Pigeon Post too. */
    @Test fun iconPacks() {
        val keys = Tab.entries.map { it.key }.toSet()
        io.github.mikamakescode.tudu.ui.ICON_PACKS.forEach { (look, icons) ->
            org.junit.Assert.assertEquals("$look", keys + "chat", icons.keys)
        }
    }

    private fun moreSheet(look: ThemeMode) {
        Tudu.prefs.setTheme(look)
        compose.setContent { TuduTheme(look, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0) } }
        compose.waitForIdle()
        compose.onNodeWithText("More").performClick()
        compose.waitForIdle()
        captureScreenRoboImage("$dir/more-${look.name.lowercase()}.png")
    }
    @Test fun moreSteampunk() = moreSheet(ThemeMode.Steampunk)
    @Test fun moreCat() = moreSheet(ThemeMode.Cat)
    @Test fun moreGoose() = moreSheet(ThemeMode.Goose)
    @Test fun moreSummer() = moreSheet(ThemeMode.Summer)
    @Test fun moreBeach() = moreSheet(ThemeMode.Beach)
    @Test fun moreSpring() = moreSheet(ThemeMode.Spring)
    @Test fun moreFall() = moreSheet(ThemeMode.Fall)
    @Test fun moreSnow() = moreSheet(ThemeMode.Snow)
    @Test fun moreChristmas() = moreSheet(ThemeMode.Christmas)
    @Test fun moreBlack() = moreSheet(ThemeMode.Black)
    @Test fun moreMoonstone() = moreSheet(ThemeMode.Moonstone)

    @Test fun todayAnalogue() = shoot("today-analogue", ThemeMode.Analogue)
    @Test fun weekAnalogue() = shoot("week-analogue", ThemeMode.Analogue, tab = Tab.Week)
    @Test fun calendarAnalogue() = shoot("calendar-analogue", ThemeMode.Analogue, tab = Tab.Calendar)

    @Test fun todayBotanical() = shoot("today-botanical", ThemeMode.Botanical)
    @Test fun weekBotanical() = shoot("week-botanical", ThemeMode.Botanical, tab = Tab.Week)
    @Test fun calendarBotanical() = shoot("calendar-botanical", ThemeMode.Botanical, tab = Tab.Calendar)
    @Test @Config(qualifiers = "+night") fun todayBotanicalNight() = shoot("today-botanical-night", ThemeMode.Botanical)

    /** The looks with a garland and a figure at the end of the page, light and dark. */
    @Test fun todayGoose() = shoot("mascot-goose", ThemeMode.Goose)
    @Test @Config(qualifiers = "+night") fun todayGooseNight() = shoot("mascot-goose-night", ThemeMode.Goose)
    @Test fun todayCat() = shoot("mascot-cat", ThemeMode.Cat)
    @Test @Config(qualifiers = "+night") fun todayCatNight() = shoot("mascot-cat-night", ThemeMode.Cat)
    @Test fun todayChristmas() = shoot("mascot-christmas", ThemeMode.Christmas)
    @Test @Config(qualifiers = "+night") fun todayChristmasNight() = shoot("mascot-christmas-night", ThemeMode.Christmas)

    /** Short pages: the figure stands on the bottom of the screen, doing what the page is about. */
    @Test fun journalCat() = shoot("mascot-cat-journal", ThemeMode.Cat, tab = Tab.Journal)
    @Test @Config(qualifiers = "+night") fun workoutsGoose() = shoot("mascot-goose-workouts", ThemeMode.Goose, tab = Tab.Workouts)
    @Test @Config(qualifiers = "+night") fun wishesChristmas() = shoot("mascot-christmas-wishes", ThemeMode.Christmas, tab = Tab.Wishes)

    /** Scrolled to the end: the figure has room of its own below the last line. */
    private fun end(name: String, mode: ThemeMode) {
        Tudu.prefs.setTheme(mode)
        compose.setContent { TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0) } }
        compose.waitForIdle()
        repeat(4) { compose.onRoot().performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.1f) }; compose.waitForIdle() }
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }
    @Test fun todayStargazer() = shoot("stargazer-today", ThemeMode.Night)
    @Test fun projectsStargazer() = shoot("stargazer-projects", ThemeMode.Night, tab = Tab.Projects)
    @Test fun calendarStargazer() = shoot("stargazer-calendar", ThemeMode.Night, tab = Tab.Calendar)
    @Test fun endStargazer() = end("stargazer-end", ThemeMode.Night)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletStargazer() = shoot("tablet-stargazer", ThemeMode.Night)
    @Test fun endGoose() = end("mascot-goose-end", ThemeMode.Goose)
    @Test @Config(qualifiers = "+night") fun endCat() = end("mascot-cat-end", ThemeMode.Cat)
    @Test @Config(qualifiers = "+night") fun endChristmas() = end("mascot-christmas-end", ThemeMode.Christmas)
    /** The embroidered border, always dark. */
    @Test fun todaySpring() = shoot("spring-today", ThemeMode.Spring)
    @Test fun endSpring() = end("spring-end", ThemeMode.Spring)
    @Test fun wishesSpring() = shoot("spring-wishes", ThemeMode.Spring, tab = Tab.Wishes)
    @Test fun projectsSpring() = shoot("spring-projects", ThemeMode.Spring, tab = Tab.Projects)
    @Test fun calendarSpring() = shoot("spring-calendar", ThemeMode.Spring, tab = Tab.Calendar)
    @Test fun plantsSpring() = shoot("spring-plants", ThemeMode.Spring, tab = Tab.Plants)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletSpring() = end("tablet-spring", ThemeMode.Spring)
    /** The stained glass, always dark too, and joined all the way round. */
    @Test fun todaySummer() = shoot("summer-today", ThemeMode.Summer)
    @Test fun endSummer() = end("summer-end", ThemeMode.Summer)
    @Test fun wishesSummer() = shoot("summer-wishes", ThemeMode.Summer, tab = Tab.Wishes)
    @Test fun calendarSummer() = shoot("summer-calendar", ThemeMode.Summer, tab = Tab.Calendar)
    @Test fun plantsSummer() = shoot("summer-plants", ThemeMode.Summer, tab = Tab.Plants)
    @Test fun weekSummer() = shoot("summer-week", ThemeMode.Summer, tab = Tab.Week)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletSummer() = end("tablet-summer", ThemeMode.Summer)
    /** The mosaic of sea glass, made the same way. */
    @Test fun todayBeach() = shoot("beach-today", ThemeMode.Beach)
    @Test fun endBeach() = end("beach-end", ThemeMode.Beach)
    @Test fun calendarBeach() = shoot("beach-calendar", ThemeMode.Beach, tab = Tab.Calendar)
    @Test fun weekBeach() = shoot("beach-week", ThemeMode.Beach, tab = Tab.Week)
    /** The manuscript border, made the same way. */
    @Test fun todayFall() = shoot("fall-today", ThemeMode.Fall)
    @Test fun endFall() = end("fall-end", ThemeMode.Fall)
    @Test fun calendarFall() = shoot("fall-calendar", ThemeMode.Fall, tab = Tab.Calendar)
    @Test fun weekFall() = shoot("fall-week", ThemeMode.Fall, tab = Tab.Week)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletFall() = end("tablet-fall", ThemeMode.Fall)
    /** The garland of glass, made the same way. */
    @Test fun todaySnow() = shoot("snow-today", ThemeMode.Snow)
    @Test fun endSnow() = end("snow-end", ThemeMode.Snow)
    @Test fun calendarSnow() = shoot("snow-calendar", ThemeMode.Snow, tab = Tab.Calendar)
    @Test fun weekSnow() = shoot("snow-week", ThemeMode.Snow, tab = Tab.Week)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletSnow() = end("tablet-snow", ThemeMode.Snow)
    /** Fireworks and glitter, made the same way. */
    @Test fun todayNewYear() = shoot("newyear-today", ThemeMode.NewYear)
    @Test fun endNewYear() = end("newyear-end", ThemeMode.NewYear)
    @Test fun calendarNewYear() = shoot("newyear-calendar", ThemeMode.NewYear, tab = Tab.Calendar)
    @Test fun weekNewYear() = shoot("newyear-week", ThemeMode.NewYear, tab = Tab.Week)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletNewYear() = end("tablet-newyear", ThemeMode.NewYear)
    /** Summer flowers on teal, made the same way. */
    @Test fun todayHummingbird() = shoot("hummingbird-today", ThemeMode.Hummingbird)
    @Test fun endHummingbird() = end("hummingbird-end", ThemeMode.Hummingbird)
    @Test fun calendarHummingbird() = shoot("hummingbird-calendar", ThemeMode.Hummingbird, tab = Tab.Calendar)
    @Test fun weekHummingbird() = shoot("hummingbird-week", ThemeMode.Hummingbird, tab = Tab.Week)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletHummingbird() = end("tablet-hummingbird", ThemeMode.Hummingbird)
    /** A village in cut paper, made the same way. */
    @Test fun todayVillage() = shoot("village-today", ThemeMode.Village)
    @Test fun endVillage() = end("village-end", ThemeMode.Village)
    @Test fun calendarVillage() = shoot("village-calendar", ThemeMode.Village, tab = Tab.Calendar)
    @Test fun weekVillage() = shoot("village-week", ThemeMode.Village, tab = Tab.Week)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletVillage() = end("tablet-village", ThemeMode.Village)
    /** Wool on dark brown, made the same way. */
    @Test fun todayCozy() = shoot("cozy-today", ThemeMode.Cozy)
    @Test fun endCozy() = end("cozy-end", ThemeMode.Cozy)
    @Test fun calendarCozy() = shoot("cozy-calendar", ThemeMode.Cozy, tab = Tab.Calendar)
    @Test fun weekCozy() = shoot("cozy-week", ThemeMode.Cozy, tab = Tab.Week)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletCozy() = end("tablet-cozy", ThemeMode.Cozy)
    /** An old greenhouse with string lights, made the same way. */
    @Test fun todayGreenhouse() = shoot("greenhouse-today", ThemeMode.Greenhouse)
    @Test fun endGreenhouse() = end("greenhouse-end", ThemeMode.Greenhouse)
    @Test fun calendarGreenhouse() = shoot("greenhouse-calendar", ThemeMode.Greenhouse, tab = Tab.Calendar)
    @Test fun weekGreenhouse() = shoot("greenhouse-week", ThemeMode.Greenhouse, tab = Tab.Week)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletGreenhouse() = end("tablet-greenhouse", ThemeMode.Greenhouse)
    /** A gingerbread town, made the same way. */
    @Test fun todayGingerbread() = shoot("gingerbread-today", ThemeMode.Gingerbread)
    @Test fun endGingerbread() = end("gingerbread-end", ThemeMode.Gingerbread)
    @Test fun calendarGingerbread() = shoot("gingerbread-calendar", ThemeMode.Gingerbread, tab = Tab.Calendar)
    @Test fun weekGingerbread() = shoot("gingerbread-week", ThemeMode.Gingerbread, tab = Tab.Week)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletGingerbread() = end("tablet-gingerbread", ThemeMode.Gingerbread)
    /** Burrows under the snow, made the same way. */
    @Test fun todayBurrow() = shoot("burrow-today", ThemeMode.Burrow)
    @Test fun endBurrow() = end("burrow-end", ThemeMode.Burrow)
    @Test fun calendarBurrow() = shoot("burrow-calendar", ThemeMode.Burrow, tab = Tab.Calendar)
    @Test fun weekBurrow() = shoot("burrow-week", ThemeMode.Burrow, tab = Tab.Week)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletBurrow() = end("tablet-burrow", ThemeMode.Burrow)
    /** Painted porcelain, made the same way. On a dark phone, because it stays light there. */
    @Test @Config(qualifiers = "+night") fun todayPorcelain() = shoot("porcelain-today", ThemeMode.Porcelain)
    @Test fun endPorcelain() = end("porcelain-end", ThemeMode.Porcelain)
    @Test fun calendarPorcelain() = shoot("porcelain-calendar", ThemeMode.Porcelain, tab = Tab.Calendar)
    @Test fun weekPorcelain() = shoot("porcelain-week", ThemeMode.Porcelain, tab = Tab.Week)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletPorcelain() = end("tablet-porcelain", ThemeMode.Porcelain)
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletGoose() {
        shoot("tablet-goose", ThemeMode.Goose)
    }
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletCat() {
        shoot("tablet-cat", ThemeMode.Cat)
    }
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    @Test fun tabletBeach() = end("tablet-beach", ThemeMode.Beach)
    @Test fun projectsGoose() = shoot("projects-goose", ThemeMode.Goose, tab = Tab.Projects)

    /** Analogue stays light on a phone that is dark; the themes with a mascot follow it. */
    @Test @Config(qualifiers = "+night") fun lightOnADarkPhone() {
        var dark: Map<ThemeMode, Boolean> = emptyMap()
        compose.setContent { dark = ThemeMode.entries.associateWith { io.github.mikamakescode.tudu.ui.isDark(it) } }
        compose.waitForIdle()
        org.junit.Assert.assertEquals(
            setOf(
                ThemeMode.Auto, ThemeMode.Dark, ThemeMode.Botanical, ThemeMode.Black, ThemeMode.Steampunk, ThemeMode.Moonstone, ThemeMode.Night, ThemeMode.Spring, ThemeMode.Summer, ThemeMode.Beach, ThemeMode.Fall, ThemeMode.Snow,
                ThemeMode.Goose, ThemeMode.Cat, ThemeMode.Christmas, ThemeMode.NewYear, ThemeMode.Hummingbird, ThemeMode.Village, ThemeMode.Cozy, ThemeMode.Greenhouse, ThemeMode.Gingerbread, ThemeMode.Burrow,
            ),
            dark.filterValues { it }.keys,
        )
    }
    /** The theme picker in Settings. The small pictures load on their own thread, so it waits for those. */
    private fun picker(name: String, mode: ThemeMode) {
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            val now by Tudu.prefs.theme.collectAsState()
            TuduTheme(now, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0) }
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Settings").performClick()
        repeat(10) { Thread.sleep(100); compose.waitForIdle() }
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }
    @Test @Config(qualifiers = "w411dp-h1500dp-xhdpi") fun themesLight() {
        picker("themes-light", ThemeMode.Cat)
        compose.onNodeWithText("Dark").performClick()
        compose.waitForIdle()
        org.junit.Assert.assertEquals(ThemeMode.Dark, Tudu.prefs.theme.value)
    }
    @Test @Config(qualifiers = "w411dp-h1500dp-xhdpi") fun themesDark() = picker("themes-dark", ThemeMode.Dark)

    /** Light and dark were a choice next to the theme for a while: the planner keeps it, themes with a picture are light again. */
    @Test fun savedThemes() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fun opened(theme: String?, tone: String?): ThemeMode {
            context.getSharedPreferences("tudu", 0).edit().putString("theme", theme).putString("tone", tone).commit()
            return io.github.mikamakescode.tudu.data.Prefs(context).theme.value
        }
        org.junit.Assert.assertEquals(ThemeMode.Auto, opened(null, null))
        org.junit.Assert.assertEquals(ThemeMode.Dark, opened("Dark", null))
        org.junit.Assert.assertEquals(ThemeMode.Dark, opened("Planner", "Dark"))
        org.junit.Assert.assertEquals(ThemeMode.Light, opened("Dark", "Light"))
        org.junit.Assert.assertEquals(ThemeMode.Auto, opened("Planner", null))
        org.junit.Assert.assertEquals(ThemeMode.Goose, opened("Goose", "Dark"))
        val prefs = io.github.mikamakescode.tudu.data.Prefs(context)
        prefs.setTheme(ThemeMode.Light)
        org.junit.Assert.assertEquals(ThemeMode.Light, io.github.mikamakescode.tudu.data.Prefs(context).theme.value)
    }

    /** Holding "Buy wood screws" and dragging it up to today. */
    @Test fun weekDrag() {
        Tudu.prefs.setTheme(ThemeMode.Auto)
        compose.setContent {
            TuduTheme(ThemeMode.Auto, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Week, 0) }
        }
        compose.waitForIdle()
        // On Sundays tomorrow is already next week, so drag yesterday's task instead.
        val name = if (Dates.today().dayOfWeek == java.time.DayOfWeek.SUNDAY) "Order paint samples" else "Buy wood screws"
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name))
        compose.waitForIdle()
        compose.onNodeWithText(name).performTouchInput {
            down(center)
            advanceEventTime(1000)
            moveBy(Offset(0f, -40f))
            advanceEventTime(50)
            moveBy(Offset(0f, -260f))
            advanceEventTime(50)
        }
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().captureRoboImage("$dir/week-drag.png")
    }

    /** Holding a task in Today and dragging it to the top saves the new order. */
    @Test fun todayReorder() {
        // Saving the order syncs, and with no server that hands over to WorkManager.
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(ApplicationProvider.getApplicationContext())
        // No running timer, so the task's title shows only once (not also in the timer bar).
        Tudu.store.seed(Tudu.store.data.value.let { d -> d.copy(tasks = d.tasks.map { it.copy(timer_started_at = null) }) })
        Tudu.prefs.setTheme(ThemeMode.Auto)
        compose.setContent {
            TuduTheme(ThemeMode.Auto, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0) }
        }
        compose.waitForIdle()
        // The day's list (the pager around it scrolls sideways).
        // Scroll past the report: held near the bottom edge, the list would scroll by itself.
        compose.onNode(hasScrollToNodeAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasText("Water the plants"))
        compose.waitForIdle()
        val top = compose.onNodeWithText("Morning run").fetchSemanticsNode().boundsInRoot.top
        val report = compose.onNodeWithText("Write the quarterly report").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("Write the quarterly report").performTouchInput {
            down(center)
            advanceEventTime(1000)
            moveBy(Offset(0f, -20f))
            advanceEventTime(50)
            moveBy(Offset(0f, top - report.center.y + 20f - 10f))
            advanceEventTime(50)
        }
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().captureRoboImage("$dir/today-reorder.png")
        compose.onRoot().performTouchInput { up() }
        compose.waitForIdle()
        val order = Tudu.store.data.value.tasks.associate { it.id to it.sort_order }
        org.junit.Assert.assertEquals("sort orders: $order", listOf(1.0, 2.0, 3.0), listOf(order[3L], order[1L], order[2L]))
    }

    @Test fun morningSummaryText() {
        val list = io.github.mikamakescode.tudu.widget.TodayList.of(Tudu.store.data.value, Tudu.calendar.state.value, true, emptySet())
        val (title, lines) = io.github.mikamakescode.tudu.reminders.Morning.content(list)
        org.junit.Assert.assertEquals(Dates.dayName(Dates.today()) + ": 3 appointments and 4 tasks", title)
        org.junit.Assert.assertEquals(7, lines.size)
        java.io.File("$dir/morning-summary.txt").apply { parentFile?.mkdirs() }.writeText((listOf(title) + lines).joinToString("\n"))
    }

    private fun sheet(name: String, edit: EventEdit) {
        Tudu.prefs.setTheme(ThemeMode.Auto)
        compose.setContent {
            TuduTheme(ThemeMode.Auto, Tudu.prefs.highlighter.value) {
                EventEditor(edit, Tudu.calendar.state.value, onAddTask = { _, _, _, _ -> }) {}
            }
        }
        compose.waitForIdle()
        captureScreenRoboImage("$dir/$name.png")
    }

    @Test fun eventGuests() = sheet("event-guests", EventEdit.Existing(Tudu.calendar.state.value.events.first { it.id == "2" }))
    @Test fun eventShared() = sheet("event-shared", EventEdit.Existing(Tudu.calendar.state.value.events.first { it.id == "7" }))
    @Test fun newTask() = sheet("new-task", EventEdit.New(Dates.today(), task = true))
    @Test fun newChoice() = sheet("new-appointment", EventEdit.New(Dates.today()))

    @Test fun login() {
        compose.setContent {
            TuduTheme(ThemeMode.Auto, Tudu.prefs.highlighter.value) {
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) { LoginScreen {} }
            }
        }
        compose.onRoot().captureRoboImage("$dir/login.png")
    }
}

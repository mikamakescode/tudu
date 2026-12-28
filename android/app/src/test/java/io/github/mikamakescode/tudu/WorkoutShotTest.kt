package io.github.mikamakescode.tudu

import androidx.compose.ui.test.ExperimentalTestApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.Api
import io.github.mikamakescode.tudu.data.DONE
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.ExercisePoint
import io.github.mikamakescode.tudu.data.ExerciseProgress
import io.github.mikamakescode.tudu.data.KindProgress
import io.github.mikamakescode.tudu.data.KindWeek
import io.github.mikamakescode.tudu.data.LastTime
import io.github.mikamakescode.tudu.data.Routine
import io.github.mikamakescode.tudu.data.RoutineExercise
import io.github.mikamakescode.tudu.data.SKIPPED
import io.github.mikamakescode.tudu.data.STARTED
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.TIME
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.Workout
import io.github.mikamakescode.tudu.data.WorkoutKind
import io.github.mikamakescode.tudu.data.WorkoutPlace
import io.github.mikamakescode.tudu.data.WorkoutProgress
import io.github.mikamakescode.tudu.data.WorkoutSet
import io.github.mikamakescode.tudu.data.WorkoutState
import io.github.mikamakescode.tudu.data.NOTHING
import io.github.mikamakescode.tudu.data.SuggestAsk
import io.github.mikamakescode.tudu.data.WorkoutAbout
import io.github.mikamakescode.tudu.data.WorkoutSuggestion
import io.github.mikamakescode.tudu.data.Workouts
import io.github.mikamakescode.tudu.data.json
import io.github.mikamakescode.tudu.data.setsText
import io.github.mikamakescode.tudu.ui.SuggestScreen
import io.github.mikamakescode.tudu.ui.TuduTheme
import io.github.mikamakescode.tudu.ui.readNumber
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Workouts: pictures (saved to app/build/screenshots/workouts), and writing without a connection. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h1900dp-xhdpi")
@OptIn(ExperimentalRoborazziApi::class, ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class WorkoutShotTest {
    // Answers from the test server are taken up on the test's own thread. By default they carry on where they arrive,
    // on a network thread, which now and then changed the page while it was being drawn.
    @get:Rule val compose = createComposeRule(StandardTestDispatcher())

    private val today = LocalDate.now()
    private val monday = Dates.weekStart(today)
    private val strength = "1-$today"
    private fun ago(n: Long) = today.minusDays(n).toString()

    private val state = WorkoutState(
        routines = listOf(
            Routine(1, "Strength A", days = "024", minutes = 40, note = "Rest a minute between sets.", exercises = listOf(
                RoutineExercise("Goblet squat", reps = 8, weight = 16.0, note = "Chest up, slow down."),
                RoutineExercise("One-arm row", reps = 10, weight = 12.0),
                RoutineExercise("Plank", TIME, 2, seconds = 30),
            )),
            Routine(2, "Evening run", kind = "run", days = "15", metres = 4000),
            Routine(3, "Beat Saber", kind = "vr", minutes = 30),
            Routine(4, "Yoga with Adriene", kind = "yoga", days = "6", minutes = 25, link = "https://www.youtube.com/"),
        ),
        plan = listOf(
            WorkoutPlace("2-${ago(2)}", 2, ago(2), ago(2), name = "Evening run", kind = "run", missed = true),
            WorkoutPlace(strength, 1, "$today", "$today", name = "Strength A"),
            WorkoutPlace("3-$today", 3, "$today", "$today", name = "Beat Saber", kind = "vr"),
            WorkoutPlace("4-${today.plusDays(1)}", 4, "${today.plusDays(1)}", "${today.plusDays(1)}", name = "Yoga with Adriene", kind = "yoga"),
        ),
        last_exercises = mapOf(
            "goblet squat" to listOf(LastTime("a", ago(3), sets = List(3) { WorkoutSet(8, 18.5, done = true) })),
            "one-arm row" to listOf(LastTime("a", ago(3), sets = listOf(WorkoutSet(10, 14.0, done = true), WorkoutSet(8, 12.0, done = true)))),
        ),
        last_routines = mapOf("1" to listOf(LastTime("a", ago(3), seconds = 2400)), "2" to listOf(LastTime("b", ago(5), seconds = 1500, metres = 4000))),
        ai = true,
    )
    private val progress = WorkoutProgress(
        exercises = listOf(ExerciseProgress("Goblet squat", points = listOf(16.0, 16.0, 18.0, 18.5).mapIndexed { i, w -> ExercisePoint(ago(24L - 7 * i), w, 8) })),
        kinds = listOf(KindProgress("run", 6, 9000, 24000, List(12) { KindWeek("${monday.minusWeeks(11L - it)}", if (it > 5) 1 else 0, if (it > 5) 1500 else 0, if (it > 5) 3000 + it * 200 else 0) })),
    )

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Workouts.clear()
        Tudu.prefs.server = "http://127.0.0.1:1"
        // Nothing is sent, so Android's background work isn't needed here.
        Tudu.prefs.token = ""
        Tudu.store.seed(Snapshot(lastSync = System.currentTimeMillis()))
        Workouts.set(state)
    }

    private fun show(tab: Tab, mode: ThemeMode = ThemeMode.Planner, page: String? = null) {
        Tudu.prefs.setTheme(mode)
        compose.setContent { TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0, workout = page) } }
        compose.waitForIdle()
    }

    private fun shoot(name: String) = compose.onRoot().captureRoboImage("build/screenshots/workouts/$name.png")

    @Test fun front() = MockWebServer().use { server ->
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/api/workouts/progress" -> MockResponse().setBody(json.encodeToString(WorkoutProgress.serializer(), progress))
                "/api/workouts" -> MockResponse().setBody(json.encodeToString(WorkoutState.serializer(), state))
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        Tudu.prefs.server = server.url("/").toString()
        show(Tab.Workouts)
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Progress")).fetchSemanticsNodes().isNotEmpty() }
        shoot("workouts")
    }

    @Test @Config(qualifiers = "+night") fun workoutDark() { show(Tab.Workouts, ThemeMode.Planner, strength); shoot("workout-dark") }
    @Test fun run() { show(Tab.Workouts, page = "2-${ago(2)}"); shoot("run") }
    @Test fun newRoutine() {
        show(Tab.Workouts, page = "routine:0")
        compose.onNodeWithText("🤸 Rebounder", substring = true).performClick()
        compose.waitForIdle()
        shoot("new-routine")
    }
    @Test fun ask() { show(Tab.Workouts, page = "suggest"); shoot("suggest") }
    @Test fun suggested() {
        val found = WorkoutSuggestion("Two easy days to begin with.", listOf(state.routines[0].copy(id = 0), Routine.blank(WorkoutKind.Rebounder).copy(days = "3")))
        compose.setContent { TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) { SuggestScreen(Tudu.store.status.value, 0, {}, found) } }
        shoot("suggested")
        compose.onNodeWithText("Add these 2").assertIsDisplayed()
    }

    @Test fun optionsAreSentAndRemembered() = MockWebServer().use { server ->
        val asked = java.util.concurrent.ConcurrentHashMap<String, String>()
        val plan = WorkoutSuggestion("Two easy days.", listOf(state.routines[0].copy(id = 0), Routine.blank(WorkoutKind.Rebounder).copy(days = "3")))
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked[request.path!!] = request.body.readUtf8()
                return when (request.path) {
                    "/api/workouts/suggest" -> MockResponse().setBody(json.encodeToString(WorkoutSuggestion.serializer(), plan))
                    "/api/workouts/suggest/swap" -> MockResponse().setBody(json.encodeToString(Routine.serializer(), plan.routines[0].copy(name = "Strength B")))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        Tudu.prefs.server = server.url("/").toString()
        Workouts.set(state.copy(about = WorkoutAbout(mapOf("run" to "some"), listOf(NOTHING), listOf("knees"))))
        show(Tab.Workouts, page = "suggest")
        fun tap(text: String) { compose.onNodeWithText(text).performClick(); compose.waitForIdle() }
        listOf("🏋️ Strength", "🏃 Run", "Get stronger", "Gentle", "Dumbbells", "Mat", "Back").forEach(::tap)
        // The level of running is already filled in; this is the one for strength, which comes first.
        compose.onAllNodes(hasText("New to it"))[0].performClick()
        compose.waitForIdle()
        shoot("suggest-options")
        compose.onAllNodes(hasText("Suggest a plan")).onLast().performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Add these 2")).fetchSemanticsNodes().isNotEmpty() }
        val ask = asked.getValue("/api/workouts/suggest")
        val about = WorkoutAbout(mapOf("run" to "some", "strength" to "new"), listOf("dumbbells", "mat"), listOf("knees", "back"))
        assertEquals(SuggestAsk(listOf("strength", "run"), listOf("strength"), effort = "gentle", about = about), json.decodeFromString(SuggestAsk.serializer(), ask))
        assertEquals(about, Workouts.state.value.about)

        compose.onAllNodes(hasText("Swap this one"))[0].performClick()
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Strength B")).fetchSemanticsNodes().isNotEmpty() }
        val swap = asked.getValue("/api/workouts/suggest/swap")
        assertTrue(swap, "\"index\":0" in swap && "\"First bounces\"" in swap && "\"easy_on\":[\"knees\",\"back\"]" in swap)
        shoot("suggested-swapped")
    }

    @Test fun tickASet() {
        show(Tab.Workouts, page = strength)
        compose.onNodeWithContentDescription("Goblet squat, set 1 done").performClick()
        compose.waitForIdle()
        shoot("workout")
        val w = Workouts.unsent.value.getValue(strength)
        assertEquals(STARTED, w.status)
        assertEquals(WorkoutSet(8, 18.5, 0, true), w.exercises[0].sets[0])
        assertFalse(w.exercises[0].sets[1].done)
        compose.onNodeWithText("✓ Done").performClick()
        compose.waitForIdle()
        // Ticking some leaves the others as not done.
        assertEquals(1, Workouts.unsent.value.getValue(strength).also { assertEquals(DONE, it.status) }.exercises.sumOf { e -> e.sets.count { it.done } })
    }

    @Test fun fromToday() {
        show(Tab.Today)
        shoot("today")
        compose.onNodeWithText("Skip").performClick()
        compose.waitForIdle()
        assertEquals(SKIPPED, Workouts.unsent.value.getValue("2-${ago(2)}").status)
        assertTrue(Workouts.state.value.missed.isEmpty())
        // No sets in this one, so it is ticked right here, with the time it was planned for.
        compose.onNodeWithText("✓ Done").performClick()
        compose.waitForIdle()
        assertEquals(1800, Workouts.unsent.value.getValue("3-$today").seconds)
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("Workouts · 1 of 2")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun movingKeepsThePlaceAndFillsInLater() {
        Workouts.write(Workouts.moved("2-${ago(2)}", today)!!)
        val place = Workouts.state.value.plan.first { it.uid == "2-${ago(2)}" }
        assertEquals("$today" to ago(2), place.day to place.planned_day)
        Workouts.write(Workouts.moved(strength, today.plusDays(1))!!)
        assertTrue(Workouts.unsent.value.getValue(strength).exercises.isEmpty())
        assertEquals(18.5, Workouts.open(strength)!!.exercises[0].sets[2].weight, 0.0)
        // Last time had two sets; the third is like the second.
        assertEquals(listOf(14.0, 12.0, 12.0), Workouts.open(strength)!!.exercises[1].sets.map { it.weight })
    }

    @Test fun words() {
        assertEquals(22.5, readNumber("22,5")!!, 0.0)
        assertEquals(1470.0, readNumber("24:30", minutes = true)!!, 0.0)
        assertEquals(1500.0, readNumber("25", minutes = true)!!, 0.0)
        assertNull(readNumber("abc"))
        assertEquals("3 sets of 8 reps", setsText(List(3) { WorkoutSet(8) }, "weight"))
        assertEquals("6:15 per km", Workout("a", day = "$today", name = "Run", kind = "run", seconds = 1500, metres = 4000).pace)
        assertEquals("3:04 per 100 m", Workout("a", day = "$today", name = "Swim", kind = "swim", seconds = 1470, metres = 800).pace)
        val all = Workouts.open(strength)!!.finished(today)
        assertTrue(all.exercises.all { e -> e.sets.all { it.done } })
    }

    @Test fun waitsForAConnection() = runBlocking {
        val done = Workouts.open(strength)!!.finished(today)
        Workouts.write(done)
        assertNotNull(Workouts.flush(Api({ "http://127.0.0.1:1" }, { "t" })))
        // An answer from before doesn't take it away, and neither does a restart.
        Workouts.set(state)
        Workouts.init(ApplicationProvider.getApplicationContext())
        assertEquals(DONE, Workouts.open(strength)!!.status)
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(json.encodeToString(WorkoutState.serializer(), state.with(done))))
            server.start()
            assertNull(Workouts.flush(Api({ server.url("/").toString() }, { "t" })))
            val put = server.takeRequest()
            assertEquals("PUT /api/workouts/log/$strength", "${put.method} ${put.path}")
            val body = put.body.readUtf8()
            assertFalse("\"uid\"" in body)
            assertTrue(body, "\"status\":\"done\"" in body && "\"weight\":18.5" in body)
        }
        assertTrue(Workouts.unsent.value.isEmpty())
    }
}

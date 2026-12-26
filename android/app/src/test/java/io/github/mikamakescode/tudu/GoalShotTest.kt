package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.Goal
import io.github.mikamakescode.tudu.data.GoalEvent
import io.github.mikamakescode.tudu.data.Goals
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.progressOf
import io.github.mikamakescode.tudu.ui.EmojiData
import io.github.mikamakescode.tudu.ui.EmojiPicker
import io.github.mikamakescode.tudu.ui.TuduTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Pictures of the Goals tab, project emoji and the emoji picker, saved to app/build/screenshots/goals. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class GoalShotTest {
    @get:Rule val compose = createComposeRule()

    private val dir = "build/screenshots/goals"
    private val today = LocalDate.now()

    private val tasks = listOf(
        Task(1, "Buy proper running shoes", goal_id = 1, done = true),
        Task(2, "Run 5 km without stopping", goal_id = 1, done = true),
        Task(3, "Sign up for the race", goal_id = 1, due_date = today.toString()),
        Task(4, "Run 10 km", goal_id = 1),
        Task(5, "Run 15 km", goal_id = 1),
        Task(6, "Make a starter", goal_id = 3),
        Task(7, "Water seedlings", project_id = 10, due_date = today.toString()),
        Task(9, "Pay the last bit", goal_id = 4, done = true),
        Task(12, "Sell the old bike", goal_id = 4, done = true),
        Task(8, "Plan the party 🎉 with :grey_cat:", due_date = today.toString()),
    )
    private val goals = listOf(
        Goal(1, "Run a half marathon", icon = "my:racehorse", why = "Feel strong again, and do the Copenhagen race.", target_date = today.plusDays(134).toString()),
        Goal(2, "Read 24 books", icon = "📚", kind = "number", target = 24.0, unit = "books", amount = 17.0, target_date = today.plusDays(12).toString()),
        Goal(3, "Learn to make sourdough", icon = "🍞"),
        Goal(4, "Pay off the car", icon = "🚗", status = "achieved", achieved_on = today.toString()),
    )

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        Tudu.store.seed(
            Snapshot(
                tasks = tasks,
                projects = listOf(
                    Project(10, "Garden", "#2e9e6a", icon = "my:house_with_garden"),
                    Project(11, "House move", "#8e5cc4", icon = "📦"),
                    Project(12, "Work", "#b0553a"),
                ),
                lastSync = System.currentTimeMillis(),
            ),
        )
        Goals.set(goals)
        Goals.history.value = mapOf(
            4L to listOf(
                GoalEvent(4, "achieved", "Goal achieved", "${today}T10:05:00Z", can_undo = true),
                GoalEvent(3, "ticked", "Ticked off “Pay the last bit”", "${today}T10:04:00Z", can_undo = true),
                GoalEvent(2, "unticked", "Unticked “Sell the old bike”", "${today}T09:00:00Z", undone = true),
                GoalEvent(1, "created", "Goal started", "${today.minusDays(40)}T09:00:00Z"),
            ),
        )
    }

    private fun shoot(name: String, tab: Tab, mode: ThemeMode = ThemeMode.Planner, goal: Long? = null) {
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0, goal = goal) }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    @Test fun goals() = shoot("goals", Tab.Goals)
    @Test @Config(qualifiers = "+night") fun goalsDark() = shoot("goals-dark", Tab.Goals, ThemeMode.Planner)
    @Test fun goalsAnalogue() = shoot("goals-analogue", Tab.Goals, ThemeMode.Analogue)
    @Test fun goal() = shoot("goal", Tab.Goals, goal = 1)
    @Test fun achievedGoal() {
        shoot("goal-achieved", Tab.Goals, goal = 4)
        compose.onAllNodesWithText("↶ Undo Achieved ▾").onFirst().performClick()
        compose.onNodeWithText("Only undo Achieved").assertExists()
        compose.onNodeWithText("Reset the whole goal").assertExists()
    }
    @Test fun deleteFromTheShelf() {
        shoot("goals-shelf", Tab.Goals)
        compose.onNodeWithContentDescription("Options for Pay off the car").performClick()
        compose.onNodeWithText("Reset the whole goal").assertExists()
        compose.onNodeWithText("Delete goal").performClick()
        compose.onNodeWithText("Delete with steps").assertExists()
    }
    @Test fun numberGoal() = shoot("goal-number", Tab.Goals, ThemeMode.Botanical, goal = 2)
    @Test fun projects() = shoot("projects", Tab.Projects)
    @Test fun today() = shoot("today", Tab.Today)

    @Test fun picker() {
        compose.setContent {
            TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) { EmojiPicker("📦", "Project emoji", onPick = {}, onDismiss = {}) }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/emoji-picker.png")
    }

    @Test fun progress() {
        assertEquals("2 of 5 steps", goals[0].progressOf(tasks).second)
        assertEquals(0.4f, goals[0].progressOf(tasks).first, 0.001f)
        assertEquals("17 of 24 books", goals[1].progressOf(tasks).second)
        assertEquals(1f, goals[3].progressOf(tasks).first, 0.001f)
    }

    @Test fun ownEmojiInText() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val parts = io.github.mikamakescode.tudu.ui.MyEmoji.split(ctx, "Plan the party 🎉 with :grey_cat: and :nope:")
        assertEquals(5, parts.size)
        assertEquals("tada", (parts[1] as io.github.mikamakescode.tudu.ui.MyEmoji.Item).id)
        assertEquals("grey_cat", (parts[3] as io.github.mikamakescode.tudu.ui.MyEmoji.Item).id)
        assertEquals(" and :nope:", parts[4])
        assertEquals("Party 🎉 time", io.github.mikamakescode.tudu.ui.MyEmoji.plainText(ctx, "Party :tada: time"))
    }

    @Test fun emojiGroups() {
        val groups = EmojiData.load(ApplicationProvider.getApplicationContext())
        assertEquals(
            listOf("My emoji", "Smileys & Emotion", "People & Body", "Animals & Nature", "Food & Drink", "Activities", "Travel & Places", "Objects", "Symbols", "Flags"),
            groups.map { it.name },
        )
        // The test machine's font decides how many can be drawn; the file has them all.
        assertTrue(groups.drop(1).sumOf { it.emoji.size } <= 1923)
        // Own emoji are pictures, always shown, and stored as "my:<id>".
        assertTrue(groups[0].emoji.isNotEmpty() && groups[0].emoji.all { it.char.startsWith("my:") })
    }
}

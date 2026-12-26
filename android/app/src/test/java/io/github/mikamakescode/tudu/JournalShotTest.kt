package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.Journal
import io.github.mikamakescode.tudu.data.JournalPage
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.journalPrompt
import io.github.mikamakescode.tudu.data.wordCount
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
import java.time.Instant
import java.time.LocalDate

/** Pictures of the Journal tab, saved to app/build/screenshots/journal. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class JournalShotTest {
    @get:Rule val compose = createComposeRule()

    private val dir = "build/screenshots/journal"
    private val today = LocalDate.now()
    private fun ago(n: Long) = today.minusDays(n).toString()

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        Tudu.store.seed(
            Snapshot(
                tasks = listOf(
                    Task(1, "Wrap presents", due_date = today.toString(), done = true, done_at = Instant.now().toString()),
                    Task(2, "Water the plants", due_date = today.toString(), done = true, done_at = Instant.now().toString()),
                ),
                lastSync = System.currentTimeMillis(),
            ),
        )
        Journal.clear()
        Journal.set(
            listOf(
                JournalPage(today.toString(), "🙂", "Wrapped all the presents this morning, then a long walk in the frost.\n\nThe journal tab is new today."),
                JournalPage(ago(2), "😄", "Christmas market with friends. Bought the little brass star for the tree."),
                JournalPage(ago(3), "😕", "Tired after work. Early night."),
                JournalPage(ago(5), "🙂", "Repotted the snake plant. The cat supervised."),
                JournalPage(ago(10), "😐", ""),
                JournalPage(today.minusYears(1).toString(), "😄", "First snow of the year! Walked to the lake and back."),
            ),
        )
    }

    private fun shoot(name: String, mode: ThemeMode = ThemeMode.Planner) {
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Journal, 0) }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    @Test fun journal() = shoot("journal")
    @Test @Config(qualifiers = "+night") fun journalDark() = shoot("journal-dark", ThemeMode.Planner)
    @Test fun journalAnalogue() = shoot("journal-analogue", ThemeMode.Analogue)
    @Test fun journalBotanical() = shoot("journal-botanical", ThemeMode.Botanical)

    @Test fun offlineWriting() {
        Journal.edit(today.toString(), "😢", "Rough day.")
        assertEquals("Rough day.", Journal.page(today.toString())?.text)
        assertTrue(today.toString() in Journal.unsent.value)
        // An empty page is taken off the list (and removed on the server when sent).
        Journal.edit(today.toString(), "", " ")
        assertEquals(null, Journal.page(today.toString()))
        Journal.clear()
        assertTrue(Journal.pages.value.isEmpty() && Journal.unsent.value.isEmpty())
    }

    @Test fun prompts() {
        assertEquals(journalPrompt("2026-12-20"), journalPrompt("2026-12-20"))
        assertTrue(journalPrompt("2026-12-20") != journalPrompt("2026-12-20", 1))
        assertEquals(4, wordCount("  one two\nthree   four "))
    }
}

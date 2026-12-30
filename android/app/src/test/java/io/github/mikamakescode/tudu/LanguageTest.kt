package io.github.mikamakescode.tudu

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.ui.TuduTheme
import org.junit.After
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
import java.util.Locale

/**
 * Tudu in another language, and the way back. The package named in instrumentedPackages doesn't
 * exist: it only makes Robolectric load the app's classes afresh for this test. Lists of texts are
 * made once, and would otherwise stay in Japanese for the other tests.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], instrumentedPackages = ["tudu.languagetest"], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class LanguageTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val before = Locale.getDefault()
    private var restarts = 0

    @Before fun japanese() {
        I18n.restart = { restarts++; I18n.load(it) }
        I18n.choose(context, "ja")
        Tudu.init(context, fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        Tudu.prefs.setHiddenTabs(emptySet(), changed = false)
        Tudu.store.seed(Snapshot(tasks = listOf(Task(1, "Call the plumber", due_date = "${Dates.today()}", due_time = "11:00")), lastSync = System.currentTimeMillis()))
    }

    @After fun back() {
        I18n.use(context, "en")
        Locale.setDefault(before)
    }

    private fun show() = compose.setContent { TuduTheme(ThemeMode.Light, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0) } }

    @Test fun textsAndDatesFollowTheLanguage() {
        assertEquals("タスクを追加", tr("Add a task"))
        assertEquals("3月4日", Dates.monthDay(LocalDate.of(2027, 3, 4)))
        I18n.use(context, "da")
        assertEquals("4. marts", Dates.monthDay(LocalDate.of(2027, 3, 4)))
        assertEquals("Torsdag", Dates.dayTitle(LocalDate.of(2027, 3, 4)))
        I18n.use(context, "en")
        assertEquals("March 4", Dates.monthDay(LocalDate.of(2027, 3, 4)))
    }

    @Test fun aMissingTranslationIsShownInEnglish() {
        assertEquals("Not in the lists: 2", tr("Not in the lists: {n}##test", "n" to 2))
    }

    @Test fun everyLanguageHasTheSameTexts() {
        val texts = I18n.LANGUAGES.drop(1).map { l ->
            context.assets.open("${l.code}.json").use { kotlinx.serialization.json.Json.decodeFromString<Map<String, String>>(it.readBytes().decodeToString()) }.keys
        }
        assertTrue(texts.all { it.size > 1000 && it == texts[0] })
    }

    @Test fun oopsLeadsBackToEnglish() {
        show()
        compose.onNodeWithText("Keep 日本語").assertIsDisplayed()
        compose.onRoot().captureRoboImage("build/screenshots/language-oops.png")
        compose.onNodeWithText("Oops! Back to English").performClick()
        assertEquals("en", I18n.lang)
        assertEquals(2, restarts)
        assertFalse(I18n.fresh.value)
    }

    @Test fun keepingItLeavesTheWayBackInSettings() {
        show()
        compose.onNodeWithText("Keep 日本語").performClick()
        compose.onNodeWithText("Oops! Back to English").assertDoesNotExist()
        I18n.load(context)
        assertFalse(I18n.fresh.value)
        compose.onNodeWithContentDescription("設定").performClick()
        compose.onNodeWithText("Oops! Back to English").assertIsDisplayed()
        compose.onNodeWithText("English").assertExists()
        compose.onRoot().captureRoboImage("build/screenshots/language-settings.png")
    }
}

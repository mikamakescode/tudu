package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.PrepText
import io.github.mikamakescode.tudu.data.Prepare
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.json
import io.github.mikamakescode.tudu.ui.TuduTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of the Preparedness tab, saved to app/build/screenshots/prepare. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class PrepareShotTest {
    @get:Rule val compose = createComposeRule()

    private val dir = "build/screenshots/prepare"

    /** A real answer from the server, for a household of two with a pet. */
    private val state: Prepare =
        json.decodeFromString(String(javaClass.classLoader!!.getResourceAsStream("prepare/state.json")!!.readBytes()))

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        Tudu.store.seed(Snapshot(lastSync = System.currentTimeMillis()))
        Tudu.prepare.seed(state)
    }

    private fun shoot(name: String, mode: ThemeMode = ThemeMode.Planner) {
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Prepared, 0) }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    @Test fun light() = shoot("prepared")
    @Test @Config(qualifiers = "+night") fun dark() = shoot("prepared-dark", ThemeMode.Planner)
    @Test fun analogue() = shoot("prepared-analogue", ThemeMode.Analogue)
    @Test fun botanical() = shoot("prepared-botanical", ThemeMode.Botanical)

    @Test fun parses() {
        assertEquals(18.0, state.sections.first { it.key == "water" }.items.first().target!!, 0.0)
        assertEquals("3 kg", PrepText.qty(3000.0, "g"))
        assertEquals("12 L", PrepText.qty(12.0, "L"))
        assertEquals("Every 3 months", PrepText.every(3))
    }
}

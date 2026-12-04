package io.github.mikamakescode.tudu

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.ui.TuduTheme
import io.github.mikamakescode.tudu.widget.TodayWidget
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of the home-screen widget and the quick add sheet, with the same sample day. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class WidgetShotTest {
    @get:Rule val compose = createComposeRule()

    private val dir = "build/screenshots"

    private fun seed() = ScreenshotTest().seed()

    @OptIn(ExperimentalGlanceApi::class)
    private fun shootWidget(name: String) = runBlocking {
        seed()
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val d = activity.resources.displayMetrics.density
        val views = TodayWidget().compose(activity, size = DpSize(340.dp, 380.dp))
        // A plain "wallpaper" behind it, like a home screen.
        val wall = FrameLayout(activity).apply {
            setBackgroundColor(if (name.contains("dark")) 0xFF2B3440.toInt() else 0xFF9DB4A0.toInt())
            setPadding((24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt(), (24 * d).toInt())
        }
        val host = FrameLayout(activity)
        wall.addView(host, FrameLayout.LayoutParams((340 * d).toInt(), (380 * d).toInt()))
        activity.setContentView(wall, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        host.addView(views.apply(activity, host))
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        wall.captureRoboImage("$dir/$name.png")
    }

    @Test fun widget() = shootWidget("widget")

    @Test @Config(qualifiers = "+night") fun widgetDark() = shootWidget("widget-dark")

    @Test fun quickAdd() {
        seed()
        compose.setContent {
            TuduTheme(ThemeMode.Light, Tudu.prefs.highlighter.value) {
                QuickAddSheet(onAdd = { _, _ -> }, onClose = {}, autoFocus = false)
            }
        }
        compose.onRoot().captureRoboImage("$dir/quick-add.png")
    }
}

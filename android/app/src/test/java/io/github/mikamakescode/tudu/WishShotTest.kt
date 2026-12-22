package io.github.mikamakescode.tudu

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.Wish
import io.github.mikamakescode.tudu.data.WishLink
import io.github.mikamakescode.tudu.data.WishList
import io.github.mikamakescode.tudu.data.Wishes
import io.github.mikamakescode.tudu.ui.TuduTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/** Pictures of the Wishes tab, saved to app/build/screenshots/wishes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class WishShotTest {
    @get:Rule val compose = createComposeRule()

    private val birthday = WishList(
        1, "Maja's birthday", day = "2027-02-06", note = "I wear size 39 socks and love everything green. No more mugs, please!",
        link = WishLink("abc", "/open/abc"),
        wishes = listOf(
            Wish(1, "Reading lamp", "For the chair by the window", "https://www.example.com/lamp", 499.0, "kr", favourite = true, image = "lamp"),
            Wish(2, "Warm socks", "Wool, not cotton", price = 89.0, currency = "kr", quantity = 3),
            Wish(3, "The Moomins cookbook", price = 249.95, currency = "kr"),
            Wish(4, "Garden gloves", received = true),
        ),
    )

    private fun lamp(): ByteArray {
        val b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(b).apply {
            drawColor(android.graphics.Color.WHITE)
            p.color = 0xFF8A5A2B.toInt()
            drawRect(143f, 140f, 157f, 250f, p)
            drawOval(95f, 238f, 205f, 264f, p)
            p.color = 0xFFD9A441.toInt()
            drawPath(android.graphics.Path().apply { moveTo(100f, 45f); lineTo(200f, 45f); lineTo(235f, 145f); lineTo(65f, 145f); close() }, p)
        }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        Tudu.store.seed(Snapshot(lastSync = System.currentTimeMillis()))
        Wishes.set(listOf(birthday, WishList(2, "New home", icon = "🏡")))
        Wishes.keep("lamp", lamp())
    }

    private fun shoot(name: String, mode: ThemeMode = ThemeMode.Light, list: Long? = null) {
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Wishes, 0, wishList = list) }
        }
        compose.waitForIdle()
        if (list != null) {
            // The picture is read in the background.
            Thread.sleep(500)
            compose.waitForIdle()
        }
        compose.onRoot().captureRoboImage("build/screenshots/wishes/$name.png")
    }

    @Test fun wishes() = shoot("wishes")
    @Test fun list() = shoot("list", list = 1)
    @Test fun listDark() = shoot("list-dark", ThemeMode.Dark, list = 1)
    @Test fun listAnalogue() = shoot("list-analogue", ThemeMode.Analogue, list = 1)

    @Test fun words() {
        assertEquals("499 kr · example.com", birthday.wishes[0].facts)
        assertEquals("", Wish(9, "A walk").facts)
        assertEquals(listOf("Garden gloves"), birthday.got.map { it.title })
        assertEquals("https://tudu.example.com/open/abc", birthday.address("tudu.example.com/"))
        assertEquals("https://guests.example.org/open/abc", birthday.copy(link = WishLink("abc", "https://guests.example.org/open/abc")).address("x"))
        assertEquals(null, birthday.copy(link = null).address("x"))
    }
}

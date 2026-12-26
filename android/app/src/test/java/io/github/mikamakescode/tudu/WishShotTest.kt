package io.github.mikamakescode.tudu

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.ChatPerson
import io.github.mikamakescode.tudu.data.MyReservation
import io.github.mikamakescode.tudu.data.PictureFound
import io.github.mikamakescode.tudu.data.SavedShop
import io.github.mikamakescode.tudu.data.ShopChoices
import io.github.mikamakescode.tudu.data.ShopFound
import io.github.mikamakescode.tudu.data.ShopPlace
import io.github.mikamakescode.tudu.data.PlantsRepo
import io.github.mikamakescode.tudu.data.SharedWishList
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.Wish
import io.github.mikamakescode.tudu.data.WishLink
import io.github.mikamakescode.tudu.data.WishList
import io.github.mikamakescode.tudu.data.Wishes
import io.github.mikamakescode.tudu.ui.LargePicture
import io.github.mikamakescode.tudu.ui.MyShops
import io.github.mikamakescode.tudu.ui.PictureFinder
import io.github.mikamakescode.tudu.ui.PictureGrid
import io.github.mikamakescode.tudu.ui.ShopResults
import io.github.mikamakescode.tudu.ui.TuduTheme
import io.github.mikamakescode.tudu.ui.copiedPicture
import io.github.mikamakescode.tudu.ui.readPicture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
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
        1, "Maja's birthday", prioritized = true, day = "2027-02-06", note = "I wear size 39 socks and love everything green. No more mugs, please!",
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
        Wishes.setShared(listOf(SharedWishList(
            1, "Christmas", icon = "🎄", prioritized = true, note = "Anything cosy", day = "2027-12-24", owner = "anna",
            wishes = listOf(
                Wish(11, "Chess set", price = 300.0, currency = "kr"), Wish(12, "Lamp", image = "lamp", url = "https://www.example.com/lamp"),
                Wish(13, "Candles", quantity = 4), Wish(14, "Scarf"),
            ),
            taken = mapOf(11L to 1, 12L to 1, 13L to 2), mine = listOf(MyReservation(12, "Lamp"), MyReservation(15, "Teapot", gone = "received")),
        )))
        Wishes.keep("lamp", lamp())
    }

    private fun shoot(name: String, mode: ThemeMode = ThemeMode.Planner, list: Long? = null) {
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
    @Test @Config(qualifiers = "+night") fun listDark() = shoot("list-dark", ThemeMode.Planner, list = 1)
    @Test fun listAnalogue() = shoot("list-analogue", ThemeMode.Analogue, list = 1)

    @Test fun notPrioritized() {
        Wishes.set(listOf(birthday.copy(prioritized = false)))
        shoot("list-not-prioritized", list = 1)
    }

    @Test fun sharingFoldsAway() {
        compose.setContent { TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Wishes, 0, wishList = 1) } }
        compose.waitForIdle()
        compose.onNodeWithText("Send the link").assertDoesNotExist()
        compose.onNodeWithText("Shared with a link").assertExists()
        compose.onNodeWithText("Sharing").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Send the link").assertExists()
        compose.onRoot().captureRoboImage("build/screenshots/wishes/list-sharing.png")
        compose.onNodeWithText("Sharing").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Send the link").assertDoesNotExist()
    }

    @Test fun dragging() {
        compose.setContent { TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Wishes, 0, wishList = 1) } }
        compose.waitForIdle()
        val first = mutableListOf<String>()
        val watch = CoroutineScope(Dispatchers.Unconfined).launch { Wishes.lists.collect { first += it[0].wishes[0].title } }
        compose.onNodeWithText("Warm socks", substring = true).performTouchInput {
            down(center)
            advanceEventTime(1000)
            repeat(14) { moveBy(Offset(0f, -40f)) }
            up()
        }
        try {
            compose.waitUntil(10_000) { first.size >= 3 }
        } finally {
            watch.cancel()
        }
        // It moves at once, and goes back as there is no server here to save it.
        assertEquals(listOf("Reading lamp", "Warm socks", "Reading lamp"), first)
    }

    @Test fun sharedList() = shoot("shared-list", list = -1)

    @Test fun sharedWords() {
        val w = Wishes.shared.value[0]
        assertEquals(listOf("Lamp", "Candles", "Scarf", "Chess set"), w.sorted.map { it.title })
        assertEquals(listOf(0, 0, 2, 1), w.wishes.map(w::left))
        assertEquals(1, w.giving(w.wishes[1]))
        // The number is the owner's order, also when what's taken is shown last.
        assertEquals(listOf(2, 3, 4, 1), w.sorted.map(w::place))
        val plain = w.copy(prioritized = false)
        assertEquals(null, plain.place(w.wishes[0]))
        assertEquals("Not prioritized", plain.orderText)
        assertEquals("Not prioritized, apart from the ones wished for the most", plain.copy(wishes = birthday.wishes).orderText)
        assertEquals(listOf(3L, 1L, 2L, 4L), birthday.inOrder(listOf(3, 1)).wishes.map { it.id })
        val both = listOf(ChatPerson(1, "anna"), ChatPerson(2, "bob"))
        assertEquals("Shared with anna, bob and a link", birthday.copy(people = both).sharedText)
        assertEquals("Shared with anna and bob", birthday.copy(people = both, link = null).sharedText)
        assertEquals("Only you can see it", birthday.copy(link = null).sharedText)
    }

    @Test fun pastePicture() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val uri = Uri.parse("content://browser/lamp.png")
        shadowOf(context.contentResolver).registerInputStream(uri, lamp().inputStream())
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        clipboard.setPrimaryClip(ClipData.newPlainText("", "only words"))
        assertEquals(null, copiedPicture(context))
        clipboard.setPrimaryClip(ClipData("", arrayOf("image/png"), ClipData.Item(uri)))
        assertEquals(uri, copiedPicture(context))

        val jpeg = runBlocking { readPicture(context, uri) }!!
        assertEquals(300, BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).width)
    }

    @Test fun foundPictures() {
        val found = (1..7).map { PictureFound("https://shop.example.com/$it.png", "https://small.example.com/$it", "Lamp $it") }
        var picked = ""
        var more = false
        compose.setContent {
            TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) {
                Column { PictureGrid(found, "Tap the one that fits.", { if (it.endsWith("3")) null else lamp() }, onMore = { more = true }) { picked = it.image_url } }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Lamp 7").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Lamp 2").performClick()
        assertEquals("https://shop.example.com/2.png", picked)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("More pictures"))
        compose.onNodeWithText("More pictures").performClick()
        assertTrue(more)
        compose.onRoot().captureRoboImage("build/screenshots/wishes/found-pictures.png")
    }

    @Test fun largerPicture() {
        val small = BitmapFactory.decodeByteArray(lamp(), 0, lamp().size).asImageBitmap()
        var closed = false
        compose.setContent { TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) { LargePicture("Lamp", small, { lamp() }) { closed = true } } }
        compose.waitForIdle()
        captureScreenRoboImage("build/screenshots/wishes/larger-picture.png")
        compose.onNodeWithContentDescription("Lamp").performClick()
        assertTrue(closed)
    }

    @Test fun tallPictureFits() {
        val tall = Bitmap.createBitmap(100, 900, Bitmap.Config.ARGB_8888).asImageBitmap()
        compose.setContent { TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) { LargePicture("Tower", tall, { null }) {} } }
        val at = compose.onNodeWithContentDescription("Tower", useUnmergedTree = true).fetchSemanticsNode()
        val screen = compose.onNodeWithContentDescription("Tower").fetchSemanticsNode()
        assertEquals(9f, at.size.height.toFloat() / at.size.width, 0.1f)
        assertTrue(at.size.height <= screen.size.height)
    }

    @Test fun searchAgain() = runBlocking {
        fun picture(n: String) = PictureFound("https://shop.example.com/$n.png", "https://small.example.com/$n")
        val asked = mutableListOf<String>()
        val finder = PictureFinder { words, page ->
            asked += "$words $page"
            if (page == 1) listOf(picture("$words-a")) else if (page == 2) listOf(picture("$words-a"), picture("$words-b")) else emptyList()
        }
        finder.start("Lamp")
        finder.search()
        // The words in the field only count once someone searches for them.
        finder.words = "Red lamp"
        finder.next()
        assertEquals(2, finder.found.size)
        assertTrue(finder.more)
        finder.next()
        assertFalse(finder.more)
        finder.search()
        assertEquals(listOf("Lamp 1", "Lamp 2", "Lamp 3", "Red lamp 1"), asked)
        assertEquals(1, finder.found.size)
        // Opened again, it is as it was.
        finder.start("Lamp")
        assertEquals("Red lamp", finder.words)
    }

    @Test fun foundShops() {
        val found = listOf(
            ShopFound("https://lamper.example.dk/desk-lamp", "Desk lamp in brass", 499.0, "DKK", "https://lamper.example.dk/1.png", "lamper.example.dk"),
            ShopFound("https://bolig.example.dk/lamp", "A reading lamp with a name so long that it needs more than one line", site = "bolig.example.dk"),
        )
        assertEquals(listOf("499 DKK · lamper.example.dk", "bolig.example.dk"), found.map { it.facts })
        val choices = ShopChoices(
            listOf(ShopPlace("dk", "Denmark (.dk)"), ShopPlace("any", "Anywhere")), "dk", listOf(SavedShop(4, "lamper.example.dk"), SavedShop(5, "ikea.com/dk")),
        )
        assertEquals(listOf("mine", "shop:4", "shop:5", "dk", "any"), choices.options.map { it.first })
        assertEquals("ikea.com/dk", choices.nameOf(choices.keep("shop:5")))
        assertEquals("dk", choices.keep("shop:9"))
        assertEquals("dk", choices.copy(shops = emptyList()).keep("mine"))
        var picked = ""
        var kept = ""
        compose.setContent {
            TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    MyShops(choices, onAdd = { _, _ -> }) {}
                    ShopResults(found, "Tap the right one. Check that it's the same thing.", setOf("lamper.example.dk"), { lamp() }, { kept = it.site }) { picked = it.url }
                }
            }
        }
        compose.onRoot().captureRoboImage("build/screenshots/wishes/my-shops.png")
        compose.onNodeWithText("Desk lamp in brass").performScrollTo().performClick()
        assertEquals("https://lamper.example.dk/desk-lamp", picked)
        compose.onAllNodesWithText("Save shop")[1].performScrollTo().performClick()
        assertEquals("bolig.example.dk", kept)
        compose.onRoot().captureRoboImage("build/screenshots/wishes/found-shops.png")
    }

    /** Copied product pictures are often see-through around the edges; that must turn white, not black. */
    @Test fun seeThroughTurnsWhite() {
        val clear = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        val png = ByteArrayOutputStream().also { clear.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val jpeg = PlantsRepo.shrink(png)
        assertEquals(android.graphics.Color.WHITE, BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).getPixel(10, 10))
    }

    @Test fun words() {
        assertEquals("499 kr · example.com", birthday.wishes[0].facts)
        assertEquals("", Wish(9, "A walk").facts)
        assertEquals(listOf("Garden gloves"), birthday.got.map { it.title })
        assertEquals("https://tudu.example.com/open/abc", birthday.address("tudu.example.com/"))
        assertEquals("https://guests.example.org/open/abc", birthday.copy(link = WishLink("abc", "https://guests.example.org/open/abc")).address("x"))
        assertEquals(null, birthday.copy(link = null).address("x"))
    }
}

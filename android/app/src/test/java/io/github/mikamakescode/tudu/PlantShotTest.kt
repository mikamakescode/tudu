package io.github.mikamakescode.tudu

import android.app.Application
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.Care
import io.github.mikamakescode.tudu.data.Dates
import io.github.mikamakescode.tudu.data.Fit
import io.github.mikamakescode.tudu.data.Home
import io.github.mikamakescode.tudu.data.PetWarning
import io.github.mikamakescode.tudu.data.HomeRoom
import io.github.mikamakescode.tudu.data.Suggestion
import io.github.mikamakescode.tudu.data.Plant
import io.github.mikamakescode.tudu.data.PlantAi
import io.github.mikamakescode.tudu.data.PlantNext
import io.github.mikamakescode.tudu.data.PlantText
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.Task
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

/** Pictures of the plant screens, saved to app/build/screenshots/plants. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class PlantShotTest {
    @get:Rule val compose = createComposeRule()

    private val dir = "build/screenshots/plants"

    private fun res(name: String) = javaClass.classLoader!!.getResourceAsStream("plants/$name")!!.readBytes()

    private val home = Home(
        pets = "a cat",
        rooms = listOf(HomeRoom("Living room", listOf("S", "W"), "bright"), HomeRoom("Bedroom", listOf("N"), "low"), HomeRoom("Kitchen", listOf("E"), "medium")),
        suggestions = listOf(
            Suggestion("Parlour palm", "Chamaedorea elegans", "Bedroom", "On the dresser, a metre from the north window.", "low",
                "Happy in the soft north light and safe for cats.", true, "easy", "", "Calathea, Boston fern"),
            Suggestion("Spider plant", "Chlorophytum comosum", "Kitchen", "Hanging basket in the east window.", "medium",
                "Loves morning sun; the babies trail down nicely.", true, "easy",
                "Hang it from a ceiling hook on a macramé hanger, 1.8 m up, so the cat can't bat at the leaves."),
            Suggestion("Boston fern", "Nephrolepis exaltata", "Living room", "On a plant stand by the west window.", "medium",
                "Soft, feathery fronds; safe for cats.", true, "medium", "A heavy pot on a stand, so the cat can't tip it."),
        ),
    )

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        val today = Dates.today()
        val care = json.decodeFromString<Care>(String(res("care.json")))
        fun c(species: String, common: String) = care.copy(species = species, common_name = common, about = if (species.startsWith("Monstera")) care.about else "")
        val plants = listOf(
            Plant(1, "Monty", "Monstera deliciosa", "Living room", "bright", 24, "Got it from Mor for my birthday.",
                care = c("Monstera deliciosa", "Swiss cheese plant").copy(fit = Fit("ok", listOf(
                    "Gets on with Fiona: both like bright, indirect light and the same watering rhythm.",
                    "Toxic to cats if chewed. Keep the lower leaves out of the cat's reach.",
                ), "A metre back from the south window, out of the midday sun.", "Put a pebble layer or a mesh cover on the soil so the cat can't dig.")), plan = "best", project_id = 9, has_photo = true, photo_version = 1,
                next = listOf(
                    PlantNext("water", 101, "$today"), PlantNext("feed", 102, "2027-03-01"), PlantNext("mist", 103, "$today"),
                    PlantNext("rotate", 104, "${today.plusDays(7)}"), PlantNext("clean", 105, "${today.plusDays(20)}"),
                ),
                last_watered = "${today.minusDays(12)}", pet_warning = PetWarning("toxic", "Monstera: mouth and stomach irritation")),
            Plant(2, "Fiona", "Ficus lyrata", "Living room", "bright", 20, care = c("Ficus lyrata", "Fiddle-leaf fig"), plan = "good",
                pet_warning = PetWarning("toxic", "Ficus: sap irritates mouth and skin"),
                has_photo = true, photo_version = 1, next = listOf(PlantNext("water", 106, "${today.minusDays(2)}"))),
            Plant(3, "Sansevieria", "Dracaena trifasciata", "Bedroom", "low", 14, care = c("Dracaena trifasciata", "Snake plant"), plan = "good",
                has_photo = true, photo_version = 1, next = listOf(PlantNext("water", 107, "${today.plusDays(8)}"))),
            Plant(4, "Pothos", "Epipremnum aureum", "Kitchen", "medium", 12, has_photo = true, photo_version = 1, pet_warning = PetWarning("toxic", "Pothos: mouth and stomach irritation")),
        )
        fun img(n: String) = res("$n.jpg").let { BitmapFactory.decodeByteArray(it, 0, it.size).asImageBitmap() }
        Tudu.plants.seed(plants, PlantAi(true, "Qwen4-35B"), mapOf(1L to img("monstera"), 2L to img("fig"), 3L to img("snake"), 4L to img("pothos")), home)
        Tudu.store.seed(
            Snapshot(
                projects = listOf(Project(9, "Plants", "#4f8a4b")),
                tasks = listOf(
                    Task(200, "Water the living room plants", due_date = "$today", project_id = 9, plant_care = "round-water"),
                    Task(101, "Water Monty", parent_id = 200, due_date = "$today", project_id = 9, recurrence = "daily", recur_every = 12, plant_id = 1, plant_care = "water",
                        notes = "Check the top 3-5 cm is dry, then water until it drains."),
                    Task(103, "Mist Monty", due_date = "$today", project_id = 9, recurrence = "daily", recur_every = 3, plant_id = 1, plant_care = "mist"),
                    Task(106, "Water Fiona", parent_id = 200, due_date = "$today", project_id = 9, recurrence = "daily", recur_every = 16, plant_id = 2, plant_care = "water"),
                    Task(1, "Buy Christmas tree", due_date = "$today", due_time = "16:00"),
                ),
                lastSync = System.currentTimeMillis(),
            ),
        )
    }

    private fun shoot(name: String, mode: ThemeMode = ThemeMode.Light, tab: Tab = Tab.Projects, plants: Boolean = false, plant: Long? = null) {
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0, plants, plant) }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    @Test fun projects() = shoot("projects")
    @Test fun list() = shoot("plants", plants = true)
    @Test fun listAnalogue() = shoot("plants-analogue", ThemeMode.Analogue, plants = true)
    @Test fun listDark() = shoot("plants-dark", ThemeMode.Dark, plants = true)
    @Test fun plant() = shoot("plant", plants = true, plant = 1)
    @Test fun plantDark() = shoot("plant-dark", ThemeMode.Dark, plants = true, plant = 1)
    @Test fun plantAnalogue() = shoot("plant-analogue", ThemeMode.Analogue, plants = true, plant = 2)
    @Test fun today() = shoot("today", tab = Tab.Today)
    @Test fun ideas() {
        Tudu.plants.seed(emptyList(), PlantAi(true, "Qwen4-35B"), home = home)
        shoot("ideas", plants = true)
    }

    @Test fun labels() {
        assertEquals("Every 18 months", PlantText.every(548))
        assertEquals("Every 2 weeks", PlantText.every(14))
        assertEquals("Every month", PlantText.every(30))
        assertEquals("Nov–Mar", PlantText.months(listOf(1, 2, 3, 11, 12)))
        assertEquals("Mar–Sep", PlantText.months((3..9).toList()))
    }
}

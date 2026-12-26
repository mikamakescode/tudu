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
import io.github.mikamakescode.tudu.data.CatStatus
import io.github.mikamakescode.tudu.data.RefPhoto
import io.github.mikamakescode.tudu.data.SourceLink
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
    private fun img(n: String) = res("$n.jpg").let { BitmapFactory.decodeByteArray(it, 0, it.size).asImageBitmap() }

    private val aspca = "https://www.aspca.org/pet-care/aspca-poison-control/toxic-and-non-toxic-plants/"
    private fun safe(slug: String, name: String) = CatStatus("safe", "ASPCA: $name", aspca + slug)
    private fun ph(file: String, id: Long, credit: String) = RefPhoto("https://static.inaturalist.org/photos/$id/medium.jpg", credit, "", "https://www.inaturalist.org/photos/$id")
    private fun src(taxon: Long, name: String, slug: String, aspcaName: String) = listOf(
        SourceLink("iNaturalist: $name", "https://www.inaturalist.org/taxa/$taxon"),
        SourceLink("ASPCA: $aspcaName", aspca + slug),
        SourceLink("Wikipedia", "https://en.wikipedia.org/wiki/" + name.replace(' ', '_')),
    )

    private val home = Home(
        pets = "a cat",
        rooms = listOf(HomeRoom("Living room", listOf("S", "W"), "bright"), HomeRoom("Bedroom", listOf("N"), "low"), HomeRoom("Kitchen", listOf("E"), "medium")),
        suggestions = listOf(
            Suggestion("Parlour palm", "Chamaedorea elegans", "Bedroom", "On the dresser, a metre from the north window.", "low",
                "Happy in the soft north light and safe for cats.", true, "easy", "", "Calathea, Boston fern",
                ph("palm", 9273728, "(c) Forest and Kim Starr, some rights reserved (CC BY)"), safe("parlor-palm", "Parlor Palm"),
                src(283400, "Chamaedorea elegans", "parlor-palm", "Parlor Palm")),
            Suggestion("Spider plant", "Chlorophytum comosum", "Kitchen", "Hanging basket in the east window.", "medium",
                "Loves morning sun; the babies trail down nicely.", true, "easy",
                "Hang it from a ceiling hook on a macramé hanger, 1.8 m up, so the cat can't bat at the leaves.", "",
                ph("spider", 362493860, "(c) truffletheguineapig, some rights reserved (CC BY-NC)"), safe("spider-plant", "Spider Plant"),
                src(322492, "Chlorophytum comosum", "spider-plant", "Spider Plant")),
            Suggestion("Boston fern", "Nephrolepis exaltata", "Living room", "On a plant stand by the west window.", "medium",
                "Soft, feathery fronds; safe for cats.", true, "medium", "A heavy pot on a stand, so the cat can't tip it.", "",
                ph("fern", 19251591, "(c) taofeek, some rights reserved (CC BY-NC)"), safe("boston-fern", "Boston Fern"),
                src(130866, "Nephrolepis exaltata", "boston-fern", "Boston Fern")),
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
                care = c("Monstera deliciosa", "Swiss cheese plant").copy(sources = src(122521, "Monstera deliciosa", "ceriman", "Ceriman") +
                    SourceLink("Monstera deliciosa care guide - Royal Horticultural Society", "https://www.rhs.org.uk/plants/11391/monstera-deliciosa/details"), fit = Fit("ok", listOf(
                    "Gets on with Fiona: both like bright, indirect light and the same watering rhythm.",
                    "Toxic to cats if chewed. Keep the lower leaves out of the cat's reach.",
                ), "A metre back from the south window, out of the midday sun.", "Put a pebble layer or a mesh cover on the soil so the cat can't dig.")), plan = "best", project_id = 9, has_photo = true, photo_version = 1,
                next = listOf(
                    PlantNext("water", 101, "$today"), PlantNext("feed", 102, "2027-03-01"), PlantNext("mist", 103, "$today"),
                    PlantNext("rotate", 104, "${today.plusDays(7)}"), PlantNext("clean", 105, "${today.plusDays(20)}"),
                ),
                last_watered = "${today.minusDays(12)}",
                pet_warning = PetWarning("toxic", "Monstera: mouth and stomach irritation", "ASPCA: Ceriman", aspca + "ceriman"),
                cat_status = CatStatus("toxic", "ASPCA: Ceriman (Monstera deliciosa)", aspca + "ceriman"),
                photo_credit = "(c) Huerta Los Laureles, CC-BY-NC · iNaturalist", photo_credit_url = "https://www.inaturalist.org/photos/73225576"),
            Plant(2, "Fiona", "Ficus lyrata", "Living room", "bright", 20, care = c("Ficus lyrata", "Fiddle-leaf fig"), plan = "good",
                pet_warning = PetWarning("toxic", "Ficus: sap irritates mouth and skin"),
                has_photo = true, photo_version = 1, next = listOf(PlantNext("water", 106, "${today.minusDays(2)}"))),
            Plant(3, "Pepe", "Peperomia obtusifolia", "Bedroom", "low", 14, care = c("Peperomia obtusifolia", "Baby rubber plant"), plan = "good",
                has_photo = true, photo_version = 1, next = listOf(PlantNext("water", 107, "${today.plusDays(8)}")),
                cat_status = safe("baby-rubber-plant", "Baby Rubber Plant"),
                photo_credit = "(c) Ryan Rey, CC-BY-NC · iNaturalist", photo_credit_url = "https://www.inaturalist.org/photos/455196616"),
            Plant(4, "Pip", "Chlorophytum comosum", "Kitchen", "medium", 12, has_photo = true, photo_version = 1, cat_status = safe("spider-plant", "Spider Plant")),
        )
        Tudu.plants.seed(plants, PlantAi(true, "Qwen4-35B"), mapOf(1L to img("monstera"), 2L to img("fig"), 3L to img("peperomia"), 4L to img("spider")), home)
        Tudu.plants.seedWeb(mapOf(
            "https://static.inaturalist.org/photos/9273728/medium.jpg" to img("palm"),
            "https://static.inaturalist.org/photos/362493860/medium.jpg" to img("spider"),
            "https://static.inaturalist.org/photos/19251591/medium.jpg" to img("fern"),
        ))
        Tudu.store.seed(
            Snapshot(
                projects = listOf(Project(9, "Plants", "#4f8a4b", kind = "plants"), Project(10, "Christmas", "#c0392b")),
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

    private fun shoot(name: String, mode: ThemeMode = ThemeMode.Planner, tab: Tab = Tab.Projects, plants: Boolean = false, plant: Long? = null) {
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0, plants, plant) }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    @Test fun projects() = shoot("projects")
    @Test fun list() = shoot("plants", plants = true)
    @Test fun listBlack() = shoot("plants-black", ThemeMode.Black, plants = true)
    @Test fun listAnalogue() = shoot("plants-analogue", ThemeMode.Analogue, plants = true)
    @Test @Config(qualifiers = "+night") fun listDark() = shoot("plants-dark", ThemeMode.Planner, plants = true)
    @Test fun plant() = shoot("plant", plants = true, plant = 1)
    @Test @Config(qualifiers = "+night") fun plantDark() = shoot("plant-dark", ThemeMode.Planner, plants = true, plant = 1)
    @Test fun plantAnalogue() = shoot("plant-analogue", ThemeMode.Analogue, plants = true, plant = 2)
    @Test fun today() = shoot("today", tab = Tab.Today)
    @Test fun safePlant() = shoot("plant-safe", plants = true, plant = 3)
    @Test fun ideas() {
        Tudu.plants.seed(emptyList(), PlantAi(true, "Qwen4-35B"), home = home)
        Tudu.plants.seedWeb(mapOf(
            "https://static.inaturalist.org/photos/9273728/medium.jpg" to img("palm"),
            "https://static.inaturalist.org/photos/362493860/medium.jpg" to img("spider"),
        ))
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

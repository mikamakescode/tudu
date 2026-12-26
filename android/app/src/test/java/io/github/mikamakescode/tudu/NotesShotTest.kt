package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.Note
import io.github.mikamakescode.tudu.data.NoteChange
import io.github.mikamakescode.tudu.data.NoteShare
import io.github.mikamakescode.tudu.data.Notes
import io.github.mikamakescode.tudu.data.Project
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.noteSnippet
import io.github.mikamakescode.tudu.data.WikiLink
import io.github.mikamakescode.tudu.data.aliasesOf
import io.github.mikamakescode.tudu.data.fillTemplate
import io.github.mikamakescode.tudu.data.linkMention
import io.github.mikamakescode.tudu.data.parseLink
import io.github.mikamakescode.tudu.data.renameLinks
import io.github.mikamakescode.tudu.data.sectionOf
import io.github.mikamakescode.tudu.ui.canvasText
import io.github.mikamakescode.tudu.ui.parseCanvas
import io.github.mikamakescode.tudu.data.plainLine
import io.github.mikamakescode.tudu.data.tagsOf
import io.github.mikamakescode.tudu.data.toJson
import io.github.mikamakescode.tudu.data.CHECK_LINE
import io.github.mikamakescode.tudu.data.ticksLast
import io.github.mikamakescode.tudu.data.toggleCheck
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

/** Pictures of the Notes tab, saved to app/build/screenshots/notes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class NotesShotTest {
    @get:Rule val compose = createComposeRule()

    private val dir = "build/screenshots/notes"
    private fun ago(min: Long) = Instant.now().minusSeconds(min * 60).toString()

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        Tudu.store.seed(Snapshot(projects = listOf(Project(1, "Garden", "#16a34a", icon = "🌿")), lastSync = System.currentTimeMillis()))
        Notes.clear()
        Notes.set(
            listOf(
                Note(
                    id = 1, uid = "xmas", title = "Christmas dinner", icon = "🎄", pinned = true, version = 3, owner = "admin",
                    shares = listOf(NoteShare(2, "kim", true)), updated_by = "kim", updated_at = ago(2),
                    body = "## Menu\n- [ ] Roast\n- [ ] Red cabbage\n- [x] Rice pudding (risalamande)\n\n## Who brings what\n1. Kim: wine\n2. Me: dessert\n\n#family",
                ),
                Note(
                    id = 2, uid = "herbs", title = "Herb garden plan", icon = "🌿", notebook = "Home", project_id = 1, owner = "admin", updated_at = ago(30),
                    body = "## Where\nSouth window in the kitchen gets **6 hours of sun**.\n\n## To buy\n- [x] Terracotta pots (3)\n- [ ] Basil, thyme, rosemary\n\n> Rosemary likes to dry out between waterings.\n\nCheck [[Cat-safe plants]] first. #garden",
                ),
                Note(id = 3, uid = "cat", title = "Cat-safe plants", icon = "🐈", notebook = "Home", owner = "admin", updated_at = ago(90),
                    body = "Safe for the cat:\n- Basil\n- Spider plant\n- Calathea"),
                Note(id = 5, uid = "rich", title = "Garden notes", notebook = "Home/Garden", owner = "admin", updated_at = ago(5),
                    body = "---\naliases: [Garden]\ntags: [garden, spring]\n---\n> [!tip] Watering\n> Rosemary likes to dry out.\n\n| Herb | Sun |\n| --- | --- |\n| Basil | full |\n| Thyme | full |\n\n- [/] Potting soil\n- [-] Fertiliser\n\n![[Cat-safe plants]]\n\nSee [[Herb garden plan#To buy|the shopping list]]."),
                Note(id = 6, uid = "board", title = "Garden board", kind = "canvas", owner = "admin", updated_at = ago(8),
                    body = "{\"nodes\":[{\"id\":\"a\",\"type\":\"text\",\"text\":\"## Spring plan\\nStart seeds in **March**\",\"x\":-400,\"y\":-60,\"width\":260,\"height\":140,\"color\":\"4\"},{\"id\":\"b\",\"type\":\"file\",\"file\":\"Cat-safe plants.md\",\"x\":-40,\"y\":-100,\"width\":300,\"height\":220}],\"edges\":[{\"id\":\"e\",\"fromNode\":\"a\",\"toNode\":\"b\"}]}"),
                Note(id = 4, uid = "wifi", title = "Wifi and alarm codes", owner = "kim", mine = false, can_edit = false, updated_at = ago(600),
                    body = "Guest wifi: `tudu-guest`\nPassword is on the fridge."),
            ),
        )
    }

    private fun shoot(name: String, mode: ThemeMode = ThemeMode.Planner, note: String? = null, tap: String? = null) {
        Tudu.prefs.setTheme(mode)
        compose.setContent {
            TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Notes, 0, note = note) }
        }
        compose.waitForIdle()
        if (tap != null) {
            compose.onNodeWithText(tap).performClick()
            compose.waitForIdle()
        }
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    @Test fun list() = shoot("notes")
    @Test @Config(qualifiers = "+night") fun listDark() = shoot("notes-dark", ThemeMode.Planner)
    @Test fun note() = shoot("note", note = "herbs")
    @Test fun noteShared() = shoot("note-shared", note = "xmas")
    @Test fun noteAnalogue() = shoot("note-analogue", ThemeMode.Analogue, note = "xmas")
    @Test fun noteWriting() {
        val n = Notes.create(title = "Packing list", body = "## For the weekend\n- [ ] Tent\n- [x] Stove\n- [ ] **Matches**\n\nAsk [[Kim]] about the car. #trip")
        Notes.edit(n.uid, NoteChange(n.uid, body = n.body))
        shoot("note-writing", note = n.uid, tap = "Write")
    }
    @Test fun noteRich() = shoot("note-rich", note = "rich")
    @Test fun canvas() = shoot("canvas", note = "board")
    @Test fun graph() = shoot("graph", note = "graph")
    @Test fun folders() = shoot("folders", tap = "Folders")
    @Test @Config(qualifiers = "+night") fun noteReadOnly() = shoot("note-read-only", ThemeMode.Planner, note = "wifi")

    private fun hide() = Notes.set(Notes.list.value.map { if (it.uid == "cat") it.copy(hidden = true) else it })
    private fun absent(text: String) = compose.onAllNodesWithText(text, substring = true).assertCountEquals(0)
    @Test fun hiddenInList() { hide(); shoot("hidden-list"); absent("Calathea") }
    @Test fun hiddenNote() { hide(); shoot("hidden-note", note = "cat"); absent("Calathea") }
    @Test fun hiddenEmbed() { hide(); shoot("hidden-embed", note = "rich"); absent("Calathea") }
    @Test fun hiddenOnCanvas() { hide(); shoot("hidden-canvas", note = "board"); absent("Calathea") }
    @Test fun hiddenShown() {
        hide()
        shoot("hidden-shown", note = "cat", tap = "Show the contents")
        assertTrue(compose.onAllNodesWithText("Calathea", substring = true).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText("🙈 Hide").performClick()
        absent("Calathea")
    }

    @Test fun offlineWriting() {
        val n = Notes.create(title = "Packing")
        assertTrue(Notes.unsent.value[n.uid]?.isNew == true)
        Notes.edit(n.uid, NoteChange(n.uid, body = "- [ ] Tent"))
        assertEquals("- [ ] Tent", Notes.note(n.uid)?.body)
        assertEquals("- [ ] Tent", Notes.unsent.value[n.uid]?.body)
        Notes.edit("herbs", NoteChange("herbs", pinned = true))
        assertEquals(1, Notes.unsent.value["herbs"]?.base)
        Notes.edit("herbs", NoteChange("herbs", hidden = true))
        assertTrue(Notes.note("herbs")!!.hidden && Notes.unsent.value["herbs"]?.pinned == true)
        assertTrue(Notes.unsent.value["herbs"]!!.toJson().containsKey("hidden"))
        Notes.clear()
        assertTrue(Notes.list.value.isEmpty() && Notes.unsent.value.isEmpty())
    }

    @Test fun ticksGoToTheBottom() {
        fun shown(vararg lines: String) = ticksLast(lines.toList(), { l -> l.takeWhile { it == ' ' }.length }) { CHECK_LINE.find(it)?.let { m -> m.groupValues[2] !in " /" } }
        assertEquals(listOf("- [ ] b", "- [ ] d", "- [x] a", "  - [ ] a1", "- [-] c"), shown("- [x] a", "  - [ ] a1", "- [ ] b", "- [-] c", "- [ ] d"))
        // Under one item the same, and started ("/") is not done.
        assertEquals(listOf("- [ ] a", "  - [/] a2", "  - [x] a1", "- [ ] b"), shown("- [ ] a", "  - [x] a1", "  - [/] a2", "- [ ] b"))
        // A plain line stays where it is.
        assertEquals(listOf("- [x] a", "- b", "- [ ] c"), shown("- [x] a", "- b", "- [ ] c"))
    }

    @Test fun markdown() {
        assertEquals("- [x] Tent\n- [ ] Stove", toggleCheck("- [ ] Tent\n- [ ] Stove", 0))
        assertEquals("Buy basil", plainLine("- [ ] Buy **basil**"))
        assertEquals(listOf("garden", "spring"), tagsOf("Plants #garden and #Spring, not # alone"))
        assertEquals("Menu · Roast", noteSnippet("## Menu\n- [ ] Roast"))
        assertEquals(listOf("Herb garden plan", "Garden notes"), Notes.backlinks(Notes.note("cat")!!).map { it.title })
        assertEquals(listOf("garden", "spring"), tagsOf("---\ntags: [garden]\n---\n#spring"))
        assertEquals("home/garden", tagsOf("a #home/garden b").single())
        assertEquals(listOf("Garden"), aliasesOf(Notes.note("rich")!!.body))
        assertEquals("rich", Notes.findByTitle("garden")?.uid)
        assertEquals(WikiLink("Note", heading = "Part", shown = "here"), parseLink("Note#Part|here"))
        assertEquals("## To buy\n- [x] Terracotta pots (3)\n- [ ] Basil, thyme, rosemary\n\n> Rosemary likes to dry out between waterings.\n\nCheck [[Cat-safe plants]] first. #garden",
            sectionOf(Notes.note("herbs")!!.body, parseLink("x#To buy")))
        assertEquals("See [[Basil]] here", linkMention("See basil here", 0, "Basil").replace("[[Basil|basil]]", "[[Basil]]"))
        assertEquals("[[New]] and ![[New#a]]", renameLinks("[[Old]] and ![[old#a]]", "Old", "New"))
        assertEquals("2026-12-21 Monday", fillTemplate("{{date}} {{date:dddd}}", "x", java.time.LocalDateTime.of(2026, 12, 21, 9, 0)))
        val canvas = parseCanvas(Notes.note("board")!!.body)
        assertEquals(2, canvas.nodes.size)
        assertTrue(canvasText(canvas).contains("\"x\": -400,"))
    }
}

package io.github.mikamakescode.tudu

import android.app.Application
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.EmojiWords
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.ui.EmojiBasicField
import io.github.mikamakescode.tudu.ui.EmojiOutlinedField
import io.github.mikamakescode.tudu.ui.EmojiText
import io.github.mikamakescode.tudu.ui.LocalPaper
import io.github.mikamakescode.tudu.ui.MyEmoji
import io.github.mikamakescode.tudu.ui.TuduTheme
import io.github.mikamakescode.tudu.ui.Type
import io.github.mikamakescode.tudu.ui.intoField
import io.github.mikamakescode.tudu.ui.outOfField
import io.github.mikamakescode.tudu.ui.paintEmoji
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The own emoji in text fields. Pictures go to app/build/screenshots/emoji-field. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h500dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class, androidx.compose.ui.test.ExperimentalTestApi::class)
class EmojiFieldTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val sample = "Gifts 🎁 and tree 🎄, clouds ☁️ and :grey_cat: with 🐈‍⬛ 😄 🧑‍🍳 end"

    @Before fun start() = Tudu.init(context, fresh = true)

    @Test fun emojiOnTheirOwnAreBigger() {
        fun check(size: MyEmoji.Size, vararg texts: String) = texts.forEach { assertEquals(it, size, MyEmoji.sizeOf(context, it)) }
        check(MyEmoji.Size.Large, "😄", ":grey_cat:", "❤️", "👍🏽", "🇩🇰", "1️⃣", "👨‍👩‍👧‍👦 🐈‍⬛ 🏴󠁧󠁢󠁥󠁮󠁧󠁿", " 🎄🎁\n:grey_cat: ")
        check(MyEmoji.Size.Medium, "😄😄😄😄", "🎄🎁 :grey_cat: :grey_cat:", "😄 ".repeat(2000))
        check(MyEmoji.Size.Regular, "", "Hi", "Hi 😄", "😄!", "123", ":not_an_emoji:", "😄 :not_an_emoji:")
    }

    @Test fun aNameIsOneCharacterInsideTheFieldAndANameAgainOutside() {
        val inside = intoField(context, "a :grey_cat: b")
        assertEquals("a xx b".length, inside.text.length)
        assertEquals("a :grey_cat:".length, outOfField(context, inside.text).originalToTransformed(4))
        assertEquals("a :grey_cat: b", outOfField(context, inside.text).text)
        // A time or an unknown name is left alone.
        assertEquals("12:30:00 :nothing:", intoField(context, "12:30:00 :nothing:").text)
        assertEquals(sample, outOfField(context, intoField(context, sample).text).text)
    }

    @Test fun cursorPlacesStayInOrder() {
        val painted = paintEmoji(context, AnnotatedString(sample))
        val map = painted.offsetMapping
        assertEquals(painted.text.length, map.originalToTransformed(sample.length))
        assertEquals(sample.length, map.transformedToOriginal(painted.text.length))
        val there = (0..sample.length).map(map::originalToTransformed)
        val back = (0..painted.text.length).map(map::transformedToOriginal)
        assertEquals(there.sorted(), there)
        assertEquals(back.sorted(), back)
        assertTrue(there.all { it in 0..painted.text.length } && back.all { it in 0..sample.length })
    }

    @Test fun joinedEmojiWithoutAPictureStayWhole() {
        assertEquals(listOf<Any>("🧑‍🍳"), MyEmoji.split(context, "🧑‍🍳"))
        assertEquals("black_cat", (MyEmoji.split(context, "🐈‍⬛").single() as MyEmoji.Item).id)
    }

    @Test fun typingGivesTheOrdinaryText() {
        var text by mutableStateOf("")
        compose.setContent { TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) { EmojiOutlinedField(text, { text = it }) } }
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("Hi 🎁 ")
        assertEquals("Hi 🎁 ", text)
        compose.runOnIdle { text += ":grey_cat:" }
        // The cat is one character (two in UTF-16) to the cursor.
        field.performTextInputSelection(TextRange("Hi 🎁 ".length + 2))
        field.performTextInput("!")
        assertEquals("Hi 🎁 :grey_cat:!", text)
        field.performTextReplacement("")
        assertEquals("", text)
    }

    @Test fun wordsGiveEmojiInEnglishAndDanish() {
        val words = EmojiWords.load(context)
        fun first(word: String, asked: Boolean = false, alone: Boolean = false) = words.find(word, asked, alone).firstOrNull()
        for (w in listOf("cat", "Kat", "cats", "katten", "katte")) assertEquals(w, "🐱", first(w))
        for (w in listOf("hund", "hunde", "hunden", "dog", "dogs")) assertEquals(w, "🐶", first(w))
        assertEquals("👧", first("piger"))
        assertEquals("🐘", first("elef"))
        assertTrue("🐘" in words.find("ele", asked = true))
        // Everyday words stay out of the way in a sentence.
        for (w in listOf("is", "the", "ikke", "ele", "hun", "zzzzqq")) assertEquals(w, null, first(w))
        assertEquals("🍦", first("is", alone = true))
        assertEquals("🍦", first("is", asked = true))
    }

    @Test fun findsTheWordAtTheCursor() {
        fun at(text: String) = EmojiWords.wordAt(text, text.length)
        assertEquals("cat", at("Feed the cat")?.word)
        assertEquals(9, at("Feed the cat")?.from)
        assertEquals("æble", at("🎄 æble ")?.word)
        assertTrue(at("a :cat")!!.asked && at("a :cat:")!!.closed && at(" cat")!!.alone)
        for (t in listOf("#cat", "@cat", "[[cat", "https://cat", "12:30", ":D", "cat  ", "")) assertEquals(t, null, at(t))
        assertEquals(null, EmojiWords.wordAt("cat", 2))
    }

    @Test fun tappingAnEmojiPutsItInPlaceOfTheWord() {
        EmojiWords.load(context)
        var text by mutableStateOf("")
        var note by mutableStateOf(TextFieldValue(""))
        compose.setContent {
            TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) {
                val paper = LocalPaper.current
                Column(Modifier.background(paper.surface).fillMaxWidth().padding(16.dp)) {
                    EmojiOutlinedField(text, { text = it }, Modifier.fillMaxWidth().testTag("outlined"))
                    EmojiBasicField(note, { note = it }, Modifier.fillMaxWidth().padding(top = 80.dp).testTag("basic"), textStyle = Type.body, cursorBrush = SolidColor(paper.pen))
                }
            }
        }
        fun field(tag: String) = compose.onNode(hasSetTextAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))))
        field("outlined").performTextInput("Min kat")
        compose.onNodeWithContentDescription("grey cat").performClick()
        assertEquals("Min :grey_cat: ", text)
        compose.onAllNodesWithContentDescription("Matching emoji").assertCountEquals(0)
        field("outlined").performTextInput("og :dog")
        field("outlined").performTextInput(":")
        assertEquals("Min :grey_cat: og 🐶 ", text)
        // Cleared by the app, as after sending: nothing is left hanging.
        field("outlined").performTextInput("bil")
        compose.onNodeWithContentDescription("Matching emoji").assertExists()
        compose.runOnIdle { text = "" }
        compose.onAllNodesWithContentDescription("Matching emoji").assertCountEquals(0)

        compose.runOnIdle { note = "One\ntwo :grey_cat: with a ".let { TextFieldValue(it, TextRange(it.length)) } }
        field("basic").performTextInput("fugl")
        compose.onNodeWithContentDescription("Matching emoji").assertExists()
        captureScreenRoboImage("build/screenshots/emoji-field/suggest.png")
        compose.runOnIdle { Tudu.prefs.setSuggestEmoji(false) }
        compose.onAllNodesWithContentDescription("Matching emoji").assertCountEquals(0)
    }

    private fun shoot(name: String, mode: ThemeMode) {
        compose.setContent {
            TuduTheme(mode, Tudu.prefs.highlighter.value) {
                val paper = LocalPaper.current
                Column(Modifier.background(paper.surface).fillMaxWidth().padding(16.dp)) {
                    Text("Writing", style = Type.small, color = paper.muted)
                    EmojiOutlinedField(sample, {}, Modifier.fillMaxWidth(), label = { Text("Reply") })
                    EmojiBasicField(sample, {}, Modifier.fillMaxWidth().padding(vertical = 16.dp), textStyle = Type.heading.copy(color = paper.text), cursorBrush = SolidColor(paper.pen))
                    EmojiBasicField("Only words here", {}, textStyle = Type.body.copy(color = paper.text), cursorBrush = SolidColor(paper.pen))
                    Text("Sent", style = Type.small, color = paper.muted, modifier = Modifier.padding(top = 16.dp))
                    EmojiText(sample, style = Type.body, color = paper.text)
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/emoji-field/$name.png")
    }

    @Test fun light() = shoot("light", ThemeMode.Planner)
    @Test @Config(qualifiers = "+night") fun dark() = shoot("dark", ThemeMode.Planner)
    @Test fun analogue() = shoot("analogue", ThemeMode.Analogue)
}

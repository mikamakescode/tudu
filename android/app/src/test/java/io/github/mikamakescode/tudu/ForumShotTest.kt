package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.mikamakescode.tudu.data.Chat
import io.github.mikamakescode.tudu.data.ChatRoom
import io.github.mikamakescode.tudu.data.Forum
import io.github.mikamakescode.tudu.data.ForumBoard
import io.github.mikamakescode.tudu.data.ForumLast
import io.github.mikamakescode.tudu.data.ForumPost
import io.github.mikamakescode.tudu.data.ForumQuote
import io.github.mikamakescode.tudu.data.ForumTopic
import io.github.mikamakescode.tudu.data.Reaction
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.ui.MyEmoji
import io.github.mikamakescode.tudu.ui.TuduTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Pictures of the message boards, saved to app/build/screenshots/boards. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class ForumShotTest {
    @get:Rule val compose = createComposeRule()

    private val dir = "build/screenshots/boards"
    private fun at(minutesAgo: Long) = Instant.now().minus(minutesAgo, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS).toString()

    private val boards = listOf(
        ForumBoard(1, "General", "📌", "Anything that deserves more than a quick chat message.", is_default = true, topics = 3, posts = 8, unread_topics = 1,
            last = ForumLast(1, "Christmas dinner", 8, "sofie", created_at = at(4))),
        ForumBoard(2, "House & garden", "🏡", "Repairs, the garden and who fixes what", topics = 1, posts = 1, unread_topics = 1,
            last = ForumLast(4, "Leaking tap", 9, "sofie", created_at = at(60 * 20))),
        ForumBoard(4, "Gift secrets", "🎁", "Christmas presents, don't tell!", everyone = false, topics = 1, posts = 1,
            members = listOf(io.github.mikamakescode.tudu.data.ChatPerson(3, "mika"), io.github.mikamakescode.tudu.data.ChatPerson(4, "sofie"))),
        ForumBoard(3, "Recipes", "🍲", "Things we cook, and what we want to try", topics = 1, posts = 1,
            last = ForumLast(5, "Best æbleskiver", 10, "jens", created_at = at(60 * 30))),
    )
    private val topics = listOf(
        ForumTopic(2, 1, 1, "admin", "House rules for the shared calendar", pinned = true, created_at = at(90), last_at = at(90),
            excerpt = "Please put trips and visits in the Family calendar, so everyone sees them."),
        ForumTopic(1, 1, 4, "sofie", "Christmas dinner 🎄 who brings what?", created_at = at(60 * 25), last_at = at(4), replies = 3, unread = 1, last_read_id = 7,
            last = ForumLast(1, "Christmas dinner", 8, "sofie", created_at = at(4)),
            excerpt = "Let's sort out the dinner on the 24th. I'll do the duck and the red cabbage."),
        ForumTopic(3, 1, 3, "mika", "Car pool to the Christmas market", created_at = at(60 * 3), last_at = at(60), replies = 2, mine = true,
            last = ForumLast(3, "Car pool", 6, "mika", mine = true, created_at = at(60)), excerpt = "Anyone driving on Saturday? I need a lift for two."),
    )
    private val posts = listOf(
        ForumPost(5, 1, 4, "sofie", "Let's sort out the dinner on the 24th. I'll do the duck and the red cabbage.\n\nWho can bring dessert (risalamande!) and drinks?", created_at = at(60 * 25)),
        ForumPost(6, 1, 2, "jens", "I'll make the risalamande, and I'll hide the almond 😄", ForumQuote(5, "sofie", "Let's sort out the dinner on the 24th."), at(60 * 24)),
        ForumPost(7, 1, 3, "mika", "Drinks are on me. Red wine and juice for the kids?", created_at = at(60 * 2), mine = true),
        ForumPost(8, 1, 4, "sofie", "Perfect. Juice yes, and some Christmas beer too 🍺", ForumQuote(7, "mika", "Drinks are on me. Red wine and juice for the kids?"), at(4)),
    )

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        Tudu.store.seed(Snapshot(lastSync = System.currentTimeMillis()))
        Chat.set(listOf(ChatRoom(1, "Everyone", "💬", everyone = true, is_default = true)))
        Forum.set(boards, listOf(topics[1]))
        Forum.topicCache[1] = topics
        Forum.postCache[1] = posts
    }

    private fun shoot(name: String, board: Long, topic: Long, mode: ThemeMode = ThemeMode.Auto) {
        Tudu.prefs.setTheme(mode)
        Forum.requested.value = board to topic
        compose.setContent { TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0, chat = 0) } }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    @Test fun boardList() = shoot("boards", 0, 0)
    @Test fun board() = shoot("board", 1, 0)
    @Test fun topic() = shoot("topic", 1, 1)
    @Test fun topicReactions() {
        Forum.postCache[1] = posts.mapIndexed { i, p ->
            p.copy(reactions = if (i == 0) listOf(Reaction("😋", listOf("jens", "mika"), mine = true), Reaction("🎄", listOf("jens"))) else if (i == 1) listOf(Reaction("my:grey_cat", listOf("sofie"))) else emptyList())
        }
        shoot("topic-reactions", 1, 1)
    }
    @Test fun topicEmoji() {
        val texts = listOf("🎄", "🎄 :grey_cat: 👍🏽", "🎄🎁🐈‍⬛🧑‍🍳", "Merry Christmas 🎄")
        Forum.postCache[1] = texts.mapIndexed { i, t -> ForumPost(5L + i, 1, 4, "sofie", t, created_at = at(20L - i)) }
        shoot("topic-emoji", 1, 1)
    }
    @Test @Config(qualifiers = "+night") fun topicDark() = shoot("topic-dark", 1, 1, ThemeMode.Auto)
    @Test fun topicAnalogue() = shoot("topic-analogue", 1, 1, ThemeMode.Analogue)

    /** The reply being written shows the same emoji pictures as the posts. */
    @Test fun writingAReply() {
        Forum.requested.value = 1L to 1L
        compose.setContent { TuduTheme(ThemeMode.Auto, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0, chat = 0) } }
        compose.onNode(hasSetTextAction()).performTextInput("I'll bring the 🎄 and a 🎁 for the :grey_cat: ☕")
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/writing.png")
    }

    /** The emoji menu stays open while writing, so several can be picked in one go. */
    @Test fun pickingSeveralEmoji() {
        Forum.requested.value = 1L to 1L
        compose.setContent { TuduTheme(ThemeMode.Auto, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0, chat = 0) } }
        compose.onNodeWithText("☺").performClick()
        // Not the very first one, which is also the icon of its group.
        val (first, second) = MyEmoji.list(ApplicationProvider.getApplicationContext()).drop(1)
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription(second.name).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithContentDescription(first.name)[0].performClick()
        compose.onAllNodesWithContentDescription(second.name)[0].performClick()
        compose.waitForIdle()
        captureScreenRoboImage("$dir/picking-several.png")
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Done").assertDoesNotExist()
        compose.onNode(hasSetTextAction() and hasText((first.char ?: first.glyph) + (second.char ?: second.glyph))).assertExists()
    }

    @Test fun newsCountsAndClears() {
        assertEquals(1, Forum.news.value.size)
        Forum.seen(topics[1].copy(unread = 0))
        assertEquals(0, Forum.news.value.size)
    }
}

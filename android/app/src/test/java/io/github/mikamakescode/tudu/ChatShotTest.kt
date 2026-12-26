package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mikamakescode.tudu.data.Chat
import io.github.mikamakescode.tudu.data.ChatMessage
import io.github.mikamakescode.tudu.data.ChatPerson
import io.github.mikamakescode.tudu.data.ChatRoom
import io.github.mikamakescode.tudu.data.ChatTime
import io.github.mikamakescode.tudu.data.Reaction
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.ThemeMode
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

/** Pictures of the chat, saved to app/build/screenshots/chat. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
@OptIn(ExperimentalRoborazziApi::class)
class ChatShotTest {
    @get:Rule val compose = createComposeRule()

    private val dir = "build/screenshots/chat"
    private val people = listOf(ChatPerson(1, "admin"), ChatPerson(2, "jens"), ChatPerson(3, "mika"), ChatPerson(4, "sofie"))
    private fun at(minutesAgo: Long) = Instant.now().minus(minutesAgo, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS).toString()

    private val messages = listOf(
        ChatMessage(1, 1, 4, "sofie", "Hej allesammen! Who is doing the Christmas shopping this year? 🎁", at(60 * 26)),
        ChatMessage(2, 1, 2, "jens", "I can take the groceries on Saturday", at(60 * 25)),
        ChatMessage(3, 1, 1, "admin", "Great, thanks Jens 🙌", at(50), mine = true),
        ChatMessage(4, 1, 1, "admin", "I made a list in Tudu, see \"Christmas shopping 🎁\" in the Family project", at(49), mine = true),
        ChatMessage(5, 1, 4, "sofie", "🎄🎄", at(30)),
        ChatMessage(6, 1, 3, "mika", "I can drive. Leaving around 10?", at(12), edited_at = at(11)),
        ChatMessage(7, 1, 4, "sofie", "Perfect, see you then", at(3)),
    )
    private val rooms = listOf(
        ChatRoom(1, "Everyone", "💬", everyone = true, is_default = true, members = people, last_message = messages.last(), unread = 0, last_read_id = 7),
        ChatRoom(2, "Garden club", "🌻", everyone = true, members = people, unread = 1,
            last_message = ChatMessage(9, 2, 2, "jens", "Seeds swap in March, anyone?", at(20))),
        ChatRoom(3, "Gift secrets", "🎅", members = listOf(people[0], people[3]), unread = 1,
            last_message = ChatMessage(8, 3, 4, "sofie", "A new thermos for his fishing trips, maybe", at(5))),
    )

    @Before fun seed() {
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = "https://tudu.example.com"
        Tudu.prefs.token = "screenshot"
        Tudu.store.seed(Snapshot(lastSync = System.currentTimeMillis()))
        Chat.set(rooms)
        Chat.cache[1] = messages
    }

    private fun shoot(name: String, tab: Tab, chat: Long?, mode: ThemeMode = ThemeMode.Planner) {
        Tudu.prefs.setTheme(mode)
        compose.setContent { TuduTheme(mode, Tudu.prefs.highlighter.value) { TuduAppForShots(tab, 0, chat = chat) } }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    @Test fun todayWithChatButton() = shoot("today-chat-button", Tab.Today, null)
    @Test fun rooms() = shoot("rooms", Tab.Today, 0)
    @Test fun room() = shoot("room", Tab.Today, 1)
    @Test @Config(qualifiers = "+night") fun roomDark() = shoot("room-dark", Tab.Today, 1, ThemeMode.Planner)
    @Test fun roomAnalogue() = shoot("room-analogue", Tab.Today, 1, ThemeMode.Analogue)

    @Test fun emojiOnly() {
        val texts = listOf("😄", ":grey_cat:", "🎄 :grey_cat: 👍🏽", "🎄🎁🐈‍⬛🧑‍🍳 :grey_cat: 🇩🇰", "Merry Christmas 🎄")
        Chat.cache[1] = texts.mapIndexed { i, t -> ChatMessage(i + 1L, 1, 3L + i % 2, if (i % 2 == 0) "mika" else "sofie", t, at(20L - i), mine = i % 2 == 0) }
        shoot("room-emoji", Tab.Today, 1)
    }

    private fun withReactions() {
        val on = mapOf(
            1L to listOf(Reaction("👍", listOf("jens"))),
            2L to listOf(Reaction("❤️", listOf("sofie", "admin"), mine = true), Reaction("my:grey_cat", listOf("mika"))),
            4L to listOf(Reaction("🎉", listOf("jens", "sofie", "mika")), Reaction("🎁", listOf("sofie"))),
            5L to listOf(Reaction("😮", listOf("jens"))),
        )
        Chat.cache[1] = messages.map { it.copy(reactions = on[it.id].orEmpty()) }
    }

    @Test fun reactions() {
        withReactions()
        shoot("room-reactions", Tab.Today, 1)
    }

    @Test @Config(qualifiers = "+night") fun reactionsDark() {
        withReactions()
        shoot("room-reactions-dark", Tab.Today, 1, ThemeMode.Planner)
    }

    /** Holding someone else's message offers reactions, but not Edit. */
    @Test fun react() {
        withReactions()
        compose.setContent { TuduTheme(ThemeMode.Planner, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0, chat = 1) } }
        compose.onNodeWithText("I can take the groceries on Saturday").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("React with 👍").assertExists()
        compose.onNodeWithText("sofie, admin").assertExists()
        compose.onNodeWithText("Edit").assertDoesNotExist()
        compose.onNode(isDialog()).captureRoboImage("$dir/react-dialog.png")
    }

    @Test fun unreadLeavesOutMutedRooms() {
        assertEquals(2, Chat.unread)
        Chat.put(rooms[1].copy(muted = true))
        assertEquals(1, Chat.unread)
        assertEquals("sofie: A new thermos for his fishing trips, maybe", rooms[2].preview)
        assertEquals("Today", ChatTime.dayLabel(java.time.LocalDate.now()))
    }
}

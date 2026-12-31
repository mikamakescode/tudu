package io.github.mikamakescode.tudu

import android.app.Application
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.mikamakescode.tudu.data.Chat
import io.github.mikamakescode.tudu.data.ChatMessage
import io.github.mikamakescode.tudu.data.ChatRoom
import io.github.mikamakescode.tudu.data.Snapshot
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.ui.TuduTheme
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList

/** An open chat room stays at the newest message, unless you scrolled up to read. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class ChatScrollTest {
    // Answers from the test server are taken up on the test's own thread, as in WorkoutShotTest. By default they carry
    // on where they arrive, on a network thread, which now and then changed the page while it was being drawn.
    @get:Rule val compose = createComposeRule(StandardTestDispatcher())

    private val server = MockWebServer()
    private val said = CopyOnWriteArrayList<ChatMessage>()
    private val room = ChatRoom(1, "Everyone", "💬", everyone = true, is_default = true)

    private fun say(vararg texts: String) {
        val first = (said.lastOrNull()?.id ?: 0L) + 1
        said.addAll(texts.mapIndexed { i, t -> ChatMessage(first + i, 1, 2, "jens", t, Instant.now().toString()) })
    }

    @Before fun open() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!
                return when {
                    path.encodedPath.endsWith("/messages") && request.method == "GET" -> {
                        val after = path.queryParameter("after")?.toLong() ?: 0
                        MockResponse().setBody(Json.encodeToString(said.filter { it.id > after }))
                    }
                    path.encodedPath.endsWith("/changes") -> MockResponse().setBody("[]")
                    path.encodedPath.endsWith("/read") -> MockResponse().setBody(Json.encodeToString(room.copy(last_read_id = said.last().id)))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        Tudu.init(ApplicationProvider.getApplicationContext(), fresh = true)
        Tudu.prefs.server = server.url("").toString().trimEnd('/')
        Tudu.prefs.token = ""
        Tudu.store.seed(Snapshot(lastSync = System.currentTimeMillis()))
        Chat.set(listOf(room))
        Chat.cache.clear()
        say(*Array(30) { "Old message $it" })
        compose.setContent { TuduTheme(ThemeMode.Light, Tudu.prefs.highlighter.value) { TuduAppForShots(Tab.Today, 0, chat = 1) } }
        newestInSight("Old message 29")
    }

    @After fun stop() {
        Chat.cache.clear()
        server.shutdown()
    }

    private fun list() = compose.onNode(hasScrollToIndexAction())

    /** How far the end of the message is below the bottom of the list, or null if it isn't drawn. */
    private fun below(text: String): Float? {
        if (compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isEmpty()) return null
        val end = compose.onNode(hasText(text, substring = true)).getUnclippedBoundsInRoot().bottom
        return (end - list().getUnclippedBoundsInRoot().bottom).value
    }

    private fun arrived(text: String) = compose.waitUntil("“$text” arrives", 15_000) { Chat.cache[1]?.any { text in it.body } == true }

    private fun drawn(text: String) {
        compose.waitUntil("“$text” is drawn", 15_000) { below(text) != null }
        compose.waitForIdle()
    }

    private fun newestInSight(text: String) {
        arrived(text)
        // It is in the cache a moment before the page has it, and a page that hasn't heard yet is idle too.
        drawn(text)
        val b = below(text)
        assertTrue("“$text” ends $b dp below the list", b != null && b <= 0f)
    }

    @Test fun longMessage() {
        say(List(12) { "line $it" }.joinToString("\n"))
        newestInSight("line 11")
        say("after the long one")
        newestInSight("after the long one")
    }

    @Test fun longerThanTheScreen() {
        say(List(60) { "row $it" }.joinToString("\n"))
        newestInSight("row 59")
        say("after the very long one")
        newestInSight("after the very long one")
    }

    @Test fun bigEmoji() {
        say("🎉")
        // Drawn as a picture, so there's no text to find: the list is at its end.
        arrived("🎉")
        compose.waitForIdle()
        val at = list().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue("${at.value()} of ${at.maxValue()}", at.value() == at.maxValue())
    }

    @Test fun severalAtOnce() {
        say(*Array(25) { "burst $it" })
        newestInSight("burst 24")
    }

    @Test fun whileWriting() {
        // The writing box grows, as when the keyboard opens: the list gets shorter.
        compose.onNode(hasSetTextAction()).performTextInput("one\ntwo\nthree\nfour\nfive")
        compose.waitForIdle()
        newestInSight("Old message 29")
        say("while writing")
        newestInSight("while writing")
    }

    @Test fun scrolledUpIsLeftAlone() {
        list().performScrollToIndex(3)
        drawn("Old message 3")
        val before = below("Old message 3")
        say("quiet one")
        arrived("quiet one")
        compose.waitForIdle()
        assertTrue("moved from $before to ${below("Old message 3")}", before != null && before == below("Old message 3"))
        // Back at the bottom, it follows again.
        list().performScrollToIndex(30)
        drawn("quiet one")
        say("loud one")
        newestInSight("loud one")
    }
}

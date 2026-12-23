package io.github.mikamakescode.tudu

import io.github.mikamakescode.tudu.data.Api
import io.github.mikamakescode.tudu.data.Note
import io.github.mikamakescode.tudu.data.NoteChange
import io.github.mikamakescode.tudu.data.Notes
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class NotesSyncTest {
    private val server = MockWebServer()
    private val sent = mutableListOf<String>()
    /** Runs while a request is on its way, once. */
    private var meanwhile: (() -> Unit)? = null

    @Before fun setUp() {
        Notes.clear()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body.readUtf8()
                if (request.method == "PATCH") sent += body
                meanwhile?.also { meanwhile = null }?.invoke()
                val text = value(body, "body") ?: "old"
                return MockResponse().setHeader("Content-Type", "application/json")
                    .setBody("""{"id":5,"uid":"n","title":"List","body":"$text","version":${1 + sent.size}}""")
            }
        }
        server.start()
    }

    @After fun tearDown() {
        server.shutdown()
        Notes.clear()
    }

    private fun value(json: String, key: String) = Regex("\"$key\":\"?([^\",}]*)").find(json)?.groupValues?.get(1)

    @Test fun typingOnDuringASaveContinuesIt() = runBlocking {
        val api = Api({ server.url("/").toString() }, { "token" })
        Notes.set(listOf(Note(id = 5, uid = "n", title = "List", version = 1)))
        Notes.edit("n", NoteChange("n", body = "milk"))
        meanwhile = { Notes.edit("n", NoteChange("n", body = "milk and bread")) }
        Notes.flush(api)
        assertEquals("milk and bread", Notes.note("n")!!.body)
        Notes.flush(api)

        // Same starting point and same writer: the server adds the second to the first.
        assertEquals(listOf("milk", "milk and bread"), sent.map { value(it, "body") })
        assertEquals(listOf("1", "1"), sent.map { value(it, "base_version") })
        assertTrue(!value(sent[0], "writer").isNullOrEmpty())
        assertEquals(value(sent[0], "writer"), value(sent[1], "writer"))
        assertTrue(Notes.unsent.value.isEmpty())

        // Once all is sent, the next change is a new run of typing.
        Notes.edit("n", NoteChange("n", body = "jam"))
        Notes.flush(api)
        assertEquals("3", value(sent[2], "base_version"))
        assertTrue(value(sent[0], "writer") != value(sent[2], "writer"))
    }

    @Test fun anAnswerFromBeforeASaveIsIgnored() = runBlocking {
        val api = Api({ server.url("/").toString() }, { "token" })
        Notes.set(listOf(Note(id = 5, uid = "n", title = "List", body = "old", version = 1)))
        meanwhile = {
            Notes.edit("n", NoteChange("n", body = "new"))
            runBlocking { Notes.flush(api) }
        }
        Notes.refreshOne(api, "n")
        assertEquals("new", Notes.note("n")!!.body)
    }
}

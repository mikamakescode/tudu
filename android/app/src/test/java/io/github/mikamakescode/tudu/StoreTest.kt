package io.github.mikamakescode.tudu

import io.github.mikamakescode.tudu.data.Api
import io.github.mikamakescode.tudu.data.Change
import io.github.mikamakescode.tudu.data.Store
import io.github.mikamakescode.tudu.data.parseQuick
import io.github.mikamakescode.tudu.ui.fields
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** A tiny stand-in for the TUDU server that remembers tasks. */
class FakeServer : Dispatcher() {
    val tasks = mutableMapOf<Long, String>()
    val log = mutableListOf<String>()
    private var next = 100L

    override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.path!!
        val body = request.body.readUtf8()
        log += "${request.method} $path"
        return when {
            request.method == "POST" && path == "/api/tasks" -> {
                val id = next++
                val title = Regex("\"title\":\"([^\"]*)\"").find(body)!!.groupValues[1]
                val parent = Regex("\"parent_id\":(-?\\d+)").find(body)?.groupValues?.get(1)
                tasks[id] = title
                json("""{"id":$id,"title":"$title","parent_id":${parent ?: "null"}}""")
            }
            request.method == "PATCH" && path.startsWith("/api/tasks/") -> {
                val id = path.substringAfterLast('/').toLong()
                if (id !in tasks) MockResponse().setResponseCode(404).setBody("""{"detail":"Task not found"}""")
                else json("""{"id":$id,"title":"${tasks[id]}","done":${body.contains("\"done\":true")}}""")
            }
            request.method == "DELETE" -> {
                tasks.remove(path.substringAfterLast('/').toLong())
                MockResponse().setResponseCode(204)
            }
            path == "/api/tasks" -> json(tasks.entries.joinToString(",", "[", "]") { """{"id":${it.key},"title":"${it.value}"}""" })
            path == "/api/projects" || path == "/api/labels" -> json("[]")
            else -> MockResponse().setResponseCode(404)
        }
    }

    private fun json(s: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(s)
}

class StoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val fake = FakeServer()
    private var address = ""
    private lateinit var store: Store

    @Before fun setUp() {
        server.dispatcher = fake
        server.start()
        store = Store(File(tmp.root, "tudu.json"), Api({ address }, { "token" }))
    }

    @After fun tearDown() = server.shutdown()

    @Test fun worksOfflineThenSyncs() = runBlocking {
        // Offline: nothing answers at this address.
        address = "http://127.0.0.1:1"
        val id = store.addTask(fields("title" to "Buy milk"))
        assertTrue(id < 0)
        store.addTask(fields("title" to "Step one", "parent_id" to id))
        store.setDone(id, true)
        assertEquals(Store.Result.Offline, store.sync())
        assertEquals(2, store.data.value.tasks.size)

        // Back online: the create goes first, then the step under its new id, then "done".
        address = server.url("/").toString()
        assertEquals(Store.Result.Done, store.sync())
        assertEquals(listOf("POST /api/tasks", "POST /api/tasks", "PATCH /api/tasks/100", "GET /api/tasks", "GET /api/projects", "GET /api/labels"), fake.log)
        assertTrue(store.data.value.outbox.isEmpty())
        assertEquals(setOf(100L, 101L), store.data.value.tasks.map { it.id }.toSet())
    }

    @Test fun deleteWaitsForUndo() = runBlocking {
        address = server.url("/").toString()
        store.addTask(fields("title" to "Keep me"))
        store.sync()
        val gone = store.deleteTask(100)
        val r = store.sync()
        assertTrue(r is Store.Result.Later)
        store.restore(gone)
        assertEquals(Store.Result.Done, store.sync())
        assertTrue(fake.log.none { it.startsWith("DELETE") })
        assertEquals("Keep me", store.task(100)?.title)
    }

    @Test fun offlineDeleteOfNewTaskNeverReachesServer() = runBlocking {
        address = server.url("/").toString()
        val id = store.addTask(fields("title" to "Oops"))
        store.deleteTask(id)
        assertTrue(store.data.value.outbox.none { it is Change.CreateTask })
        store.sync()
        assertTrue(fake.log.none { it.startsWith("POST") })
    }

    @Test fun refusedChangeIsDropped() = runBlocking {
        address = server.url("/").toString()
        store.seed(store.data.value.copy(tasks = listOf(io.github.mikamakescode.tudu.data.Task(id = 55, title = "Gone elsewhere"))))
        store.setDone(55, true)
        assertEquals(Store.Result.Done, store.sync())
        assertTrue(store.data.value.outbox.isEmpty())
    }

    @Test fun quickParse() {
        val p = parseQuick("Dentist 2:30pm 45m #health")
        assertEquals("Dentist", p.title)
        assertEquals("14:30", p.dueTime)
        assertEquals(45, p.durationMin)
        assertEquals(listOf("health"), p.labels)
        assertEquals("14:30", parseQuick("Call at 14.30").dueTime)
    }
}

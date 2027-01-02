package io.github.mikamakescode.tudu.data

import kotlinx.coroutines.Dispatchers
import io.github.mikamakescode.tudu.I18n
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import io.github.mikamakescode.tudu.tr

/** The server said the login is no longer valid. */
class AuthException(message: String = tr("Please log in again")) : Exception(message)

/** The server understood the request but refused it (4xx/5xx). */
class ServerException(val code: Int, message: String) : Exception(message)

val json = Json {
    ignoreUnknownKeys = true
    explicitNulls = true
    encodeDefaults = true
}

@kotlinx.serialization.Serializable
data class HiddenTabs(val hidden: List<String> = emptyList())

/** This person's own account. [is_child] is null on a server from before there were children's accounts. */
@kotlinx.serialization.Serializable
data class Me(val id: Long, val username: String, val is_child: Boolean? = null, val language: String? = null)

/** Talks to the TUDU server's JSON API, the same one the web app uses. */
class Api(private val server: () -> String, private val token: () -> String) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json".toMediaType()

    /** Asking the AI for care advice can take a minute or two on a home server. */
    private val slowHttp = http.newBuilder().readTimeout(330, TimeUnit.SECONDS).build()

    private suspend fun call(
        method: String,
        path: String,
        body: JsonObject? = null,
        auth: Boolean = true,
        slow: Boolean = false,
        raw: Pair<ByteArray, String>? = null,
    ): String =
        withContext(Dispatchers.IO) {
            val base = normalizeServer(server())
            if (base.isEmpty()) throw IOException(tr("No server address"))
            val req = Request.Builder()
                .url("$base/api$path")
                // The person's own date, so repeating tasks roll over on their calendar.
                .header("X-Local-Date", LocalDate.now().toString())
                .header("X-Tudu-Language", I18n.lang)
                .apply {
                    val t = token()
                    if (auth && t.isNotEmpty()) header("Authorization", "Bearer $t")
                }
                .method(
                    method,
                    raw?.let { (bytes, type) -> bytes.toRequestBody(type.toMediaType()) }
                        ?: body?.toString()?.toRequestBody(jsonType)
                        ?: if (method == "GET" || method == "DELETE") null else "".toRequestBody(jsonType),
                )
                .build()
            (if (slow) slowHttp else http).newCall(req).execute().use { res ->
                val text = res.body?.string().orEmpty()
                when {
                    res.code == 401 && auth -> throw AuthException()
                    !res.isSuccessful -> throw ServerException(res.code, detail(text) ?: tr("Server error {code}", "code" to res.code))
                    else -> text
                }
            }
        }

    private fun detail(text: String): String? = try {
        (json.parseToJsonElement(text) as? JsonObject)?.get("detail")?.let {
            runCatching { it.jsonPrimitive.content }.getOrElse { _ -> it.toString() }
        }
    } catch (_: Exception) {
        null
    }

    suspend fun login(username: String, password: String): String {
        val body = buildJsonObject {
            put("username", username)
            put("password", password)
        }
        val text = try {
            call("POST", "/login", body, auth = false)
        } catch (e: ServerException) {
            if (e.code == 401) throw AuthException(tr("Wrong user name or password")) else throw e
        }
        return json.decodeFromString<JsonObject>(text)["token"]!!.jsonPrimitive.content
    }

    suspend fun logout() {
        call("POST", "/logout")
    }

    /** The tabs this person switched off, by key. */
    suspend fun tabs(): Set<String> = json.decodeFromString<HiddenTabs>(call("GET", "/me/tabs")).hidden.toSet()
    suspend fun saveTabs(hidden: Set<String>) {
        call("PUT", "/me/tabs", json.encodeToJsonElement(HiddenTabs.serializer(), HiddenTabs(hidden.toList())) as JsonObject)
    }

    /** The language of this account's notifications and emails. */
    suspend fun saveLanguage(code: String) {
        call("PUT", "/me/language", buildJsonObject { put("language", code) })
    }

    suspend fun evening(): EveningState = json.decodeFromString(call("GET", "/me/evening"))
    suspend fun saveEvening(changes: JsonObject): EveningState = json.decodeFromString(call("PATCH", "/me/evening", changes))

    suspend fun tasks(): List<Task> = json.decodeFromString(call("GET", "/tasks"))
    suspend fun projects(): List<Project> = json.decodeFromString(call("GET", "/projects"))
    suspend fun labels(): List<Label> = json.decodeFromString(call("GET", "/labels"))

    suspend fun createTask(fields: JsonObject): Task = json.decodeFromString(call("POST", "/tasks", fields))
    suspend fun updateTask(id: Long, fields: JsonObject): Task = json.decodeFromString(call("PATCH", "/tasks/$id", fields))
    suspend fun timer(id: Long, start: Boolean) {
        call("POST", "/tasks/$id/timer/" + if (start) "start" else "stop")
    }

    suspend fun deleteTask(id: Long) {
        call("DELETE", "/tasks/$id")
    }

    suspend fun createProject(name: String, color: String): Project =
        json.decodeFromString(call("POST", "/projects", buildJsonObject { put("name", name); put("color", color) }))

    suspend fun updateProject(id: Long, fields: JsonObject): Project =
        json.decodeFromString(call("PATCH", "/projects/$id", fields))

    suspend fun deleteProject(id: Long) {
        call("DELETE", "/projects/$id")
    }

    suspend fun createLabel(name: String): Label =
        json.decodeFromString(call("POST", "/labels", buildJsonObject { put("name", name) }))

    // ---------- Chat ----------

    /** This person's own account. */
    suspend fun me(): Me = json.decodeFromString(call("GET", "/me"))
    suspend fun chatPeople(): List<ChatPerson> = json.decodeFromString(call("GET", "/chat/people"))
    suspend fun chatRooms(): List<ChatRoom> = json.decodeFromString(call("GET", "/chat/rooms"))

    private fun roomBody(name: String, icon: String, everyone: Boolean, members: List<Long>?) = buildJsonObject {
        put("name", name)
        put("icon", icon)
        put("everyone", everyone)
        if (!everyone && members != null) put("member_ids", kotlinx.serialization.json.JsonArray(members.map { kotlinx.serialization.json.JsonPrimitive(it) }))
    }

    suspend fun createChatRoom(name: String, icon: String, everyone: Boolean, members: List<Long>): ChatRoom =
        json.decodeFromString(call("POST", "/chat/rooms", roomBody(name, icon, everyone, members)))
    suspend fun updateChatRoom(id: Long, name: String, icon: String, everyone: Boolean, members: List<Long>): ChatRoom =
        json.decodeFromString(call("PATCH", "/chat/rooms/$id", roomBody(name, icon, everyone, members)))
    suspend fun deleteChatRoom(id: Long) {
        call("DELETE", "/chat/rooms/$id")
    }
    suspend fun leaveChatRoom(id: Long) {
        call("POST", "/chat/rooms/$id/leave")
    }
    suspend fun chatRead(id: Long, lastReadId: Long? = null, muted: Boolean? = null): ChatRoom =
        json.decodeFromString(call("POST", "/chat/rooms/$id/read", buildJsonObject {
            lastReadId?.let { put("last_read_id", it) }
            muted?.let { put("muted", it) }
        }))
    suspend fun chatMessages(id: Long, after: Long? = null, before: Long? = null): List<ChatMessage> {
        val q = listOfNotNull(after?.let { "after=$it" }, before?.let { "before=$it" }).joinToString("&")
        return json.decodeFromString(call("GET", "/chat/rooms/$id/messages" + if (q.isEmpty()) "" else "?$q"))
    }
    suspend fun chatChanges(id: Long, since: String): List<ChatMessage> =
        json.decodeFromString(call("GET", "/chat/rooms/$id/changes?since=" + java.net.URLEncoder.encode(since, "UTF-8")))
    suspend fun sendChat(id: Long, body: String): ChatMessage =
        json.decodeFromString(call("POST", "/chat/rooms/$id/messages", buildJsonObject { put("body", body) }))
    suspend fun editChat(id: Long, mid: Long, body: String): ChatMessage =
        json.decodeFromString(call("PATCH", "/chat/rooms/$id/messages/$mid", buildJsonObject { put("body", body) }))
    suspend fun reactChat(id: Long, mid: Long, emoji: String, on: Boolean): ChatMessage =
        json.decodeFromString(call("PUT", "/chat/rooms/$id/messages/$mid/reactions", buildJsonObject { put("emoji", emoji); put("on", on) }))
    suspend fun deleteChat(id: Long, mid: Long): ChatMessage =
        json.decodeFromString(call("DELETE", "/chat/rooms/$id/messages/$mid"))

    // ---------- Message boards ----------

    suspend fun forumBoards(): List<ForumBoard> = json.decodeFromString(call("GET", "/forum/boards"))
    suspend fun forumNews(): List<ForumTopic> = json.decodeFromString(call("GET", "/forum/news"))

    private fun boardBody(name: String, icon: String, description: String, everyone: Boolean, members: List<Long>) = buildJsonObject {
        put("name", name)
        put("icon", icon)
        put("description", description)
        put("everyone", everyone)
        if (!everyone) put("member_ids", kotlinx.serialization.json.JsonArray(members.map { kotlinx.serialization.json.JsonPrimitive(it) }))
    }

    suspend fun createBoard(name: String, icon: String, description: String, everyone: Boolean = true, members: List<Long> = emptyList()): ForumBoard =
        json.decodeFromString(call("POST", "/forum/boards", boardBody(name, icon, description, everyone, members)))
    suspend fun updateBoard(id: Long, name: String, icon: String, description: String, everyone: Boolean = true, members: List<Long> = emptyList()): ForumBoard =
        json.decodeFromString(call("PATCH", "/forum/boards/$id", boardBody(name, icon, description, everyone, members)))
    suspend fun deleteBoard(id: Long) {
        call("DELETE", "/forum/boards/$id")
    }
    suspend fun boardRead(id: Long): ForumBoard = json.decodeFromString(call("POST", "/forum/boards/$id/read"))
    suspend fun forumTopics(boardId: Long): List<ForumTopic> = json.decodeFromString(call("GET", "/forum/boards/$boardId/topics"))
    suspend fun createTopic(boardId: Long, title: String, body: String): ForumTopic =
        json.decodeFromString(call("POST", "/forum/boards/$boardId/topics", buildJsonObject {
            put("title", title)
            put("body", body)
        }))
    suspend fun forumTopic(id: Long): ForumTopic = json.decodeFromString(call("GET", "/forum/topics/$id"))
    suspend fun updateTopic(id: Long, title: String? = null, pinned: Boolean? = null, locked: Boolean? = null): ForumTopic =
        json.decodeFromString(call("PATCH", "/forum/topics/$id", buildJsonObject {
            title?.let { put("title", it) }
            pinned?.let { put("pinned", it) }
            locked?.let { put("locked", it) }
        }))
    suspend fun deleteTopic(id: Long) {
        call("DELETE", "/forum/topics/$id")
    }
    suspend fun topicRead(id: Long, lastReadId: Long? = null, muted: Boolean? = null, following: Boolean? = null): ForumTopic =
        json.decodeFromString(call("POST", "/forum/topics/$id/read", buildJsonObject {
            lastReadId?.let { put("last_read_id", it) }
            muted?.let { put("muted", it) }
            following?.let { put("following", it) }
        }))
    suspend fun setBoardNotify(id: Long, level: String): ForumBoard =
        json.decodeFromString(call("PUT", "/forum/boards/$id/notify", buildJsonObject { put("level", level) }))
    suspend fun forumPosts(id: Long, after: Long? = null): List<ForumPost> =
        json.decodeFromString(call("GET", "/forum/topics/$id/posts" + if (after != null) "?after=$after" else ""))
    suspend fun forumChanges(id: Long, since: String): List<ForumPost> =
        json.decodeFromString(call("GET", "/forum/topics/$id/changes?since=" + java.net.URLEncoder.encode(since, "UTF-8")))
    suspend fun createPost(id: Long, body: String, replyTo: Long? = null): ForumPost =
        json.decodeFromString(call("POST", "/forum/topics/$id/posts", buildJsonObject {
            put("body", body)
            replyTo?.let { put("reply_to", it) }
        }))
    suspend fun editPost(id: Long, pid: Long, body: String): ForumPost =
        json.decodeFromString(call("PATCH", "/forum/topics/$id/posts/$pid", buildJsonObject { put("body", body) }))
    suspend fun reactPost(id: Long, pid: Long, emoji: String, on: Boolean): ForumPost =
        json.decodeFromString(call("PUT", "/forum/topics/$id/posts/$pid/reactions", buildJsonObject { put("emoji", emoji); put("on", on) }))
    suspend fun deletePost(id: Long, pid: Long): ForumPost =
        json.decodeFromString(call("DELETE", "/forum/topics/$id/posts/$pid"))

    // ---------- Gather ----------

    suspend fun gatherings(): List<Gathering> = json.decodeFromString(call("GET", "/gatherings"))
    suspend fun createGathering(fields: JsonObject): Gathering = json.decodeFromString(call("POST", "/gatherings", fields))
    suspend fun updateGathering(id: Long, fields: JsonObject): Gathering = json.decodeFromString(call("PATCH", "/gatherings/$id", fields))
    suspend fun deleteGathering(id: Long, keepTasks: Boolean) {
        call("DELETE", "/gatherings/$id" + if (keepTasks) "?keep_tasks=true" else "")
    }
    /** [part] is "guests", "supplies", "moments", "lists", "checks", "costs", "dishes", "packing" or "dates"; every answer is the whole gathering. */
    suspend fun addGatheringPart(id: Long, part: String, fields: JsonObject): Gathering =
        json.decodeFromString(call("POST", "/gatherings/$id/$part", fields))
    suspend fun updateGatheringPart(id: Long, part: String, partId: Long, fields: JsonObject): Gathering =
        json.decodeFromString(call("PATCH", "/gatherings/$id/$part/$partId", fields))
    suspend fun deleteGatheringPart(id: Long, part: String, partId: Long): Gathering =
        json.decodeFromString(call("DELETE", "/gatherings/$id/$part/$partId"))
    suspend fun dayHelper(): HelperState = json.decodeFromString(call("GET", "/day-helper"))
    /** Ask for changes to the day. Saves nothing. */
    suspend fun askDayHelper(ask: JsonObject): DayAnswer = json.decodeFromString(call("POST", "/day-helper", ask, slow = true))
    suspend fun gatherHelper(): HelperState = json.decodeFromString(call("GET", "/gather-helper"))
    /** Ask your own AI about an event. Saves nothing. */
    suspend fun askGatherHelper(ask: JsonObject): HelperAnswer = json.decodeFromString(call("POST", "/gather-helper", ask, slow = true))
    suspend fun applyToGathering(id: Long, proposals: List<Proposal>): AppliedProposals =
        json.decodeFromString(call("POST", "/gatherings/$id/apply", buildJsonObject { put("proposals", json.encodeToJsonElement(proposals)) }))
    /** Anything that isn't a change to one line, such as "link" or "packing/use". */
    suspend fun gatheringAction(id: Long, method: String, path: String, fields: JsonObject? = null): Gathering =
        json.decodeFromString(call(method, "/gatherings/$id/$path", fields))
    /** The same, for what answers with nothing: saving a template or a packing list, and leaving. */
    suspend fun gatheringSend(id: Long, path: String, fields: JsonObject? = null) {
        call("POST", "/gatherings/$id/$path", fields)
    }
    suspend fun gatheringTemplates(): List<GatheringTemplate> = json.decodeFromString(call("GET", "/gatherings/templates"))
    suspend fun deleteGatheringTemplate(key: String) {
        call("DELETE", "/gatherings/templates/$key")
    }

    // ---------- A project's ideas, materials and pictures ----------

    suspend fun projectExtras(): ProjectExtras = json.decodeFromString(call("GET", "/project-extras"))
    suspend fun addProjectItem(i: ProjectItem): ProjectItem =
        json.decodeFromString(call("POST", "/projects/${i.project_id}/items", buildJsonObject {
            put("kind", i.kind); put("text", i.text); put("amount", i.amount); put("done", i.done)
        }))
    suspend fun updateProjectItem(i: ProjectItem) {
        call("PATCH", "/project-items/${i.id}", buildJsonObject { put("text", i.text); put("amount", i.amount); put("done", i.done) })
    }
    suspend fun deleteProjectItem(id: Long) {
        call("DELETE", "/project-items/$id")
    }
    suspend fun addProjectImage(projectId: Long, jpeg: ByteArray): ProjectImage =
        json.decodeFromString(call("POST", "/projects/$projectId/images", raw = jpeg to "image/jpeg"))
    suspend fun captionProjectImage(id: Long, caption: String): ProjectImage =
        json.decodeFromString(call("PATCH", "/project-images/$id", buildJsonObject { put("caption", caption) }))
    suspend fun deleteProjectImage(id: Long) {
        call("DELETE", "/project-images/$id")
    }

    /** A project's picture, or null. */
    suspend fun projectImage(id: Long): ByteArray? = picture("/project-images/$id")

    private suspend fun picture(path: String): ByteArray? = withContext(Dispatchers.IO) {
        val base = normalizeServer(server())
        val req = Request.Builder().url("$base/api$path").header("Authorization", "Bearer ${token()}").build()
        http.newCall(req).execute().use { res -> if (res.isSuccessful) res.body?.bytes() else null }
    }

    // ---------- Wish lists ----------

    suspend fun wishLists(): List<WishList> = json.decodeFromString(call("GET", "/wishlists"))
    suspend fun createWishList(fields: JsonObject): WishList = json.decodeFromString(call("POST", "/wishlists", fields))
    suspend fun updateWishList(id: Long, fields: JsonObject): WishList = json.decodeFromString(call("PATCH", "/wishlists/$id", fields))
    suspend fun deleteWishList(id: Long) {
        call("DELETE", "/wishlists/$id")
    }
    /** Make the link that opens the list without an account, or stop it working. */
    suspend fun shareWishList(id: Long, on: Boolean): WishList = json.decodeFromString(call(if (on) "POST" else "DELETE", "/wishlists/$id/link"))
    suspend fun orderWishes(id: Long, ids: List<Long>): WishList =
        json.decodeFromString(call("PUT", "/wishlists/$id/order", buildJsonObject { put("ids", kotlinx.serialization.json.JsonArray(ids.map { kotlinx.serialization.json.JsonPrimitive(it) })) }))
    suspend fun setWishListPeople(id: Long, people: List<Long>): WishList =
        json.decodeFromString(call("PUT", "/wishlists/$id/people", buildJsonObject { put("user_ids", kotlinx.serialization.json.JsonArray(people.map { kotlinx.serialization.json.JsonPrimitive(it) })) }))
    suspend fun sharedWishLists(): List<SharedWishList> = json.decodeFromString(call("GET", "/shared-wishlists"))

    /** Reserve this many of a wish on someone else's list; 0 takes it back. */
    suspend fun giveWish(listId: Long, wishId: Long, count: Int): SharedWishList =
        json.decodeFromString(call("POST", "/shared-wishlists/$listId/reserve", buildJsonObject { put("wish_id", wishId); put("count", count) }))
    suspend fun startWishListOver(id: Long) {
        call("POST", "/wishlists/$id/start-over")
    }
    suspend fun previewWish(url: String): WishPreview = json.decodeFromString(call("POST", "/wish-preview", buildJsonObject { put("url", url) }))
    /** [where] is a place, or "shop:12" for one saved shop. The server reads the shops' pages, so it can take a while. */
    suspend fun findShops(query: String, where: String): List<ShopFound> = json.decodeFromString(call("POST", "/wish-shops", buildJsonObject {
        put("query", query)
        if (where.startsWith("shop:")) put("shop_id", where.removePrefix("shop:").toLong()) else put("place", where)
    }, slow = true))
    suspend fun shopChoices(): ShopChoices = json.decodeFromString(call("GET", "/wish-shops"))
    suspend fun saveShop(url: String): ShopChoices = json.decodeFromString(call("POST", "/wish-shops/saved", buildJsonObject { put("url", url) }))
    suspend fun forgetShop(id: Long): ShopChoices = json.decodeFromString(call("DELETE", "/wish-shops/saved/$id"))
    suspend fun findPictures(query: String, page: Int = 1): List<PictureFound> = json.decodeFromString(call("POST", "/wish-pictures", buildJsonObject { put("query", query); put("page", page) }))

    /** One of the found pictures, fetched by the server; null when the site won't let it. */
    suspend fun fetchPicture(url: String): ByteArray? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("${normalizeServer(server())}/api/wish-pictures/fetch").header("Authorization", "Bearer ${token()}")
            .post(buildJsonObject { put("url", url) }.toString().toRequestBody(jsonType)).build()
        http.newCall(req).execute().use { res -> if (res.isSuccessful) res.body?.bytes() else null }
    }
    suspend fun addWish(listId: Long, fields: JsonObject): WishList = json.decodeFromString(call("POST", "/wishlists/$listId/wishes", fields))
    suspend fun updateWish(id: Long, fields: JsonObject): WishList = json.decodeFromString(call("PATCH", "/wishes/$id", fields))
    suspend fun deleteWish(id: Long): WishList = json.decodeFromString(call("DELETE", "/wishes/$id"))
    suspend fun setWishPicture(id: Long, jpeg: ByteArray): WishList = json.decodeFromString(call("PUT", "/wishes/$id/picture", raw = jpeg to "image/jpeg"))
    suspend fun deleteWishPicture(id: Long): WishList = json.decodeFromString(call("DELETE", "/wishes/$id/picture"))

    /** A wish's picture, or null. */
    suspend fun wishPicture(id: Long): ByteArray? = pictureAt("wishes/$id/picture")
    suspend fun sharedWishPicture(listId: Long, image: String): ByteArray? = pictureAt("shared-wishlists/$listId/pictures/$image")

    private suspend fun pictureAt(path: String): ByteArray? = withContext(Dispatchers.IO) {
        val base = normalizeServer(server())
        val req = Request.Builder().url("$base/api/$path").header("Authorization", "Bearer ${token()}").build()
        http.newCall(req).execute().use { res -> if (res.isSuccessful) res.body?.bytes() else null }
    }

    // ---------- Habits ----------

    suspend fun family(): Family = json.decodeFromString(call("GET", "/habits"))
    suspend fun setHabitDay(id: Long, day: String, level: String?): Family =
        json.decodeFromString(call("PUT", "/habits/$id/days/$day", buildJsonObject { put("level", level) }))
    suspend fun habitStats(id: Long): HabitStats = json.decodeFromString(call("GET", "/habits/$id/stats"))
    suspend fun stars(personId: Long): List<StarLine> = json.decodeFromString(call("GET", "/family/$personId/stars"))
    suspend fun undoTrophy(id: Long): Family = json.decodeFromString(call("POST", "/trophies/$id/undo"))
    suspend fun claimReward(id: Long): Family = json.decodeFromString(call("POST", "/rewards/$id/claim"))
    /** Add ([id] null) or change something under "family" (people), "habits" or "rewards". */
    suspend fun saveInFamily(kind: String, id: Long?, fields: JsonObject): Family =
        json.decodeFromString(if (id == null) call("POST", "/$kind", fields) else call("PATCH", "/$kind/$id", fields))
    suspend fun deleteInFamily(kind: String, id: Long): Family = json.decodeFromString(call("DELETE", "/$kind/$id"))

    // ---------- Workouts ----------

    suspend fun workouts(): WorkoutState = json.decodeFromString(call("GET", "/workouts"))
    suspend fun writeWorkout(w: Workout): WorkoutState =
        json.decodeFromString(call("PUT", "/workouts/log/${w.uid}", JsonObject((json.encodeToJsonElement(Workout.serializer(), w) as JsonObject) - "uid")))
    suspend fun deleteWorkout(uid: String): WorkoutState = json.decodeFromString(call("DELETE", "/workouts/log/$uid"))
    /** Add one routine, or a whole suggested week of them. */
    suspend fun addRoutines(list: List<Routine>): WorkoutState =
        json.decodeFromString(call("POST", "/workouts/routines", raw = json.encodeToString(list.map(::routineBody)).toByteArray() to "application/json"))
    suspend fun updateRoutine(id: Long, r: Routine): WorkoutState = json.decodeFromString(call("PUT", "/workouts/routines/$id", routineBody(r)))
    suspend fun deleteRoutine(id: Long): WorkoutState = json.decodeFromString(call("DELETE", "/workouts/routines/$id"))
    suspend fun workoutProgress(): WorkoutProgress = json.decodeFromString(call("GET", "/workouts/progress"))
    suspend fun suggestWorkouts(ask: SuggestAsk): WorkoutSuggestion = json.decodeFromString(call("POST", "/workouts/suggest", askBody(ask), slow = true))
    /** Another idea for the routine at [index] of a suggested plan. */
    suspend fun swapWorkout(ask: SuggestAsk, plan: List<Routine>, index: Int, turnedDown: List<String>): Routine =
        json.decodeFromString(call("POST", "/workouts/suggest/swap", JsonObject(askBody(ask) + buildJsonObject {
            put("routines", JsonArray(plan.map(::routineBody)))
            put("index", index)
            put("turned_down", JsonArray(turnedDown.map(::JsonPrimitive)))
        }), slow = true))
    private fun askBody(ask: SuggestAsk) = json.encodeToJsonElement(SuggestAsk.serializer(), ask) as JsonObject
    private fun routineBody(r: Routine) = JsonObject((json.encodeToJsonElement(Routine.serializer(), r) as JsonObject) - "id")

    // ---------- Kitchen ----------

    suspend fun kitchen(): KitchenState = json.decodeFromString(call("GET", "/kitchen"))
    suspend fun addShopItems(add: ShopAdd): KitchenState =
        json.decodeFromString(call("POST", "/kitchen/items", json.encodeToJsonElement(ShopAdd.serializer(), add) as JsonObject))
    suspend fun tickShopItem(id: String, on: Boolean): KitchenState =
        json.decodeFromString(call("PATCH", "/kitchen/items/$id", buildJsonObject { put("checked", on) }))
    suspend fun changeShopItem(id: String, text: String): KitchenState =
        json.decodeFromString(call("PATCH", "/kitchen/items/$id", buildJsonObject { put("text", text) }))
    suspend fun deleteShopItem(id: String): KitchenState = json.decodeFromString(call("DELETE", "/kitchen/items/$id"))
    suspend fun clearShopItems(): KitchenState = json.decodeFromString(call("POST", "/kitchen/items/clear-checked"))
    suspend fun addMissing(start: String, days: Int, mealId: String?): KitchenState =
        json.decodeFromString(call("POST", "/kitchen/missing", buildJsonObject { put("start", start); put("days", days); if (mealId != null) put("meal_id", mealId) }))

    // ---------- Organizer ----------

    suspend fun organizer(): HomeState = json.decodeFromString(call("GET", "/organizer"))
    suspend fun homeStarters(): HomeStarters = json.decodeFromString(call("GET", "/organizer/starters"))
    /** Any change in the home, at [path] under /organizer. */
    suspend fun organize(method: String, path: String, fields: JsonObject? = null): HomeState = json.decodeFromString(call(method, "/organizer/$path", fields))
    suspend fun arrangeHouse(rooms: List<Spot>): HomeState =
        organize("PUT", "house", buildJsonObject { put("rooms", json.encodeToJsonElement(ListSerializer(Spot.serializer()), rooms)) })
    suspend fun sortThings(fields: JsonObject): SortPlan = json.decodeFromString(call("POST", "/organizer/sort", fields, slow = true))
    suspend fun decideThings(fields: JsonObject): Verdicts = json.decodeFromString(call("POST", "/organizer/decide", fields, slow = true))
    suspend fun storageIdeas(fields: JsonObject): FoundIdeas = json.decodeFromString(call("POST", "/organizer/suggest", fields, slow = true))
    suspend fun addPlacePicture(placeId: Long, jpeg: ByteArray): HomeState =
        json.decodeFromString(call("POST", "/organizer/places/$placeId/pictures", raw = jpeg to "image/jpeg"))
    suspend fun placePicture(id: Long): ByteArray? = picture("/organizer/pictures/$id")

    // ---------- Cleaning ----------

    suspend fun cleaning(): CleaningPlan = json.decodeFromString(call("GET", "/cleaning"))
    suspend fun roomIdeas(): List<RoomIdea> = json.decodeFromString(call("GET", "/cleaning/ideas"))
    suspend fun setChoreDay(id: Long, day: String, done: Boolean): CleaningPlan =
        json.decodeFromString(call("PUT", "/cleaning/chores/$id/days/$day", buildJsonObject { put("done", done) }))
    /** Add ([id] null) or change something under "rooms" or "chores". */
    suspend fun saveInCleaning(kind: String, id: Long?, fields: JsonObject): CleaningPlan =
        json.decodeFromString(if (id == null) call("POST", "/cleaning/$kind", fields) else call("PATCH", "/cleaning/$kind/$id", fields))
    /** Share something under "rooms" or "chores" with exactly these accounts. */
    suspend fun shareInCleaning(kind: String, id: Long, userIds: List<Long>): CleaningPlan =
        json.decodeFromString(call("PUT", "/cleaning/$kind/$id/people", buildJsonObject { put("user_ids", kotlinx.serialization.json.JsonArray(userIds.map { kotlinx.serialization.json.JsonPrimitive(it) })) }))
    suspend fun leaveRoom(id: Long): CleaningPlan = json.decodeFromString(call("DELETE", "/cleaning/rooms/$id/people/me"))
    suspend fun deleteInCleaning(kind: String, id: Long): CleaningPlan = json.decodeFromString(call("DELETE", "/cleaning/$kind/$id"))

    // ---------- Goals ----------

    suspend fun goals(): List<Goal> = json.decodeFromString(call("GET", "/goals"))
    suspend fun createGoal(fields: JsonObject): Goal = json.decodeFromString(call("POST", "/goals", fields))
    suspend fun updateGoal(id: Long, fields: JsonObject): Goal = json.decodeFromString(call("PATCH", "/goals/$id", fields))
    suspend fun deleteGoal(id: Long, keepSteps: Boolean) {
        call("DELETE", "/goals/$id" + if (keepSteps) "?keep_steps=true" else "")
    }
    suspend fun resetGoal(id: Long): Goal = json.decodeFromString(call("POST", "/goals/$id/reset"))
    suspend fun goalHistory(id: Long): List<GoalEvent> = json.decodeFromString(call("GET", "/goals/$id/history"))
    suspend fun undoGoalEvent(id: Long, eventId: Long): Goal = json.decodeFromString(call("POST", "/goals/$id/history/$eventId/undo"))
    suspend fun goalEntries(id: Long): List<GoalEntry> = json.decodeFromString(call("GET", "/goals/$id/entries"))
    suspend fun addGoalEntry(id: Long, amount: Double, note: String = ""): Goal =
        json.decodeFromString(call("POST", "/goals/$id/entries", buildJsonObject { put("amount", amount); put("note", note) }))
    suspend fun deleteGoalEntry(id: Long, entryId: Long): Goal = json.decodeFromString(call("DELETE", "/goals/$id/entries/$entryId"))

    suspend fun journal(): List<JournalPage> = json.decodeFromString(call("GET", "/journal"))
    /** Saves the day's page as it is now; an empty page is removed on the server. */
    suspend fun writeJournal(day: String, mood: String, text: String) {
        call("PUT", "/journal/$day", buildJsonObject { put("mood", mood); put("text", text) })
    }

    // ---------- Notes ----------

    suspend fun notes(): List<Note> = json.decodeFromString(call("GET", "/notes"))
    suspend fun note(id: Long): Note = json.decodeFromString(call("GET", "/notes/$id"))
    suspend fun createNote(c: NoteChange): Note = json.decodeFromString(call("POST", "/notes", buildJsonObject {
        put("uid", c.uid)
        c.writer?.let { put("writer", it) }
        c.toJson().forEach { (k, v) -> if (!(k == "project_id" && v.toString() == "0")) put(k, v) }
    }))
    suspend fun updateNote(id: Long, c: NoteChange): Note = json.decodeFromString(call("PATCH", "/notes/$id", buildJsonObject {
        c.toJson().forEach { (k, v) -> put(k, v) }
        c.base?.let { put("base_version", it) }
        c.writer?.let { put("writer", it) }
    }))
    suspend fun deleteNote(id: Long) {
        call("DELETE", "/notes/$id")
    }
    suspend fun restoreNote(id: Long): Note = json.decodeFromString(call("POST", "/notes/$id/restore"))
    suspend fun shareNote(id: Long, shares: List<NoteShare>): Note =
        json.decodeFromString(call("PUT", "/notes/$id/shares", raw = json.encodeToString(kotlinx.serialization.builtins.ListSerializer(NoteShare.serializer()), shares).toByteArray() to "application/json"))

    suspend fun noteFolders(): List<String> = json.decodeFromString(call("GET", "/note-folders"))
    suspend fun addNoteFolder(path: String): List<String> = json.decodeFromString(call("POST", "/note-folders", buildJsonObject { put("path", path) }))
    suspend fun noteFiles(owner: Long = 0): List<NoteFile> = json.decodeFromString(call("GET", "/note-files" + if (owner > 0) "?owner=$owner" else ""))
    suspend fun uploadNoteFile(bytes: ByteArray, name: String, mime: String): NoteFile =
        json.decodeFromString(call("POST", "/note-files?name=" + java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20"), raw = bytes to mime))

    /** An attached picture or file of a note, or null. */
    suspend fun noteFile(id: Long): ByteArray? = withContext(Dispatchers.IO) {
        val base = normalizeServer(server())
        val req = Request.Builder().url("$base/api/note-files/$id").header("Authorization", "Bearer ${token()}").build()
        http.newCall(req).execute().use { res -> if (res.isSuccessful) res.body?.bytes() else null }
    }

    // ---------- Preparedness ----------

    suspend fun prepare(): Prepare = json.decodeFromString(call("GET", "/prepare"))
    suspend fun saveHousehold(fields: JsonObject): Prepare = json.decodeFromString(call("PATCH", "/prepare/household", fields))
    suspend fun addPrepItem(section: String, title: String): Prepare =
        json.decodeFromString(call("POST", "/prepare/items", buildJsonObject { put("section", section); put("title", title) }))
    suspend fun updatePrepItem(id: Long, fields: JsonObject): Prepare = json.decodeFromString(call("PATCH", "/prepare/items/$id", fields))
    suspend fun deletePrepItem(id: Long): Prepare = json.decodeFromString(call("DELETE", "/prepare/items/$id"))

    // ---------- Plants ----------

    suspend fun home(): Home = json.decodeFromString(call("GET", "/plants/home"))
    suspend fun petCheck(name: String, species: String): PetWarning? =
        json.decodeFromString<PetCheck>(call("POST", "/plants/pet-check", buildJsonObject { put("name", name); put("species", species) })).pet_warning
    suspend fun suggest(room: String = "", wish: String = ""): Home =
        json.decodeFromString(call("POST", "/plants/suggest", buildJsonObject { put("room", room); put("wish", wish) }, slow = true))
    suspend fun plantAi(): PlantAi = json.decodeFromString(call("GET", "/plants/ai"))
    suspend fun plants(): List<Plant> = json.decodeFromString(call("GET", "/plants"))
    suspend fun plant(id: Long): Plant = json.decodeFromString(call("GET", "/plants/$id"))
    suspend fun createPlant(fields: JsonObject): Plant = json.decodeFromString(call("POST", "/plants", fields))
    suspend fun updatePlant(id: Long, fields: JsonObject): Plant = json.decodeFromString(call("PATCH", "/plants/$id", fields))
    suspend fun deletePlant(id: Long) {
        call("DELETE", "/plants/$id")
    }
    suspend fun makeCare(id: Long, basic: Boolean = false): Plant =
        json.decodeFromString(call("POST", "/plants/$id/care" + if (basic) "?basic=true" else "", slow = true))
    suspend fun choosePlan(id: Long, plan: String): Plant =
        json.decodeFromString(call("POST", "/plants/$id/plan", buildJsonObject { put("plan", plan) }))
    suspend fun stopPlan(id: Long): Plant = json.decodeFromString(call("DELETE", "/plants/$id/plan"))
    suspend fun plantLog(id: Long): List<PlantLogEntry> = json.decodeFromString(call("GET", "/plants/$id/log"))
    /** Care that was done; [day] for care done on an earlier day but not ticked off then. */
    suspend fun logCare(id: Long, kind: String, note: String = "", day: LocalDate? = null): Plant =
        json.decodeFromString(call("POST", "/plants/$id/log", buildJsonObject {
            put("kind", kind); put("note", note); day?.let { put("day", it.toString()) }
        }))
    suspend fun uploadPlantPhoto(id: Long, jpeg: ByteArray): Plant =
        json.decodeFromString(call("PUT", "/plants/$id/photo", raw = jpeg to "image/jpeg"))
    suspend fun identifyPlant(jpeg: ByteArray): Identified =
        json.decodeFromString(call("POST", "/plants/identify", raw = jpeg to "image/jpeg", slow = true))
    suspend fun snooze(taskId: Long, days: Int, reason: String = "wet"): Task =
        json.decodeFromString(call("POST", "/tasks/$taskId/snooze", buildJsonObject { put("days", days); put("reason", reason) }))

    /** A picture from the web, e.g. a suggested plant's photo on iNaturalist. */
    suspend fun webImage(url: String): ByteArray? = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://")) return@withContext null
        http.newCall(Request.Builder().url(url).build()).execute().use { res -> if (res.isSuccessful) res.body?.bytes() else null }
    }

    /** The plant's photo, or null if it has none. */
    suspend fun plantPhoto(id: Long): ByteArray? = withContext(Dispatchers.IO) {
        val base = normalizeServer(server())
        val req = Request.Builder().url("$base/api/plants/$id/photo").header("Authorization", "Bearer ${token()}").build()
        http.newCall(req).execute().use { res -> if (res.isSuccessful) res.body?.bytes() else null }
    }

    // ---------- Calendar ----------

    suspend fun calendarStatus(): CalendarStatus = json.decodeFromString(call("GET", "/calendar"))

    suspend fun events(start: LocalDate, end: LocalDate): List<CalEvent> =
        json.decodeFromString(call("GET", "/calendar/events?start=$start&end=$end"))

    suspend fun calendarPeople(): List<ChatPerson> = json.decodeFromString(call("GET", "/calendar/people"))
    suspend fun calendarShares(): List<CalendarShare> = json.decodeFromString(call("GET", "/calendar/shares"))
    suspend fun invitations(today: LocalDate): List<CalEvent> = json.decodeFromString(call("GET", "/calendar/invitations?today=$today"))

    private fun kotlinx.serialization.json.JsonObjectBuilder.putIds(name: String, ids: List<Long>) =
        put(name, kotlinx.serialization.json.buildJsonArray { ids.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })

    /** Exactly who can see a calendar, and which of them can also change it. */
    suspend fun shareCalendar(url: String, people: List<Long>, editors: List<Long>): List<CalendarShare> =
        json.decodeFromString(call("PUT", "/calendar/shares", buildJsonObject { put("calendar_url", url); putIds("user_ids", people); putIds("editor_ids", editors) }))

    suspend fun invitePeople(href: String, people: List<Long>) {
        call("PUT", "/calendar/event-shares", buildJsonObject { put("href", href); putIds("user_ids", people) })
    }

    suspend fun answerInvitation(id: Long, answer: String) {
        call("PUT", "/calendar/event-shares/$id/answer", buildJsonObject { put("answer", answer) })
    }

    suspend fun leaveInvitation(id: Long) {
        call("DELETE", "/calendar/event-shares/$id")
    }

    private fun eventBody(input: EventInput, extra: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = buildJsonObject {
        put("title", input.title)
        put("start", input.start)
        put("end", input.end)
        put("all_day", input.allDay)
        put("location", input.location)
        put("description", input.description)
        put("timezone", input.timezone ?: java.time.ZoneId.systemDefault().id)
        input.attendees?.let { list ->
            put("attendees", kotlinx.serialization.json.buildJsonArray { list.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        }
        input.extra?.let { x ->
            x.rrule?.let { put("rrule", it) }
            put("alarms", json.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(EventAlarm.serializer()), x.alarms))
            put("status", x.status)
            put("priority", x.priority)
            put("private", x.isPrivate)
            put("color", x.color)
            put("categories", kotlinx.serialization.json.buildJsonArray { x.categories.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
            put("icon", x.icon)
            put("travel_before", x.travelBefore)
            put("travel_after", x.travelAfter)
            put("url", x.url)
            put("meeting", x.meeting)
        }
        extra()
    }

    suspend fun createEvent(calendarUrl: String, input: EventInput, invited: List<Long> = emptyList()) {
        call("POST", "/calendar/events", eventBody(input) {
            put("calendar_url", calendarUrl)
            if (invited.isNotEmpty()) putIds("share_with", invited)
        })
    }

    /** Which appointment, and for a repeating one which of its repeats. */
    private fun kotlinx.serialization.json.JsonObjectBuilder.which(e: CalEvent, repeats: RepeatScope) {
        put("href", e.href); put("etag", e.etag); put("occurrence", e.occurrence)
        put("only_this", e.recurring && repeats == RepeatScope.THIS)
        put("following", e.recurring && repeats == RepeatScope.FOLLOWING)
    }

    suspend fun updateEvent(e: CalEvent, input: EventInput, repeats: RepeatScope, calendarUrl: String? = null) {
        call("POST", "/calendar/events/update", eventBody(input) {
            which(e, repeats)
            // Another calendar's address moves the appointment there.
            if (calendarUrl != null && calendarUrl != e.calendar_url) put("calendar_url", calendarUrl)
        })
    }

    suspend fun deleteEvent(e: CalEvent, repeats: RepeatScope) {
        call("POST", "/calendar/events/delete", buildJsonObject {
            which(e, repeats)
        })
    }

    companion object {
        /** "tudu.example.com/" -> "https://tudu.example.com". Plain http only when typed. */
        fun normalizeServer(raw: String): String {
            var s = raw.trim().trimEnd('/')
            if (s.isEmpty()) return ""
            if (!s.startsWith("http://") && !s.startsWith("https://")) s = "https://$s"
            return s
        }
    }
}

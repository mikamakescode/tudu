package io.github.mikamakescode.tudu.data

import android.content.Context
import io.github.mikamakescode.tudu.listOfNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.net.URI
import java.time.LocalDate
import io.github.mikamakescode.tudu.tr

/**
 * A wish list. See backend/app/wish_routes.py. The server never tells the person who made the
 * list that something on it is reserved, so there is nothing about it here either.
 */
@Serializable
data class WishList(
    val id: Long,
    val title: String,
    val icon: String = "",
    val note: String = "",
    val day: String? = null,
    /** The wishes are in the order they are wanted. */
    val prioritized: Boolean = false,
    val link: WishLink? = null,
    /** Accounts here it is shared with. */
    val people: List<ChatPerson> = emptyList(),
    val wishes: List<Wish> = emptyList(),
) {
    val date: LocalDate? get() = Dates.parse(day)
    val open: List<Wish> get() = wishes.filter { !it.received }
    val got: List<Wish> get() = wishes.filter { it.received }

    /** The same list with its wishes in this order; the ones not mentioned come after. */
    fun inOrder(ids: List<Long>): WishList = copy(wishes = wishes.sortedBy { w -> ids.indexOf(w.id).let { if (it < 0) ids.size else it } })

    /** Who can see it, in a few words. */
    val sharedText: String
        get() {
            val with = people.map { it.username } + if (link != null) listOf(tr("a link")) else emptyList()
            return if (with.isEmpty()) tr("Only you can see it") else tr("Shared with {names}", "names" to listOfNames(with))
        }

    /** The whole address to send to people; the server gives only the path when it has no guest site. */
    fun address(server: String): String? = link?.url?.let { if (it.startsWith("/")) Api.normalizeServer(server) + it else it }
}

/**
 * A list someone else with an account here shares with this person. Unlike in a list of one's own,
 * it does say what is reserved, though not by whom.
 */
@Serializable
data class SharedWishList(
    val id: Long,
    val title: String,
    val icon: String = "",
    val note: String = "",
    val day: String? = null,
    /** The wishes are in the order they are wanted. */
    val prioritized: Boolean = false,
    val owner: String = "",
    val wishes: List<Wish> = emptyList(),
    /** How many of each wish are reserved, by its id. */
    val taken: Map<Long, Int> = emptyMap(),
    val mine: List<MyReservation> = emptyList(),
) {
    val date: LocalDate? get() = Dates.parse(day)
    fun giving(w: Wish): Int = mine.find { it.wish_id == w.id }?.count ?: 0
    fun left(w: Wish): Int = (w.quantity - (taken[w.id] ?: 0)).coerceAtLeast(0)

    /** The wish's number in the order of priority, or null when the list has none. */
    fun place(w: Wish): Int? = if (prioritized) wishes.indexOf(w) + 1 else null

    val orderText: String
        get() = when {
            prioritized -> tr("Numbered by what's wished for the most")
            wishes.any { it.favourite } -> tr("Not prioritized, apart from the ones wished for the most")
            else -> tr("Not prioritized")
        }

    /** What is all taken by others goes last. */
    val sorted: List<Wish> get() = wishes.sortedBy { left(it) == 0 && giving(it) == 0 }
}

/** [gone] says why it's no longer on the list: "removed" or "received". */
@Serializable
data class MyReservation(val wish_id: Long, val title: String, val count: Int = 1, val gone: String = "")

@Serializable
data class WishLink(val token: String, val url: String)

@Serializable
data class Wish(
    val id: Long,
    val title: String,
    val note: String = "",
    val url: String = "",
    val price: Double? = null,
    val currency: String = "",
    val quantity: Int = 1,
    val favourite: Boolean = false,
    /** The picture's name, new for each picture; empty = none. */
    val image: String = "",
    val received: Boolean = false,
) {
    /** "499 kr · shop.dk" */
    val facts: String
        get() = listOfNotNull(price?.let { num(it) + if (currency.isNotEmpty()) " $currency" else "" }, shop.ifEmpty { null }).joinToString(" · ")

    val shop: String get() = runCatching { URI(url).host?.removePrefix("www.") }.getOrNull().orEmpty()
}

/** What a shop's page says about its product. */
@Serializable
data class WishPreview(val url: String, val title: String = "", val price: Double? = null, val currency: String = "", val image_url: String = "", val hint: String = "")

/** A page in a shop that may sell the wish. */
@Serializable
data class ShopFound(
    val url: String, val title: String = "", val price: Double? = null, val currency: String = "", val image_url: String = "", val site: String = "",
) {
    /** "499 DKK · shop.dk" */
    val facts: String get() = listOfNotNull(price?.let { (num(it) + " " + currency).trim() }, site.ifEmpty { null }).joinToString(" · ")
}

@Serializable
data class ShopPlace(val key: String, val name: String)

@Serializable
data class SavedShop(val id: Long, val site: String)

/** Where someone can search for shops. [place] is the one used last; "mine" = all their saved shops. */
@Serializable
data class ShopChoices(val places: List<ShopPlace>, val place: String, val shops: List<SavedShop> = emptyList()) {
    /** What to choose from: saved shops ("shop:12") first, then countries. */
    val options: List<Pair<String, String>>
        get() = listOfNotNull(("mine" to tr("All my shops")).takeIf { shops.size > 1 }) + shops.map { "shop:${it.id}" to it.site } + places.map { it.key to it.name }

    /** [where] if it can still be chosen. */
    fun keep(where: String): String = if (options.any { it.first == where } || (where == "mine" && shops.isNotEmpty())) where else place

    fun nameOf(where: String): String = options.find { it.first == where }?.second ?: tr("All my shops")
}

/** A picture on the web that may show the wish. */
@Serializable
data class PictureFound(val image_url: String, val thumb_url: String, val title: String = "", val site: String = "")

/** Wish lists are fetched from the server and kept in a small file, so the tab opens offline. */
object Wishes {
    private val _lists = MutableStateFlow<List<WishList>>(emptyList())
    val lists: StateFlow<List<WishList>> = _lists
    private val _shared = MutableStateFlow<List<SharedWishList>>(emptyList())

    /** Lists other people share with this person. */
    val shared: StateFlow<List<SharedWishList>> = _shared
    private var file: File? = null
    private var sharedFile: File? = null
    private var pictures: File? = null

    fun init(context: Context) {
        val f = File(context.filesDir, "wishlists.json")
        file = f
        val s = File(context.filesDir, "wishlists-shared.json")
        sharedFile = s
        _shared.value = if (s.exists()) runCatching { json.decodeFromString(ListSerializer(SharedWishList.serializer()), s.readText()) }.getOrDefault(emptyList()) else emptyList()
        pictures = File(context.cacheDir, "wish-images")
        _lists.value = if (f.exists()) runCatching { json.decodeFromString(ListSerializer(WishList.serializer()), f.readText()) }.getOrDefault(emptyList()) else emptyList()
    }

    @Synchronized
    fun setShared(all: List<SharedWishList>) {
        _shared.value = all
        sharedFile?.let { f -> runCatching { f.writeText(json.encodeToString(ListSerializer(SharedWishList.serializer()), all)) } }
    }

    fun putShared(w: SharedWishList) = setShared(_shared.value.map { if (it.id == w.id) w else it })

    @Synchronized
    fun set(all: List<WishList>) {
        _lists.value = all
        file?.let { f -> runCatching { f.writeText(json.encodeToString(ListSerializer(WishList.serializer()), all)) } }
    }

    suspend fun refresh(api: Api) {
        set(api.wishLists())
        try {
            setShared(api.sharedWishLists())
        } catch (e: ServerException) {
            if (e.code != 404 && e.code != 405) throw e // a server from before lists could be shared
        }
    }

    fun put(w: WishList) = set(if (_lists.value.any { it.id == w.id }) _lists.value.map { if (it.id == w.id) w else it } else _lists.value + w)

    fun remove(id: Long) = set(_lists.value.filter { it.id != id })

    /** A wish's picture, kept on the phone after the first look so it shows offline too. */
    suspend fun picture(api: Api, wish: Wish, sharedList: Long? = null): ByteArray? = withContext(Dispatchers.IO) {
        val f = File(pictures ?: return@withContext null, wish.image.filter { it.isLetterOrDigit() })
        if (f.exists()) return@withContext f.readBytes()
        runCatching { if (sharedList == null) api.wishPicture(wish.id) else api.sharedWishPicture(sharedList, wish.image) }.getOrNull()?.also { keep(wish.image, it) }
    }

    /** Written under another name first, so a half-written picture is never shown. */
    fun keep(image: String, bytes: ByteArray) {
        val d = pictures ?: return
        runCatching {
            d.mkdirs()
            val tmp = File(d, "$image.tmp")
            tmp.writeBytes(bytes)
            tmp.renameTo(File(d, image))
        }
    }

    /** On logging out: the next person on this phone mustn't see them. */
    fun clear() {
        _lists.value = emptyList()
        _shared.value = emptyList()
        file?.delete()
        sharedFile?.delete()
        pictures?.deleteRecursively()
    }
}

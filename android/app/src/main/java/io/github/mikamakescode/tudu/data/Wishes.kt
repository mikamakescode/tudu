package io.github.mikamakescode.tudu.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.net.URI
import java.time.LocalDate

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
    val link: WishLink? = null,
    val wishes: List<Wish> = emptyList(),
) {
    val date: LocalDate? get() = Dates.parse(day)
    val open: List<Wish> get() = wishes.filter { !it.received }
    val got: List<Wish> get() = wishes.filter { it.received }

    /** The whole address to send to people; the server gives only the path when it has no guest site. */
    fun address(server: String): String? = link?.url?.let { if (it.startsWith("/")) Api.normalizeServer(server) + it else it }
}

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
data class WishPreview(val url: String, val title: String = "", val price: Double? = null, val currency: String = "", val image_url: String = "")

/** A picture on the web that may show the wish. */
@Serializable
data class PictureFound(val image_url: String, val thumb_url: String, val title: String = "", val site: String = "")

/** Wish lists are fetched from the server and kept in a small file, so the tab opens offline. */
object Wishes {
    private val _lists = MutableStateFlow<List<WishList>>(emptyList())
    val lists: StateFlow<List<WishList>> = _lists
    private var file: File? = null
    private var pictures: File? = null

    fun init(context: Context) {
        val f = File(context.filesDir, "wishlists.json")
        file = f
        pictures = File(context.cacheDir, "wish-images")
        _lists.value = if (f.exists()) runCatching { json.decodeFromString(ListSerializer(WishList.serializer()), f.readText()) }.getOrDefault(emptyList()) else emptyList()
    }

    @Synchronized
    fun set(all: List<WishList>) {
        _lists.value = all
        file?.let { f -> runCatching { f.writeText(json.encodeToString(ListSerializer(WishList.serializer()), all)) } }
    }

    suspend fun refresh(api: Api) = set(api.wishLists())

    fun put(w: WishList) = set(if (_lists.value.any { it.id == w.id }) _lists.value.map { if (it.id == w.id) w else it } else _lists.value + w)

    fun remove(id: Long) = set(_lists.value.filter { it.id != id })

    /** A wish's picture, kept on the phone after the first look so it shows offline too. */
    suspend fun picture(api: Api, wish: Wish): ByteArray? = withContext(Dispatchers.IO) {
        val f = File(pictures ?: return@withContext null, wish.image.filter { it.isLetterOrDigit() })
        if (f.exists()) return@withContext f.readBytes()
        runCatching { api.wishPicture(wish.id) }.getOrNull()?.also { keep(wish.image, it) }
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
        file?.delete()
        pictures?.deleteRecursively()
    }
}

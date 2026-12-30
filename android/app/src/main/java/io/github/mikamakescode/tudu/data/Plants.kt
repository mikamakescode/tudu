package io.github.mikamakescode.tudu.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import io.github.mikamakescode.tudu.tr

// The same shapes the server sends (see backend/app/models.py and plants.py).

@Serializable
data class CareTask(
    val kind: String,
    val every_days: Int,
    val winter_every_days: Int? = null,
    val months: List<Int> = emptyList(),
    val start_in_days: Int = 0,
    val how: String = "",
)

@Serializable
data class CarePlan(
    val summary: String = "",
    val advice: Map<String, String> = emptyMap(),
    val tasks: List<CareTask> = emptyList(),
)

@Serializable
data class CarePlans(val best: CarePlan = CarePlan(), val good: CarePlan = CarePlan())

@Serializable
data class Fit(val verdict: String = "", val notes: List<String> = emptyList(), val better_spot: String = "", val setup: String = "")

@Serializable
data class Suggestion(
    val name: String,
    val species: String = "",
    val room: String = "",
    val spot: String = "",
    val light: String = "",
    val why: String = "",
    val pet_safe: Boolean = true,
    val difficulty: String = "",
    val setup: String = "",
    val companions: String = "",
    /** A real photo of the plant (iNaturalist), its cat safety (ASPCA) and where that comes from. */
    val photo: RefPhoto? = null,
    val cats: CatStatus? = null,
    val sources: List<SourceLink> = emptyList(),
)

@Serializable
data class RefPhoto(val url: String, val credit: String = "", val license: String = "", val page: String = "")

/** Cat safety and its source. verdict: safe, toxic, unknown or unchecked. */
@Serializable
data class CatStatus(val verdict: String = "unchecked", val title: String = "", val url: String = "")

@Serializable
data class SourceLink(val title: String, val url: String)

@Serializable
data class HomeRoom(val name: String, val windows: List<String> = emptyList(), val light: String = "", val notes: String = "")

@Serializable
data class Home(
    val pets: String = "",
    val notes: String = "",
    val rounds: Boolean = true,
    val rooms: List<HomeRoom> = emptyList(),
    val suggestions: List<Suggestion> = emptyList(),
)

@Serializable
data class Care(
    val species: String = "",
    val common_name: String = "",
    val about: String = "",
    val toxicity: String = "",
    val problems: List<String> = emptyList(),
    val plans: CarePlans = CarePlans(),
    val fit: Fit? = null,
    val source: String = "",
    val model: String = "",
    /** The real sources the advice is based on ([1] in the text is the first). */
    val sources: List<SourceLink> = emptyList(),
    val cats: CatStatus? = null,
    val checked: String = "",
    val searched: Boolean = true,
)

@Serializable
data class PlantNext(val kind: String, val task_id: Long, val due_date: String? = null)

@Serializable
data class Plant(
    val id: Long,
    val name: String,
    val species: String = "",
    val room: String = "",
    val light: String = "",
    val pot_cm: Int? = null,
    val notes: String = "",
    val acquired_on: String? = null,
    val care: Care? = null,
    val plan: String = "",
    val project_id: Long? = null,
    val has_photo: Boolean = false,
    val photo_version: Int = 0,
    val archived: Boolean = false,
    val next: List<PlantNext> = emptyList(),
    val last_watered: String? = null,
    /** Set when the plant is poisonous to cats. */
    val pet_warning: PetWarning? = null,
    val cat_status: CatStatus? = null,
    /** Set when the photo is a reference photo of the species, not the person's own. */
    val photo_credit: String = "",
    val photo_credit_url: String = "",
)

@Serializable
data class PlantLogEntry(val id: Long, val plant_id: Long, val kind: String, val day: String, val note: String = "")

@Serializable
data class PlantAi(val configured: Boolean = false, val model: String = "")

@Serializable
data class Identified(
    val species: String,
    val common_name: String = "",
    val confidence: String = "",
    val alternatives: List<String> = emptyList(),
    val light: String = "",
    val pet_warning: PetWarning? = null,
)

@Serializable
data class PetWarning(val level: String = "toxic", val why: String = "", val source: String = "", val url: String = "") {
    val title get() = if (level == "deadly") tr("☠️ Deadly to cats") else tr("⚠️ Poisonous to cats")
}

@Serializable
data class PetCheck(val pet_warning: PetWarning? = null)

object PlantText {
    val KINDS = linkedMapOf(
        "water" to ("💧" to tr("Water##care")),
        "feed" to ("🧪" to tr("Feed##care")),
        "mist" to ("💦" to tr("Mist##care")),
        "rotate" to ("🔄" to tr("Turn##care")),
        "clean" to ("🧽" to tr("Dust leaves")),
        "prune" to ("✂️" to tr("Prune##care")),
        "repot" to ("🌿" to tr("Repot")),
        "check" to ("🔍" to tr("Check##care")),
        "snooze" to ("⏭️" to tr("Snoozed")),
        "note" to ("📝" to tr("Note##care")),
    )
    val LIGHTS = listOf("low" to tr("Low##light"), "medium" to tr("Medium"), "bright" to tr("Bright"), "direct" to tr("Direct sun"))
    val ADVICE = listOf(
        "light" to tr("Light"), "water" to tr("Water"), "humidity" to tr("Humidity"), "temperature" to tr("Temperature"),
        "soil" to tr("Soil"), "feeding" to tr("Feeding"), "repotting" to tr("Repotting"), "pruning" to tr("Pruning"),
    )
    private val MONTHS = listOf(tr("Jan"), tr("Feb"), tr("Mar"), tr("Apr"), tr("May##short"), tr("Jun"), tr("Jul"), tr("Aug"), tr("Sep"), tr("Oct"), tr("Nov"), tr("Dec"))

    fun icon(kind: String) = KINDS[kind]?.first ?: "🌱"
    fun label(kind: String) = KINDS[kind]?.second ?: kind

    fun every(days: Int): String {
        if (days == 1) return tr("Every day")
        if (days % 365 == 0) return if (days == 365) tr("Every year") else tr("Every {n} years", "n" to days / 365)
        if (days % 7 == 0 && days <= 56) return if (days == 7) tr("Every week") else tr("Every {n} weeks", "n" to days / 7)
        val months = Math.round(days / 30.4).toInt()
        if (days >= 28 && Math.abs(days - months * 30.4) <= 3) return if (months == 1) tr("Every month") else tr("Every {n} months", "n" to months)
        return tr("Every {n} days", "n" to days)
    }

    /** "Mar–Sep", or "Nov–Mar" across the new year. */
    fun months(list: List<Int>): String {
        if (list.isEmpty()) return tr("All year")
        val sorted = list.sorted()
        val gap = sorted.indices.firstOrNull { it > 0 && sorted[it] != sorted[it - 1] + 1 } ?: -1
        val order = if (gap > 0 && sorted.first() == 1 && sorted.last() == 12) sorted.drop(gap) + sorted.take(gap) else sorted
        val run = order.indices.all { it == 0 || order[it] == order[it - 1] % 12 + 1 }
        return if (run && order.size > 2) "${MONTHS[order.first() - 1]}–${MONTHS[order.last() - 1]}"
        else order.joinToString(", ") { MONTHS[it - 1] }
    }
}

/** Plants live on the server only (they need the AI there anyway); this keeps the last list. */
class PlantsRepo(private val api: Api) {
    private val _list = MutableStateFlow<List<Plant>>(emptyList())
    val list: StateFlow<List<Plant>> = _list.asStateFlow()
    private val _ai = MutableStateFlow(PlantAi())
    val ai: StateFlow<PlantAi> = _ai.asStateFlow()
    private val _photos = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val photos: StateFlow<Map<String, ImageBitmap>> = _photos.asStateFlow()
    private val asked = mutableSetOf<String>()
    private val _home = MutableStateFlow<Home?>(null)
    val home: StateFlow<Home?> = _home.asStateFlow()

    fun setHome(h: Home) {
        _home.value = h
    }

    fun seed(plants: List<Plant>, ai: PlantAi = PlantAi(), photos: Map<Long, ImageBitmap> = emptyMap(), home: Home? = null) {
        _list.value = plants
        _ai.value = ai
        _home.value = home
        _photos.value = photos.mapKeys { (id, _) -> key(plants.first { it.id == id }) }
        asked += _photos.value.keys
    }

    suspend fun load() {
        _list.value = api.plants()
        runCatching { _ai.value = api.plantAi() }
        runCatching { _home.value = api.home() }
    }

    fun put(p: Plant) {
        _list.value = if (_list.value.any { it.id == p.id }) _list.value.map { if (it.id == p.id) p else it } else _list.value + p
    }

    fun remove(id: Long) {
        _list.value = _list.value.filter { it.id != id }
    }

    fun key(p: Plant) = "${p.id}:${p.photo_version}"

    /** For screenshots: photos from the web, by address. */
    fun seedWeb(photos: Map<String, ImageBitmap>) {
        _photos.value = _photos.value + photos
        asked += photos.keys
    }

    /** A photo from the web (suggestions' iNaturalist photos), by its address. */
    suspend fun webPhoto(url: String) {
        if (url.isBlank() || !asked.add(url)) return
        val bytes = runCatching { api.webImage(url) }.getOrNull() ?: return
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { _photos.value = _photos.value + (url to it.asImageBitmap()) }
    }

    suspend fun photo(p: Plant) {
        val k = key(p)
        if (!p.has_photo || !asked.add(k)) return
        val bytes = runCatching { api.plantPhoto(p.id) }.getOrNull() ?: return
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { _photos.value = _photos.value + (k to it.asImageBitmap()) }
    }

    companion object {
        /** A photo shrunk to at most [max] pixels and saved as JPEG: phone pictures are 5-10 MB. */
        fun shrink(bytes: ByteArray, max: Int = 1280): ByteArray {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= max) sample *= 2
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return bytes
            val scale = minOf(1f, max.toFloat() / maxOf(bmp.width, bmp.height))
            var out = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
            // Cameras save pictures sideways and note the turn separately.
            val turn = runCatching {
                when (android.media.ExifInterface(bytes.inputStream()).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }.getOrDefault(0f)
            if (turn != 0f) out = Bitmap.createBitmap(out, 0, 0, out.width, out.height, android.graphics.Matrix().apply { postRotate(turn) }, true)
            // JPEG has no see-through parts; without this they turn black.
            if (out.hasAlpha()) out = Bitmap.createBitmap(out.width, out.height, Bitmap.Config.ARGB_8888).also { white ->
                android.graphics.Canvas(white).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(out, 0f, 0f, null) }
            }
            return ByteArrayOutputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 85, it); it.toByteArray() }
        }
    }
}

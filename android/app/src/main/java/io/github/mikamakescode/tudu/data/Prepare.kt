package io.github.mikamakescode.tudu.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import io.github.mikamakescode.tudu.tr

// The same shapes the server sends (see backend/app/prepare_routes.py).

@Serializable
data class PrepItem(
    val id: Long,
    val key: String = "",
    val custom: Boolean = false,
    val title: String,
    val detail: String = "",
    val hint: String = "",
    val page: Int? = null,
    val unit: String = "",
    val per_person: Double? = null,
    val target: Double? = null,
    val amount: Double? = null,
    val have: Boolean = false,
    val expires: String? = null,
    /** "", "soon" or "expired". */
    val status: String = "",
    val check_months: Int = 0,
    val note: String = "",
    val hidden: Boolean = false,
)

@Serializable
data class PrepSection(
    val key: String,
    val title: String,
    val icon: String = "",
    val intro: String = "",
    val applies: Boolean = true,
    val items: List<PrepItem> = emptyList(),
)

@Serializable
data class PrepContact(val name: String = "", val number: String = "")

@Serializable
data class PrepHousehold(
    val people: Int = 1,
    val pets: Int = 0,
    val remind_days: Int = 30,
    val contacts: List<PrepContact> = emptyList(),
    val p4: String = "",
    val plan: String = "",
)

@Serializable
data class PrepProgress(val done: Int = 0, val total: Int = 0)

@Serializable
data class PrepSource(val title: String = "", val publisher: String = "", val year: Int = 0, val isbn: String = "", val links: List<SourceLink> = emptyList())

@Serializable
data class PrepGuide(val key: String, val title: String, val page: Int? = null, val lines: List<String> = emptyList())

@Serializable
data class PrepNumber(val name: String, val number: String, val note: String = "")

@Serializable
data class Prepare(
    val intro: String = "",
    val source: PrepSource = PrepSource(),
    val household: PrepHousehold = PrepHousehold(),
    val progress: PrepProgress = PrepProgress(),
    val sections: List<PrepSection> = emptyList(),
    val guide: List<PrepGuide> = emptyList(),
    val numbers: List<PrepNumber> = emptyList(),
)

object PrepText {
    /** "18 L", "1.5 kg", "500 kr". */
    fun qty(n: Double?, unit: String): String {
        if (n == null) return ""
        fun num(x: Double) = if (x == Math.floor(x)) x.toLong().toString() else "%.1f".format(java.util.Locale.ROOT, x)
        return when {
            unit == "g" && n >= 1000 -> tr("{n} kg", "n" to num(n / 1000))
            else -> "${num(n)} $unit"
        }
    }

    fun every(months: Int) = when (months) {
        0 -> tr("No reminder")
        1 -> tr("Every month")
        else -> tr("Every {n} months", "n" to months)
    }
}

/**
 * The Preparedness page. It's kept in a file on the phone, so the checklist, your numbers and the
 * guide are there in a crisis even with no internet. Changes go straight to the server.
 */
class PrepareRepo(private val file: File, private val api: Api) {
    private val _state = MutableStateFlow(read())
    val state: StateFlow<Prepare?> = _state.asStateFlow()

    private fun read(): Prepare? = runCatching { json.decodeFromString<Prepare>(file.readText()) }.getOrNull()

    fun seed(p: Prepare?) {
        _state.value = p
    }

    suspend fun set(p: Prepare) {
        _state.value = p
        withContext(Dispatchers.IO) { runCatching { file.writeText(json.encodeToString(Prepare.serializer(), p)) } }
    }

    suspend fun load() = set(api.prepare())

    fun clear() {
        _state.value = null
        runCatching { file.delete() }
    }
}

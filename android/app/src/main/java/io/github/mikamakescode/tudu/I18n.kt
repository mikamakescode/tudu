package io.github.mikamakescode.tudu

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import io.github.mikamakescode.tudu.data.Api
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Tudu's languages. The English text itself is the key: tr("Add a task") gives the text in the
 * chosen language, or the English when a translation is missing. The translations are the web
 * page's own (frontend/src/i18n/<language>.json), packed into the app by build.gradle.kts.
 *
 * The language is read before anything else starts, and choosing another one starts the app again,
 * so texts can be used anywhere, also in lists that are made only once.
 */
object I18n {
    data class Language(val code: String, val name: String, val english: String)

    val LANGUAGES = listOf(
        Language("en", "English", "English"),
        Language("da", "Dansk", "Danish"),
        Language("es", "Español", "Spanish"),
        Language("it", "Italiano", "Italian"),
        Language("ja", "日本語", "Japanese"),
    )

    private const val KEY = "language"
    /** The language was just changed, so the way back to English is offered (see OopsBar). */
    private const val FRESH = "new"
    /** The account hasn't been told about the choice yet. */
    private const val UNSENT = "unsent"

    var lang = "en"
        private set
    private var words: Map<String, String> = emptyMap()
    /** What the phone itself uses. English keeps following it for dates, as it always has. */
    private val phone: Locale = Locale.getDefault()

    /** Whether the language was just changed, and the person hasn't said yet that they want to keep it. */
    val fresh = MutableStateFlow(false)

    private fun prefs(context: Context) = context.getSharedPreferences("language", Context.MODE_PRIVATE)
    private fun known(code: String?) = LANGUAGES.any { it.code == code }

    /** Call before the rest of the app starts. */
    fun load(context: Context) {
        val p = prefs(context)
        use(context, p.getString(KEY, null).takeIf(::known) ?: "en")
        fresh.value = lang != "en" && p.getBoolean(FRESH, false)
    }

    /** Only [load] and the tests set the language directly. */
    fun use(context: Context, code: String) {
        val found = if (code == "en") emptyMap() else runCatching {
            context.assets.open("$code.json").use { Json.decodeFromString<Map<String, String>>(it.readBytes().decodeToString()) }
        }.getOrNull()
        lang = if (found == null) "en" else code
        words = found.orEmpty()
        setLocale()
    }

    /** Dates and numbers follow the language too. Android sets this back when the phone's settings change. */
    fun setLocale() = Locale.setDefault(if (lang == "en") phone else Locale.forLanguageTag(lang))

    /** Android's own texts (a date picker's buttons, for one) in the chosen language. */
    fun wrap(context: Context): Context =
        if (lang == "en") context
        else context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(lang)) })

    /** Shows another language from now on, by starting the app again. */
    fun choose(context: Context, code: String) {
        prefs(context).edit().putString(KEY, code).putBoolean(FRESH, code != "en").putBoolean(UNSENT, true).commit()
        restart(context)
    }

    fun settled(context: Context) {
        prefs(context).edit().putBoolean(FRESH, false).apply()
        fresh.value = false
    }

    /**
     * The account knows the language too, for notifications and emails. A choice made here goes to
     * the account; a phone where nothing was ever chosen starts in the account's language.
     */
    suspend fun matchAccount(context: Context, api: Api) {
        val p = prefs(context)
        if (p.getBoolean(UNSENT, false)) {
            api.saveLanguage(lang)
            p.edit().putBoolean(UNSENT, false).apply()
        } else if (p.getString(KEY, null) == null) {
            val account = api.me().language
            if (known(account) && account != lang) {
                p.edit().putString(KEY, account).putBoolean(FRESH, account != "en").commit()
                restart(context)
            }
        }
    }

    /** Replaced in tests. */
    var restart: (Context) -> Unit = { context ->
        val app = context.applicationContext
        app.packageManager.getLaunchIntentForPackage(app.packageName)?.component?.let {
            app.startActivity(Intent.makeRestartActivityTask(it))
        }
        Runtime.getRuntime().exit(0)
    }

    fun find(text: String): String = words[text] ?: text.substringBefore("##")
}

private val HOLE = Regex("\\{(\\w+)\\}")

/** The text in the chosen language, with {names} filled in. What follows ## in a key only tells two meanings apart. */
fun tr(text: String, vararg names: Pair<String, Any?>): String {
    val out = I18n.find(text)
    if (names.isEmpty()) return out
    val values = names.toMap()
    return HOLE.replace(out) { m -> if (m.groupValues[1] in values) values[m.groupValues[1]]?.toString().orEmpty() else m.value }
}

/** Marks a text that is translated later, with tr(). */
fun N_(text: String) = text

/** "Anna, Bob and Eva" */
fun listOfNames(names: List<String>): String =
    if (names.size < 2) names.firstOrNull().orEmpty() else tr("{names} and {last}", "names" to names.dropLast(1).joinToString(tr(", ")), "last" to names.last())

/** How a date is written: "MMMM d" is March 4, and "d. MMMM" in Danish. Takes a pattern marked with N_(). */
fun dateFormat(pattern: String): DateTimeFormatter = DateTimeFormatter.ofPattern(tr(pattern), Locale.getDefault())

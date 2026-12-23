package io.github.mikamakescode.tudu.data

import androidx.annotation.DrawableRes
import io.github.mikamakescode.tudu.R
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val label: String, val hint: String) {
    Auto("Auto", "Light or dark, like your phone"),
    Light("Light", "Dotted planner paper"),
    Dark("Dark", "The planner at night"),
    Black("Black", "All black with grey, no pictures behind the page"),
    Analogue("Analogue", "An old leather diary on yellowed paper"),
    Botanical("Botanical", "Ferns and wildflowers on parchment; dark leaves when your phone is dark"),
    Goose("Goose", "Geese, gingham and fruit in watercolour. Always light"),
    Cat("Cat", "Kittens, hummingbirds, gems and cakes on pale blue. Always light"),
    ;

    /** Analogue and Black have their own marks, so the highlighter colour isn't used there. */
    val hasHighlighter get() = this != Analogue && this != Black
}

/** Pictures that stand behind the page, by look, upright and wide (wide screens get plain paper without one); the person picks one in Settings. To add one, add its line here. */
enum class Picture(val look: ThemeMode, val label: String, @param:DrawableRes val image: Int, @param:DrawableRes val wide: Int? = null) {
    GooseBows(ThemeMode.Goose, "Bows", R.drawable.goose_bows, R.drawable.goose_bows_wide),
    GooseBunting(ThemeMode.Goose, "Bunting", R.drawable.goose_bunting, R.drawable.goose_bunting_wide),
    GooseFlock(ThemeMode.Goose, "Flock", R.drawable.goose_flock, R.drawable.goose_flock_wide),
    GoosePicnic(ThemeMode.Goose, "Picnic", R.drawable.goose_picnic, R.drawable.goose_picnic_wide),
    CatCupcakes(ThemeMode.Cat, "Cupcakes", R.drawable.cat_cupcakes, R.drawable.cat_cupcakes_wide),
    CatGems(ThemeMode.Cat, "Gems", R.drawable.cat_gems, R.drawable.cat_gems_wide),
    CatMacarons(ThemeMode.Cat, "Macarons", R.drawable.cat_macarons, R.drawable.cat_macarons_wide),
    CatParty(ThemeMode.Cat, "Party", R.drawable.cat_party, R.drawable.cat_party_wide);

    companion object {
        fun of(look: ThemeMode) = entries.filter { it.look == look }
    }
}

/** Highlighter pens, the same ones the web app offers. */
val HIGHLIGHTERS = listOf(
    "Yellow" to 0xFFFFE36E,
    "Green" to 0xFFB9EC9C,
    "Pink" to 0xFFFFB8D2,
    "Blue" to 0xFFA9D6FF,
    "Orange" to 0xFFFFC58F,
    "Lilac" to 0xFFD6C6FF,
)

/** Small settings kept on this phone: where the server is, the login, and the look. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("tudu", Context.MODE_PRIVATE)

    var server: String
        get() = sp.getString("server", "") ?: ""
        set(v) = sp.edit().putString("server", v).apply()

    /** The user name last logged in with, to fill in the login form and show in Settings. */
    var username: String
        get() = sp.getString("username", "") ?: ""
        set(v) = sp.edit().putString("username", v).apply()

    private val _token = MutableStateFlow(sp.getString("token", "") ?: "")
    val tokenFlow: StateFlow<String> = _token.asStateFlow()
    var token: String
        get() = _token.value
        set(v) {
            sp.edit().putString("token", v).apply()
            _token.value = v
        }

    private val _theme = MutableStateFlow(
        runCatching { ThemeMode.valueOf(sp.getString("theme", "Auto")!!) }.getOrDefault(ThemeMode.Auto)
    )
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()
    fun setTheme(mode: ThemeMode) {
        sp.edit().putString("theme", mode.name).apply()
        _theme.value = mode
    }

    /** The chosen picture of each look that has pictures; the first one until the person picks. */
    private val _pictures = MutableStateFlow(
        Picture.entries.groupBy { it.look }.mapValues { (look, all) ->
            all.find { it.name == sp.getString("picture-${look.name}", null) } ?: all.first()
        }
    )
    val pictures: StateFlow<Map<ThemeMode, Picture>> = _pictures.asStateFlow()
    fun setPicture(picture: Picture) {
        sp.edit().putString("picture-${picture.look.name}", picture.name).apply()
        _pictures.value += picture.look to picture
    }

    private val _highlighter = MutableStateFlow(sp.getLong("highlighter", HIGHLIGHTERS[0].second))
    val highlighter: StateFlow<Long> = _highlighter.asStateFlow()
    fun setHighlighter(color: Long) {
        sp.edit().putLong("highlighter", color).apply()
        _highlighter.value = color
    }

    private val _showAppointments = MutableStateFlow(sp.getBoolean("showAppointments", true))
    /** Show calendar appointments in Today and Week too. */
    val showAppointments: StateFlow<Boolean> = _showAppointments.asStateFlow()
    fun setShowAppointments(v: Boolean) {
        sp.edit().putBoolean("showAppointments", v).apply()
        _showAppointments.value = v
    }

    private val _hidden = MutableStateFlow(sp.getStringSet("hiddenCalendars", emptySet())?.toSet() ?: emptySet())
    /** Calendars (by address) the person chose not to see. */
    val hiddenCalendars: StateFlow<Set<String>> = _hidden.asStateFlow()
    fun setHidden(url: String, hidden: Boolean) {
        val next = if (hidden) _hidden.value + url else _hidden.value - url
        sp.edit().putStringSet("hiddenCalendars", next).apply()
        _hidden.value = next
    }

    private val _hiddenTabs = MutableStateFlow(sp.getStringSet("hiddenTabs", emptySet())?.toSet() ?: emptySet())
    /**
     * Tabs switched off in Settings, by key. The server keeps them too, so all devices agree; keys
     * this version doesn't know are kept, so an older app doesn't switch a newer tab back on.
     */
    val hiddenTabs: StateFlow<Set<String>> = _hiddenTabs.asStateFlow()
    fun showsTab(key: String) = key !in _hiddenTabs.value

    /** [changed] means changed on this phone, and still to be sent to the server. */
    fun setHiddenTabs(keys: Set<String>, changed: Boolean) {
        sp.edit().putStringSet("hiddenTabs", keys).putBoolean("hiddenTabsChanged", changed).apply()
        _hiddenTabs.value = keys
    }

    /** Send the tab choice when it was changed here, else fetch it. */
    suspend fun syncTabs(api: Api) {
        val mine = _hiddenTabs.value
        if (sp.getBoolean("hiddenTabsChanged", false)) {
            api.saveTabs(mine)
            if (_hiddenTabs.value == mine) sp.edit().putBoolean("hiddenTabsChanged", false).apply()
        } else {
            val theirs = api.tabs()
            // Not over a switch flipped while waiting for the answer.
            if (!sp.getBoolean("hiddenTabsChanged", false)) setHiddenTabs(theirs, changed = false)
        }
    }

    private val _somedayOpen = MutableStateFlow(sp.getBoolean("somedayOpen", true))
    /** Whether Someday, at the bottom of Today, is unfolded. */
    val somedayOpen: StateFlow<Boolean> = _somedayOpen.asStateFlow()
    fun setSomedayOpen(v: Boolean) {
        sp.edit().putBoolean("somedayOpen", v).apply()
        _somedayOpen.value = v
    }

    private val _eventRemind = MutableStateFlow(sp.getInt("eventRemind", 15))
    /** Minutes before an appointment to remind; -1 means no reminders. */
    val eventRemind: StateFlow<Int> = _eventRemind.asStateFlow()
    fun setEventRemind(min: Int) {
        sp.edit().putInt("eventRemind", min).apply()
        _eventRemind.value = min
    }

    private val _morning = MutableStateFlow(sp.getString("morning", "07:30") ?: "07:30")
    /** Time of the morning summary ("07:30"), or "" for none. */
    val morning: StateFlow<String> = _morning.asStateFlow()
    fun setMorning(hhmm: String) {
        sp.edit().putString("morning", hhmm).apply()
        _morning.value = hhmm
    }

    /** Request codes of the reminders set with Android, so old ones can be cancelled. */
    var scheduledReminders: Set<String>
        get() = sp.getStringSet("reminders", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("reminders", v).apply()
}

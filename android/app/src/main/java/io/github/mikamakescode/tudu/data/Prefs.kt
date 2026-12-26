package io.github.mikamakescode.tudu.data

import androidx.annotation.DrawableRes
import io.github.mikamakescode.tudu.R
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Light or dark, for every theme that has both. Auto follows the phone. */
enum class Tone(val label: String) { Auto("Auto"), Light("Light"), Dark("Dark") }

/** The themes, in the groups Settings shows them in. */
enum class ThemeMode(val label: String, val group: String, val hint: String, val alwaysDark: Boolean = false) {
    Planner("Planner", "Classic", "Dotted planner paper by day, dark leaves at night"),
    Botanical("Botanical", "Classic", "Ferns and wildflowers on parchment, dark leaves at night"),
    Analogue("Analogue", "Classic", "An old leather-bound diary, by daylight or candlelight"),
    Black("Black", "Classic", "All black with grey, no pictures behind the page", alwaysDark = true),
    Steampunk("Steampunk", "Classic", "All black with brass details and brass tab pictures", alwaysDark = true),
    Moonstone("Moonstone", "Classic", "Midnight blue with silver details and moonstone tab pictures", alwaysDark = true),
    Goose("Goose", "Animals", "Geese in hats and bows, gingham, buttons and fruit"),
    Cat("Cat", "Animals", "Royal cats with gems, roses and cakes"),
    Spring("Spring", "Seasons", "Blossom, daffodils, rabbits and small birds"),
    Summer("Summer", "Seasons", "Squirrels, foxgloves and oak leaves"),
    Beach("Beach", "Seasons", "Shells, seagulls, deckchairs and the sea"),
    Fall("Fall", "Seasons", "Hedgehogs, pumpkins and red leaves"),
    Snow("Snow", "Seasons", "Owls, rabbits and lanterns in the snow"),
    Christmas("Christmas", "Seasons", "Holly, lanterns, robins and presents"),
    ;

    /** Analogue, Black, Steampunk and Moonstone have their own marks, so the highlighter colour isn't used there. */
    val hasHighlighter get() = this != Analogue && this != Black && this != Steampunk && this != Moonstone

    companion object {
        // The planner's names from before Tone. Only for screenshot tests on branches that started earlier; remove once those are in.
        val Light = Planner
        val Dark = Planner
    }
}

/** Pictures that stand behind the page, by look, upright and wide (wide screens get plain paper without one); the person picks one in Settings. To add one, add its line here. */
enum class Picture(val look: ThemeMode, val label: String, @param:DrawableRes val image: Int, @param:DrawableRes val wide: Int? = null) {
    GooseApples(ThemeMode.Goose, "Apples", R.drawable.goose_phone, R.drawable.goose_apples_wide),
    GooseCherries(ThemeMode.Goose, "Cherries", R.drawable.goose_phone, R.drawable.goose_cherries_wide),
    GooseDuckling(ThemeMode.Goose, "Duckling", R.drawable.goose_phone, R.drawable.goose_duckling_wide),
    GooseHearts(ThemeMode.Goose, "Hearts", R.drawable.goose_phone, R.drawable.goose_hearts_wide),
    GooseLemon(ThemeMode.Goose, "Lemon", R.drawable.goose_phone, R.drawable.goose_lemon_wide),
    CatCakes(ThemeMode.Cat, "Cakes", R.drawable.cat_cakes, R.drawable.cat_cakes_wide),
    CatCupcakes(ThemeMode.Cat, "Cupcakes", R.drawable.cat_cupcakes, R.drawable.cat_cupcakes_wide),
    CatCushion(ThemeMode.Cat, "Cushion", R.drawable.cat_cushion, R.drawable.cat_cushion_wide),
    CatDiamond(ThemeMode.Cat, "Diamond", R.drawable.cat_diamond, R.drawable.cat_diamond_wide),
    CatTea(ThemeMode.Cat, "Tea", R.drawable.cat_tea, R.drawable.cat_tea_wide),
    ChristmasGift(ThemeMode.Christmas, "Gift", R.drawable.christmas_gift, R.drawable.christmas_gift_wide),
    ChristmasLantern(ThemeMode.Christmas, "Lantern", R.drawable.christmas_lantern, R.drawable.christmas_lantern_wide),
    ChristmasPoinsettia(ThemeMode.Christmas, "Poinsettia", R.drawable.christmas_poinsettia, R.drawable.christmas_poinsettia_wide),
    ChristmasRabbit(ThemeMode.Christmas, "Rabbit", R.drawable.christmas_rabbit, R.drawable.christmas_rabbit_wide),
    ChristmasRobin(ThemeMode.Christmas, "Robin", R.drawable.christmas_robin, R.drawable.christmas_robin_wide),
    SnowFriends(ThemeMode.Snow, "Friends", R.drawable.snow_friends, R.drawable.snow_friends_wide),
    SnowHolly(ThemeMode.Snow, "Holly", R.drawable.snow_holly, R.drawable.snow_holly_wide),
    SnowOwl(ThemeMode.Snow, "Owl", R.drawable.snow_owl, R.drawable.snow_owl_wide),
    SnowRabbit(ThemeMode.Snow, "Rabbit", R.drawable.snow_rabbit, R.drawable.snow_rabbit_wide),
    SnowSnowman(ThemeMode.Snow, "Snowman", R.drawable.snow_snowman, R.drawable.snow_snowman_wide),
    SpringBirdhouse(ThemeMode.Spring, "Birdhouse", R.drawable.spring_birdhouse, R.drawable.spring_birdhouse_wide),
    SpringBlossom(ThemeMode.Spring, "Blossom", R.drawable.spring_blossom, R.drawable.spring_blossom_wide),
    SpringDaffodils(ThemeMode.Spring, "Daffodils", R.drawable.spring_daffodils, R.drawable.spring_daffodils_wide),
    SpringNest(ThemeMode.Spring, "Nest", R.drawable.spring_nest, R.drawable.spring_nest_wide),
    SpringRabbit(ThemeMode.Spring, "Rabbit", R.drawable.spring_rabbit, R.drawable.spring_rabbit_wide),
    SummerAcorn(ThemeMode.Summer, "Acorn", R.drawable.summer_acorn, R.drawable.summer_acorn_wide),
    SummerBerries(ThemeMode.Summer, "Berries", R.drawable.summer_berries, R.drawable.summer_berries_wide),
    SummerFoxglove(ThemeMode.Summer, "Foxglove", R.drawable.summer_foxglove, R.drawable.summer_foxglove_wide),
    SummerHedgehog(ThemeMode.Summer, "Hedgehog", R.drawable.summer_hedgehog, R.drawable.summer_hedgehog_wide),
    SummerSquirrel(ThemeMode.Summer, "Squirrel", R.drawable.summer_squirrel, R.drawable.summer_squirrel_wide),
    BeachBottle(ThemeMode.Beach, "Bottle", R.drawable.beach_bottle, R.drawable.beach_bottle_wide),
    BeachDeckchair(ThemeMode.Beach, "Deckchair", R.drawable.beach_deckchair, R.drawable.beach_deckchair_wide),
    BeachLighthouse(ThemeMode.Beach, "Lighthouse", R.drawable.beach_lighthouse, R.drawable.beach_lighthouse_wide),
    BeachSandcastle(ThemeMode.Beach, "Sandcastle", R.drawable.beach_sandcastle, R.drawable.beach_sandcastle_wide),
    BeachSignpost(ThemeMode.Beach, "Signpost", R.drawable.beach_signpost, R.drawable.beach_signpost_wide),
    FallHedgehog(ThemeMode.Fall, "Hedgehog", R.drawable.fall_hedgehog, R.drawable.fall_hedgehog_wide),
    FallPumpkins(ThemeMode.Fall, "Pumpkins", R.drawable.fall_pumpkins, R.drawable.fall_pumpkins_wide),
    FallRaven(ThemeMode.Fall, "Raven", R.drawable.fall_raven, R.drawable.fall_raven_wide),
    FallRobin(ThemeMode.Fall, "Robin", R.drawable.fall_robin, R.drawable.fall_robin_wide),
    FallSquirrel(ThemeMode.Fall, "Squirrel", R.drawable.fall_squirrel, R.drawable.fall_squirrel_wide);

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

    /** Auto, Light and Dark used to be themes of their own; they are the planner now, with that tone. */
    private val _theme = MutableStateFlow(ThemeMode.entries.find { it.name == sp.getString("theme", null) } ?: ThemeMode.Planner)
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    private val _tone = MutableStateFlow(
        (sp.getString("tone", null) ?: sp.getString("theme", null)).let { saved -> Tone.entries.find { it.name == saved } } ?: Tone.Auto
    )
    /** Light or dark, or like the phone. */
    val tone: StateFlow<Tone> = _tone.asStateFlow()

    fun setTheme(mode: ThemeMode) {
        // The tone too: older versions kept it under "theme", which this writes over.
        sp.edit().putString("theme", mode.name).putString("tone", _tone.value.name).apply()
        _theme.value = mode
    }

    fun setTone(tone: Tone) {
        sp.edit().putString("tone", tone.name).apply()
        _tone.value = tone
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

    private val _suggestEmoji = MutableStateFlow(sp.getBoolean("suggestEmoji", true))
    /** Pop up matching emoji while typing a word. */
    val suggestEmoji: StateFlow<Boolean> = _suggestEmoji.asStateFlow()
    fun setSuggestEmoji(v: Boolean) {
        sp.edit().putBoolean("suggestEmoji", v).apply()
        _suggestEmoji.value = v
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
    /** Minutes before an appointment without reminders of its own to remind; -1 means not at all. */
    val eventRemind: StateFlow<Int> = _eventRemind.asStateFlow()
    fun setEventRemind(min: Int) {
        sp.edit().putInt("eventRemind", min).apply()
        _eventRemind.value = min
    }

    /** How the Calendar tab was last shown: "day", "month" or "agenda". */
    var calendarView: String
        get() = sp.getString("calendarView", "month") ?: "month"
        set(v) = sp.edit().putString("calendarView", v).apply()

    private val _morning = MutableStateFlow(sp.getString("morning", "07:30") ?: "07:30")
    /** Time of the morning summary ("07:30"), or "" for none. */
    val morning: StateFlow<String> = _morning.asStateFlow()
    fun setMorning(hhmm: String) {
        sp.edit().putString("morning", hhmm).apply()
        _morning.value = hhmm
    }

    private val _eveningNote = MutableStateFlow(sp.getBoolean("eveningNote", true))
    /** A note on this phone when it's time for the evening close. */
    val eveningNote: StateFlow<Boolean> = _eveningNote.asStateFlow()
    fun setEveningNote(v: Boolean) {
        sp.edit().putBoolean("eveningNote", v).apply()
        _eveningNote.value = v
    }

    /** Request codes of the reminders set with Android, so old ones can be cancelled. */
    var scheduledReminders: Set<String>
        get() = sp.getStringSet("reminders", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("reminders", v).apply()
}

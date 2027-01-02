package io.github.mikamakescode.tudu.data

import androidx.annotation.DrawableRes
import io.github.mikamakescode.tudu.R
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import io.github.mikamakescode.tudu.tr

/** The themes, in the groups Settings shows them in. */
enum class ThemeMode(val label: String, val group: String, val hint: String, val dark: Boolean = false) {
    Auto(tr("Auto"), tr("Classic"), tr("Light or dark, like your phone")),
    Light(tr("Light##theme"), tr("Classic"), tr("Dotted planner paper")),
    Dark(tr("Dark##theme"), tr("Classic"), tr("The planner at night"), dark = true),
    Botanical(tr("Botanical"), tr("Classic"), tr("Ferns and wildflowers on parchment; dark leaves when your phone is dark")),
    Analogue(tr("Analogue"), tr("Classic"), tr("An old leather-bound diary")),
    Black(tr("Black"), tr("Classic"), tr("All black with grey, no pictures behind the page"), dark = true),
    Steampunk(tr("Steampunk"), tr("Classic"), tr("All black with brass details and brass tab pictures"), dark = true),
    Moonstone(tr("Moonstone"), tr("Classic"), tr("Midnight blue with silver details and moonstone tab pictures"), dark = true),
    Night(tr("Stargazer"), tr("Classic"), tr("A full moon and stars, blossom with a wren on its nest, and a small mouse looking up"), dark = true),
    Goose(tr("Goose"), tr("Animals"), tr("A hand-sewn goose with patchwork, buttons and apples; light or dark, like your phone")),
    Cat(tr("Cat"), tr("Animals"), tr("A small adventurer with gems, beetles and a baby dragon; light or dark, like your phone")),
    Hummingbird(tr("Hummingbird"), tr("Animals"), tr("Summer flowers in bright colours on deep teal, painted like an old manuscript, with two hummingbirds"), dark = true),
    Spring(tr("Spring"), tr("Seasons"), tr("Embroidered spring flowers on black linen, with a blue tit, a bumblebee, a snail and a sleeping hedgehog"), dark = true),
    Summer(tr("Summer"), tr("Seasons"), tr("Poppies, daisies and wild strawberries in stained glass, with a swallow, a dragonfly and a frog"), dark = true),
    Beach(tr("Beach"), tr("Seasons"), tr("A mosaic of sea glass and pebbles, with beach roses, a tern, a crab, shells and a starfish"), dark = true),
    Fall(tr("Fall"), tr("Seasons"), tr("A border from a medieval manuscript: a hedgehog knight faces a giant snail, with a fox playing the flute and an owl in a mitre"), dark = true),
    Snow(tr("Snow"), tr("Seasons"), tr("A garland of glass leaves and silver twigs over fresh snow, with a stoat in its winter coat and a sparrow"), dark = true),
    Village(tr("Winter Village"), tr("Seasons"), tr("A snowy village in cut paper at dusk, with lit windows, birches, a crescent moon and a small bird by the feeder"), dark = true),
    Cozy(tr("Cozy Winter"), tr("Seasons"), tr("A knitted border with mittens, stars and a little snow, with cocoa, old books and candles on a crocheted blanket"), dark = true),
    Greenhouse(tr("Winter Greenhouse"), tr("Seasons"), tr("An old greenhouse on a winter evening, with snow on the glass, string lights, an orange tree and an armchair with a cup of something warm"), dark = true),
    Gingerbread(tr("Gingerbread"), tr("Seasons"), tr("A gingerbread town with icing and glowing sugar windows, under a garland of hearts, a star and a small bird"), dark = true),
    Burrow(tr("Under the Snow"), tr("Seasons"), tr("Under a snowy forest floor: a mouse reads by candlelight and a hedgehog sleeps in its bed, with roots, moss and acorns"), dark = true),
    Porcelain(tr("Blue Porcelain"), tr("Seasons"), tr("White porcelain painted in cobalt blue and gold, with two small birds, a teapot, a candle and farms in the snow")),
    Christmas(tr("Christmas"), tr("Seasons"), tr("Evergreen, candles and snowmen, with small lights that twinkle; light or dark, like your phone")),
    NewYear(tr("New Year's Eve"), tr("Seasons"), tr("Fireworks in many colours over a floor of golden glitter, with mirror balls and streamers"), dark = true),
    ;

    /** Analogue, Black, Steampunk, Moonstone and Stargazer have their own marks, so the highlighter colour isn't used there. */
    val hasHighlighter get() = this != Analogue && this != Black && this != Steampunk && this != Moonstone && this != Night

    /** The playful themes, whose tab pictures are shown larger than the usual ones. The plainer themes keep them small. */
    val bigTabs get() = group != "Classic" || this == Moonstone || this == Night || this == Botanical

    /** Light or dark like the phone. The others are always one of the two. */
    val followsPhone get() = this == Auto || this == Botanical || Mascot.of(this) != null
}

/** What a figure is doing, by the tab it is on (the same as POSES in frontend/src/lib/theme.svelte.ts). */
enum class Pose(vararg val tabs: String) {
    Default, Book("journal", "notes"), Walk("workouts", "goals"), Water("plants"), Sleep("evening"), Friends("gather", "wishes");

    companion object {
        fun on(tab: String) = entries.find { tab in it.tabs } ?: Default
    }
}

/**
 * Looks with a garland along the top and a small figure at the end of the page, instead of a picture behind it.
 * The same pictures as on the web (frontend/src/assets/mascots). Sizes are heights in dp.
 */
enum class Mascot(
    val look: ThemeMode,
    @param:DrawableRes val garland: Int, val garlandDp: Int,
    @param:DrawableRes val ground: Int, val groundDp: Int,
    /** The small thing after the title of a page. */
    @param:DrawableRes val mark: Int,
    val figures: Map<Pose, Int>, val figureDp: Int,
    /** Room between the figure and the edge of the screen. */
    val rightDp: Int = 18, val bottomDp: Int = 8,
    /** A grain in the paper. */
    @param:DrawableRes val grain: Int? = null,
    /** Small lights over the garland, in two sets: the first one comes and goes. */
    val lights: List<Int> = emptyList(),
) {
    Goose(
        ThemeMode.Goose, R.drawable.goose_garland, 64, R.drawable.goose_ground, 96, R.drawable.goose_mark,
        mapOf(Pose.Default to R.drawable.goose_default, Pose.Book to R.drawable.goose_book, Pose.Walk to R.drawable.goose_walk,
            Pose.Water to R.drawable.goose_water, Pose.Sleep to R.drawable.goose_sleep), 124, grain = R.drawable.goose_grain,
    ),
    Cat(
        ThemeMode.Cat, R.drawable.cat_garland, 64, R.drawable.cat_ground, 158, R.drawable.cat_mark,
        mapOf(Pose.Default to R.drawable.cat_default, Pose.Book to R.drawable.cat_book, Pose.Walk to R.drawable.cat_walk,
            Pose.Water to R.drawable.cat_water, Pose.Sleep to R.drawable.cat_sleep), 124,
    ),
    Christmas(
        ThemeMode.Christmas, R.drawable.christmas_garland, 82, R.drawable.christmas_ground, 150, R.drawable.christmas_mark,
        mapOf(Pose.Default to R.drawable.christmas_default, Pose.Walk to R.drawable.christmas_walk, Pose.Sleep to R.drawable.christmas_sleep,
            Pose.Friends to R.drawable.christmas_friends), 124, grain = R.drawable.christmas_grain,
        lights = listOf(R.drawable.christmas_twinkle, R.drawable.christmas_twinkle2),
    ),
    ;

    companion object {
        fun of(look: ThemeMode) = entries.find { it.look == look }
    }
}

/**
 * Looks with a scene in the corners of the page: a moon top left and a branch top right above the first line, and
 * something small on the ground after the last one. Cut from one picture, 1024 pixels wide (see ui/SceneUi.kt).
 */
enum class Scene(
    val look: ThemeMode,
    @param:DrawableRes val moon: Int, @param:DrawableRes val branch: Int, @param:DrawableRes val ground: Int,
    /** Repeats all over the open sky. */
    @param:DrawableRes val stars: Int,
    /** The whole picture, small, for Settings. */
    @param:DrawableRes val small: Int,
) {
    Night(ThemeMode.Night, R.drawable.night_moon, R.drawable.night_branch, R.drawable.night_ground, R.drawable.night_stars, R.drawable.night_small),
    ;

    companion object {
        fun of(look: ThemeMode) = entries.find { it.look == look }
    }
}

/**
 * Looks with a border that grows around the page: its top above the first line, and its bottom with the animals after the
 * last one (see ui/BorderUi.kt). Made by scripts from the same pictures as on the web, in frontend/src/assets/borders.
 */
enum class Border(
    val look: ThemeMode,
    /** The whole picture, small, for Settings. */
    @param:DrawableRes val small: Int,
    /** The cloth it is all sewn on, which repeats. */
    @param:DrawableRes val cloth: Int? = null,
    val sewn: Sewn? = null,
    val glass: Glass? = null,
) {
    Spring(
        ThemeMode.Spring, R.drawable.spring_small, R.drawable.spring_cloth,
        sewn = Sewn(
            R.drawable.spring_top_left, R.drawable.spring_top_right, R.drawable.spring_bottom_left, R.drawable.spring_bottom_right,
            R.drawable.spring_bottom_middle, R.drawable.spring_foot, R.drawable.spring_ground,
        ),
    ),
    Summer(
        ThemeMode.Summer, R.drawable.summer_small,
        glass = Glass(
            listOf(
                GlassEnds(1176, R.drawable.summer_top_1176, R.drawable.summer_bottom_1176),
                GlassEnds(1405, R.drawable.summer_top_1405, R.drawable.summer_bottom_1405),
                GlassEnds(1828, R.drawable.summer_top_1828, R.drawable.summer_bottom_1828),
            ),
            R.drawable.summer_left, R.drawable.summer_right,
        ),
    ),
    /** Not glass but a mosaic, made the same way. */
    Beach(
        ThemeMode.Beach, R.drawable.beach_small,
        glass = Glass(
            listOf(
                GlassEnds(1400, R.drawable.beach_top_1400, R.drawable.beach_bottom_1400),
                GlassEnds(1800, R.drawable.beach_top_1800, R.drawable.beach_bottom_1800),
                GlassEnds(2400, R.drawable.beach_top_2400, R.drawable.beach_bottom_2400),
            ),
            R.drawable.beach_left, R.drawable.beach_right, strip = 54, above = 385, below = 700, scale = 0.5f, beside = 5,
        ),
    ),
    /** A vine from the margins of a manuscript, made the same way. */
    Fall(
        ThemeMode.Fall, R.drawable.fall_small,
        glass = Glass(
            listOf(
                GlassEnds(1258, R.drawable.fall_top_1258, R.drawable.fall_bottom_1258),
                GlassEnds(1800, R.drawable.fall_top_1800, R.drawable.fall_bottom_1800),
                GlassEnds(2400, R.drawable.fall_top_2400, R.drawable.fall_bottom_2400),
            ),
            R.drawable.fall_left, R.drawable.fall_right, strip = 84, above = 495, below = 520, scale = 0.45f, beside = 12, lead = 0f,
        ),
    ),
    /** A garland of glass and silver, made the same way. */
    Snow(
        ThemeMode.Snow, R.drawable.snow_small,
        glass = Glass(
            listOf(
                GlassEnds(1560, R.drawable.snow_top_1560, R.drawable.snow_bottom_1560),
                GlassEnds(2100, R.drawable.snow_top_2100, R.drawable.snow_bottom_2100),
                GlassEnds(2800, R.drawable.snow_top_2800, R.drawable.snow_bottom_2800),
            ),
            R.drawable.snow_left, R.drawable.snow_right, strip = 112, above = 610, below = 560, scale = 0.45f, beside = 12, lead = 0f,
        ),
    ),
    /** Fireworks and glitter on black, made the same way. */
    NewYear(
        ThemeMode.NewYear, R.drawable.newyear_small,
        glass = Glass(
            listOf(
                GlassEnds(1000, R.drawable.newyear_top_1000, R.drawable.newyear_bottom_1000),
                GlassEnds(1800, R.drawable.newyear_top_1800, R.drawable.newyear_bottom_1800),
                GlassEnds(2400, R.drawable.newyear_top_2400, R.drawable.newyear_bottom_2400),
            ),
            R.drawable.newyear_left, R.drawable.newyear_right, strip = 50, above = 345, below = 350, scale = 0.5f, beside = 5, lead = 0f,
        ),
    ),
    /** Birches, a village and snow in cut paper, made the same way. */
    Village(
        ThemeMode.Village, R.drawable.village_small,
        glass = Glass(
            listOf(
                GlassEnds(1290, R.drawable.village_top_1290, R.drawable.village_bottom_1290),
                GlassEnds(1896, R.drawable.village_top_1896, R.drawable.village_bottom_1896),
                GlassEnds(2496, R.drawable.village_top_2496, R.drawable.village_bottom_2496),
            ),
            R.drawable.village_left, R.drawable.village_right, strip = 84, above = 515, below = 480, scale = 0.5f, beside = 12, lead = 0f,
        ),
    ),
    /** An old greenhouse with string lights, made the same way. */
    Greenhouse(
        ThemeMode.Greenhouse, R.drawable.greenhouse_small,
        glass = Glass(
            listOf(
                GlassEnds(1372, R.drawable.greenhouse_top_1372, R.drawable.greenhouse_bottom_1372),
                GlassEnds(1800, R.drawable.greenhouse_top_1800, R.drawable.greenhouse_bottom_1800),
                GlassEnds(2400, R.drawable.greenhouse_top_2400, R.drawable.greenhouse_bottom_2400),
            ),
            R.drawable.greenhouse_left, R.drawable.greenhouse_right, strip = 79, above = 465, below = 600, scale = 0.5f, beside = 12, lead = -70f,
        ),
    ),
    /** A gingerbread town with icing, made the same way. */
    Gingerbread(
        ThemeMode.Gingerbread, R.drawable.gingerbread_small,
        glass = Glass(
            listOf(
                GlassEnds(1082, R.drawable.gingerbread_top_1082, R.drawable.gingerbread_bottom_1082),
                GlassEnds(1803, R.drawable.gingerbread_top_1803, R.drawable.gingerbread_bottom_1803),
                GlassEnds(2403, R.drawable.gingerbread_top_2403, R.drawable.gingerbread_bottom_2403),
            ),
            R.drawable.gingerbread_left, R.drawable.gingerbread_right, strip = 64, above = 285, below = 510, scale = 0.5f, beside = 12, lead = -50f,
        ),
    ),
    /** A painted porcelain rim, made the same way. The only one that is light. */
    Porcelain(
        ThemeMode.Porcelain, R.drawable.porcelain_small,
        glass = Glass(
            listOf(
                GlassEnds(1400, R.drawable.porcelain_top_1400, R.drawable.porcelain_bottom_1400),
                GlassEnds(1801, R.drawable.porcelain_top_1801, R.drawable.porcelain_bottom_1801),
                GlassEnds(2561, R.drawable.porcelain_top_2561, R.drawable.porcelain_bottom_2561),
            ),
            R.drawable.porcelain_left, R.drawable.porcelain_right, strip = 80, above = 505, below = 480, scale = 0.5f, beside = 12, lead = 0f, blend = 110,
        ),
    ),
    /** Summer flowers on teal, made the same way. */
    Hummingbird(
        ThemeMode.Hummingbird, R.drawable.hummingbird_small,
        glass = Glass(
            listOf(
                GlassEnds(1000, R.drawable.hummingbird_top_1000, R.drawable.hummingbird_bottom_1000),
                GlassEnds(1800, R.drawable.hummingbird_top_1800, R.drawable.hummingbird_bottom_1800),
                GlassEnds(2400, R.drawable.hummingbird_top_2400, R.drawable.hummingbird_bottom_2400),
            ),
            R.drawable.hummingbird_left, R.drawable.hummingbird_right, strip = 84, above = 400, below = 560, scale = 0.5f, beside = 12, lead = 0f,
        ),
    ),
    /** Wool, cocoa and candles on dark brown, made the same way. */
    Cozy(
        ThemeMode.Cozy, R.drawable.cozy_small,
        glass = Glass(
            listOf(
                GlassEnds(1000, R.drawable.cozy_top_1000, R.drawable.cozy_bottom_1000),
                GlassEnds(1800, R.drawable.cozy_top_1800, R.drawable.cozy_bottom_1800),
                GlassEnds(2400, R.drawable.cozy_top_2400, R.drawable.cozy_bottom_2400),
            ),
            R.drawable.cozy_left, R.drawable.cozy_right, strip = 64, above = 425, below = 540, scale = 0.5f, beside = 12, lead = 0f,
        ),
    ),
    /** Snow and roots over dark earth, with a mouse and a hedgehog in their burrows, made the same way. */
    Burrow(
        ThemeMode.Burrow, R.drawable.burrow_small,
        glass = Glass(
            listOf(
                GlassEnds(1010, R.drawable.burrow_top_1010, R.drawable.burrow_bottom_1010),
                GlassEnds(1800, R.drawable.burrow_top_1800, R.drawable.burrow_bottom_1800),
                GlassEnds(2400, R.drawable.burrow_top_2400, R.drawable.burrow_bottom_2400),
            ),
            R.drawable.burrow_left, R.drawable.burrow_right, strip = 100, above = 440, below = 450, scale = 0.5f, beside = 12, lead = 0f,
        ),
    ),
    ;

    companion object {
        fun of(look: ThemeMode) = entries.find { it.look == look }
    }
}

/** A border of pieces that stand in the corners. 1006 of its pixels are the width of a phone. */
class Sewn(
    @param:DrawableRes val topLeft: Int, @param:DrawableRes val topRight: Int,
    @param:DrawableRes val bottomLeft: Int, @param:DrawableRes val bottomRight: Int,
    /** What stands between the bottom corners: on a phone, and on a wide screen. */
    @param:DrawableRes val middle: Int, @param:DrawableRes val foot: Int,
    /** Runs along the bottom of a wide screen and repeats. */
    @param:DrawableRes val ground: Int,
)

/** A border that is joined all the way round: a top and a bottom as wide as the page (the first ones for phones), and slim strips that repeat down the sides between them. */
class Glass(
    val ends: List<GlassEnds>, @param:DrawableRes val left: Int, @param:DrawableRes val right: Int,
    /** In pixels of the picture: how wide the strips are, and the room kept free above and below the text. */
    val strip: Int = 30, val above: Int = 290, val below: Int = 480,
    /** The size it should have on a wide screen, in dp for a pixel of the picture. */
    val scale: Float = 0.6f,
    /** Extra room beside the text on a phone, in dp. */
    val beside: Int = 2,
    /** The dark line where the strips meet the bottom: lead between panes and gaps between stones; a vine or a garland has none. Less than none: the bottom fades in over the strips. */
    val lead: Float = 3.4f,
    /** Instead of such a line, the strips fade out over this much of the bottom, whose own sides fade in there (that is in its picture). */
    val blend: Int = 0,
)

/** [width]: how many of the picture's own pixels make up the width of the page, whatever size the file is. */
class GlassEnds(val width: Int, @param:DrawableRes val top: Int, @param:DrawableRes val bottom: Int)

/** Highlighter pens, the same ones the web app offers. */
val HIGHLIGHTERS = listOf(
    tr("Yellow") to 0xFFFFE36E,
    tr("Green") to 0xFFB9EC9C,
    tr("Pink") to 0xFFFFB8D2,
    tr("Blue") to 0xFFA9D6FF,
    tr("Orange") to 0xFFFFC58F,
    tr("Lilac") to 0xFFD6C6FF,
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

    private val _theme = MutableStateFlow(savedTheme())
    val theme: StateFlow<ThemeMode> = _theme.asStateFlow()

    private fun savedTheme(): ThemeMode {
        val saved = sp.getString("theme", null) ?: "Auto"
        // Light, Dark and Auto were one theme for a while (Planner), with that choice under a key of its own.
        val name = if (saved in setOf("Planner", "Auto", "Light", "Dark")) sp.getString("tone", null) ?: saved else saved
        return ThemeMode.entries.find { it.name == name } ?: ThemeMode.Auto
    }

    fun setTheme(mode: ThemeMode) {
        sp.edit().putString("theme", mode.name).remove("tone").apply()
        _theme.value = mode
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

package io.github.mikamakescode.tudu.ui

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import android.app.Activity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.Tone

/** The paper planner colours from the web app (frontend/src/app.css). */
@Immutable
data class Paper(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val border: Color,
    val borderStrong: Color,
    val rule: Color,
    val dots: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val side: Color,
    val sideText: Color,
    val sideMuted: Color,
    val pen: Color,
    val danger: Color,
    val prio: List<Color>,
    val hl: Color,
    val onHl: Color = Color(0xFF1F2B40),
    /** Text on a pen-coloured badge. */
    val onPen: Color = Color.White,
    /** The old diary look: textured paper, leather, no highlighter marks. */
    val analogue: Boolean = false,
    val paperTexture: ImageBitmap? = null,
    val edgeTexture: ImageBitmap? = null,
    val leatherTexture: ImageBitmap? = null,
    /** The Plants look for the whole app: a hand-drawn botanical frame behind a frosted sheet. */
    val botanic: Boolean = false,
    /** Plain black with greys (or brass in Steampunk, silver in Moonstone): no dots, no drawings, no highlighter colour. */
    val black: Boolean = false,
    /** The drawing behind every page: the botanical frame, or dark foliage at night (Dark, Analogue and Botanical). */
    val frameImage: ImageBitmap? = null,
    /** A picture the person chose stands behind the page, such as the geese. It is [frameImage]. */
    val picture: Boolean = false,
    /** How strong the wash of paper over the picture is: stronger for dark or tall pictures. */
    val pictureWash: Float = 0.68f,
    /** The upright picture has a border down both sides: where its two copies meet, they change over quickly. */
    val pictureBorder: Boolean = false,
    /** Laid over the picture at night (multiplied), so its pale paper turns dark and the animals stand in moonlight. */
    val night: Color? = null,
    /** The colour behind the picture, where it ends. */
    val behindPicture: Color = bg,
    /** Colour of the big page titles (plum in the botanical look, rose in Goose). */
    val titleInk: Color = text,
    /** Tab pictures of the look's own, by tab key (see [ICON_PACKS]). */
    val icons: Map<String, Int> = emptyMap(),
) {
    /** Highlighter as a soft wash behind selected things. */
    val hlSoft get() = if (analogue) (if (dark) Color(0x1FE6CB87) else Color(0x2E5A370F)) else hl.copy(alpha = if (dark) 0.22f else 0.45f)

    /** Dims a picture or texture for the night; null by day. */
    val nightFilter: ColorFilter? get() = night?.let { ColorFilter.tint(it, BlendMode.Modulate) }
}

/** An old diary, by daylight or (dark) by candlelight. */
fun analoguePaper(dark: Boolean) = if (dark) Paper(
    dark = true,
    bg = Color(0xFF2B1D10), surface = Color(0xFF3A2816), surface2 = Color(0xFF473320),
    border = Color(0xFF523D22), borderStrong = Color(0xFF7C6238), rule = Color(0xFF4F3B20),
    dots = Color.Transparent, text = Color(0xFFECD9B0), muted = Color(0xFFBD9F70),
    accent = Color(0xFFE6CB87), onAccent = Color(0xFF2B1A08),
    side = Color(0xFF140A04), sideText = Color(0xFFE6CB87), sideMuted = Color(0xFFB8975F),
    pen = Color(0xFFEC9A7C), danger = Color(0xFFF08A72), onPen = Color(0xFF2B1A08),
    prio = listOf(Color.Transparent, Color(0xFF8DB3D6), Color(0xFFE3AD52), Color(0xFFEE8168)),
    hl = Color(0xFFE6CB87), onHl = Color(0xFF3A2817),
    analogue = true, night = Color(0xFF574A40),
) else Paper(
    dark = false,
    bg = Color(0xFFC9A86F), surface = Color(0xFFD7BA85), surface2 = Color(0xFFC3A067),
    border = Color(0xFFAF8D57), borderStrong = Color(0xFF926F3F), rule = Color(0xFFAB8954),
    dots = Color.Transparent, text = Color(0xFF2B1A08), muted = Color(0xFF634A2A),
    accent = Color(0xFF3E2A14), onAccent = Color(0xFFECD9AE),
    side = Color(0xFF1C0E06), sideText = Color(0xFFE6CB87), sideMuted = Color(0xFFB8975F),
    pen = Color(0xFF7E2214), danger = Color(0xFF9A2E1D),
    prio = listOf(Color.Transparent, Color(0xFF3D5A76), Color(0xFFA26F1C), Color(0xFF9A2E1D)),
    // Gold, for the tab under your thumb on the leather.
    hl = Color(0xFFE6CB87), onHl = Color(0xFF3A2817),
    analogue = true,
)

/** Parchment, leaf green and plum, from the Plants pages (frontend/src/app.css, data-look="botanical"). */
fun botanicalPaper(dark: Boolean, hl: Color) = if (dark) Paper(
    dark = true,
    bg = Color(0xFF0E1411), surface = Color(0xE6141B16), surface2 = Color(0xE01D271F),
    border = Color(0xFF2B3A2F), borderStrong = Color(0xFF3F5444), rule = Color(0x2E78966E),
    dots = Color.Transparent, text = Color(0xFFE8E3D0), muted = Color(0xFF9DA690),
    accent = Color(0xFFCFE3B8), onAccent = Color(0xFF141B16),
    side = Color(0xFF22122A), sideText = Color(0xFFECDFCA), sideMuted = Color(0xFFA690AB),
    pen = Color(0xFFDFA3C6), danger = Color(0xFFF08A7A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = hl, botanic = true, titleInk = Color(0xFFD1A6D4),
) else Paper(
    dark = false,
    bg = Color(0xFFEFE2C2), surface = Color(0xE6FCF7EA), surface2 = Color(0xD9ECE0C0),
    border = Color(0xFFDCCCA4), borderStrong = Color(0xFFC0AA78), rule = Color(0x47A08750),
    dots = Color.Transparent, text = Color(0xFF2C2A20), muted = Color(0xFF6C664C),
    accent = Color(0xFF3E5F35), onAccent = Color(0xFFFBF6E8),
    side = Color(0xFF3D2140), sideText = Color(0xFFF1E7D3), sideMuted = Color(0xFFC7AEC8),
    pen = Color(0xFF8B3A62), danger = Color(0xFFB4352A),
    prio = listOf(Color.Transparent, Color(0xFF3B7FC4), Color(0xFFD08A12), Color(0xFFC0392B)),
    hl = hl, botanic = true, titleInk = Color(0xFF5B2D5E),
)

fun lightPaper(hl: Color) = Paper(
    dark = false,
    bg = Color(0xFFF6F2E9), surface = Color(0xFFFFFDF8), surface2 = Color(0xFFF3EEE2),
    border = Color(0xFFE6DFCF), borderStrong = Color(0xFFCFC6B2), rule = Color(0xFFEBE4D4),
    dots = Color(0xFFDDD5C3), text = Color(0xFF23324A), muted = Color(0xFF7D7766),
    accent = Color(0xFF23324A), onAccent = Color(0xFFFFFDF8),
    side = Color(0xFF23324A), sideText = Color(0xFFE9E4D8), sideMuted = Color(0xFFA9B0BD),
    pen = Color(0xFFB0553A), danger = Color(0xFFB4352A),
    prio = listOf(Color.Transparent, Color(0xFF3B7FC4), Color(0xFFD08A12), Color(0xFFC0392B)),
    hl = hl,
)

fun darkPaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF12161F), surface = Color(0xFF1A202C), surface2 = Color(0xFF212836),
    border = Color(0xFF2C3445), borderStrong = Color(0xFF3D4659), rule = Color(0xFF262D3B),
    dots = Color(0xFF262D3A), text = Color(0xFFE9E4D8), muted = Color(0xFF9A9A9A),
    accent = Color(0xFFE9E4D8), onAccent = Color(0xFF1A202C),
    side = Color(0xFF0C0F16), sideText = Color(0xFFE9E4D8), sideMuted = Color(0xFF8A909C),
    pen = Color(0xFFF0957A), danger = Color(0xFFF08A7A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = hl,
)

/** All black with greys (frontend/src/app.css, data-look="black"). Priorities and danger keep their colour. */
fun blackPaper() = Paper(
    dark = true,
    bg = Color.Black, surface = Color(0xFF0F0F0F), surface2 = Color(0xFF1B1B1B),
    border = Color(0xFF2A2A2A), borderStrong = Color(0xFF444444), rule = Color(0xFF242424),
    dots = Color.Transparent, text = Color(0xFFE4E4E4), muted = Color(0xFF979797),
    accent = Color(0xFFD6D6D6), onAccent = Color(0xFF0A0A0A),
    side = Color.Black, sideText = Color(0xFFDCDCDC), sideMuted = Color(0xFF8C8C8C),
    pen = Color(0xFFB3B3B3), danger = Color(0xFFF08A7A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = Color(0xFFA6A6A6), onHl = Color(0xFF0A0A0A), onPen = Color(0xFF0A0A0A), black = true,
)

/** All black with brass, and copper for handwriting and counts (frontend/src/app.css, data-look="steampunk"). */
fun steampunkPaper() = Paper(
    dark = true,
    bg = Color.Black, surface = Color(0xFF0E0C08), surface2 = Color(0xFF1C1810),
    border = Color(0xFF372C17), borderStrong = Color(0xFF6E5628), rule = Color(0xFF2A2213),
    dots = Color.Transparent, text = Color(0xFFECE3D0), muted = Color(0xFFA89A7C),
    accent = Color(0xFFD4A24A), onAccent = Color(0xFF120C02),
    side = Color.Black, sideText = Color(0xFFECDCB8), sideMuted = Color(0xFFA08A5C),
    pen = Color(0xFFD9814F), danger = Color(0xFFF08A7A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = Color(0xFFD4A24A), onHl = Color(0xFF120C02), onPen = Color(0xFF120C02), black = true, titleInk = Color(0xFFECC277),
)

/** Midnight blue with silver and pale moonstone blue (frontend/src/app.css, data-look="moonstone"). */
fun moonstonePaper() = Paper(
    dark = true,
    bg = Color(0xFF05070C), surface = Color(0xFF0C0F17), surface2 = Color(0xFF171C28),
    border = Color(0xFF262D3C), borderStrong = Color(0xFF55607A), rule = Color(0xFF1C2230),
    dots = Color.Transparent, text = Color(0xFFE4E7EE), muted = Color(0xFF98A0B2),
    accent = Color(0xFFA9C0F2), onAccent = Color(0xFF0A0F1C),
    side = Color(0xFF05070C), sideText = Color(0xFFDDE2EC), sideMuted = Color(0xFF8A93A6),
    pen = Color(0xFFB9B4DC), danger = Color(0xFFF08A7A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = Color(0xFFA9C0F2), onHl = Color(0xFF0A0F1C), onPen = Color(0xFF0A0F1C), black = true, titleInk = Color(0xFFD5DAE4),
)

/** What the looks with a picture share by day: light parchment, with the colours of the art (frontend/src/pictures.css). */
private fun picturePaper(
    bg: Color, surface: Color, surface2: Color, border: Color, borderStrong: Color, rule: Color, text: Color, muted: Color,
    accent: Color, side: Color, sideText: Color, sideMuted: Color, pen: Color, titleInk: Color, hl: Color,
) = Paper(
    dark = false, bg = bg, surface = surface, surface2 = surface2, border = border, borderStrong = borderStrong, rule = rule,
    dots = Color.Transparent, text = text, muted = muted, accent = accent, onAccent = Color.White,
    side = side, sideText = sideText, sideMuted = sideMuted, pen = pen, danger = Color(0xFFB4352A),
    prio = listOf(Color.Transparent, Color(0xFF3B7FC4), Color(0xFFD08A12), Color(0xFFC0392B)),
    hl = hl, picture = true, titleInk = titleInk,
)

/** Goose. Geese, gingham blue and cherry red. */
private fun goosePaper(hl: Color) = picturePaper(
    bg = Color(0xFFFEFAEE), surface = Color(0xFFFFFEFA), surface2 = Color(0xFFF3F1E3),
    border = Color(0xFFE6DFC9), borderStrong = Color(0xFFAEBDC9), rule = Color(0xFFEBE5D2),
    text = Color(0xFF2F3D52), muted = Color(0xFF59606A), accent = Color(0xFF2F5F8C),
    side = Color(0xFFCFE0F0), sideText = Color(0xFF27435F), sideMuted = Color(0xFF436079),
    pen = Color(0xFFA8323F), titleInk = Color(0xFFA8323F), hl = hl,
)

/** Cat. Lavender, rose and gems. */
private fun catPaper(hl: Color) = picturePaper(
    bg = Color(0xFFFBEBCC), surface = Color(0xFFFFF8EA), surface2 = Color(0xFFF3E8DD),
    border = Color(0xFFE4D3C3), borderStrong = Color(0xFFC3AAC6), rule = Color(0xFFE8D9C4),
    text = Color(0xFF42304F), muted = Color(0xFF675870), accent = Color(0xFF74479A),
    side = Color(0xFFE4D3EC), sideText = Color(0xFF4A2F63), sideMuted = Color(0xFF654A7D),
    pen = Color(0xFFA5305F), titleInk = Color(0xFF74479A), hl = hl,
)

/** Christmas. Holly green and berry red. */
private fun christmasPaper(hl: Color) = picturePaper(
    bg = Color(0xFFFBE9CA), surface = Color(0xFFFFF7E6), surface2 = Color(0xFFF3E6C6),
    border = Color(0xFFE3D0A5), borderStrong = Color(0xFFBDA877), rule = Color(0xFFE8D7B0),
    text = Color(0xFF33291D), muted = Color(0xFF65563D), accent = Color(0xFFA02222),
    side = Color(0xFF254632), sideText = Color(0xFFF6ECD2), sideMuted = Color(0xFFC3CFB4),
    pen = Color(0xFFA02222), titleInk = Color(0xFFA02222), hl = hl,
)

/** Snow. Slate blue and winter berries. */
private fun snowPaper(hl: Color) = picturePaper(
    bg = Color(0xFFF9ECD4), surface = Color(0xFFFFF9EE), surface2 = Color(0xFFE9EBEA),
    border = Color(0xFFD5D8D9), borderStrong = Color(0xFFA3B4C4), rule = Color(0xFFDFDFD6),
    text = Color(0xFF29394A), muted = Color(0xFF53616F), accent = Color(0xFF33608A),
    side = Color(0xFF1D3450), sideText = Color(0xFFE6EFF8), sideMuted = Color(0xFFA9C0D8),
    pen = Color(0xFFA52C33), titleInk = Color(0xFF2F5478), hl = hl,
)

/** Spring. Leaf green and tulip pink. */
private fun springPaper(hl: Color) = picturePaper(
    bg = Color(0xFFFBE9C9), surface = Color(0xFFFFF8E6), surface2 = Color(0xFFEEEBC9),
    border = Color(0xFFDDD8AC), borderStrong = Color(0xFFADB87C), rule = Color(0xFFE4DBB3),
    text = Color(0xFF35381F), muted = Color(0xFF5F6040), accent = Color(0xFF4D6B22),
    side = Color(0xFFDDE6B8), sideText = Color(0xFF37491C), sideMuted = Color(0xFF55662F),
    pen = Color(0xFFB03358), titleInk = Color(0xFFB03358), hl = hl,
)

/** Summer. Oak green and foxglove purple. */
private fun summerPaper(hl: Color) = picturePaper(
    bg = Color(0xFFFBE9C7), surface = Color(0xFFFFF7E4), surface2 = Color(0xFFEAE8C3),
    border = Color(0xFFD8D3A5), borderStrong = Color(0xFFA3AD72), rule = Color(0xFFE1D8AE),
    text = Color(0xFF2F3519), muted = Color(0xFF5C5D3C), accent = Color(0xFF46621D),
    side = Color(0xFF38491D), sideText = Color(0xFFF3EFD2), sideMuted = Color(0xFFC8D0A4),
    pen = Color(0xFF8A3A7C), titleInk = Color(0xFF8A3A7C), hl = hl,
)

/** Beach. Sea blue and coral. */
private fun beachPaper(hl: Color) = picturePaper(
    bg = Color(0xFFFAE8CD), surface = Color(0xFFFFF8EA), surface2 = Color(0xFFE3EBEA),
    border = Color(0xFFD3D8D2), borderStrong = Color(0xFF9DB9C4), rule = Color(0xFFE3DCC5),
    text = Color(0xFF2B3E49), muted = Color(0xFF566469), accent = Color(0xFF1F6681),
    side = Color(0xFFC9E1E9), sideText = Color(0xFF1F4557), sideMuted = Color(0xFF3B6072),
    pen = Color(0xFFB23E28), titleInk = Color(0xFFB23E28), hl = hl,
)

/** Fall. Pumpkin, rust and bark. */
private fun fallPaper(hl: Color) = picturePaper(
    bg = Color(0xFFFBE8C6), surface = Color(0xFFFFF6E4), surface2 = Color(0xFFF5E2C0),
    border = Color(0xFFE6CFA6), borderStrong = Color(0xFFC9A36C), rule = Color(0xFFECD6AE),
    text = Color(0xFF3D2A1C), muted = Color(0xFF6B5238), accent = Color(0xFF9A4A12),
    side = Color(0xFF3A1D0E), sideText = Color(0xFFFBE9CD), sideMuted = Color(0xFFE2C39B),
    pen = Color(0xFFA2360F), titleInk = Color(0xFF8A3A10), hl = hl,
)

/** The colours of a look with a picture, or null for the other looks. */
private fun picturePaper(mode: ThemeMode, hl: Color): Paper? = when (mode) {
    ThemeMode.Goose -> goosePaper(hl)
    ThemeMode.Cat -> catPaper(hl)
    ThemeMode.Christmas -> christmasPaper(hl)
    ThemeMode.Snow -> snowPaper(hl)
    ThemeMode.Spring -> springPaper(hl)
    ThemeMode.Summer -> summerPaper(hl)
    ThemeMode.Beach -> beachPaper(hl)
    ThemeMode.Fall -> fallPaper(hl)
    else -> null
}

/** What they share at night: the same pictures with [night] laid over them. */
private fun nightPaper(
    bg: Color, surface: Color, surface2: Color, border: Color, borderStrong: Color, rule: Color, text: Color, muted: Color,
    accent: Color, side: Color, sideText: Color, sideMuted: Color, pen: Color, titleInk: Color, night: Color, hl: Color,
) = Paper(
    dark = true, bg = bg, surface = surface, surface2 = surface2, border = border, borderStrong = borderStrong, rule = rule,
    dots = Color.Transparent, text = text, muted = muted, accent = accent, onAccent = Color(0xFF1A202C),
    side = side, sideText = sideText, sideMuted = sideMuted, pen = pen, danger = Color(0xFFF08A7A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = hl, picture = true, night = night, titleInk = titleInk,
)

/** The night colours of a look with a picture, or null for the other looks. */
private fun nightPaper(mode: ThemeMode, hl: Color): Paper? = when (mode) {
    ThemeMode.Goose -> nightPaper( // Gingham navy, with the geese in moonlight.
        bg = Color(0xFF141C2A), surface = Color(0xFF1D2738), surface2 = Color(0xFF263247),
        border = Color(0xFF2F3C52), borderStrong = Color(0xFF4A5C78), rule = Color(0xFF29354A),
        text = Color(0xFFECE7DA), muted = Color(0xFFA3ACB9), accent = Color(0xFF9CC4EA),
        side = Color(0xFF0E1522), sideText = Color(0xFFD5E2F0), sideMuted = Color(0xFF8FA3B8),
        pen = Color(0xFFF0959F), titleInk = Color(0xFFF2A3AB), night = Color(0xFF465675), hl = hl,
    )
    ThemeMode.Cat -> nightPaper( // Plum velvet. The tab bar is lighter than the black cats on it.
        bg = Color(0xFF1D1526), surface = Color(0xFF281E33), surface2 = Color(0xFF33273F),
        border = Color(0xFF3E304C), borderStrong = Color(0xFF62507A), rule = Color(0xFF35293F),
        text = Color(0xFFEFE5EE), muted = Color(0xFFB3A3BA), accent = Color(0xFFD0B0EE),
        side = Color(0xFF4B3660), sideText = Color(0xFFF0E4F8), sideMuted = Color(0xFFC9B4D8),
        pen = Color(0xFFF29CBD), titleInk = Color(0xFFD9B6F2), night = Color(0xFF594870), hl = hl,
    )
    ThemeMode.Christmas -> nightPaper( // A dark fir green, with berries.
        bg = Color(0xFF141A14), surface = Color(0xFF1D251D), surface2 = Color(0xFF273127),
        border = Color(0xFF334033), borderStrong = Color(0xFF546653), rule = Color(0xFF293429),
        text = Color(0xFFF1E8D3), muted = Color(0xFFB0AB94), accent = Color(0xFFF0A196),
        side = Color(0xFF0F2417), sideText = Color(0xFFF6ECD2), sideMuted = Color(0xFFA9B89C),
        pen = Color(0xFFF3958A), titleInk = Color(0xFFF3A196), night = Color(0xFF3C5448), hl = hl,
    )
    ThemeMode.Snow -> nightPaper( // A winter night, blue and still.
        bg = Color(0xFF121A24), surface = Color(0xFF1B2531), surface2 = Color(0xFF25313F),
        border = Color(0xFF2F3D4D), borderStrong = Color(0xFF4B6075), rule = Color(0xFF283543),
        text = Color(0xFFE8EBEA), muted = Color(0xFFA2ADB8), accent = Color(0xFFA6CBEE),
        side = Color(0xFF0C131C), sideText = Color(0xFFD8E4EF), sideMuted = Color(0xFF8FA3B6),
        pen = Color(0xFFF0979A), titleInk = Color(0xFFB2D0EE), night = Color(0xFF435A78), hl = hl,
    )
    ThemeMode.Spring -> nightPaper( // Leaves after dusk, and tulip pink.
        bg = Color(0xFF161C12), surface = Color(0xFF20281A), surface2 = Color(0xFF2B3522),
        border = Color(0xFF374329), borderStrong = Color(0xFF57693D), rule = Color(0xFF2D3823),
        text = Color(0xFFEEEAD4), muted = Color(0xFFADAF91), accent = Color(0xFFBDD98C),
        side = Color(0xFF10150B), sideText = Color(0xFFE0E8C2), sideMuted = Color(0xFFA0AC80),
        pen = Color(0xFFF29AB4), titleInk = Color(0xFFF4A6BD), night = Color(0xFF4A5B4C), hl = hl,
    )
    ThemeMode.Summer -> nightPaper( // Deep oak green and foxglove.
        bg = Color(0xFF13190F), surface = Color(0xFF1D2516), surface2 = Color(0xFF28321E),
        border = Color(0xFF344025), borderStrong = Color(0xFF53663A), rule = Color(0xFF2A341F),
        text = Color(0xFFEEEAD2), muted = Color(0xFFABAE8F), accent = Color(0xFFB9D487),
        side = Color(0xFF1A240C), sideText = Color(0xFFF3EFD2), sideMuted = Color(0xFFB0BA8B),
        pen = Color(0xFFDFA8D5), titleInk = Color(0xFFDFA8D5), night = Color(0xFF3F5340), hl = hl,
    )
    ThemeMode.Beach -> nightPaper( // The sea at night, and coral.
        bg = Color(0xFF0F1C24), surface = Color(0xFF172731), surface2 = Color(0xFF20333F),
        border = Color(0xFF2A404D), borderStrong = Color(0xFF45636F), rule = Color(0xFF233641),
        text = Color(0xFFEAE7DA), muted = Color(0xFFA0B0B5), accent = Color(0xFF8FD0E6),
        side = Color(0xFF0A141A), sideText = Color(0xFFD2E5EC), sideMuted = Color(0xFF8CA8B3),
        pen = Color(0xFFF3A08C), titleInk = Color(0xFFF5AB97), night = Color(0xFF3D5B6C), hl = hl,
    )
    ThemeMode.Fall -> nightPaper( // Bark and embers.
        bg = Color(0xFF1E150E), surface = Color(0xFF2A1E15), surface2 = Color(0xFF36281B),
        border = Color(0xFF443222), borderStrong = Color(0xFF6D5034), rule = Color(0xFF392A1C),
        text = Color(0xFFF3E6D0), muted = Color(0xFFBBA386), accent = Color(0xFFF2B073),
        side = Color(0xFF2A1509), sideText = Color(0xFFFBE9CD), sideMuted = Color(0xFFC7A67F),
        pen = Color(0xFFF59A76), titleInk = Color(0xFFF3A87A), night = Color(0xFF62493A), hl = hl,
    )
    else -> null
}?.copy(behindPicture = picturePaper(mode, hl)!!.bg)

/** The colours of a theme, without its pictures: also what the small previews in Settings are drawn with. */
fun paperOf(mode: ThemeMode, dark: Boolean, hl: Color): Paper = when (mode) {
    ThemeMode.Planner -> if (dark) darkPaper(hl) else lightPaper(hl)
    ThemeMode.Botanical -> botanicalPaper(dark, hl)
    ThemeMode.Analogue -> analoguePaper(dark)
    ThemeMode.Black -> blackPaper()
    ThemeMode.Steampunk -> steampunkPaper()
    ThemeMode.Moonstone -> moonstonePaper()
    else -> (if (dark) nightPaper(mode, hl) else picturePaper(mode, hl))!!
}

val LocalPaper = staticCompositionLocalOf { lightPaper(Color(0xFFFFE36E)) }

object Fonts {
    val head = FontFamily(Font(R.font.fraunces_bold, FontWeight.Bold), Font(R.font.fraunces_semibold, FontWeight.SemiBold))
    val hand = FontFamily(Font(R.font.caveat_semibold, FontWeight.SemiBold))
    val body = FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
    )
}

/** The three typefaces of a look, and how heavy its headings and handwriting are. */
@Immutable
data class FontSet(
    val head: FontFamily,
    val body: FontFamily,
    val hand: FontFamily,
    val headWeight: FontWeight,
    val handWeight: FontWeight,
    val bodySize: Float,
)

val PlannerFonts = FontSet(Fonts.head, Fonts.body, Fonts.hand, FontWeight.Bold, FontWeight.SemiBold, 17f)

@OptIn(ExperimentalTextApi::class)
val DiaryFonts by lazy {
    fun garamond(w: Int) = Font(R.font.eb_garamond, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    FontSet(
        head = FontFamily(Font(R.font.im_fell_english, FontWeight.Normal)),
        body = FontFamily(garamond(400), garamond(500), garamond(600)),
        hand = FontFamily(Font(R.font.la_belle_aurore, FontWeight.Normal)),
        headWeight = FontWeight.Normal,
        handWeight = FontWeight.Normal,
        bodySize = 18f,
    )
}

val LocalFonts = staticCompositionLocalOf { PlannerFonts }

object Type {
    private val f: FontSet @Composable @ReadOnlyComposable get() = LocalFonts.current
    val title: TextStyle @Composable @ReadOnlyComposable get() = TextStyle(fontFamily = f.head, fontWeight = f.headWeight, fontSize = 40.sp, lineHeight = 44.sp)
    val heading: TextStyle @Composable @ReadOnlyComposable get() = TextStyle(fontFamily = f.head, fontWeight = f.headWeight, fontSize = 24.sp, lineHeight = 28.sp)
    val hand: TextStyle @Composable @ReadOnlyComposable get() = TextStyle(fontFamily = f.hand, fontWeight = f.handWeight, fontSize = 24.sp, lineHeight = 28.sp)
    val handSmall: TextStyle @Composable @ReadOnlyComposable get() = TextStyle(fontFamily = f.hand, fontWeight = f.handWeight, fontSize = 20.sp, lineHeight = 24.sp)
    val body: TextStyle @Composable @ReadOnlyComposable get() = TextStyle(fontFamily = f.body, fontSize = f.bodySize.sp, lineHeight = 23.sp)
    /** What people write in Pigeon Post, a step larger than the rest. */
    val message: TextStyle @Composable @ReadOnlyComposable get() = TextStyle(fontFamily = f.body, fontSize = (f.bodySize + 4).sp, lineHeight = 29.sp)
    val small: TextStyle @Composable @ReadOnlyComposable get() = TextStyle(fontFamily = f.body, fontSize = (f.bodySize - 3).sp, lineHeight = 18.sp)
    val label: TextStyle @Composable @ReadOnlyComposable get() = TextStyle(fontFamily = f.body, fontWeight = FontWeight.SemiBold, fontSize = (f.bodySize - 3).sp, lineHeight = 18.sp)
}

/** Whether a theme is dark right now: always, by the person's choice, or because the phone is. */
@Composable
@ReadOnlyComposable
fun isDark(mode: ThemeMode, tone: Tone): Boolean = mode.alwaysDark || when (tone) {
    Tone.Auto -> isSystemInDarkTheme()
    Tone.Light -> false
    Tone.Dark -> true
}

@Composable
fun TuduTheme(mode: ThemeMode, highlighter: Long, tone: Tone = Tone.Auto, content: @Composable () -> Unit) {
    val dark = isDark(mode, tone)
    val colours = paperOf(mode, dark, Color(highlighter))
    val paper = when {
        mode == ThemeMode.Analogue -> colours.copy(
            paperTexture = ImageBitmap.imageResource(R.drawable.analogue_paper),
            edgeTexture = ImageBitmap.imageResource(R.drawable.analogue_edges),
            leatherTexture = ImageBitmap.imageResource(R.drawable.analogue_leather),
            frameImage = ImageBitmap.imageResource(R.drawable.botanic_frame),
        )
        mode == ThemeMode.Botanical -> colours.copy(
            frameImage = ImageBitmap.imageResource(if (dark) R.drawable.botanic_foliage else R.drawable.botanic_frame),
        )
        mode == ThemeMode.Planner && dark -> colours.copy(frameImage = ImageBitmap.imageResource(R.drawable.botanic_foliage))
        colours.picture -> {
            val pictures by Tudu.prefs.pictures.collectAsState()
            val upright = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
            val picture = pictures.getValue(mode)
            val image = if (upright) picture.image else picture.wide
            colours.copy(frameImage = image?.let { ImageBitmap.imageResource(it) }).let {
                // The geese on phones are pale, so they need less paper over them.
                if (upright && mode == ThemeMode.Goose) it.copy(pictureBorder = true, pictureWash = if (dark) 0.6f else 0.45f) else it
            }
        }
        else -> colours
    }.copy(icons = ICON_PACKS[mode].orEmpty())
    val fonts = if (paper.analogue) DiaryFonts else PlannerFonts
    // Dark status bar icons on light paper, light ones at night.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val scheme = if (dark) {
        darkColorScheme(
            primary = paper.accent, onPrimary = paper.onAccent, background = paper.bg, onBackground = paper.text,
            surface = paper.surface, onSurface = paper.text, surfaceVariant = paper.surface2,
            onSurfaceVariant = paper.muted, outline = paper.borderStrong, outlineVariant = paper.border,
            secondaryContainer = paper.hlSoft, onSecondaryContainer = paper.text, error = paper.danger,
            surfaceContainer = paper.surface, surfaceContainerHigh = paper.surface, surfaceContainerHighest = paper.surface2,
            surfaceContainerLow = paper.surface, primaryContainer = paper.hlSoft, onPrimaryContainer = paper.text,
        )
    } else {
        lightColorScheme(
            primary = paper.accent, onPrimary = paper.onAccent, background = paper.bg, onBackground = paper.text,
            surface = paper.surface, onSurface = paper.text, surfaceVariant = paper.surface2,
            onSurfaceVariant = paper.muted, outline = paper.borderStrong, outlineVariant = paper.border,
            secondaryContainer = paper.hlSoft, onSecondaryContainer = paper.text, error = paper.danger,
            surfaceContainer = paper.surface, surfaceContainerHigh = paper.surface, surfaceContainerHighest = paper.surface2,
            surfaceContainerLow = paper.surface, primaryContainer = paper.hlSoft, onPrimaryContainer = paper.text,
        )
    }
    val typography = Typography().let { t ->
        Typography(
            displayLarge = t.displayLarge.copy(fontFamily = fonts.head),
            headlineLarge = t.headlineLarge.copy(fontFamily = fonts.head, fontWeight = FontWeight.Bold),
            headlineMedium = t.headlineMedium.copy(fontFamily = fonts.head, fontWeight = FontWeight.Bold),
            headlineSmall = t.headlineSmall.copy(fontFamily = fonts.head, fontWeight = FontWeight.Bold),
            titleLarge = t.titleLarge.copy(fontFamily = fonts.head, fontWeight = FontWeight.Bold),
            titleMedium = t.titleMedium.copy(fontFamily = fonts.body, fontWeight = FontWeight.SemiBold),
            titleSmall = t.titleSmall.copy(fontFamily = fonts.body),
            bodyLarge = t.bodyLarge.copy(fontFamily = fonts.body),
            bodyMedium = t.bodyMedium.copy(fontFamily = fonts.body),
            bodySmall = t.bodySmall.copy(fontFamily = fonts.body),
            labelLarge = t.labelLarge.copy(fontFamily = fonts.body, fontWeight = FontWeight.SemiBold),
            labelMedium = t.labelMedium.copy(fontFamily = fonts.body),
            labelSmall = t.labelSmall.copy(fontFamily = fonts.body),
        )
    }
    CompositionLocalProvider(LocalPaper provides paper, LocalFonts provides fonts) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}

/**
 * Dotted planner paper, every 18dp like the web app; or the old diary's yellowed page.
 * Dark and Analogue draw the plant pages' drawing behind every page: dark foliage at night,
 * the faded botanical frame on the diary paper.
 */
fun Modifier.dottedPaper(paper: Paper): Modifier = if (paper.analogue && paper.paperTexture != null) {
    this.background(paper.bg).drawWithCache {
        val shader = ImageShader(paper.paperTexture, TileMode.Repeated, TileMode.Repeated).apply {
            setLocalMatrix(android.graphics.Matrix().apply { setScale(density / 1.5f, density / 1.5f) })
        }
        val brush = ShaderBrush(shader)
        val frame = paper.frameImage?.let { cover(it, size) }
        val inset = 8.dp.toPx()
        val corner = 4.dp.toPx()
        val dim = paper.nightFilter
        val sheet = if (paper.dark) Color(0xCC2B1C0E) else Color(0xB8F0DEB4)
        onDrawBehind {
            drawRect(brush, colorFilter = dim)
            frame?.let { (img, offset, dst) ->
                drawImage(img, dstOffset = offset, dstSize = dst, alpha = 0.7f, colorFilter = dim)
                // A pale sheet over the middle, as on the plant pages, so text stays easy to read over the drawing.
                drawRoundRect(
                    sheet, topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset), cornerRadius = CornerRadius(corner, corner),
                )
                drawRect(brush, topLeft = Offset(inset, inset), size = Size(size.width - inset * 2, size.height - inset), alpha = 0.35f, colorFilter = dim)
            }
            paper.edgeTexture?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt()), colorFilter = dim) }
        }
    }
} else if (paper.botanic && paper.frameImage != null) botanicPaper(paper)
else if (paper.black) this.background(paper.bg)
else if (paper.picture) picturePage(paper)
else if (paper.dark && paper.frameImage != null) nightFoliage(paper)
else paperDots(paper)

/** Where an image goes to fill [size], cropped to cover it and centred. */
private fun cover(img: ImageBitmap, size: Size): Triple<ImageBitmap, IntOffset, IntSize> {
    val scale = maxOf(size.width / img.width, size.height / img.height)
    val w = img.width * scale
    val h = img.height * scale
    return Triple(img, IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()), IntSize(w.toInt(), h.toInt()))
}

/**
 * Looks with a picture, such as Goose: it stands on the bottom of the page, under a thin wash of paper so a list that
 * scrolls over it stays easy to read. Phones differ a lot in height, so rather than cropping the sides, an upright
 * picture keeps the width of the screen and is laid down twice: standing on the bottom, and hanging from the top,
 * fading out before halfway. The two meet in its plain middle, above the animals.
 */
private fun Modifier.picturePage(paper: Paper): Modifier = this.background(paper.night?.let { multiply(paper.behindPicture, it) } ?: paper.bg).drawWithCache {
    val img = paper.frameImage ?: return@drawWithCache onDrawBehind {}
    val upright = img.height > img.width
    val (_, offset, dst) =
        if (upright) Triple(img, IntOffset.Zero, IntSize(size.width.toInt(), (size.width * img.height / img.width).toInt()))
        else cover(img, size)
    val fade = Brush.verticalGradient(
        listOf(Color.Black, Color.Transparent),
        startY = if (paper.pictureBorder) minOf(size.height * 0.47f, size.width * 0.86f) else minOf(size.height * 0.30f, size.width * 0.60f),
        endY = if (paper.pictureBorder) minOf(size.height * 0.50f, size.width * 0.92f) else minOf(size.height * 0.43f, size.width * 0.85f),
    )
    val layer = Paint()
    val dim = paper.nightFilter
    onDrawBehind {
        drawImage(img, dstOffset = offset.copy(y = size.height.toInt() - dst.height), dstSize = dst, colorFilter = dim)
        if (upright) {
            drawContext.canvas.saveLayer(Rect(Offset.Zero, size), layer)
            drawImage(img, dstSize = dst, colorFilter = dim)
            drawRect(fade, blendMode = BlendMode.DstIn)
            drawContext.canvas.restore()
        }
        drawRect(paper.bg, alpha = paper.pictureWash)
    }
}

private fun multiply(a: Color, b: Color) = Color(a.red * b.red, a.green * b.green, a.blue * b.blue)

/** Dark mode: the leaves from the plant pages, dimmed towards the middle so text stays easy to read. */
private fun Modifier.nightFoliage(paper: Paper): Modifier = this.background(paper.bg).drawWithCache {
    val (img, offset, dst) = cover(paper.frameImage!!, size)
    val night = Brush.radialGradient(
        0.35f to Color(0xF20E1411), 1f to Color(0x8C0E1411),
        center = Offset(size.width / 2, size.height / 2), radius = size.maxDimension * 0.62f,
    )
    onDrawBehind {
        drawImage(img, dstOffset = offset, dstSize = dst, alpha = 0.75f)
        drawRect(night)
    }
}

/**
 * The botanical look: the drawing fills the screen (cropped to cover it), and a frosted
 * sheet sits over the middle so text stays easy to read. At night the leaves are dimmed.
 */
private fun Modifier.botanicPaper(paper: Paper): Modifier = this.background(paper.bg).drawWithCache {
    val img = paper.frameImage!!
    val scale = maxOf(size.width / img.width, size.height / img.height)
    val w = img.width * scale
    val h = img.height * scale
    val offset = IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt())
    val inset = 8.dp.toPx()
    val radius = 16.dp.toPx()
    val night = Brush.radialGradient(
        0.35f to Color(0xEB0E1411), 1f to Color(0x8C0E1411),
        center = Offset(size.width / 2, size.height / 2), radius = size.maxDimension * 0.62f,
    )
    onDrawBehind {
        drawImage(img, dstOffset = offset, dstSize = IntSize(w.toInt(), h.toInt()), alpha = if (paper.dark) 0.8f else 1f)
        if (paper.dark) drawRect(night)
        drawRoundRect(
            paper.surface.copy(alpha = 0.94f), topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2, size.height - inset),
            cornerRadius = CornerRadius(radius, radius),
        )
    }
}

/** A strip of the diary's dark leather, e.g. behind the tabs. */
fun Modifier.leather(paper: Paper): Modifier = if (paper.leatherTexture == null) this.background(paper.side) else
    this.background(paper.side).drawWithCache {
        val shader = ImageShader(paper.leatherTexture, TileMode.Repeated, TileMode.Repeated).apply {
            setLocalMatrix(android.graphics.Matrix().apply { setScale(density / 1.5f, density / 1.5f) })
        }
        val brush = ShaderBrush(shader)
        onDrawBehind { drawRect(brush) }
    }

private fun Modifier.paperDots(paper: Paper): Modifier = this
    .background(paper.bg)
    .drawBehind {
        val step = 18.dp.toPx()
        val r = 1.1.dp.toPx()
        var y = step / 2
        while (y < size.height) {
            var x = step / 2
            while (x < size.width) {
                drawCircle(paper.dots, r, Offset(x, y))
                x += step
            }
            y += step
        }
    }

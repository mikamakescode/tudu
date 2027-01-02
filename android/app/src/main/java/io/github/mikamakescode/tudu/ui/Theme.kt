package io.github.mikamakescode.tudu.ui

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
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import android.app.Activity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.data.Mascot
import io.github.mikamakescode.tudu.data.Border
import io.github.mikamakescode.tudu.data.Scene
import io.github.mikamakescode.tudu.data.ThemeMode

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
    /** A garland along the top and a figure at the end of the page (see [Page]). */
    val mascot: Mascot? = null,
    /** A moon, a branch and a bit of ground in the corners of the page (see [Page]). */
    val scene: Scene? = null,
    /** A border around the page (see [Page]). */
    val frame: Border? = null,
    /** Colour of the big page titles (plum in the botanical look). */
    val titleInk: Color = text,
    /** Colour of the handwritten headings. */
    val headInk: Color = muted,
    /** Tab pictures of the look's own, by tab key (see [ICON_PACKS]). */
    val icons: Map<String, Int> = emptyMap(),
    /** The tab pictures are shown larger (see [ThemeMode.bigTabs]). */
    val bigTabs: Boolean = false,
) {
    /** Highlighter as a soft wash behind selected things. */
    val hlSoft get() = if (analogue) Color(0x2E5A370F) else hl.copy(alpha = if (dark) 0.22f else 0.45f)
}

fun analoguePaper() = Paper(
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

/** Stargazer: blossom white and violet on a sky that is nearly black (frontend/src/pictures.css, data-look="night"). */
fun nightPaper() = Paper(
    dark = true,
    bg = Color(0xFF00070F), surface = Color(0xFF07111C), surface2 = Color(0xFF111D2B),
    border = Color(0xFF1D2B3B), borderStrong = Color(0xFF4A5A70), rule = Color(0xFF172433),
    dots = Color.Transparent, text = Color(0xFFECE9E4), muted = Color(0xFF9BA6B5),
    accent = Color(0xFFB3A6F5), onAccent = Color(0xFF0D0A22),
    side = Color(0xFF000306), sideText = Color(0xFFE8E6E2), sideMuted = Color(0xFF8F9AA9),
    pen = Color(0xFFC9A7E8), danger = Color(0xFFF08A7A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = Color(0xFFA99BF0), onHl = Color(0xFF0D0A22), onPen = Color(0xFF150A22), black = true,
    titleInk = Color(0xFFF6F1EA), headInk = Color(0xFFA9C795),
)

/** What the looks with a mascot share: plain paper in the colours of the art, light or dark (frontend/src/pictures.css). */
private fun mascotPaper(
    dark: Boolean, bg: Color, surface: Color, surface2: Color, border: Color, borderStrong: Color, rule: Color, text: Color, muted: Color,
    accent: Color, side: Color, sideText: Color, sideMuted: Color, pen: Color, titleInk: Color, headInk: Color, hl: Color,
    onAccent: Color = Color.White, onPen: Color = Color.White,
) = Paper(
    dark = dark, bg = bg, surface = surface, surface2 = surface2, border = border, borderStrong = borderStrong, rule = rule,
    dots = Color.Transparent, text = text, muted = muted, accent = accent, onAccent = onAccent,
    side = side, sideText = sideText, sideMuted = sideMuted, pen = pen, danger = if (dark) Color(0xFFF08A7A) else Color(0xFFB4352A),
    prio = if (dark) listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A))
        else listOf(Color.Transparent, Color(0xFF3B7FC4), Color(0xFFD08A12), Color(0xFFC0392B)),
    hl = hl, onPen = onPen, titleInk = titleInk, headInk = headInk,
)

/** Goose. Olive, cherry red and mustard. */
private fun goosePaper(dark: Boolean, hl: Color) = if (dark) mascotPaper(
    dark = true,
    bg = Color(0xFF1D1F14), surface = Color(0xFF272A1C), surface2 = Color(0xFF303423),
    border = Color(0xFF3B3F2B), borderStrong = Color(0xFF5A5F41), rule = Color(0xFF343826),
    text = Color(0xFFF1E8D0), muted = Color(0xFFB3AB8C), accent = Color(0xFFE8B04A),
    side = Color(0xFF14160E), sideText = Color(0xFFF1E8D0), sideMuted = Color(0xFFA49D80),
    pen = Color(0xFFEE8B78), titleInk = Color(0xFFEE8B78), headInk = Color(0xFFB9C07F),
    onAccent = Color(0xFF26210F), onPen = Color(0xFF2A120D), hl = hl,
) else mascotPaper(
    dark = false,
    bg = Color(0xFFF1E4C4), surface = Color(0xFFFBF4E1), surface2 = Color(0xFFEADCB8),
    border = Color(0xFFD9C9A0), borderStrong = Color(0xFFAD9D6E), rule = Color(0xFFDFD0AA),
    text = Color(0xFF38331F), muted = Color(0xFF615938), accent = Color(0xFF9C2B2B),
    side = Color(0xFF575C33), sideText = Color(0xFFFBF3DE), sideMuted = Color(0xFFD9D3AE),
    pen = Color(0xFFA8322F), titleInk = Color(0xFF9C2B2B), headInk = Color(0xFF586026),
    hl = hl,
)

/** Cat. Violet, turquoise, raspberry and gold. */
private fun catPaper(dark: Boolean, hl: Color) = if (dark) mascotPaper(
    dark = true,
    bg = Color(0xFF1D1540), surface = Color(0xFF281E54), surface2 = Color(0xFF33276A),
    border = Color(0xFF41347E), borderStrong = Color(0xFF6857AD), rule = Color(0xFF372B6C),
    text = Color(0xFFF3EDFF), muted = Color(0xFFB9ACDE), accent = Color(0xFF5DDCCF),
    side = Color(0xFF140D30), sideText = Color(0xFFF3EDFF), sideMuted = Color(0xFFA698D2),
    pen = Color(0xFFFF8DC0), titleInk = Color(0xFFFFD36B), headInk = Color(0xFF6FE0D3),
    onAccent = Color(0xFF0C2B2C), onPen = Color(0xFF3A0A22), hl = hl,
) else mascotPaper(
    dark = false,
    bg = Color(0xFFECE5FA), surface = Color(0xFFFBF9FF), surface2 = Color(0xFFE3DAF5),
    border = Color(0xFFD3C6EC), borderStrong = Color(0xFFA592CF), rule = Color(0xFFDDD2F0),
    text = Color(0xFF2C2150), muted = Color(0xFF5F5385), accent = Color(0xFF6636B3),
    side = Color(0xFF46288C), sideText = Color(0xFFF6F0FF), sideMuted = Color(0xFFCDBDF0),
    pen = Color(0xFFB01E68), titleInk = Color(0xFF6636B3), headInk = Color(0xFF0B6A70),
    hl = hl,
)

/** Christmas. Firelight, evergreen and dried orange. */
private fun christmasPaper(dark: Boolean, hl: Color) = if (dark) mascotPaper(
    dark = true,
    bg = Color(0xFF1D1712), surface = Color(0xFF2A211A), surface2 = Color(0xFF362B21),
    border = Color(0xFF45382B), borderStrong = Color(0xFF6B5842), rule = Color(0xFF3A2F24),
    text = Color(0xFFF6E9D3), muted = Color(0xFFBDA98B), accent = Color(0xFFF0A850),
    side = Color(0xFF121A14), sideText = Color(0xFFF6E9D3), sideMuted = Color(0xFFA3AB90),
    pen = Color(0xFFF2A36B), titleInk = Color(0xFFF6BD6C), headInk = Color(0xFFB2C293),
    onAccent = Color(0xFF2C1A07), onPen = Color(0xFF331606), hl = hl,
) else mascotPaper(
    dark = false,
    bg = Color(0xFFEFE3CD), surface = Color(0xFFFBF4E6), surface2 = Color(0xFFE8D9BD),
    border = Color(0xFFDBC9A7), borderStrong = Color(0xFFAE9772), rule = Color(0xFFE2D2B3),
    text = Color(0xFF32281D), muted = Color(0xFF64543F), accent = Color(0xFF93450F),
    side = Color(0xFF26372B), sideText = Color(0xFFF7ECD6), sideMuted = Color(0xFFC4C9AE),
    pen = Color(0xFF96400F), titleInk = Color(0xFF2F4D38), headInk = Color(0xFF3D5836),
    hl = hl,
)

/** Snow: ice blue, silver and night violet on black, for the garland of glass (data-look="snow"). */
private fun snowPaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF000000), surface = Color(0xFF080A10), surface2 = Color(0xFF121722),
    border = Color(0xFF242D40), borderStrong = Color(0xFF56678A), rule = Color(0xFF1C2332),
    dots = Color.Transparent, text = Color(0xFFEEF2F8), muted = Color(0xFF9FABC0),
    accent = Color(0xFF8FC7EA), onAccent = Color(0xFF06202F),
    side = Color(0xFF030408), sideText = Color(0xFFE8EEF6), sideMuted = Color(0xFF929EB4),
    pen = Color(0xFFA9A5F2), danger = Color(0xFFF0899A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = hl, onPen = Color(0xFF0F0B2A), black = true, titleInk = Color(0xFFCFE0F7), headInk = Color(0xFF8FD0D6),
)

/** Spring: primrose, moss and violet on black linen (frontend/src/pictures.css, data-look="spring"). */
private fun springPaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF000001), surface = Color(0xFF0C0D09), surface2 = Color(0xFF181A12),
    border = Color(0xFF2B2E1F), borderStrong = Color(0xFF5D6140), rule = Color(0xFF23261A),
    dots = Color.Transparent, text = Color(0xFFF0EADB), muted = Color(0xFFA8A68F),
    accent = Color(0xFFB9C65C), onAccent = Color(0xFF14170A),
    side = Color(0xFF080906), sideText = Color(0xFFECE6D6), sideMuted = Color(0xFF9C9A84),
    pen = Color(0xFFB7A2E6), danger = Color(0xFFF08A7A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = hl, onPen = Color(0xFF150C28), black = true, titleInk = Color(0xFFF3D06A), headInk = Color(0xFFB9C65C),
)

/** Summer: poppy red, honey yellow and leaf green on black, for the stained glass (data-look="summer"). */
private fun summerPaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF000000), surface = Color(0xFF0A0D10), surface2 = Color(0xFF141A1F),
    border = Color(0xFF24303A), borderStrong = Color(0xFF4C6472), rule = Color(0xFF1E272E),
    dots = Color.Transparent, text = Color(0xFFF3EFE2), muted = Color(0xFFA3ADAD),
    accent = Color(0xFFF2B632), onAccent = Color(0xFF1A1200),
    side = Color(0xFF030507), sideText = Color(0xFFF0ECDF), sideMuted = Color(0xFF95A2A6),
    pen = Color(0xFF8AB8FF), danger = Color(0xFFF08A7A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = hl, onPen = Color(0xFF061226), black = true, titleInk = Color(0xFFF4583A), headInk = Color(0xFFB5C832),
)

/** Beach: sea glass, beach rose and marram grass on black, for the mosaic (data-look="beach"). */
private fun beachPaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF000000), surface = Color(0xFF080C0D), surface2 = Color(0xFF121A1B),
    border = Color(0xFF223033), borderStrong = Color(0xFF4A6468), rule = Color(0xFF1B2628),
    dots = Color.Transparent, text = Color(0xFFEEEFE9), muted = Color(0xFF9FADAC),
    accent = Color(0xFF7FCABF), onAccent = Color(0xFF04211D),
    side = Color(0xFF030606), sideText = Color(0xFFE9EDE8), sideMuted = Color(0xFF91A1A1),
    pen = Color(0xFF8FB4F0), danger = Color(0xFFF08A7A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = hl, onPen = Color(0xFF061226), black = true, titleInk = Color(0xFFEEB0BF), headInk = Color(0xFFA3B06A),
)

/** Fall: gold leaf, rust and moss on black, for the manuscript border (data-look="fall"). */
private fun fallPaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF000000), surface = Color(0xFF0D0A07), surface2 = Color(0xFF1C150D),
    border = Color(0xFF3A2B19), borderStrong = Color(0xFF7D6136), rule = Color(0xFF2A2015),
    dots = Color.Transparent, text = Color(0xFFF3EAD8), muted = Color(0xFFB5A587),
    accent = Color(0xFFE0AD4A), onAccent = Color(0xFF241703),
    side = Color(0xFF060402), sideText = Color(0xFFEFE5D2), sideMuted = Color(0xFFA89878),
    pen = Color(0xFFE08A72), danger = Color(0xFFF08A7A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = hl, onPen = Color(0xFF260A04), black = true, titleInk = Color(0xFFE9BD62), headInk = Color(0xFFA9AD5A),
)

/** New Year's Eve: champagne gold, pink and turquoise sparks on black (data-look="newyear"). */
private fun newYearPaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF000000), surface = Color(0xFF0C0A0D), surface2 = Color(0xFF1A161C),
    border = Color(0xFF342B38), borderStrong = Color(0xFF75627A), rule = Color(0xFF262028),
    dots = Color.Transparent, text = Color(0xFFF6EFE4), muted = Color(0xFFB3A8B4),
    accent = Color(0xFFF2C14E), onAccent = Color(0xFF211600),
    side = Color(0xFF050406), sideText = Color(0xFFF2EADE), sideMuted = Color(0xFFA699A8),
    pen = Color(0xFF5FD3DC), danger = Color(0xFFF08A7A),
    prio = listOf(Color.Transparent, Color(0xFF7AB4EC), Color(0xFFF0B54A), Color(0xFFF07A6A)),
    hl = hl, onPen = Color(0xFF04211F), black = true, titleInk = Color(0xFFFFD27A), headInk = Color(0xFFFF86B8),
)

/** Hummingbird: sunny yellow, coral and pink on deep teal (data-look="hummingbird"). */
private fun hummingbirdPaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF00445B), surface = Color(0xFF053B4E), surface2 = Color(0xFF0B4D63),
    border = Color(0xFF23657A), borderStrong = Color(0xFF6BA3B0), rule = Color(0xFF1B5A6F),
    dots = Color.Transparent, text = Color(0xFFFFF6E6), muted = Color(0xFFB5D0D3),
    accent = Color(0xFFFFB38F), onAccent = Color(0xFF33130A),
    side = Color(0xFF00303F), sideText = Color(0xFFFBF1DF), sideMuted = Color(0xFFA2C1C6),
    pen = Color(0xFFA5E3A0), danger = Color(0xFFFF9D8C),
    prio = listOf(Color.Transparent, Color(0xFF8CC6F5), Color(0xFFF7C25C), Color(0xFFFF8F7C)),
    hl = hl, onPen = Color(0xFF0A2A14), titleInk = Color(0xFFFFD35C), headInk = Color(0xFFFFA9C8),
)

/** Winter Village: snow white, lilac and the yellow of lit windows on dusky blue (data-look="village"). */
private fun villagePaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF132743), surface = Color(0xFF1A3152), surface2 = Color(0xFF223B60),
    border = Color(0xFF37527A), borderStrong = Color(0xFF8297B8), rule = Color(0xFF2C466C),
    dots = Color.Transparent, text = Color(0xFFF4F2F8), muted = Color(0xFFB4C0D6),
    accent = Color(0xFFF6C878), onAccent = Color(0xFF2A1A05),
    side = Color(0xFF0D1C33), sideText = Color(0xFFEEF0F8), sideMuted = Color(0xFFA3B0C8),
    pen = Color(0xFFB9AEF0), danger = Color(0xFFFF9D8C),
    prio = listOf(Color.Transparent, Color(0xFF8CC6F5), Color(0xFFF7C25C), Color(0xFFFF8F7C)),
    hl = hl, onPen = Color(0xFF1A1440), titleInk = Color(0xFFFFD58A), headInk = Color(0xFFC6B9F2),
)

/** Cozy Winter: wool, cocoa and candlelight on the darkest brown (data-look="cozy"). */
private fun cozyPaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF160B05), surface = Color(0xFF24150C), surface2 = Color(0xFF321F14),
    border = Color(0xFF4A3122), borderStrong = Color(0xFF8D6C50), rule = Color(0xFF38241A),
    dots = Color.Transparent, text = Color(0xFFF7EAD6), muted = Color(0xFFCBB195),
    accent = Color(0xFFF0A94E), onAccent = Color(0xFF2A1405),
    side = Color(0xFF1F120A), sideText = Color(0xFFF5E8D3), sideMuted = Color(0xFFBFA588),
    pen = Color(0xFFA9C98D), danger = Color(0xFFFF9D8C),
    prio = listOf(Color.Transparent, Color(0xFF8CC6F5), Color(0xFFF7C25C), Color(0xFFFF8F7C)),
    hl = hl, onPen = Color(0xFF14240B), titleInk = Color(0xFFFFD591), headInk = Color(0xFFE58A8A),
)

/** Winter Greenhouse: very dark green with the gold of string lights and the green of new leaves (data-look="greenhouse"). */
private fun greenhousePaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF03200F), surface = Color(0xFF082B18), surface2 = Color(0xFF0E3721),
    border = Color(0xFF24513A), borderStrong = Color(0xFF7D9C86), rule = Color(0xFF1B4430),
    dots = Color.Transparent, text = Color(0xFFF5F0E0), muted = Color(0xFFB3C4AF),
    accent = Color(0xFFF2B04C), onAccent = Color(0xFF2A1804),
    side = Color(0xFF021709), sideText = Color(0xFFF3EEDD), sideMuted = Color(0xFF9DB39F),
    pen = Color(0xFFB9CF7E), danger = Color(0xFFFF9D8C),
    prio = listOf(Color.Transparent, Color(0xFF8CC6F5), Color(0xFFF7C25C), Color(0xFFFF8F7C)),
    hl = hl, onPen = Color(0xFF1A2606), titleInk = Color(0xFFFFCF86), headInk = Color(0xFFB9CF7E),
)

/** Gingerbread: icing white, the gold of sugar windows, pink and pistachio on the darkest berry red (data-look="gingerbread"). */
private fun gingerbreadPaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF22060B), surface = Color(0xFF311016), surface2 = Color(0xFF3E1820),
    border = Color(0xFF5F2F35), borderStrong = Color(0xFFA8747A), rule = Color(0xFF4C232A),
    dots = Color.Transparent, text = Color(0xFFFDF3EC), muted = Color(0xFFDCB9B2),
    accent = Color(0xFFFFC36A), onAccent = Color(0xFF2C1503),
    side = Color(0xFF1A0408), sideText = Color(0xFFFBEEE6), sideMuted = Color(0xFFCFA9A3),
    pen = Color(0xFFF3A9BD), danger = Color(0xFFFF9D8C),
    prio = listOf(Color.Transparent, Color(0xFF8CC6F5), Color(0xFFF7C25C), Color(0xFFFF8F7C)),
    hl = hl, onPen = Color(0xFF3B0C1A), titleInk = Color(0xFFFFD08A), headInk = Color(0xFFC3D68A),
)

/** Under the Snow: dark earth and moss with candlelight and cream wool (data-look="burrow"). */
private fun burrowPaper(hl: Color) = Paper(
    dark = true,
    bg = Color(0xFF101306), surface = Color(0xFF1C1E10), surface2 = Color(0xFF28281A),
    border = Color(0xFF46422C), borderStrong = Color(0xFF8C8263), rule = Color(0xFF34321F),
    dots = Color.Transparent, text = Color(0xFFF4ECD9), muted = Color(0xFFBCB093),
    accent = Color(0xFFF0B65A), onAccent = Color(0xFF271803),
    side = Color(0xFF0B0D04), sideText = Color(0xFFF0E8D5), sideMuted = Color(0xFFACA187),
    pen = Color(0xFFA9BD6C), danger = Color(0xFFFF9D8C),
    prio = listOf(Color.Transparent, Color(0xFF8CC6F5), Color(0xFFF7C25C), Color(0xFFFF8F7C)),
    hl = hl, onPen = Color(0xFF182005), titleInk = Color(0xFFF6C978), headInk = Color(0xFFB5C87C),
)

/** Blue Porcelain: cobalt and a little gold on white porcelain. Always light (data-look="porcelain"). */
private fun porcelainPaper(hl: Color) = Paper(
    dark = false,
    bg = Color(0xFFFBFAF8), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFEEF2FB),
    border = Color(0xFFCFD9EF), borderStrong = Color(0xFF7F95C8), rule = Color(0xFFDBE3F3),
    dots = Color.Transparent, text = Color(0xFF14264F), muted = Color(0xFF53648F),
    accent = Color(0xFF1F419E), onAccent = Color(0xFFFFFFFF),
    side = Color(0xFF1B3A7A), sideText = Color(0xFFF5F7FD), sideMuted = Color(0xFFB9C7E6),
    pen = Color(0xFF86600F), danger = Color(0xFFB4352A),
    prio = listOf(Color.Transparent, Color(0xFF3B7FC4), Color(0xFFD08A12), Color(0xFFC0392B)),
    hl = hl, onPen = Color(0xFFFFFFFF), titleInk = Color(0xFF1B3A86), headInk = Color(0xFF2A51B4),
)

/** The colours of a theme, without its pictures: also what the small previews in Settings are drawn with. */
fun paperOf(mode: ThemeMode, dark: Boolean, hl: Color): Paper = when (mode) {
    ThemeMode.Auto, ThemeMode.Light, ThemeMode.Dark -> if (dark) darkPaper(hl) else lightPaper(hl)
    ThemeMode.Botanical -> botanicalPaper(dark, hl)
    ThemeMode.Analogue -> analoguePaper()
    ThemeMode.Black -> blackPaper()
    ThemeMode.Steampunk -> steampunkPaper()
    ThemeMode.Moonstone -> moonstonePaper()
    ThemeMode.Night -> nightPaper()
    ThemeMode.Spring -> springPaper(hl)
    ThemeMode.Goose -> goosePaper(dark, hl)
    ThemeMode.Cat -> catPaper(dark, hl)
    ThemeMode.Christmas -> christmasPaper(dark, hl)
    ThemeMode.Summer -> summerPaper(hl)
    ThemeMode.Beach -> beachPaper(hl)
    ThemeMode.Fall -> fallPaper(hl)
    ThemeMode.NewYear -> newYearPaper(hl)
    ThemeMode.Hummingbird -> hummingbirdPaper(hl)
    ThemeMode.Snow -> snowPaper(hl)
    ThemeMode.Village -> villagePaper(hl)
    ThemeMode.Cozy -> cozyPaper(hl)
    ThemeMode.Greenhouse -> greenhousePaper(hl)
    ThemeMode.Gingerbread -> gingerbreadPaper(hl)
    ThemeMode.Burrow -> burrowPaper(hl)
    ThemeMode.Porcelain -> porcelainPaper(hl)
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

/** Whether a theme is dark right now: always, or because the phone is. */
@Composable
@ReadOnlyComposable
fun isDark(mode: ThemeMode): Boolean = mode.dark || mode.followsPhone && isSystemInDarkTheme()

@Composable
fun TuduTheme(mode: ThemeMode, highlighter: Long, content: @Composable () -> Unit) {
    val dark = isDark(mode)
    val colours = paperOf(mode, dark, Color(highlighter))
    val mascot = Mascot.of(mode)
    val frame = Border.of(mode)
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
        frame != null -> colours.copy(frame = frame, paperTexture = frame.cloth?.let { ImageBitmap.imageResource(it) })
        mascot != null -> colours.copy(mascot = mascot, paperTexture = mascot.grain?.let { ImageBitmap.imageResource(it) })
        (mode == ThemeMode.Auto || mode == ThemeMode.Dark) && dark -> colours.copy(frameImage = ImageBitmap.imageResource(R.drawable.botanic_foliage))
        else -> colours
    }.copy(scene = Scene.of(mode), icons = ICON_PACKS[mode].orEmpty(), bigTabs = mode.bigTabs)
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
        onDrawBehind {
            drawRect(brush)
            frame?.let { (img, offset, dst) ->
                drawImage(img, dstOffset = offset, dstSize = dst, alpha = 0.7f)
                // A pale sheet over the middle, as on the plant pages, so text stays easy to read over the drawing.
                drawRoundRect(
                    Color(0xB8F0DEB4), topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset), cornerRadius = CornerRadius(corner, corner),
                )
                drawRect(brush, topLeft = Offset(inset, inset), size = Size(size.width - inset * 2, size.height - inset), alpha = 0.35f)
            }
            paper.edgeTexture?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt())) }
        }
    }
} else if (paper.botanic && paper.frameImage != null) botanicPaper(paper)
else if (paper.frame != null) grainPaper(paper, 0.75f)
else if (paper.black) this.background(paper.bg)
else if (paper.mascot != null) grainPaper(paper)
else if (paper.dark && paper.frameImage != null) nightFoliage(paper)
else paperDots(paper)

/** Where an image goes to fill [size], cropped to cover it and centred. */
private fun cover(img: ImageBitmap, size: Size): Triple<ImageBitmap, IntOffset, IntSize> {
    val scale = maxOf(size.width / img.width, size.height / img.height)
    val w = img.width * scale
    val h = img.height * scale
    return Triple(img, IntOffset(((size.width - w) / 2).toInt(), ((size.height - h) / 2).toInt()), IntSize(w.toInt(), h.toInt()))
}

/** Plain paper with a grain in it. */
private fun Modifier.grainPaper(paper: Paper, scale: Float = 0.5f): Modifier = if (paper.paperTexture == null) this.background(paper.bg) else
    this.background(paper.bg).drawWithCache {
        val shader = ImageShader(paper.paperTexture, TileMode.Repeated, TileMode.Repeated).apply {
            setLocalMatrix(android.graphics.Matrix().apply { setScale(density * scale, density * scale) })
        }
        val brush = ShaderBrush(shader)
        onDrawBehind { drawRect(brush) }
    }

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

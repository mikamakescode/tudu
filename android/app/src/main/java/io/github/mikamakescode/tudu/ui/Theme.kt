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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.Tudu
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
    /** Plain black with greys: no dots, no drawings, no highlighter colour. */
    val black: Boolean = false,
    /** The drawing behind every page: the botanical frame, or dark foliage at night (Dark, Analogue and Botanical). */
    val frameImage: ImageBitmap? = null,
    /** A picture the person chose stands behind the page, such as the geese. It is [frameImage]. */
    val picture: Boolean = false,
    /** How strong the wash of paper over the picture is: stronger for dark or tall pictures. */
    val pictureWash: Float = 0.4f,
    /** Colour of the big page titles (plum in the botanical look, rose in Goose). */
    val titleInk: Color = text,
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

/** Cream paper with gingham blue and rose (frontend/src/pictures.css). */
fun goosePaper(hl: Color) = Paper(
    dark = false,
    bg = Color(0xFFFEFDEE), surface = Color(0xFFFFFEF7), surface2 = Color(0xFFEFF4F3),
    border = Color(0xFFDDE4DF), borderStrong = Color(0xFFB3C6D4), rule = Color(0xFFE4E7D9),
    dots = Color.Transparent, text = Color(0xFF34455A), muted = Color(0xFF5F6B73),
    accent = Color(0xFF39688F), onAccent = Color.White,
    side = Color(0xFFDCEAF5), sideText = Color(0xFF2F4B68), sideMuted = Color(0xFF4B667F),
    pen = Color(0xFFA8475C), danger = Color(0xFFB4352A),
    prio = listOf(Color.Transparent, Color(0xFF3B7FC4), Color(0xFFD08A12), Color(0xFFC0392B)),
    hl = hl, picture = true, titleInk = Color(0xFFA8475C),
)

/** Pale blue paper with lavender and hummingbird teal (frontend/src/pictures.css). */
fun catPaper(hl: Color) = Paper(
    dark = false,
    bg = Color(0xFFECF6FD), surface = Color(0xFFFAFDFF), surface2 = Color(0xFFE6EEF8),
    border = Color(0xFFD3DFEE), borderStrong = Color(0xFFAFBFDC), rule = Color(0xFFD6E3F0),
    dots = Color.Transparent, text = Color(0xFF333C5C), muted = Color(0xFF5B6482),
    accent = Color(0xFF6250A6), onAccent = Color.White,
    side = Color(0xFFE3DCF6), sideText = Color(0xFF40356E), sideMuted = Color(0xFF5D5388),
    pen = Color(0xFFA83A72), danger = Color(0xFFB4352A),
    prio = listOf(Color.Transparent, Color(0xFF3B7FC4), Color(0xFFD08A12), Color(0xFFC0392B)),
    hl = hl, picture = true, pictureWash = 0.66f, titleInk = Color(0xFF6A3FA0),
)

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
    val small: TextStyle @Composable @ReadOnlyComposable get() = TextStyle(fontFamily = f.body, fontSize = (f.bodySize - 3).sp, lineHeight = 18.sp)
    val label: TextStyle @Composable @ReadOnlyComposable get() = TextStyle(fontFamily = f.body, fontWeight = FontWeight.SemiBold, fontSize = (f.bodySize - 3).sp, lineHeight = 18.sp)
}

@Composable
fun TuduTheme(mode: ThemeMode, highlighter: Long, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.Auto, ThemeMode.Botanical -> isSystemInDarkTheme()
        ThemeMode.Light, ThemeMode.Analogue, ThemeMode.Goose, ThemeMode.Cat -> false
        ThemeMode.Dark, ThemeMode.Black -> true
    }
    val hl = Color(highlighter)
    val paper = when {
        mode == ThemeMode.Analogue -> analoguePaper().copy(
            paperTexture = ImageBitmap.imageResource(R.drawable.analogue_paper),
            edgeTexture = ImageBitmap.imageResource(R.drawable.analogue_edges),
            leatherTexture = ImageBitmap.imageResource(R.drawable.analogue_leather),
            frameImage = ImageBitmap.imageResource(R.drawable.botanic_frame),
        )
        mode == ThemeMode.Botanical -> botanicalPaper(dark, hl).copy(
            frameImage = ImageBitmap.imageResource(if (dark) R.drawable.botanic_foliage else R.drawable.botanic_frame),
        )
        mode == ThemeMode.Black -> blackPaper()
        mode == ThemeMode.Goose || mode == ThemeMode.Cat -> {
            val pictures by Tudu.prefs.pictures.collectAsState()
            val upright = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
            val picture = pictures.getValue(mode)
            val image = if (upright) picture.image else picture.wide
            (if (mode == ThemeMode.Cat) catPaper(hl) else goosePaper(hl)).copy(frameImage = image?.let { ImageBitmap.imageResource(it) })
        }
        dark -> darkPaper(hl).copy(frameImage = ImageBitmap.imageResource(R.drawable.botanic_foliage))
        else -> lightPaper(hl)
    }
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
private fun Modifier.picturePage(paper: Paper): Modifier = this.background(paper.bg).drawWithCache {
    val img = paper.frameImage ?: return@drawWithCache onDrawBehind {}
    val upright = img.height > img.width
    val (_, offset, dst) =
        if (upright) Triple(img, IntOffset.Zero, IntSize(size.width.toInt(), (size.width * img.height / img.width).toInt()))
        else cover(img, size)
    val fade = Brush.verticalGradient(
        listOf(Color.Black, Color.Transparent),
        startY = minOf(size.height * 0.30f, size.width * 0.60f), endY = minOf(size.height * 0.43f, size.width * 0.85f),
    )
    val layer = Paint()
    onDrawBehind {
        drawImage(img, dstOffset = offset.copy(y = size.height.toInt() - dst.height), dstSize = dst)
        if (upright) {
            drawContext.canvas.saveLayer(Rect(Offset.Zero, size), layer)
            drawImage(img, dstSize = dst)
            drawRect(fade, blendMode = BlendMode.DstIn)
            drawContext.canvas.restore()
        }
        drawRect(paper.bg, alpha = paper.pictureWash)
    }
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

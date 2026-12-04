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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.R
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
) {
    /** Highlighter as a soft wash behind selected things. */
    val hlSoft get() = hl.copy(alpha = if (dark) 0.22f else 0.45f)
}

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

object Type {
    val title = TextStyle(fontFamily = Fonts.head, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 44.sp)
    val heading = TextStyle(fontFamily = Fonts.head, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 28.sp)
    val hand = TextStyle(fontFamily = Fonts.hand, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 26.sp)
    val handSmall = TextStyle(fontFamily = Fonts.hand, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 22.sp)
    val body = TextStyle(fontFamily = Fonts.body, fontSize = 17.sp, lineHeight = 23.sp)
    val small = TextStyle(fontFamily = Fonts.body, fontSize = 14.sp, lineHeight = 18.sp)
    val label = TextStyle(fontFamily = Fonts.body, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp)
}

@Composable
fun TuduTheme(mode: ThemeMode, highlighter: Long, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.Auto -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val hl = Color(highlighter)
    val paper = if (dark) darkPaper(hl) else lightPaper(hl)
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
            displayLarge = t.displayLarge.copy(fontFamily = Fonts.head),
            headlineLarge = t.headlineLarge.copy(fontFamily = Fonts.head, fontWeight = FontWeight.Bold),
            headlineMedium = t.headlineMedium.copy(fontFamily = Fonts.head, fontWeight = FontWeight.Bold),
            headlineSmall = t.headlineSmall.copy(fontFamily = Fonts.head, fontWeight = FontWeight.Bold),
            titleLarge = t.titleLarge.copy(fontFamily = Fonts.head, fontWeight = FontWeight.Bold),
            titleMedium = t.titleMedium.copy(fontFamily = Fonts.body, fontWeight = FontWeight.SemiBold),
            titleSmall = t.titleSmall.copy(fontFamily = Fonts.body),
            bodyLarge = t.bodyLarge.copy(fontFamily = Fonts.body),
            bodyMedium = t.bodyMedium.copy(fontFamily = Fonts.body),
            bodySmall = t.bodySmall.copy(fontFamily = Fonts.body),
            labelLarge = t.labelLarge.copy(fontFamily = Fonts.body, fontWeight = FontWeight.SemiBold),
            labelMedium = t.labelMedium.copy(fontFamily = Fonts.body),
            labelSmall = t.labelSmall.copy(fontFamily = Fonts.body),
        )
    }
    CompositionLocalProvider(LocalPaper provides paper) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}

/** Dotted planner paper, every 18dp like the web app. */
fun Modifier.dottedPaper(paper: Paper): Modifier = this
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

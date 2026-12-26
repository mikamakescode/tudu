package io.github.mikamakescode.tudu.ui

import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mikamakescode.tudu.R
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.Picture
import io.github.mikamakescode.tudu.data.ThemeMode
import io.github.mikamakescode.tudu.data.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Light or dark, the themes in their groups, and right under the group you picked from, what there is to choose in that theme. */
@Composable
fun ThemePicker() {
    val paper = LocalPaper.current
    val mode by Tudu.prefs.theme.collectAsState()
    val tone by Tudu.prefs.tone.collectAsState()

    Tones(tone)
    Text(
        when {
            mode.alwaysDark -> "${mode.label} is always dark. This counts for the other themes."
            tone == Tone.Auto -> "Follows your phone, which is ${if (paper.dark) "dark" else "light"} right now."
            else -> "Always ${tone.label.lowercase()}, whatever your phone does."
        },
        style = Type.small, color = paper.muted,
    )
    ThemeMode.entries.groupBy { it.group }.forEach { (group, themes) ->
        Text(group, style = Type.label, color = paper.text)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            themes.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { m ->
                        Card(m.label, mode == m, Modifier.weight(1f), { Tudu.prefs.setTheme(m) }) { ThemeMini(m, isDark(m, tone)) }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (mode.group == group) Current(mode)
    }
}

@Composable
private fun Tones(tone: Tone) {
    val paper = LocalPaper.current
    val pill = RoundedCornerShape(50)
    Row(
        Modifier.fillMaxWidth().clip(pill).background(paper.surface2).border(BorderStroke(1.dp, paper.borderStrong), pill)
            .padding(3.dp).selectableGroup(),
    ) {
        Tone.entries.forEach { t ->
            val on = t == tone
            Box(
                Modifier.weight(1f).height(44.dp).clip(pill).background(if (on) paper.accent else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { Tudu.prefs.setTone(t) },
                contentAlignment = Alignment.Center,
            ) { Text(t.label, style = Type.label, color = if (on) paper.onAccent else paper.text) }
        }
    }
}

/** The theme in a few words, and its pictures. */
@Composable
private fun Current(mode: ThemeMode) {
    val paper = LocalPaper.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${mode.label}: ${mode.hint.replaceFirstChar { it.lowercase() }}.", style = Type.small, color = paper.muted)
        // Nothing to choose when every picture of the look is the same one this way up.
        val upright = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE
        val pictures = Picture.of(mode)
        if (pictures.distinctBy { if (upright) it.image else it.wide }.size > 1) {
            val chosen by Tudu.prefs.pictures.collectAsState()
            Text("Picture", style = Type.label, color = paper.text)
            Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pictures.forEach { p ->
                    Card(p.label, chosen[mode] == p, Modifier.width(if (upright) 92.dp else 132.dp), { Tudu.prefs.setPicture(p) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(if (upright) 3f / 5 else 8f / 5).clip(RoundedCornerShape(5.dp)).background(paper.bg)) {
                            Thumb(if (upright) p.image else p.wide ?: p.image, paper.nightFilter)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Card(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit, preview: @Composable () -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(9.dp)
    Column(
        modifier.clip(shape).background(paper.surface)
            .border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) paper.accent else paper.border), shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(start = 5.dp, end = 5.dp, top = 5.dp, bottom = 7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        preview()
        Text(
            if (selected) "✓ $label" else label,
            style = Type.small.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            color = paper.text, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** A tiny page in a theme's own colours: its picture, a bit of the list, and the tab bar. */
@Composable
private fun ThemeMini(mode: ThemeMode, dark: Boolean) {
    val hl by Tudu.prefs.highlighter.collectAsState()
    val pictures by Tudu.prefs.pictures.collectAsState()
    val look = paperOf(mode, dark, Color(hl))
    val line = RoundedCornerShape(2.dp)
    Column(
        Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(5.dp)).background(look.bg)
            .border(BorderStroke(1.dp, look.borderStrong), RoundedCornerShape(5.dp)),
    ) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                look.picture -> Thumb(pictures.getValue(mode).image, look.nightFilter)
                mode == ThemeMode.Botanical && !dark -> Thumb(R.drawable.botanic_frame)
                mode == ThemeMode.Botanical || mode == ThemeMode.Planner && dark -> {
                    Thumb(R.drawable.botanic_foliage)
                    Box(Modifier.fillMaxSize().background(Color(0x8C0E1411)))
                }
                mode == ThemeMode.Analogue -> Thumb(R.drawable.analogue_paper, look.nightFilter)
                mode == ThemeMode.Planner -> Box(Modifier.fillMaxSize().dottedPaper(look))
            }
            Column(
                Modifier.padding(start = 9.dp, top = 10.dp).fillMaxWidth(0.68f).clip(RoundedCornerShape(3.dp))
                    .background(look.surface.copy(alpha = 0.88f)).border(BorderStroke(1.dp, look.border), RoundedCornerShape(3.dp)).padding(7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(Modifier.fillMaxWidth(0.62f).height(6.dp).background(look.titleInk, line))
                Box(Modifier.fillMaxWidth().height(3.dp).background(look.muted, line))
                Box(Modifier.fillMaxWidth(0.7f).height(3.dp).background(look.muted, line))
            }
        }
        if (look.analogue) Box(Modifier.fillMaxWidth().height(1.5.dp).background(Color(0xFFC99D4E)))
        Row(
            Modifier.fillMaxWidth().background(look.side).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            repeat(4) { Box(Modifier.size(7.dp).background(if (it == 0) look.hl else look.sideMuted, CircleShape)) }
        }
    }
}

/** A small version of one of the app's pictures; the full ones are too big to have a dozen of open at once. */
@Composable
private fun Thumb(@DrawableRes id: Int, filter: ColorFilter? = null) {
    val res = LocalContext.current.resources
    val small by produceState(thumbs[id], id) { value = withContext(Dispatchers.IO) { loadThumb(res, id) } }
    small?.let { Image(it, null, Modifier.fillMaxSize(), Alignment.BottomCenter, ContentScale.Crop, colorFilter = filter) }
}

private val thumbs = ConcurrentHashMap<Int, ImageBitmap>()

private fun loadThumb(res: Resources, @DrawableRes id: Int): ImageBitmap = thumbs.getOrPut(id) {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true; inScaled = false }
    BitmapFactory.decodeResource(res, id, size)
    // Wide enough for a card on any phone.
    var step = 1
    while (minOf(size.outWidth, size.outHeight) / (step * 2) >= 320) step *= 2
    BitmapFactory.decodeResource(res, id, BitmapFactory.Options().apply { inSampleSize = step; inScaled = false }).asImageBitmap()
}

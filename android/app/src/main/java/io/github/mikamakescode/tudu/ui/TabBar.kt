package io.github.mikamakescode.tudu.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.Tab
import io.github.mikamakescode.tudu.navIcon
import io.github.mikamakescode.tudu.tr

/** Places in the bottom bar. With more tabs than this, the last place becomes "More". */
private const val PLACES = 5

/** The tabs in the bottom bar, and the ones behind its More button. */
fun splitTabs(hidden: Set<String>): Pair<List<Tab>, List<Tab>> {
    val shown = Tab.entries.filter { it == Tab.Today || it.key !in hidden }
    val bar = if (shown.size > PLACES) shown.take(PLACES - 1) else shown
    return bar to shown.drop(bar.size)
}

/** How wide a tab's picture is in the bar. */
private val Paper.tabWidth get() = if (bigTabs) 45.dp else 36.dp

@Composable
private fun TabPicture(t: Tab, width: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(navIcon(t, LocalPaper.current)), null, modifier.size(width = width, height = width * 13 / 12))
}

/** One place in the bar. The open tab sits a little larger in a highlighter ring; the others are a touch quieter. */
@Composable
private fun Tile(selected: Boolean, content: @Composable () -> Unit) {
    val paper = LocalPaper.current
    val scale by animateFloatAsState(if (selected) 1.08f else 1f, label = "tab")
    val ring = if (paper.analogue) Color(0xFFC99D4E) else paper.hl
    Box(
        Modifier
            .size(width = paper.tabWidth, height = paper.tabWidth * 13 / 12)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (selected) 1f else 0.88f }
            .then(if (selected) Modifier.border(2.dp, ring, RoundedCornerShape(9.dp)) else Modifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The bottom bar: up to five tabs, or four and More, which opens a sheet with the rest. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabBar(current: Tab?, hidden: Set<String>, badge: Int, onPick: (Tab) -> Unit, onChoose: () -> Unit) {
    val paper = LocalPaper.current
    val (bar, more) = splitTabs(hidden)
    var open by remember { mutableStateOf(false) }
    val colors = NavigationBarItemDefaults.colors(
        selectedTextColor = paper.sideText, indicatorColor = Color.Transparent, unselectedTextColor = paper.sideText.copy(alpha = 0.8f),
    )
    val name: @Composable (String) -> Unit = {
        Text(it, style = Type.label.copy(fontSize = 11.sp, letterSpacing = 0.sp), maxLines = 1, softWrap = false)
    }
    NavigationBar(containerColor = if (paper.analogue) Color.Transparent else paper.side, tonalElevation = 0.dp, modifier = Modifier.leather(paper)) {
        bar.forEach { t ->
            NavigationBarItem(
                selected = current == t,
                onClick = { onPick(t) },
                icon = {
                    BadgedBox(badge = {
                        if (t == Tab.Today && badge > 0) Badge(containerColor = paper.pen, contentColor = paper.onPen) { Text("$badge") }
                    }) { Tile(current == t) { TabPicture(t, paper.tabWidth) } }
                },
                label = { name(t.title) },
                colors = colors,
            )
        }
        if (more.isNotEmpty()) {
            NavigationBarItem(
                selected = current in more,
                onClick = { open = true },
                icon = { Tile(current in more) { Minis(more.take(4)) } },
                label = { name(tr("More")) },
                colors = colors,
            )
        }
    }
    if (open) {
        ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = paper.surface) {
            MoreTabs(more, current, onPick = { open = false; onPick(it) }, onChoose = { open = false; onChoose() })
        }
    }
}

/** The first few tabs behind More, in miniature. */
@Composable
private fun Minis(tabs: List<Tab>) {
    val width = LocalPaper.current.tabWidth
    val each = width * 5 / 12
    Column(
        Modifier.size(width = width, height = width * 13 / 12).clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.1f)).border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp)),
        verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        tabs.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                row.forEach { TabPicture(it, each) }
                if (row.size == 1) Spacer(Modifier.size(each))
            }
        }
    }
}

/** What the More sheet holds. */
@Composable
fun MoreTabs(tabs: List<Tab>, current: Tab?, onPick: (Tab) -> Unit, onChoose: () -> Unit) {
    val paper = LocalPaper.current
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp)) {
        tabs.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                row.forEach { t ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (t == current) paper.hlSoft else Color.Transparent)
                            .clickable { onPick(t) }.padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        TabPicture(t, if (paper.bigTabs) 70.dp else 54.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(t.title, style = Type.label, color = paper.text, maxLines = 1)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text(
            tr("Choose which tabs to show"),
            style = Type.label, color = paper.muted,
            modifier = Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(8.dp)).clickable(onClick = onChoose).padding(14.dp),
        )
    }
}

package io.github.mikamakescode.tudu.ui

import android.content.Context
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.mikamakescode.tudu.data.EmojiWords
import io.github.mikamakescode.tudu.data.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import io.github.mikamakescode.tudu.tr

/** One emoji: the character, its name and extra search words. */
data class Emoji(val char: String, val name: String, val tags: String)
data class EmojiGroup(val name: String, val icon: String, val emoji: List<Emoji>)

/**
 * Every emoji in Emojipedia's groups (Smileys, People, Nature, Food, Activities, Travel,
 * Objects, Symbols, Flags), from assets/emoji.json (emojibase-data, Unicode Emoji 18).
 * Emoji this phone's font can't draw yet are left out, so there are no empty boxes.
 */
object EmojiData {
    @Volatile private var cached: List<EmojiGroup>? = null

    fun load(context: Context): List<EmojiGroup> = cached ?: synchronized(this) {
        cached ?: read(context).also { cached = it }
    }

    private fun read(context: Context): List<EmojiGroup> {
        val mine = MyEmoji.list(context).map { Emoji("my:" + it.id, it.name, tr("my own")) }
        val own = if (mine.isEmpty()) emptyList() else listOf(EmojiGroup(tr("My emoji"), mine.first().char, mine))
        return own + readStandard(context)
    }

    private fun readStandard(context: Context): List<EmojiGroup> {
        val text = context.assets.open("emoji.json").bufferedReader().use { it.readText() }
        val paint = Paint()
        val groups = json.parseToJsonElement(text).jsonObject["groups"]!!.jsonArray
        return groups.map { g ->
            val o = g as JsonObject
            EmojiGroup(
                name = o["name"]!!.jsonPrimitive.content,
                icon = o["icon"]!!.jsonPrimitive.content,
                emoji = o["emoji"]!!.jsonArray.mapNotNull { e ->
                    val a = e as JsonArray
                    val ch = a[0].jsonPrimitive.content
                    if (!paint.hasGlyph(ch)) null
                    else Emoji(ch, a[1].jsonPrimitive.content, a[2].jsonPrimitive.content)
                },
            )
        }
    }
}

/** A dialog to choose an emoji; "No icon" gives "". With [several], for writing, the caller
 *  keeps it open after a pick so more can follow, and it shows what was picked. */
@Composable
fun EmojiPicker(current: String, title: String = tr("Choose an emoji"), several: Boolean = false, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    var groups by remember { mutableStateOf<List<EmojiGroup>?>(null) }
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(emptyList<String>()) }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { groups = withContext(Dispatchers.Default) { EmojiWords.load(context); EmojiData.load(context) } }

    // Where each group's header sits in the grid, to jump to it.
    val starts = remember(groups) {
        var i = 0
        groups?.map { g -> i.also { i += g.emoji.size + 1 } } ?: emptyList()
    }
    val current_ by remember { derivedStateOf { starts.indexOfLast { it <= grid.firstVisibleItemIndex }.coerceAtLeast(0) } }
    val found = remember(query, groups) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) null
        else {
            val words = q.split(Regex("\\s+"))
            val shown = HashSet<String>()
            val all = groups.orEmpty().flatMap { it.emoji }
            // The words that also pop emoji up while you type come first, and work in Danish.
            fun key(char: String) = MyEmoji.ownFor(context, char)?.id ?: char
            val best = EmojiWords.ready?.takeIf { words.size == 1 }?.find(q, asked = true).orEmpty()
                .mapNotNull { b -> all.find { it.char == b } ?: all.find { key(it.char) == key(b) } }
            (best + all.filter { e -> words.all { w -> w in e.name || w in e.tags } }).distinct()
                // An ordinary emoji drawn as one of yours shows only once.
                .filter { e -> MyEmoji.ownFor(context, e.char)?.let { shown.add(it.id) } ?: true }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.8f).clip(RoundedCornerShape(16.dp)).background(paper.surface).padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = Type.heading.copy(fontSize = 20.sp), color = paper.text, modifier = Modifier.weight(1f))
                if (current.isNotEmpty()) TextButton(onClick = { onPick("") }) { Text(tr("No icon")) }
                TextButton(onClick = onDismiss) { Text(if (several) tr("Done") else tr("Close")) }
            }
            EmojiOutlinedField(
                query, { query = it }, singleLine = true, suggest = false,
                placeholder = { Text(tr("Search, e.g. heart, plant, car")) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            )
            // The text is behind this dialog, so show what went into it.
            if (several) Row(Modifier.fillMaxWidth().height(36.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (picked.isEmpty()) Text(tr("Pick as many as you like"), style = Type.small, color = paper.muted)
                else picked.takeLast(8).forEach { EmojiIcon(it, 22.sp) }
            }
            val list = groups
            if (list == null) {
                Text(tr("Loading…"), style = Type.small, color = paper.muted, modifier = Modifier.padding(12.dp))
                return@Column
            }
            if (found == null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    list.forEachIndexed { i, g ->
                        Box(
                            Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (i == current_) paper.hl.copy(alpha = 0.45f) else paper.surface)
                                .clickable { scope.launch { grid.scrollToItem(starts[i]) } }
                                .semantics { contentDescription = g.name },
                            contentAlignment = Alignment.Center,
                        ) { EmojiIcon(g.icon, 20.sp) }
                    }
                }
            }
            LazyVerticalGrid(GridCells.Adaptive(44.dp), state = grid, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                fun cell(e: Emoji) = item(key = "e" + e.char + (found != null)) {
                    Box(
                        Modifier.height(46.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (e.char == current) paper.hl.copy(alpha = 0.45f) else paper.surface)
                            .clickable {
                                if (several) picked = picked + e.char
                                onPick(e.char)
                            }
                            .semantics { contentDescription = e.name },
                        contentAlignment = Alignment.Center,
                    ) { EmojiIcon(e.char, 26.sp) }
                }
                if (found != null) {
                    if (found.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(tr("No emoji match “{query}”.", "query" to query), style = Type.small, color = paper.muted, modifier = Modifier.padding(12.dp))
                    }
                    found.forEach { cell(it) }
                } else {
                    list.forEach { g ->
                        item(key = "h" + g.name, span = { GridItemSpan(maxLineSpan) }) {
                            Text(g.name.uppercase(), style = Type.label.copy(fontSize = 11.sp), color = paper.muted, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp, start = 2.dp))
                        }
                        g.emoji.forEach { cell(it) }
                    }
                }
            }
        }
    }
}

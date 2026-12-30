package io.github.mikamakescode.tudu.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.data.Reaction
import io.github.mikamakescode.tudu.tr

/** One tap away; the + opens all the others. Same as QUICK in the web app's ReactPicker.svelte. */
private val QUICK = listOf("👍", "❤️", "😂", "😮", "😢", "🎉")

private fun same(a: String, b: String) = a.replace("\uFE0F", "") == b.replace("\uFE0F", "")

/** The emoji people put on a message: tap one to add yours, or take it away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Reactions(list: List<Reaction>, onReact: (String, Boolean) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    if (list.isEmpty()) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        list.forEach { r ->
            Chip(r.mine, "${r.emoji} ${r.people.joinToString(", ")}", { onReact(r.emoji, !r.mine) }) {
                EmojiIcon(r.emoji, 15.sp)
                Text("${r.people.size}", style = Type.label.copy(fontSize = 13.sp), color = LocalPaper.current.text)
            }
        }
        Chip(false, tr("Add a reaction, or see who reacted"), onAdd) { Text("+", style = Type.label.copy(fontSize = 16.sp), color = LocalPaper.current.muted) }
    }
}

@Composable
private fun Chip(on: Boolean, label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val paper = LocalPaper.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.height(32.dp).clip(shape).background(paper.surface).background(if (on) paper.accent.copy(alpha = 0.18f) else paper.surface)
            .border(BorderStroke(1.dp, if (on) paper.accent else paper.border), shape)
            .clickable(onClick = onClick).semantics { contentDescription = label }.padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** What you can do with a message: react, see who reacted, and [actions] such as Edit. */
@Composable
fun ReactDialog(
    text: String, list: List<Reaction>, onReact: (String, Boolean) -> Unit, onDismiss: () -> Unit,
    actions: @Composable () -> Unit = {},
) {
    val paper = LocalPaper.current
    val context = LocalContext.current
    var all by remember { mutableStateOf(false) }
    fun isMine(emoji: String) = list.any { it.mine && same(it.emoji, emoji) }
    fun pick(choice: String) {
        // 🎁 and its painted picture count as the same reaction.
        val emoji = MyEmoji.reactionFor(context, choice)
        onDismiss()
        if (emoji.isNotEmpty()) onReact(emoji, !isMine(emoji))
    }
    if (all) {
        EmojiPicker("", tr("React with an emoji"), onPick = ::pick, onDismiss = onDismiss)
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { EmojiText(text.replace(Regex("\\s+"), " "), style = Type.body, color = paper.muted, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                Row(Modifier.fillMaxWidth()) {
                    QUICK.forEach { e ->
                        Cell(isMine(e), tr("React with {n}", "n" to e), Modifier.weight(1f), { pick(e) }) { EmojiIcon(e, 24.sp) }
                    }
                    Cell(false, tr("More emoji"), Modifier.weight(1f), { all = true }) { Text("+", fontSize = 26.sp, color = paper.muted) }
                }
                if (list.isNotEmpty()) Column(Modifier.padding(top = 10.dp).heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                    list.forEach { r ->
                        Row(Modifier.padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            EmojiIcon(r.emoji, 16.sp)
                            Text(r.people.joinToString(", "), style = Type.small, color = paper.text)
                        }
                    }
                }
            }
        },
        confirmButton = { Row { actions() } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

@Composable
private fun Cell(on: Boolean, label: String, modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier.height(46.dp).clip(RoundedCornerShape(10.dp))
            .then(if (on) Modifier.background(LocalPaper.current.accent.copy(alpha = 0.22f)) else Modifier)
            .clickable(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

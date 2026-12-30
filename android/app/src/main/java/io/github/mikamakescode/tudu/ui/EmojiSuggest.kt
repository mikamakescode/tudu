package io.github.mikamakescode.tudu.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import io.github.mikamakescode.tudu.Tudu
import io.github.mikamakescode.tudu.data.EmojiWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.github.mikamakescode.tudu.tr

/*
 * Type a word such as "cat" or "kat" and the matching emoji pop up; tap one and
 * it takes the word's place. Just keep typing to leave the word as it is. ":cat"
 * asks for more, ":cat:" turns straight into the first one. EmojiOutlinedField
 * and EmojiBasicField do this by themselves; give a search field suggest = false.
 */

/** What pops up for one text field. The texts are as they are inside the field. */
internal class Suggest(private val context: Context) {
    var on by mutableStateOf(false)
    var focused by mutableStateOf(false)
    private var typed: EmojiWords.Typed? = null
    private var raw = ""
    private var hits by mutableStateOf<List<String>>(emptyList())

    /** Where the word starts, or null when there is nothing to show for [text]. */
    fun showing(text: String): Pair<Int, List<String>>? {
        val t = typed
        // The app may have changed the text itself, for example cleared it after sending.
        return if (hits.isEmpty() || !on || !focused || t == null || !text.startsWith(raw, t.from)) null else t.from to hits
    }

    private fun hide() { typed = null; hits = emptyList() }

    /** Looks at what was typed. Gives back [new], or with ":cat:" already swapped for the emoji. */
    fun onChange(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
        if (new.text == old.text) {
            if (new.selection != old.selection) hide()
            return new
        }
        val words = EmojiWords.ready
        val at = new.selection.start
        val word = if (on && words != null && new.selection.collapsed) EmojiWords.wordAt(new.text, at) else null
        val deleting = new.text.length < old.text.length
        if (word == null || (!word.asked && deleting && new.text[at - 1] == ' ')) return new.also { hide() }
        val found = drawable(context, words!!.find(word.word, word.asked, word.alone))
        if (word.closed) {
            hide()
            return if (!deleting && found.isNotEmpty() && words.knows(word.word)) put(new, word, found[0]) else new
        }
        typed = word
        raw = new.text.substring(word.from, word.to)
        hits = found
        return new
    }

    fun pick(value: TextFieldValue, emoji: String): TextFieldValue {
        val word = typed ?: return value
        hide()
        return put(value, word, emoji)
    }

    private fun put(value: TextFieldValue, word: EmojiWords.Typed, emoji: String): TextFieldValue {
        val after = value.text.substring(word.to)
        val add = intoField(context, MyEmoji.textFor(context, emoji)).text + if (after.firstOrNull()?.isWhitespace() == true) "" else " "
        return TextFieldValue(value.text.substring(0, word.from) + add + after, TextRange(word.from + add.length))
    }

    companion object {
        private const val MOST = 10
        private val paint = Paint()

        /** Without the ones this phone can't draw, and each picture once. */
        fun drawable(context: Context, emoji: List<String>): List<String> =
            emoji.filter { MyEmoji.ownFor(context, it) != null || paint.hasGlyph(it) }
                .distinctBy { MyEmoji.ownFor(context, it)?.id ?: it }.take(MOST)
    }
}

@Composable
internal fun rememberSuggest(wanted: Boolean, keyboard: KeyboardOptions): Suggest {
    val context = LocalContext.current
    val setting by Tudu.prefs.suggestEmoji.collectAsState()
    val words = keyboard.keyboardType == KeyboardType.Text || keyboard.keyboardType == KeyboardType.Unspecified
    val s = remember(context) { Suggest(context) }
    s.on = wanted && setting && words
    LaunchedEffect(s.on) { if (s.on) withContext(Dispatchers.Default) { EmojiWords.load(context) } }
    return s
}

/** The row of emoji. Put it in the box it belongs to; [line] is the word's place in there, or null for the whole box. */
@Composable
internal fun SuggestPopup(suggest: Suggest, text: String, line: (Int) -> IntRect? = { null }, onPick: (String) -> Unit) {
    val (from, hits) = suggest.showing(text) ?: return
    val paper = LocalPaper.current
    val context = LocalContext.current
    val view = LocalView.current
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    val at = line(from)
    val place = remember(at, view, gap) { UnderTheLine(at, view, gap) }
    val shape = RoundedCornerShape(12.dp)
    // Not focusable, so the keyboard stays and touches beside it go where they always go.
    Popup(place, properties = PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Row(
            Modifier.widthIn(max = minOf(420, LocalConfiguration.current.screenWidthDp - 16).dp).shadow(6.dp, shape).background(paper.surface, shape).border(1.dp, paper.borderStrong, shape)
                .clip(shape).horizontalScroll(rememberScrollState()).padding(4.dp)
                .semantics { contentDescription = tr("Matching emoji") },
        ) {
            hits.forEach { e ->
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).clickable { onPick(e) }
                        .semantics { contentDescription = MyEmoji.ownFor(context, e)?.name ?: e },
                    contentAlignment = Alignment.Center,
                ) { EmojiIcon(e, 27.sp) }
            }
        }
    }
}

/** Under the line being written, or over it when the keyboard or the edge is in the way. */
private class UnderTheLine(private val line: IntRect?, private val view: View, private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val l = line ?: IntRect(gap * 2, 0, 0, anchorBounds.height)
        val top = (anchorBounds.top + l.top).coerceIn(anchorBounds.top, maxOf(anchorBounds.top, anchorBounds.bottom))
        val bottom = (anchorBounds.top + l.bottom).coerceIn(top, maxOf(top, anchorBounds.bottom))
        val under = bottom + gap
        val y = if (under + popupContentSize.height <= freeBottom(windowSize)) under else maxOf(0, top - gap - popupContentSize.height)
        val x = (anchorBounds.left + l.left - gap * 2).coerceIn(gap, maxOf(gap, windowSize.width - popupContentSize.width - gap))
        return IntOffset(x, y)
    }

    /** The top of the keyboard, or the bottom of the window. */
    private fun freeBottom(windowSize: IntSize): Int {
        val root = view.rootView
        val height = if (root.height > 0) root.height else windowSize.height
        val keyboard = ViewCompat.getRootWindowInsets(view)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        val seen = Rect().also(view::getWindowVisibleDisplayFrame)
        val onScreen = IntArray(2).also(root::getLocationOnScreen)
        return minOf(height - keyboard, seen.bottom - onScreen[1])
    }
}

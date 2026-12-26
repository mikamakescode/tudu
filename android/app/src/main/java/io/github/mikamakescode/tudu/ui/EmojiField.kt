package io.github.mikamakescode.tudu.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntRect
import io.github.mikamakescode.tudu.R

/*
 * Text fields that show the own painted emoji while you write.
 *
 * A text field can't hold pictures, only letters, so the pictures are also in a
 * font (res/font/my_emoji.ttf, made by scripts/my_emoji_font.py) where each has
 * a private character. An ordinary emoji is drawn with that font. An own one
 * with no ordinary emoji is ":id:" in the app's data, but one private character
 * inside the field, so the cursor and backspace treat it as one emoji.
 */

private val PICTURE = SpanStyle(
    fontFamily = FontFamily(Font(R.font.my_emoji)), fontWeight = FontWeight.Normal, fontStyle = FontStyle.Normal, fontSynthesis = FontSynthesis.None,
)

/** A text where some pieces were swapped for others, and where each position ended up. */
internal class Swapped(val text: String, private val marks: List<IntArray>) : OffsetMapping {
    private fun move(at: Int, from: Int, to: Int): Int {
        var shift = 0
        for (m in marks) {
            if (at <= m[from]) break
            if (at < m[from + 1]) return m[to + 1] // inside a picture: just after it
            shift = m[to + 1] - m[from + 1]
        }
        return at + shift
    }

    override fun originalToTransformed(offset: Int) = move(offset, 0, 2)
    override fun transformedToOriginal(offset: Int) = move(offset, 2, 0)
}

private fun swap(text: String, hits: List<MyEmoji.Hit>, with: (MyEmoji.Item) -> String): Swapped {
    val marks = mutableListOf<IntArray>()
    val out = StringBuilder()
    var last = 0
    for (h in hits) {
        out.append(text, last, h.start)
        val start = out.length
        out.append(with(h.item))
        marks += intArrayOf(h.start, h.end, start, out.length)
        last = h.end
    }
    out.append(text, last, text.length)
    return Swapped(out.toString(), marks)
}

/** The app's text as it is inside a field: ":id:" becomes the picture's own character. */
internal fun intoField(context: Context, text: String): Swapped =
    swap(text, if (':' in text) MyEmoji.find(context, text).filter { text[it.start] == ':' && it.item.glyph.isNotEmpty() } else emptyList()) { it.glyph }

/** The other way: a private character becomes the ordinary emoji or ":id:". */
internal fun outOfField(context: Context, text: String): Swapped =
    swap(text, MyEmoji.find(context, text).filter { text.startsWith(it.item.glyph, it.start) && it.item.glyph.isNotEmpty() }) { it.char ?: ":${it.id}:" }

private fun TextFieldValue.swapped(s: Swapped): TextFieldValue {
    fun TextRange.moved() = TextRange(s.originalToTransformed(start), s.originalToTransformed(end))
    return TextFieldValue(s.text, selection.moved(), composition?.moved())
}

/** [text] with the own emoji drawn as pictures by the font, for text that is styled in parts. */
internal fun paintEmoji(context: Context, text: AnnotatedString): TransformedText {
    val hits = MyEmoji.find(context, text.text).filter { it.item.glyph.isNotEmpty() }
    if (hits.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
    val painted = buildAnnotatedString {
        var last = 0
        for (h in hits) {
            append(text.subSequence(last, h.start))
            withStyle(PICTURE) { append(h.item.glyph) }
            last = h.end
        }
        append(text.subSequence(last, text.length))
    }
    return TransformedText(painted, swap(text.text, hits) { it.glyph })
}

/** Draws the own emoji as pictures, after [first] (such as Markdown colours) has styled the text. */
@Composable
private fun painting(first: VisualTransformation): VisualTransformation {
    val context = LocalContext.current
    return remember(context, first) {
        VisualTransformation { t ->
            val styled = first.filter(t)
            check(styled.offsetMapping === OffsetMapping.Identity) { "The first transformation must keep the text as it is" }
            paintEmoji(context, styled.text)
        }
    }
}

/** Holds the cursor for a field whose text is a plain String, like Compose does for its own. */
@Composable
private fun fieldState(value: String, suggest: Suggest, onValueChange: (String) -> Unit): Pair<TextFieldValue, (TextFieldValue) -> Unit> {
    val context = LocalContext.current
    val inside = remember(value) { intoField(context, value).text }
    var state by remember { mutableStateOf(TextFieldValue(inside)) }
    var last by remember(inside) { mutableStateOf(inside) }
    val shown = state.copy(text = inside)
    SideEffect { if (shown.selection != state.selection || shown.composition != state.composition) state = shown }
    return shown to { new: TextFieldValue ->
        val next = suggest.onChange(shown, new)
        state = next
        if (next.text != last) {
            last = next.text
            onValueChange(outOfField(context, next.text).text)
        }
    }
}

/** Material's outlined text field, showing the own emoji and offering emoji for the
 *  words you type ([suggest]). Use it for anything a person writes. */
@Composable
fun EmojiOutlinedField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    suggest: Boolean = true,
    textStyle: TextStyle = LocalTextStyle.current,
) {
    val offers = rememberSuggest(suggest && !readOnly, keyboardOptions)
    val (shown, change) = fieldState(value, offers, onValueChange)
    Box(modifier, propagateMinConstraints = true) {
        OutlinedTextField(
            shown, change, Modifier.onFocusChanged { offers.focused = it.isFocused },
            readOnly = readOnly, textStyle = textStyle, label = label, placeholder = placeholder, visualTransformation = painting(VisualTransformation.None),
            keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
            singleLine = singleLine, maxLines = maxLines, minLines = minLines, shape = shape,
        )
        SuggestPopup(offers, shown.text) { change(offers.pick(shown, it)) }
    }
}

/** A bare text field, showing the own emoji and offering emoji for the words you
 *  type ([suggest]). Use it for anything a person writes. */
@Composable
fun EmojiBasicField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle.Default,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    cursorBrush: Brush,
    suggest: Boolean = true,
    decorationBox: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {
    val offers = rememberSuggest(suggest && !readOnly, keyboardOptions)
    val (shown, change) = fieldState(value, offers, onValueChange)
    BareField(shown, change, offers, modifier, readOnly, textStyle, keyboardOptions, keyboardActions, singleLine, maxLines, VisualTransformation.None, cursorBrush, decorationBox)
}

/** The same for a field that keeps track of its cursor. */
@Composable
fun EmojiBasicField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = TextStyle.Default,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    cursorBrush: Brush,
    suggest: Boolean = true,
    decorationBox: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {
    val context = LocalContext.current
    val offers = rememberSuggest(suggest, keyboardOptions)
    val shown = remember(value) { value.swapped(intoField(context, value.text)) }
    val change = { new: TextFieldValue ->
        val next = offers.onChange(shown, new)
        onValueChange(next.swapped(outOfField(context, next.text)))
    }
    BareField(shown, change, offers, modifier, false, textStyle, keyboardOptions, KeyboardActions.Default, false, Int.MAX_VALUE, visualTransformation, cursorBrush, decorationBox)
}

@Composable
private fun BareField(
    shown: TextFieldValue, change: (TextFieldValue) -> Unit, offers: Suggest, modifier: Modifier, readOnly: Boolean, textStyle: TextStyle,
    keyboardOptions: KeyboardOptions, keyboardActions: KeyboardActions, singleLine: Boolean, maxLines: Int,
    first: VisualTransformation, cursorBrush: Brush, decorationBox: @Composable (@Composable () -> Unit) -> Unit,
) {
    val look = painting(first)
    var lines by remember { mutableStateOf<TextLayoutResult?>(null) }
    // Where the word is drawn, so the emoji can go right under it in a long note.
    val lineOf = { at: Int ->
        lines?.let { l ->
            val drawn = look.filter(AnnotatedString(shown.text)).offsetMapping.originalToTransformed(at).coerceIn(0, l.layoutInput.text.length)
            val line = l.getLineForOffset(drawn)
            IntRect(l.getHorizontalPosition(drawn, true).toInt(), l.getLineTop(line).toInt(), 0, l.getLineBottom(line).toInt())
        }
    }
    BasicTextField(
        shown, change, modifier.onFocusChanged { offers.focused = it.isFocused },
        readOnly = readOnly, textStyle = textStyle, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        singleLine = singleLine, maxLines = maxLines, visualTransformation = look, onTextLayout = { lines = it },
        cursorBrush = cursorBrush,
    ) { inner ->
        decorationBox {
            Box(propagateMinConstraints = true) {
                inner()
                SuggestPopup(offers, shown.text, lineOf) { change(offers.pick(shown, it)) }
            }
        }
    }
}

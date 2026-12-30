package io.github.mikamakescode.tudu.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.mikamakescode.tudu.data.json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ConcurrentHashMap
import io.github.mikamakescode.tudu.tr

/**
 * M's own painted emoji (made by scripts/my_emoji.py), shipped in assets/my-emoji/.
 * A project or goal stores one as "my:<id>".
 */
object MyEmoji {
    /** [char]: the ordinary emoji this picture is shown instead of, if any.
     *  [glyph]: its own private character in the my_emoji font. */
    data class Item(val id: String, val name: String, val char: String? = null, val glyph: String = "")

    /** A place in a text that is shown as one of the pictures. */
    data class Hit(val start: Int, val end: Int, val item: Item)

    @Volatile private var cached: List<Item>? = null
    private val bitmaps = ConcurrentHashMap<String, ImageBitmap>()

    fun isMine(icon: String) = icon.startsWith("my:")

    /** Set once at start, for [plain] in widgets and notifications. */
    @Volatile var app: Context? = null

    /** Text for widgets and notifications, which can't show the pictures. */
    fun plain(text: String): String = app?.let { plainText(it, text) } ?: text

    private fun noVs(s: String) = s.replace("\uFE0F", "")

    private class Index(val byId: Map<String, Item>, val byChar: Map<String, Item>, val byGlyph: Map<String, Item>, val pattern: Regex)

    @Volatile private var index: Index? = null

    /** By id, by ordinary emoji, and a pattern for ":id:", any ordinary emoji that has a picture, or a picture's own character. */
    private fun index(context: Context) = index ?: synchronized(this) {
        index ?: run {
            val items = list(context)
            val byChar = items.filter { it.char != null }.associateBy { noVs(it.char!!) }
            val byGlyph = items.filter { it.glyph.isNotEmpty() }.associateBy { it.glyph }
            fun first(s: String) = Regex.escape(String(Character.toChars(s.codePointAt(0))))
            val alts = byChar.keys.sortedByDescending { it.length }.map { c ->
                buildString {
                    var i = 0
                    while (i < c.length) {
                        val cp = c.codePointAt(i)
                        append(Regex.escape(String(Character.toChars(cp)))).append("\uFE0F?")
                        i += Character.charCount(cp)
                    }
                }
            }
            // An emoji that is part of a bigger joined one (the pan in the cook) is left alone.
            val chars = if (alts.isEmpty()) emptyList() else listOf("(?<!\u200D)(?:${alts.joinToString("|")})(?!\uFE0F?\u200D)")
            // Skips quickly past ordinary letters, so long notes stay fast to type in.
            val starts = (listOf(":") + byChar.keys.map(::first) + byGlyph.keys.map(::first)).distinct().joinToString("", "(?=[", "])")
            val all = listOf(":([a-z0-9_]{1,29}):") + chars + byGlyph.keys.map(Regex::escape)
            Index(items.associateBy { it.id }, byChar, byGlyph, Regex(starts + all.joinToString("|", "(?:", ")")))
        }.also { index = it }
    }

    /** The own emoji shown for an icon: "my:<id>", or an ordinary emoji that has one. */
    fun ownFor(context: Context, icon: String): Item? {
        if (icon.isEmpty()) return null
        val ix = index(context)
        return if (isMine(icon)) ix.byId[icon.removePrefix("my:")] ?: Item(icon.removePrefix("my:"), icon.removePrefix("my:"))
        else ix.byChar[noVs(icon)]
    }

    /** Every place in [text] that is shown as a picture, in order. */
    fun find(context: Context, text: String): List<Hit> {
        if (text.isEmpty()) return emptyList()
        val ix = index(context)
        if (ix.byId.isEmpty()) return emptyList()
        return ix.pattern.findAll(text).mapNotNull { m ->
            val code = m.groups[1]?.value
            val own = if (code != null) ix.byId[code] else ix.byChar[noVs(m.value)] ?: ix.byGlyph[m.value]
            own?.let { Hit(m.range.first, m.range.last + 1, it) }
        }.toList()
    }

    /** Text as plain parts (String) and own emoji (Item). */
    fun split(context: Context, text: String): List<Any> {
        val out = mutableListOf<Any>()
        var last = 0
        for (h in find(context, text)) {
            if (h.start > last) out += text.substring(last, h.start)
            out += h.item
            last = h.end
        }
        if (last == 0) return listOf(text)
        if (last < text.length) out += text.substring(last)
        return out
    }

    // One emoji of any kind: a flag, a keycap (1️⃣), or a symbol with its skin tone
    // and anything joined to it. Same as ONE_EMOJI in the web app's myEmoji.ts.
    private const val SYMBOL =
        "[\\x{203C}\\x{2049}\\x{2122}\\x{2139}\\x{2194}-\\x{21AA}\\x{231A}-\\x{23FF}\\x{24C2}\\x{25AA}-\\x{25FE}\\x{2600}-\\x{27BF}\\x{2934}\\x{2935}\\x{2B05}-\\x{2B55}" +
            "\\x{3030}\\x{303D}\\x{3297}\\x{3299}\\x{1F000}-\\x{1F1E5}\\x{1F200}-\\x{1F3FA}\\x{1F400}-\\x{1FAFF}]\\x{FE0F}?[\\x{1F3FB}-\\x{1F3FF}]?[\\x{E0020}-\\x{E007F}]*"
    private val ONE_EMOJI = Regex("[\\x{1F1E6}-\\x{1F1FF}]{2}|[0-9#*]\\x{FE0F}?\\x{20E3}|$SYMBOL(?:\\x{200D}$SYMBOL)*")
    private val OWN = Regex(":([a-z0-9_]{1,29}):|[\\x{F0000}-\\x{FFFFD}]")

    enum class Size { Regular, Medium, Large }

    /** How big to show a message: up to three emoji on their own are large, more
     *  are medium, and anything with text in it is the usual size. */
    fun sizeOf(context: Context, text: String): Size {
        val ix = index(context)
        var count = 0
        val rest = OWN.replace(text) { m ->
            if (m.groups[1]?.value in ix.byId || m.value in ix.byGlyph) { count++; "" } else m.value
        }.let { ONE_EMOJI.replace(it) { count++; "" } }
        return if (count == 0 || rest.isNotBlank()) Size.Regular else if (count <= 3) Size.Large else Size.Medium
    }

    /** For places that can't show pictures (widgets, notifications): ":id:" becomes
     *  the ordinary emoji it stands for, or is left out. */
    fun plainText(context: Context, text: String): String {
        if (!text.contains(':')) return text
        val byId = index(context).byId
        return Regex(":([a-z0-9_]{1,29}):").replace(text) { m -> byId[m.groupValues[1]]?.let { it.char ?: "" } ?: m.value }
            .replace(Regex("^my:[a-z0-9_]+\\s?"), "").replace(Regex("\\s{2,}"), " ").trim()
    }

    /** What to put in text for a picker choice: the ordinary emoji, or ":id:". */
    fun textFor(context: Context, choice: String): String {
        if (!isMine(choice)) return choice
        val id = choice.removePrefix("my:")
        return index(context).byId[id]?.char ?: ":$id:"
    }

    /** A picker choice as it is kept for a reaction: the ordinary emoji, or "my:<id>". */
    fun reactionFor(context: Context, choice: String): String =
        if (isMine(choice)) index(context).byId[choice.removePrefix("my:")]?.char ?: choice else choice

    fun list(context: Context): List<Item> = cached ?: synchronized(this) {
        cached ?: runCatching {
            val text = context.assets.open("my-emoji.json").bufferedReader().use { it.readText() }
            json.parseToJsonElement(text).jsonObject["emoji"]!!.jsonArray.map {
                val o = it.jsonObject
                Item(o["id"]!!.jsonPrimitive.content, o["name"]!!.jsonPrimitive.content, o["char"]?.jsonPrimitive?.content,
                    o["code"]?.jsonPrimitive?.content?.let { c -> String(Character.toChars(c.toInt(16))) }.orEmpty())
            }
        }.getOrDefault(emptyList()).also { cached = it }
    }

    /** The picture for "my:<id>", or null if this app version doesn't have it. */
    fun bitmap(context: Context, icon: String): ImageBitmap? {
        val id = icon.removePrefix("my:")
        bitmaps[id]?.let { return it }
        return runCatching {
            context.assets.open("my-emoji/$id.webp").use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
        }.getOrNull()?.also { bitmaps[id] = it }
    }
}

/** An emoji, or one of the own painted ones, drawn about as big as text of [fontSize]. */
@Composable
fun EmojiIcon(icon: String, fontSize: TextUnit, modifier: Modifier = Modifier, style: TextStyle = TextStyle.Default) {
    val context = LocalContext.current
    val own = remember(icon) { MyEmoji.ownFor(context, icon) }
    if (own != null) {
        val bmp = remember(own.id) { MyEmoji.bitmap(context, "my:" + own.id) }
        val side = with(LocalDensity.current) { (fontSize.value * 1.3f).sp.toDp() }
        if (bmp != null) Image(bmp, own.name, modifier.size(side), contentScale = ContentScale.Fit)
        else Text(own.char ?: "🏷️", style = style.copy(fontSize = fontSize), modifier = modifier)
    } else {
        Text(icon, style = style.copy(fontSize = fontSize), modifier = modifier)
    }
}

/** Text with the own painted emoji drawn as pictures, in line with the words. */
@Composable
fun EmojiText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
) {
    val context = LocalContext.current
    val parts = remember(text) { MyEmoji.split(context, text) }
    if (parts.size == 1 && parts[0] is String) {
        Text(text, modifier, color = color, style = style, maxLines = maxLines, overflow = overflow, softWrap = softWrap)
        return
    }
    val inline = HashMap<String, InlineTextContent>()
    val annotated = buildAnnotatedString {
        for (p in parts) {
            if (p is String) append(p)
            else {
                val e = p as MyEmoji.Item
                appendInlineContent(e.id, e.name)
                inline.getOrPut(e.id) {
                    InlineTextContent(Placeholder(1.3.em, 1.3.em, PlaceholderVerticalAlign.TextCenter)) {
                        val bmp = remember(e.id) { MyEmoji.bitmap(context, "my:" + e.id) }
                        if (bmp != null) Image(bmp, e.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        else Text(e.char ?: "🏷️", style = style)
                    }
                }
            }
        }
    }
    Text(annotated, modifier, color = color, style = style, maxLines = maxLines, overflow = overflow, softWrap = softWrap, inlineContent = inline)
}

/** What someone wrote in the Forum: emoji on their own are drawn bigger, see [MyEmoji.sizeOf]. */
@Composable
fun MessageText(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val context = LocalContext.current
    val style = when (remember(text) { MyEmoji.sizeOf(context, text) }) {
        MyEmoji.Size.Large -> Type.body.copy(fontSize = 96.sp, lineHeight = 126.sp)
        MyEmoji.Size.Medium -> Type.body.copy(fontSize = 48.sp, lineHeight = 64.sp)
        MyEmoji.Size.Regular -> Type.message
    }
    EmojiText(text, modifier, style = style, color = color)
}

/** For plain text only (lists, notifications): own emoji have no text form. */
fun iconText(icon: String): String = if (icon.startsWith("my:")) "" else icon

/** A ☺ button that opens the emoji picker and gives the choice as text to add
 *  (the ordinary emoji, or ":id:" for an own one that has none). */
@Composable
fun EmojiAddButton(onAdd: (String) -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    androidx.compose.material3.IconButton(onClick = { open = true }) {
        Text("☺\uFE0E", fontSize = 22.sp, color = LocalPaper.current.muted)
    }
    if (open) EmojiPicker("", tr("Add an emoji"), onPick = { choice ->
        open = false
        if (choice.isNotEmpty()) onAdd(MyEmoji.textFor(context, choice))
    }, onDismiss = { open = false })
}

/** [text] with [add] put at the end, with a space between. */
fun withEmoji(text: String, add: String): String = if (text.isBlank()) "$add " else text.trimEnd() + " " + add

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

/**
 * M's own painted emoji (made by scripts/my_emoji.py), shipped in assets/my-emoji/.
 * A project or goal stores one as "my:<id>".
 */
object MyEmoji {
    /** [char]: the ordinary emoji this picture is shown instead of, if any. */
    data class Item(val id: String, val name: String, val char: String? = null)

    @Volatile private var cached: List<Item>? = null
    private val bitmaps = ConcurrentHashMap<String, ImageBitmap>()

    fun isMine(icon: String) = icon.startsWith("my:")

    /** Set once at start, for [plain] in widgets and notifications. */
    @Volatile var app: Context? = null

    /** Text for widgets and notifications, which can't show the pictures. */
    fun plain(text: String): String = app?.let { plainText(it, text) } ?: text

    private fun plain(s: String) = s.replace("\uFE0F", "")

    @Volatile private var index: Triple<Map<String, Item>, Map<String, Item>, Regex>? = null

    /** By id, by ordinary emoji, and a pattern for ":id:" or any ordinary emoji that has a picture. */
    private fun index(context: Context) = index ?: synchronized(this) {
        index ?: run {
            val items = list(context)
            val byChar = items.filter { it.char != null }.associateBy { plain(it.char!!) }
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
            Triple(items.associateBy { it.id }, byChar, Regex((listOf(":([a-z0-9_]{1,29}):") + alts).joinToString("|")))
        }.also { index = it }
    }

    /** The own emoji shown for an icon: "my:<id>", or an ordinary emoji that has one. */
    fun ownFor(context: Context, icon: String): Item? {
        if (icon.isEmpty()) return null
        val (byId, byChar) = index(context)
        return if (isMine(icon)) byId[icon.removePrefix("my:")] ?: Item(icon.removePrefix("my:"), icon.removePrefix("my:"))
        else byChar[plain(icon)]
    }

    /** Text as plain parts (String) and own emoji (Item). */
    fun split(context: Context, text: String): List<Any> {
        if (text.isEmpty()) return listOf(text)
        val (byId, byChar, pattern) = index(context)
        if (byId.isEmpty()) return listOf(text)
        val out = mutableListOf<Any>()
        var last = 0
        for (m in pattern.findAll(text)) {
            val code = m.groups[1]?.value
            val own = if (code != null) byId[code] else byChar[plain(m.value)]
            if (own == null) continue
            if (m.range.first > last) out += text.substring(last, m.range.first)
            out += own
            last = m.range.last + 1
        }
        if (last == 0) return listOf(text)
        if (last < text.length) out += text.substring(last)
        return out
    }

    /** For places that can't show pictures (widgets, notifications): ":id:" becomes
     *  the ordinary emoji it stands for, or is left out. */
    fun plainText(context: Context, text: String): String {
        if (!text.contains(':')) return text
        val byId = index(context).first
        return Regex(":([a-z0-9_]{1,29}):").replace(text) { m -> byId[m.groupValues[1]]?.let { it.char ?: "" } ?: m.value }
            .replace(Regex("^my:[a-z0-9_]+\\s?"), "").replace(Regex("\\s{2,}"), " ").trim()
    }

    /** What to put in text for a picker choice: the ordinary emoji, or ":id:". */
    fun textFor(context: Context, choice: String): String {
        if (!isMine(choice)) return choice
        val id = choice.removePrefix("my:")
        return index(context).first[id]?.char ?: ":$id:"
    }

    fun list(context: Context): List<Item> = cached ?: synchronized(this) {
        cached ?: runCatching {
            val text = context.assets.open("my-emoji.json").bufferedReader().use { it.readText() }
            json.parseToJsonElement(text).jsonObject["emoji"]!!.jsonArray.map {
                val o = it.jsonObject
                Item(o["id"]!!.jsonPrimitive.content, o["name"]!!.jsonPrimitive.content, o["char"]?.jsonPrimitive?.content)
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
    if (open) EmojiPicker("", "Add an emoji", onPick = { choice ->
        open = false
        if (choice.isNotEmpty()) onAdd(MyEmoji.textFor(context, choice))
    }, onDismiss = { open = false })
}

/** [text] with [add] put at the end, with a space between. */
fun withEmoji(text: String, add: String): String = if (text.isBlank()) "$add " else text.trimEnd() + " " + add

package io.github.mikamakescode.tudu.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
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
    data class Item(val id: String, val name: String)

    @Volatile private var cached: List<Item>? = null
    private val bitmaps = ConcurrentHashMap<String, ImageBitmap>()

    fun isMine(icon: String) = icon.startsWith("my:")

    fun list(context: Context): List<Item> = cached ?: synchronized(this) {
        cached ?: runCatching {
            val text = context.assets.open("my-emoji.json").bufferedReader().use { it.readText() }
            json.parseToJsonElement(text).jsonObject["emoji"]!!.jsonArray.map {
                val o = it.jsonObject
                Item(o["id"]!!.jsonPrimitive.content, o["name"]!!.jsonPrimitive.content)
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
    if (MyEmoji.isMine(icon)) {
        val context = LocalContext.current
        val bmp = remember(icon) { MyEmoji.bitmap(context, icon) }
        val side = with(LocalDensity.current) { (fontSize.value * 1.3f).sp.toDp() }
        if (bmp != null) Image(bmp, null, modifier.size(side), contentScale = ContentScale.Fit)
        else Text("🏷️", style = style.copy(fontSize = fontSize), modifier = modifier)
    } else {
        Text(icon, style = style.copy(fontSize = fontSize), modifier = modifier)
    }
}

/** For plain text only (lists, notifications): own emoji have no text form. */
fun iconText(icon: String): String = if (icon.startsWith("my:")) "" else icon

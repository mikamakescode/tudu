package io.github.mikamakescode.tudu.data

import android.content.Context
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.Normalizer

/**
 * Emoji by plain words, English and Danish: "cat" and "kat" both give the cats.
 * The list (assets/emoji-words.json) is made by scripts/emoji_words.py. The web
 * app's emojiWords.ts follows the same rules.
 */
class EmojiWords(
    /** Everyday words ("and", "ikke") that shouldn't pop anything up in a sentence. */
    private val common: Set<String>,
    /** Word -> emoji (or "my:<id>"), best first. */
    private val words: Map<String, List<String>>,
) {
    private val sorted = words.keys.sortedWith(compareBy({ it.length }, { it }))

    fun knows(word: String) = word.lowercase() in words

    private fun exact(word: String): List<String> {
        words[word]?.let { return it }
        for (end in ENDINGS) {
            if (!word.endsWith(end) || word.length - end.length < 3) continue
            val stem = word.dropLast(end.length)
            if (stem in common) continue
            (words[stem] ?: if (stem[stem.length - 1] == stem[stem.length - 2]) words[stem.dropLast(1)] else null)?.let { return it }
        }
        return emptyList()
    }

    /**
     * The emoji for a word, best first. In a sentence it has to be a whole word (or
     * its first four letters), and everyday words give nothing. [asked] means the
     * person is clearly looking for an emoji, with ":ca": then a bit of a word is
     * enough. [alone]: the word is all there is in the field, so "is" may be ice cream.
     */
    fun find(typed: String, asked: Boolean = false, alone: Boolean = false): List<String> {
        val word = Normalizer.normalize(typed, Normalizer.Form.NFC).lowercase()
        if (word.length < 2 || (!asked && !alone && word in common)) return emptyList()
        val out = LinkedHashSet(exact(word))
        if (asked || (out.isEmpty() && word.length >= 4 && word !in common)) {
            for (w in sorted) {
                if (out.size >= ENOUGH) break
                if (w != word && w.startsWith(word)) out += words.getValue(w).take(3)
            }
        }
        return out.toList()
    }

    /** A word right before the cursor; [from] and [to] take in its colons. */
    data class Typed(
        val from: Int, val to: Int, val word: String,
        /** Written with a colon in front, ":cat". */
        val asked: Boolean,
        /** Written in full, ":cat:". */
        val closed: Boolean,
        val alone: Boolean,
    )

    companion object {
        // Endings of English and Danish words: cats, horses, hunde, hunden, huset, katte, bilerne.
        private val ENDINGS = listOf("s", "r", "n", "e", "es", "er", "en", "et", "ne", "ene", "erne")
        private const val ENOUGH = 14

        // Not #tags, @names, [[links, web addresses or times.
        private val WORD = Regex("(?<![\\p{L}\\p{N}_#@\\[/.:\\\\-])(?:(:)([\\p{L}\\p{N}_]{2,29})(:?)|(\\p{L}{2,29})( ?))$")

        /** The word being typed at [at], if any. */
        fun wordAt(text: String, at: Int): Typed? {
            if (at < text.length && (text[at].isLetterOrDigit() || text[at] == '_')) return null // in the middle of a word
            val start = maxOf(0, at - 60)
            val m = WORD.find(text.substring(start, at)) ?: return null
            val from = start + m.range.first
            return Typed(
                from, at, m.groups[2]?.value ?: m.groups[4]!!.value, asked = m.groups[1] != null, closed = !m.groups[3]?.value.isNullOrEmpty(),
                alone = text.substring(0, from).isBlank() && text.substring(at).isBlank(),
            )
        }

        @Volatile private var cached: EmojiWords? = null

        /** The list if it has been read already, so typing never waits for it. */
        val ready: EmojiWords? get() = cached

        fun load(context: Context): EmojiWords = cached ?: synchronized(this) {
            cached ?: run {
                val o = json.parseToJsonElement(context.assets.open("emoji-words.json").bufferedReader().use { it.readText() }).jsonObject
                EmojiWords(
                    o["common"]!!.jsonPrimitive.content.split(" ").toSet(),
                    o["words"]!!.jsonObject.mapValues { (_, v) -> v.jsonArray.map { it.jsonPrimitive.content } },
                )
            }.also { cached = it }
        }
    }
}

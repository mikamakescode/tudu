package io.github.mikamakescode.tudu.data

import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale

// The same rules as frontend/src/lib/markdown.ts: Obsidian-flavoured Markdown.

val CHECK_LINE = Regex("^(\\s*)[-*+] \\[( |x|X|/|-)\\] ?(.*)$")
val BULLET_LINE = Regex("^(\\s*)[-*+] (.*)$")
val NUMBER_LINE = Regex("^(\\s*)(\\d+)[.)] (.*)$")
val HEADING_LINE = Regex("^(#{1,6}) (.*)$")
val QUOTE_LINE = Regex("^> ?(.*)$")
val CALLOUT_HEAD = Regex("^\\[!([\\w-]+)\\]([+-]?)\\s*(.*)$")
val TABLE_ROW = Regex("^\\s*\\|.*\\|\\s*$")
val TABLE_SEP = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")
val EMBED_LINE = Regex("^\\s*!\\[\\[([^\\]\\n]{1,300})\\]\\]\\s*$")
private val TAG = Regex("(?:^|[\\s(])#([\\p{L}\\p{N}_/-]*\\p{L}[\\p{L}\\p{N}_/-]*)")
private val WIKI = Regex("!?\\[\\[([^\\]\\n]{1,300})\\]\\]")
private val BLOCK_ID = Regex("\\s\\^([\\w-]+)\\s*$")

/** The --- properties --- at the top: their values, and how many lines they take. */
data class FrontMatter(val props: Map<String, List<String>>, val lines: Int, val lists: Set<String> = emptySet())

fun frontMatter(text: String): FrontMatter {
    val lines = text.split("\n")
    if (lines.firstOrNull()?.trim() != "---") return FrontMatter(emptyMap(), 0)
    val end = (1 until lines.size).firstOrNull { lines[it].trim() == "---" } ?: return FrontMatter(emptyMap(), 0)
    val props = linkedMapOf<String, List<String>>()
    val lists = mutableSetOf<String>()
    var key = ""
    for (line in lines.subList(1, end)) {
        val item = Regex("^\\s*-\\s+(.*)$").find(line)
        if (item != null && key.isNotEmpty()) {
            props[key] = props[key].orEmpty() + unquote(item.groupValues[1])
            lists += key
            continue
        }
        val kv = Regex("^([\\w][\\w .-]*):\\s*(.*)$").find(line) ?: continue
        key = kv.groupValues[1].trim()
        val v = kv.groupValues[2].trim()
        if (v.startsWith("[") && v.endsWith("]")) {
            props[key] = v.drop(1).dropLast(1).split(",").map { unquote(it.trim()) }.filter { it.isNotEmpty() }
            lists += key
        } else props[key] = if (v.isEmpty()) emptyList() else listOf(unquote(v))
    }
    return FrontMatter(props, end + 1, lists)
}

private fun unquote(v: String) = Regex("^([\"'])(.*)\\1$").find(v)?.groupValues?.get(2) ?: v

fun aliasesOf(text: String): List<String> {
    val p = frontMatter(text).props
    return (p["aliases"] ?: p["alias"]).orEmpty().flatMap { it.split(",") }.map { it.trim() }.filter { it.isNotEmpty() }
}

/** Words after # (not headings), lower case, nested ones like home/garden too; plus tags: in the properties. */
fun tagsOf(text: String): List<String> {
    val fm = frontMatter(text)
    val out = linkedSetOf<String>()
    (fm.props["tags"] ?: fm.props["tag"]).orEmpty().flatMap { it.split(",") }.map { it.trim().removePrefix("#").lowercase() }.filter { it.isNotEmpty() }.forEach { out += it }
    val body = text.split("\n").drop(fm.lines).joinToString("\n").replace(Regex("```[\\s\\S]*?```"), "").replace(Regex("`[^`\\n]*`"), "")
    TAG.findAll(body).forEach { out += it.groupValues[1].trimEnd('/').lowercase() }
    return out.toList()
}

data class WikiLink(val target: String, val heading: String? = null, val block: String? = null, val shown: String? = null)

fun parseLink(raw: String): WikiLink {
    var s = raw.trim()
    var shown: String? = null
    s.indexOf('|').takeIf { it >= 0 }?.let { shown = s.substring(it + 1).trim().ifEmpty { null }; s = s.substring(0, it) }
    var heading: String? = null
    var block: String? = null
    s.indexOf('#').takeIf { it >= 0 }?.let {
        val after = s.substring(it + 1).trim()
        if (after.startsWith("^")) block = after.drop(1) else heading = after.split("#").last().ifEmpty { null }
        s = s.substring(0, it)
    }
    return WikiLink(s.trim(), heading, block, shown)
}

/** The titles this text links to or embeds. */
fun linksOf(text: String): List<String> = WIKI.findAll(text).map { parseLink(it.groupValues[1]).target }.filter { it.isNotEmpty() }.toList()

fun slug(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-')

data class Heading(val level: Int, val text: String, val line: Int)

fun headingsOf(text: String): List<Heading> {
    val skip = frontMatter(text).lines
    var fenced = false
    val out = mutableListOf<Heading>()
    text.split("\n").forEachIndexed { n, line ->
        if (n < skip) return@forEachIndexed
        if (line.startsWith("```")) fenced = !fenced
        if (!fenced) HEADING_LINE.find(line)?.let { out += Heading(it.groupValues[1].length, plainLine(it.groupValues[2]), n) }
    }
    return out
}

/** The part under a heading, or the paragraph carrying ^block, or the whole text after its properties. */
fun sectionOf(text: String, link: WikiLink): String {
    val lines = text.split("\n")
    link.block?.let { id ->
        val at = lines.indexOfFirst { Regex("\\s\\^${Regex.escape(id)}\\s*$").containsMatchIn(it) }
        if (at < 0) return ""
        var start = at
        while (start > 0 && lines[start - 1].isNotBlank() && !CHECK_LINE.matches(lines[at]) && !BULLET_LINE.matches(lines[at])) start--
        return lines.subList(start, at + 1).joinToString("\n")
    }
    link.heading?.let { h ->
        val hs = headingsOf(text)
        val i = hs.indexOfFirst { slug(it.text) == slug(h) }
        if (i < 0) return ""
        val next = hs.drop(i + 1).firstOrNull { it.level <= hs[i].level }
        return lines.subList(hs[i].line, next?.line ?: lines.size).joinToString("\n")
    }
    return lines.drop(frontMatter(text).lines).joinToString("\n")
}

/** Lines that name one of [names] without linking it (Obsidian's unlinked mentions). */
fun mentions(text: String, names: List<String>): List<Pair<Int, String>> {
    val wanted = names.map { it.trim() }.filter { it.length >= 3 }
    if (wanted.isEmpty()) return emptyList()
    val re = Regex("(^|[^\\p{L}\\p{N}])(" + wanted.joinToString("|") { Regex.escape(it) } + ")(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    return text.split("\n").mapIndexedNotNull { n, line ->
        val bare = line.replace(WIKI, " ").replace(Regex("`[^`]*`"), " ").replace(Regex("\\]\\([^)]*\\)"), " ")
        if (re.containsMatchIn(bare)) n to plainLine(line) else null
    }
}

/** The first unlinked mention of [title] on [line] made into a [[link]]. */
fun linkMention(text: String, line: Int, title: String): String {
    val lines = text.split("\n").toMutableList()
    if (line !in lines.indices) return text
    val re = Regex("(^|[^\\p{L}\\p{N}\\[])(" + Regex.escape(title) + ")(?![\\p{L}\\p{N}\\]])", RegexOption.IGNORE_CASE)
    val m = re.find(lines[line]) ?: return text
    val word = m.groupValues[2]
    val link = if (word == title) "[[$title]]" else "[[$title|$word]]"
    lines[line] = lines[line].replaceRange(m.range, m.groupValues[1] + link)
    return lines.joinToString("\n")
}

fun renameLinks(text: String, from: String, to: String): String = WIKI.replace(text) { m ->
    val inner = m.groupValues[1]
    val l = parseLink(inner)
    if (!l.target.equals(from.trim(), ignoreCase = true)) m.value
    else {
        val rest = inner.substring(inner.indexOf(l.target) + l.target.length)
        (if (m.value.startsWith("!")) "!" else "") + "[[" + to + rest + "]]"
    }
}

/**
 * Ticked boxes go below the open ones beside them, and take along what is
 * indented under them. A line without a box ends the run. [ticked] is null for
 * such a line. Only the page shows it so; the text keeps its order.
 */
fun <T> ticksLast(items: List<T>, depth: (T) -> Int, ticked: (T) -> Boolean?): List<T> {
    val out = mutableListOf<T>()
    val below = mutableListOf<T>()
    var i = 0
    while (i < items.size) {
        val it = items[i]
        var end = i + 1
        while (end < items.size && depth(items[end]) > depth(it)) end++
        val on = ticked(it)
        if (on == null) { out += below; below.clear() }
        val to = if (on == true) below else out
        to += it
        to += ticksLast(items.subList(i + 1, end), depth, ticked)
        i = end
    }
    return out + below
}

/** Tick or untick the checklist item on [line]. */
fun toggleCheck(text: String, line: Int): String {
    val lines = text.split("\n").toMutableList()
    val m = CHECK_LINE.find(lines.getOrNull(line) ?: return text) ?: return text
    lines[line] = lines[line].replaceFirst(Regex("\\[( |x|X|/|-)\\]"), if (m.groupValues[2] == " ") "[x]" else "[ ]")
    return lines.joinToString("\n")
}

/** A line's words without its Markdown marks, e.g. for a task's title. */
fun plainLine(line: String): String {
    var s = line
    CHECK_LINE.find(s)?.let { s = it.groupValues[3] } ?: BULLET_LINE.find(s)?.let { s = it.groupValues[2] }
        ?: NUMBER_LINE.find(s)?.let { s = it.groupValues[3] } ?: HEADING_LINE.find(s)?.let { s = it.groupValues[2] }
        ?: QUOTE_LINE.find(s)?.let { s = it.groupValues[1] }
    return s.replace(Regex("^\\[![\\w-]+\\][+-]?\\s*"), "")
        .replace(BLOCK_ID, "")
        .replace(Regex("%%.*?%%"), "")
        .replace(Regex("!\\[\\[[^\\]]+\\]\\]"), "")
        .replace(Regex("\\[\\[([^\\]]+)\\]\\]")) { parseLink(it.groupValues[1]).let { l -> l.shown ?: l.target } }
        .replace(Regex("!?\\[([^\\]]*)\\]\\([^)]+\\)")) { it.groupValues[1] }
        .replace(Regex("[*_~=`]"), "").trim()
}

fun noteSnippet(text: String, n: Int = 120): String {
    val flat = text.split("\n").drop(frontMatter(text).lines).filter { !it.startsWith("```") && !TABLE_SEP.matches(it) }
        .map(::plainLine).filter { it.isNotEmpty() }.joinToString(" · ")
    return if (flat.length > n) flat.take(n) + "…" else flat
}

/** A date written the Obsidian way: YYYY-MM-DD, dddd D MMMM, HH:mm … */
fun formatDate(d: LocalDateTime, fmt: String = "YYYY-MM-DD"): String {
    val parts = mapOf(
        "YYYY" to d.year.toString(),
        "YY" to d.year.toString().takeLast(2),
        "MMMM" to d.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
        "MMM" to d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
        "MM" to "%02d".format(d.monthValue),
        "M" to d.monthValue.toString(),
        "dddd" to d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
        "ddd" to d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
        "DD" to "%02d".format(d.dayOfMonth),
        "D" to d.dayOfMonth.toString(),
        "HH" to "%02d".format(d.hour),
        "H" to d.hour.toString(),
        "mm" to "%02d".format(d.minute),
        "ss" to "%02d".format(d.second),
    )
    return Regex("\\[([^\\]]*)\\]|YYYY|YY|MMMM|MMM|MM|M|dddd|ddd|DD|D|HH|H|mm|ss").replace(fmt) { m ->
        if (m.value.startsWith("[")) m.groupValues[1] else parts[m.value] ?: m.value
    }
}

/** A template with {{date}}, {{time}}, {{title}} (and {{date:FORMAT}}) filled in. */
fun fillTemplate(tpl: String, title: String, now: LocalDateTime = LocalDateTime.now()): String =
    Regex("\\{\\{\\s*(date|time|title)(?::([^}]+))?\\s*\\}\\}").replace(tpl) { m ->
        val what = m.groupValues[1]
        val fmt = m.groupValues[2].trim()
        if (what == "title") title else formatDate(now, fmt.ifEmpty { if (what == "date") "YYYY-MM-DD" else "HH:mm" })
    }

/** Letters of [q] in order inside [text]; lower is better, -1 is no match. */
fun fuzzy(q: String, text: String): Int {
    val t = text.lowercase()
    val s = q.lowercase().trim()
    if (s.isEmpty()) return 0
    val at = t.indexOf(s)
    if (at >= 0) return if (at == 0) 0 else 1
    var pos = -1
    var gaps = 0
    for (ch in s) {
        if (ch == ' ') continue
        val next = t.indexOf(ch, pos + 1)
        if (next < 0) return -1
        gaps += next - pos - 1
        pos = next
    }
    return 10 + gaps
}

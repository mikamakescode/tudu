package io.github.mikamakescode.tudu.data

/**
 * Shortcuts when typing a new task, the same as the web app:
 *   "Dentist 14:30"   -> at 14:30     (also 9am, 3:30pm, "at 9")
 *   "Run 30m"         -> takes 30 min (also 1h, 1h30, 45min)
 *   "Call Bo #calls"  -> label "calls"
 */
data class Parsed(
    val title: String,
    val dueTime: String? = null,
    val durationMin: Int? = null,
    val labels: List<String> = emptyList(),
)

private fun pad(n: Int) = n.toString().padStart(2, '0')

fun parseTime(word: String): String? {
    Regex("""^(\d{1,2})[:.](\d{2})$""").find(word)?.let { m ->
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        if (h < 24 && min < 60) return "${pad(h)}:${pad(min)}"
    }
    Regex("""^(\d{1,2})(?:[:.](\d{2}))?(am|pm)$""", RegexOption.IGNORE_CASE).find(word)?.let { m ->
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].ifEmpty { "00" }.toInt()
        if (h in 1..12 && min < 60) {
            val hh = h % 12 + if (m.groupValues[3].lowercase() == "pm") 12 else 0
            return "${pad(hh)}:${pad(min)}"
        }
    }
    return null
}

fun parseDuration(word: String): Int? {
    Regex("""^(\d{1,2})h(?:(\d{1,2})m?)?$""", RegexOption.IGNORE_CASE).find(word)?.let { m ->
        val total = m.groupValues[1].toInt() * 60 + (m.groupValues[2].toIntOrNull() ?: 0)
        return total.takeIf { it > 0 }
    }
    Regex("""^(\d{1,3})(?:m|min|mins)$""", RegexOption.IGNORE_CASE).find(word)?.let { m ->
        return m.groupValues[1].toInt().takeIf { it > 0 }
    }
    return null
}

fun parseQuick(input: String): Parsed {
    val words = input.trim().split(Regex("""\s+"""))
    val keep = mutableListOf<String>()
    var time: String? = null
    var duration: Int? = null
    val labels = mutableListOf<String>()
    var i = 0
    while (i < words.size) {
        val w = words[i]
        val next = words.getOrNull(i + 1)
        when {
            time == null && w.equals("at", true) && next != null && parseTime(next) != null -> {
                time = parseTime(next); i++
            }
            time == null && parseTime(w) != null -> time = parseTime(w)
            duration == null && parseDuration(w) != null -> duration = parseDuration(w)
            Regex("""^#[\p{L}\p{N}_-]+$""").matches(w) -> labels += w.drop(1)
            else -> keep += w
        }
        i++
    }
    val title = keep.joinToString(" ")
    // Nothing left but shortcuts: keep the words as the title instead.
    if (title.isBlank()) return Parsed(input.trim())
    return Parsed(title, time, duration, labels)
}

/** Pasted or shared text as task titles: one per line, list markers taken off. */
fun splitLines(text: String, max: Int = 200): List<String> =
    text.lines()
        .map { it.replace(Regex("""^\s*(?:[-*•–+]\s+|\d{1,3}[.)]\s+)?(?:\[[ xX]?]\s*)?"""), "").trim().take(500) }
        .filter { it.isNotEmpty() }
        .take(max)

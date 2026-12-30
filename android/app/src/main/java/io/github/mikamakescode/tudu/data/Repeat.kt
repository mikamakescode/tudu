package io.github.mikamakescode.tudu.data

import io.github.mikamakescode.tudu.I18n
import io.github.mikamakescode.tudu.listOfNames
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import io.github.mikamakescode.tudu.tr

/** How an appointment repeats: the iCalendar RRULE in a shape a form can show. The web has the same in rrule.ts. */
data class Repeat(
    val freq: Freq = Freq.NONE,
    val interval: Int = 1,
    /** Weekly: which weekdays. */
    val days: Set<DayOfWeek> = emptySet(),
    val monthly: Monthly = Monthly.DATE,
    val ends: Ends = Ends.NEVER,
    val until: LocalDate? = null,
    val count: Int = 10,
) {
    enum class Freq(val unit: String) { NONE(""), DAILY("day"), WEEKLY("week"), MONTHLY("month"), YEARLY("year") }

    /** Monthly: the same date, the same weekday (the 2nd Tuesday), or the last such weekday. */
    enum class Monthly { DATE, WEEKDAY, LAST }
    enum class Ends { NEVER, ON, AFTER }

    /** The rule for an appointment that starts on [day]; empty when it doesn't repeat. */
    fun rule(day: LocalDate): String {
        if (freq == Freq.NONE) return ""
        val out = mutableListOf("FREQ=$freq")
        if (interval > 1) out += "INTERVAL=${interval.coerceAtMost(999)}"
        if (freq == Freq.WEEKLY) out += "BYDAY=" + days.ifEmpty { setOf(day.dayOfWeek) }.sorted().joinToString(",") { code(it) }
        if (freq == Freq.MONTHLY && monthly != Monthly.DATE) out += "BYDAY=${if (monthly == Monthly.LAST) -1 else nth(day)}${code(day.dayOfWeek)}"
        if (ends == Ends.AFTER) out += "COUNT=${count.coerceIn(1, 5000)}"
        if (ends == Ends.ON && until != null) out += "UNTIL=" + until.format(DateTimeFormatter.BASIC_ISO_DATE)
        return out.joinToString(";")
    }

    /** In plain words: "Every 2 weeks on Monday and Wednesday, until Jan 31, 2027". */
    fun words(day: LocalDate): String {
        if (freq == Freq.NONE) return tr("Doesn't repeat")
        val weekday = name(day.dayOfWeek)
        val n = interval
        var s = when (freq) {
            Freq.DAILY -> if (n > 1) tr("Every {n} days", "n" to n) else tr("Every day")
            Freq.WEEKLY -> if (n > 1) tr("Every {n} weeks", "n" to n) else tr("Every week")
            Freq.MONTHLY -> if (n > 1) tr("Every {n} months", "n" to n) else tr("Every month")
            else -> if (n > 1) tr("Every {n} years", "n" to n) else tr("Every year")
        }
        when (freq) {
            Freq.WEEKLY -> s = if (n == 1 && days == WORKDAYS) tr("Every weekday")
                else tr("{every} on {days}", "every" to s, "days" to listOfNames(days.ifEmpty { setOf(day.dayOfWeek) }.sorted().map(::name)))
            Freq.MONTHLY -> s = when (monthly) {
                Monthly.DATE -> tr("{every} on the {nth}", "every" to s, "nth" to ordinal(day.dayOfMonth))
                Monthly.WEEKDAY -> tr("{every} on the {nth} {weekday}", "every" to s, "nth" to ORDER[nth(day)], "weekday" to weekday)
                Monthly.LAST -> tr("{every} on the last {weekday}", "every" to s, "weekday" to weekday)
            }
            Freq.YEARLY -> s = tr("{every} on {date}", "every" to s, "date" to Dates.monthDay(day))
            else -> {}
        }
        if (ends == Ends.AFTER) s = if (count == 1) tr("{every}, once", "every" to s) else tr("{every}, {count} times", "every" to s, "count" to count)
        if (ends == Ends.ON && until != null) s = tr("{every}, until {date}", "every" to s, "date" to until.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
        return s
    }

    /** The same pattern after one of its repeats moved from a day to another: its weekdays move along, as on the server. */
    fun moved(from: LocalDate, to: LocalDate): Repeat {
        val by = to.dayOfWeek.value - from.dayOfWeek.value
        return if (freq != Freq.WEEKLY || by == 0) this else copy(days = days.map { it.plus(by.toLong()) }.toSet())
    }

    companion object {
        val WORKDAYS: Set<DayOfWeek> = DayOfWeek.entries.take(5).toSet()
        val ORDER get() = listOf("", tr("first##ordinal"), tr("second##ordinal"), tr("third##ordinal"), tr("fourth##ordinal"), tr("fifth##ordinal"))
        private fun code(d: DayOfWeek) = d.name.take(2)
        private fun name(d: DayOfWeek) = d.getDisplayName(TextStyle.FULL, Locale.getDefault())

        /** Which of its weekday in the month a day is: 1 to 5. */
        fun nth(day: LocalDate) = (day.dayOfMonth - 1) / 7 + 1
        fun isLast(day: LocalDate) = day.dayOfMonth + 7 > day.lengthOfMonth()

        /** "3rd", or just "3" where a language has no such ending. */
        fun ordinal(n: Int) = "$n" + if (I18n.lang != "en") "" else if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }

        /** Read a rule, for an appointment on [day]. */
        fun parse(rule: String, day: LocalDate): Repeat {
            val parts = rule.uppercase().split(";").filter { '=' in it }.associate { it.substringBefore("=") to it.substringAfter("=") }
            val freq = Freq.entries.find { it != Freq.NONE && it.name == parts["FREQ"] } ?: return Repeat(days = setOf(day.dayOfWeek))
            val byDay = parts["BYDAY"].orEmpty().split(",").filter { it.isNotEmpty() }
            val until = parts["UNTIL"]?.let(::untilDay)
            return Repeat(
                freq = freq,
                interval = parts["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                days = byDay.mapNotNull { d -> DayOfWeek.entries.find { code(it) == d.takeLast(2) } }.toSet().ifEmpty { setOf(day.dayOfWeek) },
                monthly = when {
                    freq != Freq.MONTHLY || byDay.isEmpty() -> Monthly.DATE
                    byDay[0].startsWith("-1") || parts["BYSETPOS"] == "-1" -> Monthly.LAST
                    else -> Monthly.WEEKDAY
                },
                ends = if (parts["COUNT"] != null) Ends.AFTER else if (until != null) Ends.ON else Ends.NEVER,
                until = until,
                count = parts["COUNT"]?.toIntOrNull() ?: 10,
            )
        }

        /** The last day of a repeat. A moment in UTC can fall on the next day, so it is read in the phone's own time. */
        private fun untilDay(v: String): LocalDate? = runCatching {
            val day = LocalDate.parse(v.take(8), DateTimeFormatter.BASIC_ISO_DATE)
            if (!v.endsWith("Z")) return day
            val time = LocalTime.parse(v.substring(9, 15), DateTimeFormatter.ofPattern("HHmmss"))
            LocalDateTime.of(day, time).atOffset(ZoneOffset.UTC).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate()
        }.getOrNull()
    }
}

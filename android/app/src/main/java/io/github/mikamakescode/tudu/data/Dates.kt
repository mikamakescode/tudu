package io.github.mikamakescode.tudu.data

import java.time.DayOfWeek
import io.github.mikamakescode.tudu.N_
import io.github.mikamakescode.tudu.dateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import io.github.mikamakescode.tudu.tr

object Dates {
    fun today(): LocalDate = LocalDate.now()

    fun parse(s: String?): LocalDate? = s?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    /** Monday of the week that holds [d]. */
    fun weekStart(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun dayName(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
    /** The day as a heading: many languages write "friday" small, but not at the start of a line. */
    fun dayTitle(d: LocalDate): String = dayName(d).replaceFirstChar { it.titlecase(Locale.getDefault()) }
    fun shortDay(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault()))
    fun monthDay(d: LocalDate): String = d.format(dateFormat(N_("MMMM d##date")))
    fun shortMonthDay(d: LocalDate): String = d.format(dateFormat(N_("MMM d##date")))

    /** [relative] inside a sentence: "tomorrow", but still "Friday" and "Mar 4" in English. */
    fun midSentence(d: LocalDate, today: LocalDate = today()): String = relative(d, today).let {
        if (Math.abs(d.toEpochDay() - today.toEpochDay()) <= 1) it.replaceFirstChar { c -> c.lowercase() } else it
    }

    /** "Today", "Tomorrow", "Yesterday", "Friday" (within a week) or "Mar 4". */
    fun relative(d: LocalDate, today: LocalDate = today()): String = when (val diff = d.toEpochDay() - today.toEpochDay()) {
        0L -> tr("Today")
        1L -> tr("Tomorrow")
        -1L -> tr("Yesterday")
        in 2L..6L -> dayName(d)
        else -> if (d.year == today.year) shortMonthDay(d) else d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }

    /** "14:30" in the phone's own style (2:30 PM or 14:30). */
    fun time(hhmm: String?): String? = hhmm?.let {
        runCatching {
            LocalTime.parse(it).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        }.getOrNull()
    }

    fun duration(min: Int?): String? = when {
        min == null -> null
        min < 60 -> tr("{duration_min} min", "duration_min" to min)
        min % 60 == 0 -> tr("{n} h", "n" to min / 60)
        else -> tr("{h} h {n} min", "h" to min / 60, "n" to min % 60)
    }

    /** A reminder moment from the server, in local time. */
    fun localDateTime(iso: String?) = iso?.let {
        runCatching { Instant.parse(it).atZone(ZoneId.systemDefault()).toLocalDateTime() }.getOrNull()
    }

    fun nextSaturday(today: LocalDate = today()): LocalDate =
        if (today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY) today.plusDays(if (today.dayOfWeek == DayOfWeek.SATURDAY) 7 else 6)
        else today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY))

    fun nextMonday(today: LocalDate = today()): LocalDate = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
}

package dev.jsvendsli.doq.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** What [Parser] understood from one line (plus any bullet lines under it). */
data class Parsed(
    val title: String,
    val size: Size,
    /** True when you said so yourself ("!", "#big", "#small"), so the app shouldn't second-guess it. */
    val sizeExplicit: Boolean = false,
    val deadline: Long? = null,
    val remindDay: Long? = null,
    val remindMinute: Int? = null,
    val repeat: Repeat = Repeat.NONE,
    val steps: List<String> = emptyList(),
)

/**
 * Natural typing, in English and Norwegian.
 *
 *     lab report fri                 → To do, due Friday
 *     Hydro application by 15 dec    → Timeline (more than a week away), due 15 Dec
 *     call mom at 18                 → To do, reminder today 18:00
 *     kjøp melk i morgen kl 14       → To do, due tomorrow, reminder 14:00
 *     pay rent every month by 1/12   → repeats monthly, due 1 Dec
 *     ! learn to bake sourdough      → Timeline, no date
 *
 * Several lines become several items. Lines starting with "-", "*", "•" or "1." under a line
 * become that item's steps, which also makes it a Timeline item.
 *
 * How it sorts: "!" / "#big" / "#stor" → Timeline, "#small" / "#liten" → To do. Otherwise
 * anything with steps, or with a deadline more than [DUE_SOON_DAYS] days away, goes on the
 * Timeline; everything else goes in To do.
 */
object Parser {

    fun parseMany(text: String, today: LocalDate, nowMinute: Int): List<Parsed> {
        val out = mutableListOf<Parsed>()
        var header: String? = null
        val steps = mutableListOf<String>()

        fun flush() {
            header?.let { h -> parse(h, today, nowMinute, steps.toList()).let { if (it.title.isNotBlank()) out += it } }
            header = null
            steps.clear()
        }

        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val bullet = BULLET.find(line)
            if (bullet != null) {
                val stepText = bullet.groupValues[1].trim()
                if (header != null) {
                    if (stepText.isNotEmpty()) steps += stepText.replaceFirstChar { it.uppercase() }
                } else {
                    // A bullet with nothing above it is just an item.
                    parse(stepText, today, nowMinute).let { if (it.title.isNotBlank()) out += it }
                }
            } else {
                flush()
                header = line
            }
        }
        flush()
        return out
    }

    fun parse(line: String, today: LocalDate, nowMinute: Int, steps: List<String> = emptyList()): Parsed {
        val w = Work(line)
        val t = today.toEpochDay()

        // ---- Size markers
        var size: Size? = null
        if (w.take(BIG_MARK) != null) size = Size.BIG
        if (w.take(SMALL_MARK) != null) size = Size.SMALL

        // ---- Repeat (may also name a weekday: "every monday")
        var repeat = Repeat.NONE
        var date: LocalDate? = null
        w.take(REPEAT_WEEKDAY)?.let { m ->
            repeat = Repeat.WEEKLY
            date = nextWeekday(today, WEEKDAYS.getValue(m.groupValues[1]))
        }
        if (repeat == Repeat.NONE) {
            w.take(REPEAT)?.let { m ->
                val unit = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: ""
                repeat = when {
                    unit.startsWith("da") || unit.startsWith("dag") -> Repeat.DAILY
                    unit.startsWith("we") || unit.startsWith("uke") -> Repeat.WEEKLY
                    else -> Repeat.MONTHLY
                }
            }
        }

        // ---- Time ("at 9", "kl 14:30", "7pm", "18:00")
        var minute: Int? = null
        (w.take(TIME_PREFIXED) ?: w.take(TIME_AMPM) ?: w.take(TIME_COLON))?.let { m ->
            minute = toMinute(m.named("h"), m.named("m"), m.named("ap"))
        }

        // ---- Date
        if (date == null) date = takeDate(w, today)

        val deadline = date?.toEpochDay()
        val remindMinute = minute
        val remindDay = when {
            remindMinute == null -> null
            deadline != null -> deadline
            remindMinute > nowMinute -> t
            else -> t + 1
        }

        val finalSize = size ?: when {
            steps.isNotEmpty() -> Size.BIG
            deadline != null && deadline - t > DUE_SOON_DAYS -> Size.BIG
            else -> Size.SMALL
        }

        return Parsed(
            title = cleanTitle(w.orig),
            size = finalSize,
            sizeExplicit = size != null,
            deadline = deadline,
            remindDay = remindDay,
            remindMinute = remindMinute,
            repeat = repeat,
            steps = steps,
        )
    }

    // ------------------------------------------------------------ dates

    private fun takeDate(w: Work, today: LocalDate): LocalDate? {
        w.take(ISO)?.let { m ->
            return safeDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        w.take(DAY_MONTH_NAME)?.let { m ->
            return withYear(today, MONTHS.getValue(m.groupValues[2].take(3)), m.groupValues[1].toInt())
        }
        w.take(MONTH_NAME_DAY)?.let { m ->
            return withYear(today, MONTHS.getValue(m.groupValues[1].take(3)), m.groupValues[2].toInt())
        }
        w.take(NUMERIC)?.let { m ->
            val d = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val y = m.groupValues[3]
            return if (y.isNotEmpty()) safeDate(if (y.length == 2) 2000 + y.toInt() else y.toInt(), mo, d)
            else withYear(today, mo, d)
        }
        w.take(IN_N)?.let { m ->
            val n = m.groupValues[1].toLong()
            val unit = m.groupValues[2]
            return when {
                unit.startsWith("d") -> today.plusDays(n)
                unit.startsWith("w") || unit.startsWith("u") -> today.plusWeeks(n)
                else -> today.plusMonths(n)
            }
        }
        w.take(RELATIVE)?.let { m ->
            val word = m.groupValues[1]
            return when {
                word.contains("overmorgen") || word == "day after tomorrow" -> today.plusDays(2)
                word.contains("weekend") || word.contains("helg") -> nextWeekday(today, DayOfWeek.SATURDAY)
                word in TOMORROW -> today.plusDays(1)
                word in TODAY_WORDS -> today
                word.contains("week") || word.contains("uke") -> today.plusWeeks(1)
                word.contains("month") || word.contains("måned") -> today.plusMonths(1)
                else -> today
            }
        }
        w.take(WEEKDAY_PREFIXED)?.let { m -> return nextWeekday(today, WEEKDAYS.getValue(m.groupValues[1])) }
        w.take(WEEKDAY_SAFE)?.let { m -> return nextWeekday(today, WEEKDAYS.getValue(m.groupValues[1])) }
        return null
    }

    /** The next one after today ("fri" on a Friday means next Friday). */
    private fun nextWeekday(today: LocalDate, day: DayOfWeek): LocalDate =
        today.with(TemporalAdjusters.next(day))

    /** A day and month with no year: this year, or next year if it has already passed. */
    private fun withYear(today: LocalDate, month: Int, day: Int): LocalDate? {
        val d = safeDate(today.year, month, day) ?: return null
        return if (d.isBefore(today)) safeDate(today.year + 1, month, day) else d
    }

    /** A named group's text, or null if the pattern has no such group or it didn't match. */
    private fun MatchResult.named(name: String): String? = runCatching { groups[name]?.value }.getOrNull()

    private fun safeDate(y: Int, m: Int, d: Int): LocalDate? = runCatching { LocalDate.of(y, m, d) }.getOrNull()

    private fun toMinute(h: String?, m: String?, ampm: String?): Int? {
        var hour = h?.toIntOrNull() ?: return null
        val min = m?.toIntOrNull() ?: 0
        when (ampm?.lowercase(Locale.ROOT)) {
            "pm" -> if (hour < 12) hour += 12
            "am" -> if (hour == 12) hour = 0
        }
        if (hour !in 0..23 || min !in 0..59) return null
        return hour * 60 + min
    }

    private fun cleanTitle(s: String): String {
        // Drop little words left dangling right before something that was taken out
        // ("lab report by ____"), but keep them elsewhere ("turn the lights on").
        val dangling = Regex("(?i)$L(?:$PREFIX_WORDS)\\s*(?=$GAP)")
        var t = s
        repeat(2) { t = t.replace(dangling, "") }
        t = t.replace(GAP, ' ').replace(Regex("\\s+"), " ").trim()
        t = t.trim(',', ';', '-', '–', ':', '.').trim()
        return t.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
    }

    /** Matches on a lower-case copy and blanks out what it takes, so the rest becomes the title. */
    private class Work(original: String) {
        var orig: String = original
        var low: String = original.lowercase(Locale.ROOT)

        init {
            if (low.length != orig.length) orig = low // rare Unicode case-mapping quirk
        }

        fun take(regex: Regex): MatchResult? {
            val m = regex.find(low) ?: return null
            val r = m.range
            val blank = GAP.toString().repeat(r.last - r.first + 1)
            orig = orig.replaceRange(r, blank)
            low = low.replaceRange(r, blank)
            return m
        }
    }

    // ------------------------------------------------------------ vocabulary

    private const val GAP = '\u0001'
    private const val L = "(?<![\\p{L}\\d])"   // left word boundary that understands æøå
    private const val R = "(?![\\p{L}\\d])"    // right word boundary
    private const val PREFIX_WORDS = "by|due|before|on|until|till|at|innen|til|på|kl|klokka|frist|deadline|every|hver|for|i"
    private const val PRE = "(?:(?:by|due|before|on|until|till|innen|til|på|frist|deadline|for)\\s+)?"

    // "1. thing" is a bullet, but "15. des exam" is a date.
    private val BULLET = Regex("^(?:[-*•–]|\\d{1,2}[.)](?!\\s*(?:$MONTH_ALT)))\\s+(.*)$", RegexOption.IGNORE_CASE)
    private val BIG_MARK = Regex("(?:^|\\s)(?:!|#big|#timeline|#stor)$R")
    private val SMALL_MARK = Regex("(?:^|\\s)(?:#small|#liten|#todo)$R")

    private val WEEKDAYS: Map<String, DayOfWeek> = buildMap {
        fun put(d: DayOfWeek, vararg names: String) = names.forEach { put(it, d) }
        put(DayOfWeek.MONDAY, "monday", "mon", "mandag", "man")
        put(DayOfWeek.TUESDAY, "tuesday", "tues", "tue", "tirsdag", "tir")
        put(DayOfWeek.WEDNESDAY, "wednesday", "wed", "onsdag", "ons")
        put(DayOfWeek.THURSDAY, "thursday", "thurs", "thur", "thu", "torsdag", "tor")
        put(DayOfWeek.FRIDAY, "friday", "fri", "fredag", "fre")
        put(DayOfWeek.SATURDAY, "saturday", "sat", "lørdag", "lør")
        put(DayOfWeek.SUNDAY, "sunday", "sun", "søndag", "søn")
    }
    // Short forms that are also ordinary words ("man", "sat", "ons"…) only count after "by", "on", "til"…
    private val AMBIGUOUS = setOf("man", "sat", "sun", "tor", "ons", "fre", "tir", "lør", "søn", "wed")
    private val WEEKDAY_ALT = WEEKDAYS.keys.sortedByDescending { it.length }.joinToString("|")
    private val SAFE_ALT = WEEKDAYS.keys.filterNot { it in AMBIGUOUS }.sortedByDescending { it.length }.joinToString("|")
    private val WEEKDAY_PREFIXED = Regex("$L(?:by|due|before|on|until|till|innen|til|på|frist|next|neste)\\s+($WEEKDAY_ALT)\\.?$R")
    private val WEEKDAY_SAFE = Regex("$L($SAFE_ALT)\\.?$R")

    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "mai" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "okt" to 10, "nov" to 11, "dec" to 12, "des" to 12,
    )
    private const val MONTH_ALT = "jan|feb|mar|apr|may|mai|jun|jul|aug|sep|oct|okt|nov|dec|des"

    private val ISO = Regex("$L$PRE(\\d{4})-(\\d{1,2})-(\\d{1,2})$R")
    private val DAY_MONTH_NAME = Regex("$L$PRE(\\d{1,2})\\.?\\s*((?:$MONTH_ALT)\\p{L}*)\\.?$R")
    private val MONTH_NAME_DAY = Regex("$L$PRE((?:$MONTH_ALT)\\p{L}*)\\.?\\s+(\\d{1,2})(?:st|nd|rd|th)?$R")
    private val NUMERIC = Regex("$L$PRE(\\d{1,2})[./](\\d{1,2})(?:[./](\\d{4}|\\d{2}))?$R")
    private val IN_N = Regex("$L(?:in|om)\\s+(\\d{1,3})\\s+(days?|dager?|dagar|weeks?|uker?|months?|måneder?|mnd)$R")

    private val TOMORROW = setOf("tomorrow", "tmrw", "tmr", "i morgen", "imorgen")
    private val TODAY_WORDS = setOf("today", "tonight", "i dag", "idag", "i kveld", "ikveld")
    private val RELATIVE = Regex(
        "$L$PRE(day after tomorrow|i overmorgen|overmorgen|tomorrow|tmrw|tmr|i morgen|imorgen|today|tonight|i dag|idag|i kveld|ikveld|" +
            "next week|neste uke|next month|neste måned|this weekend|the weekend|weekend|i helgen|helgen|helga)$R",
    )

    private val REPEAT = Regex("$L(?:every\\s+(day|week|month)|(daily|weekly|monthly)|hver\\s+(dag|uke|måned)|(dagleg|daglig|ukentlig|månedlig))$R")
    private val REPEAT_WEEKDAY = Regex("$L(?:every|hver)\\s+($SAFE_ALT)$R")

    private val TIME_PREFIXED = Regex("$L(?:at|@|kl\\.?|klokka|klokken)\\s*(?<h>\\d{1,2})(?:[:.](?<m>\\d{2}))?\\s*(?<ap>am|pm)?$R")
    private val TIME_AMPM = Regex("$L(?<h>\\d{1,2})(?::(?<m>\\d{2}))?\\s*(?<ap>am|pm)$R")
    private val TIME_COLON = Regex("$L(?<h>\\d{1,2}):(?<m>\\d{2})$R")
}

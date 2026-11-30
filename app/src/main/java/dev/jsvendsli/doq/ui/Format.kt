package dev.jsvendsli.doq.ui

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FULL = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
private val WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)
private val SHORT_WEEKDAY = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val SHORT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

fun date(day: Long): LocalDate = LocalDate.ofEpochDay(day)

/** "Thursday 26 November" */
fun fullDate(day: Long): String = date(day).format(FULL)

/** "Thu 26 Nov" */
fun shortDate(day: Long): String = date(day).format(SHORT)

/** "Today", "Tomorrow", "Saturday", "Tue 1 Dec" */
fun dayLabel(day: Long, today: Long): String = when (day - today) {
    0L -> "Today"
    1L -> "Tomorrow"
    -1L -> "Yesterday"
    in 2L..6L -> date(day).format(WEEKDAY)
    else -> date(day).format(SHORT)
}

/** "Mon" for the last week, else "12 Nov". */
fun sinceLabel(day: Long, today: Long): String =
    if (today - day in 1L..6L) date(day).format(SHORT_WEEKDAY) else date(day).format(DAY_MONTH)

fun weekdayShort(day: Long): String = date(day).format(SHORT_WEEKDAY)

/** 24-hour clock, minutes after midnight → "08:30". */
fun clock(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

/** "due today", "due tomorrow", "due in 3 days", "3 days overdue" */
fun dueIn(deadline: Long, today: Long): String = when (val d = deadline - today) {
    0L -> "due today"
    1L -> "due tomorrow"
    -1L -> "1 day overdue"
    else -> if (d > 0) "due in $d days" else "${-d} days overdue"
}

/** Short form for tight spots: "Today", "1d", "12d", "-2d" */
fun daysShort(deadline: Long, today: Long): String = when (val d = deadline - today) {
    0L -> "Today"
    else -> "${d}d"
}

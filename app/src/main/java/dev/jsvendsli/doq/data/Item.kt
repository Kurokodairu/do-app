package dev.jsvendsli.doq.data

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.ZoneId

/**
 * SMALL: everyday stuff. No day attached. It sits in the To do list until you tick it off,
 * and if you don't get to it, it's simply still there tomorrow.
 *
 * BIG: things with more room. They live on the Timeline, optionally with a deadline, and
 * show up in the To do list during the last [DUE_SOON_DAYS] days before the deadline.
 */
@Serializable
enum class Size { SMALL, BIG }

const val DUE_SOON_DAYS = 7

@Serializable
enum class Repeat(val label: String) {
    NONE("Never"), DAILY("Every day"), WEEKLY("Every week"), MONTHLY("Every month");

    fun advance(date: LocalDate): LocalDate = when (this) {
        NONE -> date
        DAILY -> date.plusDays(1)
        WEEKLY -> date.plusWeeks(1)
        MONTHLY -> date.plusMonths(1)
    }

    fun next(): Repeat = entries[(ordinal + 1) % entries.size]
}

/** One step inside a bigger thing. The first open step shows up in To do. */
@Serializable
data class Step(val id: String, val title: String, val done: Boolean = false)

@Serializable
data class Item(
    val id: String,
    val title: String,
    val note: String = "",
    val size: Size = Size.SMALL,
    /** Fixed due date (epoch day). Optional for both sizes. */
    val deadline: Long? = null,
    /** "Not today": hidden from the To do list until this day. */
    val snoozedUntil: Long? = null,
    /** A repeating item's next round stays out of sight until this day. */
    val waitUntil: Long? = null,
    /** A Timeline item pulled into the To do list for this one day. */
    val focusDay: Long? = null,
    /** Optional reminder notification on [remindDay] at [remindMinute] (minutes after midnight). */
    val remindDay: Long? = null,
    val remindMinute: Int? = null,
    /** After you tick it off, a fresh copy comes back after this interval. */
    val repeat: Repeat = Repeat.NONE,
    val inCalendar: Boolean = false,
    val calendarEventId: Long? = null,
    val done: Boolean = false,
    val doneDay: Long? = null,
    val nextId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val createdDay: Long = LocalDate.now().toEpochDay(),
    val steps: List<Step> = emptyList(),
    /** Manual position in To do after you drag things around. Unset means "in the order added". */
    val order: Long? = null,
) {
    fun nextStep(): Step? = steps.firstOrNull { !it.done }

    val stepsDone: Int get() = steps.count { it.done }

    fun reminderAt(zone: ZoneId = ZoneId.systemDefault()): Long? {
        val minute = remindMinute ?: return null
        val d = remindDay ?: return null
        return LocalDate.ofEpochDay(d).atStartOfDay(zone).plusMinutes(minute.toLong())
            .toInstant().toEpochMilli()
    }

    /** The day a calendar event goes on: the deadline, or else the reminder day. */
    fun calendarDay(): Long? = deadline ?: remindDay

    fun snoozed(today: Long) = snoozedUntil?.let { it > today } == true

    fun waiting(today: Long) = waitUntil?.let { it > today } == true

    /** Not done and not a future repeat: something that's actually on your plate. */
    fun active(today: Long) = !done && !waiting(today)

    fun dueSoon(today: Long) = deadline?.let { it - today <= DUE_SOON_DAYS } == true

    fun focused(today: Long) = focusDay == today

    /** Would this be in the To do list today if it weren't snoozed? */
    fun belongsInList(today: Long) = size == Size.SMALL || dueSoon(today) || focused(today)

    /** The whole task is on Today, as opposed to just its next step. */
    fun onToday(today: Long) = active(today) && !snoozed(today) && belongsInList(today)
}

/** What the add/edit sheet produces. */
data class Draft(
    val title: String,
    val note: String = "",
    val size: Size = Size.SMALL,
    val deadline: Long? = null,
    val remindDay: Long? = null,
    val remindMinute: Int? = null,
    val repeat: Repeat = Repeat.NONE,
    val inCalendar: Boolean = false,
    val steps: List<Step> = emptyList(),
)

fun Item.toDraft() = Draft(
    title = title, note = note, size = size, deadline = deadline, remindDay = remindDay,
    remindMinute = remindMinute, repeat = repeat, inCalendar = inCalendar, steps = steps,
)

fun Item.applyDraft(d: Draft): Item = copy(
    title = d.title.trim(),
    note = d.note.trim(),
    size = d.size,
    deadline = d.deadline,
    remindDay = if (d.remindMinute != null) d.remindDay else null,
    remindMinute = if (d.remindDay != null) d.remindMinute else null,
    repeat = d.repeat,
    inCalendar = d.inCalendar,
    steps = d.steps,
)

// ---- Views of the list ----

private val byDeadline = compareBy<Item>({ it.deadline ?: Long.MAX_VALUE }, { it.createdAt })

/** Top of To do: things due within a week, and Timeline items pulled in for today. */
fun List<Item>.comingUp(today: Long) =
    filter { it.active(today) && !it.snoozed(today) && (it.dueSoon(today) || it.focused(today)) }
        .sortedWith(byDeadline)

/** The rest of To do: small stuff in your own order (drag to reorder), new things at the bottom. */
fun List<Item>.smallStuff(today: Long) =
    filter { it.active(today) && !it.snoozed(today) && it.size == Size.SMALL && !it.dueSoon(today) && !it.focused(today) }
        .sortedWith(compareBy({ it.order ?: it.createdAt }, { it.createdAt }))

/** The next open step of each bigger thing that isn't already in Coming up. */
fun List<Item>.nextSteps(today: Long): List<Pair<Item, Step>> =
    filter { it.active(today) && !it.snoozed(today) && it.size == Size.BIG && !it.dueSoon(today) && !it.focused(today) }
        .sortedWith(byDeadline)
        .mapNotNull { item -> item.nextStep()?.let { item to it } }

/** Swiped away with "Not today". Back tomorrow. */
fun List<Item>.notToday(today: Long) =
    filter { it.active(today) && it.snoozed(today) && it.belongsInList(today) }.sortedBy { it.createdAt }

fun List<Item>.doneToday(today: Long) =
    filter { it.done && it.doneDay == today }.sortedBy { it.createdAt }

fun List<Item>.timelineDated(today: Long) =
    filter { it.active(today) && it.deadline != null }.sortedWith(byDeadline)

fun List<Item>.timelineUndated(today: Long) =
    filter { it.active(today) && it.size == Size.BIG && it.deadline == null }.sortedBy { it.createdAt }

/** One row in the To do list: a whole item, or the next step of a bigger one. */
sealed interface Entry {
    val item: Item
    val key: String
    val title: String

    data class Task(override val item: Item) : Entry {
        override val key get() = item.id
        override val title get() = item.title
    }

    data class NextStep(override val item: Item, val step: Step) : Entry {
        override val key get() = "${item.id}/${step.id}"
        override val title get() = step.title
    }
}

/** Everything the To do list shows right now, top to bottom (used by the widgets and the daily nudge). */
fun List<Item>.listEntries(today: Long): List<Entry> =
    comingUp(today).map { Entry.Task(it) } +
        nextSteps(today).map { (item, step) -> Entry.NextStep(item, step) } +
        smallStuff(today).map { Entry.Task(it) }

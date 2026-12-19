package dev.jsvendsli.doq

import dev.jsvendsli.doq.data.Entry
import dev.jsvendsli.doq.data.Item
import dev.jsvendsli.doq.data.Size
import dev.jsvendsli.doq.data.Step
import dev.jsvendsli.doq.data.comingUp
import dev.jsvendsli.doq.data.listEntries
import dev.jsvendsli.doq.data.notToday
import dev.jsvendsli.doq.data.smallStuff
import dev.jsvendsli.doq.data.timelineDated
import dev.jsvendsli.doq.data.timelineUndated
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListLogicTest {
    private val t = 20_000L

    private fun item(
        id: String, size: Size = Size.SMALL, deadline: Long? = null, snoozed: Long? = null,
        focus: Long? = null, steps: List<Step> = emptyList(), order: Long? = null, created: Long = id.hashCode().toLong(),
        waitUntil: Long? = null, done: Boolean = false,
    ) = Item(
        id = id, title = id, size = size, deadline = deadline, snoozedUntil = snoozed, focusDay = focus,
        steps = steps, order = order, createdAt = created, createdDay = t - 5, waitUntil = waitUntil, done = done,
    )

    @Test fun smallStuffStaysQuietlyUntilDone() {
        val list = listOf(item("a"), item("b", done = true))
        assertEquals(listOf("a"), list.smallStuff(t).map { it.id })
    }

    @Test fun notTodayHidesUntilTomorrow() {
        val list = listOf(item("a", snoozed = t + 1))
        assertTrue(list.smallStuff(t).isEmpty())
        assertEquals(listOf("a"), list.notToday(t).map { it.id })
        assertEquals(listOf("a"), list.smallStuff(t + 1).map { it.id })
    }

    @Test fun bigThingsJoinToDoInTheirLastWeek() {
        val far = item("far", Size.BIG, deadline = t + 20)
        val near = item("near", Size.BIG, deadline = t + 7)
        val list = listOf(far, near)
        assertEquals(listOf("near"), list.comingUp(t).map { it.id })
        assertEquals(listOf("near", "far"), list.timelineDated(t).map { it.id })
    }

    @Test fun focusPullsATimelineItemInForOneDay() {
        val list = listOf(item("x", Size.BIG, focus = t))
        assertEquals(listOf("x"), list.comingUp(t).map { it.id })
        assertTrue(list.comingUp(t + 1).isEmpty())
        assertEquals(listOf("x"), list.timelineUndated(t + 1).map { it.id })
    }

    @Test fun nextStepShowsUpInToDo() {
        val steps = listOf(Step("1", "Update CV", done = true), Step("2", "Cover letter"))
        val list = listOf(item("hydro", Size.BIG, deadline = t + 30, steps = steps), item("milk"))
        val entries = list.listEntries(t)
        assertEquals(2, entries.size)
        val step = entries[0] as Entry.NextStep
        assertEquals("Cover letter", step.step.title)
        assertEquals("milk", (entries[1] as Entry.Task).item.id)
    }

    @Test fun manualOrderWins() {
        val list = listOf(item("a", order = 2, created = 1), item("b", order = 0, created = 2), item("c", order = 1, created = 3))
        assertEquals(listOf("b", "c", "a"), list.smallStuff(t).map { it.id })
    }

    @Test fun repeatsWaitOutOfSight() {
        val list = listOf(item("plants", waitUntil = t + 7))
        assertTrue(list.listEntries(t).isEmpty())
        assertEquals(1, list.listEntries(t + 7).size)
    }

    @Test fun timelineIncludesAllActiveDeadlinesAndUndatedProjects() {
        val list = listOf(
            item("no date"), item("project", Size.BIG), item("later", Size.BIG, deadline = t + 30),
            item("task", deadline = t), item("done", deadline = t, done = true),
            item("waiting", deadline = t + 3, waitUntil = t + 1),
        )
        assertEquals(listOf("task", "later"), list.timelineDated(t).map { it.id })
        assertEquals(listOf("project"), list.timelineUndated(t).map { it.id })
        assertEquals(1, list.listEntries(t).count { it.item.id == "task" })
    }

    @Test fun settingAsideADatedTaskKeepsItOnTimeline() {
        val task = item("later", deadline = t, snoozed = t + 1)
        assertEquals(listOf(task), listOf(task).timelineDated(t))
        assertTrue(!task.onToday(t))
        assertTrue(task.onToday(t + 1))
    }
}

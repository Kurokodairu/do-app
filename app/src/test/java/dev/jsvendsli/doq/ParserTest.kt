package dev.jsvendsli.doq

import dev.jsvendsli.doq.data.Parser
import dev.jsvendsli.doq.data.Repeat
import dev.jsvendsli.doq.data.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ParserTest {
    // Monday 30 November 2026, 10:00
    private val today = LocalDate.of(2026, 11, 30)
    private val now = 10 * 60
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()
    private fun p(text: String) = Parser.parse(text, today, now)

    @Test fun weekdayIsADeadlineAndStaysSmallWithinAWeek() {
        val r = p("lab report fri")
        assertEquals("Lab report", r.title)
        assertEquals(day(2026, 12, 4), r.deadline)
        assertEquals(Size.SMALL, r.size)
    }

    @Test fun farDeadlineGoesOnTheTimeline() {
        val r = p("Hydro application by 15 dec")
        assertEquals("Hydro application", r.title)
        assertEquals(day(2026, 12, 15), r.deadline)
        assertEquals(Size.BIG, r.size)
    }

    @Test fun timeAloneIsAReminderToday() {
        val r = p("call mom at 18")
        assertEquals("Call mom", r.title)
        assertNull(r.deadline)
        assertEquals(day(2026, 11, 30), r.remindDay)
        assertEquals(18 * 60, r.remindMinute)
    }

    @Test fun timeThatAlreadyPassedMeansTomorrow() {
        val r = p("call bank 8:30")
        assertEquals(day(2026, 12, 1), r.remindDay)
        assertEquals(8 * 60 + 30, r.remindMinute)
    }

    @Test fun dateAndTimeTogether() {
        val r = p("gym tomorrow 7am")
        assertEquals("Gym", r.title)
        assertEquals(day(2026, 12, 1), r.deadline)
        assertEquals(day(2026, 12, 1), r.remindDay)
        assertEquals(7 * 60, r.remindMinute)
    }

    @Test fun norwegian() {
        val r = p("kjøp melk i morgen kl 14")
        assertEquals("Kjøp melk", r.title)
        assertEquals(day(2026, 12, 1), r.deadline)
        assertEquals(14 * 60, r.remindMinute)

        val o = p("lever oblig innen fredag kl 23:59")
        assertEquals("Lever oblig", o.title)
        assertEquals(day(2026, 12, 4), o.deadline)
        assertEquals(23 * 60 + 59, o.remindMinute)

        val e = p("15. des eksamen")
        assertEquals("Eksamen", e.title)
        assertEquals(day(2026, 12, 15), e.deadline)
    }

    @Test fun repeats() {
        assertEquals(Repeat.MONTHLY, p("pay rent every month by 1/12").repeat)
        assertEquals(Repeat.WEEKLY, p("water plants every week").repeat)
        val s = p("standup every monday at 9:30")
        assertEquals(Repeat.WEEKLY, s.repeat)
        assertEquals(day(2026, 12, 7), s.deadline)
        assertEquals("Standup", s.title)
    }

    @Test fun sizeMarkers() {
        val b = p("! learn sourdough")
        assertEquals("Learn sourdough", b.title)
        assertEquals(Size.BIG, b.size)
        assertTrue(b.sizeExplicit)
        assertEquals(Size.SMALL, p("trip planning by 15 jan #small").size)
        assertEquals(Size.BIG, p("trip planning #big").size)
    }

    @Test fun ordinaryWordsAreLeftAlone() {
        assertEquals("Meet the man", p("meet the man").title)
        assertNull(p("meet the man").deadline)
        assertEquals("Turn the lights on", p("turn the lights on").title)
        assertFalse(p("I need to call Ola").title.isBlank())
    }

    @Test fun ambiguousShortDaysNeedAPrefix() {
        val r = p("I need to call Ola on sat")
        assertEquals("I need to call Ola", r.title)
        assertEquals(day(2026, 12, 5), r.deadline)
    }

    @Test fun sameWeekdayMeansNextWeek() {
        assertEquals(day(2026, 12, 7), p("dentist mon").deadline)
    }

    @Test fun pastDateRollsToNextYear() {
        assertEquals(day(2027, 1, 15), p("renew passport 15.01").deadline)
    }

    @Test fun relativeDates() {
        assertEquals(day(2026, 12, 14), p("write essay in 2 weeks").deadline)
        assertEquals(day(2026, 12, 5), p("clean room this weekend").deadline)
        assertEquals(day(2026, 12, 18), p("exam 2026-12-18").deadline)
    }

    @Test fun listsAndSteps() {
        val items = Parser.parseMany("Hydro application by 15 dec\n- update CV\n- cover letter\n\nbuy milk", today, now)
        assertEquals(2, items.size)
        assertEquals("Hydro application", items[0].title)
        assertEquals(listOf("Update CV", "Cover letter"), items[0].steps)
        assertEquals(Size.BIG, items[0].size)
        assertEquals("Buy milk", items[1].title)
        assertEquals(Size.SMALL, items[1].size)
    }

    @Test fun stepsMakeItBigEvenWithoutADate() {
        val items = Parser.parseMany("Plan trip\n* book flights\n* find hostel", today, now)
        assertEquals(1, items.size)
        assertEquals(Size.BIG, items[0].size)
        assertEquals(2, items[0].steps.size)
    }
}

package com.timetrack.app.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class TodoReviewTest {
    @Test
    fun decemberAndJanuaryAttributeTheirSharedWeekOnlyToDecember() {
        val december = DateSpan(LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1))
        val january = DateSpan(december.until, LocalDate.of(2027, 2, 1))
        assertEquals("2026-W50" to "2027-W01", TodoPeriod.reviewWeekKeys(december, includeWeeks = true))
        assertEquals("2027-W01" to "2027-W05", TodoPeriod.reviewWeekKeys(january, includeWeeks = true))
    }

    @Test
    fun aDailyReviewExcludesWeeklyRowsEvenWhenTheDateIsMonday() {
        val day = LocalDate.of(2026, 12, 28)
        val span = DateSpan(day, day.plusDays(1))
        assertEquals("2026-W53" to "2026-W53", TodoPeriod.reviewWeekKeys(span, includeWeeks = false))
        assertEquals("2026-W53" to "2027-W01", TodoPeriod.reviewWeekKeys(span, includeWeeks = true))
    }
}

package com.timetrack.app.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewTest {

    @Test
    fun `suggests only whole minute gaps between overlapping records`() {
        val rows = listOf(
            SessionWithTask(1, 1, 60_000L, 180_001L, "A", 0),
            SessionWithTask(2, 2, 120_000L, 239_999L, "B", 0),
            SessionWithTask(3, 3, 360_005L, null, "C", 0),
        )
        assertEquals(listOf(SessionSpan(0L, 60_000L), SessionSpan(240_000L, 360_000L)),
            timelineGaps(rows, 0L, 500_000L))
        assertEquals(emptyList<SessionSpan>(), timelineGaps(rows, 0L, 59_999L))
    }
    @Test
    fun reviewEditingIsLimitedToAnExplicitDayRegardlessOfItsAge() {
        val today = LocalDate.of(2026, 12, 14)
        val past = today.minusDays(30)
        val todaySpan = DateSpan(today, today.plusDays(1))
        val pastSpan = DateSpan(past, past.plusDays(1))

        assertEquals(today, editableReviewDay(StatsMode.DAY, null, todaySpan))
        assertEquals(past, editableReviewDay(StatsMode.DAY, null, pastSpan))
        assertNull(editableReviewDay(StatsMode.DAY, pastSpan, pastSpan))
        for (mode in listOf(StatsMode.WEEK, StatsMode.MONTH, StatsMode.YEAR)) {
            assertNull(editableReviewDay(mode, null, todaySpan))
            assertNull(editableReviewDay(mode, pastSpan, pastSpan))
        }
    }

    @Test
    fun savedEndpointsKeepSecondsAndTheNextDay() {
        val zone = ZoneId.of("Asia/Shanghai")
        val first = LocalDate.of(2026, 12, 14)
        val start = first.atTime(9, 0, 59).atZone(zone).toInstant().toEpochMilli()
        val end = first.plusDays(1).atTime(10, 0, 1).atZone(zone).toInstant().toEpochMilli()
        val edit = SessionEdit(WallTime(first, 540), WallTime(first.plusDays(1), 600))
        assertEquals(SessionSpan(start, end), SessionTimes.resolve(edit, zone, start, end))
        val edited = edit.copy(end = edit.end.copy(minutes = 610))
        assertEquals(start, SessionTimes.resolve(edited, zone, start, end)?.startTime)
    }

    @Test
    fun currentWeekUsesSameNumberOfDaysFromPreviousWeek() {
        val tuesday = LocalDate.of(2026, 12, 15)
        val window = reviewWindow(StatsMode.WEEK, tuesday, tuesday, null)
        assertEquals(DateSpan(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 16)), window.current)
        assertEquals(DateSpan(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 9)), window.previous)
        assertEquals(true, window.compareThroughCurrentTime)
    }

    @Test
    fun timelineClipsActualRecordsAndLeavesGapsEmpty() {
        val rows = listOf(
            SessionWithTask(1, 1, -300, 300, "A", 0),
            SessionWithTask(2, 2, 200, 480, "B", 0),
            SessionWithTask(3, 3, 600, null, "C", 0),
        )
        val entries = timeline(rows, 0, 720)
        assertEquals(listOf(0L to 300L, 200L to 480L, 600L to 720L), entries.map { it.start to it.end })
        assertEquals(listOf(300L, 280L, 120L), entries.map { it.durationMillis })
        assertEquals(rows, entries.map { it.record })
    }

    @Test
    fun timelineWithOneManualRecordLeavesTheRestOfTheDayEmpty() {
        val record = SessionWithTask(1, 1, 300, 480, "笔试", 0)
        assertEquals(listOf(TimelineEntry(300, 480, record)), timeline(listOf(record), 0, 720))
        assertTrue(timeline(emptyList(), 0, 720).isEmpty())
    }
}

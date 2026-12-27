package com.timetrack.app.ui

import com.timetrack.app.data.SessionWithTask
import com.timetrack.app.data.timeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineAxisTest {
    private val dayEnd = 24 * 60 * 60_000L
    private fun time(hour: Int, minute: Int) = (hour * 60L + minute) * 60_000L

    @Test
    fun screenshotHasFiveCardsAndOneSharedAfternoonTick() {
        val rows = listOf(
            SessionWithTask(1, 1, time(9, 0), time(11, 0), "笔试", 0),
            SessionWithTask(2, 2, time(12, 0), time(14, 40), "b站", 0),
            SessionWithTask(3, 3, time(14, 40), time(17, 30), "午休", 0),
            SessionWithTask(4, 4, time(20, 0), time(21, 30), "吃饭", 0),
            SessionWithTask(5, 5, time(22, 31), time(23, 1), "开发app", 0),
        )
        val axis = timelineAxis(timeline(rows.reversed(), 0, dayEnd), dayEnd)
        assertEquals(listOf(9 to 0, 11 to 0, 12 to 0, 14 to 40, 17 to 30, 20 to 0, 21 to 30, 22 to 31, 23 to 1)
            .map { (hour, minute) -> time(hour, minute) }, axis.ticks.map { it.time })
        assertEquals(rows, axis.activities.map { it.entry.record })
        assertEquals(listOf(0 to 1, 2 to 3, 3 to 4, 5 to 6, 7 to 8), axis.activities.map { it.firstTick to it.lastTick })
        assertTrue(axis.activities.all { it.laneCount == 1 })
    }

    @Test
    fun neighbouringEndpointsInOneMinuteShareATickWithoutChangingStoredTimes() {
        val first = SessionWithTask(1, 1, time(9, 0), time(11, 0) + 4_000, "A", 0)
        val second = SessionWithTask(2, 2, time(11, 0) + 25_000, time(12, 0), "B", 0)
        val axis = timelineAxis(timeline(listOf(first, second), 0, dayEnd), dayEnd)
        assertEquals(axis.activities[0].lastTick, axis.activities[1].firstTick)
        assertEquals(listOf(first, second), axis.activities.map { it.entry.record })
    }

    @Test
    fun repeatedActivityCardsShowTheirOwnDurationRatherThanTheTaskTotal() {
        val first = SessionWithTask(1, 1, time(16, 8), time(18, 10), "时间管理app开发", 0)
        val second = SessionWithTask(2, 1, time(18, 53), time(19, 22), first.taskName, 0)
        val axis = timelineAxis(timeline(listOf(first, second), 0, dayEnd), dayEnd)
        assertEquals(listOf(122 * 60_000L, 29 * 60_000L), axis.activities.map { it.entry.durationMillis })
    }

    @Test
    fun runningAndShortRecordsKeepTwoEndpoints() {
        val start = time(9, 0)
        val row = SessionWithTask(1, 1, start, null, "A", 0)
        val live = timelineAxis(timeline(listOf(row), 0, start + 8_000L), dayEnd)
        assertEquals(listOf(start, start + 8_000L), live.ticks.map { it.time })
        assertTrue(live.ticks.first().showSeconds)
        assertTrue(live.ticks.last().running)

        val late = row.copy(startTime = time(23, 30))
        val past = timelineAxis(timeline(listOf(late), 0, dayEnd), dayEnd)
        assertEquals(dayEnd, past.ticks.last().time)
        assertFalse(past.ticks.last().running)

        val expired = timelineAxis(timeline(listOf(row), 0, dayEnd), dayEnd)
        assertEquals(time(11, 0), expired.ticks.last().time)
        assertFalse(expired.ticks.last().running)
    }

    @Test
    fun overlappingRecordsHaveRoomBesideEachOtherAndLaterRecordsUseTheFullWidth() {
        val rows = listOf(
            SessionWithTask(1, 1, time(9, 0), time(11, 0), "A", 0),
            SessionWithTask(2, 2, time(10, 0), time(12, 0), "B", 0),
            SessionWithTask(3, 3, time(13, 0), time(14, 0), "C", 0),
        )
        val axis = timelineAxis(timeline(rows, 0, dayEnd), dayEnd)
        assertEquals(listOf(0 to 2, 1 to 2, 0 to 1), axis.activities.map { it.lane to it.laneCount })
    }
}

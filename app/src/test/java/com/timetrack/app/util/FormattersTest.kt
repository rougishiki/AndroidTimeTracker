package com.timetrack.app.util

import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {
    @Test
    fun timerKeepsHoursVisibleBeforeTheFirstHourAndBeyondTwoDigits() {
        assertEquals("00:00:00", Fmt.clock(0L))
        assertEquals("00:59:59", Fmt.clock(3_599_999L))
        assertEquals("01:00:00", Fmt.clock(3_600_000L))
        assertEquals("100:00:00", Fmt.clock(360_000_000L))
    }
}

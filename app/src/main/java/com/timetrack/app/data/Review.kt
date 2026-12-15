package com.timetrack.app.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class DateSpan(val start: LocalDate, val until: LocalDate) {
    val days: Long get() = ChronoUnit.DAYS.between(start, until)
}

data class ReviewWindow(val current: DateSpan, val previous: DateSpan, val compareThroughCurrentTime: Boolean = false)

data class ReviewData(
    val window: ReviewWindow,
    val current: List<TaskSlice>,
    val previous: List<TaskSlice>,
    val records: List<SessionWithTask>,
    val days: List<Pair<LocalDate, Long>>,
    val categories: List<Pair<String, Long>>,
)

fun reviewWindow(mode: StatsMode, date: LocalDate, today: LocalDate, custom: DateSpan?): ReviewWindow {
    if (custom != null) return ReviewWindow(custom, DateSpan(custom.start.minusDays(custom.days), custom.start),
        compareThroughCurrentTime = custom.until == today.plusDays(1))
    val (start, until) = StatsPeriod.bounds(mode, date)
    val (before, beforeUntil) = StatsPeriod.previousBounds(mode, date)
    if (today < start || today >= until) return ReviewWindow(DateSpan(start, until), DateSpan(before, beforeUntil))
    val elapsedDays = ChronoUnit.DAYS.between(start, today) + 1
    return ReviewWindow(DateSpan(start, today.plusDays(1)), DateSpan(before, minOf(beforeUntil, before.plusDays(elapsedDays))),
        compareThroughCurrentTime = before.plusDays(elapsedDays) <= beforeUntil)
}

data class TimelineEntry(val start: Long, val end: Long, val record: SessionWithTask?)

fun timeline(records: List<SessionWithTask>, start: Long, end: Long): List<TimelineEntry> = buildList {
    var coveredUntil = start
    records.sortedBy { it.startTime }.forEach { row ->
        val from = maxOf(start, row.startTime)
        val to = minOf(end, row.endTime ?: end)
        if (to <= from) return@forEach
        if (from > coveredUntil) add(TimelineEntry(coveredUntil, from, null))
        add(TimelineEntry(from, to, row))
        coveredUntil = maxOf(coveredUntil, to)
    }
    if (end > coveredUntil) add(TimelineEntry(coveredUntil, end, null))
}

package com.timetrack.app.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class DateSpan(val start: LocalDate, val until: LocalDate) {
    val days: Long get() = ChronoUnit.DAYS.between(start, until)
}

data class ReviewWindow(val current: DateSpan, val previous: DateSpan, val compareThroughCurrentTime: Boolean = false)

internal fun editableReviewDay(mode: StatsMode, custom: DateSpan?, current: DateSpan): LocalDate? =
    current.start.takeIf { mode == StatsMode.DAY && custom == null && current.days == 1L }

data class ReviewData(
    val window: ReviewWindow,
    val current: List<TaskSlice>,
    val previous: List<TaskSlice>,
    val records: List<SessionWithTask>,
    val days: List<Pair<LocalDate, Long>>,
    val categories: List<Pair<String, Long>>,
    val tagKey: String? = null,
    val allRecords: List<SessionWithTask> = records,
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

data class TimelineEntry(val start: Long, val end: Long, val record: SessionWithTask) {
    val durationMillis: Long get() = end - start
}

fun timeline(records: List<SessionWithTask>, start: Long, end: Long): List<TimelineEntry> =
    records.sortedBy { it.startTime }.mapNotNull { row ->
        val from = maxOf(start, row.startTime)
        val to = minOf(end, row.endAt(end))
        if (to > from) TimelineEntry(from, to, row) else null
    }

internal fun timelineGaps(records: List<SessionWithTask>, start: Long, end: Long): List<SessionSpan> {
    val minute = 60_000L
    var cursor = start
    return buildList {
        fun addGap(until: Long) {
            val from = -Math.floorDiv(-cursor, minute) * minute
            val to = Math.floorDiv(until, minute) * minute
            if (from < to) add(SessionSpan(from, to))
        }
        for (entry in timeline(records, start, end)) {
            addGap(entry.start)
            cursor = maxOf(cursor, entry.end)
        }
        addGap(end)
    }
}

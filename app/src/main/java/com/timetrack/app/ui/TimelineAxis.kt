package com.timetrack.app.ui

import com.timetrack.app.data.TimelineEntry
import com.timetrack.app.data.SessionTimes

internal data class TimelineTick(val time: Long, val showSeconds: Boolean, val running: Boolean)

internal data class TimelineActivity(
    val entry: TimelineEntry,
    val firstTick: Int,
    val lastTick: Int,
    val lane: Int,
    val laneCount: Int = 1,
)

internal data class TimelineAxis(val ticks: List<TimelineTick>, val activities: List<TimelineActivity>)

internal fun timelineAxis(entries: List<TimelineEntry>, dayEnd: Long): TimelineAxis {
    fun minute(time: Long) = Math.floorDiv(time, 60_000L)

    // Keep sub-minute records visible even if both endpoints have the same minute label.
    val preciseMinutes = entries.filter { minute(it.start) == minute(it.end) }.map { minute(it.start) }.toSet()
    fun tickTime(time: Long) = if (minute(time) in preciseMinutes) time else minute(time) * 60_000L

    val times = entries.flatMap { listOf(tickTime(it.start), tickTime(it.end)) }.distinct().sorted()
    val indexByTime = times.withIndex().associate { it.value to it.index }
    val runningEnds = entries.filter {
        it.record.endTime == null && it.end < minOf(dayEnd, it.record.startTime + SessionTimes.MAX_TIMER_MILLIS)
    }.map { tickTime(it.end) }.toSet()
    val ticks = times.map { time ->
        TimelineTick(time, showSeconds = minute(time) in preciseMinutes, running = time == times.last() && time in runningEnds)
    }
    val activities = mutableListOf<TimelineActivity>()
    val laneEnds = mutableListOf<Int>()
    var groupStart = 0

    fun finishGroup() {
        for (i in groupStart until activities.size) {
            activities[i] = activities[i].copy(laneCount = laneEnds.size)
        }
        laneEnds.clear()
        groupStart = activities.size
    }

    // Imported records may overlap. Only the overlapping group needs multiple lanes.
    entries.sortedBy(TimelineEntry::start).forEach { entry ->
        val first = indexByTime.getValue(tickTime(entry.start))
        val last = indexByTime.getValue(tickTime(entry.end))
        if (laneEnds.all { it <= first }) finishGroup()
        val lane = laneEnds.indexOfFirst { it <= first }
        if (lane == -1) {
            activities.add(TimelineActivity(entry, first, last, laneEnds.size))
            laneEnds.add(last)
        } else {
            activities.add(TimelineActivity(entry, first, last, lane))
            laneEnds[lane] = last
        }
    }
    finishGroup()
    return TimelineAxis(ticks, activities)
}

package com.timetrack.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.ReviewData
import com.timetrack.app.data.SessionSpan
import com.timetrack.app.data.SessionWithTask
import com.timetrack.app.data.endAt
import com.timetrack.app.data.timeline
import com.timetrack.app.data.timelineGaps
import com.timetrack.app.util.Fmt
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun DayTimeline(vm: AppViewModel, review: ReviewData, day: LocalDate, editable: Boolean) {
    val now by vm.now.collectAsStateWithLifecycle()
    val start = vm.dayStart(day)
    val until = vm.dayStart(day.plusDays(1))
    val end = minOf(until, now)
    val axisEnd = if (review.records.any { (it.endTime ?: Long.MAX_VALUE) > end }) end else until
    val axis = remember(review.records, start, axisEnd, until) {
        timelineAxis(timeline(review.records, start, axisEnd), until)
    }
    var editing by remember(day, editable) { mutableStateOf<SessionWithTask?>(null) }
    var manual by remember(day, editable) { mutableStateOf<SessionSpan?>(null) }
    var choosingGap by remember(day, editable) { mutableStateOf(false) }
    val gaps = remember(review.allRecords, start, end) { timelineGaps(review.allRecords, start, end) }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("时间轴", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (editable) {
            TextButton(enabled = gaps.isNotEmpty(), onClick = {
                if (gaps.size == 1) manual = gaps.single() else choosingGap = true
            }) { Text("＋ 补记") }
        }
    }
    if (axis.activities.isEmpty()) {
        Text(if (review.tagKey == null) "当天还没有计时记录" else "当天没有匹配该标签的计时记录",
            Modifier.padding(vertical = 6.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        CompactTimeline(axis, until, onEdit = if (editable) { record -> editing = record } else null)
    }
    if (choosingGap) {
        GapPicker(gaps, until, onChoose = { manual = it; choosingGap = false },
            onDismiss = { choosingGap = false })
    }
    manual?.let { (from, through) -> RecordEditor(vm, from, through) { manual = null } }
    editing?.let { record ->
        val last = remember(record.id) { record.endAt(now) }
        RecordEditor(
            vm, record.startTime, last, record = record,
            onDelete = { vm.deleteSession(record.id); editing = null },
        ) { editing = null }
    }
}

@Composable
internal fun GapPicker(gaps: List<SessionSpan>, dayEnd: Long, onChoose: (SessionSpan) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择时间轴空档") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                gaps.asReversed().forEach { gap ->
                    val end = if (gap.endTime == dayEnd) "24:00" else Fmt.timeOfDay(gap.endTime)
                    TextButton(onClick = { onChoose(gap) }) { Text("${Fmt.timeOfDay(gap.startTime)} – $end") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private val timeWithSeconds = DateTimeFormatter.ofPattern("HH:mm:ss")

@Composable
private fun CompactTimeline(axis: TimelineAxis, dayEnd: Long, onEdit: ((SessionWithTask) -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val railColor = colors.outlineVariant
    val eventStyle = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp)
    val labels = axis.ticks.map { tick ->
        when {
            tick.running -> "计时中"
            tick.time == dayEnd -> "24:00"
            tick.showSeconds -> timeWithSeconds.format(Instant.ofEpochMilli(tick.time).atZone(ZoneId.systemDefault()))
            else -> Fmt.timeOfDay(tick.time)
        }
    }
    val lanes = axis.activities.maxOf { it.laneCount }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val minimumWidth = (96.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f)) + 88.dp * lanes
        val width = maxOf(maxWidth, minimumWidth)
        val scroll = if (width > maxWidth) Modifier.horizontalScroll(rememberScrollState()) else Modifier
        Layout(
            modifier = scroll.width(width),
            content = {
                Box(Modifier.background(railColor))
                axis.ticks.forEachIndexed { index, tick ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(labels[index], color = if (tick.running) colors.primary else colors.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        val marker = if (tick.running) colors.primary else colors.outline
                        Box(Modifier.size(8.dp).background(colors.background, CircleShape).border(1.5.dp, marker, CircleShape))
                    }
                }
                axis.activities.forEach { activity ->
                    val record = activity.entry.record
                    val tint = Color(record.taskColorArgb)
                    val duration = Fmt.duration(activity.entry.durationMillis)
                    val editAction = if (onEdit == null) Modifier else {
                        val description = "${labels[activity.firstTick]} 至 ${labels[activity.lastTick]}"
                        Modifier.clickable(role = Role.Button, onClickLabel = "$description，编辑记录") { onEdit(record) }
                    }
                    Row(
                        Modifier.clip(RoundedCornerShape(12.dp))
                            .background(lerp(colors.surface, tint, .075f))
                            .then(editAction)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.size(width = 3.dp, height = 18.dp).background(tint, CircleShape))
                        val durationStyle = MaterialTheme.typography.labelMedium.copy(lineHeight = 16.sp)
                        BoxWithConstraints(Modifier.weight(1f)) {
                            if (maxWidth < 132.dp * LocalDensity.current.fontScale) {
                                Column {
                                    Text(record.taskName, style = eventStyle, fontWeight = FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(duration, color = colors.onSurfaceVariant, style = durationStyle, maxLines = 1)
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(record.taskName, Modifier.weight(1f), style = eventStyle, fontWeight = FontWeight.Medium,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(duration, color = colors.onSurfaceVariant, style = durationStyle, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            },
        ) { measurables, constraints ->
            val contentWidth = constraints.maxWidth
            val tickCount = axis.ticks.size
            val tickLabels = measurables.subList(1, 1 + tickCount)
                .map { it.measure(Constraints(maxWidth = contentWidth / 2)) }
            val labelWidth = tickLabels.maxOf { it.width }
            val labelHeight = tickLabels.maxOf { it.height }
            val activityLeft = labelWidth + 9.dp.roundToPx()
            val activityWidth = contentWidth - activityLeft
            val inset = 5.dp.roundToPx()
            val laneGap = 5.dp.roundToPx()
            val minCardHeight = maxOf(48.dp.roundToPx(), 2 * 20.sp.roundToPx() + 10.dp.roundToPx())
            val slots = IntArray(tickCount - 1) { maxOf(24.dp.roundToPx(), labelHeight + 4.dp.roundToPx()) }

            for (activity in axis.activities) {
                var span = 0
                for (i in activity.firstTick until activity.lastTick) span += slots[i]
                slots[activity.lastTick - 1] += (minCardHeight + 2 * inset - span).coerceAtLeast(0)
            }
            val tickY = IntArray(tickCount)
            tickY[0] = (labelHeight + 1) / 2
            slots.forEachIndexed { index, height -> tickY[index + 1] = tickY[index] + height }

            val spine = measurables.first().measure(Constraints.fixed(2.dp.roundToPx(), tickY.last() - tickY.first()))
            val cards = axis.activities.mapIndexed { index, card ->
                val laneWidth = (activityWidth - laneGap * (card.laneCount - 1)) / card.laneCount
                val cardHeight = tickY[card.lastTick] - tickY[card.firstTick] - 2 * inset
                measurables[tickCount + 1 + index].measure(Constraints.fixed(laneWidth, cardHeight))
            }
            layout(contentWidth, tickY.last() + (labelHeight + 1) / 2) {
                spine.placeRelative(labelWidth - 4.dp.roundToPx() - spine.width / 2, tickY.first())
                tickLabels.forEachIndexed { index, label ->
                    label.placeRelative(labelWidth - label.width, tickY[index] - label.height / 2)
                }
                cards.forEachIndexed { index, card ->
                    val activity = axis.activities[index]
                    card.placeRelative(activityLeft + activity.lane * (card.width + laneGap), tickY[activity.firstTick] + inset)
                }
            }
        }
    }
}

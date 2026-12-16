package com.timetrack.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.ReviewData
import com.timetrack.app.data.StatsCalculator
import com.timetrack.app.data.StatsMode
import com.timetrack.app.data.TimelineEntry
import com.timetrack.app.data.timeline
import com.timetrack.app.util.Fmt
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun StatsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val mode by vm.statsMode.collectAsStateWithLifecycle()
    val window by vm.reviewDates.collectAsStateWithLifecycle()
    val data by vm.review.collectAsStateWithLifecycle()
    val selection by vm.customRange.collectAsStateWithLifecycle()
    val today by vm.calendarDay.collectAsStateWithLifecycle(initialValue = vm.today())
    val review = data?.takeIf { it.window == window }
    val custom = selection != null
    val day = window.current.start
    var picker by rememberSaveable { mutableStateOf(false) }
    var grouping by rememberSaveable { mutableStateOf(false) }
    val showTimeline = window.current.days == 1L && (mode == StatsMode.DAY || custom)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageHeader("回顾", onBack) {
            if (custom || !vm.isAtCurrentPeriod()) TextButton(onClick = vm::goToToday) { Text("回到今天") }
        }
        PeriodSegments(StatsMode.entries, mode.takeUnless { custom }, label = StatsMode::label, onSelect = vm::setStatsMode)
        val through = window.current.until.minusDays(1)
        val label = when {
            custom -> "$day 至 $through"
            mode == StatsMode.WEEK -> Fmt.weekRange(day)
            mode == StatsMode.MONTH -> Fmt.monthTitle(YearMonth.from(day))
            mode == StatsMode.YEAR -> "${day.year}年"
            else -> Fmt.dayLabel(day, today)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = !custom, onClick = { vm.shiftPeriod(-1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "上一期")
            }
            TextButton(onClick = { picker = true }, modifier = Modifier.weight(1f)) {
                AnimatedContent(label, label = "回顾日期") {
                    Text(it, textAlign = TextAlign.Center, modifier = Modifier.semantics {
                        contentDescription = "$it，选择统计日期"
                    })
                }
            }
            IconButton(enabled = !custom && !vm.isAtCurrentPeriod(), onClick = { vm.shiftPeriod(1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "下一期")
            }
        }
        if (review == null) {
            DetailCard { Text("正在读取记录…") }
        } else {
            val total = review.current.sumOf { it.millis }
            val previous = review.previous.sumOf { it.millis }
            val delta = total - previous
            DetailCard(tinted = true) {
                Text("累计计时", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Fmt.duration(total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text("上期 ${Fmt.duration(previous)} · ${if (delta >= 0L) "+" else "−"}${Fmt.duration(abs(delta))}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DistributionCard(review, total, grouping, onToggleGrouping = { grouping = !grouping },
                onViewTask = if (showTimeline && !grouping) { id ->
                    review.current.firstOrNull { it.taskId.toString() == id }?.let { vm.openTaskSessions(it, day) }
                } else null)
            if (showTimeline) DayTimeline(vm, review, day)
            else ActivityTrend(review, if (custom) null else mode)
        }
    }
    if (picker) ReviewDatePicker(
        day = day, through = window.current.until.minusDays(1), today = today,
        onDay = { vm.setStatsMode(StatsMode.DAY); vm.chooseDate(it); picker = false },
        onRange = { from, through -> vm.chooseRange(from, through); picker = false },
        onDismiss = { picker = false },
    )
}

private val categoryColors = listOf(
    Color(0xFF5B83E7), Color(0xFFA38ADF), Color(0xFF459F91),
    Color(0xFFD59B61), Color(0xFF657DAF), Color(0xFFBF739C),
)

@Composable
private fun DistributionCard(
    review: ReviewData,
    total: Long,
    grouping: Boolean,
    onToggleGrouping: () -> Unit,
    onViewTask: ((String) -> Unit)?,
) {
    val taskRows = remember(review.current, review.previous) { StatsCalculator.compare(review.current, review.previous) }
    val slices = if (grouping) {
        review.categories.mapIndexed { index, (name, millis) ->
            DonutSlice(name, name, millis, categoryColors[index % categoryColors.size])
        }
    } else {
        review.current.map { DonutSlice(it.taskId.toString(), it.name, it.millis, Color(it.colorArgb)) }
    }
    val comparison = remember(taskRows) { taskRows.associateBy { it.taskId.toString() } }
    val period = review.window.current
    var selectedId by rememberSaveable(period.start.toString(), period.until.toString(), grouping) { mutableStateOf<String?>(null) }
    val selected = slices.firstOrNull { it.id == selectedId }

    DetailCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("时长分布", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onToggleGrouping) { Text(if (grouping) "按任务" else "按分类") }
        }
        val largest = slices.firstOrNull()
        if (largest == null) {
            Text("这段时间没有计时记录", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val center = selected ?: largest
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val sideBySide = maxWidth.value / LocalDensity.current.fontScale >= 296f && slices.size <= 5
                val chart: @Composable (Modifier) -> Unit = { modifier ->
                    Box(modifier.widthIn(max = 172.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                        DonutChart(slices, Modifier.fillMaxSize(), selectedId = selected?.id) { slice -> selectedId = slice.id }
                        Column(Modifier.fillMaxWidth(.58f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(percentage(center.millis, total), style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(center.name, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        }
                    }
                }
                val legend: @Composable (Modifier) -> Unit = { modifier ->
                    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        slices.forEach { slice ->
                            val previous = comparison[slice.id]?.previousMillis?.takeIf { !grouping && onViewTask == null }
                            LegendRow(slice, total, slice.id == selected?.id, previous) { selectedId = slice.id }
                        }
                    }
                }
                if (sideBySide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        chart(Modifier.weight(.82f, fill = false))
                        legend(Modifier.weight(1.18f))
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        chart(Modifier)
                        legend(Modifier.fillMaxWidth())
                    }
                }
            }
            if (onViewTask != null) {
                TextButton(onClick = { onViewTask(center.id) }, modifier = Modifier.align(Alignment.End)) { Text("查看记录") }
            }
        }
        if (!grouping && onViewTask == null) {
            val previousOnly = taskRows.filter { it.currentMillis == 0L && it.previousMillis > 0L }
            if (previousOnly.isNotEmpty()) {
                Text("仅上期有记录", style = MaterialTheme.typography.labelMedium)
                previousOnly.forEach {
                    Text("${it.name} · ${Fmt.duration(it.previousMillis)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun LegendRow(slice: DonutSlice, total: Long, selected: Boolean, previous: Long?, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(11.dp))
            .background(if (selected) colors.secondaryContainer else Color.Transparent)
            .selectable(selected = selected, role = Role.Button, onClick = onSelect)
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(Modifier.size(8.dp).background(slice.color, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(slice.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${Fmt.duration(slice.millis)} · ${percentage(slice.millis, total)}",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (previous != null && previous > 0) Text("上期 ${Fmt.duration(previous)}",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

private fun percentage(value: Long, total: Long): String =
    if (total <= 0L) "0%" else "${(value * 100.0 / total).roundToInt()}%"

@Composable
private fun DayTimeline(vm: AppViewModel, review: ReviewData, day: LocalDate) {
    val now by vm.now.collectAsStateWithLifecycle()
    val start = vm.dayStart(day)
    val until = vm.dayStart(day.plusDays(1))
    val end = minOf(until, now)
    val entries = remember(review.records, start, end / 60_000L) { timeline(review.records, start, end) }
    var editing by remember { mutableStateOf<TimelineEntry?>(null) }
    var manualStart by remember { mutableStateOf<Long?>(null) }
    var manualEnd by remember { mutableStateOf(0L) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("时间轴", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton(enabled = end - start >= 60_000L, onClick = {
            manualEnd = minOf(System.currentTimeMillis(), until - 60_000L)
            manualStart = maxOf(start, manualEnd - 30 * 60_000L)
        }) { Text("＋ 补记") }
    }
    if (review.records.isEmpty()) {
        DetailCard { Text("当天还没有计时记录", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    } else {
        entries.forEach { entry ->
            val record = entry.record
            val canFill = record != null || entry.end - entry.start >= 120_000L
            Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .clickable(enabled = canFill, onClick = { editing = entry }),
                color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(Fmt.timeOfDay(entry.start), style = MaterialTheme.typography.labelMedium)
                    Box(Modifier.size(7.dp).background(
                        record?.let { Color(it.taskColorArgb) } ?: MaterialTheme.colorScheme.outline, CircleShape))
                    Column(Modifier.weight(1f)) {
                        Text(record?.taskName ?: "未记录", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            if (record != null && record.endTime == null) "进行中"
                            else "至 ${Fmt.timeOfDay(entry.end)} · ${Fmt.duration(entry.end - entry.start)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (canFill) Text(if (record != null) "编辑" else "补记", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    manualStart?.let { from -> RecordEditor(vm, from, manualEnd) { manualStart = null } }
    editing?.let { entry ->
        val record = entry.record
        val first = record?.startTime ?: ((entry.start + 59_999L) / 60_000L) * 60_000L
        val last = remember(entry) {
            record?.endTime ?: if (record != null) System.currentTimeMillis() else (entry.end / 60_000L) * 60_000L
        }
        RecordEditor(vm, first, last, record = record) { editing = null }
    }
}

@Composable
private fun ReviewDatePicker(
    day: LocalDate,
    through: LocalDate,
    today: LocalDate,
    onDay: (LocalDate) -> Unit,
    onRange: (LocalDate, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var from by remember { mutableStateOf(day) }
    var until by remember { mutableStateOf(through) }
    val valid = until >= from && until <= today
    AlertDialog(onDismissRequest = onDismiss, title = { Text("选择回顾日期") },
        text = {
            Column {
                PickDate("开始", from) { from = it }
                PickDate("结束", until) { until = it }
                TextButton(enabled = from <= today, onClick = { onDay(from) }) { Text("查看开始日") }
                if (!valid) Text("结束日期须晚于或等于开始日期，且不能在未来。", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onRange(from, until) }) { Text("查看范围") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun ActivityTrend(review: ReviewData, mode: StatsMode?) {
    val color = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val high = review.days.maxByOrNull { it.second }
    val maximum = (high?.second ?: 0L).coerceAtLeast(1L)
    val year = mode == StatsMode.YEAR
    val week = mode == StatsMode.WEEK
    val days = review.days
    val populated = days.count { it.second > 0L }
    DetailCard {
        Text(when { year -> "年度热力图"; week -> "每日计时"; else -> "时长趋势" },
            style = MaterialTheme.typography.titleMedium)
        if (year) {
            TrendLabels(listOf("1月", "4月", "7月", "10月", "12月"))
        }
        Canvas(Modifier.fillMaxWidth().height(if (year) 56.dp else 78.dp)
            .semantics { contentDescription = "计时趋势，${if (year) "颜色深浅" else "柱形高度"}表示时长" }) {
            if (year) {
                val start = review.window.current.start
                val offset = start.dayOfWeek.value - 1
                val weeks = (start.lengthOfYear() + offset + 6) / 7
                val dx = size.width / weeks
                val dy = size.height / 7
                for (index in 0 until start.lengthOfYear()) {
                    val cell = index + offset
                    val millis = days.getOrNull(index)?.second ?: 0L
                    val fill = if (millis > 0) color.copy(alpha = .28f + .72f * (millis.toFloat() / maximum)) else empty
                    drawRoundRect(fill, Offset((cell / 7) * dx, (cell % 7) * dy), Size(dx * .83f, dy * .83f),
                        CornerRadius(dx * .18f))
                }
            } else {
                val step = size.width / (if (week) 7 else days.size.coerceAtLeast(1))
                val width = minOf(step * .7f, 26.dp.toPx())
                val radius = minOf(4.dp.toPx(), width / 2)
                val count = if (week) 7 else days.size
                for (index in 0 until count) {
                    val millis = days.getOrNull(index)?.second ?: 0L
                    val height = (size.height * millis / maximum).coerceAtLeast(2.dp.toPx())
                    drawRoundRect(if (millis > 0) color else empty,
                        Offset((index + .5f) * step - width / 2f, size.height - height),
                        Size(width, height), CornerRadius(radius))
                }
            }
        }
        if (week) {
            Row(Modifier.fillMaxWidth()) {
                Fmt.WEEKDAY_HEADS.forEach { label ->
                    Text(label, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else if (!year && days.isNotEmpty()) {
            TrendLabels(listOf(days.first().first, days[days.size / 2].first, days.last().first).distinct().map(Fmt::monthDay))
        }
        val summary = when {
            year -> "$populated 天有计时记录"
            high == null || high.second <= 0 -> "暂无记录"
            review.window.current.days > 366 -> "记录最多的一段 · ${Fmt.monthDay(high.first)} · ${Fmt.duration(high.second)}"
            else -> "记录最多的一天 · ${Fmt.monthDay(high.first)} · ${Fmt.duration(high.second)}"
        }
        Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TrendLabels(labels: List<String>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        labels.forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

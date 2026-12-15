package com.timetrack.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.ReviewData
import com.timetrack.app.data.StatsCalculator
import com.timetrack.app.data.StatsMode
import com.timetrack.app.data.TaskSlice
import com.timetrack.app.data.timeline
import com.timetrack.app.data.TimelineEntry
import com.timetrack.app.util.Fmt
import java.util.Locale

@Composable
fun StatsScreen(vm: AppViewModel) {
    val mode by vm.statsMode.collectAsStateWithLifecycle()
    val data by vm.review.collectAsStateWithLifecycle()
    var picker by remember { mutableStateOf(false) }
    val selection by vm.customRange.collectAsStateWithLifecycle()
    val custom = selection != null
    var grouping by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<TaskSlice?>(null) }
    var editing by remember { mutableStateOf<TimelineEntry?>(null) }
    val review = data
    val day = review?.window?.current?.start ?: vm.currentDate()
    val isDay = review?.window?.current?.days == 1L && mode == StatsMode.DAY
    val total = review?.current?.sumOf { it.millis } ?: 0
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("回顾", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            TextButton(onClick = vm::goToToday) { Text("回到今天") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatsMode.entries.forEach {
                FilterChip(!custom && mode == it, { vm.setStatsMode(it) }, { Text(it.label) })
            }
            TextButton(onClick = { picker = true }) { Text("选日期") }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = !custom, onClick = { vm.shiftPeriod(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "上一期") }
            val label = if (review != null && (custom || !isDay)) {
                "${day} 至 ${review.window.current.until.minusDays(1)}"
            } else Fmt.dayLabel(day, vm.today())
            AnimatedContent(label, Modifier.weight(1f), label = "回顾日期") {
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(enabled = !custom && !vm.isAtCurrentPeriod(), onClick = { vm.shiftPeriod(1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "下一期")
            }
        }
        if (review == null) {
            Text("正在读取记录…")
        } else {
            Column {
                Text("已记录", style = MaterialTheme.typography.labelMedium)
                Text(Fmt.duration(total), style = MaterialTheme.typography.headlineMedium)
                val before = review.previous.sumOf { it.millis }
                val delta = total - before
                Text("上一期 ${Fmt.duration(before)} · ${if (delta >= 0) "+" else "−"}${Fmt.duration(kotlin.math.abs(delta))}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!isDay) ActivityTrend(review, mode == StatsMode.YEAR && !custom)
            if (review.current.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("时间分布", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { grouping = !grouping }) { Text(if (grouping) "按任务" else "按分类") }
                }
                if (grouping) {
                    review.categories.forEach { (name, millis) -> DistributionRow(name, millis, total, null) }
                } else {
                    DonutChart(review.current, Modifier.fillMaxWidth().height(172.dp), onSliceClick = { selected = it })
                    val rows = StatsCalculator.compare(review.current, review.previous)
                    rows.forEach { row ->
                        DistributionRow(row.name, row.currentMillis, total, Color(row.colorArgb),
                            caption = if (isDay) null else "上期 ${Fmt.duration(row.previousMillis)}",
                            onClick = if (isDay && row.currentMillis > 0) {
                                { vm.openTaskSessions(TaskSlice(row.taskId, row.name, row.colorArgb, row.currentMillis)) }
                            } else null,
                        )
                    }
                }
            } else Text("这个日期范围还没有计时记录。", style = MaterialTheme.typography.bodyMedium)
            if (isDay) {
                val stamp by vm.now.collectAsStateWithLifecycle()
                val start = vm.dayStart(day)
                val end = minOf(stamp, vm.dayStart(day.plusDays(1)))
                val entries = remember(review.records, start, end / 60_000L) { timeline(review.records, start, end) }
                Text("时间轴", style = MaterialTheme.typography.titleMedium)
                entries.forEach { entry ->
                    val record = entry.record
                    val canFill = record != null || entry.end - entry.start >= 120_000L
                    Row(Modifier.fillMaxWidth().clickable(enabled = canFill) { editing = entry }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(Fmt.timeOfDay(entry.start), style = MaterialTheme.typography.labelMedium)
                        Box(Modifier.size(8.dp).background(
                            record?.let { Color(it.taskColorArgb) } ?: MaterialTheme.colorScheme.outline, CircleShape))
                        Column(Modifier.weight(1f)) {
                            Text(record?.taskName ?: "未记录")
                            Text("${Fmt.timeOfDay(entry.start)} – ${Fmt.timeOfDay(entry.end)} · ${Fmt.duration(entry.end - entry.start)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(if (record != null) "编辑" else if (canFill) "补记" else "", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
    selected?.let { slice ->
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(slice.name) },
            text = { Text("${Fmt.duration(slice.millis)} · ${percentage(slice.millis, total)}") },
            confirmButton = {
                TextButton(onClick = {
                    if (isDay) vm.openTaskSessions(slice)
                    selected = null
                }) { Text(if (isDay) "查看记录" else "关闭") }
            })
    }
    editing?.let { entry ->
        val record = entry.record
        val first = record?.startTime ?: ((entry.start + 59_999L) / 60_000L) * 60_000L
        val last = record?.endTime ?: if (record != null) System.currentTimeMillis() else (entry.end / 60_000L) * 60_000L
        val stableLast = remember(entry) { last }
        RecordEditor(vm, first, stableLast, record = record) { editing = null }
    }
    if (picker) {
        var from by remember { mutableStateOf(day) }
        var through by remember { mutableStateOf(review?.window?.current?.until?.minusDays(1) ?: day) }
        val valid = through >= from && through <= vm.today()
        AlertDialog(onDismissRequest = { picker = false }, title = { Text("选择回顾日期") },
            text = {
                Column {
                    PickDate("开始", from) { from = it }
                    PickDate("结束", through) { through = it }
                    TextButton(enabled = from <= vm.today(), onClick = {
                        vm.setStatsMode(StatsMode.DAY); vm.chooseDate(from); picker = false
                    }) { Text("查看开始日") }
                    if (!valid) Text("结束日期须晚于或等于开始日期，且不能在未来。", color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    vm.chooseRange(from, through)
                    picker = false
                }) { Text("查看范围") }
            }, dismissButton = { TextButton(onClick = { picker = false }) { Text("取消") } })
    }
}

@Composable
private fun DistributionRow(name: String, millis: Long, total: Long, tint: Color?, caption: String? = null, onClick: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(name, Modifier.weight(1f))
            Text("${Fmt.duration(millis)} · ${percentage(millis, total)}", style = MaterialTheme.typography.bodySmall)
        }
        caption?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        LinearProgressIndicator(progress = { if (total > 0) (millis.toFloat() / total).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.fillMaxWidth(), color = tint ?: MaterialTheme.colorScheme.primary)
    }
}

private fun percentage(value: Long, total: Long): String =
    if (total == 0L) "0%" else String.format(Locale.ROOT, "%.0f%%", value * 100.0 / total)

@Composable
private fun ActivityTrend(review: ReviewData, year: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    val empty = MaterialTheme.colorScheme.surfaceVariant
    val high = review.days.maxByOrNull { it.second }
    val max = (high?.second ?: 0).coerceAtLeast(1)
    val grouped = review.window.current.days > 366
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(when { year -> "年度热力图"; grouped -> "分段记录趋势"; else -> "每日记录趋势" },
            style = MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(if (year) 56.dp else 74.dp)
            .semantics { contentDescription = "每日记录，颜色或高度表示时长" }) {
            if (year) {
                val offset = review.window.current.start.dayOfWeek.value - 1
                val dx = size.width / 54
                val dy = size.height / 7
                for (cell in 0 until 378) {
                    val millis = review.days.getOrNull(cell - offset)?.second ?: 0
                    val fill = if (millis > 0L) color.copy(alpha = .25f + .75f * (millis.toFloat() / max)) else empty
                    drawRect(fill, Offset((cell / 7) * dx, (cell % 7) * dy), Size(dx * .82f, dy * .82f))
                }
            } else {
                val step = size.width / review.days.size.coerceAtLeast(1)
                review.days.forEachIndexed { index, (_, millis) ->
                    val height = (size.height * millis / max).coerceAtLeast(2f)
                    drawRect(if (millis > 0) color else empty, Offset(index * step, size.height - height), Size(step * .78f, height))
                }
            }
        }
        Text(if (high != null && high.second > 0) "${if (grouped) "记录最多的一段" else "记录最多的一天"} · ${Fmt.monthDay(high.first)} · ${Fmt.duration(high.second)}"
            else "暂无记录", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

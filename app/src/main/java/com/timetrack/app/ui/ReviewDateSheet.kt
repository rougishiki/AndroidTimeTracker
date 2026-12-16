package com.timetrack.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.DateSpan
import com.timetrack.app.data.StatsMode
import com.timetrack.app.data.StatsPeriod
import com.timetrack.app.data.TodoPeriod
import com.timetrack.app.util.Fmt
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn

private enum class PickerLevel(val title: String) { DAYS("选择日期"), MONTHS("选择月份"), YEARS("选择年份") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReviewDateSheet(
    vm: AppViewModel,
    mode: StatsMode,
    anchor: LocalDate,
    today: LocalDate,
    todos: Boolean,
    onPick: (LocalDate) -> Unit,
    onRange: () -> Unit,
    onClose: () -> Unit,
) {
    var cursorKey by rememberSaveable { mutableStateOf(anchor.toString()) }
    val cursor = LocalDate.parse(cursorKey)
    fun browse(date: LocalDate) { cursorKey = date.toString() }

    var level by rememberSaveable {
        mutableStateOf(when (mode) {
            StatsMode.DAY, StatsMode.WEEK -> PickerLevel.DAYS
            StatsMode.MONTH -> PickerLevel.MONTHS
            StatsMode.YEAR -> PickerLevel.YEARS
        })
    }
    val week = mode == StatsMode.WEEK
    val month = YearMonth.from(cursor)
    val weeks = TodoPeriod.monthRows(month).takeWhile { it.first() <= month.atEndOfMonth() }
    val lastYear = today.year - 9 * ((today.year - cursor.year) / 9)
    val yearList = (lastYear - 8)..lastYear
    val span = when (level) {
        PickerLevel.DAYS -> DateSpan(weeks.first().first(), weeks.last().last().plusDays(1))
        PickerLevel.MONTHS -> DateSpan(cursor.withDayOfYear(1), cursor.withDayOfYear(1).plusYears(1))
        PickerLevel.YEARS -> DateSpan(LocalDate.of(yearList.first, 1, 1), LocalDate.of(lastYear + 1, 1, 1))
    }
    val marks = key(span, todos, mode) {
        val source = remember(span, todos, mode) { vm.reviewMarks(span, todos, mode != StatsMode.DAY).flowOn(Dispatchers.Default) }
        val days by source.collectAsStateWithLifecycle(initialValue = emptySet())
        days
    }
    val selectedWeek = TodoPeriod.weekStart(anchor)
    val nextAllowed = when (level) {
        PickerLevel.DAYS -> month < YearMonth.from(today)
        PickerLevel.MONTHS -> cursor.year < today.year
        PickerLevel.YEARS -> lastYear < today.year
    }
    fun step(delta: Long) {
        browse(when (level) {
            PickerLevel.DAYS -> month.plusMonths(delta).atDay(1)
            PickerLevel.MONTHS -> cursor.withDayOfYear(1).plusYears(delta)
            PickerLevel.YEARS -> cursor.withDayOfYear(1).plusYears(delta * 9L)
        })
    }
    val title = if (week && level == PickerLevel.DAYS) "选择一周" else level.title
    TimerSheet(title, "关闭日期选择", onClose) {
        val colors = MaterialTheme.colorScheme
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { step(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "上一组日期") }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (level == PickerLevel.YEARS) {
                    Text("${yearList.first}–${yearList.last} 年", style = MaterialTheme.typography.titleMedium)
                } else {
                    TextButton(onClick = {
                        level = if (level == PickerLevel.DAYS) PickerLevel.MONTHS else PickerLevel.YEARS
                    }, modifier = Modifier.background(colors.surfaceVariant, RoundedCornerShape(14.dp))) {
                        Text(if (level == PickerLevel.DAYS) Fmt.monthTitle(month) else "${cursor.year}年")
                        Icon(Icons.Filled.KeyboardArrowDown, "向上选择", Modifier.size(16.dp))
                    }
                }
            }
            IconButton(enabled = nextAllowed, onClick = { step(1) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "下一组日期")
            }
        }

        if (level == PickerLevel.DAYS) {
            Row(Modifier.fillMaxWidth()) {
                Fmt.WEEKDAY_HEADS.forEach { label ->
                    Text(label, Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                weeks.forEach { days ->
                    val selected = selectedWeek == days.first()
                    val weekModifier = if (week) Modifier.clip(RoundedCornerShape(13.dp))
                        .background(if (selected) colors.secondaryContainer else Color.Transparent)
                        .selectable(selected, enabled = days.first() <= today, role = Role.Button,
                            onClick = { onPick(days.first()) })
                        .semantics { contentDescription = Fmt.weekRange(days.first()) } else Modifier
                    Row(Modifier.fillMaxWidth().then(weekModifier)) {
                        days.forEach { day ->
                            val chosen = if (week) selected else day == anchor
                            val cell = if (week) Modifier else Modifier.clip(RoundedCornerShape(12.dp))
                                .background(if (chosen) colors.primary else Color.Transparent)
                                .selectable(chosen, enabled = day <= today, role = Role.Button, onClick = { onPick(day) })
                                .semantics {
                                    contentDescription = "${day.year}年${Fmt.monthDay(day)}" +
                                        (if (day in marks) "，有记录" else "")
                                }
                            val ink = when {
                                chosen && !week -> colors.onPrimary
                                chosen || day == today -> colors.primary
                                day > today -> colors.onSurfaceVariant.copy(alpha = .5f)
                                YearMonth.from(day) != month -> colors.onSurfaceVariant
                                else -> colors.onSurface
                            }
                            DateChoice(day.dayOfMonth.toString(), day in marks, ink, Modifier.weight(1f).then(cell))
                        }
                    }
                }
            }
        } else {
            val tiles = if (level == PickerLevel.MONTHS) (1..12).map { LocalDate.of(cursor.year, it, 1) }
                else yearList.map { LocalDate.of(it, 1, 1) }
            val isYear = level == PickerLevel.YEARS
            val hit = if (isYear) marks.map { it.year }.toSet() else marks.map { it.monthValue }.toSet()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tiles.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { value ->
                            val selected = if (isYear) value.year == anchor.year else YearMonth.from(value) == YearMonth.from(anchor)
                            val marked = (if (isYear) value.year else value.monthValue) in hit
                            val label = if (isYear) "${value.year}年" else "${value.monthValue}月"
                            DateChoice(label, marked,
                                if (selected) colors.onPrimary else if (value > today) colors.onSurfaceVariant.copy(alpha = .5f) else colors.onSurface,
                                Modifier.weight(1f).heightIn(min = 53.dp).clip(RoundedCornerShape(13.dp))
                                    .background(if (selected) colors.primary else colors.surfaceVariant)
                                    .selectable(selected, enabled = value <= today, role = Role.Button, onClick = {
                                        when {
                                            isYear && mode == StatsMode.YEAR -> onPick(value)
                                            isYear -> {
                                                browse(value.withMonth(cursor.monthValue).coerceAtMost(today))
                                                level = PickerLevel.MONTHS
                                            }
                                            mode == StatsMode.MONTH -> onPick(value)
                                            else -> { browse(value); level = PickerLevel.DAYS }
                                        }
                                    }).semantics { if (marked) contentDescription = "$label，有记录" },
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(5.dp).background(colors.primary, CircleShape))
            Text(if (todos) "有待办记录" else "有计时记录", Modifier.padding(start = 5.dp).weight(1f),
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            TextButton(onClick = onRange) { Text("选范围") }
            TextButton(onClick = { onPick(today) }) {
                Text(when (mode) {
                    StatsMode.DAY -> "回到今天"
                    StatsMode.WEEK -> "回到本周"
                    StatsMode.MONTH -> "回到本月"
                    StatsMode.YEAR -> "回到今年"
                })
            }
        }
    }
}

@Composable
private fun DateChoice(label: String, marked: Boolean, color: Color, modifier: Modifier) {
    Box(modifier.heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
        Text(label, color = color, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
        if (marked) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp)
            .size(4.dp).background(color, CircleShape))
    }
}

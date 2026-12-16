package com.timetrack.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.DateSpan
import com.timetrack.app.data.StatsMode
import com.timetrack.app.data.Todo
import com.timetrack.app.data.TodoPeriod
import com.timetrack.app.data.TodoScope
import com.timetrack.app.util.Fmt
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun TodoHistory(
    vm: AppViewModel,
    span: DateSpan,
    mode: StatsMode?,
    onDrill: (StatsMode, LocalDate) -> Unit,
) {
    val includeWeeks = mode != StatsMode.DAY && (mode != null || span.days > 1)
    val rows = key(span, includeWeeks) {
        val source = remember(span, includeWeeks) { vm.todoHistory(span, includeWeeks) }
        val values by source.collectAsStateWithLifecycle(initialValue = null)
        values
    }
    if (rows == null) {
        Text("正在读取待办…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    DetailCard(tinted = true) {
        Text("待办完成", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("${rows.count { it.doneAt != null }} / ${rows.size} 项", style = MaterialTheme.typography.headlineMedium)
    }
    if (rows.isEmpty()) {
        Text("这段时间没有待办记录", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    if (mode == StatsMode.MONTH || mode == StatsMode.YEAR) {
        val byMonth = mode == StatsMode.YEAR
        val groups = rows.groupBy {
            val day = TodoPeriod.parse(it.scope, it.periodKey)
            if (byMonth) day.withDayOfMonth(1) else TodoPeriod.weekStart(day)
        }.toSortedMap()
        Column {
            groups.forEach { (day, items) ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        onDrill(if (byMonth) StatsMode.MONTH else StatsMode.WEEK, day)
                    }.heightIn(min = 52.dp).padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (byMonth) Fmt.monthTitle(YearMonth.from(day)) else Fmt.weekRange(day), Modifier.weight(1f))
                    Text("${items.count { it.doneAt != null }} / ${items.size} 项", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
                HorizontalDivider()
            }
        }
    } else {
        val (weekly, daily) = rows.partition { it.scope == TodoScope.WEEK }
        daily.groupBy(Todo::periodKey).toSortedMap().forEach { (period, items) ->
            val day = TodoPeriod.parseDayKey(period)
            HistoryList(if (span.days == 1L) "当日待办" else "${Fmt.monthDay(day)} · ${Fmt.weekdayShort(day)}", items, vm)
        }
        weekly.groupBy(Todo::periodKey).toSortedMap().forEach { (period, items) ->
            val label = if (mode == StatsMode.WEEK) "本期周待办" else "周待办 · ${Fmt.weekRange(TodoPeriod.parseWeekKey(period))}"
            HistoryList(label, items, vm)
        }
    }
}

@Composable
private fun HistoryList(title: String, items: List<Todo>, vm: AppViewModel) {
    Column {
        Text(title, Modifier.padding(vertical = 7.dp), style = MaterialTheme.typography.titleMedium)
        items.forEach { todo ->
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(todo.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                val completion = todo.doneAt?.let { vm.wallTime(it).day }
                Text(
                    if (completion == null) "未完成" else "${Fmt.monthDay(completion)}完成",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (completion == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

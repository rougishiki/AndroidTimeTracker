package com.timetrack.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.SessionWithTask
import com.timetrack.app.data.Todo
import com.timetrack.app.data.TodoPeriod
import com.timetrack.app.data.TodoScope
import com.timetrack.app.util.Fmt
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

@Composable
fun TodoScreen(vm: TodoViewModel, timer: AppViewModel, active: SessionWithTask?, onBack: () -> Unit) {
    val mode by vm.mode.collectAsStateWithLifecycle()
    val dayKey by vm.dayKey.collectAsStateWithLifecycle()
    val dayTodos by vm.dayTodos.collectAsStateWithLifecycle()
    val weekTodos by vm.weekTodos.collectAsStateWithLifecycle()
    val openDays by vm.openDays.collectAsStateWithLifecycle()
    val openWeeks by vm.openWeeks.collectAsStateWithLifecycle()
    val month by vm.pickerMonth.collectAsStateWithLifecycle()
    val timed by timer.todoTime.collectAsStateWithLifecycle()
    val yesterday by vm.yesterday.collectAsStateWithLifecycle()
    var picker by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    var addWeek by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Todo?>(null) }
    var options by remember { mutableStateOf<Todo?>(null) }
    val daily = dayTodos?.takeIf { it.dayKey == dayKey }
    val weekly = weekTodos?.takeIf { it.weekKey == TodoPeriod.weekKey(TodoPeriod.parseDayKey(dayKey)) }
    val items = if (mode == TodoScope.DAY) daily?.own.orEmpty() else weekly?.items.orEmpty()
    val done = items.filter { it.doneAt != null }
    val pending = items.filter { it.doneAt == null }
    val today = vm.isOnToday()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader("待办", onBack) {
            TextButton(onClick = { add = true }) { Text("＋ 添加") }
        }
        PeriodSegments(
            TodoScope.entries, mode,
            label = { if (it == TodoScope.DAY) "按日" else "按周" },
            onSelect = vm::setMode,
        )
        Row(Modifier.fillMaxWidth().pointerInput(mode, dayKey) {
            var distance = 0f
            detectHorizontalDragGestures(
                onDragStart = { distance = 0f },
                onDragEnd = { if (kotlin.math.abs(distance) > 48.dp.toPx()) vm.shift(if (distance < 0) 1 else -1) },
                onHorizontalDrag = { change, amount -> change.consume(); distance += amount },
            )
        }, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.shift(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "上一期") }
            TextButton(onClick = { picker = true }, modifier = Modifier.weight(1f)) {
                val label = if (mode == TodoScope.DAY) vm.dayLabel(dayKey) else weekly?.let { vm.weekLabel(it.weekKey) } ?: "正在载入"
                AnimatedContent(label, label = "待办日期") { Text(it) }
            }
            IconButton(onClick = { vm.shift(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "下一期") }
        }
        DetailCard(tinted = true) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("已完成 ${done.size} / ${items.size}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (!today) TextButton(onClick = vm::goToToday) { Text("回到今天") }
            }
            LinearProgressIndicator(
                progress = { if (items.isEmpty()) 0f else done.size.toFloat() / items.size },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (pending.isEmpty()) DetailCard {
            Text(if (done.isEmpty()) "这里还没有待办" else "这一期的待办都完成了",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        pending.forEach { todo ->
            key(todo.id) { ChecklistRow(todo, vm, timer, active?.todoId == todo.id, timed[todo.id], { editing = todo }, { options = todo }) }
        }
        if (done.isNotEmpty()) {
            TextButton(onClick = { expanded = !expanded }) { Text("已完成 ${done.size} 项 ${if (expanded) "▴" else "▾"}") }
            if (expanded) done.forEach { todo ->
                key(todo.id) { ChecklistRow(todo, vm, timer, active?.todoId == todo.id, timed[todo.id], { editing = todo }, { options = todo }) }
            }
        }

        if (mode == TodoScope.DAY) {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("本周待办", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { addWeek = true }) { Text("＋ 添加") }
            }
            val week = daily?.weekOpen.orEmpty()
            if (week.isEmpty()) Text("当日没有未完成的周待办", color = MaterialTheme.colorScheme.onSurfaceVariant)
            (week + daily?.weekDoneThatDay.orEmpty()).forEach { todo ->
                key(todo.id) {
                    if (today) ChecklistRow(todo, vm, timer, active?.todoId == todo.id, timed[todo.id], { editing = todo }, { options = todo })
                    else Text(if (todo.doneAt == null) "○  ${todo.title}" else "✓  ${todo.title}", Modifier.padding(vertical = 6.dp))
                }
            }
            val prior = yesterday.filter { it.doneAt == null }
            if (today && prior.isNotEmpty()) {
                HorizontalDivider()
                Text("昨天未完成", style = MaterialTheme.typography.titleMedium)
                prior.forEach { todo ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(todo.title, Modifier.weight(1f))
                        TextButton(onClick = { vm.moveTo(todo, timer.today()) }) { Text("移到今天") }
                    }
                }
            }
        }
    }

    if (picker) {
        if (mode == TodoScope.DAY) DayPickerDialog(month, dayKey, vm.todayKey(), openDays, vm::showMonth,
            { vm.selectDay(it); picker = false }, { picker = false })
        else WeekPickerDialog(month, weekly?.weekKey, openWeeks, vm::showMonth,
            { vm.selectDay(it); picker = false }, { picker = false })
    }
    if (add || addWeek) TextInputDialog(
        if (addWeek || mode == TodoScope.WEEK) "添加周待办" else "添加日待办", "要做什么？", "",
        onConfirm = { if (addWeek) vm.addToWeek(it) else vm.add(it); add = false; addWeek = false },
        onDismiss = { add = false; addWeek = false },
    )
    editing?.let { todo ->
        TextInputDialog("编辑待办", "内容", todo.title,
            onConfirm = { vm.rename(todo, it); editing = null }, onDismiss = { editing = null })
    }
    options?.let { todo ->
        AlertDialog(onDismissRequest = { options = null }, title = { Text(todo.title) },
            text = {
                Column {
                    TextButton(onClick = { vm.moveToNext(todo); options = null }) {
                        Text(if (todo.scope == TodoScope.DAY) "移到下一天" else "移到下一周")
                    }
                    TextButton(onClick = { vm.moveBy(todo, -1); options = null }) { Text("上移") }
                    TextButton(onClick = { vm.moveBy(todo, 1); options = null }) { Text("下移") }
                    TextButton(onClick = { vm.setRepeating(todo, true); options = null }) {
                        Text(if (todo.scope == TodoScope.DAY) "每天重复" else "每周重复")
                    }
                    TextButton(onClick = { vm.setRepeating(todo, false); options = null }) { Text("停止重复") }
                    TextButton(onClick = { vm.delete(todo); options = null }) { Text("删除") }
                }
            }, confirmButton = { TextButton(onClick = { options = null }) { Text("关闭") } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChecklistRow(todo: Todo, vm: TodoViewModel, timer: AppViewModel, active: Boolean, millis: Long?,
    edit: () -> Unit, options: () -> Unit) {
    val tap = rememberFirmTap()
    val step = with(LocalDensity.current) { 56.dp.toPx() }
    val done = todo.doneAt != null
    val swipe = rememberSwipeToDismissBoxState()
    LaunchedEffect(swipe.currentValue) {
        if (swipe.currentValue == SwipeToDismissBoxValue.EndToStart) { tap(); vm.delete(todo); swipe.reset() }
    }
    SwipeToDismissBox(state = swipe, enableDismissFromStartToEnd = false,
        modifier = Modifier.clip(RoundedCornerShape(16.dp)),
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(end = 12.dp),
                contentAlignment = Alignment.CenterEnd) { Icon(Icons.Filled.Delete, "删除") }
        }) {
        Surface(color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).toggleable(done, role = Role.Checkbox,
                    onValueChange = { tap(); vm.toggle(todo) }), contentAlignment = Alignment.Center) {
                    Crossfade(done, label = "待办完成") { checked ->
                        if (checked) Icon(Icons.Filled.CheckCircle, null)
                        else Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(20.dp).border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape))
                        }
                    }
                }
                Column(Modifier.weight(1f).clickable(onClickLabel = "编辑待办", onClick = edit)
                    .padding(vertical = 6.dp)) {
                    Text(todo.title, textDecoration = if (done) TextDecoration.LineThrough else null)
                    val detail = listOfNotNull(
                        "计时中".takeIf { active },
                        millis?.takeIf { it > 0 }?.let { Fmt.duration(it) },
                        "重复".takeIf { todo.repeatEvery > 0 || todo.repeatedFrom != null },
                    ).joinToString(" · ")
                    if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall)
                }
                if (!done && !active) IconButton(onClick = { tap(); timer.startTodo(todo) }) { Icon(Icons.Filled.PlayArrow, "开始待办计时") }
                IconButton(onClick = options, modifier = Modifier.pointerInput(todo.id) {
                    var travel = 0f
                    detectDragGesturesAfterLongPress(
                        onDragStart = { travel = 0f },
                        onDragEnd = {
                            if (kotlin.math.abs(travel) >= step / 2) {
                                vm.moveBy(todo, (travel / step).roundToInt().let { if (it == 0) if (travel > 0) 1 else -1 else it })
                            }
                        },
                        onDrag = { change, amount -> change.consume(); travel += amount.y },
                    )
                }) { Icon(Icons.Filled.MoreVert, "待办选项。长按拖动排序") }
            }
        }
    }
}

// --- pickers -----------------------------------------------------------------

@Composable
private fun DayPickerDialog(
    month: YearMonth,
    selectedDayKey: String,
    todayKey: String,
    openDays: Set<String>,
    onShowMonth: (YearMonth) -> Unit,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MonthHeader(month = month, onShowMonth = onShowMonth)

                Row(modifier = Modifier.fillMaxWidth()) {
                    // Monday first, regardless of the device locale: Material's own
                    // DatePicker takes the first day of the week from the locale and
                    // cannot be told otherwise.
                    Fmt.WEEKDAY_HEADS.forEach { head ->
                        Text(
                            text = head,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                TodoPeriod.monthRows(month).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        row.forEach { date ->
                            DayCell(
                                date = date,
                                month = month,
                                selectedDayKey = selectedDayKey,
                                todayKey = todayKey,
                                hasOpen = openDays.contains(TodoPeriod.dayKey(date)),
                                onClick = { onSelect(TodoPeriod.dayKey(date)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                Text(
                    text = "带圆点的日期还有未完成的待办。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun DayCell(
    date: LocalDate,
    month: YearMonth,
    selectedDayKey: String,
    todayKey: String,
    hasOpen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val key = TodoPeriod.dayKey(date)
    val inMonth = YearMonth.from(date) == month
    val selected = key == selectedDayKey
    val isToday = key == todayKey

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .padding(vertical = 4.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isToday || selected) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    selected -> MaterialTheme.colorScheme.primary
                    inMonth -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Box(
                modifier = Modifier
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(
                        if (hasOpen) MaterialTheme.colorScheme.error else Color.Transparent,
                    ),
            )
        }
    }
}

@Composable
private fun WeekPickerDialog(
    month: YearMonth,
    selectedWeekKey: String?,
    openWeeks: Set<String>,
    onShowMonth: (YearMonth) -> Unit,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MonthHeader(month = month, onShowMonth = onShowMonth)
                // One row per ISO week touching the month, keyed by its Monday so
                // a week that straddles two months appears exactly once.
                val mondays = TodoPeriod.monthRows(month).map { it.first() }.distinct()
                mondays.forEach { monday ->
                    val weekKey = TodoPeriod.weekKey(monday)
                    val selected = weekKey == selectedWeekKey
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(TodoPeriod.dayKey(monday)) }
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "第 ${TodoPeriod.weekNumber(monday)} 周",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = Fmt.weekRange(monday),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (openWeeks.contains(weekKey)) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.error),
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun MonthHeader(month: YearMonth, onShowMonth: (YearMonth) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onShowMonth(month.minusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "上个月")
        }
        Text(
            text = Fmt.monthTitle(month),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
        )
        IconButton(onClick = { onShowMonth(month.plusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "下个月")
        }
    }
}

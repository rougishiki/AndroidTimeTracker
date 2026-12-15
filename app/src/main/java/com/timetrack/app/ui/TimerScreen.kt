package com.timetrack.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.SessionWithTask
import com.timetrack.app.data.Task
import com.timetrack.app.util.Fmt

@Composable
fun TimerScreen(vm: AppViewModel, openSettings: () -> Unit) {
    val running by vm.running.collectAsStateWithLifecycle()
    val tasks by vm.allTasks.collectAsStateWithLifecycle()
    val longRunning by vm.longRunning.collectAsStateWithLifecycle()
    val stat by vm.todayStat.collectAsStateWithLifecycle()
    var search by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var newTask by rememberSaveable { mutableStateOf(false) }
    var manual by rememberSaveable { mutableStateOf(false) }
    var quickTask by remember { mutableStateOf<Task?>(null) }
    var ending by remember { mutableStateOf(false) }

    val visible = tasks.filter {
        !it.archived && listOf(it.name, it.category, it.tags).any { value -> value.contains(search, true) }
    }
    val favorites = visible.filter { it.pinnedAt > 0 }.ifEmpty { visible.take(4) }
    val totals = stat?.slices.orEmpty()
    val total = totals.sumOf { it.millis }
    val millisByTask = totals.associate { it.taskId to it.millis }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("今天", style = MaterialTheme.typography.headlineSmall)
                Text("${Fmt.monthDay(vm.today())} · ${Fmt.weekdayShort(vm.today())}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { manual = true }) { Text("补记") }
            IconButton(onClick = openSettings) { Icon(Icons.Filled.MoreVert, "设置与管理") }
        }
        Column {
            Text("今日已记录", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Fmt.duration(total), style = MaterialTheme.typography.headlineMedium)
        }
        if (total > 0) {
            Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                totals.forEach { Box(Modifier.weight(it.millis.toFloat() / total).height(8.dp).background(Color(it.colorArgb))) }
            }
        }
        if (longRunning != null) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("「${longRunning?.taskName}」已计时很久", Modifier.weight(1f))
                    TextButton(onClick = { ending = true }) { Text("调整结束") }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (searchOpen) "所有任务" else "常用任务", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (tasks.isNotEmpty()) TextButton(onClick = {
                searchOpen = !searchOpen
                if (!searchOpen) search = ""
            }) { Text(if (searchOpen) "收起" else "搜索") }
            TextButton(onClick = { newTask = true }) { Text("＋ 新任务") }
        }
        if (searchOpen) OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
            singleLine = true, label = { Text("任务名称、分类或标签") })
        if (visible.isEmpty()) {
            Text(if (searchOpen) "没有匹配的任务" else "添加第一个任务，点一下即可开始计时。",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!searchOpen) Button(onClick = { newTask = true }) { Text("开始第一个任务") }
        } else if (searchOpen) {
            visible.forEach { task ->
                key(task.id) { TimerTask(task, running?.taskId == task.id, millisByTask[task.id] ?: 0,
                    Modifier.fillMaxWidth(), true, { vm.startExisting(task) }, { quickTask = task }) }
            }
        } else {
            favorites.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { task ->
                        key(task.id) { TimerTask(task, running?.taskId == task.id, millisByTask[task.id] ?: 0,
                            Modifier.weight(1f), false, { vm.startExisting(task) }, { quickTask = task }) }
                    }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
            val other = visible.filter { row -> favorites.none { it.id == row.id } }.take(8)
            if (other.isNotEmpty()) {
                Text("最近使用", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
                other.forEach { task ->
                    key(task.id) {
                        TimerTask(task, running?.taskId == task.id, millisByTask[task.id] ?: 0,
                            Modifier.fillMaxWidth(), true, { vm.startExisting(task) }, { quickTask = task })
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (newTask) TextInputDialog("新任务", "要做什么？", "", "开始计时",
        onConfirm = { vm.startNew(it); newTask = false }, onDismiss = { newTask = false })
    if (manual) {
        val end = remember { System.currentTimeMillis() }
        RecordEditor(vm, end - 1_800_000L, end) { manual = false }
    }
    quickTask?.let { task ->
        var custom by remember { mutableStateOf(false) }
        if (custom) {
            TextInputDialog("回溯开始时间", "几分钟前（1–1440）", "", "开始",
                onConfirm = {
                    val minutes = it.toIntOrNull()
                    if (minutes != null && minutes in 1..1440) { vm.startExisting(task, minutes); quickTask = null }
                }, onDismiss = { quickTask = null })
        } else {
            AlertDialog(onDismissRequest = { quickTask = null }, title = { Text(task.name) },
                text = {
                    Column {
                        listOf(0, 5, 15, 30, 60).forEach { minutes ->
                            TextButton(onClick = { vm.startExisting(task, minutes); quickTask = null }) {
                                Text(if (minutes == 0) "从现在开始" else "从 ${minutes} 分钟前开始")
                            }
                        }
                        TextButton(onClick = { custom = true }) { Text("自定义开始时间") }
                        TextButton(onClick = {
                            vm.updateAppearance(task, task.pinnedAt == 0L, task.category, task.symbol, task.colorArgb, task.dailyGoalMinutes)
                            quickTask = null
                        }) { Text(if (task.pinnedAt == 0L) "固定到常用" else "取消固定") }
                    }
                }, confirmButton = { TextButton(onClick = { quickTask = null }) { Text("关闭") } })
        }
    }
    if (ending && running != null) StopOptions(vm, running!!, onDismiss = { ending = false })
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimerTask(
    task: Task, active: Boolean, millis: Long, modifier: Modifier, compact: Boolean,
    onStart: () -> Unit, onOptions: () -> Unit,
) {
    val tap = rememberFirmTap()
    val tint = Color(task.colorArgb)
    val shape = RoundedCornerShape(if (compact) 12.dp else 18.dp)
    val color by animateColorAsState(
        if (active) MaterialTheme.colorScheme.secondaryContainer
        else if (compact) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
        label = "Task background",
    )
    val target = task.dailyGoalMinutes * 60_000L
    val info = if (active) "计时中" else Fmt.duration(millis)
    Column(modifier.clip(shape).background(color).combinedClickable(
        onClickLabel = if (active) "当前正在计时" else "开始计时",
        onLongClickLabel = "开始时间与常用设置",
        onClick = { if (!active) { tap(); onStart() } }, onLongClick = onOptions,
    ).heightIn(min = if (compact) 56.dp else 96.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (task.symbol.isNotBlank()) Text(task.symbol)
            else Box(Modifier.size(10.dp).clip(CircleShape).background(tint))
            if (compact) Text(task.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            else Box(Modifier.weight(1f))
            if (active || compact) Text(info, style = MaterialTheme.typography.labelMedium)
            if (!active) Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!compact) {
            Text(task.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(Fmt.duration(millis), task.category.takeIf { it.isNotBlank() }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (target > 0) {
            LinearProgressIndicator(progress = { (millis.toFloat() / target).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(), color = tint)
            Text("目标 ${task.dailyGoalMinutes} 分钟", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun StopOptions(vm: AppViewModel, record: SessionWithTask, onDismiss: () -> Unit) {
    var editing by remember(record.id) { mutableStateOf(false) }
    if (editing) {
        val end = remember(record.id) { System.currentTimeMillis() }
        RecordEditor(vm, record.startTime, end, record = record, onDismiss = onDismiss)
    } else {
        AlertDialog(onDismissRequest = onDismiss, title = { Text("结束 ${record.taskName}") },
            text = {
                Column {
                    TextButton(onClick = { vm.stop(); onDismiss() }) { Text("结束到现在") }
                    if (record.todoId != null) {
                        TextButton(onClick = { vm.stop(completeTodo = true); onDismiss() }) { Text("结束并完成待办") }
                    }
                    listOf(15, 30).forEach { minutes ->
                        TextButton(enabled = System.currentTimeMillis() - record.startTime > minutes * 60_000L,
                            onClick = { vm.stop(minutes); onDismiss() }) { Text("结束于 ${minutes} 分钟前") }
                    }
                    TextButton(onClick = { editing = true }) { Text("选择结束日期和时间") }
                }
            }, confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } })
    }
}

package com.timetrack.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.SessionEdit
import com.timetrack.app.data.SessionTimes
import com.timetrack.app.data.SessionWithTask
import com.timetrack.app.data.Task
import com.timetrack.app.data.WallTime
import com.timetrack.app.util.Fmt
import java.time.LocalDate

/**
 * Dialogs shared by the timer, statistics and todo screens.
 *
 * They mutate through explicit callbacks rather than taking the view model, so
 * one dialog can serve "edit an existing interval", "backfill another one" and
 * "record the first one" without three near-copies.
 */

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String,
    confirmLabel: String = "确定",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(initial) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (value.isNotBlank()) onConfirm(value.trim()) }),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value.trim()) },
                enabled = value.isNotBlank(),
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
fun PickDate(label: String, date: LocalDate, onDate: (LocalDate) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    TextButton(onClick = {
        android.app.DatePickerDialog(context, { _, y, month, d ->
            onDate(LocalDate.of(y, month + 1, d))
        }, date.year, date.monthValue - 1, date.dayOfMonth).show()
    }) { Text("$label ${date.year}/${date.monthValue}/${date.dayOfMonth}") }
}

private fun parseTime(text: String): Int? {
    val parts = text.trim().split(':', '：')
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return null
    val minute = parts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return null
    return hour * 60 + minute
}

@Composable
fun RecordEditor(
    vm: AppViewModel,
    initialStart: Long,
    initialEnd: Long,
    record: SessionWithTask? = null,
    taskId: Long? = null,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val originalStart = record?.startTime
    val originalEnd = record?.let { it.endTime ?: initialEnd }
    val first = vm.wallTime(initialStart)
    val last = vm.wallTime(initialEnd)
    var startDay by rememberSaveable { mutableStateOf(first.day.toEpochDay()) }
    var endDay by rememberSaveable { mutableStateOf(last.day.toEpochDay()) }
    var start by rememberSaveable { mutableStateOf(SessionTimes.label(first.minutes)) }
    var end by rememberSaveable { mutableStateOf(SessionTimes.label(last.minutes)) }
    var name by rememberSaveable { mutableStateOf(record?.taskName.orEmpty()) }
    var submitted by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val error by vm.editError.collectAsStateWithLifecycle()
    val sm = parseTime(start)
    val em = parseTime(end)
    val edit = if (sm != null && em != null) SessionEdit(WallTime(LocalDate.ofEpochDay(startDay), sm),
        WallTime(LocalDate.ofEpochDay(endDay), em)) else null
    val span = edit?.let { vm.preview(it, originalStart, originalEnd) }
    LaunchedEffect(Unit) { vm.editError.value = null }
    LaunchedEffect(error) { if (error != null) submitted = false }
    AlertDialog(
        onDismissRequest = { if (!submitted) onDismiss() },
        title = { Text(if (record != null) "修改记录" else "补记时间") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (record == null && taskId == null) {
                    OutlinedTextField(name, { name = it }, label = { Text("任务名称") }, singleLine = true)
                }
                PickDate("开始日期", LocalDate.ofEpochDay(startDay)) { startDay = it.toEpochDay() }
                TimeField("开始时间", start) { start = it }
                PickDate("结束日期", LocalDate.ofEpochDay(endDay)) { endDay = it.toEpochDay() }
                TimeField("结束时间", end) { end = it }
                Text(error ?: span?.let { "共 ${Fmt.duration(it.endTime - it.startTime)}" } ?: "请输入有效的起止时间",
                    color = if (error != null || span == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                if (record != null && record.endTime == null) Text("保存后结束这段计时")
                if (record != null && onDelete != null) {
                    TextButton(enabled = !submitted, onClick = { confirmDelete = true }) {
                        Text("删除记录", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !submitted && span != null && (record != null || taskId != null || name.isNotBlank()),
                onClick = {
                    submitted = true
                    vm.editError.value = null
                    vm.saveRecord(name, checkNotNull(edit), record?.id, taskId, originalEnd, onDismiss)
                }) { Text("保存") }
        },
        dismissButton = { TextButton(enabled = !submitted, onClick = onDismiss) { Text("取消") } },
    )
    if (confirmDelete && record != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这段计时？") },
            text = {
                Text(if (record.endTime == null) "删除「${record.taskName}」的整段记录会停止正在进行的计时。"
                    else "将删除「${record.taskName}」的整段计时记录。")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun TimeField(label: String, value: String, change: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    OutlinedTextField(value, change, modifier = Modifier.fillMaxWidth(), label = { Text(label) },
        placeholder = { Text("HH:mm") }, singleLine = true,
        trailingIcon = {
            TextButton(onClick = {
                val minutes = parseTime(value) ?: 0
                android.app.TimePickerDialog(context, { _, hour, minute ->
                    change(SessionTimes.label(hour * 60 + minute))
                }, minutes / 60, minutes % 60, true).show()
            }) { Text("选择") }
        })
}

@Composable
fun TaskSessionsDialog(vm: AppViewModel, state: TaskSessionsState, now: Long) {
    val undo by vm.undoAction.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SessionWithTask?>(null) }
    var adding by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = vm::closeTaskSessions,
        title = { Text(state.taskName) },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                val dayStart = vm.dayStart(state.day)
                val dayEnd = vm.dayStart(state.day.plusDays(1))
                val dailyTotal = state.sessions.sumOf {
                    (minOf(dayEnd, it.endTime ?: now) - maxOf(dayStart, it.startTime)).coerceAtLeast(0)
                }
                Text("${Fmt.monthDay(state.day)} · 当日 ${Fmt.duration(dailyTotal)}")
                undo?.takeIf { it.label == "已删除记录" }?.let { action ->
                    TextButton(onClick = { vm.undo(action) }) { Text("撤销删除") }
                }
                state.sessions.forEach { record ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${Fmt.dateTime(record.startTime)}\n${record.endTime?.let { Fmt.dateTime(it) } ?: "计时中"}",
                            modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        IconButton(onClick = { editing = record }) { Icon(Icons.Filled.Edit, "编辑这段记录") }
                        IconButton(onClick = { vm.deleteSession(record.id) }) { Icon(Icons.Filled.Delete, "删除这段记录") }
                    }
                }
                TextButton(onClick = { adding = true }) { Text("补记同一任务") }
            }
        },
        confirmButton = { TextButton(onClick = vm::closeTaskSessions) { Text("关闭") } },
    )
    editing?.let {
        val capturedEnd = remember(it.id) { it.endTime ?: now }
        RecordEditor(vm, it.startTime, capturedEnd, record = it) { editing = null }
    }
    if (adding) {
        val end = remember { minOf(now, vm.dayStart(state.day.plusDays(1))) }
        RecordEditor(vm, maxOf(vm.dayStart(state.day), end - 1_800_000L), end, taskId = state.taskId) { adding = false }
    }
}

@Composable
fun TaskAdminDialog(vm: AppViewModel, tasks: List<Task>, onDismiss: () -> Unit) {
    val undo by vm.undoAction.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Task?>(null) }
    var renaming by remember { mutableStateOf<Task?>(null) }
    var merge by remember { mutableStateOf<Pair<Task, String>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("管理任务") },
        text = {
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(query, { query = it }, label = { Text("搜索任务") }, singleLine = true)
                undo?.takeIf { it.label.startsWith("已归档") }?.let { action ->
                    TextButton(onClick = { vm.undo(action) }) { Text("撤销归档") }
                }
                tasks.filter { it.name.contains(query, true) }.forEach { task ->
                    HorizontalDivider()
                    Text(task.name, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium)
                    Text(listOfNotNull(task.category.takeIf(String::isNotBlank), task.tags.takeIf(String::isNotBlank), "已归档".takeIf { task.archived },
                        "已置顶".takeIf { task.pinnedAt > 0 }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = { editing = task }) { Text("外观与目标") }
                        TextButton(onClick = { renaming = task }) { Text("重命名") }
                        TextButton(onClick = { vm.setTaskArchived(task, !task.archived) }) { Text(if (task.archived) "恢复" else "归档") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
    editing?.let { task ->
        var pin by remember { mutableStateOf(task.pinnedAt > 0) }
        var category by remember { mutableStateOf(task.category) }
        var tags by remember { mutableStateOf(task.tags) }
        var symbol by remember { mutableStateOf(task.symbol) }
        var goal by remember { mutableStateOf(task.dailyGoalMinutes.toString()) }
        var color by remember { mutableStateOf(task.colorArgb) }
        val colors = listOf(0xFF287E73, 0xFF5266C0, 0xFF995786, 0xFFAA632B, 0xFF60737C, 0xFF498648)
        AlertDialog(onDismissRequest = { editing = null }, title = { Text(task.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("固定在常用任务", Modifier.weight(1f))
                        Switch(pin, { pin = it })
                    }
                    OutlinedTextField(category, { category = it.take(24) }, label = { Text("分类") }, singleLine = true)
                    OutlinedTextField(tags, { tags = it.take(128) }, label = { Text("标签，用逗号分隔") }, singleLine = true)
                    OutlinedTextField(symbol, { symbol = it }, label = { Text("图标（键入一个表情）") },
                        singleLine = true, isError = symbol.codePointCount(0, symbol.length) > 8)
                    OutlinedTextField(goal, { if (it.length <= 4) goal = it }, label = { Text("每日目标（分钟，0 为关闭）") }, singleLine = true)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        colors.forEachIndexed { index, value ->
                            IconButton(onClick = { color = value.toInt() }) {
                                Text(if (color == value.toInt()) "✓" else "●", color = Color(value.toInt()),
                                    modifier = Modifier.semantics { contentDescription = "配色 ${index + 1}" })
                            }
                        }
                    }
                }
            }, confirmButton = {
                    TextButton(enabled = goal.toIntOrNull() in 0..1440 && symbol.codePointCount(0, symbol.length) <= 8, onClick = {
                    vm.updateAppearance(task, pin, category, symbol, color, goal.toInt(), tags)
                    editing = null
                }) { Text("保存") }
            }, dismissButton = { TextButton(onClick = { editing = null }) { Text("取消") } })
    }
    renaming?.let { task ->
        TextInputDialog("重命名任务", "任务名称", task.name, onConfirm = { name ->
            renaming = null
            if (tasks.any { it.id != task.id && it.name.equals(name, true) }) merge = task to name
            else vm.renameTask(task, name)
        }, onDismiss = { renaming = null })
    }
    merge?.let { (task, name) ->
        AlertDialog(onDismissRequest = { merge = null }, title = { Text("合并任务？") },
            text = { Text("「${task.name}」的计时记录将移到「$name」。") },
            confirmButton = { TextButton(onClick = { vm.renameTask(task, name); merge = null }) { Text("合并") } },
            dismissButton = { TextButton(onClick = { merge = null }) { Text("取消") } })
    }
}

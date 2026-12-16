package com.timetrack.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.SessionWithTask
import com.timetrack.app.data.Task
import com.timetrack.app.util.Fmt

@Composable
internal fun RecentTasksScreen(vm: AppViewModel, running: SessionWithTask?, onBack: () -> Unit, onStarted: () -> Unit) {
    val tasks by vm.allTasks.collectAsStateWithLifecycle()
    val snapshot by vm.todayRecents.collectAsStateWithLifecycle()
    val today by vm.calendarDay.collectAsStateWithLifecycle(initialValue = vm.today())
    val counts by vm.frequentDays.collectAsStateWithLifecycle()
    var search by rememberSaveable { mutableStateOf("") }
    var optionsId by rememberSaveable { mutableStateOf<Long?>(null) }
    val tap = rememberFirmTap()
    val query = search.trim()
    val visible = remember(tasks) { tasks.filterNot(Task::archived) }
    val frequent = remember(visible, counts) {
        val pinned = visible.filter { it.pinnedAt > 0L }
        val automatic = visible.filter { it.pinnedAt == 0L && (counts[it.id] ?: 0) >= 3 }
            .sortedWith(compareByDescending<Task> { counts[it.id] }.thenByDescending { it.lastUsedAt })
        (pinned + automatic).take(3)
    }
    fun Task.matches() = name.contains(query, true) || category.contains(query, true) || tags.contains(query, true)
    val current = snapshot?.takeIf { it.day == today }
    val millis = current?.times.orEmpty()
    val recent = millis.keys.mapNotNull { id -> visible.firstOrNull { it.id == id } }.filter { it.matches() }
    val suggestions = frequent.filter { it.matches() }

    fun start(task: Task, ago: Int = 0) {
        tap()
        vm.startExisting(task, ago, onStarted)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        PageHeader(Page.RECENT.label, onBack)
        OutlinedTextField(
            search,
            { search = it },
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = if (search.isEmpty()) null else {
                { IconButton(onClick = { search = "" }) { Icon(Icons.Filled.Close, "清空搜索") } }
            },
            label = { Text("搜索任务、分类或标签") },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
        )
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (suggestions.isNotEmpty()) {
                item("frequent") {
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("常用任务", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text("近 14 天", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item("suggestions") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        suggestions.forEach { task ->
                            val active = running?.taskId == task.id
                            val detail = when {
                                active -> "计时中"
                                task.pinnedAt > 0L -> "已固定"
                                else -> "${counts[task.id]} 天有记录"
                            }
                            FrequentTile(task, detail, Modifier.weight(1f),
                                onStart = { if (active) onStarted() else start(task) },
                                onOptions = { optionsId = task.id },
                            )
                        }
                        repeat(3 - suggestions.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                item("separator") { HorizontalDivider(Modifier.padding(top = 5.dp)) }
            }
            item("today") {
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("今天用过", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (current?.lastSessionId != null && query.isEmpty()) {
                        TextButton(onClick = { vm.clearTodayRecents(current) }) { Text("清理列表") }
                    }
                }
            }
            if (recent.isEmpty()) item {
                Text(
                    if (current == null) "正在读取…" else if (query.isNotEmpty()) "今天没有匹配的任务" else "今日列表为空",
                    Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(recent, key = { "today-${it.id}" }) { task ->
                val active = running?.taskId == task.id
                RecentTaskRow(task, active, millis[task.id] ?: 0L, onStart = {
                    if (active) onStarted() else start(task)
                }, onOptions = { optionsId = task.id })
            }
        }
    }

    tasks.firstOrNull { it.id == optionsId }?.let { task ->
        TaskStartOptions(
            task,
            onStart = { ago -> optionsId = null; start(task, ago) },
            onPin = {
                vm.updateAppearance(task, task.pinnedAt == 0L, task.category, task.symbol, task.colorArgb, task.dailyGoalMinutes)
                optionsId = null
            },
            onDismiss = { optionsId = null },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FrequentTile(task: Task, detail: String, modifier: Modifier, onStart: () -> Unit, onOptions: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier, shape = RoundedCornerShape(14.dp), color = colors.surfaceVariant) {
        Column(Modifier.combinedClickable(
            onClickLabel = "开始或查看计时", onLongClickLabel = "任务选项", role = Role.Button,
            onClick = onStart, onLongClick = onOptions,
        ).heightIn(min = 86.dp).padding(9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(17.dp), tint = colors.primary)
            Text(task.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentTaskRow(task: Task, active: Boolean, millis: Long, onStart: () -> Unit, onOptions: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(17.dp),
        color = if (active) colors.secondaryContainer else colors.surface,
    ) {
        Row(
            Modifier.combinedClickable(
                onClickLabel = if (active) "返回计时" else "开始计时",
                onLongClickLabel = "开始时间与常用设置",
                role = Role.Button,
                onClick = onStart,
                onLongClick = onOptions,
            ).padding(start = 13.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(35.dp).background(colors.surfaceVariant, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center) {
                if (task.symbol.isNotBlank()) Text(task.symbol)
                else Box(Modifier.size(10.dp).background(Color(task.colorArgb), CircleShape))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(task.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val description = listOfNotNull(
                    "计时中".takeIf { active },
                    task.category.takeIf { it.isNotBlank() },
                    "今日 ${Fmt.duration(millis)}".takeIf { millis > 0L },
                ).joinToString(" · ")
                if (description.isNotEmpty()) {
                    Text(description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (task.dailyGoalMinutes > 0) {
                    LinearProgressIndicator(
                        progress = { (millis.toFloat() / (task.dailyGoalMinutes * 60_000L)).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text("目标 ${task.dailyGoalMinutes} 分钟", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (!active) Icon(Icons.Filled.PlayArrow, null, tint = colors.primary, modifier = Modifier.size(20.dp))
            IconButton(onClick = onOptions) { Icon(Icons.Filled.MoreVert, "任务选项", tint = colors.onSurfaceVariant) }
        }
    }
}

@Composable
private fun TaskStartOptions(task: Task, onStart: (Int) -> Unit, onPin: () -> Unit, onDismiss: () -> Unit) {
    var custom by rememberSaveable(task.id) { mutableStateOf(false) }
    if (custom) {
        TextInputDialog("回溯开始时间", "几分钟前（1–1440）", "", "开始",
            onConfirm = { value -> value.toIntOrNull()?.takeIf { it in 1..1440 }?.let(onStart) },
            onDismiss = onDismiss)
    } else {
        AlertDialog(onDismissRequest = onDismiss, title = { Text(task.name) },
            text = {
                Column {
                    listOf(0, 5, 15, 30, 60).forEach { minutes ->
                        TextButton(onClick = { onStart(minutes) }) {
                            Text(if (minutes == 0) "从现在开始" else "从 ${minutes} 分钟前开始")
                        }
                    }
                    TextButton(onClick = { custom = true }) { Text("自定义开始时间") }
                    TextButton(onClick = onPin) { Text(if (task.pinnedAt == 0L) "固定到常用" else "取消固定") }
                }
            }, confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } })
    }
}

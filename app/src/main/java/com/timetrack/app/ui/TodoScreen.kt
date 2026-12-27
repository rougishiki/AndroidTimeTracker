package com.timetrack.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.SessionWithTask
import com.timetrack.app.data.Todo
import com.timetrack.app.data.TodoPeriod
import com.timetrack.app.data.TodoScope
import com.timetrack.app.util.Fmt
import kotlin.math.abs

private data class TodoRowBounds(val center: Float, val height: Int)

@Composable
fun TodoScreen(vm: TodoViewModel, timer: AppViewModel, active: SessionWithTask?, onBack: () -> Unit) {
    val mode by vm.mode.collectAsStateWithLifecycle()
    val day by vm.currentDay.collectAsStateWithLifecycle()
    val list by vm.currentList.collectAsStateWithLifecycle()
    val timed by timer.todoTime.collectAsStateWithLifecycle()
    var expanded by rememberSaveable(mode, day.toString()) { mutableStateOf(false) }
    var add by rememberSaveable { mutableStateOf<TodoScope?>(null) }
    var editing by remember { mutableStateOf<Todo?>(null) }
    var options by remember { mutableStateOf<Todo?>(null) }
    val loaded = list?.takeIf { it.scope == mode && it.key == TodoPeriod.key(mode, day) }
    val (done, pending) = loaded?.items.orEmpty().partition { it.doneAt != null }

    @Composable
    fun Rows(rows: List<Todo>) {
        val ids = rows.map(Todo::id)
        val bounds = remember(mode, day) { mutableStateMapOf<Long, TodoRowBounds>() }
        var dragging by remember(ids) { mutableStateOf<Long?>(null) }
        var distance by remember(ids) { mutableStateOf(0f) }

        fun destination(): Int {
            val center = dragging?.let(bounds::get)?.center ?: return -1
            return ids.indices.minByOrNull { index ->
                bounds[ids[index]]?.let { abs(it.center - center - distance) } ?: Float.MAX_VALUE
            } ?: -1
        }

        fun finishDrag() {
            dragging = null
            distance = 0f
        }

        val from = dragging?.let(ids::indexOf) ?: -1
        val to = destination()
        val height = dragging?.let(bounds::get)?.height?.toFloat() ?: 0f
        Column {
            rows.forEachIndexed { index, todo ->
                key(todo.id) {
                    val held = dragging == todo.id
                    val shift = when {
                        held -> distance
                        from >= 0 && index > from && index <= to -> -height
                        to >= 0 && index >= to && index < from -> height
                        else -> 0f
                    }
                    val drag = if (rows.size < 2) Modifier else Modifier.pointerInput(ids, todo.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { if (dragging == null) dragging = todo.id },
                            onDrag = { change, amount ->
                                change.consume()
                                val center = bounds[todo.id]?.center
                                val first = bounds[ids.first()]?.center
                                val last = bounds[ids.last()]?.center
                                if (dragging == todo.id && center != null && first != null && last != null && first <= last) {
                                    distance = (distance + amount.y).coerceIn(first - center, last - center)
                                }
                            },
                            onDragEnd = {
                                val target = destination()
                                if (dragging == todo.id) {
                                    if (target >= 0 && target != index) vm.moveBy(todo, target - index)
                                    finishDrag()
                                }
                            },
                            onDragCancel = { if (dragging == todo.id) finishDrag() },
                        )
                    }
                    Box(Modifier.fillMaxWidth().zIndex(if (held) 1f else 0f)
                        .onGloballyPositioned {
                            bounds[todo.id] = TodoRowBounds(it.positionInParent().y + it.size.height / 2f, it.size.height)
                        }.then(drag)) {
                        Column(Modifier.graphicsLayer { translationY = shift }) {
                            if (index > 0) HorizontalDivider()
                            ChecklistRow(todo, vm, timer, active?.todoId == todo.id, timed[todo.id],
                                held, { editing = todo }, { options = todo })
                        }
                    }
                }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PageHeader("待办", onBack) {
            TextButton(onClick = { add = mode }) { Text("＋ 添加") }
        }
        PeriodSegments(TodoScope.entries, mode, { if (it == TodoScope.DAY) "今天" else "本周" }, vm::setMode)
        Text(
            if (mode == TodoScope.DAY) "${Fmt.monthDay(day)} · ${Fmt.weekdayShort(day)}" else Fmt.weekRangeShort(TodoPeriod.weekStart(day)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when {
            loaded == null -> Text("正在读取待办…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            pending.isNotEmpty() -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("待完成", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text("还有 ${pending.size} 项", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
                Rows(pending)
            }
            done.isEmpty() -> Text("还没有待办", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (done.isNotEmpty()) {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = if (expanded) "收起完成的待办" else "展开完成的待办") {
                expanded = !expanded
            }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("已完成 · ${done.size} 项", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (expanded) "▴" else "▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (expanded) Rows(done)
        }
    }

    add?.let { scope ->
        TextInputDialog(if (scope == TodoScope.WEEK) "添加周待办" else "添加日待办", "要做什么？", "",
            onConfirm = { vm.add(scope, it); add = null }, onDismiss = { add = null })
    }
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
    held: Boolean, edit: () -> Unit, options: () -> Unit) {
    val tap = rememberFirmTap()
    val done = todo.doneAt != null
    val swipe = rememberSwipeToDismissBoxState()
    LaunchedEffect(swipe.currentValue) {
        if (swipe.currentValue == SwipeToDismissBoxValue.EndToStart) { tap(); vm.delete(todo); swipe.reset() }
    }
    SwipeToDismissBox(state = swipe, enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(end = 12.dp),
                contentAlignment = Alignment.CenterEnd) { Icon(Icons.Filled.Delete, "删除") }
        }) {
        val colors = MaterialTheme.colorScheme
        val tint = when {
            held -> colors.primaryContainer
            active -> colors.secondaryContainer
            else -> colors.background
        }
        Surface(color = tint, shadowElevation = if (held) 4.dp else 0.dp) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).toggleable(done, role = Role.Checkbox,
                    onValueChange = { tap(); vm.toggle(todo) }), contentAlignment = Alignment.Center) {
                    Crossfade(done, label = "待办完成") { checked ->
                        if (checked) Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                        else Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(20.dp).border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape))
                        }
                    }
                }
                Column(Modifier.weight(1f).clickable(onClickLabel = "编辑待办", onClick = edit)
                    .padding(vertical = 6.dp)) {
                    Text(todo.title, textDecoration = if (done) TextDecoration.LineThrough else null,
                        color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                    val detail = listOfNotNull(
                        "计时中".takeIf { active },
                        millis?.takeIf { it > 0 }?.let { Fmt.duration(it) },
                        "重复".takeIf { todo.repeatEvery > 0 || todo.repeatedFrom != null },
                    ).joinToString(" · ")
                    if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall)
                }
                if (!done && !active) {
                    IconButton(onClick = { tap(); timer.startTodo(todo) }) {
                        Icon(Icons.Filled.PlayArrow, "开始待办计时")
                    }
                }
                IconButton(onClick = options) { Icon(Icons.Filled.MoreVert, "待办选项") }
            }
        }
    }
}

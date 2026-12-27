package com.timetrack.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.R
import com.timetrack.app.data.SessionWithTask
import com.timetrack.app.data.endAt
import com.timetrack.app.util.Fmt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun TimerScreen(
    vm: AppViewModel,
    timer: LoadedTimer?,
    onCapture: () -> Unit,
    onMore: () -> Unit,
    onStop: () -> Unit,
    onAdjust: () -> Unit,
    onReview: () -> Unit,
) {
    val running = timer?.session
    val longRunning by vm.longRunning.collectAsStateWithLifecycle()
    val today by vm.calendarDay.collectAsStateWithLifecycle(initialValue = vm.today())
    val snapshot by vm.todayRecents.collectAsStateWithLifecycle()
    val tap = rememberFirmTap()
    val colors = MaterialTheme.colorScheme

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("TimeTrack", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onMore) {
                Icon(Icons.Filled.MoreVert, null, Modifier.size(18.dp).rotate(90f))
                Text("更多", Modifier.padding(start = 4.dp))
            }
        }
        HorizontalDivider()

        Column(Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${Fmt.monthDay(today)} · ${Fmt.weekdayShort(today)}",
                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
            )
            Text(running?.taskName ?: "计时", style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            running?.tags?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.labelLarge, color = colors.primary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            ClockReadout(vm, running)
            val activeInk = if (running == null) colors.outline else colors.primary
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.size(6.dp).background(activeInk, CircleShape))
                Text(when {
                    timer == null -> "正在读取"
                    running != null -> "计时中"
                    else -> "尚未开始"
                }, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
        }

        Column(Modifier.fillMaxWidth().padding(bottom = 15.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (running != null) {
                CapsuleAction("停止计时", onClick = { tap(); onStop() }) {
                    Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp))
                        .background(colors.onPrimary))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onAdjust, modifier = Modifier.weight(1f, fill = false)) {
                        Text(if (longRunning?.id == running.id) "已计时很久 · 调整结束" else "调整结束时间")
                    }
                    TextButton(onClick = onCapture) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                        Text("新任务", Modifier.padding(start = 4.dp))
                    }
                }
            } else {
                CapsuleAction("开始计时", onClick = onCapture, enabled = timer != null) {
                    Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp))
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("今日计时", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Text(snapshot?.takeIf { it.day == today }?.let { Fmt.duration(it.totalMillis) } ?: "—",
                    style = MaterialTheme.typography.titleMedium)
            }
            TextButton(onClick = onReview) {
                Text("查看回顾")
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun ClockReadout(vm: AppViewModel, running: SessionWithTask?) {
    val elapsed = if (running == null) 0L else {
        val now by vm.now.collectAsStateWithLifecycle()
        running.endAt(now) - running.startTime
    }
    val label = Fmt.clock(elapsed)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val fittedSize = minOf(68f, maxWidth.value / (label.length * .59f * fontScale))
        Text(label, style = MaterialTheme.typography.displayLarge,
            fontSize = fittedSize.sp, lineHeight = (fittedSize * 1.12f).sp, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimerSheet(
    title: String,
    closeLabel: String,
    onClose: () -> Unit,
    canDismiss: Boolean = true,
    content: @Composable ColumnScope.(SheetState) -> Unit,
) {
    val dismissAllowed by rememberUpdatedState(canDismiss)
    val sheet = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { dismissAllowed || it != SheetValue.Hidden },
    )
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = { if (canDismiss) onClose() },
        sheetState = sheet,
        sheetMaxWidth = 540.dp,
        dragHandle = null,
        containerColor = Color.Transparent,
        scrimColor = MaterialTheme.colorScheme.scrim,
    ) {
        Surface(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(width = 30.dp, height = 4.dp).align(Alignment.CenterHorizontally)
                    .clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold)
                    IconButton(enabled = canDismiss && !closing, onClick = {
                        closing = true
                        scope.launch {
                            try {
                                sheet.hide()
                                if (!sheet.isVisible) onClose()
                            } finally {
                                closing = false
                            }
                        }
                    }) {
                        Icon(Icons.Filled.Close, closeLabel, Modifier.size(19.dp))
                    }
                }
                content(sheet)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CaptureSheet(
    vm: AppViewModel,
    draft: String,
    tags: String,
    activeTask: String?,
    status: CaptureStatus,
    onEdit: (String) -> Unit,
    onEditTags: (String) -> Unit,
    onStart: () -> Unit,
    onClose: () -> Unit,
) {
    val saving = status == CaptureStatus.Saving
    val error = (status as? CaptureStatus.Failed)?.reason
    val enabled = draft.isNotBlank() && !saving && status != CaptureStatus.Started
    var choosingTags by rememberSaveable { mutableStateOf(false) }
    TimerSheet(if (activeTask == null) "现在做什么？" else "新任务", "关闭任务录入", onClose, !saving) { sheet ->
        val focus = remember { FocusRequester() }
        val windowInfo = LocalWindowInfo.current
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(sheet) {
            snapshotFlow { sheet.currentValue == SheetValue.Expanded && windowInfo.isWindowFocused }.first { it }
            focus.requestFocus()
            keyboard?.show()
        }
        OutlinedTextField(
            value = draft,
            onValueChange = onEdit,
            modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "任务名称" },
            enabled = !saving,
            placeholder = { Text("输入任务名称") },
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
            isError = error != null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, capitalization = KeyboardCapitalization.Sentences),
            keyboardActions = KeyboardActions(onGo = { if (enabled) onStart() }),
        )
        OutlinedButton(onClick = { keyboard?.hide(); choosingTags = true },
            modifier = Modifier.fillMaxWidth(), enabled = !saving) {
            Text(if (tags.isBlank()) "选择或新建标签" else "标签 · $tags",
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        else if (activeTask != null) Text("开始后将结束「$activeTask」的计时",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        CapsuleAction(if (saving) "正在开始…" else "开始计时", onClick = onStart, enabled = enabled) {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp))
        }
    }
    if (choosingTags) {
        TaskTagsDialog(vm, tags, onSave = { onEditTags(it); choosingTags = false },
            onDismiss = { choosingTags = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoreSheet(onSelect: (Page) -> Unit, onClose: () -> Unit) {
    TimerSheet("更多功能", "关闭更多功能", onClose) {
        listOf(
            Triple(Page.RECENT, "常用任务与继续计时", R.drawable.ic_nav_timer),
            Triple(Page.TODO, "今天与本周", R.drawable.ic_nav_todo),
            Triple(Page.TAGS, null, R.drawable.ic_nav_tags),
            Triple(Page.IDEAS, null, R.drawable.ic_nav_ideas),
            Triple(Page.REVIEW, "日、周、月、年统计", R.drawable.ic_nav_stats),
        ).forEachIndexed { index, (page, hint, iconRes) ->
            if (index > 0) HorizontalDivider()
            Surface(onClick = { onSelect(page) }, shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center) {
                        Icon(painterResource(iconRes), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(page.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        TextButton(onClick = { onSelect(Page.SETTINGS) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Icon(Icons.Filled.Settings, null, Modifier.size(16.dp).padding(end = 2.dp))
            Text(Page.SETTINGS.label, modifier = Modifier.padding(start = 4.dp))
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

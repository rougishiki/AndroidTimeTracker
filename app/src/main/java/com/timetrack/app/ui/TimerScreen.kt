package com.timetrack.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.timetrack.app.ui.theme.LocalTimerPalette
import com.timetrack.app.util.Fmt
import kotlinx.coroutines.flow.first

@Composable
internal fun TimerScreen(
    vm: AppViewModel,
    timer: LoadedTimer?,
    onCapture: () -> Unit,
    onMore: () -> Unit,
    onStop: () -> Unit,
    onAdjust: () -> Unit,
) {
    val running = timer?.session
    val now by vm.now.collectAsStateWithLifecycle()
    val longRunning by vm.longRunning.collectAsStateWithLifecycle()
    val tap = rememberFirmTap()

    Column(
        Modifier.fillMaxSize().padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_nav_timer), null, Modifier.size(23.dp),
                    tint = MaterialTheme.colorScheme.primary)
            }
            Text("TimeTrack", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold)
            Surface(onClick = onMore, shape = CircleShape, color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Row(Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.MoreVert, null, Modifier.size(18.dp).rotate(90f), tint = MaterialTheme.colorScheme.primary)
                    Text("更多", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val diameter = minOf(maxWidth, maxHeight, 286.dp)
            if (diameter > 0.dp) ClockFace(
                modifier = Modifier.size(diameter),
                clockSize = (diameter.value * .183f / LocalDensity.current.fontScale.coerceAtLeast(1f)).coerceIn(12f, 53f),
                task = running?.taskName,
                elapsed = running?.let { (now - it.startTime).coerceAtLeast(0L) } ?: 0L,
                loaded = timer != null,
            )
        }

        if (running != null) {
            TextButton(onClick = onAdjust) {
                Text(if (longRunning?.id == running.id) "已计时很久 · 调整结束" else "调整结束时间")
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (running != null) {
                CapsuleAction("停止计时", onClick = { tap(); onStop() }) {
                    Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.onPrimary))
                }
            }
            CapsuleAction(
                if (running == null) "开始计时" else "新任务",
                onClick = onCapture,
                enabled = timer != null,
                primary = running == null,
            ) {
                Icon(if (running == null) Icons.Filled.PlayArrow else Icons.Filled.Add, null, Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun ClockFace(modifier: Modifier, clockSize: Float, task: String?, elapsed: Long, loaded: Boolean) {
    val colors = MaterialTheme.colorScheme
    val palette = LocalTimerPalette.current
    val active = task != null
    Box(modifier.clip(CircleShape).background(palette.dial), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val inset = 3.dp.toPx()
            val radius = (size.minDimension / 2 - inset).coerceAtLeast(0f)
            drawCircle(palette.dialTrack, radius, style = Stroke(1.6.dp.toPx()))
            if (active) {
                drawArc(
                    color = colors.primary,
                    startAngle = -90f,
                    sweepAngle = (elapsed % 60_000L) * 360f / 60_000f + 1f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        Column(Modifier.fillMaxWidth(.83f), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape)
                    .background(if (active) colors.primary else colors.outline))
                Text(when {
                    !loaded -> "正在读取"
                    active -> "计时中"
                    else -> "未在计时"
                }, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            }
            val elapsedLabel = Fmt.clock(elapsed)
            val fittedSize = clockSize * (8f / elapsedLabel.length).coerceAtMost(1f)
            Text(elapsedLabel, style = MaterialTheme.typography.displayLarge,
                fontSize = fittedSize.sp, lineHeight = (fittedSize * 1.12f).sp, maxLines = 1)
            task?.let {
                Text(it, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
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
    ModalBottomSheet(
        onDismissRequest = { if (canDismiss) onClose() },
        sheetState = sheet,
        sheetMaxWidth = 540.dp,
        dragHandle = null,
        containerColor = Color.Transparent,
        scrimColor = LocalTimerPalette.current.scrim,
    ) {
        Surface(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                    FilledTonalIconButton(onClick = onClose, enabled = canDismiss) {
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
    draft: String,
    activeTask: String?,
    status: CaptureStatus,
    onEdit: (String) -> Unit,
    onStart: () -> Unit,
    onClose: () -> Unit,
) {
    val saving = status == CaptureStatus.Saving
    val error = (status as? CaptureStatus.Failed)?.reason
    val enabled = draft.isNotBlank() && !saving && status != CaptureStatus.Started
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
            shape = RoundedCornerShape(17.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
            isError = error != null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, capitalization = KeyboardCapitalization.Sentences),
            keyboardActions = KeyboardActions(onGo = { if (enabled) onStart() }),
        )
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        else if (activeTask != null) Text("开始后将结束「$activeTask」的计时",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        CapsuleAction(if (saving) "正在开始…" else "开始计时", onClick = onStart, enabled = enabled) {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoreSheet(onSelect: (Page) -> Unit, onClose: () -> Unit) {
    TimerSheet("更多功能", "关闭更多功能", onClose) {
        listOf(
            Triple(Page.RECENT, "常用任务与继续计时", R.drawable.ic_nav_timer),
            Triple(Page.TODO, "今天与本周", R.drawable.ic_nav_todo),
            Triple(Page.REVIEW, "日、周、月、年统计", R.drawable.ic_nav_stats),
        ).forEach { (page, hint, iconRes) ->
            Surface(onClick = { onSelect(page) }, shape = RoundedCornerShape(17.dp),
                color = MaterialTheme.colorScheme.surfaceVariant) {
                Row(Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center) {
                        Icon(painterResource(iconRes), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(page.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

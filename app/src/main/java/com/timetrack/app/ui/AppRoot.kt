package com.timetrack.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.timetrack.app.OpenRequest
import com.timetrack.app.TimerWidget
import com.timetrack.app.TimeTrackApp
import com.timetrack.app.data.SessionWithTask
import com.timetrack.app.data.StatsMode
import com.timetrack.app.data.endAt
import com.timetrack.app.service.TimerService
import com.timetrack.app.util.Fmt
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

internal enum class Page(val label: String) {
    TIMER("计时"),
    RECENT("最近任务"),
    TODO("待办"),
    TAGS("标签管理"),
    IDEAS("长期想法"),
    REVIEW("回顾"),
    SETTINGS("设置与备份"),
    BACKUP("备份与恢复"),
}

private enum class Sheet { CAPTURE, MENU }

@Composable
internal fun AppRoot(openRequests: StateFlow<OpenRequest?>, consumeOpen: (OpenRequest) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as TimeTrackApp
    val vm: AppViewModel = viewModel(
        factory = AppViewModel.factory(app.repository, app.todoRepository, app.preferences),
    )
    val todoVm: TodoViewModel = viewModel(factory = TodoViewModel.factory(app.todoRepository))
    val pageStates = rememberSaveableStateHolder()
    val snackbarHostState = remember { SnackbarHostState() }
    var page by rememberSaveable { mutableStateOf(Page.TIMER) }
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }
    var draftTags by rememberSaveable { mutableStateOf<String?>(null) }
    var adjustId by rememberSaveable { mutableStateOf<Long?>(null) }
    var reviewTodos by rememberSaveable { mutableStateOf(false) }
    var reviewFromHome by rememberSaveable { mutableStateOf(false) }

    val timer by vm.running.collectAsStateWithLifecycle()
    val running = timer?.session
    val capture by vm.capture.collectAsStateWithLifecycle()
    val recent by vm.recentTasks.collectAsStateWithLifecycle()
    val taskSessions by vm.taskSessions.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val todoMessage by todoVm.message.collectAsStateWithLifecycle()
    val undo by vm.undoAction.collectAsStateWithLifecycle()
    val deleted by todoVm.deleted.collectAsStateWithLifecycle()
    val today by vm.calendarDay.collectAsStateWithLifecycle(initialValue = vm.today())
    val openRequest by openRequests.collectAsStateWithLifecycle()

    fun closeCapture() {
        sheet = null
        draft = ""
        draftTags = null
        vm.clearCaptureResult()
    }

    fun backToMenu() {
        val showMenu = page != Page.REVIEW || !reviewFromHome
        page = Page.TIMER
        sheet = if (showMenu) Sheet.MENU else null
    }

    BackHandler(page != Page.TIMER && sheet == null) {
        if (page == Page.BACKUP) page = Page.SETTINGS else backToMenu()
    }

    LaunchedEffect(openRequest) {
        val request = openRequest ?: return@LaunchedEffect
        if (request.taskId != null) {
            page = Page.TIMER
            closeCapture()
            adjustId = null
            vm.closeTaskSessions()
            vm.startTaskById(request.taskId)
        } else if (!request.returning || page != Page.BACKUP) {
            // A cold start must wait for Room, since null can also mean the first read is pending.
            val session = vm.running.filterNotNull().first().session
            val editingIdleDraft = request.returning && session == null && page == Page.TIMER && sheet == Sheet.CAPTURE
            if (capture != CaptureStatus.Saving && !editingIdleDraft) {
                page = Page.TIMER
                adjustId = null
                vm.closeTaskSessions()
                closeCapture()
                if (session == null) sheet = Sheet.CAPTURE
            }
        }
        consumeOpen(request)
    }

    LaunchedEffect(capture) {
        if (capture == CaptureStatus.Started) closeCapture()
    }

    LaunchedEffect(today) { todoVm.refreshToday() }
    LaunchedEffect(timer, recent) {
        if (timer != null) TimerWidget.refresh(app)
    }
    LaunchedEffect(timer) {
        val loaded = timer ?: return@LaunchedEffect
        val current = loaded.session
        if (current == null) {
            TimerService.hide(context)
        } else {
            TimerService.show(context, current.taskName, current.startTime, current.id)
        }
        if (current?.id != adjustId) adjustId = null
    }

    LaunchedEffect(undo) {
        val action = undo ?: return@LaunchedEffect
        if (snackbarHostState.showSnackbar(action.label, "撤销", duration = SnackbarDuration.Short) ==
            SnackbarResult.ActionPerformed
        ) vm.undo(action) else vm.clearUndo(action)
    }
    LaunchedEffect(deleted) {
        val row = deleted ?: return@LaunchedEffect
        if (snackbarHostState.showSnackbar("已删除待办", "撤销", duration = SnackbarDuration.Short) ==
            SnackbarResult.ActionPerformed
        ) todoVm.restore(row) else todoVm.expireUndo(row)
    }
    LaunchedEffect(message) {
        val value = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(value)
        vm.consumeMessage()
    }
    LaunchedEffect(todoMessage) {
        val value = todoMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(value)
        todoVm.consumeMessage()
    }

    Scaffold(
        modifier = Modifier.then(if (sheet == null) Modifier else Modifier.blur(6.dp)),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (page != Page.TIMER && running != null) {
                Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center) {
                    RunningShortcut(vm, running) { page = Page.TIMER }
                }
            }
        },
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 620.dp).fillMaxSize()) {
                pageStates.SaveableStateProvider(page.name) {
                    when (page) {
                        Page.TIMER -> TimerScreen(
                            vm, timer,
                            onCapture = { sheet = Sheet.CAPTURE },
                            onMore = { sheet = Sheet.MENU },
                            onStop = { if (running?.todoId != null) adjustId = running.id else vm.stop() },
                            onAdjust = { adjustId = running?.id },
                            onReview = {
                                vm.setStatsMode(StatsMode.DAY)
                                vm.goToToday()
                                reviewTodos = false
                                reviewFromHome = true
                                page = Page.REVIEW
                            },
                        )
                        Page.RECENT -> RecentTasksScreen(vm, running, ::backToMenu, onStarted = {
                            if (page == Page.RECENT) page = Page.TIMER
                        })
                        Page.TODO -> TodoScreen(todoVm, vm, running, ::backToMenu)
                        Page.TAGS -> TagsScreen(vm, ::backToMenu)
                        Page.IDEAS -> IdeasScreen(vm, ::backToMenu)
                        Page.REVIEW -> StatsScreen(vm, todoVm, reviewTodos, { reviewTodos = it }, ::backToMenu)
                        Page.SETTINGS -> SettingsScreen(
                            vm, app.preferences, onBack = ::backToMenu, openBackup = { page = Page.BACKUP },
                        )
                        Page.BACKUP -> Column(Modifier.fillMaxSize()) {
                            Box(Modifier.padding(horizontal = 12.dp)) {
                                PageHeader(Page.BACKUP.label, onBack = { page = Page.SETTINGS })
                            }
                            ExportScreen(vm)
                        }
                    }
                }
            }
        }
    }

    when (sheet) {
        Sheet.CAPTURE -> {
            val tap = rememberFirmTap()
            val tasks by vm.allTasks.collectAsStateWithLifecycle()
            val existingTags = tasks.firstOrNull { it.name.equals(draft.trim(), ignoreCase = true) }?.tags.orEmpty()
            CaptureSheet(vm, draft, draftTags ?: existingTags, running?.taskName, capture,
                onEdit = { draft = it; vm.clearCaptureResult() },
                onEditTags = { draftTags = it },
                onStart = { tap(); vm.submitCapture(draft, draftTags) },
                onClose = ::closeCapture,
            )
        }
        Sheet.MENU -> MoreSheet(onSelect = {
            reviewFromHome = false
            page = it
            sheet = null
        }, onClose = { sheet = null })
        null -> Unit
    }
    taskSessions?.let {
        val now by vm.now.collectAsStateWithLifecycle()
        TaskSessionsDialog(vm, it, now)
    }
    running?.takeIf { it.id == adjustId }?.let {
        StopOptions(vm, it, onDismiss = { adjustId = null })
    }
}

@Composable
private fun RunningShortcut(vm: AppViewModel, running: SessionWithTask, onClick: () -> Unit) {
    val now by vm.now.collectAsStateWithLifecycle()
    Surface(onClick = onClick, modifier = Modifier.widthIn(max = 584.dp).fillMaxWidth(),
        shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(7.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            Text(running.taskName, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium)
            Text(Fmt.clock(running.endAt(now) - running.startTime), style = MaterialTheme.typography.labelLarge)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "返回当前计时", Modifier.size(20.dp))
        }
    }
}

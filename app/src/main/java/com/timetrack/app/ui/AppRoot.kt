package com.timetrack.app.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.timetrack.app.R
import com.timetrack.app.service.TimerService
import com.timetrack.app.StartRequest
import com.timetrack.app.TimerWidget
import com.timetrack.app.TimeTrackApp
import com.timetrack.app.util.Fmt


private enum class Tab(val label: String, @DrawableRes val iconRes: Int) {
    TIMER("计时", R.drawable.ic_nav_timer),
    TODO("待办", R.drawable.ic_nav_todo),
    STATS("回顾", R.drawable.ic_nav_stats),
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val app = context.applicationContext as TimeTrackApp
    val vm: AppViewModel = viewModel(
        factory = AppViewModel.factory(app.repository, app.todoRepository, app.preferences),
    )
    val todoVm: TodoViewModel = viewModel(
        factory = TodoViewModel.factory(app.todoRepository),
    )

    var tab by rememberSaveable { mutableStateOf(Tab.TIMER) }
    val snackbarHostState = remember { SnackbarHostState() }
    val tap = rememberFirmTap()
    var settings by rememberSaveable { mutableStateOf(false) }
    var stopOptions by rememberSaveable { mutableStateOf(false) }
    BackHandler(settings) { settings = false }

    val running by vm.running.collectAsStateWithLifecycle()
    val recent by vm.recentTasks.collectAsStateWithLifecycle()
    val taskSessions by vm.taskSessions.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val todoMessage by todoVm.message.collectAsStateWithLifecycle()
    val undo by vm.undoAction.collectAsStateWithLifecycle()
    val deleted by todoVm.deleted.collectAsStateWithLifecycle()
    val today by vm.calendarDay.collectAsStateWithLifecycle(initialValue = vm.today())

    LaunchedEffect(today) { todoVm.refreshToday() }
    LaunchedEffect(running?.id, recent.firstOrNull()?.id) { TimerWidget.refresh(app) }
    LaunchedEffect(undo) {
        val action = undo ?: return@LaunchedEffect
        if (snackbarHostState.showSnackbar(action.label, actionLabel = "撤销",
            duration = androidx.compose.material3.SnackbarDuration.Short) == SnackbarResult.ActionPerformed
        ) vm.undo(action) else vm.clearUndo(action)
    }
    LaunchedEffect(deleted) {
        val row = deleted ?: return@LaunchedEffect
        if (snackbarHostState.showSnackbar("已删除待办", actionLabel = "撤销",
            duration = androidx.compose.material3.SnackbarDuration.Short) == SnackbarResult.ActionPerformed
        ) todoVm.restore(row) else todoVm.expireUndo(row)
    }

    // Notification is a pure projection of observed state, which keeps the
    // ViewModel free of any Context dependency.
    LaunchedEffect(running) {
        val current = running
        if (current != null) {
            TimerService.show(context, current.taskName, current.startTime, current.id)
        } else {
            TimerService.hide(context)
        }
    }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        vm.consumeMessage()
    }

    // Both view models share one host so a todo action and a timer action can
    // never stack two snackbars on top of each other.
    LaunchedEffect(todoMessage) {
        val text = todoMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        todoVm.consumeMessage()
    }

    // A launcher shortcut asks for a task to start. Consumed once so a
    // recomposition cannot start it a second time.
    val pendingStart by StartRequest.taskId.collectAsStateWithLifecycle()
    LaunchedEffect(pendingStart) {
        val taskId = pendingStart ?: return@LaunchedEffect
        StartRequest.consume()
        vm.startTaskById(taskId)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column(Modifier.navigationBarsPadding()) {
                running?.let { active ->
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text(active.taskName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(Fmt.clock((now - active.startTime).coerceAtLeast(0)),
                                    style = MaterialTheme.typography.headlineSmall)
                            }
                            TextButton(onClick = { stopOptions = true }) { Text("调整") }
                            Button(onClick = {
                                tap()
                                if (active.todoId != null) stopOptions = true else vm.stop()
                            }) { Text("停止") }
                        }
                    }
                }
                BottomBar(current = tab, onSelect = { tab = it; settings = false })
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
        ) {
            if (settings) SettingsScreen(vm, app.preferences, onBack = { settings = false })
            else when (tab) {
                Tab.TIMER -> TimerScreen(vm, openSettings = { settings = true })
                Tab.TODO -> TodoScreen(todoVm, vm)
                Tab.STATS -> StatsScreen(vm)
            }
        }
    }

    // Hosted at the app level rather than on the statistics screen, because the
    // reminder card on the timer screen opens this same editor — and because a
    // dialog should not vanish when the user switches tabs.
    taskSessions?.let { TaskSessionsDialog(vm, it, now) }
    if (stopOptions) {
        running?.let { StopOptions(vm, it, onDismiss = { stopOptions = false }) }
    }
    LaunchedEffect(running?.id) { if (running == null) stopOptions = false }

}

/**
 * The bottom bar, hand-built for one reason: Material's `NavigationBar` draws a
 * filled pill behind the selected item, and with four tabs that pill is one of
 * the largest patches of colour on the screen. A 3dp line above the icon says
 * the same thing at a fraction of the visual weight — and in an interface whose
 * only real colours are the user's task colours, that matters.
 *
 * `selectable` rather than `clickable` so the items still introduce themselves
 * to a screen reader as tabs with a selected state.
 */
@Composable
private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
            ) {
                Tab.entries.forEach { tab ->
                    val selected = tab == current
                    val tint = if (selected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .selectable(
                                selected = selected,
                                onClick = { onSelect(tab) },
                                role = Role.Tab,
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(20.dp)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(if (selected) tint else Color.Transparent),
                        )
                        Spacer(Modifier.height(6.dp))
                        Icon(
                            painter = painterResource(tab.iconRes),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = tint,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = tint,
                        )
                    }
                }
            }
        }
    }
}

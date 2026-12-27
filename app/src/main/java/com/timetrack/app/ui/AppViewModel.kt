package com.timetrack.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.timetrack.app.data.ActivityTag
import com.timetrack.app.data.DateSpan
import com.timetrack.app.data.ExportRange
import com.timetrack.app.data.Idea
import com.timetrack.app.data.Preferences
import com.timetrack.app.data.RecentClear
import com.timetrack.app.data.RenameOutcome
import com.timetrack.app.data.ReviewData
import com.timetrack.app.data.reviewWindow
import com.timetrack.app.data.SessionEdit
import com.timetrack.app.data.SessionSpan
import com.timetrack.app.data.SessionTimes
import com.timetrack.app.data.SessionWithTask
import com.timetrack.app.data.StatsMode
import com.timetrack.app.data.StatsPeriod
import com.timetrack.app.data.Task
import com.timetrack.app.data.TagNames
import com.timetrack.app.data.TaskSlice
import com.timetrack.app.data.TimeTrackRepository
import com.timetrack.app.data.Todo
import com.timetrack.app.data.TodoPeriod
import com.timetrack.app.data.TodoRepository
import com.timetrack.app.util.Exporter
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A rendered export body plus what it holds, so the toast can be specific. */
data class ExportPayload(
    val content: String,
    val sessionCount: Int,
    val todoCount: Int = 0,
)

/**
 * The stored intervals of one task on one day, i.e. what the editor is looking
 * at. Kept as a snapshot rather than a Flow because it is only ever opened from
 * a row the user tapped, and re-read explicitly after each edit.
 */
data class TaskSessionsState(
    val taskId: Long,
    val taskName: String,
    val colorArgb: Int,
    val day: LocalDate,
    val sessions: List<SessionWithTask>,
)

data class LoadedTimer(val session: SessionWithTask?)
data class TodayRecents(
    val day: LocalDate,
    val times: Map<Long, Long>,
    val lastSessionId: Long?,
    val totalMillis: Long,
)

sealed interface CaptureStatus {
    data object Editing : CaptureStatus
    data object Saving : CaptureStatus
    data object Started : CaptureStatus
    data class Failed(val reason: String) : CaptureStatus
}

/** Coordinates timer actions, date selection, and the visible review. */
class AppViewModel(
    private val repo: TimeTrackRepository,
    private val todoRepo: TodoRepository,
    private val preferences: Preferences,
) : ViewModel() {

    /** Re-emits once per second, aligned to the wall-clock second boundary so the
     *  running display never looks like it skipped or repeated a second. */
    val now = flow {
        while (true) {
            val tick = System.currentTimeMillis()
            emit(tick)
            delay((1_000L - tick % 1_000L).coerceAtLeast(1L))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), System.currentTimeMillis())

    /** Null until Room has reported whether or not a timer is running. */
    val running: StateFlow<LoadedTimer?> = repo.observeRunningSession()
        .onStart { repo.stopRunning(onlyIfExpired = true) }
        .map { LoadedTimer(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * The running interval once it has been going long enough to look forgotten,
     * else null.
     *
     * Read from observed state rather than driven by an alarm, on purpose. The
     * whole notification design is "zero wakeups", and an exact alarm would need
     * SCHEDULE_EXACT_ALARM on Android 12+ — a permission the user has to grant
     * from system settings. The cost is honest and worth stating: this reminder
     * is only seen when the app is opened. The persistent notification is the
     * reminder that works the rest of the time.
     */
    val longRunning: StateFlow<SessionWithTask?> =
        combine(running, now, preferences.reminder) { current, stamp, minutes ->
            current?.session?.takeIf {
                minutes > 0 && SessionTimes.isProbablyForgotten(it.startTime, stamp, minutes * 60_000L)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val recentTasks: StateFlow<List<Task>> = repo.observeRecentTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val ideas = repo.observeIdeas().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val tags = repo.observeTags().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val requestedTag = MutableStateFlow<String?>(null)
    val reviewTag = combine(requestedTag, tags) { key, catalog ->
        key?.takeIf { value -> catalog.any { it.tagKey == value } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun filterReviewBy(tag: ActivityTag?) {
        requestedTag.value = tag?.tagKey
    }

    fun createTag(name: String, finished: (String) -> Unit) = write("新建标签失败") {
        finished(repo.createTag(name))
    }

    fun renameTag(tag: ActivityTag, name: String) = write("重命名标签失败") {
        repo.renameTag(tag, name)
        if (requestedTag.value == tag.tagKey) requestedTag.value = TagNames.key(name)
    }

    fun deleteTag(tag: ActivityTag) = write("删除标签失败") {
        repo.deleteTag(tag)
        if (requestedTag.value == tag.tagKey) requestedTag.value = null
    }

    fun saveIdea(id: Long?, content: String, finished: (Boolean) -> Unit) = write("保存想法失败") {
        var saved = false
        try {
            repo.saveIdea(id, content)
            saved = true
        } finally {
            finished(saved)
        }
    }

    fun deleteIdea(idea: Idea) = write("删除想法失败") {
        if (repo.deleteIdea(idea)) {
            _undo.value = UndoAction("已删除想法") { repo.restoreIdea(idea); true }
        }
    }

    private val _statsDate = MutableStateFlow(repo.today())
    val statsDate: StateFlow<LocalDate> = _statsDate.asStateFlow()

    private val _statsMode = MutableStateFlow(StatsMode.DAY)
    val statsMode: StateFlow<StatsMode> = _statsMode.asStateFlow()

    private val selectedRange = MutableStateFlow<DateSpan?>(null)
    val customRange = selectedRange.asStateFlow()
    private val followsToday = MutableStateFlow(true)
    val calendarDay = now.map { repo.today() }.distinctUntilChanged()
    val reviewDates = combine(_statsDate, _statsMode, selectedRange, calendarDay, followsToday) { date, mode, custom, today, follows ->
        reviewWindow(mode, if (follows) today else date, today, custom)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), reviewWindow(StatsMode.DAY, repo.today(), repo.today(), null))

    @OptIn(ExperimentalCoroutinesApi::class)
    val review: StateFlow<ReviewData?> = reviewDates.flatMapLatest { window ->
        combine(repo.observeRecords(window.previous.start, window.current.until), now) { rows, stamp ->
            val hasLive = rows.any { it.endTime == null }
            Triple(window, rows, if (hasLive) stamp else null)
        }.distinctUntilChanged().combine(reviewTag) { data, tag -> data to tag }.mapLatest { (data, tag) ->
            val (dates, rows, stamp) = data
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                repo.reviewFrom(rows, dates, stamp ?: System.currentTimeMillis(), tag)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val todayRecents: StateFlow<TodayRecents?> = calendarDay.flatMapLatest { day ->
        combine(repo.observeRecords(day, day.plusDays(1)), now, preferences.recentClear) { rows, stamp, clear ->
            val cutoff = clear?.takeIf { it.day == day }?.lastSessionId ?: 0L
            val shown = rows.filter { it.id > cutoff }.sortedWith(compareByDescending<SessionWithTask> { it.startTime }.thenByDescending { it.id })
            val totals = repo.dayFrom(shown, day, stamp).slices.associate { it.taskId to it.millis }
            val totalMillis = if (shown.size == rows.size) totals.values.sum()
                else repo.dayFrom(rows, day, stamp).slices.sumOf { it.millis }
            TodayRecents(day, shown.map { it.taskId }.distinct().associateWith { totals[it] ?: 0L },
                shown.maxOfOrNull { it.id }, totalMillis)
        }.distinctUntilChanged()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val frequentDays = calendarDay.flatMapLatest { day ->
        val first = repo.startOfDay(day.minusDays(14))
        val end = repo.startOfDay(day)
        repo.observeRecords(day.minusDays(14), day).map { rows ->
            rows.filter { it.startTime in first until end && (it.endTime == null || it.endTime > it.startTime) }
                .groupBy { it.taskId }
                .mapValues { (_, sessions) -> sessions.map { repo.localDayOf(it.startTime) }.distinct().size }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun clearTodayRecents(snapshot: TodayRecents) {
        val through = snapshot.lastSessionId ?: return
        if (snapshot.day != repo.today()) return
        val before = preferences.recentClear.value
        if (before?.day == snapshot.day && before.lastSessionId >= through) return
        val cleared = RecentClear(snapshot.day, through)
        preferences.setRecentClear(cleared)
        _undo.value = UndoAction("已清理今日列表") {
            if (preferences.recentClear.value != cleared) false
            else {
                preferences.setRecentClear(before)
                true
            }
        }
    }

    fun todoHistory(span: DateSpan, includeWeeks: Boolean) = todoRepo.observeReview(span, includeWeeks)

    fun reviewMarks(span: DateSpan, todos: Boolean, includeWeeks: Boolean) = if (todos) {
        todoRepo.observeReview(span, includeWeeks).map { rows ->
            rows.map { TodoPeriod.parse(it.scope, it.periodKey) }.toSet()
        }
    } else {
        repo.observeRecords(span.start, span.until).map { rows ->
            val now = System.currentTimeMillis()
            buildSet {
                rows.forEach { row ->
                    val end = minOf(row.endTime ?: now, repo.startOfDay(span.until))
                    val first = maxOf(row.startTime, repo.startOfDay(span.start))
                    if (end > first) {
                        var day = repo.localDayOf(first)
                        val last = repo.localDayOf(end - 1)
                        while (day <= last) {
                            add(day)
                            day = day.plusDays(1)
                        }
                    }
                }
            }
        }
    }

    val todoTime = repo.observeTodoTime().stateIn(viewModelScope, SharingStarted.WhileSubscribed(), emptyMap())

    fun currentDate(): LocalDate = if (followsToday.value) repo.today() else _statsDate.value

    fun chooseDate(date: LocalDate) {
        selectedRange.value = null
        followsToday.value = date == repo.today()
        _statsDate.value = date.coerceAtMost(repo.today())
    }

    fun chooseRange(start: LocalDate, end: LocalDate) {
        selectedRange.value = DateSpan(start, end.plusDays(1))
    }

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val editLock = Mutex()
    private val _undo = MutableStateFlow<UndoAction?>(null)
    val undoAction = _undo.asStateFlow()

    data class UndoAction(val label: String, val apply: suspend () -> Boolean)

    private fun write(failure: String, action: suspend () -> Unit) {
        viewModelScope.launch {
            editLock.withLock {
                try { action() }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { _message.value = "$failure：${e.message ?: "未知错误"}" }
            }
        }
    }

    fun undo(action: UndoAction) = write("撤销失败") {
        if (_undo.value === action) {
            _undo.value = null
            if (!action.apply()) _message.value = "记录已变化，无法撤销"
        }
    }

    fun clearUndo(action: UndoAction) { if (_undo.value === action) _undo.value = null }

    private val _capture = MutableStateFlow<CaptureStatus>(CaptureStatus.Editing)
    val capture = _capture.asStateFlow()

    fun submitCapture(rawName: String, tags: String?) {
        if (rawName.isBlank() || _capture.value == CaptureStatus.Saving) return
        _capture.value = CaptureStatus.Saving
        viewModelScope.launch {
            editLock.withLock {
                _capture.value = try {
                    changeTimer(name = rawName, tags = tags)
                    CaptureStatus.Started
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    CaptureStatus.Failed(e.message ?: "无法开始计时")
                }
            }
        }
    }

    fun clearCaptureResult() {
        if (_capture.value != CaptureStatus.Saving) _capture.value = CaptureStatus.Editing
    }

    fun startExisting(task: Task, ago: Int = 0, onStarted: () -> Unit) =
        startTimer(id = task.id, ago = ago, onStarted = onStarted)
    fun startTaskById(taskId: Long) = startTimer(id = taskId)
    fun startTodo(todo: Todo) = startTimer(name = todo.title, todoId = todo.id)

    private fun startTimer(
        name: String? = null,
        id: Long? = null,
        ago: Int = 0,
        todoId: Long? = null,
        onStarted: () -> Unit = {},
    ) = write("无法开始计时") {
        changeTimer(name, id, ago, todoId)
        onStarted()
    }

    private suspend fun changeTimer(name: String? = null, id: Long? = null, ago: Int = 0, todoId: Long? = null, tags: String? = null) {
        val change = repo.changeTimer(name, id, ago, todoId, tags) ?: return
        _undo.value = if (change.before != null) {
            UndoAction("已切换任务") { repo.undoTimer(change) }
        } else null
    }

    fun stop(ago: Int = 0, completeTodo: Boolean = false) = write("停止失败") {
        val change = repo.endTimer(ago, completeTodo) ?: return@write
        val label = if (change.completed != null) "已停止计时并完成待办" else "已停止计时"
        _undo.value = UndoAction(label) { repo.undoTimer(change) }
    }

    fun setStatsMode(mode: StatsMode) {
        selectedRange.value = null
        _statsMode.value = mode
    }

    /**
     * Steps one period of the current mode.
     *
     * Won't step past the period that contains today: the future holds no
     * records, so a comparator with nothing in it would be noise. The whole
     * current period counts as reachable, which is why this compares period
     * starts rather than the raw date.
     */
    fun shiftPeriod(units: Long) {
        val mode = _statsMode.value
        val next = StatsPeriod.shift(mode, currentDate(), units)
        val currentPeriodOfToday = StatsPeriod.bounds(mode, repo.today()).first
        if (!StatsPeriod.bounds(mode, next).first.isAfter(currentPeriodOfToday)) {
            chooseDate(next)
        }
    }

    fun isAtCurrentPeriod(): Boolean {
        val mode = _statsMode.value
        return StatsPeriod.bounds(mode, currentDate()).first ==
            StatsPeriod.bounds(mode, repo.today()).first
    }

    fun goToToday() {
        chooseDate(repo.today())
    }

    fun consumeMessage() {
        _message.value = null
    }

    /**
     * The CSV holds one row per tracked interval, so it never carries todos.
     * The JSON is the backup format, and a backup that silently omitted the todo
     * lists would not be one — so todos are always exported in full, and the
     * range affects only the tracking records. The export screen says so.
     */
    suspend fun renderExport(range: ExportRange, asCsv: Boolean): ExportPayload {
        val rows = repo.exportRows(range)
        if (asCsv) {
            return ExportPayload(content = Exporter.csv(rows), sessionCount = rows.size)
        }
        val todos = todoRepo.getAll()
        return ExportPayload(
            content = Exporter.json(rows, todos = todos),
            sessionCount = rows.size,
            todoCount = todos.size,
        )
    }

    // ---------- correcting what was recorded ----------

    private val _taskSessions = MutableStateFlow<TaskSessionsState?>(null)
    val taskSessions: StateFlow<TaskSessionsState?> = _taskSessions.asStateFlow()

    /** Every task including archived ones, so an archived task can come back. */
    val allTasks: StateFlow<List<Task>> = repo.observeAllTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Opens the editor for a task as it appears on the statistics screen's day. */
    fun openTaskSessions(slice: TaskSlice, day: LocalDate) {
        openTaskSessions(slice.taskId, slice.name, slice.colorArgb, day)
    }

    private fun openTaskSessions(taskId: Long, name: String, colorArgb: Int, day: LocalDate) {
        viewModelScope.launch {
            _taskSessions.value = TaskSessionsState(
                taskId = taskId,
                taskName = name,
                colorArgb = colorArgb,
                day = day,
                sessions = repo.sessionsOfTaskOnDay(taskId, day),
            )
        }
    }

    fun closeTaskSessions() {
        _taskSessions.value = null
    }

    private suspend fun reloadTaskSessions() {
        val current = _taskSessions.value ?: return
        _taskSessions.value = current.copy(
            sessions = repo.sessionsOfTaskOnDay(current.taskId, current.day),
        )
    }

    val editError = MutableStateFlow<String?>(null)

    fun saveRecord(name: String, edit: SessionEdit, id: Long?, taskId: Long?, initial: SessionSpan, finished: () -> Unit) {
        viewModelScope.launch {
            editLock.withLock {
                try {
                    if (id == null) repo.addRecord(name, edit, taskId, initial) else repo.editRecord(id, edit, initial.endTime)
                    reloadTaskSessions()
                    finished()
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { editError.value = e.message ?: "保存失败" }
            }
        }
    }

    fun deleteSession(sessionId: Long) = write("删除失败") {
        val row = repo.deleteWithUndo(sessionId) ?: return@write
        reloadTaskSessions()
        _undo.value = UndoAction("已删除记录") {
            repo.restoreSession(row).also { if (it) reloadTaskSessions() }
        }
    }

    fun updateAppearance(task: Task, pin: Boolean, category: String, symbol: String, color: Int, goal: Int) =
        write("无法更新任务") { repo.updateAppearance(task.id, pin, category, symbol, color, goal) }

    fun wallTime(millis: Long) = repo.wallTime(millis)
    fun preview(edit: SessionEdit, start: Long?, end: Long?) = repo.preview(edit, start, end)
    fun dayStart(date: LocalDate) = repo.startOfDay(date)
    fun recordsOn(date: LocalDate) = repo.observeRecords(date, date.plusDays(1))
    fun updateTags(task: Task, tags: String) = write("无法更新标签") { repo.updateTags(task.id, tags) }

    // ---------- managing tasks ----------

    fun renameTask(task: Task, newName: String) {
        viewModelScope.launch {
            runCatching { repo.renameTask(task.id, newName) }
                .onSuccess { outcome ->
                    _message.value = when (outcome) {
                        RenameOutcome.MERGED -> "已合并到「${newName.trim()}」"
                        RenameOutcome.RENAMED -> "已重命名为「${newName.trim()}」"
                    }
                }
                .onFailure { _message.value = "重命名失败：${it.message ?: "未知错误"}" }
        }
    }

    fun setTaskArchived(task: Task, archived: Boolean) = write("操作失败") {
        repo.setTaskArchived(task.id, archived)
        if (archived) _undo.value = UndoAction("已归档 ${task.name}") {
            repo.setTaskArchived(task.id, false)
            true
        }
    }

    fun today(): LocalDate = repo.today()

    companion object {
        fun factory(
            repo: TimeTrackRepository,
            todoRepo: TodoRepository,
            preferences: Preferences,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { AppViewModel(repo, todoRepo, preferences) }
        }
    }
}

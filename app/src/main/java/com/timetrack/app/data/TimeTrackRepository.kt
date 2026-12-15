package com.timetrack.app.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class TimerChange(
    val before: Session?,
    val after: Session?,
    val ended: Session?,
    val completed: Pair<Todo, Long>? = null,
)

/**
 * Single entry point for all tracking operations.
 *
 * Concurrency rule enforced here: at most one session has `endTime == null`.
 * Starting anything always closes whatever was running, inside the same
 * transaction, so a crash mid-switch cannot leave two intervals open.
 */
class TimeTrackRepository(
    private val db: TimeTrackDatabase,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.dao()

    fun observeRunningSession(): Flow<SessionWithTask?> = dao.observeRunningSession()

    fun observeRecentTasks(limit: Int = 12): Flow<List<Task>> = dao.observeRecentTasks(limit)

    fun observeTodoTime(): Flow<Map<Long, Long>> = dao.observeTodoMillis().map { rows ->
        rows.associate { it.todoId to it.millis }
    }

    fun observeRecords(from: LocalDate, until: LocalDate): Flow<List<SessionWithTask>> =
        dao.observeOverlapping(startOfDay(from), startOfDay(until))

    fun dayFrom(rows: List<SessionWithTask>, day: LocalDate, now: Long): DayStat {
        val start = startOfDay(day)
        val end = startOfDay(day.plusDays(1))
        val slices = StatsCalculator.aggregate(rows, start, end, now)
        return DayStat(start, slices.sumOf { it.millis },
            StatsCalculator.contributingIntervals(rows, start, end, now), slices)
    }

    fun reviewFrom(rows: List<SessionWithTask>, window: ReviewWindow, now: Long): ReviewData {
        fun slices(span: DateSpan, cutoff: Long = startOfDay(span.until)) =
            StatsCalculator.aggregate(rows, startOfDay(span.start), cutoff, now)

        val current = slices(window.current)
        val previous = window.previous
        val beforeEnd = if (window.compareThroughCurrentTime) {
            val local = Instant.ofEpochMilli(now).atZone(zone)
            previous.until.minusDays(1).atTime(local.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
        } else startOfDay(previous.until)
        val categories = rows.associate { it.taskId to it.category.ifBlank { "未分类" } }
        val start = startOfDay(window.current.start)
        val end = minOf(now, startOfDay(window.current.until))
        val matching = rows.filter { it.startTime < end && (it.endTime ?: now) > start }
        val totals = current.groupBy { categories[it.taskId] ?: "未分类" }.map { (name, tasks) ->
            name to tasks.sumOf { it.millis }
        }.sortedByDescending { it.second }
        val series = distributeByDay(matching, window.current, now)
        return ReviewData(window, current, slices(previous, beforeEnd), matching, series, totals)
    }

    private fun distributeByDay(rows: List<SessionWithTask>, span: DateSpan, now: Long): List<Pair<LocalDate, Long>> {
        val bucketDays = ((span.days + 365) / 366).coerceAtLeast(1)
        val totals = LongArray(((span.days + bucketDays - 1) / bucketDays).toInt())
        val end = minOf(now, startOfDay(span.until))
        val start = startOfDay(span.start)
        for (row in rows) {
            var cursor = maxOf(start, row.startTime)
            val stop = minOf(end, row.endTime ?: now)
            while (cursor < stop) {
                val date = localDayOf(cursor)
                val index = (java.time.temporal.ChronoUnit.DAYS.between(span.start, date) / bucketDays).toInt()
                val limit = minOf(stop, startOfDay(span.start.plusDays((index + 1) * bucketDays)))
                totals[index] += limit - cursor
                cursor = limit
            }
        }
        return totals.mapIndexed { index, millis -> span.start.plusDays(index * bucketDays) to millis }
    }

    suspend fun changeTimer(name: String? = null, id: Long? = null, agoMinutes: Int = 0, todoId: Long? = null): TimerChange? =
        db.withTransaction {
            val now = clock()
            require(agoMinutes in 0..1440)
            if (todoId != null) require(db.todoDao().get(todoId) != null) { "待办已不存在" }
            val existing = if (id != null) {
                dao.getTask(id) ?: error("任务已不存在")
            } else {
                val title = requireNotNull(name).trim()
                require(title.isNotEmpty()) { "请输入任务名称" }
                dao.findTaskByName(title) ?: Task(
                    name = title, colorArgb = colorFor(title), createdAt = now, lastUsedAt = now,
                ).let { it.copy(id = dao.insertTask(it)) }
            }
            val before = dao.getRunningSession()
            if (before?.taskId == existing.id && before.todoId == todoId) return@withTransaction null
            val start = now - agoMinutes * 60_000L
            if (agoMinutes > 0) {
                val conflict = dao.getSessionsOverlapping(start, now).firstOrNull { it.endTime != null }
                require(conflict == null) { "与「${conflict?.taskName}」的记录重叠" }
                require(before == null || start >= before.startTime) { "所选时间早于当前任务开始时间" }
            }
            dao.closeRunningSessions(start)
            dao.updateTask(existing.copy(lastUsedAt = now, archived = false))
            val open = Session(taskId = existing.id, startTime = start, todoId = todoId)
            TimerChange(before, open.copy(id = dao.insertSession(open)),
                before?.copy(endTime = start.coerceAtLeast(before.startTime)))
        }

    suspend fun endTimer(agoMinutes: Int = 0, completeTodo: Boolean = false): TimerChange? = db.withTransaction {
        val open = dao.getRunningSession() ?: return@withTransaction null
        val end = clock() - agoMinutes * 60_000L
        require(agoMinutes == 0 || end > open.startTime) { "结束时间必须晚于开始时间" }
        val closed = open.copy(endTime = end.coerceAtLeast(open.startTime))
        dao.updateSession(closed)
        val todo = if (completeTodo) open.todoId?.let { db.todoDao().get(it) } else null
        val completion = todo?.takeIf { it.doneAt == null }?.let {
            val stamp = clock()
            db.todoDao().setDoneAt(it.id, stamp)
            it to stamp
        }
        TimerChange(open, null, closed, completion)
    }

    suspend fun undoTimer(change: TimerChange): Boolean = db.withTransaction {
        if (dao.getRunningSession() != change.after ||
            change.ended?.let { dao.getSession(it.id) != it } == true
        ) return@withTransaction false
        change.completed?.let { (todo, stamp) ->
            if (db.todoDao().get(todo.id)?.doneAt != stamp) return@withTransaction false
            db.todoDao().setDoneAt(todo.id, todo.doneAt)
        }
        change.after?.let { dao.deleteSession(it.id) }
        change.before?.let { dao.updateSession(it) }
        true
    }

    suspend fun deleteWithUndo(sessionId: Long): Session? = db.withTransaction {
        val row = dao.getSession(sessionId) ?: return@withTransaction null
        dao.deleteSession(sessionId)
        row
    }

    suspend fun restoreSession(row: Session): Boolean = db.withTransaction {
        if (dao.getTask(row.taskId) == null || dao.getSession(row.id) != null ||
            (row.endTime == null && dao.getRunningSession() != null)
        ) return@withTransaction false
        dao.insertSession(row)
        true
    }

    suspend fun updateAppearance(id: Long, pin: Boolean, category: String, tags: String, symbol: String, color: Int, goal: Int) =
        db.withTransaction {
            val task = dao.getTask(id) ?: return@withTransaction
            dao.updateTask(task.copy(
                pinnedAt = if (pin) task.pinnedAt.takeIf { it > 0 } ?: clock() else 0,
                category = category.trim(), tags = tags.split(',', '，').map(String::trim).filter(String::isNotBlank).distinct().joinToString(", "),
                symbol = symbol, colorArgb = color, dailyGoalMinutes = goal,
            ))
        }

    fun wallTime(millis: Long) = WallTime(localDayOf(millis), SessionTimes.minutesOf(millis, zone))

    fun preview(edit: SessionEdit, start: Long?, end: Long?): SessionSpan? =
        SessionTimes.resolve(edit, zone, start, end)

    suspend fun editRecord(id: Long, edit: SessionEdit, openEnd: Long?) = db.withTransaction {
        val old = dao.getSession(id) ?: error("这段记录已不存在")
        val end = old.endTime ?: openEnd
        val span = preview(edit, old.startTime, end) ?: error("结束时间必须晚于开始时间")
        val revised = old.copy(startTime = span.startTime, endTime = span.endTime)
        if (revised != old) {
            validateSpan(span, id)
            dao.updateSession(revised)
        }
    }

    suspend fun addRecord(name: String, edit: SessionEdit, taskId: Long? = null) = db.withTransaction {
        val span = preview(edit, null, null) ?: error("结束时间必须晚于开始时间")
        validateSpan(span, null)
        val title = name.trim()
        val existing = if (taskId != null) dao.getTask(taskId) ?: error("任务已不存在") else dao.findTaskByName(title)
        require(existing != null || title.isNotEmpty()) { "请输入任务名称" }
        val now = clock()
        val id = existing?.id ?: dao.insertTask(Task(name = title, colorArgb = colorFor(title), createdAt = now, lastUsedAt = now))
        dao.insertSession(Session(taskId = id, startTime = span.startTime, endTime = span.endTime))
    }

    private suspend fun validateSpan(span: SessionSpan, exclude: Long?) {
        require(span.endTime <= clock()) { "不能记录未来时间" }
        val conflict = dao.getSessionsOverlapping(span.startTime, span.endTime).firstOrNull {
            it.id != exclude && (it.endTime ?: clock()) > maxOf(it.startTime, span.startTime)
        }
        require(conflict == null) {
            "与「${conflict?.taskName}」的记录（${conflict?.let { com.timetrack.app.util.Fmt.dateTime(it.startTime, zone) }} 开始）重叠"
        }
    }

    /** Stops tracking and returns the finished duration in millis, or null if nothing ran. */
    suspend fun stopRunning(expectedId: Long? = null): Long? = db.withTransaction {
        val running = dao.getRunningSession() ?: return@withTransaction null
        if (expectedId != null && running.id != expectedId) return@withTransaction null
        // Guard against a clock that moved backwards (NTP correction / timezone edit).
        val stamp = clock().coerceAtLeast(running.startTime)
        dao.closeRunningSessions(stamp)
        stamp - running.startTime
    }

    suspend fun exportRows(range: ExportRange): List<ExportRow> {
        val nowMs = clock()
        val sessions = if (range == ExportRange.ALL) {
            dao.getAllSessions()
        } else {
            val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
            val backDays = when (range) {
                ExportRange.TODAY -> 0L
                ExportRange.LAST_7_DAYS -> 6L
                ExportRange.LAST_30_DAYS -> 29L
                ExportRange.ALL -> 0L
            }
            dao.getSessionsOverlapping(
                since = startOfDay(today.minusDays(backDays)),
                until = startOfDay(today.plusDays(1)),
            )
        }
        return sessions.map { s ->
            ExportRow(
                taskName = s.taskName,
                startTime = s.startTime,
                endTime = s.endTime,
                durationMillis = (s.endTime ?: nowMs).coerceAtLeast(s.startTime) - s.startTime,
                running = s.endTime == null,
            )
        }
    }

    suspend fun hasAnyData(): Boolean = dao.sessionCount() > 0

    fun startOfDay(date: LocalDate): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli()

    fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(zone).toLocalDate()

    // ---------- correcting what was recorded ----------

    /**
     * The stored intervals of one task on one local day, for the editor.
     *
     * Uses overlap rather than containment, so an interval spanning midnight can
     * be reached from either of the days it touches — the same rule the day
     * statistics use.
     */
    suspend fun sessionsOfTaskOnDay(taskId: Long, date: LocalDate): List<SessionWithTask> =
        dao.getTaskSessionsOverlapping(
            taskId = taskId,
            since = startOfDay(date),
            until = startOfDay(date.plusDays(1)),
        )

    fun localDayOf(millis: Long): LocalDate = SessionTimes.dayOf(millis, zone)

    // ---------- managing tasks ----------

    /** Every task including archived ones, so an archived task can come back. */
    fun observeAllTasks(): Flow<List<Task>> = dao.observeAllTasks()

    /**
     * Renames a task, merging into an existing one when the new name is taken.
     *
     * `tasks.name` is unique, so a rename onto an occupied name cannot just
     * update the row. Merging is the honest answer, and it is what repairs a
     * statistics list sprayed with `写周报` / `写周报 ` / `写周报2`: the intervals
     * move to the surviving task and the duplicate is archived rather than
     * deleted, so no report loses history to a missing row.
     */
    suspend fun renameTask(taskId: Long, rawName: String): RenameOutcome = db.withTransaction {
        val name = rawName.trim()
        require(name.isNotEmpty()) { "任务名不能为空" }
        val task = dao.getTask(taskId) ?: error("任务不存在")
        if (task.name == name) return@withTransaction RenameOutcome.RENAMED

        val clash = dao.findTaskByName(name)
        if (clash == null || clash.id == taskId) {
            dao.updateTask(task.copy(name = name))
            RenameOutcome.RENAMED
        } else {
            val stamp = clock()
            dao.reassignSessions(fromTaskId = taskId, toTaskId = clash.id)
            dao.updateTask(clash.copy(archived = false, lastUsedAt = stamp))
            dao.updateTask(task.copy(archived = true))
            RenameOutcome.MERGED
        }
    }

    /**
     * Tasks are archived, never deleted: statistics join on `taskId`, so a
     * deleted task would silently drop its history out of every report.
     */
    suspend fun setTaskArchived(taskId: Long, archived: Boolean) {
        val task = dao.getTask(taskId) ?: return
        dao.updateTask(task.copy(archived = archived))
    }

    companion object {
        /** Stable, readable palette. A task keeps its colour forever via its name hash. */
        private val PALETTE = intArrayOf(
            0xFF4C8DFF.toInt(),
            0xFF23C16B.toInt(),
            0xFFFFA53D.toInt(),
            0xFFE5484D.toInt(),
            0xFF8E6BF0.toInt(),
            0xFF12B5CB.toInt(),
            0xFFFFC53D.toInt(),
            0xFFFF6B9D.toInt(),
            0xFF6E7B8B.toInt(),
            0xFF8FA31E.toInt(),
        )

        fun colorFor(seed: String): Int {
            val h = seed.hashCode() % PALETTE.size
            return PALETTE[if (h < 0) h + PALETTE.size else h]
        }
    }
}

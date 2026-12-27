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
    val nextDay: Session? = null,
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
    private val tagDao = db.tagDao()

    fun observeRunningSession(): Flow<SessionWithTask?> = dao.observeRunningSession()

    fun observeRecentTasks(limit: Int = 12): Flow<List<Task>> = dao.observeRecentTasks(limit)

    fun observeTags() = tagDao.observeAll()

    suspend fun createTag(name: String): String = db.withTransaction {
        require(TagNames.valid(name)) { "标签名称不能为空或包含逗号" }
        tagDao.register(listOf(name)).getValue(TagNames.key(name))
    }

    suspend fun renameTag(tag: ActivityTag, name: String) = db.withTransaction {
        require(TagNames.valid(name)) { "标签名称不能为空或包含逗号" }
        val key = TagNames.key(name)
        require(tagDao.getAll().none { it.tagKey == key && it.tagKey != tag.tagKey }) { "已有同名标签" }
        check(tagDao.rename(tag.tagKey, key, name.trim()) > 0) { "标签已不存在" }
        replaceTagAssignments(tag.tagKey, name.trim())
    }

    suspend fun deleteTag(tag: ActivityTag) = db.withTransaction {
        if (tagDao.delete(tag.tagKey) > 0) replaceTagAssignments(tag.tagKey, null)
    }

    private suspend fun replaceTagAssignments(key: String, replacement: String?) {
        for (task in dao.getAllTasks()) {
            val names = TagNames.parse(task.tags)
            if (names.none { TagNames.key(it) == key }) continue
            val tags = names.mapNotNull { if (TagNames.key(it) == key) replacement else it }
            dao.setTags(task.id, TagNames.encode(tags))
        }
    }

    private suspend fun registeredTags(raw: String): String {
        val names = TagNames.parse(raw)
        if (names.isEmpty()) return ""
        val known = tagDao.register(names)
        return TagNames.encode(names.mapNotNull { known[TagNames.key(it)] })
    }

    fun observeIdeas() = db.ideaDao().observeAll()

    suspend fun saveIdea(id: Long?, rawContent: String) {
        val content = rawContent.trim()
        require(content.isNotEmpty()) { "请输入想法" }
        val now = clock()
        val ideas = db.ideaDao()
        if (id == null) ideas.insert(Idea(content = content, createdAt = now, updatedAt = now))
        else check(ideas.edit(id, content, now) > 0) { "这条想法已不存在" }
    }

    suspend fun deleteIdea(idea: Idea): Boolean = db.ideaDao().delete(idea.id) > 0

    suspend fun restoreIdea(idea: Idea) = db.ideaDao().insert(idea)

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

    fun reviewFrom(rows: List<SessionWithTask>, window: ReviewWindow, now: Long, tagKey: String? = null): ReviewData {
        val visible = if (tagKey == null) rows else rows.filter { row ->
            TagNames.parse(row.tags).any { TagNames.key(it) == tagKey }
        }
        fun slices(span: DateSpan, cutoff: Long = startOfDay(span.until)) =
            StatsCalculator.aggregate(visible, startOfDay(span.start), cutoff, now)

        val current = slices(window.current)
        val previous = window.previous
        val beforeEnd = if (window.compareThroughCurrentTime) {
            val local = Instant.ofEpochMilli(now).atZone(zone)
            previous.until.minusDays(1).atTime(local.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
        } else startOfDay(previous.until)
        val categories = rows.associate { it.taskId to it.category.ifBlank { "未分类" } }
        val start = startOfDay(window.current.start)
        val end = minOf(now, startOfDay(window.current.until))
        val matching = visible.filter { it.startTime < end && it.endAt(now) > start }
        val totals = current.groupBy { categories[it.taskId] ?: "未分类" }.map { (name, tasks) ->
            name to tasks.sumOf { it.millis }
        }.sortedByDescending { it.second }
        val series = distributeByDay(matching, window.current, now)
        val dayRecords = if (tagKey == null) matching else rows.filter { it.startTime < end && it.endAt(now) > start }
        return ReviewData(window, current, slices(previous, beforeEnd), matching, series, totals, tagKey, dayRecords)
    }

    private fun distributeByDay(rows: List<SessionWithTask>, span: DateSpan, now: Long): List<Pair<LocalDate, Long>> {
        val bucketDays = ((span.days + 365) / 366).coerceAtLeast(1)
        val totals = LongArray(((span.days + bucketDays - 1) / bucketDays).toInt())
        val end = minOf(now, startOfDay(span.until))
        val start = startOfDay(span.start)
        for (row in rows) {
            var cursor = maxOf(start, row.startTime)
            val stop = minOf(end, row.endAt(now))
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

    suspend fun changeTimer(
        name: String? = null,
        id: Long? = null,
        agoMinutes: Int = 0,
        todoId: Long? = null,
        tags: String? = null,
    ): TimerChange? =
        db.withTransaction {
            val now = clock()
            require(agoMinutes in 0 until SessionTimes.MAX_TIMER_MINUTES) { "最多回溯 119 分钟" }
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
            val running = dao.getRunningSession()
            val before = if (running != null && now >= running.startTime + SessionTimes.MAX_TIMER_MILLIS) {
                closeTimer(running, now)
                null
            } else running
            val selectedTags = tags?.let { registeredTags(it) } ?: existing.tags
            if (before?.taskId == existing.id && before.todoId == todoId) {
                if (selectedTags != existing.tags) dao.setTags(existing.id, selectedTags)
                return@withTransaction null
            }
            val start = now - agoMinutes * 60_000L
            if (agoMinutes > 0) {
                val conflict = dao.getSessionsOverlapping(start, now).firstOrNull { it.endTime != null }
                require(conflict == null) { "与「${conflict?.taskName}」的记录重叠" }
                require(before == null || start >= before.startTime) { "所选时间早于当前任务开始时间" }
            }
            val closed = before?.let { closeTimer(it, start) }
            dao.updateTask(existing.copy(lastUsedAt = now, archived = false, tags = selectedTags))
            val open = Session(taskId = existing.id, startTime = start, todoId = todoId)
            TimerChange(before, open.copy(id = dao.insertSession(open)), closed?.first, nextDay = closed?.second)
        }

    suspend fun endTimer(agoMinutes: Int = 0, completeTodo: Boolean = false): TimerChange? = db.withTransaction {
        val open = dao.getRunningSession() ?: return@withTransaction null
        val end = clock() - agoMinutes * 60_000L
        require(agoMinutes == 0 || end > open.startTime) { "结束时间必须晚于开始时间" }
        val (closed, nextDay) = closeTimer(open, end)
        val todo = if (completeTodo) open.todoId?.let { db.todoDao().get(it) } else null
        val completion = todo?.takeIf { it.doneAt == null }?.let {
            val stamp = clock()
            db.todoDao().setDoneAt(it.id, stamp)
            it to stamp
        }
        TimerChange(open, null, closed, completion, nextDay)
    }

    private suspend fun closeTimer(open: Session, requestedEnd: Long): Pair<Session, Session?> {
        val end = SessionTimes.timerEnd(open.startTime, requestedEnd)
        val midnight = SessionTimes.nextMidnight(open.startTime, zone)
        val first = open.copy(endTime = minOf(end, midnight))
        dao.updateSession(first)
        val nextDay = if (midnight < end) {
            val row = open.copy(id = 0, startTime = midnight, endTime = end)
            row.copy(id = dao.insertSession(row))
        } else null
        return first to nextDay
    }

    suspend fun undoTimer(change: TimerChange): Boolean = db.withTransaction {
        if (dao.getRunningSession() != change.after ||
            change.ended?.let { dao.getSession(it.id) != it } == true ||
            change.nextDay?.let { dao.getSession(it.id) != it } == true ||
            change.before?.let { clock() >= it.startTime + SessionTimes.MAX_TIMER_MILLIS } == true
        ) return@withTransaction false
        change.completed?.let { (todo, stamp) ->
            if (db.todoDao().get(todo.id)?.doneAt != stamp) return@withTransaction false
            db.todoDao().setDoneAt(todo.id, todo.doneAt)
        }
        change.after?.let { dao.deleteSession(it.id) }
        change.nextDay?.let { dao.deleteSession(it.id) }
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
        if (row.endTime == null && clock() >= row.startTime + SessionTimes.MAX_TIMER_MILLIS) {
            closeTimer(row, clock())
        }
        true
    }

    suspend fun updateAppearance(id: Long, pin: Boolean, category: String, symbol: String, color: Int, goal: Int) =
        db.withTransaction {
            val task = dao.getTask(id) ?: return@withTransaction
            dao.updateTask(task.copy(
                pinnedAt = if (pin) task.pinnedAt.takeIf { it > 0 } ?: clock() else 0,
                category = category.trim(),
                symbol = symbol, colorArgb = color, dailyGoalMinutes = goal,
            ))
        }

    suspend fun updateTags(id: Long, tags: String) = db.withTransaction {
        check(dao.getTask(id) != null) { "任务已不存在" }
        dao.setTags(id, registeredTags(tags))
    }

    fun wallTime(millis: Long) = WallTime(localDayOf(millis), SessionTimes.minutesOf(millis, zone))

    fun preview(edit: SessionEdit, start: Long?, end: Long?): SessionSpan? =
        SessionTimes.resolve(edit, zone, start, end)

    suspend fun editRecord(id: Long, edit: SessionEdit, openEnd: Long?) = db.withTransaction {
        val old = dao.getSession(id) ?: error("这段记录已不存在")
        val end = old.endTime ?: openEnd
        val span = preview(edit, old.startTime, end) ?: error("结束时间必须晚于开始时间")
        require(old.endTime != null || span.endTime - span.startTime <= SessionTimes.MAX_TIMER_MILLIS) {
            "单次计时最长 2 小时"
        }
        val revised = old.copy(startTime = span.startTime, endTime = span.endTime)
        if (revised != old) {
            validateSpan(span, id)
            if (old.endTime == null) closeTimer(revised, span.endTime)
            else dao.updateSession(revised)
        }
    }

    suspend fun addRecord(name: String, edit: SessionEdit, taskId: Long? = null, initial: SessionSpan? = null) = db.withTransaction {
        val span = preview(edit, initial?.startTime, initial?.endTime)?.takeIf { it.startTime < it.endTime }
            ?: error("结束时间必须晚于开始时间")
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
            it.id != exclude && it.endAt(clock()) > maxOf(it.startTime, span.startTime)
        }
        require(conflict == null) {
            "与「${conflict?.taskName}」的记录（${conflict?.let { com.timetrack.app.util.Fmt.dateTime(it.startTime, zone) }} 开始）重叠"
        }
    }

    /** Stops tracking and returns the finished duration in millis, or null if nothing ran. */
    suspend fun stopRunning(expectedId: Long? = null, onlyIfExpired: Boolean = false): Long? = db.withTransaction {
        val running = dao.getRunningSession() ?: return@withTransaction null
        if (expectedId != null && running.id != expectedId) return@withTransaction null
        val now = clock()
        if (onlyIfExpired && now < running.startTime + SessionTimes.MAX_TIMER_MILLIS) return@withTransaction null
        closeTimer(running, now)
        SessionTimes.timerEnd(running.startTime, now) - running.startTime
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
                durationMillis = s.endAt(nowMs).coerceAtLeast(s.startTime) - s.startTime,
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
            val tags = TagNames.encode(TagNames.parse(clash.tags) + TagNames.parse(task.tags))
            dao.updateTask(clash.copy(archived = false, lastUsedAt = stamp, tags = tags))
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

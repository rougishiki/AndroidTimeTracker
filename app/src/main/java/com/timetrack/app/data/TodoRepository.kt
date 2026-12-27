package com.timetrack.app.data

import androidx.room.withTransaction

import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * All todo reads and writes.
 *
 * Deliberately separate from [TimeTrackRepository]: the todo lists and the
 * tracked intervals never refer to each other, so folding them into one class
 * would couple two things with no reason to change together. That separation is
 * also why adding this feature needed no edit at all to the tracking code.
 *
 * Period keys are produced and parsed exclusively through [TodoPeriod], so the
 * ISO-week rules live in exactly one place.
 */
class TodoRepository(
    private val db: TimeTrackDatabase,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.todoDao()

    // --- period helpers ------------------------------------------------------

    fun today(): LocalDate = Instant.ofEpochMilli(clock()).atZone(zone).toLocalDate()

    fun todayKey(): String = TodoPeriod.dayKey(today())

    // --- reads ---------------------------------------------------------------

    /** Every item of one period, unfinished first and then in creation order. */
    fun observePeriod(scope: TodoScope, periodKey: String): Flow<List<Todo>> =
        dao.observePeriod(scope, periodKey)

    /** A weekly item belongs to its Monday for period summaries. */
    fun observeReview(span: DateSpan, includeWeeks: Boolean): Flow<List<Todo>> {
        val (firstWeek, afterWeek) = TodoPeriod.reviewWeekKeys(span, includeWeeks)
        return dao.observeReview(TodoPeriod.dayKey(span.start), TodoPeriod.dayKey(span.until), firstWeek, afterWeek)
    }

    // --- writes --------------------------------------------------------------

    suspend fun add(scope: TodoScope, periodKey: String, rawTitle: String): Long {
        val title = rawTitle.trim()
        require(title.isNotEmpty()) { "待办内容不能为空" }
        return dao.insert(
            Todo(
                title = title,
                scope = scope,
                periodKey = periodKey,
                createdAt = clock(),
            ),
        )
    }

    suspend fun addOn(scope: TodoScope, date: LocalDate, rawTitle: String): Long =
        add(scope, TodoPeriod.key(scope, date), rawTitle)

    /**
     * Ticks or un-ticks an item and reports the state it ended up in, or null if
     * the item was already gone.
     *
     * Un-ticking clears the timestamp rather than keeping a "was done" flag, so
     * a mis-tap leaves no trace in the backup.
     */
    suspend fun toggle(id: Long, fromReview: Boolean = false): Boolean? = db.withTransaction {
        val todo = dao.get(id) ?: return@withTransaction null
        if (todo.doneAt == null) {
            val now = clock()
            val stamp = if (fromReview) {
                val start = TodoPeriod.parse(todo.scope, todo.periodKey)
                val until = if (todo.scope == TodoScope.DAY) start.plusDays(1) else start.plusWeeks(1)
                val end = until.atStartOfDay(zone).toInstant().toEpochMilli()
                minOf(now, end - 1)
            } else now
            dao.setDoneAt(id, stamp)
            true
        } else {
            dao.setDoneAt(id, null)
            false
        }
    }

    suspend fun rename(id: Long, rawTitle: String) {
        val title = rawTitle.trim()
        require(title.isNotEmpty()) { "待办内容不能为空" }
        dao.rename(id, title)
    }

    suspend fun delete(id: Long): Todo? = db.withTransaction {
        val row = dao.get(id) ?: return@withTransaction null
        dao.delete(id)
        row
    }

    suspend fun restore(row: Todo) = dao.insert(row)

    suspend fun moveTo(id: Long, date: LocalDate) = db.withTransaction {
        val row = dao.get(id) ?: return@withTransaction
        dao.update(row.copy(periodKey = TodoPeriod.key(row.scope, date), position = 0))
    }

    suspend fun reorder(id: Long, direction: Int) = db.withTransaction {
        val row = dao.get(id) ?: return@withTransaction
        val ordered = dao.getPeriod(row.scope, row.periodKey)
        val sameStatus = ordered.indices.filter { (ordered[it].doneAt == null) == (row.doneAt == null) }
        val rows = sameStatus.map(ordered::get).toMutableList()
        val from = rows.indexOfFirst { it.id == id }
        val to = (from + direction).coerceIn(rows.indices)
        if (from != to) {
            rows.add(to, rows.removeAt(from))
            val updated = ordered.toMutableList()
            sameStatus.forEachIndexed { index, slot -> updated[slot] = rows[index] }
            updated.forEachIndexed { index, item ->
                if (item.position != index + 1L) dao.setPosition(item.id, index + 1L)
            }
        }
    }

    suspend fun setRepeating(id: Long, enabled: Boolean) = db.withTransaction {
        val row = dao.get(id) ?: return@withTransaction
        // An occurrence can control the original template too.
        val origin = row.repeatedFrom?.let { dao.get(it) } ?: row
        val currentKey = TodoPeriod.key(origin.scope, today())
        dao.update(origin.copy(repeatEvery = if (enabled) 1 else 0,
            generatedThrough = maxOf(origin.generatedThrough, currentKey)))
    }

    /** Materialize this period when the app opens, without backfilling unattended days. */
    suspend fun populateRepeating() = db.withTransaction {
        val today = today()
        dao.repeating().forEach { template ->
            val key = TodoPeriod.key(template.scope, today)
            if (key > maxOf(template.periodKey, template.generatedThrough)) {
                if (dao.occurrences(template.id, key) == 0) {
                    dao.insert(template.copy(id = 0, periodKey = key, createdAt = clock(), doneAt = null,
                        position = 0, repeatEvery = 0, repeatedFrom = template.id, generatedThrough = ""))
                }
                dao.update(template.copy(generatedThrough = key))
            }
        }
    }

    suspend fun getAll(): List<Todo> = dao.getAll()

    suspend fun hasAny(): Boolean = dao.count() > 0
}

package com.timetrack.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TodoDao {

    /**
     * Every item of one period, unfinished first and then in the order it was
     * added. In SQLite `(doneAt IS NOT NULL)` is 0 or 1, so ascending order
     * floats the finished items to the bottom.
     */
    @Query(
        """
        SELECT * FROM todos
        WHERE scope = :scope AND periodKey = :periodKey
        ORDER BY (doneAt IS NOT NULL), (position = 0), position, id
        """
    )
    fun observePeriod(scope: TodoScope, periodKey: String): Flow<List<Todo>>

    @Query("""
        SELECT * FROM todos
        WHERE (scope = 'DAY' AND periodKey >= :dayStart AND periodKey < :dayEnd)
           OR (scope = 'WEEK' AND periodKey >= :weekStart AND periodKey < :weekEnd)
        ORDER BY periodKey, (position = 0), position, id
    """)
    fun observeReview(dayStart: String, dayEnd: String, weekStart: String, weekEnd: String): Flow<List<Todo>>

    @Query("SELECT * FROM todos WHERE id = :id")
    suspend fun get(id: Long): Todo?

    @Insert
    suspend fun insert(todo: Todo): Long

    @Update
    suspend fun update(todo: Todo)

    @Query("SELECT * FROM todos WHERE scope = :scope AND periodKey = :key ORDER BY (position = 0), position, id")
    suspend fun getPeriod(scope: TodoScope, key: String): List<Todo>

    @Query("SELECT * FROM todos WHERE repeatEvery > 0 ORDER BY id")
    suspend fun repeating(): List<Todo>

    @Query("SELECT COUNT(*) FROM todos WHERE repeatedFrom = :origin AND periodKey = :key")
    suspend fun occurrences(origin: Long, key: String): Int

    /** Passing null un-completes the item; the previous timestamp is not kept. */
    @Query("UPDATE todos SET doneAt = :doneAt WHERE id = :id")
    suspend fun setDoneAt(id: Long, doneAt: Long?)

    @Query("UPDATE todos SET position = :position WHERE id = :id")
    suspend fun setPosition(id: Long, position: Long)

    @Query("UPDATE todos SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String)

    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun delete(id: Long)

    /** Full dump for the JSON backup, oldest first. */
    @Query("SELECT * FROM todos ORDER BY id ASC")
    suspend fun getAll(): List<Todo>

    @Query("DELETE FROM todos")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM todos")
    suspend fun count(): Int
}

package com.timetrack.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "ideas")
data class Idea(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Dao
interface IdeaDao {
    @Query("SELECT * FROM ideas ORDER BY updatedAt DESC, id DESC")
    fun observeAll(): Flow<List<Idea>>

    @Query("SELECT * FROM ideas ORDER BY id")
    suspend fun getAll(): List<Idea>

    @Insert
    suspend fun insert(idea: Idea): Long

    @Query("UPDATE ideas SET content = :content, updatedAt = :updatedAt WHERE id = :id")
    suspend fun edit(id: Long, content: String, updatedAt: Long): Int

    @Query("DELETE FROM ideas WHERE id = :id")
    suspend fun delete(id: Long): Int

    @Query("DELETE FROM ideas")
    suspend fun deleteAll()
}

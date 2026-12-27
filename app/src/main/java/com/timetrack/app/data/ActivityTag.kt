package com.timetrack.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.util.Locale

@Entity(tableName = "tags")
data class ActivityTag(@PrimaryKey val tagKey: String, val name: String)

object TagNames {
    val defaults = listOf("求职", "项目开发", "学习", "阅读", "运动", "生活", "休息", "娱乐")

    fun key(name: String): String = name.trim().lowercase(Locale.ROOT)

    fun parse(value: String): List<String> =
        value.split(',', '，').map(String::trim).filter(String::isNotBlank).distinctBy(::key)

    fun encode(names: Iterable<String>): String = names.distinctBy(::key).joinToString(", ")

    fun valid(name: String): Boolean = name.isNotBlank() && name.none { it in ",，\r\n" }
}

@Dao
interface ActivityTagDao {
    @Query("SELECT * FROM tags ORDER BY rowid")
    fun observeAll(): Flow<List<ActivityTag>>

    @Query("SELECT * FROM tags ORDER BY rowid")
    suspend fun getAll(): List<ActivityTag>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tags: List<ActivityTag>)

    @Query("UPDATE tags SET tagKey = :newKey, name = :name WHERE tagKey = :key")
    suspend fun rename(key: String, newKey: String, name: String): Int

    @Query("DELETE FROM tags WHERE tagKey = :key")
    suspend fun delete(key: String): Int

    @Query("DELETE FROM tags")
    suspend fun deleteAll()
}

/** Register unused or imported names without changing the spelling of existing tags. */
internal suspend fun ActivityTagDao.register(names: Iterable<String>): Map<String, String> {
    insert(names.filter(TagNames::valid).map { ActivityTag(TagNames.key(it), it.trim()) })
    return getAll().associate { it.tagKey to it.name }
}

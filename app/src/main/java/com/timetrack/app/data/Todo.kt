package com.timetrack.app.data

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.Index
import androidx.room.PrimaryKey

/** A day or week checklist item, optionally generated from a repeating template. */
@Entity(
    tableName = "todos",
    indices = [Index(value = ["scope", "periodKey"])],
)
data class Todo(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val scope: TodoScope,
    val periodKey: String,
    val createdAt: Long,
    val doneAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val position: Long = 0,
    @ColumnInfo(defaultValue = "0") val repeatEvery: Int = 0,
    val repeatedFrom: Long? = null,
    @ColumnInfo(defaultValue = "''") val generatedThrough: String = "",
)

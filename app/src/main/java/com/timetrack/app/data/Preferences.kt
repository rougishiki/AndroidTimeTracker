package com.timetrack.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class Preferences(context: Context) {
    private val store = context.getSharedPreferences("timetrack_settings", Context.MODE_PRIVATE)
    private val _theme = MutableStateFlow(store.getString("theme", "system") ?: "system")
    val theme = _theme.asStateFlow()
    private val _reminder = MutableStateFlow(store.getInt("reminderHours", 8))
    val reminder = _reminder.asStateFlow()
    private val _lastBackup = MutableStateFlow(store.getLong("lastBackup", 0))
    val lastBackup = _lastBackup.asStateFlow()
    val backupFolder get() = store.getString("backupFolder", null)

    fun setTheme(value: String) {
        store.edit().putString("theme", value).apply()
        _theme.value = value
    }

    fun setReminder(value: Int) {
        store.edit().putInt("reminderHours", value).apply()
        _reminder.value = value
    }

    fun setFolder(value: String?) {
        store.edit().putString("backupFolder", value).apply()
    }

    fun markBackup(time: Long) {
        store.edit().putLong("lastBackup", time).apply()
        _lastBackup.value = time
    }
}

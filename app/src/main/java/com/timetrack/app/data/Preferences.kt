package com.timetrack.app.data

import android.content.Context
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class RecentClear(val day: LocalDate, val lastSessionId: Long)

class Preferences(context: Context) {
    private val store = context.getSharedPreferences("timetrack_settings", Context.MODE_PRIVATE)
    private val _theme = MutableStateFlow(store.getString("theme", "system") ?: "system")
    val theme = _theme.asStateFlow()
    private val _reminder = MutableStateFlow(
        store.getInt("reminderMinutes", if (store.getInt("reminderHours", 8) == 0) 0 else 60),
    )
    val reminder = _reminder.asStateFlow()
    private val _lastBackup = MutableStateFlow(store.getLong("lastBackup", 0))
    val lastBackup = _lastBackup.asStateFlow()
    val backupFolder get() = store.getString("backupFolder", null)
    private val _recentClear = MutableStateFlow(store.getString("recentClearDay", null)?.let { saved ->
        runCatching { RecentClear(LocalDate.parse(saved), store.getLong("recentClearId", 0L)) }.getOrNull()
    })
    val recentClear = _recentClear.asStateFlow()

    fun setRecentClear(value: RecentClear?) {
        store.edit().putString("recentClearDay", value?.day?.toString())
            .putLong("recentClearId", value?.lastSessionId ?: 0L).apply()
        _recentClear.value = value
    }

    fun setTheme(value: String) {
        store.edit().putString("theme", value).apply()
        _theme.value = value
    }

    fun setReminder(value: Int) {
        store.edit().putInt("reminderMinutes", value).apply()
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

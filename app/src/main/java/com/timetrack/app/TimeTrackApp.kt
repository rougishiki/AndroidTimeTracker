package com.timetrack.app

import android.app.Application
import com.timetrack.app.data.TimeTrackDatabase
import com.timetrack.app.data.TimeTrackRepository
import com.timetrack.app.data.TodoRepository
import com.timetrack.app.data.Preferences
import com.timetrack.app.service.TimerExpiry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TimeTrackApp : Application() {

    override fun onCreate() {
        super.onCreate()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { TimerExpiry.watch(this@TimeTrackApp) }
    }

    val preferences by lazy { Preferences(this) }

    val repository: TimeTrackRepository by lazy {
        TimeTrackRepository(TimeTrackDatabase.get(this))
    }

    /** Todos are a separate domain from tracked intervals, hence a second repository. */
    val todoRepository: TodoRepository by lazy {
        TodoRepository(TimeTrackDatabase.get(this))
    }
}

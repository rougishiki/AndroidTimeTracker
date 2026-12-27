package com.timetrack.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import com.timetrack.app.TimeTrackApp
import com.timetrack.app.TimerWidget
import com.timetrack.app.data.SessionTimes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal object TimerExpiry {
    suspend fun watch(app: TimeTrackApp) {
        app.repository.observeRunningSession()
            .map { it?.let { row -> row.id to row.startTime } }
            .distinctUntilChanged()
            .collectLatest { timer ->
                if (timer == null) {
                    alarms(app)?.cancel(alarm(app, -1))
                    refresh(app)
                } else {
                    val (id, start) = timer
                    val deadline = start + SessionTimes.MAX_TIMER_MILLIS
                    schedule(app, id, deadline)
                    while (deadline > System.currentTimeMillis()) {
                        delay((deadline - System.currentTimeMillis()).coerceAtLeast(1))
                    }
                    app.repository.stopRunning(id, onlyIfExpired = true)
                }
            }
    }

    suspend fun reconcile(app: TimeTrackApp) {
        val timer = app.repository.observeRunningSession().first() ?: return
        if (app.repository.stopRunning(timer.id, onlyIfExpired = true) != null) {
            refresh(app)
        } else {
            schedule(app, timer.id, timer.startTime + SessionTimes.MAX_TIMER_MILLIS)
        }
    }

    suspend fun refresh(app: TimeTrackApp) {
        if (app.repository.observeRunningSession().first() == null) TimerService.hide(app)
        TimerWidget.refresh(app)
    }

    private fun schedule(app: TimeTrackApp, id: Long, deadline: Long) {
        // Android may defer delivery while idle. The repository still records the exact cutoff.
        alarms(app)?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, deadline, alarm(app, id))
    }

    private fun alarms(app: TimeTrackApp) = app.getSystemService(AlarmManager::class.java)

    private fun alarm(app: TimeTrackApp, id: Long): PendingIntent =
        PendingIntent.getBroadcast(app, 1003,
            Intent(app, StopTimerReceiver::class.java)
                .setAction(StopTimerReceiver.ACTION_EXPIRE)
                .putExtra(StopTimerReceiver.EXTRA_SESSION_ID, id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

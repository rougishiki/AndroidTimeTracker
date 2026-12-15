package com.timetrack.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.timetrack.app.data.SessionWithTask
import com.timetrack.app.data.Task
import com.timetrack.app.service.StopTimerReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class TimerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        val app = context.applicationContext as TimeTrackApp
        CoroutineScope(Dispatchers.IO).launch {
            try { refresh(app) } finally { pending.finish() }
        }
    }

    companion object {
        suspend fun refresh(app: TimeTrackApp) {
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, TimerWidget::class.java))
            if (ids.isEmpty()) return
            val running = app.repository.observeRunningSession().first()
            val favorite = app.repository.observeRecentTasks(1).first().firstOrNull()
            manager.updateAppWidget(ids, views(app, running, favorite))
        }

        private fun views(context: Context, active: SessionWithTask?, favorite: Task?): RemoteViews {
            val view = RemoteViews(context.packageName, R.layout.timer_widget)
            val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val immutable = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            view.setOnClickPendingIntent(R.id.widget_title, PendingIntent.getActivity(context, 10, open, immutable))
            if (active != null) {
                view.setTextViewText(R.id.widget_title, active.taskName)
                view.setViewVisibility(R.id.widget_clock, View.VISIBLE)
                view.setChronometer(R.id.widget_clock,
                    SystemClock.elapsedRealtime() - (System.currentTimeMillis() - active.startTime).coerceAtLeast(0), null, true)
                view.setTextViewText(R.id.widget_action, context.getString(R.string.widget_stop))
                val stop = Intent(context, StopTimerReceiver::class.java)
                    .setAction(StopTimerReceiver.ACTION_STOP)
                    .setData(android.net.Uri.parse("timetrack://widget/stop/${active.id}"))
                    .putExtra(StopTimerReceiver.EXTRA_SESSION_ID, active.id)
                view.setOnClickPendingIntent(R.id.widget_action, PendingIntent.getBroadcast(context, 11, stop, immutable))
            } else {
                view.setViewVisibility(R.id.widget_clock, View.GONE)
                view.setTextViewText(R.id.widget_title, favorite?.name ?: context.getString(R.string.app_name))
                view.setTextViewText(R.id.widget_action, context.getString(if (favorite == null) R.string.widget_open else R.string.widget_start))
                if (favorite != null) {
                    open.action = Shortcuts.ACTION_START_TASK
                    open.putExtra(Shortcuts.EXTRA_TASK_ID, favorite.id)
                }
                view.setOnClickPendingIntent(R.id.widget_action, PendingIntent.getActivity(context, 12, open, immutable))
            }
            return view
        }
    }
}

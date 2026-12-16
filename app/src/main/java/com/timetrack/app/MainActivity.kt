package com.timetrack.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import com.timetrack.app.ui.AppRoot
import com.timetrack.app.ui.theme.TimeTrackTheme
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal class OpenRequest(val taskId: Long? = null, val returning: Boolean = false)

class MainActivity : ComponentActivity() {

    private val openRequest = MutableStateFlow<OpenRequest?>(null)
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        when {
            savedInstanceState == null -> publishOpen(intent)
            savedInstanceState.getString(PROCESS_STATE) != processId -> openRequest.value = OpenRequest(returning = true)
        }
        keepShortcutsFresh()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                (application as TimeTrackApp).repository.observeRunningSession().collect {
                    if (it != null) askForNotificationPermissionIfNeeded()
                }
            }
        }
        setContent {
            val theme by (application as TimeTrackApp).preferences.theme.collectAsStateWithLifecycle()
            val dark = theme == "dark" || (theme == "system" && isSystemInDarkTheme())
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            TimeTrackTheme(darkTheme = dark) {
                AppRoot(openRequest) { request -> openRequest.compareAndSet(request, null) }
            }
        }
    }

    /**
     * Reached when the app is already running, which is the common case for a
     * shortcut: the launcher reuses the existing task instead of creating one.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        publishOpen(intent)
    }

    override fun onRestart() {
        super.onRestart()
        // Bringing the existing task forward does not always deliver an intent.
        openRequest.compareAndSet(null, OpenRequest(returning = true))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(PROCESS_STATE, processId)
    }

    private fun publishOpen(intent: Intent?) {
        val taskId = intent?.takeIf { it.action == Shortcuts.ACTION_START_TASK }
            ?.getLongExtra(Shortcuts.EXTRA_TASK_ID, -1L)?.takeIf { it > 0L }
        openRequest.value = OpenRequest(taskId)
    }

    /**
     * Tracks the recent tasks while the app is in the foreground, which is when
     * they change. Scoped to the activity's lifecycle on purpose: there is no
     * reason to keep a collector alive in the background just to tidy a menu.
     */
    private fun keepShortcutsFresh() {
        val repository = (application as TimeTrackApp).repository
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.observeRecentTasks(limit = 4).collect { tasks ->
                    Shortcuts.sync(this@MainActivity, tasks)
                }
            }
        }
    }

    /**
     * Only needed so the running-task notification is visible on Android 13+.
     * Tracking itself works whether or not this is granted.
     */
    private fun askForNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            val prompts = getSharedPreferences("notification_prompt", MODE_PRIVATE)
            if (prompts.getBoolean("asked", false)) return
            prompts.edit().putBoolean("asked", true).apply()
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private companion object {
        const val PROCESS_STATE = "com.timetrack.app.savedProcess"
        val processId: String = UUID.randomUUID().toString()
    }
}

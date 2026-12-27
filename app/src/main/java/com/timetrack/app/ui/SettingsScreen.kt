package com.timetrack.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.Preferences

@Composable
fun SettingsScreen(vm: AppViewModel, preferences: Preferences, onBack: () -> Unit, openBackup: () -> Unit) {
    val theme by preferences.theme.collectAsStateWithLifecycle()
    val reminder by preferences.reminder.collectAsStateWithLifecycle()
    val tasks by vm.allTasks.collectAsStateWithLifecycle()
    var manage by rememberSaveable { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PageHeader("设置与备份", onBack)
        Text("外观", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (id, label) ->
                FilterChip(theme == id, { preferences.setTheme(id) }, { Text(label) })
            }
        }
        HorizontalDivider()
        Text("忘停提醒", style = MaterialTheme.typography.titleMedium)
        Text("打开应用时显示提醒。每次计时满 2 小时自动结束。", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 30, 60, 90).forEach { minutes ->
                FilterChip(minutes == reminder, { preferences.setReminder(minutes) },
                    { Text(if (minutes == 0) "关" else "${minutes} 分") })
            }
        }
        HorizontalDivider()
        OutlinedButton(onClick = openBackup, modifier = Modifier.fillMaxWidth()) { Text("备份与恢复") }
        OutlinedButton(onClick = { manage = true }, modifier = Modifier.fillMaxWidth()) { Text("任务管理") }
        OutlinedButton(onClick = { help = true }, modifier = Modifier.fillMaxWidth()) { Text("帮助") }
    }
    if (manage) TaskAdminDialog(vm, tasks) { manage = false }
    if (help) HelpDialog { help = false }
}

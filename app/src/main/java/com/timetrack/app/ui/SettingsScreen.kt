package com.timetrack.app.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.Preferences

@Composable
fun SettingsScreen(vm: AppViewModel, preferences: Preferences, onBack: () -> Unit) {
    val theme by preferences.theme.collectAsStateWithLifecycle()
    val reminder by preferences.reminder.collectAsStateWithLifecycle()
    val tasks by vm.allTasks.collectAsStateWithLifecycle()
    var manage by rememberSaveable { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    var backup by rememberSaveable { mutableStateOf(false) }
    BackHandler(backup) { backup = false }
    if (backup) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { backup = false }) { Text("返回") }
                Text("备份与恢复", style = MaterialTheme.typography.titleLarge)
            }
            ExportScreen(vm)
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("设置", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = onBack) { Text("返回") }
            }
            Text("外观", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (id, label) ->
                    FilterChip(theme == id, { preferences.setTheme(id) }, { Text(label) })
                }
            }
            HorizontalDivider()
            Text("忘停提醒", style = MaterialTheme.typography.titleMedium)
            Text("打开应用时，提醒你检查持续过久的计时。", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 2, 4, 8, 12).forEach { hours ->
                    FilterChip(hours == reminder, { preferences.setReminder(hours) },
                        { Text(if (hours == 0) "关" else "${hours}h") })
                }
            }
            HorizontalDivider()
            OutlinedButton(onClick = { backup = true }, modifier = Modifier.fillMaxWidth()) { Text("备份与恢复") }
            OutlinedButton(onClick = { manage = true }, modifier = Modifier.fillMaxWidth()) { Text("任务管理") }
            OutlinedButton(onClick = { help = true }, modifier = Modifier.fillMaxWidth()) { Text("帮助") }
        }
    }
    if (manage) TaskAdminDialog(vm, tasks) { manage = false }
    if (help) HelpDialog { help = false }
}

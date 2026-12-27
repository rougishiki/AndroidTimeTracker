package com.timetrack.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.TimeTrackApp
import com.timetrack.app.data.BackupData
import com.timetrack.app.data.BackupFormat
import com.timetrack.app.data.BackupRepository
import com.timetrack.app.data.ExportRange
import com.timetrack.app.data.TimeTrackDatabase
import com.timetrack.app.service.BACKUP_MAX_BYTES
import com.timetrack.app.service.BackupService
import com.timetrack.app.service.WebDavBackup
import com.timetrack.app.service.readBackup
import com.timetrack.app.service.writeFolderBackup
import com.timetrack.app.util.Exporter
import com.timetrack.app.util.Fmt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExportScreen(vm: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as TimeTrackApp
    val preferences = app.preferences
    val lastBackup by preferences.lastBackup.collectAsStateWithLifecycle()
    val backups = remember(app) { BackupRepository(TimeTrackDatabase.get(app)) }
    var range by rememberSaveable { mutableStateOf(ExportRange.ALL) }
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<BackupData?>(null) }
    var replacing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var folder by remember { mutableStateOf(preferences.backupFolder) }
    var webdav by remember { mutableStateOf(false) }

    fun operate(label: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = "$label：${e.message ?: "未能完成操作"}" }
            finally { busy = false }
        }
    }

    fun write(uri: Uri, text: String) {
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("无法写入文件")
        output.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    val exportCSV = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) operate("导出失败") {
            val payload = vm.renderExport(range, true)
            withContext(Dispatchers.IO) { write(uri, payload.content) }
            message = "已导出 ${payload.sessionCount} 条记录"
        }
    }
    val exportJSON = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) operate("导出失败") {
            val payload = vm.renderExport(range, false)
            withContext(Dispatchers.IO) { write(uri, payload.content) }
            message = "已导出 ${payload.sessionCount} 条记录与 ${payload.todoCount} 条待办"
        }
    }
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) operate("备份失败") {
            withContext(Dispatchers.IO) {
                val body = BackupFormat.encode(backups.snapshot())
                require(body.toByteArray(Charsets.UTF_8).size <= BACKUP_MAX_BYTES) { "备份超过 20 MB" }
                write(uri, body)
            }
            preferences.markBackup(System.currentTimeMillis())
            message = "完整备份已保存"
        }
    }
    val readBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) operate("无法打开备份") {
            preview = withContext(Dispatchers.IO) {
                val stream = context.contentResolver.openInputStream(uri) ?: error("无法读取文件")
                stream.use { BackupFormat.decode(it.readBackup()) }
            }
        }
    }
    val chooseFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) operate("自动备份设置失败") {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            val previous = folder
            val next = uri.toString()
            preferences.setFolder(next)
            if (!BackupService.schedule(context)) {
                preferences.setFolder(previous)
                error("系统暂时无法安排备份")
            }
            folder = next
        }
    }

    fun restore(data: BackupData, replace: Boolean) {
        preview = null
        replacing = false
        operate("恢复失败，原有记录已保留") {
            val result = backups.restore(data, replace)
            message = "${if (replace) "已恢复" else "已合并"} ${result.tasks} 个任务、${result.sessions} 段计时、${result.todos} 条待办"
            if (data.ideas != null) message += "、${result.ideas} 条长期想法"
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("完整备份", style = MaterialTheme.typography.titleMedium)
        Text(if (lastBackup > 0) "上次成功备份 ${Fmt.dateTime(lastBackup)}" else "还没有保存完整备份",
            style = MaterialTheme.typography.bodySmall)
        Button(onClick = { saveBackup.launch(Exporter.suggestedFileName("json", System.currentTimeMillis())) },
            enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("保存完整备份") }
        OutlinedButton(onClick = { readBackup.launch(arrayOf("*/*")) }, enabled = !busy,
            modifier = Modifier.fillMaxWidth()) { Text("选择文件并恢复") }
        HorizontalDivider()
        Text("自动备份", style = MaterialTheme.typography.titleMedium)
        Text(if (folder != null) "每约一天保存一份新备份，具体时间由系统安排。" else "选择文件夹后，系统会定期写入完整备份。",
            style = MaterialTheme.typography.bodySmall)
        Row {
            TextButton(enabled = !busy, onClick = { chooseFolder.launch(null) }) { Text(if (folder == null) "选择文件夹" else "更换文件夹") }
            if (folder != null) {
                TextButton(enabled = !busy, onClick = {
                    BackupService.cancel(context); preferences.setFolder(null); folder = null
                }) { Text("关闭") }
                TextButton(enabled = !busy, onClick = {
                    val uri = Uri.parse(folder)
                    operate("备份失败") {
                        withContext(Dispatchers.IO) { writeFolderBackup(context, uri) }
                        preferences.markBackup(System.currentTimeMillis())
                        message = "完整备份已保存"
                    }
                }) { Text("立即备份") }
            }
        }
        OutlinedButton(enabled = !busy, onClick = { webdav = true }, modifier = Modifier.fillMaxWidth()) { Text("WebDAV 备份或恢复") }
        HorizontalDivider()
        Text("仅导出记录", style = MaterialTheme.typography.titleMedium)
        ExportRange.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { option -> FilterChip(range == option, { range = option }, { Text(option.label) }) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !busy, onClick = { exportCSV.launch(Exporter.suggestedFileName("csv", System.currentTimeMillis())) }) { Text("CSV") }
            OutlinedButton(enabled = !busy, onClick = { exportJSON.launch(Exporter.suggestedFileName("json", System.currentTimeMillis())) }) { Text("JSON") }
        }
        if (busy) Text("正在处理文件…", style = MaterialTheme.typography.bodySmall)
    }

    preview?.let { data ->
        AlertDialog(onDismissRequest = { preview = null; replacing = false },
            title = { Text(if (replacing) "确认替换本机数据" else "恢复预览") },
            text = {
                Column {
                    Text("文件包含 ${data.tasks.size} 个任务、${data.sessions.size} 段计时、${data.todos.size} 条待办。")
                    data.ideas?.let { Text("另有 ${it.size} 条长期想法。") }
                    data.tagNames?.let { Text("${it.size} 个标签") }
                    Text(when {
                        replacing -> "恢复会替换本机记录。"
                        !data.complete -> "这是历史导出文件，可以合并已有记录。"
                        else -> "合并会保留本机记录，并跳过相同的记录。"
                    })
                    if (data.complete && !replacing) TextButton(onClick = { replacing = true }) {
                        Text("改为替换全部", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { restore(data, replacing) }) { Text(if (replacing) "替换并恢复" else "合并恢复") } },
            dismissButton = { TextButton(onClick = { if (replacing) replacing = false else preview = null }) { Text("取消") } },
        )
    }
    if (webdav) {
        WebDavDialog(onDismiss = { webdav = false }) { address, user, password, upload ->
            webdav = false
            operate("WebDAV 操作失败") {
                val file = WebDavBackup(address, user, password)
                if (upload) {
                    withContext(Dispatchers.IO) { file.upload(BackupFormat.encode(backups.snapshot())) }
                    preferences.markBackup(System.currentTimeMillis())
                    message = "备份已上传"
                } else {
                    preview = withContext(Dispatchers.IO) { BackupFormat.decode(file.download()) }
                }
            }
        }
    }
    message?.let { text ->
        AlertDialog(onDismissRequest = { message = null }, text = { Text(text) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("确定") } })
    }
}

@Composable
private fun WebDavDialog(onDismiss: () -> Unit, onTransfer: (String, String, String, Boolean) -> Unit) {
    var address by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("WebDAV") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(address, { address = it }, label = { Text("HTTPS 文件地址") }, singleLine = true)
                OutlinedTextField(user, { user = it }, label = { Text("用户名") }, singleLine = true)
                OutlinedTextField(password, { password = it }, label = { Text("密码") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), visualTransformation = PasswordVisualTransformation())
                Text("上传时请使用新文件名。例如 https://你的服务器/备份/timetrack.json。",
                    style = MaterialTheme.typography.bodySmall)
                TextButton(enabled = address.isNotBlank(), onClick = { onTransfer(address, user, password, false) }) {
                    Text("读取备份")
                }
            }
        }, confirmButton = {
            TextButton(enabled = address.isNotBlank(), onClick = { onTransfer(address, user, password, true) }) { Text("上传备份") }
        }, dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}

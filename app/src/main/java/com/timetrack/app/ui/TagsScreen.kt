package com.timetrack.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.data.ActivityTag
import com.timetrack.app.data.TagNames

@Composable
internal fun TagsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val tags by vm.tags.collectAsStateWithLifecycle()
    val tasks by vm.allTasks.collectAsStateWithLifecycle()
    val usage = remember(tasks) { tasks.flatMap { TagNames.parse(it.tags) }.groupingBy(TagNames::key).eachCount() }
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 8.dp)) {
        PageHeader("标签管理", onBack) {
            TextButton(onClick = { creating = true }) { Text("＋ 新建") }
        }
        if (tags.isEmpty()) Text("还没有标签", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(tags, key = ActivityTag::tagKey) { tag ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(tag.name, style = MaterialTheme.typography.titleMedium)
                        Text("${usage[tag.tagKey] ?: 0} 个活动", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { renaming = tag.tagKey }) { Icon(Icons.Filled.Edit, "重命名 ${tag.name}") }
                    IconButton(onClick = { deleting = tag.tagKey }) { Icon(Icons.Filled.Delete, "删除 ${tag.name}") }
                }
                HorizontalDivider()
            }
        }
    }
    if (creating) {
        TagNameDialog("新建标签", tags, onSave = { name ->
            creating = false
            vm.createTag(name) {}
        }, onDismiss = { creating = false })
    }
    tags.firstOrNull { it.tagKey == renaming }?.let { tag ->
        TagNameDialog("重命名标签", tags, tag, onSave = {
            renaming = null
            vm.renameTag(tag, it)
        }, onDismiss = { renaming = null })
    }
    tags.firstOrNull { it.tagKey == deleting }?.let { tag ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除「${tag.name}」标签？") },
            text = {
                val count = usage[tag.tagKey] ?: 0
                if (count > 0) Text("这会从 $count 个活动移除该标签。")
            },
            confirmButton = {
                TextButton(onClick = { vm.deleteTag(tag); deleting = null }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskTagsDialog(vm: AppViewModel, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val tags by vm.tags.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf(ArrayList(TagNames.parse(initial).map(TagNames::key))) }
    var pendingTag by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }

    if (creating) {
        TagNameDialog("新建标签", tags, onSave = { name ->
            vm.createTag(name) { created ->
                pendingTag = created
                selected = ArrayList(selected + TagNames.key(created))
                creating = false
            }
        }, onDismiss = { creating = false })
        return
    }

    val available = tags.map(ActivityTag::name) + listOfNotNull(pendingTag)
    val names = (available + TagNames.parse(initial)).distinctBy(TagNames::key)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择标签") },
        text = {
            Column(Modifier.heightIn(max = 390.dp).verticalScroll(rememberScrollState())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    names.forEach { name ->
                        val key = TagNames.key(name)
                        val checked = key in selected
                        FilterChip(checked, {
                            selected = ArrayList(if (checked) selected - key else selected + key)
                        }, label = { Text(name) })
                    }
                }
                TextButton(onClick = { creating = true }) { Text("＋ 新建标签") }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(TagNames.encode(names.filter { TagNames.key(it) in selected })) }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun TagNameDialog(
    title: String,
    tags: List<ActivityTag>,
    current: ActivityTag? = null,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(current?.tagKey) { mutableStateOf(current?.name.orEmpty()) }
    val error = when {
        name.isBlank() -> null
        !TagNames.valid(name) -> "请填写一个标签，名称中不能有逗号"
        tags.any { it.tagKey != current?.tagKey && it.tagKey == TagNames.key(name) } -> "已有同名标签"
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("标签名称") }, isError = error != null, supportingText = { error?.let { Text(it) } })
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && error == null, onClick = { onSave(name.trim()) }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

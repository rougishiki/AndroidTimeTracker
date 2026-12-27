package com.timetrack.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.timetrack.app.util.Fmt

@Composable
internal fun IdeasScreen(vm: AppViewModel, onBack: () -> Unit) {
    val ideas by vm.ideas.collectAsStateWithLifecycle()
    var editorId by rememberSaveable { mutableStateOf<Long?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val editing = ideas.firstOrNull { it.id == editorId }

    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 8.dp)) {
        PageHeader("长期想法", onBack) {
            TextButton(onClick = { draft = ""; editorId = 0 }) { Text("＋ 新增") }
        }
        if (ideas.isEmpty()) {
            Text("还没有长期想法", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(ideas, key = { it.id }) { idea ->
                Column(Modifier.fillMaxWidth().clickable(onClickLabel = "编辑想法") {
                    draft = idea.content
                    editorId = idea.id
                }.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(idea.content, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Text(Fmt.dateTime(idea.updatedAt), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
            }
        }
    }

    val id = editorId ?: return
    AlertDialog(
        onDismissRequest = { if (!saving) editorId = null },
        title = { Text(if (id == 0L) "新增想法" else "编辑想法") },
        text = {
            OutlinedTextField(draft, { draft = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text("想法") }, enabled = !saving, minLines = 4, maxLines = 10)
        },
        confirmButton = {
            TextButton(enabled = draft.isNotBlank() && !saving, onClick = {
                saving = true
                vm.saveIdea(id.takeIf { it > 0 }, draft) { saved ->
                    saving = false
                    if (saved) editorId = null
                }
            }) { Text("保存") }
        },
        dismissButton = {
            editing?.let { idea ->
                TextButton(enabled = !saving, onClick = { vm.deleteIdea(idea); editorId = null }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            }
            TextButton(enabled = !saving, onClick = { editorId = null }) { Text("取消") }
        },
    )
}

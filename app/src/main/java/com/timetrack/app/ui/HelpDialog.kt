package com.timetrack.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Everything the app used to explain by leaving a paragraph on the screen.
 *
 * Those paragraphs were a symptom, not a feature: a list that needs three lines
 * under it to be usable is a list with a design problem. Moving them here does
 * not fix that, but it stops the explanation from competing with the content,
 * and it puts all of it in one place instead of four.
 */
@Composable
fun HelpDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("使用说明") },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了") }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                HelpSection(
                    title = "计时",
                    lines = listOf(
                        "空闲时打开应用，输入任务名即可计时。计时中重新打开会回到当前任务。",
                        "用首页按钮停止或调整结束时间。常用任务在「更多 → 最近任务」，长按可置顶或回溯开始时间。",
                        "一次计时满 2 小时会自动结束。跨午夜会在两天分别记录。",
                        "开始计时时可选择或新建标签。在「更多 → 标签管理」可新建、重命名和删除标签。",
                        "「管理任务」可以重命名、归档、恢复。重命名为已有的名字会把两者合并，历史记录都保留。",
                        "通知栏的「停止计时」按钮可以一步停止。",
                        "可长按桌面图标使用快捷方式，也可以把计时小组件添加到桌面。",
                    ),
                )
                HelpSection(
                    title = "待办",
                    lines = listOf(
                        "「今天」和「本周」是两个清单。可把事项移到下一天或下一周，也可设置重复。",
                        "做完的事项收在「已完成」。往期清单可在「回顾 → 待办」补记、编辑或勾选。",
                        "点圆圈完成，点文字编辑，点播放键计时。长按待办条目后上下拖动可排序。",
                    ),
                )
                HelpSection(
                    title = "回顾",
                    lines = listOf(
                        "点两枚箭头之间的日期可选日、整周、月或年，也可自定义日期范围。",
                        "计时回顾可按标签筛选。「时间分布」里的圆环图可按任务或分类查看占比。",
                        "在当日时间轴点记录可修改。点「补记」后选择空档，会自动填入起止时间，可用拨盘调整。",
                        "可在设置调整忘停提醒时间。",
                    ),
                )
                HelpSection(
                    title = "备份",
                    lines = listOf(
                        "CSV 给表格软件看：一行一段记录。",
                        "完整备份包含任务、计时记录、待办和长期想法。恢复前可预览数量并选择合并或替换。",
                        "可通过系统文件夹定期备份，也可手动使用 HTTPS WebDAV。",
                    ),
                )
            }
        },
    )
}

@Composable
private fun HelpSection(title: String, lines: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        lines.forEach { line ->
            Text(
                text = "· $line",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

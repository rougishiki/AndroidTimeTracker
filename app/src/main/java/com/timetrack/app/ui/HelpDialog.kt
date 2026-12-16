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
                        "「管理任务」可以重命名、归档、恢复。重命名为已有的名字会把两者合并，历史记录都保留。",
                        "通知栏的「停止计时」按钮可以一步停止。",
                        "可长按桌面图标使用快捷方式，也可以把计时小组件添加到桌面。",
                    ),
                )
                HelpSection(
                    title = "待办",
                    lines = listOf(
                        "「按日」和「按周」是两个清单。可把昨天未完成的待办移到今天，也可设置日或周重复。",
                        "日清单下方常驻显示本周还没完成的事项；在那里勾掉一条，即整周完成。",
                        "点标题可以跳到任意一天，或打开周列表跳到任意一周。",
                        "点圆圈完成，点文字编辑，点播放键计时。左滑可删除，长按右侧菜单图标可拖动排序。",
                    ),
                )
                HelpSection(
                    title = "回顾",
                    lines = listOf(
                        "可按日、周、月、年回顾，也可以选择日期范围。未结束的周期比较已经过去的时段。",
                        "圆环图支持按任务或按分类统计。点扇区或图例可在圆心查看占比。",
                        "在当日时间轴点记录可修改，也可用「补记」补上遗漏。",
                        "可在设置调整忘停提醒时间。",
                    ),
                )
                HelpSection(
                    title = "备份",
                    lines = listOf(
                        "CSV 给表格软件看：一行一段记录。",
                        "使用完整备份保存和恢复任务、计时记录与待办。恢复前可预览数量并选择合并或替换。",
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

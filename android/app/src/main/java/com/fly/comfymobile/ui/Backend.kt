package com.fly.comfymobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/** 队列里的一个任务 */
data class QueueItem(val id: String, val title: String, val mine: Boolean)

/** 历史里的一个任务 */
data class JobItem(
    val id: String,
    val time: Long,
    val state: String,
    val images: Int,
    val ours: Boolean
)

private fun parseQueue(obj: JSONObject?, key: String): List<QueueItem> {
    val arr = obj?.optJSONArray(key) ?: return emptyList()
    val out = ArrayList<QueueItem>(arr.length())
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        out.add(
            QueueItem(
                o.optString("id"),
                o.optString("title"),
                o.optBoolean("mine", false)
            )
        )
    }
    return out
}

private fun parseJobs(obj: JSONObject?): List<JobItem> {
    val arr = obj?.optJSONArray("items") ?: return emptyList()
    val out = ArrayList<JobItem>(arr.length())
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val imgs = o.optJSONArray("images")
        out.add(
            JobItem(
                id = o.optString("id"),
                time = o.optLong("time", 0),
                state = o.optString("state"),
                images = imgs?.length() ?: 0,
                ours = o.optBoolean("ours", false)
            )
        )
    }
    return out
}

@Composable
fun BackendScreen(
    sys: JSONObject?,
    queue: JSONObject?,
    jobs: JSONObject?,
    loading: Boolean,
    onOpenWeb: () -> Unit = {},
    onRefresh: () -> Unit,
    onCancel: (String) -> Unit,
    onRerun: (String) -> Unit,
    onClose: (() -> Unit)? = null
) {
    if (onClose != null) {
        androidx.activity.compose.BackHandler { onClose() }
    }
    val online = sys?.optString("comfy") == "online"
    val total = sys?.optLong("vram_total", 0) ?: 0
    val free = sys?.optLong("vram_free", 0) ?: 0
    val used = (total - free).coerceAtLeast(0)
    val ratio = if (total > 0) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
    val running = parseQueue(queue, "running")
    val pending = parseQueue(queue, "pending")
    val jobList = parseJobs(jobs)

    ScreenScaffold(
        title = "后台状态",
        onBack = onClose,
        actions = {
            IconButton(onClick = onRefresh, enabled = !loading) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新状态")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 主机状态
            SectionCard(
                title = "主机状态",
                icon = Icons.Rounded.Dns,
                trailing = {
                    StatusBadge(
                        text = if (online) "在线" else "离线",
                        color = if (online) Palette.foam() else MaterialTheme.colorScheme.error,
                        dot = true
                    )
                }
            ) {
                val device = sys?.optString("device").orEmpty()
                if (device.isNotBlank()) {
                    Text(
                        device,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    "ComfyUI ${sys?.optString("version").orEmpty().ifBlank { "--" }} · torch ${sys?.optString("torch").orEmpty().ifBlank { "--" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("显存占用", style = MaterialTheme.typography.labelMedium)
                    Text(
                        "${gb(used)} / ${gb(total)} GB",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                LinearProgressIndicator(
                    progress = { ratio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }

            // 队列明细
            SectionCard(
                title = "队列",
                icon = Icons.Rounded.Layers,
                trailing = {
                    StatusBadge(
                        text = "运行 ${running.size} · 等待 ${pending.size}",
                        color = if (running.isNotEmpty()) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        dot = running.isNotEmpty()
                    )
                }
            ) {
                if (running.isEmpty() && pending.isEmpty()) {
                    Text(
                        "空闲中",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                running.forEachIndexed { i, it ->
                    if (i > 0) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    }
                    TaskRow(it, "#${i + 1} 运行中", running = true) { onCancel(it.id) }
                }
                pending.forEachIndexed { i, it ->
                    if (running.isNotEmpty() || i > 0) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    }
                    TaskRow(it, "#${i + 1} 等待", running = false) { onCancel(it.id) }
                }
            }

            // 历史
            SectionCard(
                title = "最近任务",
                icon = Icons.Rounded.History
            ) {
                if (jobList.isEmpty()) {
                    Text(
                        "还没有任务记录",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                jobList.take(12).forEachIndexed { index, j ->
                    if (index > 0) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                    }
                    val ok = j.state == "success"
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                timeLabel(j.time) + if (j.ours) " · 本 App" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StatusBadge(
                                    text = if (ok) "成功" else "失败",
                                    color = if (ok) Palette.foam() else MaterialTheme.colorScheme.error,
                                    icon = if (ok) Icons.Rounded.CheckCircle
                                    else Icons.Rounded.ErrorOutline
                                )
                                Text(
                                    "${j.images} 张",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        TextButton(onClick = { onRerun(j.id) }) {
                            Icon(
                                Icons.Rounded.Replay,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("再来一张", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onOpenWeb,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(
                    Icons.Rounded.OpenInBrowser,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("打开原生 ComfyUI 网页", style = MaterialTheme.typography.labelLarge)
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(onClick = onRefresh, enabled = !loading) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (loading) "刷新中…" else "刷新状态", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun TaskRow(
    item: QueueItem,
    label: String,
    running: Boolean,
    onCancel: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                item.title.ifBlank { item.id },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusBadge(
                    text = label,
                    color = if (running) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    dot = running
                )
                Text(
                    if (item.mine) "本系统" else "其他客户端",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.mine) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (running) {
            TextButton(onClick = onCancel) {
                Text("取消", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun gb(bytes: Long): String =
    if (bytes <= 0) "--" else String.format("%.1f", bytes / 1024.0 / 1024.0 / 1024.0)

private fun timeLabel(ts: Long): String {
    if (ts <= 0) return "--"
    val d = java.util.Date(ts * 1000)
    val fmt = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
    return fmt.format(d)
}

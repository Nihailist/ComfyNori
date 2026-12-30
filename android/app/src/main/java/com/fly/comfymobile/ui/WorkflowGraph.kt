package com.fly.comfymobile.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fly.comfymobile.net.Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class GraphNode(
    val id: String,
    val cls: String,
    val title: String,
    val kind: String,
    val summary: String,
    val level: Int,
    val order: Int
)

private data class GraphEdge(val from: String, val to: String)

private data class MonitorError(
    val node: String,
    val nodeType: String,
    val message: String
)

private data class PipelineStage(
    val key: String,
    val title: String,
    val accent: Color,
    val nodes: List<GraphNode>
)

private fun kindColor(kind: String): Color = when (kind) {
    "loader" -> Color(0xFF31748F)
    "lora" -> Color(0xFFC4A7E7)
    "text" -> Color(0xFFEA9D34)
    "latent" -> Color(0xFF9CCFD8)
    "sampler" -> Color(0xFFEB6F92)
    "decode" -> Color(0xFF908CAA)
    "upscale" -> Color(0xFFB4637A)
    "save" -> Color(0xFF56949F)
    "view" -> Color(0xFF797593)
    else -> Color(0xFF6E6A86)
}

private fun kindName(kind: String): String = when (kind) {
    "loader" -> "模型"
    "lora" -> "LoRA"
    "text" -> "提示词"
    "latent" -> "潜空间"
    "sampler" -> "采样"
    "decode" -> "解码"
    "upscale" -> "放大"
    "save" -> "保存"
    "view" -> "预览"
    else -> "其他"
}

private fun formatSec(sec: Double): String = when {
    sec <= 0.0 -> ""
    sec < 10.0 -> String.format("%.1fs", sec)
    sec < 60.0 -> String.format("%.0fs", sec)
    else -> {
        val m = (sec / 60).toInt()
        val s = (sec % 60).toInt()
        "${m}m${s}s"
    }
}

private fun buildStages(nodes: List<GraphNode>): List<PipelineStage> {
    val specs = listOf(
        Triple("model", "模型与 LoRA", setOf("loader", "lora")),
        Triple("prompt", "提示词编码", setOf("text")),
        Triple("latent", "画布与潜空间", setOf("latent")),
        Triple("sampler", "采样生成", setOf("sampler")),
        Triple("decode", "解码与放大", setOf("decode", "upscale")),
        Triple("output", "输出与保存", setOf("save", "view")),
        Triple("other", "其他辅助", setOf("other"))
    )
    return specs.mapNotNull { (key, title, kinds) ->
        val matched = nodes.filter { it.kind in kinds }
            .sortedWith(compareBy<GraphNode> { it.level }.thenBy { it.order })
        if (matched.isEmpty()) null
        else PipelineStage(
            key = key,
            title = title,
            accent = kindColor(matched.first().kind),
            nodes = matched
        )
    }
}

/**
 * 工作流执行面板（大号底部抽屉）：
 * - 默认「流水线」视图：竖向分阶段展示执行状态、缓存命中、单步耗时与报错详情
 * - 可一键切「拓扑图」视图：带短标题的节点连线画布，支持点击节点看详情、自动跟随执行中节点
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WorkflowGraphDialog(
    base: String,
    token: String,
    insecure: Boolean,
    presetId: String,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nodes by remember { mutableStateOf<List<GraphNode>>(emptyList()) }
    var edges by remember { mutableStateOf<List<GraphEdge>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var err by remember { mutableStateOf("") }

    var running by remember { mutableStateOf(false) }
    var runState by remember { mutableStateOf("idle") }
    var curNode by remember { mutableStateOf("") }
    var executed by remember { mutableStateOf<Set<String>>(emptySet()) }
    var cached by remember { mutableStateOf<Set<String>>(emptySet()) }
    var timings by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }
    var monErr by remember { mutableStateOf<MonitorError?>(null) }
    var pv by remember { mutableStateOf(0) }
    var pm by remember { mutableStateOf(0) }
    var nodeElapsed by remember { mutableStateOf(0.0) }
    var totalElapsed by remember { mutableStateOf(0.0) }

    // 默认极简流水线，支持一键切换拓扑图
    var viewMode by remember { mutableStateOf("pipeline") }
    var selectedNodeId by remember { mutableStateOf("") }

    LaunchedEffect(presetId) {
        loading = true
        err = ""
        val path = if (presetId.isBlank()) "/api/v1/graph" else "/api/v1/graph?preset=$presetId"
        val r = withContext(Dispatchers.IO) { Api.get(base, path, token, 25000, insecure) }
        loading = false
        val j = r.json()
        if (j?.optBoolean("ok", false) == true) {
            val na = j.optJSONArray("nodes")
            if (na != null) {
                nodes = (0 until na.length()).mapNotNull { i ->
                    val o = na.optJSONObject(i) ?: return@mapNotNull null
                    GraphNode(
                        id = o.optString("id"),
                        cls = o.optString("cls"),
                        title = o.optString("title"),
                        kind = o.optString("kind"),
                        summary = o.optString("summary"),
                        level = o.optInt("level", 0),
                        order = o.optInt("order", 0)
                    )
                }
            }
            val ea = j.optJSONArray("edges")
            if (ea != null) {
                edges = (0 until ea.length()).mapNotNull { i ->
                    val o = ea.optJSONObject(i) ?: return@mapNotNull null
                    GraphEdge(o.optString("from"), o.optString("to"))
                }
            }
        } else {
            err = (j?.optString("msg") ?: "读取工作流结构失败").take(60)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            val r = withContext(Dispatchers.IO) {
                Api.get(base, "/api/v1/progress", token, 8000, insecure)
            }
            val j = r.json()
            if (j?.optBoolean("ok", false) == true) {
                running = j.optBoolean("running", false)
                runState = j.optString("state").ifBlank { if (running) "running" else "idle" }
                curNode = j.optString("node")
                pv = j.optInt("value", 0)
                pm = j.optInt("max", 0)
                nodeElapsed = j.optDouble("node_elapsed", 0.0)
                totalElapsed = j.optDouble("total_elapsed", 0.0)
                val ea = j.optJSONArray("executed")
                executed = if (ea == null) emptySet()
                else (0 until ea.length()).map { ea.optString(it) }.toSet()
                val ca = j.optJSONArray("cached")
                cached = if (ca == null) emptySet()
                else (0 until ca.length()).map { ca.optString(it) }.toSet()
                val tm = j.optJSONObject("timings")
                if (tm != null) {
                    val map = HashMap<String, Double>()
                    val keys = tm.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        map[k] = tm.optDouble(k, 0.0)
                    }
                    timings = map
                } else {
                    timings = emptyMap()
                }
                val eo = j.optJSONObject("error")
                monErr = if (eo != null) {
                    MonitorError(
                        node = eo.optString("node"),
                        nodeType = eo.optString("node_type"),
                        message = eo.optString("message")
                    )
                } else null
            }
            delay(1000)
        }
    }

    val nodeIds = remember(nodes) { nodes.map { it.id }.toSet() }
    val matchedExecuted = remember(executed, nodeIds) { executed.intersect(nodeIds) }
    val curNodeObj = nodes.firstOrNull { it.id == curNode }
    val curTitle = curNodeObj?.let { it.title.ifBlank { kindName(it.kind) } } ?: ""
    val hasRunData = running || monErr != null || matchedExecuted.isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .padding(horizontal = 16.dp)
                .sheetScrollGuard()
        ) {
            // ---- 顶栏：标题 + 视图切换 + 关闭 ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("工作流执行", style = MaterialTheme.typography.titleMedium)
                    Text(
                        buildString {
                            if (nodes.isNotEmpty()) append("${nodes.size} 个节点")
                            if (running && totalElapsed > 0) append(" · 已用 ${formatSec(totalElapsed)}")
                            else if (runState == "done" && matchedExecuted.isNotEmpty() && totalElapsed > 0) {
                                append(" · 上次耗时 ${formatSec(totalElapsed)}")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // 流水线 / 拓扑图 分段切换
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = Palette.cardBorder(alpha = 0.55f)
                ) {
                    Row(modifier = Modifier.padding(3.dp)) {
                        ModeTab(
                            label = "流水线",
                            icon = Icons.Rounded.ViewAgenda,
                            selected = viewMode == "pipeline"
                        ) { viewMode = "pipeline" }
                        ModeTab(
                            label = "拓扑图",
                            icon = Icons.Rounded.AccountTree,
                            selected = viewMode == "graph"
                        ) { viewMode = "graph" }
                    }
                }
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            when {
                loading -> Box(
                    Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }

                err.isNotBlank() -> Box(
                    Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                else -> {
                    // ---- 状态横幅 ----
                    StatusBanner(
                        running = running,
                        runState = runState,
                        hasRunData = hasRunData,
                        curTitle = curTitle,
                        pv = pv,
                        pm = pm,
                        nodeElapsed = nodeElapsed,
                        doneCount = matchedExecuted.size,
                        totalCount = nodes.size,
                        error = monErr
                    )

                    Spacer(Modifier.height(10.dp))

                    // ---- 主内容区：流水线 OR 拓扑图 ----
                    if (viewMode == "pipeline") {
                        PipelineView(
                            nodes = nodes,
                            running = running,
                            curNode = curNode,
                            executed = executed,
                            cached = cached,
                            timings = timings,
                            pv = pv,
                            pm = pm,
                            nodeElapsed = nodeElapsed,
                            error = monErr,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        TopologyView(
                            nodes = nodes,
                            edges = edges,
                            running = running,
                            curNode = curNode,
                            executed = executed,
                            cached = cached,
                            timings = timings,
                            nodeElapsed = nodeElapsed,
                            error = monErr,
                            selectedId = selectedNodeId,
                            onSelect = { selectedNodeId = if (selectedNodeId == it) "" else it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ModeTab(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatusBanner(
    running: Boolean,
    runState: String,
    hasRunData: Boolean,
    curTitle: String,
    pv: Int,
    pm: Int,
    nodeElapsed: Double,
    doneCount: Int,
    totalCount: Int,
    error: MonitorError?
) {
    val isErr = error != null && !running
    val isDone = !running && !isErr && runState == "done" && hasRunData
    val containerColor = when {
        isErr -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
        running -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
        isDone -> Palette.foam().copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val dotColor = when {
        isErr -> MaterialTheme.colorScheme.error
        running -> MaterialTheme.colorScheme.primary
        isDone -> Palette.foam()
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = Palette.cardBorder(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isErr) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Box(Modifier.size(8.dp).background(dotColor, CircleShape))
                }
                Text(
                    when {
                        isErr -> "节点 #${error!!.node} 报错" +
                            (if (error.nodeType.isNotBlank()) "（${error.nodeType}）" else "")
                        running && curTitle.isNotBlank() -> buildString {
                            append("正在执行 · ").append(curTitle)
                            if (pm > 0) append("  $pv/$pm")
                        }
                        running -> "正在执行工作流…"
                        isDone -> "已完成执行 · $doneCount/$totalCount 节点"
                        else -> "当前空闲 · 等待下一次出图"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isErr) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (running && nodeElapsed > 0) {
                    Text(
                        formatSec(nodeElapsed),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (isErr && error!!.message.isNotBlank()) {
                Text(
                    error.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
            if (running && pm > 0) {
                Spacer(Modifier.height(7.dp))
                LinearProgressIndicator(
                    progress = { pv.toFloat() / pm.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
}

/** 视图 1：竖向分阶段流水线（默认视图，手机阅读最清晰） */
@Composable
private fun PipelineView(
    nodes: List<GraphNode>,
    running: Boolean,
    curNode: String,
    executed: Set<String>,
    cached: Set<String>,
    timings: Map<String, Double>,
    pv: Int,
    pm: Int,
    nodeElapsed: Double,
    error: MonitorError?,
    modifier: Modifier = Modifier
) {
    val stages = remember(nodes) { buildStages(nodes) }
    var expanded by remember(stages) { mutableStateOf<Set<String>>(emptySet()) }

    val pulse = rememberInfiniteTransition(label = "stagePulse")
    val glow by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(720), RepeatMode.Reverse),
        label = "glow"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        stages.forEachIndexed { idx, stage ->
            val hasRunning = running && stage.nodes.any { it.id == curNode }
            val hasError = !running && error != null && stage.nodes.any { it.id == error.node }
            val doneInStage = stage.nodes.count { it.id in executed }
            val allDone = doneInStage == stage.nodes.size && stage.nodes.isNotEmpty()
            val allCached = allDone && stage.nodes.all { it.id in cached }
            val stageDuration = stage.nodes.sumOf { timings[it.id] ?: 0.0 }
            val isOpen = stage.key in expanded || hasRunning || hasError

            val summaryLine = stage.nodes.mapNotNull { it.summary.takeIf { s -> s.isNotBlank() } }
                .distinct().take(2).joinToString(" · ")

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = when {
                    hasError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.38f)
                    hasRunning -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = when {
                    hasError -> BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f))
                    hasRunning -> Palette.selectedBorder(alpha = 0.55f + 0.35f * glow, width = 1.2.dp)
                    else -> Palette.cardBorder(alpha = 0.5f)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                expanded = if (stage.key in expanded) expanded - stage.key
                                else expanded + stage.key
                            }
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 左侧阶段状态圆徽章
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(
                                    when {
                                        hasError -> MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
                                        hasRunning -> stage.accent.copy(alpha = 0.26f)
                                        allDone -> Palette.foam().copy(alpha = 0.18f)
                                        else -> stage.accent.copy(alpha = 0.14f)
                                    },
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                hasError -> Icon(
                                    Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                hasRunning -> Box(
                                    Modifier
                                        .size(10.dp)
                                        .background(stage.accent.copy(alpha = glow), CircleShape)
                                )
                                allDone -> Icon(
                                    if (allCached) Icons.Rounded.Bolt else Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Palette.foam(),
                                    modifier = Modifier.size(15.dp)
                                )
                                else -> Text(
                                    "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = stage.accent
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 11.dp, end = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                stage.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                summaryLine.ifBlank { "${stage.nodes.size} 个节点" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // 右侧状态标签
                        val badgeText = when {
                            hasError -> "出错"
                            hasRunning && pm > 0 -> "$pv/$pm"
                            hasRunning -> if (nodeElapsed > 0) formatSec(nodeElapsed) else "运行中"
                            allCached -> "已缓存"
                            allDone && stageDuration > 0 -> formatSec(stageDuration)
                            allDone -> "完成"
                            doneInStage > 0 -> "$doneInStage/${stage.nodes.size}"
                            else -> "${stage.nodes.size} 节点"
                        }
                        val badgeColor = when {
                            hasError -> MaterialTheme.colorScheme.error
                            hasRunning -> MaterialTheme.colorScheme.primary
                            allDone -> Palette.foam()
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        StatusBadge(
                            text = badgeText,
                            color = badgeColor,
                            containerColor = badgeColor.copy(alpha = 0.14f)
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    // 展开该阶段内的具体节点
                    AnimatedVisibility(visible = isOpen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 13.dp, end = 13.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            stage.nodes.forEach { nd ->
                                val isCur = running && nd.id == curNode
                                val isErrNode = !running && error?.node == nd.id
                                val isCachedNode = nd.id in cached
                                val isDoneNode = nd.id in executed
                                val tSec = timings[nd.id] ?: 0.0

                                Surface(
                                    shape = RoundedCornerShape(11.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = if (isCur) Palette.selectedBorder(alpha = 0.55f, width = 1.dp)
                                    else if (isErrNode) BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f))
                                    else Palette.cardBorder(alpha = 0.4f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(7.dp)
                                                    .background(kindColor(nd.kind), CircleShape)
                                            )
                                            Text(
                                                nd.title.ifBlank { nd.cls },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                "#${nd.id}",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = FontFamily.Monospace
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                            )
                                            val stText = when {
                                                isErrNode -> "报错"
                                                isCur && pm > 0 -> "$pv/$pm"
                                                isCur -> if (nodeElapsed > 0) formatSec(nodeElapsed) else "运行中"
                                                isCachedNode -> "缓存"
                                                isDoneNode && tSec > 0 -> formatSec(tSec)
                                                isDoneNode -> "完成"
                                                else -> ""
                                            }
                                            if (stText.isNotBlank()) {
                                                Text(
                                                    stText,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = when {
                                                        isErrNode -> MaterialTheme.colorScheme.error
                                                        isCur -> MaterialTheme.colorScheme.primary
                                                        isDoneNode -> Palette.foam()
                                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                )
                                            }
                                        }
                                        if (nd.summary.isNotBlank()) {
                                            Text(
                                                nd.summary,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(start = 13.dp, top = 2.dp)
                                            )
                                        }
                                        if (isCur && pm > 0) {
                                            Spacer(Modifier.height(5.dp))
                                            LinearProgressIndicator(
                                                progress = { pv.toFloat() / pm.coerceAtLeast(1) },
                                                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                                                color = MaterialTheme.colorScheme.primary,
                                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

/** 视图 2：可交互带文字节点拓扑图 + 底部点击详情卡 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopologyView(
    nodes: List<GraphNode>,
    edges: List<GraphEdge>,
    running: Boolean,
    curNode: String,
    executed: Set<String>,
    cached: Set<String>,
    timings: Map<String, Double>,
    nodeElapsed: Double,
    error: MonitorError?,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val nodeW = 104.dp
    val nodeH = 34.dp
    val colGap = 32.dp
    val rowGap = 12.dp
    val cellW = nodeW + colGap
    val cellH = nodeH + rowGap

    val maxLevel = nodes.maxOfOrNull { it.level } ?: 0
    val maxOrder = nodes.maxOfOrNull { it.order } ?: 0
    val canvasW = cellW * (maxLevel + 1) + 24.dp
    val canvasH = cellH * (maxOrder + 1) + 20.dp

    val posX = { n: GraphNode -> cellW * n.level + 10.dp }
    val posY = { n: GraphNode -> cellH * n.order + 10.dp }
    val byId = remember(nodes) { nodes.associateBy { it.id } }

    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()

    // 自动滚动居中到当前正在执行的节点（或报错节点）
    val focusId = when {
        running && curNode.isNotBlank() -> curNode
        !running && error != null && error.node.isNotBlank() -> error.node
        else -> ""
    }
    LaunchedEffect(focusId) {
        val target = byId[focusId] ?: return@LaunchedEffect
        val tx = with(density) { (posX(target) - 90.dp).toPx() }.toInt().coerceAtLeast(0)
        val ty = with(density) { (posY(target) - 80.dp).toPx() }.toInt().coerceAtLeast(0)
        hScroll.animateScrollTo(tx)
        vScroll.animateScrollTo(ty)
    }

    val activeEdgeColor = MaterialTheme.colorScheme.primary
    val doneEdgeColor = Palette.foam().copy(alpha = 0.55f)
    val inactiveEdgeColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)

    val pulse = rememberInfiniteTransition(label = "topoPulse")
    val glow by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(760), RepeatMode.Reverse),
        label = "glow"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = Palette.cardBorder(alpha = 0.55f),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(hScroll)
                    .verticalScroll(vScroll)
            ) {
                Box(modifier = Modifier.width(canvasW).height(canvasH)) {
                    Canvas(modifier = Modifier.width(canvasW).height(canvasH)) {
                        val nW = with(density) { nodeW.toPx() }
                        val nH = with(density) { nodeH.toPx() }
                        edges.forEach { e ->
                            val a = byId[e.from] ?: return@forEach
                            val b = byId[e.to] ?: return@forEach
                            val x1 = with(density) { posX(a).toPx() } + nW
                            val y1 = with(density) { posY(a).toPx() } + nH / 2f
                            val x2 = with(density) { posX(b).toPx() }
                            val y2 = with(density) { posY(b).toPx() } + nH / 2f
                            val isActive = (running && (e.from == curNode || e.to == curNode)) ||
                                (selectedId.isNotBlank() && (e.from == selectedId || e.to == selectedId))
                            val isDone = e.from in executed && e.to in executed
                            val path = Path().apply {
                                moveTo(x1, y1)
                                cubicTo(
                                    x1 + (x2 - x1) * 0.5f, y1,
                                    x2 - (x2 - x1) * 0.5f, y2,
                                    x2, y2
                                )
                            }
                            drawPath(
                                path,
                                color = when {
                                    isActive -> activeEdgeColor.copy(alpha = 0.55f + 0.45f * glow)
                                    isDone -> doneEdgeColor
                                    else -> inactiveEdgeColor
                                },
                                style = Stroke(
                                    width = with(density) { (if (isActive) 2.2f else if (isDone) 1.5f else 1.1f).dp.toPx() }
                                )
                            )
                        }
                    }

                    nodes.forEach { n ->
                        val isCur = running && n.id == curNode
                        val isErrNode = !running && error?.node == n.id
                        val isDone = n.id in executed
                        val isSel = n.id == selectedId
                        val accent = kindColor(n.kind)
                        val borderColor = when {
                            isErrNode -> MaterialTheme.colorScheme.error
                            isCur -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f + 0.45f * glow)
                            isSel -> MaterialTheme.colorScheme.primary
                            isDone -> Palette.foam().copy(alpha = 0.6f)
                            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                        }
                        val fillAlpha by animateFloatAsState(
                            when {
                                isCur || isSel || isErrNode -> 1f
                                isDone -> 0.92f
                                else -> 0.78f
                            },
                            animationSpec = tween(260),
                            label = "pillAlpha"
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = fillAlpha),
                            border = BorderStroke(
                                width = if (isCur || isSel || isErrNode) 1.6.dp else 1.dp,
                                color = borderColor
                            ),
                            shadowElevation = if (isCur || isSel) 3.dp else 0.dp,
                            modifier = Modifier
                                .offset(x = posX(n), y = posY(n))
                                .width(nodeW)
                                .height(nodeH)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelect(n.id) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    Modifier
                                        .size(width = 4.dp, height = 16.dp)
                                        .background(
                                            if (isErrNode) MaterialTheme.colorScheme.error else accent,
                                            RoundedCornerShape(2.dp)
                                        )
                                )
                                Text(
                                    n.title.ifBlank { kindName(n.kind) },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isDone && !isCur && !isErrNode) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Palette.foam(),
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ---- 底部节点详情卡（点任意节点查看） ----
        val picked = byId[selectedId] ?: byId[focusId]
        Spacer(Modifier.height(8.dp))
        if (picked != null) {
            val ins = remember(picked.id, edges) {
                edges.filter { it.to == picked.id }.mapNotNull { byId[it.from] }.distinctBy { it.id }
            }
            val outs = remember(picked.id, edges) {
                edges.filter { it.from == picked.id }.mapNotNull { byId[it.to] }.distinctBy { it.id }
            }
            val isCur = running && picked.id == curNode
            val isErrNode = !running && error?.node == picked.id
            val stLabel = when {
                isErrNode -> "报错"
                isCur -> "运行中" + (if (nodeElapsed > 0) " · ${formatSec(nodeElapsed)}" else "")
                picked.id in cached -> "已缓存"
                picked.id in executed -> "已完成" + ((timings[picked.id] ?: 0.0).takeIf { it > 0 }?.let { " · ${formatSec(it)}" } ?: "")
                else -> "待执行"
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = Palette.cardBorder(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusBadge(
                            text = kindName(picked.kind),
                            color = kindColor(picked.kind)
                        )
                        Text(
                            picked.title.ifBlank { picked.cls },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "#${picked.id} · $stLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (picked.summary.isNotBlank() || picked.cls.isNotBlank()) {
                        Text(
                            picked.summary.ifBlank { picked.cls },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (ins.isNotEmpty() || outs.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ins.take(3).forEach { up ->
                                NeighborChip("← ${up.title.ifBlank { "#${up.id}" }}") { onSelect(up.id) }
                            }
                            outs.take(3).forEach { dn ->
                                NeighborChip("→ ${dn.title.ifBlank { "#${dn.id}" }}") { onSelect(dn.id) }
                            }
                        }
                    }
                }
            }
        } else {
            Text(
                "轻触画布中任意节点可查看参数与上下游连接",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun NeighborChip(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = Palette.cardBorder(alpha = 0.5f),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

package com.fly.comfymobile.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fly.comfymobile.model.WorkflowItem

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun WorkflowsScreen(
    items: List<WorkflowItem>,
    selectedId: String,
    loading: Boolean,
    error: String,
    onOpen: (WorkflowItem) -> Unit,
    onRefresh: () -> Unit,
    onRename: ((WorkflowItem, String) -> Unit)? = null,
    onDelete: ((WorkflowItem) -> Unit)? = null
) {
    var q by rememberSaveable { mutableStateOf("") }
    var onlyUsable by rememberSaveable { mutableStateOf(false) }
    var menuItem by remember { mutableStateOf<WorkflowItem?>(null) }
    var renameTarget by remember { mutableStateOf<WorkflowItem?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<WorkflowItem?>(null) }

    val hasUnusable = items.any { !it.usable }
    val searchFiltered = if (q.isBlank()) items else items.filter {
        it.name.contains(q, ignoreCase = true) ||
            it.id.contains(q, ignoreCase = true) ||
            it.model.contains(q, ignoreCase = true) ||
            it.workflowName.contains(q, ignoreCase = true)
    }
    val usableCount = searchFiltered.count { it.usable }
    val shown = if (onlyUsable && hasUnusable) searchFiltered.filter { it.usable } else searchFiltered

    Column(modifier = Modifier.fillMaxSize()) {
        // 紧凑搜索栏（仅在数量较多或正在搜索时显示更有存在感，始终可用）
        OutlinedTextField(
            value = q,
            onValueChange = { q = it },
            placeholder = { Text("搜索工作流名、模型或 ID…", style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            },
            trailingIcon = {
                if (q.isNotBlank()) {
                    IconButton(onClick = { q = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "清除", modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {}),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp)
        )

        if (hasUnusable) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !onlyUsable,
                        onClick = { onlyUsable = false },
                        label = { Text("全部 (${searchFiltered.size})", style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = if (!onlyUsable) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        shape = RoundedCornerShape(12.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                    FilterChip(
                        selected = onlyUsable,
                        onClick = { onlyUsable = true },
                        label = { Text("可调参 ($usableCount)", style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = if (onlyUsable) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        shape = RoundedCornerShape(12.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
                Text(
                    if (q.isBlank()) "共 ${shown.size} 项" else "匹配 ${shown.size} 项",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (items.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "长按或点右侧可重命名 / 删除",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    if (q.isBlank()) "共 ${shown.size} 套" else "匹配 ${shown.size} 套",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (loading && items.isEmpty()) {
            WorkflowSkeleton(5)
            return@Column
        }

        if (error.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        error,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onRefresh) {
                        Text("重试", color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = loading,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            if (shown.isEmpty() && !loading) {
                EmptyState(
                    title = if (q.isNotBlank() || onlyUsable) "没有匹配的工作流" else "还没有工作流",
                    subtitle = if (q.isNotBlank() || onlyUsable) "尝试清除搜索词或切换筛选条件"
                    else "下拉刷新或在电脑端 ComfyUI 运行一次工作流",
                    icon = Icons.Rounded.AccountTree,
                    actionLabel = if (q.isNotBlank() || onlyUsable) "重置筛选" else "刷新列表",
                    onAction = {
                        if (q.isNotBlank() || onlyUsable) {
                            q = ""
                            onlyUsable = false
                        } else {
                            onRefresh()
                        }
                    }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(shown, key = { it.id }) { wf ->
                        val selected = wf.id == selectedId
                        val canManage = wf.source == "preset" && (onRename != null || onDelete != null)
                        val metaParts = buildList {
                            if (wf.model.isNotBlank() &&
                                !wf.name.contains(wf.model.substringBefore("_"), ignoreCase = true)
                            ) {
                                add(wf.model)
                            }
                            if (wf.loraCount > 0) add("${wf.loraCount} LoRA")
                            if (wf.nodes > 0) add("${wf.nodes} 节点")
                        }

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .combinedClickable(
                                    enabled = wf.usable || canManage,
                                    onClick = { if (wf.usable) onOpen(wf) },
                                    onLongClick = { if (canManage) menuItem = wf }
                                ),
                            shape = RoundedCornerShape(16.dp),
                            color = when {
                                selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
                                wf.usable -> MaterialTheme.colorScheme.surface
                                else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
                            },
                            border = if (selected) Palette.selectedBorder() else Palette.cardBorder()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 13.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .background(
                                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                            else MaterialTheme.colorScheme.primaryContainer.copy(
                                                alpha = if (wf.usable) 0.5f else 0.22f
                                            ),
                                            RoundedCornerShape(11.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        if (wf.source == "preset") Icons.Rounded.AccountTree
                                        else Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                        tint = if (wf.usable) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            wf.name.ifBlank { "#${wf.shortId}" },
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = if (wf.usable) MaterialTheme.colorScheme.onSurface
                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (selected) {
                                            Icon(
                                                Icons.Rounded.CheckCircle,
                                                contentDescription = "当前使用中",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (!wf.usable) {
                                            StatusBadge(
                                                text = "需先在电脑端运行一次",
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        } else {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                                            ) {
                                                Text(
                                                    "#${wf.shortId}",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontFamily = FontFamily.Monospace
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            if (metaParts.isNotEmpty()) {
                                                Text(
                                                    metaParts.joinToString(" · "),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                                if (canManage) {
                                    IconButton(
                                        onClick = { menuItem = wf },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.MoreVert,
                                            contentDescription = "管理",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                } else if (!wf.usable) {
                                    Icon(
                                        Icons.Rounded.Lock,
                                        contentDescription = "不可用",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                        modifier = Modifier
                                            .padding(end = 8.dp)
                                            .size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- 管理菜单（重命名 / 删除） ----
    val targetMenu = menuItem
    if (targetMenu != null) {
        ModalBottomSheet(
            onDismissRequest = { menuItem = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(
                    targetMenu.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    buildString {
                        append("ID: #").append(targetMenu.shortId)
                        if (targetMenu.workflowName.isNotBlank()) {
                            append(" · ComfyUI: ").append(targetMenu.workflowName)
                        }
                        if (targetMenu.nodes > 0) append(" · ${targetMenu.nodes} 节点")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
                )
                if (onRename != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                renameDraft = targetMenu.alias.ifBlank { targetMenu.name }
                                renameTarget = targetMenu
                                menuItem = null
                            }
                            .padding(horizontal = 8.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text("重命名工作流", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (onDelete != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                deleteTarget = targetMenu
                                menuItem = null
                            }
                            .padding(horizontal = 8.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            "删除此预设",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // ---- 重命名弹窗 ----
    val rt = renameTarget
    if (rt != null && onRename != null) {
        AlertDialog(
            shape = RoundedCornerShape(22.dp),
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名工作流", style = MaterialTheme.typography.titleSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = renameDraft,
                        onValueChange = { renameDraft = it.take(48) },
                        singleLine = true,
                        placeholder = { Text("输入简短易记的名称（留空恢复自动）") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "ID #${rt.shortId}" +
                            (if (rt.workflowName.isNotBlank()) " · 原始文件：${rt.workflowName}" else ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val saved = renameDraft.trim()
                    renameTarget = null
                    onRename(rt, saved)
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("取消") }
            }
        )
    }

    // ---- 删除确认弹窗 ----
    val dt = deleteTarget
    if (dt != null && onDelete != null) {
        AlertDialog(
            shape = RoundedCornerShape(22.dp),
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除工作流预设？", style = MaterialTheme.typography.titleSmall) },
            text = {
                Text(
                    "仅删除网关端缓存的预设「${dt.name}」，不会影响电脑端 ComfyUI 的原始工作流文件。",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    onDelete(dt)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }
}

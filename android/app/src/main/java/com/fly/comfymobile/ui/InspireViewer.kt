package com.fly.comfymobile.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fly.comfymobile.net.Images
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 画廊全屏看图：
 * - 立即复用列表缓存图（0ms 占位），后台平滑升级高清图
 * - 左右滑动切换（一次滑一张），双指缩放 / 双击放大
 * - 底部：快捷标签搜图 + 收藏 / 保存 / 详情 / 套用
 */
@Composable
internal fun InspireViewer(
    base: String,
    token: String,
    insecure: Boolean,
    items: List<InspireItem>,
    startIndex: Int,
    favIds: Set<Long>,
    thumbCache: Map<Long, Bitmap2> = emptyMap(),
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    onSearchTag: (String) -> Unit = {},
    onOpenDetail: (InspireItem) -> Unit = {},
    onToggleFav: (InspireItem, Boolean) -> Unit,
    onSave: suspend (InspireItem) -> String,
    onApply: (InspireItem, Boolean) -> Unit,
    onClose: () -> Unit
) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val safeStart = startIndex.coerceIn(0, items.lastIndex)
    val pager = rememberPagerState(initialPage = safeStart) { items.size }
    androidx.activity.compose.BackHandler { onClose() }

    val current = items.getOrNull(pager.currentPage) ?: items[safeStart]
    var msg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    // 接近末尾时自动续加载下一页
    LaunchedEffect(pager.currentPage, items.size, hasMore, loadingMore) {
        if (hasMore && !loadingMore && items.isNotEmpty() && pager.currentPage >= items.size - 3) {
            onLoadMore()
        }
    }

    // 预取相邻一张，翻页更顺滑
    LaunchedEffect(pager.currentPage) {
        listOf(pager.currentPage + 1, pager.currentPage - 1).forEach { idx ->
            val it = items.getOrNull(idx) ?: return@forEach
            val src = it.big.ifBlank { it.thumb }
            val enc = java.net.URLEncoder.encode(src, "UTF-8").replace("+", "%20")
            withContext(Dispatchers.IO) {
                Images.loadApiCached(
                    base, token, insecure,
                    "/api/v1/inspire/thumb?u=$enc&w=1200", 1200
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Palette.PineBase.copy(alpha = 0.96f))
            .safeDrawingPadding()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { })
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶部：序号 + 评分 + 分辨率 + 关闭
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${pager.currentPage + 1} / ${items.size}",
                    style = MaterialTheme.typography.titleSmall,
                    color = Palette.PineText
                )
                Spacer(Modifier.width(8.dp))
                StatusBadge(
                    text = "score ${current.score}",
                    color = Palette.PineSubtle,
                    containerColor = Palette.PineOverlay.copy(alpha = 0.85f)
                )
                if (current.width > 0 && current.height > 0) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${current.width}×${current.height}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Palette.PineSubtle
                    )
                }
                if (loadingMore) {
                    Spacer(Modifier.width(8.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 1.5.dp,
                        color = Palette.PineIris
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = Palette.PineText
                    )
                }
            }

            // 图片：横向分页 + 缩放（立即用缩略图占位，后台升高清）
            HorizontalPager(
                state = pager,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            ) { page ->
                val it = items[page]
                ViewerPage(base, token, insecure, it, preview = thumbCache[it.id])
            }

            // 底部：快捷标签胶囊 + 悬浮操作条
            val quickTags = remember(current.id) {
                val list = ArrayList<Triple<String, String, String>>()
                val seen = HashSet<String>()
                fun addChip(display: String, qTag: String, kind: String) {
                    val clean = qTag.trim().removePrefix("@").replace(" ", "_")
                    val k = clean.lowercase()
                    if (clean.isBlank() || k in seen) return
                    seen.add(k)
                    list.add(Triple(display, clean, kind))
                }
                current.fields.firstOrNull { it.key == "artist_tags" }?.value
                    ?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }?.take(3)
                    ?.forEach { tok ->
                        val clean = tok.removePrefix("@").replace(" ", "_")
                        addChip("@$clean", clean, "artist")
                    }
                current.fields.firstOrNull { it.key == "character_tags" }?.value
                    ?.split(',')?.map { it.trim() }?.filter { it.isNotBlank() }?.take(4)
                    ?.forEach { tok ->
                        addChip(tok, tok.replace(" ", "_"), "character")
                    }
                current.allTags.forEach { tg ->
                    if (list.size >= 10) return@forEach
                    addChip(tg, tg.replace(" ", "_"), "general")
                }
                list
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (msg.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Palette.PineOverlay.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, Palette.PineBorder.copy(alpha = 0.6f)),
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        Text(
                            msg,
                            style = MaterialTheme.typography.labelMedium,
                            color = Palette.PineText,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }

                if (quickTags.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(quickTags) { (disp, qTag, kind) ->
                            val chipColor = when (kind) {
                                "artist" -> Palette.PineIris
                                "character" -> Palette.PineFoam
                                else -> Palette.PineText
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Palette.PineSurface.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, chipColor.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSearchTag(qTag) }
                            ) {
                                Text(
                                    disp,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = chipColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                val faved = favIds.contains(current.id)
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Palette.PineSurface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, Palette.PineBorder.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ViewerButton(
                            text = if (faved) "已收藏" else "收藏",
                            icon = if (faved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            active = faved,
                            modifier = Modifier.weight(1f)
                        ) {
                            onToggleFav(current, !faved)
                            msg = if (faved) "已取消收藏" else "已收藏"
                            scope.launch {
                                kotlinx.coroutines.delay(1600)
                                if (msg == "已收藏" || msg == "已取消收藏") msg = ""
                            }
                        }
                        ViewerButton(
                            text = "保存",
                            icon = Icons.Rounded.Download,
                            modifier = Modifier.weight(1f)
                        ) {
                            scope.launch { msg = "保存中…"; msg = onSave(current) }
                        }
                        ViewerButton(
                            text = "详情",
                            icon = Icons.Rounded.Tune,
                            modifier = Modifier.weight(1f)
                        ) {
                            onOpenDetail(current)
                        }
                        ViewerButton(
                            text = "套用",
                            icon = Icons.Rounded.Check,
                            primary = true,
                            modifier = Modifier.weight(1f)
                        ) {
                            onApply(current, false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerPage(
    base: String,
    token: String,
    insecure: Boolean,
    item: InspireItem,
    preview: Bitmap2? = null
) {
    var bmp by remember(item.id) { mutableStateOf(preview) }
    var hdLoaded by remember(item.id) { mutableStateOf(false) }
    var failed by remember(item.id) { mutableStateOf(false) }
    var retryTick by remember(item.id) { mutableStateOf(0) }

    LaunchedEffect(item.id, retryTick) {
        failed = false
        val src = item.big.ifBlank { item.thumb }
        val enc = java.net.URLEncoder.encode(src, "UTF-8").replace("+", "%20")
        val b = withContext(Dispatchers.IO) {
            Images.loadApiCached(base, token, insecure, "/api/v1/inspire/thumb?u=$enc&w=1200", 1200)
        }
        if (b != null) {
            bmp = Bitmap2(b)
            hdLoaded = true
        } else {
            failed = true
        }
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (bmp != null) {
            ZoomableImage(bmp, Modifier.fillMaxSize())
            if (!hdLoaded && !failed) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Palette.PineOverlay.copy(alpha = 0.78f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(11.dp),
                            strokeWidth = 1.5.dp,
                            color = Palette.PineIris
                        )
                        Text(
                            "高清加载中",
                            style = MaterialTheme.typography.labelSmall,
                            color = Palette.PineSubtle
                        )
                    }
                }
            }
        } else if (failed) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Palette.PineOverlay.copy(alpha = 0.85f),
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { retryTick++ }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = Palette.PineIris,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        "加载失败 · 点此重试",
                        style = MaterialTheme.typography.labelMedium,
                        color = Palette.PineText
                    )
                }
            }
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                strokeWidth = 2.dp,
                color = Palette.PineIris
            )
        }
    }
}

@Composable
private fun ViewerButton(
    text: String,
    icon: ImageVector,
    active: Boolean = false,
    primary: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val containerColor: Color
    val contentColor: Color
    when {
        active -> {
            containerColor = Palette.PineLove.copy(alpha = 0.22f)
            contentColor = Palette.PineLove
        }
        primary -> {
            containerColor = Palette.PineIris
            contentColor = Palette.PineBase
        }
        else -> {
            containerColor = Palette.PineOverlay
            contentColor = Palette.PineText
        }
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

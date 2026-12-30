package com.fly.comfymobile.ui

import com.fly.comfymobile.BuildConfig
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fly.comfymobile.net.Api
import com.fly.comfymobile.net.Images
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import org.json.JSONObject

/** Compose 状态里包一层 Bitmap */
data class Bitmap2(val value: Bitmap)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun AsyncThumb(
    base: String,
    token: String,
    insecure: Boolean,
    path: String,
    modifier: Modifier = Modifier,
    thumb: Int = 300,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    blur: Boolean = false
) {
    var bmp by remember(path) { mutableStateOf<Bitmap2?>(null) }
    LaunchedEffect(path) {
        val b = Images.load(base, token, insecure, path, thumb)
        if (b != null) bmp = Bitmap2(b)
    }
    val cardShape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(cardShape)
            .border(Palette.cardBorder(), cardShape)
            .background(MaterialTheme.colorScheme.surface)
            .then(
                if (onClick != null || onLongClick != null) Modifier.combinedClickable(
                    onClick = { onClick?.invoke() },
                    onLongClick = { onLongClick?.invoke() }
                ) else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        FadeInBitmap(
            bmp, path,
            Modifier.fillMaxSize().then(
                if (blur) Modifier.blur(18.dp) else Modifier
            ),
            ContentScale.Crop
        )
        if (blur) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.12f))
            )
            Surface(
                color = Palette.PineBase.copy(alpha = 0.72f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = Palette.PineText,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        "NSFW",
                        style = MaterialTheme.typography.labelSmall,
                        color = Palette.PineText
                    )
                }
            }
        }
    }
}

private data class OutputDateGroup(
    val key: String,
    val label: String,
    val items: List<OutputItem>
)

private fun groupOutputsByDate(list: List<OutputItem>): List<OutputDateGroup> {
    if (list.isEmpty()) return emptyList()
    val nowCal = java.util.Calendar.getInstance()
    val todayYear = nowCal.get(java.util.Calendar.YEAR)
    val todayDay = nowCal.get(java.util.Calendar.DAY_OF_YEAR)
    val yestCal = (nowCal.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
    val yestYear = yestCal.get(java.util.Calendar.YEAR)
    val yestDay = yestCal.get(java.util.Calendar.DAY_OF_YEAR)
    val weekNames = arrayOf("", "日", "一", "二", "三", "四", "五", "六")

    val buckets = LinkedHashMap<String, Pair<String, MutableList<OutputItem>>>()
    val cal = java.util.Calendar.getInstance()
    for (item in list) {
        val key: String
        val label: String
        if (item.mtime <= 0L) {
            key = "unknown"
            label = "更早"
        } else {
            cal.timeInMillis = item.mtime * 1000L
            val y = cal.get(java.util.Calendar.YEAR)
            val m = cal.get(java.util.Calendar.MONTH) + 1
            val d = cal.get(java.util.Calendar.DAY_OF_MONTH)
            val doy = cal.get(java.util.Calendar.DAY_OF_YEAR)
            val dow = weekNames.getOrElse(cal.get(java.util.Calendar.DAY_OF_WEEK)) { "" }
            key = "$y-$m-$d"
            label = when {
                y == todayYear && doy == todayDay -> "今天 · ${m}月${d}日"
                y == yestYear && doy == yestDay -> "昨天 · ${m}月${d}日"
                y == todayYear -> "${m}月${d}日" + if (dow.isNotEmpty()) " · 周$dow" else ""
                else -> "${y}年${m}月${d}日"
            }
        }
        buckets.getOrPut(key) { label to ArrayList() }.second.add(item)
    }
    return buckets.map { (k, pair) -> OutputDateGroup(k, pair.first, pair.second) }
}

private fun formatOutputTime(mtimeSec: Long): String {
    if (mtimeSec <= 0L) return ""
    val diffSec = ((System.currentTimeMillis() / 1000L) - mtimeSec).coerceAtLeast(0L)
    if (diffSec < 60) return "刚刚"
    if (diffSec < 3600) return "${diffSec / 60} 分钟前"
    val nowCal = java.util.Calendar.getInstance()
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = mtimeSec * 1000L }
    val hhmm = String.format("%02d:%02d", cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE))
    val sameYear = nowCal.get(java.util.Calendar.YEAR) == cal.get(java.util.Calendar.YEAR)
    val today = sameYear && nowCal.get(java.util.Calendar.DAY_OF_YEAR) == cal.get(java.util.Calendar.DAY_OF_YEAR)
    if (today) return "今天 $hhmm"
    val yestCal = (nowCal.clone() as java.util.Calendar).apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
    val yesterday = yestCal.get(java.util.Calendar.YEAR) == cal.get(java.util.Calendar.YEAR) &&
        yestCal.get(java.util.Calendar.DAY_OF_YEAR) == cal.get(java.util.Calendar.DAY_OF_YEAR)
    if (yesterday) return "昨天 $hhmm"
    val m = cal.get(java.util.Calendar.MONTH) + 1
    val d = cal.get(java.util.Calendar.DAY_OF_MONTH)
    return if (sameYear) "${m}月${d}日 $hhmm" else "${cal.get(java.util.Calendar.YEAR)}/${m}/${d}"
}

/** 结果页：顶部「最新生图」高亮卡 + 按日期分组的两列画廊 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ResultsGrid(
    base: String,
    token: String,
    insecure: Boolean,
    outputs: List<OutputItem>,
    refreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    error: String = "",
    onLoadMore: () -> Unit = {},
    onOpen: (OutputItem) -> Unit,
    onLongPress: (OutputItem) -> Unit = {},
    revealNsfw: Boolean = false,
    gridState: LazyGridState = rememberLazyGridState()
) {
    val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
    val totalGridItems = gridState.layoutInfo.totalItemsCount
    LaunchedEffect(lastVisible, totalGridItems, hasMore, loadingMore) {
        if (hasMore && !loadingMore && totalGridItems > 0 && lastVisible >= totalGridItems - 8) {
            onLoadMore()
        }
    }

    val latest = outputs.firstOrNull()
    val dateGroups = remember(outputs) {
        if (outputs.size <= 1) emptyList() else groupOutputsByDate(outputs.drop(1))
    }

    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize()
    ) {
        if (outputs.isEmpty() && !refreshing) {
            EmptyState(
                title = if (error.isNotBlank()) "加载出图列表失败" else "还没有生成过图片",
                subtitle = if (error.isNotBlank()) error else "生成完成后会出现在这里，也可以下拉刷新",
                icon = Icons.Rounded.PhotoLibrary,
                actionLabel = if (error.isNotBlank()) "重试" else "刷新",
                onAction = onRefresh
            )
            return@PullToRefreshBox
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
        ) {
            if (latest != null) {
                item(key = "latest:${latest.path}", span = { GridItemSpan(2) }) {
                    LatestOutputCard(
                        base = base,
                        token = token,
                        insecure = insecure,
                        item = latest,
                        blur = latest.nsfw && !revealNsfw,
                        onClick = { onOpen(latest) },
                        onLongClick = { onLongPress(latest) }
                    )
                }
            }

            dateGroups.forEach { group ->
                item(key = "day:${group.key}", span = { GridItemSpan(2) }) {
                    DateSectionHeader(
                        label = group.label,
                        count = group.items.size
                    )
                }
                itemsIndexed(group.items, key = { _, it -> it.path }) { idx, it ->
                    var appeared by remember(it.path) { mutableStateOf(false) }
                    LaunchedEffect(it.path) {
                        if (idx < 6) {
                            kotlinx.coroutines.delay(idx * 36L)
                        }
                        appeared = true
                    }
                    val a by androidx.compose.animation.core.animateFloatAsState(
                        targetValue = if (appeared) 1f else 0f,
                        animationSpec = androidx.compose.animation.core.tween(240),
                        label = "enter"
                    )
                    AsyncThumb(
                        base = base, token = token, insecure = insecure, path = it.path,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatioSafe(it)
                            .graphicsLayer {
                                alpha = a
                                scaleX = 0.95f + 0.05f * a
                                scaleY = 0.95f + 0.05f * a
                            },
                        onClick = { onOpen(it) },
                        onLongClick = { onLongPress(it) },
                        blur = it.nsfw && !revealNsfw
                    )
                }
            }

            // 滚到底自动加载下一页（也支持点击重试）
            if (hasMore) {
                item(key = "load_more", span = { GridItemSpan(2) }) {
                    LaunchedEffect(outputs.size) { onLoadMore() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !loadingMore) { onLoadMore() }
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (loadingMore) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                "加载更多…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LatestOutputCard(
    base: String,
    token: String,
    insecure: Boolean,
    item: OutputItem,
    blur: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val ratio = if (item.w > 0 && item.h > 0) {
        (item.w.toFloat() / item.h).coerceIn(0.85f, 1.65f)
    } else 1.15f
    val timeText = formatOutputTime(item.mtime)
    val dimText = if (item.w > 0 && item.h > 0) "${item.w}×${item.h}" else ""
    val metaText = listOf(timeText, dimText).filter { it.isNotBlank() }.joinToString(" · ")

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = Palette.selectedBorder(alpha = 0.72f, width = 1.5.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            "最新生图",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (metaText.isNotBlank()) {
                    Text(
                        metaText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            AsyncThumb(
                base = base,
                token = token,
                insecure = insecure,
                path = item.path,
                thumb = 600,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio),
                onClick = onClick,
                onLongClick = onLongClick,
                blur = blur
            )
        }
    }
}

@Composable
private fun DateSectionHeader(label: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp, start = 2.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(13.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary)
        )
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        )
        Text(
            "$count 张",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun Modifier.aspectRatioSafe(it: OutputItem): Modifier =
    this.aspectRatio(if (it.w > 0 && it.h > 0) it.w.toFloat() / it.h else 0.75f)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullImageViewer(
    base: String,
    token: String,
    insecure: Boolean,
    initial: OutputItem,
    outputs: List<OutputItem>,
    total: Int,
    onMore: () -> Unit,
    revealNsfw: Boolean = false,
    onUseParams: (OutputItem) -> Unit,
    onDelete: (OutputItem) -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pages = remember(outputs, initial) {
        if (outputs.any { it.path == initial.path }) outputs else listOf(initial) + outputs
    }
    val pager = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = pages.indexOfFirst { it.path == initial.path }
    ) { pages.size }
    val index = pager.currentPage.coerceIn(pages.indices)
    val item = pages[index]
    LaunchedEffect(index, pages.size, total) {
        if (index >= pages.size - 4 && outputs.size < total) onMore()
    }
    var msg by remember(item.path) { mutableStateOf("") }
    var confirmDel by remember(item.path) { mutableStateOf(false) }
    var tagsOpen by remember(item.path) { mutableStateOf(false) }

    // 直接铺满宿主（不再用 Dialog：窗口高度不受控，底部按钮会被顶出屏幕）
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Palette.PineBase.copy(alpha = 0.96f))
            .safeDrawingPadding()
            // 吞掉点击，避免穿透到底层界面
            .pointerInput(Unit) {
                detectTapGestures(onTap = { })
            }
    ) {
        androidx.activity.compose.BackHandler { onClose() }
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "关闭",
                        tint = Palette.PineText
                    )
                }
                Text(
                    item.path.substringAfterLast('/'),
                    style = MaterialTheme.typography.titleSmall,
                    color = Palette.PineText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                )
                IconButton(enabled = !pager.isScrollInProgress, onClick = { tagsOpen = true }) {
                    Icon(
                        Icons.Rounded.Sell,
                        contentDescription = "看标签",
                        tint = Palette.PineText
                    )
                }
                Text("${index + 1} / ${maxOf(total, pages.size)}", color = Palette.PineText,
                    style = MaterialTheme.typography.labelMedium)
                Box {
                    IconButton(enabled = !pager.isScrollInProgress, onClick = { confirmDel = true }) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "删除",
                            tint = Palette.PineLove
                        )
                    }
                }
            }

            androidx.compose.foundation.pager.HorizontalPager(
                state = pager,
                key = { pages[it].path },
                pageSpacing = 8.dp,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { page ->
                val photo = pages[page]
                var revealed by remember(photo.path) { mutableStateOf(revealNsfw || !photo.nsfw) }
                var bmp by remember(photo.path) { mutableStateOf<Bitmap2?>(null) }
                var full by remember(photo.path) { mutableStateOf(false) }
                var failed by remember(photo.path) { mutableStateOf(false) }
                var retry by remember(photo.path) { mutableStateOf(0) }
                val settled = pager.settledPage == page
                LaunchedEffect(photo.path, revealed, retry, settled) {
                    if (!revealed) return@LaunchedEffect
                    failed = false
                    if (bmp == null) Images.load(base, token, insecure, photo.path, 600)?.let { bmp = Bitmap2(it) }
                    if (!settled || full) return@LaunchedEffect
                    Images.loadFull(base, token, insecure, photo.path)?.let {
                        bmp = Bitmap2(it)
                        full = true
                    }
                    failed = bmp == null
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (revealed && bmp == null) {
                        if (failed) Text("加载失败，点击重试", Modifier.clickable { retry++ }, color = Palette.PineText)
                        else androidx.compose.material3.CircularProgressIndicator(color = Palette.PineIris)
                    }
                    ZoomableImage(
                        bmp,
                        Modifier
                            .fillMaxSize()
                            .then(if (revealed) Modifier else Modifier.blur(26.dp))
                    )
                    if (bmp != null && revealed) {
                        StatusBadge(
                            text = if (full) "原图" else "预览",
                            color = Palette.PineText,
                            containerColor = Palette.PineOverlay.copy(alpha = 0.8f),
                            modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)
                        )
                    }
                    if (!revealed) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Palette.PineSurface.copy(alpha = 0.88f),
                            border = BorderStroke(1.dp, Palette.PineBorder),
                            modifier = Modifier.clickable { revealed = true }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.VisibilityOff,
                                    contentDescription = null,
                                    tint = Palette.PineText,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    "NSFW",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Palette.PineText,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                                Text(
                                    "点击显示",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Palette.PineSubtle,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 底部悬浮操作栏
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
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
                            style = MaterialTheme.typography.labelSmall,
                            color = Palette.PineText,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Palette.PineSurface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, Palette.PineBorder.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        run {
                            Button(
                                enabled = !pager.isScrollInProgress,
                                onClick = { onUseParams(item) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(20.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Palette.PineOverlay,
                                    contentColor = Palette.PineText
                                )
                            ) {
                                Icon(
                                    Icons.Rounded.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("用此图参数", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                        Button(
                            enabled = !pager.isScrollInProgress,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                scope.launch {
                                    msg = "保存中…"
                                    val bytes = Images.fetchBytes(
                                        base, token, insecure, item.path
                                    )
                                    msg = if (bytes == null) "保存失败：下载不到原图"
                                    else saveImageBytes(ctx, bytes, item.path.substringAfterLast('/'))
                                }
                            },
                            shape = RoundedCornerShape(20.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Palette.PineIris,
                                contentColor = Palette.PineBase
                            )
                        ) {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("保存原图", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (tagsOpen) {
        OutputTagsSheet(
            base = base,
            token = token,
            insecure = insecure,
            path = item.path,
            onDismiss = { tagsOpen = false }
        )
    }

    if (confirmDel) {
        AlertDialog(
            shape = RoundedCornerShape(24.dp),
            onDismissRequest = { confirmDel = false },
            title = { Text("删除这张图？") },
            text = { Text("文件会从服务器上真正删掉，不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDel = false
                    onDelete(item)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDel = false }) { Text("取消") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OutputTagsSheet(
    base: String,
    token: String,
    insecure: Boolean,
    path: String,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var loading by remember(path) { mutableStateOf(true) }
    var err by remember(path) { mutableStateOf("") }
    var data by remember(path) { mutableStateOf<JSONObject?>(null) }
    var tip by remember { mutableStateOf("") }

    fun copyText(text: String, label: String) {
        if (text.isBlank()) return
        try {
            val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
            cm?.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
            tip = "已复制「" + label + "」"
        } catch (e: Exception) {
            tip = "复制失败"
        }
    }

    LaunchedEffect(path) {
        val enc = URLEncoder.encode(path, "UTF-8").replace("+", "%20")
        val r = withContext(Dispatchers.IO) {
            Api.get(base, "/api/v1/prompt?p=" + enc, token, 20000, insecure)
        }
        val j = r.json()
        loading = false
        if (j != null && j.optBoolean("ok", false)) {
            data = j
        } else {
            val m = j?.optString("msg").orEmpty()
            err = if (m.isNotBlank()) m else "读取失败：" + r.body.take(60)
        }
    }

    val groups = data?.optJSONArray("texts")
    val negative = data?.optString("negative").orEmpty()
    val params = data?.optJSONObject("params")
    val meta = ArrayList<String>()
    if (params != null) {
        val model = params.optString("model")
            .substringAfterLast("/")
            .removeSuffix(".safetensors")
            .removeSuffix(".ckpt")
        if (model.isNotBlank()) meta.add(model)
        if (!params.isNull("steps")) meta.add("步数 " + params.optString("steps"))
        if (!params.isNull("cfg")) meta.add("CFG " + params.optString("cfg"))
        val sampler = params.optString("sampler")
        if (sampler.isNotBlank()) meta.add(sampler)
        val loras = params.optJSONArray("loras")
        if (loras != null && loras.length() > 0) meta.add("LoRA x" + loras.length())
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("这张图的标签", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (tip.isNotBlank()) tip else "长按文字可选中，点右侧图标复制",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (tip.isNotBlank()) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭")
                }
            }

            if (meta.isNotEmpty()) {
                Text(
                    meta.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                )
            }

            when {
                loading -> Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }

                data == null -> Text(
                    err.ifBlank { "读不到标签" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )

                else -> {
                    val n = groups?.length() ?: 0
                    if (n == 0 && negative.isBlank()) {
                        Text(
                            "这张图没有可读的提示词",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(n) { i ->
                                val o = groups?.optJSONObject(i)
                                if (o != null) {
                                    val label = o.optString("label").ifBlank { "提示词" }
                                    val text = o.optString("text")
                                    TagCard(label, text, false) { copyText(text, label) }
                                }
                            }
                            if (negative.isNotBlank()) {
                                item {
                                    TagCard("负面提示词", negative, true) {
                                        copyText(negative, "负面提示词")
                                    }
                                }
                            }
                        }
                        Button(
                            onClick = {
                                val parts = ArrayList<String>()
                                for (i in 0 until n) {
                                    val o = groups?.optJSONObject(i) ?: continue
                                    val t = o.optString("text")
                                    if (t.isNotBlank()) parts.add(t)
                                }
                                if (negative.isNotBlank()) parts.add(negative)
                                copyText(parts.joinToString(System.lineSeparator()), "全部标签")
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            shape = RoundedCornerShape(22.dp)
                        ) { Text("复制全部") }
                    }
                }
            }
        }
    }
}

@Composable
private fun TagCard(
    label: String,
    text: String,
    negative: Boolean,
    onCopy: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (negative) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onCopy, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = "复制",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            SelectionContainer {
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (negative) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        }
    }
}

private fun detectImageFormat(bytes: ByteArray): Pair<String, String> {
    if (bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) {
        return ".jpg" to "image/jpeg"
    }
    if (bytes.size >= 12 &&
        bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
        bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
        bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
    ) {
        return ".webp" to "image/webp"
    }
    return ".png" to "image/png"
}

/** 保存到系统相册（API 29+ 用 MediaStore；更低版本落应用目录） */
/** 保存原始字节（不重新编码，保证与原图一致） */
fun saveImageBytes(ctx: Context, bytes: ByteArray, name: String): String {
    return try {
        val (ext, mime) = detectImageFormat(bytes)
        val stem = name.substringBeforeLast('.', name)
        val finalName = if (name.endsWith(ext, ignoreCase = true)) name else "$stem$ext"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, finalName)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/${BuildConfig.APP_NAME}")
            }
            val uri = ctx.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            ) ?: return "保存失败：无法创建条目"
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            "已保存原图到 相册 / Pictures / ${BuildConfig.APP_NAME}"
        } else {
            val dir = java.io.File(ctx.getExternalFilesDir(null), "saved")
            dir.mkdirs()
            val f = java.io.File(dir, finalName)
            f.outputStream().use { it.write(bytes) }
            "已保存原图到 ${f.absolutePath}"
        }
    } catch (e: Exception) {
        "保存失败：${e.message}"
    }
}

fun saveImage(ctx: Context, bmp: Bitmap, name: String): String {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/${BuildConfig.APP_NAME}")
            }
            val uri = ctx.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            ) ?: return "保存失败：无法创建条目"
            ctx.contentResolver.openOutputStream(uri)?.use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            "已保存到 相册 / Pictures / ${BuildConfig.APP_NAME}"
        } else {
            val dir = java.io.File(ctx.getExternalFilesDir(null), "saved")
            dir.mkdirs()
            val f = java.io.File(dir, name)
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            "已保存到 ${f.absolutePath}"
        }
    } catch (e: Exception) {
        "保存失败：${e.message}"
    }
}

/** 出图条目 */
data class OutputItem(
    val path: String,
    val w: Int,
    val h: Int,
    val video: Boolean,
    val nsfw: Boolean = false,
    val mtime: Long = 0L
) {
    companion object {
        fun list(obj: JSONObject?): List<OutputItem> {
            val arr = obj?.optJSONArray("items") ?: return emptyList()
            val out = ArrayList<OutputItem>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    OutputItem(
                        path = o.optString("path"),
                        w = o.optInt("w", 0),
                        h = o.optInt("h", 0),
                        video = o.optBoolean("video", false),
                        nsfw = o.optBoolean("nsfw", false),
                        mtime = o.optLong("mtime", 0L)
                    )
                )
            }
            return out
        }
    }
}

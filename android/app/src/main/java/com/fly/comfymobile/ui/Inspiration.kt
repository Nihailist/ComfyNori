package com.fly.comfymobile.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Explicit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fly.comfymobile.net.Api
import com.fly.comfymobile.net.Images
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder

/**
 * 灵感画廊：
 * - 屏幕级状态可提升至 MainActivity（切页不丢结果、不丢滚动位置、不重复走慢网）
 * - 支持中文/英文/逗号/连写词智能搜索 + Danbooru 实时补全 + 已解析标签胶囊
 * - 单次 400px 缩略图加载（对齐网关预热缓存），支持 shimmer 占位与单格失败重试
 * - 点开详情/大图时 0ms 复用缓存图占位，后台平滑升级高清图
 */

/** 服务端返回的单个字段（key 与参数表单一致，label 只用于显示） */
internal data class InspireField(
    val key: String,
    val label: String,
    val value: String
)

/** 服务端返回的一条灵感图 */
internal data class InspireItem(
    val id: Long,
    val thumb: String,
    val big: String,
    val full: String,
    val score: Int,
    val fav: Int,
    val rating: String,
    val fields: List<InspireField>,
    val allTags: List<String> = emptyList(),
    val width: Int = 0,
    val height: Int = 0
)

private data class SuggestItem(
    val tag: String,
    val label: String,
    val kind: String,
    val count: Int = 0
)

/** 提升到主壳层的画廊状态：切去参数/结果页再切回来时秒回原位 */
@Stable
class InspireStore(initialOrder: String = "new", initialRating: String = "all") {
    var query by mutableStateOf("")
    var submitted by mutableStateOf("")
    var effectiveTags by mutableStateOf<List<String>>(emptyList())
    var notice by mutableStateOf("")
    var reloadKey by mutableStateOf(0)
    var loadedOnce by mutableStateOf(false)
    var lastFetchKey by mutableStateOf("")

    internal var items by mutableStateOf<List<InspireItem>>(emptyList())
    var page by mutableStateOf(0)
    var hasMore by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var loadingMore by mutableStateOf(false)
    var error by mutableStateOf("")
    var disabled by mutableStateOf(false)
    var source by mutableStateOf("")

    var order by mutableStateOf(initialOrder)
    var rating by mutableStateOf(initialRating)
    var beforeCursor by mutableStateOf(0L)

    var favIds by mutableStateOf<Set<Long>>(emptySet())
    var onlyFav by mutableStateOf(false)
    internal var favItems by mutableStateOf<List<InspireItem>>(emptyList())
    var favLoaded by mutableStateOf(false)

    val imgCache = mutableStateMapOf<Long, Bitmap2>()
    val gridState = LazyStaggeredGridState()
}

/** 7 个字段的 key → 显示名（顺序即展示顺序） */
private val INSPIRE_FIELD_META: List<Pair<String, String>> = listOf(
    "quality_prompt" to "质量词",
    "artist_tags" to "画师",
    "character_tags" to "角色",
    "clothing_tags" to "服装",
    "pose_tags" to "动作",
    "background_tags" to "背景",
    "extra_prompt" to "补充"
)

/** 一键探索主题词（直接支持中文转 Danbooru 标签） */
private val QUICK_TOPICS: List<Pair<String, String>> = listOf(
    "少女" to "1girl solo",
    "和服" to "kimono",
    "校服" to "school_uniform",
    "白发" to "white_hair",
    "双马尾" to "twintails",
    "夜景" to "night city",
    "赛博朋克" to "cyberpunk",
    "风景" to "scenery"
)

private fun toBooruToken(raw: String): String =
    raw.trim().removePrefix("@").replace(Regex("\\s+"), "_")

private fun inspireThumbPath(url: String, width: Int = 400, big: Boolean = false): String {
    val enc = URLEncoder.encode(url, "UTF-8").replace("+", "%20")
    val extra = if (big) "&big=1" else ""
    return "/api/v1/inspire/thumb?u=$enc&w=$width$extra"
}

private fun normalizeTagString(raw: String): String {
    if (raw.isBlank()) return ""
    return raw.split(',', '，', '、')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .joinToString(", ")
}

private fun formatCount(n: Int): String = when {
    n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000f)
    n >= 1_000 -> String.format("%.1fk", n / 1_000f)
    n > 0 -> n.toString()
    else -> ""
}

private fun parseInspireItem(o: JSONObject): InspireItem {
    val f = o.optJSONObject("fields")
    val fields = INSPIRE_FIELD_META.map { meta ->
        InspireField(
            key = meta.first,
            label = meta.second,
            value = normalizeTagString(f?.optString(meta.first).orEmpty())
        )
    }
    return InspireItem(
        id = o.optLong("id", 0L),
        thumb = o.optString("thumb").orEmpty().trim(),
        big = o.optString("big").orEmpty().trim(),
        full = o.optString("full").orEmpty().trim(),
        score = o.optInt("score", 0),
        fav = o.optInt("fav", 0),
        rating = o.optString("rating").orEmpty().trim(),
        fields = fields,
        allTags = (0 until (o.optJSONArray("all_tags")?.length() ?: 0)).map {
            o.optJSONArray("all_tags")?.optString(it).orEmpty()
        }.filter { it.isNotBlank() },
        width = o.optInt("w", 0),
        height = o.optInt("h", 0)
    )
}

@OptIn(
    ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)
@Composable
fun InspirationScreen(
    base: String,
    token: String,
    insecure: Boolean,
    onApplyFields: (Map<String, String>, Boolean) -> Unit,
    onOpenImage: (String) -> Unit,
    revealNsfw: Boolean = false,
    initialOrder: String = "new",
    initialRating: String = "all",
    tagSources: List<Pair<String, String>> = emptyList(),
    history: List<String> = emptyList(),
    onHistoryChange: (List<String>) -> Unit = {},
    onOrderChange: (String) -> Unit = {},
    onRatingChange: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    store: InspireStore? = null,
    modifier: Modifier = Modifier
) {
    val st = store ?: remember { InspireStore(initialOrder, initialRating) }
    var selected by remember { mutableStateOf<InspireItem?>(null) }
    var pressItem by remember { mutableStateOf<InspireItem?>(null) }
    var savingMsg by remember { mutableStateOf("") }
    var viewerOpen by remember { mutableStateOf(false) }
    var viewerIndex by remember { mutableStateOf(0) }
    var showSources by remember { mutableStateOf(false) }
    var pickedSources by remember { mutableStateOf<Set<String>>(emptySet()) }
    var suggestions by remember { mutableStateOf<List<SuggestItem>>(emptyList()) }
    var suppressSuggest by remember { mutableStateOf(false) }

    val ctx = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    fun replaceLastToken(cur: String, replacement: String): String {
        val trimmed = cur.trimEnd()
        val idx = trimmed.lastIndexOfAny(charArrayOf(' ', ',', '，', '、'))
        return if (idx >= 0) trimmed.substring(0, idx + 1) + replacement else replacement
    }

    fun submit(keyword: String, forceReload: Boolean = false) {
        suppressSuggest = true
        suggestions = emptyList()
        focusManager.clearFocus()
        keyboard?.hide()
        val clean = keyword.trim()
        st.onlyFav = false
        st.query = clean
        st.submitted = clean
        if (clean.isBlank()) {
            st.effectiveTags = emptyList()
            st.notice = ""
        }
        st.reloadKey++
        if (forceReload) st.lastFetchKey = ""
        if (clean.isNotBlank()) {
            val next = (listOf(clean) + history.filter { it != clean }).take(10)
            onHistoryChange(next)
        }
        scope.launch { st.gridState.scrollToItem(0) }
    }

    // 搜索自动补全（防抖 220ms）
    LaunchedEffect(st.query, st.onlyFav) {
        if (st.onlyFav) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        if (suppressSuggest) {
            suppressSuggest = false
            suggestions = emptyList()
            return@LaunchedEffect
        }
        if (st.query.isBlank() || st.query.endsWith(" ") || st.query.endsWith(",") || st.query.endsWith("，")) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(220)
        val enc = URLEncoder.encode(st.query.trim(), "UTF-8").replace("+", "%20")
        val r = withContext(Dispatchers.IO) {
            Api.get(base, "/api/v1/inspire/suggest?q=$enc", token, 8000, insecure)
        }
        val arr = r.json()?.optJSONArray("items")
        if (arr == null) {
            suggestions = emptyList()
        } else {
            val list = ArrayList<SuggestItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val t = o.optString("tag").trim()
                if (t.isNotEmpty()) {
                    list.add(
                        SuggestItem(
                            tag = t,
                            label = o.optString("label").trim(),
                            kind = o.optString("kind").trim(),
                            count = o.optInt("count", 0)
                        )
                    )
                }
            }
            suggestions = list.take(7)
        }
    }

    /** 拉一页；reset=true 表示从头开始 */
    suspend fun fetchPage(p: Int, reset: Boolean) {
        val kw = st.submitted.trim()
        val enc = URLEncoder.encode(kw, "UTF-8").replace("+", "%20")
        val cursor = if (st.order == "new" && st.beforeCursor > 0 && !reset) "&before=${st.beforeCursor}" else ""
        val pageParam = if (cursor.isNotEmpty()) 1 else p
        val extra = "&order=${st.order}&rating=${st.rating}$cursor"
        val r = withContext(Dispatchers.IO) {
            Api.get(base, "/api/v1/inspire?q=$enc&page=$pageParam$extra", token, 35000, insecure)
        }
        val j = r.json()
        if (!r.ok || j == null) {
            st.error = j?.optString("msg")?.trim()?.takeIf { it.isNotBlank() }
                ?: when (r.code) {
                    -1 -> r.body.ifBlank { "网络连接失败，请检查网关地址" }
                    404 -> "画廊接口未启用（HTTP 404）"
                    else -> "加载失败（HTTP ${r.code}）"
                }
            if (reset) st.hasMore = false
            return
        }
        if (!j.optBoolean("ok", false)) {
            st.error = j.optString("msg").ifBlank { j.optString("error") }
                .trim().ifBlank { "服务端返回错误" }
            if (reset) st.hasMore = false
            return
        }

        st.source = j.optString("source")
        if (j.optBoolean("disabled", false)) {
            st.disabled = true
            st.items = emptyList()
            st.hasMore = false
            st.error = ""
            st.notice = ""
            st.loadedOnce = true
            return
        }
        st.disabled = false

        val got = ArrayList<InspireItem>()
        val arr = j.optJSONArray("items")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i)
                if (o != null) got.add(parseInspireItem(o))
            }
        }

        if (reset) {
            st.items = got
            val tagsArr = j.optJSONArray("tags")
            val resolved = if (tagsArr != null) {
                (0 until tagsArr.length()).mapNotNull {
                    tagsArr.optString(it).trim().takeIf { s -> s.isNotEmpty() }
                }
            } else {
                j.optString("query").trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            }
            st.effectiveTags = resolved
            st.notice = j.optString("notice").trim()
        } else {
            val seen = st.items.map { it.thumb }.toHashSet()
            st.items = st.items + got.filter { it.thumb !in seen }
        }
        st.page = j.optInt("page", p)
        val nb = j.optLong("next_before", 0L)
        if (nb > 0) st.beforeCursor = nb
        st.hasMore = j.optBoolean("has_more", false)
        st.error = ""
        st.loadedOnce = true
    }

    suspend fun loadFavs() {
        val r = withContext(Dispatchers.IO) {
            Api.get(base, "/api/v1/inspire/favs", token, 15000, insecure)
        }
        val j = r.json() ?: return
        val arr = j.optJSONArray("items") ?: return
        val list = ArrayList<InspireItem>()
        val ids = HashSet<Long>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(parseInspireItem(o))
            ids.add(o.optLong("id"))
        }
        st.favItems = list
        st.favIds = ids
        st.favLoaded = true
    }

    LaunchedEffect(Unit) {
        if (!st.favLoaded) loadFavs()
    }

    suspend fun saveOriginal(item: InspireItem): String {
        savingMsg = "保存原图中…"
        val src = item.full.ifBlank { item.big.ifBlank { item.thumb } }
        val enc = URLEncoder.encode(src, "UTF-8").replace("+", "%20")
        val bytes = withContext(Dispatchers.IO) {
            Api.raw(base, "/api/v1/inspire/thumb?u=$enc&raw=1", token, 120000, insecure)
        }
        val result = if (bytes == null) "保存失败：下载不到原图"
        else saveImageBytes(ctx, bytes, "inspire_${item.id}.png")
        savingMsg = result
        return result
    }

    suspend fun toggleFav(item: InspireItem, add: Boolean) {
        val body = if (add) JSONObject().put("item", toJson(item))
        else JSONObject().put("id", item.id).put("remove", true)
        val r = withContext(Dispatchers.IO) {
            Api.post(base, "/api/v1/inspire/fav", token, body.toString(), 15000, insecure)
        }
        val ok = r.ok && (r.json()?.optBoolean("ok", false) == true)
        if (!ok) {
            savingMsg = "收藏操作失败，请重试"
            return
        }
        st.favIds = if (add) st.favIds + item.id else st.favIds - item.id
        st.favItems = if (add) {
            listOf(item) + st.favItems.filter { it.id != item.id }
        } else {
            st.favItems.filter { it.id != item.id }
        }
    }

    // 只有查询条件/排序/分级/手动刷新键真正变化时才拉取，切 Tab 回来零重拉
    val fetchKey = "${st.submitted}|${st.order}|${st.rating}|${st.reloadKey}"
    LaunchedEffect(fetchKey) {
        if (st.loadedOnce && fetchKey == st.lastFetchKey) return@LaunchedEffect
        st.lastFetchKey = fetchKey
        st.beforeCursor = 0L
        st.loadingMore = false
        st.loading = true
        st.error = ""
        try {
            fetchPage(1, true)
        } finally {
            st.loading = false
        }
    }

    // 收藏模式下支持本地实时筛选
    val displayedItems by remember(st.onlyFav, st.favItems, st.items, st.query) {
        derivedStateOf {
            if (!st.onlyFav) {
                st.items
            } else {
                val q = st.query.trim()
                if (q.isBlank()) st.favItems
                else st.favItems.filter { it ->
                    it.allTags.any { t -> t.contains(q, ignoreCase = true) } ||
                        it.fields.any { f -> f.value.contains(q, ignoreCase = true) }
                }
            }
        }
    }

    val lastVisible by remember(st.gridState) {
        derivedStateOf {
            st.gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        }
    }
    val showScrollTop by remember(st.gridState) {
        derivedStateOf { st.gridState.firstVisibleItemIndex >= 6 }
    }

    // 滚到底自动翻页
    LaunchedEffect(lastVisible, st.items.size, st.hasMore, st.onlyFav) {
        if (st.onlyFav || st.items.isEmpty() || !st.hasMore || st.loading || st.loadingMore) {
            return@LaunchedEffect
        }
        val total = st.gridState.layoutInfo.totalItemsCount
        if (total > 0 && lastVisible >= total - 4) {
            st.loadingMore = true
            try {
                fetchPage(st.page + 1, false)
            } finally {
                st.loadingMore = false
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // ---------------- 1. 极简圆角搜索胶囊 ----------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = Palette.cardBorder(alpha = 0.75f),
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 13.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (st.query.isEmpty()) {
                            Text(
                                if (st.onlyFav) "在收藏中筛选标签…" else "搜中文或英文标签，如 黑丝 校服…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = st.query,
                            onValueChange = { st.query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submit(st.query) }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (st.query.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                suppressSuggest = true
                                suggestions = emptyList()
                                st.query = ""
                                if (!st.onlyFav && st.submitted.isNotBlank()) {
                                    submit("")
                                }
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "清空",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    if (st.query.trim() != st.submitted || st.onlyFav && st.query.isNotBlank()) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable { submit(st.query) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Search,
                                    contentDescription = "搜索",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
            if (tagSources.isNotEmpty()) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = Palette.cardBorder(alpha = 0.7f),
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable {
                            pickedSources = tagSources
                                .filter { (label, _) ->
                                    label.contains("角色") || label.contains("服装") ||
                                        label.contains("动作") || label.contains("背景")
                                }
                                .map { it.first }
                                .toSet()
                            showSources = true
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = "用当前参数标签搜索",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        // ---------------- 2. 智能搜索联想 ----------------
        AnimatedVisibility(visible = suggestions.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = Palette.cardBorder(alpha = 0.7f),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    suggestions.forEach { sug ->
                        val (kindLabel, kindTint) = when (sug.kind) {
                            "character" -> "角色" to Palette.foam()
                            "artist" -> "画师" to MaterialTheme.colorScheme.primary
                            "copyright" -> "作品" to Palette.gold()
                            "clothing" -> "服装" to MaterialTheme.colorScheme.secondary
                            "pose" -> "动作" to MaterialTheme.colorScheme.tertiary
                            "background" -> "背景" to Palette.foam()
                            "zh" -> "中文" to MaterialTheme.colorScheme.primary
                            else -> "标签" to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    submit(replaceLastToken(st.query, sug.tag))
                                }
                                .padding(start = 12.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = kindTint.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    kindLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = kindTint,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    sug.tag,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (sug.label.isNotBlank() &&
                                    !sug.label.equals(sug.tag, ignoreCase = true) &&
                                    !sug.label.equals(sug.tag.replace("_", " "), ignoreCase = true)
                                ) {
                                    Text(
                                        sug.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            val cntStr = formatCount(sug.count)
                            if (cntStr.isNotBlank()) {
                                Text(
                                    cntStr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    suppressSuggest = true
                                    suggestions = emptyList()
                                    st.query = replaceLastToken(st.query, sug.tag) + " "
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = "追加标签",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---------------- 3. 排序与筛选栏 ----------------
        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!st.onlyFav) {
                item {
                    SortChip("最新", st.order == "new") {
                        st.order = "new"
                        onOrderChange("new")
                    }
                }
                item {
                    SortChip("热门", st.order == "hot") {
                        st.order = "hot"
                        onOrderChange("hot")
                    }
                }
                item {
                    SortChip(
                        text = if (st.order == "random") "换一批" else "随机",
                        active = st.order == "random",
                        icon = Icons.Rounded.Shuffle
                    ) {
                        if (st.order == "random") {
                            st.reloadKey++
                        } else {
                            st.order = "random"
                            onOrderChange("random")
                        }
                    }
                }
            }
            item {
                SortChip(
                    text = if (st.favIds.isNotEmpty()) "收藏 ${st.favIds.size}" else "收藏",
                    active = st.onlyFav,
                    icon = if (st.onlyFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder
                ) { st.onlyFav = !st.onlyFav }
            }
            if (!st.onlyFav) {
                item {
                    val safeOnly = st.rating != "all"
                    SortChip(
                        text = if (safeOnly) "仅全年龄" else "含 NSFW",
                        active = !safeOnly,
                        icon = if (safeOnly) Icons.Rounded.Shield else Icons.Rounded.Explicit
                    ) {
                        val next = if (safeOnly) "all" else "general"
                        st.rating = next
                        onRatingChange(next)
                    }
                }
            }
        }

        // ---------------- 4. 已解析标签胶囊 / 热门发现 / 历史 ----------------
        if (!st.onlyFav && st.submitted.isNotBlank() && st.effectiveTags.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    Text(
                        "检索",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 2.dp)
                    )
                }
                items(st.effectiveTags) { tg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = Palette.selectedBorder(alpha = 0.35f, width = 1.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val next = st.effectiveTags.filter { it != tg }.joinToString(" ")
                                submit(next)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 9.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                tg,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "移除 $tg",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }
        } else if (!st.onlyFav && st.query.isBlank() && st.submitted.isBlank()) {
            // 空搜索态：展示历史或精选一键发现主题
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (history.isNotEmpty()) {
                    item {
                        Text(
                            "最近",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 2.dp)
                        )
                    }
                    items(history.size) { i ->
                        val h = history[i]
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = Palette.cardBorder(alpha = 0.45f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = { submit(h) },
                                    onLongClick = {
                                        onHistoryChange(history.filterIndexed { idx, _ -> idx != i })
                                    }
                                )
                        ) {
                            Text(
                                h,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                } else {
                    item {
                        Text(
                            "探索",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 2.dp)
                        )
                    }
                    items(QUICK_TOPICS) { (label, kw) ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = Palette.cardBorder(alpha = 0.5f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { submit(kw) }
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        // Danbooru 限额自动精简提示条
        if (st.notice.isNotBlank() && !st.onlyFav) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 3.dp)
            ) {
                Row(
                    modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        st.notice,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable { st.notice = "" }
                            .padding(3.dp)
                    )
                }
            }
        }

        // 保存原图反馈条
        if (savingMsg.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = Palette.cardBorder(alpha = 0.45f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 3.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        savingMsg,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (savingMsg.startsWith("已保存")) Palette.foam()
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable { savingMsg = "" }
                            .padding(4.dp)
                    )
                }
            }
        }

        // 追加页失败提示（不顶掉现有列表）
        if (st.error.isNotBlank() && displayedItems.isNotEmpty() && !st.onlyFav) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    st.error,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { st.reloadKey++ }) { Text("重试") }
            }
        }

        // ---------------- 5. 瀑布流主体（支持下拉刷新与回顶） ----------------
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            PullToRefreshBox(
                isRefreshing = st.loading && displayedItems.isNotEmpty(),
                onRefresh = {
                    if (st.onlyFav) {
                        scope.launch { loadFavs() }
                    } else {
                        st.reloadKey++
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                when {
                    displayedItems.isNotEmpty() -> {
                        LazyVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Fixed(2),
                            state = st.gridState,
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalItemSpacing = 8.dp,
                            contentPadding = PaddingValues(
                                start = 12.dp, end = 12.dp, top = 6.dp, bottom = 28.dp
                            )
                        ) {
                            itemsIndexed(
                                displayedItems,
                                key = { _, cell -> "${cell.id}|${cell.thumb}" }
                            ) { _, cell ->
                                InspireCell(
                                    base = base,
                                    token = token,
                                    insecure = insecure,
                                    item = cell,
                                    blur = cell.rating != "g" && !revealNsfw,
                                    cached = st.imgCache[cell.id],
                                    onLoaded = { st.imgCache[cell.id] = it },
                                    faved = st.favIds.contains(cell.id),
                                    onFav = { add -> scope.launch { toggleFav(cell, add) } },
                                    onLongPress = { pressItem = cell },
                                    onClick = { selected = cell }
                                )
                            }
                        }
                    }

                    st.onlyFav -> EmptyState(
                        title = if (st.query.isNotBlank()) "收藏里没有匹配的图片" else "还没有收藏",
                        subtitle = if (st.query.isNotBlank()) "换个关键词或清空筛选试试"
                        else "在图片右下角点心形收藏，这里会连同全部提示词一起保存",
                        icon = Icons.Rounded.FavoriteBorder,
                        actionLabel = if (st.query.isNotBlank()) "清空筛选" else "返回画廊",
                        onAction = {
                            if (st.query.isNotBlank()) st.query = "" else st.onlyFav = false
                        }
                    )

                    st.loading -> InspireSkeleton()

                    st.disabled -> EmptyState(
                        title = "灵感画廊尚未开启",
                        subtitle = "默认不发起外网请求。\n可在「设置 → 灵感画廊」中选择 Safebooru（全年龄免账号）或 Danbooru（支持账号与本机代理）。",
                        icon = Icons.Rounded.TravelExplore,
                        actionLabel = "前往设置选择图源",
                        onAction = onOpenSettings
                    )

                    st.error.isNotBlank() -> EmptyState(
                        title = "加载遇到问题",
                        subtitle = st.error,
                        icon = Icons.Rounded.ErrorOutline,
                        actionLabel = "重试",
                        onAction = { st.reloadKey++ }
                    )

                    else -> EmptyState(
                        title = "没有找到匹配的图片",
                        subtitle = if (st.effectiveTags.isNotEmpty())
                            "当前检索标签：${st.effectiveTags.joinToString(" · ")}\n试试减少标签数量或换个常用词"
                        else "试试常见词：少女 / 和服 / 1girl solo / scenery",
                        icon = Icons.Rounded.SearchOff,
                        actionLabel = if (st.submitted.isNotBlank()) "回到最新推荐" else "重新加载",
                        onAction = {
                            if (st.submitted.isNotBlank()) submit("") else st.reloadKey++
                        }
                    )
                }
            }

            // 向下滑多屏后浮现一键回顶按钮
            androidx.compose.animation.AnimatedVisibility(
                visible = showScrollTop && displayedItems.isNotEmpty(),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = Palette.cardBorder(alpha = 0.7f),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable {
                            scope.launch { st.gridState.animateScrollToItem(0) }
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.ArrowUpward,
                            contentDescription = "回到顶部",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }

        // ---------------- 翻页指示 ----------------
        if (st.loadingMore) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 1.5.dp
                    )
                    Text(
                        "加载更多…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }

    // ---------------- 长按菜单 ----------------
    val pressed = pressItem
    if (pressed != null) {
        InspireActionSheet(
            item = pressed,
            faved = st.favIds.contains(pressed.id),
            onFav = {
                scope.launch { toggleFav(pressed, !st.favIds.contains(pressed.id)) }
            },
            onSave = { scope.launch { saveOriginal(pressed) } },
            onApply = { selected = pressed },
            onOpen = {
                viewerIndex = displayedItems.indexOfFirst { it.id == pressed.id }.coerceAtLeast(0)
                viewerOpen = true
            },
            onDismiss = { pressItem = null }
        )
    }

    // ---------------- 用当前参数标签搜索 ----------------
    if (showSources) {
        ModalBottomSheet(
            onDismissRequest = { showSources = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text("用当前参数里的标签搜索", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Danbooru 普通账号建议选 1–2 个核心标签，命中率更高",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                )
                tagSources.forEach { (label, value) ->
                    val on = pickedSources.contains(label)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                pickedSources = if (on) pickedSources - label
                                else pickedSources + label
                            }
                            .padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = on,
                            onCheckedChange = {
                                pickedSources = if (on) pickedSources - label
                                else pickedSources + label
                            }
                        )
                        Column(Modifier.weight(1f).padding(start = 6.dp)) {
                            Text(label, style = MaterialTheme.typography.labelMedium)
                            Text(
                                if (value.isBlank()) "（空）" else value,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            val parts = ArrayList<String>()
                            tagSources.forEach { (label, value) ->
                                if (!pickedSources.contains(label)) return@forEach
                                val toks = value.split(',', '，')
                                    .map { toBooruToken(it) }
                                    .filter { it.isNotBlank() }
                                parts.addAll(toks.take(1))
                            }
                            val q = parts.distinct().take(2).joinToString(" ")
                            showSources = false
                            if (q.isNotBlank()) submit(q)
                        },
                        enabled = pickedSources.isNotEmpty(),
                        shape = RoundedCornerShape(16.dp)
                    ) { Text("开始搜索") }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    // ---------------- 全屏看图 ----------------
    if (viewerOpen) {
        InspireViewer(
            base = base,
            token = token,
            insecure = insecure,
            items = displayedItems,
            startIndex = viewerIndex,
            favIds = st.favIds,
            thumbCache = st.imgCache,
            hasMore = !st.onlyFav && st.hasMore,
            loadingMore = st.loadingMore,
            onLoadMore = {
                if (!st.onlyFav && st.hasMore && !st.loading && !st.loadingMore) {
                    scope.launch {
                        st.loadingMore = true
                        try {
                            fetchPage(st.page + 1, false)
                        } finally {
                            st.loadingMore = false
                        }
                    }
                }
            },
            onSearchTag = { tag ->
                viewerOpen = false
                submit(toBooruToken(tag))
            },
            onOpenDetail = { it ->
                viewerOpen = false
                selected = it
            },
            onToggleFav = { it, add -> scope.launch { toggleFav(it, add) } },
            onSave = { it -> saveOriginal(it) },
            onApply = { it, append ->
                viewerOpen = false
                onApplyFields(it.fields.associate { f -> f.key to f.value }, append)
            },
            onClose = { viewerOpen = false }
        )
    }

    // ---------------- 详情弹层 ----------------
    val opened = selected
    if (opened != null) {
        InspireSheet(
            base = base,
            token = token,
            insecure = insecure,
            item = opened,
            preview = st.imgCache[opened.id],
            faved = st.favIds.contains(opened.id),
            onToggleFav = { add -> scope.launch { toggleFav(opened, add) } },
            onSave = { scope.launch { saveOriginal(opened) } },
            onApply = onApplyFields,
            onOpenImage = {
                viewerIndex = displayedItems.indexOfFirst { it.id == opened.id }.coerceAtLeast(0)
                selected = null
                viewerOpen = true
            },
            onSimilar = { q ->
                selected = null
                submit(q)
            },
            revealNsfw = revealNsfw,
            onDismiss = { selected = null }
        )
    }
}

/** 瀑布流单格：满幅圆角图 + 底部渐变数据条 + 悬浮收藏 + 加载骨架/失败点按重试 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun InspireCell(
    base: String,
    token: String,
    insecure: Boolean,
    item: InspireItem,
    blur: Boolean = false,
    cached: Bitmap2? = null,
    onLoaded: (Bitmap2) -> Unit = {},
    faved: Boolean = false,
    onFav: (Boolean) -> Unit = {},
    onLongPress: () -> Unit = {},
    onClick: () -> Unit
) {
    val src = item.big.ifBlank { item.thumb }
    val path = remember(src) { inspireThumbPath(src, 400) }
    var bmp by remember(path) { mutableStateOf(cached) }
    var failed by remember(path) { mutableStateOf(false) }
    var retryTick by remember(path) { mutableStateOf(0) }

    LaunchedEffect(cached) { if (cached != null) bmp = cached }

    LaunchedEffect(path, retryTick) {
        if (bmp != null) return@LaunchedEffect
        failed = false
        val b = Images.loadApiCached(base, token, insecure, path, 400)
        if (b != null) {
            val wrapped = Bitmap2(b)
            bmp = wrapped
            onLoaded(wrapped)
        } else {
            // 若 sample_url 失败，自动兜底试一次 thumb（180px 预览）
            val fallbackSrc = item.thumb
            val b2 = if (fallbackSrc.isNotBlank() && fallbackSrc != src) {
                Images.loadApiCached(base, token, insecure, inspireThumbPath(fallbackSrc, 400), 400)
            } else null
            if (b2 != null) {
                val wrapped = Bitmap2(b2)
                bmp = wrapped
                onLoaded(wrapped)
            } else {
                failed = true
            }
        }
    }

    val ratio = if (item.width > 0 && item.height > 0) {
        (item.width.toFloat() / item.height.toFloat()).coerceIn(0.56f, 1.55f)
    } else 0.75f

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = { if (failed && bmp == null) retryTick++ else onClick() },
                onLongClick = onLongPress
            ),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = Palette.cardBorder(alpha = 0.6f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            if (bmp == null && !failed) {
                ShimmerBox(Modifier.fillMaxSize(), 0.dp)
            } else if (bmp == null && failed) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Rounded.Refresh,
                        contentDescription = "重试",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "点此重试",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                FadeInBitmap(
                    bmp = bmp,
                    contentDescription = item.thumb,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (blur) Modifier.blur(18.dp) else Modifier),
                    contentScale = ContentScale.Crop
                )
            }

            // 底部渐变信息条（分数 + 收藏数 + 快捷收藏）
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Palette.PineBase.copy(alpha = 0.78f))
                        )
                    )
                    .padding(start = 8.dp, end = 6.dp, top = 16.dp, bottom = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Rounded.ThumbUpOffAlt,
                                contentDescription = null,
                                tint = Palette.PineText.copy(alpha = 0.88f),
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                "${item.score}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Palette.PineText
                            )
                        }
                        if (item.fav > 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.FavoriteBorder,
                                    contentDescription = null,
                                    tint = Palette.PineText.copy(alpha = 0.8f),
                                    modifier = Modifier.size(11.dp)
                                )
                                Text(
                                    "${item.fav}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Palette.PineText.copy(alpha = 0.9f)
                                )
                            }
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = Palette.PineBase.copy(alpha = 0.58f),
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable { onFav(!faved) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (faved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = if (faved) "取消收藏" else "收藏",
                                tint = if (faved) Palette.PineLove else Palette.PineText,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            if (blur) {
                Surface(
                    color = Palette.PineBase.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            tint = Palette.PineText,
                            modifier = Modifier.size(11.dp)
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
}

/** 详情弹层：0ms 缩略图占位 → 900px 升级 + 精简字段勾选 + 可折叠编辑与全部标签 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun InspireSheet(
    base: String,
    token: String,
    insecure: Boolean,
    item: InspireItem,
    preview: Bitmap2? = null,
    faved: Boolean = false,
    onToggleFav: (Boolean) -> Unit = {},
    onSave: () -> Unit = {},
    onApply: (Map<String, String>, Boolean) -> Unit,
    onOpenImage: () -> Unit,
    onSimilar: (String) -> Unit = {},
    revealNsfw: Boolean = false,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val bigSrc = item.big.ifBlank { item.thumb }
    val bigPath = remember(bigSrc) { inspireThumbPath(bigSrc, 900, big = true) }
    var big by remember(bigPath) { mutableStateOf(preview) }

    var fields by remember(item.id, item.thumb) { mutableStateOf(item.fields) }
    // 默认只勾选非空字段，避免「已勾选 7/7」但其中一半是空的误导
    var picked by remember(item.id, item.thumb) {
        mutableStateOf(item.fields.filter { it.value.isNotBlank() }.map { it.key }.toSet())
    }
    var rawText by remember(item.id, item.thumb) {
        mutableStateOf(
            item.fields.filter { it.key != "quality_prompt" && it.value.isNotBlank() }
                .joinToString(", ") { it.value }
        )
    }
    var showRawEditor by remember(item.id) { mutableStateOf(false) }
    var showEmptyFields by remember(item.id) { mutableStateOf(false) }
    var classifying by remember { mutableStateOf(false) }
    var classifyMsg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(bigPath) {
        val b = Images.loadApiCached(base, token, insecure, bigPath, 900)
        if (b != null) big = Bitmap2(b)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 14.dp)
                .sheetScrollGuard()
        ) {
            val scroll = rememberScrollState()
            val collapsed by remember { derivedStateOf { scroll.value > 70 } }
            val imgH by animateDpAsState(
                targetValue = if (collapsed) 0.dp else 220.dp,
                animationSpec = tween(220),
                label = "imgH"
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scroll)
            ) {
                if (imgH > 2.dp) {
                    var reveal by remember(item.id) {
                        mutableStateOf(item.rating == "g" || revealNsfw)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(imgH)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable {
                                if (reveal) onOpenImage() else reveal = true
                            }
                    ) {
                        if (big == null) {
                            ShimmerBox(Modifier.fillMaxSize(), 0.dp)
                        } else {
                            FadeInBitmap(
                                bmp = big,
                                contentDescription = "灵感大图",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (reveal) Modifier else Modifier.blur(24.dp)),
                                contentScale = ContentScale.Fit
                            )
                        }
                        if (!reveal) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Palette.PineBase.copy(alpha = 0.72f),
                                modifier = Modifier.align(Alignment.Center)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.VisibilityOff,
                                        contentDescription = null,
                                        tint = Palette.PineText,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        "点击显示",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Palette.PineText
                                    )
                                }
                            }
                        }
                    }
                }

                // 信息与快捷动作行
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("灵感详情", style = MaterialTheme.typography.titleSmall)
                        Text(
                            buildString {
                                append("score ").append(item.score)
                                append(" · fav ").append(item.fav)
                                if (item.width > 0 && item.height > 0) {
                                    append(" · ${item.width}×${item.height}")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { onToggleFav(!faved) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            if (faved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (faved) "取消收藏" else "收藏",
                            tint = if (faved) Palette.PineLove else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = onSave,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Download,
                            contentDescription = "保存原图",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = Palette.cardBorder(alpha = 0.5f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenImage() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Fullscreen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                "大图",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        border = Palette.selectedBorder(alpha = 0.35f, width = 1.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val parts = ArrayList<String>()
                                item.fields.forEach { f ->
                                    if (f.key == "character_tags" || f.key == "artist_tags") {
                                        f.value.split(",").map { toBooruToken(it) }
                                            .filter { it.isNotBlank() }
                                            .take(1)
                                            .forEach { parts.add(it) }
                                    }
                                }
                                if (parts.isEmpty()) {
                                    item.allTags.take(2).forEach { parts.add(toBooruToken(it)) }
                                }
                                val q = parts.distinct().take(2).joinToString(" ")
                                if (q.isNotBlank()) onSimilar(q)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Rounded.TravelExplore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                "相似",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // 非空字段（优先展示）
                val nonEmptyFields = fields.filter { it.value.isNotBlank() }
                val emptyFields = fields.filter { it.value.isBlank() }

                nonEmptyFields.forEach { f ->
                    val on = picked.contains(f.key)
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                picked = if (on) picked - f.key else picked + f.key
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = if (on) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = if (on) Palette.selectedBorder(alpha = 0.45f, width = 1.dp)
                        else Palette.cardBorder(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 13.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    f.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    f.value,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                            Checkbox(
                                checked = on,
                                onCheckedChange = {
                                    picked = if (on) picked - f.key else picked + f.key
                                }
                            )
                        }
                    }
                }

                // 空字段折叠提示
                if (emptyFields.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showEmptyFields = !showEmptyFields }
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "未识别的空分组：${emptyFields.joinToString("、") { it.label }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            if (showEmptyFields) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    if (showEmptyFields) {
                        emptyFields.forEach { f ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        f.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "空",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                                }
                            }
                        }
                    }
                }

                // 折叠区：原始标签编辑 & AI 智能重分类
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = Palette.cardBorder(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    Column(Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showRawEditor = !showRawEditor },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "AI 智能重分类 / 编辑原始标签",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                if (showRawEditor) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (showRawEditor) {
                            OutlinedTextField(
                                value = rawText,
                                onValueChange = { rawText = it },
                                minLines = 2,
                                maxLines = 5,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    classifyMsg,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        classifying = true
                                        classifyMsg = ""
                                        scope.launch {
                                            val body = JSONObject()
                                                .put("text", rawText)
                                                .put("use_ai", true)
                                                .toString()
                                            val r = withContext(Dispatchers.IO) {
                                                Api.post(
                                                    base, "/api/v1/inspire/classify",
                                                    token, body, 60000, insecure
                                                )
                                            }
                                            classifying = false
                                            val j = r.json()
                                            if (j?.optBoolean("ok", false) == true) {
                                                val f = j.optJSONObject("fields")
                                                val oldQuality = fields
                                                    .firstOrNull { it.key == "quality_prompt" }
                                                    ?.value.orEmpty()
                                                val oldArtist = fields
                                                    .firstOrNull { it.key == "artist_tags" }
                                                    ?.value.orEmpty()
                                                val oldChar = fields
                                                    .firstOrNull { it.key == "character_tags" }
                                                    ?.value.orEmpty()
                                                val next = INSPIRE_FIELD_META.map { (k, label) ->
                                                    val v = f?.optString(k).orEmpty()
                                                    val resolved = when {
                                                        v.isNotBlank() -> v
                                                        k == "quality_prompt" -> oldQuality
                                                        k == "artist_tags" -> oldArtist
                                                        k == "character_tags" -> oldChar
                                                        else -> ""
                                                    }
                                                    InspireField(k, label, resolved)
                                                }
                                                fields = next
                                                picked = next.filter { it.value.isNotBlank() }
                                                    .map { it.key }.toSet()
                                                classifyMsg = "已重分类（" + j.optString("source") + "）"
                                            } else {
                                                classifyMsg = "分类失败：" + r.body.take(40)
                                            }
                                        }
                                    },
                                    enabled = !classifying,
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    if (classifying) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Text("重新分类", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }

                // 全部标签（点击单个标签直接下划线规范搜索）
                if (item.allTags.isNotEmpty()) {
                    var showAll by remember(item.id) { mutableStateOf(false) }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = Palette.cardBorder(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showAll = !showAll }
                    ) {
                        Column(Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "全部标签 (${item.allTags.size}) · 点击可搜",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    if (showAll) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (showAll) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(top = 8.dp)
                                ) {
                                    item.allTags.forEach { tg ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = Palette.cardBorder(alpha = 0.4f),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onSimilar(toBooruToken(tg)) }
                                        ) {
                                            Text(
                                                tg,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(
                                                    horizontal = 8.dp, vertical = 4.dp
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // 底部套用操作栏
            val nonEmptyKeys = fields.filter { it.value.isNotBlank() }.map { it.key }.toSet()
            val out = LinkedHashMap<String, String>()
            fields.forEach { f ->
                if (picked.contains(f.key) && f.value.isNotBlank()) out[f.key] = f.value
            }
            var appendMode by remember { mutableStateOf(false) }
            val allSelected = nonEmptyKeys.isNotEmpty() && nonEmptyKeys.all { it in picked }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    if (allSelected) "清空" else "全选",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            picked = if (allSelected) emptySet() else nonEmptyKeys
                        }
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (appendMode) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = if (appendMode) Palette.selectedBorder(alpha = 0.6f, width = 1.dp)
                    else Palette.cardBorder(alpha = 0.55f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { appendMode = !appendMode }
                ) {
                    Text(
                        if (appendMode) "追加" else "覆盖",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (appendMode) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
                Button(
                    onClick = { onApply(out, appendMode); onDismiss() },
                    enabled = out.isNotEmpty(),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.weight(1f).height(44.dp)
                ) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        (if (appendMode) "追加 " else "套用 ") + "${out.size} 项到参数",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

/** 首屏骨架：3 行 × 2 列 */
@Composable
private fun InspireSkeleton() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(3) { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ShimmerBox(Modifier.weight(1f).aspectRatio(if (row % 2 == 0) 0.72f else 0.85f), 14.dp)
                ShimmerBox(Modifier.weight(1f).aspectRatio(if (row % 2 == 0) 0.88f else 0.70f), 14.dp)
            }
        }
    }
}

/** 全屏看一张「接口路径」形式的图（画廊用） */
@Composable
fun ApiImageOverlay(
    base: String,
    token: String,
    insecure: Boolean,
    apiPath: String,
    onClose: () -> Unit
) {
    var bmp by remember(apiPath) { mutableStateOf<Bitmap2?>(null) }
    androidx.activity.compose.BackHandler { onClose() }
    LaunchedEffect(apiPath) {
        val b = Images.loadApiCached(base, token, insecure, apiPath, 1200)
        if (b != null) bmp = Bitmap2(b)
    }
    AnimatedVisibility(
        visible = true,
        enter = fadeIn(animationSpec = tween(180)),
        exit = fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Palette.PineBase.copy(alpha = 0.94f))
                .clickable { onClose() },
            contentAlignment = Alignment.Center
        ) {
            if (bmp == null) {
                CircularProgressIndicator(
                    modifier = Modifier.size(26.dp),
                    strokeWidth = 2.dp,
                    color = Palette.PineIris
                )
            } else {
                FadeInBitmap(
                    bmp = bmp,
                    contentDescription = "大图",
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                    contentScale = ContentScale.Fit
                )
            }
        }
    }
}

@Composable
private fun SortChip(
    text: String,
    active: Boolean,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        else MaterialTheme.colorScheme.surface,
        border = if (active) Palette.selectedBorder(alpha = 0.6f, width = 1.dp)
        else Palette.cardBorder(alpha = 0.55f),
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 收藏时把整条记录存到服务端（含已分类字段） */
private fun toJson(item: InspireItem): JSONObject {
    val f = JSONObject()
    item.fields.forEach { f.put(it.key, it.value) }
    val allArr = org.json.JSONArray()
    item.allTags.forEach { allArr.put(it) }
    return JSONObject()
        .put("id", item.id)
        .put("thumb", item.thumb)
        .put("big", item.big)
        .put("full", item.full)
        .put("rating", item.rating)
        .put("score", item.score)
        .put("fav", item.fav)
        .put("w", item.width)
        .put("h", item.height)
        .put("all_tags", allArr)
        .put("fields", f)
}

/** 长按图片弹出的操作菜单 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InspireActionSheet(
    item: InspireItem,
    faved: Boolean,
    onFav: () -> Unit,
    onSave: () -> Unit,
    onApply: () -> Unit,
    onOpen: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusBadge(text = "ID ${item.id}")
                StatusBadge(
                    text = "score ${item.score}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
            }
            ActionRow(
                text = if (faved) "取消收藏" else "收藏",
                icon = if (faved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                tint = if (faved) Palette.PineLove else MaterialTheme.colorScheme.onSurface
            ) { onFav(); onDismiss() }
            ActionRow(
                text = "保存原图",
                icon = Icons.Rounded.Download
            ) { onSave(); onDismiss() }
            ActionRow(
                text = "全屏看图",
                icon = Icons.Rounded.ZoomIn
            ) { onOpen(); onDismiss() }
            ActionRow(
                text = "查看详情与套用标签",
                icon = Icons.Rounded.Tune,
                tint = MaterialTheme.colorScheme.primary
            ) { onApply(); onDismiss() }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ActionRow(
    text: String,
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = tint
        )
    }
}

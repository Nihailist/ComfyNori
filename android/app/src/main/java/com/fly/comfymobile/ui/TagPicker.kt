package com.fly.comfymobile.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fly.comfymobile.net.Api
import com.fly.comfymobile.net.Images
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 字段 key → 标签库分类 */
fun tagKindOf(key: String): String? = when (key) {
    "quality_prompt" -> "quality"
    "artist_tags" -> "artist"
    "character_tags" -> "character"
    "clothing_tags" -> "clothing"
    "pose_tags" -> "pose"
    "background_tags" -> "background"
    else -> null
}

fun tagKindName(kind: String): String = when (kind) {
    "quality" -> "画质"
    "artist" -> "画师"
    "character" -> "角色"
    "clothing" -> "服装"
    "pose" -> "动作"
    "background" -> "背景"
    "raven" -> "渡鸦构图鉴"
    "qianteng" -> "千藤衣柜"
    "composition_style" -> "构图风格"
    "my_tags" -> "我的标签"
    else -> "标签"
}

private data class FacetOption(val value: String, val label: String, val count: Int = 0)
private data class FacetGroup(val id: String, val label: String, val options: List<FacetOption>)
private data class TagKindInfo(val id: String, val name: String, val count: Int = 0)

data class TagItem(
    val t: String,
    val d: String,
    val fav: Boolean = false,
    val extra: List<String> = emptyList()
)

private fun parseTags(text: String): LinkedHashSet<String> {
    val out = LinkedHashSet<String>()
    text.split(',', '，').forEach { piece ->
        val v = piece.trim()
        if (v.isNotEmpty()) out.add(v)
    }
    return out
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TagPickerSheet(
    kind: String,
    current: String,
    base: String,
    token: String,
    insecure: Boolean,
    onApply: (String) -> Unit,
    onDismiss: () -> Unit,
    onCharLongPress: (TagItem) -> Unit = {},
    allowKindSwitch: Boolean = false
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    var activeKind by remember(kind) { mutableStateOf(kind) }
    val picked = remember { parseTags(current) }
    var pickedCount by remember { mutableStateOf(picked.size) }
    var q by remember { mutableStateOf("") }
    var fav by remember { mutableStateOf(false) }
    // 结构化筛选组（与网关 comfyui-anima-tools 插件对齐：角色有热门作品/性别/发色/瞳色，服装/动作/背景/社区库有分类+特征）
    var facetGroups by remember { mutableStateOf<List<FacetGroup>>(emptyList()) }
    var activeGroupId by remember { mutableStateOf("") }
    var activeFilters by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // 可用标签库列表（从服务端 facets.kinds 读取，含社区库与我的标签）
    var availKinds by remember {
        mutableStateOf(
            listOf("character", "artist", "clothing", "pose", "background", "quality")
                .map { TagKindInfo(it, tagKindName(it)) }
        )
    }
    // 收藏分组（来自插件）+ 当前选中的分组 id
    var favGroups by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var gk by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<TagItem>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var expanding by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(0) }
    var hasMore by remember { mutableStateOf(true) }
    var fetchGen by remember { mutableStateOf(0) }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    fun flush() {
        pickedCount = picked.size
        onApply(picked.joinToString(", "))
    }

    fun isPicked(tag: String): Boolean {
        if (picked.contains(tag)) return true
        if (activeKind == "artist") {
            val norm = "@" + tag.removePrefix("@")
            if (picked.contains(norm) || picked.contains(tag.removePrefix("@"))) return true
        }
        return false
    }

    suspend fun fetch(reset: Boolean) {
        if (!reset && loading) return
        val myGen = if (reset) ++fetchGen else fetchGen
        loading = true
        val p = if (reset) 0 else page
        fun encVal(v: String) = java.net.URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        val sb = StringBuilder("/api/v1/tags?f=")
            .append(encVal(activeKind))
            .append("&q=").append(encVal(q))
            .append("&n=60&o=").append(p * 60)
            .append("&fav=").append(if (fav) 1 else 0)
        if (!fav) {
            activeFilters.forEach { (fk, fv) ->
                if (fv.isNotBlank()) {
                    sb.append('&').append(encVal(fk)).append('=').append(encVal(fv))
                    // 兼容老版本网关：series 同步传 cat
                    if (fk == "series" && !activeFilters.containsKey("cat")) {
                        sb.append("&cat=").append(encVal(fv))
                    }
                }
            }
        } else if (gk.isNotBlank()) {
            sb.append("&g=").append(encVal(gk))
        }
        val r = withContext(Dispatchers.IO) {
            Api.get(base, sb.toString(), token, 25000, insecure)
        }
        if (myGen != fetchGen) return
        val j = r.json()
        val arr = j?.optJSONArray("items")
        val got = if (arr == null) emptyList() else (0 until arr.length()).map {
            val o = arr.optJSONObject(it)
            val xa = o?.optJSONArray("x")
            TagItem(
                o?.optString("t").orEmpty(),
                o?.optString("d").orEmpty(),
                o?.optBoolean("fav", false) ?: false,
                if (xa == null) emptyList() else (0 until xa.length()).map { xa.optString(it) }
            )
        }
        total = j?.optInt("total", got.size) ?: total
        if (reset) {
            items = got
            page = 1
        } else {
            val seen = items.map { it.t }.toHashSet()
            items = items + got.filter { it.t !in seen }
            page = p + 1
        }
        hasMore = got.size >= 60 && (total <= 0 || items.size < total)
        loading = false
    }

    LaunchedEffect(activeKind) {
        facetGroups = emptyList()
        activeGroupId = ""
        activeFilters = emptyMap()
        favGroups = emptyList()
        gk = ""
        val encKind = java.net.URLEncoder.encode(activeKind, "UTF-8").replace("+", "%20")
        val r = withContext(Dispatchers.IO) {
            Api.get(base, "/api/v1/facets?f=$encKind", token, 20000, insecure)
        }
        val j = r.json()
        val parsedGroups = ArrayList<FacetGroup>()
        val grArr = j?.optJSONArray("groups")
        if (grArr != null && grArr.length() > 0) {
            for (gi in 0 until grArr.length()) {
                val go = grArr.optJSONObject(gi) ?: continue
                val gid = go.optString("id")
                val glabel = go.optString("label").ifBlank { gid }
                val optsArr = go.optJSONArray("options") ?: continue
                val opts = ArrayList<FacetOption>(optsArr.length())
                for (oi in 0 until optsArr.length()) {
                    val oo = optsArr.optJSONObject(oi) ?: continue
                    val ov = oo.optString("value")
                    if (ov.isBlank()) continue
                    val ol = oo.optString("label").ifBlank { ov.substringBefore(" (") }
                    opts.add(FacetOption(ov, ol, oo.optInt("count", 0)))
                }
                if (gid.isNotBlank() && opts.isNotEmpty()) {
                    parsedGroups.add(FacetGroup(gid, glabel, opts))
                }
            }
        }
        // 兼容老网关：若没返回 groups，则退回使用 cats
        if (parsedGroups.isEmpty()) {
            val arr = j?.optJSONArray("cats")
            if (arr != null && arr.length() > 0) {
                val opts = (0 until arr.length()).mapNotNull { idx ->
                    val c = arr.optString(idx)
                    if (c.isBlank()) null else FacetOption(c, c.substringBefore(" ("))
                }
                if (opts.isNotEmpty()) {
                    val gId = if (activeKind == "character") "series" else "cat"
                    val gLbl = if (activeKind == "character") "热门作品" else "分类"
                    parsedGroups.add(FacetGroup(gId, gLbl, opts))
                }
            }
        }
        facetGroups = parsedGroups
        activeGroupId = parsedGroups.firstOrNull()?.id.orEmpty()

        val kdArr = j?.optJSONArray("kinds")
        if (kdArr != null && kdArr.length() > 0) {
            val ks = (0 until kdArr.length()).mapNotNull { idx ->
                val ko = kdArr.optJSONObject(idx) ?: return@mapNotNull null
                val id = ko.optString("id")
                if (id.isBlank()) null
                else TagKindInfo(id, ko.optString("name").ifBlank { tagKindName(id) }, ko.optInt("count", 0))
            }
            if (ks.isNotEmpty()) availKinds = ks
        }

        // 收藏分组要原样列出来，否则收藏只能平铺，比插件里少一大截
        val fg = j?.optJSONArray("favGroups")
        if (fg != null) {
            favGroups = (0 until fg.length()).mapNotNull {
                val o = fg.optJSONObject(it) ?: return@mapNotNull null
                val id = o.optString("id")
                if (id.isBlank()) null else id to o.optString("name").ifBlank { id }
            }
        }
    }

    LaunchedEffect(activeKind, q, fav, activeFilters, gk) {
        delay(160)
        items = emptyList()
        page = 0
        hasMore = true
        fetch(true)
    }

    val lastIndex = if (activeKind == "artist") {
        gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
    } else {
        listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
    }
    LaunchedEffect(lastIndex, items.size) {
        if (items.isNotEmpty() && lastIndex >= items.size - 4 && hasMore) fetch(false)
    }

    fun toggle(tag: String) {
        // 画师 tag 必须是 @name：老网关的收藏夹里可能没带 @，这里兜一层
        val add = if (activeKind == "artist" && !tag.startsWith("@")) "@" + tag else tag
        if (picked.contains(add)) {
            picked.remove(add)
            flush()
            return
        }
        picked.add(add)
        if (activeKind == "character" && !tag.contains(",")) {
            val bundled = items.firstOrNull { it.t == tag }?.extra ?: emptyList()
            if (bundled.isNotEmpty()) {
                bundled.flatMap { it.split(",") }
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !picked.contains(it) }
                    .forEach { picked.add(it) }
                flush()
                return
            }
        }
        flush()
        if (activeKind == "character" && !tag.contains(",")) {
            scope.launch {
                expanding = tag
                val enc = java.net.URLEncoder.encode(tag, "UTF-8").replace("+", "%20")
                val r = withContext(Dispatchers.IO) {
                    Api.get(base, "/api/v1/tag-expand?t=$enc", token, 25000, insecure)
                }
                val arr = r.json()?.optJSONArray("tags")
                if (arr != null && arr.length() > 0) {
                    for (i in 0 until arr.length()) {
                        val v = arr.optString(i).trim()
                        if (v.isNotEmpty() && !picked.contains(v)) picked.add(v)
                    }
                    flush()
                }
                expanding = ""
            }
        }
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("${tagKindName(activeKind)}标签", style = MaterialTheme.typography.titleMedium)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusBadge(
                            text = "已选 $pickedCount 个",
                            color = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        )
                        Text(
                            "共 $total 条",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Button(onClick = onDismiss, shape = RoundedCornerShape(20.dp)) {
                    Text("完成")
                }
            }

            if (allowKindSwitch) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(availKinds, key = { it.id }) { k ->
                        val selected = activeKind == k.id
                        FilterChip(
                            selected = selected,
                            onClick = {
                                if (activeKind != k.id) {
                                    activeKind = k.id
                                    activeFilters = emptyMap()
                                    fav = false
                                    gk = ""
                                }
                            },
                            label = { Text(k.name, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                            )
                        )
                    }
                }
            }

            if (expanding.isNotBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp
                    )
                    Text(
                        "正在补「$expanding」的外观…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            OutlinedTextField(
                value = q,
                onValueChange = { q = it },
                placeholder = { Text("搜索（中英文都行）", style = MaterialTheme.typography.bodySmall) },
                leadingIcon = {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = if (q.isNotEmpty()) {
                    {
                        IconButton(onClick = { q = "" }) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "清除",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )

            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (activeKind != "my_tags" && activeKind != "quality") {
                    item {
                        FilterChip(
                            selected = fav,
                            onClick = {
                                fav = !fav
                                gk = ""
                            },
                            label = {
                                Text("我的收藏", style = MaterialTheme.typography.labelSmall)
                            },
                            leadingIcon = {
                                Icon(
                                    if (fav) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = null,
                                    tint = if (fav) Palette.gold() else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            )
                        )
                    }
                }
                if (!fav) {
                    items(facetGroups, key = { it.id }) { fg ->
                        val isGroupShown = activeGroupId == fg.id
                        val hasSelected = !activeFilters[fg.id].isNullOrBlank()
                        FilterChip(
                            selected = isGroupShown || hasSelected,
                            onClick = { activeGroupId = fg.id },
                            label = {
                                Text(
                                    if (hasSelected) "${fg.label} · 1" else fg.label,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = if (hasSelected)
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            )
                        )
                    }
                }
            }

            if (!fav && activeFilters.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(activeFilters.entries.toList(), key = { it.key }) { (fk, fv) ->
                        val grp = facetGroups.firstOrNull { it.id == fk }
                        val optLabel = grp?.options?.firstOrNull { it.value == fv }?.label
                            ?: fv.substringBefore(" (")
                        val prefix = grp?.label?.let { "$it: " } ?: ""
                        FilterChip(
                            selected = true,
                            onClick = { activeFilters = activeFilters - fk },
                            label = {
                                Text(
                                    (prefix + optLabel).take(18),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "清除筛选",
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                            )
                        )
                    }
                    if (activeFilters.size > 1) {
                        item {
                            FilterChip(
                                selected = false,
                                onClick = { activeFilters = emptyMap() },
                                label = { Text("清空筛选", style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            }

            if (fav && favGroups.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(favGroups, key = { it.first }) { g ->
                        val on = gk == g.first
                        FilterChip(
                            selected = on,
                            onClick = { gk = if (on) "" else g.first },
                            label = {
                                Text(g.second.take(12), style = MaterialTheme.typography.labelSmall)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            )
                        )
                    }
                }
            }

            val shownGroup = facetGroups.firstOrNull { it.id == activeGroupId } ?: facetGroups.firstOrNull()
            if (!fav && shownGroup != null && shownGroup.options.isNotEmpty()) {
                val curVal = activeFilters[shownGroup.id]
                LazyRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(shownGroup.options, key = { "${shownGroup.id}:${it.value}" }) { opt ->
                        val isSelected = curVal == opt.value
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                activeFilters = if (isSelected) activeFilters - shownGroup.id
                                else activeFilters + (shownGroup.id to opt.value)
                            },
                            label = {
                                Text(
                                    if (opt.count > 0) "${opt.label} (${opt.count})" else opt.label,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            )
                        )
                    }
                }
            }

            if (activeKind == "artist") {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = gridState,
                    contentPadding = PaddingValues(top = 6.dp, bottom = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items.size) { idx ->
                        val it = items[idx]
                        // 读取 pickedCount 确保选中态即时刷新
                        val isSel = pickedCount >= 0 && isPicked(it.t)
                        ArtistCard(
                            base = base, token = token, insecure = insecure,
                            tag = it.t,
                            name = "@" + it.d.ifBlank { it.t }.removePrefix("@"),
                            enabled = true,
                            selected = isSel,
                            onClick = { toggle(it.t) }
                        )
                    }
                    if (hasMore) {
                        item(span = { GridItemSpan(2) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                horizontalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp), strokeWidth = 2.dp
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 6.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    itemsIndexed(items) { _, it ->
                        val on = pickedCount >= 0 && isPicked(it.t)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (on) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
                            else MaterialTheme.colorScheme.surfaceContainerLow,
                            border = if (on) Palette.selectedBorder(alpha = 0.7f, width = 1.dp)
                            else Palette.cardBorder(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .pressScale(0.98f)
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = { toggle(it.t) },
                                    onLongClick = { if (activeKind == "character") onCharLongPress(it) }
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TagThumb(
                                    base = base, token = token, insecure = insecure,
                                    kind = activeKind, tag = it.t, enabled = true
                                )
                                Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                                    val zhFirst = !it.fav && activeKind == "character" && it.d.isNotBlank()
                                    val titleText = if ((it.fav || zhFirst) && it.d.isNotBlank()) it.d else it.t
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (it.fav) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                                modifier = Modifier.padding(end = 6.dp)
                                            ) {
                                                Text(
                                                    "收藏",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            titleText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = if (on) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                    }
                                    val sub = if (it.fav || zhFirst) it.t else it.d
                                    if (sub.isNotBlank() && sub != titleText) {
                                        Text(
                                            if (it.fav) sub.take(90) else sub,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    if (on) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline,
                                    contentDescription = if (on) "已选择" else "添加",
                                    tint = if (on) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    if (hasMore) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp), strokeWidth = 2.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TagThumb(
    base: String,
    token: String,
    insecure: Boolean,
    kind: String,
    tag: String,
    enabled: Boolean,
    large: Boolean = false
) {
    var bmp by remember(kind, tag) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failed by remember(kind, tag) { mutableStateOf(false) }
    LaunchedEffect(kind, tag) {
        if (!enabled) return@LaunchedEffect
        val enc = java.net.URLEncoder.encode(tag, "UTF-8").replace("+", "%20")
        val extra = if (large) "&s=large" else ""
        val path = "/api/v1/tag-thumb?t=$enc&k=$kind$extra"
        var b = Images.loadApiCached(
            base, token, insecure, path, if (large) 720 else 240
        )
        if (b == null) {
            // 失败重试一次（首次抓 AVIF 可能超时）
            delay(700)
            b = Images.loadApiCached(
                base, token, insecure, path, if (large) 720 else 240
            )
        }
        if (b != null) bmp = b else failed = true
    }
    Box(
        modifier = Modifier
            .then(
                if (large) Modifier.fillMaxWidth().aspectRatio(0.82f)
                else Modifier.size(48.dp)
            )
            .clip(RoundedCornerShape(if (large) 12.dp else 10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        val cur = bmp
        when {
            cur != null -> Image(
                bitmap = cur.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxWidth(),
                contentScale = ContentScale.Crop
            )
            failed || !enabled -> Text(
                tag.take(1).uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> CircularProgressIndicator(
                modifier = Modifier.size(14.dp), strokeWidth = 1.5.dp
            )
        }
    }
}

@Composable
private fun ArtistCard(
    base: String,
    token: String,
    insecure: Boolean,
    tag: String,
    name: String,
    enabled: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (selected) Palette.selectedBorder() else Palette.cardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .pressScaleClickable { onClick() }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TagThumb(
                base = base, token = token, insecure = insecure,
                kind = "artist", tag = tag, enabled = enabled, large = true
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    name,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline,
                    contentDescription = if (selected) "已选择" else "添加",
                    tint = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

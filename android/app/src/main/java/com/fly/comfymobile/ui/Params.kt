package com.fly.comfymobile.ui

/*
 * Design Brief (Refactoring UI · Editorial Stationery & Warm Darkroom):
 * - Palette: Rosé Pine Dawn (paper #FAF4ED, ink #575279, iris #907AA9) / Pine Main (dark).
 * - Hierarchy:
 *   1) Primary: Single CTA ("开始生成"), active prompt/LoRA values, selected states.
 *   2) Secondary: Thumb-zone "AI 写词", section headers, active controls.
 *   3) Tertiary: Metadata readouts (tabular numerals), focus-revealed micro-actions, hairline dividers.
 * - Restraint:
 *   - Zero squircle-icon card headers; zero card-inside-card-inside-card borders.
 *   - Clean paper sheets (0.75dp hairline outer edge) with 0.5dp internal hairlines.
 *   - Outer group spacing (14dp) > inner padding/gaps (6-12dp).
 *   - High-saturation Iris reserved strictly for primary CTA & active indicators.
 */

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fly.comfymobile.model.Field
import com.fly.comfymobile.model.FormData
import com.fly.comfymobile.model.decodeLoraManagerItems
import com.fly.comfymobile.model.encodeLoraManagerItems
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import kotlin.random.Random

private val ASPECT_PRESETS = listOf(
    Triple("2:3 竖", "832", "1216"),
    Triple("3:2 横", "1216", "832"),
    Triple("1:1 方", "1024", "1024"),
    Triple("大竖图", "1024", "1536")
)

/** 参数页：极简纸面编辑部布局 + 顶部可切换快捷导航 + 单手底部主控条 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParamsScreen(
    server: String,
    onApply: (Map<String, String>) -> Unit,
    onBatch: (com.fly.comfymobile.model.BatchPlan) -> Unit,
    form: FormData,
    values: MutableMap<String, String>,
    onChange: (String, String) -> Unit,
    onReset: () -> Unit = {},
    onAddLora: () -> Unit = {},
    onRemoveLora: (String, String) -> Unit = { _, _ -> },
    captionStale: Boolean = false,
    onRewriteCaption: () -> Unit = {},
    onPickTag: (Field) -> Unit = {},
    onTranslate: (Field) -> Unit = {},
    onAiWrite: (() -> Unit)? = null,
    onGenerate: () -> Unit,
    onGallery: () -> Unit,
    submitting: Boolean,
    status: String,
    listState: LazyListState = rememberLazyListState()
) {
    val storage = "$server|${form.id}"
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("workflow-tools", 0)
    var hidden by remember(storage) {
        mutableStateOf(prefs.getStringSet("hidden|$storage", emptySet())?.toSet().orEmpty())
    }
    val sections = remember(form, hidden) { buildSections(form.visibleOnly(hidden)) }
    val primarySections = remember(sections) { sections.filter { it.kind != "extra" } }
    val extraSections = remember(sections) { sections.filter { it.kind == "extra" } }
    val defaultExpanded = remember(form.id) {
        val auto = primarySections.filter { s ->
            (s.kind == "text" && !s.title.contains("负面") && !s.title.contains("negative", true))
                || s.kind == "lora_manager"
                || s.kind == "sampler" || s.kind == "resolution" || s.kind == "pinned"
        }.map { it.id }.toSet()
        auto.ifEmpty { setOfNotNull(primarySections.firstOrNull()?.id) }
    }
    var expandedIds by remember(form.id) { mutableStateOf(defaultExpanded) }
    var picker by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    var advOpen by rememberSaveable(form.id) { mutableStateOf(false) }
    var expandAllPrompts by rememberSaveable(form.id) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            WorkflowTools(storage, form, values, hidden, {
                hidden = it
                prefs.edit().putStringSet("hidden|$storage", it).apply()
            }, onApply, onBatch, submitting)
            // 顶部快捷导航：点击未展开项展开并定位；再次点击已展开项直接收起
            if (primarySections.size >= 3) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(primarySections, key = { _, s -> s.id }) { idx, sec ->
                        val shortLabel = when {
                            sec.kind == "loader" -> "模型"
                            sec.kind == "lora" || sec.kind == "lora_manager" -> "LoRA"
                            sec.kind == "sampler" -> "K采样"
                            sec.kind == "resolution" -> "分辨率"
                            sec.kind == "batch" -> "批量"
                            sec.title.contains("负面") || sec.title.contains("negative", true) -> "负面词"
                            sec.title.contains("正面") -> "正面词"
                            sec.title.contains("caption", ignoreCase = true) -> "描述"
                            else -> sec.title.substringBefore(" ·").take(7)
                        }
                        val isOpen = sec.id in expandedIds
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isOpen) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                            border = if (isOpen) null else Palette.cardBorder(alpha = 0.35f, width = 0.5.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .pressScaleClickable(0.95f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (isOpen) {
                                        expandedIds = expandedIds - sec.id
                                    } else {
                                        expandedIds = expandedIds + sec.id
                                        scope.launch { listState.animateScrollToItem(idx) }
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (isOpen) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                                Text(
                                    shortLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isOpen) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (isOpen) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .imePadding(),
                contentPadding = PaddingValues(
                    start = 14.dp,
                    end = 14.dp,
                    top = 4.dp,
                    bottom = if (imeVisible) 24.dp else 92.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val shownSections = if (advOpen) primarySections + extraSections else primarySections
                items(shownSections, key = { it.id }) { sec ->
                    val open = sec.id in expandedIds
                    val isMultiPositivePrompt = sec.kind == "text" && sec.items.size >= 3 &&
                        !sec.title.contains("负面") && !sec.title.contains("negative", true)

                    // 动态摘要：用克制的等宽数字/短文案代替模板副标题
                    val liveSummary = remember(sec, values.toMap()) {
                        when (sec.kind) {
                            "loader" -> {
                                val first = sec.loaders.firstOrNull()
                                val v = first?.let { values[key(it)] ?: it.value } ?: ""
                                if (v.isNotBlank()) loraStem(v).take(18) else "${sec.loaders.size} 项"
                            }
                            "lora_manager" -> {
                                val lm = sec.loraManager
                                val cur = if (lm != null) decodeLoraManagerItems(values["${lm.node}.${lm.key}"]) ?: lm.items
                                else emptyList()
                                val on = cur.count { it.active }
                                if (cur.isEmpty()) "未添加" else "$on / ${cur.size}"
                            }
                            "lora" -> "${sec.loras.size} 个"
                            "sampler" -> {
                                val steps = sec.items.firstOrNull { it.key == "steps" }?.let { values[key(it)] ?: it.value }
                                val cfg = sec.items.firstOrNull { it.key == "cfg" }?.let { values[key(it)] ?: it.value }
                                listOfNotNull(
                                    steps?.let { "${it}步" },
                                    cfg?.let { "CFG $it" }
                                ).joinToString(" · ").ifBlank { "${sec.items.size} 项" }
                            }
                            "resolution" -> {
                                val rf = sec.items.firstOrNull { it.key == "resolution" }
                                if (rf != null) {
                                    val rv = values[key(rf)] ?: rf.value
                                    parseRes(rv)?.let { "${it.first} × ${it.second}" } ?: rv
                                } else {
                                    val w = sec.items.firstOrNull { it.key == "width" }?.let { values[key(it)] ?: it.value }
                                    val h = sec.items.firstOrNull { it.key == "height" }?.let { values[key(it)] ?: it.value }
                                    if (w != null && h != null) "$w × $h" else sec.meta
                                }
                            }
                            "text" -> {
                                val filled = sec.items.count { (values[key(it)] ?: it.value).isNotBlank() }
                                if (sec.items.size > 1) "$filled / ${sec.items.size} 栏"
                                else if (filled > 0) "已填写" else "空"
                            }
                            else -> "${sec.items.size} 项"
                        }
                    }

                    // 干净的纸面容器（无左上角淡紫图标方盒）
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = Palette.cardBorder(alpha = 0.42f, width = 0.75.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // 极简编辑部卡片头
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        expandedIds = if (open) expandedIds - sec.id else expandedIds + sec.id
                                    }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    sec.title.substringBefore(" ·"),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.1.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    liveSummary,
                                    style = MaterialTheme.typography.labelSmall.tnum(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isMultiPositivePrompt && open) {
                                    Text(
                                        if (expandAllPrompts) "单栏" else "全展开",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { expandAllPrompts = !expandAllPrompts }
                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                if (sec.kind == "lora") {
                                    Text(
                                        "+ 添加",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onAddLora() }
                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                if (sec.kind == "text" && open) {
                                    var menu by remember { mutableStateOf(false) }
                                    Box {
                                        Icon(
                                            Icons.Rounded.MoreHoriz,
                                            contentDescription = "更多操作",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable { menu = true }
                                                .padding(4.dp)
                                                .size(18.dp)
                                        )
                                        DropdownMenu(
                                            expanded = menu,
                                            onDismissRequest = { menu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("复制本组内容") },
                                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp)) },
                                                onClick = {
                                                    menu = false
                                                    val all = sec.items.mapNotNull { f ->
                                                        (values[key(f)] ?: f.value).takeIf { it.isNotBlank() }
                                                    }.joinToString("\n")
                                                    if (all.isNotBlank()) clipboard.setText(AnnotatedString(all))
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("清空本组") },
                                                leadingIcon = { Icon(Icons.Rounded.ClearAll, null, Modifier.size(16.dp)) },
                                                onClick = {
                                                    menu = false
                                                    sec.items.forEach { f -> onChange(key(f), "") }
                                                }
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(2.dp))
                                }
                                val rot by animateFloatAsState(
                                    targetValue = if (open) 180f else 0f,
                                    animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
                                    label = "chev"
                                )
                                Icon(
                                    Icons.Rounded.ExpandMore,
                                    contentDescription = if (open) "收起" else "展开",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                    modifier = Modifier
                                        .size(18.dp)
                                        .rotate(rot)
                                )
                            }

                            AnimatedVisibility(
                                visible = open,
                                enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 460f)) + fadeIn(tween(150)),
                                exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 500f)) + fadeOut(tween(100))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    HorizontalDivider(
                                        thickness = 0.5.dp,
                                        color = Palette.hairline(0.5f)
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        when (sec.kind) {
                                            "loader" -> {
                                                sec.loaders.forEachIndexed { i, f ->
                                                    if (i > 0) HairlineRowDivider()
                                                    EditorialPickerRow(
                                                        label = f.label,
                                                        value = values[key(f)] ?: f.value,
                                                        onClick = { picker = key(f) to (f.options ?: emptyList()) }
                                                    )
                                                }
                                            }

                                            "lora_manager" -> sec.loraManager?.let { lm ->
                                                val fk = "${lm.node}.${lm.key}"
                                                EditorialLoraManager(
                                                    initialItems = lm.items,
                                                    rawValue = values[fk],
                                                    options = form.loraOptions,
                                                    onChange = { encoded -> onChange(fk, encoded) }
                                                )
                                            }

                                            "lora" -> {
                                                sec.loras.forEachIndexed { i, l ->
                                                    if (i > 0) HairlineRowDivider()
                                                    LegacyLoraRow(
                                                        l = l,
                                                        values = values,
                                                        onChange = onChange,
                                                        onPick = { picker = "${l.node}.${l.key}" to (l.options ?: emptyList()) },
                                                        onRemove = { onRemoveLora(l.node, l.key) }
                                                    )
                                                }
                                            }

                                            "text" -> {
                                                val isNegative = sec.title.contains("负面") ||
                                                    sec.title.contains("negative", ignoreCase = true)
                                                if (isMultiPositivePrompt && !expandAllPrompts) {
                                                    SegmentedPromptEditor(
                                                        fields = sec.items,
                                                        values = values,
                                                        captionStale = captionStale,
                                                        onChange = onChange,
                                                        onRewriteCaption = onRewriteCaption,
                                                        onPickTag = onPickTag,
                                                        onTranslate = onTranslate
                                                    )
                                                } else {
                                                    sec.items.forEachIndexed { i, f ->
                                                        if (i > 0) HairlineRowDivider()
                                                        EditorialPromptField(
                                                            f = f,
                                                            curText = values[key(f)] ?: f.value,
                                                            isNegative = isNegative,
                                                            captionStale = captionStale,
                                                            onChange = { onChange(key(f), it) },
                                                            onRewriteCaption = onRewriteCaption,
                                                            onPickTag = { onPickTag(f) },
                                                            onTranslate = { onTranslate(f) }
                                                        )
                                                    }
                                                }
                                            }

                                            "sampler" -> {
                                                EditorialSamplerSection(
                                                    items = sec.items,
                                                    values = values,
                                                    onChange = onChange,
                                                    onPick = { f -> picker = key(f) to (f.options ?: emptyList()) }
                                                )
                                            }

                                            "resolution" -> {
                                                EditorialResolutionSection(
                                                    items = sec.items,
                                                    values = values,
                                                    onChange = onChange,
                                                    onPick = { f -> picker = key(f) to (f.options ?: emptyList()) }
                                                )
                                            }

                                            else -> {
                                                GenericFieldsColumn(
                                                    items = sec.items,
                                                    values = values,
                                                    onChange = onChange,
                                                    onPick = { f -> picker = key(f) to (f.options ?: emptyList()) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (extraSections.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp, bottom = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                if (advOpen) "收起高级参数" else "展开高级参数 · ${extraSections.size} 个节点",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { advOpen = !advOpen }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        // 底部单手主控条：大拇指区左侧「AI 写词」+ 右侧唯一主操作「开始生成」
        AnimatedVisibility(
            visible = !imeVisible,
            enter = fadeIn(tween(150)) + slideInVertically { it / 2 },
            exit = fadeOut(tween(100)) + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.90f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.99f)
                            )
                        )
                    )
                    .padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onAiWrite != null) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = Palette.cardBorder(alpha = 0.7f, width = 0.75.dp),
                            shadowElevation = 1.dp,
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .pressScaleClickable(0.95f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onAiWrite()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = "AI 写词",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    "AI 写词",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    val (genInteraction, genMod) = rememberPressScaleInteraction()
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onGenerate()
                        },
                        enabled = !submitting,
                        interactionSource = genInteraction,
                        shape = RoundedCornerShape(24.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
                        modifier = genMod
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        if (submitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(19.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                "开始生成",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    // 搜索式下拉选项抽屉
    picker?.let { (k, opts) ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var pq by remember(k) { mutableStateOf("") }
        val filtered = if (pq.isBlank()) opts else opts.filter { it.contains(pq, true) }
        val currentVal = values[k] ?: ""
        ModalBottomSheet(
            onDismissRequest = { picker = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp)
                    .sheetScrollGuard()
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
                        Text("选择选项", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${filtered.size}",
                            style = MaterialTheme.typography.labelSmall.tnum(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { picker = null }) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", modifier = Modifier.size(20.dp))
                    }
                }
                EditorialSearchWell(
                    query = pq,
                    placeholder = "搜索选项…",
                    onQueryChange = { pq = it },
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                )
                if (filtered.isEmpty()) {
                    Text(
                        "没有匹配的选项",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        textAlign = TextAlign.Center
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 440.dp)
                    ) {
                        itemsIndexed(filtered) { idx, o ->
                            if (idx > 0) HairlineRowDivider()
                            val selected = o == currentVal
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                        else Color.Transparent
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onChange(k, o)
                                        picker = null
                                    }
                                    .padding(horizontal = 10.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    o,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                if (selected) {
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = "已选中",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(17.dp)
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

/* ---------------- 核心编辑部微组件 ---------------- */

@Composable
private fun HairlineRowDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        thickness = 0.5.dp,
        color = Palette.hairline(0.45f),
        modifier = modifier
    )
}

/** 轻量无边框搜索输入槽 */
@Composable
private fun EditorialSearchWell(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val borderColor = if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
    else Color.Transparent
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "清空",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(16.dp)
                    .clickable { onQueryChange("") }
            )
        }
    }
}

/** 轻量纸面多行输入槽：平时无死板边框，聚焦时亮起一圈细主题边 */
@Composable
private fun EditorialTextWell(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit = {},
    minHeight: Dp = 56.dp,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val bg = if (focused) MaterialTheme.colorScheme.surfaceContainerLowest
    else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.65f)
    val stroke = if (focused) MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
    else Color.Transparent

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, stroke, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                placeholder,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged {
                    focused = it.isFocused
                    onFocusChange(it.isFocused)
                }
        )
    }
}

/** 精致轻薄开关（替代超肥的默认 M3 Switch） */
@Composable
private fun SlimSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val trackColor = if (checked) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 18.dp else 2.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 700f),
        label = "switch"
    )
    Box(
        modifier = modifier
            .size(width = 38.dp, height = 22.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(18.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
        )
    }
}

/** 纤细摄影器材风滑块（4dp 轨道 + 16dp 圆点 + 0.0/1.0 磁吸震动） */
@Composable
private fun FineSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = -1f..2f,
    step: Float = 0.05f,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var widthPx by remember { mutableIntStateOf(1) }
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.001f)
    val frac = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    var lastSnapped by remember(value) { mutableFloatStateOf(value) }

    fun updateFromX(x: Float) {
        val ratio = (x / widthPx.coerceAtLeast(1)).coerceIn(0f, 1f)
        val raw = valueRange.start + ratio * span
        val snapped = (round(raw / step) * step).coerceIn(valueRange.start, valueRange.endInclusive)
        if (abs(snapped - lastSnapped) >= step * 0.5f) {
            if (abs(snapped - 1f) < 0.001f || abs(snapped - 0f) < 0.001f) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            lastSnapped = snapped
            onValueChange(snapped)
        }
    }

    val density = LocalDensity.current
    val activeColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Box(
        modifier = modifier
            .height(28.dp)
            .onSizeChanged { widthPx = it.width }
            .pointerInput(valueRange, step) {
                detectTapGestures { offset -> updateFromX(offset.x) }
            }
            .pointerInput(valueRange, step) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    updateFromX(change.position.x)
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        // 背景轨道
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(trackColor)
        )
        // 激活进度
        Box(
            modifier = Modifier
                .fillMaxWidth(frac)
                .height(4.dp)
                .clip(CircleShape)
                .background(activeColor)
        )
        // 圆形滑块头
        val thumbSize = 16.dp
        val maxTravelPx = (widthPx - with(density) { thumbSize.toPx() }).coerceAtLeast(0f)
        val offsetDp = with(density) { (maxTravelPx * frac).toDp() }
        Box(
            modifier = Modifier
                .offset(x = offsetDp)
                .size(thumbSize)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(2.dp, activeColor, CircleShape)
        )
    }
}

/* ---------------- 提示词分区（单卡分段 + 聚焦显露工具栏） ---------------- */

@Composable
private fun SegmentedPromptEditor(
    fields: List<Field>,
    values: MutableMap<String, String>,
    captionStale: Boolean,
    onChange: (String, String) -> Unit,
    onRewriteCaption: () -> Unit,
    onPickTag: (Field) -> Unit,
    onTranslate: (Field) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    // 默认落在「角色」或第一个有内容的字段
    val defaultIdx = remember(fields) {
        fields.indexOfFirst { it.key == "character_tags" }
            .takeIf { it >= 0 }
            ?: fields.indexOfFirst { (values[key(it)] ?: it.value).isNotBlank() }.coerceAtLeast(0)
    }
    var selectedIdx by remember(fields) { mutableIntStateOf(defaultIdx) }
    val safeIdx = selectedIdx.coerceIn(0, (fields.size - 1).coerceAtLeast(0))
    val activeField = fields.getOrNull(safeIdx) ?: return

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 分段药丸栏：有内容的栏位带小亮色点
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(fields) { idx, f ->
                val selected = idx == safeIdx
                val hasText = (values[key(f)] ?: f.value).isNotBlank()
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedIdx = idx
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            f.label.take(4),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (selected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface
                        )
                        if (hasText) {
                            Box(
                                modifier = Modifier
                                    .size(4.5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                        else MaterialTheme.colorScheme.primary
                                    )
                            )
                        }
                    }
                }
            }
        }

        AnimatedContent(
            targetState = activeField,
            transitionSpec = { fadeIn(tween(130)) togetherWith fadeOut(tween(90)) },
            label = "promptSeg"
        ) { f ->
            EditorialPromptField(
                f = f,
                curText = values[key(f)] ?: f.value,
                isNegative = false,
                captionStale = captionStale,
                onChange = { onChange(key(f), it) },
                onRewriteCaption = onRewriteCaption,
                onPickTag = { onPickTag(f) },
                onTranslate = { onTranslate(f) }
            )
        }
    }
}

@Composable
private fun EditorialPromptField(
    f: Field,
    curText: String,
    isNegative: Boolean,
    captionStale: Boolean,
    onChange: (String) -> Unit,
    onRewriteCaption: () -> Unit,
    onPickTag: () -> Unit,
    onTranslate: () -> Unit
) {
    val isCaption = f.group.contains("caption", ignoreCase = true) ||
        f.label.contains("描述") || f.label.contains("caption", ignoreCase = true)
    var focused by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (isCaption && captionStale) {
            val warnColor = Palette.gold()
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = warnColor.copy(alpha = 0.12f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .pressScaleClickable { onRewriteCaption() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = warnColor,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        "标签已改动，点此用当前标签重写描述",
                        style = MaterialTheme.typography.labelSmall,
                        color = warnColor
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                f.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 聚焦或有内容时再轻柔展示翻译/清空，避免 21 个重复胶囊抢戏
                AnimatedVisibility(visible = focused && curText.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MicroTextAction(Icons.Rounded.Translate, "翻译") { onTranslate() }
                        MicroTextAction(Icons.Rounded.Close, "清空") { onChange("") }
                    }
                }
                if (!focused && curText.isNotBlank()) {
                    MicroTextAction(Icons.Rounded.Translate, "翻译") { onTranslate() }
                }
                if (!isNegative) {
                    MicroTextAction(Icons.Rounded.Style, "选词", accent = true) { onPickTag() }
                }
            }
        }

        EditorialTextWell(
            value = curText,
            placeholder = if (isNegative) "输入负面提示词…" else "输入提示词，或点右上角选词…",
            onValueChange = onChange,
            onFocusChange = { focused = it },
            minHeight = if (isNegative) 68.dp else 54.dp
        )

        // 可点击即删的无边框轻胶囊标签条
        if (!isCaption && !isNegative && curText.length in 3..320) {
            val tagParts = remember(curText) {
                curText.split(',', '，')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
            }
            if (tagParts.size >= 2) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    itemsIndexed(tagParts) { ti, tag ->
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .pressScaleClickable(0.94f) {
                                    val next = tagParts.filterIndexed { idx2, _ -> idx2 != ti }
                                        .joinToString(", ")
                                    onChange(next)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    tag.take(24),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                                    maxLines = 1
                                )
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "删除标签",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(11.dp)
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
private fun MicroTextAction(
    icon: ImageVector,
    label: String,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    val color = if (accent) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(13.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = color
        )
    }
}

/* ---------------- LoraManager 细线列表管理区 ---------------- */

@Composable
private fun EditorialLoraManager(
    initialItems: List<FormData.LoraManagerItem>,
    rawValue: String?,
    options: List<String>,
    onChange: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val items = remember(rawValue, initialItems) {
        decodeLoraManagerItems(rawValue) ?: initialItems
    }
    var query by remember { mutableStateOf("") }

    val stems = remember(options) {
        options.map { loraStem(it) }.filter { it.isNotBlank() }.distinct()
    }
    val matches = remember(query, stems) {
        val q = query.trim()
        if (q.isEmpty()) emptyList()
        else {
            val tokens = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
            stems.filter { name -> tokens.all { tok -> name.contains(tok, ignoreCase = true) } }
        }
    }

    fun emit(next: List<FormData.LoraManagerItem>) {
        onChange(encodeLoraManagerItems(next))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        EditorialSearchWell(
            query = query,
            placeholder = "搜索并添加本地 LoRA…",
            onQueryChange = { query = it }
        )

        if (query.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (matches.isEmpty()) {
                    Text(
                        "没有匹配的本地 LoRA",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                } else {
                    val shown = matches.take(8)
                    val existingNames = remember(items) { items.map { it.name.lowercase() }.toSet() }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        shown.forEachIndexed { idx, stem ->
                            if (idx > 0) HairlineRowDivider(Modifier.padding(horizontal = 12.dp))
                            val already = stem.lowercase() in existingNames
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val next = if (already) {
                                            items.map {
                                                if (it.name.equals(stem, ignoreCase = true)) it.copy(active = true)
                                                else it
                                            }
                                        } else {
                                            items + FormData.LoraManagerItem(
                                                name = stem,
                                                strength = 1f,
                                                clipStrength = 1f,
                                                active = true
                                            )
                                        }
                                        emit(next)
                                        query = ""
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    stem,
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    if (already) "已加入" else "+ 添加",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (already) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (matches.size > shown.size) {
                            Text(
                                "还有 ${matches.size - shown.size} 项，继续输入缩小范围",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        if (items.isEmpty()) {
            Text(
                "未加载 LoRA，在上方输入关键词即可添加",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 2.dp)
            )
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                items.forEachIndexed { idx, item ->
                    if (idx > 0) HairlineRowDivider(Modifier.padding(vertical = 8.dp))
                    val sliderVal = item.strength.coerceIn(-1f, 2f)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SlimSwitch(
                                checked = item.active,
                                onCheckedChange = { checked ->
                                    emit(items.mapIndexed { i, it ->
                                        if (i == idx) it.copy(active = checked) else it
                                    })
                                }
                            )
                            Text(
                                item.name,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 13.sp,
                                    fontWeight = if (item.active) FontWeight.Medium else FontWeight.Normal
                                ),
                                color = if (item.active) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                textDecoration = if (item.active) TextDecoration.None else TextDecoration.LineThrough,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                formatDecimal(sliderVal.toDouble()),
                                style = MaterialTheme.typography.labelMedium.tnum().copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = if (item.active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                textAlign = TextAlign.End,
                                modifier = Modifier.widthIn(min = 32.dp)
                            )
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "移除 LoRA",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        emit(items.filterIndexed { i, _ -> i != idx })
                                    }
                                    .padding(4.dp)
                                    .size(16.dp)
                            )
                        }
                        AnimatedVisibility(
                            visible = item.active,
                            enter = expandVertically(tween(150)) + fadeIn(tween(120)),
                            exit = shrinkVertically(tween(120)) + fadeOut(tween(90))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                QuietMicroStep(Icons.Rounded.Remove) {
                                    val next = ((round((sliderVal - 0.05f) * 20f)) / 20f).coerceIn(-1f, 2f)
                                    emit(items.mapIndexed { i, it ->
                                        if (i == idx) it.copy(strength = next, clipStrength = next) else it
                                    })
                                }
                                FineSlider(
                                    value = sliderVal,
                                    onValueChange = { snapped ->
                                        emit(items.mapIndexed { i, it ->
                                            if (i == idx) it.copy(strength = snapped, clipStrength = snapped) else it
                                        })
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                QuietMicroStep(Icons.Rounded.Add) {
                                    val next = ((round((sliderVal + 0.05f) * 20f)) / 20f).coerceIn(-1f, 2f)
                                    emit(items.mapIndexed { i, it ->
                                        if (i == idx) it.copy(strength = next, clipStrength = next) else it
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegacyLoraRow(
    l: FormData.LoraField,
    values: MutableMap<String, String>,
    onChange: (String, String) -> Unit,
    onPick: () -> Unit,
    onRemove: () -> Unit
) {
    val kN = "${l.node}.${l.key}"
    val kS = "${l.node}.${l.strengthKey}"
    val strengthStr = values[kS] ?: l.strength
    val sliderVal = strengthStr.toFloatOrNull()?.coerceIn(-1f, 2f) ?: 1f

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                loraStem(values[kN] ?: l.name),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onPick() }
            )
            Text(
                formatDecimal(sliderVal.toDouble()),
                style = MaterialTheme.typography.labelMedium.tnum().copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary
            )
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "删除 LoRA",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onRemove() }
                    .padding(4.dp)
                    .size(16.dp)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuietMicroStep(Icons.Rounded.Remove) {
                onChange(kS, bumpSigned(strengthStr, -0.05, -1.0, 2.0))
            }
            FineSlider(
                value = sliderVal,
                onValueChange = { snapped -> onChange(kS, formatDecimal(snapped.toDouble())) },
                modifier = Modifier.weight(1f)
            )
            QuietMicroStep(Icons.Rounded.Add) {
                onChange(kS, bumpSigned(strengthStr, 0.05, -1.0, 2.0))
            }
        }
    }
}

/* ---------------- K采样器：紧凑摄影器材风布局 ---------------- */

@Composable
private fun EditorialSamplerSection(
    items: List<Field>,
    values: MutableMap<String, String>,
    onChange: (String, String) -> Unit,
    onPick: (Field) -> Unit
) {
    val stepsField = items.firstOrNull { it.key == "steps" }
    val cfgField = items.firstOrNull { it.key == "cfg" }
    val samplerField = items.firstOrNull { it.key == "sampler_name" }
    val schedField = items.firstOrNull { it.key == "scheduler" }
    val denoiseField = items.firstOrNull { it.key == "denoise" }
    val seedField = items.firstOrNull { it.key == "seed" || it.key == "noise_seed" }
    val handled = setOfNotNull(stepsField, cfgField, samplerField, schedField, denoiseField, seedField)
    val rest = items.filter { it !in handled }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 第一行：步数 + CFG 并排紧凑步进器
        if (stepsField != null || cfgField != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (stepsField != null) {
                    CompactStepperCell(
                        f = stepsField,
                        value = values[key(stepsField)] ?: stepsField.value,
                        onChange = { onChange(key(stepsField), it) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (cfgField != null) {
                    CompactStepperCell(
                        f = cfgField,
                        value = values[key(cfgField)] ?: cfgField.value,
                        onChange = { onChange(key(cfgField), it) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 第二行：采样器 + 调度器 并排下拉
        if (samplerField != null || schedField != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (samplerField != null) {
                    CompactPickerCell(
                        label = samplerField.label,
                        value = values[key(samplerField)] ?: samplerField.value,
                        onClick = { onPick(samplerField) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (schedField != null) {
                    CompactPickerCell(
                        label = schedField.label,
                        value = values[key(schedField)] ?: schedField.value,
                        onClick = { onPick(schedField) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 第三行：降噪紧凑单行（左侧值 + 右侧常用档位）
        if (denoiseField != null) {
            HairlineRowDivider()
            val cur = values[key(denoiseField)] ?: denoiseField.value
            val curNum = cur.toDoubleOrNull()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        denoiseField.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        cur,
                        style = MaterialTheme.typography.bodyMedium.tnum().copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("0.5", "0.75", "1").forEach { p ->
                        val sel = curNum != null && abs(curNum - p.toDouble()) < 0.001
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (sel) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onChange(key(denoiseField), p) }
                        ) {
                            Text(
                                p,
                                style = MaterialTheme.typography.labelSmall.tnum().copy(
                                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (sel) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        // 第四行：种子单行（去掉无意义的 -/+，换成随机骰子图标）
        if (seedField != null) {
            HairlineRowDivider()
            val haptic = LocalHapticFeedback.current
            val curSeed = values[key(seedField)] ?: seedField.value
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    seedField.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                BasicTextField(
                    value = curSeed,
                    onValueChange = { onChange(key(seedField), it) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = MaterialTheme.typography.bodyMedium.tnum().copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .pressScaleClickable(0.92f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onChange(key(seedField), Random.nextLong(1, 999_999_999_999L).toString())
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Casino,
                            contentDescription = "随机种子",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            "随机",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (rest.isNotEmpty()) {
            HairlineRowDivider()
            GenericFieldsColumn(items = rest, values = values, onChange = onChange, onPick = onPick)
        }
    }
}

@Composable
private fun CompactStepperCell(
    f: Field,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val step = stepFor(f.key, value)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            f.label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            QuietMicroStep(Icons.Rounded.Remove) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onChange(bump(value, -step))
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = MaterialTheme.typography.titleMedium.tnum().copy(
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.weight(1f)
            )
            QuietMicroStep(Icons.Rounded.Add) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onChange(bump(value, step))
            }
        }
    }
}

@Composable
private fun CompactPickerCell(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f))
            .pressScaleClickable(0.97f) { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                value,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.Rounded.UnfoldMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

/* ---------------- 分辨率：大号精致数字 + 单排清爽档位 ---------------- */

@Composable
private fun EditorialResolutionSection(
    items: List<Field>,
    values: MutableMap<String, String>,
    onChange: (String, String) -> Unit,
    onPick: (Field) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val resField = items.firstOrNull { it.key == "resolution" }
    val wf = items.firstOrNull { it.key == "width" }
    val hf = items.firstOrNull { it.key == "height" }
    val flipField = items.firstOrNull { it.isBool && it.key.lowercase().startsWith("flip") }
    val handled = setOfNotNull(resField, wf, hf, flipField)
    val rest = items.filter { it !in handled }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (resField != null) {
            val current = values[key(resField)] ?: resField.value
            val dims = parseRes(current)
            val w = dims?.first
            val h = dims?.second

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    if (dims != null) "$w × $h" else current.ifBlank { "未设置" },
                    style = MaterialTheme.typography.headlineSmall.tnum().copy(
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (w != null && h != null) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .pressScaleClickable(0.93f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onChange(key(resField), "$h x $w")
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.SwapHoriz,
                                contentDescription = "互换宽高",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                "互换",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 合并比例预设 + 节点自带档位成单排无描边轻条，彻底消除两排空心胶囊杂乱感
            val merged = remember(resField.options) {
                val list = ArrayList<Triple<String, Int, Int>>()
                val seen = HashSet<Pair<Int, Int>>()
                ASPECT_PRESETS.forEach { (lbl, pw, ph) ->
                    val a = pw.toIntOrNull()
                    val b = ph.toIntOrNull()
                    if (a != null && b != null && seen.add(a to b)) {
                        list.add(Triple(lbl, a, b))
                    }
                }
                (resField.options ?: emptyList()).forEach { o ->
                    val d = parseRes(o)
                    if (d != null && seen.add(d)) {
                        list.add(Triple("${d.first}×${d.second}", d.first, d.second))
                    }
                }
                list
            }

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(merged) { (lbl, pw, ph) ->
                    val on = w == pw && h == ph
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (on) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onChange(key(resField), "$pw x $ph")
                            }
                    ) {
                        Text(
                            lbl,
                            style = MaterialTheme.typography.labelSmall.tnum().copy(
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (on) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            if (dims == null && current.isNotBlank()) {
                Text(
                    "当前值「$current」非 W x H 格式，点上方档位可切换",
                    style = MaterialTheme.typography.labelSmall,
                    color = Palette.gold()
                )
            }
        } else if (wf != null && hf != null) {
            val curW = values[key(wf)] ?: wf.value
            val curH = values[key(hf)] ?: hf.value
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "$curW × $curH",
                    style = MaterialTheme.typography.headlineSmall.tnum().copy(
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .pressScaleClickable(0.93f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onChange(key(wf), curH)
                            onChange(key(hf), curW)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.SwapHoriz, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                        Text("互换", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(ASPECT_PRESETS) { (lbl, pw, ph) ->
                    val on = curW == pw && curH == ph
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (on) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onChange(key(wf), pw)
                                onChange(key(hf), ph)
                            }
                    ) {
                        Text(
                            lbl,
                            style = MaterialTheme.typography.labelSmall.tnum().copy(
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (on) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CompactStepperCell(wf, curW, { onChange(key(wf), it) }, Modifier.weight(1f))
                CompactStepperCell(hf, curH, { onChange(key(hf), it) }, Modifier.weight(1f))
            }
        }

        if (flipField != null) {
            HairlineRowDivider()
            val checked = (values[key(flipField)] ?: flipField.value).equals("true", ignoreCase = true)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    flipField.label,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp),
                    color = MaterialTheme.colorScheme.onSurface
                )
                SlimSwitch(
                    checked = checked,
                    onCheckedChange = { onChange(key(flipField), if (it) "true" else "false") }
                )
            }
        }

        if (rest.isNotEmpty()) {
            HairlineRowDivider()
            GenericFieldsColumn(items = rest, values = values, onChange = onChange, onPick = onPick)
        }
    }
}

/* ---------------- 通用字段行（模型 / 批量 / 高级） ---------------- */

@Composable
private fun GenericFieldsColumn(
    items: List<Field>,
    values: MutableMap<String, String>,
    onChange: (String, String) -> Unit,
    onPick: (Field) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items.forEachIndexed { i, f ->
            if (i > 0) HairlineRowDivider()
            val opts = f.options
            when {
                opts != null -> EditorialPickerRow(
                    label = f.label,
                    value = values[key(f)] ?: f.value,
                    onClick = { onPick(f) }
                )
                f.isBool -> {
                    val checked = (values[key(f)] ?: f.value).equals("true", ignoreCase = true)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            f.label,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        SlimSwitch(
                            checked = checked,
                            onCheckedChange = { onChange(key(f), if (it) "true" else "false") }
                        )
                    }
                }
                f.numeric -> CompactStepperCell(
                    f = f,
                    value = values[key(f)] ?: f.value,
                    onChange = { onChange(key(f), it) },
                    modifier = Modifier.fillMaxWidth()
                )
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            f.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        EditorialTextWell(
                            value = values[key(f)] ?: f.value,
                            placeholder = "输入 ${f.label}…",
                            onValueChange = { onChange(key(f), it) },
                            minHeight = 42.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialPickerRow(
    label: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .pressScaleClickable(0.98f) { onClick() }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 52.dp)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.Rounded.UnfoldMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun QuietMicroStep(icon: ImageVector, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface)
            .pressScaleClickable(0.88f) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(15.dp)
        )
    }
}

/* ---------------- 数据分组与辅助函数 ---------------- */

private data class Section(
    val id: String,
    val title: String,
    val meta: String,
    val kind: String,
    val items: List<Field> = emptyList(),
    val loaders: List<Field> = emptyList(),
    val loras: List<FormData.LoraField> = emptyList(),
    val loraManager: FormData.LoraManagerField? = null
)

private fun buildSections(f: FormData): List<Section> {
    val out = ArrayList<Section>()
    if (f.loaders.isNotEmpty()) {
        out.add(Section("loader", "模型", "${f.loaders.size} 项", "loader", loaders = f.loaders))
    }
    f.loraManagers.forEach { lm ->
        out.add(
            Section(
                id = "lora_manager|${lm.node}",
                title = if (f.loraManagers.size > 1) lm.title else "LoRA",
                meta = "${lm.items.count { it.active }} / ${lm.items.size}",
                kind = "lora_manager",
                loraManager = lm
            )
        )
    }
    if (f.loras.isNotEmpty()) {
        out.add(Section("lora", "LoRA", "${f.loras.size} 个", "lora", loras = f.loras))
    }
    val byGroup = LinkedHashMap<String, MutableList<Field>>()
    f.texts.forEach { byGroup.getOrPut(it.group) { ArrayList() }.add(it) }
    var textIdx = 0
    byGroup.forEach { (g, list) ->
        out.add(Section("text|${textIdx++}|$g", g, "${list.size} 栏", "text", items = list))
    }
    f.groups.forEachIndexed { gi, g ->
        val secKind = g.kind.ifBlank { "extra" }
        val cleanTitle = when (secKind) {
            "resolution" -> "分辨率"
            "sampler" -> if (g.title.contains("采样")) g.title else "K采样器"
            else -> g.title
        }
        out.add(
            Section(
                id = "group|$gi|$secKind|${g.title}",
                title = cleanTitle,
                meta = "${g.items.size} 项",
                kind = secKind,
                items = g.items
            )
        )
    }
    return out
}

private fun key(f: Field) = "${f.node}.${f.key}"

private fun loraStem(path: String): String {
    val base = path.trim().replace('\\', '/').substringAfterLast('/')
    for (ext in listOf(".safetensors", ".pt", ".ckpt", ".bin")) {
        if (base.endsWith(ext, ignoreCase = true)) {
            return base.dropLast(ext.length)
        }
    }
    return base
}

private val RES_RE = Regex("""^\s*(\d{2,5})\s*[xX×*]\s*(\d{2,5})\s*$""")

private fun parseRes(s: String): Pair<Int, Int>? {
    val m = RES_RE.matchEntire(s.trim()) ?: return null
    val w = m.groupValues[1].toIntOrNull() ?: return null
    val h = m.groupValues[2].toIntOrNull() ?: return null
    if (w !in 16..16384 || h !in 16..16384) return null
    return w to h
}

private fun stepFor(key: String, value: String): Double = when (key) {
    "steps" -> 1.0
    "cfg" -> 0.5
    "denoise" -> 0.05
    "batch_size" -> 1.0
    "width", "height" -> 64.0
    "scale", "scale_by", "strength_model", "strength_clip" -> 0.05
    else -> if (value.contains('.')) 0.1 else 1.0
}

private fun bump(value: String, delta: Double): String {
    val cur = value.toDoubleOrNull() ?: return value
    val next = (cur + delta).coerceAtLeast(0.0)
    return formatDecimal(next)
}

private fun bumpSigned(value: String, delta: Double, min: Double, max: Double): String {
    val cur = value.toDoubleOrNull() ?: return value
    val next = (cur + delta).coerceIn(min, max)
    return formatDecimal(next)
}

private fun formatDecimal(next: Double): String {
    val rounded = round(next * 100.0) / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString()
    else String.format(Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
}

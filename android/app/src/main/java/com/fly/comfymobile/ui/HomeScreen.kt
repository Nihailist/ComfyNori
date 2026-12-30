package com.fly.comfymobile.ui

/*
 * Atelier Home Screen ("星轨画室" 首页):
 * - Hero Card: Deep Rosé Pine obsidian night canvas (#161421 -> #2A2542) with live drifting
 *   Iris/Foam aurora glow, twinkling node-constellation particles, seamless right-aligned
 *   mascot_portrait blend, real-time ComfyUI online pulse, VRAM telemetry bar, and primary CTA.
 * - Recent Filmstrip: 3:4 portrait cards with strict NSFW blur support and one-tap "复用参数".
 * - Active Workspace + Luminous 2-Column Bento Matrix (AI 写词 / 灵感画廊) + Utility Strip.
 * - WorkflowPickerSheet: Full-featured workflow switcher/manager accessible from Home, Params title, & Drawer.
 */

import com.fly.comfymobile.BuildConfig
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fly.comfymobile.R
import com.fly.comfymobile.model.FormData
import com.fly.comfymobile.model.WorkflowItem
import com.fly.comfymobile.net.Images
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HomeScreen(
    sys: JSONObject?,
    activeWf: WorkflowItem?,
    activeTitle: String,
    form: FormData?,
    workflowsCount: Int,
    outputs: List<OutputItem>,
    outputsTotal: Int,
    loadingOutputs: Boolean,
    revealNsfw: Boolean,
    jobActive: Boolean,
    jobValue: Int,
    jobMax: Int,
    previewBitmap: android.graphics.Bitmap? = null,
    base: String,
    token: String,
    insecure: Boolean,
    onContinueCreate: () -> Unit,
    onSwitchWorkflow: () -> Unit,
    onViewOutput: (OutputItem) -> Unit,
    onUseImageParams: (OutputItem) -> Unit,
    onOpenResults: () -> Unit,
    onOpenAi: () -> Unit,
    onOpenInspire: () -> Unit,
    onOpenGraph: () -> Unit,
    onOpenBackend: () -> Unit,
    onOpenWeb: () -> Unit
) {
    val online = sys?.optString("comfy") == "online"
    val deviceRaw = sys?.optString("device") ?: ""
    val deviceShort = remember(deviceRaw) {
        deviceRaw.replace(Regex("""^[a-zA-Z]+:\d+\s*"""), "")
            .substringBefore("(")
            .removePrefix("NVIDIA GeForce ")
            .removePrefix("AMD Radeon ")
            .trim()
            .take(18)
    }
    val vramFree = sys?.optLong("vram_free", -1L) ?: -1L
    val vramTotal = sys?.optLong("vram_total", -1L) ?: -1L
    val vramUsed = if (vramFree >= 0 && vramTotal > 0) (vramTotal - vramFree).coerceAtLeast(0L) else -1L
    val vramRatio = if (vramUsed >= 0 && vramTotal > 0) (vramUsed.toFloat() / vramTotal.toFloat()).coerceIn(0f, 1f) else 0f

    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..10 -> "早上好"
            in 11..13 -> "中午好"
            in 14..18 -> "下午好"
            in 19..22 -> "晚上好"
            else -> "夜深了"
        }
    }

    val recentItems = remember(outputs) { outputs.take(12) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. 华丽星轨暗房 Hero 主卡
        item(key = "hero") {
            StaggerBlock(index = 0) {
                AtelierHeroCard(
                    greeting = greeting,
                    online = online,
                    jobActive = jobActive,
                    jobValue = jobValue,
                    jobMax = jobMax,
                    activeTitle = activeTitle.ifBlank { BuildConfig.APP_NAME },
                    deviceShort = deviceShort,
                    vramUsed = vramUsed,
                    vramTotal = vramTotal,
                    vramRatio = vramRatio,
                    hasActiveForm = form != null || activeWf != null,
                    onContinue = onContinueCreate
                )
            }
        }

        // 2. 生图实时进度条（仅运行中出现，支持实时预览帧）
        if (jobActive) {
            item(key = "live_job") {
                LiveJobProgressCard(
                    value = jobValue,
                    max = jobMax,
                    previewBitmap = previewBitmap,
                    onClick = onOpenBackend
                )
            }
        }

        // 3. 最近作品横滑胶片廊（一键复用参数，直达创作闭环）
        item(key = "recent") {
            StaggerBlock(index = 1) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "最近作品",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val count = if (outputsTotal > 0) outputsTotal else outputs.size
                            if (count > 0) {
                                Text(
                                    "$count 张",
                                    style = MaterialTheme.typography.labelSmall.tnum(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onOpenResults() }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                "全部",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    if (recentItems.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = Palette.cardBorder(alpha = 0.42f, width = 0.75.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.PhotoLibrary,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        if (loadingOutputs) "正在载入最近出图…" else "还没有出图记录",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        "生成第一张图后，可在这里一键复用任意作品参数",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(recentItems, key = { it.path }) { item ->
                                RecentFilmCard(
                                    item = item,
                                    blur = item.nsfw && !revealNsfw,
                                    base = base,
                                    token = token,
                                    insecure = insecure,
                                    onView = { onViewOutput(item) },
                                    onReuse = { onUseImageParams(item) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. 当前工作台（替代鸡肋的工作流 Tab，一键切换工作流）
        item(key = "workspace") {
            StaggerBlock(index = 2) {
                ActiveWorkspaceCard(
                    activeWf = activeWf,
                    activeTitle = activeTitle,
                    form = form,
                    workflowsCount = workflowsCount,
                    onContinue = onContinueCreate,
                    onSwitch = onSwitchWorkflow
                )
            }
        }

        // 5. 2 列华丽微光 Bento 快捷矩阵 + 实用工具条
        item(key = "bento") {
            StaggerBlock(index = 3) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BentoFeatureCard(
                            title = "AI 写词",
                            subtitle = "自然语言润色 · 双向校准",
                            icon = Icons.Rounded.AutoAwesome,
                            accent = MaterialTheme.colorScheme.primary,
                            tintStart = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
                            tintEnd = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.06f),
                            onClick = onOpenAi,
                            modifier = Modifier.weight(1f)
                        )
                        BentoFeatureCard(
                            title = "灵感画廊",
                            subtitle = "精选参考 · 一键套词",
                            icon = Icons.Rounded.Explore,
                            accent = Palette.foam(),
                            tintStart = Palette.foam().copy(alpha = 0.16f),
                            tintEnd = MaterialTheme.colorScheme.secondary.copy(alpha = 0.05f),
                            onClick = onOpenInspire,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HomeUtilityPill(
                            icon = Icons.Rounded.Hub,
                            label = "节点拓扑",
                            enabled = form != null,
                            onClick = onOpenGraph,
                            modifier = Modifier.weight(1f)
                        )
                        HomeUtilityPill(
                            icon = Icons.Rounded.Dns,
                            label = "队列显存",
                            onClick = onOpenBackend,
                            modifier = Modifier.weight(1f)
                        )
                        HomeUtilityPill(
                            icon = Icons.Rounded.OpenInBrowser,
                            label = "原生网页",
                            onClick = onOpenWeb,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/* ---------------- 华丽星轨暗房 Hero 主卡 ---------------- */

@Composable
private fun AtelierHeroCard(
    greeting: String,
    online: Boolean,
    jobActive: Boolean,
    jobValue: Int,
    jobMax: Int,
    activeTitle: String,
    deviceShort: String,
    vramUsed: Long,
    vramTotal: Long,
    vramRatio: Float,
    hasActiveForm: Boolean,
    onContinue: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val isDark = LocalIsDarkTheme.current
    val inf = rememberInfiniteTransition(label = "aurora")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )
    val pulse by inf.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val cardShape = RoundedCornerShape(24.dp)
    val rimBrush = if (isDark) {
        Brush.linearGradient(
            colors = listOf(
                Palette.PineIris.copy(alpha = 0.55f),
                Palette.PineFoam.copy(alpha = 0.28f),
                Palette.PineRose.copy(alpha = 0.25f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Palette.DawnIris.copy(alpha = 0.30f),
                Palette.DawnFoam.copy(alpha = 0.24f),
                Palette.DawnRose.copy(alpha = 0.28f)
            )
        )
    }
    val baseBg = if (isDark) {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF171522),
                Color(0xFF211E33),
                Color(0xFF28243D)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFFFFFBF7),
                Color(0xFFF6EFF9),
                Color(0xFFF3ECF5)
            )
        )
    }

    val irisGlow = if (isDark) Palette.PineIris.copy(alpha = 0.34f) else Palette.DawnIris.copy(alpha = 0.16f)
    val foamGlow = if (isDark) Palette.PineFoam.copy(alpha = 0.24f) else Palette.DawnFoam.copy(alpha = 0.14f)
    val starLineIris = if (isDark) Palette.PineIris.copy(alpha = 0.14f) else Palette.DawnIris.copy(alpha = 0.18f)
    val starLineFoam = if (isDark) Palette.PineFoam.copy(alpha = 0.12f) else Palette.DawnFoam.copy(alpha = 0.16f)
    val starDotIris = if (isDark) Palette.PineIris else Palette.DawnIris
    val starDotFoam = if (isDark) Palette.PineFoam else Palette.DawnFoam

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(238.dp)
            .clip(cardShape)
            .background(baseBg)
            .border(BorderStroke(1.dp, rimBrush), cardShape)
    ) {
        // 动态漂浮极光 + 微弱星轨连线（明暗双主题自适应）
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val orb1X = w * (0.22f + 0.08f * cos(phase))
            val orb1Y = h * (0.24f + 0.10f * sin(phase))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(irisGlow, Color.Transparent),
                    center = Offset(orb1X, orb1Y),
                    radius = w * 0.58f
                ),
                radius = w * 0.58f,
                center = Offset(orb1X, orb1Y)
            )
            val orb2X = w * (0.64f + 0.06f * sin(phase * 0.8f))
            val orb2Y = h * (0.80f + 0.08f * cos(phase * 0.8f))
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(foamGlow, Color.Transparent),
                    center = Offset(orb2X, orb2Y),
                    radius = w * 0.48f
                ),
                radius = w * 0.48f,
                center = Offset(orb2X, orb2Y)
            )

            // 精致星座微粒（呼应人物指尖的节点光点）
            val stars = listOf(
                Offset(w * 0.08f, h * 0.16f),
                Offset(w * 0.19f, h * 0.11f),
                Offset(w * 0.31f, h * 0.20f),
                Offset(w * 0.44f, h * 0.14f),
                Offset(w * 0.12f, h * 0.84f),
                Offset(w * 0.27f, h * 0.90f),
                Offset(w * 0.42f, h * 0.82f)
            )
            drawLine(starLineIris, stars[0], stars[1], strokeWidth = 1.2f)
            drawLine(starLineIris, stars[1], stars[2], strokeWidth = 1.2f)
            drawLine(starLineIris, stars[2], stars[3], strokeWidth = 1.2f)
            drawLine(starLineFoam, stars[4], stars[5], strokeWidth = 1.2f)
            drawLine(starLineFoam, stars[5], stars[6], strokeWidth = 1.2f)
            stars.forEachIndexed { idx, pt ->
                val a = (0.28f + 0.42f * absSin(phase + idx * 0.9f)).coerceIn(0.2f, 0.85f)
                drawCircle(
                    color = if (idx % 2 == 0) starDotIris.copy(alpha = a)
                    else starDotFoam.copy(alpha = a),
                    radius = if (idx % 3 == 0) 3.2f else 2.2f,
                    center = pt
                )
            }
        }

        // 右侧吉祥物立绘 + 真 Alpha 羽化蒙版（DstIn），浅色用晨曦版、深色用夜幕版
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(226.dp)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.00f to Color.Transparent,
                            0.18f to Color.Black.copy(alpha = 0.25f),
                            0.44f to Color.Black.copy(alpha = 0.88f),
                            0.65f to Color.Black,
                            1.00f to Color.Black
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) {
            Image(
                painter = painterResource(if (isDark) R.drawable.mascot_portrait else R.drawable.mascot_portrait_light),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize()
            )
            // 底部轻微柔化过渡
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.72f to Color.Transparent,
                            1.0f to (if (isDark) Color(0x88171522) else Color(0x66F6EFF9))
                        )
                    )
            )
        }

        // 左侧编辑部排版内容（浅色深墨、深色亮白）
        val titleColor = if (isDark) Color.White else Palette.DawnText
        val greetColor = if (isDark) Palette.PineRose.copy(alpha = 0.92f) else Palette.DawnLove
        val subColor = if (isDark) Palette.PineSubtle else Palette.DawnSubtle
        val pillBg = if (isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.78f)
        val pillText = if (isDark) Palette.PineText else Palette.DawnText
        val trackBg = if (isDark) Color.White.copy(alpha = 0.12f) else Palette.DawnIris.copy(alpha = 0.16f)
        val ctaBg = if (isDark) Palette.PineIris else Palette.DawnIris
        val ctaFg = if (isDark) Palette.PineBase else Palette.DawnSurface

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val statusColor = when {
                    jobActive -> if (isDark) Palette.PineGold else Palette.DawnGold
                    online -> if (isDark) Palette.PineFoam else Palette.DawnFoam
                    else -> if (isDark) Palette.PineLove else Palette.DawnLove
                }
                val statusText = when {
                    jobActive && jobMax > 0 -> "生图中 ${(jobValue * 100 / jobMax).coerceIn(0, 100)}%"
                    jobActive -> "生图中…"
                    online -> "ComfyUI 在线"
                    else -> "网关未连接"
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(pillBg)
                        .border(0.5.dp, statusColor.copy(alpha = 0.35f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .alpha(if (online || jobActive) pulse else 0.9f)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        statusText,
                        style = MaterialTheme.typography.labelSmall.tnum(),
                        color = pillText
                    )
                }

                Text(
                    greeting,
                    style = MaterialTheme.typography.labelMedium,
                    color = greetColor
                )

                Text(
                    activeTitle,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = 22.sp,
                        lineHeight = 27.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(0.66f)
                )

                // 显存微遥测条
                if (vramTotal > 0 && vramUsed >= 0) {
                    val usedGb = vramUsed.toDouble() / (1024.0 * 1024.0 * 1024.0)
                    val totalGb = vramTotal.toDouble() / (1024.0 * 1024.0 * 1024.0)
                    Column(
                        modifier = Modifier.fillMaxWidth(0.54f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = if (isDark) Palette.PineFoam.copy(alpha = 0.85f) else Palette.DawnFoam,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                String.format(Locale.US, "显存 %.1f / %.0f GB", usedGb, totalGb),
                                style = MaterialTheme.typography.labelSmall.tnum(),
                                color = subColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.5.dp)
                                .clip(CircleShape)
                                .background(trackBg)
                        ) {
                            val animRatio by animateFloatAsState(vramRatio, tween(500), label = "vram")
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animRatio.coerceAtLeast(0.04f))
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(
                                        Brush.horizontalGradient(
                                            if (isDark) listOf(Palette.PineFoam, Palette.PineIris)
                                            else listOf(Palette.DawnFoam, Palette.DawnIris)
                                        )
                                    )
                            )
                        }
                    }
                }
            }

            // 主题自适应主按钮
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ctaBg,
                shadowElevation = if (isDark) 4.dp else 2.dp,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .pressScaleClickable(0.95f) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onContinue()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        if (hasActiveForm) "继续创作" else "开始创作",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = ctaFg
                    )
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = ctaFg,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

private fun absSin(v: Float): Float {
    val s = sin(v.toDouble()).toFloat()
    return if (s < 0f) -s else s
}

/* ---------------- 实时任务进度条 ---------------- */

@Composable
private fun LiveJobProgressCard(
    value: Int,
    max: Int,
    previewBitmap: android.graphics.Bitmap? = null,
    onClick: () -> Unit
) {
    val frac = if (max > 0) (value.toFloat() / max.toFloat()).coerceIn(0f, 1f) else 0.18f
    val animFrac by animateFloatAsState(frac, tween(280), label = "jobProg")
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap.asImageBitmap(),
                    contentDescription = "实时预览",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Palette.gold())
                    )
                    Text(
                        "正在生成作品…",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    if (max > 0) "$value / $max 步 · ${(frac * 100).toInt()}%" else "准备中",
                    style = MaterialTheme.typography.labelSmall.tnum(),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animFrac)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(MaterialTheme.colorScheme.primary, Palette.foam())
                            )
                        )
                )
            }
            }
        }
    }
}

/* ---------------- 最近作品胶片卡（内置一键「复用参数」） ---------------- */

@Composable
private fun RecentFilmCard(
    item: OutputItem,
    blur: Boolean,
    base: String,
    token: String,
    insecure: Boolean,
    onView: () -> Unit,
    onReuse: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var bmp by remember(item.path) { mutableStateOf<Bitmap2?>(null) }
    LaunchedEffect(item.path) {
        val b = Images.load(base, token, insecure, item.path, 360)
        if (b != null) bmp = Bitmap2(b)
    }
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .size(width = 132.dp, height = 182.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(Palette.cardBorder(alpha = 0.45f, width = 0.75.dp), shape)
            .pressScaleClickable(0.96f) { onView() }
    ) {
        FadeInBitmap(
            bmp = bmp,
            contentDescription = item.path,
            modifier = Modifier
                .fillMaxSize()
                .then(if (blur) Modifier.blur(18.dp) else Modifier),
            contentScale = ContentScale.Crop
        )

        // 底部柔和暗角遮罩，让操作胶囊清晰可读
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.52f to Color.Transparent,
                        1.0f to Color(0xCC161421)
                    )
                )
        )

        if (blur) {
            Surface(
                color = Palette.PineBase.copy(alpha = 0.72f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.align(Alignment.Center)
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
                    Text("NSFW", style = MaterialTheme.typography.labelSmall, color = Palette.PineText)
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (item.w > 0 && item.h > 0) {
                Text(
                    "${item.w}×${item.h}",
                    style = MaterialTheme.typography.labelSmall.tnum().copy(fontSize = 10.sp),
                    color = Color.White.copy(alpha = 0.78f)
                )
            }
            // 一键复用参数磨砂小按钮
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = Color.White.copy(alpha = 0.20f),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.32f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onReuse()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "用此图参数",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/* ---------------- 当前工作台卡 + Bento 矩阵 ---------------- */

@Composable
private fun ActiveWorkspaceCard(
    activeWf: WorkflowItem?,
    activeTitle: String,
    form: FormData?,
    workflowsCount: Int,
    onContinue: () -> Unit,
    onSwitch: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val displayTitle = activeTitle.ifBlank { activeWf?.name ?: "未选择工作流" }
    val modelShort = (activeWf?.model ?: "").ifBlank {
        form?.loaders?.firstOrNull()?.value?.substringBeforeLast('.') ?: ""
    }
    val loraCount = form?.loraManagers?.sumOf { lm -> lm.items.count { it.active } }
        ?.takeIf { it > 0 }
        ?: form?.loras?.size?.takeIf { it > 0 }
        ?: activeWf?.loraCount ?: 0

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = Palette.cardBorder(alpha = 0.42f, width = 0.75.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onContinue() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    if (workflowsCount == 0 && activeTitle.isBlank()) "首次同步工作流" else "当前工作台",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    if (workflowsCount == 0 && activeTitle.isBlank()) "还没有捕获到工作流" else displayTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = if (workflowsCount == 0 && activeTitle.isBlank()) {
                    "先在电脑 ComfyUI 跑一次任意文生图，再点右侧切换刷新"
                } else {
                    buildList {
                        if (modelShort.isNotBlank()) add(modelShort.take(20))
                        if (loraCount > 0) add("$loraCount LoRA")
                    }.joinToString(" · ")
                }
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.labelSmall.tnum(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .pressScaleClickable(0.94f) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSwitch()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Rounded.SwapHoriz,
                        contentDescription = "切换工作流",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        "切换",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun BentoFeatureCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    tintStart: Color,
    tintEnd: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .height(104.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .background(Brush.linearGradient(listOf(tintStart, tintEnd)))
            .border(Palette.cardBorder(alpha = 0.45f, width = 0.75.dp), shape)
            .pressScaleClickable(0.96f) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HomeUtilityPill(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = Palette.cardBorder(alpha = 0.38f, width = 0.75.dp),
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(12.dp))
            .pressScaleClickable(0.95f, enabled = enabled) { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

/** 轻量交错入场动效 */
@Composable
private fun StaggerBlock(index: Int, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (index > 0) delay(index * 45L)
        shown = true
    }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "stgA"
    )
    val dy by animateDpAsState(
        targetValue = if (shown) 0.dp else 14.dp,
        animationSpec = tween(280, easing = FastOutSlowInEasing),
        label = "stgY"
    )
    Box(
        modifier = Modifier
            .offset(y = dy)
            .alpha(alpha)
    ) {
        content()
    }
}

/* ---------------- 工作流切换半屏 Sheet（替代原一级工作流 Tab） ---------------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkflowPickerSheet(
    items: List<WorkflowItem>,
    selectedId: String,
    loading: Boolean,
    error: String,
    onOpen: (WorkflowItem) -> Unit,
    onRefresh: () -> Unit,
    onRename: (WorkflowItem, String) -> Unit,
    onDelete: (WorkflowItem) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .sheetScrollGuard()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("切换工作流", style = MaterialTheme.typography.titleMedium)
                    if (items.isNotEmpty()) {
                        Text(
                            "共 ${items.size} 套",
                            style = MaterialTheme.typography.labelSmall.tnum(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", modifier = Modifier.size(20.dp))
                }
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                WorkflowsScreen(
                    items = items,
                    selectedId = selectedId,
                    loading = loading,
                    error = error,
                    onOpen = { wf ->
                        onDismiss()
                        onOpen(wf)
                    },
                    onRefresh = onRefresh,
                    onRename = onRename,
                    onDelete = onDelete
                )
            }
        }
    }
}

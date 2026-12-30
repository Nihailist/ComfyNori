package com.fly.comfymobile.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 主题自适应扫光占位块（兼容 Rosé Pine Dawn 浅色与 Main 深色） */
@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    corner: Dp = 12.dp
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val progress by transition.animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1150),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep"
    )
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val hi = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .drawWithCache {
                val w = size.width
                val h = size.height
                val brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, hi, Color.Transparent),
                    start = Offset(w * progress - w, 0f),
                    end = Offset(w * progress, h * 0.35f),
                    tileMode = TileMode.Clamp
                )
                onDrawBehind {
                    drawRect(color = base, size = Size(w, h))
                    drawRect(brush = brush, size = Size(w, h))
                }
            }
    )
}

/** 工作流列表骨架 */
@Composable
fun WorkflowSkeleton(rows: Int = 6) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(rows) {
            Surface(
                modifier = Modifier.fillMaxWidth().height(72.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = Palette.cardBorder()
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ShimmerBox(Modifier.size(42.dp), 12.dp)
                    Column(
                        modifier = Modifier.weight(1f).padding(start = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        ShimmerBox(Modifier.fillMaxWidth(0.72f).height(14.dp), 6.dp)
                        ShimmerBox(Modifier.fillMaxWidth(0.42f).height(10.dp), 5.dp)
                    }
                }
            }
        }
    }
}

/** 参数页骨架 */
@Composable
fun ParamsSkeleton() {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(4) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = Palette.cardBorder()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ShimmerBox(Modifier.fillMaxWidth(0.5f).height(14.dp), 6.dp)
                    ShimmerBox(Modifier.fillMaxWidth(0.32f).height(10.dp), 5.dp)
                }
            }
        }
    }
}

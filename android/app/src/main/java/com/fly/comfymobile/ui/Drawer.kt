package com.fly.comfymobile.ui

import com.fly.comfymobile.BuildConfig
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.fly.comfymobile.R
import kotlinx.coroutines.delay

/** 由 AppShell 注入，点击任意 DrawerRow 时自动收起抽屉 */
val LocalCloseDrawer = compositionLocalOf<() -> Unit> { {} }

/** 抽屉里的一行：图标 + 文字，右侧可带状态胶囊，点击后自动关闭抽屉 */
@Composable
fun DrawerRow(
    icon: ImageVector,
    label: String,
    trailing: String = "",
    trailingTint: Color? = null,
    tint: Color? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    closeOnClick: Boolean = true,
    index: Int = 0,
    onClick: () -> Unit
) {
    val closeDrawer = LocalCloseDrawer.current
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(index * 22L)
        shown = true
    }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(180), label = "rowA")
    val dx by animateDpAsState(if (shown) 0.dp else (-12).dp, tween(200), label = "rowX")
    val rowAlpha = if (enabled) alpha else alpha * 0.42f

    Surface(
        modifier = Modifier
            .offset(x = dx)
            .alpha(rowAlpha)
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) {
                if (closeOnClick) closeDrawer()
                onClick()
            },
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = tint ?: if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).padding(start = 14.dp)
            )
            if (trailing.isNotBlank()) {
                val badgeColor = trailingTint ?: MaterialTheme.colorScheme.onSurfaceVariant
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeColor.copy(alpha = 0.13f)
                ) {
                    Text(
                        trailing,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

/** 分组标题 */
@Composable
fun DrawerGroup(title: String, first: Boolean = false) {
    if (!first) {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    }
    Text(
        title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
        modifier = Modifier.padding(
            start = 24.dp,
            top = if (first) 6.dp else 6.dp,
            bottom = 4.dp
        )
    )
}

/** 抽屉头部：卡片化品牌区 + 在线状态指示点 + 网关地址与版本 */
@Composable
fun DrawerHeader(
    online: Boolean,
    subtitle: String,
    hostLabel: String = "",
    versionLabel: String = ""
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 8.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = Palette.cardBorder()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = Palette.selectedBorder(alpha = 0.55f, width = 1.dp),
                    modifier = Modifier.size(46.dp)
                ) {
                    Image(
                        painter = painterResource(R.drawable.brand_avatar),
                        contentDescription = BuildConfig.APP_NAME,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
                    )
                }
                Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(BuildConfig.APP_NAME, style = MaterialTheme.typography.titleMedium)
                        if (versionLabel.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                versionLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        val statusColor = if (online) Palette.foam() else MaterialTheme.colorScheme.error
                        Box(
                            Modifier
                                .size(7.dp)
                                .background(statusColor, CircleShape)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (online) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            if (hostLabel.isNotBlank()) {
                Text(
                    hostLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    maxLines = 1,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

/** 常用图标（统一使用 Rounded 风格） */
object DrawerIcons {
    val Gallery = Icons.Rounded.Explore
    val Structure = Icons.Rounded.Hub
    val Switch = Icons.Rounded.SyncAlt
    val Settings = Icons.Rounded.Settings
    val Backend = Icons.Rounded.Dns
    val Web = Icons.Rounded.OpenInBrowser
    val Theme = Icons.Rounded.DarkMode
    val Refresh = Icons.Rounded.Refresh
    val Reconnect = Icons.Rounded.SyncAlt
    val Blur = Icons.Rounded.Visibility
    val BlurOff = Icons.Rounded.VisibilityOff
    val Clear = Icons.Rounded.DeleteSweep
}

package com.fly.comfymobile.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 当前是否处于深色主题 */
val LocalIsDarkTheme = staticCompositionLocalOf { true }

/**
 * Rosé Pine 主题系统
 * 浅色使用 Rosé Pine Dawn 令牌；深色使用同族 Rosé Pine Main。
 */
object Palette {

    // ---- Dawn（浅色）----
    val DawnBase = Color(0xFFFAF4ED)        // 背景
    val DawnSurface = Color(0xFFFFFAF3)     // 面板
    val DawnOverlay = Color(0xFFF2E9E1)     // 代码背景 / 次级卡片
    val DawnBorder = Color(0xFFDFDAD9)      // 边框
    val DawnText = Color(0xFF575279)        // 正文
    val DawnSubtle = Color(0xFF9893A5)      // 次要文字
    val DawnIris = Color(0xFF907AA9)        // 主强调色
    val DawnGold = Color(0xFFEA9D34)        // 警告 / 收藏 / 提示
    val DawnPine = Color(0xFF286983)        // 次强调色
    val DawnFoam = Color(0xFF56949F)        // 在线 / 成功状态
    val DawnRose = Color(0xFFD7827E)        // 第三强调色
    val DawnLove = Color(0xFFB4637A)        // 错误 / 危险

    // ---- Rosé Pine Main（深色）----
    val PineBase = Color(0xFF191724)
    val PineSurface = Color(0xFF1F1D2E)
    val PineOverlay = Color(0xFF26233A)
    val PineBorder = Color(0xFF403D52)
    val PineText = Color(0xFFE0DEF4)
    val PineSubtle = Color(0xFF908CAA)
    val PineIris = Color(0xFFC4A7E7)
    val PineGold = Color(0xFFF6C177)
    val PinePine = Color(0xFF31748F)
    val PineFoam = Color(0xFF9CCFD8)
    val PineRose = Color(0xFFEBBCBA)
    val PineLove = Color(0xFFEB6F92)

    val Light = lightColorScheme(
        primary = DawnIris,
        onPrimary = DawnSurface,
        primaryContainer = Color(0xFFEAE0F4),
        onPrimaryContainer = Color(0xFF3E2E54),
        secondary = DawnPine,
        onSecondary = DawnSurface,
        secondaryContainer = Color(0xFFD7E8F0),
        onSecondaryContainer = Color(0xFF143A4A),
        tertiary = DawnRose,
        onTertiary = DawnSurface,
        tertiaryContainer = Color(0xFFF9E2E0),
        onTertiaryContainer = Color(0xFF5C2B29),
        background = DawnBase,
        onBackground = DawnText,
        surface = DawnSurface,
        onSurface = DawnText,
        surfaceVariant = DawnOverlay,
        onSurfaceVariant = DawnSubtle,
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFFAF3),
        surfaceContainer = Color(0xFFF7EFE8),
        surfaceContainerHigh = Color(0xFFF2E9E1),
        surfaceContainerHighest = Color(0xFFEBE0D6),
        inverseSurface = PineSurface,
        inverseOnSurface = PineText,
        inversePrimary = PineIris,
        outline = Color(0xFFCECACD),
        outlineVariant = Color(0xFFE4DFDE),
        error = DawnLove,
        onError = DawnSurface,
        errorContainer = Color(0xFFF7DDE4),
        onErrorContainer = Color(0xFF591D30)
    )

    val Dark = darkColorScheme(
        primary = PineIris,
        onPrimary = PineBase,
        primaryContainer = Color(0xFF3B3357),
        onPrimaryContainer = Color(0xFFE9DCFF),
        secondary = PinePine,
        onSecondary = PineBase,
        secondaryContainer = Color(0xFF1E4658),
        onSecondaryContainer = Color(0xFFBCE6F7),
        tertiary = PineRose,
        onTertiary = PineBase,
        tertiaryContainer = Color(0xFF4C3536),
        onTertiaryContainer = Color(0xFFFFD9D7),
        background = PineBase,
        onBackground = PineText,
        surface = PineSurface,
        onSurface = PineText,
        surfaceVariant = PineOverlay,
        onSurfaceVariant = PineSubtle,
        surfaceContainerLowest = Color(0xFF14121D),
        surfaceContainerLow = Color(0xFF1F1D2E),
        surfaceContainer = Color(0xFF242136),
        surfaceContainerHigh = Color(0xFF2A273F),
        surfaceContainerHighest = Color(0xFF35314C),
        inverseSurface = DawnSurface,
        inverseOnSurface = DawnText,
        inversePrimary = DawnIris,
        outline = Color(0xFF524F67),
        outlineVariant = Color(0xFF333046),
        error = PineLove,
        onError = PineBase,
        errorContainer = Color(0xFF522334),
        onErrorContainer = Color(0xFFFFD9E2)
    )

    /** 语义金色（警告 / 星标 / 过期提示） */
    @Composable
    fun gold(dark: Boolean = LocalIsDarkTheme.current): Color =
        if (dark) PineGold else DawnGold

    /** 语义青色（在线 / 正常状态） */
    @Composable
    fun foam(dark: Boolean = LocalIsDarkTheme.current): Color =
        if (dark) PineFoam else DawnFoam

    /** 统一卡片细描边，确保浅色/深色下卡片边界清晰 */
    @Composable
    fun cardBorder(alpha: Float = 0.45f, width: Dp = 0.75.dp): BorderStroke =
        BorderStroke(width, MaterialTheme.colorScheme.outlineVariant.copy(alpha = alpha))

    /** 卡片内部极细分割线颜色 */
    @Composable
    fun hairline(alpha: Float = 0.55f): Color =
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = alpha)

    /** 选中态高亮描边 */
    @Composable
    fun selectedBorder(alpha: Float = 0.8f, width: Dp = 1.25.dp): BorderStroke =
        BorderStroke(width, MaterialTheme.colorScheme.primary.copy(alpha = alpha))
}

/** 等宽数字修饰：防止滑块或计数器变动时数字左右抖动 */
fun TextStyle.tnum(): TextStyle = copy(fontFeatureSettings = "tnum")

val ComfyTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp
    )
)

val ComfyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ComfyTheme(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalIsDarkTheme provides dark) {
        MaterialTheme(
            colorScheme = if (dark) Palette.Dark else Palette.Light,
            typography = ComfyTypography,
            shapes = ComfyShapes
        ) {
            content()
        }
    }
}

package org.wepo2021.office.designsystem.token

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 颜色角色。三个视觉方向共用同一套角色名，这里只保留已定稿的「维科版画」取值。
 * 取色来源见 DESIGN.md 1.1，禁止在业务代码里写死色值。
 */
@Immutable
data class WeColors(
    val canvas: Color,
    val page: Color,
    val surface: Color,
    val surfaceSunken: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val line: Color,
    val sand: Color,
    val header: Color,
    val headerInk: Color,
    val accent: Color,
    val accentInk: Color,
    val accentSoft: Color,
    val blue: Color,
    val danger: Color,
    val glass: Color,
    val glassEdge: Color,
    val glassLine: Color,
    val isDark: Boolean,
)

val WeLightColors = WeColors(
    canvas = Color(0xFF1F382E),
    page = Color(0xFFF0EBDE),
    surface = Color(0xFFFDFAF2),
    surfaceSunken = Color(0xFFE5DECC),
    ink = Color(0xFF1B2A24),
    ink2 = Color(0xFF4D6056),
    ink3 = Color(0xFF74847A),
    line = Color(0xFFCBBE9E),
    sand = Color(0xFFC9A45E),
    header = Color(0xFF264438),
    headerInk = Color(0xFFF8F2E3),
    accent = Color(0xFF2A483A),
    accentInk = Color(0xFFF8F3E5),
    accentSoft = Color(0xFFE3DAC1),
    blue = Color(0xFF5B82A0),
    danger = Color(0xFFA23D32),
    glass = Color(0xEBFDFAF2),
    glassEdge = Color(0xE6FFFFFF),
    glassLine = Color(0x3322302A),
    isDark = false,
)

val WeDarkColors = WeColors(
    canvas = Color(0xFF0A120F),
    page = Color(0xFF121D19),
    surface = Color(0xFF1B2922),
    surfaceSunken = Color(0xFF0F1915),
    ink = Color(0xFFF0EADB),
    ink2 = Color(0xFFB1BEB4),
    ink3 = Color(0xFF8FA096),
    line = Color(0xFF3B4D41),
    sand = Color(0xFFD2BC8A),
    header = Color(0xFF0D1814),
    headerInk = Color(0xFFF2ECDD),
    accent = Color(0xFFA8C9B2),
    accentInk = Color(0xFF0E1D16),
    accentSoft = Color(0xFF21342A),
    blue = Color(0xFF8FB0C4),
    danger = Color(0xFFD68D82),
    glass = Color(0xE016221C),
    glassEdge = Color(0x2EFFFFFF),
    glassLine = Color(0x26FFFFFF),
    isDark = true,
)

/** 字阶：中文走系统 sans，拉丁与数字优先 Inter（随包内置，OFL）。 */
@Immutable
data class WeTypography(
    val largeTitle: TextStyle,
    val title1: TextStyle,
    val title2: TextStyle,
    val title3: TextStyle,
    val headline: TextStyle,
    val body: TextStyle,
    val callout: TextStyle,
    val subhead: TextStyle,
    val footnote: TextStyle,
    val caption1: TextStyle,
    val caption2: TextStyle,
    val wordmark: TextStyle,
)

private val cnFamily = FontFamily.Default
private val latinFamily = FontFamily.Default

private fun style(size: Number, line: Number, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = cnFamily,
    fontSize = size.toFloat().sp,
    lineHeight = line.toFloat().sp,
    fontWeight = weight,
)

val WeType = WeTypography(
    largeTitle = TextStyle(
        fontFamily = cnFamily,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    title1 = style(24, 30, FontWeight.Bold),
    title2 = style(20, 26, FontWeight.SemiBold),
    title3 = style(18, 24, FontWeight.SemiBold),
    headline = style(16, 22, FontWeight.SemiBold),
    body = style(16, 23),
    callout = style(15, 20),
    subhead = style(14, 19),
    footnote = style(12.5f, 17),
    caption1 = style(11.5f, 15),
    caption2 = style(10.5f, 13, FontWeight.Medium),
    wordmark = style(11, 14, FontWeight.SemiBold).copy(letterSpacing = 2.2.sp),
)

/** 间距梯度，只允许取这些值。 */
object WeSpace {
    val xxs: Dp = 2.dp
    val xs: Dp = 4.dp
    val s: Dp = 8.dp
    val m: Dp = 12.dp
    val l: Dp = 16.dp
    val xl: Dp = 20.dp
    val xxl: Dp = 24.dp
    val xxxl: Dp = 32.dp
    val huge: Dp = 40.dp

    /** 触控热区下限 */
    val touch: Dp = 44.dp

    /** 整屏画框留白 */
    val frame: Dp = 10.dp

    /** 宽屏正文最大可读宽度 */
    val readable: Dp = 700.dp

    /** 列表-详情左侧栏宽度 */
    val listPane: Dp = 340.dp
}

object WeRadius {
    val r8: Dp = 8.dp
    val r10: Dp = 10.dp
    val r12: Dp = 12.dp
    val r16: Dp = 16.dp
    val r22: Dp = 22.dp
    val r28: Dp = 28.dp
    val capsule: Dp = 999.dp
}

/** 动效参数：可打断弹簧为主，禁止长驻动画器。 */
@Immutable
data class WeMotion(
    val reduceMotion: Boolean,
    val pressScale: Float = 0.97f,
    val pressOverlay: Float = 0.08f,
    val fastMs: Int = 120,
    val baseMs: Int = 200,
    val enterMs: Int = 320,
    val exitMs: Int = 220,
    val springDamping: Float = 0.82f,
    val springStiffness: Float = 380f,
) {
    val scaleOrNull: Float? get() = if (reduceMotion) null else pressScale
}

/** 版画装饰开关：设置里可关闭纹样。 */
@Immutable
data class WeDecor(
    val pictures: Boolean = true,
    val grain: Boolean = true,
    val arcs: Boolean = true,
) {
    val enabled: Boolean get() = pictures || grain || arcs
}

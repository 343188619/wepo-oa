package org.wepo2021.office.designsystem.material

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import org.wepo2021.office.designsystem.R
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import org.wepo2021.office.designsystem.theme.WeTheme
import kotlin.math.cos
import kotlin.math.sin

/** 页头装饰图形：每个页面按标题匹配不同的主题图形，不再所有页面共用同一张主视觉图。 */
internal enum class HeaderGlyph {
    Chat, People, Grid, Globe, User, Folder, Doc, Check, Calendar, Clock, Spark, Shield, Chart, Bell, Lock, Star, Compass,
}

/** 页面页头主题：专属图形 + 英文索引小标 + 双强调色。 */
internal data class HeaderTheme(
    val glyph: HeaderGlyph,
    val kicker: String,
    val accentA: Color,
    val accentB: Color,
)

/** 按标题匹配页面专属主题（中英文标题均可）。 */
internal fun headerThemeFor(title: String): HeaderTheme {
    val t = title.trim()
    fun has(vararg kw: String) = kw.any { t.contains(it, ignoreCase = true) }
    val sand = Color(0xFFD9B36C)
    val mint = Color(0xFF8FD8C1)
    val sky = Color(0xFF93C8EA)
    val amber = Color(0xFFEBC17A)
    val rose = Color(0xFFE2A8A8)
    val violet = Color(0xFFBDB0EA)
    return when {
        has("消息", "聊天", "Message", "Chat") -> HeaderTheme(HeaderGlyph.Chat, "WEPO · MESSAGES", Color(0xFF1C4B45), sand)
        has("通讯录", "群成员", "好友", "新建群聊", "Contact", "Member", "Group") -> HeaderTheme(HeaderGlyph.People, "WEPO · CONTACTS", Color(0xFF1E4E58), mint)
        has("工作台", "Workbench") -> HeaderTheme(HeaderGlyph.Grid, "WEPO · WORKSPACE", Color(0xFF2A4A3E), amber)
        has("全球加速", "加速", "Boost", "Accel") -> HeaderTheme(HeaderGlyph.Globe, "WEPO · GLOBAL", Color(0xFF1B3F5C), sky)
        has("我的", "编辑资料", "资料", "Profile") -> HeaderTheme(HeaderGlyph.User, "WEPO · PROFILE", Color(0xFF2E4A44), sand)
        has("云盘", "Drive") -> HeaderTheme(HeaderGlyph.Folder, "WEPO · CLOUD", Color(0xFF224A5A), mint)
        has("公文", "Document") -> HeaderTheme(HeaderGlyph.Doc, "WEPO · DOCUMENTS", Color(0xFF3A4736), amber)
        has("审批", "Approval") -> HeaderTheme(HeaderGlyph.Check, "WEPO · APPROVALS", Color(0xFF2B4A46), mint)
        has("日程", "待办", "Schedule") -> HeaderTheme(HeaderGlyph.Calendar, "WEPO · SCHEDULE", Color(0xFF34465A), sky)
        has("考勤", "Attendance") -> HeaderTheme(HeaderGlyph.Clock, "WEPO · ATTENDANCE", Color(0xFF2F5048), amber)
        has("朋友圈", "动态", "Moment") -> HeaderTheme(HeaderGlyph.Spark, "WEPO · MOMENTS", Color(0xFF3C4955), rose)
        has("会议", "通话", "Meeting") -> HeaderTheme(HeaderGlyph.Compass, "WEPO · MEETINGS", Color(0xFF2C4658), sky)
        has("群管理", "管理", "Admin") -> HeaderTheme(HeaderGlyph.Chart, "WEPO · ADMIN", Color(0xFF2A4148), sand)
        has("人事", "People Center", "HR") -> HeaderTheme(HeaderGlyph.People, "WEPO · PEOPLE", Color(0xFF274A4B), mint)
        has("通知", "公告", "Notice", "Notification") -> HeaderTheme(HeaderGlyph.Bell, "WEPO · NOTICES", Color(0xFF374A42), amber)
        has("搜索", "Search") -> HeaderTheme(HeaderGlyph.Compass, "WEPO · SEARCH", Color(0xFF2A4850), sand)
        has("安全", "加密", "隐私", "登录设备", "Security") -> HeaderTheme(HeaderGlyph.Lock, "WEPO · SECURITY", Color(0xFF2A4646), mint)
        has("关于", "协议", "条款", "About") -> HeaderTheme(HeaderGlyph.Star, "WEPO · ABOUT", Color(0xFF3A4A44), sand)
        has("设置", "通用", "外观", "提醒", "背景", "Setting") -> HeaderTheme(HeaderGlyph.User, "WEPO · SETTINGS", Color(0xFF2C4648), violet)
        has("群", "Group management") -> HeaderTheme(HeaderGlyph.Shield, "WEPO · GROUP", Color(0xFF2C4A46), mint)
        else -> HeaderTheme(HeaderGlyph.Spark, "WEPO · OFFICE", Color(0xFF284A44), sand)
    }
}

/**
 * 新版页头装饰绘制：
 * 每页统一叠入 WEPO 全球治理主视觉图（维科生态协会/全球治理图，作为所有页面共通的 WEPO 品牌元素），
 * 再叠加每页专属的主题色渐变、主题光晕、斜向流光、点阵、同心轨道与专属矢量徽记，
 * 做到「页面元素各不相同，但都体现统一的 WEPO 元素」。
 */
@Composable
internal fun HeaderArtwork(
    theme: HeaderTheme,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val decor = WeTheme.decor
    val grain = if (decor.grain) rememberGrainBrush() else null
    val showArt = decor.pictures
    Box(modifier) {
        // 0. 统一的 WEPO 全球治理主视觉图：铺在右侧区域，左侧叠深色保证标题可读
        if (showArt) {
            Image(
                painter = painterResource(R.drawable.wepo_vision),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = androidx.compose.ui.BiasAlignment(0.60f, -0.16f),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.78f },
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // 1. 主题色遮罩渐变：左侧深色保障标题清晰，右侧透明让 WEPO 全球治理图透出，每页主题色不同
            drawRect(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0f to lerp(colors.header, theme.accentA, 0.46f).copy(alpha = 0.97f),
                        0.34f to lerp(colors.header, theme.accentA, 0.34f).copy(alpha = 0.90f),
                        0.64f to lerp(colors.header, theme.accentA, 0.26f).copy(alpha = 0.56f),
                        0.86f to colors.header.copy(alpha = 0.26f),
                        1f to colors.header.copy(alpha = 0.14f),
                    ),
                ),
            )
            // 底部向纸面颜色过渡，避免生硬截断
            drawRect(
                brush = Brush.verticalGradient(
                    0.72f to Color.Transparent,
                    1f to colors.canvas.copy(alpha = 0.92f),
                    startY = 0f,
                    endY = h,
                ),
            )
            // 2. 右侧主光晕
            val cx = w * 0.83f
            val cy = h * 0.55f
            val glowR = w * 0.48f
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(theme.accentB.copy(alpha = 0.26f), theme.accentA.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = glowR,
                ),
                radius = glowR,
                center = Offset(cx, cy),
            )
            if (showArt) {
            // 3. 斜向流光带
            val band1 = Path().apply {
                moveTo(-w * 0.04f, h * 0.96f)
                cubicTo(w * 0.24f, h * 0.52f, w * 0.56f, h * 0.80f, w * 1.04f, h * 0.06f)
            }
            drawPath(band1, color = theme.accentB.copy(alpha = 0.16f), style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round))
            val band2 = Path().apply {
                moveTo(-w * 0.04f, h * 1.10f)
                cubicTo(w * 0.28f, h * 0.64f, w * 0.62f, h * 0.92f, w * 1.04f, h * 0.22f)
            }
            drawPath(band2, color = theme.accentB.copy(alpha = 0.08f), style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round))
            // 4. 左侧点阵纹理
            val step = 24.dp.toPx()
            val dotR = 1.05.dp.toPx()
            var dx = w * 0.05f
            val maxX = w * 0.48f
            while (dx < maxX) {
                var dy = h * 0.30f
                while (dy < h * 0.86f) {
                    drawCircle(color = colors.headerInk.copy(alpha = 0.09f), radius = dotR, center = Offset(dx, dy))
                    dy += step
                }
                dx += step
            }
            // 5. 右侧倾斜平行线
            for (k in 0..3) {
                val off = k * 10.dp.toPx()
                drawLine(
                    color = colors.headerInk.copy(alpha = 0.055f),
                    start = Offset(w * 0.60f + off, h),
                    end = Offset(w * 0.97f + off, h * 0.04f),
                    strokeWidth = 1f,
                )
            }
            // 6. 同心轨道环与卫星点
            val rr = 46.dp.toPx()
            val rings = listOf(rr to 0.28f, rr * 1.45f to 0.17f, rr * 1.95f to 0.09f)
            rings.forEachIndexed { index, (radius, alpha) ->
                drawCircle(
                    color = theme.accentB.copy(alpha = alpha),
                    radius = radius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx()),
                )
                if (index < 2) {
                    val angle = (-0.75f + 1.5f * index)
                    drawCircle(
                        color = theme.accentB.copy(alpha = 0.85f),
                        radius = 2.6.dp.toPx(),
                        center = Offset(cx + cos(angle) * radius, cy + sin(angle) * radius),
                    )
                }
            }
            // 7. 主题徽章底盘 + 专属图形
            val badgeR = 37.dp.toPx()
            drawCircle(color = colors.header.copy(alpha = 0.74f), radius = badgeR, center = Offset(cx, cy))
            drawCircle(
                color = theme.accentB.copy(alpha = 0.78f),
                radius = badgeR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.4.dp.toPx()),
            )
            drawCircle(
                color = colors.headerInk.copy(alpha = 0.26f),
                radius = badgeR - 5.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx()),
            )
            drawHeaderGlyph(theme.glyph, Offset(cx, cy), 17.dp.toPx(), theme.accentB)
            // 8. 左侧大号底纹文字装饰（WEPO 字母水印）
            // 用细长斜线勾勒，避免与标题抢视觉
            val p = Path().apply {
                moveTo(w * 0.03f, h * 0.12f)
                lineTo(w * 0.14f, h * 0.12f)
                lineTo(w * 0.08f, h * 0.24f)
            }
            drawPath(p, color = colors.headerInk.copy(alpha = 0.10f), style = Stroke(width = 1.2.dp.toPx(), join = StrokeJoin.Round))
        }
            grain?.let { drawRect(brush = it, alpha = 0.05f) }
        }
    }
}

/** 逐页专属矢量图形（以徽章中心 c 为原点、s 为尺寸单位绘制）。 */
private fun DrawScope.drawHeaderGlyph(glyph: HeaderGlyph, c: Offset, s: Float, color: Color) {
    val sw = 2.dp.toPx()
    val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun p(x: Float, y: Float) = Offset(c.x + x * s, c.y + y * s)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(color, p(x1, y1), p(x2, y2), sw, StrokeCap.Round)
    fun circle(x: Float, y: Float, r: Float, fill: Boolean = false) {
        if (fill) drawCircle(color, r * s, p(x, y)) else drawCircle(color, r * s, p(x, y), style = stroke)
    }
    fun roundRect(x: Float, y: Float, w: Float, h: Float, r: Float = 0.16f, fill: Boolean = false) {
        val topLeft = Offset(c.x + (x - w / 2f) * s, c.y + (y - h / 2f) * s)
        val sz = Size(w * s, h * s)
        val cr = CornerRadius(r * s, r * s)
        if (fill) drawRoundRect(color, topLeft, sz, cr) else drawRoundRect(color, topLeft, sz, cr, style = stroke)
    }
    fun arc(x: Float, y: Float, w: Float, h: Float, start: Float, sweep: Float) {
        drawArc(
            color = color,
            startAngle = start,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(c.x + (x - w / 2f) * s, c.y + (y - h / 2f) * s),
            size = Size(w * s, h * s),
            style = stroke,
        )
    }
    when (glyph) {
        HeaderGlyph.Chat -> {
            roundRect(0f, -0.10f, 1.62f, 1.06f, 0.34f)
            val tail = Path().apply {
                moveTo(c.x - s * 0.48f, c.y + s * 0.42f)
                lineTo(c.x - s * 0.70f, c.y + s * 0.74f)
                lineTo(c.x - s * 0.16f, c.y + s * 0.44f)
            }
            drawPath(tail, color, style = stroke)
            circle(-0.42f, -0.10f, 0.085f, fill = true)
            circle(0f, -0.10f, 0.085f, fill = true)
            circle(0.42f, -0.10f, 0.085f, fill = true)
        }
        HeaderGlyph.People -> {
            circle(0f, -0.40f, 0.30f)
            arc(0f, 0.60f, 1.22f, 1.0f, 200f, 140f)
            circle(-0.74f, -0.16f, 0.19f)
            circle(0.74f, -0.16f, 0.19f)
        }
        HeaderGlyph.Grid -> {
            roundRect(-0.36f, -0.36f, 0.62f, 0.62f, 0.12f)
            roundRect(0.38f, -0.36f, 0.62f, 0.62f, 0.12f)
            roundRect(-0.36f, 0.38f, 0.62f, 0.62f, 0.12f)
            roundRect(0.38f, 0.38f, 0.62f, 0.62f, 0.12f)
        }
        HeaderGlyph.Globe -> {
            circle(0f, 0f, 0.86f)
            line(0f, -0.86f, 0f, 0.86f)
            line(-0.76f, -0.34f, 0.76f, -0.34f)
            line(-0.76f, 0.34f, 0.76f, 0.34f)
            arc(0f, 0f, 0.86f, 1.72f, 0f, 360f)
        }
        HeaderGlyph.User -> {
            circle(0f, -0.36f, 0.34f)
            arc(0f, 0.64f, 1.36f, 1.04f, 195f, 150f)
        }
        HeaderGlyph.Folder -> {
            val path = Path().apply {
                moveTo(c.x - s * 0.82f, c.y - s * 0.28f)
                lineTo(c.x - s * 0.82f, c.y - s * 0.56f)
                lineTo(c.x - s * 0.30f, c.y - s * 0.56f)
                lineTo(c.x - s * 0.12f, c.y - s * 0.36f)
                lineTo(c.x + s * 0.82f, c.y - s * 0.36f)
                lineTo(c.x + s * 0.82f, c.y + s * 0.58f)
                lineTo(c.x - s * 0.82f, c.y + s * 0.58f)
                close()
            }
            drawPath(path, color, style = stroke)
            line(-0.52f, 0.16f, 0.52f, 0.16f)
        }
        HeaderGlyph.Doc -> {
            roundRect(0f, 0f, 1.16f, 1.5f, 0.18f)
            line(-0.32f, -0.30f, 0.32f, -0.30f)
            line(-0.32f, 0.02f, 0.32f, 0.02f)
            line(-0.32f, 0.34f, 0.10f, 0.34f)
        }
        HeaderGlyph.Check -> {
            circle(0f, 0f, 0.86f)
            val path = Path().apply {
                moveTo(c.x - s * 0.36f, c.y + s * 0.02f)
                lineTo(c.x - s * 0.10f, c.y + s * 0.28f)
                lineTo(c.x + s * 0.42f, c.y - s * 0.28f)
            }
            drawPath(path, color, style = stroke)
        }
        HeaderGlyph.Calendar -> {
            roundRect(0f, 0.06f, 1.48f, 1.28f, 0.20f)
            line(-0.74f, -0.32f, 0.74f, -0.32f)
            line(-0.40f, -0.70f, -0.40f, -0.46f)
            line(0.40f, -0.70f, 0.40f, -0.46f)
            circle(-0.34f, 0.24f, 0.09f, fill = true)
            circle(0.06f, 0.24f, 0.09f, fill = true)
            circle(0.46f, 0.24f, 0.09f, fill = true)
        }
        HeaderGlyph.Clock -> {
            circle(0f, 0f, 0.86f)
            line(0f, -0.02f, 0f, -0.52f)
            line(0f, -0.02f, 0.40f, 0.20f)
            circle(0f, 0f, 0.07f, fill = true)
        }
        HeaderGlyph.Spark -> {
            val path = Path().apply {
                moveTo(c.x, c.y - s * 0.92f)
                cubicTo(c.x + s * 0.12f, c.y - s * 0.28f, c.x + s * 0.28f, c.y - s * 0.12f, c.x + s * 0.92f, c.y)
                cubicTo(c.x + s * 0.28f, c.y + s * 0.12f, c.x + s * 0.12f, c.y + s * 0.28f, c.x, c.y + s * 0.92f)
                cubicTo(c.x - s * 0.12f, c.y + s * 0.28f, c.x - s * 0.28f, c.y + s * 0.12f, c.x - s * 0.92f, c.y)
                cubicTo(c.x - s * 0.28f, c.y - s * 0.12f, c.x - s * 0.12f, c.y - s * 0.28f, c.x, c.y - s * 0.92f)
                close()
            }
            drawPath(path, color, style = stroke)
        }
        HeaderGlyph.Shield -> {
            val path = Path().apply {
                moveTo(c.x, c.y - s * 0.90f)
                lineTo(c.x + s * 0.72f, c.y - s * 0.56f)
                cubicTo(c.x + s * 0.72f, c.y + s * 0.34f, c.x + s * 0.24f, c.y + s * 0.74f, c.x, c.y + s * 0.94f)
                cubicTo(c.x - s * 0.24f, c.y + s * 0.74f, c.x - s * 0.72f, c.y + s * 0.34f, c.x - s * 0.72f, c.y - s * 0.56f)
                close()
            }
            drawPath(path, color, style = stroke)
            line(-0.26f, 0.02f, -0.04f, 0.24f)
            line(-0.04f, 0.24f, 0.32f, -0.20f)
        }
        HeaderGlyph.Chart -> {
            roundRect(-0.58f, 0.28f, 0.34f, 0.72f, 0.10f)
            roundRect(0f, -0.06f, 0.34f, 1.38f, 0.10f)
            roundRect(0.58f, 0.12f, 0.34f, 1.04f, 0.10f)
            line(-0.72f, 0.78f, 0.86f, -0.78f)
        }
        HeaderGlyph.Bell -> {
            val path = Path().apply {
                moveTo(c.x - s * 0.62f, c.y + s * 0.40f)
                cubicTo(c.x - s * 0.34f, c.y + s * 0.10f, c.x - s * 0.46f, c.y - s * 0.76f, c.x, c.y - s * 0.76f)
                cubicTo(c.x + s * 0.46f, c.y - s * 0.76f, c.x + s * 0.34f, c.y + s * 0.10f, c.x + s * 0.62f, c.y + s * 0.40f)
                close()
            }
            drawPath(path, color, style = stroke)
            line(-0.72f, 0.44f, 0.72f, 0.44f)
            circle(0f, 0.68f, 0.16f)
        }
        HeaderGlyph.Lock -> {
            roundRect(0f, 0.24f, 1.28f, 1.02f, 0.20f)
            arc(0f, -0.32f, 0.84f, 1.12f, 180f, 180f)
            circle(0f, 0.24f, 0.12f, fill = true)
            line(0f, 0.30f, 0f, 0.50f)
        }
        HeaderGlyph.Star -> {
            val path = Path()
            for (i in 0..9) {
                val r = if (i % 2 == 0) 0.92f else 0.40f
                val a = -Math.PI / 2 + i * Math.PI / 5
                val pt = Offset(c.x + (cos(a) * r * s).toFloat(), c.y + (sin(a) * r * s).toFloat())
                if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            path.close()
            drawPath(path, color, style = stroke)
        }
        HeaderGlyph.Compass -> {
            circle(0f, 0f, 0.86f)
            val needle = Path().apply {
                moveTo(c.x + s * 0.46f, c.y - s * 0.54f)
                lineTo(c.x + s * 0.12f, c.y + s * 0.12f)
                lineTo(c.x - s * 0.46f, c.y + s * 0.54f)
                lineTo(c.x - s * 0.12f, c.y - s * 0.12f)
                close()
            }
            drawPath(needle, color, style = stroke)
            circle(0f, 0f, 0.07f, fill = true)
        }
    }
}

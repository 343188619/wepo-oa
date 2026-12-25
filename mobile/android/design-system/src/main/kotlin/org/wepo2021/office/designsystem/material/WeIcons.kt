package org.wepo2021.office.designsystem.material

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.wepo2021.office.designsystem.theme.WeTheme
import androidx.compose.foundation.layout.size as sizeModifier

/**
 * 自绘图标集（1.7 描边、24×24 网格），不复用 Material 图标外观，也不使用 SF Symbols。
 */
private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
            strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
        ) { block() }
    }.build()

/** 四参数曲线：内部转成二次贝塞尔，图标路径写起来更短。 */
private fun PathBuilder.curveTo(x1: Float, y1: Float, x2: Float, y2: Float) {
    quadTo(x1, y1, x2, y2)
}

/** 生成对称齿轮轮廓：每个齿由齿根 → 齿顶 → 齿顶 → 齿根 四段直线组成，圆角连接由描边风格负责。 */
private fun PathBuilder.gear(
    cx: Float,
    cy: Float,
    teeth: Int,
    rRoot: Float,
    rTip: Float,
    tipHalfDeg: Float,
    rootHalfDeg: Float,
) {
    val step = 360f / teeth
    for (i in 0 until teeth) {
        val center = -90f + i * step
        val a1 = Math.toRadians((center - rootHalfDeg).toDouble())
        val a2 = Math.toRadians((center - tipHalfDeg).toDouble())
        val a3 = Math.toRadians((center + tipHalfDeg).toDouble())
        val a4 = Math.toRadians((center + rootHalfDeg).toDouble())
        val p1x = cx + rRoot * kotlin.math.cos(a1).toFloat()
        val p1y = cy + rRoot * kotlin.math.sin(a1).toFloat()
        val p2x = cx + rTip * kotlin.math.cos(a2).toFloat()
        val p2y = cy + rTip * kotlin.math.sin(a2).toFloat()
        val p3x = cx + rTip * kotlin.math.cos(a3).toFloat()
        val p3y = cy + rTip * kotlin.math.sin(a3).toFloat()
        val p4x = cx + rRoot * kotlin.math.cos(a4).toFloat()
        val p4y = cy + rRoot * kotlin.math.sin(a4).toFloat()
        if (i == 0) moveTo(p1x, p1y) else lineTo(p1x, p1y)
        lineTo(p2x, p2y)
        lineTo(p3x, p3y)
        lineTo(p4x, p4y)
    }
    close()
}

private fun solidIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.Black)) { block() }
    }.build()

object WeIcons {
    val Back by lazy { icon("back") { moveTo(15f, 4.5f); lineTo(7.8f, 12f); lineTo(15f, 19.5f) } }
    val ChevronRight by lazy { icon("chevronRight") { moveTo(9.5f, 5f); lineTo(16.5f, 12f); lineTo(9.5f, 19f) } }
    val ChevronDown by lazy { icon("chevronDown") { moveTo(5.5f, 9f); lineTo(12f, 15.5f); lineTo(18.5f, 9f) } }
    val Close by lazy { icon("close") { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) } }
    val Check by lazy { icon("check") { moveTo(5f, 12.5f); lineTo(9.8f, 17.3f); lineTo(19f, 7f) } }
    val Search by lazy {
        icon("search") {
            moveTo(17.5f, 11f)
            curveTo(17.5f, 14.6f, 14.6f, 17.5f, 11f, 17.5f)
            curveTo(7.4f, 17.5f, 4.5f, 14.6f, 4.5f, 11f)
            curveTo(4.5f, 7.4f, 7.4f, 4.5f, 11f, 4.5f)
            curveTo(14.6f, 4.5f, 17.5f, 7.4f, 17.5f, 11f)
            close()
            moveTo(15.8f, 15.8f); lineTo(20f, 20f)
        }
    }
    val More by lazy {
        solidIcon("more") {
            moveTo(6f, 12f)
            curveTo(6f, 12.9f, 5.3f, 13.6f, 4.4f, 13.6f)
            curveTo(3.5f, 13.6f, 2.8f, 12.9f, 2.8f, 12f)
            curveTo(2.8f, 11.1f, 3.5f, 10.4f, 4.4f, 10.4f)
            curveTo(5.3f, 10.4f, 6f, 11.1f, 6f, 12f)
            close()
            moveTo(13.6f, 12f)
            curveTo(13.6f, 12.9f, 12.9f, 13.6f, 12f, 13.6f)
            curveTo(11.1f, 13.6f, 10.4f, 12.9f, 10.4f, 12f)
            curveTo(10.4f, 11.1f, 11.1f, 10.4f, 12f, 10.4f)
            curveTo(12.9f, 10.4f, 13.6f, 11.1f, 13.6f, 12f)
            close()
            moveTo(21.2f, 12f)
            curveTo(21.2f, 12.9f, 20.5f, 13.6f, 19.6f, 13.6f)
            curveTo(18.7f, 13.6f, 18f, 12.9f, 18f, 12f)
            curveTo(18f, 11.1f, 18.7f, 10.4f, 19.6f, 10.4f)
            curveTo(20.5f, 10.4f, 21.2f, 11.1f, 21.2f, 12f)
            close()
        }
    }
    val Plus by lazy { icon("plus") { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) } }
    val Send by lazy { icon("send") { moveTo(12f, 19.5f); lineTo(12f, 5f); moveTo(5.8f, 11f); lineTo(12f, 4.8f); lineTo(18.2f, 11f) } }
    val Chat by lazy {
        icon("chat") {
            moveTo(20f, 11.6f)
            curveTo(20f, 15.9f, 16.4f, 19.4f, 12f, 19.4f)
            curveTo(10.8f, 19.4f, 9.7f, 19.2f, 8.7f, 18.7f)
            lineTo(4.4f, 20.2f)
            lineTo(5.9f, 16.3f)
            curveTo(5.2f, 15f, 4.8f, 13.4f, 4.8f, 11.7f)
            curveTo(4.8f, 7.4f, 8.4f, 4f, 12.4f, 4f)
            curveTo(16.5f, 4f, 20f, 7.3f, 20f, 11.6f)
            close()
        }
    }
    val People by lazy {
        icon("people") {
            moveTo(12.2f, 8.4f)
            curveTo(12.2f, 10.2f, 10.8f, 11.6f, 9f, 11.6f)
            curveTo(7.2f, 11.6f, 5.8f, 10.2f, 5.8f, 8.4f)
            curveTo(5.8f, 6.6f, 7.2f, 5.2f, 9f, 5.2f)
            curveTo(10.8f, 5.2f, 12.2f, 6.6f, 12.2f, 8.4f)
            close()
            moveTo(3.2f, 19.2f)
            curveTo(3.7f, 16f, 6.1f, 14.1f, 9f, 14.1f)
            curveTo(11.9f, 14.1f, 14.3f, 16f, 14.8f, 19.2f)
            moveTo(15.6f, 5.6f)
            curveTo(17.1f, 6.1f, 18f, 7.2f, 18f, 8.6f)
            curveTo(18f, 10f, 17.1f, 11.1f, 15.6f, 11.6f)
            moveTo(17.4f, 14.4f)
            curveTo(19.4f, 15f, 20.5f, 16.6f, 20.8f, 19.2f)
        }
    }
    val Grid by lazy {
        icon("grid") {
            moveTo(4.5f, 5.5f); lineTo(10f, 5.5f); lineTo(10f, 11f); lineTo(4.5f, 11f); close()
            moveTo(14f, 5.5f); lineTo(19.5f, 5.5f); lineTo(19.5f, 11f); lineTo(14f, 11f); close()
            moveTo(4.5f, 14f); lineTo(10f, 14f); lineTo(10f, 19.5f); lineTo(4.5f, 19.5f); close()
            moveTo(14f, 14f); lineTo(19.5f, 14f); lineTo(19.5f, 19.5f); lineTo(14f, 19.5f); close()
        }
    }
    val Person by lazy {
        icon("person") {
            moveTo(15.6f, 8.4f)
            curveTo(15.6f, 10.4f, 14f, 12f, 12f, 12f)
            curveTo(10f, 12f, 8.4f, 10.4f, 8.4f, 8.4f)
            curveTo(8.4f, 6.4f, 10f, 4.8f, 12f, 4.8f)
            curveTo(14f, 4.8f, 15.6f, 6.4f, 15.6f, 8.4f)
            close()
            moveTo(4.8f, 20f)
            curveTo(5.4f, 16.5f, 8.1f, 14.6f, 12f, 14.6f)
            curveTo(15.9f, 14.6f, 18.6f, 16.5f, 19.2f, 20f)
        }
    }
    val Bell by lazy {
        icon("bell") {
            moveTo(6.4f, 16.4f)
            lineTo(6.4f, 10.8f)
            curveTo(6.4f, 7.6f, 8.9f, 5f, 12f, 5f)
            curveTo(15.1f, 5f, 17.6f, 7.6f, 17.6f, 10.8f)
            lineTo(17.6f, 16.4f)
            lineTo(19.2f, 18.2f)
            lineTo(4.8f, 18.2f)
            close()
            moveTo(10f, 20.6f)
            curveTo(10.5f, 21.4f, 11.2f, 21.8f, 12f, 21.8f)
            curveTo(12.8f, 21.8f, 13.5f, 21.4f, 14f, 20.6f)
        }
    }
    val Lock by lazy {
        icon("lock") {
            moveTo(6.5f, 10.8f); lineTo(17.5f, 10.8f); lineTo(17.5f, 19.5f); lineTo(6.5f, 19.5f); close()
            moveTo(9f, 10.8f); lineTo(9f, 8.2f)
            curveTo(9f, 6.4f, 10.3f, 5f, 12f, 5f)
            curveTo(13.7f, 5f, 15f, 6.4f, 15f, 8.2f)
            lineTo(15f, 10.8f)
        }
    }
    val Location by lazy {
        icon("location") {
            moveTo(12f, 21f)
            curveTo(12f, 21f, 18.5f, 15.2f, 18.5f, 10.5f)
            curveTo(18.5f, 6.9f, 15.6f, 4f, 12f, 4f)
            curveTo(8.4f, 4f, 5.5f, 6.9f, 5.5f, 10.5f)
            curveTo(5.5f, 15.2f, 12f, 21f, 12f, 21f)
            close()
            moveTo(14.2f, 10.4f)
            curveTo(14.2f, 11.6f, 13.2f, 12.6f, 12f, 12.6f)
            curveTo(10.8f, 12.6f, 9.8f, 11.6f, 9.8f, 10.4f)
            curveTo(9.8f, 9.2f, 10.8f, 8.2f, 12f, 8.2f)
            curveTo(13.2f, 8.2f, 14.2f, 9.2f, 14.2f, 10.4f)
            close()
        }
    }
    val Refresh by lazy {
        icon("refresh") {
            moveTo(19f, 12f)
            curveTo(19f, 15.9f, 15.9f, 19f, 12f, 19f)
            curveTo(8.1f, 19f, 5f, 15.9f, 5f, 12f)
            curveTo(5f, 8.1f, 8.1f, 5f, 12f, 5f)
            curveTo(14.2f, 5f, 16.1f, 6f, 17.4f, 7.5f)
            moveTo(17.6f, 4.4f); lineTo(17.6f, 8.2f); lineTo(13.8f, 8.2f)
        }
    }
    val LogOut by lazy {
        icon("logout") {
            moveTo(10f, 5.5f); lineTo(5.5f, 5.5f); lineTo(5.5f, 18.5f); lineTo(10f, 18.5f)
            moveTo(14f, 8f); lineTo(18f, 12f); lineTo(14f, 16f)
            moveTo(18f, 12f); lineTo(9f, 12f)
        }
    }
    val Image by lazy {
        icon("image") {
            moveTo(4.5f, 6f); lineTo(19.5f, 6f); lineTo(19.5f, 18f); lineTo(4.5f, 18f); close()
            moveTo(8.6f, 10.2f)
            curveTo(8.6f, 11.1f, 7.9f, 11.8f, 7f, 11.8f)
            curveTo(6.1f, 11.8f, 5.4f, 11.1f, 5.4f, 10.2f)
            curveTo(5.4f, 9.3f, 6.1f, 8.6f, 7f, 8.6f)
            curveTo(7.9f, 8.6f, 8.6f, 9.3f, 8.6f, 10.2f)
            close()
            moveTo(5.2f, 16.4f); lineTo(9.6f, 12.4f); lineTo(12.6f, 15.2f); lineTo(15.4f, 12.6f); lineTo(18.8f, 16f)
        }
    }
    val File by lazy {
        icon("file") {
            moveTo(6f, 4.5f); lineTo(14f, 4.5f); lineTo(18f, 8.5f); lineTo(18f, 19.5f); lineTo(6f, 19.5f); close()
            moveTo(14f, 4.5f); lineTo(14f, 8.5f); lineTo(18f, 8.5f)
        }
    }
    val Clock by lazy {
        icon("clock") {
            moveTo(20f, 12f)
            curveTo(20f, 16.4f, 16.4f, 20f, 12f, 20f)
            curveTo(7.6f, 20f, 4f, 16.4f, 4f, 12f)
            curveTo(4f, 7.6f, 7.6f, 4f, 12f, 4f)
            curveTo(16.4f, 4f, 20f, 7.6f, 20f, 12f)
            close()
            moveTo(12f, 7.4f); lineTo(12f, 12.2f); lineTo(15.4f, 14.2f)
        }
    }
    val Download by lazy {
        icon("download") {
            moveTo(12f, 4.5f); lineTo(12f, 15f)
            moveTo(7.8f, 11f); lineTo(12f, 15.2f); lineTo(16.2f, 11f)
            moveTo(5f, 19.5f); lineTo(19f, 19.5f)
        }
    }
    val Upload by lazy {
        icon("upload") {
            moveTo(12f, 15.5f); lineTo(12f, 4.5f)
            moveTo(7.8f, 8.7f); lineTo(12f, 4.5f); lineTo(16.2f, 8.7f)
            moveTo(5f, 19.5f); lineTo(19f, 19.5f)
        }
    }
    val Trash by lazy {
        icon("trash") {
            moveTo(5.5f, 7.5f); lineTo(18.5f, 7.5f)
            moveTo(9.5f, 7.5f); lineTo(9.5f, 5.2f); lineTo(14.5f, 5.2f); lineTo(14.5f, 7.5f)
            moveTo(7f, 7.5f); lineTo(8f, 19.5f); lineTo(16f, 19.5f); lineTo(17f, 7.5f)
        }
    }
    val Edit by lazy {
        icon("edit") {
            moveTo(5f, 19f); lineTo(5.8f, 15.2f); lineTo(15.6f, 5.4f); lineTo(18.6f, 8.4f); lineTo(8.8f, 18.2f); close()
        }
    }
    val Star by lazy {
        icon("star") {
            moveTo(12f, 4.4f); lineTo(14.4f, 9.4f); lineTo(19.6f, 10.1f); lineTo(15.8f, 13.8f)
            lineTo(16.8f, 19f); lineTo(12f, 16.4f); lineTo(7.2f, 19f); lineTo(8.2f, 13.8f); lineTo(4.4f, 10.1f); lineTo(9.6f, 9.4f)
            close()
        }
    }
    /** 置顶：图钉（顶部帽檐 + 收腰针身 + 平底帽沿 + 针尖），比原先的细箭头更直观。 */
    val Pin by lazy {
        icon("pin") {
            // 顶部帽檐
            moveTo(7.8f, 5f); lineTo(16.2f, 5f)
            moveTo(8.6f, 5f); lineTo(8.6f, 7f)
            moveTo(15.4f, 5f); lineTo(15.4f, 7f)
            // 针身收腰并向两侧展开成平底帽沿
            moveTo(9.4f, 7f); lineTo(9.4f, 9.4f)
            curveTo(9.4f, 11.3f, 7.7f, 12.5f, 6.3f, 13.2f)
            curveTo(5.4f, 13.6f, 5f, 14.3f, 5f, 15.1f)
            lineTo(5f, 15.9f)
            lineTo(19f, 15.9f)
            lineTo(19f, 15.1f)
            curveTo(19f, 14.3f, 18.6f, 13.6f, 17.7f, 13.2f)
            curveTo(16.3f, 12.5f, 14.6f, 11.3f, 14.6f, 9.4f)
            lineTo(14.6f, 7f)
            // 针尖
            moveTo(12f, 15.9f); lineTo(12f, 21f)
        }
    }
    /** 免打扰：完整铃铛 + 斜杠关闭标记。 */
    val Mute by lazy {
        icon("mute") {
            moveTo(6.6f, 15.8f); lineTo(6.6f, 10.8f)
            curveTo(6.6f, 8.2f, 8.2f, 6.3f, 10.4f, 5.5f)
            curveTo(10.7f, 4.7f, 11.3f, 4.2f, 12f, 4.2f)
            curveTo(12.8f, 4.2f, 13.5f, 4.8f, 13.8f, 5.7f)
            curveTo(15.8f, 6.7f, 17.4f, 8.5f, 17.4f, 10.8f)
            lineTo(17.4f, 15.4f)
            moveTo(6.6f, 15.8f); lineTo(4.9f, 17.9f); lineTo(19.1f, 17.9f); lineTo(17.4f, 15.8f)
            moveTo(10.2f, 20.5f)
            curveTo(10.6f, 21.3f, 11.3f, 21.7f, 12f, 21.7f)
            curveTo(12.7f, 21.7f, 13.4f, 21.3f, 13.8f, 20.5f)
            moveTo(4.2f, 4.2f); lineTo(19.8f, 19.8f)
        }
    }
    val Link by lazy {
        icon("link") {
            moveTo(10.2f, 13.8f)
            curveTo(11.4f, 15f, 13.4f, 15f, 14.6f, 13.8f)
            lineTo(17.6f, 10.8f)
            curveTo(18.8f, 9.6f, 18.8f, 7.6f, 17.6f, 6.4f)
            curveTo(16.4f, 5.2f, 14.4f, 5.2f, 13.2f, 6.4f)
            lineTo(12.4f, 7.2f)
            moveTo(13.8f, 10.2f)
            curveTo(12.6f, 9f, 10.6f, 9f, 9.4f, 10.2f)
            lineTo(6.4f, 13.2f)
            curveTo(5.2f, 14.4f, 5.2f, 16.4f, 6.4f, 17.6f)
            curveTo(7.6f, 18.8f, 9.6f, 18.8f, 10.8f, 17.6f)
            lineTo(11.6f, 16.8f)
        }
    }
    val Shield by lazy {
        icon("shield") {
            moveTo(12f, 4f)
            lineTo(19f, 6.6f)
            lineTo(19f, 12.4f)
            curveTo(19f, 16.4f, 16f, 19.2f, 12f, 20.4f)
            curveTo(8f, 19.2f, 5f, 16.4f, 5f, 12.4f)
            lineTo(5f, 6.6f)
            close()
            moveTo(9f, 11.8f); lineTo(11.4f, 14.2f); lineTo(15.2f, 9.6f)
        }
    }
    val Globe by lazy {
        icon("globe") {
            moveTo(20f, 12f)
            curveTo(20f, 16.4f, 16.4f, 20f, 12f, 20f)
            curveTo(7.6f, 20f, 4f, 16.4f, 4f, 12f)
            curveTo(4f, 7.6f, 7.6f, 4f, 12f, 4f)
            curveTo(16.4f, 4f, 20f, 7.6f, 20f, 12f)
            close()
            moveTo(4.4f, 9.6f); lineTo(19.6f, 9.6f)
            moveTo(4.4f, 14.4f); lineTo(19.6f, 14.4f)
            moveTo(12f, 4f)
            curveTo(14.4f, 6.6f, 15.4f, 9.2f, 15.4f, 12f)
            curveTo(15.4f, 14.8f, 14.4f, 17.4f, 12f, 20f)
            curveTo(9.6f, 17.4f, 8.6f, 14.8f, 8.6f, 12f)
            curveTo(8.6f, 9.2f, 9.6f, 6.6f, 12f, 4f)
        }
    }
    val Video by lazy {
        icon("video") {
            moveTo(4.5f, 7.5f); lineTo(13.5f, 7.5f); lineTo(13.5f, 16.5f); lineTo(4.5f, 16.5f); close()
            moveTo(13.5f, 11f); lineTo(19.5f, 8f); lineTo(19.5f, 16f); lineTo(13.5f, 13f)
        }
    }
    val Calendar by lazy {
        icon("calendar") {
            moveTo(4.5f, 6.5f); lineTo(19.5f, 6.5f); lineTo(19.5f, 19f); lineTo(4.5f, 19f); close()
            moveTo(4.5f, 10.5f); lineTo(19.5f, 10.5f)
            moveTo(8.5f, 4f); lineTo(8.5f, 7.5f)
            moveTo(15.5f, 4f); lineTo(15.5f, 7.5f)
        }
    }
    val Horn by lazy {
        icon("horn") {
            moveTo(4f, 10f); lineTo(8f, 10f); lineTo(14f, 6f); lineTo(14f, 18f); lineTo(8f, 14f); lineTo(4f, 14f); close()
            moveTo(16.5f, 9.4f)
            curveTo(17.6f, 10.2f, 18.2f, 11f, 18.2f, 12f)
            curveTo(18.2f, 13f, 17.6f, 13.8f, 16.5f, 14.6f)
        }
    }
    /** 设置：八齿齿轮 + 中心圆孔（此前只有两个同心圆，像录制按钮，难以辨认）。 */
    val Settings by lazy {
        icon("settings") {
            gear(12f, 12f, teeth = 8, rRoot = 6.5f, rTip = 9f, tipHalfDeg = 11f, rootHalfDeg = 16.5f)
            moveTo(14.4f, 12f)
            curveTo(14.4f, 13.3f, 13.3f, 14.4f, 12f, 14.4f)
            curveTo(10.7f, 14.4f, 9.6f, 13.3f, 9.6f, 12f)
            curveTo(9.6f, 10.7f, 10.7f, 9.6f, 12f, 9.6f)
            curveTo(13.3f, 9.6f, 14.4f, 10.7f, 14.4f, 12f)
            close()
        }
    }
    val Cloud by lazy {
        icon("cloud") {
            moveTo(7.5f, 18f)
            lineTo(17f, 18f)
            curveTo(19.2f, 18f, 20.6f, 16.5f, 20.6f, 14.6f)
            curveTo(20.6f, 12.7f, 19.2f, 11.2f, 17.2f, 11.2f)
            curveTo(16.9f, 8.6f, 14.8f, 6.8f, 12.2f, 6.8f)
            curveTo(9.5f, 6.8f, 7.3f, 8.8f, 7.1f, 11.4f)
            curveTo(5.2f, 11.7f, 3.8f, 13f, 3.8f, 14.8f)
            curveTo(3.8f, 16.6f, 5.4f, 18f, 7.5f, 18f)
            close()
        }
    }
    val Camera by lazy {
        icon("camera") {
            moveTo(4f, 8f); lineTo(8f, 8f); lineTo(9.6f, 6f); lineTo(14.4f, 6f); lineTo(16f, 8f); lineTo(20f, 8f)
            lineTo(20f, 18.5f); lineTo(4f, 18.5f); close()
            moveTo(15.2f, 13.2f)
            curveTo(15.2f, 15f, 13.8f, 16.4f, 12f, 16.4f)
            curveTo(10.2f, 16.4f, 8.8f, 15f, 8.8f, 13.2f)
            curveTo(8.8f, 11.4f, 10.2f, 10f, 12f, 10f)
            curveTo(13.8f, 10f, 15.2f, 11.4f, 15.2f, 13.2f)
            close()
        }
    }
    val Info by lazy {
        icon("info") {
            moveTo(20f, 12f)
            curveTo(20f, 16.4f, 16.4f, 20f, 12f, 20f)
            curveTo(7.6f, 20f, 4f, 16.4f, 4f, 12f)
            curveTo(4f, 7.6f, 7.6f, 4f, 12f, 4f)
            curveTo(16.4f, 4f, 20f, 7.6f, 20f, 12f)
            close()
            moveTo(12f, 11f); lineTo(12f, 16f)
            moveTo(12f, 8f); lineTo(12f, 8.2f)
        }
    }
    val WifiOff by lazy {
        icon("wifiOff") {
            moveTo(3.6f, 3.6f); lineTo(20.4f, 20.4f)
            moveTo(8f, 13.4f); curveTo(10.2f, 11.6f, 13.8f, 11.6f, 16f, 13.4f)
            moveTo(4.6f, 9.6f); curveTo(7.6f, 7f, 12f, 6.2f, 15.4f, 7.2f)
            moveTo(19.4f, 9.6f); curveTo(18.4f, 8.8f, 17.4f, 8.2f, 16.2f, 7.8f)
            moveTo(12f, 17.8f); lineTo(12f, 18f)
        }
    }
    val Play by lazy {
        solidIcon("play") {
            moveTo(8.2f, 5.2f); lineTo(19f, 12f); lineTo(8.2f, 18.8f); close()
        }
    }
    val Pause by lazy {
        solidIcon("pause") {
            moveTo(7f, 5f); lineTo(10.4f, 5f); lineTo(10.4f, 19f); lineTo(7f, 19f); close()
            moveTo(13.6f, 5f); lineTo(17f, 5f); lineTo(17f, 19f); lineTo(13.6f, 19f); close()
        }
    }
    val Volume by lazy {
        icon("volume") {
            moveTo(4f, 9.5f); lineTo(7.5f, 9.5f); lineTo(12f, 5.6f); lineTo(12f, 18.4f); lineTo(7.5f, 14.5f); lineTo(4f, 14.5f); close()
            moveTo(15f, 9f); curveTo(16.4f, 10f, 16.4f, 14f, 15f, 15f)
            moveTo(17.6f, 6.8f); curveTo(20f, 9f, 20f, 15f, 17.6f, 17.2f)
        }
    }
    /** DING 强提醒：带震动波纹的响铃，比原先的喇叭更直观。 */
    val Ding by lazy {
        icon("ding") {
            // 顶部挂环
            moveTo(12f, 4f); lineTo(12f, 6.6f)
            // 铃身
            moveTo(8f, 16.8f)
            lineTo(8f, 11.2f)
            curveTo(8f, 8.6f, 9.7f, 6.6f, 12f, 6.6f)
            curveTo(14.3f, 6.6f, 16f, 8.6f, 16f, 11.2f)
            lineTo(16f, 16.8f)
            lineTo(17.7f, 18.6f)
            lineTo(6.3f, 18.6f)
            close()
            // 铃舌
            moveTo(10.1f, 20.2f)
            curveTo(10.5f, 21f, 11.2f, 21.5f, 12f, 21.5f)
            curveTo(12.8f, 21.5f, 13.5f, 21f, 13.9f, 20.2f)
            // 两侧震动波纹
            moveTo(5.6f, 8.6f)
            curveTo(4.4f, 10.3f, 4.4f, 12.7f, 5.6f, 14.4f)
            moveTo(18.4f, 8.6f)
            curveTo(19.6f, 10.3f, 19.6f, 12.7f, 18.4f, 14.4f)
        }
    }
    /** 全屏输入：向左下与右上展开的双箭头。 */
    val Expand by lazy {
        icon("expand") {
            moveTo(14f, 4.5f); lineTo(19.5f, 4.5f); lineTo(19.5f, 10f)
            moveTo(19f, 5f); lineTo(13.4f, 10.6f)
            moveTo(10f, 19.5f); lineTo(4.5f, 19.5f); lineTo(4.5f, 14f)
            moveTo(5f, 19f); lineTo(10.6f, 13.4f)
        }
    }
    /** 电话听筒（语音通话 / 回电）。 */
    val Phone by lazy {
        icon("phone") {
            moveTo(6.8f, 3.5f); lineTo(9.6f, 3.5f); lineTo(11.1f, 7.4f); lineTo(9f, 9.2f)
            curveTo(9.8f, 11.8f, 12.2f, 14.2f, 14.8f, 15f); lineTo(16.6f, 12.9f); lineTo(20.5f, 14.4f); lineTo(20.5f, 17.2f)
            curveTo(20.5f, 18.6f, 19.5f, 19.7f, 18.1f, 18.8f)
            curveTo(10.3f, 17.5f, 6.5f, 13.7f, 5.2f, 5.9f); curveTo(4.7f, 4.5f, 5.6f, 3.5f, 6.8f, 3.5f); close()
        }
    }
}

@Composable
fun WeIcon(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = WeTheme.colors.ink,
) {
    val painter = rememberVectorPainter(icon)
    Image(
        painter = painter,
        contentDescription = contentDescription,
        colorFilter = ColorFilter.tint(tint),
        modifier = modifier
            .sizeModifier(size)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                },
            ),
    )
}

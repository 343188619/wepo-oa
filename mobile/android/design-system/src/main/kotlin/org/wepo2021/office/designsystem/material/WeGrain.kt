package org.wepo2021.office.designsystem.material

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.random.Random

/** 米纸颗粒：一次性生成 128×128 静态噪点并平铺，不参与逐帧重绘。 */
private val grainBitmap: ImageBitmap by lazy {
    val size = 128
    val pixels = IntArray(size * size)
    val rnd = Random(20261220)
    for (i in pixels.indices) {
        val v = rnd.nextInt(0, 256)
        // 偏暗的稀疏噪点，叠加后只增加纸的绒感，不改变明度关系
        val a = if (v > 150) rnd.nextInt(8, 34) else 0
        pixels[i] = (a shl 24) or ((v / 6) shl 16) or ((v / 6) shl 8) or (v / 6)
    }
    Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}

private val grainBrush: Brush by lazy {
    ShaderBrush(ImageShader(grainBitmap, TileMode.Repeated, TileMode.Repeated))
}

@Composable
fun rememberGrainBrush(): Brush {
    val enabled = org.wepo2021.office.designsystem.theme.WeTheme.decor.grain
    return remember(enabled) { if (enabled) grainBrush else Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color.Transparent)) }
}

/** 头像占位底纹画笔缓存：按密度生成单点瓦片并平铺，一次 drawRect 代替每帧数十次 drawCircle。 */
private val avatarDotBrushCache = java.util.concurrent.ConcurrentHashMap<Int, Brush>()

@Composable
fun rememberAvatarDotBrush(): Brush {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val stepPx = with(density) { 6.dp.toPx() }.coerceAtLeast(4f)
    val radiusPx = with(density) { 0.7.dp.toPx() }.coerceAtLeast(0.5f)
    val key = ((stepPx * 10f).toInt() shl 8) or (radiusPx * 10f).toInt()
    return remember(key) {
        avatarDotBrushCache.getOrPut(key) {
            val size = stepPx.toInt().coerceAtLeast(4)
            val half = size / 2f
            val pixels = IntArray(size * size)
            val color = android.graphics.Color.argb(72, 201, 164, 94)
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val dx = x + 0.5f - half
                    val dy = y + 0.5f - half
                    if (dx * dx + dy * dy <= radiusPx * radiusPx) pixels[y * size + x] = color
                }
            }
            val tile = android.graphics.Bitmap.createBitmap(pixels, size, size, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
            ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
        }
    }
}

/** 版画主视觉的裁切参数，按使用位置固定，避免每屏随意换构图。 */
enum class VisionCrop(val alignX: Float, val alignY: Float, val zoom: Float) {
    Login(0.5f, 0.38f, 1.12f),
    Header(0.74f, 0.32f, 1.0f),
    WorkbenchHero(0.96f, 0.88f, 2.1f),
    Sidebar(0.6f, 0.30f, 1.0f),
}

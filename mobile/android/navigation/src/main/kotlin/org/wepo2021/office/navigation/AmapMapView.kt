package org.wepo2021.office.navigation

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 原生高德瓦片地图：直接用 OkHttp 拉取高德栅格瓦片（webrd01-04），Canvas 绘制、支持拖动与缩放。
 * 相比 WebView 方案不依赖 JS/WebView 子资源加载，避免部分机型上出现一片灰色的问题。
 */
@Composable
internal fun AmapMapView(
    lat: Double,
    lng: Double,
    label: String,
    accuracy: Double?,
    client: OkHttpClient,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val density = LocalDensity.current
    val tilePx = with(density) { 256.dp.toPx() }
    var zoom by remember(lat, lng) { mutableIntStateOf(16) }
    var centerPx by remember(lat, lng) { mutableStateOf<Offset?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val tileCache = remember { mutableStateMapOf<String, ImageBitmap>() }
    val pending = remember { mutableSetOf<String>() }
    var loadFailed by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    // 系统定位返回 WGS84 经纬度，高德瓦片使用 GCJ-02 火星坐标系，展示前需转换，否则会整体偏移数百米
    val (mapLat, mapLng) = remember(lat, lng) { wgs84ToGcj02(lat, lng) }
    val markerWorld = project(mapLat, mapLng, zoom, tilePx)
    val effectiveCenter = centerPx ?: markerWorld
    val markerScreen = Offset(
        markerWorld.x - effectiveCenter.x + canvasSize.width / 2f,
        markerWorld.y - effectiveCenter.y + canvasSize.height / 2f,
    )
    val neededTiles = remember(zoom, effectiveCenter, canvasSize, tilePx) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) emptyList()
        else visibleTiles(zoom, effectiveCenter, canvasSize.width.toFloat(), canvasSize.height.toFloat(), tilePx)
    }
    LaunchedEffect(neededTiles) {
        for (tile in neededTiles) {
            val key = "${tile.z}/${tile.x}/${tile.y}"
            if (tileCache.containsKey(key) || pending.contains(key)) continue
            pending.add(key)
            scope.launch {
                val bitmap = withContext(Dispatchers.IO) { fetchAmapTile(client, tile) }
                pending.remove(key)
                if (bitmap != null) {
                    if (tileCache.size > 220) tileCache.clear()
                    tileCache[key] = bitmap
                } else {
                    loadFailed++
                }
            }
        }
    }

    fun applyZoom(delta: Int) {
        val next = (zoom + delta).coerceIn(4, 19)
        if (next == zoom) return
        val center = centerPx ?: markerWorld
        val geo = unproject(center, zoom, tilePx)
        zoom = next
        centerPx = project(geo.first, geo.second, next, tilePx)
    }

    Box(
        modifier
            .clip(RoundedCornerShape(WeRadius.r10))
            .background(Color(0xFFE8EDF2))
            .onSizeChanged { canvasSize = it }
            .pointerInput(zoom, tilePx, lat, lng) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val base = centerPx ?: project(mapLat, mapLng, zoom, tilePx)
                    centerPx = Offset(base.x - dragAmount.x, base.y - dragAmount.y)
                }
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            // 读取缓存大小以在瓦片到达时触发重绘
            @Suppress("UNUSED_VARIABLE")
            val version = tileCache.size + loadFailed
            val center = centerPx ?: markerWorld
            val tilePxInt = tilePx.roundToInt()
            val halfW = size.width / 2f
            val halfH = size.height / 2f
            for (tile in neededTiles) {
                val bitmap = tileCache["${tile.z}/${tile.x}/${tile.y}"] ?: continue
                val x = tile.x * tilePx - center.x + halfW
                val y = tile.y * tilePx - center.y + halfH
                drawImage(
                    image = bitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(bitmap.width, bitmap.height),
                    dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
                    dstSize = IntSize(tilePxInt, tilePxInt),
                )
            }
            // 定位精度圈
            val metersPerPixel = meterPerPixel(mapLat, zoom, tilePx)
            if (accuracy != null && accuracy > 0 && metersPerPixel > 0.0) {
                val radius = (accuracy / metersPerPixel).toFloat().coerceAtMost(size.minDimension * 0.75f)
                if (radius > 4f) {
                    drawCircle(Color(0x2ED64541), radius = radius, center = markerScreen)
                    drawCircle(Color(0x99D64541), radius = radius, center = markerScreen, style = Stroke(width = 1.5.dp.toPx()))
                }
            }
            // 位置标记
            val pinY = markerScreen.y - 12.dp.toPx()
            drawLine(
                color = Color(0xFFD64541),
                start = Offset(markerScreen.x, pinY + 4.dp.toPx()),
                end = Offset(markerScreen.x, markerScreen.y),
                strokeWidth = 3.dp.toPx(),
            )
            drawCircle(Color(0xFFD64541), radius = 9.dp.toPx(), center = Offset(markerScreen.x, pinY))
            drawCircle(Color.White, radius = 3.5.dp.toPx(), center = Offset(markerScreen.x, pinY))
        }

        if (label.isNotBlank()) {
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (markerScreen.x - 96.dp.toPx()).roundToInt(),
                            (markerScreen.y - 50.dp.toPx()).roundToInt(),
                        )
                    }
                    .widthIn(max = 220.dp)
                    .clip(RoundedCornerShape(WeRadius.r8))
                    .background(Color(0xDD111827))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                WeText(
                    text = label,
                    style = WeTheme.type.caption2,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Column(
            Modifier.align(Alignment.TopEnd).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MapControlButton("+") { applyZoom(1) }
            MapControlButton("−") { applyZoom(-1) }
        }

        if (tileCache.isEmpty() && loadFailed == 0) {
            WeText(
                text = "地图加载中…",
                style = WeTheme.type.caption2,
                color = Color(0xFF4B5563),
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(WeRadius.r8))
                    .background(Color(0xCCFFFFFF))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        } else if (tileCache.isEmpty() && loadFailed > 0) {
            WeText(
                text = "地图瓦片加载失败，请检查网络后重试",
                style = WeTheme.type.caption2,
                color = colors.danger,
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(WeRadius.r8))
                    .background(Color(0xEEFFFFFF))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }

        WeText(
            text = "地图数据 © 高德地图",
            style = WeTheme.type.caption2.copy(fontSize = 10.sp),
            color = Color(0xFF4B5563),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
                .clip(RoundedCornerShape(WeRadius.r8))
                .background(Color(0xBBFFFFFF))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MapControlButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(WeRadius.r10))
            .background(Color(0xF2FFFFFF))
            .border(1.dp, Color(0x22000000), RoundedCornerShape(WeRadius.r10))
            .pressable(onClick = onClick, scaleDown = 0.92f)
            .padding(horizontal = 11.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        WeText(
            text = text,
            style = WeTheme.type.callout.copy(fontWeight = FontWeight.Bold, fontSize = 18.sp),
            color = Color(0xFF111827),
        )
    }
}

private data class TileKey(val z: Int, val x: Int, val y: Int)

private fun visibleTiles(z: Int, center: Offset, width: Float, height: Float, tilePx: Float): List<TileKey> {
    val n = 1 shl z
    val minX = max(0, floor((center.x - width / 2f) / tilePx).toInt() - 1)
    val maxX = min(n - 1, floor((center.x + width / 2f) / tilePx).toInt() + 1)
    val minY = max(0, floor((center.y - height / 2f) / tilePx).toInt() - 1)
    val maxY = min(n - 1, floor((center.y + height / 2f) / tilePx).toInt() + 1)
    val out = ArrayList<TileKey>((maxX - minX + 1) * (maxY - minY + 1))
    for (x in minX..maxX) {
        for (y in minY..maxY) out += TileKey(z, x, y)
    }
    return out
}

private fun project(lat: Double, lng: Double, z: Int, tilePx: Float): Offset {
    val scale = (1 shl z) * tilePx
    val s = sin(lat * PI / 180.0).coerceIn(-0.9999, 0.9999)
    val x = ((lng + 180.0) / 360.0 * scale).toFloat()
    val y = ((0.5 - ln((1 + s) / (1 - s)) / (4 * PI)) * scale).toFloat()
    return Offset(x, y)
}

private fun unproject(px: Offset, z: Int, tilePx: Float): Pair<Double, Double> {
    val scale = (1 shl z) * tilePx
    val lng = px.x / scale * 360.0 - 180.0
    val n = PI - 2 * PI * px.y / scale
    val lat = 180.0 / PI * atan(0.5 * (exp(n) - exp(-n)))
    return lat to lng
}

/** WGS84 → GCJ-02（高德/腾讯地图使用的国测局加密坐标），在中国境内约修正 50~700 米偏移。 */
private fun wgs84ToGcj02(lat: Double, lng: Double): Pair<Double, Double> {
    if (lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271) return lat to lng
    var dLat = transformLat(lng - 105.0, lat - 35.0)
    var dLng = transformLng(lng - 105.0, lat - 35.0)
    val radLat = lat / 180.0 * PI
    var magic = sin(radLat)
    magic = 1 - 0.00669342162296594323 * magic * magic
    val sqrtMagic = sqrt(magic)
    dLat = (dLat * 180.0) / ((6378245.0 * (1 - 0.00669342162296594323)) / (magic * sqrtMagic) * PI)
    dLng = (dLng * 180.0) / (6378245.0 / sqrtMagic * cos(radLat) * PI)
    return (lat + dLat) to (lng + dLng)
}

private fun transformLat(x: Double, y: Double): Double {
    var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
    ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
    ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
    ret += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
    return ret
}

private fun transformLng(x: Double, y: Double): Double {
    var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
    ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
    ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
    ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
    return ret
}

private fun meterPerPixel(lat: Double, z: Int, tilePx: Float): Double {
    if (tilePx <= 0f) return 0.0
    return 156543.03392 * cos(lat * PI / 180.0) / (1 shl z) * (256.0 / tilePx)
}

private fun fetchAmapTile(client: OkHttpClient, tile: TileKey): ImageBitmap? {
    val sub = 1 + ((tile.x + tile.y) % 4 + 4) % 4
    val url = "https://webrd0$sub.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x=${tile.x}&y=${tile.y}&z=${tile.z}"
    return runCatching {
        val request = Request.Builder().url(url).header("Accept", "image/png,image/*").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val bytes = response.body?.bytes() ?: return@use null
            if (bytes.isEmpty()) return@use null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
    }.getOrNull()
}

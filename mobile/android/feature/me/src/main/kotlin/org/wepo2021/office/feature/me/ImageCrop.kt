package org.wepo2021.office.feature.me

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.pressable
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

enum class CropShape { Circle, Rect }

private const val RECT_ASPECT = 16f / 9f

/** 从相册 Uri 解码出可裁切的位图：自动按最长边下采样并应用 EXIF 方向。 */
private fun decodeForCrop(context: Context, uri: Uri, maxSide: Int = 1800): Bitmap? {
    val resolver = context.contentResolver
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return@runCatching null
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { input: InputStream ->
                val exif = ExifInterface(input)
                exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return@runCatching decoded
        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (rotated !== decoded) decoded.recycle()
        rotated
    }.getOrNull()
}

fun bitmapToJpegDataUrl(bitmap: Bitmap, quality: Int = 88): String {
    val out = ByteArrayOutputStream()
    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
    return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}

/**
 * 头像/封面裁切弹窗：
 * - Circle：圆形取景框（头像），输出 640×640；
 * - Rect：16:9 矩形取景框（个人资料封面），输出 1280×720；
 * 支持双指缩放与拖动，确认后按取景框内的像素裁出结果。
 */
@Composable
fun ImageCropDialog(
    uri: Uri,
    shape: CropShape,
    onCancel: () -> Unit,
    onCropped: (Bitmap) -> Unit,
) {
    val context = LocalContext.current
    val zh = LocalStrings.current === ZhStrings
    val density = LocalDensity.current
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var processing by remember { mutableStateOf(false) }

    LaunchedEffect(uri) {
        val bmp = withContext(Dispatchers.IO) { decodeForCrop(context, uri) }
        if (bmp == null) failed = true else source = bmp
    }

    var scale by remember(source) { mutableStateOf(1f) }
    var offset by remember(source) { mutableStateOf(Offset.Zero) }
    var frameSize by remember { mutableStateOf(IntSize.Zero) }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        org.wepo2021.office.designsystem.material.ConfigureWeEdgeToEdgeWindow()
        Box(Modifier.fillMaxSize().background(Color(0xFF07090C))) {
            Column(Modifier.fillMaxSize()) {
                // 顶栏：取消 / 标题 / 完成
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .pressable(onClick = onCancel, scaleDown = 0.94f)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        WeText(
                            text = if (zh) "取消" else "Cancel",
                            style = org.wepo2021.office.designsystem.theme.WeTheme.type.callout,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                    WeText(
                        text = when (shape) {
                            CropShape.Circle -> if (zh) "裁切头像" else "Crop avatar"
                            CropShape.Rect -> if (zh) "裁切背景封面" else "Crop cover"
                        },
                        modifier = Modifier.weight(1f),
                        style = org.wepo2021.office.designsystem.theme.WeTheme.type.headline,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    val canDone = source != null && !processing
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (canDone) Color(0xFF54D6C4) else Color.White.copy(alpha = 0.14f))
                            .pressable(enabled = canDone, scaleDown = 0.94f, onClick = {
                                val bmp = source ?: return@pressable
                                if (frameSize.width <= 0 || frameSize.height <= 0) return@pressable
                                processing = true
                                val frameW = frameSize.width.toFloat()
                                val frameH = frameSize.height.toFloat()
                                val baseScale = max(frameW / bmp.width, frameH / bmp.height)
                                val total = baseScale * scale
                                val outW = if (shape == CropShape.Circle) 640 else 1280
                                val outH = if (shape == CropShape.Circle) 640 else 720
                                val srcX = (-offset.x / total).coerceIn(0f, bmp.width.toFloat())
                                val srcY = (-offset.y / total).coerceIn(0f, bmp.height.toFloat())
                                val srcW = (frameW / total).coerceAtMost(bmp.width - srcX).coerceAtLeast(1f)
                                val srcH = (frameH / total).coerceAtMost(bmp.height - srcY).coerceAtLeast(1f)
                                val left = srcX.toInt().coerceIn(0, bmp.width - 1)
                                val top = srcY.toInt().coerceIn(0, bmp.height - 1)
                                val cropW = srcW.toInt().coerceIn(1, bmp.width - left)
                                val cropH = srcH.toInt().coerceIn(1, bmp.height - top)
                                val cropped = Bitmap.createBitmap(bmp, left, top, cropW, cropH)
                                val output = Bitmap.createScaledBitmap(cropped, outW, outH, true)
                                if (output !== cropped) cropped.recycle()
                                processing = false
                                onCropped(output)
                            })
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        WeText(
                            text = if (processing) (if (zh) "处理中…" else "…") else (if (zh) "完成" else "Done"),
                            style = org.wepo2021.office.designsystem.theme.WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                            color = if (canDone) Color(0xFF0A1A1D) else Color.White.copy(alpha = 0.4f),
                        )
                    }
                }

                // 取景区
                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val aspect = if (shape == CropShape.Circle) 1f else RECT_ASPECT
                    var fw = maxWidth
                    var fh = fw / aspect
                    if (fh > maxHeight) {
                        fh = maxHeight
                        fw = fh * aspect
                    }
                    val frameWpx = with(density) { fw.toPx() }
                    val frameHpx = with(density) { fh.toPx() }
                    val bmp = source
                    Box(
                        Modifier
                            .size(fw, fh)
                            .onSizeChanged { frameSize = it }
                            .clip(if (shape == CropShape.Circle) CircleShape else RoundedCornerShape(20.dp))
                            .background(Color(0xFF14181E)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (bmp == null) {
                            WeText(
                                text = when {
                                    failed -> if (zh) "图片读取失败，请换一张" else "Can't read this image"
                                    else -> if (zh) "正在加载图片…" else "Loading image…"
                                },
                                style = org.wepo2021.office.designsystem.theme.WeTheme.type.subhead,
                                color = Color.White.copy(alpha = 0.75f),
                            )
                        } else {
                            val baseScale = max(frameWpx / bmp.width, frameHpx / bmp.height)
                            val imageBitmap: ImageBitmap = remember(bmp) { bmp.asImageBitmap() }
                            ComposeCanvas(
                                Modifier
                                    .fillMaxSize()
                                    .pointerInput(bmp, frameWpx, frameHpx) {
                                        detectTransformGestures { centroid, pan, zoom, _ ->
                                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                                            val k = newScale / scale
                                            val raw = (offset - centroid) * k + centroid + pan
                                            val total = baseScale * newScale
                                            val imgW = bmp.width * total
                                            val imgH = bmp.height * total
                                            val minX = frameWpx - imgW
                                            val minY = frameHpx - imgH
                                            offset = Offset(
                                                raw.x.coerceIn(minX, 0f),
                                                raw.y.coerceIn(minY, 0f),
                                            )
                                            scale = newScale
                                        }
                                    },
                            ) {
                                val total = baseScale * scale
                                val drawW = (bmp.width * total).roundToInt()
                                val drawH = (bmp.height * total).roundToInt()
                                drawImage(
                                    image = imageBitmap,
                                    dstOffset = IntOffset(offset.x.roundToInt(), offset.y.roundToInt()),
                                    dstSize = IntSize(drawW, drawH),
                                )
                            }
                        }
                    }
                    // 取景框边线（不被裁剪）
                    if (source != null) {
                        Box(
                            Modifier
                                .size(fw, fh)
                                .border(
                                    width = 2.dp,
                                    color = Color.White.copy(alpha = 0.9f),
                                    shape = if (shape == CropShape.Circle) CircleShape else RoundedCornerShape(20.dp),
                                ),
                        )
                    }
                }

                WeText(
                    text = if (shape == CropShape.Circle) {
                        if (zh) "双指缩放、拖动调整位置，圆框内即为头像" else "Pinch to zoom, drag to position"
                    } else {
                        if (zh) "双指缩放、拖动调整位置，矩形框内即为个人资料封面" else "Pinch to zoom, drag to position"
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    style = org.wepo2021.office.designsystem.theme.WeTheme.type.caption1,
                    color = Color.White.copy(alpha = 0.55f),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(18.dp))
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
}

/** 从相册选图：返回 Uri。 */
@Composable
fun rememberImagePicker(onPicked: (Uri) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri -> if (uri != null) onPicked(uri) }
    return { runCatching { launcher.launch("image/*") } }
}

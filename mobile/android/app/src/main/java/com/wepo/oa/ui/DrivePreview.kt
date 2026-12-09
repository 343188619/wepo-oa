package com.wepo.oa.ui

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import com.wepo.oa.data.AppState
import com.wepo.oa.data.DriveItem
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.util.fileSize
import com.wepo.oa.util.relativeTime
import kotlinx.coroutines.delay

val driveCategoryLabels = listOf("图片", "视频", "音频", "文档", "其他")

/** 0 图片 / 1 视频 / 2 音频 / 3 文档 / 4 其他。 */
fun driveCategoryOf(item: DriveItem): Int {
    val mime = item.mime.orEmpty().lowercase()
    val ext = item.ext.orEmpty().lowercase()
    return when {
        mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif") -> 0
        mime.startsWith("video/") || ext in setOf("mp4", "mov", "mkv", "avi", "webm", "3gp", "m4v") -> 1
        mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "aac", "wav", "ogg", "flac", "amr", "opus") -> 2
        mime.startsWith("text/") || mime.contains("pdf") || mime.contains("word") ||
            mime.contains("excel") || mime.contains("powerpoint") ||
            ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "xml", "html") -> 3
        else -> 4
    }
}

/** 可应用内预览的类型：0 图片 / 1 视频 / 2 音频，其余返回 null。 */
fun driveMediaKind(item: DriveItem): Int? {
    if (item.type == "folder") return null
    return driveCategoryOf(item).takeIf { it <= 2 }
}

@Composable
fun DrivePreviewDialog(
    state: AppState,
    item: DriveItem,
    onClose: () -> Unit,
    onMore: () -> Unit
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFF05070A))) {
            when (driveMediaKind(item)) {
                0 -> ImagePreview(state, item)
                1 -> VideoPreview(state, item)
                2 -> AudioPreview(state, item)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(Color(0xB3000000), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        item.name,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        "${fileSize(item.size)} · ${relativeTime(item.createdAt)}",
                        color = Color(0xB3FFFFFF),
                        fontSize = 10.sp
                    )
                }
                Text(
                    "更多",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(8.dp)
                        .pressClickableNoRipple(pressScale = 0.94f) { onMore() }
                )
                Text(
                    "关闭",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(8.dp)
                        .pressClickableNoRipple(pressScale = 0.94f) { onClose() }
                )
            }
        }
    }
}

@Composable
private fun ImagePreview(state: AppState, item: DriveItem) {
    val url = remember(item.id) { state.api.fileUrl("/api/files/${item.id}") }
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    SubcomposeAsyncImage(
        model = url,
        contentDescription = item.name,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(item.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    offset = if (scale > 1.01f) offset + pan else Offset.Zero
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
        contentScale = ContentScale.Fit,
        loading = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Acid)
            }
        },
        error = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("图片加载失败", color = Color(0xCCFFFFFF), fontSize = 13.sp)
            }
        }
    )
}

@Composable
private fun VideoPreview(state: AppState, item: DriveItem) {
    val context = LocalContext.current
    val url = remember(item.id) { state.api.fileUrl("/api/files/${item.id}") }
    var ready by remember(item.id) { mutableStateOf(false) }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    setKeepScreenOn(true)
                    val controller = MediaController(ctx)
                    setMediaController(controller)
                    controller.setAnchorView(this)
                    setOnPreparedListener { mp ->
                        ready = true
                        mp.start()
                        controller.show()
                    }
                    setOnErrorListener { _, _, _ ->
                        state.error("视频播放失败")
                        true
                    }
                    runCatching { setVideoURI(Uri.parse(url)) }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        if (!ready) CircularProgressIndicator(color = Acid)
    }
}

@Composable
private fun AudioPreview(state: AppState, item: DriveItem) {
    val url = remember(item.id) { state.api.fileUrl("/api/files/${item.id}") }
    val player = remember(item.id) { MediaPlayer() }
    var prepared by remember(item.id) { mutableStateOf(false) }
    var playing by remember(item.id) { mutableStateOf(false) }
    var duration by remember(item.id) { mutableIntStateOf(0) }
    var position by remember(item.id) { mutableIntStateOf(0) }

    DisposableEffect(item.id, url) {
        if (url != null) {
            runCatching {
                player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                player.setDataSource(url)
                player.setOnPreparedListener {
                    prepared = true
                    duration = it.duration.coerceAtLeast(0)
                    it.start()
                    playing = true
                }
                player.setOnCompletionListener {
                    playing = false
                    position = duration
                }
                player.setOnErrorListener { _, _, _ ->
                    state.error("音频播放失败")
                    true
                }
                player.prepareAsync()
            }.onFailure { state.error("音频无法播放") }
        }
        onDispose { runCatching { player.release() } }
    }

    LaunchedEffect(playing, prepared) {
        while (playing && prepared) {
            position = runCatching { player.currentPosition }.getOrDefault(0)
            delay(400)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(150.dp).background(Acid, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.MusicNote,
                contentDescription = null,
                tint = Ink,
                modifier = Modifier.size(64.dp)
            )
        }
        Spacer(Modifier.height(28.dp))
        Text(item.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2)
        Spacer(Modifier.height(6.dp))
        Text(
            if (prepared) "音频 · ${fileSize(item.size)}" else "正在加载音频…",
            color = Color(0xB3FFFFFF),
            fontSize = 11.sp
        )
        Spacer(Modifier.height(22.dp))
        Slider(
            value = position.toFloat(),
            onValueChange = { value ->
                position = value.toInt()
                runCatching { player.seekTo(position) }
            },
            valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
            enabled = prepared,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = Acid,
                activeTrackColor = Acid,
                inactiveTrackColor = Color(0x33FFFFFF)
            )
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatMillis(position), color = Color(0xB3FFFFFF), fontSize = 10.sp)
            Text(formatMillis(duration), color = Color(0xB3FFFFFF), fontSize = 10.sp)
        }
        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                .background(Acid)
                .pressClickable(pressScale = 0.97f) {
                    if (!prepared) return@pressClickable
                    if (playing) {
                        runCatching { player.pause() }
                        playing = false
                        position = runCatching { player.currentPosition }.getOrDefault(position)
                    } else {
                        if (duration > 0 && position >= duration - 300) {
                            position = 0
                            runCatching { player.seekTo(0) }
                        }
                        runCatching { player.seekTo(position) }
                        runCatching { player.start() }
                        playing = true
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Text(if (playing) "暂停" else "播放", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun formatMillis(value: Int): String {
    val seconds = (value.coerceAtLeast(0) / 1000)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

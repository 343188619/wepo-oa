package org.wepo2021.office.navigation

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.util.Base64
import android.view.Surface
import android.view.TextureView as AndroidTextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.wepo2021.office.core.AppContainer
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.ui.ProgressHub
import org.wepo2021.office.core.ui.WeToast
import org.wepo2021.office.core.util.WeMediaCache
import org.wepo2021.office.core.util.WeMediaFiles
import org.wepo2021.office.designsystem.material.WeAsyncImage
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.WeDivider
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import java.io.File

/**
 * 应用内媒体与文档查看入口：
 * - 图片：全屏缩放查看；
 * - 视频：全屏自定义播放器（播放/暂停、进度拖动、±10s、倍速、静音、自动隐藏控件）；
 * - 音频：应用内高级音频播放器（唱片动效、进度拖动、±10s、倍速、重播）；
 * - PDF / Office（docx/xlsx/pptx）/ 文本：应用内文档阅读器；
 * - 其他未知格式：下载后提供「用其他应用打开」，不再自动跳出应用。
 */
@Composable
fun MediaViewerScreen(container: AppContainer, route: MediaViewerRoute, onBack: () -> Unit) {
    if (route.kind == "image") {
        ImageViewerScreen(container, route, onBack)
        return
    }
    val context = LocalContext.current
    val zh = org.wepo2021.office.designsystem.i18n.LocalStrings.current ===
        org.wepo2021.office.designsystem.i18n.ZhStrings
    var localFile by remember(route.url) { mutableStateOf<File?>(null) }
    var status by remember(route.url) { mutableStateOf<String?>(null) }
    var failed by remember(route.url) { mutableStateOf(false) }
    var cancelled by remember(route.url) { mutableStateOf(false) }
    var progress by remember(route.url) { mutableStateOf<Float?>(null) }
    var retryTick by remember(route.url) { mutableIntStateOf(0) }
    var downloadJob by remember(route.url) { mutableStateOf<Job?>(null) }

    LaunchedEffect(route.url, retryTick) {
        failed = false
        cancelled = false
        progress = null
        // 附件持久化缓存：同一地址只下载一次，再次预览/转发/分享直接复用本地文件
        val file = WeMediaCache.fileFor(context, route.url, route.name.ifBlank { null })
        if (!file.exists() || file.length() == 0L) {
            status = if (zh) "正在下载…" else "Downloading…"
            // 进度直接内联展示在查看页（不再弹全屏 ProgressHub，返回时不会残留遮罩或阻塞操作）；
            // 记录下载协程，点击「取消下载」或返回时取消协程，底层请求会立即中止并清理 .part 临时文件。
            downloadJob = currentCoroutineContext()[Job]
            val ok = try {
                container.workspace.downloadMedia(route.url, file) { p ->
                    progress = if (p < 0f) null else p.coerceIn(0f, 1f)
                }
            } catch (e: CancellationException) {
                progress = null
                status = null
                cancelled = true
                downloadJob = null
                return@LaunchedEffect
            }
            downloadJob = null
            progress = null
            if (!ok) {
                status = if (zh) "下载失败，请检查网络后重试" else "Download failed. Check the network."
                failed = true
                WeToast.error(if (zh) "下载失败，请检查网络后重试" else "Download failed")
                return@LaunchedEffect
            }
            WeToast.success(if (zh) "下载完成" else "Downloaded")
        }
        localFile = file
        status = null
    }

    val file = localFile
    if (file != null) {
        when (route.kind) {
            "video" -> VideoPlayerScreen(file = file, title = route.name, zh = zh, onBack = onBack)
            "voice", "audio" -> AudioPlayerScreen(
                file = file,
                title = route.name.ifBlank { if (zh) "音频" else "Audio" },
                zh = zh,
                onBack = onBack,
                onOpenExternal = { openWithSystem(context, file, route.name, zh) },
            )
            else -> DocumentViewerScreen(
                file = file,
                kind = route.kind,
                title = route.name.ifBlank { if (zh) "文档" else "Document" },
                zh = zh,
                onBack = onBack,
                onOpenExternal = { openWithSystem(context, file, route.name, zh) },
            )
        }
        return
    }

    ViewerDownloadScreen(
        kind = route.kind,
        title = route.name,
        zh = zh,
        status = status,
        failed = failed,
        progress = progress,
        cancelled = cancelled,
        onRetry = { retryTick += 1 },
        onCancel = {
            downloadJob?.cancel()
            downloadJob = null
        },
        onBack = onBack,
    )
}

internal val SPEED_OPTIONS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)

internal fun speedLabel(value: Float): String =
    if (value == value.toInt().toFloat()) "${value.toInt()}x" else "${value}x"

internal fun formatClock(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * 聊天视频全屏播放器：
 * - 点击画面显示/隐藏控件，双击播放/暂停；播放 3.2 秒后自动隐藏控件；
 * - 底部玻璃控制栏：进度拖动、当前/总时长、−10s / +10s、播放暂停、静音；
 * - 倍速面板：0.5x / 0.75x / 1x / 1.25x / 1.5x / 2x（走 MediaPlayer.playbackParams，保持音调不变）；
 * - 缓冲、错误重试与播放完成重播状态。
 */
@Composable
private fun VideoPlayerScreen(file: File, title: String, zh: Boolean, onBack: () -> Unit) {
    val sand = Color(0xFFE9C57C)
    val mint = Color(0xFF7FE0B0)
    var surface by remember { mutableStateOf<Surface?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var prepared by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var completed by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var muted by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var controlsTick by remember { mutableIntStateOf(0) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableIntStateOf(0) }
    var videoW by remember { mutableIntStateOf(0) }
    var videoH by remember { mutableIntStateOf(0) }
    var seekFraction by remember { mutableStateOf<Float?>(null) }

    fun touch() {
        controlsVisible = true
        controlsTick += 1
    }

    fun togglePlay() {
        val mp = mediaPlayer ?: return
        if (!prepared) return
        touch()
        if (completed) {
            completed = false
            runCatching { mp.seekTo(0) }
            runCatching { mp.start() }
            positionMs = 0L
            playing = true
        } else if (playing) {
            runCatching { mp.pause() }
            playing = false
        } else {
            runCatching { mp.start() }
            playing = true
        }
    }

    fun seekToFraction(fraction: Float) {
        val mp = mediaPlayer ?: return
        val dur = durationMs
        if (dur <= 0L || !prepared) return
        val target = (dur * fraction.coerceIn(0f, 1f)).toLong()
        runCatching { mp.seekTo(target.toInt()) }
        positionMs = target
        if (target < dur) completed = false
        touch()
    }

    fun seekBy(deltaMs: Long) {
        val mp = mediaPlayer ?: return
        if (!prepared || durationMs <= 0L) return
        val target = (positionMs + deltaMs).coerceIn(0L, durationMs)
        runCatching { mp.seekTo(target.toInt()) }
        positionMs = target
        if (target < durationMs) completed = false
        touch()
    }

    fun setSpeed(value: Float) {
        speed = value
        speedMenuOpen = false
        val mp = mediaPlayer
        val applied = if (mp != null && prepared) {
            val wasPlaying = playing
            runCatching {
                val params = mp.playbackParams
                params.speed = value
                params.pitch = 1f
                mp.playbackParams = params
                if (!wasPlaying) {
                    runCatching { mp.pause() }
                } else if (!mp.isPlaying) {
                    runCatching { mp.start() }
                }
            }.isSuccess
        } else {
            true
        }
        if (applied) {
            WeToast.info(if (zh) "已切换为 ${speedLabel(value)} 倍速" else "Speed ${speedLabel(value)}")
        } else {
            WeToast.error(if (zh) "当前视频不支持 ${speedLabel(value)} 倍速" else "Speed not supported")
        }
        touch()
    }

    fun toggleMute() {
        muted = !muted
        runCatching { mediaPlayer?.setVolume(if (muted) 0f else 1f, if (muted) 0f else 1f) }
        WeToast.info(if (muted) (if (zh) "已静音" else "Muted") else (if (zh) "已恢复声音" else "Sound on"))
        touch()
    }

    // 画面：TextureView 按视频宽高比居中（TextureView 正常参与 Compose 合成，不会像 SurfaceView
    // 那样因 hole-punching 透出底层页面），不拉伸变形
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val ratio = if (videoW > 0 && videoH > 0) videoW.toFloat() / videoH.toFloat() else 16f / 9f
            val containerRatio = maxWidth.value / maxHeight.value
            val videoModifier = if (ratio >= containerRatio) {
                Modifier.fillMaxWidth().aspectRatio(ratio)
            } else {
                Modifier.fillMaxHeight().aspectRatio(ratio)
            }
            AndroidView(
                modifier = videoModifier.align(Alignment.Center),
                factory = { ctx ->
                    AndroidTextureView(ctx).apply {
                        surfaceTextureListener = object : AndroidTextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(
                                st: android.graphics.SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) {
                                surface = Surface(st)
                            }

                            override fun onSurfaceTextureSizeChanged(
                                st: android.graphics.SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) = Unit

                            override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean {
                                surface = null
                                return true
                            }

                            override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) = Unit
                        }
                    }
                },
            )
        }

    // 创建/释放 MediaPlayer：surface 重建或错误重试时自动重建
    DisposableEffect(surface, retryTick, file.absolutePath) {
        val s = surface
        if (s == null) {
            onDispose { }
        } else {
            prepared = false
            playing = false
            completed = false
            buffering = true
            errorText = null
            durationMs = 0L
            positionMs = 0L
            videoW = 0
            videoH = 0
            val mp = MediaPlayer()
            var created = false
            runCatching {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                )
                mp.setDataSource(file.absolutePath)
                mp.setSurface(s)
                mp.isLooping = false
                mp.setOnPreparedListener { player ->
                    prepared = true
                    buffering = false
                    durationMs = player.duration.coerceAtLeast(0).toLong()
                    videoW = player.videoWidth
                    videoH = player.videoHeight
                    runCatching {
                        val params = player.playbackParams
                        params.speed = speed
                        params.pitch = 1f
                        player.playbackParams = params
                    }
                    runCatching {
                        val vol = if (muted) 0f else 1f
                        player.setVolume(vol, vol)
                    }
                    runCatching { player.start() }
                    playing = true
                    controlsVisible = true
                    controlsTick += 1
                }
                mp.setOnCompletionListener {
                    completed = true
                    playing = false
                    buffering = false
                    positionMs = durationMs
                    controlsVisible = true
                    controlsTick += 1
                }
                mp.setOnErrorListener { _, _, _ ->
                    errorText = if (zh) "视频无法播放（格式不受支持）" else "Cannot play this video"
                    buffering = false
                    playing = false
                    WeToast.error(errorText.orEmpty())
                    true
                }
                mp.setOnInfoListener { _, what, _ ->
                    when (what) {
                        MediaPlayer.MEDIA_INFO_BUFFERING_START -> if (playing) buffering = true
                        MediaPlayer.MEDIA_INFO_BUFFERING_END -> buffering = false
                    }
                    true
                }
                mp.prepareAsync()
                mediaPlayer = mp
                created = true
            }.onFailure {
                runCatching { mp.release() }
                errorText = if (zh) "视频无法播放" else "Cannot play this video"
                buffering = false
                WeToast.error(errorText.orEmpty())
            }
            onDispose {
                if (created) {
                    runCatching { mp.release() }
                    if (mediaPlayer === mp) mediaPlayer = null
                }
            }
        }
    }

    // 播放时轮询进度
    LaunchedEffect(playing, mediaPlayer) {
        val mp = mediaPlayer
        if (mp == null) return@LaunchedEffect
        while (playing && isActive) {
            runCatching { positionMs = mp.currentPosition.toLong() }
            delay(100L)
        }
    }

    // 播放中 3.2 秒无操作自动隐藏控件
    LaunchedEffect(controlsVisible, playing, controlsTick, speedMenuOpen, seekFraction) {
        if (controlsVisible && playing && !speedMenuOpen && seekFraction == null) {
            delay(3_200L)
            if (!speedMenuOpen && seekFraction == null) controlsVisible = false
        }
    }

    // 透明手势层：单击切换控件，双击播放/暂停
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(speedMenuOpen) {
                detectTapGestures(
                    onTap = {
                        if (speedMenuOpen) {
                            speedMenuOpen = false
                        } else {
                            controlsVisible = !controlsVisible
                            controlsTick += 1
                        }
                    },
                    onDoubleTap = { togglePlay() },
                )
            },
    )

    // 顶部栏
    Column(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent)))
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            org.wepo2021.office.designsystem.material.WeGlassBackButton(
                onClick = onBack,
                label = if (zh) "返回" else "Back",
                icon = WeIcons.Back,
                tint = Color.White,
                onDark = true,
            )
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                WeText(
                    text = title.ifBlank { if (zh) "视频" else "Video" },
                    style = WeTheme.type.callout,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                WeText(
                    text = if (zh) "倍速 ${speedLabel(speed)}" else "Speed ${speedLabel(speed)}",
                    style = WeTheme.type.caption2,
                    color = Color.White.copy(alpha = 0.65f),
                )
            }
        }
    }

    // 中央状态：错误 / 缓冲 / 暂停与重播
    val error = errorText
    if (error != null) {
        Column(
            Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                WeIcon(WeIcons.Info, contentDescription = null, size = 26.dp, tint = Color.White)
            }
            Spacer(Modifier.height(12.dp))
            WeText(text = error, style = WeTheme.type.body, color = Color.White)
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(Color.White.copy(alpha = 0.18f))
                    .pressable(onClick = {
                        errorText = null
                        retryTick += 1
                    })
                    .padding(horizontal = 22.dp, vertical = 10.dp),
            ) {
                WeText(text = if (zh) "重试" else "Retry", style = WeTheme.type.callout, color = Color.White)
            }
        }
    } else if (!prepared && buffering) {
        Column(
            Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            VideoSpinner(Modifier.size(38.dp))
            Spacer(Modifier.height(12.dp))
            WeText(
                text = if (zh) "正在加载视频…" else "Loading video…",
                style = WeTheme.type.caption1,
                color = Color.White.copy(alpha = 0.8f),
            )
        }
    } else if (prepared && buffering && playing) {
        VideoSpinner(Modifier.align(Alignment.Center).size(38.dp))
    } else if (prepared && (!playing || controlsVisible)) {
        // 暂停/播完常显中央播放键；播放中显示控件时也给一个半透明暂停键
        Box(
            Modifier
                .align(Alignment.Center)
                .size(if (playing) 58.dp else 72.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = if (playing) 0.30f else 0.46f))
                .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                .pressable(onClick = { togglePlay() }),
            contentAlignment = Alignment.Center,
        ) {
            if (completed) {
                WeIcon(WeIcons.Refresh, contentDescription = if (zh) "重播" else "Replay", size = 28.dp, tint = Color.White)
            } else {
                WeIcon(
                    icon = if (playing) WeIcons.Pause else WeIcons.Play,
                    contentDescription = if (playing) (if (zh) "暂停" else "Pause") else (if (zh) "播放" else "Play"),
                    size = if (playing) 22.dp else 30.dp,
                    tint = Color.White,
                )
            }
        }
        if (completed) {
            WeText(
                text = if (zh) "播放完成 · 点击重播" else "Finished · Tap to replay",
                style = WeTheme.type.caption1,
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.Center).padding(top = 108.dp),
            )
        }
    }

    // 倍速选择面板
    if (speedMenuOpen) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 126.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.linearGradient(listOf(Color(0xF71E2824), Color(0xF7111714))),
                )
                .border(1.dp, sand.copy(alpha = 0.28f), RoundedCornerShape(18.dp))
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            WeText(
                text = if (zh) "播放速度" else "Playback speed",
                style = WeTheme.type.caption2,
                color = Color.White.copy(alpha = 0.62f),
            )
            Spacer(Modifier.height(9.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SPEED_OPTIONS.forEach { option ->
                    val selected = kotlin.math.abs(option - speed) < 0.001f
                    Box(
                        Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) sand else Color.White.copy(alpha = 0.10f),
                            )
                            .border(
                                1.dp,
                                if (selected) Color.Transparent else Color.White.copy(alpha = 0.16f),
                                CircleShape,
                            )
                            .pressable(onClick = { setSpeed(option) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeText(
                            text = speedLabel(option),
                            style = WeTheme.type.caption1,
                            color = if (selected) Color(0xFF141A17) else Color.White,
                        )
                    }
                }
            }
        }
    }

    // 底部玻璃控制栏
    AnimatedVisibility(
        visible = controlsVisible,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(180)),
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000), Color(0xF2000000))))
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 16.dp, top = 40.dp),
        ) {
            val effectivePosition = seekFraction?.let { (durationMs * it).toLong() } ?: positionMs
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                WeText(
                    text = formatClock(effectivePosition),
                    style = WeTheme.type.caption1,
                    color = Color.White,
                )
                WeText(
                    text = formatClock(durationMs),
                    style = WeTheme.type.caption1,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
            Spacer(Modifier.height(2.dp))
            VideoSeekBar(
                fraction = if (durationMs > 0L) {
                    (seekFraction ?: (positionMs.toFloat() / durationMs.toFloat())).coerceIn(0f, 1f)
                } else {
                    0f
                },
                onPreview = { f ->
                    seekFraction = f
                    controlsVisible = true
                },
                onSeek = { f ->
                    seekFraction = null
                    seekToFraction(f)
                },
                onCancel = { seekFraction = null },
                accentStart = sand,
                accentEnd = mint,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // 倍速按钮
                Box(
                    Modifier
                        .height(36.dp)
                        .clip(CircleShape)
                        .background(if (speedMenuOpen) sand else Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .pressable(onClick = {
                            speedMenuOpen = !speedMenuOpen
                            touch()
                        })
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    WeText(
                        text = (if (zh) "倍速 " else "") + speedLabel(speed),
                        style = WeTheme.type.caption1,
                        color = if (speedMenuOpen) Color(0xFF141A17) else Color.White,
                    )
                }
                // 后退 10 秒
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .pressable(onClick = { seekBy(-10_000L) }),
                    contentAlignment = Alignment.Center,
                ) {
                    WeText(text = "−10s", style = WeTheme.type.caption2, color = Color.White)
                }
                // 播放 / 暂停
                Box(
                    Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.fillMaxSize().clickable { togglePlay() },
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(
                            icon = if (playing) WeIcons.Pause else WeIcons.Play,
                            contentDescription = null,
                            size = 24.dp,
                            tint = Color(0xFF101613),
                        )
                    }
                }
                // 前进 10 秒
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .pressable(onClick = { seekBy(10_000L) }),
                    contentAlignment = Alignment.Center,
                ) {
                    WeText(text = "+10s", style = WeTheme.type.caption2, color = Color.White)
                }
                // 静音
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .pressable(onClick = { toggleMute() }),
                    contentAlignment = Alignment.Center,
                ) {
                    WeIcon(
                        icon = if (muted) WeIcons.Mute else WeIcons.Volume,
                        contentDescription = if (muted) (if (zh) "取消静音" else "Unmute") else (if (zh) "静音" else "Mute"),
                        size = 19.dp,
                        tint = if (muted) sand else Color.White,
                    )
                }
            }
        }
    }
    }
}

@Composable
internal fun VideoSpinner(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "videoSpinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "videoSpinnerAngle",
    )
    Canvas(modifier) {
        drawArc(
            color = Color.White.copy(alpha = 0.92f),
            startAngle = angle,
            sweepAngle = 280f,
            useCenter = false,
            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
internal fun VideoSeekBar(
    fraction: Float,
    onPreview: (Float) -> Unit,
    onSeek: (Float) -> Unit,
    onCancel: () -> Unit,
    accentStart: Color,
    accentEnd: Color,
    modifier: Modifier = Modifier,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val shown = if (dragging) dragValue else fraction.coerceIn(0f, 1f)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(30.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val f = (offset.x / widthPx).coerceIn(0f, 1f)
                    onSeek(f)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragValue = (offset.x / widthPx).coerceIn(0f, 1f)
                        onPreview(dragValue)
                    },
                    onDragEnd = {
                        dragging = false
                        onSeek(dragValue)
                    },
                    onDragCancel = {
                        dragging = false
                        onCancel()
                    },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        dragValue = (dragValue + amount / widthPx).coerceIn(0f, 1f)
                        onPreview(dragValue)
                    },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val trackWidth: Dp = maxWidth
        val thumbSize: Dp = 14.dp
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .width(trackWidth)
                .height(if (dragging) 6.dp else 4.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.24f)),
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .width(trackWidth * shown)
                .height(if (dragging) 6.dp else 4.dp)
                .clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(accentStart, accentEnd))),
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = (trackWidth * shown - thumbSize / 2).coerceIn(0.dp, (trackWidth - thumbSize).coerceAtLeast(0.dp)))
                .size(if (dragging) 18.dp else thumbSize)
                .clip(CircleShape)
                .background(Color.White)
                .border(2.dp, accentStart.copy(alpha = 0.85f), CircleShape),
        )
    }
}

/**
 * 全屏图片查看器：无关闭按钮；点击/下滑退出；双指捏合缩放、双击放大；长按弹出保存/转发/系统分享。
 */
@Composable
private fun ImageViewerScreen(container: AppContainer, route: MediaViewerRoute, onBack: () -> Unit) {
    val context = LocalContext.current
    val zh = org.wepo2021.office.designsystem.i18n.LocalStrings.current ===
        org.wepo2021.office.designsystem.i18n.ZhStrings
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThreshold = with(density) { 130.dp.toPx() }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var actionsOpen by remember { mutableStateOf(false) }
    var forwardPickerOpen by remember { mutableStateOf(false) }
    var boxW by remember { mutableFloatStateOf(1f) }
    var boxH by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }

    val filename = remember(route.url, route.name) {
        val raw = route.name.ifBlank { route.url.substringBefore('?').substringAfterLast('/').ifBlank { "wepo-image.jpg" } }
        raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "wepo-image.jpg" }
    }

    fun clampOffset(raw: Offset, s: Float): Offset {
        val maxX = (boxW * (s - 1f)) / 2f
        val maxY = (boxH * (s - 1f)) / 2f
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    fun cacheFile(): File = File(context.cacheDir, "media").apply { mkdirs() }.let { File(it, "share-$filename") }

    suspend fun ensureCached(): File? = withContext(Dispatchers.IO) {
        val target = cacheFile()
        if (target.exists() && target.length() > 0L) return@withContext target
        val ok = container.workspace.downloadMedia(route.url, target)
        if (ok && target.exists() && target.length() > 0L) target else null
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        if (scale > 1.001f || zoomChange != 1f) {
            val newScale = (scale * zoomChange).coerceIn(1f, 5f)
            dragging = false
            dragY = 0f
            if (newScale <= 1.001f) {
                scale = 1f
                offset = Offset.Zero
            } else {
                val k = newScale / scale
                offset = clampOffset(offset * k + panChange, newScale)
                scale = newScale
            }
        } else {
            // 未缩放：单指上下拖动用于下滑退出
            dragging = true
            dragY += panChange.y
        }
    }
    LaunchedEffect(transformState) {
        snapshotFlow { transformState.isTransformInProgress }.collect { inProgress ->
            if (!inProgress && dragging) {
                if (kotlin.math.abs(dragY) > dismissThreshold) onBack()
                dragging = false
                dragY = 0f
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        LaunchedEffect(widthPx, heightPx) {
            boxW = widthPx
            boxH = heightPx
        }
        val dragOffset by animateFloatAsState(
            targetValue = if (dragging) dragY else 0f,
            label = "viewerDrag",
        )
        val dismissAlpha = (1f - kotlin.math.abs(dragOffset) / (heightPx * 0.55f)).coerceIn(0.25f, 1f)

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = if (scale <= 1.001f) dragOffset else 0f
                    alpha = if (scale <= 1.001f) dismissAlpha else 1f
                }
                .pointerInput(scale) {
                    detectTapGestures(
                        onTap = {
                            if (scale <= 1.001f) {
                                onBack()
                            } else {
                                scale = 1f
                                offset = Offset.Zero
                            }
                        },
                        onDoubleTap = {
                            if (scale <= 1.001f) {
                                scale = 2.5f
                                offset = Offset.Zero
                            } else {
                                scale = 1f
                                offset = Offset.Zero
                            }
                        },
                        onLongPress = { actionsOpen = true },
                    )
                }
                .then(
                    Modifier.transformable(state = transformState, lockRotationOnZoomPan = true),
                ),
        ) {
            // 图片本体：双指缩放 + 放大后拖动
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                contentAlignment = Alignment.Center,
            ) {
                WeAsyncImage(
                    url = route.url,
                    contentDescription = route.name,
                    contentScale = ContentScale.Fit,
                    fallbackColor = Color.Black,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            WeText(
                text = if (zh) "点击或下滑退出 · 双指缩放 · 长按保存/转发" else "Tap or swipe down to close · Pinch to zoom · Long-press to save/forward",
                style = WeTheme.type.caption2,
                color = Color.White.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 22.dp, start = 24.dp, end = 24.dp),
            )
        }
        org.wepo2021.office.designsystem.material.WeGlassBackButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            label = if (zh) "返回" else "Back",
            tint = Color.White,
            onDark = true,
        )
    }

    if (actionsOpen) {
        ImageActionsSheet(
            onDismiss = { actionsOpen = false },
            onSave = {
                actionsOpen = false
                scope.launch {
                    val handle = ProgressHub.start(if (zh) "正在保存到相册" else "Saving to gallery", filename, 0f)
                    val file = ensureCached()
                    handle.update(0.8f, filename)
                    val saved = file?.let {
                        WeMediaFiles.saveImageFileToAlbum(context, it, filename, WeMediaFiles.mimeOf(filename, "image/jpeg"))
                    }
                    handle.dismiss()
                    if (saved != null) {
                        WeToast.success(if (zh) "已保存到 $saved" else "Saved to $saved")
                    } else {
                        WeToast.error(if (zh) "保存失败，请检查网络或存储空间" else "Save failed")
                    }
                }
            },
            onForward = {
                actionsOpen = false
                forwardPickerOpen = true
            },
            onSystemShare = {
                actionsOpen = false
                scope.launch {
                    val handle = ProgressHub.start(if (zh) "正在准备分享" else "Preparing to share", filename, 0f)
                    val file = ensureCached()
                    handle.dismiss()
                    if (file != null) {
                        val ok = WeMediaFiles.shareFile(context, file, WeMediaFiles.mimeOf(filename, "image/jpeg"), filename)
                        if (ok) {
                            WeToast.success(if (zh) "已打开系统分享面板" else "Share sheet opened")
                        } else {
                            WeToast.error(if (zh) "没有可用的分享应用" else "No app to share")
                        }
                    } else {
                        WeToast.error(if (zh) "图片下载失败，请检查网络" else "Download failed")
                    }
                }
            },
        )
    }

    if (forwardPickerOpen) {
        val conversations = container.workspace.bootstrap.value.conversations
        WeSheet(
            onDismiss = { forwardPickerOpen = false },
            title = if (zh) "转发给同事" else "Forward to",
        ) {
            if (conversations.isEmpty()) {
                WeText(
                    text = if (zh) "没有可转发的会话。" else "No chats available.",
                    style = WeTheme.type.caption1,
                    color = WeTheme.colors.ink2,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                LazyColumn(Modifier.height(360.dp)) {
                    items(conversations, key = { it.id }) { conv ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .pressable(onClick = {
                                    forwardPickerOpen = false
                                    scope.launch {
                                        val handle = ProgressHub.start(
                                            title = if (zh) "正在转发到「${conv.name}」" else "Forwarding to ${conv.name}",
                                            detail = filename,
                                            fraction = 0f,
                                        )
                                        try {
                                            val file = ensureCached()
                                            if (file == null) {
                                                WeToast.error(if (zh) "图片下载失败，请检查网络" else "Download failed")
                                                return@launch
                                            }
                                            val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                                            if (bytes.size > 24 * 1024 * 1024) {
                                                WeToast.error(if (zh) "图片超过 24MB，无法转发" else "Image too large to forward")
                                                return@launch
                                            }
                                            val mime = WeMediaFiles.mimeOf(filename, "image/jpeg")
                                            val dataUrl = "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                                            handle.update(0f, filename)
                                            val result = container.workspace.sendAttachment(
                                                conversationId = conv.id,
                                                name = filename,
                                                mime = mime,
                                                dataUrl = dataUrl,
                                                isImage = true,
                                                size = bytes.size.toLong(),
                                                onProgress = { p -> if (p >= 0f) handle.update(p, filename) },
                                            )
                                            when (result) {
                                                is ApiResult.Ok -> WeToast.success(
                                                    if (zh) "已转发到「${conv.name}」" else "Forwarded to ${conv.name}",
                                                )
                                                is ApiResult.Err -> WeToast.error(
                                                    if (zh) "转发失败：${result.error.serverMessage}" else "Forward failed: ${result.error.serverMessage}",
                                                )
                                            }
                                        } finally {
                                            handle.dismiss()
                                        }
                                    }
                                })
                                .padding(horizontal = 4.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WeAvatar(name = conv.name, size = 34.dp, url = conv.avatarUrl)
                            Spacer(Modifier.width(10.dp))
                            WeText(text = conv.name, style = WeTheme.type.callout, color = WeTheme.colors.ink)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ImageActionsSheet(
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onForward: () -> Unit,
    onSystemShare: () -> Unit,
) {
    val zh = org.wepo2021.office.designsystem.i18n.LocalStrings.current ===
        org.wepo2021.office.designsystem.i18n.ZhStrings
    WeSheet(onDismiss = onDismiss, title = if (zh) "图片" else "Image") {
        ImageActionRow(if (zh) "保存到相册" else "Save to gallery", WeIcons.Download, onSave)
        WeDivider()
        ImageActionRow(if (zh) "转发给同事" else "Forward to a chat", WeIcons.Send, onForward)
        WeDivider()
        ImageActionRow(if (zh) "系统分享" else "System share", WeIcons.Upload, onSystemShare)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ImageActionRow(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val colors = WeTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(WeRadius.r8))
            .pressable(onClick = onClick, scaleDown = 0.98f)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeIcon(icon, contentDescription = null, size = 18.dp, tint = colors.ink2)
        Spacer(Modifier.width(12.dp))
        WeText(text = label, style = WeTheme.type.body, color = colors.ink)
    }
}

/** 用系统应用打开下载好的文件；返回是否成功启动，失败时给出居中顶层错误提示。 */
private fun openWithSystem(context: Context, file: File, name: String, zh: Boolean): Boolean {
    val mime = WeMediaFiles.mimeOf(name.ifBlank { file.name })
    val ok = runCatching {
        val uri: Uri = WeMediaFiles.contentUri(context, file) ?: error("no uri")
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.isSuccess
    if (!ok) {
        WeToast.error(
            if (zh) "手机上没有可以打开该文件的应用，文件已保存到缓存" else "No app can open this file",
        )
    }
    return ok
}

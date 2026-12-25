package org.wepo2021.office.navigation

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.wepo2021.office.core.ui.WeToast
import org.wepo2021.office.designsystem.material.WeGlassBackButton
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import java.io.File

private val AudioSand = Color(0xFFE9C57C)
private val AudioMint = Color(0xFF7FE0B0)

/**
 * 应用内高级音频播放器：
 * 唱片旋转与声波扩散动效、播放/暂停、进度拖动、±10 秒、0.5x~2x 倍速、播完重播、加载/错误重试，
 * 顶部液态玻璃返回与「用其他应用打开」。
 */
@Composable
fun AudioPlayerScreen(
    file: File,
    title: String,
    zh: Boolean,
    onBack: () -> Unit,
    onOpenExternal: (() -> Unit)? = null,
) {
    val motion = WeTheme.motion
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var prepared by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var completed by remember { mutableStateOf(false) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableIntStateOf(0) }
    var seekFraction by remember { mutableStateOf<Float?>(null) }

    fun togglePlay() {
        val mp = mediaPlayer ?: return
        if (!prepared) return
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
    }

    fun seekBy(deltaMs: Long) {
        val mp = mediaPlayer ?: return
        if (!prepared || durationMs <= 0L) return
        val target = (positionMs + deltaMs).coerceIn(0L, durationMs)
        runCatching { mp.seekTo(target.toInt()) }
        positionMs = target
        if (target < durationMs) completed = false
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
            WeToast.error(if (zh) "当前音频不支持 ${speedLabel(value)} 倍速" else "Speed not supported")
        }
    }

    DisposableEffect(file.absolutePath, retryTick) {
        prepared = false
        playing = false
        completed = false
        errorText = null
        durationMs = 0L
        positionMs = 0L
        val mp = MediaPlayer()
        var created = false
        runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            mp.setDataSource(file.absolutePath)
            mp.isLooping = false
            mp.setOnPreparedListener { player ->
                prepared = true
                durationMs = player.duration.coerceAtLeast(0).toLong()
                runCatching {
                    val params = player.playbackParams
                    params.speed = speed
                    params.pitch = 1f
                    player.playbackParams = params
                }
                runCatching { player.start() }
                playing = true
            }
            mp.setOnCompletionListener {
                completed = true
                playing = false
                positionMs = durationMs
            }
            mp.setOnErrorListener { _, _, _ ->
                errorText = if (zh) "音频无法播放（格式不受支持）" else "Cannot play this audio"
                playing = false
                WeToast.error(errorText.orEmpty())
                true
            }
            mp.prepareAsync()
            mediaPlayer = mp
            created = true
        }.onFailure {
            runCatching { mp.release() }
            errorText = if (zh) "音频无法播放" else "Cannot play this audio"
            WeToast.error(errorText.orEmpty())
        }
        onDispose {
            if (created) {
                runCatching { mp.release() }
                if (mediaPlayer === mp) mediaPlayer = null
            }
        }
    }

    LaunchedEffect(playing, mediaPlayer) {
        val mp = mediaPlayer
        if (mp == null) return@LaunchedEffect
        while (playing && isActive) {
            runCatching { positionMs = mp.currentPosition.toLong() }
            delay(100L)
        }
    }

    val transition = rememberInfiniteTransition(label = "audioPlayer")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (motion.reduceMotion) 1 else 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "discRotation",
    )
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (motion.reduceMotion) 1 else 2300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "soundWave",
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0B1511), Color(0xFF13231C), Color(0xFF0A120F)),
                ),
            ),
    ) {
        // 背景氛围光
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(AudioMint.copy(alpha = 0.12f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.34f),
                    radius = size.width * 0.8f,
                ),
                radius = size.width * 0.8f,
                center = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.34f),
            )
        }

        Column(Modifier.fillMaxSize()) {
            MediaTopBar(
                title = title,
                subtitle = if (prepared) {
                    "${if (zh) "音频" else "Audio"} · ${formatClock(durationMs)} · ${formatFileSize(file.length())}"
                } else {
                    if (zh) "音频播放" else "Audio player"
                },
                zh = zh,
                onBack = onBack,
                actionText = if (zh) "用其他应用打开" else "Open in another app",
                onAction = onOpenExternal,
                actionIcon = WeIcons.Link,
            )

            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(start = 26.dp, end = 26.dp, bottom = 132.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(24.dp))
                // 唱片 + 声波扩散
                Box(Modifier.size(246.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        if (playing && !motion.reduceMotion) {
                            for (i in 0..1) {
                                val f = (pulse + i * 0.5f) % 1f
                                val radius = size.minDimension * 0.30f + size.minDimension * 0.19f * f
                                drawCircle(
                                    color = AudioSand.copy(alpha = (1f - f) * 0.26f),
                                    radius = radius,
                                    style = Stroke(width = 1.6.dp.toPx()),
                                )
                            }
                        }
                    }
                    Box(
                        Modifier
                            .size(212.dp)
                            .graphicsLayer { rotationZ = if (playing) rotation else 0f },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            val r = size.minDimension / 2f
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0xFF335246), Color(0xFF15251E), Color(0xFF0A120F)),
                                    center = center,
                                    radius = r,
                                ),
                                radius = r,
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.10f),
                                radius = r - 1.dp.toPx(),
                                style = Stroke(width = 1.dp.toPx()),
                            )
                            listOf(0.93f, 0.86f, 0.79f, 0.72f, 0.65f, 0.58f).forEach { f ->
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.05f),
                                    radius = r * f,
                                    style = Stroke(width = 1.dp.toPx()),
                                )
                            }
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color(0xFFF3DA9E), Color(0xFFC79A52)),
                                    center = center,
                                    radius = r * 0.34f,
                                ),
                                radius = r * 0.34f,
                            )
                            drawCircle(Color(0xFF101814).copy(alpha = 0.85f), radius = r * 0.07f)
                        }
                        WeIcon(
                            WeIcons.Horn,
                            contentDescription = null,
                            size = 34.dp,
                            tint = Color(0xFF1B261F),
                        )
                    }
                }

                Spacer(Modifier.height(26.dp))
                WeText(
                    text = title,
                    style = WeTheme.type.title2,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                WeText(
                    text = listOf(
                        if (zh) "应用内音频播放" else "In-app audio",
                        formatFileSize(file.length()),
                    ).joinToString(" · "),
                    style = WeTheme.type.caption1,
                    color = Color.White.copy(alpha = 0.55f),
                )

                Spacer(Modifier.weight(0.55f))

                val error = errorText
                if (error != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f)),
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
                                .background(Color.White.copy(alpha = 0.16f))
                                .pressable(onClick = {
                                    errorText = null
                                    retryTick += 1
                                })
                                .padding(horizontal = 22.dp, vertical = 10.dp),
                        ) {
                            WeText(text = if (zh) "重试" else "Retry", style = WeTheme.type.callout, color = Color.White)
                        }
                    }
                } else if (!prepared) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        VideoSpinner(Modifier.size(36.dp))
                        Spacer(Modifier.height(12.dp))
                        WeText(
                            text = if (zh) "正在加载音频…" else "Loading audio…",
                            style = WeTheme.type.caption1,
                            color = Color.White.copy(alpha = 0.75f),
                        )
                    }
                } else {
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
                            color = Color.White.copy(alpha = 0.65f),
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    VideoSeekBar(
                        fraction = if (durationMs > 0L) {
                            (seekFraction ?: (positionMs.toFloat() / durationMs.toFloat())).coerceIn(0f, 1f)
                        } else {
                            0f
                        },
                        onPreview = { seekFraction = it },
                        onSeek = { f ->
                            seekFraction = null
                            seekToFraction(f)
                        },
                        onCancel = { seekFraction = null },
                        accentStart = AudioSand,
                        accentEnd = AudioMint,
                    )
                }

                Spacer(Modifier.height(18.dp))
            }
        }

        // 倍速选择面板（底部控件上方浮层）
        AnimatedVisibility(
            visible = speedMenuOpen,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 150.dp),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.linearGradient(listOf(Color(0xF71E2824), Color(0xF7111714))))
                    .border(1.dp, AudioSand.copy(alpha = 0.28f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                WeText(
                    text = if (zh) "播放速度" else "Playback speed",
                    style = WeTheme.type.caption2,
                    color = Color.White.copy(alpha = 0.62f),
                )
                Spacer(Modifier.height(9.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SPEED_OPTIONS.forEach { option ->
                        val selected = kotlin.math.abs(option - speed) < 0.001f
                        Box(
                            Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(if (selected) AudioSand else Color.White.copy(alpha = 0.10f))
                                .border(1.dp, if (selected) Color.Transparent else Color.White.copy(alpha = 0.16f), CircleShape)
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

        // 底部控制区
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000), Color(0xF2000000))))
                .navigationBarsPadding()
                .padding(start = 22.dp, end = 22.dp, bottom = 22.dp, top = 34.dp),
        ) {
            if (prepared && errorText == null) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    // 倍速
                    Box(
                        Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(if (speedMenuOpen) AudioSand else Color.White.copy(alpha = 0.14f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                            .pressable(onClick = { speedMenuOpen = !speedMenuOpen })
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
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .pressable(onClick = { seekBy(-10_000L) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeText(text = "−10s", style = WeTheme.type.caption2, color = Color.White)
                    }
                    // 播放 / 暂停 / 重播
                    Box(
                        Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .pressable(onClick = { togglePlay() }),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(
                            icon = if (completed) WeIcons.Refresh else if (playing) WeIcons.Pause else WeIcons.Play,
                            contentDescription = when {
                                completed -> if (zh) "重播" else "Replay"
                                playing -> if (zh) "暂停" else "Pause"
                                else -> if (zh) "播放" else "Play"
                            },
                            size = 28.dp,
                            tint = Color(0xFF101613),
                        )
                    }
                    // 前进 10 秒
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .pressable(onClick = { seekBy(10_000L) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeText(text = "+10s", style = WeTheme.type.caption2, color = Color.White)
                    }
                    // 状态胶囊：播放中/已暂停/已完成
                    Box(
                        Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(AudioMint.copy(alpha = 0.16f))
                            .border(1.dp, AudioMint.copy(alpha = 0.35f), CircleShape)
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeText(
                            text = when {
                                completed -> if (zh) "已播完" else "Finished"
                                playing -> if (zh) "播放中" else "Playing"
                                else -> if (zh) "已暂停" else "Paused"
                            },
                            style = WeTheme.type.caption1,
                            color = AudioMint,
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

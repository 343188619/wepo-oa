package org.wepo2021.office.feature.accel.ui

import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.feature.accel.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 每日全球加速宣导（依据参考模块 AnthemGate.kt 移植）：
 * 上午、下午各需观看 15 秒宣导视频后才能启动加速；观看记录按「用户 + 日期 + 时段」保存在本机。
 */
object AnthemGate {
    const val REQUIRED_SECONDS = 15
    private const val PREFS = "wepo_anthem_gate"
    private val beijing: TimeZone get() = TimeZone.getTimeZone("Asia/Shanghai")

    fun now(): Calendar = Calendar.getInstance(beijing).apply { time = Date() }

    /** AM = 凌晨到 11:59，PM = 12:00 到 23:59（北京时间）。 */
    fun session(): String = if (now().get(Calendar.HOUR_OF_DAY) < 12) "AM" else "PM"

    fun dayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).apply { timeZone = beijing }.format(Date())

    fun label(session: String): String = if (session == "PM") "下午" else "上午"

    private fun key(userId: String, session: String) = "${userId}_${dayKey()}_$session"

    fun watched(context: Context, userId: String, session: String = session()): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key(userId, session), false)

    fun mark(context: Context, userId: String, session: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(key(userId, session), true).apply()
    }
}

@Composable
fun AnthemGateDialog(
    userId: String,
    session: String,
    zh: Boolean,
    onCancel: () -> Unit,
    onComplete: () -> Unit,
) {
    val context = LocalContext.current
    val targetMs = AnthemGate.REQUIRED_SECONDS * 1000L
    var watchedMs by remember { mutableLongStateOf(0L) }
    var videoView by remember { mutableStateOf<VideoView?>(null) }
    var prepared by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val done = watchedMs >= targetMs
    val sand = Color(0xFFE9C57C)
    val mint = Color(0xFF8FE3BC)
    val ink = Color(0xFF0F1E17)
    val progress by animateFloatAsState(
        targetValue = (watchedMs.toFloat() / targetMs).coerceIn(0f, 1f),
        label = "anthemProgress",
    )
    val seconds = (watchedMs / 1000L).toInt().coerceAtMost(AnthemGate.REQUIRED_SECONDS)

    LaunchedEffect(videoView, prepared) {
        val vv = videoView ?: return@LaunchedEffect
        if (!prepared) return@LaunchedEffect
        var last = vv.currentPosition
        while (true) {
            delay(200)
            if (watchedMs >= targetMs) break
            if (!vv.isPlaying) {
                last = vv.currentPosition
                continue
            }
            val pos = vv.currentPosition
            if (pos >= last) {
                val delta = pos - last
                if (delta in 1..1200) watchedMs = (watchedMs + delta).coerceAtMost(targetMs)
            }
            last = pos
        }
    }

    DisposableEffect(Unit) {
        onDispose { videoView?.stopPlayback() }
    }
    BackHandler(enabled = true) { onCancel() }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        org.wepo2021.office.designsystem.material.ConfigureWeEdgeToEdgeWindow()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xFF04100C),
                        0.45f to Color(0xFF0D231B),
                        1f to Color(0xFF04100C),
                    ),
                ),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 70.dp)
                    .fillMaxWidth()
                    .aspectRatio(1280f / 544f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black)
                    .border(
                        0.8.dp,
                        Brush.verticalGradient(listOf(Color(0x40E9C57C), Color(0x14FFFFFF))),
                        RoundedCornerShape(18.dp),
                    ),
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            try {
                                setVideoURI(Uri.parse("android.resource://${ctx.packageName}/${R.raw.anthem_mv}"))
                            } catch (e: Exception) {
                                error = if (zh) "视频加载失败" else "Failed to load video"
                            }
                            setOnPreparedListener { mp ->
                                prepared = true
                                mp.isLooping = false
                                mp.setVolume(1f, 1f)
                                start()
                            }
                            setOnCompletionListener {
                                // 不足 15 秒就循环播放，避免用户等不到进度。
                                if (watchedMs < targetMs) {
                                    seekTo(0)
                                    start()
                                }
                            }
                            setOnErrorListener { _, _, _ ->
                                error = if (zh) "视频播放失败，请重试" else "Playback failed, please retry"
                                true
                            }
                            videoView = this
                        }
                    },
                    update = { videoView = it },
                )
                if (!prepared && error == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.CircularProgressIndicator(
                            color = mint,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
                error?.let { message ->
                    Box(
                        Modifier.fillMaxSize().background(Color(0xCC000000)),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeText(text = message, style = WeTheme.type.subhead, color = Color.White)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Brush.verticalGradient(listOf(sand, mint))),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    WeText(
                        text = if (zh) "每日${AnthemGate.label(session)}宣导" else "Daily briefing · ${session}",
                        style = WeTheme.type.headline,
                        color = Color.White,
                    )
                    WeText(
                        text = if (zh) "观看 ${AnthemGate.REQUIRED_SECONDS} 秒后即可开启全球加速"
                        else "Watch ${AnthemGate.REQUIRED_SECONDS}s to enable acceleration",
                        style = WeTheme.type.caption1,
                        color = Color(0xB3FFFFFF),
                    )
                }
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(Color(0x1FFFFFFF))
                        .border(1.dp, Color(0x33FFFFFF), CircleShape)
                        .pressable(onClick = onCancel, scaleDown = 0.94f)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    WeText(
                        text = if (zh) "取消" else "Cancel",
                        style = WeTheme.type.footnote,
                        color = Color(0xCCFFFFFF),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE604100C))))
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp)
                    .padding(top = 26.dp, bottom = 20.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WeText(
                        text = if (zh) "已观看 " else "Watched ",
                        style = WeTheme.type.caption1,
                        color = Color(0x99FFFFFF),
                    )
                    WeText(
                        text = "$seconds",
                        style = WeTheme.type.callout.copy(fontWeight = FontWeight.Bold),
                        color = if (done) sand else mint,
                    )
                    WeText(
                        text = " / ${AnthemGate.REQUIRED_SECONDS} ${if (zh) "秒" else "s"}",
                        style = WeTheme.type.caption1,
                        color = Color(0x99FFFFFF),
                        modifier = Modifier.weight(1f),
                    )
                    WeText(
                        text = if (done) (if (zh) "已完成" else "Completed") else (if (zh) "播放中" else "Playing"),
                        style = WeTheme.type.caption2,
                        color = if (done) sand else Color(0x99FFFFFF),
                    )
                }
                Spacer(Modifier.height(9.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x24FFFFFF))
                        .border(0.6.dp, Color(0x1AFFFFFF), RoundedCornerShape(4.dp)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Brush.horizontalGradient(listOf(mint, sand))),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (done) Brush.linearGradient(listOf(sand, Color(0xFFF3DDAE)))
                            else Brush.linearGradient(listOf(Color(0x1FFFFFFF), Color(0x14FFFFFF))),
                        )
                        .pressable(
                            enabled = done,
                            scaleDown = 0.97f,
                            onClick = {
                                if (!done) return@pressable
                                videoView?.stopPlayback()
                                onComplete()
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    WeText(
                        text = if (done) {
                            if (zh) "继续开启加速" else "Continue to connect"
                        } else {
                            if (zh) "请先观看 ${AnthemGate.REQUIRED_SECONDS} 秒" else "Please watch ${AnthemGate.REQUIRED_SECONDS}s"
                        },
                        style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                        color = if (done) ink else Color(0x80FFFFFF),
                    )
                }
                Spacer(Modifier.height(10.dp))
                WeText(
                    text = if (zh) "每天上午、下午各需观看一次；观看记录仅保存在本机，用于本次启动校验。"
                    else "Required once each morning and afternoon. Records stay on this device.",
                    style = WeTheme.type.caption2,
                    color = Color(0x80FFFFFF),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

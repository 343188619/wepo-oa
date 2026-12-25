package org.wepo2021.office.navigation

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color as AndroidColor
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.wepo2021.office.core.AppContainer
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.ui.ProgressHub
import org.wepo2021.office.core.ui.WeToast
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/* ------------------------------ 通话图标 ------------------------------ */

private fun callIcon(name: String, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.White),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) { block() }
    }.build()

private val CallIcons by lazy {
    object {
        val Mic = callIcon("mic") {
            moveTo(9f, 6f); curveTo(9f, 4f, 10.2f, 3f, 12f, 3f); curveTo(13.8f, 3f, 15f, 4f, 15f, 6f)
            lineTo(15f, 11f); curveTo(15f, 13f, 13.8f, 14f, 12f, 14f); curveTo(10.2f, 14f, 9f, 13f, 9f, 11f); close()
            moveTo(5.5f, 11f); curveTo(5.5f, 15f, 8.2f, 17.5f, 12f, 17.5f); curveTo(15.8f, 17.5f, 18.5f, 15f, 18.5f, 11f)
            moveTo(12f, 17.5f); lineTo(12f, 21f)
            moveTo(8.5f, 21f); lineTo(15.5f, 21f)
        }
        val MicOff = callIcon("micOff") {
            moveTo(9f, 9f); lineTo(9f, 6f); curveTo(9f, 4f, 10.2f, 3f, 12f, 3f); curveTo(13.8f, 3f, 15f, 4f, 15f, 6f)
            lineTo(15f, 11f); curveTo(15f, 12.4f, 14.4f, 13.2f, 13.4f, 13.8f)
            moveTo(5.5f, 11f); curveTo(5.5f, 15f, 8.2f, 17.5f, 12f, 17.5f); curveTo(13.4f, 17.5f, 14.7f, 17.1f, 15.8f, 16.4f)
            moveTo(12f, 17.5f); lineTo(12f, 21f); moveTo(8.5f, 21f); lineTo(15.5f, 21f)
            moveTo(4.5f, 4f); lineTo(19.5f, 20f)
        }
        val Video = callIcon("video") {
            moveTo(3.5f, 7f); lineTo(3.5f, 17f); curveTo(3.5f, 18f, 4.2f, 18.5f, 5.2f, 18.5f)
            lineTo(13.3f, 18.5f); curveTo(14.3f, 18.5f, 15f, 18f, 15f, 17f); lineTo(15f, 7f)
            curveTo(15f, 6f, 14.3f, 5.5f, 13.3f, 5.5f); lineTo(5.2f, 5.5f); curveTo(4.2f, 5.5f, 3.5f, 6f, 3.5f, 7f); close()
            moveTo(15f, 10.4f); lineTo(20.5f, 7f); lineTo(20.5f, 17f); lineTo(15f, 13.6f)
        }
        val VideoOff = callIcon("videoOff") {
            moveTo(3.5f, 8.6f); curveTo(3.5f, 6.8f, 4.3f, 5.8f, 6f, 5.8f); lineTo(12.5f, 5.8f)
            moveTo(15f, 9.2f); lineTo(15f, 17f); curveTo(15f, 18f, 14.3f, 18.5f, 13.3f, 18.5f); lineTo(5.2f, 18.5f)
            curveTo(4.2f, 18.5f, 3.5f, 18f, 3.5f, 17f); lineTo(3.5f, 8.6f)
            moveTo(15f, 10.4f); lineTo(20.5f, 7f); lineTo(20.5f, 17f); lineTo(17.4f, 15.2f)
            moveTo(4.5f, 4f); lineTo(19.5f, 20f)
        }
        val Speaker = callIcon("speaker") {
            moveTo(3.5f, 9.2f); lineTo(7.4f, 9.2f); lineTo(12.5f, 5f); lineTo(12.5f, 19f); lineTo(7.4f, 14.8f); lineTo(3.5f, 14.8f); close()
            moveTo(15.5f, 9f); curveTo(17.2f, 10.2f, 17.2f, 13.8f, 15.5f, 15f)
            moveTo(18.2f, 6.6f); curveTo(21.4f, 9.2f, 21.4f, 14.8f, 18.2f, 17.4f)
        }
        val Earpiece = callIcon("earpiece") {
            moveTo(6.6f, 3.6f); lineTo(9.4f, 3.6f); lineTo(10.9f, 7.4f); lineTo(8.8f, 9.2f)
            curveTo(9.6f, 11.7f, 12.3f, 14.4f, 14.8f, 15.2f); lineTo(16.6f, 13.1f); lineTo(20.4f, 14.6f); lineTo(20.4f, 17.4f)
            curveTo(20.4f, 18.7f, 19.4f, 19.8f, 18.1f, 18.9f)
            curveTo(10.4f, 17.6f, 6.4f, 13.6f, 5.1f, 5.9f); curveTo(4.6f, 4.6f, 5.5f, 3.6f, 6.6f, 3.6f); close()
        }
        val Phone = callIcon("phone") {
            moveTo(6.8f, 3.5f); lineTo(9.6f, 3.5f); lineTo(11.1f, 7.4f); lineTo(9f, 9.2f)
            curveTo(9.8f, 11.8f, 12.2f, 14.2f, 14.8f, 15f); lineTo(16.6f, 12.9f); lineTo(20.5f, 14.4f); lineTo(20.5f, 17.2f)
            curveTo(20.5f, 18.6f, 19.5f, 19.7f, 18.1f, 18.8f)
            curveTo(10.3f, 17.5f, 6.5f, 13.7f, 5.2f, 5.9f); curveTo(4.7f, 4.5f, 5.6f, 3.5f, 6.8f, 3.5f); close()
        }
        val Hangup = callIcon("hangup") {
            moveTo(3.2f, 15.6f); curveTo(6.8f, 9.8f, 17.2f, 9.8f, 20.8f, 15.6f)
            lineTo(17.6f, 18.1f); lineTo(15.4f, 15.2f); curveTo(13.6f, 14.4f, 10.4f, 14.4f, 8.6f, 15.2f)
            lineTo(6.4f, 18.1f); close()
        }
        val Record = callIcon("record") {
            moveTo(12f, 4.5f); curveTo(16.1f, 4.5f, 19.5f, 7.9f, 19.5f, 12f); curveTo(19.5f, 16.1f, 16.1f, 19.5f, 12f, 19.5f)
            curveTo(7.9f, 19.5f, 4.5f, 16.1f, 4.5f, 12f); curveTo(4.5f, 7.9f, 7.9f, 4.5f, 12f, 4.5f); close()
        }
        val Stop = callIcon("stop") {
            moveTo(7f, 7f); lineTo(17f, 7f); lineTo(17f, 17f); lineTo(7f, 17f); close()
        }
    }
}

private val timePattern = Regex("^\\d{1,3}:\\d{2}$")
private val endKeywords = listOf("拒绝", "已结束", "无人接听", "取消呼叫", "不在线", "通话中", "无法使用", "无法发起", "通话已结束")

/**
 * 原生通话界面（主叫 / 被叫共用）：
 * - 底层 WebView 继续运行 Web 端 WebRTC 引擎（/call/:callId），CSS 被裁成纯视频舞台；
 * - 上层 Compose 绘制头像、姓名、职务与部门、通话时长、静音/摄像头/免提/听筒/录音/挂断；
 * - 录音为本地麦克风 AAC（.m4a），结束或停止时自动上传到云盘根目录。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CallScreen(
    container: AppContainer,
    callId: String,
    peerId: String,
    peerName: String,
    peerTitle: String,
    peerDept: String,
    peerAvatar: String?,
    mode: String,
    role: String,
    /** 单聊会话 id：主叫 90 秒无人接听时发送未接来电卡片。 */
    conversationId: String = "",
    onClose: (String?) -> Unit,
) {
    val context = LocalContext.current
    val zh = LocalStrings.current === ZhStrings
    val isVideo = mode == "video"
    val scope = rememberCoroutineScope()

    var webView by remember { mutableStateOf<WebView?>(null) }
    var statusText by remember { mutableStateOf(if (role == "caller") "正在呼叫…" else "正在连接…") }
    var hasRemote by remember { mutableStateOf(false) }
    var path by remember { mutableStateOf("") }
    var pageError by remember { mutableStateOf<String?>(null) }
    var micOn by remember { mutableStateOf(true) }
    var camOn by remember { mutableStateOf(isVideo) }
    var speakerOn by remember { mutableStateOf(isVideo) }
    var recording by remember { mutableStateOf(false) }
    var recSeconds by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    var closing by remember { mutableStateOf(false) }
    var hangupRequested by remember { mutableStateOf(false) }
    var startedAt by remember { mutableStateOf(0L) }
    var mediaFailure by remember { mutableStateOf<String?>(null) }
    var pageLoadKey by remember { mutableIntStateOf(0) }
    var rendererKey by remember { mutableIntStateOf(0) }
    // 接通提示音只播一次；挂断提示音只播一次（手动挂断 / 对方挂断 / 拒接共用）
    var connectedTonePlayed by remember { mutableStateOf(false) }
    var endTonePlayed by remember { mutableStateOf(false) }
    // 对方已接听（收到 call:accepted）：回铃音立即停止，等待媒体连接后播接通提示音
    var peerAccepted by remember { mutableStateOf(false) }
    fun playEndToneOnce() {
        if (!endTonePlayed) {
            endTonePlayed = true
            CallTones.playHangup(context)
        }
    }

    val recorder = remember { CallRecorder(context) }
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val callUrl = remember(callId, peerId, peerName, mode, role) {
        webCallUrl(container, callId, peerId, peerName, mode, role)
    }

    // 通话前确保 Android 运行时权限已授予（WebView 内 getUserMedia 才能成功）；缺失则先申请再加载页面
    val requiredPerms = remember(isVideo) {
        if (isVideo) {
            arrayOf(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.CAMERA)
        } else {
            arrayOf(android.Manifest.permission.RECORD_AUDIO)
        }
    }
    fun allPermsGranted(): Boolean = requiredPerms.all {
        androidx.core.content.ContextCompat.checkSelfPermission(context, it) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    var permissionsGranted by remember { mutableStateOf(allPermsGranted()) }
    var permissionDenied by remember { mutableStateOf(false) }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        permissionsGranted = allPermsGranted()
        permissionDenied = !permissionsGranted
    }
    LaunchedEffect(Unit) {
        if (!permissionsGranted) {
            runCatching { permissionLauncher.launch(requiredPerms) }
        }
    }

    androidx.activity.compose.BackHandler(enabled = true) {
        if (!hangupRequested) {
            hangupRequested = true
            playEndToneOnce()
            mainHandler.post {
                runCatching {
                    webView?.evaluateJavascript(
                        "(function(){var b=document.querySelector('button[aria-label=\"挂断\"]');if(b){b.click();return true;}return false;})()",
                        null,
                    )
                }
            }
        }
    }

    val connected = timePattern.matches(statusText.trim()) || (hasRemote && statusText.isBlank())
    val isMediaFailure = mediaFailure != null || statusText.contains("无法使用麦克风") ||
        statusText.contains("无法使用摄像头") || statusText.contains("无法访问摄像头")
    // 媒体获取失败（麦克风/摄像头不可用）不直接挂断退出，而是停留展示原因与「重试 / 返回」
    val endedNow = !isMediaFailure && (path.startsWith("/chat") || endKeywords.any { statusText.contains(it) })

    fun applyRoute(speaker: Boolean) {
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = audioManager.availableCommunicationDevices
                val type = if (speaker) AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                devices.firstOrNull { it.type == type }?.let { audioManager.setCommunicationDevice(it) }
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = speaker
            }
        }
    }

    fun jsEval(code: String) {
        mainHandler.post { runCatching { webView?.evaluateJavascript(code, null) } }
    }

    fun clickWebButton(ariaLabel: String) {
        jsEval("(function(){var b=document.querySelector('button[aria-label=\"$ariaLabel\"]');if(b){b.click();return true;}return false;})()")
    }

    suspend fun uploadRecording(file: File, stamp: Long, onProgress: ((Float) -> Unit)? = null): String? {
        val bytes = withContext(Dispatchers.IO) {
            if (file.exists() && file.length() > 0) file.readBytes() else null
        } ?: return null
        if (bytes.size > 24 * 1024 * 1024) return null
        val dataUrl = "data:audio/mp4;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        val whenText = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.getDefault()).format(Date(stamp))
        val name = "通话录音-${peerName.ifBlank { "同事" }}-$whenText.m4a"
        return when (
            container.workbench.uploadFile(
                name = name,
                dataUrl = dataUrl,
                parentId = null,
                source = "drive",
                onProgress = onProgress,
            )
        ) {
            is ApiResult.Ok -> name
            is ApiResult.Err -> null
        }
    }

    fun stopAndUpload(onDone: (String?) -> Unit) {
        val stamp = startedAt.takeIf { it > 0L } ?: System.currentTimeMillis()
        val wasRecording = recording
        recording = false
        recSeconds = 0
        if (!wasRecording) {
            onDone(null)
            return
        }
        notice = if (zh) "正在保存录音到云盘…" else "Saving recording to cloud drive…"
        val file = recorder.stop()
        if (file == null || !file.exists() || file.length() <= 0L) {
            notice = if (zh) "录音失败，未生成音轨" else "Recording failed"
            WeToast.error(notice.orEmpty())
            onDone(null)
            return
        }
        scope.launch {
            val handle = ProgressHub.start(
                title = if (zh) "正在上传通话录音" else "Uploading call recording",
                detail = peerName.ifBlank { null },
                fraction = 0f,
            )
            val name = uploadRecording(file, stamp) { p -> if (p >= 0f) handle.update(p) }
            handle.dismiss()
            runCatching { file.delete() }
            notice = if (name != null) {
                if (zh) "录音已保存到云盘：$name" else "Recording saved to cloud drive: $name"
            } else {
                if (zh) "录音上传失败，请检查网络" else "Upload failed"
            }
            if (name != null) WeToast.success(notice.orEmpty()) else WeToast.error(notice.orEmpty())
            onDone(name)
        }
    }

    fun finish(message: String?) {
        if (closing) return
        closing = true
        if (recording) {
            stopAndUpload { name ->
                val msg = when {
                    name != null -> if (message.isNullOrBlank()) (if (zh) "录音已保存到云盘：$name" else "Recording saved: $name") else "$message · ${if (zh) "录音已存云盘" else "recording saved"}"
                    else -> message
                }
                mainHandler.post { onClose(msg) }
            }
        } else {
            onClose(message)
        }
    }

    // 页面状态回调：桥接把 web 状态、远端流、是否回到 /chat 告诉原生
    val bridge = remember {
        object {
            @JavascriptInterface
            fun onState(state: String, remote: Boolean, local: Boolean, currentPath: String) {
                mainHandler.post {
                    val failure = state.contains("无法使用麦克风") || state.contains("无法使用摄像头") ||
                        state.contains("无法访问摄像头") || state.contains("无法访问麦克风")
                    if (failure) {
                        // 停留展示媒体失败原因，等待用户重试或返回（网页随后会跳到 /chat，这里忽略该跳转）
                        if (mediaFailure == null) mediaFailure = state.ifBlank { "无法使用麦克风或摄像头" }
                        statusText = state.ifBlank { mediaFailure.orEmpty() }
                        hasRemote = false
                        return@post
                    }
                    if (mediaFailure != null) return@post
                    if (state != statusText) statusText = state.ifBlank { statusText }
                    hasRemote = remote
                    if (currentPath.isNotBlank() && currentPath != path) path = currentPath
                    if (startedAt == 0L && (timePattern.matches(state.trim()) || remote)) {
                        startedAt = System.currentTimeMillis()
                    }
                }
            }
        }
    }

    // 深色通话界面上状态栏图标改为浅色，退出时恢复
    val rootView = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(Unit) {
        val activity = rootView.context as? android.app.Activity
        val controller = activity?.let { androidx.core.view.WindowCompat.getInsetsController(it.window, rootView) }
        val prevLight = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        onDispose {
            if (prevLight != null) controller.isAppearanceLightStatusBars = prevLight
        }
    }

    // 退出通话或渲染进程异常时释放 WebView，避免残留渲染进程/画面导致绿屏或闪退
    DisposableEffect(Unit) {
        onDispose {
            runCatching { webView?.stopLoading() }
            runCatching { webView?.destroy() }
            webView = null
        }
    }

    // 退出通话时还原音频路由。
    // 注意：不要在 getUserMedia 之前就切 MODE_IN_COMMUNICATION / 设定通信设备，
    // 部分机型上会干扰 WebView 的音频采集导致「无法使用麦克风」；改为连接建立后再切换路由。
    DisposableEffect(Unit) {
        val prevMode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
        onDispose {
            runCatching { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audioManager.clearCommunicationDevice() }
            runCatching { audioManager.mode = prevMode }
            runCatching {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
            recorder.cancel()
            CallTones.stopOutgoingRingback()
        }
    }

    // Chromium 建立音频流时会重设音频模式，连接后再切换听筒/免提，并在 900ms 后补一次
    LaunchedEffect(connected, hasRemote, mediaFailure) {
        if ((connected || hasRemote) && mediaFailure == null) {
            applyRoute(speakerOn)
            delay(900)
            applyRoute(speakerOn)
        }
    }

    // 通话结束：保存录音（如有）后关闭并回传提示（对方挂断/拒接时播放挂断提示音）
    LaunchedEffect(endedNow) {
        if (endedNow) {
            playEndToneOnce()
            val reason = when {
                statusText.isNotBlank() && !timePattern.matches(statusText.trim()) -> statusText
                else -> null
            }
            finish(reason)
        }
    }

    // 主叫去电回铃音：呼叫中（未接通）循环播放，接通/对方接听/关闭/媒体失败时立即停止
    val ringbackActive = role == "caller" && !connected && !peerAccepted && !closing && !endedNow &&
        mediaFailure == null && pageError == null && permissionsGranted
    DisposableEffect(ringbackActive) {
        if (ringbackActive) CallTones.startOutgoingRingback(context) else CallTones.stopOutgoingRingback()
        onDispose { if (ringbackActive) CallTones.stopOutgoingRingback() }
    }

    // 对方在接通前挂断 / 拒接 / 忙线 / 不在线：原生层直接结束通话页，不再依赖 WebView 内部状态
    val callSignal = CallSignalRelay.latest
    LaunchedEffect(callSignal) {
        val signal = callSignal ?: return@LaunchedEffect
        if (signal.callId != callId) return@LaunchedEffect
        when (signal.type) {
            "call:accepted" -> {
                peerAccepted = true
                CallTones.stopOutgoingRingback()
            }
            "call:rejected" -> {
                playEndToneOnce()
                finish(if (zh) "对方拒绝了通话" else "The call was declined")
            }
            "call:ended" -> {
                playEndToneOnce()
                finish(
                    if (connected) {
                        if (zh) "通话已结束" else "Call ended"
                    } else {
                        if (zh) "对方已挂断" else "The other side hung up"
                    },
                )
            }
            "call:busy" -> {
                playEndToneOnce()
                finish(if (zh) "对方正在通话中" else "The other side is busy")
            }
            "call:unavailable" -> {
                if (role == "caller" && !connected) {
                    val convId = conversationId.ifBlank {
                        container.workspace.bootstrap.value.conversations.firstOrNull { it.peerId == peerId }?.id.orEmpty()
                    }
                    val callerName = container.workspace.bootstrap.value.me?.name.orEmpty()
                    if (convId.isNotBlank()) {
                        container.workspace.sendMissedCallCard(convId, callId, mode, "offline", callerName)
                    }
                    playEndToneOnce()
                    finish(
                        if (convId.isNotBlank()) {
                            if (zh) "对方当前不在线，已发送未接来电卡片提醒回电" else "The other side is offline. A missed-call card was sent."
                        } else {
                            if (zh) "对方当前不在线" else "The other side is offline"
                        },
                    )
                } else {
                    finish(if (zh) "对方当前不在线" else "The other side is offline")
                }
            }
        }
    }

    // 接通提示音：首次接通时播放一次并停止回铃音
    LaunchedEffect(connected) {
        if (connected && !connectedTonePlayed) {
            connectedTonePlayed = true
            CallTones.stopOutgoingRingback()
            CallTones.playConnected(context)
        }
    }

    // 主叫 90 秒无人接听：自动结束呼叫并向对方发送未接来电卡片提醒回电
    LaunchedEffect(role, connected, closing, permissionsGranted, mediaFailure, pageError) {
        if (role != "caller" || connected || closing || !permissionsGranted) return@LaunchedEffect
        if (mediaFailure != null || pageError != null) return@LaunchedEffect
        delay(90_000)
        if (connected || closing || mediaFailure != null) return@LaunchedEffect
        val convId = conversationId.ifBlank {
            container.workspace.bootstrap.value.conversations.firstOrNull { it.peerId == peerId }?.id.orEmpty()
        }
        val callerName = container.workspace.bootstrap.value.me?.name.orEmpty()
        val cardSent = if (convId.isNotBlank()) {
            container.workspace.sendMissedCallCard(
                conversationId = convId,
                callId = callId,
                mode = mode,
                reason = "timeout",
                callerName = callerName,
            ) is ApiResult.Ok
        } else {
            false
        }
        container.workspace.sendCallSignal("call:end", peerId, callId, mode)
        finish(
            when {
                cardSent -> if (zh) "对方 90 秒无人接听，已发送未接来电卡片提醒回电" else "No answer in 90 seconds. A missed-call card was sent."
                else -> if (zh) "对方 90 秒无人接听，已结束呼叫" else "No answer in 90 seconds. Call ended."
            },
        )
    }

    // 挂断兜底：网页无响应时 1.2 秒后直接发送 call:end 并退出
    LaunchedEffect(hangupRequested) {
        if (hangupRequested) {
            delay(1_200)
            if (!closing) {
                container.workspace.sendCallSignal("call:end", peerId, callId, mode)
                finish(null)
            }
        }
    }

    // 录音计时
    LaunchedEffect(recording) {
        if (recording) {
            recSeconds = 0
            while (recording) {
                delay(1_000)
                recSeconds += 1
            }
        }
    }

    // 提示自动消失
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(4_500)
            notice = null
        }
    }

    val statusLine = when {
        pageError != null -> pageError!!
        connected -> statusText.trim()
        statusText.isNotBlank() -> statusText
        role == "caller" -> "正在呼叫…"
        else -> "正在连接…"
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF070B10))) {
        // 底层：WebRTC 引擎（视频通话时就是远端画面；语音通话时被原生层完全遮住）
        if (permissionsGranted) {
        androidx.compose.runtime.key(rendererKey) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                runCatching { WebView.setWebContentsDebuggingEnabled(true) }
                // 部分机型 WebView 内核缺失/正在更新时构造会抛异常：兜底展示错误页而不是让整个 App 崩溃
                val created = runCatching {
                    WebView(ctx).apply {
                        setBackgroundColor(AndroidColor.BLACK)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.allowFileAccess = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.userAgentString = settings.userAgentString + " WepoApp/1.0"
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        addJavascriptInterface(bridge, "WepoCallNative")
                        webChromeClient = object : WebChromeClient() {
                            override fun onPermissionRequest(request: PermissionRequest) {
                                val allowed = request.resources.filter {
                                    it == PermissionRequest.RESOURCE_AUDIO_CAPTURE ||
                                        it == PermissionRequest.RESOURCE_VIDEO_CAPTURE ||
                                        it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                                }
                                runCatching {
                                    if (allowed.isEmpty()) request.deny() else request.grant(allowed.toTypedArray())
                                }
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val target = request?.url?.toString() ?: return false
                                if (target.contains("/chat")) {
                                    // 媒体失败时停留在原生错误页（等待重试/返回），不因网页跳 /chat 而退出
                                    if (mediaFailure == null) finish(null)
                                    return true
                                }
                                return false
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                injectCallStageJs(view)
                                mainHandler.postDelayed({ injectCallStageJs(view) }, 450)
                                mainHandler.postDelayed({ injectCallStageJs(view) }, 1400)
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                err: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    pageError = if (zh) "通话页面加载失败，请检查网络后重试" else "Failed to load the call page"
                                }
                            }

                            override fun onRenderProcessGone(view: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                                // WebView 渲染进程崩溃（常见表现为绿屏/闪退）时不拖垮整个 App：销毁旧视图并自动重建
                                runCatching { view?.destroy() }
                                if (webView === view) webView = null
                                notice = if (zh) "通话页面渲染异常，正在自动恢复…" else "Renderer crashed. Recovering…"
                                statusText = if (role == "caller") "正在呼叫…" else "正在连接…"
                                hasRemote = false
                                path = ""
                                pageError = null
                                mainHandler.post { rendererKey += 1 }
                                return true
                            }
                        }
                        webView = this
                        loadUrl(callUrl)
                    }
                }.getOrNull()
                created ?: android.view.View(ctx).also {
                    pageError = if (zh) "无法初始化通话组件，请重启应用后重试" else "Failed to initialize the call view"
                }
            },
            update = { view -> if (view is WebView && webView !== view) webView = view },
        )
        }
        }

        // 语音通话：原生界面完全盖住网页；视频通话：让远端视频透出，仅叠加渐变与控件
        if (!isVideo) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF0D2B2E), Color(0xFF081216), Color(0xFF05080B)),
                        ),
                    ),
            )
        } else {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0xCC05080B),
                            0.28f to Color(0x0005080B),
                            0.68f to Color(0x0005080B),
                            1f to Color(0xE605080B),
                        ),
                    ),
            )
        }

        // 顶部：头像 + 姓名 + 职务·部门 + 时长
        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeAvatar(name = peerName.ifBlank { "?" }, size = 42.dp, url = peerAvatar)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    WeText(
                        text = peerName.ifBlank { "同事" },
                        style = WeTheme.type.title3.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                    )
                    val meta = listOf(peerTitle, peerDept).filter { it.isNotBlank() }.joinToString(" · ")
                    if (meta.isNotBlank()) {
                        WeText(
                            text = meta,
                            style = WeTheme.type.caption1,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                        )
                    }
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    WeText(
                        text = if (isVideo) "视频通话" else "语音通话",
                        style = WeTheme.type.caption2,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                }
            }
            if (notice != null) {
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xB3000000))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    WeText(text = notice!!, style = WeTheme.type.caption1, color = Color.White)
                }
            }
        }

        // 语音通话（或视频尚未有远端画面）：居中大头像 + 姓名 + 状态
        if (!isVideo || !connected) {
            Column(
                Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!isVideo) {
                    val pulse by rememberInfiniteTransition(label = "ring").animateFloat(
                        initialValue = 0.92f,
                        targetValue = 1.12f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 1400, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "ringScale",
                    )
                    Box(contentAlignment = Alignment.Center) {
                        if (!connected) {
                            Box(
                                Modifier
                                    .size(188.dp)
                                    .graphicsLayer {
                                        scaleX = pulse
                                        scaleY = pulse
                                        alpha = 0.22f
                                    }
                                    .clip(CircleShape)
                                    .background(Color(0xFF54D6C4)),
                            )
                        }
                        WeAvatar(
                            name = peerName.ifBlank { "?" },
                            size = 132.dp,
                            url = peerAvatar,
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                    WeText(
                        text = peerName.ifBlank { "同事" },
                        style = WeTheme.type.title2.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    val meta = listOf(peerTitle, peerDept).filter { it.isNotBlank() }.joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        WeText(
                            text = meta,
                            style = WeTheme.type.subhead,
                            color = Color.White.copy(alpha = 0.68f),
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    WeText(
                        text = statusLine,
                        style = WeTheme.type.title3.copy(
                            fontWeight = FontWeight.Medium,
                            letterSpacing = if (connected) 2.sp else 0.5.sp,
                        ),
                        color = if (pageError != null) Color(0xFFFF8A80) else Color(0xFF6FE3D2),
                        textAlign = TextAlign.Center,
                    )
                    if (!connected) {
                        Spacer(Modifier.height(8.dp))
                        WeText(
                            text = "端到端加密 · P2P 音视频",
                            style = WeTheme.type.caption2,
                            color = Color.White.copy(alpha = 0.45f),
                        )
                    }
                } else {
                    // 视频通话等待远端画面时显示头像占位
                    WeAvatar(name = peerName.ifBlank { "?" }, size = 112.dp, url = peerAvatar)
                    Spacer(Modifier.height(14.dp))
                    WeText(
                        text = statusLine,
                        style = WeTheme.type.subhead,
                        color = Color.White.copy(alpha = 0.85f),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // 视频通话已连接：顶部下方居中显示时长胶囊（远端画面之上更清晰）
        if (isVideo && connected) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 72.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x80000000))
                    .padding(horizontal = 14.dp, vertical = 5.dp),
            ) {
                WeText(
                    text = statusLine,
                    style = WeTheme.type.caption1.copy(letterSpacing = 1.5.sp),
                    color = Color.White,
                )
            }
        }

        // 底部控制区
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (recording) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xB3261A1A))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF4D4F)),
                    )
                    Spacer(Modifier.width(7.dp))
                    WeText(
                        text = "正在录音 ${recSeconds / 60}:${(recSeconds % 60).toString().padStart(2, '0')} · 结束后自动保存到云盘",
                        style = WeTheme.type.caption2,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CallControl(
                    icon = if (micOn) CallIcons.Mic else CallIcons.MicOff,
                    label = if (micOn) "麦克风" else "已静音",
                    activeOff = !micOn,
                    onClick = {
                        micOn = !micOn
                        clickWebButton("麦克风")
                    },
                )
                if (isVideo) {
                    CallControl(
                        icon = if (camOn) CallIcons.Video else CallIcons.VideoOff,
                        label = if (camOn) "摄像头" else "已关闭",
                        activeOff = !camOn,
                        onClick = {
                            camOn = !camOn
                            clickWebButton("摄像头")
                        },
                    )
                }
                CallControl(
                    icon = CallIcons.Record,
                    label = if (recording) "停止录音" else "录音",
                    highlighted = recording,
                    onClick = {
                        if (recording) {
                            stopAndUpload { name ->
                                if (name != null) notice = if (zh) "录音已保存到云盘：$name" else "Saved: $name"
                            }
                        } else if (!closing) {
                            startedAt = if (startedAt == 0L) System.currentTimeMillis() else startedAt
                            if (recorder.start()) {
                                recording = true
                                notice = if (zh) "已开始录音，停止或结束通话后自动保存到云盘" else "Recording…"
                            } else {
                                notice = if (zh) "无法开始录音（麦克风被占用或未授权）" else "Can't start recording"
                            }
                        }
                    },
                )
                CallControl(
                    icon = if (speakerOn) CallIcons.Speaker else CallIcons.Earpiece,
                    label = if (speakerOn) "免提" else "听筒",
                    highlighted = speakerOn,
                    onClick = {
                        speakerOn = !speakerOn
                        // 连接建立后再切听筒/免提，避免在采集启动前切音频模式
                        if (connected || hasRemote) applyRoute(speakerOn)
                    },
                )
                CallControl(
                    icon = CallIcons.Hangup,
                    label = "挂断",
                    danger = true,
                    onClick = {
                        if (!hangupRequested) {
                            hangupRequested = true
                            playEndToneOnce()
                            clickWebButton("挂断")
                        }
                    },
                )
            }
        }

        // 页面加载失败：给明确的返回入口
        if (pageError != null) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 160.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xCC000000))
                    .pressable(onClick = {
                        container.workspace.sendCallSignal(if (role == "caller") "call:end" else "call:reject", peerId, callId, mode)
                        finish(null)
                    })
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                WeText(text = "返回会话", style = WeTheme.type.callout, color = Color.White)
            }
        }

        // 麦克风/摄像头采集失败：停留说明原因，提供「重试 / 返回」，不再直接挂断退出
        if (permissionsGranted && mediaFailure != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xF2070B10))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    WeAvatar(name = peerName.ifBlank { "?" }, size = 90.dp, url = peerAvatar)
                    Spacer(Modifier.height(20.dp))
                    WeText(
                        text = if (isVideo) "无法使用麦克风或摄像头" else "无法使用麦克风",
                        style = WeTheme.type.title3,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    WeText(
                        text = "请检查系统设置中是否允许「维科办公」访问${if (isVideo) "麦克风和摄像头" else "麦克风"}，确认没有被其他应用占用后重试。",
                        style = WeTheme.type.subhead,
                        color = Color.White.copy(alpha = 0.74f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(24.dp))
                    WeButton(
                        text = "重试",
                        onClick = {
                            mediaFailure = null
                            permissionDenied = false
                            statusText = if (role == "caller") "正在呼叫…" else "正在连接…"
                            path = ""
                            hasRemote = false
                            startedAt = 0L
                            pageError = null
                            permissionsGranted = allPermsGranted()
                            if (permissionsGranted) {
                                pageLoadKey += 1
                                webView?.loadUrl(callUrl)
                            } else {
                                runCatching { permissionLauncher.launch(requiredPerms) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    WeButton(
                        text = "返回",
                        variant = WeButtonVariant.Secondary,
                        onClick = {
                            container.workspace.sendCallSignal(if (role == "caller") "call:end" else "call:reject", peerId, callId, mode)
                            finish(null)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // 权限前置门：未授权时先申请，授权后再加载 WebView，避免 getUserMedia 直接失败
        if (!permissionsGranted) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFF081216))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    WeAvatar(name = peerName.ifBlank { "?" }, size = 90.dp, url = peerAvatar)
                    Spacer(Modifier.height(20.dp))
                    WeText(
                        text = if (permissionDenied) {
                            "需要${if (isVideo) "麦克风和摄像头" else "麦克风"}权限"
                        } else {
                            "正在请求${if (isVideo) "麦克风和摄像头" else "麦克风"}权限…"
                        },
                        style = WeTheme.type.title3,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    WeText(
                        text = "授权后才能发起${if (isVideo) "视频" else "语音"}通话；如已拒绝，请在系统设置中允许维科办公访问${if (isVideo) "麦克风和摄像头" else "麦克风"}。",
                        style = WeTheme.type.subhead,
                        color = Color.White.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(24.dp))
                    WeButton(
                        text = if (permissionDenied) "重新授权" else "允许使用",
                        onClick = {
                            permissionDenied = false
                            runCatching { permissionLauncher.launch(requiredPerms) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    WeButton(
                        text = "返回",
                        variant = WeButtonVariant.Secondary,
                        onClick = { finish(null) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun CallControl(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    activeOff: Boolean = false,
    highlighted: Boolean = false,
    danger: Boolean = false,
) {
    val bg = when {
        danger -> Color(0xFFE5484D)
        highlighted -> Color.White
        activeOff -> Color(0xFFFF5A5F).copy(alpha = 0.9f)
        else -> Color.White.copy(alpha = 0.14f)
    }
    val ink = when {
        danger -> Color.White
        highlighted -> Color(0xFF101418)
        else -> Color.White
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(bg)
                .pressable(onClick = onClick, scaleDown = 0.9f),
            contentAlignment = Alignment.Center,
        ) {
            WeIcon(icon, contentDescription = label, size = 26.dp, tint = ink)
        }
        Spacer(Modifier.height(7.dp))
        WeText(
            text = label,
            style = WeTheme.type.caption2,
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 1,
        )
    }
}

/** 全屏来电界面：大头像呼吸光圈 + 姓名 + 职务·部门 + 拒接/接听。 */
@Composable
fun IncomingCallOverlay(
    peerName: String,
    peerTitle: String,
    peerDept: String,
    peerAvatar: String?,
    mode: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val pulse by rememberInfiniteTransition(label = "incoming").animateFloat(
        initialValue = 0.94f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0E2F33), Color(0xFF091418), Color(0xFF05080B))),
            )
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(28.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.1f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                WeText(
                    text = if (mode == "video") "视频来电" else "语音来电",
                    style = WeTheme.type.caption1.copy(letterSpacing = 1.2.sp),
                    color = Color(0xFF6FE3D2),
                )
            }
            Spacer(Modifier.weight(1f))
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(210.dp)
                        .graphicsLayer {
                            scaleX = pulse
                            scaleY = pulse
                            alpha = 0.18f
                        }
                        .clip(CircleShape)
                        .background(Color(0xFF54D6C4)),
                )
                WeAvatar(name = peerName.ifBlank { "?" }, size = 148.dp, url = peerAvatar)
            }
            Spacer(Modifier.height(28.dp))
            WeText(
                text = peerName.ifBlank { "同事" },
                style = WeTheme.type.headline.copy(fontWeight = FontWeight.SemiBold, fontSize = 26.sp),
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            val meta = listOf(peerTitle, peerDept).filter { it.isNotBlank() }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                WeText(
                    text = meta,
                    style = WeTheme.type.subhead,
                    color = Color.White.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(12.dp))
            WeText(
                text = if (mode == "video") "邀请你进行视频通话" else "邀请你进行语音通话",
                style = WeTheme.type.caption1,
                color = Color.White.copy(alpha = 0.5f),
            )
            Spacer(Modifier.weight(1.15f))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IncomingAction(
                    icon = CallIcons.Hangup,
                    label = "拒绝",
                    bg = Color(0xFFE5484D),
                    onClick = onDecline,
                )
                IncomingAction(
                    icon = CallIcons.Phone,
                    label = "接听",
                    bg = Color(0xFF22B573),
                    onClick = onAccept,
                )
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun IncomingAction(
    icon: ImageVector,
    label: String,
    bg: Color,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(bg)
                .pressable(onClick = onClick, scaleDown = 0.9f),
            contentAlignment = Alignment.Center,
        ) {
            WeIcon(icon, contentDescription = label, size = 30.dp, tint = Color.White)
        }
        Spacer(Modifier.height(9.dp))
        WeText(text = label, style = WeTheme.type.caption1, color = Color.White.copy(alpha = 0.85f))
    }
}

/** 来电宿主：循环铃声 + 振动 + 35 秒无人接听自动拒接。 */
@Composable
fun IncomingCallHost(
    peerName: String,
    peerTitle: String,
    peerDept: String,
    peerAvatar: String?,
    mode: String,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onTimeout: () -> Unit,
) {
    val context = LocalContext.current
    val rootView = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(peerName) {
        val activity = rootView.context as? android.app.Activity
        val controller = activity?.let { androidx.core.view.WindowCompat.getInsetsController(it.window, rootView) }
        val prevLight = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        onDispose {
            if (prevLight != null) controller.isAppearanceLightStatusBars = prevLight
        }
    }
    DisposableEffect(peerName) {
        // 来电铃声：使用 App 自研合成的温润钟琴旋律（循环播放），替代系统默认铃声
        CallTones.startIncoming(context)
        val vibrator = runCatching {
            val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
            }
            v?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 800, 500), 0))
            v
        }.getOrNull()
        onDispose {
            CallTones.stopIncoming()
            runCatching { vibrator?.cancel() }
        }
    }
    LaunchedEffect(peerName) {
        delay(35_000)
        onTimeout()
    }
    IncomingCallOverlay(
        peerName = peerName,
        peerTitle = peerTitle,
        peerDept = peerDept,
        peerAvatar = peerAvatar,
        mode = mode,
        onAccept = onAccept,
        onDecline = {
            CallTones.stopIncoming()
            CallTones.playHangup(context)
            onDecline()
        },
    )
}

/** 通话录音：本机麦克风 AAC/MPEG_4，写入应用缓存目录。 */
private class CallRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    fun start(): Boolean {
        if (recorder != null) return true
        val out = File(context.cacheDir, "call-rec-${System.currentTimeMillis()}.m4a")
        return runCatching {
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(out.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = out
            startedAt = System.currentTimeMillis()
            true
        }.onFailure {
            runCatching { recorder?.release() }
            recorder = null
            file = null
            runCatching { out.delete() }
        }.getOrDefault(false)
    }

    /** 停止并返回录音文件；没有有效音轨时返回 null。 */
    fun stop(): File? {
        val r = recorder ?: return null
        val out = file
        recorder = null
        file = null
        runCatching { r.stop() }
        runCatching { r.release() }
        return out?.takeIf { it.exists() && it.length() > 512L }
    }

    fun cancel() {
        val r = recorder ?: return
        recorder = null
        runCatching { r.stop() }
        runCatching { r.release() }
        file?.let { runCatching { it.delete() } }
        file = null
    }
}

/** 拼出 WebView 通话地址：带一次性 token；被叫由网页在拿到媒体后发送 call:accept。 */
private fun webCallUrl(
    container: AppContainer,
    callId: String,
    peerId: String,
    peerName: String,
    mode: String,
    role: String,
): String {
    val base = container.http.oaBaseUrl.trimEnd('/')
    val token = java.net.URLEncoder.encode(container.session.token.value.orEmpty(), "UTF-8")
    val peer = java.net.URLEncoder.encode(peerId, "UTF-8")
    val name = java.net.URLEncoder.encode(peerName, "UTF-8")
    return "$base/call/$callId?peer=$peer&name=$name&mode=$mode&role=$role&token=$token"
}

/** 注入通话舞台样式与状态观察脚本：隐藏网页 UI、铺满视频、向原生回报状态。 */
private fun injectCallStageJs(view: WebView?) {
    if (view == null) return
    val script = """
        (function(){
          try {
            var h = window.innerHeight || document.documentElement.clientHeight || 800;
            var st = document.getElementById('wepo-native-css');
            if (!st) { st = document.createElement('style'); st.id = 'wepo-native-css'; document.head.appendChild(st); }
            st.textContent = [
              'html,body,#root{height:'+h+'px!important;background:#000!important;overflow:hidden!important}',
              '.call-layer{position:fixed!important;inset:0!important;width:100vw!important;height:'+h+'px!important;padding:0!important;background:#000!important;display:block!important;backdrop-filter:none!important;z-index:1!important}',
              '.call-stage{width:100%!important;height:100%!important;max-width:none!important;min-height:0!important;background:#000!important;border:0!important;display:block!important}',
              '.call-head,.call-controls,.call-waiting,.call-secure{display:none!important}',
              '.call-media{position:fixed!important;inset:0!important;width:100%!important;height:100%!important;background:#000!important;display:block!important;overflow:hidden!important}',
              'video.call-remote{position:absolute!important;inset:0!important;width:100%!important;height:100%!important;object-fit:contain!important;background:#000!important}',
              '.call-pip{position:fixed!important;right:12px!important;top:96px!important;width:104px!important;height:150px!important;aspect-ratio:auto!important;border-radius:14px!important;overflow:hidden!important;border:1px solid rgba(255,255,255,.22)!important;z-index:10!important;background:#101418!important;box-shadow:0 10px 26px rgba(0,0,0,.5)!important;display:block!important}',
              '.call-pip video{width:100%!important;height:100%!important;object-fit:cover!important}',
              '.call-pip.off{display:none!important}'
            ].join('');
          } catch (e) {}
          if (window.__wepoNativeObs) return;
          window.__wepoNativeObs = true;
          function report(){
            try {
              if (!window.WepoCallNative) return;
              var s = document.querySelector('.call-state');
              var remote = document.querySelector('video.call-remote');
              var local = document.querySelector('.call-pip video');
              window.WepoCallNative.onState(
                s ? (s.textContent || '') : '',
                !!(remote && remote.srcObject),
                !!(local && local.srcObject),
                String(location.pathname || '')
              );
            } catch (e) {}
          }
          setInterval(report, 400);
          report();
        })();
    """.trimIndent()
    view.evaluateJavascript(script, null)
}

package com.wepo.oa.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.wepo.oa.data.AppState
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Paper
import kotlinx.serialization.json.put
import org.json.JSONObject

/**
 * WebRTC 能力（音视频通话、屏幕共享、实时转写）通过内置 WebView 容器承载 Web 会议房间。
 * 其他业务页面保持原生 Compose 实现。容器授予摄像头、麦克风、自动播放、DOM Storage 与媒体权限。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RtcWebViewScreen(state: AppState, meetingId: String) {
    val context = LocalContext.current
    val activity = context as? Activity
    val meeting = state.boot?.meetings?.firstOrNull { it.id == meetingId }
    val rtcBase = if (state.session.server.startsWith("https://")) {
        state.session.server.trimEnd('/')
    } else {
        val host = runCatching { Uri.parse(state.session.server).host }.getOrNull().orEmpty()
        "https://$host:8788"
    }
    val rtcHost = runCatching { Uri.parse(rtcBase).host }.getOrNull().orEmpty()
    val meetingUrl = "$rtcBase/meetings/$meetingId?token=" + java.net.URLEncoder.encode(state.session.token, "UTF-8")
    val seedUrl = "$rtcBase/api/health"
    val fallbackUrl = "${state.session.server.trimEnd('/')}/meetings/$meetingId?token=" +
        java.net.URLEncoder.encode(state.session.token, "UTF-8")
    val token = state.session.token
    val serverHost = runCatching { Uri.parse(state.session.server).host }.getOrNull().orEmpty()
    val darkTheme = when (state.themeMode) {
        "dark" -> true
        "light" -> false
        else -> androidx.compose.foundation.isSystemInDarkTheme()
    }

    val cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var cameraReady by remember { mutableStateOf(cameraGranted) }
    var micReady by remember { mutableStateOf(micGranted) }
    var permissionsReady by remember { mutableStateOf(cameraGranted && micGranted) }
    var deniedOnce by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var progress by remember { mutableStateOf(0) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadSignal by remember { mutableStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        cameraReady = result[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        micReady = result[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        permissionsReady = cameraReady && micReady
        if (!permissionsReady) deniedOnce = true
        // 即使之前已授权，也强制重载一次，确保 getUserMedia 在权限就绪后重新执行。
        if (cameraReady || micReady) reloadSignal += 1
    }

    LaunchedEffect(Unit) {
        if (!permissionsReady) {
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
        }
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    LaunchedEffect(meetingId) {
        com.wepo.oa.data.CallRinger.stopIncoming()
        if (meeting != null && meeting.hostId == state.me?.id) {
            com.wepo.oa.data.CallRinger.startRingback(context, 60_000L)
        }
    }
    DisposableEffect(meetingId) {
        onDispose { com.wepo.oa.data.CallRinger.stopRingback() }
    }

    var customView by remember { mutableStateOf<View?>(null) }
    var customCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    fun exitFullscreen() {
        val view = customView ?: return
        runCatching { (view.parent as? ViewGroup)?.removeView(view) }
        customView = null
        customCallback?.onCustomViewHidden()
        customCallback = null
    }

    val webView = remember {
        WebView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor(if (darkTheme) "#0F1216" else "#F4F2ED"))
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                allowFileAccess = true
                allowContentAccess = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                cacheMode = WebSettings.LOAD_DEFAULT
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                useWideViewPort = true
                loadWithOverviewMode = true
                userAgentString = userAgentString + " WEPOAndroid/2.1"
            }
            if (com.wepo.oa.BuildConfig.DEBUG) {
                WebView.setWebContentsDebuggingEnabled(true)
            }
        }
    }

    LaunchedEffect(reloadSignal) {
        if (reloadSignal > 0 && webView.url != null) {
            webView.reload()
        }
    }

    if (webView.webChromeClient == null) {
        webView.webViewClient = object : WebViewClient() {
            var seeded = false
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                loading = true
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (!seeded) {
                    seeded = true
                    val js = """
                        (function(){
                          try {
                            localStorage.setItem('wepo.token', ${JSONObject.quote(token)});
                          } catch (e) {}
                        })();
                    """.trimIndent()
                    view.evaluateJavascript(js) {
                        view.loadUrl(meetingUrl)
                    }
                    return
                }
                loading = false
                val css = """
                    (function(){
                      if (document.getElementById('wepo-rtc-embed')) return;
                      var s = document.createElement('style');
                      s.id = 'wepo-rtc-embed';
                      s.textContent = '.topbar{display:none!important} .mobile-nav{display:none!important} .mobile-more{display:none!important} .shell-main{height:100dvh!important;min-height:100dvh!important} .shell-content{padding-bottom:0!important} .room{display:flex!important;flex-direction:column!important;grid-template-columns:none!important;height:100dvh!important;min-height:100dvh!important} .room-main{flex:1 1 auto!important;min-height:0!important} .room-side{display:flex!important;border-left:0!important;border-top:1px solid rgba(242,240,234,.14)!important;max-height:46vh!important} .room-side-body{max-height:34vh!important;overflow:auto!important} .room-videos{overflow-y:auto!important;align-content:safe center!important} .room-controls{flex:none!important}';
                      document.head.appendChild(s);
                    })();
                """.trimIndent()
                view.evaluateJavascript(css, null)
            }

            override fun onReceivedError(
                view: WebView,
                request: android.webkit.WebResourceRequest,
                error: android.webkit.WebResourceError
            ) {
                if (request.isForMainFrame) {
                    if (!seeded) {
                        seeded = true
                        view.loadUrl(fallbackUrl)
                        return
                    }
                    loadError = "页面加载失败，请检查服务器连接"
                    loading = false
                }
            }

            override fun onReceivedSslError(
                view: WebView,
                handler: android.webkit.SslErrorHandler,
                error: android.net.http.SslError
            ) {
                val host = runCatching { Uri.parse(error.url).host }.getOrNull().orEmpty()
                if (com.wepo.oa.BuildConfig.DEBUG && host.isNotBlank() && host == rtcHost) {
                    handler.proceed()
                } else {
                    handler.cancel()
                    loadError = "服务器证书无效或连接不受信任，已停止加载"
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                android.util.Log.d("WepoRtc", "${message.messageLevel()} ${message.message()}")
                return true
            }

            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress = newProgress
                if (newProgress >= 85) loading = false
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val originHost = runCatching { Uri.parse(request.origin.toString()).host }.getOrNull().orEmpty()
                val sameServer = originHost.isNotBlank() && (
                    originHost == serverHost ||
                        originHost == rtcHost ||
                        originHost == "localhost" ||
                        originHost == "127.0.0.1" ||
                        originHost.endsWith(".wepo2021.org")
                    )
                if (!sameServer) {
                    request.deny()
                    return
                }
                // 只有系统运行时权限已授予时才授予 WebView；否则先拉起系统授权。
                val canCamera = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                val canMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val resources = request.resources.filter { resource ->
                    when (resource) {
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> canCamera
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> canMic
                        else -> false
                    }
                }.toTypedArray()
                if (resources.isEmpty()) {
                    request.deny()
                    if (!canCamera || !canMic) {
                        permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                    }
                    return
                }
                request.grant(resources)
            }

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (customView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                val decor = activity?.window?.decorView as? ViewGroup ?: return
                val container = FrameLayout(context).apply {
                    setBackgroundColor(Color.BLACK)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    addView(
                        view,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                }
                decor.addView(container)
                customView = container
                customCallback = callback
            }

            override fun onHideCustomView() {
                exitFullscreen()
            }
        }
    }

    LaunchedEffect(permissionsReady, deniedOnce) {
        if ((permissionsReady || deniedOnce) && webView.url == null) {
            webView.loadUrl(seedUrl)
        }
    }

    BackHandler(enabled = true) {
        if (customView != null) {
            exitFullscreen()
        } else {
            state.pop()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            exitFullscreen()
            state.sendWs(
                kotlinx.serialization.json.buildJsonObject {
                    put("type", "rtc:leave")
                    put("roomId", "meeting-$meetingId")
                }
            )
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            runCatching {
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.clearHistory()
                webView.removeAllViews()
                webView.destroy()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = meeting?.title ?: "音视频通话",
            subtitle = meeting?.let { "${it.roomCode} · 实时音视频（WebRTC）" } ?: "实时音视频（WebRTC）",
            onBack = { state.pop() },
            actions = {
                SmallAction("重载") {
                    loading = true
                    loadError = null
                    webView.reload()
                }
            }
        )
        if (loading) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = Ink,
                trackColor = Paper
            )
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
            if (loadError != null) {
                Column(
                    modifier = Modifier.fillMaxSize().background(Paper).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(loadError ?: "", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Spacer(Modifier.height(8.dp))
                    Text("会议房间需要连接后端服务，请确认网络与服务地址。", fontSize = 11.sp, color = Muted)
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("重新加载", modifier = Modifier.fillMaxWidth()) {
                        loadError = null
                        loading = true
                        webView.loadUrl(meetingUrl)
                    }
                }
            }
            if (!permissionsReady && deniedOnce) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Ink)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "未获得摄像头/麦克风权限，音视频可能不可用",
                        color = Paper,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f)
                    )
                    SmallAction("授权", color = com.wepo.oa.ui.theme.Acid) {
                        permissionLauncher.launch(
                            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                        )
                    }
                }
            }
        }
    }
}

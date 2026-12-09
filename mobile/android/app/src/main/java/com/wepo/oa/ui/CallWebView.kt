package com.wepo.oa.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.wepo.oa.data.AppState
import com.wepo.oa.ui.theme.Paper
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * 私聊音视频通话容器：加载 Web 端微信式通话页（/call/:callId）。
 * 与会议区分：不创建会议记录，房间为 call-<callId>，通话结束直接返回聊天。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CallWebViewScreen(state: AppState, arg: String) {
    val context = LocalContext.current
    val activity = context as? Activity
    val parts = arg.split("|")
    val callId = parts.getOrNull(0)?.let { URLDecoder.decode(it, "UTF-8") }.orEmpty()
    val peerId = parts.getOrNull(1)?.let { URLDecoder.decode(it, "UTF-8") }.orEmpty()
    val mode = parts.getOrNull(2)?.let { URLDecoder.decode(it, "UTF-8") } ?: "audio"
    val role = parts.getOrNull(3)?.let { URLDecoder.decode(it, "UTF-8") } ?: "caller"
    val peerName = parts.getOrNull(4)?.let { URLDecoder.decode(it, "UTF-8") }.orEmpty()

    val rtcBase = if (state.session.server.startsWith("https://")) {
        state.session.server.trimEnd('/')
    } else {
        val host = runCatching { Uri.parse(state.session.server).host }.getOrNull().orEmpty()
        "https://$host:8788"
    }
    val url = buildString {
        append(rtcBase).append("/call/").append(URLEncoder.encode(callId, "UTF-8"))
        append("?token=").append(URLEncoder.encode(state.session.token, "UTF-8"))
        append("&peer=").append(URLEncoder.encode(peerId, "UTF-8"))
        append("&role=").append(URLEncoder.encode(role, "UTF-8"))
        append("&mode=").append(URLEncoder.encode(mode, "UTF-8"))
        append("&name=").append(URLEncoder.encode(peerName, "UTF-8"))
        // 原生发起时已发送呼叫邀请，避免 Web 页面再次邀请导致被叫误判“忙碌”。
        if (role == "caller") append("&invite=0")
        if (role == "callee") append("&accept=0")
    }

    var pageLoading by remember(callId) { mutableStateOf(true) }
    var permissionsReady by remember(mode) {
        val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val cameraNeeded = mode == "video"
        mutableStateOf(
            micGranted && (!cameraNeeded || ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val cam = result[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val mic = result[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        permissionsReady = mic && (mode != "video" || cam)
    }

    LaunchedEffect(permissionsReady) {
        com.wepo.oa.data.CallRinger.stopIncoming()
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        activity?.volumeControlStream = android.media.AudioManager.STREAM_VOICE_CALL
        if (!permissionsReady) {
            permissionLauncher.launch(
                if (mode == "video") arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                else arrayOf(Manifest.permission.RECORD_AUDIO)
            )
        }
    }

    BackHandler(enabled = true) {
        state.endActiveCall(callId, peerId)
        state.pop()
    }

    val webView = remember {
        WebView(context).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.BLACK)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                mediaPlaybackRequiresUserGesture = false
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                userAgentString = "$userAgentString WepoApp"
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (newProgress >= 90) pageLoading = false
                }

                override fun onPermissionRequest(request: PermissionRequest) {
                    val originHost = runCatching { Uri.parse(request.origin.toString()).host }.getOrNull().orEmpty()
                    val serverHost = runCatching { Uri.parse(state.session.server).host }.getOrNull().orEmpty()
                    val rtcHost = runCatching { Uri.parse(rtcBase).host }.getOrNull().orEmpty()
                    val sameServer = originHost.isNotBlank() && (
                        originHost == serverHost || originHost == rtcHost ||
                            originHost == "localhost" || originHost == "127.0.0.1" ||
                            originHost.endsWith(".wepo2021.org")
                        )
                    if (!sameServer) {
                        request.deny()
                        return
                    }
                    val granted = request.resources.all { resource ->
                        when (resource) {
                            PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                                mode == "video" && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                            else -> true
                        }
                    }
                    activity?.runOnUiThread {
                        if (granted) request.grant(request.resources) else request.deny()
                    }
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    pageLoading = true
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    pageLoading = false
                }

                override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                    if (url.startsWith("wepo://")) return true
                    val host = runCatching { Uri.parse(url).host }.getOrNull().orEmpty()
                    val serverHost = runCatching { Uri.parse(state.session.server).host }.getOrNull().orEmpty()
                    val rtcHost = runCatching { Uri.parse(rtcBase).host }.getOrNull().orEmpty()
                    val official = host == serverHost || host == rtcHost || host.endsWith(".wepo2021.org")
                    if (!official) {
                        runCatching {
                            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                        return true
                    }
                    return false
                }
            }
            addJavascriptInterface(object {
                @JavascriptInterface
                fun end() {
                    Handler(Looper.getMainLooper()).post {
                        state.endActiveCall(callId, peerId)
                        state.pop()
                    }
                }
            }, "WepoCall")
        }
    }

    LaunchedEffect(permissionsReady, callId) {
        if (permissionsReady && callId.isNotBlank()) webView.loadUrl(url)
    }

    DisposableEffect(callId) {
        onDispose {
            com.wepo.oa.data.CallRinger.stopAll()
            state.endActiveCall(callId, peerId)
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.volumeControlStream = android.media.AudioManager.USE_DEFAULT_STREAM_TYPE
            runCatching {
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.removeAllViews()
                webView.destroy()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)) {
        if (callId.isBlank()) {
            Text("通话参数无效", color = Paper, fontSize = 14.sp, modifier = Modifier.align(Alignment.Center))
        } else {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize()
            )
            when {
                !permissionsReady -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            if (mode == "video") "视频通话需要麦克风与摄像头权限" else "语音通话需要麦克风权限",
                            color = Paper,
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "重新授权",
                            color = androidx.compose.ui.graphics.Color(0xFF48CB9B),
                            fontSize = 14.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            modifier = Modifier
                                .pressClickableNoRipple {
                                    permissionLauncher.launch(
                                        if (mode == "video") arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                                        else arrayOf(Manifest.permission.RECORD_AUDIO)
                                    )
                                }
                                .padding(12.dp)
                        )
                        Text(
                            "返回聊天",
                            color = Paper.copy(alpha = 0.65f),
                            fontSize = 12.sp,
                            modifier = Modifier.pressClickableNoRipple {
                                state.endActiveCall(callId, peerId)
                                state.pop()
                            }.padding(12.dp)
                        )
                    }
                }
                pageLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        WepoSpinner(size = 28.dp, color = Paper)
                        Spacer(Modifier.height(12.dp))
                        Text("正在建立安全通话…", color = Paper.copy(alpha = 0.72f), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

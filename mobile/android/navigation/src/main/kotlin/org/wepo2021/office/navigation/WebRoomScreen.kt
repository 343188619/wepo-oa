package org.wepo2021.office.navigation

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color as AndroidColor
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import java.lang.ref.WeakReference

/**
 * 视频会议：WebView 嵌入 Web 端 /meetings/:id 会议室（全屏排版）。
 * 修复点：
 * 1. 部分 WebView 容器的 CSS 视口高度（100vh / 100% 高度链）会算成 0 导致整页空白，
 *    这里在页面加载后按 window.innerHeight 注入固定像素高度，并随尺寸变化刷新；
 * 2. 授予摄像头/麦克风权限（需上层先拿到 Android 运行时权限）；
 * 3. 网页退出到 /meetings 或 /chat 时自动关闭回到原生页面。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebRoomScreen(
    url: String,
    immersive: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var rendererKey by remember { mutableIntStateOf(0) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val shareRequest = remember { mutableStateOf(false) }

    // 屏幕共享：原生 MediaProjection 授权并启动采集服务，帧数据注入网页 Canvas 流
    val projectionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            runCatching { ScreenShareService.start(context, result.resultCode, data) }
                .onFailure { ScreenShareBus.fail("NotReadableError") }
        } else {
            ScreenShareBus.fail("NotAllowedError")
        }
    }
    LaunchedEffect(shareRequest.value) {
        if (shareRequest.value) {
            shareRequest.value = false
            val manager = context.getSystemService(MediaProjectionManager::class.java)
            val intent = manager?.createScreenCaptureIntent()
            if (intent != null) {
                runCatching { projectionLauncher.launch(intent) }
                    .onFailure { ScreenShareBus.fail("NotReadableError") }
            } else {
                ScreenShareBus.fail("NotReadableError")
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { webView?.stopLoading() }
            runCatching { webView?.destroy() }
            webView = null
            ScreenShareService.stop(context)
            ScreenShareBus.webView = null
        }
    }

    val bridge = remember {
        object {
            @JavascriptInterface
            fun onPath(currentPath: String) {
                mainHandler.post {
                    if (currentPath == "/meetings" || currentPath == "/chat" || currentPath.startsWith("/chat/")) {
                        onClose()
                    }
                }
            }

            @JavascriptInterface
            fun requestShare() {
                mainHandler.post { shareRequest.value = true }
            }

            @JavascriptInterface
            fun stopShare() {
                mainHandler.post { ScreenShareService.stop(context) }
            }
        }
    }

    // 兜底：页面加载 20 秒仍无响应时给出重试提示
    LaunchedEffect(url) {
        delay(20_000)
        if (loading) error = "会议页面加载较慢，可点击返回重试"
    }

    Box(modifier.fillMaxSize().background(Color(0xFF0B0E12))) {
        key(rendererKey) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    runCatching { WebView.setWebContentsDebuggingEnabled(true) }
                    WebView(ctx).apply {
                        setBackgroundColor(AndroidColor.rgb(11, 14, 18))
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.allowFileAccess = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.userAgentString = settings.userAgentString + " WepoApp/1.0"
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        addJavascriptInterface(bridge, "WepoMeetingNative")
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
                                if (target.contains("/chat") || target.endsWith("/meetings")) {
                                    onClose()
                                    return true
                                }
                                return false
                            }

                            override fun onPageFinished(view: WebView?, loaded: String?) {
                                super.onPageFinished(view, loaded)
                                loading = false
                                error = null
                                fixMeetingLayout(view, immersive)
                                mainHandler.postDelayed({ fixMeetingLayout(view, immersive) }, 350)
                                mainHandler.postDelayed({ fixMeetingLayout(view, immersive) }, 1100)
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                err: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    loading = false
                                    error = "页面加载失败，请检查网络后重试"
                                }
                            }

                            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                // WebView 渲染进程崩溃（偶发绿屏/闪退）时不拖垮整个 App：销毁旧视图并重建
                                runCatching { ScreenShareService.stop(context) }
                                runCatching { view?.destroy() }
                                if (webView === view) webView = null
                                ScreenShareBus.webView = null
                                loading = true
                                error = "会议页面渲染异常，已自动重新加载"
                                mainHandler.post { rendererKey += 1 }
                                return true
                            }
                        }
                        webView = this
                        ScreenShareBus.webView = WeakReference(this)
                        loadUrl(url)
                    }
                },
                update = { view ->
                    if (webView !== view) {
                        webView = view
                        ScreenShareBus.webView = WeakReference(view)
                    }
                },
            )
        }

        if (loading && error == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                WeText(text = "正在进入会议室…", style = WeTheme.type.subhead, color = Color.White.copy(alpha = 0.8f))
            }
        }

        // 左上角悬浮返回按钮
        org.wepo2021.office.designsystem.material.WeGlassBackButton(
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            label = "返回",
            tint = colors.headerInk,
            onDark = true,
        )

        error?.let { message ->
            Box(
                Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xCC000000))
                    .pressable(onClick = {
                        error = null
                        loading = true
                        rendererKey += 1
                    })
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                WeText(text = "$message · 点击重试", style = WeTheme.type.subhead, color = Color.White)
            }
        }
    }
}

/** 注入固定像素高度与全屏样式：规避 WebView 中 100vh/百分比高度为 0 导致的整页空白。 */
private fun fixMeetingLayout(view: WebView?, immersive: Boolean) {
    if (view == null) return
    val script = """
        (function(){
          try {
            if (!window.__wepoShareShim) {
              window.__wepoShareShim = true;
              var md = navigator.mediaDevices || (navigator.mediaDevices = {});
              md.getDisplayMedia = function(constraints){
                return new Promise(function(resolve, reject){
                  try {
                    window.__wepoSharePending = { resolve: resolve, reject: reject };
                    if (window.WepoMeetingNative && window.WepoMeetingNative.requestShare) window.WepoMeetingNative.requestShare();
                    else reject(new DOMException('NotAllowedError','NotAllowedError'));
                  } catch(e) { reject(e); }
                });
              };
              window.__wepoShareReady = function(w,h){
                try {
                  var st = window.__wepoShareState;
                  if (!st) {
                    var c = document.createElement('canvas');
                    c.width = w; c.height = h;
                    var ctx = c.getContext('2d');
                    ctx.fillStyle = '#0b0e12'; ctx.fillRect(0,0,w,h);
                    if (!c.captureStream) throw new Error('canvas captureStream not supported');
                    var stream = c.captureStream(8);
                    stream.getVideoTracks().forEach(function(t){
                      try {
                        var orig = t.stop.bind(t);
                        t.stop = function(){
                          try { orig(); } catch(e) {}
                          try { if (window.WepoMeetingNative && window.WepoMeetingNative.stopShare) window.WepoMeetingNative.stopShare(); } catch(e) {}
                        };
                      } catch(e) {}
                    });
                    st = window.__wepoShareState = { canvas: c, ctx: ctx, stream: stream, w: w, h: h };
                  }
                  var p = window.__wepoSharePending; window.__wepoSharePending = null;
                  if (p) p.resolve(st.stream);
                } catch(e) { try { window.__wepoShareFail(String(e && e.message || e)); } catch(_) {} }
              };
              window.__wepoShareFrame = function(b64){
                try {
                  var st = window.__wepoShareState; if (!st) return;
                  var img = new Image();
                  img.onload = function(){ try { st.ctx.drawImage(img, 0, 0, st.w, st.h); } catch(e){} };
                  img.src = 'data:image/jpeg;base64,' + b64;
                } catch(e) {}
              };
              window.__wepoShareFail = function(msg){
                var p = window.__wepoSharePending; window.__wepoSharePending = null;
                if (p) { try { p.reject(new DOMException(msg || 'NotAllowedError', 'NotAllowedError')); } catch(e) { p.reject(new Error(msg || 'NotAllowedError')); } }
                var st = window.__wepoShareState; window.__wepoShareState = null;
                if (st) { try { st.stream.getTracks().forEach(function(t){ t.stop(); }); } catch(e) {} }
              };
              window.__wepoShareStop = function(){
                window.__wepoSharePending = null;
                var st = window.__wepoShareState; window.__wepoShareState = null;
                if (st) { try { st.stream.getTracks().forEach(function(t){ t.stop(); }); } catch(e) {} }
              };
            }
          } catch(e) {}
          try {
            var h = window.innerHeight || document.documentElement.clientHeight || 800;
            var w = window.innerWidth || document.documentElement.clientWidth || 400;
            var st = document.getElementById('wepo-meeting-css');
            if (!st) { st = document.createElement('style'); st.id = 'wepo-meeting-css'; document.head.appendChild(st); }
            var css = 'html,body,#root{height:'+h+'px!important;min-height:0!important;background:#0b0e12!important}'
              + '.shell{height:'+h+'px!important;min-height:0!important}'
              + '.shell-main{margin:0!important;padding:0!important;width:100%!important;min-height:0!important}'
              + '.shell-content{padding:0!important;max-width:none!important;height:100%!important;overflow:auto!important;background:#0b0e12!important}';
            if (${if (immersive) "true" else "false"}) {
              css += '.rail,.topbar,.mobile-nav,.mobile-more,.rail-menu-backdrop{display:none!important}'
                + '.room{height:'+h+'px!important;min-height:0!important;display:flex!important;flex-direction:column!important;background:#0b0e12!important;grid-template-columns:none!important;border-radius:0!important;overflow:hidden!important}'
                + '.room-main{width:100%!important;min-height:0!important;flex:1 1 auto!important;border-radius:0!important}'
                + '.room-top{padding-top:34px!important;height:auto!important;min-height:76px!important;padding-left:56px!important}'
                + '.room-videos{padding:10px!important;grid-template-columns:repeat(auto-fit,minmax(150px,1fr))!important}'
                + '.room-controls{height:auto!important;padding:12px 8px 22px!important;gap:7px!important;flex-wrap:wrap!important}'
                + '.room-side{width:100%!important;max-height:42vh!important;min-height:0!important;flex:0 0 auto!important;border-left:0!important;border-top:1px solid rgba(242,240,234,.14)!important}';
            }
            st.textContent = css;
          } catch (e) {}
          if (window.__wepoMeetingObs) return;
          window.__wepoMeetingObs = true;
          setInterval(function(){
            try { if (window.WepoMeetingNative) window.WepoMeetingNative.onPath(String(location.pathname || '')); } catch (e) {}
          }, 600);
        })();
    """.trimIndent()
    view.evaluateJavascript(script, null)
}

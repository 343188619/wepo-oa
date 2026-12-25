package org.wepo2021.office.navigation

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import org.wepo2021.office.core.AppContainer
import org.wepo2021.office.core.model.HotBanner
import org.wepo2021.office.core.model.HotFloating
import org.wepo2021.office.core.model.HotPopup
import org.wepo2021.office.core.model.HotSplash
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAsyncImage
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme

/**
 * 全局横幅/悬浮挂件压制开关：内置相册选择器、图片查看器、通话等全屏界面需要临时隐藏它们，
 * 避免遮挡这些页面自己的顶部操作栏（如「取消 / 完成」）。
 */
val LocalHotOverlaySuppressor = compositionLocalOf<(Boolean) -> Unit> { {} }

/** 解析运营配置里的颜色（支持 #RGB / #RRGGBB / #AARRGGBB），非法值回退。 */
fun parseHotColor(value: String?, fallback: Color): Color {
    val raw = value?.trim().orEmpty()
    if (raw.isEmpty()) return fallback
    return runCatching {
        val hex = raw.removePrefix("#")
        val full = when (hex.length) {
            3 -> "#FF${hex[0]}${hex[0]}${hex[1]}${hex[1]}${hex[2]}${hex[2]}"
            6 -> "#FF$hex"
            8 -> "#$hex"
            else -> return@runCatching fallback
        }
        Color(AndroidColor.parseColor(full))
    }.getOrDefault(fallback)
}

fun resolveHotUrl(baseUrl: String, url: String?): String? {
    val target = url?.trim().orEmpty()
    if (target.isEmpty()) return null
    return if (target.startsWith("http://", true) || target.startsWith("https://", true) ||
        target.startsWith("data:", true) || target.startsWith("file:", true) || target.startsWith("about:", true)
    ) {
        target
    } else if (target.startsWith("/")) {
        baseUrl.trimEnd('/') + target
    } else target
}

private fun wrapHtmlDocument(raw: String, scrollable: Boolean, centerContent: Boolean = false): String {
    val meta = """<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">"""
    val overflow = if (scrollable) "auto" else "hidden"
    // centerContent=true 用于角标等尺寸略小于内容的展示区域：内容在 body 内水平/垂直居中（必须是合法的 body 规则，
    // 之前误写在规则外导致 flex 不生效、内容贴左溢出被裁掉）
    val centerCss = if (centerContent) "body{display:flex;align-items:center;justify-content:center;}" else ""
    val baseCss = """<style>html,body{margin:0;padding:0;width:100%;height:100%;background:transparent;-webkit-tap-highlight-color:transparent;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'PingFang SC','Microsoft YaHei',sans-serif;overflow:$overflow;}$centerCss img{max-width:100%;height:auto;}video{max-width:100%;}body::-webkit-scrollbar{display:none;}</style>"""
    val headInjection = """$meta$baseCss<script>(function(){function fix(){try{var h=window.innerHeight||document.documentElement.clientHeight||0;if(!h)return;var st=document.getElementById('wepo-hot-vh');if(!st){st=document.createElement('style');st.id='wepo-hot-vh';document.head.appendChild(st);}st.textContent='html,body{height:'+h+'px!important;overflow:$overflow!important;}';}catch(e){}}fix();window.addEventListener('resize',fix);setTimeout(fix,300);setTimeout(fix,600);})();</script>"""
    val trimmed = raw.trim()
    return if (trimmed.contains("<html", ignoreCase = true)) {
        if (trimmed.contains("<head", ignoreCase = true)) {
            trimmed.replaceFirst(Regex("<head[^>]*>", RegexOption.IGNORE_CASE), "$headInjection<head>")
        } else {
            trimmed.replaceFirst(Regex("<html[^>]*>", RegexOption.IGNORE_CASE), "$headInjection")
        }
    } else {
        "<!doctype html><html><head>$headInjection</head><body>$trimmed</body></html>"
    }
}

/**
 * 运营内容 WebView：加载内联 HTML 或远程页面（支持 JS / 视频 / 表单）。
 * interceptLinks=true 时点击链接不跳转，而是回调 onLink（用于弹窗内跳转落地页或原生页面）。
 * interactive=false 用于挂饰、角标、背景等纯展示区域：不响应触摸，避免遮挡原生交互。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HotHtmlView(
    url: String?,
    html: String?,
    baseUrl: String,
    modifier: Modifier = Modifier,
    interceptLinks: Boolean = false,
    backgroundColor: Int = AndroidColor.TRANSPARENT,
    interactive: Boolean = true,
    scrollable: Boolean = true,
    centerContent: Boolean = false,
    onLink: (String) -> Unit = {},
    /** 网页自身标题回调（WebView 的 onReceivedTitle），用于内置网页页头显示真实站点标题。 */
    onTitle: (String) -> Unit = {},
    onLoadingChange: (Boolean) -> Unit = {},
    onMainFrameError: (String?) -> Unit = {},
) {
    val latestOnTitle by androidx.compose.runtime.rememberUpdatedState(onTitle)
    val latestOnLoading by androidx.compose.runtime.rememberUpdatedState(onLoadingChange)
    val latestOnError by androidx.compose.runtime.rememberUpdatedState(onMainFrameError)
    val currentContext = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var rendererGeneration by remember { mutableIntStateOf(0) }
    key(url, html, interactive, scrollable, rendererGeneration) {
        var webViewRef by remember { mutableStateOf<WebView?>(null) }
        var customViewRef by remember { mutableStateOf<android.view.View?>(null) }
        var customCallbackRef by remember { mutableStateOf<android.webkit.WebChromeClient.CustomViewCallback?>(null) }
        // 生命周期同步：退到后台/进入其他页面时暂停 WebView 的媒体播放，回到前台恢复
        androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> runCatching { webViewRef?.onPause() }
                    androidx.lifecycle.Lifecycle.Event.ON_RESUME -> runCatching { webViewRef?.onResume() }
                    androidx.lifecycle.Lifecycle.Event.ON_DESTROY -> runCatching {
                        webViewRef?.evaluateJavascript(
                            "(function(){try{document.querySelectorAll('video,audio').forEach(function(v){try{v.pause();v.removeAttribute('src');v.load();}catch(e){}});}catch(e){}})()",
                            null,
                        )
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                val holder = android.widget.FrameLayout(ctx)
                val web = WebView(ctx).apply {
                    setBackgroundColor(backgroundColor)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.allowFileAccess = true
                    settings.allowContentAccess = true
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    // 使用标准移动端 Chrome UA：避免部分站点（如短视频/小说分享页）识别到自定义或 wv 标记后拒绝渲染。
                    settings.userAgentString = "Mozilla/5.0 (Linux; Android ${android.os.Build.VERSION.RELEASE}; ${android.os.Build.MODEL}) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    runCatching {
                        android.webkit.CookieManager.getInstance().setAcceptCookie(true)
                        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    }
                    if (!interactive) {
                        isClickable = false
                        isFocusable = false
                        isFocusableInTouchMode = false
                        isLongClickable = false
                        setOnTouchListener { _, _ -> true }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onReceivedTitle(view: WebView?, title: String?) {
                            super.onReceivedTitle(view, title)
                            val clean = title?.trim().orEmpty()
                            if (clean.isNotEmpty()) latestOnTitle(clean)
                        }

                        // HTML5 视频全屏（红果短剧等点击播放后进入原生全屏 VideoView）必须接管 custom view，
                        // 否则只出声没有画面。接管后在当前 WebView 容器内铺满显示，隐藏时恢复网页。
                        override fun onShowCustomView(view: android.view.View?, callback: CustomViewCallback?) {
                            if (view == null) return
                            if (customViewRef != null) {
                                runCatching { callback?.onCustomViewHidden() }
                                return
                            }
                            customViewRef = view
                            customCallbackRef = callback
                            runCatching { (view.parent as? android.view.ViewGroup)?.removeView(view) }
                            holder.addView(
                                view,
                                android.widget.FrameLayout.LayoutParams(
                                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                                ),
                            )
                            visibility = android.view.View.GONE
                        }

                        override fun onHideCustomView() {
                            val cv = customViewRef ?: return
                            runCatching { holder.removeView(cv) }
                            customViewRef = null
                            visibility = android.view.View.VISIBLE
                            runCatching { customCallbackRef?.onCustomViewHidden() }
                            customCallbackRef = null
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                            latestOnLoading(true)
                            latestOnError(null)
                        }

                        override fun onPageFinished(view: WebView?, loaded: String?) {
                            super.onPageFinished(view, loaded)
                            latestOnLoading(false)
                        }

                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val target = request?.url?.toString() ?: return false
                            if (target.startsWith("about:", true) || target.startsWith("javascript:", true)) return true
                            val scheme = runCatching { android.net.Uri.parse(target).scheme?.lowercase() }.getOrNull()
                            // 外部 App 跳转协议（intent://、snssdk://、weixin:// 等）：交给系统处理，避免 WebView 显示空白错误页
                            if (scheme != null && scheme != "http" && scheme != "https" && scheme != "data" && scheme != "blob") {
                                if (interceptLinks) {
                                    onLink(target)
                                } else {
                                    runCatching {
                                        view?.context?.startActivity(
                                            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(target))
                                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                }
                                return true
                            }
                            if (interceptLinks) {
                                onLink(target)
                                return true
                            }
                            return false
                        }

                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            super.onReceivedError(view, request, error)
                            if (request?.isForMainFrame == true) {
                                latestOnLoading(false)
                                latestOnError(error?.description?.toString().orEmpty().ifBlank { "加载失败" })
                            }
                        }

                        override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                            super.onReceivedHttpError(view, request, errorResponse)
                            if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 200) >= 400) {
                                latestOnLoading(false)
                                latestOnError("HTTP ${errorResponse?.statusCode}")
                            }
                        }

                        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                            // 渲染进程异常退出时不让整个 App 崩溃：重建该区域的 WebView
                            runCatching { view?.destroy() }
                            rendererGeneration += 1
                            return true
                        }
                    }
                    val finalHtml = html?.takeIf { it.isNotBlank() }
                    val finalUrl = resolveHotUrl(baseUrl, url)
                    if (finalHtml != null) {
                        loadDataWithBaseURL(
                            baseUrl.trimEnd('/') + "/",
                            wrapHtmlDocument(finalHtml, scrollable, centerContent),
                            "text/html",
                            "utf-8",
                            null,
                        )
                    } else if (finalUrl != null) {
                        loadUrl(finalUrl)
                    }
                }
                webViewRef = web
                holder.addView(
                    web,
                    android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    ),
                )
                holder
            },
            onRelease = { view ->
                // 离开网页时必须暂停并销毁 WebView，否则视频/音频会在退出页面后继续播放
                val web = webViewRef
                if (web != null) {
                    runCatching {
                        web.evaluateJavascript(
                            "(function(){try{document.querySelectorAll('video,audio').forEach(function(v){try{v.pause();v.muted=true;v.removeAttribute('src');v.load();}catch(e){}});}catch(e){}})()",
                            null,
                        )
                    }
                    runCatching { web.onPause() }
                    runCatching { web.stopLoading() }
                    runCatching { web.loadUrl("about:blank") }
                    runCatching { (web.parent as? android.view.ViewGroup)?.removeView(web) }
                    runCatching { web.removeAllViews() }
                    runCatching { web.destroy() }
                }
                customViewRef?.let { cv -> runCatching { (cv.parent as? android.view.ViewGroup)?.removeView(cv) } }
                customViewRef = null
                customCallbackRef = null
                webViewRef = null
                runCatching { (view as? android.view.ViewGroup)?.removeAllViews() }
            },
        )
    }
}

/** 启动开屏广告：图片或 HTML，支持倒计时自动关闭与延迟跳过；skipDisabled 时强制看完。 */
@Composable
fun HotSplashOverlay(
    item: HotSplash,
    baseUrl: String,
    onDone: () -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val duration = item.durationSeconds.coerceIn(1, 30)
    var remaining by remember(item.id) { mutableIntStateOf(duration) }
    var shown by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(item.id) {
        shown = true
        while (remaining > 0) {
            delay(1_000)
            remaining -= 1
        }
        onDone()
    }
    val appear by animateFloatAsState(if (shown) 1f else 0f, tween(360), label = "hotSplashAppear")
    val elapsed = duration - remaining
    val bg = parseHotColor(item.backgroundColor, Color(0xFF07090C))
    Box(
        Modifier
            .fillMaxSize()
            .background(bg)
            .graphicsLayer { alpha = appear }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                item.link?.takeIf { it.isNotBlank() }?.let { target ->
                    onOpenLink(target)
                    onDone()
                }
            },
    ) {
        if (item.render == "html" && (!item.html.isNullOrBlank() || !item.htmlUrl.isNullOrBlank())) {
            HotHtmlView(
                url = item.htmlUrl,
                html = item.html,
                baseUrl = baseUrl,
                modifier = Modifier.fillMaxSize(),
                interceptLinks = true,
                backgroundColor = AndroidColor.TRANSPARENT,
                onLink = { target ->
                    onOpenLink(target)
                    onDone()
                },
            )
        } else if (!item.imageUrl.isNullOrBlank()) {
            WeAsyncImage(
                url = item.imageUrl,
                contentDescription = item.title.ifBlank { "开屏广告" },
                contentScale = ContentScale.Crop,
                fallbackColor = bg,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val s = 1f + 0.04f * (1f - appear)
                    scaleX = s
                    scaleY = s
                },
            )
            // 底部渐变 + 品牌落款，贴近 iOS 开屏观感
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.5f to Color(0x59000000),
                            1f to Color(0xD9000000),
                        ),
                    ),
            )
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 30.dp, start = 24.dp, end = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (item.title.isNotBlank()) {
                    WeText(
                        text = item.title,
                        style = WeTheme.type.title2,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
                        .padding(horizontal = 13.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFFE8C27A)))
                    Spacer(Modifier.width(7.dp))
                    WeText(
                        text = if (zh) "维科办公 · 智慧协同" else "WEPO · Smart Workspace",
                        style = WeTheme.type.caption2.copy(letterSpacing = 1.1.sp),
                        color = Color.White.copy(alpha = 0.92f),
                        maxLines = 1,
                    )
                }
            }
        }
        if (!item.skipDisabled) {
            val canSkip = elapsed >= item.skipAfterSeconds
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 12.dp, end = 14.dp)
                    .shadow(8.dp, RoundedCornerShape(50))
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x73000000))
                    .border(0.6.dp, Color.White.copy(alpha = 0.26f), RoundedCornerShape(50))
                    .pressable(enabled = canSkip, onClick = onDone, scaleDown = 0.94f)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (canSkip && remaining > 0) {
                    WeText(text = if (zh) "跳过" else "Skip", style = WeTheme.type.caption1, color = Color.White.copy(alpha = 0.96f))
                    Spacer(Modifier.width(6.dp))
                    Box(Modifier.width(1.dp).height(10.dp).background(Color.White.copy(alpha = 0.32f)))
                    Spacer(Modifier.width(6.dp))
                    WeText(text = "${remaining}s", style = WeTheme.type.caption1, color = Color.White.copy(alpha = 0.78f))
                } else {
                    WeText(
                        text = when {
                            canSkip -> if (zh) "跳过" else "Skip"
                            remaining > 0 -> "${remaining}s"
                            else -> if (zh) "跳过" else "Skip"
                        },
                        style = WeTheme.type.caption1,
                        color = Color.White.copy(alpha = if (canSkip) 0.95f else 0.78f),
                    )
                }
            }
        } else if (remaining > 0) {
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 12.dp, end = 14.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x73000000))
                    .border(0.6.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
                    .padding(horizontal = 13.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(Color(0xFFFFD60A)))
                Spacer(Modifier.width(6.dp))
                WeText(
                    text = if (zh) "广告 ${remaining}s" else "Ad ${remaining}s",
                    style = WeTheme.type.caption1,
                    color = Color.White.copy(alpha = 0.88f),
                )
            }
        }
    }
}

/** iOS 风格胶囊按钮：仅弹窗壳层使用原生绘制，内容区域可为 HTML 或图片。 */
@Composable
private fun IosCapsuleButton(
    text: String,
    primary: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    val shape = RoundedCornerShape(50)
    val bg = if (primary) colors.accent else colors.surfaceSunken
    val fg = if (primary) colors.accentInk else colors.ink
    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(if (enabled) bg else bg.copy(alpha = 0.55f))
            .then(
                if (primary && enabled) {
                    Modifier.border(0.6.dp, Color.White.copy(alpha = 0.18f), shape)
                } else {
                    Modifier
                },
            )
            .pressable(enabled = enabled, onClick = onClick, scaleDown = 0.97f),
        contentAlignment = Alignment.Center,
    ) {
        WeText(
            text = text,
            style = WeTheme.type.headline,
            color = if (enabled) fg else fg.copy(alpha = 0.55f),
            maxLines = 1,
        )
    }
}

/**
 * 全局弹窗（图片 / HTML）：
 * - 弹窗外壳（卡片、标题、按钮、关闭按钮、遮罩、动效）全部原生；
 * - render=html 时仅「弹窗内容区域」由 HTML 渲染；
 * - dismissible=false 时为强制弹窗：点遮罩与返回键均无效、不显示关闭按钮；关闭延迟秒数 >0 时倒计时结束后才出现关闭按钮。
 */
@Composable
fun HotPopupOverlay(
    item: HotPopup,
    baseUrl: String,
    onDismiss: () -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    var remaining by remember(item.id) { mutableIntStateOf(item.closeDelaySeconds.coerceAtLeast(0)) }
    var shown by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(item.id) {
        shown = true
        while (remaining > 0) {
            delay(1_000)
            remaining -= 1
        }
    }
    val appear by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessLow),
        label = "hotPopupAppear",
    )
    val delayDone = remaining <= 0
    val forceMode = !item.dismissible && item.closeDelaySeconds <= 0
    val scrimDismiss = item.dismissible && delayDone
    val closeBlocked = forceMode || !delayDone

    BackHandler(enabled = true) {
        if (!closeBlocked) onDismiss()
    }

    val isHtml = item.render == "html" && (!item.html.isNullOrBlank() || !item.htmlUrl.isNullOrBlank())
    val hasLink = !item.link.isNullOrBlank()
    val primaryText = item.buttonText?.takeIf { it.isNotBlank() } ?: when {
        hasLink -> if (zh) "立即查看" else "View now"
        forceMode -> if (zh) "我知道了" else "Got it"
        else -> null
    }
    val cardShape = RoundedCornerShape(30.dp)

    Dialog(
        onDismissRequest = { if (!closeBlocked) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        org.wepo2021.office.designsystem.material.ConfigureWeEdgeToEdgeWindow()
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xB8080B0F))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { if (scrimDismiss) onDismiss() },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .widthIn(max = 408.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .graphicsLayer {
                        alpha = appear
                        val s = 0.90f + 0.10f * appear
                        scaleX = s
                        scaleY = s
                    }
                    .shadow(28.dp, cardShape)
                    .clip(cardShape)
                    .background(colors.surface)
                    .border(
                        width = 0.8.dp,
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.06f)),
                        ),
                        shape = cardShape,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { },
            ) {
                if (item.title.isNotBlank()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .width(26.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(50))
                                .background(colors.sand),
                        )
                        Spacer(Modifier.height(10.dp))
                        WeText(
                            text = item.title,
                            style = WeTheme.type.title3,
                            color = colors.ink,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 12.dp,
                            end = 12.dp,
                            top = if (item.title.isBlank()) 14.dp else 4.dp,
                        ),
                ) {
                    val contentShape = RoundedCornerShape(22.dp)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(contentShape)
                            .then(if (isHtml) Modifier else Modifier.background(colors.surfaceSunken)),
                    ) {
                        if (isHtml) {
                            // 弹窗内容区域：由 HTML 渲染，高度自适应容器
                            HotHtmlView(
                                url = item.htmlUrl,
                                html = item.html,
                                baseUrl = baseUrl,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height((if (item.contentHeightDp > 0) item.contentHeightDp else 300).dp),
                                interceptLinks = true,
                                backgroundColor = AndroidColor.TRANSPARENT,
                                scrollable = true,
                                onLink = { target ->
                                    onOpenLink(target)
                                    if (item.dismissible) onDismiss()
                                },
                            )
                        } else {
                            WeAsyncImage(
                                url = item.imageUrl,
                                contentDescription = item.title.ifBlank { "活动弹窗" },
                                contentScale = ContentScale.Fit,
                                fallbackColor = colors.surfaceSunken,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height((if (item.contentHeightDp > 0) item.contentHeightDp else 340).dp)
                                    .pressable(
                                        enabled = hasLink,
                                        scaleDown = 0.985f,
                                        onClick = {
                                            item.link?.let { onOpenLink(it) }
                                            if (item.dismissible) onDismiss()
                                        },
                                    ),
                            )
                        }
                    }
                    if (item.dismissible && delayDone) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .size(30.dp)
                                .shadow(4.dp, CircleShape)
                                .clip(CircleShape)
                                .background(Color(0xEBFFFFFF))
                                .border(0.5.dp, Color.Black.copy(alpha = 0.08f), CircleShape)
                                .pressable(onClick = onDismiss, scaleDown = 0.88f),
                            contentAlignment = Alignment.Center,
                        ) {
                            WeIcon(
                                WeIcons.Close,
                                contentDescription = if (zh) "关闭" else "Close",
                                size = 13.dp,
                                tint = Color(0xFF1C1C1E),
                            )
                        }
                    }
                }
                val showBottom = primaryText != null || !forceMode
                if (showBottom) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 14.dp,
                                end = 14.dp,
                                top = 12.dp,
                                bottom = 18.dp,
                            ),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        if (primaryText != null) {
                            IosCapsuleButton(text = primaryText, primary = true) {
                                if (hasLink) item.link?.let { onOpenLink(it) }
                                onDismiss()
                            }
                        }
                        if (!forceMode) {
                            val closeEnabled = delayDone
                            IosCapsuleButton(
                                text = when {
                                    !delayDone -> if (zh) "${remaining}s 后可关闭" else "Close in ${remaining}s"
                                    else -> item.closeText?.takeIf { it.isNotBlank() } ?: if (zh) "关闭" else "Close"
                                },
                                primary = primaryText == null,
                                enabled = closeEnabled,
                                onClick = { if (closeEnabled) onDismiss() },
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

/** 顶部强制横幅/运营条：原生横幅或 HTML 内容区域（容器、阴影、关闭按钮为原生）。 */
@Composable
fun HotBannerStack(
    banners: List<HotBanner>,
    baseUrl: String,
    onOpenLink: (String?) -> Unit,
    onDismiss: (HotBanner) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        banners.forEach { banner ->
            HotBannerBar(banner, baseUrl, onOpenLink, onDismiss)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HotBannerBar(
    banner: HotBanner,
    baseUrl: String,
    onOpenLink: (String?) -> Unit,
    onDismiss: (HotBanner) -> Unit,
) {
    val colors = WeTheme.colors
    var appeared by remember(banner.id) { mutableStateOf(false) }
    LaunchedEffect(banner.id) { appeared = true }
    val t by animateFloatAsState(
        targetValue = if (appeared) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow),
        label = "hotBannerAppear",
    )
    val shape = RoundedCornerShape(20.dp)
    val textColor = parseHotColor(banner.textColor, Color.White)
    val bg = parseHotColor(banner.bgColor, Color(0xFF2B4A3D))
    val htmlMode = banner.render == "html" && (!banner.html.isNullOrBlank() || !banner.htmlUrl.isNullOrBlank())

    if (htmlMode) {
        // 横幅内容区域：HTML 渲染；关闭按钮与点击跳转由原生壳层提供
        Box(
            Modifier
                .fillMaxWidth()
                .height(banner.heightDp.dp)
                .graphicsLayer { alpha = t; translationY = -10.dp.toPx() * (1f - t) }
                .shadow(10.dp, shape)
                .clip(shape)
                .background(bg)
                .border(0.7.dp, Color.White.copy(alpha = 0.18f), shape),
        ) {
            HotHtmlView(
                url = banner.htmlUrl,
                html = banner.html,
                baseUrl = baseUrl,
                modifier = Modifier.fillMaxSize(),
                interceptLinks = true,
                backgroundColor = AndroidColor.TRANSPARENT,
                interactive = banner.link.isNullOrBlank(),
                scrollable = false,
                onLink = { target ->
                    if (banner.link.isNullOrBlank()) onOpenLink(target)
                },
            )
            if (!banner.link.isNullOrBlank()) {
                Box(
                    Modifier
                        .matchParentSize()
                        .pressable(onClick = { onOpenLink(banner.link) }),
                )
            }
            if (banner.dismissible) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(24.dp)
                        .shadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Color(0xB3000000))
                        .border(0.5.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                        .pressable(onClick = { onDismiss(banner) }),
                    contentAlignment = Alignment.Center,
                ) {
                    WeIcon(WeIcons.Close, contentDescription = "关闭横幅", size = 10.dp, tint = Color.White)
                }
            }
        }
        return
    }

    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .graphicsLayer { alpha = t; translationY = -10.dp.toPx() * (1f - t) }
            .shadow(10.dp, shape)
            .clip(shape)
            .background(
                if (banner.bgColor.isNullOrBlank() && banner.imageUrl.isNullOrBlank()) {
                    Brush.horizontalGradient(listOf(Color(0xFF233A30), Color(0xFF2C4A3C), Color(0xFF3C6453)))
                } else {
                    Brush.horizontalGradient(listOf(bg, bg))
                },
            )
            .border(0.7.dp, Color.White.copy(alpha = 0.16f), shape)
            .pressable(onClick = {
                if (!banner.link.isNullOrBlank()) onOpenLink(banner.link)
            }),
    ) {
        if (!banner.imageUrl.isNullOrBlank()) {
            WeAsyncImage(
                url = banner.imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                fallbackColor = bg,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0x66000000), Color(0x26000000), Color(0x66000000)),
                        ),
                    ),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (!banner.iconUrl.isNullOrBlank()) {
                    WeAsyncImage(
                        url = banner.iconUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        fallbackColor = Color.Transparent,
                        modifier = Modifier.size(20.dp).clip(CircleShape),
                    )
                } else {
                    WeIcon(WeIcons.Horn, contentDescription = null, size = 15.dp, tint = textColor)
                }
            }
            Spacer(Modifier.width(9.dp))
            val textModifier = Modifier.weight(1f).let { base ->
                if (banner.marquee) base.basicMarquee(initialDelayMillis = 600, iterations = Int.MAX_VALUE) else base
            }
            WeText(
                text = banner.text,
                style = WeTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = textModifier,
            )
            if (!banner.link.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.18f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
                        .pressable(onClick = { onOpenLink(banner.link) })
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                ) {
                    WeText(
                        text = "查看",
                        style = WeTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold),
                        color = textColor,
                        maxLines = 1,
                    )
                }
            }
            if (banner.dismissible) {
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .pressable(onClick = { onDismiss(banner) }),
                    contentAlignment = Alignment.Center,
                ) {
                    WeIcon(WeIcons.Close, contentDescription = "关闭横幅", size = 11.dp, tint = textColor.copy(alpha = 0.82f))
                }
            }
        }
    }
}

/** 全局悬浮挂件：可拖动，点击跳转运营活动，可关闭；原生挂件或 HTML 内容区域。 */
@Composable
fun androidx.compose.foundation.layout.BoxScope.HotFloatingLayer(
    items: List<HotFloating>,
    baseUrl: String,
    onOpenLink: (String?) -> Unit,
    onDismiss: (HotFloating) -> Unit,
) {
    items.forEach { item ->
        var drag by remember(item.id) { mutableStateOf(Offset.Zero) }
        var appeared by remember(item.id) { mutableStateOf(false) }
        LaunchedEffect(item.id) { appeared = true }
        val t by animateFloatAsState(
            targetValue = if (appeared) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
            label = "hotFloatingAppear",
        )
        val size = item.sizeDp.dp
        val shape = RoundedCornerShape(20.dp)
        val bg = parseHotColor(item.bgColor, Color(0xFFE5484D))
        val htmlMode = item.render == "html" && (!item.html.isNullOrBlank() || !item.htmlUrl.isNullOrBlank())
        Box(
            Modifier
                .padding(
                    start = if (item.side == "left") 12.dp else 0.dp,
                    end = if (item.side == "left") 0.dp else 12.dp,
                    bottom = item.bottomOffsetDp.dp,
                )
                .align(if (item.side == "left") Alignment.BottomStart else Alignment.BottomEnd)
                .graphicsLayer {
                    translationX = drag.x
                    translationY = drag.y
                    alpha = t
                    val s = 0.6f + 0.4f * t
                    scaleX = s
                    scaleY = s
                }
                .pointerInput(item.id) {
                    detectDragGestures { change, amount ->
                        change.consume()
                        drag += amount
                    }
                },
        ) {
            if (htmlMode) {
                Box(
                    Modifier
                        .size(size)
                        .shadow(12.dp, shape)
                        .clip(shape),
                ) {
                    HotHtmlView(
                        url = item.htmlUrl,
                        html = item.html,
                        baseUrl = baseUrl,
                        modifier = Modifier.fillMaxSize(),
                        interceptLinks = true,
                        backgroundColor = AndroidColor.TRANSPARENT,
                        interactive = false,
                        scrollable = false,
                    )
                    Box(
                        Modifier
                            .matchParentSize()
                            .clip(shape)
                            .pressable(onClick = { onOpenLink(item.link) }),
                    )
                }
            } else {
                Box(
                    Modifier
                        .size(size)
                        .shadow(12.dp, shape)
                        .clip(shape)
                        .background(bg)
                        .border(0.7.dp, Color.White.copy(alpha = 0.24f), shape)
                        .pressable(onClick = { onOpenLink(item.link) }),
                    contentAlignment = Alignment.Center,
                ) {
                    // 顶部高光，营造 iOS 玻璃质感
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.White.copy(alpha = 0.22f),
                                    0.5f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.10f),
                                ),
                            ),
                    )
                    if (!item.imageUrl.isNullOrBlank()) {
                        WeAsyncImage(
                            url = item.imageUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            fallbackColor = bg,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        ) {
                            WeText(
                                text = (item.text?.takeIf { it.isNotBlank() } ?: item.title.take(2)).take(3),
                                style = WeTheme.type.caption1.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                            )
                            if (!item.title.isNullOrBlank() && !item.text.isNullOrBlank()) {
                                Spacer(Modifier.height(1.dp))
                                WeText(
                                    text = item.title.take(4),
                                    style = WeTheme.type.caption2.copy(fontSize = 9.sp),
                                    color = Color.White.copy(alpha = 0.86f),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            if (item.dismissible) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(20.dp)
                        .shadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Color(0xF2FFFFFF))
                        .border(0.5.dp, Color.Black.copy(alpha = 0.10f), CircleShape)
                        .pressable(onClick = { onDismiss(item) }),
                    contentAlignment = Alignment.Center,
                ) {
                    WeIcon(WeIcons.Close, contentDescription = "关闭挂件", size = 9.dp, tint = Color(0xFF1C1C1E))
                }
            }
        }
    }
}

/** 运营落地页 / 远程网页（横幅、弹窗、入口、挂件跳转后的 H5 页面）：iOS 风格原生导航壳 + HTML 内容。 */
@Composable
fun HotWebScreen(
    container: AppContainer,
    url: String,
    title: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    // 内置网页标题：优先展示网页自身 <title>，未取到前回退路由传入标题，再回退通用文案
    var pageTitle by remember(url) { mutableStateOf("") }
    var webLoading by remember(url) { mutableStateOf(true) }
    var webError by remember(url) { mutableStateOf<String?>(null) }
    var reloadKey by remember(url) { mutableIntStateOf(0) }
    val shownTitle = pageTitle.ifBlank { title.trim() }.ifBlank { if (zh) "活动详情" else "Details" }
    Column(Modifier.fillMaxSize().background(colors.canvas)) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            org.wepo2021.office.designsystem.material.WeGlassBackButton(
                label = if (zh) "返回" else "Back",
                onClick = onBack,
                tint = colors.headerInk,
                onDark = true,
            )
            WeText(
                text = shownTitle,
                style = WeTheme.type.headline,
                color = colors.headerInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            )
            IosGlassCircleButton(
                label = if (zh) "用浏览器打开" else "Open in browser",
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                },
            ) {
                WeIcon(WeIcons.Globe, contentDescription = null, size = 17.dp, tint = colors.headerInk)
            }
        }
        // 注意：这里不能再对 WebView 外层做 shadow / 圆角 clip —— SurfaceView 视频在裁剪层内会只出声不出画面。
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                .background(Color.White),
        ) {
            key(reloadKey) {
                HotHtmlView(
                    url = url,
                    html = null,
                    baseUrl = container.http.oaBaseUrl,
                    modifier = Modifier.fillMaxSize(),
                    interceptLinks = false,
                    backgroundColor = AndroidColor.WHITE,
                    onTitle = { received -> pageTitle = received },
                    onLoadingChange = { loading -> webLoading = loading },
                    onMainFrameError = { err -> webError = err },
                )
            }
            if (webLoading && webError == null) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 14.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xCC111827))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    WeText(
                        text = if (zh) "网页加载中…" else "Loading page…",
                        style = WeTheme.type.caption1,
                        color = Color.White,
                    )
                }
            }
            webError?.let { err ->
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xF2FFFFFF))
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    WeText(
                        text = if (zh) "网页打开失败" else "Failed to open page",
                        style = WeTheme.type.headline,
                        color = Color(0xFF1B2A24),
                    )
                    Spacer(Modifier.height(6.dp))
                    WeText(
                        text = err,
                        style = WeTheme.type.caption1,
                        color = Color(0xFF6B7280),
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF264438))
                                .pressable(onClick = {
                                    webError = null
                                    webLoading = true
                                    reloadKey += 1
                                }, scaleDown = 0.95f)
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        ) {
                            WeText(text = if (zh) "重新加载" else "Reload", style = WeTheme.type.callout, color = Color.White)
                        }
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFE5E7EB))
                                .pressable(onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                }, scaleDown = 0.95f)
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        ) {
                            WeText(text = if (zh) "用浏览器打开" else "Open in browser", style = WeTheme.type.callout, color = Color(0xFF1B2A24))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IosGlassCircleButton(label: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val colors = WeTheme.colors
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .border(0.7.dp, Color.White.copy(alpha = 0.20f), CircleShape)
            .pressable(onClick = onClick, scaleDown = 0.88f),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** 使用系统浏览器打开外部链接（开屏等没有导航容器时回退）。 */
fun openExternalUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

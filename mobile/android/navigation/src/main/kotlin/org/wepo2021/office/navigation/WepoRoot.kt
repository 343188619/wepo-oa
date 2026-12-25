package org.wepo2021.office.navigation

import android.Manifest
import android.content.Intent
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.withContext
import androidx.compose.runtime.key
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.AppContainer
import org.wepo2021.office.core.location.WeLocation
import org.wepo2021.office.core.model.HotBanner
import org.wepo2021.office.core.model.HotConfig
import org.wepo2021.office.core.model.HotEntry
import org.wepo2021.office.core.model.HotFloating
import org.wepo2021.office.core.model.HotPopup
import org.wepo2021.office.core.model.HotSplash
import org.wepo2021.office.core.model.WeBootstrap
import org.wepo2021.office.core.model.WeConversation
import org.wepo2021.office.core.model.WeEvent
import org.wepo2021.office.core.model.WeMeeting
import org.wepo2021.office.core.model.WeMessage
import org.wepo2021.office.core.model.WeSession
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.nav.WeDeepLinks
import org.wepo2021.office.core.net.ApiErrorKind
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.net.str
import org.wepo2021.office.core.repo.AppEvent
import org.wepo2021.office.core.repo.AuthState
import org.wepo2021.office.core.repo.ConnectionState
import org.wepo2021.office.core.repo.UpdateDownloadStatus
import org.wepo2021.office.core.repo.UpdateInfo
import org.wepo2021.office.core.share.ShareInbox
import org.wepo2021.office.core.store.WeSettings
import org.wepo2021.office.core.ui.ProgressHandle
import org.wepo2021.office.core.ui.ProgressHub
import org.wepo2021.office.core.ui.WeToast
import org.wepo2021.office.core.util.WeMediaCache
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.core.util.WeVideoThumbs
import org.wepo2021.office.designsystem.R
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.WeLang
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.ChatBackdrop
import org.wepo2021.office.designsystem.material.FestivalDecor
import org.wepo2021.office.designsystem.material.LocalChatBackdrop
import org.wepo2021.office.designsystem.material.LocalChatBannerSlot
import org.wepo2021.office.designsystem.material.LocalFestivalDecor
import org.wepo2021.office.designsystem.material.LocalHotHtmlSlot
import org.wepo2021.office.designsystem.material.LocalWeWindowInfo
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.WeWindowClass
import org.wepo2021.office.designsystem.material.WeWindowInfo
import org.wepo2021.office.designsystem.material.WeDialog
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeGlassRail
import org.wepo2021.office.designsystem.material.WeGlassSidebar
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeHaptic
import org.wepo2021.office.designsystem.material.WeOfflineBar
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.rememberWeHaptics
import org.wepo2021.office.designsystem.material.WeTabBar
import org.wepo2021.office.designsystem.material.WeTabItem
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeWorkspaceLoadingScreen
import org.wepo2021.office.designsystem.material.LocalSheetHost
import org.wepo2021.office.designsystem.material.SheetHostState
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeSheetHost
import org.wepo2021.office.designsystem.material.navBarBottomPadding
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeDarkColors
import org.wepo2021.office.designsystem.token.WeDecor
import org.wepo2021.office.designsystem.token.WeLightColors
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.feature.auth.AnnouncementDialog
import org.wepo2021.office.feature.auth.FrozenOverlay
import org.wepo2021.office.feature.auth.LanguageScreen
import org.wepo2021.office.feature.auth.LoginMode
import org.wepo2021.office.feature.auth.LoginScreen
import org.wepo2021.office.feature.auth.LoginUiState
import org.wepo2021.office.feature.auth.SplashScreen
import org.wepo2021.office.feature.auth.TermsScreen
import org.wepo2021.office.feature.auth.UpdateDialog
import org.wepo2021.office.feature.auth.WePermissionGate
import org.wepo2021.office.feature.contacts.BlacklistScreen
import org.wepo2021.office.feature.contacts.ContactsScreen
import org.wepo2021.office.feature.contacts.UserDetailScreen
import org.wepo2021.office.feature.me.CropShape
import org.wepo2021.office.feature.me.ImageCropDialog
import org.wepo2021.office.feature.accel.ui.AccelScreen
import org.wepo2021.office.feature.me.MeScreen
import org.wepo2021.office.feature.me.MeStats
import org.wepo2021.office.feature.me.PasswordScreen
import org.wepo2021.office.feature.me.PhoneChangeState
import org.wepo2021.office.feature.me.ProfileEditScreen
import org.wepo2021.office.feature.me.SessionsScreen
import org.wepo2021.office.feature.me.bitmapToJpegDataUrl
import org.wepo2021.office.core.util.WeMediaFiles
import org.wepo2021.office.core.model.WeDriveItem
import org.wepo2021.office.feature.messages.ChatScreen
import org.wepo2021.office.feature.messages.ChatViewModel
import org.wepo2021.office.feature.messages.CreateGroupScreen
import org.wepo2021.office.feature.messages.GroupManageScreen
import org.wepo2021.office.feature.messages.GroupMembersScreen
import org.wepo2021.office.feature.messages.MediaPickerOverlay
import org.wepo2021.office.feature.messages.MessagesPane
import org.wepo2021.office.feature.messages.MessagesScreen
import org.wepo2021.office.feature.messages.PickedMedia
import org.wepo2021.office.feature.messages.groupBadge
import org.wepo2021.office.feature.workbench.ApprovalDetailScreen
import org.wepo2021.office.feature.workbench.ApprovalsScreen
import org.wepo2021.office.feature.workbench.AttendanceScreen
import org.wepo2021.office.feature.workbench.CreateApprovalSheet
import org.wepo2021.office.feature.workbench.DocumentsScreen
import org.wepo2021.office.feature.workbench.DriveScreen
import org.wepo2021.office.feature.workbench.MeetingDetailScreen
import org.wepo2021.office.feature.workbench.MeetingsScreen
import org.wepo2021.office.feature.workbench.MomentsScreen
import org.wepo2021.office.feature.workbench.ScheduleScreen
import org.wepo2021.office.feature.workbench.WorkbenchApp
import org.wepo2021.office.feature.workbench.WorkbenchScreen

private fun classifyWindow(width: Int, height: Int): WeWindowInfo {
    val cls = when {
        width >= 1600 -> WeWindowClass.ExtraLarge
        width >= 1200 -> WeWindowClass.Large
        width >= 840 -> WeWindowClass.Expanded
        width >= 600 -> WeWindowClass.Medium
        else -> WeWindowClass.Compact
    }
    return WeWindowInfo(
        widthDp = width,
        heightDp = height,
        windowClass = cls,
        heightCompact = height < 480,
    )
}

@Composable
fun WepoRoot(container: AppContainer) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = WeSettings())
    val authState by container.auth.state.collectAsStateWithLifecycle()
    val bootstrap by container.workspace.bootstrap.collectAsStateWithLifecycle()
    val workspaceErrorRoot by container.workspace.error.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.themeMode) {
        "light" -> false
        "dark" -> true
        else -> systemDark
    }
    val language = WeLang.from(settings.language)
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    // 手动检查更新 / 服务端实时推送命中新版本时，即使之前点过「稍后」也重新弹出提示
    var updatePrompt by remember { mutableStateOf(false) }
    var updateChecking by remember { mutableStateOf(false) }
    val rootContext = LocalContext.current
    val rootHaptics = rememberWeHaptics()

    // 热更新远程配置：启动即拉取（带本地缓存），按当前用户/版本过滤定向条件
    val hotRaw by container.hotConfig.config.collectAsStateWithLifecycle()
    val hotUser = (authState as? AuthState.SignedIn)?.user ?: (authState as? AuthState.Frozen)?.user
    val hot = remember(hotRaw, hotUser?.id, hotUser?.role, hotUser?.deptId) {
        hotRaw.filteredFor(hotUser, container.appVersionCode)
    }
    var hotSplash by remember { mutableStateOf<HotSplash?>(null) }
    // 冷启动品牌开屏（含寄语）：盖在整个应用之上完整播放一次，下面同时完成设置读取/登录恢复/工作区同步
    var bootSplashDone by rememberSaveable { mutableStateOf(false) }
    val previewMode = org.wepo2021.office.core.BuildConfig.PREVIEW_MODE
    // 界面预览模式：直接使用本地 Mock 服务演示账号自动登录，不接触任何真实组织数据。
    LaunchedEffect(previewMode, authState) {
        if (previewMode && authState is AuthState.SignedOut) {
            container.auth.signInWithPassword("preview", "preview123")
        }
    }

    // 所有客户端必须登录后才获取更新：按账号态检查更新，未登录时不请求也不弹更新
    LaunchedEffect(authState) {
        if (authState is AuthState.SignedIn) {
            // 先恢复上次确认的强制更新：断网/杀进程重启也不能绕过强制更新弹窗
            val cached = container.updates.cachedMandatory()
            if (cached != null) updateInfo = cached
            when (val result = container.updates.check()) {
                is ApiResult.Ok -> {
                    if (result.value != null) {
                        updateInfo = result.value
                    } else if (cached != null && container.updates.cachedMandatory() == null) {
                        updateInfo = null
                    }
                }
                else -> Unit
            }
        } else {
            updateInfo = null
            updatePrompt = false
        }
    }
    LaunchedEffect(Unit) {
        // 热更新配置首拉：正式源失败时 debug 包会回退本机调试源，均失败则使用本地缓存
        container.hotConfig.refresh(force = true)
    }
    // 服务端通过 WS 广播 app:config（运营改配置）后立即拉取生效
    LaunchedEffect(Unit) {
        container.workspace.hotConfigUpdates.collect {
            container.hotConfig.refresh(force = true)
        }
    }
    // 开屏运营位：每次冷启动展示一次（按配置的频控与跳过策略）
    LaunchedEffect(hotRaw.version, hotRaw.splash?.id, hotUser?.id, authState) {
        if (hotRaw.version == 0L || hotSplash != null) return@LaunchedEffect
        val splash = hot.splash ?: return@LaunchedEffect
        if (container.hotConfig.shouldShow(splash.id, splash.frequency)) {
            container.hotConfig.markShown(splash.id, splash.frequency)
            container.hotConfig.reportEvent("splash", splash.id, "show")
            hotSplash = splash
        }
    }
    // 回到前台时复查版本：服务端新发布的强制更新不能因应用一直运行而被绕过
    val updateLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(updateLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (container.auth.state.value is AuthState.SignedIn) {
                    scope.launch {
                        val result = container.updates.check()
                        if (result is ApiResult.Ok) {
                            if (result.value != null) {
                                updateInfo = result.value
                            } else if (updateInfo?.mustUpgrade == true && container.updates.cachedMandatory() == null) {
                                updateInfo = null
                                updatePrompt = false
                            }
                        }
                    }
                }
                // 回到前台节流刷新热更新配置（60 秒内不重复请求）
                container.hotConfig.refresh(force = false, throttleMs = 60_000L)
            }
        }
        updateLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { updateLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(updateInfo?.versionCode) {
        updateInfo?.let { info ->
            // 检测到新版本：成功上升触感提示（连续两下）
            rootHaptics.success()
            container.updateDownloader.prepare(info)
        }
    }
    // 服务端通过 WS 推送版本更新时，登录态下统一走登录鉴权接口重新获取：
    // 由服务端按推送名单与版本策略决定该用户是否能收到更新以及是否强制更新。
    LaunchedEffect(Unit) {
        container.workspace.updatePushes.collect {
            if (container.auth.state.value !is AuthState.SignedIn) return@collect
            when (val result = container.updates.check()) {
                is ApiResult.Ok -> {
                    val pushed = result.value
                    if (pushed != null) {
                        updateInfo = pushed
                        updatePrompt = true
                    } else if (updateInfo?.mustUpgrade != true || container.updates.cachedMandatory() == null) {
                        // 被移出推送名单或策略变化后不再提示更新
                        updateInfo = null
                        updatePrompt = false
                    }
                }
                else -> Unit
            }
        }
    }
    val checkUpdateManually: () -> Unit = {
        if (!updateChecking) {
            scope.launch {
                updateChecking = true
                try {
                    when (val result = container.updates.check()) {
                        is ApiResult.Ok -> {
                            val info = result.value
                            if (info != null) {
                                // 手动检测发现新版本：立即触感提示（同一版本重复检测也能感知）
                                rootHaptics.success()
                                updateInfo = info
                                updatePrompt = true
                            } else {
                                if (updateInfo?.mustUpgrade != true) updateInfo = null
                                WeToast.info(if (language == WeLang.En) "You're on the latest version" else "当前已是最新版本")
                            }
                        }
                        is ApiResult.Err -> {
                            rootHaptics.warning()
                            WeToast.error(
                                if (language == WeLang.En) "Couldn't check for updates. Please try again."
                                else "检查更新失败，请稍后重试",
                            )
                        }
                    }
                } finally {
                    updateChecking = false
                }
            }
        }
    }
    LaunchedEffect(authState) {
        val token = container.session.token.value
        when (authState) {
            is AuthState.SignedIn -> if (token != null) container.workspace.start(token)
            is AuthState.SignedOut -> container.workspace.stop()
            is AuthState.Initializing -> {
                val cached = container.session.user.value
                if (token == null || cached == null) {
                    container.auth.forceSignOut()
                } else {
                    container.auth.onBootstrapUser(WeUser.from(cached))
                    container.workspace.start(token)
                }
            }
            is AuthState.Frozen -> Unit
        }
    }

    // 系统关闭动画（开发者选项 / 无障碍「移除动画」）时同样按「减少动态效果」处理
    val systemAnimationsOff = remember(rootContext) {
        runCatching {
            Settings.Global.getFloat(rootContext.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    WeTheme(
        colors = if (dark) WeDarkColors else WeLightColors,
        reduceMotion = settings.reduceMotion || systemAnimationsOff,
        // 装饰纹样始终开启（开关已锁定，不允许关闭）
        decor = WeDecor(pictures = true, grain = true, arcs = true),
        language = language,
    ) {
        // 全局底部弹层宿主：所有 WeSheet 由它统一渲染，关闭时先缩回屏幕底部再卸载
        val sheetHost = remember { SheetHostState() }
        androidx.compose.runtime.CompositionLocalProvider(LocalSheetHost provides sheetHost) {
        // 向窗口/图层声明「优先高刷新率」：Android 15+ 走系统帧率请求接口，Compose 动画与滚动才能跑满 120/144Hz
        Box(
            Modifier
                .fillMaxSize()
                .preferredFrameRate(FrameRateCategory.High)
                .background(WeTheme.colors.canvas),
        ) {
            // 强制权限门禁：每次进入 App / 回到前台先校验全部权限，缺失任意一项时只显示拦截页且不渲染任何应用内容；
            // 必须全部授权成功后才渲染并进入应用
            WePermissionGate(enabled = !previewMode) {
            val frozen = authState as? AuthState.Frozen
            when {
                !previewMode && !settings.termsAccepted -> EntryFlow(
                    settings = settings,
                    onLanguage = { scope.launch { container.settings.setLanguage(it.code) } },
                    onAcceptTerms = { scope.launch { container.settings.setTermsAccepted(true) } },
                )

                authState is AuthState.SignedOut || authState is AuthState.Initializing -> LoginFlow(
                    container = container,
                    termsAccepted = settings.termsAccepted,
                    language = language,
                    initializing = authState is AuthState.Initializing,
                )

                else -> {
                    val user = (authState as? AuthState.SignedIn)?.user ?: frozen?.user
                    if (user == null) {
                        LoginFlow(container, settings.termsAccepted, language, false)
                    } else {
                        Shell(
                            container = container,
                            bootstrap = bootstrap,
                            me = user,
                            settings = settings,
                            hot = hot,
                            onSignOut = { scope.launch { container.auth.signOut() } },
                            splashBlocking = hotSplash != null,
                            updateChecking = updateChecking,
                            onCheckUpdate = checkUpdateManually,
                        )
                        if (authState is AuthState.SignedIn) {
                            AnnouncementPopup(
                                container = container,
                                bootstrap = bootstrap,
                                seenId = settings.announcementSeenId,
                                onSeen = { id -> scope.launch { container.settings.setAnnouncementSeen(id) } },
                            )
                        }
                        // 首次同步工作区（bootstrap 尚未返回）时展示全屏加载动画与骨架占位，避免空白页/黑屏干等；
                        // 请求失败时让位给离线栏与重试，不把用户困在加载页。
                        if (authState is AuthState.SignedIn && bootstrap.me == null && workspaceErrorRoot == null) {
                            WeWorkspaceLoadingScreen(zh = language == WeLang.Zh)
                        }
                        // 封禁弹窗盖在所有页面/权限门禁/公告弹窗之上，实时收到封禁通知立即显示
                        frozen?.let {
                            FrozenOverlay(
                                user = it.user,
                                onLogout = { scope.launch { container.auth.signOut() } },
                            )
                        }
                    }
                }
            }

            // 首次进入使用向导：登录且工作区就绪后强制展示一次（不可跳过，读完最后一页写入 guideSeen）；
            // 绘制在权限门禁之下，权限未全部开启时仍由门禁优先拦截
            val guideUser = (authState as? AuthState.SignedIn)?.user
            if (!previewMode && guideUser != null && !settings.guideSeen && frozen == null) {
                OnboardingGuide(
                    userName = guideUser.name,
                    onFinish = { scope.launch { container.settings.setGuideSeen(true) } },
                )
            }

            // 品牌启动动画 + 寄语：冷启动时在最上层完整播放，结束后淡出露出已就绪的界面
            AnimatedVisibility(
                visible = !bootSplashDone,
                exit = fadeOut(tween(520)),
            ) {
                SplashScreen(onDone = { bootSplashDone = true })
            }

            // 开屏运营位（图片/HTML）：盖在应用之上、强制更新弹窗之下
            hotSplash?.let { splash ->
                HotSplashOverlay(
                    item = splash,
                    baseUrl = container.http.oaBaseUrl,
                    onDone = { hotSplash = null },
                    onOpenLink = { link ->
                        val target = link.trim()
                        if (target.startsWith("http://", true) || target.startsWith("https://", true)) {
                            openExternalUrl(rootContext, target)
                        } else if (target.startsWith("/")) {
                            WeDeepLinks.post(target)
                        }
                    },
                )
            }

            updateInfo?.let { info ->
                // 下载进度只在独立的小组件里订阅，避免每个进度回调都重组整个根界面
                UpdateOverlay(
                    container = container,
                    info = info,
                    prompt = updatePrompt,
                    dismissedCode = settings.dismissedUpdateCode,
                    onLater = {
                        if (!info.mustUpgrade) {
                            container.updateDownloader.pause()
                            updatePrompt = false
                            updateInfo = null
                            scope.launch { container.settings.setDismissedUpdate(info.versionCode) }
                        }
                    },
                )
            }
            }
        }
        WeSheetHost(sheetHost)
        // 全局居中顶层提示 + 上传下载进度卡片：必须在最外层最后绘制，保证盖在所有页面/弹窗之上
        WeFeedbackHost()
        }
    }
}

@Composable
private fun UpdateOverlay(
    container: AppContainer,
    info: UpdateInfo,
    prompt: Boolean,
    dismissedCode: Int?,
    onLater: () -> Unit,
) {
    val updateState by container.updateDownloader.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val state = updateState.takeIf { it.versionCode == info.versionCode }
    val inProgress = state != null && state.status != UpdateDownloadStatus.Idle
    if (info.mustUpgrade || prompt || dismissedCode != info.versionCode || inProgress) {
        // 检测全球加速 VPN 是否开启：开启时下载会走加速隧道，速度明显变慢，弹窗内提供一键关闭按钮
        var vpnActive by remember { mutableStateOf(org.wepo2021.office.feature.accel.data.AccelVpn.isRunning) }
        LaunchedEffect(info.versionCode) {
            while (true) {
                vpnActive = org.wepo2021.office.feature.accel.data.AccelVpn.isRunning
                delay(600)
            }
        }
        UpdateDialog(
            info = info,
            state = state ?: org.wepo2021.office.core.repo.UpdateDownloadState(
                versionCode = info.versionCode,
                total = info.size,
            ),
            onUpdate = { container.updateDownloader.start(info) },
            onPause = { container.updateDownloader.pause() },
            onInstall = { container.updateDownloader.install(info) },
            onLater = onLater,
            vpnActive = vpnActive,
            onDisableVpn = {
                runCatching { org.wepo2021.office.feature.accel.data.AccelVpn.stop() }
                vpnActive = false
                WeToast.success("已关闭 VPN，正在恢复高速下载")
                val current = container.updateDownloader.state.value
                val shouldResume = current.versionCode == info.versionCode &&
                    (current.status == UpdateDownloadStatus.Downloading ||
                        current.status == UpdateDownloadStatus.Paused ||
                        current.status == UpdateDownloadStatus.Failed)
                if (shouldResume) {
                    scope.launch {
                        container.updateDownloader.pause()
                        delay(350)
                        container.updateDownloader.start(info)
                    }
                }
            },
        )
    }
}

@Composable
private fun EntryFlow(
    settings: WeSettings,
    onLanguage: (WeLang) -> Unit,
    onAcceptTerms: () -> Unit,
) {
    // 启动动画已由根层统一展示，入口流程直接从选择语言开始
    var step by rememberSaveable { mutableStateOf(1) }
    val language = WeLang.from(settings.language)
    when (step) {
        0 -> SplashScreen(onDone = { step = 1 })
        1 -> LanguageScreen(
            selected = language,
            onSelect = onLanguage,
            onContinue = { step = 2 },
            onOpenTerms = { step = 2 },
        )
        else -> TermsScreen(
            language = language,
            onAccept = onAcceptTerms,
            onBack = { step = 1 },
        )
    }
}

@Composable
private fun LoginFlow(
    container: AppContainer,
    termsAccepted: Boolean,
    language: WeLang,
    initializing: Boolean,
) {
    val strings = LocalStrings.current
    var state by remember { mutableStateOf(LoginUiState(termsAccepted = termsAccepted)) }
    var showTerms by rememberSaveable { mutableStateOf(false) }
    var countdown by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            kotlinx.coroutines.delay(1000)
            countdown -= 1
        }
    }

    if (initializing) {
        SplashScreen(onDone = {})
        return
    }
    if (showTerms) {
        TermsScreen(language = language, onAccept = { showTerms = false }, onBack = { showTerms = false })
        return
    }

    LoginScreen(
        language = language,
        state = state.copy(countdown = countdown),
        onAccountChange = { state = state.copy(account = it, error = null) },
        onPasswordChange = { state = state.copy(password = it, error = null) },
        onPhoneChange = { state = state.copy(phone = it, error = null) },
        onCodeChange = { state = state.copy(code = it, error = null) },
        onToggleMode = {
            state = state.copy(
                mode = if (state.mode == LoginMode.Password) LoginMode.Sms else LoginMode.Password,
                error = null,
            )
        },
        onSendCode = {
            scope.launch {
                when (val result = container.auth.requestSmsCode(state.phone)) {
                    is ApiResult.Ok -> countdown = result.value
                    is ApiResult.Err -> state = state.copy(error = strings.errorText(result.error.kind.name))
                }
            }
        },
        onSubmit = {
            if (!termsAccepted) {
                state = state.copy(error = strings.loginNeedTerms)
                return@LoginScreen
            }
            if (state.submitting) return@LoginScreen
            state = state.copy(submitting = true, error = null)
            scope.launch {
                val result = if (state.mode == LoginMode.Password) {
                    container.auth.signInWithPassword(state.account, state.password)
                } else {
                    container.auth.signInWithSms(state.phone, state.code)
                }
                state = when (result) {
                    is ApiResult.Ok -> state.copy(submitting = false)
                    is ApiResult.Err -> state.copy(
                        submitting = false,
                        error = if (result.error.kind == ApiErrorKind.Unauthorized && state.mode == LoginMode.Password) {
                            strings.errLoginFailed
                        } else {
                            strings.errorText(result.error.kind.name)
                        },
                    )
                }
            }
        },
        onOpenTerms = { showTerms = true },
    )
}

@Composable
private fun AnnouncementPopup(
    container: AppContainer,
    bootstrap: WeBootstrap,
    seenId: String?,
    onSeen: (String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var dismissed by remember { mutableStateOf(false) }
    val target = bootstrap.announcements.firstOrNull {
        it.showOnEntry && !it.read && !it.shown && it.id != seenId
    }
    if (target != null && !dismissed) {
        LaunchedEffect(target.id) {
            runCatching { container.oa.shownAnnouncement(target.id) }
        }
        AnnouncementDialog(
            announcement = target,
            onRead = {
                scope.launch { container.workspace.readAnnouncement(target.id) }
                onSeen(target.id)
            },
            onDismiss = {
                dismissed = true
                onSeen(target.id)
            },
        )
    }
}

@Composable
private fun Shell(
    container: AppContainer,
    bootstrap: WeBootstrap,
    me: WeUser,
    settings: WeSettings,
    hot: HotConfig,
    onSignOut: () -> Unit,
    splashBlocking: Boolean = false,
    updateChecking: Boolean = false,
    onCheckUpdate: () -> Unit = {},
) {
    val strings = LocalStrings.current
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val current = backStack?.destination
    val workspaceError by container.workspace.error.collectAsStateWithLifecycle()
    val connection by container.workspace.connection.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val appContext = LocalContext.current
    val pages = remember { PageStateStore() }
    // 账号切换时清空上一个账号的页面状态，避免串号；同一账号内全程保留滚动/标签/筛选等状态
    var pageStoreUserId by remember { mutableStateOf<String?>(null) }
    val activeUserId = bootstrap.me?.id
    LaunchedEffect(activeUserId) {
        if (!activeUserId.isNullOrBlank()) {
            if (pageStoreUserId != null && pageStoreUserId != activeUserId) pages.clear()
            pageStoreUserId = activeUserId
        }
    }
    // 稳定回调：bootstrap 同步（新消息/在线状态）导致 Shell 重组时，不因 lambda 实例变化把整棵页面树跟着重组
    val openUser: (String) -> Unit = remember(navController) {
        { id -> navController.weNavigate(UserDetailRoute(id)) }
    }

    // 来电：WS call:incoming → 全屏来电界面；接听后申请权限再进入原生通话页
    var incomingCall by remember { mutableStateOf<AppEvent.IncomingCall?>(null) }
    // 应用从后台重新打开/Activity 重建时，恢复仍在响铃的来电全屏界面
    LaunchedEffect(Unit) {
        if (incomingCall == null) {
            org.wepo2021.office.core.notify.IncomingCallBus.fresh()?.let { incomingCall = it }
        }
    }
    // 前台收到的 DING 强提醒：应用内全屏提醒 + 服务端 TTS 朗读（闹钟音量拉满）
    var activeDing by remember { mutableStateOf<AppEvent.Ding?>(null) }
    LaunchedEffect(activeDing) {
        activeDing?.let { ding ->
            org.wepo2021.office.core.notify.DingAlertPlayer.start(
                appContext,
                org.wepo2021.office.core.notify.DingAlertPlayer.announcementText(
                    senderName = ding.senderName,
                    deptName = ding.deptName,
                    senderTitle = ding.senderTitle,
                ),
            )
        }
    }
    var pendingAcceptCall by remember { mutableStateOf<AppEvent.IncomingCall?>(null) }
    fun launchCall(pending: AppEvent.IncomingCall) {
        val peer = bootstrap.users.firstOrNull { it.id == pending.fromId }
        navController.weNavigate(
            CallRoute(
                callId = pending.callId,
                peerId = pending.fromId,
                peerName = peer?.name ?: pending.fromName,
                peerTitle = peer?.title.orEmpty(),
                peerDept = peer?.deptName.orEmpty(),
                peerAvatar = peer?.avatarUrl,
                mode = pending.mode,
                role = "callee",
            ),
        )
    }
    val callPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val pending = pendingAcceptCall
        pendingAcceptCall = null
        if (pending != null) {
            val micGranted = result[Manifest.permission.RECORD_AUDIO]
                ?: (androidx.core.content.ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED)
            val cameraGranted = result[Manifest.permission.CAMERA]
                ?: (androidx.core.content.ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED)
            if (micGranted) {
                val actual = if (pending.mode == "video" && !cameraGranted) {
                    WeToast.info(if (strings === ZhStrings) "摄像头未授权，已切换为语音通话" else "Camera not granted — using voice call")
                    pending.copy(mode = "audio")
                } else pending
                incomingCall = null
                org.wepo2021.office.core.notify.IncomingCallBus.clear()
                launchCall(actual)
            } else {
                org.wepo2021.office.core.notify.IncomingCallBus.clear()
                container.workspace.sendCallSignal("call:reject", pending.fromId, pending.callId, pending.mode)
                WeToast.error(if (strings === ZhStrings) "需要麦克风权限才能接听通话" else "Microphone permission is required to answer calls")
            }
        }
    }

    // 后台来电悬浮窗/通知里的「接听 / 拒绝」动作：统一在导航树内消费。
    // 关键修复：必须等界面真正回到前台（RESUMED）后再处理——应用在后台时 Activity 若仍存活，
    // LaunchedEffect 协程会立刻收到 StateFlow；此前直接消费并导航，通话页会在后台加载
    // （WebView 拿不到麦克风/摄像头，后台拉起界面还可能被 ROM 拦截），表现就是「点了接听却接不起来」。
    // 现在动作保留在总线里，openApp/系统通知把界面带回前台后立刻建立通话并进入通话页。
    val callActionLifecycleOwner = LocalLifecycleOwner.current
    var callActionResumed by remember {
        mutableStateOf(callActionLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(callActionLifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            callActionResumed = callActionLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        callActionLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { callActionLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var pendingCallAction by remember {
        mutableStateOf<org.wepo2021.office.core.notify.CallActionBus.Action?>(null)
    }
    LaunchedEffect(Unit) {
        org.wepo2021.office.core.notify.CallActionBus.pending
            .filterNotNull()
            .collect { pendingCallAction = it }
    }
    LaunchedEffect(callActionResumed, pendingCallAction) {
        if (!callActionResumed) return@LaunchedEffect
        val action = pendingCallAction ?: return@LaunchedEffect
        pendingCallAction = null
        org.wepo2021.office.core.notify.CallActionBus.consume()
        val pending = org.wepo2021.office.core.notify.IncomingCallBus.current.value
            ?: AppEvent.IncomingCall(action.callId, action.fromId, action.fromName, action.mode)
        if (action.accept) {
            val perms = if (pending.mode == "video") {
                arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
            } else {
                arrayOf(Manifest.permission.RECORD_AUDIO)
            }
            val missing = perms.filter {
                androidx.core.content.ContextCompat.checkSelfPermission(appContext, it) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            if (missing.isEmpty()) {
                incomingCall = null
                org.wepo2021.office.core.notify.IncomingCallBus.clear()
                launchCall(pending)
            } else {
                pendingAcceptCall = pending
                runCatching { callPermLauncher.launch(missing.toTypedArray()) }
            }
        } else {
            container.workspace.sendCallSignal("call:reject", pending.fromId, pending.callId, pending.mode)
            org.wepo2021.office.core.notify.IncomingCallBus.clear()
            if (incomingCall?.callId == pending.callId) incomingCall = null
            WeToast.info(if (strings === ZhStrings) "已拒绝来电" else "Call declined")
        }
    }
    // 后台悬浮窗点了「拒绝」后 Bus 被清空：正在展示的来电界面（若仍保留在组合中）也要同步收起
    LaunchedEffect(Unit) {
        org.wepo2021.office.core.notify.IncomingCallBus.current.collect { bus ->
            if (bus == null && incomingCall != null) incomingCall = null
        }
    }

    var filter by rememberSaveable { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedConversation by rememberSaveable { mutableStateOf<String?>(null) }

    /** 站内深链跳转：返回 true 表示已识别并处理；无法识别的路径返回 false（由调用方决定兜底页面）。 */
    fun navigateLink(link: String): Boolean {
        val raw = link.trim()
        if (raw.isEmpty()) return false
        val oaBase = container.http.oaBaseUrl.trimEnd('/')
        val normalized = when {
            raw.startsWith(oaBase, ignoreCase = true) -> raw.substring(oaBase.length).ifBlank { "/" }
            raw.startsWith("https://oa.wepo2021.org", true) || raw.startsWith("http://oa.wepo2021.org", true) -> {
                val rest = raw.substringAfter("wepo2021.org", "")
                if (rest.startsWith("/")) rest else "/"
            }
            raw.startsWith("http://", true) || raw.startsWith("https://", true) -> {
                navController.weNavigate(HotWebRoute(url = raw))
                return true
            }
            raw.startsWith("/") -> raw
            else -> "/$raw"
        }
        val path = normalized.substringBefore("?").trimEnd('/').ifBlank { "/" }
        val query = normalized.substringAfter("?", "")
        fun queryParam(vararg names: String): String? = query.split("&").firstNotNullOfOrNull { pair ->
            val key = pair.substringBefore("=")
            if (names.any { it == key }) pair.substringAfter("=", "").takeIf { it.isNotBlank() } else null
        }
        return when {
            // 桌面小组件 / 控制中心磁贴快捷入口：/accel 打开加速页，/accel-start 进入后自动走开启流程
            path == "/accel" || path == "/accel-start" || path == "/acceleration" -> {
                navController.weNavigate(AccelRoute(autoStart = path == "/accel-start"))
                true
            }
            path.startsWith("/chat/") -> {
                val id = path.removePrefix("/chat/").substringBefore("/")
                val messageId = queryParam("m", "messageId", "msg", "message")
                if (id.isNotBlank()) {
                    navController.weNavigate(ChatRoute(id, messageId))
                    true
                } else false
            }
            path.startsWith("/conversations/") -> {
                val id = path.removePrefix("/conversations/").substringBefore("/")
                val messageId = queryParam("m", "messageId", "msg", "message")
                if (id.isNotBlank()) {
                    navController.weNavigate(ChatRoute(id, messageId))
                    true
                } else false
            }
            path == "/chat" || path == "/messages" -> {
                navController.weNavigate(MessagesRoute)
                true
            }
            path.startsWith("/approvals/") || path.startsWith("/approval/") -> {
                val id = path.removePrefix("/approvals/").removePrefix("/approval/").substringBefore("/")
                if (id.isNotBlank()) {
                    navController.weNavigate(ApprovalDetailRoute(id))
                    true
                } else false
            }
            path == "/approvals" -> {
                navController.weNavigate(ApprovalsRoute)
                true
            }
            path.startsWith("/meetings/") -> {
                val id = path.removePrefix("/meetings/").substringBefore("/")
                if (id.isNotBlank()) {
                    navController.weNavigate(WebRoomRoute(meetingRoomUrl(container, id), immersive = true))
                    true
                } else false
            }
            path == "/meetings" -> {
                navController.weNavigate(MeetingsRoute)
                true
            }
            path.startsWith("/announcements/") -> {
                val id = path.removePrefix("/announcements/").substringBefore("/")
                if (id.isNotBlank()) {
                    navController.weNavigate(AnnouncementDetailRoute(id))
                    true
                } else false
            }
            path == "/announcements" -> {
                navController.weNavigate(AnnouncementsRoute)
                true
            }
            path == "/notifications" -> {
                navController.weNavigate(NotificationsRoute)
                true
            }
            path == "/contacts" || path.startsWith("/contacts/") -> {
                navController.weNavigate(ContactsRoute)
                true
            }
            path == "/drive" || path.startsWith("/drive/") -> {
                navController.weNavigate(DriveRoute)
                true
            }
            path == "/workbench" -> {
                navController.weNavigate(WorkbenchRoute)
                true
            }
            path == "/moments" -> {
                navController.weNavigate(MomentsRoute)
                true
            }
            path == "/me" -> {
                navController.weNavigate(MeRoute)
                true
            }
            path == "/admin" -> {
                navController.weNavigate(AdminConsoleRoute)
                true
            }
            path == "/hr" || path == "/people" -> {
                navController.weNavigate(HrCenterRoute)
                true
            }
            path == "/schedule" -> {
                navController.weNavigate(ScheduleRoute)
                true
            }
            path == "/attendance" -> {
                navController.weNavigate(AttendanceRoute)
                true
            }
            path == "/documents" || path.startsWith("/documents/") -> {
                val docId = path.removePrefix("/documents").trim('/').takeIf { it.isNotBlank() }
                navController.weNavigate(DocumentsRoute(docId))
                true
            }
            else -> false
        }
    }

    // ---- 全局热更新内容：弹窗 / 横幅 / 悬浮挂件（按频控与会话内关闭记录） ----
    var dismissedPopupIds by remember { mutableStateOf(setOf<String>()) }
    var activePopup by remember { mutableStateOf<HotPopup?>(null) }
    var dismissedBannerIds by remember { mutableStateOf(setOf<String>()) }
    var sessionBanners by remember { mutableStateOf<List<HotBanner>>(emptyList()) }
    var dismissedFloatingIds by remember { mutableStateOf(setOf<String>()) }
    var sessionFloating by remember { mutableStateOf<List<HotFloating>>(emptyList()) }

    LaunchedEffect(hot.version, me.id, me.role, activePopup, splashBlocking) {
        // 开屏广告展示期间不叠加弹窗，开屏结束后再按延迟弹出
        if (activePopup != null || splashBlocking) return@LaunchedEffect
        val candidate = hot.popups.firstOrNull { p ->
            p.id.isNotBlank() && p.id !in dismissedPopupIds && container.hotConfig.shouldShow(p.id, p.frequency)
        } ?: return@LaunchedEffect
        if (candidate.showDelayMs > 0) delay(candidate.showDelayMs.toLong())
        if (activePopup == null && candidate.id !in dismissedPopupIds) {
            activePopup = candidate
            container.hotConfig.markShown(candidate.id, candidate.frequency)
            container.hotConfig.reportEvent("popup", candidate.id, "show")
        }
    }
    LaunchedEffect(hot.version, me.id, me.role) {
        sessionBanners = hot.banners.filter { b ->
            b.id.isNotBlank() && b.id !in dismissedBannerIds && container.hotConfig.shouldShow(b.id, b.frequency)
        }.onEach { b ->
            container.hotConfig.markShown(b.id, b.frequency)
            container.hotConfig.reportEvent("banner", b.id, "show")
        }
        sessionFloating = hot.floating.filter { f ->
            f.id.isNotBlank() && f.id !in dismissedFloatingIds && container.hotConfig.shouldShow(f.id, f.frequency)
        }.onEach { f ->
            container.hotConfig.markShown(f.id, f.frequency)
            container.hotConfig.reportEvent("floating", f.id, "show")
        }
    }

    // 通知/DING 点击进入：消费一次深链并跳到对应页面
    LaunchedEffect(Unit) {
        WeDeepLinks.pending.collect { link ->
            if (link.isNullOrBlank()) return@collect
            WeDeepLinks.consume()
            navigateLink(link)
        }
    }

    // 系统分享进来（文件/图片/视频/文字）：无论当前在哪个页面，都跳到「分享到维科办公」目标选择页
    LaunchedEffect(Unit) {
        ShareInbox.pending.collect { payload ->
            if (payload == null) return@collect
            val top = navController.currentBackStackEntry?.destination
            if (top?.hasRoute(ShareTargetRoute::class) != true) {
                navController.weNavigate(ShareTargetRoute)
            }
        }
    }

    // 应用内顶部通知横幅：不再发系统通知，点一下直接定位到消息/通知位置
    var inAppBanner by remember { mutableStateOf<AppEvent?>(null) }
    LaunchedEffect(Unit) {
        container.workspace.appEvents.collect { event ->
            when (event) {
                is AppEvent.MessageArrived -> {
                    val muted = event.conversation?.muted == true
                    // 当前正停留在该会话聊天页时，消息已直接显示在页面中，不再弹出应用内横幅打扰
                    val viewingSameConversation =
                        container.workspace.openConversationId == event.message.conversationId
                    // 被 @（含 @所有人）即使会话免打扰也弹出应用内横幅；消息气泡内另有高亮与「有人@我」标记
                    if ((!muted || event.mentionMe) && !viewingSameConversation) inAppBanner = event
                }
                is AppEvent.Notice -> inAppBanner = event
                is AppEvent.Ding -> activeDing = event
                is AppEvent.IncomingCall -> {
                    val top = navController.currentBackStackEntry?.destination
                    if (top?.hasRoute(CallRoute::class) == true || top?.hasRoute(WebRoomRoute::class) == true) {
                        container.workspace.sendCallSignal("call:busy", event.fromId, event.callId, event.mode)
                    } else {
                        incomingCall = event
                    }
                }
                is AppEvent.CallSignal -> {
                    CallSignalRelay.post(event)
                    val ring = incomingCall
                    // 来电界面展示期间主叫取消/挂断：立即收起来电界面并停止铃声振动
                    if (ring != null && ring.callId == event.callId && event.type in setOf(
                            "call:ended", "call:rejected", "call:busy", "call:unavailable",
                        )
                    ) {
                        val isZh = strings === ZhStrings
                        incomingCall = null
                        if (event.type == "call:ended") CallTones.playHangup(appContext)
                        WeToast.info(
                            when (event.type) {
                                "call:ended" -> if (isZh) "对方已取消呼叫" else "The caller canceled the call"
                                "call:rejected" -> if (isZh) "对方已拒绝来电" else "The call was declined"
                                "call:busy" -> if (isZh) "对方正在通话中" else "The other side is busy"
                                else -> if (isZh) "对方当前不在线" else "The other side is offline"
                            },
                        )
                    }
                }
            }
        }
    }
    LaunchedEffect(inAppBanner) {
        if (inAppBanner != null) {
            delay(4_800)
            inAppBanner = null
        }
    }

    // 登录后立即检查是否有管理员发起的远程定位请求（离线期间积压的请求会在上线后第一时间上报）
    LaunchedEffect(bootstrap.me?.id) {
        if (bootstrap.me != null) {
            runCatching { container.remoteLocation.checkPending() }
        }
    }

    // AI 助手在聊天会话中调用客户端动作（清理缓存 / 打电话 / 打开页面 / 全球加速）
    fun performAssistantActions(actions: List<JsonObject>) {
        val isZh = strings === ZhStrings
        for (action in actions) {
            when (action.str("type")) {
                "clear_cache" -> {
                    runCatching {
                        org.wepo2021.office.designsystem.material.WeImageLoader.clear()
                        java.io.File(appContext.filesDir, "media-cache").listFiles()?.forEach { it.delete() }
                        java.io.File(appContext.cacheDir, "media").listFiles()?.forEach { it.delete() }
                        java.io.File(appContext.filesDir, "video-thumbs").listFiles()?.forEach { it.delete() }
                    }
                    WeToast.success(if (isZh) "缓存已清理" else "Cache cleared")
                }
                "start_call" -> {
                    val boot = container.workspace.bootstrap.value
                    val peerId = action.str("peerId")
                    val peerName = action.str("peerName")
                    val peer = boot.users.firstOrNull { it.id == peerId }
                        ?: boot.users.firstOrNull { p -> !peerName.isNullOrBlank() && (p.name == peerName || p.name.contains(peerName)) }
                    if (peer == null) {
                        WeToast.error(if (isZh) "找不到要呼叫的成员" else "Contact not found")
                    } else {
                        val conv = boot.conversations.firstOrNull {
                            !it.isGroup && !it.isAi && (it.peerId == peer.id || it.memberIds.contains(peer.id))
                        }
                        navController.weNavigate(
                            CallRoute(
                                callId = java.util.UUID.randomUUID().toString(),
                                peerId = peer.id,
                                peerName = peer.name,
                                peerTitle = peer.title.orEmpty(),
                                peerDept = peer.deptName.orEmpty(),
                                peerAvatar = peer.avatarUrl,
                                mode = if (action.str("mode") == "video") "video" else "audio",
                                role = "caller",
                                conversationId = conv?.id.orEmpty(),
                            ),
                        )
                    }
                }
                "enable_accel" -> navController.weNavigate(AccelRoute(autoStart = true))
                "open_page" -> {
                    when (action.str("page").orEmpty()) {
                        "attendance" -> navController.weNavigate(AttendanceRoute)
                        "approvals" -> navController.weNavigate(ApprovalsRoute)
                        "documents" -> navController.weNavigate(DocumentsRoute())
                        "announcements" -> navController.weNavigate(AnnouncementsRoute)
                        "notifications" -> navController.weNavigate(NotificationsRoute)
                        "meetings" -> navController.weNavigate(MeetingsRoute)
                        "calendar", "schedule" -> navController.weNavigate(ScheduleRoute)
                        "settings" -> navController.weNavigate(MeRoute)
                        "accel" -> navController.weNavigate(AccelRoute())
                        "chat", "messages" -> navController.weNavigate(MessagesRoute)
                        "contacts" -> navController.weNavigate(ContactsRoute)
                        "workbench" -> navController.weNavigate(WorkbenchRoute)
                        "drive" -> navController.weNavigate(DriveRoute)
                        "moments" -> navController.weNavigate(MomentsRoute)
                        "profile" -> container.workspace.bootstrap.value.me?.id?.takeIf { it.isNotBlank() }?.let {
                            navController.weNavigate(UserDetailRoute(it))
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        container.workspace.assistantActions.collect { actions -> performAssistantActions(actions) }
    }
    // 横幅展示期间若用户进入/切到对应的聊天会话，立刻收起横幅（当前页面已能看到该会话消息）
    LaunchedEffect(backStack, selectedConversation, inAppBanner) {
        val banner = inAppBanner
        if (banner is AppEvent.MessageArrived) {
            val entry = backStack
            val activeChatId = when {
                entry?.destination?.hasRoute(ChatRoute::class) == true ->
                    runCatching { entry.toRoute<ChatRoute>().conversationId }.getOrNull()
                else -> selectedConversation
            }
            if (activeChatId != null && activeChatId == banner.message.conversationId) {
                inAppBanner = null
            }
        }
    }

    // 红点提醒从最深层数据源逐层汇总到最表层（底部 Tab / 侧栏 / 工作台 / 消息快捷入口 / 通知铃铛）
    val pendingApprovalCount = remember(bootstrap.approvals) { bootstrap.approvals.count { it.canAct } }
    val openTodoCount = remember(bootstrap.todos) { bootstrap.todos.count { !it.done } }
    val unreadAnnouncementCount = remember(bootstrap.announcements) { bootstrap.announcements.count { !it.read } }
    val pendingFriendRequestCount = remember(bootstrap.friendRequests) {
        bootstrap.friendRequests.count { it.incoming && it.status == "pending" }
    }
    val unreadNotificationCount = remember(bootstrap.notifications) { bootstrap.notifications.count { !it.read } }
    // 远控：全球加速入口默认关闭，只有管理员后台为该成员开启后才加载底部「加速」标签与入口。
    val accelVisible = bootstrap.me?.accelEnabled == true
    val tabCodes = remember(accelVisible) {
        if (accelVisible) listOf(0, 1, 2, 3, 4) else listOf(0, 1, 2, 4)
    }
    val tabs = remember(
        strings,
        accelVisible,
        bootstrap.unreadTotal,
        pendingFriendRequestCount,
        pendingApprovalCount,
        openTodoCount,
        unreadAnnouncementCount,
    ) {
        buildList {
            add(WeTabItem(strings.tabMessages, WeIcons.Chat, bootstrap.unreadTotal))
            add(WeTabItem(strings.tabContacts, WeIcons.People, pendingFriendRequestCount))
            add(WeTabItem(strings.tabWorkbench, WeIcons.Grid, pendingApprovalCount + openTodoCount + unreadAnnouncementCount))
            if (accelVisible) add(WeTabItem(if (strings === ZhStrings) "加速" else "Accel", WeIcons.Globe))
            add(WeTabItem(strings.tabMe, WeIcons.Person))
        }
    }
    val selectedTabCode = when {
        current?.hasRoute(MessagesRoute::class) == true || current?.hasRoute(ChatRoute::class) == true -> 0
        current?.hasRoute(ContactsRoute::class) == true || current?.hasRoute(UserDetailRoute::class) == true -> 1
        current?.hasRoute(WorkbenchRoute::class) == true ||
            current?.hasRoute(AdminConsoleRoute::class) == true ||
            current?.hasRoute(HrCenterRoute::class) == true ||
            current?.hasRoute(AnnouncementsRoute::class) == true ||
            current?.hasRoute(AnnouncementDetailRoute::class) == true ||
            current?.hasRoute(ScheduleRoute::class) == true ||
            current?.hasRoute(AttendanceRoute::class) == true ||
            current?.hasRoute(ApprovalsRoute::class) == true ||
            current?.hasRoute(ApprovalDetailRoute::class) == true ||
            current?.hasRoute(DriveRoute::class) == true ||
            current?.hasRoute(MeetingsRoute::class) == true ||
            current?.hasRoute(MeetingDetailRoute::class) == true -> 2
        current?.hasRoute(AccelRoute::class) == true -> if (accelVisible) 3 else 0
        current?.hasRoute(MeRoute::class) == true ||
            current?.hasRoute(AboutRoute::class) == true ||
            current?.hasRoute(SearchRoute::class) == true ||
            current?.hasRoute(ProfileEditRoute::class) == true ||
            current?.hasRoute(SessionsRoute::class) == true ||
            current?.hasRoute(PasswordRoute::class) == true -> 4
        else -> 0
    }
    val selectedTab = tabCodes.indexOf(selectedTabCode).coerceAtLeast(0)

    // 入口被管理员关闭时，若当前停留在加速页则立即停止隧道并返回消息页。
    LaunchedEffect(accelVisible, current) {
        if (!accelVisible && current?.hasRoute(AccelRoute::class) == true) {
            runCatching { org.wepo2021.office.feature.accel.data.AccelVpn.stop() }
            navController.weNavigate(MessagesRoute) {
                popUpTo(navController.graph.startDestinationId) { saveState = true }
                launchSingleTop = true
            }
        }
    }

    fun goTab(index: Int) {
        val code = tabCodes.getOrNull(index) ?: 0
        val route: Any = when (code) {
            0 -> MessagesRoute
            1 -> ContactsRoute
            2 -> WorkbenchRoute
            3 -> AccelRoute()
            else -> MeRoute
        }
        navController.weNavigate(route) {
            popUpTo(navController.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // 一级页：内容整屏铺满，底部胶囊标签悬浮在内容之上
    val isTabRoot = current?.let { dest ->
        dest.hasRoute(MessagesRoute::class) ||
            dest.hasRoute(ContactsRoute::class) ||
            dest.hasRoute(WorkbenchRoute::class) ||
            dest.hasRoute(AccelRoute::class) ||
            dest.hasRoute(MeRoute::class)
    } ?: true
    // 最底页固定为「消息（聊天列表）」页：
    // - 在其它一级标签页按返回：先回到最底页（消息页），不退出；
    // - 在最底页按返回：2 秒内连按两次才退出 App，首次给出「再按一次退出应用」提示。
    val shellContext = LocalContext.current
    val shellZh = strings === ZhStrings
    var lastBackAt by remember { mutableStateOf(0L) }
    BackHandler(enabled = isTabRoot) {
        val activity = shellContext as? android.app.Activity
        val onMessagesRoot = current?.hasRoute(MessagesRoute::class) == true
        if (!onMessagesRoot) {
            lastBackAt = 0L
            goTab(0)
            return@BackHandler
        }
        val now = System.currentTimeMillis()
        if (lastBackAt != 0L && now - lastBackAt in 0..2000L) {
            lastBackAt = 0L
            activity?.finish()
        } else {
            lastBackAt = now
            WeToast.info(if (shellZh) "再按一次退出应用" else "Press back again to exit")
        }
    }

    val festivalDecor = hot.festival
    var suppressHotChrome by remember { mutableStateOf(false) }
    val fullScreenHotHost = current?.let { dest ->
        dest.hasRoute(MediaViewerRoute::class) ||
            dest.hasRoute(WebRoomRoute::class) ||
            dest.hasRoute(CallRoute::class) ||
            dest.hasRoute(HotWebRoute::class) ||
            dest.hasRoute(ShareTargetRoute::class)
    } == true
    val hideHotChrome = suppressHotChrome || fullScreenHotHost
    val inChat = current?.hasRoute(ChatRoute::class) == true
    // 同一区域只展示一条热更新内容，避免多个横幅/浮窗同时出现遮挡界面：
    // - 顶部全局横幅：聊天详情页不显示（聊天页有专属聊天横幅），同一时间只取优先级最高的一条；
    // - 聊天横幅：同一时间只取优先级最高的一条；
    // - 悬浮挂件：只在一级标签页显示、且同一时间只取一个。
    val topHotBanners = if (hideHotChrome || inChat) {
        emptyList()
    } else {
        sessionBanners
            .filter { it.id !in dismissedBannerIds && it.placement != "chat" }
            .sortedByDescending { it.priority }
            .take(1)
    }
    val chatHotBanners = if (hideHotChrome) {
        emptyList()
    } else {
        sessionBanners
            .filter { it.id !in dismissedBannerIds && it.placement == "chat" }
            .sortedByDescending { it.priority }
            .take(1)
    }
    val floatingHotItems = if (hideHotChrome || !isTabRoot || inChat) {
        emptyList()
    } else {
        sessionFloating.filter { it.id !in dismissedFloatingIds }.take(1)
    }
    androidx.compose.runtime.CompositionLocalProvider(
        org.wepo2021.office.designsystem.material.LocalPageStateStore provides pages,
        LocalHotOverlaySuppressor provides { suppress -> suppressHotChrome = suppress },
        LocalFestivalDecor provides FestivalDecor(
            backgroundUrl = festivalDecor?.backgroundImageUrl,
            backgroundOpacity = festivalDecor?.backgroundOpacity ?: 0.35f,
            headerDecoUrl = festivalDecor?.headerDecoUrl,
            headerDecoHtml = festivalDecor?.headerDecoHtml,
            badgeText = festivalDecor?.badgeText,
            badgeHtml = festivalDecor?.badgeHtml,
            accentColor = festivalDecor?.accentColor?.let {
                parseHotColor(it, androidx.compose.ui.graphics.Color(0xFFB3261E))
            },
        ),
        LocalChatBackdrop provides ChatBackdrop(
            url = hot.chatBackground?.url ?: festivalDecor?.chatBackgroundUrl,
            dim = hot.chatBackground?.dim ?: 0.12f,
            perConversation = hot.chatBackground?.conversations ?: emptyMap(),
            html = hot.chatBackground?.html,
            htmlUrl = hot.chatBackground?.htmlUrl,
            perConversationHtml = hot.chatBackground?.perConversationHtml ?: emptyMap(),
        ),
        LocalHotHtmlSlot provides { html: String?, htmlUrl: String?, modifier: Modifier, interactive: Boolean, center: Boolean, onLink: (String) -> Unit ->
            HotHtmlView(
                url = htmlUrl,
                html = html,
                baseUrl = container.http.oaBaseUrl,
                modifier = modifier,
                interceptLinks = true,
                backgroundColor = android.graphics.Color.TRANSPARENT,
                interactive = interactive,
                scrollable = false,
                centerContent = center,
                onLink = onLink,
            )
        },
        LocalChatBannerSlot provides {
            if (chatHotBanners.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
                    HotBannerStack(
                        banners = chatHotBanners,
                        baseUrl = container.http.oaBaseUrl,
                        onOpenLink = { link ->
                            navigateLink(link.orEmpty())
                            chatHotBanners.firstOrNull { it.link == link }?.let { b ->
                                container.hotConfig.reportEvent("banner", b.id, "click")
                            }
                        },
                        onDismiss = { b ->
                            dismissedBannerIds = dismissedBannerIds + b.id
                            container.hotConfig.reportEvent("banner", b.id, "close")
                        },
                    )
                }
            }
        },
    ) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val window = classifyWindow(maxWidth.value.toInt(), maxHeight.value.toInt())
        val windowClass = window.windowClass
        val heightCompact = window.heightCompact
        // 消息「列表 + 详情」双栏仅在宽度足够时启用（>=1080dp），避免窄平板上聊天区挤压；
        // 竖屏平板（如 776dp）与手机统一使用底部胶囊标签栏，内容整屏铺满，不再出现过道式浮动 Rail。
        val listDetail = maxWidth >= 1080.dp && maxHeight >= 480.dp
        val portrait = maxHeight > maxWidth
        val useBottomTabs = !listDetail &&
            (windowClass == WeWindowClass.Compact || windowClass == WeWindowClass.Medium ||
                (portrait && maxWidth < 1080.dp))
        // 横屏平板窄于 1200dp 时使用细长导航轨，把宽度留给会话列表与聊天；1200dp 以上才用完整 Sidebar。
        val useRail = !useBottomTabs && (maxWidth < 1200.dp || heightCompact)
        val sidebarWidth = when (windowClass) {
            WeWindowClass.ExtraLarge -> 244.dp
            WeWindowClass.Large -> 232.dp
            else -> 224.dp
        }
        val lightSidebar = !WeTheme.colors.isDark
        val banner: (@Composable () -> Unit)? = when {
            workspaceError != null -> {
                {
                    WeOfflineBar(
                        message = strings.errorText(workspaceError!!.kind.name),
                        onRetry = { scope.launch { container.workspace.refresh() } },
                    )
                }
            }
            connection == ConnectionState.Offline -> {
                {
                    WeOfflineBar(
                        message = if (strings === ZhStrings) "实时连接已断开，正在重连。" else "Realtime offline. Reconnecting.",
                        onRetry = { scope.launch { container.workspace.refresh() } },
                    )
                }
            }
            else -> null
        }

        // 顶部热更新横幅不再悬浮遮挡页头/内容：作为独立顶栏放在页面之上，整体内容下移
        Column(Modifier.fillMaxSize()) {
            if (topHotBanners.isNotEmpty()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(WeTheme.colors.canvas)
                        .statusBarsPadding()
                        .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                ) {
                    HotBannerStack(
                        banners = topHotBanners,
                        baseUrl = container.http.oaBaseUrl,
                        onOpenLink = { link ->
                            navigateLink(link.orEmpty())
                            topHotBanners.firstOrNull { it.link == link }?.let { b ->
                                container.hotConfig.reportEvent("banner", b.id, "click")
                            }
                        },
                        onDismiss = { b ->
                            dismissedBannerIds = dismissedBannerIds + b.id
                            container.hotConfig.reportEvent("banner", b.id, "close")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(
                        if (topHotBanners.isNotEmpty()) {
                            // 顶栏已占用状态栏区域：告诉页面子内容状态栏高度已被消费，避免页头重复留白
                            Modifier.consumeWindowInsets(WindowInsets.statusBars)
                        } else {
                            Modifier
                        },
                    ),
            ) {
        CompositionLocalProvider(LocalWeWindowInfo provides window) {
        if (useBottomTabs) {
            NavHostContent(
                container = container,
                bootstrap = bootstrap,
                me = me,
                settings = settings,
                navController = navController,
                pages = pages,
                filter = filter,
                query = query,
                selectedConversation = selectedConversation,
                listDetail = false,
                wideLayout = false,
                onFilter = { filter = it },
                onQuery = { query = it },
                onSelectConversation = { selectedConversation = it },
                onOpenUser = openUser,
                onSignOut = onSignOut,
                hotEntries = hot.entries,
                onOpenHotLink = { link -> navigateLink(link.orEmpty()) },
                updateChecking = updateChecking,
                onCheckUpdate = onCheckUpdate,
            )
            // Tab 栏随一级页显隐：进入二级页时下滑淡出，返回时上滑淡入（类似 iOS 隐藏底部栏的过渡）
            val shellReduceMotion = WeTheme.motion.reduceMotion
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBarBottomPadding()),
            ) {
                WeAnimatedTabBarSlot(visible = isTabRoot, reduceMotion = shellReduceMotion) {
                    WeTabBar(items = tabs, selectedIndex = selectedTab, onSelect = ::goTab)
                }
            }
        } else {
            Row(Modifier.fillMaxSize()) {
                // 侧栏 / Rail 统一避让状态栏与底部手势条：不再压住时间、信号图标和手势横条
                if (useRail) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp),
                    ) {
                        WeGlassRail(
                            items = tabs,
                            selectedIndex = selectedTab,
                            onSelect = ::goTab,
                            showLabels = !heightCompact,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                } else {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(start = 10.dp, top = 8.dp, bottom = 8.dp),
                    ) {
                        WeGlassSidebar(
                            items = tabs,
                            selectedIndex = selectedTab,
                            onSelect = ::goTab,
                            width = sidebarWidth,
                            footer = {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 14.dp),
                                ) {
                                    WeText(
                                        text = me.name,
                                        style = WeTheme.type.caption1.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                                        color = if (lightSidebar) WeTheme.colors.headerInk else WeTheme.colors.ink,
                                    )
                                    WeText(
                                        text = me.title ?: "",
                                        style = WeTheme.type.caption2,
                                        color = if (lightSidebar) WeTheme.colors.headerInk.copy(alpha = 0.62f) else WeTheme.colors.ink3,
                                    )
                                }
                            },
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                // 大屏内容区：XL 及以上居中限宽，两侧保留画布墨绿底，避免整页被无限拉宽
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .background(WeTheme.colors.canvas),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    val contentModifier = if (windowClass == WeWindowClass.ExtraLarge) {
                        Modifier.fillMaxHeight().widthIn(max = 1400.dp).fillMaxWidth()
                    } else {
                        Modifier.fillMaxSize()
                    }
                    Box(contentModifier) {
                        NavHostContent(
                            container = container,
                            bootstrap = bootstrap,
                            me = me,
                            settings = settings,
                            navController = navController,
                            pages = pages,
                            filter = filter,
                            query = query,
                            selectedConversation = selectedConversation,
                            listDetail = listDetail,
                            wideLayout = true,
                            onFilter = { filter = it },
                            onQuery = { query = it },
                            onSelectConversation = { selectedConversation = it },
                            onOpenUser = openUser,
                            onSignOut = onSignOut,
                            hotEntries = hot.entries,
                            onOpenHotLink = { link -> navigateLink(link.orEmpty()) },
                            updateChecking = updateChecking,
                            onCheckUpdate = onCheckUpdate,
                        )
                    }
                }
            }
        }
        }
            }
        }

        banner?.let { content ->
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 84.dp, start = 10.dp, end = 10.dp),
            ) {
                content()
            }
        }

        inAppBanner?.let { event ->
            InAppBanner(
                event = event,
                users = bootstrap.users,
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 10.dp, vertical = 6.dp),
                onDismiss = { inAppBanner = null },
                onClick = {
                    inAppBanner = null
                    when (event) {
                        is AppEvent.MessageArrived -> {
                            val cid = event.message.conversationId
                            val mid = event.message.id.takeIf { it.isNotBlank() }
                            if (cid.isNotBlank()) {
                                navController.weNavigate(ChatRoute(cid, mid))
                            } else {
                                navController.weNavigate(MessagesRoute)
                            }
                        }
                        is AppEvent.Notice -> {
                            val link = event.link?.trim().orEmpty()
                            if (link.isEmpty() || !navigateLink(link)) {
                                navController.weNavigate(NotificationsRoute)
                            }
                        }
                        is AppEvent.Ding -> Unit
                        is AppEvent.IncomingCall -> Unit
                        is AppEvent.CallSignal -> Unit
                    }
                },
            )
        }

        // 全局悬浮挂件（可拖动，仅一级页显示且同一时间最多一个）
        HotFloatingLayer(
            items = floatingHotItems,
            baseUrl = container.http.oaBaseUrl,
            onOpenLink = { link ->
                navigateLink(link.orEmpty())
            },
            onDismiss = { f ->
                dismissedFloatingIds = dismissedFloatingIds + f.id
                container.hotConfig.reportEvent("floating", f.id, "close")
            },
        )

        // 全局热更新弹窗（图片 / HTML，支持强制不可关闭与倒计时关闭）
        activePopup?.let { popup ->
            if (incomingCall == null) {
                HotPopupOverlay(
                    item = popup,
                    baseUrl = container.http.oaBaseUrl,
                    onDismiss = {
                        dismissedPopupIds = dismissedPopupIds + popup.id
                        container.hotConfig.reportEvent("popup", popup.id, "close")
                        activePopup = null
                    },
                    onOpenLink = { link ->
                        container.hotConfig.reportEvent("popup", popup.id, "click")
                        navigateLink(link)
                    },
                )
            }
        }

        // 前台 DING 强提醒：全屏卡片 + 服务端 TTS 语音播报（闹钟音量已调至最大）
        activeDing?.let { ding ->
            DingAlertOverlay(
                event = ding,
                onDismiss = {
                    activeDing = null
                    org.wepo2021.office.core.notify.DingAlertPlayer.stop()
                },
                onOpen = {
                    activeDing = null
                    org.wepo2021.office.core.notify.DingAlertPlayer.stop()
                    ding.conversationId?.takeIf { it.isNotBlank() }?.let { navigateLink("/chat/$it") }
                },
            )
        }

        // 全屏来电界面：覆盖在应用最上层，带铃声/振动与 35 秒无人接听自动拒接
        incomingCall?.let { call ->
            val peer = bootstrap.users.firstOrNull { it.id == call.fromId }
            IncomingCallHost(
                peerName = peer?.name ?: call.fromName,
                peerTitle = peer?.title.orEmpty(),
                peerDept = peer?.deptName.orEmpty(),
                peerAvatar = peer?.avatarUrl,
                mode = call.mode,
                onAccept = {
                    val perms = if (call.mode == "video") {
                        arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                    } else {
                        arrayOf(Manifest.permission.RECORD_AUDIO)
                    }
                    val missing = perms.filter {
                        androidx.core.content.ContextCompat.checkSelfPermission(appContext, it) !=
                            android.content.pm.PackageManager.PERMISSION_GRANTED
                    }
                    if (missing.isEmpty()) {
                        incomingCall = null
                        org.wepo2021.office.core.notify.IncomingCallBus.clear()
                        launchCall(call)
                    } else {
                        pendingAcceptCall = call
                        callPermLauncher.launch(missing.toTypedArray())
                    }
                },
                onDecline = {
                    container.workspace.sendCallSignal("call:reject", call.fromId, call.callId, call.mode)
                    org.wepo2021.office.core.notify.IncomingCallBus.clear(call.callId)
                    incomingCall = null
                },
                onTimeout = {
                    container.workspace.sendCallSignal("call:reject", call.fromId, call.callId, call.mode)
                    org.wepo2021.office.core.notify.IncomingCallBus.clear(call.callId)
                    if (incomingCall?.callId == call.callId) incomingCall = null
                },
            )
        }
    }
    }
}

/** 前台 DING 强提醒全屏卡片：酒红鎏金紧急卡片，展示发送人（部门/职务/姓名）与内容，语音由 DingAlertPlayer 播报两遍。 */
@Composable
private fun DingAlertOverlay(
    event: AppEvent.Ding,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val gold = Color(0xFFE8C27A)
    val goldInk = Color(0xFF3A1A12)
    val ivText = Color(0xFFFAF3E6)
    val muted = Color(0xFFD9BE8A)
    val pulse by rememberInfiniteTransition(label = "dingAlertPulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900), repeatMode = RepeatMode.Reverse),
        label = "dingAlertGlow",
    )
    val metaParts = listOf(
        "维科生态协会",
        event.deptName.takeIf { it.isNotBlank() },
        event.senderTitle.takeIf { it.isNotBlank() },
        event.senderName.takeIf { it.isNotBlank() },
    ).filterNotNull().joinToString(" · ")
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xF2240A10), Color(0xFA160609), Color(0xFF120507))),
            )
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
            ) { },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFC2363F))
                    .padding(horizontal = 14.dp, vertical = 5.dp),
            ) {
                WeText(
                    text = if (zh) "紧急 · DING 强提醒" else "URGENT · DING",
                    style = WeTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp),
                    color = Color.White,
                )
            }
            Spacer(Modifier.height(20.dp))
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(108.dp)
                        .graphicsLayer {
                            scaleX = 1f + 0.08f * pulse
                            scaleY = 1f + 0.08f * pulse
                            alpha = 0.28f * (1f - pulse * 0.6f)
                        }
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(gold),
                )
                Box(
                    Modifier
                        .size(88.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xFFFFE3AC), gold)))
                        .border(2.dp, Color(0xFFFFE9BE).copy(alpha = 0.8f), androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    WeIcon(WeIcons.Ding, contentDescription = null, size = 40.dp, tint = goldInk)
                }
            }
            Spacer(Modifier.height(22.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r22))
                    .background(Brush.linearGradient(listOf(Color(0xFF3D141B), Color(0xFF200B10))))
                    .border(
                        width = (1.4f + 0.8f * pulse).dp,
                        color = gold.copy(alpha = 0.72f + 0.28f * pulse),
                        shape = RoundedCornerShape(WeRadius.r22),
                    )
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        WeText(
                            text = event.senderName.ifBlank { if (zh) "维科办公" else "WEPO" },
                            style = WeTheme.type.headline,
                            color = ivText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (metaParts.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            WeText(
                                text = metaParts,
                                style = WeTheme.type.caption2,
                                color = muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFFC2363F))
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        WeText(
                            text = if (zh) "紧急" else "URGENT",
                            style = WeTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(gold.copy(alpha = 0.28f)))
                Spacer(Modifier.height(10.dp))
                WeText(
                    text = event.body.ifBlank { "【DING】" + (if (zh) "请尽快查看会话" else "Please check the chat") },
                    style = WeTheme.type.body.copy(fontWeight = FontWeight.Medium, lineHeight = 24.sp),
                    color = ivText,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WeIcon(WeIcons.Shield, contentDescription = null, size = 12.dp, tint = muted)
                    Spacer(Modifier.width(5.dp))
                    WeText(
                        text = if (zh) "正在语音播报两遍 · 闹钟音量已调至最大" else "Reading aloud twice · Alarm volume set to max",
                        style = WeTheme.type.caption2,
                        color = muted,
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(WeRadius.r12))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, gold.copy(alpha = 0.55f), RoundedCornerShape(WeRadius.r12))
                        .pressable(onClick = onDismiss, scaleDown = 0.97f),
                    contentAlignment = Alignment.Center,
                ) {
                    WeText(text = if (zh) "知道了" else "Got it", style = WeTheme.type.body, color = gold)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(WeRadius.r12))
                        .background(gold)
                        .pressable(onClick = onOpen, scaleDown = 0.97f),
                    contentAlignment = Alignment.Center,
                ) {
                    WeText(text = if (zh) "立即查看" else "Open chat", style = WeTheme.type.body.copy(fontWeight = FontWeight.SemiBold), color = goldInk)
                }
            }
        }
    }
}

/** 应用内顶部通知横幅：头像 + 标题 + 内容，点击跳转并定位。 */
@Composable
private fun InAppBanner(
    event: AppEvent,
    users: List<WeUser>,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val title: String
    val body: String
    val avatar: String?
    val senderId: String?
    when (event) {
        is AppEvent.MessageArrived -> {
            val convName = event.conversation?.name ?: event.message.senderName.ifBlank { "新消息" }
            title = if (event.mentionMe) "有人@我 · $convName" else convName
            body = event.message.safePreview
            senderId = event.message.senderId
            avatar = users.firstOrNull { it.id == event.message.senderId }?.avatarUrl
        }
        is AppEvent.Notice -> {
            title = event.title
            body = event.body
            senderId = null
            avatar = null
        }
        is AppEvent.Ding -> {
            title = event.title
            body = event.body
            senderId = null
            avatar = null
        }
        is AppEvent.IncomingCall -> {
            title = if (event.mode == "video") "视频来电" else "语音来电"
            body = "${event.fromName} 邀请你进行通话"
            senderId = event.fromId
            avatar = users.firstOrNull { it.id == event.fromId }?.avatarUrl
        }
        is AppEvent.CallSignal -> {
            title = ""
            body = ""
            senderId = null
            avatar = null
        }
    }
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r12))
            .background(colors.surface)
            .border(1.dp, colors.sand.copy(alpha = 0.7f), RoundedCornerShape(WeRadius.r12))
            .pressable(onClick = onClick, scaleDown = 0.98f)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        // 品牌行：官方 Logo + 维科办公 · WEPO，明确标识消息来自哪个 App
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.wepo_logo),
                contentDescription = "维科办公",
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(5.dp))
            WeText(
                text = "维科办公",
                style = WeTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp),
                color = colors.accent,
            )
            WeText(
                text = " · WEPO",
                style = WeTheme.type.caption2.copy(letterSpacing = 1.2.sp),
                color = colors.ink3,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeAvatar(name = title, size = 34.dp, url = avatar, online = senderId != null && users.firstOrNull { it.id == senderId }?.online == true)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                WeText(text = title, style = WeTheme.type.callout, color = colors.ink, maxLines = 1)
                WeText(text = body, style = WeTheme.type.caption1, color = colors.ink2, maxLines = 2)
            }
            WeText(
                text = if (LocalStrings.current === ZhStrings) "查看" else "View",
                style = WeTheme.type.caption2,
                color = colors.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(WeRadius.r8))
                    .pressable(onClick = onClick, scaleDown = 0.94f)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

/** 拼出 WebView 通话/会议地址：自动带一次性 token，网页端读取后立即从地址栏抹掉。 */
private fun webRoomUrl(container: AppContainer, path: String): String {
    val base = container.http.oaBaseUrl.trimEnd('/')
    val token = java.net.URLEncoder.encode(container.session.token.value.orEmpty(), "UTF-8")
    val sep = if (path.contains("?")) "&" else "?"
    return "$base$path${sep}token=$token"
}

private fun meetingRoomUrl(container: AppContainer, meetingId: String): String =
    webRoomUrl(container, "/meetings/$meetingId")

@Composable
private fun NavHostContent(
    container: AppContainer,
    bootstrap: WeBootstrap,
    me: WeUser,
    settings: WeSettings,
    navController: androidx.navigation.NavHostController,
    pages: PageStateStore,
    filter: Int,
    query: String,
    selectedConversation: String?,
    listDetail: Boolean,
    wideLayout: Boolean = false,
    onFilter: (Int) -> Unit,
    onQuery: (String) -> Unit,
    onSelectConversation: (String?) -> Unit,
    onOpenUser: (String) -> Unit,
    onSignOut: () -> Unit,
    hotEntries: List<HotEntry>,
    onOpenHotLink: (String?) -> Unit,
    updateChecking: Boolean = false,
    onCheckUpdate: () -> Unit = {},
) {
    val strings = LocalStrings.current
    val zh = strings === ZhStrings
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val rootHaptics = rememberWeHaptics()
    val workspaceLoading by container.workspace.loading.collectAsStateWithLifecycle()
    val workspaceError by container.workspace.error.collectAsStateWithLifecycle()
    // 工作区首次加载（bootstrap 尚未返回）时列表显示骨架占位，而不是一闪而过的空态
    val listLoading = bootstrap.me == null && workspaceError == null && (workspaceLoading || bootstrap.conversations.isEmpty())
    val windowInfo = LocalWeWindowInfo.current
    // 工作台应用网格列数随窗口宽度自适应：手机 4 列 → 平板 5~7 列 → 大屏 8 列
    val columns = when {
        windowInfo.widthDp >= 1500 -> 8
        windowInfo.widthDp >= 1200 -> 7
        windowInfo.widthDp >= 900 -> 6
        windowInfo.widthDp >= 840 -> 6
        windowInfo.widthDp >= 720 -> 5
        else -> 4
    }
    val usersById = remember(bootstrap.users) { bootstrap.users.associateBy { it.id } }
    // 预计算在线成员集合/部门集合，会话列表每行判断在线状态不再反复全量遍历用户表
    val onlineIds = remember(bootstrap.users) {
        bootstrap.users.filter { it.online && it.role != "bot" }.mapTo(HashSet()) { it.id }
    }
    val onlineDeptIds = remember(bootstrap.users) {
        bootstrap.users.filter { it.online && !it.deptId.isNullOrBlank() }.mapTo(HashSet()) { it.deptId.orEmpty() }
    }
    val anyOnline = onlineIds.isNotEmpty()
    val onlineCount = remember(bootstrap.users) { bootstrap.users.count { it.online } }
    val onlineOf: (WeConversation) -> Boolean = remember(usersById, onlineIds, onlineDeptIds, anyOnline) {
        { conv ->
            if (conv.isGroup) {
                when {
                    conv.allHands -> anyOnline
                    !conv.departmentId.isNullOrBlank() -> onlineDeptIds.contains(conv.departmentId)
                    else -> conv.memberIds.any { it in onlineIds } || conv.ownerId?.let { it in onlineIds } == true
                }
            } else {
                usersById[conv.peerId]?.online == true
            }
        }
    }
    val verifiedOf: (WeConversation) -> Boolean = remember(usersById) {
        { conv -> usersById[conv.peerId]?.verified == true }
    }
    // 消息列表长按菜单动作：置顶 / 免打扰 / 删除并退出（与聊天页「更多」面板共用同一仓库能力）
    fun togglePinConversation(conv: WeConversation) {
        scope.launch {
            when (val result = container.workspace.togglePin(conv.id)) {
                is ApiResult.Ok -> WeToast.success(if (result.value) "已置顶会话" else "已取消置顶")
                is ApiResult.Err -> WeToast.error(result.error.serverMessage.orEmpty().ifBlank { "操作失败，请稍后重试" })
            }
        }
    }
    fun toggleMuteConversation(conv: WeConversation) {
        scope.launch {
            when (val result = container.workspace.toggleMute(conv.id)) {
                is ApiResult.Ok -> WeToast.success(if (result.value) "已开启消息免打扰" else "已关闭消息免打扰")
                is ApiResult.Err -> WeToast.error(result.error.serverMessage.orEmpty().ifBlank { "操作失败，请稍后重试" })
            }
        }
    }
    fun leaveConversationFromList(conv: WeConversation) {
        scope.launch {
            when (val result = container.workspace.leaveGroup(conv.id)) {
                is ApiResult.Ok -> {
                    WeToast.success(if (conv.isGroup) "已删除并退出群聊" else "已删除并退出会话")
                    if (selectedConversation == conv.id) onSelectConversation(null)
                }
                is ApiResult.Err -> WeToast.error(result.error.serverMessage.orEmpty().ifBlank { "操作失败，请稍后重试" })
            }
        }
    }
    val approvalBadge = remember(bootstrap.approvals) { bootstrap.approvals.count { it.canAct } }
    val todoBadge = remember(bootstrap.todos) { bootstrap.todos.count { !it.done } }
    val announcementBadge = remember(bootstrap.announcements) { bootstrap.announcements.count { !it.read } }
    val notificationBadge = remember(bootstrap.notifications) { bootstrap.notifications.count { !it.read } }
    val blockedIds by container.workspace.blockedIds.collectAsStateWithLifecycle()
    var friendBusyId by remember { mutableStateOf<String?>(null) }
    // 好友申请被拉黑的成员：不展示；通过后自动静默发一句问候
    val visibleRequests = remember(bootstrap.friendRequests, blockedIds) {
        bootstrap.friendRequests.filterNot { it.incoming && blockedIds.contains(it.fromUserId) }
    }
    // 音视频通话：原生通话界面（底层 WebView 跑 Web 端 WebRTC，/call/:callId）
    fun startCall(conversationId: String, mode: String) {
        // 直接读取最新工作区数据，避免这个回调闭包捕获整棵 bootstrap 导致每次同步都重建闭包/触发重组
        val latest = container.workspace.bootstrap.value
        val conv = latest.conversations.firstOrNull { it.id == conversationId } ?: return
        val peer = conv.peerId ?: return
        val peerUser = latest.users.firstOrNull { it.id == peer }
        val callId = java.util.UUID.randomUUID().toString()
        // 对方不在线：不进入等待页，直接发送未接来电卡片，提醒对方回电或用其他工具回复
        if (peerUser != null && !peerUser.online) {
            scope.launch {
                val callerName = latest.me?.name.orEmpty()
                when (container.workspace.sendMissedCallCard(conversationId, callId, mode, "offline", callerName)) {
                    is ApiResult.Ok -> WeToast.success(
                        if (zh) "对方当前离线，已发送未接来电卡片提醒对方回电" else "They're offline. A missed-call card was sent.",
                    )
                    is ApiResult.Err -> WeToast.error(
                        if (zh) "对方当前离线，未接来电卡片发送失败，请稍后重试" else "They're offline and the missed-call card failed to send.",
                    )
                }
            }
            return
        }
        navController.weNavigate(
            CallRoute(
                callId = callId,
                peerId = peer,
                peerName = peerUser?.name ?: conv.name,
                peerTitle = peerUser?.title.orEmpty(),
                peerDept = peerUser?.deptName.orEmpty(),
                peerAvatar = peerUser?.avatarUrl,
                mode = mode,
                role = "caller",
                conversationId = conversationId,
            ),
        )
    }
    // 发起通话前统一做运行时权限预检（横屏双栏与竖屏单栏入口共用）：缺权限先申请，授权后再进入通话页
    var pendingOutgoingCall by remember { mutableStateOf<Pair<String, String>?>(null) }
    val outgoingCallPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val pending = pendingOutgoingCall
        pendingOutgoingCall = null
        if (pending != null) {
            val micGranted = result[Manifest.permission.RECORD_AUDIO]
                ?: (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED)
            val cameraGranted = result[Manifest.permission.CAMERA]
                ?: (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED)
            if (micGranted) {
                if (pending.second == "video" && !cameraGranted) {
                    WeToast.info(if (zh) "摄像头未授权，已切换为语音通话" else "Camera not granted — starting a voice call")
                    startCall(pending.first, "audio")
                } else {
                    startCall(pending.first, pending.second)
                }
            } else {
                WeToast.error(if (zh) "需要麦克风权限才能通话" else "Microphone permission is required for calls")
            }
        }
    }
    fun requestCall(conversationId: String, mode: String) {
        val perms = if (mode == "video") {
            arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        } else {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        }
        val missing = perms.filter {
            androidx.core.content.ContextCompat.checkSelfPermission(context, it) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            startCall(conversationId, mode)
        } else {
            pendingOutgoingCall = conversationId to mode
            runCatching { outgoingCallPermLauncher.launch(missing.toTypedArray()) }
        }
    }
    // 视频会议：先确保拿到运行时麦克风/摄像头权限，再用 WebView 打开 Web 端会议室（修复「授权失败」）
    var pendingMeetingId by remember { mutableStateOf<String?>(null) }
    val meetingPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val id = pendingMeetingId
        pendingMeetingId = null
        if (id != null) {
            if (result.values.all { it }) {
                navController.weNavigate(WebRoomRoute(meetingRoomUrl(container, id), immersive = true))
            } else {
                WeToast.error(
                    if (zh) "需要麦克风和摄像头权限才能进入会议，请在系统设置中允许" else "Microphone and camera permission is required to join meetings",
                )
            }
        }
    }
    fun openMeetingRoom(meetingId: String) {
        val perms = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        val missing = perms.filter {
            androidx.core.content.ContextCompat.checkSelfPermission(context, it) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            navController.weNavigate(WebRoomRoute(meetingRoomUrl(container, meetingId), immersive = true))
        } else {
            pendingMeetingId = meetingId
            meetingPermission.launch(missing.toTypedArray())
        }
    }

    // 考勤
    var attendanceLocation by remember { mutableStateOf<Location?>(null) }
    var attendanceField by rememberSaveable { mutableStateOf(false) }
    var attendanceBusy by remember { mutableStateOf(false) }
    var attendanceError by remember { mutableStateOf<String?>(null) }
    var attendanceAsked by remember { mutableStateOf(false) }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            scope.launch {
                attendanceLocation = WeLocation.current(context)
                if (attendanceLocation == null) attendanceError = "没有取到定位，请到空旷处或打开系统定位后再试。"
            }
        } else {
            attendanceError = "没有定位权限，非外勤打卡无法提交；可改用外勤打卡。"
        }
    }
    LaunchedEffect(Unit) {
        if (WeLocation.hasPermission(context)) {
            attendanceLocation = WeLocation.current(context)
        }
    }

    // 审批
    var approvalsTab by rememberSaveable { mutableStateOf(0) }
    var approvalBusy by remember { mutableStateOf(false) }
    var approvalNotice by remember { mutableStateOf<String?>(null) }
    var showCreateApproval by remember { mutableStateOf(false) }
    var approvalCreateError by remember { mutableStateOf<String?>(null) }

    // 云盘：文件夹栈按 id 存 rememberSaveable，返回/重组后仍停留在进入前的文件夹
    var driveStackIds by rememberSaveable { mutableStateOf(listOf<String>()) }
    val driveStack: List<WeDriveItem> = remember(driveStackIds, bootstrap.drive) {
        driveStackIds.mapNotNull { id -> bootstrap.drive.firstOrNull { it.id == id } }
    }
    var driveBusy by remember { mutableStateOf(false) }
    var driveError by remember { mutableStateOf<String?>(null) }
    var driveShareTarget by remember { mutableStateOf<WeDriveItem?>(null) }
    var driveLocalLink by remember { mutableStateOf<String?>(null) }
    var driveLinkName by remember { mutableStateOf("") }
    suspend fun downloadDriveToCache(
        item: WeDriveItem,
        onProgress: ((Float) -> Unit)? = null,
    ): java.io.File? {
        val safe = item.name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "wepo-file" }
        val dir = java.io.File(context.cacheDir, "media").apply { mkdirs() }
        val file = java.io.File(dir, "drive-${item.id}-$safe")
        if (file.exists() && file.length() > 0L) return file
        val ok = container.workspace.downloadMedia("/api/drive/${item.id}/download", file, onProgress)
        return if (ok && file.exists() && file.length() > 0L) file else null
    }
    /**
     * 统一的可取消传输任务：进度卡片带「取消」按钮，点击立即移除卡片并取消协程（底层下载会中止并清理临时文件），
     * 无论成功、失败还是取消都会在 finally 中收起进度卡片，避免「正在下载」一直卡住。
     */
    fun startTransfer(
        title: String,
        detail: String?,
        cancelLabel: String?,
        onCancelled: (() -> Unit)? = null,
        block: suspend (ProgressHandle) -> Unit,
    ) {
        var job: Job? = null
        val handle = ProgressHub.start(
            title = title,
            detail = detail,
            fraction = 0f,
            cancelLabel = cancelLabel,
            onCancel = if (cancelLabel != null) {
                { job?.cancel() }
            } else {
                null
            },
        )
        job = scope.launch {
            try {
                block(handle)
            } catch (e: CancellationException) {
                onCancelled?.invoke()
                throw e
            } finally {
                handle.dismiss()
            }
        }
    }
    fun driveKindOf(item: WeDriveItem): String = fileKindOf(item.mime, item.name)
    fun toast(text: String) {
        WeToast.info(text)
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            driveBusy = true
            driveError = null
            val handle = ProgressHub.start(if (zh) "正在上传到云盘" else "Uploading to Drive", null, 0f)
            try {
                // 流式分片直传 COS：不再把整个文件读进内存，也不限制单文件大小（只受账号容量与对象存储上限约束）
                when (val result = container.workbench.uploadFileFromUri(
                    context = context,
                    uri = uri,
                    parentId = driveStack.lastOrNull()?.id,
                    source = "drive",
                    onProgress = { p -> if (p >= 0f) handle.update(p, null) },
                )) {
                    is ApiResult.Ok -> {
                        handle.update(1f, null)
                        WeToast.success(if (zh) "已上传到云盘" else "Uploaded to Drive")
                    }
                    is ApiResult.Err -> {
                        driveError = result.error.serverMessage.orEmpty()
                            .ifBlank { strings.errorText(result.error.kind.name) }
                        WeToast.error(
                            if (zh) "上传失败：${result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) }}"
                            else "Upload failed",
                        )
                    }
                }
            } finally {
                handle.dismiss()
                driveBusy = false
            }
        }
    }

    // 会议
    var meetingNotice by remember { mutableStateOf<String?>(null) }
    var meetingChat by remember { mutableStateOf<List<String>>(emptyList()) }
    var meetingBusy by remember { mutableStateOf(false) }

    // 朋友圈 / 公文
    var momentBusy by remember { mutableStateOf(false) }
    var momentNotice by remember { mutableStateOf<String?>(null) }
    var documentBusy by remember { mutableStateOf(false) }
    var documentNotice by remember { mutableStateOf<String?>(null) }

    // 我的
    var profileBusy by remember { mutableStateOf(false) }
    var profileError by remember { mutableStateOf<String?>(null) }
    var avatarBusy by remember { mutableStateOf(false) }
    var phoneState by remember { mutableStateOf(PhoneChangeState()) }
    var coverBusy by remember { mutableStateOf(false) }
    var pendingCover by remember { mutableStateOf<Uri?>(null) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pendingCover = uri
    }
    var sessions by remember { mutableStateOf<List<WeSession>>(emptyList()) }
    var sessionsLoading by remember { mutableStateOf(false) }
    var revokingOthers by remember { mutableStateOf(false) }
    var sessionsError by remember { mutableStateOf<String?>(null) }
    var passwordBusy by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var passwordDone by remember { mutableStateOf(false) }

    // 搜索
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<org.wepo2021.office.core.model.WeSearchResults?>(null) }
    var searchLoading by remember { mutableStateOf(false) }

    // 消息页全局搜索：点击小搜索按钮展开后，输入即防抖调用 /api/search
    var msgSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var msgSearchResults by remember { mutableStateOf<org.wepo2021.office.core.model.WeSearchResults?>(null) }
    var msgSearchLoading by remember { mutableStateOf(false) }
    val msgSearchKeyword = query.trim()
    LaunchedEffect(msgSearchExpanded, msgSearchKeyword) {
        if (!msgSearchExpanded || msgSearchKeyword.isBlank()) {
            msgSearchResults = null
            msgSearchLoading = false
            return@LaunchedEffect
        }
        msgSearchLoading = true
        msgSearchResults = null
        delay(280)
        when (val result = container.profile.search(msgSearchKeyword, me.id)) {
            is ApiResult.Ok -> msgSearchResults = result.value
            is ApiResult.Err -> {
                msgSearchResults = org.wepo2021.office.core.model.WeSearchResults()
                WeToast.error(
                    result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) },
                )
            }
        }
        msgSearchLoading = false
    }
    // 搜索命中的云盘文件：文件夹进云盘，文件直接进预览页（图片/视频/文件）
    fun openSearchFile(file: WeDriveItem) {
        if (file.isFolder) {
            navController.weNavigate(DriveRoute)
        } else {
            navController.weNavigate(
                MediaViewerRoute(
                    url = "/api/drive/${file.id}/download",
                    kind = driveKindOf(file),
                    name = file.name,
                ),
            )
        }
    }

    // 安全与保活
    var batteryIgnored by remember { mutableStateOf(isIgnoringBattery(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) batteryIgnored = isIgnoringBattery(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 转场：Tab 切换为淡入淡出 + 轻微缩放；二级页手机整屏滑动、平板/大屏短距离滑动 + 淡入淡出
    val navReduceMotion = WeTheme.motion.reduceMotion
    NavHost(
        navController = navController,
        startDestination = MessagesRoute,
        enterTransition = { weEnterTransition(navReduceMotion, wideLayout) },
        exitTransition = { weExitTransition(navReduceMotion, wideLayout) },
        popEnterTransition = { wePopEnterTransition(navReduceMotion, wideLayout) },
        popExitTransition = { wePopExitTransition(navReduceMotion, wideLayout) },
    ) {

        composable<MessagesRoute> {
            // 消息页搜索栏展开时：返回键先退出搜索、回到聊天列表，而不是退出页面/退出 App
            BackHandler(enabled = msgSearchExpanded) {
                msgSearchExpanded = false
            }
            if (listDetail) {
                // 横屏双栏：左侧会话列表（纸面画框 + 紧凑页头）+ 可拖动分隔条 + 右侧聊天面板；
                // 列表宽度支持左右拖动调节（320~520dp），记住上次宽度。
                val density = LocalDensity.current
                val defaultPaneWidth = when (windowInfo.windowClass) {
                    WeWindowClass.ExtraLarge -> 404f
                    WeWindowClass.Large -> 384f
                    else -> 372f
                }
                var listPaneWidthDp by rememberSaveable { mutableStateOf(0f) }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val minPaneWidth = 320f
                    val maxPaneWidth = (maxWidth.value - 420f).coerceIn(minPaneWidth, 520f)
                    val paneWidth = (if (listPaneWidthDp > 0f) listPaneWidthDp else defaultPaneWidth)
                        .coerceIn(minPaneWidth, maxPaneWidth)
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.width(paneWidth.dp).fillMaxHeight()) {
                            WeScreen(
                                header = {
                                    WeHeader(
                                        title = strings.tabMessages,
                                        compactHeight = true,
                                        meta = if (bootstrap.unreadTotal > 0) {
                                            "${bootstrap.unreadTotal} ${if (zh) "条未读" else "unread"} · $onlineCount ${if (zh) "人在线" else "online"}"
                                        } else {
                                            "$onlineCount ${if (zh) "人在线" else "online"}"
                                        },
                                    )
                                },
                            ) {
                                MessagesPane(
                                    conversations = bootstrap.conversations,
                                    loading = listLoading,
                                    error = null,
                                    filter = filter,
                                    query = query,
                                    selectedId = selectedConversation,
                                    onFilterChange = onFilter,
                                    onQueryChange = onQuery,
                                    onOpenConversation = { onSelectConversation(it.id) },
                                    onRetry = { scope.launch { container.workspace.refresh() } },
                                    showHeader = false,
                                    unreadTotal = bootstrap.unreadTotal,
                                    onlineCount = onlineCount,
                                    listState = pages.list("messages"),
                                    onlineOf = onlineOf,
                                    searchExpanded = msgSearchExpanded,
                                    onSearchExpandedChange = { msgSearchExpanded = it },
                                    globalResults = msgSearchResults,
                                    globalLoading = msgSearchLoading,
                                    onOpenContact = { navController.weNavigate(UserDetailRoute(it.id)) },
                                    onOpenMessage = { navController.weNavigate(ChatRoute(it.conversationId, it.id)) },
                                    onOpenAnnouncement = { navController.weNavigate(AnnouncementDetailRoute(it)) },
                                    onOpenApproval = { navController.weNavigate(ApprovalDetailRoute(it)) },
                                    onOpenFile = { openSearchFile(it) },
                                    onOpenDocument = { navController.weNavigate(DocumentsRoute(it.id)) },
                                    verifiedOf = verifiedOf,
                                    bottomPadding = 16.dp,
                                    onTogglePin = { conv -> togglePinConversation(conv) },
                                    onToggleMute = { conv -> toggleMuteConversation(conv) },
                                    onLeaveConversation = { conv -> leaveConversationFromList(conv) },
                                )
                            }
                        }
                        // 可拖动分隔条：左右拖动调节会话列表宽度
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .width(10.dp)
                                .pointerInput(maxPaneWidth) {
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        val base = if (listPaneWidthDp > 0f) listPaneWidthDp else defaultPaneWidth
                                        listPaneWidthDp = (base + drag.x / density.density)
                                            .coerceIn(minPaneWidth, maxPaneWidth)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .fillMaxHeight()
                                    .width(1.dp)
                                    .background(WeTheme.colors.sand.copy(alpha = 0.28f)),
                            )
                            Box(
                                Modifier
                                    .width(4.dp)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(WeTheme.colors.sand.copy(alpha = 0.72f)),
                            )
                        }
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            val id = selectedConversation
                            // 只在「空态 ↔ 会话」之间做淡入 + 短距离滑入；切换会话不重播动画，避免重建聊天页闪烁
                            AnimatedContent(
                                targetState = id,
                                contentKey = { it != null },
                                transitionSpec = {
                                    (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                                        slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { width -> width / 18 })
                                        .togetherWith(fadeOut(tween(140, easing = FastOutSlowInEasing)))
                                },
                                label = "tabletChatPane",
                            ) { activeId ->
                                if (activeId == null) {
                                    // 空态也使用与左栏一致的画框 + 紧凑页头，两侧纸面板顶部对齐
                                    WeScreen(
                                        header = {
                                            WeHeader(
                                                title = if (zh) "聊天" else "Chat",
                                                compactHeight = true,
                                                meta = if (zh) "从左侧会话列表选择开始聊天" else "Choose a conversation on the left",
                                            )
                                        },
                                    ) {
                                        Box(
                                            Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            WeEmptyState(
                                                title = if (zh) "选择一个会话" else "Pick a chat",
                                                hint = if (zh) "在左侧列表选择会话，消息会显示在这里。" else "Choose a conversation on the left.",
                                            )
                                        }
                                    }
                                } else {
                                    ChatHost(
                                        container,
                                        activeId,
                                        me.id,
                                        onBack = { onSelectConversation(null) },
                                        onOpenUser = onOpenUser,
                                        showBack = false,
                                        embedded = true,
                                        onOpenMe = { navController.weNavigate(UserDetailRoute(me.id)) },
                                        onOpenMedia = { m ->
                                            m.mediaUrl?.let {
                                                navController.weNavigate(MediaViewerRoute(it, mediaKind(m), m.fileName.orEmpty()))
                                            }
                                        },
                                        onOpenLink = { url -> navController.weNavigate(HotWebRoute(url = url)) },
                                        onOpenGroupManage = { navController.weNavigate(GroupManageRoute(activeId)) },
                                        onOpenGroupMembers = { navController.weNavigate(GroupMembersRoute(activeId)) },
                                        onVoiceCall = { requestCall(activeId, "audio") },
                                        onVideoCall = { requestCall(activeId, "video") },
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                MessagesScreen(
                    conversations = bootstrap.conversations,
                    loading = listLoading,
                    error = null,
                    connection = container.workspace.connection.collectAsStateWithLifecycle().value,
                    filter = filter,
                    query = query,
                    unreadTotal = bootstrap.unreadTotal,
                    onlineCount = onlineCount,
                    onFilterChange = onFilter,
                    onQueryChange = onQuery,
                    onOpenConversation = { navController.weNavigate(ChatRoute(it.id)) },
                    onRetry = { scope.launch { container.workspace.refresh() } },
                    onOpenNotifications = { navController.weNavigate(NotificationsRoute) },
                    onCreateGroup = { navController.weNavigate(CreateGroupRoute) },
                    listState = pages.list("messages"),
                    hotEntries = hotEntries,
                    onOpenHotEntry = { entry -> onOpenHotLink(entry.link) },
                    onlineOf = onlineOf,
                    approvalBadge = approvalBadge,
                    docBadge = 0,
                    todoBadge = todoBadge,
                    announcementBadge = announcementBadge,
                    notificationBadge = notificationBadge,
                    searchExpanded = msgSearchExpanded,
                    onSearchExpandedChange = { msgSearchExpanded = it },
                    globalResults = msgSearchResults,
                    globalLoading = msgSearchLoading,
                    onOpenContact = { navController.weNavigate(UserDetailRoute(it.id)) },
                    onOpenMessage = { navController.weNavigate(ChatRoute(it.conversationId, it.id)) },
                    onOpenAnnouncement = { navController.weNavigate(AnnouncementDetailRoute(it)) },
                    onOpenApproval = { navController.weNavigate(ApprovalDetailRoute(it)) },
                    onOpenFile = { openSearchFile(it) },
                    onOpenDocument = { navController.weNavigate(DocumentsRoute(it.id)) },
                    verifiedOf = verifiedOf,
                    onTogglePin = { conv -> togglePinConversation(conv) },
                    onToggleMute = { conv -> toggleMuteConversation(conv) },
                    onLeaveConversation = { conv -> leaveConversationFromList(conv) },
                    onShortcut = { key ->
                        when (key) {
                            "approval" -> navController.weNavigate(ApprovalsRoute)
                            "doc" -> navController.weNavigate(DocumentsRoute())
                            "announcement" -> navController.weNavigate(AnnouncementsRoute)
                            "todo" -> navController.weNavigate(ScheduleRoute)
                            else -> Unit
                        }
                    },
                )
            }
        }

        composable<ChatRoute> { entry ->
            val route = entry.toRoute<ChatRoute>()
            val conversationId = route.conversationId
            // 回调记忆化：其它会话来消息/在线状态变化导致外层重组时，聊天页入参保持同一实例，避免整页重组掉帧
            val onBack: () -> Unit = remember(navController) { { navController.popBackStack() } }
            val onOpenMe = remember(navController, me.id) {
                { navController.weNavigate(UserDetailRoute(me.id)) }
            }
            val onOpenMedia = remember(navController) {
                { m: WeMessage ->
                    // 语音消息在气泡内直接播放，只有图片/视频/文件进入预览页
                    if (m.type != "voice") {
                        m.mediaUrl?.let {
                            navController.weNavigate(MediaViewerRoute(it, mediaKind(m), m.fileName.orEmpty()))
                        }
                    }
                }
            }
            val onOpenLink = remember(navController) {
                { url: String -> navController.weNavigate(HotWebRoute(url = url)) }
            }
            val onOpenGroupManage = remember(navController, conversationId) {
                { navController.weNavigate(GroupManageRoute(conversationId)) }
            }
            val onOpenGroupMembers = remember(navController, conversationId) {
                { navController.weNavigate(GroupMembersRoute(conversationId)) }
            }
            val onVoiceCall = remember(navController, conversationId) {
                { requestCall(conversationId, "audio") }
            }
            val onVideoCall = remember(navController, conversationId) {
                { requestCall(conversationId, "video") }
            }
            ChatHost(
                container = container,
                conversationId = conversationId,
                meId = me.id,
                onBack = onBack,
                onOpenUser = onOpenUser,
                onOpenMe = onOpenMe,
                onOpenMedia = onOpenMedia,
                onOpenLink = onOpenLink,
                onOpenGroupManage = onOpenGroupManage,
                onOpenGroupMembers = onOpenGroupMembers,
                onVoiceCall = onVoiceCall,
                onVideoCall = onVideoCall,
                highlightMessageId = route.highlightMessageId,
            )
        }

        composable<GroupMembersRoute> { entry ->
            val conversationId = entry.toRoute<GroupMembersRoute>().conversationId
            val conversation = bootstrap.conversations.firstOrNull { it.id == conversationId }
            val members = groupMembersOf(conversation, bootstrap.users).ifEmpty { listOf(me) }
            GroupMembersScreen(
                conversation = conversation,
                members = members,
                meId = me.id,
                onBack = { navController.popBackStack() },
                onOpenUser = onOpenUser,
            )
        }

        composable<MediaViewerRoute> { entry ->
            MediaViewerScreen(
                container = container,
                route = entry.toRoute<MediaViewerRoute>(),
                onBack = { navController.popBackStack() },
            )
        }

        // 通话 / 视频会议：WebView 嵌入 Web 端页面（自动授予摄像头与麦克风）
        composable<WebRoomRoute> { entry ->
            val route = entry.toRoute<WebRoomRoute>()
            WebRoomScreen(
                url = route.url,
                immersive = route.immersive,
                onClose = { navController.popBackStack() },
            )
        }

        // 运营落地页 / 远程活动网页（热更新横幅、弹窗、入口、挂件的链接目标）
        composable<HotWebRoute> { entry ->
            val route = entry.toRoute<HotWebRoute>()
            HotWebScreen(
                container = container,
                url = route.url,
                title = route.title,
                onBack = { navController.popBackStack() },
            )
        }

        // 原生通话界面：头像/姓名/职务/部门/时长 + 静音/摄像头/免提/听筒/录音(自动存云盘)/挂断
        composable<CallRoute> { entry ->
            val route = entry.toRoute<CallRoute>()
            CallScreen(
                container = container,
                callId = route.callId,
                peerId = route.peerId,
                peerName = route.peerName,
                peerTitle = route.peerTitle,
                peerDept = route.peerDept,
                peerAvatar = route.peerAvatar,
                mode = route.mode,
                role = route.role,
                conversationId = route.conversationId,
                onClose = { message ->
                    navController.popBackStack()
                    if (!message.isNullOrBlank()) toast(message)
                },
            )
        }

        composable<BlacklistRoute> {
            BlacklistScreen(
                users = bootstrap.users,
                blockedIds = blockedIds,
                onBack = { navController.popBackStack() },
                onUnblock = { container.workspace.setBlocked(it, false) },
            )
        }

        composable<GroupManageRoute> { entry ->
            val conversationId = entry.toRoute<GroupManageRoute>().conversationId
            val conversation = bootstrap.conversations.firstOrNull { it.id == conversationId }
            val members = groupMembersOf(conversation, bootstrap.users).ifEmpty { listOf(me) }
            val memberIds = members.map { it.id }.toSet()
            val candidates = bootstrap.users.filter { it.id !in memberIds && it.role != "bot" && it.id != me.id }
            var groupBusy by remember { mutableStateOf(false) }
            var groupError by remember { mutableStateOf<String?>(null) }
            fun runGroup(
                action: suspend () -> ApiResult<*>,
                okMessage: String = if (zh) "操作成功" else "Done",
                onOk: () -> Unit = {},
            ) {
                groupBusy = true
                groupError = null
                scope.launch {
                    val result = action()
                    if (result is ApiResult.Err) {
                        groupError = result.error.serverMessage
                        WeToast.error(result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) })
                    } else {
                        groupError = null
                        WeToast.success(okMessage)
                        onOk()
                    }
                    groupBusy = false
                }
            }
            GroupManageScreen(
                conversation = conversation,
                members = members,
                inviteCandidates = candidates,
                meId = me.id,
                isPlatformAdmin = me.isAdmin,
                security = container.workspace.securityOf(conversation),
                busy = groupBusy,
                error = groupError,
                onBack = { navController.popBackStack() },
                onInvite = { ids -> runGroup({ container.workspace.addGroupMembers(conversationId, ids) }, if (zh) "已邀请成员" else "Members invited") },
                onRemoveMember = { userId -> runGroup({ container.workspace.removeGroupMember(conversationId, userId) }, if (zh) "已移出成员" else "Member removed") },
                onRename = { name -> runGroup({ container.workspace.updateGroup(conversationId, name = name) }, if (zh) "群名称已更新" else "Group renamed") },
                onUpdateAnnouncement = { text -> runGroup({ container.workspace.updateGroup(conversationId, announcement = text) }, if (zh) "群公告已更新" else "Announcement updated") },
                onSetAdmins = { adminIds -> runGroup({ container.workspace.updateGroup(conversationId, adminIds = adminIds) }, if (zh) "管理员已更新" else "Admins updated") },
                onDissolve = {
                    runGroup(
                        { container.workspace.dissolveGroup(conversationId) },
                        okMessage = if (zh) "群聊已解散" else "Group dissolved",
                        onOk = { navController.popBackStack() },
                    )
                },
                onLeave = {
                    runGroup(
                        { container.workspace.leaveGroup(conversationId) },
                        okMessage = if (zh) "已退出群聊" else "Left the group",
                        onOk = { navController.popBackStack() },
                    )
                },
            )
        }

        composable<CreateGroupRoute> {
            var busy by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf<String?>(null) }
            CreateGroupScreen(
                candidates = bootstrap.users,
                meId = me.id,
                onBack = { navController.popBackStack() },
                onCreate = { name, ids ->
                    busy = true
                    error = null
                    scope.launch {
                        val result = container.workspace.createGroup(name, ids)
                        busy = false
                        when (result) {
                            is ApiResult.Ok -> {
                                WeToast.success(if (zh) "群聊已创建" else "Group created")
                                navController.popBackStack()
                                navController.weNavigate(ChatRoute(result.value.id))
                            }
                            is ApiResult.Err -> {
                                error = result.error.serverMessage
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) })
                            }
                        }
                    }
                },
                busy = busy,
                error = error,
            )
        }

        composable<NotificationsRoute> {
            NotificationsScreen(
                notifications = bootstrap.notifications,
                listState = pages.list("notifications"),
                onBack = { navController.popBackStack() },
                onOpen = { notification ->
                    scope.launch { container.workspace.markNotificationRead(notification.id) }
                    val link = notification.link.orEmpty()
                    when {
                        link.startsWith("/approvals/") -> navController.weNavigate(ApprovalDetailRoute(link.removePrefix("/approvals/")))
                        link.startsWith("/meetings/") -> {
                            val id = link.removePrefix("/meetings/").substringBefore("?").substringBefore("/")
                            if (id.isNotBlank()) openMeetingRoom(id)
                        }
                        link.startsWith("/chat/") -> navController.weNavigate(ChatRoute(link.removePrefix("/chat/")))
                        notification.type == "announcement" -> navController.weNavigate(AnnouncementsRoute)
                        else -> Unit
                    }
                },
                onMarkAllRead = { scope.launch { container.workspace.markAllNotificationsRead() } },
            )
        }

        composable<ContactsRoute> {
            ContactsScreen(
                departments = bootstrap.departments,
                users = bootstrap.users,
                friends = bootstrap.friends,
                meId = me.id,
                onOpenUser = { navController.weNavigate(UserDetailRoute(it.id)) },
                requests = visibleRequests,
                requestBusyId = friendBusyId,
                onAcceptRequest = { req ->
                    friendBusyId = req.id
                    scope.launch {
                        when (val result = container.workspace.respondFriendRequest(req.id, true, req.fromUserId)) {
                            is ApiResult.Ok -> {
                                rootHaptics.doubleTick()
                                WeToast.success(if (zh) "已通过好友申请，开始聊天吧" else "Friend request accepted")
                                // 自动发起单聊并打开聊天页（仓库已发送第一条问候消息）
                                result.value?.takeIf { it.isNotBlank() }?.let { convId ->
                                    navController.weNavigate(ChatRoute(convId))
                                }
                            }
                            is ApiResult.Err -> {
                                rootHaptics.warning()
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) })
                            }
                        }
                        friendBusyId = null
                    }
                },
                onRejectRequest = { req ->
                    friendBusyId = req.id
                    scope.launch {
                        when (val result = container.workspace.respondFriendRequest(req.id, false, req.fromUserId)) {
                            is ApiResult.Ok -> {
                                rootHaptics.tap()
                                WeToast.success(if (zh) "已拒绝好友申请" else "Friend request rejected")
                            }
                            is ApiResult.Err -> {
                                rootHaptics.warning()
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) })
                            }
                        }
                        friendBusyId = null
                    }
                },
                onWithdrawRequest = { req ->
                    friendBusyId = req.id
                    scope.launch {
                        when (val result = container.workspace.withdrawFriendRequest(req.id)) {
                            is ApiResult.Ok -> {
                                rootHaptics.tap()
                                WeToast.success(if (zh) "已撤回好友申请" else "Request withdrawn")
                            }
                            is ApiResult.Err -> {
                                rootHaptics.warning()
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) })
                            }
                        }
                        friendBusyId = null
                    }
                },
            )
        }

        composable<UserDetailRoute> { entry ->
            val userId = entry.toRoute<UserDetailRoute>().userId
            var pendingUserAction by remember(userId) { mutableStateOf<String?>(null) }
            val user = bootstrap.users.firstOrNull { it.id == userId }
                ?: bootstrap.friends.firstOrNull { it.id == userId }
                ?: me.takeIf { it.id == userId }
            if (user == null) {
                WeEmptyState(
                    title = if (zh) "找不到这位成员" else "Member not found",
                    hint = null,
                    actionText = if (zh) "返回" else "Back",
                    onAction = { navController.popBackStack() },
                )
            } else {
                UserDetailScreen(
                    user = user,
                    isSelf = user.id == me.id,
                    isFriend = bootstrap.friends.any { it.id == user.id },
                    blocked = blockedIds.contains(user.id),
                    outgoingPending = bootstrap.friendRequests.any {
                        !it.incoming && it.status == "pending" && it.toUserId == user.id
                    },
                    onBack = { navController.popBackStack() },
                    onAddFriend = { id, reason ->
                        scope.launch {
                            when (val result = container.workspace.requestFriend(id, reason)) {
                                is ApiResult.Ok -> {
                                    // 好友申请发送成功：连续微振动两下
                                    rootHaptics.doubleTick()
                                    WeToast.success(if (zh) "好友申请已发送" else "Request sent")
                                }
                                is ApiResult.Err -> {
                                    rootHaptics.warning()
                                    WeToast.error(result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) })
                                }
                            }
                        }
                    },
                    onRemoveFriend = { id -> pendingUserAction = "remove" },
                    onToggleBlock = { id, block ->
                        if (block) {
                            pendingUserAction = "block"
                        } else {
                            container.workspace.setBlocked(id, false)
                            WeToast.success(if (zh) "已移出黑名单" else "Unblocked")
                        }
                    },
                    onStartChat = { id ->
                        val existing = bootstrap.conversations.firstOrNull { it.peerId == id }
                        if (existing != null) {
                            navController.weNavigate(ChatRoute(existing.id))
                        } else {
                            scope.launch {
                                when (val result = container.workspace.startDirectConversation(id)) {
                                    is ApiResult.Ok -> {
                                        WeToast.success(if (zh) "已创建会话" else "Chat started")
                                        navController.weNavigate(ChatRoute(result.value.id))
                                    }
                                    is ApiResult.Err -> WeToast.error(
                                        result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) },
                                    )
                                }
                            }
                        }
                    },
                )
                pendingUserAction?.let { action ->
                    val actionLabel = when (action) {
                        "remove" -> if (zh) "删除" else "Remove"
                        else -> if (zh) "拉黑" else "Block"
                    }
                    WeDialog(
                        title = when (action) {
                            "remove" -> if (zh) "删除好友" else "Remove friend"
                            else -> if (zh) "加入黑名单" else "Block user"
                        },
                        message = when (action) {
                            "remove" -> if (zh) {
                                "删除后将解除与「${user.name}」的好友关系，双方无法继续互发消息，且无法恢复。确定删除？"
                            } else {
                                "This removes ${user.name} from your friends. Neither side can message the other afterwards and it can't be undone."
                            }
                            else -> if (zh) {
                                "拉黑后将屏蔽「${user.name}」的消息，双方无法继续互发消息；可在「我的 → 黑名单」中随时移出。确定拉黑？"
                            } else {
                                "Blocking hides messages from ${user.name} and stops both sides from messaging. You can unblock anytime in Settings."
                            }
                        },
                        confirmText = actionLabel,
                        dismissText = if (zh) "取消" else "Cancel",
                        destructive = true,
                        onConfirm = {
                            pendingUserAction = null
                            val targetId = user.id
                            if (action == "remove") {
                                scope.launch {
                                    when (val result = container.workspace.removeFriend(targetId)) {
                                        is ApiResult.Ok -> {
                                            rootHaptics.heavy()
                                            WeToast.success(if (zh) "已删除好友" else "Friend removed")
                                        }
                                        is ApiResult.Err -> {
                                            rootHaptics.warning()
                                            WeToast.error(result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) })
                                        }
                                    }
                                }
                            } else {
                                container.workspace.setBlocked(targetId, true)
                                // 拉黑：重振一下
                                rootHaptics.heavy()
                                WeToast.success(if (zh) "已加入黑名单" else "Blocked")
                            }
                        },
                        onDismiss = { pendingUserAction = null },
                    )
                }
            }
        }

        composable<WorkbenchRoute> {
            val apps = buildList {
                add(WorkbenchApp("approval", if (zh) "审批" else "Approvals", WeIcons.Check, bootstrap.approvals.count { it.canAct }))
                add(WorkbenchApp("attendance", if (zh) "考勤" else "Attendance", WeIcons.Clock))
                add(WorkbenchApp("announcement", if (zh) "公告" else "Notices", WeIcons.Horn, bootstrap.announcements.count { !it.read }))
                add(WorkbenchApp("schedule", if (zh) "日程" else "Schedule", WeIcons.Calendar, bootstrap.todos.count { !it.done }))
                add(WorkbenchApp("drive", if (zh) "云盘" else "Drive", WeIcons.Cloud))
                add(WorkbenchApp("meeting", if (zh) "会议" else "Meetings", WeIcons.Video))
                add(WorkbenchApp("moments", if (zh) "朋友圈" else "Moments", WeIcons.Image))
                add(WorkbenchApp("documents", if (zh) "公文" else "Documents", WeIcons.File))
                if (me.canViewAdminConsole) {
                    add(WorkbenchApp("admin", if (zh) "管理后台" else "Admin", WeIcons.Shield))
                }
                if (me.canManageHr) {
                    add(WorkbenchApp("hr", if (zh) "人事中心" else "People", WeIcons.People))
                }
            }
            WorkbenchScreen(
                userName = me.name,
                roleLabel = if (zh) me.roleLabelZh else me.roleLabelEn,
                dateLabel = TimeFormat.full(System.currentTimeMillis()).substringBefore(" "),
                unread = bootstrap.unreadTotal,
                pendingApprovals = bootstrap.approvals.count { it.canAct },
                openTodos = bootstrap.todos.count { !it.done },
                apps = apps,
                todayEvents = bootstrap.events.filter {
                    TimeFormat.dayLabel(it.startAt) == TimeFormat.dayLabel(System.currentTimeMillis())
                },
                announcements = bootstrap.announcements,
                columns = columns,
                onOpenApp = { key ->
                    when (key) {
                        "approval" -> navController.weNavigate(ApprovalsRoute)
                        "attendance" -> navController.weNavigate(AttendanceRoute)
                        "announcement" -> navController.weNavigate(AnnouncementsRoute)
                        "schedule" -> navController.weNavigate(ScheduleRoute)
                        "drive" -> navController.weNavigate(DriveRoute)
                        "meeting" -> navController.weNavigate(MeetingsRoute)
                        "moments" -> navController.weNavigate(MomentsRoute)
                        "documents" -> navController.weNavigate(DocumentsRoute())
                        "admin" -> navController.weNavigate(AdminConsoleRoute)
                        "hr" -> navController.weNavigate(HrCenterRoute)
                    }
                },
                onOpenAnnouncement = { navController.weNavigate(AnnouncementDetailRoute(it.id)) },
                onOpenAllEvents = { navController.weNavigate(ScheduleRoute) },
                listState = pages.list("workbench"),
            )
        }

        composable<AdminConsoleRoute> {
            AdminConsoleScreen(
                container = container,
                me = me,
                bootstrap = bootstrap,
                onBack = { navController.popBackStack() },
                onOpenApproval = { navController.weNavigate(ApprovalDetailRoute(it)) },
                onOpenUser = { navController.weNavigate(UserDetailRoute(it)) },
                onOpenMedia = { url, name ->
                    navController.weNavigate(MediaViewerRoute(url = url, kind = "video", name = name))
                },
            )
        }

        composable<HrCenterRoute> {
            HrCenterScreen(
                container = container,
                me = me,
                bootstrap = bootstrap,
                onBack = { navController.popBackStack() },
                onOpenUser = { navController.weNavigate(UserDetailRoute(it)) },
            )
        }

        composable<AttendanceRoute> {
            AttendanceScreen(
                today = bootstrap.todayAttendance,
                records = bootstrap.attendance,
                fieldMode = attendanceField,
                locationLabel = attendanceLocation?.let {
                    "%.5f, %.5f ±%.0fm".format(it.latitude, it.longitude, it.accuracy)
                },
                locationDenied = !WeLocation.hasPermission(context) && attendanceAsked,
                submitting = attendanceBusy,
                error = attendanceError,
                onFieldModeChange = { attendanceField = it; attendanceError = null },
                onRequestLocation = {
                    attendanceAsked = true
                    if (WeLocation.hasPermission(context)) {
                        scope.launch { attendanceLocation = WeLocation.current(context) }
                    } else {
                        locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                    }
                },
                onClock = { type ->
                    scope.launch {
                        attendanceBusy = true
                        attendanceError = null
                        val location = attendanceLocation ?: WeLocation.current(context)
                        attendanceLocation = location
                        if (!attendanceField && location == null) {
                            attendanceError = "非外勤打卡需要定位，请先授权定位或改用外勤。"
                            WeToast.error(attendanceError.orEmpty())
                            attendanceBusy = false
                            return@launch
                        }
                        when (val result = container.workbench.clock(
                            type = type,
                            field = attendanceField,
                            latitude = location?.latitude,
                            longitude = location?.longitude,
                            accuracy = location?.accuracy,
                        )) {
                            is ApiResult.Ok -> WeToast.success(
                                if (type == "in") (if (zh) "上班打卡成功" else "Clocked in")
                                else (if (zh) "下班打卡成功" else "Clocked out"),
                            )
                            is ApiResult.Err -> {
                                attendanceError = strings.errorText(result.error.kind.name)
                                WeToast.error(
                                    result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) },
                                )
                            }
                        }
                        attendanceBusy = false
                    }
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable<ApprovalsRoute> {
            ApprovalsScreen(
                approvals = bootstrap.approvals,
                selectedTab = approvalsTab,
                onTabChange = { approvalsTab = it },
                onOpen = { navController.weNavigate(ApprovalDetailRoute(it.id)) },
                onCreate = { approvalCreateError = null; showCreateApproval = true },
                onBack = { navController.popBackStack() },
                isPlatformAdmin = me.isAdmin,
                meId = me.id,
            )
            if (showCreateApproval) {
                CreateApprovalSheet(
                    users = bootstrap.users,
                    busy = approvalBusy,
                    error = approvalCreateError,
                    onDismiss = { showCreateApproval = false },
                    onSubmit = { title, type, reason, amount, approvers ->
                        scope.launch {
                            approvalBusy = true
                            approvalCreateError = null
                            when (val result = container.workbench.createApproval(title, type, reason, amount, approvers)) {
                                is ApiResult.Ok -> {
                                    showCreateApproval = false
                                    approvalsTab = 1
                                    WeToast.success(if (zh) "审批已提交" else "Approval submitted")
                                }
                                is ApiResult.Err -> {
                                    approvalCreateError = strings.errorText(result.error.kind.name)
                                    WeToast.error(
                                        result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) },
                                    )
                                }
                            }
                            approvalBusy = false
                        }
                    },
                )
            }
        }

        composable<ApprovalDetailRoute> { entry ->
            val id = entry.toRoute<ApprovalDetailRoute>().approvalId
            val approval = bootstrap.approvals.firstOrNull { it.id == id }
            ApprovalDetailScreen(
                approval = approval,
                busy = approvalBusy,
                notice = approvalNotice,
                isPlatformAdmin = me.isAdmin,
                meId = me.id,
                onBack = { navController.popBackStack() },
                onApprove = { comment ->
                    if (approval == null) return@ApprovalDetailScreen
                    scope.launch {
                        approvalBusy = true
                        approvalNotice = null
                        when (val result = container.workbench.approvalAction(
                            id = approval.id,
                            action = "approve",
                            revision = approval.revision,
                            stepIndex = approval.currentStepIndex.coerceAtLeast(0),
                            comment = comment,
                        )) {
                            is ApiResult.Ok -> {
                                approvalNotice = "已通过"
                                WeToast.success(if (zh) "已通过审批" else "Approval approved")
                                navController.popBackStack()
                            }
                            is ApiResult.Err -> {
                                approvalNotice = if (result.error.kind == ApiErrorKind.RevisionConflict) {
                                    "${
                                        if (zh) "审批已在其他设备更新，已为你刷新，请确认后重试。" else "Changed elsewhere. Refreshed — please confirm and retry."
                                    }"
                                } else {
                                    strings.errorText(result.error.kind.name)
                                }
                                WeToast.error(approvalNotice.orEmpty())
                            }
                        }
                        approvalBusy = false
                    }
                },
                onReject = { comment ->
                    if (approval == null) return@ApprovalDetailScreen
                    scope.launch {
                        approvalBusy = true
                        approvalNotice = null
                        when (val result = container.workbench.approvalAction(
                            id = approval.id,
                            action = "reject",
                            revision = approval.revision,
                            stepIndex = approval.currentStepIndex.coerceAtLeast(0),
                            comment = comment,
                        )) {
                            is ApiResult.Ok -> {
                                WeToast.success(if (zh) "已拒绝审批" else "Approval rejected")
                                navController.popBackStack()
                            }
                            is ApiResult.Err -> {
                                approvalNotice = if (result.error.kind == ApiErrorKind.RevisionConflict) {
                                    if (zh) "审批已在其他设备更新，已为你刷新，请确认后重试。" else "Changed elsewhere. Refreshed — please confirm and retry."
                                } else {
                                    strings.errorText(result.error.kind.name)
                                }
                                WeToast.error(approvalNotice.orEmpty())
                            }
                        }
                        approvalBusy = false
                    }
                },
                onWithdraw = {
                    if (approval == null) return@ApprovalDetailScreen
                    scope.launch {
                        approvalBusy = true
                        when (val result = container.workbench.withdrawApproval(
                            approval.id, approval.revision, approval.currentStepIndex.coerceAtLeast(0),
                        )) {
                            is ApiResult.Ok -> {
                                WeToast.success(if (zh) "已撤回审批" else "Approval withdrawn")
                                navController.popBackStack()
                            }
                            is ApiResult.Err -> {
                                approvalNotice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { approvalNotice.orEmpty() })
                            }
                        }
                        approvalBusy = false
                    }
                },
                onResubmit = {
                    if (approval == null) return@ApprovalDetailScreen
                    scope.launch {
                        approvalBusy = true
                        when (val result = container.workbench.resubmitApproval(
                            approval.id, approval.revision, approval.currentStepIndex.coerceAtLeast(0),
                        )) {
                            is ApiResult.Ok -> {
                                WeToast.success(if (zh) "已重新提交审批" else "Approval resubmitted")
                                navController.popBackStack()
                            }
                            is ApiResult.Err -> {
                                approvalNotice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { approvalNotice.orEmpty() })
                            }
                        }
                        approvalBusy = false
                    }
                },
            )
        }

        composable<DriveRoute> {
            val currentParent = driveStack.lastOrNull()?.id
            val items = bootstrap.drive.filter { it.parentId == currentParent }
            DriveScreen(
                items = items,
                folderStack = driveStack,
                loading = listLoading,
                uploading = driveBusy,
                error = driveError,
                onBack = { navController.popBackStack() },
                onOpenFolder = { driveStackIds = driveStackIds + it.id },
                onNavigateUp = { driveStackIds = driveStackIds.dropLast(1) },
                onCreateFolder = { name ->
                    scope.launch {
                        driveBusy = true
                        when (val result = container.workbench.createFolder(name, currentParent)) {
                            is ApiResult.Ok -> WeToast.success(if (zh) "文件夹已创建" else "Folder created")
                            is ApiResult.Err -> {
                                driveError = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { driveError.orEmpty() })
                            }
                        }
                        driveBusy = false
                    }
                },
                onUpload = { filePicker.launch(arrayOf("*/*")) },
                onRename = { item, name ->
                    scope.launch {
                        when (val result = container.workbench.renameDriveItem(item.id, name)) {
                            is ApiResult.Ok -> WeToast.success(if (zh) "已重命名" else "Renamed")
                            is ApiResult.Err -> {
                                driveError = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { driveError.orEmpty() })
                            }
                        }
                    }
                },
                onDelete = { item ->
                    scope.launch {
                        when (val result = container.workbench.deleteDriveItem(item.id)) {
                            is ApiResult.Ok -> WeToast.success(if (zh) "已删除" else "Deleted")
                            is ApiResult.Err -> {
                                driveError = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { driveError.orEmpty() })
                            }
                        }
                    }
                },
                onView = { item ->
                    navController.weNavigate(
                        MediaViewerRoute(
                            url = "/api/drive/${item.id}/download",
                            kind = driveKindOf(item),
                            name = item.name,
                        ),
                    )
                },
                onShareToChat = { item -> driveShareTarget = item },
                onSystemShare = { item ->
                    startTransfer(
                        title = if (zh) "正在下载「${item.name}」" else "Downloading ${item.name}",
                        detail = item.name,
                        cancelLabel = if (zh) "取消下载" else "Cancel",
                        onCancelled = { WeToast.info(if (zh) "已取消下载" else "Download cancelled") },
                    ) { handle ->
                        val file = downloadDriveToCache(item) { p -> if (p >= 0f) handle.update(p, item.name) }
                        if (file == null) {
                            WeToast.error(if (zh) "文件下载失败，请检查网络" else "Download failed")
                            return@startTransfer
                        }
                        handle.update(1f, item.name)
                        handle.dismiss()
                        val mime = item.mime?.takeIf { it.isNotBlank() } ?: WeMediaFiles.mimeOf(item.name)
                        if (WeMediaFiles.shareFile(context, file, mime, item.name)) {
                            WeToast.success(if (zh) "已打开系统分享面板" else "Share sheet opened")
                        } else {
                            WeToast.error(if (zh) "没有可用的分享应用" else "No app to share")
                        }
                    }
                },
                onSaveLocal = { item ->
                    startTransfer(
                        title = if (zh) "正在下载「${item.name}」" else "Downloading ${item.name}",
                        detail = item.name,
                        cancelLabel = if (zh) "取消下载" else "Cancel",
                        onCancelled = { WeToast.info(if (zh) "已取消下载" else "Download cancelled") },
                    ) { handle ->
                        val file = downloadDriveToCache(item) { p -> if (p >= 0f) handle.update(p, item.name) }
                        if (file == null) {
                            WeToast.error(if (zh) "文件下载失败，请检查网络" else "Download failed")
                            return@startTransfer
                        }
                        handle.update(1f, item.name)
                        handle.dismiss()
                        val mime = item.mime?.takeIf { it.isNotBlank() } ?: WeMediaFiles.mimeOf(item.name)
                        val saved = WeMediaFiles.saveToDownloads(context, file, item.name, mime)
                        if (saved != null) {
                            WeToast.success(if (zh) "已保存到 $saved" else "Saved to $saved")
                        } else {
                            WeToast.error(if (zh) "保存失败，请检查存储空间" else "Save failed")
                        }
                    }
                },
                onDirectLink = { item ->
                    scope.launch {
                        when (val result = container.workbench.driveShareLink(item.id)) {
                            is ApiResult.Ok -> {
                                if (result.value.url.isNotBlank()) {
                                    driveLocalLink = result.value.url
                                    driveLinkName = item.name
                                    WeToast.success(if (zh) "已生成下载直链" else "Download link ready")
                                } else {
                                    WeToast.error(if (zh) "未获取到下载直链" else "No link returned")
                                }
                            }
                            is ApiResult.Err -> WeToast.error(
                                result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) },
                            )
                        }
                    }
                },
                onDownload = { item ->
                    // 应用内带鉴权下载（系统下载器无法携带登录 Token，容易卡在「正在下载」），
                    // 进度卡片可随时取消，完成后保存到手机「下载」目录。
                    startTransfer(
                        title = if (zh) "正在下载「${item.name}」" else "Downloading ${item.name}",
                        detail = item.name,
                        cancelLabel = if (zh) "取消下载" else "Cancel",
                        onCancelled = { WeToast.info(if (zh) "已取消下载" else "Download cancelled") },
                    ) { handle ->
                        val file = downloadDriveToCache(item) { p -> if (p >= 0f) handle.update(p, item.name) }
                        if (file == null) {
                            WeToast.error(if (zh) "文件下载失败，请检查网络" else "Download failed")
                            return@startTransfer
                        }
                        handle.update(1f, item.name)
                        handle.dismiss()
                        val mime = item.mime?.takeIf { it.isNotBlank() } ?: WeMediaFiles.mimeOf(item.name)
                        val saved = WeMediaFiles.saveToDownloads(context, file, item.name, mime)
                        if (saved != null) {
                            WeToast.success(if (zh) "已下载并保存到 $saved" else "Saved to $saved")
                        } else {
                            WeToast.error(if (zh) "保存失败，请检查存储空间" else "Save failed")
                        }
                    }
                },
                listState = pages.list("drive:${driveStack.lastOrNull()?.id ?: "root"}"),
            )
        }

        composable<MeetingsRoute> {
            MeetingsScreen(
                meetings = bootstrap.meetings,
                onBack = { navController.popBackStack() },
                onCreate = { title, startIso, duration, password ->
                    scope.launch {
                        meetingBusy = true
                        meetingNotice = null
                        when (val result = container.workbench.createMeeting(
                            title = title,
                            startIso = startIso,
                            durationMinutes = duration,
                            participants = emptyList(),
                            password = password,
                            visibility = if (password.isNullOrBlank()) "public" else "private",
                        )) {
                            is ApiResult.Ok -> {
                                val createdId = result.value
                                if (createdId != null) {
                                    WeToast.success(if (zh) "会议已创建" else "Meeting created")
                                    openMeetingRoom(createdId)
                                } else {
                                    meetingNotice = if (zh) "创建失败：未返回会议信息" else "Failed: no meeting returned"
                                    WeToast.error(meetingNotice.orEmpty())
                                }
                            }
                            is ApiResult.Err -> {
                                meetingNotice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { meetingNotice.orEmpty() })
                            }
                        }
                        meetingBusy = false
                    }
                },
                onJoinByCode = { code ->
                    scope.launch {
                        meetingNotice = null
                        when (val result = container.workbench.findByRoomCode(code)) {
                            is ApiResult.Ok -> {
                                val id = result.value?.let { obj -> (obj["id"] as? JsonPrimitive)?.content }
                                if (id != null) {
                                    WeToast.success(if (zh) "已找到会议" else "Meeting found")
                                    openMeetingRoom(id)
                                } else {
                                    meetingNotice = if (zh) "房间号不存在，请核对后重试。" else "Room not found."
                                    WeToast.error(meetingNotice.orEmpty())
                                }
                            }
                            is ApiResult.Err -> {
                                meetingNotice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { meetingNotice.orEmpty() })
                            }
                        }
                    }
                },
                onOpen = { openMeetingRoom(it.id) },
                notice = meetingNotice,
                meId = me.id,
                listState = pages.list("meetings"),
            )
        }

        composable<MeetingDetailRoute> { entry ->
            val id = entry.toRoute<MeetingDetailRoute>().meetingId
            val meeting: WeMeeting? = bootstrap.meetings.firstOrNull { it.id == id }
            LaunchedEffect(id) {
                when (val result = container.workbench.meetingChat(id)) {
                    is ApiResult.Ok -> meetingChat = result.value.mapNotNull { element ->
                        val o = element as? JsonObject ?: return@mapNotNull null
                        val name = (o["senderName"] as? JsonPrimitive)?.content
                            ?: (o["userId"] as? JsonPrimitive)?.content.orEmpty()
                        val content = (o["content"] as? JsonPrimitive)?.content.orEmpty()
                        if (content.isBlank()) null else "$name：$content"
                    }
                    is ApiResult.Err -> meetingNotice = strings.errorText(result.error.kind.name)
                }
            }
            MeetingDetailScreen(
                meeting = meeting,
                chat = meetingChat,
                busy = meetingBusy,
                notice = meetingNotice,
                onBack = { navController.popBackStack() },
                onJoin = {
                    meeting?.let { m ->
                        scope.launch {
                            meetingBusy = true
                            when (val result = container.workbench.joinMeetingById(m.id)) {
                                is ApiResult.Ok -> {
                                    meetingNotice = if (zh) "已加入会议。" else "Joined."
                                    WeToast.success(meetingNotice.orEmpty())
                                }
                                is ApiResult.Err -> {
                                    meetingNotice = strings.errorText(result.error.kind.name)
                                    WeToast.error(result.error.serverMessage.orEmpty().ifBlank { meetingNotice.orEmpty() })
                                }
                            }
                            meetingBusy = false
                        }
                    }
                },
                onSendChat = { text ->
                    meeting?.let { m ->
                        scope.launch {
                            when (val result = container.workbench.sendMeetingChat(m.id, text)) {
                                is ApiResult.Ok -> {
                                    meetingChat = meetingChat + "${me.name}：$text"
                                    WeToast.success(if (zh) "消息已发送" else "Message sent")
                                }
                                is ApiResult.Err -> {
                                    meetingNotice = strings.errorText(result.error.kind.name)
                                    WeToast.error(result.error.serverMessage.orEmpty().ifBlank { meetingNotice.orEmpty() })
                                }
                            }
                        }
                    }
                },
                onEnd = {
                    meeting?.let { m ->
                        scope.launch {
                            when (val result = container.workbench.endMeeting(m.id)) {
                                is ApiResult.Ok -> {
                                    WeToast.success(if (zh) "会议已结束" else "Meeting ended")
                                    navController.popBackStack()
                                }
                                is ApiResult.Err -> {
                                    meetingNotice = strings.errorText(result.error.kind.name)
                                    WeToast.error(result.error.serverMessage.orEmpty().ifBlank { meetingNotice.orEmpty() })
                                }
                            }
                        }
                    }
                },
            )
        }

        composable<MomentsRoute> {
            val avatarById = remember(bootstrap.users) { bootstrap.users.associate { it.id to it.avatarUrl } }
            MomentsScreen(
                moments = bootstrap.moments,
                meId = me.id,
                avatarOf = { id -> avatarById[id] },
                busy = momentBusy,
                notice = momentNotice,
                onBack = { navController.popBackStack() },
                onLike = { moment ->
                    scope.launch {
                        momentBusy = true
                        momentNotice = null
                        when (val result = container.workspace.toggleMomentLike(moment.id)) {
                            is ApiResult.Ok -> WeToast.success(if (zh) "点赞状态已更新" else "Like updated")
                            is ApiResult.Err -> {
                                momentNotice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { momentNotice.orEmpty() })
                            }
                        }
                        momentBusy = false
                    }
                },
                onComment = { moment, text ->
                    scope.launch {
                        momentBusy = true
                        momentNotice = null
                        when (val result = container.workspace.commentMoment(moment.id, text)) {
                            is ApiResult.Ok -> WeToast.success(if (zh) "评论已发布" else "Comment posted")
                            is ApiResult.Err -> {
                                momentNotice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { momentNotice.orEmpty() })
                            }
                        }
                        momentBusy = false
                    }
                },
                onPublish = { text ->
                    scope.launch {
                        momentBusy = true
                        momentNotice = null
                        when (val result = container.workspace.publishMoment(text)) {
                            is ApiResult.Ok -> {
                                momentNotice = if (zh) "动态已发布。" else "Published."
                                WeToast.success(momentNotice.orEmpty())
                            }
                            is ApiResult.Err -> {
                                momentNotice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { momentNotice.orEmpty() })
                            }
                        }
                        momentBusy = false
                    }
                },
                onOpenImage = { url -> navController.weNavigate(MediaViewerRoute(url, "image", "动态图片")) },
            )
        }

        composable<DocumentsRoute> { entry ->
            val openDocId = entry.toRoute<DocumentsRoute>().docId
            DocumentsScreen(
                documents = bootstrap.documents,
                meId = me.id,
                isAdmin = me.isAdmin,
                busy = documentBusy,
                notice = documentNotice,
                openDocId = openDocId,
                listState = pages.list("documents"),
                onBack = { navController.popBackStack() },
                onCreate = { title, type, secrecy, content ->
                    scope.launch {
                        documentBusy = true
                        documentNotice = null
                        when (val result = container.workspace.createDocument(title, type, secrecy, content)) {
                            is ApiResult.Ok -> {
                                documentNotice = if (zh) "公文已发起，进入拟稿节点。" else "Document created."
                                WeToast.success(documentNotice.orEmpty())
                            }
                            is ApiResult.Err -> {
                                documentNotice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { documentNotice.orEmpty() })
                            }
                        }
                        documentBusy = false
                    }
                },
                onAction = { doc, approve, comment, signature ->
                    scope.launch {
                        documentBusy = true
                        documentNotice = null
                        when (val result = container.workspace.actOnDocument(doc.id, approve, comment, signature)) {
                            is ApiResult.Ok -> {
                                documentNotice =
                                    if (approve) (if (zh) "已流转至下一节点。" else "Moved to next step.")
                                    else (if (zh) "公文已退回。" else "Returned.")
                                WeToast.success(documentNotice.orEmpty())
                            }
                            is ApiResult.Err -> {
                                documentNotice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { documentNotice.orEmpty() })
                            }
                        }
                        documentBusy = false
                    }
                },
                onResubmit = { doc ->
                    scope.launch {
                        documentBusy = true
                        documentNotice = null
                        when (val result = container.workspace.resubmitDocument(doc.id)) {
                            is ApiResult.Ok -> {
                                documentNotice = if (zh) "公文已重新提交，进入拟稿节点。" else "Resubmitted."
                                WeToast.success(documentNotice.orEmpty())
                            }
                            is ApiResult.Err -> {
                                documentNotice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { documentNotice.orEmpty() })
                            }
                        }
                        documentBusy = false
                    }
                },
            )
        }

        composable<AnnouncementsRoute> {
            AnnouncementsScreen(
                announcements = bootstrap.announcements,
                onBack = { navController.popBackStack() },
                onOpen = { navController.weNavigate(AnnouncementDetailRoute(it.id)) },
                listState = pages.list("announcements"),
            )
        }

        composable<AnnouncementDetailRoute> { entry ->
            val id = entry.toRoute<AnnouncementDetailRoute>().announcementId
            val announcement = bootstrap.announcements.firstOrNull { it.id == id }
            AnnouncementDetailScreen(
                announcement = announcement,
                onBack = { navController.popBackStack() },
                onMarkRead = {
                    announcement?.let { ann ->
                        scope.launch {
                            when (val result = container.workspace.readAnnouncement(ann.id)) {
                                is ApiResult.Ok -> WeToast.success(if (zh) "已标记为已读" else "Marked as read")
                                is ApiResult.Err -> WeToast.error(
                                    result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) },
                                )
                            }
                        }
                    }
                },
            )
        }

        composable<ScheduleRoute> {
            var tab by org.wepo2021.office.designsystem.material.rememberPageState("schedule-tab") { 0 }
            var notice by remember { mutableStateOf<String?>(null) }
            var busy by remember { mutableStateOf(false) }
            ScheduleScreen(
                events = bootstrap.events,
                todos = bootstrap.todos,
                selectedTab = tab,
                busy = busy,
                notice = notice,
                onTabChange = { tab = it },
                onBack = { navController.popBackStack() },
                onCreateEvent = { title, startIso, endIso, location ->
                    scope.launch {
                        busy = true
                        when (val result = container.workbench.createEvent(title, startIso, endIso, location, emptyList())) {
                            is ApiResult.Ok -> {
                                notice = if (zh) "日程已创建。" else "Event created."
                                WeToast.success(notice.orEmpty())
                            }
                            is ApiResult.Err -> {
                                notice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { notice.orEmpty() })
                            }
                        }
                        busy = false
                    }
                },
                onDeleteEvent = { event: WeEvent ->
                    scope.launch {
                        when (val result = container.workbench.deleteEvent(event.id)) {
                            is ApiResult.Ok -> {
                                notice = if (zh) "已删除。" else "Deleted."
                                WeToast.success(if (zh) "日程已删除" else "Event deleted")
                            }
                            is ApiResult.Err -> {
                                notice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { notice.orEmpty() })
                            }
                        }
                    }
                },
                onCreateTodo = { title, dueIso ->
                    scope.launch {
                        busy = true
                        when (val result = container.workbench.createTodo(title, dueIso, "medium", null)) {
                            is ApiResult.Ok -> {
                                notice = if (zh) "待办已添加。" else "To-do added."
                                WeToast.success(notice.orEmpty())
                            }
                            is ApiResult.Err -> {
                                notice = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { notice.orEmpty() })
                            }
                        }
                        busy = false
                    }
                },
                onToggleTodo = { todo ->
                    scope.launch {
                        when (val result = container.workbench.setTodoDone(todo.id, !todo.done)) {
                            is ApiResult.Ok -> WeToast.success(
                                if (!todo.done) (if (zh) "待办已完成" else "To-do completed")
                                else (if (zh) "待办已恢复" else "To-do reopened"),
                            )
                            is ApiResult.Err -> WeToast.error(
                                result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) },
                            )
                        }
                    }
                },
                onDeleteTodo = { todo ->
                    scope.launch {
                        when (val result = container.workbench.deleteTodo(todo.id)) {
                            is ApiResult.Ok -> WeToast.success(if (zh) "待办已删除" else "To-do deleted")
                            is ApiResult.Err -> WeToast.error(
                                result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) },
                            )
                        }
                    }
                },
            )
        }

        composable<AccelRoute> { entry ->
            val route = entry.toRoute<AccelRoute>()
            AccelScreen(container = container, me = me, autoStart = route.autoStart)
        }

        composable<MeRoute> {
            val cacheContext = LocalContext.current.applicationContext
            MeScreen(
                user = me,
                stats = MeStats(
                    unread = bootstrap.unreadTotal,
                    todos = bootstrap.todos.count { !it.done },
                    approvals = bootstrap.approvals.count { it.canAct },
                ),
                language = WeLang.from(settings.language),
                themeMode = settings.themeMode,
                reduceMotion = settings.reduceMotion,
                decor = settings.decor,
                versionName = container.appVersion,
                updateChecking = updateChecking,
                onCheckUpdate = onCheckUpdate,
                onOpenAbout = { navController.weNavigate(AboutRoute) },
                onLanguageChange = {
                    scope.launch {
                        container.settings.setLanguage(it.code)
                        WeToast.success(if (it.code == "en") "Language changed" else "语言已切换")
                    }
                },
                onThemeChange = {
                    scope.launch {
                        container.settings.setThemeMode(it)
                        WeToast.success(if (zh) "主题已切换" else "Theme changed")
                    }
                },
                onReduceMotionChange = {
                    scope.launch {
                        container.settings.setReduceMotion(it)
                        WeToast.success(if (it) (if (zh) "已减少动效" else "Reduced motion on") else (if (zh) "已恢复动效" else "Reduced motion off"))
                    }
                },
                onDecorChange = {
                    scope.launch {
                        container.settings.setDecor(true)
                        WeToast.info(if (zh) "装饰纹样始终开启，不可关闭" else "Decorative art is always on")
                    }
                },
                onOpenSearch = { navController.weNavigate(SearchRoute) },
                onSignOut = onSignOut,
                onClearCache = {
                    org.wepo2021.office.designsystem.material.WeImageLoader.clear()
                    // 同时清理聊天附件缓存（图片/视频/文件/语音）
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            try {
                                java.io.File(cacheContext.filesDir, "media-cache").listFiles()?.forEach { f -> f.delete() }
                                java.io.File(cacheContext.cacheDir, "media").listFiles()?.forEach { f -> f.delete() }
                                java.io.File(cacheContext.filesDir, "video-thumbs").listFiles()?.forEach { f -> f.delete() }
                            } catch (_: Exception) {
                                // 缓存清理失败不影响使用
                            }
                        }
                        WeToast.success(if (zh) "缓存已清理" else "Cache cleared")
                    }
                },
                onClearAllLocalHistory = {
                    container.workspace.clearAllLocalHistory()
                    WeToast.success(if (zh) "已清空本地所有聊天记录" else "Local chat history cleared")
                },
                onEditProfile = {
                    profileError = null
                    phoneState = PhoneChangeState()
                    navController.weNavigate(ProfileEditRoute)
                },
                onChangeBackground = { coverPicker.launch("image/*") },
                backgroundUpdating = coverBusy,
                onSessions = { navController.weNavigate(SessionsRoute) },
                onPassword = { passwordDone = false; passwordError = null; navController.weNavigate(PasswordRoute) },
                e2eEnabled = settings.e2eEnabled,
                onE2eChange = {
                    scope.launch {
                        container.settings.setE2eEnabled(it)
                        WeToast.success(
                            if (it) (if (zh) "已开启端到端加密" else "End-to-end encryption on")
                            else (if (zh) "已关闭端到端加密" else "End-to-end encryption off"),
                        )
                    }
                },
                keyFingerprint = container.e2e.fingerprint(),
                phoneVisible = me.phoneVisible,
                onPhoneVisibleChange = { value ->
                    scope.launch {
                        val payload = buildJsonObject { put("phoneVisible", value) }
                        when (val result = container.profile.updateSettings(payload)) {
                            is ApiResult.Ok -> WeToast.success(
                                if (value) {
                                    if (zh) "已对成员展示完整手机号" else "Full phone number is now visible"
                                } else {
                                    if (zh) "已隐藏手机号，仅管理员可见完整号码" else "Phone number hidden from non-admins"
                                },
                            )
                            is ApiResult.Err -> WeToast.error(
                                result.error.serverMessage.orEmpty().ifBlank {
                                    if (zh) "设置失败，请稍后重试" else "Failed to save, please retry"
                                },
                            )
                        }
                    }
                },
                batteryIgnored = batteryIgnored,
                onRequestBatteryWhitelist = {
                    openBatteryWhitelist(context)
                    WeToast.info(if (zh) "正在打开系统电池设置" else "Opening battery settings")
                },
                onOpenNotificationSettings = {
                    openNotificationSettings(context)
                    WeToast.info(if (zh) "正在打开系统通知设置" else "Opening notification settings")
                },
                onOpenFullScreenSettings = {
                    openFullScreenIntentSettings(context)
                    WeToast.info(if (zh) "正在打开系统全屏通知设置" else "Opening full-screen intent settings")
                },
                onOpenBlacklist = { navController.weNavigate(BlacklistRoute) },
                blockedCount = blockedIds.size,
                roleLabel = if (zh) me.roleLabelZh else me.roleLabelEn,
                onOpenAdmin = if (me.canViewAdminConsole) {
                    { navController.weNavigate(AdminConsoleRoute) }
                } else {
                    null
                },
                onOpenHr = if (me.canManageHr) {
                    { navController.weNavigate(HrCenterRoute) }
                } else {
                    null
                },
                listState = pages.list("me"),
            )
        }

        composable<ProfileEditRoute> {
            ProfileEditScreen(
                user = me,
                busy = profileBusy,
                error = profileError,
                onBack = { navController.popBackStack() },
                avatarBusy = avatarBusy,
                phoneState = phoneState,
                onUploadAvatar = { dataUrl ->
                    scope.launch {
                        avatarBusy = true
                        profileError = null
                        val handle = ProgressHub.start(
                            if (zh) "正在上传头像" else "Uploading avatar",
                            null,
                            null,
                        )
                        try {
                            when (val result = container.profile.updateProfile(avatarDataUrl = dataUrl)) {
                                is ApiResult.Ok -> {
                                    // 头像地址可能不变（服务端按用户 id 提供），清掉旧头像缓存让界面立即刷新
                                    org.wepo2021.office.designsystem.material.WeImageLoader.evict(me.avatarUrl)
                                    org.wepo2021.office.designsystem.material.WeImageLoader.evict(result.value.avatarUrl)
                                    WeToast.success(if (zh) "头像已更新" else "Avatar updated")
                                }
                                is ApiResult.Err -> {
                                    profileError = result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) }
                                    WeToast.error(profileError.orEmpty())
                                }
                            }
                        } finally {
                            handle.dismiss()
                            avatarBusy = false
                        }
                    }
                },
                onSendPhoneSms = { phone ->
                    if (phoneState.smsSending) return@ProfileEditScreen
                    scope.launch {
                        phoneState = phoneState.copy(smsSending = true, error = null, smsSent = false)
                        when (val result = container.profile.requestPhoneSms(phone)) {
                            is ApiResult.Ok -> {
                                phoneState = phoneState.copy(smsSending = false, smsSent = true, error = null)
                                WeToast.success(if (zh) "验证码已发送" else "Code sent")
                            }
                            is ApiResult.Err -> {
                                phoneState = phoneState.copy(
                                    smsSending = false,
                                    smsSent = false,
                                    error = result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) },
                                )
                                WeToast.error(phoneState.error.orEmpty())
                            }
                        }
                    }
                },
                onChangePhone = { phone, code ->
                    if (phoneState.busy) return@ProfileEditScreen
                    scope.launch {
                        phoneState = phoneState.copy(busy = true, error = null)
                        when (val result = container.profile.changePhone(phone, code)) {
                            is ApiResult.Ok -> {
                                phoneState = phoneState.copy(busy = false, done = true, error = null)
                                WeToast.success(if (zh) "手机号已修改" else "Phone updated")
                            }
                            is ApiResult.Err -> {
                                phoneState = phoneState.copy(
                                    busy = false,
                                    error = result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) },
                                )
                                WeToast.error(phoneState.error.orEmpty())
                            }
                        }
                    }
                },
                onResetPhoneState = { phoneState = PhoneChangeState() },
                onSave = { email ->
                    scope.launch {
                        profileBusy = true
                        profileError = null
                        val handle = ProgressHub.start(
                            if (zh) "正在保存资料" else "Saving profile",
                            null,
                            null,
                        )
                        try {
                            // 姓名、职务等详细资料由管理员维护：这里只提交邮箱，不改 name / title
                            when (val result = container.profile.updateProfile(
                                email = email,
                            )) {
                                is ApiResult.Ok -> {
                                    WeToast.success(if (zh) "资料已保存" else "Profile saved")
                                    navController.popBackStack()
                                }
                                is ApiResult.Err -> {
                                    profileError = strings.errorText(result.error.kind.name)
                                    WeToast.error(result.error.serverMessage.orEmpty().ifBlank { profileError.orEmpty() })
                                }
                            }
                        } finally {
                            handle.dismiss()
                            profileBusy = false
                        }
                    }
                },
            )
        }

        composable<SessionsRoute> {
            LaunchedEffect(Unit) {
                sessionsLoading = true
                sessionsError = null
                when (val result = container.profile.sessions()) {
                    is ApiResult.Ok -> sessions = result.value
                    is ApiResult.Err -> sessionsError = strings.errorText(result.error.kind.name)
                }
                sessionsLoading = false
            }
            SessionsScreen(
                sessions = sessions,
                loading = sessionsLoading,
                error = sessionsError,
                listState = pages.list("sessions"),
                onBack = { navController.popBackStack() },
                onRevoke = { id ->
                    scope.launch {
                        when (val result = container.profile.revokeSession(id)) {
                            is ApiResult.Ok -> {
                                sessions = sessions.filterNot { it.id == id }
                                WeToast.success(if (zh) "已下线该设备" else "Device signed out")
                            }
                            is ApiResult.Err -> {
                                sessionsError = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { sessionsError.orEmpty() })
                            }
                        }
                    }
                },
                onRevokeOthers = {
                    val targets = sessions.filter { !it.current }
                    if (targets.isNotEmpty() && !revokingOthers) {
                        scope.launch {
                            revokingOthers = true
                            var revoked = 0
                            var failed = 0
                            try {
                                targets.forEach { session ->
                                    when (val result = container.profile.revokeSession(session.id)) {
                                        is ApiResult.Ok -> {
                                            revoked += 1
                                            sessions = sessions.filterNot { it.id == session.id }
                                        }
                                        is ApiResult.Err -> failed += 1
                                    }
                                }
                            } finally {
                                revokingOthers = false
                            }
                            when {
                                failed == 0 -> WeToast.success(
                                    if (zh) "已下线其他 $revoked 台设备" else "Signed out $revoked other devices",
                                )
                                revoked > 0 -> WeToast.error(
                                    if (zh) "已下线 $revoked 台，还有 $failed 台下线失败" else "Signed out $revoked, failed $failed",
                                )
                                else -> WeToast.error(if (zh) "下线失败，请稍后重试" else "Couldn't sign out devices")
                            }
                        }
                    }
                },
                revokingOthers = revokingOthers,
                onRefresh = {
                    scope.launch {
                        sessionsLoading = true
                        when (val result = container.profile.sessions()) {
                            is ApiResult.Ok -> {
                                sessions = result.value
                                WeToast.success(if (zh) "设备列表已刷新" else "Devices refreshed")
                            }
                            is ApiResult.Err -> {
                                sessionsError = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { sessionsError.orEmpty() })
                            }
                        }
                        sessionsLoading = false
                    }
                },
            )
        }

        composable<AboutRoute> {
            AboutScreen(
                language = WeLang.from(settings.language),
                versionName = container.appVersion,
                versionCode = container.appVersionCode,
                onBack = { navController.popBackStack() },
            )
        }

        composable<PasswordRoute> {
            PasswordScreen(
                busy = passwordBusy,
                error = passwordError,
                done = passwordDone,
                onBack = { navController.popBackStack() },
                onSubmit = { current, next ->
                    scope.launch {
                        passwordBusy = true
                        passwordError = null
                        when (val result = container.profile.changePassword(current, next)) {
                            is ApiResult.Ok -> {
                                passwordDone = true
                                WeToast.success(if (zh) "密码已修改" else "Password changed")
                            }
                            is ApiResult.Err -> {
                                passwordError = strings.errorText(result.error.kind.name)
                                WeToast.error(result.error.serverMessage.orEmpty().ifBlank { passwordError.orEmpty() })
                            }
                        }
                        passwordBusy = false
                    }
                },
            )
        }

        composable<SearchRoute> {
            GlobalSearchScreen(
                query = searchQuery,
                results = searchResults,
                loading = searchLoading,
                onQueryChange = { searchQuery = it },
                onSubmit = {
                    if (searchQuery.isBlank()) return@GlobalSearchScreen
                    scope.launch {
                        searchLoading = true
                        when (val result = container.profile.search(searchQuery, me.id)) {
                            is ApiResult.Ok -> searchResults = result.value
                            is ApiResult.Err -> {
                                searchResults = org.wepo2021.office.core.model.WeSearchResults()
                                WeToast.error(
                                    result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) },
                                )
                            }
                        }
                        searchLoading = false
                    }
                },
                onBack = { navController.popBackStack() },
                onOpenUser = { navController.weNavigate(UserDetailRoute(it.id)) },
                onOpenMessage = { navController.weNavigate(ChatRoute(it.conversationId, it.id)) },
                onOpenAnnouncement = { navController.weNavigate(AnnouncementDetailRoute(it)) },
                onOpenApproval = { navController.weNavigate(ApprovalDetailRoute(it)) },
                onOpenFile = { openSearchFile(it) },
                onOpenDocument = { navController.weNavigate(DocumentsRoute(it.id)) },
            )
        }

        composable<ShareTargetRoute> {
            ShareTargetScreen(
                container = container,
                bootstrap = bootstrap,
                meId = me.id,
                onClose = { navController.popBackStack() },
                onSent = { convId ->
                    navController.popBackStack()
                    navController.weNavigate(ChatRoute(convId))
                },
            )
        }
    }

    // 云盘「分享到聊天」：选择会话后把文件作为附件发送
    driveShareTarget?.let { item ->
        WeSheet(
            onDismiss = { driveShareTarget = null },
            title = if (zh) "分享到聊天" else "Share to chat",
            subtitle = item.name,
        ) {
            val targets = bootstrap.conversations.filterNot { it.isSystem }
            if (targets.isEmpty()) {
                WeText(
                    text = if (zh) "没有可分享的会话。" else "No chats available.",
                    style = WeTheme.type.caption1,
                    color = WeTheme.colors.ink2,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                targets.forEach { conv ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WeRadius.r8))
                            .pressable(onClick = {
                                val target = conv
                                driveShareTarget = null
                                startTransfer(
                                    title = if (zh) "正在分享到「${target.name}」" else "Sharing to ${target.name}",
                                    detail = item.name,
                                    cancelLabel = if (zh) "取消" else "Cancel",
                                    onCancelled = { WeToast.info(if (zh) "已取消分享" else "Share cancelled") },
                                ) { handle ->
                                    val file = downloadDriveToCache(item) { p ->
                                        if (p >= 0f) handle.update(p * 0.4f, item.name)
                                    }
                                    if (file == null) {
                                        WeToast.error(if (zh) "文件下载失败，请检查网络" else "Download failed")
                                        return@startTransfer
                                    }
                                    handle.update(0.4f, item.name)
                                    val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                                    if (bytes.size > 24 * 1024 * 1024) {
                                        WeToast.error(if (zh) "文件超过 24MB，暂不支持直接发送到聊天" else "File is over 24MB")
                                        return@startTransfer
                                    }
                                    val mime = item.mime?.takeIf { it.isNotBlank() } ?: WeMediaFiles.mimeOf(item.name)
                                    val dataUrl = "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                                    val thumb = if (mime.startsWith("video/")) {
                                        withContext(Dispatchers.IO) { WeVideoThumbs.dataUrlFromFile(file) }
                                    } else {
                                        null
                                    }
                                    val result = container.workspace.sendAttachment(
                                        conversationId = target.id,
                                        name = item.name,
                                        mime = mime,
                                        dataUrl = dataUrl,
                                        isImage = mime.startsWith("image/"),
                                        size = bytes.size.toLong(),
                                        thumbDataUrl = thumb,
                                        onProgress = { p ->
                                            if (p >= 0f) handle.update((0.4f + p * 0.6f).coerceIn(0f, 1f), null)
                                        },
                                    )
                                    when (result) {
                                        is ApiResult.Ok -> {
                                            handle.update(1f)
                                            WeToast.success(
                                                if (zh) "已分享到「${target.name}」" else "Shared to ${target.name}",
                                            )
                                        }
                                        is ApiResult.Err -> WeToast.error(
                                            if (zh) "分享失败：${result.error.serverMessage.orEmpty().ifBlank { "请稍后重试" }}" else "Share failed",
                                        )
                                    }
                                }
                            })
                            .padding(horizontal = 4.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeAvatar(name = conv.name, size = 34.dp, url = conv.avatarUrl)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            WeText(text = conv.name, style = WeTheme.type.callout, color = WeTheme.colors.ink)
                            groupBadge(conv)?.let {
                                WeText(text = it, style = WeTheme.type.caption2, color = WeTheme.colors.ink3)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    // 云盘「直链」：展示公开下载地址并复制
    driveLocalLink?.let { link ->
        WeDialog(
            title = if (zh) "下载直链" else "Direct link",
            message = (if (driveLinkName.isNotBlank()) "「$driveLinkName」\n" else "") + link,
            confirmText = if (zh) "复制链接" else "Copy",
            dismissText = if (zh) "关闭" else "Close",
            onConfirm = {
                val copied = runCatching {
                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("link", link))
                    clipboard != null
                }.getOrDefault(false)
                if (copied) {
                    WeToast.success(if (zh) "直链已复制，可直接发给他人下载" else "Link copied")
                    driveLocalLink = null
                } else {
                    WeToast.error(if (zh) "复制失败，请长按链接手动复制" else "Copy failed")
                }
            },
            onDismiss = { driveLocalLink = null },
        )
    }

    // 我的：更换背景（矩形裁切后上传为个人资料封面）
    pendingCover?.let { uri ->
        ImageCropDialog(
            uri = uri,
            shape = CropShape.Rect,
            onCancel = { pendingCover = null },
            onCropped = { bitmap ->
                pendingCover = null
                coverBusy = true
                scope.launch {
                    val handle = ProgressHub.start(
                        if (zh) "正在更新背景" else "Updating cover",
                        null,
                        null,
                    )
                    try {
                        val dataUrl = withContext(Dispatchers.Default) { bitmapToJpegDataUrl(bitmap, 86) }
                        when (val result = container.profile.updateProfile(coverDataUrl = dataUrl)) {
                            is ApiResult.Ok -> {
                                // 封面地址可能不变（服务端按用户 id 提供），清掉旧封面缓存让界面立即刷新
                                org.wepo2021.office.designsystem.material.WeImageLoader.evict(me.coverUrl)
                                org.wepo2021.office.designsystem.material.WeImageLoader.evict(result.value.coverUrl)
                                WeToast.success(if (zh) "背景已更新" else "Cover updated")
                            }
                            is ApiResult.Err -> WeToast.error(
                                result.error.serverMessage.orEmpty().ifBlank { strings.errorText(result.error.kind.name) },
                            )
                        }
                    } finally {
                        handle.dismiss()
                        coverBusy = false
                    }
                }
            },
        )
    }
}

/** 群成员：全员群=全体在职成员，部门群=同部门成员，普通群=memberIds + 群主。 */
private fun groupMembersOf(conversation: WeConversation?, users: List<WeUser>): List<WeUser> {
    if (conversation == null) return emptyList()
    val active = users.filter { it.role != "bot" }
    return when {
        conversation.allHands -> active
        !conversation.departmentId.isNullOrBlank() -> active.filter { it.deptId == conversation.departmentId }
        else -> {
            val ids = (conversation.memberIds + listOfNotNull(conversation.ownerId)).toSet()
            active.filter { it.id in ids }
        }
    }
}

@Composable
private fun ChatHost(
    container: AppContainer,
    conversationId: String,
    meId: String,
    onBack: () -> Unit,
    onOpenUser: (String) -> Unit,
    /** 点击我方头像：进入自己的主页（只读资料页，隐藏对他人操作，返回回到聊天）。 */
    onOpenMe: () -> Unit = {},
    onOpenMedia: (WeMessage) -> Unit = {},
    /** 链接卡片 / 文本链接：交给内置网页路由在 App 内直接打开。 */
    onOpenLink: (String) -> Unit = {},
    onOpenGroupManage: () -> Unit = {},
    onOpenGroupMembers: () -> Unit = {},
    onVoiceCall: () -> Unit = {},
    onVideoCall: () -> Unit = {},
    highlightMessageId: String? = null,
    showBack: Boolean = true,
    embedded: Boolean = false,
) {
    // 按会话 ID 分组：横屏双栏切换会话时，聊天页的已读标记（open）、回到最底部、语音播放等状态
    // 必须随会话重建，否则切换到新会话不会触发 open()/markRead() 与初始滚动。
    key(conversationId) {
        ChatHostBody(
            container = container,
            conversationId = conversationId,
            meId = meId,
            onBack = onBack,
            onOpenUser = onOpenUser,
            onOpenMe = onOpenMe,
            onOpenMedia = onOpenMedia,
            onOpenLink = onOpenLink,
            onOpenGroupManage = onOpenGroupManage,
            onOpenGroupMembers = onOpenGroupMembers,
            onVoiceCall = onVoiceCall,
            onVideoCall = onVideoCall,
            highlightMessageId = highlightMessageId,
            showBack = showBack,
            embedded = embedded,
        )
    }
}

@Composable
private fun ChatHostBody(
    container: AppContainer,
    conversationId: String,
    meId: String,
    onBack: () -> Unit,
    onOpenUser: (String) -> Unit,
    onOpenMe: () -> Unit = {},
    onOpenMedia: (WeMessage) -> Unit = {},
    onOpenLink: (String) -> Unit = {},
    onOpenGroupManage: () -> Unit = {},
    onOpenGroupMembers: () -> Unit = {},
    onVoiceCall: () -> Unit = {},
    onVideoCall: () -> Unit = {},
    highlightMessageId: String? = null,
    showBack: Boolean = true,
    embedded: Boolean = false,
) {
    if (conversationId.isBlank()) {
        WeEmptyState(title = "—", hint = null)
        return
    }
    val viewModel: ChatViewModel = viewModel(
        key = conversationId,
        factory = ChatViewModel.factory(container.workspace, conversationId),
    )
    // 聊天页按需订阅：其他会话的新消息/未读变化不会触发本页重组，
    // 避免正在聊天或滚动消息时因整棵 bootstrap 变化导致整页重组掉帧。
    val workspaceBootstrap = container.workspace.bootstrap
    val liveConversation by remember(container, conversationId) {
        workspaceBootstrap
            .map { b -> b.conversations.firstOrNull { it.id == conversationId } }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = container.workspace.conversation(conversationId))
    val liveUsers by remember(container) {
        workspaceBootstrap.map { it.users }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = workspaceBootstrap.value.users)
    val liveMe by remember(container) {
        workspaceBootstrap.map { it.me }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = workspaceBootstrap.value.me)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val zh = LocalStrings.current === ZhStrings
    // 聊天里的所有文件（含图片、视频、语音）都支持调用系统分享
    fun shareMessage(message: WeMessage) {
        val url = message.mediaUrl
        if (!url.isNullOrBlank()) {
            scope.launch {
                val fallbackName = when (message.type) {
                    "image" -> "wepo-image-${message.id}.jpg"
                    "video" -> "wepo-video-${message.id}.mp4"
                    "voice" -> "wepo-voice-${message.id}.m4a"
                    else -> "wepo-file-${message.id}"
                }
                val name = message.fileName?.takeIf { it.isNotBlank() } ?: fallbackName
                val file = WeMediaCache.fileFor(context, url, name)
                if (!file.exists() || file.length() == 0L) {
                    val handle = ProgressHub.start(
                        title = if (zh) "正在准备分享" else "Preparing to share",
                        detail = name,
                        fraction = 0f,
                    )
                    val ok = container.workspace.downloadMedia(url, file) { p ->
                        if (p >= 0f) handle.update(p, name)
                    }
                    handle.dismiss()
                    if (!ok) {
                        WeToast.error(if (zh) "文件下载失败，请检查网络" else "Download failed")
                        return@launch
                    }
                }
                val fallbackMime = when (message.type) {
                    "image" -> "image/jpeg"
                    "video" -> "video/mp4"
                    "voice" -> "audio/mp4"
                    else -> "application/octet-stream"
                }
                val mime = WeMediaFiles.mimeOf(name, fallbackMime)
                if (WeMediaFiles.shareFile(context, file, mime, name)) {
                    WeToast.success(if (zh) "已打开系统分享面板" else "Share sheet opened")
                } else {
                    WeToast.error(if (zh) "没有可用的分享应用" else "No app to share")
                }
            }
        } else {
            val text = message.plaintext ?: message.content
            if (text.isNotBlank()) {
                if (WeMediaFiles.shareText(context, text)) {
                    WeToast.success(if (zh) "已打开系统分享面板" else "Share sheet opened")
                } else {
                    WeToast.error(if (zh) "没有可用的分享应用" else "No app to share")
                }
            } else {
                WeToast.error(if (zh) "这条消息暂不支持分享" else "This message can't be shared")
            }
        }
    }
    var attaching by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<android.media.MediaRecorder?>(null) }
    var recordFile by remember { mutableStateOf<java.io.File?>(null) }
    var recordStartedAt by remember { mutableStateOf(0L) }

    fun startRecording() {
        if (recording) return
        val file = java.io.File(context.cacheDir, "voice-${System.currentTimeMillis()}.m4a")
        val created = runCatching {
            // 语音消息音质升级：48kHz 采样 + 128kbps AAC，人声更清晰饱满（仍为单声道语音，体积可控）
            val recorder = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                android.media.MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                android.media.MediaRecorder()
            }
            recorder.apply {
                setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
                setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128_000)
                setAudioSamplingRate(48_000)
                setAudioChannels(1)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
        }.getOrNull()
        if (created == null) {
            WeToast.error("无法开始录音，请检查麦克风权限后重试")
            return
        }
        recorder = created
        recordFile = file
        recordStartedAt = System.currentTimeMillis()
        recording = true
    }

    /** 松手发送（send=true）或上滑取消（send=false，直接丢弃录音文件，不发送）。 */
    fun stopRecording(send: Boolean = true) {
        val active = recorder ?: return
        recording = false
        runCatching { active.stop() }
        runCatching { active.release() }
        recorder = null
        val file = recordFile ?: return
        recordFile = null
        if (!send) {
            runCatching { file.delete() }
            return
        }
        val elapsed = System.currentTimeMillis() - recordStartedAt
        if (elapsed < 600L || !file.exists() || file.length() == 0L) {
            runCatching { file.delete() }
            WeToast.error("说话时间太短")
            return
        }
        val duration = (elapsed / 1000).toInt().coerceAtLeast(1)
        scope.launch {
            attaching = true
            val name = "voice-$duration.m4a"
            val handle = ProgressHub.start("正在发送语音", name, 0f)
            try {
                val bytes = withContext(Dispatchers.IO) {
                    if (file.exists() && file.length() > 0) file.readBytes() else null
                }
                if (bytes == null) {
                    WeToast.error("读取录音失败，请重试")
                } else if (bytes.size > MAX_UPLOAD_BYTES) {
                    WeToast.error("语音超过 24MB，未发送")
                } else {
                    val dataUrl = "data:audio/mp4;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                    handle.update(0f, name)
                    val result = container.workspace.sendAttachment(
                        conversationId = conversationId,
                        name = name,
                        mime = "audio/mp4",
                        dataUrl = dataUrl,
                        isImage = false,
                        size = bytes.size.toLong(),
                        durationSeconds = duration,
                        onProgress = { p -> if (p >= 0f) handle.update(p, name) },
                    )
                    when (result) {
                        is ApiResult.Ok -> {
                            handle.update(1f, name)
                            WeToast.success("语音已发送")
                        }
                        is ApiResult.Err -> WeToast.error(
                            "语音发送失败：" + result.error.serverMessage.orEmpty().ifBlank { "请重试" },
                        )
                    }
                }
            } finally {
                handle.dismiss()
                runCatching { file.delete() }
                attaching = false
            }
        }
    }

    val audioPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            WeToast.info("麦克风已授权，请重新按住说话")
        } else {
            WeToast.error("未授权麦克风，无法发送语音")
        }
    }

    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.release() }
            recorder = null
        }
    }

    // 翻译目标语言跟随 App 设置语言：中文界面为 zh，英文界面为 en（由源语言自动翻译为目标语言）
    val languageTarget = if (LocalStrings.current === ZhStrings) "zh" else "en"

    var uploading by remember { mutableStateOf(false) }

    /** 内置选择器返回的照片/视频列表：按选择顺序逐条上传并发送，支持一次发送多张照片和多个视频。 */
    fun uploadPicked(items: List<PickedMedia>) {
        if (items.isEmpty()) return
        scope.launch {
            attaching = true
            uploading = true
            var sent = 0
            var failed = 0
            var lastError: String? = null
            val handle = ProgressHub.start(
                title = if (items.size > 1) "正在发送 ${items.size} 个附件" else "正在发送附件",
                detail = items.first().name,
                fraction = 0f,
            )
            try {
                items.forEachIndexed { index, media ->
                    handle.update(
                        (index.toFloat() / items.size).coerceIn(0f, 1f),
                        "正在读取「${media.name}」",
                        "${index + 1}/${items.size}",
                    )
                    val mime = media.mime.ifBlank {
                        context.contentResolver.getType(media.uri)
                            ?: if (media.isVideo) "video/mp4" else "image/jpeg"
                    }
                    val prepared = withContext(Dispatchers.IO) {
                        val payload = readAsDataUrl(context, media.uri) ?: return@withContext null
                        val thumb = if (mime.startsWith("video/")) WeVideoThumbs.dataUrlFromUri(context, media.uri) else null
                        payload to thumb
                    }
                    if (prepared == null) {
                        failed += 1
                        lastError = "读取「${media.name}」失败"
                        return@forEachIndexed
                    }
                    val payload = prepared.first
                    if (payload.second > MAX_UPLOAD_BYTES) {
                        failed += 1
                        lastError = "「${media.name}」超过 24MB"
                        return@forEachIndexed
                    }
                    handle.update(
                        (index.toFloat() / items.size).coerceIn(0f, 1f),
                        "正在上传「${payload.first}」",
                        "${index + 1}/${items.size}",
                    )
                    val result = container.workspace.sendAttachment(
                        conversationId = conversationId,
                        name = payload.first,
                        mime = mime,
                        dataUrl = payload.third,
                        isImage = mime.startsWith("image/"),
                        size = payload.second,
                        onProgress = { p ->
                            if (p >= 0f) {
                                handle.update(
                                    ((index + p) / items.size).coerceIn(0f, 1f),
                                    null,
                                    "${index + 1}/${items.size}",
                                )
                            }
                        },
                        thumbDataUrl = prepared.second,
                    )
                    if (result is ApiResult.Ok) {
                        sent += 1
                    } else {
                        failed += 1
                        lastError = (result as ApiResult.Err).error.serverMessage.orEmpty().ifBlank { "发送失败" }
                    }
                }
                if (sent > 0) handle.update(1f)
            } finally {
                handle.dismiss()
                uploading = false
                attaching = false
            }
            when {
                sent == 0 -> WeToast.error(
                    if (zh) "发送失败" + (lastError?.let { "：$it" } ?: "，请重试") else "Send failed" + (lastError?.let { ": $it" } ?: ""),
                )
                failed == 0 -> WeToast.success(
                    if (items.size == 1) (if (zh) "已发送「${items.first().name}」" else "Sent ${items.first().name}")
                    else (if (zh) "已发送 $sent 个附件" else "Sent $sent files"),
                )
                else -> WeToast.error(
                    if (zh) "已发送 $sent 个，$failed 个未发送" + (lastError?.let { "：$it" } ?: "")
                    else "Sent $sent, $failed failed",
                )
            }
        }
    }

    fun uploadUri(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            attaching = true
            uploading = true
            val handle = ProgressHub.start("正在发送文件", null, 0f)
            try {
                val payload = withContext(Dispatchers.IO) { readAsDataUrl(context, uri) }
                if (payload == null) {
                    WeToast.error("读取文件失败，请重新选择")
                    return@launch
                }
                if (payload.second > MAX_UPLOAD_BYTES) {
                    WeToast.error("附件超过 24MB，请压缩后再发送")
                    return@launch
                }
                val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                val thumb = if (mime.startsWith("video/")) {
                    withContext(Dispatchers.IO) { WeVideoThumbs.dataUrlFromUri(context, uri) }
                } else {
                    null
                }
                handle.update(0f, payload.first)
                val result = container.workspace.sendAttachment(
                    conversationId = conversationId,
                    name = payload.first,
                    mime = mime,
                    dataUrl = payload.third,
                    isImage = mime.startsWith("image/"),
                    size = payload.second,
                    onProgress = { p -> if (p >= 0f) handle.update(p, payload.first) },
                    thumbDataUrl = thumb,
                )
                when (result) {
                    is ApiResult.Ok -> {
                        handle.update(1f, payload.first)
                        WeToast.success("已发送「${payload.first}」")
                    }
                    is ApiResult.Err -> WeToast.error(
                        "发送失败：" + result.error.serverMessage.orEmpty().ifBlank { "请稍后重试" },
                    )
                }
            } finally {
                handle.dismiss()
                uploading = false
                attaching = false
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uploadUri(uri) }
    var pickerOpen by remember { mutableStateOf(false) }
    var pickerTab by remember { mutableStateOf("all") }
    // 打开内置相册选择器 / 多附件发送进度时，隐藏全局横幅与悬浮挂件，避免遮挡选择器顶部「取消 / 完成」
    val suppressHotChrome = LocalHotOverlaySuppressor.current
    DisposableEffect(pickerOpen, uploading) {
        val hide = pickerOpen || uploading
        suppressHotChrome(hide)
        onDispose { suppressHotChrome(false) }
    }
    // 发起通话前先拿到麦克风/摄像头运行时权限，WebView 内 getUserMedia 才能成功
    var pendingCallMode by remember { mutableStateOf<String?>(null) }
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val mode = pendingCallMode
        pendingCallMode = null
        if (result.values.all { it }) {
            if (mode == "audio") onVoiceCall() else onVideoCall()
        } else {
            WeToast.error("需要麦克风/摄像头权限才能通话")
        }
    }
    fun requestCall(mode: String) {
        val perms = if (mode == "video") {
            arrayOf(android.Manifest.permission.RECORD_AUDIO, android.Manifest.permission.CAMERA)
        } else {
            arrayOf(android.Manifest.permission.RECORD_AUDIO)
        }
        val allGranted = perms.all {
            androidx.core.content.ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (allGranted) {
            if (mode == "audio") onVoiceCall() else onVideoCall()
        } else {
            pendingCallMode = mode
            callPermission.launch(perms)
        }
    }
    var highlightConsumed by remember(highlightMessageId) { mutableStateOf(false) }
    val liveUserId = liveConversation?.peerId
    val livePeer = liveUserId?.let { pid -> liveUsers.firstOrNull { it.id == pid } }
    // 头像/姓名映射按内容去重：在线状态翻转不会让映射变化，也不会触发聊天页重组
    val avatarById by remember(container) {
        workspaceBootstrap
            .map { b ->
                HashMap<String, String?>(b.users.size + 1).apply {
                    b.users.forEach { put(it.id, it.avatarUrl) }
                    b.me?.let { put(it.id, it.avatarUrl) }
                }
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = HashMap<String, String?>(liveUsers.size + 1).apply {
            liveUsers.forEach { put(it.id, it.avatarUrl) }
            liveMe?.let { put(it.id, it.avatarUrl) }
        },
    )
    val avatarOf: (String) -> String? = remember(avatarById) { { id -> avatarById[id] } }
    // 服务端消息体不带 senderName：按用户表解析发送者姓名，供撤回提示、引用预览、气泡署名使用
    val nameById by remember(container) {
        workspaceBootstrap
            .map { b ->
                HashMap<String, String>(b.users.size + 1).apply {
                    b.users.forEach { put(it.id, it.name) }
                    b.me?.let { put(it.id, it.name) }
                }
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = HashMap<String, String>(liveUsers.size + 1).apply {
            liveUsers.forEach { put(it.id, it.name) }
            liveMe?.let { put(it.id, it.name) }
        },
    )
    val userNameOf: (String) -> String = remember(nameById) { { id -> nameById[id].orEmpty() } }
    // 转发目标只看会话 id/名称/群类型/头像：未读与预览变化不重建列表，避免其他会话来消息时聊天页重组
    val forwardTargets by remember(container, conversationId) {
        workspaceBootstrap
            .map { b -> b.conversations.filter { it.id != conversationId } }
            .distinctUntilChanged { old, new ->
                old.size == new.size && old.indices.all { i ->
                    val a = old[i]
                    val b = new[i]
                    a.id == b.id && a.name == b.name && a.isGroup == b.isGroup && a.avatarUrl == b.avatarUrl
                }
            }
    }.collectAsStateWithLifecycle(
        initialValue = workspaceBootstrap.value.conversations.filter { it.id != conversationId },
    )
    val chatMembers = remember(liveConversation, liveUsers) {
        groupMembersOf(liveConversation, liveUsers)
    }
    val typingText by viewModel.typingText.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
        ChatScreen(
            viewModel = viewModel,
            conversation = liveConversation ?: container.workspace.conversation(conversationId),
            myUserId = meId,
            conversationId = conversationId,
            userNameOf = userNameOf,
            onBack = onBack,
            showBack = showBack,
            embedded = embedded,
            onOpenUser = onOpenUser,
            onOpenMe = onOpenMe,
            onSendDing = { text, done ->
                scope.launch {
                    when (val result = container.workspace.sendDing(conversationId, text)) {
                        is ApiResult.Ok -> {
                            done(true)
                            WeToast.success("DING 已发送")
                        }
                        is ApiResult.Err -> {
                            done(false)
                            WeToast.error("DING 发送失败：" + result.error.serverMessage.orEmpty().ifBlank { "请稍后重试" })
                        }
                    }
                }
            },
            typingText = typingText,
            onPickImage = { pickerTab = "image"; pickerOpen = true },
            onPickVideo = { pickerTab = "video"; pickerOpen = true },
            onPickFile = { filePicker.launch(arrayOf("*/*")) },
            onVoiceCall = { requestCall("audio") },
            onVideoCall = { requestCall("video") },
            attaching = attaching,
            recording = recording,
            onVoiceStart = {
                if (!recording) {
                    if (androidx.core.content.ContextCompat.checkSelfPermission(
                            context,
                            android.Manifest.permission.RECORD_AUDIO,
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        startRecording()
                    } else {
                        audioPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                    }
                }
            },
            onVoiceRelease = { send -> if (recording) stopRecording(send) },
            onOpenMedia = onOpenMedia,
            onOpenLink = onOpenLink,
            onOpenGroupManage = onOpenGroupManage,
            onOpenGroupMembers = onOpenGroupMembers,
            onSystemShare = { message -> shareMessage(message) },
            onTranslate = { viewModel.translate(it, languageTarget) },
            translations = viewModel.translations,
            avatarOf = avatarOf,
            forwardTargets = forwardTargets,
            members = chatMembers,
            peerUser = livePeer,
            myUser = liveMe,
            isPlatformAdmin = liveMe?.isAdmin == true,
            highlightMessageId = if (highlightConsumed) null else highlightMessageId,
            onHighlightConsumed = { highlightConsumed = true },
            loadVideoCover = { message ->
                val url = message.mediaUrl.orEmpty()
                if (url.isBlank()) {
                    null
                } else {
                    withContext(Dispatchers.IO) {
                        val cachedVideo = WeMediaCache.fileFor(
                            context,
                            url,
                            message.fileName?.takeIf { it.isNotBlank() } ?: "wepo-video-${message.id}.mp4",
                        )
                        WeVideoThumbs.loadOrCreate(
                            context = context.applicationContext,
                            url = url,
                            metaThumb = message.meta?.str("thumb"),
                            cachedVideoFile = cachedVideo,
                            download = { dest -> container.workspace.downloadMedia(url, dest) },
                        )?.asImageBitmap()
                    }
                }
            },
        )

        // 内置相册选择器：单选/多选、照片+视频混合多选、多附件依次发送
        if (pickerOpen) {
            MediaPickerOverlay(
                initialTab = pickerTab,
                maxCount = 9,
                onDismiss = { pickerOpen = false },
                onPicked = { list ->
                    pickerOpen = false
                    uploadPicked(list)
                },
            )
        }

    }

}

private const val MAX_UPLOAD_BYTES = 24L * 1024 * 1024

/** 消息类型 → 预览器类型：图片/视频/语音以外，按附件文件名判断音频、PDF、Office、文本等。 */
private fun mediaKind(message: WeMessage): String = when (message.type) {
    "image" -> "image"
    "video" -> "video"
    "voice" -> "voice"
    else -> fileKindOf(null, message.fileName.orEmpty()).let { kind ->
        if (kind == "image" || kind == "video") "file" else kind
    }
}

/** 根据 MIME 与文件名后缀判断应用内预览类型（视频 / 音频 / PDF / Office / 文本等）。 */
internal fun fileKindOf(mime: String?, name: String): String {
    val m = mime.orEmpty().trim().lowercase()
    val ext = name.substringAfterLast('.', "").trim().lowercase()
    return when {
        m.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif") -> "image"
        m.startsWith("video/") || ext in setOf("mp4", "mov", "m4v", "mkv", "webm", "avi", "3gp", "flv", "wmv", "mpeg", "mpg") -> "video"
        m.startsWith("audio/") || ext in setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "amr", "wma", "mid", "midi") -> "audio"
        m == "application/pdf" || ext == "pdf" -> "pdf"
        m.contains("wordprocessingml") || ext == "docx" -> "docx"
        m.contains("spreadsheetml") || ext == "xlsx" -> "xlsx"
        m.contains("presentationml") || ext == "pptx" -> "pptx"
        ext in setOf("doc", "xls", "ppt") ||
            m in setOf("application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint") -> "office-legacy"
        m.startsWith("text/") ||
            m in setOf(
                "application/json", "application/xml", "application/javascript", "application/x-javascript",
                "application/x-yaml", "application/x-sh",
            ) ||
            ext in setOf(
                "txt", "md", "markdown", "csv", "tsv", "json", "xml", "log", "yml", "yaml", "ini", "conf", "cfg",
                "java", "kt", "js", "ts", "tsx", "jsx", "html", "htm", "css", "py", "sh", "sql", "bat", "properties",
            ) -> "text"
        else -> "file"
    }
}

/** 读取选中的文件为 data URL，超过上限也先读出来交给上层判断大小。 */
private fun readAsDataUrl(context: android.content.Context, uri: Uri): Triple<String, Long, String>? {
    val resolver = context.contentResolver
    var name = "file"
    var size = 0L
    resolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (cursor.moveToFirst()) {
            if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
            if (sizeIndex >= 0) size = cursor.getLong(sizeIndex)
        }
    }
    val mime = resolver.getType(uri) ?: "application/octet-stream"
    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    if (size <= 0) size = bytes.size.toLong()
    val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
    return Triple(name, size, "data:$mime;base64,$base64")
}

private fun isIgnoringBattery(context: android.content.Context): Boolean {
    val manager = context.getSystemService(PowerManager::class.java) ?: return false
    return runCatching { manager.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
}

/** 电池优化白名单：先直接申请本应用，失败再退到系统列表页。 */
private fun openBatteryWhitelist(context: android.content.Context) {
    val direct = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}"),
    )
    if (runCatching { context.startActivity(direct) }.isSuccess) return
    runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
}

private fun openNotificationSettings(context: android.content.Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    runCatching { context.startActivity(intent) }
}

/** Android 14 起全屏 Intent 需要单独授权，否则 DING 只以横幅通知出现。 */
private fun openFullScreenIntentSettings(context: android.content.Context) {
    if (Build.VERSION.SDK_INT >= 34) {
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
            Uri.parse("package:${context.packageName}"),
        )
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
    openNotificationSettings(context)
}

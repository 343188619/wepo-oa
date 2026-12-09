package com.wepo.oa

import com.wepo.oa.ui.Text

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wepo.oa.data.AppState
import com.wepo.oa.data.Announcement
import com.wepo.oa.data.IncomingCall
import com.wepo.oa.data.Route
import com.wepo.oa.ui.AdaptiveMasterDetail
import com.wepo.oa.ui.AdaptiveContent
import com.wepo.oa.ui.EmptyDetailPlaceholder
import com.wepo.oa.ui.FriendCountBadge
import com.wepo.oa.ui.FriendRequestAlertLayer
import com.wepo.oa.ui.GlobalFeedbackLayer
import com.wepo.oa.ui.WindowClass
import com.wepo.oa.ui.rememberWindowClass
import com.wepo.oa.ui.AdminScreen
import com.wepo.oa.ui.AccelScreen
import com.wepo.oa.ui.AnnouncementsScreen
import com.wepo.oa.ui.Avatar
import com.wepo.oa.ui.ApprovalsScreen
import com.wepo.oa.ui.AttendanceScreen
import com.wepo.oa.ui.CalendarScreen
import com.wepo.oa.ui.ChatListScreen
import com.wepo.oa.ui.IncomingShareScreen
import com.wepo.oa.ui.ChatScreen
import com.wepo.oa.ui.ContactsScreen
import com.wepo.oa.ui.DingAlertLayer
import com.wepo.oa.ui.DocumentsScreen
import com.wepo.oa.ui.FrozenAccountOverlay
import com.wepo.oa.ui.DriveScreen
import com.wepo.oa.ui.HrScreen
import com.wepo.oa.ui.KeepAliveGuide
import com.wepo.oa.ui.LoginScreen
import com.wepo.oa.ui.MeScreen
import com.wepo.oa.ui.MeetingRoomScreen
import com.wepo.oa.ui.MeetingsScreen
import com.wepo.oa.ui.MomentsScreen
import com.wepo.oa.ui.NewChatScreen
import com.wepo.oa.ui.NotificationsScreen
import com.wepo.oa.ui.ProfileScreen
import com.wepo.oa.ui.RtcWebViewScreen
import com.wepo.oa.ui.CallWebViewScreen
import com.wepo.oa.ui.pressClickableNoRipple
import com.wepo.oa.ui.LocalWepoReduceMotion
import com.wepo.oa.ui.SearchScreen
import com.wepo.oa.ui.SettingsScreen
import com.wepo.oa.ui.ToolsScreen
import com.wepo.oa.ui.VideoScreen
import com.wepo.oa.ui.WorkbenchScreen
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.util.canInstallApk
import com.wepo.oa.util.fileSize
import com.wepo.oa.util.installApk
import com.wepo.oa.util.openInstallPermission
import kotlinx.coroutines.launch

@Composable
fun WepoApp(state: AppState) {
    if (!state.loggedIn) {
        Box(Modifier.fillMaxSize()) {
            LoginScreen(state)
            GlobalFeedbackLayer(state, modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter))
        }
        return
    }

    LaunchedEffect(state.loggedIn) {
        if (state.loggedIn) {
            state.ensureBackgroundWatch()
            if (state.boot == null) state.refresh(silent = false)
            state.connectSocket()
            state.checkUpdate()
        }
    }

    if (state.boot == null) {
        val bootTransition = rememberInfiniteTransition(label = "boot")
        val pulse by bootTransition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(900),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bootPulse"
        )
        Box(modifier = Modifier.fillMaxSize().background(Paper), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .graphicsLayer {
                            scaleX = pulse
                            scaleY = pulse
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher_foreground),
                        contentDescription = null,
                        modifier = Modifier.size(52.dp)
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text("正在同步维科办公", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
                if (state.bootError != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(state.bootError ?: "", fontSize = 11.sp, color = Danger)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "重试",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .border(1.dp, Line)
                            .pressClickableNoRipple { state.scope.launchRetry(state) }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                } else {
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.width(132.dp).height(2.dp),
                        color = Ink,
                        trackColor = Paper2
                    )
                }
            }
            GlobalFeedbackLayer(state, modifier = Modifier.align(Alignment.TopCenter))
        }
        return
    }

    val windowClass = rememberWindowClass()
    val reduceMotion = LocalWepoReduceMotion.current
    val saveableStateHolder = rememberSaveableStateHolder()
    var wideSelection by remember(state.tab) { mutableStateOf<String?>(null) }
    LaunchedEffect(state.routes.size) {
        if (state.routes.isNotEmpty()) wideSelection = null
    }
    BackHandler(enabled = windowClass == WindowClass.Expanded && state.routes.isEmpty() && wideSelection != null) {
        wideSelection = null
    }
    BackHandler(enabled = state.routes.isNotEmpty()) {
        state.pop()
    }

    val showRail = windowClass == WindowClass.Expanded && state.routes.isEmpty()
    val showDock = state.routes.isEmpty() && windowClass != WindowClass.Expanded
    var dockMoreOpen by remember { mutableStateOf(false) }
    LaunchedEffect(state.tab, state.routes.size) { dockMoreOpen = false }
    BackHandler(enabled = dockMoreOpen) { dockMoreOpen = false }
    if (state.incomingShare.isNotEmpty()) {
        IncomingShareScreen(state)
        FrozenAccountOverlay(state)
        return
    }
    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = Paper
    ) { padding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (showRail) {
                NavigationRail(state)
                Box(Modifier.width(1.dp).fillMaxHeight().background(Line))
            }
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            AnimatedContent(
                targetState = state.routes.lastOrNull(),
                transitionSpec = {
                    if (reduceMotion) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        val forward = (targetState?.depth ?: 0) >= (initialState?.depth ?: 0)
                        (fadeIn(tween(250)) + slideInHorizontally(tween(320)) {
                            if (forward) it / 12 else -it / 12
                        }) togetherWith (fadeOut(tween(160)) + slideOutHorizontally(tween(240)) {
                            if (forward) -it / 14 else it / 14
                        })
                    }
                },
                label = "route"
            ) { route ->
                val routeKey = route?.let { "route:${it.name}:${it.arg.orEmpty()}:${it.depth}" } ?: "tabs"
                CompositionLocalProvider(LocalDockInset provides if (showDock) 104.dp else 0.dp) {
                saveableStateHolder.SaveableStateProvider(routeKey) {
                if (route == null) {
                    when {
                        windowClass == WindowClass.Expanded && state.tab == 0 -> {
                            AdaptiveMasterDetail(
                                state = state,
                                showDetail = wideSelection != null,
                                master = { modifier ->
                                    Box(modifier) { ChatListScreen(state, onOpenConversation = { wideSelection = "chat:$it" }) }
                                },
                                detail = { modifier ->
                                    Box(modifier) {
                                        val selection = wideSelection
                                        if (selection?.startsWith("chat:") == true) {
                                            ChatScreen(state, selection.removePrefix("chat:"), embedded = true)
                                        } else {
                                            EmptyDetailPlaceholder("选择会话", "从左侧列表打开聊天")
                                        }
                                    }
                                }
                            )
                        }
                        windowClass == WindowClass.Expanded && state.tab == 1 -> {
                            AdaptiveMasterDetail(
                                state = state,
                                showDetail = wideSelection != null,
                                master = { modifier ->
                                    Box(modifier) { ContactsScreen(state, onOpenProfile = { wideSelection = "profile:$it" }) }
                                },
                                detail = { modifier ->
                                    Box(modifier) {
                                        val selection = wideSelection
                                        if (selection?.startsWith("profile:") == true) {
                                            ProfileScreen(state, selection.removePrefix("profile:"), embedded = true)
                                        } else {
                                            EmptyDetailPlaceholder("选择成员", "查看资料、部门与联系方式")
                                        }
                                    }
                                }
                            )
                        }
                        ((windowClass == WindowClass.Medium && state.tab in listOf(0, 1, 2, 5, 6)) ||
                            (windowClass == WindowClass.Expanded && state.tab in listOf(2, 5, 6))) -> {
                            AdaptiveContent { modifier ->
                                Box(modifier.fillMaxSize()) { TabHost(state) }
                            }
                        }
                        else -> TabHost(state)
                    }
                } else if (windowClass != WindowClass.Compact && route.name !in setOf("meeting", "rtc", "call", "chat", "profile")) {
                    AdaptiveContent { modifier ->
                        Box(modifier.fillMaxSize()) { RouteHost(state, route) }
                    }
                } else {
                    RouteHost(state, route)
                }
                }
                }
            }
            }
        }
    }

    if (showDock && dockMoreOpen) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x33000000))
                .clickable { dockMoreOpen = false }
        )
        DockMorePanel(
            state = state,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 104.dp),
            onDismiss = { dockMoreOpen = false }
        )
    }
    if (showDock) {
        BottomBar(
            state = state,
            moreOpen = dockMoreOpen,
            onMore = { dockMoreOpen = !dockMoreOpen },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
    UpdateOverlay(state)
    GlobalFeedbackLayer(
        state,
        modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter)
    )
    DingAlertLayer(state)
    AnnouncementGate(state)
    state.incomingCall?.let { call -> IncomingCallLayer(state, call) }
    state.friendRequestAlert?.let { request ->
        FriendRequestAlertLayer(
            state = state,
            request = request,
            onDismiss = { state.friendRequestAlert = null }
        )
    }
    KeepAliveGuide(state)
    FrozenAccountOverlay(state)
    }
}

private fun kotlinx.coroutines.CoroutineScope.launchRetry(state: AppState) {
    launch { state.refresh(silent = false) }
}

@Composable
private fun NavigationRail(state: AppState) {
    val tabs = listOf("消息", "通讯录", "工作台", "视频", "全球加速", "云盘", "我的")
    val railWidth = if (LocalConfiguration.current.screenWidthDp >= 1200) 120.dp else 108.dp
    Column(
        modifier = Modifier
            .width(railWidth)
            .fillMaxHeight()
            .background(Paper)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 14.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(42.dp)
        )
        Spacer(Modifier.height(22.dp))
        tabs.forEachIndexed { index, label ->
            val selected = state.tab == index
            val background by animateColorAsState(
                targetValue = when {
                    selected && index == 4 -> Acid
                    selected -> Paper2
                    else -> Paper
                },
                animationSpec = tween(200),
                label = "railBackground"
            )
            val textColor by animateColorAsState(
                targetValue = if (selected) Ink else Muted,
                animationSpec = tween(200),
                label = "railColor"
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .pressClickableNoRipple(pressScale = 0.96f) { state.tab = index }
                    .background(background)
                    .padding(vertical = 11.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.width(18.dp).height(3.dp).background(if (selected) Ink else Color.Transparent)
                )
                Spacer(Modifier.height(7.dp))
                Box(contentAlignment = Alignment.TopEnd) {
                    Icon(
                        imageVector = if (selected) dockTabs[index].filled else dockTabs[index].icon,
                        contentDescription = null,
                        tint = textColor,
                        modifier = Modifier.size(20.dp)
                    )
                    when (index) {
                        0 -> if (state.counts.messages > 0) {
                            Box(Modifier.offset(x = 10.dp, y = (-7).dp)) {
                                FriendCountBadge(state.counts.messages, noun = "条未读消息")
                            }
                        }
                        1 -> if (state.counts.friendRequests > 0) {
                            Box(Modifier.offset(x = 9.dp, y = (-7).dp)) {
                                FriendCountBadge(state.counts.friendRequests, noun = "条待处理好友申请")
                            }
                        }
                        2 -> if (state.counts.workbench > 0) {
                            Box(Modifier.offset(x = 10.dp, y = (-7).dp)) {
                                FriendCountBadge(state.counts.workbench, noun = "项办公待办")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = label,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = if (selected) FontWeight.Black else FontWeight.Medium,
                    color = textColor,
                    maxLines = 1
                )
            }
        }
    }
}

val LocalDockInset = staticCompositionLocalOf<Dp> { 0.dp }

private data class DockTab(val label: String, val icon: ImageVector, val filled: ImageVector)

private val dockTabs = listOf(
    DockTab("消息", Icons.Outlined.ChatBubbleOutline, Icons.Filled.ChatBubble),
    DockTab("通讯录", Icons.Outlined.PeopleOutline, Icons.Filled.People),
    DockTab("工作台", Icons.Outlined.GridView, Icons.Filled.GridView),
    DockTab("视频", Icons.Outlined.PlayCircleOutline, Icons.Filled.PlayCircle),
    DockTab("全球加速", Icons.Outlined.Bolt, Icons.Filled.Bolt),
    DockTab("云盘", Icons.Outlined.CloudQueue, Icons.Filled.Cloud),
    DockTab("我的", Icons.Outlined.PersonOutline, Icons.Filled.Person)
)

@Composable
private fun BottomBar(
    state: AppState,
    moreOpen: Boolean,
    onMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalWepoReduceMotion.current
    val dark = Paper.luminance() < 0.5f
    val shape = RoundedCornerShape(32.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 21.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .shadow(22.dp, shape, clip = false)
                .clip(shape)
                .background(if (dark) Color(0x6610161B) else Color(0x33FFFFFF))
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        if (dark) listOf(Color(0x40FFFFFF), Color(0x0DFFFFFF))
                        else listOf(Color(0xFFFFFFFF), Color(0x33FFFFFF))
                    ),
                    shape
                )
        ) {
            val dockWidth = maxWidth
            // 360dp 级手机也能容纳 7 个短标签；仅在极窄屏把云盘收入“更多”。
            val compactDock = dockWidth < 300.dp
            val visibleTabs = if (compactDock) {
                listOf(dockTabs[0], dockTabs[1], dockTabs[2], dockTabs[3], dockTabs[4], dockTabs[6])
            } else dockTabs
            val selectedIndex = visibleTabs.indexOfFirst { tab ->
                dockTabs.indexOf(tab) == state.tab
            }
            val moreSelected = compactDock && (moreOpen || selectedIndex < 0)
            val lensIndex = if (moreSelected) visibleTabs.size else selectedIndex.coerceAtLeast(0)
            val itemCount = visibleTabs.size + if (compactDock) 1 else 0
            val itemWidth = (dockWidth - 8.dp) / itemCount
            val lensWidth = itemWidth + 8.dp
            val lensTarget = itemWidth * lensIndex
            // 六项 + 更多在 360dp 下仍需保留可读文字与 44dp 左右触控区。
            val dockFontSize = when {
                dockWidth < 330.dp -> 8.sp
                compactDock -> 9.sp
                else -> 10.sp
            }
            val dockIconSize = if (compactDock) 22.dp else 26.dp
            val lensX by animateDpAsState(
                targetValue = lensTarget,
                animationSpec = if (reduceMotion) tween(0) else spring(dampingRatio = 0.74f, stiffness = 520f),
                label = "dockLens"
            )
            com.wepo.oa.ui.LiquidGlassPanel(
                dark = dark,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .background(Brush.verticalGradient(listOf(Color(0x18FFFFFF), Color.Transparent)))
            )
            Box(
                modifier = Modifier
                    .offset(x = lensX, y = 5.dp)
                    .width(lensWidth)
                    .height(54.dp)
                    .clip(RoundedCornerShape(27.dp))
                    .background(
                        if (dark) Acid.copy(alpha = 0.20f)
                        else Color(0xFFE1FAE8)
                    )
                    .border(
                        1.dp,
                        if (dark) Acid.copy(alpha = 0.30f) else Color(0x1F0D0D0D),
                        RoundedCornerShape(27.dp)
                    )
            )
            Row(modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                visibleTabs.forEach { tab ->
                    val index = dockTabs.indexOf(tab)
                    val selected = state.tab == index
                    val color by animateColorAsState(
                        targetValue = if (selected) Ink else Muted,
                        animationSpec = tween(180),
                        label = "dockColor"
                    )
                    val scale by animateFloatAsState(
                        targetValue = if (selected) 1.1f else 1f,
                        animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
                        label = "dockScale"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pressClickableNoRipple(pressScale = 0.94f) { state.tab = index },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = if (selected) tab.filled else tab.icon,
                                contentDescription = tab.label,
                                tint = color,
                                modifier = Modifier
                                    .size(dockIconSize)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                    }
                            )
                            when (index) {
                                0 -> if (state.counts.messages > 0) {
                                    Box(Modifier.offset(x = 11.dp, y = (-7).dp)) {
                                        FriendCountBadge(state.counts.messages, noun = "条未读消息")
                                    }
                                }
                                1 -> if (state.counts.friendRequests > 0) {
                                    Box(Modifier.offset(x = 10.dp, y = (-7).dp)) {
                                        FriendCountBadge(state.counts.friendRequests, noun = "条待处理好友申请")
                                    }
                                }
                                2 -> if (state.counts.workbench > 0) {
                                    Box(Modifier.offset(x = 11.dp, y = (-7).dp)) {
                                        FriendCountBadge(state.counts.workbench, noun = "项办公待办")
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            fontSize = dockFontSize,
                            lineHeight = 14.sp,
                            fontWeight = if (selected) FontWeight.Black else FontWeight.Medium,
                            color = color,
                            maxLines = 1,
                            letterSpacing = 0.sp
                        )
                    }
                }
                if (compactDock) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pressClickableNoRipple(pressScale = 0.94f, onClick = onMore),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = if (moreOpen || moreSelected) Icons.Filled.GridView else Icons.Outlined.GridView,
                                contentDescription = com.wepo.oa.ui.I18n.tr("更多功能"),
                                tint = if (moreSelected) Ink else Muted,
                                modifier = Modifier.size(dockIconSize)
                            )
                            if (state.counts.workbench > 0) {
                                Box(Modifier.offset(x = 11.dp, y = (-7).dp)) {
                                    FriendCountBadge(state.counts.workbench, noun = "项办公待办")
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "更多",
                            fontSize = dockFontSize,
                            lineHeight = 14.sp,
                            fontWeight = if (moreSelected) FontWeight.Black else FontWeight.Medium,
                            color = if (moreSelected) Ink else Muted,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DockMorePanel(state: AppState, modifier: Modifier = Modifier, onDismiss: () -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Panel.copy(alpha = 0.97f))
            .border(1.dp, Line, RoundedCornerShape(26.dp))
            .padding(16.dp)
    ) {
        Text("更多功能", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Ink)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(dockTabs[5]).forEach { tab ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 72.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Paper2)
                        .pressClickableNoRipple {
                            state.routes.clear()
                            state.tab = dockTabs.indexOf(tab)
                            onDismiss()
                        }
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(tab.filled, contentDescription = null, tint = Ink, modifier = Modifier.size(23.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(tab.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink)
                }
            }
        }
    }
}

@Composable
private fun TabHost(state: AppState) {
    val reduceMotion = LocalWepoReduceMotion.current
    val tabsStateHolder = rememberSaveableStateHolder()
    AnimatedContent(
        targetState = state.tab,
        transitionSpec = {
            if (reduceMotion) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                val forward = targetState >= initialState
                (fadeIn(tween(260)) + slideInHorizontally(tween(340)) {
                    if (forward) it / 14 else -it / 14
                }) togetherWith (fadeOut(tween(170)) + slideOutHorizontally(tween(240)) {
                    if (forward) -it / 16 else it / 16
                })
            }
        },
        label = "tab"
    ) { tab ->
        tabsStateHolder.SaveableStateProvider("tab:$tab") {
            when (tab) {
                0 -> ChatListScreen(state)
                1 -> ContactsScreen(state)
                2 -> WorkbenchScreen(state)
                3 -> VideoScreen(state)
                4 -> AccelScreen(state)
                5 -> DriveScreen(state)
                else -> MeScreen(state)
            }
        }
    }
}

@Composable
private fun RouteHost(state: AppState, route: Route) {
    when (route.name) {
        "chat" -> ChatScreen(state, route.arg.orEmpty())
        "moments" -> MomentsScreen(state)
        "attendance" -> AttendanceScreen(state)
        "approvals" -> ApprovalsScreen(state, route.arg)
        "documents" -> DocumentsScreen(state)
        "announcements" -> AnnouncementsScreen(state)
        "meetings" -> MeetingsScreen(state)
        "meeting" -> MeetingRoomScreen(state, route.arg.orEmpty())
        "rtc" -> RtcWebViewScreen(state, route.arg.orEmpty())
        "call" -> CallWebViewScreen(state, route.arg.orEmpty())
        "calendar" -> CalendarScreen(state)
        "hr" -> HrScreen(state)
        "tools" -> ToolsScreen(state)
        "admin" -> AdminScreen(state)
        "settings" -> SettingsScreen(state, route.arg?.toIntOrNull() ?: 0)
        "profile" -> ProfileScreen(state, route.arg.orEmpty())
        "search" -> SearchScreen(state)
        "new-chat" -> NewChatScreen(state)
        "notifications" -> NotificationsScreen(state)
        else -> ChatListScreen(state)
    }
}

@Composable
private fun UpdateOverlay(state: AppState) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val info = state.updateInfo ?: return
    if (state.updateDismissed) return
    val force = info.force || BuildConfig.VERSION_CODE < info.minSupportedVersionCode
    AlertDialog(
        onDismissRequest = {
            if (!force && !state.updateDownloading) {
                state.updateDismissed = true
            }
        },
        containerColor = Panel,
        shape = RoundedCornerShape(0.dp),
        title = {
            Column {
                Text(
                    text = if (force) "必须更新" else "发现新版本",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    color = Ink
                )
                Text(
                    text = "V${info.versionName} · ${fileSize(info.size)}",
                    fontSize = 11.sp,
                    color = Muted,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        text = {
            Column {
                Text(
                    text = info.notes.ifBlank { "修复已知问题，提升稳定性。" },
                    fontSize = 13.sp,
                    color = Ink,
                    lineHeight = 20.sp
                )
                if (state.updateDownloading) {
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { state.updateProgress },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = Ink,
                        trackColor = com.wepo.oa.ui.theme.Paper2
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "正在下载 ${(state.updateProgress * 100).toInt()}% · ${fileSize(state.updateDownloaded)} / ${fileSize(state.updateTotal)}" +
                            if (state.updateSpeed > 0) " · ${fileSize(state.updateSpeed)}/s" else "",
                        fontSize = 11.sp,
                        color = Muted
                    )
                }
                if (state.updateError != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(state.updateError ?: "", fontSize = 11.sp, color = Danger)
                }
                if (state.updateVerifying) {
                    Spacer(Modifier.height(10.dp))
                    Text("正在校验 APK 大小与 SHA-256…", fontSize = 11.sp, color = Muted)
                }
                if (state.updateFile != null) {
                    Spacer(Modifier.height(10.dp))
                    Text("安装包已通过大小与 SHA-256 校验。点击安装后仍需在系统安装器中确认，不是静默安装。", fontSize = 11.sp, color = Muted)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "当前版本 ${BuildConfig.VERSION_NAME} → ${info.versionName}",
                    fontSize = 10.sp,
                    color = Faint
                )
                Text(
                    "下载支持断点续传；缓慢或中断时会自动尝试 GA / OA 两条线路。",
                    fontSize = 10.sp,
                    color = Faint,
                    lineHeight = 15.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val file = state.updateFile
                if (file != null) {
                    if (canInstallApk(state.appContext)) {
                        runCatching { installApk(state.appContext, file) }
                            .onFailure { state.error("无法调起系统安装器，请重试") }
                    } else {
                        (context as? MainActivity)?.markPendingApkInstall()
                        openInstallPermission(state.appContext)
                        state.info("请允许维科办公安装未知应用；返回后将继续调起安装器")
                    }
                } else if (!state.updateDownloading) {
                    state.startUpdateDownload()
                }
            }) {
                Text(
                    text = when {
                        state.updateFile != null -> "安装更新"
                        state.updateDownloading -> "下载中…"
                        state.updateError != null -> "重新下载"
                        else -> "立即更新"
                    },
                    color = Ink,
                    fontWeight = FontWeight.Black,
                    fontSize = 13.sp
                )
            }
        },
        dismissButton = {
            if (!force) {
                TextButton(onClick = {
                    if (state.updateDownloading) {
                        state.toast("正在下载，完成后可继续安装")
                    } else {
                        state.updateDismissed = true
                    }
                }) {
                    Text("稍后", color = Muted, fontSize = 13.sp)
                }
            }
        }
    )
}

@Composable
private fun AnnouncementGate(state: AppState) {
    val boot = state.boot ?: return
    val me = boot.me
    var shownThisLaunch by remember { mutableStateOf(setOf<String>()) }
    var dismissedThisLaunch by remember { mutableStateOf(false) }
    if (dismissedThisLaunch) return
    val item = remember(boot.announcements, shownThisLaunch) {
        boot.announcements
            .sortedWith(compareByDescending<Announcement> { it.pinned }.thenByDescending { it.createdAt })
            .firstOrNull { announcement ->
                announcement.showOnEntry &&
                    announcement.authorId != me.id &&
                    !shownThisLaunch.contains(announcement.id) &&
                    (if (announcement.showOnce) {
                        !announcement.shownBy.contains(me.id) && !announcement.readBy.contains(me.id)
                    } else true)
            }
    } ?: return

    fun acknowledge() {
        shownThisLaunch = shownThisLaunch + item.id
        dismissedThisLaunch = true
        state.acknowledgeAnnouncement(item)
    }

    AlertDialog(
        onDismissRequest = { acknowledge() },
        containerColor = Panel,
        shape = RoundedCornerShape(0.dp),
        title = {
            Column {
                Text("公告", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted, letterSpacing = 1.2.sp)
                Spacer(Modifier.height(6.dp))
                Text(item.title, fontSize = 19.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(4.dp))
                Text(
                    "${item.category} · ${item.scope} · ${state.userById(item.authorId)?.name ?: ""}",
                    fontSize = 10.sp,
                    color = Muted
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .height(300.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(item.content, fontSize = 13.sp, color = Ink, lineHeight = 22.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                acknowledge()
                state.push("announcements")
            }) {
                Text("查看公告", color = Ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = { acknowledge() }) {
                Text("我知道了", color = Muted, fontSize = 13.sp)
            }
        }
    )
}

@Composable
private fun IncomingCallLayer(state: AppState, call: IncomingCall) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 30.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Paper)
                .padding(horizontal = 24.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (call.mode == "video") "视频来电" else "语音来电",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Muted,
                letterSpacing = 1.2.sp
            )
            Spacer(Modifier.height(18.dp))
            Avatar(name = call.fromName, size = 76.dp)
            Spacer(Modifier.height(12.dp))
            Text(call.fromName, fontSize = 20.sp, fontWeight = FontWeight.Black, color = Ink)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "邀请你进行${if (call.mode == "video") "视频" else "语音"}通话",
                fontSize = 12.sp,
                color = Muted
            )
            Spacer(Modifier.height(22.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Paper2)
                        .clickable { state.rejectIncomingCall() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("拒绝", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Danger)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Ink)
                        .clickable { state.acceptIncomingCall() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("接听", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Paper)
                }
            }
        }
    }
}

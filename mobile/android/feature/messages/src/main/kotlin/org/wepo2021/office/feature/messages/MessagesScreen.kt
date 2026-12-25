package org.wepo2021.office.feature.messages

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import org.wepo2021.office.core.model.WeConversation
import org.wepo2021.office.core.model.pinAiFourth
import org.wepo2021.office.core.model.WeDocBrief
import org.wepo2021.office.core.model.WeDriveItem
import org.wepo2021.office.core.model.WeMessage
import org.wepo2021.office.core.model.WeSearchResults
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.net.ApiError
import org.wepo2021.office.core.net.ApiErrorKind
import org.wepo2021.office.core.repo.ConnectionState
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAsyncImage
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.rememberFirstListEntry
import org.wepo2021.office.designsystem.material.rememberWeListMotion
import org.wepo2021.office.designsystem.material.weListAppear
import org.wepo2021.office.designsystem.material.WeBadge
import org.wepo2021.office.designsystem.material.WeDialog
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeErrorState
import org.wepo2021.office.designsystem.material.WeHaptic
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeOfficialLogo
import org.wepo2021.office.designsystem.material.WeOfflineBar
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSectionLabel
import org.wepo2021.office.designsystem.material.WeSegmented
import org.wepo2021.office.designsystem.material.WeSkeletonList
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeVerifiedBadge
import org.wepo2021.office.designsystem.material.weLongPress
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

data class MessagesFilterState(
    val filter: Int = 0,
    val query: String = "",
)

/**
 * 消息列表（可单独作为双栏左栏使用）。
 *
 * 顶部默认是「小搜索按钮 + 收窄的全部/未读/群聊」；点击搜索按钮后搜索栏从左侧向右展开并隐藏分段按钮，
 * 进入全局搜索（会话、成员、消息、公告、审批、文件、公文），结果可精确直达对应详情/消息位置。
 */
@Composable
fun MessagesPane(
    conversations: List<WeConversation>,
    loading: Boolean,
    error: ApiError?,
    filter: Int,
    query: String,
    selectedId: String?,
    onFilterChange: (Int) -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenConversation: (WeConversation) -> Unit,
    onRetry: () -> Unit,
    showHeader: Boolean,
    unreadTotal: Int,
    onlineCount: Int,
    listState: LazyListState = rememberLazyListState(),
    onlineOf: (WeConversation) -> Boolean = { false },
    modifier: Modifier = Modifier,
    // —— 全局搜索 ——
    searchExpanded: Boolean = false,
    onSearchExpandedChange: (Boolean) -> Unit = {},
    globalResults: WeSearchResults? = null,
    globalLoading: Boolean = false,
    onOpenContact: (WeUser) -> Unit = {},
    onOpenMessage: (WeMessage) -> Unit = {},
    onOpenAnnouncement: (String) -> Unit = {},
    onOpenApproval: (String) -> Unit = {},
    onOpenFile: (WeDriveItem) -> Unit = {},
    onOpenDocument: (WeDocBrief) -> Unit = {},
    /** 单聊对方是否为官方认证成员（常任理事会），用于在会话名称右侧显示蓝色认证徽章。 */
    verifiedOf: (WeConversation) -> Boolean = { false },
    /** 列表底部留白：悬浮标签栏页面留 96dp，双栏内嵌列表只需 16dp。 */
    bottomPadding: androidx.compose.ui.unit.Dp = 96.dp,
    // —— 会话长按菜单：置顶 / 免打扰 / 删除并退出 ——
    onTogglePin: (WeConversation) -> Unit = {},
    onToggleMute: (WeConversation) -> Unit = {},
    onLeaveConversation: (WeConversation) -> Unit = {},
) {
    val strings = LocalStrings.current
    val colors = WeTheme.colors
    val zh = strings === ZhStrings
    // 列表入场动画随滚动速度自适应：静止/慢速完整错峰入场，快速滑动时直接呈现避免掉帧
    val listMotion = rememberWeListMotion(listState)
    // 仅首次进入保留错峰入场；之后从底部 Tab 切回直接呈现，避免整屏条目同时动画拖慢切换转场
    val allowEntryAnim = rememberFirstListEntry("messages-list")
    // 长按会话弹出的上下文菜单（贴近该列表项右侧）与「删除并退出」二次确认
    var contextMenuFor by remember { mutableStateOf<WeConversation?>(null) }
    var pendingLeave by remember { mutableStateOf<WeConversation?>(null) }

    val keyword = query.trim()
    // 过滤/搜索只在会话列表、筛选或关键词真正变化时重算，避免在线状态等外部变化触发整表遍历与重组
    val visible = remember(conversations, filter) {
        conversations.filter { conv ->
            when (filter) {
                1 -> conv.unread > 0
                2 -> conv.isGroup
                else -> true
            }
        }.pinAiFourth()
    }
    // 切换「全部 / 未读 / 群聊」时回到列表顶部，避免沿用上一筛选列表的滚动位置造成显示异常或无法继续滑动。
    LaunchedEffect(filter) {
        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
            listState.scrollToItem(0)
        }
    }
    val localMatches = remember(conversations, keyword) {
        if (keyword.isBlank()) {
            emptyList()
        } else {
            conversations.filter { conv ->
                conv.name.contains(keyword, ignoreCase = true) ||
                    conv.lastMessagePreview.contains(keyword, ignoreCase = true)
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        if (showHeader) {
            WeHeader(
                title = strings.tabMessages,
                meta = if (unreadTotal > 0) {
                    "$unreadTotal ${if (zh) "条未读" else "unread"} · $onlineCount ${if (zh) "人在线" else "online"}"
                } else {
                    "$onlineCount ${if (zh) "人在线" else "online"}"
                },
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            MessagesSearchBar(
                filter = filter,
                onFilterChange = onFilterChange,
                expanded = searchExpanded,
                onExpandedChange = onSearchExpandedChange,
                query = query,
                onQueryChange = onQueryChange,
            )
            Spacer(Modifier.height(6.dp))

            if (searchExpanded) {
                GlobalSearchBody(
                    query = query,
                    loading = globalLoading,
                    results = globalResults,
                    localMatches = localMatches,
                    onOpenConversation = onOpenConversation,
                    onOpenContact = onOpenContact,
                    onOpenMessage = onOpenMessage,
                    onOpenAnnouncement = onOpenAnnouncement,
                    onOpenApproval = onOpenApproval,
                    onOpenFile = onOpenFile,
                    onOpenDocument = onOpenDocument,
                    verifiedOf = verifiedOf,
                )
            } else {
                when {
                    loading && conversations.isEmpty() -> WeSkeletonList(rows = 6)
                    error != null && conversations.isEmpty() -> WeErrorState(
                        title = strings.errorText(error.kind.name),
                        detail = null,
                        onRetry = onRetry,
                        retryText = strings.retry,
                    )
                    visible.isEmpty() -> WeEmptyState(
                        title = if (filter == 1) strings.messagesNoUnread else strings.messagesEmpty,
                        hint = if (filter == 1) strings.messagesNoUnreadHint else strings.messagesEmptyHint,
                    )
                    else -> LazyColumn(
                        Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 108.dp),
                    ) {
                        // 会话列表：进入页面时按行错峰淡入上浮，增删会话时位置变化带平移动画
                        itemsIndexed(visible, key = { _, it -> it.id }) { index, conversation ->
                            Box(Modifier.fillMaxWidth()) {
                                Column(
                                    Modifier
                                        .weListAppear(listMotion, index = index, enabled = allowEntryAnim),
                                ) {
                                    ConversationRow(
                                        conversation = conversation,
                                        verified = verifiedOf(conversation),
                                        selected = conversation.id == selectedId,
                                        online = onlineOf(conversation),
                                        onClick = { onOpenConversation(conversation) },
                                        onLongClick = { if (!conversation.isAi) contextMenuFor = conversation },
                                    )
                                    if (!conversation.isAi) {
                                        Box(
                                            Modifier
                                                .padding(start = 68.dp, end = 4.dp)
                                                .fillMaxWidth()
                                                .height(1.dp)
                                                .background(colors.line),
                                        )
                                    }
                                }
                                // 上下文菜单：显示在被长按会话行的右下侧，贴近该列表项
                                if (contextMenuFor?.id == conversation.id) {
                                    val density = LocalDensity.current
                                    Popup(
                                        alignment = Alignment.TopEnd,
                                        offset = IntOffset(
                                            x = with(density) { (-6).dp.roundToPx() },
                                            y = with(density) { 48.dp.roundToPx() },
                                        ),
                                        onDismissRequest = {
                                            if (contextMenuFor?.id == conversation.id) contextMenuFor = null
                                        },
                                        properties = PopupProperties(focusable = true),
                                    ) {
                                        ConversationContextMenu(
                                            conversation = conversation,
                                            zh = zh,
                                            onPin = {
                                                contextMenuFor = null
                                                onTogglePin(conversation)
                                            },
                                            onMute = {
                                                contextMenuFor = null
                                                onToggleMute(conversation)
                                            },
                                            onLeave = {
                                                contextMenuFor = null
                                                pendingLeave = conversation
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        item { Spacer(Modifier.height(bottomPadding)) }
                    }
                }
            }
        }
    }

    pendingLeave?.let { target ->
        WeDialog(
            title = if (target.isGroup) {
                if (zh) "删除并退出群聊？" else "Delete and leave group?"
            } else {
                if (zh) "删除并退出会话？" else "Delete and leave chat?"
            },
            message = if (zh) {
                "「${target.name}」将从你的消息列表中移除，本地聊天记录一并清除；该操作仅对你生效。"
            } else {
                "“${target.name}” will be removed from your message list and local chat history cleared. This only affects you."
            },
            confirmText = if (target.isGroup) {
                if (zh) "删除并退出" else "Delete & leave"
            } else {
                if (zh) "删除并退出" else "Delete & leave"
            },
            dismissText = if (zh) "取消" else "Cancel",
            destructive = true,
            onConfirm = {
                pendingLeave = null
                onLeaveConversation(target)
            },
            onDismiss = { pendingLeave = null },
        )
    }
}

/** 会话长按菜单：置顶 / 免打扰 / 删除并退出，显示在被长按会话项旁。 */
@Composable
private fun ConversationContextMenu(
    conversation: WeConversation,
    zh: Boolean,
    onPin: () -> Unit,
    onMute: () -> Unit,
    onLeave: () -> Unit,
) {
    val colors = WeTheme.colors
    val shape = RoundedCornerShape(WeRadius.r16)
    Column(
        Modifier
            .width(200.dp)
            .shadow(16.dp, shape)
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.sand.copy(alpha = 0.42f), shape)
            .padding(vertical = 6.dp),
    ) {
        ContextMenuItem(
            icon = WeIcons.Pin,
            label = if (conversation.pinned) {
                if (zh) "取消置顶" else "Unpin"
            } else {
                if (zh) "置顶会话" else "Pin to top"
            },
            tint = colors.sand,
            onClick = onPin,
        )
        ContextMenuItem(
            icon = if (conversation.muted) WeIcons.Bell else WeIcons.Mute,
            label = if (conversation.muted) {
                if (zh) "关闭免打扰" else "Unmute"
            } else {
                if (zh) "消息免打扰" else "Mute"
            },
            onClick = onMute,
        )
        Box(
            Modifier
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.line.copy(alpha = 0.7f)),
        )
        ContextMenuItem(
            icon = WeIcons.Trash,
            label = if (conversation.isGroup) {
                if (zh) "删除并退出群聊" else "Delete & leave group"
            } else {
                if (zh) "删除并退出会话" else "Delete & leave"
            },
            tint = colors.danger,
            labelColor = colors.danger,
            haptic = WeHaptic.Heavy,
            onClick = onLeave,
        )
    }
}

@Composable
private fun ContextMenuItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = WeTheme.colors.ink2,
    labelColor: Color = WeTheme.colors.ink,
    haptic: WeHaptic = WeHaptic.Tap,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .pressable(onClick = onClick, scaleDown = 0.98f, haptic = haptic)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeIcon(icon, contentDescription = null, size = 16.dp, tint = tint)
        Spacer(Modifier.width(10.dp))
        WeText(text = label, style = WeTheme.type.callout, color = labelColor, maxLines = 1)
    }
}

@Composable
fun MessagesScreen(
    conversations: List<WeConversation>,
    loading: Boolean,
    error: ApiError?,
    connection: ConnectionState,
    filter: Int,
    query: String,
    unreadTotal: Int,
    onlineCount: Int,
    onFilterChange: (Int) -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenConversation: (WeConversation) -> Unit,
    onRetry: () -> Unit,
    onOpenNotifications: () -> Unit,
    onShortcut: (String) -> Unit,
    onCreateGroup: () -> Unit = {},
    onlineOf: (WeConversation) -> Boolean = { false },
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    /** 远程热更新下发的运营快捷入口（如新年活动、签到、调研问卷）。 */
    hotEntries: List<org.wepo2021.office.core.model.HotEntry> = emptyList(),
    onOpenHotEntry: (org.wepo2021.office.core.model.HotEntry) -> Unit = {},
    // —— 数字红点提醒 ——
    approvalBadge: Int = 0,
    docBadge: Int = 0,
    todoBadge: Int = 0,
    announcementBadge: Int = 0,
    notificationBadge: Int = 0,
    // —— 全局搜索 ——
    searchExpanded: Boolean = false,
    onSearchExpandedChange: (Boolean) -> Unit = {},
    globalResults: WeSearchResults? = null,
    globalLoading: Boolean = false,
    onOpenContact: (WeUser) -> Unit = {},
    onOpenMessage: (WeMessage) -> Unit = {},
    onOpenAnnouncement: (String) -> Unit = {},
    onOpenApproval: (String) -> Unit = {},
    onOpenFile: (WeDriveItem) -> Unit = {},
    onOpenDocument: (WeDocBrief) -> Unit = {},
    verifiedOf: (WeConversation) -> Boolean = { false },
    onTogglePin: (WeConversation) -> Unit = {},
    onToggleMute: (WeConversation) -> Unit = {},
    onLeaveConversation: (WeConversation) -> Unit = {},
) {
    val colors = WeTheme.colors
    val strings = LocalStrings.current
    val zh = strings === ZhStrings
    WeScreen(
        modifier = modifier,
        header = {
            // 折叠进度由 WeScreen 的嵌套滚动状态自动提供：上滑时标题区随滚动收起，回滑到顶自动展开
            WeHeader(
                title = strings.tabMessages,
                meta = if (unreadTotal > 0) {
                    "$unreadTotal ${if (zh) "条未读" else "unread"} · $onlineCount ${if (zh) "人在线" else "online"}"
                } else {
                    "$onlineCount ${if (zh) "人在线" else "online"}"
                },
                actions = {
                    WeIconButton(
                        label = if (zh) "新建群聊" else "New group",
                        onClick = onCreateGroup,
                        haptic = WeHaptic.DoubleTick,
                    ) {
                        WeIcon(WeIcons.Plus, contentDescription = null, size = 19.dp, tint = colors.headerInk)
                    }
                    WeIconButton(
                        label = if (zh) "通知" else "Notifications",
                        onClick = onOpenNotifications,
                        haptic = WeHaptic.DoubleTick,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            WeIcon(WeIcons.Bell, contentDescription = null, size = 19.dp, tint = colors.headerInk)
                            if (notificationBadge > 0) {
                                WeBadge(
                                    count = notificationBadge,
                                    compact = true,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 10.dp, y = (-4).dp),
                                )
                            }
                        }
                    }
                },
            )
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            if (connection == ConnectionState.Offline) {
                WeOfflineBar(
                    message = if (zh) {
                        "实时连接已断开，正在重连。"
                    } else {
                        "Realtime is offline. Reconnecting."
                    },
                    onRetry = onRetry,
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ShortcutChip(strings.messagesShortcutApproval, WeIcons.Check, approvalBadge) { onShortcut("approval") }
                ShortcutChip(strings.messagesShortcutDoc, WeIcons.File, docBadge) { onShortcut("doc") }
                ShortcutChip(strings.messagesShortcutTodo, WeIcons.Clock, todoBadge) { onShortcut("todo") }
                ShortcutChip(strings.messagesShortcutAnnouncement, WeIcons.Horn, announcementBadge) { onShortcut("announcement") }
                hotEntries.forEach { entry ->
                    HotShortcutChip(entry) { onOpenHotEntry(entry) }
                }
            }
            MessagesPane(
                conversations = conversations,
                loading = loading,
                error = error,
                filter = filter,
                query = query,
                selectedId = null,
                onFilterChange = onFilterChange,
                onQueryChange = onQueryChange,
                onOpenConversation = onOpenConversation,
                onRetry = onRetry,
                showHeader = false,
                unreadTotal = unreadTotal,
                onlineCount = onlineCount,
                listState = listState,
                onlineOf = onlineOf,
                searchExpanded = searchExpanded,
                onSearchExpandedChange = onSearchExpandedChange,
                globalResults = globalResults,
                globalLoading = globalLoading,
                onOpenContact = onOpenContact,
                onOpenMessage = onOpenMessage,
                onOpenAnnouncement = onOpenAnnouncement,
                onOpenApproval = onOpenApproval,
                onOpenFile = onOpenFile,
                onOpenDocument = onOpenDocument,
                verifiedOf = verifiedOf,
                onTogglePin = onTogglePin,
                onToggleMute = onToggleMute,
                onLeaveConversation = onLeaveConversation,
            )
        }
    }
}

/**
 * 消息页顶部搜索/筛选条：
 * - 折叠态：左侧 38dp 圆形小搜索按钮 + 右侧收窄的「全部 / 未读 / 群聊」分段；
 * - 点击搜索按钮：分段淡出消失，搜索栏从左侧按钮位置向右展开（内容按整行宽度排布，只做宽度揭示，不挤压文字）；
 * - 点击「收起」：搜索栏按原路缩回 38dp 圆形按钮（宽度与圆角同步收拢、分段淡入），动画结束后才清空关键词并卸载输入框。
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun MessagesSearchBar(
    filter: Int,
    onFilterChange: (Int) -> Unit,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val colors = WeTheme.colors
    val strings = LocalStrings.current
    val zh = strings === ZhStrings
    val reduceMotion = WeTheme.motion.reduceMotion
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val latestQuery by rememberUpdatedState(query)
    val latestOnQueryChange by rememberUpdatedState(onQueryChange)
    // 折叠态（圆形搜索按钮 + 分段）透明度：展开时快速淡出；收起时等搜索栏缩回一部分后再淡入
    val compactAlpha by animateFloatAsState(
        targetValue = if (expanded) 0f else 1f,
        animationSpec = tween(
            durationMillis = if (reduceMotion) 0 else if (expanded) 90 else 160,
            delayMillis = if (reduceMotion) 0 else if (expanded) 0 else 90,
        ),
        label = "msgSearchCompactAlpha",
    )
    // reveal：0 = 折叠（38dp），1 = 展开（整行）。展开与收起共用同一动画进度，收起时反向缩回
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(expanded) {
        if (expanded) {
            if (reduceMotion) {
                reveal.snapTo(1f)
            } else {
                reveal.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
            }
            delay(if (reduceMotion) 0 else 120)
            runCatching { focusRequester.requestFocus() }
            keyboard?.show()
        } else {
            // 无论是点「收起」还是系统返回退出搜索，都收起键盘并播放缩回动画
            runCatching { focusManager.clearFocus() }
            keyboard?.hide()
            if (reduceMotion) {
                reveal.snapTo(0f)
            } else {
                reveal.animateTo(0f, tween(230, easing = FastOutSlowInEasing))
            }
            // 缩回动画结束后再清空关键词，收起过程中搜索框文字保持显示、不会突然跳成占位符
            if (latestQuery.isNotEmpty()) latestOnQueryChange("")
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth().height(38.dp)) {
        val fullWidth = maxWidth
        val progress = reveal.value.coerceIn(0f, 1f)
        // 底层：折叠态（圆形搜索按钮 + 全部/未读/群聊）。展开时淡出，收起时在搜索栏缩回过程中淡入
        if (!expanded || compactAlpha > 0.01f) {
            Row(
                Modifier.fillMaxWidth().graphicsLayer { alpha = compactAlpha },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 折叠态：仅一枚圆形小搜索按钮
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(colors.surface)
                        .border(1.dp, colors.line.copy(alpha = 0.7f), CircleShape)
                        .pressable(
                            role = Role.Button,
                            scaleDown = 0.92f,
                            onClickLabel = if (zh) "全局搜索" else "Search everything",
                            onClick = { onExpandedChange(true) },
                        )
                        .semantics { contentDescription = if (zh) "全局搜索" else "Search everything" },
                    contentAlignment = Alignment.Center,
                ) {
                    WeIcon(WeIcons.Search, contentDescription = null, size = 16.dp, tint = colors.ink2)
                }
                Spacer(Modifier.width(8.dp))
                // 全部 / 未读 / 群聊收窄后排在搜索按钮右侧
                WeSegmented(
                    options = listOf(strings.messagesAll, strings.messagesUnread, strings.messagesGroup),
                    selectedIndex = filter.coerceIn(0, 2),
                    onSelect = onFilterChange,
                    fillWidth = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        // 上层：展开态搜索栏。宽度在 38dp ↔ 整行之间变化并裁剪，内层固定按整行宽度排布。
        // 收起时保持组合直到宽度缩回 38dp（与圆形按钮重合），再卸载
        if (expanded || progress > 0.001f) {
            val animatedWidth = lerp(38.dp, fullWidth, progress)
            val corner = lerp(19.dp, WeRadius.r10, progress)
            Box(
                Modifier
                    .width(animatedWidth)
                    .height(38.dp)
                    .clip(RoundedCornerShape(corner))
                    .background(colors.surface)
                    .border(1.dp, colors.line.copy(alpha = 0.65f), RoundedCornerShape(corner)),
            ) {
                Row(
                    Modifier
                        .width(fullWidth)
                        .height(38.dp)
                        .padding(start = 11.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeIcon(WeIcons.Search, contentDescription = null, size = 14.dp, tint = colors.ink3)
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            WeText(
                                text = if (zh) "搜索会话、成员、消息、公告、文件…" else "Search chats, people, messages, files…",
                                style = WeTheme.type.subhead,
                                color = colors.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            textStyle = WeTheme.type.subhead.copy(color = colors.ink),
                            singleLine = true,
                            cursorBrush = SolidColor(colors.ink),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                        )
                    }
                    if (query.isNotEmpty()) {
                        WeIcon(
                            WeIcons.Close,
                            contentDescription = if (zh) "清空搜索" else "Clear search",
                            size = 13.dp,
                            tint = colors.ink3,
                            modifier = Modifier
                                .clip(CircleShape)
                                .pressable(onClick = { onQueryChange("") })
                                .padding(6.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    // 收起搜索：播放缩回动画（关键词在动画结束后清空）回到「圆形搜索按钮 + 全部/未读/群聊」
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceSunken)
                            .pressable(
                                role = Role.Button,
                                scaleDown = 0.9f,
                                onClick = {
                                    focusManager.clearFocus()
                                    keyboard?.hide()
                                    onExpandedChange(false)
                                },
                            )
                            .semantics { contentDescription = if (zh) "收起搜索" else "Close search" },
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(WeIcons.Back, contentDescription = null, size = 15.dp, tint = colors.ink2)
                    }
                }
            }
        }
    }
}

/** 全局搜索结果：会话（本地即时匹配）+ 服务端分组结果，全部可点击精确跳转。 */
@Composable
private fun GlobalSearchBody(
    query: String,
    loading: Boolean,
    results: WeSearchResults?,
    localMatches: List<WeConversation>,
    onOpenConversation: (WeConversation) -> Unit,
    onOpenContact: (WeUser) -> Unit,
    onOpenMessage: (WeMessage) -> Unit,
    onOpenAnnouncement: (String) -> Unit,
    onOpenApproval: (String) -> Unit,
    onOpenFile: (WeDriveItem) -> Unit,
    onOpenDocument: (WeDocBrief) -> Unit,
    verifiedOf: (WeConversation) -> Boolean = { false },
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    val q = query.trim()
    val r = results
    when {
        q.isEmpty() -> WeEmptyState(
            title = if (zh) "全局搜索" else "Search everything",
            hint = if (zh) {
                "输入关键词搜索会话、成员、消息、公告、审批、文件与公文，点结果直达详情或对应消息。"
            } else {
                "Search chats, people, messages, notices, approvals, files and documents. Tap a result to jump straight to it."
            },
        )
        r == null || (loading && r.isEmpty) -> WeSkeletonList(rows = 5)
        localMatches.isEmpty() && r.isEmpty -> WeEmptyState(
            title = if (zh) "没有找到「$q」" else "Nothing found for \"$q\"",
            hint = if (zh) "换个关键词试试。" else "Try a different keyword.",
        )
        else -> LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            if (localMatches.isNotEmpty()) {
                item(key = "sg-chats") {
                    WeSectionLabel(if (zh) "会话" else "Chats")
                    Spacer(Modifier.height(2.dp))
                }
                items(localMatches, key = { "sg-conv-${it.id}" }) { conv ->
                    SearchResultRow(
                        title = conv.name,
                        subtitle = conv.lastMessagePreview.ifBlank {
                            if (conv.isGroup) (if (zh) "群聊" else "Group") else null
                        },
                        leading = { WeAvatar(name = conv.name, size = 34.dp, url = conv.avatarUrl) },
                        trailingText = TimeFormat.listLabel(conv.lastMessageAt),
                        verified = verifiedOf(conv),
                        onClick = { onOpenConversation(conv) },
                    )
                }
            }
            if (r != null) {
                if (r.contacts.isNotEmpty()) {
                    item(key = "sg-people") {
                        WeSectionLabel(if (zh) "成员" else "People")
                        Spacer(Modifier.height(2.dp))
                    }
                    items(r.contacts, key = { "sg-u-${it.id}" }) { user ->
                        SearchResultRow(
                            title = user.name,
                            subtitle = listOfNotNull(user.title, user.deptName).joinToString(" · ").ifBlank { null },
                            leading = { WeAvatar(name = user.name, size = 34.dp, url = user.avatarUrl) },
                            verified = user.verified,
                            onClick = { onOpenContact(user) },
                        )
                    }
                }
                if (r.messages.isNotEmpty()) {
                    item(key = "sg-msgs") {
                        WeSectionLabel(if (zh) "消息" else "Messages")
                        Spacer(Modifier.height(2.dp))
                    }
                    items(r.messages, key = { "sg-m-${it.id}" }) { message ->
                        val convName = localMatches.firstOrNull { it.id == message.conversationId }?.name
                            ?: r.contacts.firstOrNull { it.id == message.senderId }?.name
                            ?: message.senderName
                        SearchResultRow(
                            title = convName.ifBlank { message.senderName }.ifBlank { if (zh) "消息" else "Message" },
                            subtitle = message.content.ifBlank {
                                when (message.type) {
                                    "image" -> if (zh) "[图片]" else "[Image]"
                                    "video" -> if (zh) "[视频]" else "[Video]"
                                    "file" -> if (zh) "[文件]" else "[File]"
                                    "voice" -> if (zh) "[语音]" else "[Voice]"
                                    else -> message.type
                                }
                            },
                            leading = { WeAvatar(name = message.senderName.ifBlank { convName }, size = 34.dp) },
                            trailingText = TimeFormat.listLabel(message.createdAt),
                            onClick = { onOpenMessage(message) },
                        )
                    }
                }
                if (r.announcements.isNotEmpty()) {
                    item(key = "sg-notices") {
                        WeSectionLabel(if (zh) "公告" else "Notices")
                        Spacer(Modifier.height(2.dp))
                    }
                    items(r.announcements, key = { "sg-a-${it.id}" }) { item ->
                        SearchResultRow(
                            title = item.title,
                            subtitle = TimeFormat.listLabel(item.createdAt),
                            leading = { WeIcon(WeIcons.Horn, contentDescription = null, size = 17.dp, tint = colors.ink3) },
                            onClick = { onOpenAnnouncement(item.id) },
                        )
                    }
                }
                if (r.approvals.isNotEmpty()) {
                    item(key = "sg-approvals") {
                        WeSectionLabel(if (zh) "审批" else "Approvals")
                        Spacer(Modifier.height(2.dp))
                    }
                    items(r.approvals, key = { "sg-ap-${it.id}" }) { approval ->
                        SearchResultRow(
                            title = approval.title,
                            subtitle = TimeFormat.listLabel(approval.createdAt),
                            leading = { WeIcon(WeIcons.Check, contentDescription = null, size = 17.dp, tint = colors.ink3) },
                            onClick = { onOpenApproval(approval.id) },
                        )
                    }
                }
                if (r.files.isNotEmpty()) {
                    item(key = "sg-files") {
                        WeSectionLabel(if (zh) "文件" else "Files")
                        Spacer(Modifier.height(2.dp))
                    }
                    items(r.files, key = { "sg-f-${it.id}" }) { file ->
                        SearchResultRow(
                            title = file.name,
                            subtitle = if (file.isFolder) (if (zh) "文件夹" else "Folder") else TimeFormat.fileSize(file.size),
                            leading = { WeIcon(WeIcons.File, contentDescription = null, size = 17.dp, tint = colors.ink3) },
                            onClick = { onOpenFile(file) },
                        )
                    }
                }
                if (r.documents.isNotEmpty()) {
                    item(key = "sg-docs") {
                        WeSectionLabel(if (zh) "公文" else "Documents")
                        Spacer(Modifier.height(2.dp))
                    }
                    items(r.documents, key = { "sg-d-${it.id}" }) { doc ->
                        SearchResultRow(
                            title = doc.title,
                            subtitle = listOf(doc.docNo, doc.status).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { null },
                            leading = { WeIcon(WeIcons.File, contentDescription = null, size = 17.dp, tint = colors.ink3) },
                            onClick = { onOpenDocument(doc) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    trailingText: String? = null,
    verified: Boolean = false,
) {
    val colors = WeTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r8))
            .pressable(onClick = onClick, scaleDown = 0.985f)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeText(
                    text = title,
                    style = WeTheme.type.subhead,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (verified) {
                    Spacer(Modifier.width(4.dp))
                    WeVerifiedBadge(14.dp)
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                WeText(
                    text = subtitle,
                    style = WeTheme.type.caption1,
                    color = colors.ink2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!trailingText.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            WeText(text = trailingText, style = WeTheme.type.caption2, color = colors.ink3, maxLines = 1)
        }
        Spacer(Modifier.width(4.dp))
        WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 13.dp, tint = colors.ink3)
    }
    Box(
        Modifier
            .padding(start = if (leading != null) 44.dp else 0.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(colors.line),
    )
}

@Composable
private fun ShortcutChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    badge: Int = 0,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(colors.surface)
            .pressable(onClick = onClick, scaleDown = 0.94f)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeIcon(icon, contentDescription = null, size = 14.dp, tint = colors.ink2)
        Spacer(Modifier.width(6.dp))
        WeText(text = label, style = WeTheme.type.caption1, color = colors.ink2, maxLines = 1)
        if (badge > 0) {
            Spacer(Modifier.width(5.dp))
            WeBadge(count = badge)
        }
    }
}

/** 远程热更新下发的运营入口：支持远程图标图片与自定义底色。 */
@Composable
private fun HotShortcutChip(entry: org.wepo2021.office.core.model.HotEntry, onClick: () -> Unit) {
    val colors = WeTheme.colors
    val accent = runCatching {
        val raw = entry.bgColor?.trim().orEmpty().removePrefix("#")
        if (raw.length == 6) Color(android.graphics.Color.parseColor("#$raw"))
        else if (raw.length == 8) Color(android.graphics.Color.parseColor("#$raw"))
        else null
    }.getOrNull()
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(accent?.copy(alpha = 0.14f) ?: colors.surface)
            .pressable(onClick = onClick, scaleDown = 0.94f)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val htmlSlot = org.wepo2021.office.designsystem.material.LocalHotHtmlSlot.current
        if (!entry.iconHtml.isNullOrBlank() && htmlSlot != null) {
            // 运营入口图标区域：HTML 渲染（胶囊容器与文字保持原生）
            Box(Modifier.size(16.dp)) {
                htmlSlot(entry.iconHtml, null, Modifier.fillMaxSize(), false, false) {}
            }
        } else if (!entry.iconUrl.isNullOrBlank()) {
            WeAsyncImage(
                url = entry.iconUrl,
                contentDescription = null,
                fallbackColor = colors.surfaceSunken,
                modifier = Modifier.size(14.dp).clip(RoundedCornerShape(3.dp)),
            )
        } else {
            WeIcon(WeIcons.Star, contentDescription = null, size = 14.dp, tint = accent ?: colors.ink2)
        }
        Spacer(Modifier.width(6.dp))
        WeText(
            text = entry.title,
            style = WeTheme.type.caption1,
            color = if (accent != null) accent else colors.ink2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 120.dp),
        )
    }
}

@Composable
private fun ConversationRow(
    conversation: WeConversation,
    verified: Boolean,
    selected: Boolean,
    online: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
) {
    val colors = WeTheme.colors
    val ai = conversation.isAi
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r10))
            .background(if (selected) colors.accentSoft else Color.Transparent)
            .weLongPress(enabled = !ai, haptic = WeHaptic.DoubleTick) { onLongClick() }
            .pressable(onClick = onClick, scaleDown = 0.985f)
            .padding(horizontal = 4.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ai) {
            // AI 助手头像：使用维科生态协会官方 Logo（与其它成员头像同尺寸、同位置）
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(1.dp, colors.sand.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                WeOfficialLogo(size = 36.dp)
            }
        } else {
            Box {
                WeAvatar(
                    name = conversation.name,
                    size = 42.dp,
                    url = conversation.avatarUrl,
                    online = online,
                )
                if (conversation.isGroup) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(15.dp)
                            .clip(CircleShape)
                            .background(colors.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(WeIcons.People, contentDescription = null, size = 10.dp, tint = colors.ink2)
                    }
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 左侧：名称 + 认证徽章 + 部门/群类型 + 置顶/免打扰；标签紧随名称，空间不足时只截断名称
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeText(
                        text = conversation.name,
                        style = WeTheme.type.headline,
                        color = if (ai) colors.danger else colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (verified) {
                        // 常任理事会成员（官方认证）在会话名称右侧显示蓝色认证徽章
                        Spacer(Modifier.width(4.dp))
                        WeVerifiedBadge(15.dp)
                    }
                    // 群类型已由头像右下角群图标表达，不再占用文字标签宽度，保证长群名完整显示
                    if (conversation.pinned) {
                        Spacer(Modifier.width(4.dp))
                        WeIcon(
                            WeIcons.Pin,
                            contentDescription = if (LocalStrings.current === ZhStrings) "置顶" else "Pinned",
                            size = 13.dp,
                            tint = colors.sand,
                        )
                    }
                    if (conversation.muted) {
                        Spacer(Modifier.width(5.dp))
                        WeIcon(
                            WeIcons.Mute,
                            contentDescription = if (LocalStrings.current === ZhStrings) "消息免打扰" else "Muted",
                            size = 13.dp,
                            tint = colors.ink3,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                // 时间固定在最右列并与下方未读徽章右边缘对齐，所有会话行一致
                WeText(
                    text = TimeFormat.listLabel(conversation.lastMessageAt),
                    style = WeTheme.type.caption2,
                    color = colors.ink3,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                    modifier = Modifier.widthIn(min = 34.dp),
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeText(
                    text = conversation.lastMessagePreview.ifBlank {
                        if (ai) {
                            if (LocalStrings.current === ZhStrings) "点击提问 · 智能助手随时待命" else "Tap to ask · AI assistant"
                        } else {
                            "—"
                        }
                    },
                    style = WeTheme.type.subhead,
                    color = if (ai) colors.ink.copy(alpha = 0.78f) else colors.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (conversation.unread > 0) {
                    Spacer(Modifier.width(8.dp))
                    WeBadge(
                        count = conversation.unread,
                        muted = conversation.muted,
                    )
                }
            }
        }
    }
}

/** 会话行统一标签胶囊（部门群 / 普通群 / 置顶）：同高、同圆角、同字号、垂直居中，保证各行对齐。 */
@Composable
private fun ConversationTag(text: String, icon: ImageVector? = null) {
    val colors = WeTheme.colors
    Row(
        Modifier
            .height(19.dp)
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(colors.accentSoft)
            .border(0.8.dp, colors.sand.copy(alpha = 0.45f), RoundedCornerShape(WeRadius.r8))
            .padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            WeIcon(icon, contentDescription = null, size = 10.dp, tint = colors.ink2)
            Spacer(Modifier.width(2.dp))
        }
        WeText(
            text = text,
            style = WeTheme.type.caption2,
            color = colors.ink2,
            maxLines = 1,
        )
    }
}

/** 错误文案：把 kind 翻成一句人话，不展示服务端原文。 */
@Composable
fun errorMessage(error: ApiError): String {
    val strings = LocalStrings.current
    val base = strings.errorText(error.kind.name)
    return when (error.kind) {
        ApiErrorKind.RateLimited -> error.retryAfterSeconds?.let { "$base（${it}s）" } ?: base
        else -> base
    }
}

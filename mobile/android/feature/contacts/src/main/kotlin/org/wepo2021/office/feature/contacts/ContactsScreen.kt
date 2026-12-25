package org.wepo2021.office.feature.contacts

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.WeDepartment
import org.wepo2021.office.core.model.WeFriendRequest
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAsyncImage
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.rememberFirstListEntry
import org.wepo2021.office.designsystem.material.rememberWeListMotion
import org.wepo2021.office.designsystem.material.weListAppear
import org.wepo2021.office.designsystem.material.WeChip
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHaptic
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSegmented
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeVerifiedBadge
import org.wepo2021.office.designsystem.material.headerCollapseFrom
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import kotlinx.coroutines.delay

/**
 * 通讯录：组织架构 / 好友 / 全部成员。
 * 组织架构用扁平化的「部门 → 成员」展开，不做多层缩进迷宫。
 */
@Composable
fun ContactsScreen(
    departments: List<WeDepartment>,
    users: List<WeUser>,
    friends: List<WeUser>,
    meId: String?,
    onOpenUser: (WeUser) -> Unit,
    requests: List<WeFriendRequest> = emptyList(),
    onAcceptRequest: (WeFriendRequest) -> Unit = {},
    onRejectRequest: (WeFriendRequest) -> Unit = {},
    onWithdrawRequest: (WeFriendRequest) -> Unit = {},
    requestBusyId: String? = null,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val colors = WeTheme.colors
    // 每个标签页使用独立的 LazyListState：此前四个标签共用同一个滚动状态，切换标签后会沿用旧列表的滚动位置，
    // 导致「好友」「全部成员」列表停在异常位置、无法继续上滑查看完整列表。
    val orgListState = org.wepo2021.office.designsystem.material.rememberStoredLazyListState("contacts-org")
    val friendsListState = org.wepo2021.office.designsystem.material.rememberStoredLazyListState("contacts-friends")
    val allListState = org.wepo2021.office.designsystem.material.rememberStoredLazyListState("contacts-all")
    val requestsListState = org.wepo2021.office.designsystem.material.rememberStoredLazyListState("contacts-requests")
    // 仅首次进入保留错峰入场；之后从聊天/其他 Tab 切回通讯录直接呈现，避免整屏条目同时动画造成切换卡顿
    val allowEntryAnim = rememberFirstListEntry("contacts-list")
    val tabState = org.wepo2021.office.designsystem.material.rememberPageState("contacts-tab") { 0 }
    var tab by tabState
    val queryState = org.wepo2021.office.designsystem.material.rememberPageState("contacts-query") { "" }
    var query by queryState
    // 组织架构展开的部门、标签与搜索词都保存在全局页面状态里：进入成员详情或切换页面后返回仍保持原状
    val expandedState = org.wepo2021.office.designsystem.material.rememberPageState("contacts-expanded") { emptySet<String>() }
    var expanded by expandedState
    val incomingPending = remember(requests) { requests.count { it.incoming && it.status == "pending" } }
    val onlineCount = remember(users) { users.count { it.online } }

    val tabs = remember(strings, incomingPending) {
        listOf(
            if (strings === ZhStrings) "组织架构" else "Org",
            if (strings === ZhStrings) "好友" else "Friends",
            if (strings === ZhStrings) "全部成员" else "Everyone",
            if (strings === ZhStrings) "好友申请" + if (incomingPending > 0) "($incomingPending)" else "" else "Requests",
        )
    }
    val filteredUsers = remember(users, query) {
        if (query.isBlank()) users
        else users.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.title?.contains(query, ignoreCase = true) == true ||
                it.deptName?.contains(query, ignoreCase = true) == true
        }
    }

    WeScreen(
        modifier = modifier,
        header = {
            // 折叠进度由 WeScreen 的嵌套滚动状态自动提供：上滑时标题区随滚动收起，回滑到顶自动展开
            WeHeader(
                title = strings.tabContacts,
                meta = "${users.size} ${if (strings === ZhStrings) "位成员" else "members"} · $onlineCount ${if (strings === ZhStrings) "人在线" else "online"}",
            )
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // 平板 / 大屏：内容居中限宽，好友与全部成员按两列/三列卡片网格展示
            val wide = maxWidth >= 720.dp
            val gridColumns = when {
                maxWidth >= 1040.dp -> 3
                maxWidth >= 720.dp -> 2
                else -> 1
            }
            val horizontalPad = if (wide) 22.dp else 14.dp
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier
                        .fillMaxHeight()
                        .widthIn(max = 1020.dp)
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad),
                ) {
                    Spacer(Modifier.height(12.dp))
                    WeSegmented(options = tabs, selectedIndex = tab, onSelect = { tab = it })
                    Spacer(Modifier.height(10.dp))
                    SearchRow(query = query, onQueryChange = { query = it })
                    Spacer(Modifier.height(6.dp))
                    when (tab) {
                        0 -> OrgTab(
                            departments = departments,
                            users = filteredUsers,
                            expanded = expanded,
                            onToggle = { id ->
                                expanded = if (expanded.contains(id)) expanded - id else expanded + id
                            },
                            onOpenUser = onOpenUser,
                            meId = meId,
                            listState = orgListState,
                            allowEntryAnim = allowEntryAnim,
                        )
                        1 -> {
                            if (friends.isEmpty()) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    WeEmptyState(
                                        title = if (strings === ZhStrings) "还没有好友" else "No friends yet",
                                        hint = if (strings === ZhStrings) "在全部成员里发起申请。" else "Send a request from Everyone.",
                                    )
                                }
                            } else {
                                UsersGridList(
                                    users = friends,
                                    columns = gridColumns,
                                    listState = friendsListState,
                                    allowEntryAnim = allowEntryAnim,
                                    keyPrefix = "friend",
                                    onOpenUser = onOpenUser,
                                )
                            }
                        }
                        2 -> UsersGridList(
                            users = filteredUsers,
                            columns = gridColumns,
                            listState = allListState,
                            allowEntryAnim = allowEntryAnim,
                            keyPrefix = "all",
                            onOpenUser = onOpenUser,
                        )
                        else -> RequestsTab(
                            requests = requests,
                            users = users,
                            listState = requestsListState,
                            busyId = requestBusyId,
                            onAccept = onAcceptRequest,
                            onReject = onRejectRequest,
                            onWithdraw = onWithdrawRequest,
                            onOpenUser = onOpenUser,
                            allowEntryAnim = allowEntryAnim,
                        )
                    }
                }
            }
        }
    }
}

/** 好友 / 全部成员列表：窄屏单列，宽屏按 2~3 列网格排列，行内成员等宽。 */
@Composable
private fun UsersGridList(
    users: List<WeUser>,
    columns: Int,
    listState: LazyListState,
    allowEntryAnim: Boolean,
    keyPrefix: String,
    onOpenUser: (WeUser) -> Unit,
) {
    val listMotion = rememberWeListMotion(listState)
    val rows = remember(users, columns) { users.chunked(columns) }
    LazyColumn(Modifier.fillMaxSize(), state = listState) {
        itemsIndexed(
            items = rows,
            key = { _, chunk -> "$keyPrefix-${chunk.first().id}" },
        ) { index, chunk ->
            Column(Modifier.weListAppear(listMotion, index = index, enabled = allowEntryAnim)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    chunk.forEach { user ->
                        Box(Modifier.weight(1f)) {
                            UserRow(user = user, onClick = { onOpenUser(user) })
                        }
                    }
                    repeat(columns - chunk.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
                org.wepo2021.office.designsystem.material.WeDivider(
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
        }
        item { Spacer(Modifier.height(96.dp)) }
    }
}

@Composable
private fun OrgTab(
    departments: List<WeDepartment>,
    users: List<WeUser>,
    expanded: Set<String>,
    onToggle: (String) -> Unit,
    onOpenUser: (WeUser) -> Unit,
    meId: String?,
    listState: LazyListState = rememberLazyListState(),
    allowEntryAnim: Boolean = true,
) {
    val colors = WeTheme.colors
    val strings = LocalStrings.current
    val grouped = remember(users) { users.groupBy { it.deptId ?: "" } }
    val listMotion = rememberWeListMotion(listState)

    LazyColumn(Modifier.fillMaxSize(), state = listState) {
        if (departments.isEmpty()) {
            item {
                WeEmptyState(
                    title = if (strings === ZhStrings) "没有部门信息" else "No departments",
                    hint = if (strings === ZhStrings) "可以在「全部成员」里直接找人。" else "Use Everyone to find people.",
                )
            }
        }
        itemsIndexed(departments, key = { _, it -> it.id }) { index, dept ->
            val isOpen = expanded.contains(dept.id)
            val members = grouped[dept.id].orEmpty()
            Column(Modifier.weListAppear(listMotion, index = index, enabled = allowEntryAnim)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .pressable(onClick = { onToggle(dept.id) })
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeIcon(
                        icon = if (isOpen) WeIcons.ChevronDown else WeIcons.ChevronRight,
                        contentDescription = null,
                        size = 14.dp,
                        tint = colors.ink3,
                    )
                    Spacer(Modifier.width(10.dp))
                    WeText(
                        text = dept.name,
                        style = WeTheme.type.headline,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                    WeText(
                        text = "${dept.memberCount.coerceAtLeast(members.size)}",
                        style = WeTheme.type.caption1,
                        color = colors.ink3,
                    )
                }
                if (isOpen) {
                    if (members.isEmpty()) {
                        WeText(
                            text = if (strings === ZhStrings) "该部门暂无可见成员" else "No visible members",
                            style = WeTheme.type.caption1,
                            color = colors.ink3,
                            modifier = Modifier.padding(start = 40.dp, bottom = 10.dp),
                        )
                    } else {
                        val visibleMembers = members.filter { it.id != meId }
                        visibleMembers.forEachIndexed { memberIndex, user ->
                            UserRow(user = user, onClick = { onOpenUser(user) }, indented = true)
                            if (memberIndex != visibleMembers.lastIndex) {
                                org.wepo2021.office.designsystem.material.WeDivider(
                                    modifier = Modifier.padding(start = 36.dp, end = 8.dp),
                                )
                            }
                        }
                    }
                }
                org.wepo2021.office.designsystem.material.WeDivider(
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
        }
        item { Spacer(Modifier.height(96.dp)) }
    }
}

@Composable
private fun UserRow(user: WeUser, onClick: () -> Unit, indented: Boolean = false) {
    val colors = WeTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r8))
            .pressable(onClick = onClick, scaleDown = 0.985f)
            .padding(start = if (indented) 26.dp else 8.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeAvatar(name = user.name, size = 38.dp, url = user.avatarUrl, online = user.online)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeText(
                    text = user.name,
                    style = WeTheme.type.headline,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (user.verified) {
                    Spacer(Modifier.width(5.dp))
                    WeVerifiedBadge(15.dp)
                }
                if (user.isFrozen) {
                    Spacer(Modifier.width(6.dp))
                    WeChip(text = if (LocalStrings.current === ZhStrings) "已冻结" else "Frozen", tone = colors.danger)
                }
            }
            val subtitle = listOfNotNull(user.title, user.deptName).joinToString(" · ")
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                WeText(
                    text = subtitle,
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 好友申请：收到的可接受/拒绝，发出的可撤回，已处理的展示状态。 */
@Composable
private fun RequestsTab(
    requests: List<WeFriendRequest>,
    users: List<WeUser>,
    listState: LazyListState,
    busyId: String?,
    onAccept: (WeFriendRequest) -> Unit,
    onReject: (WeFriendRequest) -> Unit,
    onWithdraw: (WeFriendRequest) -> Unit,
    onOpenUser: (WeUser) -> Unit,
    allowEntryAnim: Boolean = true,
) {
    val colors = WeTheme.colors
    val strings = LocalStrings.current
    val zh = strings === ZhStrings
    val listMotion = rememberWeListMotion(listState)
    val sorted = requests.sortedWith(
        compareByDescending<WeFriendRequest> { it.incoming && it.status == "pending" }
            .thenByDescending { it.status == "pending" }
            .thenByDescending { it.createdAt },
    )
    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (sorted.isEmpty()) {
            item {
                WeEmptyState(
                    title = if (zh) "没有好友申请" else "No friend requests",
                    hint = if (zh) "别人向你发起好友申请时会显示在这里。" else "Incoming friend requests show up here.",
                )
            }
        }
        itemsIndexed(sorted, key = { _, it -> "req-${it.id}" }) { index, request ->
            val peerId = if (request.incoming) request.fromUserId else request.toUserId
            val peer = users.firstOrNull { it.id == peerId }
            val name = peer?.name ?: request.fromName.ifBlank { peerId }
            val pending = request.status == "pending"
            val busy = busyId == request.id
            Row(
                Modifier
                    .weListAppear(listMotion, index = index, enabled = allowEntryAnim)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surface)
                    .pressable(enabled = peer != null, scaleDown = 0.98f, onClick = { peer?.let(onOpenUser) })
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WeAvatar(name = name, size = 38.dp, url = peer?.avatarUrl, online = peer?.online == true)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WeText(
                            text = name,
                            style = WeTheme.type.callout,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(6.dp))
                        WeChip(
                            text = when {
                                request.status == "accepted" -> if (zh) "已通过" else "Accepted"
                                request.status == "rejected" -> if (zh) "已拒绝" else "Rejected"
                                request.status == "withdrawn" -> if (zh) "已撤回" else "Withdrawn"
                                request.incoming -> if (zh) "待处理" else "Pending"
                                else -> if (zh) "等待对方确认" else "Awaiting"
                            },
                            tone = when (request.status) {
                                "accepted" -> colors.accent
                                "rejected" -> colors.danger
                                else -> colors.ink2
                            },
                        )
                    }
                    val sub = listOfNotNull(
                        if (request.incoming) (if (zh) "请求添加你为好友" else "Wants to add you") else (if (zh) "你发出的申请" else "Sent by you"),
                        request.message.takeIf { it.isNotBlank() },
                        TimeFormat.listLabel(request.createdAt),
                    ).joinToString(" · ")
                    WeText(
                        text = sub,
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (pending && request.incoming) {
                    Spacer(Modifier.width(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RequestAction(if (zh) "拒绝" else "Reject", enabled = !busy, danger = true) { onReject(request) }
                        RequestAction(if (zh) "通过" else "Accept", enabled = !busy, primary = true) { onAccept(request) }
                    }
                } else if (pending) {
                    Spacer(Modifier.width(6.dp))
                    RequestAction(if (zh) "撤回" else "Withdraw", enabled = !busy) { onWithdraw(request) }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        item { Spacer(Modifier.height(96.dp)) }
    }
}

@Composable
private fun RequestAction(
    label: String,
    enabled: Boolean,
    primary: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    Box(
        Modifier
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(if (primary) colors.header else colors.surfaceSunken)
            .pressable(enabled = enabled, onClick = onClick, scaleDown = 0.94f)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        WeText(
            text = label,
            style = WeTheme.type.caption1,
            color = when {
                !enabled -> colors.ink3
                primary -> colors.headerInk
                danger -> colors.danger
                else -> colors.ink2
            },
            maxLines = 1,
        )
    }
}

@Composable
private fun SearchRow(query: String, onQueryChange: (String) -> Unit) {
    val colors = WeTheme.colors
    val strings = LocalStrings.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(WeRadius.r10))
            .background(colors.surface)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeIcon(WeIcons.Search, contentDescription = null, size = 14.dp, tint = colors.ink3)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                WeText(
                    text = if (strings === ZhStrings) "搜索成员" else "Search people",
                    style = WeTheme.type.subhead,
                    color = colors.ink3,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                textStyle = WeTheme.type.subhead.copy(color = colors.ink),
                singleLine = true,
                cursorBrush = SolidColor(colors.ink),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun roleLabel(role: String, zh: Boolean): String = when (role) {
    "admin" -> if (zh) "平台管理员" else "Admin"
    "exec" -> if (zh) "高管" else "Executive"
    "manager" -> if (zh) "管理者" else "Manager"
    "bot" -> if (zh) "助手" else "Assistant"
    else -> if (zh) "员工" else "Employee"
}

private fun ageOf(birthDate: String?): Int? {
    if (birthDate == null || !Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(birthDate)) return null
    val birth = runCatching { java.time.LocalDate.parse(birthDate) }.getOrNull() ?: return null
    val now = java.time.LocalDate.now()
    var age = now.year - birth.year
    if (now.monthValue < birth.monthValue || (now.monthValue == birth.monthValue && now.dayOfMonth < birth.dayOfMonth)) age -= 1
    return age.takeIf { it in 0..100 }
}

/** 个人资料：封面图 + 头像 + 在线状态 + 角色标签 + 完整资料卡，整页可滚动，小屏也不会被截断。 */
@Composable
fun UserDetailScreen(
    user: WeUser,
    isFriend: Boolean,
    onBack: () -> Unit,
    /** 发送好友申请：必须附带申请原因（1~200 字）。 */
    onAddFriend: (String, String) -> Unit,
    onStartChat: (String) -> Unit,
    blocked: Boolean = false,
    outgoingPending: Boolean = false,
    onRemoveFriend: (String) -> Unit = {},
    onToggleBlock: (String, Boolean) -> Unit = { _, _ -> },
    /** 查看自己的主页：隐藏加好友/发消息/拉黑等对他人操作。 */
    isSelf: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val strings = LocalStrings.current
    val zh = strings === ZhStrings
    var showReasonSheet by rememberSaveable { mutableStateOf(false) }
    var reason by rememberSaveable { mutableStateOf("") }
    var reasonError by remember { mutableStateOf<String?>(null) }
    WeScreen(modifier = modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            // ---- 封面图（未设置封面时用墨绿渐变兜底）----
            Box(Modifier.fillMaxWidth().height(190.dp)) {
                if (!user.coverUrl.isNullOrBlank()) {
                    WeAsyncImage(
                        url = user.coverUrl,
                        contentDescription = if (zh) "封面" else "Cover",
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            if (user.coverUrl.isNullOrBlank()) {
                                Brush.verticalGradient(listOf(colors.header, colors.header.copy(alpha = 0.72f)))
                            } else {
                                Brush.verticalGradient(
                                    listOf(
                                        colors.header.copy(alpha = 0.18f),
                                        colors.page.copy(alpha = 0.82f),
                                    ),
                                )
                            },
                        ),
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 12.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    org.wepo2021.office.designsystem.material.WeGlassBackButton(
                        label = if (zh) "返回" else "Back",
                        onClick = onBack,
                        tint = colors.headerInk,
                        onDark = true,
                    )
                    Spacer(Modifier.width(4.dp))
                    WeText(
                        text = when {
                            isSelf -> if (zh) "我的资料" else "My profile"
                            else -> if (zh) "成员资料" else "Profile"
                        },
                        style = WeTheme.type.headline,
                        color = colors.headerInk,
                    )
                    Spacer(Modifier.weight(1f))
                    WeText(
                        text = "维科办公 WEPO",
                        style = WeTheme.type.caption2,
                        color = colors.headerInk.copy(alpha = 0.8f),
                    )
                }
            }

            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                // ---- 头像 + 姓名 + 状态标签 ----
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        WeAvatar(name = user.name, size = 76.dp, url = user.avatarUrl)
                        if (user.online) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(colors.page)
                                    .padding(3.dp)
                                    .clip(CircleShape)
                                    .background(colors.blue),
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WeText(
                                text = user.name,
                                style = WeTheme.type.title2,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (user.verified) {
                                Spacer(Modifier.width(6.dp))
                                WeVerifiedBadge(18.dp)
                            }
                        }
                        val subtitle = listOfNotNull(user.title, user.deptName).joinToString(" · ")
                        if (subtitle.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            WeText(
                                text = subtitle,
                                style = WeTheme.type.caption1,
                                color = colors.ink3,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(7.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WeChip(text = roleLabel(user.role, zh), tone = colors.accent)
                            WeChip(
                                text = if (user.online) (if (zh) "在线" else "Online") else (if (zh) "离线" else "Offline"),
                                tone = if (user.online) colors.blue else colors.ink3,
                            )
                            if (isFriend) WeChip(text = if (zh) "好友" else "Friend", tone = colors.accent)
                            if (user.isFrozen) {
                                WeChip(text = if (zh) "账号已冻结" else "Frozen", tone = colors.danger)
                            }
                        }
                    }
                }

                if (!isSelf) {
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (isFriend) {
                            org.wepo2021.office.designsystem.material.WeButton(
                                text = if (zh) "发消息" else "Message",
                                onClick = { onStartChat(user.id) },
                                modifier = Modifier.weight(1f),
                            )
                        } else if (outgoingPending) {
                            org.wepo2021.office.designsystem.material.WeButton(
                                text = if (zh) "好友申请待确认" else "Request pending",
                                onClick = {},
                                enabled = false,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            org.wepo2021.office.designsystem.material.WeButton(
                                text = if (zh) "添加好友" else "Add friend",
                                onClick = {
                                    // 发送好友申请前必须填写申请原因
                                    reason = ""
                                    reasonError = null
                                    showReasonSheet = true
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (isFriend) {
                            org.wepo2021.office.designsystem.material.WeButton(
                                text = if (zh) "删除好友" else "Remove friend",
                                onClick = { onRemoveFriend(user.id) },
                                variant = org.wepo2021.office.designsystem.material.WeButtonVariant.Secondary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        org.wepo2021.office.designsystem.material.WeButton(
                            text = if (blocked) (if (zh) "移出黑名单" else "Unblock") else (if (zh) "拉黑" else "Block"),
                            onClick = { onToggleBlock(user.id, !blocked) },
                            variant = org.wepo2021.office.designsystem.material.WeButtonVariant.Danger,
                            haptic = if (blocked) WeHaptic.Tap else WeHaptic.Heavy,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (blocked) {
                        Spacer(Modifier.height(8.dp))
                        WeText(
                            text = if (zh) "已拉黑：对方发来的好友申请会被自动拒绝且不提醒。" else "Blocked: their friend requests are rejected silently.",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WeRadius.r12))
                        .background(colors.surface)
                        .border(1.dp, colors.line, RoundedCornerShape(WeRadius.r12))
                        .padding(14.dp),
                ) {
                    org.wepo2021.office.designsystem.material.WeKeyValueRow(
                        key = if (zh) "部门" else "Department",
                        value = user.deptName ?: "—",
                    )
                    org.wepo2021.office.designsystem.material.WeKeyValueRow(
                        key = if (zh) "职务" else "Title",
                        value = user.title ?: "—",
                    )
                    if (!user.employeeNo.isNullOrBlank()) {
                        org.wepo2021.office.designsystem.material.WeKeyValueRow(
                            key = if (zh) "工号" else "Employee No.",
                            value = user.employeeNo.orEmpty(),
                        )
                    }
                    org.wepo2021.office.designsystem.material.WeKeyValueRow(
                        key = if (zh) "邮箱" else "Email",
                        value = user.email ?: "—",
                    )
                    org.wepo2021.office.designsystem.material.WeKeyValueRow(
                        key = if (zh) "手机" else "Phone",
                        value = user.safePhone.ifBlank { "—" },
                    )
                    if (!user.gender.isNullOrBlank()) {
                        org.wepo2021.office.designsystem.material.WeKeyValueRow(
                            key = if (zh) "性别" else "Gender",
                            value = user.gender.orEmpty(),
                        )
                    }
                    if (!user.birthDate.isNullOrBlank()) {
                        val age = ageOf(user.birthDate)
                        org.wepo2021.office.designsystem.material.WeKeyValueRow(
                            key = if (zh) "生日" else "Birthday",
                            value = user.birthDate.orEmpty() + (age?.let { if (zh) " · $it 岁" else " · $it" } ?: ""),
                        )
                    }
                    if (!user.joinDate.isNullOrBlank()) {
                        org.wepo2021.office.designsystem.material.WeKeyValueRow(
                            key = if (zh) "入职" else "Joined",
                            value = user.joinDate.orEmpty(),
                        )
                    }
                    org.wepo2021.office.designsystem.material.WeKeyValueRow(
                        key = if (zh) "角色" else "Role",
                        value = roleLabel(user.role, zh),
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // 好友申请原因填写弹层（必须填写才能发送；API 通过 message 字段附带原因）
    if (showReasonSheet) {
        WeSheet(
            onDismiss = { showReasonSheet = false },
            title = if (zh) "好友申请" else "Friend request",
            subtitle = if (zh) {
                "请填写申请原因，对方会在好友申请里看到你的留言。"
            } else {
                "Tell them why you'd like to connect. They'll see it with your request."
            },
        ) {
            val maxLen = 200
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surfaceSunken)
                    .border(
                        width = 1.dp,
                        color = if (reasonError != null) colors.danger else colors.line,
                        shape = RoundedCornerShape(WeRadius.r12),
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (reason.isBlank()) {
                    WeText(
                        text = if (zh) {
                            "例如：我是市场部张三，想加你沟通项目协作"
                        } else {
                            "e.g. I'm Alex from Marketing — reaching out about the project."
                        },
                        style = WeTheme.type.body,
                        color = colors.ink3,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
                BasicTextField(
                    value = reason,
                    onValueChange = { next ->
                        if (next.length <= maxLen) {
                            reason = next
                            reasonError = null
                        }
                    },
                    textStyle = WeTheme.type.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.ink),
                    modifier = Modifier.fillMaxWidth().height(88.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                reasonError?.let { err ->
                    WeText(
                        text = err,
                        style = WeTheme.type.caption1,
                        color = colors.danger,
                        modifier = Modifier.weight(1f),
                    )
                } ?: Spacer(Modifier.weight(1f))
                WeText(text = "${reason.length}/$maxLen", style = WeTheme.type.caption2, color = colors.ink3)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                org.wepo2021.office.designsystem.material.WeButton(
                    text = if (zh) "取消" else "Cancel",
                    onClick = { showReasonSheet = false },
                    variant = org.wepo2021.office.designsystem.material.WeButtonVariant.Secondary,
                    modifier = Modifier.weight(1f),
                )
                org.wepo2021.office.designsystem.material.WeButton(
                    text = if (zh) "发送申请" else "Send request",
                    onClick = {
                        val text = reason.trim()
                        if (text.isBlank()) {
                            reasonError = if (zh) "请填写好友申请原因" else "Please enter a reason"
                        } else {
                            onAddFriend(user.id, text)
                            showReasonSheet = false
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

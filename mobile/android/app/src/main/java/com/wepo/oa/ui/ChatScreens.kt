package com.wepo.oa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wepo.oa.data.AppState
import com.wepo.oa.data.Conversation
import com.wepo.oa.data.Notification
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.OnAccent
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.util.relativeTime
import kotlinx.coroutines.launch

@Composable
fun ChatListScreen(state: AppState, onOpenConversation: ((String) -> Unit)? = null) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val dockInset = com.wepo.oa.LocalDockInset.current
    var filter by remember { mutableStateOf(0) }
    val listState = rememberPersistentLazyListState("chatlist:$filter")
    val me = boot.me
    val counts = state.counts
    val unreadNotifications = counts.notifications
    val unreadConversations = counts.conversations

    val conversations = remember(boot.conversations, boot.messages, filter) {
        val base = boot.conversations.filter { conv ->
            when (filter) {
                1 -> (boot.unreadCounts[conv.id] ?: 0) > 0
                2 -> conv.type == "group" || conv.type == "system"
                else -> true
            }
        }
        base.sortedWith(
            compareByDescending<Conversation> { it.pinned.contains(me.id) }
                .thenByDescending { state.lastMessage(it.id)?.createdAt ?: it.createdAt }
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "消息",
            subtitle = "${boot.tenant.name} · ${boot.tenant.slogan}",
            actions = {
                SmallAction("搜索") { state.push("search") }
                SmallAction("＋") { state.push("new-chat") }
            }
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("全部", "未读", "群聊").forEachIndexed { index, label ->
                val filterCount = when (index) {
                    1 -> unreadConversations
                    else -> 0
                }
                Chip(
                    if (filterCount > 0) "$label · $filterCount" else label,
                    selected = filter == index
                ) { filter = index }
            }
        }
        if (counts.friendRequests + counts.approvals + counts.documents + counts.todos + counts.announcements > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                MessageCategoryChip("好友", counts.friendRequests) { state.openFriendRequests() }
                MessageCategoryChip("审批", counts.approvals) { state.push("approvals") }
                MessageCategoryChip("公文", counts.documents) { state.push("documents") }
                MessageCategoryChip("待办", counts.todos) { state.push("calendar") }
                MessageCategoryChip("公告", counts.announcements) { state.push("announcements") }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressClickable(pressScale = 0.99f) { state.push("notifications") }
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(42.dp).background(Acid),
                contentAlignment = Alignment.Center
            ) {
                Text("N", fontSize = 16.sp, fontWeight = FontWeight.Black, color = OnAccent)
            }
            Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                Text("系统通知", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(
                    text = if (unreadNotifications > 0) "$unreadNotifications 条未读提醒" else "暂无未读提醒",
                    fontSize = 11.sp,
                    color = Muted
                )
            }
            if (unreadNotifications > 0) {
                FriendCountBadge(unreadNotifications, noun = "条未读系统通知")
            }
        }
        Hairline()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = dockInset)
        ) {
            itemsIndexed(conversations, key = { _, conv -> conv.id }) { index, conv ->
                StaggeredAppear(index = index, key = conv.id) {
                    ConversationRow(state, conv, onClick = {
                        if (onOpenConversation != null) onOpenConversation(conv.id) else state.push("chat", conv.id)
                    })
                }
            }
            if (conversations.isEmpty()) {
                item { EmptyState("暂无会话", "点击右上角 ＋ 发起单聊或群聊") }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun MessageCategoryChip(label: String, count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .background(if (count > 0) Paper2 else Paper)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
        if (count > 0) {
            Spacer(Modifier.width(5.dp))
            FriendCountBadge(
                count = count,
                noun = when (label) {
                    "好友" -> "条待处理好友申请"
                    "待办" -> "项未完成待办"
                    "公告" -> "条未读公告"
                    else -> "项待处理$label"
                }
            )
        }
    }
}

@Composable
private fun ConversationRow(state: AppState, conv: Conversation, onClick: () -> Unit = { state.push("chat", conv.id) }) {
    val me = state.me
    val last = state.lastMessage(conv.id)
    val unread = state.unreadOf(conv.id)
    val muted = conv.muted.contains(me?.id)
    val pinned = conv.pinned.contains(me?.id)
    val peer = if (conv.type == "direct") {
        state.userById(conv.memberIds.firstOrNull { it != me?.id })
    } else null
    // onlineVersion 变化时刷新在线点；不触发会话列表全量数据重载。
    state.onlineVersion
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressClickable(pressScale = 0.985f) { onClick() }
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(
            name = state.conversationName(conv),
            user = peer,
            size = 46.dp,
            state = state,
            showOnline = conv.type == "direct",
            imageUrl = if (conv.type == "group" && conv.avatarVersion > 0) {
                "/api/conversations/${conv.id}/avatar?v=${conv.avatarVersion}"
            } else null
        )
        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = state.conversationName(conv),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (conv.type == "direct") {
                    Spacer(Modifier.width(5.dp))
                    VerifiedBadge(state, peer?.id, size = 14.dp)
                }
                if (conv.allHands == true || conv.departmentId != null) {
                    Spacer(Modifier.width(5.dp))
                    Badge(if (conv.allHands == true) "全员" else "部门")
                }
                if (conv.type == "direct" && peer?.online == true) {
                    Spacer(Modifier.width(5.dp))
                    Box(Modifier.size(6.dp).background(Color(0xFF087F5B)))
                    Text(
                        "在线",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF075E46),
                        modifier = Modifier.padding(start = 3.dp)
                    )
                }
                if (pinned) {
                    Spacer(Modifier.width(5.dp))
                    Text("置顶", fontSize = 9.sp, color = Faint)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = relativeTime(last?.createdAt ?: conv.createdAt),
                    fontSize = 10.sp,
                    color = Faint
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = buildString {
                        if (conv.type == "group" && last != null) {
                            append(state.lastSenderName(last)).append("：")
                        }
                        append(state.previewText(last))
                    },
                    fontSize = 12.sp,
                    color = if (unread > 0) Ink else Muted,
                    localize = false,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (muted) {
                    Text("静音", fontSize = 9.sp, color = Faint, modifier = Modifier.padding(start = 6.dp))
                }
                if (unread > 0) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .background(if (muted) Line else Ink)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (unread > 99) "99+" else "$unread",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (muted) Muted else Paper
                        )
                    }
                }
            }
        }
    }
    Hairline(Line)
}

@Composable
fun NewChatScreen(state: AppState) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(0) }
    val newChatListState = rememberPersistentLazyListState("newchat:$mode")
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var groupName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var friendRequiredFor by remember { mutableStateOf<String?>(null) }

    val users = boot.users.filter { it.id != boot.me.id && it.role != "bot" }
    val filtered = users.filter {
        query.isBlank() || it.name.contains(query, true) || it.title.contains(query, true) || it.employeeNo.contains(query, true)
    }

    fun create() {
        if (busy) return
        if (mode == 1 && selected.isEmpty()) {
            error = "请选择至少一名成员"
            return
        }
        busy = true
        error = ""
        scope.launch {
            try {
                val response = if (mode == 0) {
                    val peer = selected.firstOrNull() ?: throw Exception("请选择一名成员")
                    state.api.createConversation("direct", null, listOf(peer))
                } else {
                    state.api.createConversation("group", groupName.ifBlank { "未命名群聊" }, selected.toList())
                }
                state.refresh()
                state.pop()
                state.push("chat", response.conversation.id)
            } catch (e: Exception) {
                if (mode == 0 && e is com.wepo.oa.data.ApiException && e.friendRequired) {
                    friendRequiredFor = selected.firstOrNull()
                } else {
                    error = state.sanitizeError(e.message)
                }
            } finally {
                busy = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(title = "发起会话", subtitle = "单聊或群聊", onBack = { state.pop() })
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Chip("单聊", selected = mode == 0) { mode = 0; selected = emptySet() }
            Chip("群聊", selected = mode == 1) { mode = 1; selected = emptySet() }
        }
        if (mode == 1) {
            Box(modifier = Modifier.padding(horizontal = 18.dp)) {
                WField("群聊名称", groupName, { groupName = it }, "例如：产品周会")
            }
        }
        Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
            WField("搜索成员", query, { query = it }, "姓名 / 职位 / 工号")
        }
        if (error.isNotBlank()) {
            Text(error, fontSize = 11.sp, color = Danger, modifier = Modifier.padding(horizontal = 18.dp))
        }
        LazyColumn(state = newChatListState, modifier = Modifier.weight(1f)) {
            items(filtered, key = { it.id }) { user ->
                val checked = selected.contains(user.id)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selected = if (mode == 0) setOf(user.id) else {
                                if (checked) selected - user.id else selected + user.id
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(user = user, size = 38.dp, state = state, showOnline = true)
                    Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(user.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Text("${user.title} · ${state.deptName(user.deptId)}", fontSize = 10.sp, color = Muted)
                    }
                    Checkbox(
                        checked = checked,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(checkedColor = Ink, uncheckedColor = Faint)
                    )
                }
            }
        }
        Box(modifier = Modifier.padding(18.dp)) {
            PrimaryButton(if (busy) "正在创建…" else "开始会话", enabled = !busy) { create() }
        }
    }
    friendRequiredFor?.let { userId ->
        FriendRequiredDialog(state, userId) { friendRequiredFor = null }
    }
}

@Composable
fun SearchScreen(state: AppState) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<com.wepo.oa.data.SearchResult?>(null) }
    val searchListState = rememberPersistentLazyListState("search")
    var busy by remember { mutableStateOf(false) }

    fun runSearch() {
        if (query.isBlank()) {
            state.error("请输入搜索关键词")
            return
        }
        busy = true
        scope.launch {
            try {
                result = state.api.search(query)
            } catch (e: Exception) {
                state.toast(e.message ?: "搜索失败")
            } finally {
                busy = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(title = "全局搜索", onBack = { state.pop() })
        Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
            WField("搜索", query, { query = it }, "联系人、消息、公文、公告、文件、审批")
        }
        Box(modifier = Modifier.padding(horizontal = 18.dp)) {
            PrimaryButton(if (busy) "搜索中…" else "搜索", enabled = !busy) { runSearch() }
        }
        Spacer(Modifier.height(10.dp))
        val data = result
        if (data == null) {
            EmptyState("输入关键词开始搜索", "覆盖组织、消息、流程与云端文件")
            return@Column
        }
        LazyColumn(state = searchListState, modifier = Modifier.fillMaxSize()) {
            if (data.contacts.isNotEmpty()) {
                item { SectionLabel("联系人", "${data.contacts.size}") }
                items(data.contacts, key = { "u" + it.id }) { user ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.push("profile", user.id) }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(user = user, size = 36.dp, state = state)
                        Column(modifier = Modifier.padding(start = 12.dp)) {
                            Text(user.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
                            Text("${user.title} · ${state.deptName(user.deptId)}", fontSize = 10.sp, color = Muted)
                        }
                    }
                }
            }
            if (data.messages.isNotEmpty()) {
                item { SectionLabel("消息", "${data.messages.size}") }
                items(data.messages.take(12), key = { "m" + it.id }) { message ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.push("chat", message.conversationId) }
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = state.conversationById(message.conversationId)?.let { state.conversationName(it) } ?: "会话",
                            fontSize = 11.sp,
                            color = Muted
                        )
                        Text(state.previewText(message), fontSize = 13.sp, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, localize = false)
                    }
                }
            }
            if (data.documents.isNotEmpty()) {
                item { SectionLabel("公文", "${data.documents.size}") }
                items(data.documents, key = { "d" + it.id }) { doc ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.push("documents") }
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(doc.title, fontSize = 13.sp, color = Ink, modifier = Modifier.weight(1f))
                        Text(doc.status, fontSize = 10.sp, color = Muted)
                    }
                }
            }
            if (data.announcements.isNotEmpty()) {
                item { SectionLabel("公告", "${data.announcements.size}") }
                items(data.announcements, key = { "a" + it.id }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.push("announcements") }
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(item.title, fontSize = 13.sp, color = Ink, modifier = Modifier.weight(1f))
                        Text(item.scope, fontSize = 10.sp, color = Muted)
                    }
                }
            }
            if (data.files.isNotEmpty()) {
                item { SectionLabel("文件", "${data.files.size}") }
                items(data.files, key = { "f" + it.id }) { file ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.push("tools") }
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(file.name, fontSize = 13.sp, color = Ink, modifier = Modifier.weight(1f))
                        Text(com.wepo.oa.util.fileSize(file.size), fontSize = 10.sp, color = Muted)
                    }
                }
            }
            if (data.approvals.isNotEmpty()) {
                item { SectionLabel("审批", "${data.approvals.size}") }
                items(data.approvals, key = { "ap" + it.id }) { approval ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.push("approvals") }
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(approval.title, fontSize = 13.sp, color = Ink, modifier = Modifier.weight(1f))
                        Text(com.wepo.oa.util.statusLabel(approval.status), fontSize = 10.sp, color = Muted)
                    }
                }
            }
            if (data.contacts.isEmpty() && data.messages.isEmpty() && data.documents.isEmpty() &&
                data.announcements.isEmpty() && data.files.isEmpty() && data.approvals.isEmpty()
            ) {
                item { EmptyState("没有找到相关内容", "换个关键词试试") }
            }
        }
    }
}

@Composable
fun NotificationsScreen(state: AppState) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val items = boot.notifications.sortedByDescending { it.createdAt }
    val notificationsListState = rememberPersistentLazyListState("notifications")

    fun open(item: Notification) {
        scope.launch {
            runCatching { state.api.readNotification(item.id) }
            state.refresh()
        }
        val link = item.link
        when {
            link.startsWith("/chat/") -> state.push("chat", link.removePrefix("/chat/"))
            link.startsWith("/contacts") -> {
                val requestId = Regex("""[?&]request=([^&]+)""").find(link)?.groupValues?.getOrNull(1)
                val friendId = Regex("""[?&]friend=([^&]+)""").find(link)?.groupValues?.getOrNull(1)
                when {
                    requestId != null || link.contains("friends=requests") -> state.openFriendRequests(requestId)
                    friendId != null -> state.push("profile", friendId)
                    else -> state.openFriendRequests()
                }
            }
            link.startsWith("/approvals") -> state.push("approvals")
            link.startsWith("/documents") -> state.push("documents")
            link.startsWith("/announcements") -> state.push("announcements")
            link.startsWith("/meetings/") -> {
                val id = link.removePrefix("/meetings/")
                state.push(if (item.type == "call") "rtc" else "meeting", id)
            }
            link.startsWith("/meetings") -> state.push("meetings")
            else -> state.toast(item.title)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "系统通知",
            subtitle = "${items.count { !it.read }} 条未读",
            onBack = { state.pop() },
            actions = {
                SmallAction("全部已读") {
                    scope.launch {
                        runCatching { state.api.readAllNotifications() }
                        state.refresh()
                    }
                }
            }
        )
        LazyColumn(state = notificationsListState, modifier = Modifier.fillMaxSize()) {
            items(items, key = { it.id }) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { open(item) }
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .size(7.dp)
                            .background(if (item.read) Line else Acid)
                    )
                    Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                item.title,
                                fontSize = 14.sp,
                                fontWeight = if (item.read) FontWeight.Medium else FontWeight.Bold,
                                color = Ink,
                                modifier = Modifier.weight(1f)
                            )
                            Text(relativeTime(item.createdAt), fontSize = 10.sp, color = Faint)
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(item.body, fontSize = 12.sp, color = Muted, lineHeight = 18.sp)
                    }
                }
                Hairline()
            }
            if (items.isEmpty()) item { EmptyState("暂无通知") }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

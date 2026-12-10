package com.wepo.oa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wepo.oa.data.AppState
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
import com.wepo.oa.util.formatDateTime
import com.wepo.oa.util.relativeTime
import kotlinx.coroutines.launch

private data class AppEntry(val label: String, val desc: String, val route: String, val tab: Int? = null)

private data class AppGroup(val title: String, val index: String, val apps: List<AppEntry>)

@Composable
fun WorkbenchScreen(state: AppState) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val dockInset = com.wepo.oa.LocalDockInset.current
    val listState = rememberPersistentLazyListState("workbench")
    var query by remember { mutableStateOf("") }
    val me = boot.me
    val isAdmin = me.role == "admin" || me.role == "exec"
    val configuration = LocalConfiguration.current
    val appColumns = when {
        configuration.screenWidthDp >= 1200 -> 5
        configuration.screenWidthDp >= 840 -> 4
        else -> 3
    }

    val groups = remember(isAdmin) {
        listOf(
            AppGroup(
                "沟通协作", "01",
                listOf(
                    AppEntry("消息中心", "单聊 · 群聊 · 万人群", "", 0),
                    AppEntry("组织通讯录", "部门与成员", "", 1),
                    AppEntry("企业朋友圈", "动态与互动", "moments"),
                    AppEntry("云端存储", "个人盘与企业盘", "", 5),
                    AppEntry("视频会议", "会议 · 通话 · 纪要", "meetings"),
                    AppEntry("日程待办", "日历与任务", "calendar")
                )
            ),
            AppGroup(
                "办公流程", "02",
                listOf(
                    AppEntry("考勤打卡", "定位打卡 · 外勤", "attendance"),
                    AppEntry("审批中心", "请假 · 报销 · 采购", "approvals"),
                    AppEntry("公文流转", "发文 · 收文 · 签报", "documents"),
                    AppEntry("公告系统", "全员与部门公告", "announcements")
                )
            ),
            AppGroup(
                "组织与人事", "03",
                listOf(
                    AppEntry("人事管理", "档案 · 合同 · 绩效", "hr"),
                    AppEntry("工具箱", "扫一扫 · 收藏 · 传输", "tools")
                )
            ),
            AppGroup(
                "系统", "04",
                buildList {
                    if (isAdmin) add(AppEntry("管理后台", "成员 · 权限 · 审计", "admin"))
                    add(AppEntry("个人设置", "隐私 · 安全 · 更新", "settings"))
                }
            )
        )
    }

    val filteredGroups = if (query.isBlank()) groups else groups.mapNotNull { group ->
        val apps = group.apps.filter { it.label.contains(query, true) || it.desc.contains(query, true) }
        if (apps.isEmpty()) null else group.copy(apps = apps)
    }

    val counts = state.counts
    val pendingApprovals = counts.approvals
    val pendingDocuments = counts.documents
    val unreadAnnouncements = counts.announcements
    val today = com.wepo.oa.util.todayKey()
    val todayRecords = boot.events.filter { it.start.take(10) == today }
    val activeTodos = boot.todos.filter { !it.done && it.ownerId == me.id }
    val notices = boot.announcements.sortedByDescending { it.pinned }.take(3)

    fun open(entry: AppEntry) {
        if (entry.tab != null) {
            state.routes.clear()
            state.tab = entry.tab
        } else {
            state.push(entry.route)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().background(Paper),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = dockInset)
    ) {
        item {
            AppHeader(
                title = "工作台",
                subtitle = "${boot.tenant.name} · ${com.wepo.oa.util.formatDate(com.wepo.oa.util.nowIso())}",
                actions = {
                    SmallAction(if (state.wsState == "online") "在线" else "离线") {}
                }
            )
        }
        item {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF096870), Color(0xFF1C8A78), Color(0xFF48CB9B))
                            )
                        )
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Text(
                        "WEPO · ECOLOGICAL COLLABORATION",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.68f),
                        letterSpacing = 1.5.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(user = me, size = 50.dp, state = state, showOnline = true)
                        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(
                                "${me.name}，${greeting()}",
                                fontSize = if (appColumns >= 4) 22.sp else 19.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${me.title.ifBlank { "成员" }} · ${state.deptName(me.deptId)}",
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.82f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${me.employeeNo.ifBlank { "WEPO" }} · ${boot.tenant.short}",
                                fontSize = 9.sp,
                                color = Color.White.copy(alpha = 0.62f)
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PulsingDot(color = Color(0xFFB9FFD7), size = 7.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "${boot.users.count { it.online }}",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Color.White
                                )
                            }
                            Text("在线成员", fontSize = 9.sp, color = Color.White.copy(alpha = 0.68f))
                        }
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricCard("未读消息", "${state.totalUnread}", Modifier.weight(1f)) { state.routes.clear(); state.tab = 0 }
                MetricCard("待我审批", "$pendingApprovals", Modifier.weight(1f)) { state.push("approvals") }
                MetricCard("进行待办", "${activeTodos.size}", Modifier.weight(1f)) { state.push("calendar") }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickAction("考勤", Icons.Rounded.LocationOn, Modifier.weight(1f)) { state.push("attendance") }
                QuickAction("审批", Icons.Rounded.Assignment, Modifier.weight(1f), pendingApprovals) { state.push("approvals") }
                QuickAction("会议", Icons.Rounded.Videocam, Modifier.weight(1f)) { state.push("meetings") }
                QuickAction("云盘", Icons.Rounded.CloudQueue, Modifier.weight(1f)) { state.routes.clear(); state.tab = 5 }
            }
        }
        item {
            Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                WField("搜索应用", query, { query = it }, "考勤、审批、公文、会议…")
            }
        }
        filteredGroups.forEach { group ->
            item {
                SectionLabel(group.title, group.index)
            }
            item {
                Column(modifier = Modifier.padding(horizontal = 14.dp)) {
                    group.apps.chunked(appColumns).forEach { rowApps ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowApps.forEachIndexed { column, entry ->
                                StaggeredAppear(
                                    index = column,
                                    key = entry.label,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    val entryCount = when (entry.route) {
                                        "approvals" -> counts.approvals
                                        "documents" -> counts.documents
                                        "calendar" -> counts.todos
                                        "announcements" -> counts.announcements
                                        else -> if (entry.tab == 0) counts.messages else 0
                                    }
                                    AppCard(entry, Modifier.fillMaxWidth(), entryCount) { open(entry) }
                                }
                            }
                            repeat(appColumns - rowApps.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        if (filteredGroups.isEmpty()) {
            item { EmptyState("没有匹配的应用", "换个关键词试试") }
        }
        item { SectionLabel("今日日程", "${todayRecords.size}") }
        if (todayRecords.isEmpty()) {
            item {
                Text(
                    "今天没有安排，享受一段完整的专注时间。",
                    fontSize = 12.sp,
                    color = Muted,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                )
            }
        } else {
            items(todayRecords, key = { it.id }) { event ->
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).background(Acid))
                        Text(
                            event.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Ink,
                            modifier = Modifier.padding(start = 8.dp).weight(1f)
                        )
                        Text(relativeTime(event.start), fontSize = 10.sp, color = Muted)
                    }
                    Text(
                        "${formatDateTime(event.start)} · ${event.location.ifBlank { "未设置地点" }}",
                        fontSize = 10.sp,
                        color = Faint,
                        modifier = Modifier.padding(start = 14.dp, top = 2.dp)
                    )
                }
            }
        }
        item { SectionLabel("待办任务", "${activeTodos.size} 项未完成") }
        items(activeTodos, key = { it.id }) { todo ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(Paper2)
                        .then(Modifier)
                        .clickable {
                            scope.launch {
                                runCatching { state.api.updateTodo(todo.id, true) }
                                state.refresh()
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("✓", fontSize = 10.sp, color = Muted)
                }
                Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                    Text(todo.title, fontSize = 13.sp, color = Ink, fontWeight = FontWeight.Medium)
                    Text("截止 ${relativeTime(todo.due)} · ${priorityLabel(todo.priority)}", fontSize = 9.sp, color = Faint)
                }
            }
        }
        item {
            SectionLabel(
                "最新公告",
                if (unreadAnnouncements > 0) "$unreadAnnouncements 条未读 / ${boot.announcements.size} 条"
                else "${boot.announcements.size} 条"
            )
        }
        items(notices, key = { it.id }) { notice ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressClickable(pressScale = 0.99f) { state.push("announcements") }
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (notice.pinned) {
                        Badge("置顶")
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        notice.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(relativeTime(notice.createdAt), fontSize = 9.sp, color = Faint)
                }
                Text(
                    notice.content.replace("\n", " "),
                    fontSize = 11.sp,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Hairline(Line)
        }
        item { Spacer(Modifier.height(28.dp)) }
    }
}

private fun greeting(): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when {
        hour < 6 -> "夜深了"
        hour < 11 -> "早上好"
        hour < 14 -> "中午好"
        hour < 18 -> "下午好"
        else -> "晚上好"
    }
}

private fun priorityLabel(priority: String): String = when (priority) {
    "high" -> "高优先级"
    "low" -> "低优先级"
    else -> "中优先级"
}

@Composable
private fun QuickAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    badge: Int = 0,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .wepoCard()
            .pressClickable(pressScale = 0.96f, onClick = onClick)
            .padding(vertical = 11.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            Icon(icon, contentDescription = label, tint = Ink, modifier = Modifier.size(21.dp))
            if (badge > 0) {
                Text(
                    if (badge > 99) "99+" else badge.toString(),
                    color = Color.White,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(start = 13.dp, bottom = 11.dp)
                        .background(Danger)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Ink)
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .heightIn(min = 78.dp)
            .wepoCard(radius = 18.dp)
            .pressClickable(pressScale = 0.96f) { onClick() }
            .padding(horizontal = 15.dp, vertical = 13.dp)
    ) {
        Text(value, fontSize = 24.sp, fontWeight = FontWeight.Black, color = Ink)
        Text(label, fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AppCard(entry: AppEntry, modifier: Modifier, count: Int = 0, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .heightIn(min = 96.dp)
            .wepoCard(radius = 18.dp)
            .pressClickable(pressScale = 0.95f) { onClick() }
            .padding(13.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Text(
                entry.label.take(1),
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                color = OnAccent,
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Acid)
                    .padding(top = 3.dp, start = 7.dp)
            )
            Spacer(Modifier.weight(1f))
            if (count > 0) {
                FriendCountBadge(
                    count = count,
                    noun = when (entry.route) {
                        "approvals" -> "项待我审批"
                        "documents" -> "项待办公文"
                        "calendar" -> "项未完成待办"
                        "announcements" -> "条未读公告"
                        else -> "条未读消息"
                    }
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text(entry.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(entry.desc, fontSize = 8.sp, color = Faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

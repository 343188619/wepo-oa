package com.wepo.oa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.wepo.oa.data.AppState
import com.wepo.oa.data.Meeting
import com.wepo.oa.data.MeetingChat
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
import com.wepo.oa.util.defaultStartInput
import com.wepo.oa.util.formatDateLong
import com.wepo.oa.util.localInputToIso
import com.wepo.oa.util.parseIso
import com.wepo.oa.util.relativeTime
import com.wepo.oa.util.statusLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MeetingsScreen(state: AppState) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val me = boot.me
    var filter by remember { mutableStateOf(0) }
    var meetingQuery by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var inviteTarget by remember { mutableStateOf<Meeting?>(null) }
    var title by remember { mutableStateOf("") }
    var start by remember { mutableStateOf(defaultStartInput()) }
    var duration by remember { mutableStateOf(30) }
    var password by remember { mutableStateOf("") }
    var visibility by remember { mutableStateOf("public") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var inviteSelected by remember { mutableStateOf(setOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    var endTarget by remember { mutableStateOf<Meeting?>(null) }
    var endBusy by remember { mutableStateOf(false) }
    var showCodeJoin by remember { mutableStateOf(false) }
    var codeInput by remember { mutableStateOf("") }
    var codeBusy by remember { mutableStateOf(false) }

    val meetings = boot.meetings.filter {
        it.kind != "call" && it.visibility != "private" && when (filter) {
            0 -> it.status != "ended"
            1 -> it.status == "ended"
            else -> true
        }
    }.filter {
        meetingQuery.isBlank() || it.title.contains(meetingQuery.trim(), true) ||
            it.roomCode.contains(meetingQuery.trim(), true) ||
            (state.userById(it.hostId)?.name ?: "").contains(meetingQuery.trim(), true)
    }.sortedByDescending { it.start }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "视频会议",
            subtitle = "会议 · 通话 · 实时纪要",
            onBack = { state.pop() },
            actions = {
                SmallAction("房间号") { showCodeJoin = true }
                SmallAction("预约") { creating = true }
            }
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("进行中", "已结束", "全部").forEachIndexed { index, label ->
                Chip(label, selected = filter == index) { filter = index }
            }
        }
        Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)) {
            WField("搜索会议", meetingQuery, { meetingQuery = it }, "会议主题 / 房间号 / 主持人")
        }
        val meetingColumns = if (rememberWindowClass() == WindowClass.Expanded) 2 else 1
        LazyVerticalGrid(
            columns = GridCells.Fixed(meetingColumns),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = if (meetingColumns == 1) 18.dp else 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            gridItemsIndexed(meetings, key = { _, meeting -> meeting.id }) { index, meeting ->
                StaggeredAppear(index = index, key = meeting.id) {
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).wepoCard().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Badge(
                            if (meeting.kind == "call") "通话" else "会议",
                            tone = if (meeting.status == "upcoming") Acid else Paper2
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            meeting.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Badge(statusLabel(meeting.status), tone = Paper2)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${formatDateLong(meeting.start)} · ${meeting.duration} 分钟 · 房间号 ${meeting.roomCode}",
                        fontSize = 10.sp,
                        color = Muted
                    )
                    Text(
                        "主持人 ${state.userById(meeting.hostId)?.name ?: "-"} · ${meeting.participants.size} 人",
                        fontSize = 10.sp,
                        color = Faint
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (meeting.status != "ended") {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(Ink)
                                    .pressClickable(pressScale = 0.97f) {
                                        state.push(if (meeting.kind == "call") "rtc" else "meeting", meeting.id)
                                    }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (meeting.kind == "call") "加入通话" else if (meeting.participants.contains(me.id)) "进入会议" else "加入会议",
                                    color = Paper,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            GhostButton("邀请") {
                                inviteSelected = emptySet()
                                inviteTarget = meeting
                            }
                            if (meeting.hostId == me.id) {
                                GhostButton("结束", tone = Danger) { endTarget = meeting }
                            }
                        } else {
                            Text(
                                "会议已结束 · ${relativeTime(meeting.start)}",
                                fontSize = 10.sp,
                                color = Faint,
                                modifier = Modifier.weight(1f)
                            )
                            GhostButton("查看纪要") { state.push("meeting", meeting.id) }
                        }
                    }
                }
                }
            }
            if (meetings.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { EmptyState("暂无会议", "点击右上角预约会议") }
            item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showCodeJoin) {
        Dialog(onDismissRequest = { if (!codeBusy) showCodeJoin = false }) {
            Column(modifier = Modifier.background(Panel).padding(20.dp)) {
                Text("通过房间号加入", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(10.dp))
                WField("会议房间号", codeInput, { codeInput = it }, "例如 WEPO-4302")
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!codeBusy) showCodeJoin = false }
                    PrimaryButton(if (codeBusy) "查询中…" else "加入", modifier = Modifier.weight(1f), enabled = !codeBusy) {
                        val code = codeInput.trim().uppercase()
                        if (code.isBlank()) {
                            state.toast("请输入房间号")
                            return@PrimaryButton
                        }
                        codeBusy = true
                        scope.launch {
                            try {
                                val response = state.api.meetingByCode(code)
                                val meeting = response.meeting
                                if (meeting.status == "ended") {
                                    state.toast("会议已结束，无法加入")
                                } else {
                                    if (meeting.hasPassword == true && meeting.hostId != me?.id) {
                                        showCodeJoin = false
                                        state.refresh()
                                        state.push("meeting", meeting.id)
                                    } else {
                                        state.api.joinMeeting(meeting.id, "")
                                        showCodeJoin = false
                                        codeInput = ""
                                        state.refresh()
                                        state.push(if (meeting.kind == "call") "rtc" else "meeting", meeting.id)
                                    }
                                }
                            } catch (e: Exception) {
                                state.toast(e.message ?: "未找到会议")
                            } finally {
                                codeBusy = false
                            }
                        }
                    }
                }
            }
        }
    }

    val meetingToEnd = endTarget
    if (meetingToEnd != null) {
        ConfirmDialog(
            title = "结束会议",
            message = "确定结束「${meetingToEnd.title}」？结束后所有成员将离开，且不能继续加入；会议纪要会保留。",
            confirmText = "结束会议",
            danger = true,
            busy = endBusy,
            onConfirm = {
                if (endBusy) return@ConfirmDialog
                endBusy = true
                scope.launch {
                    try {
                        state.api.endMeeting(meetingToEnd.id)
                        state.refresh()
                        endTarget = null
                        state.toast("会议已结束，不能继续加入")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "操作失败，请重试")
                    } finally {
                        endBusy = false
                    }
                }
            },
            onDismiss = { endTarget = null }
        )
    }

    if (creating) {
        Dialog(onDismissRequest = { if (!busy) creating = false }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("预约会议", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(10.dp))
                WField("会议主题", title, { title = it }, "例如：季度经营分析会")
                Spacer(Modifier.height(8.dp))
                WField("开始时间", start, { start = it }, "2026-12-04T14:00")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(30, 60, 90).forEach { value ->
                        Chip("${value}分钟", selected = duration == value) { duration = value }
                    }
                }
                Spacer(Modifier.height(6.dp))
                WField("会议密码（选填）", password, { password = it }, "至少 4 位")
                Spacer(Modifier.height(8.dp))
                Text("会议可见性", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("公开会议", selected = visibility == "public") { visibility = "public" }
                    Chip("非公开会议", selected = visibility == "private") { visibility = "private" }
                }
                Text(
                    "非公开会议不会出现在会议列表，仅可通过房间号、邀请或会议链接加入。",
                    fontSize = 9.sp,
                    color = Faint,
                    lineHeight = 14.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text("邀请成员", fontSize = 10.sp, color = Muted, fontWeight = FontWeight.Bold)
                LazyColumn(modifier = Modifier.height(130.dp)) {
                    items(boot.users.filter { it.id != me.id && it.role != "bot" }, key = { it.id }) { user ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = if (selected.contains(user.id)) selected - user.id else selected + user.id
                                }
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(user = user, size = 28.dp, state = state)
                            Text(user.name, fontSize = 12.sp, color = Ink, modifier = Modifier.padding(start = 8.dp).weight(1f))
                            Checkbox(
                                checked = selected.contains(user.id),
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(checkedColor = Ink, uncheckedColor = Faint)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!busy) creating = false }
                    PrimaryButton(if (busy) "创建中…" else "创建会议", modifier = Modifier.weight(1f), enabled = !busy) {
                        if (title.isBlank()) {
                            state.toast("请填写会议主题")
                            return@PrimaryButton
                        }
                        val startIso = localInputToIso(start)
                        if (startIso == null) {
                            state.toast("开始时间格式不正确")
                            return@PrimaryButton
                        }
                        busy = true
                        scope.launch {
                            try {
                                val response = state.api.createMeeting(
                                    title.trim(), startIso, duration, selected.toList(), password.trim(), visibility
                                )
                                state.refresh()
                                creating = false
                                title = ""
                                password = ""
                                visibility = "public"
                                selected = emptySet()
                                state.push("meeting", response.meeting.id)
                            } catch (e: Exception) {
                                state.toast(e.message ?: "创建失败")
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            }
        }
    }

    val target = inviteTarget
    if (target != null) {
        Dialog(onDismissRequest = { inviteTarget = null }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("邀请成员", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Text(target.title, fontSize = 11.sp, color = Muted)
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.height(260.dp)) {
                    items(boot.users.filter { it.id != me.id && it.role != "bot" && !target.participants.contains(it.id) }, key = { it.id }) { user ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    inviteSelected = if (inviteSelected.contains(user.id)) inviteSelected - user.id else inviteSelected + user.id
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(user = user, size = 30.dp, state = state)
                            Text(user.name, fontSize = 12.sp, color = Ink, modifier = Modifier.padding(start = 8.dp).weight(1f))
                            Checkbox(
                                checked = inviteSelected.contains(user.id),
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(checkedColor = Ink, uncheckedColor = Faint)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { inviteTarget = null }
                    PrimaryButton("发送邀请") {
                        if (inviteSelected.isEmpty()) {
                            state.toast("请选择成员")
                            return@PrimaryButton
                        }
                        scope.launch {
                            try {
                                state.api.inviteMeeting(target.id, inviteSelected.toList())
                                state.refresh()
                                inviteTarget = null
                                state.toast("邀请已发送")
                            } catch (e: Exception) {
                                state.toast(e.message ?: "邀请失败")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MeetingRoomScreen(state: AppState, meetingId: String) {
    val scope = rememberCoroutineScope()
    val boot = state.boot ?: return
    var meeting by remember { mutableStateOf(boot.meetings.firstOrNull { it.id == meetingId }) }
    var tabIndex by remember { mutableStateOf(0) }
    var chatText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf(meeting?.notes ?: "") }
    var joining by remember { mutableStateOf(false) }
    var passwordPrompt by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var elapsed by remember { mutableStateOf(0L) }
    var showEndConfirm by remember { mutableStateOf(false) }
    var endBusy by remember { mutableStateOf(false) }
    val chatListState = rememberPersistentLazyListState("meetingchat:$meetingId")
    val me = boot.me

    LaunchedEffect(meetingId) {
        com.wepo.oa.data.CallRinger.stopIncoming()
        state.refresh()
        val current = state.boot?.meetings?.firstOrNull { it.id == meetingId }
        meeting = current
        notes = current?.notes ?: ""
        if (current != null && !current.participants.contains(me.id) && current.status != "ended") {
            if (current.hasPassword == true) {
                passwordPrompt = true
            } else {
                joining = true
                runCatching { state.api.joinMeeting(meetingId, "") }
                state.refresh()
                meeting = state.boot?.meetings?.firstOrNull { it.id == meetingId }
                joining = false
            }
        }
    }
    LaunchedEffect(meeting?.status, meeting?.start) {
        if (meeting?.status == "ended") {
            elapsed = 0L
            return@LaunchedEffect
        }
        val startMs = parseIso(meeting?.start.orEmpty())?.time
        elapsed = if (startMs != null) {
            ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(0L)
        } else 0L
        while (true) {
            delay(1000)
            elapsed += 1
        }
    }
    LaunchedEffect(Unit) {
        state.meetingChatFlow.collect { chat ->
            val current = meeting ?: return@collect
            if (current.chat.none { it.id == chat.id }) {
                meeting = current.copy(chat = current.chat + chat)
            }
        }
    }
    LaunchedEffect(meeting?.chat?.size) {
        val size = meeting?.chat?.size ?: 0
        if (size > 0) chatListState.animateScrollToItem(size - 1)
    }

    val current = meeting
    if (current == null) {
        Column(modifier = Modifier.fillMaxSize().background(Paper)) {
            AppHeader(title = "会议", onBack = { state.pop() })
            EmptyState("会议不存在或已结束")
        }
        return
    }
    val started = parseIso(current.start)?.time?.let { System.currentTimeMillis() >= it } ?: false
    val stageLabel = when {
        current.status == "ended" -> "会议已结束"
        started -> "会议进行中"
        else -> "会议待开始"
    }

    fun sendChat() {
        val text = chatText.trim()
        if (text.isBlank()) {
            state.error("会议消息不能为空")
            return
        }
        chatText = ""
        scope.launch {
            try {
                state.api.meetingChat(meetingId, text)
                meeting = state.boot?.meetings?.firstOrNull { it.id == meetingId } ?: meeting
            } catch (e: Exception) {
                state.toast(e.message ?: "发送失败")
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper).imePadding()) {
        AppHeader(
            title = current.title,
            subtitle = "${current.roomCode} · ${statusLabel(current.status)}" +
                if (current.visibility == "private") " · 非公开" else "",
            onBack = { state.pop() },
            actions = {
                if (current.hostId == me.id && current.status != "ended") {
                    SmallAction("结束", color = Danger) { showEndConfirm = true }
                }
            }
        )
        if (current.status != "ended") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Paper)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(Acid)
                        .clickable { state.push("rtc", meetingId) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (current.kind == "call") "进入音视频通话（WebRTC）" else "进入音视频会议（WebRTC）",
                        color = OnAccent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
            Hairline()
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(178.dp)
                .background(Ink)
                .padding(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(Acid))
                    Text(
                        " $stageLabel",
                        color = Paper,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "房间号 ${current.roomCode}",
                        color = Paper.copy(alpha = 0.6f),
                        fontSize = 10.sp
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    current.participants.take(5).forEach { id ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(52.dp)) {
                            Avatar(user = state.userById(id), size = 44.dp, state = state)
                            Text(
                                if (id == me.id) "我" else (state.userById(id)?.name ?: ""),
                                color = Paper,
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (current.participants.isEmpty()) {
                        Text("等待成员加入…", color = Paper.copy(alpha = 0.5f), fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            current.status == "ended" -> "会议记录已归档"
                            started -> "已进行 ${elapsed / 60}:${(elapsed % 60).toString().padStart(2, '0')}"
                            else -> "等待会议开始"
                        },
                        color = Paper.copy(alpha = 0.7f),
                        fontSize = 10.sp
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (current.status == "ended") {
                            "${current.participants.size} 位参会成员 · 纪要只读"
                        } else {
                            "${current.participants.size} 人在会议中 · 实时同步"
                        },
                        color = Paper.copy(alpha = 0.7f),
                        fontSize = 10.sp
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("会议聊天", "会议纪要", "参会成员").forEachIndexed { index, label ->
                Chip(label, selected = tabIndex == index) { tabIndex = index }
            }
        }
        when (tabIndex) {
            0 -> {
                LazyColumn(state = chatListState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                    items(current.chat, key = { it.id }) { chat ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Avatar(name = chat.name, size = 30.dp, state = state)
                            Column(modifier = Modifier.padding(start = 8.dp).weight(1f)) {
                                Text("${chat.name} · ${relativeTime(chat.at)}", fontSize = 9.sp, color = Muted)
                                Text(chat.text, fontSize = 13.sp, color = Ink, lineHeight = 19.sp)
                            }
                        }
                    }
                    if (current.chat.isEmpty()) {
                        item { EmptyState("暂无会议消息", "发送第一条会议消息") }
                    }
                }
                if (current.status == "ended") {
                    Text(
                        "会议已结束，聊天已关闭",
                        fontSize = 11.sp,
                        color = Muted,
                        modifier = Modifier.fillMaxWidth().padding(16.dp)
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth().background(Paper).padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.weight(1f).background(Panel).border(1.dp, Line).padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (chatText.isEmpty()) Text("发送会议消息…", fontSize = 13.sp, color = Faint)
                            BasicTextField(
                                value = chatText,
                                onValueChange = { chatText = it },
                                textStyle = androidx.compose.ui.text.TextStyle(color = Ink, fontSize = 13.sp),
                                cursorBrush = SolidColor(Ink),
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clickable { sendChat() }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text("发送", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink)
                        }
                    }
                }
            }
            1 -> {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    item {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text("会议纪要", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                            Spacer(Modifier.height(6.dp))
                            if (current.status == "ended") {
                                if (notes.isBlank()) {
                                    Text("本次会议暂无纪要", fontSize = 12.sp, color = Muted)
                                } else {
                                    Text(
                                        notes,
                                        fontSize = 13.sp,
                                        color = Ink,
                                        lineHeight = 21.sp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Paper2)
                                            .padding(12.dp)
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Text("会议已结束，纪要已归档，仅可查看。", fontSize = 10.sp, color = Faint)
                            } else {
                                WField("纪要内容", notes, { notes = it }, "记录会议结论、待办与责任人…", singleLine = false, minLines = 8)
                                Spacer(Modifier.height(10.dp))
                                PrimaryButton("保存纪要") {
                                    scope.launch {
                                        try {
                                            state.api.meetingNotes(meetingId, notes)
                                            state.refresh()
                                            state.toast("纪要已保存")
                                        } catch (e: Exception) {
                                            state.toast(e.message ?: "保存失败")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(current.participants, key = { it }) { id ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(user = state.userById(id), size = 36.dp, state = state, showOnline = true)
                            Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                                Text(
                                    (state.userById(id)?.name ?: "成员") + if (id == me.id) "（我）" else "",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Ink
                                )
                                Text(
                                    state.userById(id)?.title ?: "",
                                    fontSize = 10.sp,
                                    color = Muted
                                )
                            }
                            if (current.hostId == id) Badge("主持人")
                        }
                        Hairline(Line)
                    }
                }
            }
        }
    }

    if (passwordPrompt) {
        Dialog(onDismissRequest = { passwordPrompt = false; state.pop() }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("会议需要密码", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(8.dp))
                WField("会议密码", password, { password = it }, "请输入会议密码", password = true)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("返回") { passwordPrompt = false; state.pop() }
                    PrimaryButton("加入", modifier = Modifier.weight(1f)) {
                        scope.launch {
                            try {
                                state.api.joinMeeting(meetingId, password)
                                state.refresh()
                                meeting = state.boot?.meetings?.firstOrNull { it.id == meetingId }
                                passwordPrompt = false
                            } catch (e: Exception) {
                                state.toast(e.message ?: "加入失败")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEndConfirm) {
        ConfirmDialog(
            title = "结束会议",
            message = "结束后所有成员将离开，且不能继续加入；会议纪要会保留。确定结束？",
            confirmText = "结束会议",
            danger = true,
            busy = endBusy,
            onConfirm = {
                if (endBusy) return@ConfirmDialog
                endBusy = true
                scope.launch {
                    try {
                        state.api.endMeeting(meetingId)
                        state.refresh()
                        showEndConfirm = false
                        state.pop()
                        state.toast("会议已结束，不能继续加入")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "操作失败，请重试")
                    } finally {
                        endBusy = false
                    }
                }
            },
            onDismiss = { showEndConfirm = false }
        )
    }
}

package com.wepo.oa.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wepo.oa.data.AppState
import com.wepo.oa.data.FriendRequest
import com.wepo.oa.data.User
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper2
import kotlinx.coroutines.launch

@Composable
fun FriendCountBadge(
    count: Int,
    modifier: Modifier = Modifier,
    noun: String = "条待处理提醒"
) {
    if (count <= 0) return
    val label = com.wepo.oa.data.BusinessCounts.badgeText(count)
    Box(
        modifier = modifier
            .heightIn(min = 18.dp)
            .clip(CircleShape)
            .background(Danger)
            .semantics {
                contentDescription = com.wepo.oa.data.BusinessCounts.contentDescription(count, noun)
            }
            .padding(horizontal = 5.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black, maxLines = 1)
    }
}

@Composable
fun FriendTabChip(text: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val background by animateColorAsState(if (selected) Acid else Color.Transparent, label = "friendChipBg")
    val borderColor by animateColorAsState(if (selected) Ink else Line, label = "friendChipBorder")
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .pressClickable(pressScale = 0.94f) { onClick() }
            .heightIn(min = 40.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text,
            fontSize = 12.sp,
            color = if (selected) Color(0xFF101418) else Ink,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
        FriendCountBadge(count)
    }
}

@Composable
fun FriendRequestRow(state: AppState, request: FriendRequest, highlighted: Boolean = false) {
    val scope = rememberCoroutineScope()
    var busy by remember(request.id) { mutableStateOf(false) }
    val other = if (request.direction == "outgoing") request.toUser else request.fromUser
    val rowBackground by animateColorAsState(
        if (highlighted && request.status == "pending") Paper2.copy(alpha = 0.72f) else Color.Transparent,
        label = "requestHighlight"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(rowBackground)
            .padding(horizontal = if (highlighted) 10.dp else 0.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(user = other ?: User(name = "?"), size = 38.dp, state = state)
        Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
            Text(other?.name ?: "成员", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(
                when (request.status) {
                    "accepted" -> "已成为好友"
                    "rejected" -> "已拒绝"
                    "withdrawn" -> "已撤回"
                    else -> request.message.ifBlank {
                        if (request.direction == "outgoing") "等待对方验证" else "请求添加你为好友"
                    }
                },
                fontSize = 10.sp,
                color = Muted,
                maxLines = 2
            )
            if (request.status == "pending") {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (request.direction == "incoming") {
                        SmallAction(if (busy) "处理中" else "接受") {
                            if (busy) return@SmallAction
                            busy = true
                            scope.launch {
                                runCatching { state.api.acceptFriendRequest(request.id) }
                                    .onSuccess {
                                        state.success("已添加好友")
                                        state.refreshFriends()
                                    }
                                    .onFailure { state.error(it.message) }
                                busy = false
                            }
                        }
                        SmallAction("拒绝") {
                            if (busy) return@SmallAction
                            busy = true
                            scope.launch {
                                runCatching { state.api.rejectFriendRequest(request.id) }
                                    .onSuccess { state.success("已拒绝申请"); state.refreshFriends() }
                                    .onFailure { state.error(it.message) }
                                busy = false
                            }
                        }
                    } else {
                        SmallAction("撤回") {
                            if (busy) return@SmallAction
                            busy = true
                            scope.launch {
                                runCatching { state.api.withdrawFriendRequest(request.id) }
                                    .onSuccess { state.success("申请已撤回"); state.refreshFriends() }
                                    .onFailure { state.error(it.message) }
                                busy = false
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FriendRequestAlertLayer(
    state: AppState,
    request: FriendRequest,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var busy by remember(request.id) { mutableStateOf(false) }
    val other = request.fromUser
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .padding(22.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(Panel)
                    .border(1.dp, Line, RoundedCornerShape(28.dp))
                    .padding(22.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Danger)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "新的好友申请",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = Danger,
                        letterSpacing = 1.2.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "稍后",
                        fontSize = 12.sp,
                        color = Muted,
                        modifier = Modifier.pressClickableNoRipple { if (!busy) onDismiss() }.padding(6.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(user = other ?: User(name = "?"), size = 58.dp, state = state)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(other?.name ?: "新的朋友", fontSize = 21.sp, fontWeight = FontWeight.Black, color = Ink)
                        Text(
                            other?.title?.ifBlank { "请求添加你为好友" } ?: "请求添加你为好友",
                            fontSize = 11.sp,
                            color = Muted
                        )
                    }
                }
                if (request.message.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "“${request.message}”",
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = Ink,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Paper2)
                            .padding(14.dp)
                    )
                }
                Spacer(Modifier.height(20.dp))
                PrimaryButton(if (busy) "正在处理…" else "接受并添加", enabled = !busy) {
                    if (busy) return@PrimaryButton
                    busy = true
                    scope.launch {
                        runCatching { state.api.acceptFriendRequest(request.id) }
                            .onSuccess {
                                state.success("已添加好友")
                                state.friendRequestAlert = null
                                state.refreshFriends()
                            }
                            .onFailure { state.error(it.message) }
                        busy = false
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton(
                        if (busy) "处理中" else "拒绝申请",
                        modifier = Modifier.weight(1f),
                        tone = Danger
                    ) {
                        if (busy) return@GhostButton
                        busy = true
                        scope.launch {
                            runCatching { state.api.rejectFriendRequest(request.id) }
                                .onSuccess {
                                    state.success("已拒绝申请")
                                    state.friendRequestAlert = null
                                    state.refreshFriends()
                                }
                                .onFailure { state.error(it.message) }
                            busy = false
                        }
                    }
                    GhostButton("查看全部", modifier = Modifier.weight(1f)) {
                        state.openFriendRequests(request.id)
                    }
                }
            }
        }
    }
}

@Composable
fun FriendActionButton(state: AppState, user: User, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var showDialog by remember(user.id) { mutableStateOf(false) }
    var message by remember(user.id) { mutableStateOf("我是${state.me?.name.orEmpty()}，想添加你为好友") }
    var busy by remember(user.id) { mutableStateOf(false) }
    val request = state.friendRequestWith(user.id)
    when {
        state.isFriend(user.id) -> SmallAction("已是好友", modifier = modifier) {}
        request?.direction == "incoming" && request.status == "pending" -> SmallAction("处理申请", modifier = modifier) {
            state.showFriendRequests = true
        }
        request?.direction == "outgoing" && request.status == "pending" -> SmallAction("已申请", modifier = modifier) {}
        else -> SmallAction("加好友", modifier = modifier) { showDialog = true }
    }
    if (showDialog) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { if (!busy) showDialog = false }) {
            Column(modifier = Modifier.wepoCard(radius = WepoRadiusLarge).padding(20.dp)) {
                Text("添加 ${user.name}", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(10.dp))
                WField("申请留言（最多 200 字）", message, { if (it.length <= 200) message = it }, "简单介绍自己")
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消", modifier = Modifier.weight(1f)) { showDialog = false }
                    PrimaryButton(if (busy) "发送中…" else "发送申请", modifier = Modifier.weight(1f), enabled = !busy) {
                        if (busy) return@PrimaryButton
                        busy = true
                        scope.launch {
                            runCatching { state.api.sendFriendRequest(user.id, message.trim()) }
                                .onSuccess {
                                    showDialog = false
                                    state.success("好友申请已发送")
                                    state.refreshFriends()
                                }
                                .onFailure { state.error(it.message) }
                            busy = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FriendRequiredDialog(state: AppState, userId: String?, onDismiss: () -> Unit) {
    if (userId == null) return
    val user = state.userById(userId)
    ConfirmDialog(
        title = "需要先添加好友",
        message = "新建单聊仅对已接受申请的好友开放。已有会话、群聊和组织协作不受影响。${user?.name?.let { "是否向 $it 发送好友申请？" }.orEmpty()}",
        confirmText = "申请好友",
        cancelText = "稍后",
        onConfirm = {
            onDismiss()
            state.push("profile", userId)
        },
        onDismiss = onDismiss
    )
}

@Composable
fun FriendSectionHeader(title: String, count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(Paper2).padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 11.sp, fontWeight = FontWeight.Black, color = Ink, modifier = Modifier.weight(1f))
        Text("$count", fontSize = 10.sp, color = Muted)
        Spacer(Modifier.width(12.dp))
        Text("查看", fontSize = 10.sp, color = Muted, modifier = Modifier.clickableNoRipple { onClick() })
    }
}

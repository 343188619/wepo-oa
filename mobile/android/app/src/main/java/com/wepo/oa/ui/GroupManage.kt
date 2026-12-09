package com.wepo.oa.ui

import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.wepo.oa.data.AppState
import com.wepo.oa.data.Conversation
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.util.compressImage
import kotlinx.coroutines.launch

fun isGroupManager(conv: Conversation, state: AppState): Boolean {
    val me = state.me ?: return false
    if (conv.type != "group" || conv.allHands == true || conv.departmentId != null) return false
    return conv.ownerId == me.id || me.role == "admin" || me.role == "exec" || conv.adminIds.contains(me.id)
}

@Composable
fun InviteMembersDialog(
    state: AppState,
    conv: Conversation,
    onDismiss: () -> Unit,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(setOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    val candidates = state.boot?.users.orEmpty()
        .filter { it.role != "bot" && it.id != state.me?.id && !conv.memberIds.contains(it.id) }
    Dialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.background(Panel).padding(18.dp)) {
            Text("邀请新成员", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
            Spacer(Modifier.height(10.dp))
            if (candidates.isEmpty()) {
                Text("没有可邀请的成员", fontSize = 12.sp, color = Muted)
            } else {
                LazyColumn(modifier = Modifier.height(340.dp)) {
                    items(candidates, key = { it.id }) { user ->
                        val checked = selected.contains(user.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selected = if (checked) selected - user.id else selected + user.id
                                }
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .background(if (checked) com.wepo.oa.ui.theme.Acid else Paper2),
                                contentAlignment = Alignment.Center
                            ) {
                                if (checked) Text("✓", fontSize = 12.sp, fontWeight = FontWeight.Black, color = Ink)
                            }
                            Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                                Text(user.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                                Text(
                                    "${user.title} · ${state.deptName(user.deptId)}",
                                    fontSize = 9.sp,
                                    color = Muted
                                )
                            }
                        }
                        Hairline(Line)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("取消") { onDismiss() }
                PrimaryButton(
                    text = if (busy) "邀请中" else "邀请 ${selected.size} 人",
                    modifier = Modifier.weight(1f),
                    enabled = selected.isNotEmpty() && !busy
                ) {
                    if (selected.isEmpty() || busy) return@PrimaryButton
                    busy = true
                    scope.launch {
                        runCatching { state.api.addMembers(conv.id, selected.toList()) }
                            .onSuccess {
                                state.refresh()
                                busy = false
                                state.success("已邀请 ${selected.size} 位成员")
                                onDone()
                            }
                            .onFailure {
                                busy = false
                                state.error(it.message)
                            }
                    }
                }
            }
        }
    }
}

@Composable
fun GroupManageDialog(
    state: AppState,
    conv: Conversation,
    onDismiss: () -> Unit,
    onChanged: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val me = state.me ?: return
    var name by remember { mutableStateOf(conv.name) }
    var busy by remember { mutableStateOf(false) }
    var confirmDissolve by remember { mutableStateOf(false) }
    val isOwner = conv.ownerId == me.id
    val canDissolve = isOwner || me.role == "admin" || me.role == "exec"
    val owner = state.userById(conv.ownerId)
    val context = LocalContext.current
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = compressImage(context, uri, 480, 84)
                if (bytes == null) {
                    state.error("群头像读取失败")
                    return@launch
                }
                busy = true
                val dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                runCatching { state.api.updateConversation(conv.id, avatarUrl = dataUrl) }
                    .onSuccess {
                        state.refresh()
                        state.success("群头像已更新")
                    }
                    .onFailure { state.error(it.message) }
                busy = false
            }
        }
    }

    fun updateAdmins(ids: List<String>) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { state.api.updateConversation(conv.id, adminIds = ids) }
                .onSuccess { state.refresh(); state.success("群管理员已更新") }
                .onFailure { state.error(it.message) }
            busy = false
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.background(Panel).padding(18.dp)) {
            Text("群管理", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (conv.avatarVersion > 0) {
                    AsyncImage(
                        model = state.api.fileUrl("/api/conversations/${conv.id}/avatar?v=${conv.avatarVersion}"),
                        contentDescription = t("群头像"),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(52.dp)
                    )
                } else {
                    Avatar(name = conv.name, size = 52.dp, state = state)
                }
                GhostButton("更换群头像", modifier = Modifier.padding(start = 12.dp)) {
                    if (!busy) avatarPicker.launch("image/*")
                }
            }
            Spacer(Modifier.height(10.dp))
            WField("群名称", name, { name = it }, "修改群名称")
            Spacer(Modifier.height(8.dp))
            PrimaryButton(
                text = if (busy) "保存中" else "保存群名称",
                enabled = name.trim().isNotEmpty() && name.trim() != conv.name && !busy
            ) {
                if (busy) return@PrimaryButton
                busy = true
                scope.launch {
                    runCatching { state.api.updateConversation(conv.id, name = name.trim()) }
                        .onSuccess {
                            state.refresh()
                            state.success("群名称已更新")
                            busy = false
                            onChanged()
                        }
                        .onFailure {
                            busy = false
                            state.error(it.message)
                        }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("群成员 · ${conv.memberCount}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
            Spacer(Modifier.height(6.dp))
            LazyColumn(modifier = Modifier.height(300.dp)) {
                items(conv.memberIds, key = { it }) { id ->
                    val member = state.userById(id)
                    val isTargetOwner = id == conv.ownerId
                    val isTargetAdmin = conv.adminIds.contains(id)
                    val canKick = !isTargetOwner && id != me.id && !busy &&
                        (isOwner || me.role in setOf("admin", "exec") || !isTargetAdmin)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { state.push("profile", id) }
                            .padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(user = member, size = 32.dp, state = state)
                        Column(modifier = Modifier.padding(start = 9.dp).weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    (member?.name ?: "成员") + if (id == me.id) "（我）" else "",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Ink
                                )
                                Spacer(Modifier.size(5.dp))
                                VerifiedBadge(state, id, size = 13.dp)
                                if (isTargetOwner) {
                                    Spacer(Modifier.size(5.dp))
                                    Badge("群主", tone = com.wepo.oa.ui.theme.Acid)
                                } else if (isTargetAdmin) {
                                    Spacer(Modifier.size(5.dp))
                                    Badge("管理员", tone = Line, textColor = Muted)
                                }
                            }
                            Text(member?.title ?: "", fontSize = 9.sp, color = Muted)
                        }
                        if (isOwner && !isTargetOwner && id != me.id) {
                            Text(
                                if (isTargetAdmin) "取消管理" else "设为管理",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Ink,
                                modifier = Modifier
                                    .clickable(enabled = !busy) {
                                        val ids = if (isTargetAdmin) conv.adminIds - id else conv.adminIds + id
                                        updateAdmins(ids)
                                    }
                                    .padding(4.dp)
                            )
                        }
                        if (canKick) {
                            Text(
                                "移出",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Danger,
                                modifier = Modifier
                                    .clickable(enabled = !busy) {
                                        busy = true
                                        scope.launch {
                                            runCatching { state.api.removeConversationMember(conv.id, id) }
                                                .onSuccess {
                                                    state.refresh()
                                                    state.success("已移出 ${member?.name ?: "成员"}")
                                                    busy = false
                                                    onChanged()
                                                }
                                                .onFailure {
                                                    busy = false
                                                    state.error(it.message)
                                                }
                                        }
                                    }
                                    .padding(4.dp)
                            )
                        }
                    }
                    Hairline(Line)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton("关闭") { onDismiss() }
                if (canDissolve) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .background(Danger)
                            .pressClickable(enabled = !busy) { confirmDissolve = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("解散群聊", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text(
                "群主：${owner?.name ?: "-"}",
                fontSize = 9.sp,
                color = Faint,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }

    if (confirmDissolve) {
        ConfirmDialog(
            title = "解散群聊",
            message = "解散后群聊和全部消息将被删除，无法恢复。确定解散「${conv.name}」？",
            confirmText = "确认解散",
            danger = true,
            busy = busy,
            onConfirm = {
                if (busy) return@ConfirmDialog
                busy = true
                scope.launch {
                    runCatching { state.api.dissolveConversation(conv.id) }
                        .onSuccess {
                            state.refresh()
                            busy = false
                            state.toast("群聊已解散")
                            state.pop()
                        }
                        .onFailure {
                            busy = false
                            state.error(it.message)
                        }
                }
            },
            onDismiss = { confirmDissolve = false }
        )
    }
}

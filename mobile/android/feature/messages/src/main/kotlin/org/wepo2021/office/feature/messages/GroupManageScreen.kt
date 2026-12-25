package org.wepo2021.office.feature.messages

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.WeConversation
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.repo.ConversationSecurity
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeCard
import org.wepo2021.office.designsystem.material.WeCheckbox
import org.wepo2021.office.designsystem.material.WeChip
import org.wepo2021.office.designsystem.material.WeDialog
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeInlineMessage
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

/**
 * 群管理：群主、群管理员与平台管理员可以改群名、发群公告、邀请/移出成员、设置管理员、解散群聊。
 * 普通成员进入只能查看；全员群/部门群由组织架构同步，不提供任何修改入口。
 */
@Composable
fun GroupManageScreen(
    conversation: WeConversation?,
    members: List<WeUser>,
    inviteCandidates: List<WeUser>,
    meId: String,
    isPlatformAdmin: Boolean,
    security: ConversationSecurity,
    busy: Boolean,
    error: String?,
    onBack: () -> Unit,
    onInvite: (List<String>) -> Unit,
    onRemoveMember: (String) -> Unit,
    onRename: (String) -> Unit,
    onUpdateAnnouncement: (String) -> Unit,
    onSetAdmins: (List<String>) -> Unit,
    onDissolve: () -> Unit,
    onLeave: () -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    val canManage = conversation?.canManage(meId, isPlatformAdmin) == true
    val organization = conversation?.isOrganizationGroup == true
    val editable = canManage && !organization
    val isOwner = conversation?.ownerId == meId
    val canDissolve = !organization && (isOwner || isPlatformAdmin)

    var inviteOpen by remember { mutableStateOf(false) }
    var inviteSearch by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    val invitePool = remember(inviteCandidates, inviteSearch) {
        val q = inviteSearch.trim()
        if (q.isEmpty()) inviteCandidates else inviteCandidates.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.title?.contains(q, ignoreCase = true) == true ||
                it.deptName?.contains(q, ignoreCase = true) == true ||
                it.employeeNo?.contains(q, ignoreCase = true) == true
        }
    }
    var renameOpen by remember { mutableStateOf(false) }
    var noticeOpen by remember { mutableStateOf(false) }
    var removeTarget by remember { mutableStateOf<WeUser?>(null) }
    var dissolveConfirm by remember { mutableStateOf(false) }
    var leaveConfirm by remember { mutableStateOf(false) }

    WeScreen(
        modifier = Modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "群管理" else "Group management",
                meta = conversation?.let {
                    listOfNotNull(groupBadge(it), "${members.size} ${if (zh) "人" else "members"}").joinToString(" · ")
                },
            )
        },
    ) {
        if (conversation == null) {
            WeEmptyState(title = if (zh) "群聊不存在" else "Group not found", hint = null)
            return@WeScreen
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 14.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        ) {
            if (error != null) {
                item {
                    WeInlineMessage(text = error)
                    Spacer(Modifier.height(10.dp))
                }
            }
            item {
                WeCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WeAvatar(name = conversation.name, size = 44.dp, url = conversation.avatarUrl)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            WeText(
                                text = conversation.name,
                                style = WeTheme.type.title3,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            WeText(
                                text = listOfNotNull(
                                    groupBadge(conversation),
                                    securityLabel(security),
                                    if (organization) (if (zh) "组织架构同步" else "Synced from org") else null,
                                ).joinToString(" · "),
                                style = WeTheme.type.caption2,
                                color = colors.ink3,
                            )
                        }
                    }
                    if (!organization) {
                        Spacer(Modifier.height(12.dp))
                        ManageRow(
                            label = if (zh) "群聊名称" else "Group name",
                            value = conversation.name,
                            editable = editable,
                            onClick = { renameOpen = true },
                        )
                        Spacer(Modifier.height(8.dp))
                        ManageRow(
                            label = if (zh) "群公告" else "Announcement",
                            value = conversation.announcement?.takeIf { it.isNotBlank() }
                                ?: if (zh) "未设置" else "Not set",
                            editable = editable,
                            onClick = { noticeOpen = true },
                        )
                    }
                    if (organization) {
                        Spacer(Modifier.height(10.dp))
                        WeText(
                            text = if (zh) {
                                "${if (conversation.allHands) "全员群" else "部门群"}成员由组织架构自动同步，不支持手动增删或改资料。"
                            } else {
                                "Members and profile of this group are synced from the organization."
                            },
                            style = WeTheme.type.caption1,
                            color = colors.ink3,
                        )
                    } else if (!canManage) {
                        Spacer(Modifier.height(10.dp))
                        WeText(
                            text = if (zh) "仅群主或群管理员可以修改群资料与成员。" else "Only the owner or admins can manage this group.",
                            style = WeTheme.type.caption1,
                            color = colors.ink3,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            item {
                WeText(
                    text = (if (zh) "群成员 · " else "Members · ") + members.size,
                    style = WeTheme.type.caption1,
                    color = colors.ink2,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                )
            }

            items(members, key = { it.id }) { member ->
                val isMemberOwner = member.id == conversation.ownerId
                val isAdmin = conversation.adminIds.contains(member.id)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeAvatar(name = member.name, size = 38.dp, url = member.avatarUrl, online = member.online)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WeText(
                                text = member.name,
                                style = WeTheme.type.callout,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (member.verified) {
                                Spacer(Modifier.width(4.dp))
                                org.wepo2021.office.designsystem.material.WeVerifiedBadge(14.dp)
                            }
                            if (member.id == meId) {
                                Spacer(Modifier.width(6.dp))
                                WeChip(text = if (zh) "我" else "me")
                            }
                            if (isMemberOwner) {
                                Spacer(Modifier.width(6.dp))
                                WeChip(text = if (zh) "群主" else "owner", tone = colors.accent)
                            } else if (isAdmin) {
                                Spacer(Modifier.width(6.dp))
                                WeChip(text = if (zh) "管理员" else "admin", tone = colors.blue)
                            }
                        }
                        val sub = listOfNotNull(member.title, member.deptName).joinToString(" · ")
                        if (sub.isNotBlank()) {
                            WeText(text = sub, style = WeTheme.type.caption2, color = colors.ink3)
                        }
                    }
                    if (!organization) {
                        // 群主可以设置/取消管理员（服务端仅群主或平台管理员可改 adminIds）
                        if (editable && (isOwner || isPlatformAdmin) && !isMemberOwner && member.id != meId) {
                            val nextAdmins = if (isAdmin) conversation.adminIds - member.id else conversation.adminIds + member.id
                            TextAction(
                                label = if (isAdmin) (if (zh) "取消管理" else "Unadmin") else (if (zh) "设为管理" else "Make admin"),
                                enabled = !busy,
                                onClick = { onSetAdmins(nextAdmins) },
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        // 群主/管理员可移出普通成员；管理员不能移出其他管理员
                        val removable = editable && !isMemberOwner && member.id != meId &&
                            (isOwner || isPlatformAdmin || !isAdmin)
                        if (removable) {
                            TextAction(
                                label = if (zh) "移出" else "Remove",
                                danger = true,
                                enabled = !busy,
                                onClick = { removeTarget = member },
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(18.dp))
                if (!organization) {
                    if (canManage) {
                        WeButton(
                            text = if (zh) "邀请成员" else "Invite members",
                            onClick = {
                                selected = emptySet()
                                inviteOpen = true
                            },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    if (canDissolve) {
                        WeButton(
                            text = if (zh) "解散群聊" else "Dissolve group",
                            onClick = { dissolveConfirm = true },
                            variant = WeButtonVariant.Danger,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    if (!isOwner) {
                        WeButton(
                            text = if (zh) "退出群聊" else "Leave group",
                            onClick = { leaveConfirm = true },
                            variant = WeButtonVariant.Danger,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (busy) {
                    Spacer(Modifier.height(8.dp))
                    WeText(
                        text = if (zh) "正在提交…" else "Submitting…",
                        style = WeTheme.type.caption1,
                        color = colors.ink3,
                    )
                }
            }
        }
    }

    if (inviteOpen) {
        WeSheet(
            onDismiss = { inviteOpen = false },
            title = if (zh) "邀请成员" else "Invite members",
            subtitle = if (zh) "搜索并选择要加入群聊的同事" else "Search and pick colleagues to add",
        ) {
            WeTextField(
                value = inviteSearch,
                onValueChange = { inviteSearch = it.take(30) },
                placeholder = if (zh) "搜索姓名、职务或部门" else "Search name, title or department",
                maxLength = 30,
            )
            Spacer(Modifier.height(8.dp))
            if (inviteCandidates.isEmpty()) {
                WeText(
                    text = if (zh) "所有同事都已经在群里了。" else "Everyone is already in this group.",
                    style = WeTheme.type.caption1,
                    color = colors.ink2,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else if (invitePool.isEmpty()) {
                WeText(
                    text = if (zh) "没有匹配的成员" else "No matching members",
                    style = WeTheme.type.caption1,
                    color = colors.ink2,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                LazyColumn(Modifier.height(320.dp)) {
                    items(invitePool, key = { it.id }) { user ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .pressable(onClick = {
                                    selected = if (selected.contains(user.id)) selected - user.id else selected + user.id
                                })
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WeAvatar(name = user.name, size = 34.dp, url = user.avatarUrl, online = user.online)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    WeText(
                                        text = user.name,
                                        style = WeTheme.type.callout,
                                        color = colors.ink,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (user.verified) {
                                        Spacer(Modifier.width(4.dp))
                                        org.wepo2021.office.designsystem.material.WeVerifiedBadge(14.dp)
                                    }
                                }
                                val sub = listOfNotNull(user.title, user.deptName).joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    WeText(text = sub, style = WeTheme.type.caption2, color = colors.ink3)
                                }
                            }
                            WeCheckbox(checked = selected.contains(user.id), onCheckedChange = {
                                selected = if (it) selected + user.id else selected - user.id
                            })
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            WeButton(
                text = if (zh) "邀请 ${selected.size} 人" else "Invite ${selected.size}",
                onClick = {
                    if (selected.isNotEmpty()) onInvite(selected.toList())
                    inviteOpen = false
                },
                enabled = selected.isNotEmpty() && !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (renameOpen) {
        EditTextSheet(
            title = if (zh) "修改群聊名称" else "Rename group",
            initial = conversation?.name.orEmpty(),
            placeholder = if (zh) "群名称（1-60 字）" else "Group name",
            maxLength = 60,
            editable = editable,
            busy = busy,
            onDismiss = { renameOpen = false },
            onSave = {
                renameOpen = false
                onRename(it)
            },
        )
    }

    if (noticeOpen) {
        EditTextSheet(
            title = if (zh) "群公告" else "Announcement",
            initial = conversation?.announcement.orEmpty(),
            placeholder = if (zh) "输入群公告（最多 1000 字）" else "Group announcement",
            maxLength = 1000,
            editable = editable,
            busy = busy,
            onDismiss = { noticeOpen = false },
            onSave = {
                noticeOpen = false
                onUpdateAnnouncement(it)
            },
        )
    }

    removeTarget?.let { target ->
        WeDialog(
            title = if (zh) "移出群成员" else "Remove member",
            message = if (zh) "确定把「${target.name}」移出本群？" else "Remove ${target.name} from this group?",
            confirmText = if (zh) "移出" else "Remove",
            destructive = true,
            onConfirm = {
                removeTarget = null
                onRemoveMember(target.id)
            },
            onDismiss = { removeTarget = null },
        )
    }

    if (dissolveConfirm) {
        WeDialog(
            title = if (zh) "解散群聊" else "Dissolve group",
            message = if (zh) "解散后所有成员都将无法访问本群，聊天记录一并删除，且无法恢复。" else "The group and its messages will be removed for everyone. This cannot be undone.",
            confirmText = if (zh) "解散" else "Dissolve",
            destructive = true,
            onConfirm = {
                dissolveConfirm = false
                onDissolve()
            },
            onDismiss = { dissolveConfirm = false },
        )
    }

    if (leaveConfirm) {
        WeDialog(
            title = if (zh) "退出群聊" else "Leave group",
            message = if (zh) "退出后将不再接收该群消息，确定退出？" else "You will stop receiving messages from this group.",
            confirmText = if (zh) "退出" else "Leave",
            destructive = true,
            onConfirm = {
                leaveConfirm = false
                onLeave()
            },
            onDismiss = { leaveConfirm = false },
        )
    }
}

@Composable
private fun ManageRow(label: String, value: String, editable: Boolean, onClick: () -> Unit) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r10))
            .background(colors.surfaceSunken)
            .pressable(enabled = editable, onClick = onClick, scaleDown = 0.98f)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeText(
            text = label,
            style = WeTheme.type.subhead,
            color = colors.ink3,
            modifier = Modifier.width(72.dp),
        )
        WeText(
            text = value,
            style = WeTheme.type.subhead,
            color = colors.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (editable) {
            Spacer(Modifier.width(6.dp))
            WeText(
                text = if (zh) "修改" else "Edit",
                style = WeTheme.type.caption1,
                color = colors.accent,
            )
        }
    }
}

@Composable
private fun TextAction(label: String, enabled: Boolean, danger: Boolean = false, onClick: () -> Unit) {
    val colors = WeTheme.colors
    Box(
        Modifier
            .clip(RoundedCornerShape(WeRadius.r8))
            .border(1.dp, if (danger) colors.danger.copy(alpha = 0.5f) else colors.line, RoundedCornerShape(WeRadius.r8))
            .pressable(enabled = enabled, onClick = onClick, scaleDown = 0.93f)
            .padding(horizontal = 7.dp, vertical = 4.dp),
    ) {
        WeText(
            text = label,
            style = WeTheme.type.caption2,
            color = when {
                !enabled -> colors.ink3
                danger -> colors.danger
                else -> colors.ink2
            },
            maxLines = 1,
        )
    }
}

@Composable
private fun EditTextSheet(
    title: String,
    initial: String,
    placeholder: String,
    maxLength: Int,
    editable: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    var text by remember { mutableStateOf(initial) }
    WeSheet(
        onDismiss = onDismiss,
        title = title,
        subtitle = if (editable) null else (if (zh) "仅群主或群管理员可以修改。" else "Only owners or admins can edit."),
    ) {
        if (editable) {
            WeTextField(
                value = text,
                onValueChange = { text = it.take(maxLength) },
                placeholder = placeholder,
                maxLength = maxLength,
            )
            Spacer(Modifier.height(12.dp))
            WeButton(
                text = if (zh) "保存" else "Save",
                onClick = { onSave(text.trim()) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            WeText(
                text = initial.ifBlank { "—" },
                style = WeTheme.type.body,
                color = colors.ink,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

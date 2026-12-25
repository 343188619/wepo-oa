package org.wepo2021.office.feature.messages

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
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
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeDialog
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeSwitch
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

/**
 * 群聊「更多」面板（微信式布局）：
 * 上面是群成员头像 + 昵称，点成员进主页；下面是群聊设置：群名、群公告、群管理、置顶、免打扰、清空记录、退出群聊。
 */
@Composable
fun GroupMoreSheet(
    conversation: WeConversation,
    members: List<WeUser>,
    meId: String,
    isPlatformAdmin: Boolean,
    security: ConversationSecurity,
    onDismiss: () -> Unit,
    onOpenUser: (String) -> Unit,
    onOpenManage: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleE2e: () -> Unit = {},
    onToggleMute: () -> Unit,
    onClearHistory: () -> Unit,
    onLeave: () -> Unit,
    onOpenAllMembers: () -> Unit = {},
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    val canManage = conversation.canManage(meId, isPlatformAdmin)
    val organization = conversation.isOrganizationGroup
    val shownMembers = remember(members) { members.take(MAX_GRID_MEMBERS) }
    val columns = 5
    val rows = ((shownMembers.size + columns - 1) / columns).coerceAtLeast(1)
    var clearConfirm by remember { mutableStateOf(false) }
    var leaveConfirm by remember { mutableStateOf(false) }

    WeSheet(
        onDismiss = onDismiss,
        title = conversation.name.ifBlank { if (zh) "群聊" else "Group" },
        subtitle = listOfNotNull(
            groupBadge(conversation),
            "${conversation.memberCount.coerceAtLeast(members.size)} ${if (zh) "人" else "members"}",
            members.count { it.online }.takeIf { it > 0 }?.let { "$it ${if (zh) "人在线" else "online"}" },
            securityLabel(security),
        ).joinToString(" · "),
    ) {
        // ---- 群成员网格 ----
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier
                .fillMaxWidth()
                .height((rows * 80).dp),
            userScrollEnabled = false,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            gridItems(shownMembers, key = { it.id }) { member ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .pressable(onClick = { onOpenUser(member.id) })
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box {
                        WeAvatar(name = member.name, size = 44.dp, url = member.avatarUrl, online = member.online)
                        if (member.id == conversation.ownerId) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .clip(RoundedCornerShape(WeRadius.r8))
                                    .background(colors.accentSoft)
                                    .padding(horizontal = 4.dp),
                            ) {
                                WeText(
                                    text = if (zh) "群主" else "owner",
                                    style = WeTheme.type.caption2,
                                    color = colors.ink2,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    WeText(
                        text = if (member.id == meId) "${member.name}${if (zh) "（我）" else " (me)"}" else member.name,
                        style = WeTheme.type.caption2,
                        color = colors.ink2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (members.size > shownMembers.size) {
            WeText(
                text = if (zh) "仅显示前 ${shownMembers.size} 位成员，共 ${members.size} 人" else "Showing first ${shownMembers.size} of ${members.size}",
                style = WeTheme.type.caption2,
                color = colors.ink3,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(6.dp))
            // 成员太多时只展示前 30 位：点这里展开整页成员列表（支持搜索）
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r10))
                    .background(colors.surfaceSunken.copy(alpha = 0.55f))
                    .pressable(onClick = onOpenAllMembers, scaleDown = 0.98f)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WeIcon(WeIcons.People, contentDescription = null, size = 16.dp, tint = colors.ink2)
                Spacer(Modifier.width(8.dp))
                WeText(
                    text = if (zh) "查看全部 ${members.size} 位成员" else "View all ${members.size} members",
                    style = WeTheme.type.subhead,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                WeText(
                    text = if (zh) "展开" else "More",
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                )
                Spacer(Modifier.width(2.dp))
                WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 14.dp, tint = colors.ink3)
            }
        }
        Spacer(Modifier.height(12.dp))

        // ---- 群设置 ----
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(WeRadius.r12))
                .background(colors.surfaceSunken.copy(alpha = 0.5f)),
        ) {
            MoreRow(
                label = if (zh) "群聊名称" else "Group name",
                value = conversation.name,
                chevron = canManage && !organization,
                onClick = if (canManage && !organization) onOpenManage else null,
            )
            MoreRow(
                label = if (zh) "群公告" else "Announcement",
                value = conversation.announcement?.takeIf { it.isNotBlank() }
                    ?: if (zh) "未设置" else "Not set",
                chevron = !organization,
                onClick = if (!organization) onOpenManage else null,
            )
            MoreRow(
                label = if (zh) "群管理" else "Group management",
                value = when {
                    organization -> if (zh) "由组织架构同步" else "Synced from org"
                    canManage -> if (zh) "可管理成员与资料" else "Manage members & profile"
                    else -> if (zh) "仅群主和管理员可操作" else "Owners & admins only"
                },
                chevron = !organization,
                onClick = if (!organization) onOpenManage else null,
            )
            SettingSwitchRow(
                label = if (zh) "置顶聊天" else "Pin chat",
                checked = conversation.pinned,
                onCheckedChange = { onTogglePin() },
            )
            SettingSwitchRow(
                label = if (zh) "消息免打扰" else "Mute notifications",
                checked = conversation.muted,
                onCheckedChange = { onToggleMute() },
            )
            if (!organization) {
                // 端到端加密默认关闭：由群主/群管理员/平台管理员手动开启，开启后全群消息端到端加密
                SettingSwitchRow(
                    label = if (zh) "端到端加密（群主/管理员可开启）" else "End-to-end encryption (owner/admin)",
                    checked = conversation.e2eEnabledBy.isNotEmpty(),
                    onCheckedChange = { if (canManage) onToggleE2e() },
                )
            }
            MoreRow(
                label = if (zh) "清空聊天记录" else "Clear chat history",
                value = if (zh) "仅清除我这边" else "Only for me",
                danger = true,
                onClick = { clearConfirm = true },
            )
            if (!organization) {
                MoreRow(
                    label = if (zh) "退出群聊" else "Leave group",
                    value = null,
                    danger = true,
                    onClick = { leaveConfirm = true },
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        val registeredLine = if (security.totalMembers > 0) {
            if (zh) "已注册密钥 ${security.registeredKeys}/${security.totalMembers} 名成员 · " else "${security.registeredKeys}/${security.totalMembers} members have keys · "
        } else {
            ""
        }
        WeText(
            text = registeredLine + securityDetail(security),
            style = WeTheme.type.caption2,
            color = colors.ink3,
        )
        Spacer(Modifier.height(8.dp))
    }

    if (clearConfirm) {
        WeDialog(
            title = if (zh) "清空聊天记录？" else "Clear chat history?",
            message = if (zh) {
                "将清除你在本群的聊天记录、未读和列表预览，且无法恢复。其他成员的记录不受影响。"
            } else {
                "This clears the history, unread count and list preview on your account only. Other members are not affected."
            },
            confirmText = if (zh) "仅清空我的" else "Clear mine",
            destructive = true,
            onConfirm = {
                clearConfirm = false
                onClearHistory()
            },
            onDismiss = { clearConfirm = false },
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

private const val MAX_GRID_MEMBERS = 30

@Composable
private fun MoreRow(
    label: String,
    value: String?,
    danger: Boolean = false,
    chevron: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val colors = WeTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.pressable(onClick = onClick, scaleDown = 0.985f) else Modifier)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeText(
            text = label,
            style = WeTheme.type.body,
            color = if (danger) colors.danger else colors.ink,
            modifier = Modifier.weight(1f),
        )
        if (!value.isNullOrBlank()) {
            WeText(
                text = value,
                style = WeTheme.type.subhead,
                color = colors.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1.2f, fill = false),
            )
        }
        if (chevron) {
            Spacer(Modifier.width(4.dp))
            WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 14.dp, tint = colors.ink3)
        }
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = WeTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeText(
            text = label,
            style = WeTheme.type.body,
            color = colors.ink,
            modifier = Modifier.weight(1f),
        )
        WeSwitch(checked = checked, onCheckedChange = onCheckedChange, label = label)
    }
}

/** 单聊的「更多」面板：查看资料、置顶、免打扰、清空记录、退出会话。 */
@Composable
fun DirectMoreSheet(
    conversation: WeConversation,
    security: ConversationSecurity,
    myUserId: String = "",
    onDismiss: () -> Unit,
    onOpenProfile: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleWatermark: () -> Unit = {},
    onToggleE2e: () -> Unit = {},
    onClearHistory: () -> Unit,
    onLeave: () -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    var clearConfirm by remember { mutableStateOf(false) }
    var leaveConfirm by remember { mutableStateOf(false) }

    WeSheet(
        onDismiss = onDismiss,
        title = conversation.name.ifBlank { if (zh) "单聊" else "Chat" },
        subtitle = listOfNotNull(
            if (zh) "单聊" else "Direct",
            securityLabel(security),
        ).joinToString(" · "),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(WeRadius.r12))
                .background(colors.surfaceSunken.copy(alpha = 0.5f)),
        ) {
            MoreRow(
                label = if (zh) "查看资料" else "View profile",
                value = null,
                chevron = true,
                onClick = onOpenProfile,
            )
            SettingSwitchRow(
                label = if (zh) "置顶聊天" else "Pin chat",
                checked = conversation.pinned,
                onCheckedChange = { onTogglePin() },
            )
            SettingSwitchRow(
                label = if (zh) "消息免打扰" else "Mute notifications",
                checked = conversation.muted,
                onCheckedChange = { onToggleMute() },
            )
            SettingSwitchRow(
                label = if (zh) "开启对方水印与禁止截图功能" else "Watermark & block screenshots for the other side",
                checked = conversation.watermarkBy.contains(myUserId),
                onCheckedChange = { onToggleWatermark() },
            )
            SettingSwitchRow(
                label = if (zh) "开启端到端加密（需双方都开启）" else "End-to-end encryption (both sides)",
                checked = conversation.e2eEnabledBy.contains(myUserId),
                onCheckedChange = { onToggleE2e() },
            )
            MoreRow(
                label = if (zh) "清空聊天记录" else "Clear chat history",
                value = if (zh) "仅清除我这边" else "Only for me",
                danger = true,
                onClick = { clearConfirm = true },
            )
            MoreRow(
                label = if (zh) "退出会话" else "Hide chat",
                value = if (zh) "仅对我隐藏" else "Hide for me",
                danger = true,
                onClick = { leaveConfirm = true },
            )
        }
        Spacer(Modifier.height(10.dp))
        WeText(
            text = securityDetail(security),
            style = WeTheme.type.caption2,
            color = colors.ink3,
        )
        Spacer(Modifier.height(8.dp))
    }

    if (clearConfirm) {
        WeDialog(
            title = if (zh) "清空聊天记录？" else "Clear chat history?",
            message = if (zh) {
                "将清除你与该成员的聊天记录、未读和列表预览，且无法恢复。对方的记录不受影响。"
            } else {
                "This clears the history, unread count and list preview on your account only. The other person is not affected."
            },
            confirmText = if (zh) "仅清空我的" else "Clear mine",
            destructive = true,
            onConfirm = {
                clearConfirm = false
                onClearHistory()
            },
            onDismiss = { clearConfirm = false },
        )
    }
    if (leaveConfirm) {
        WeDialog(
            title = if (zh) "退出会话" else "Hide chat",
            message = if (zh) {
                "会话会从你的列表里移除，对方记录不受影响；对方再发消息时会重新出现。"
            } else {
                "The chat is removed from your list only; it comes back when the other side sends a new message."
            },
            confirmText = if (zh) "退出" else "Hide",
            destructive = true,
            onConfirm = {
                leaveConfirm = false
                onLeave()
            },
            onDismiss = { leaveConfirm = false },
        )
    }
}

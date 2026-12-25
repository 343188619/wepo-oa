package org.wepo2021.office.feature.messages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.WeConversation
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.WeChip
import org.wepo2021.office.designsystem.material.WeDivider
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

/**
 * 群成员整页列表：群成员较多时从「更多」面板的「查看全部成员」进入，
 * 支持按姓名 / 职位 / 部门 / 工号搜索，点击成员进入个人资料页。
 */
@Composable
fun GroupMembersScreen(
    conversation: WeConversation?,
    members: List<WeUser>,
    meId: String,
    onBack: () -> Unit,
    onOpenUser: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    val ownerId = conversation?.ownerId
    val adminIds = conversation?.adminIds.orEmpty()
    val filtered = remember(members, query) {
        val q = query.trim()
        if (q.isEmpty()) {
            members
        } else {
            members.filter { user ->
                user.name.contains(q, ignoreCase = true) ||
                    user.title?.contains(q, ignoreCase = true) == true ||
                    user.deptName?.contains(q, ignoreCase = true) == true ||
                    user.employeeNo?.contains(q, ignoreCase = true) == true
            }
        }
    }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "群成员" else "Members",
                meta = conversation?.let { conv ->
                    listOfNotNull(
                        conv.name.takeIf { it.isNotBlank() },
                        "${members.size} ${if (zh) "人" else "members"}",
                        "${members.count { it.online }} ${if (zh) "人在线" else "online"}",
                    ).joinToString(" · ")
                },
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(10.dp))
            WeTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = if (zh) "搜索群成员（姓名 / 职位 / 部门）" else "Search members (name / title / dept)",
                maxLength = 40,
                leading = {
                    WeIcon(WeIcons.Search, contentDescription = null, size = 15.dp, tint = colors.ink3)
                },
                trailing = if (query.isNotEmpty()) {
                    {
                        WeIcon(
                            WeIcons.Close,
                            contentDescription = if (zh) "清空" else "Clear",
                            size = 14.dp,
                            tint = colors.ink3,
                            modifier = Modifier
                                .clip(CircleShape)
                                .pressable(onClick = { query = "" })
                                .padding(4.dp),
                        )
                    }
                } else {
                    null
                },
            )
            Spacer(Modifier.height(8.dp))
            if (filtered.isEmpty()) {
                WeEmptyState(
                    title = if (zh) "没有找到匹配的成员" else "No matching members",
                    hint = if (query.isNotBlank()) (if (zh) "换个关键词试试。" else "Try another keyword.") else null,
                )
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = org.wepo2021.office.designsystem.material.rememberStoredLazyListState("group-members:${conversation?.id ?: "x"}"),
                    contentPadding = PaddingValues(bottom = 28.dp),
                ) {
                    items(filtered, key = { it.id }) { member ->
                        Column {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WeRadius.r10))
                                    .pressable(onClick = { onOpenUser(member.id) })
                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WeAvatar(
                                    name = member.name,
                                    size = 38.dp,
                                    url = member.avatarUrl,
                                    online = member.online,
                                )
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
                                        if (member.id == ownerId) {
                                            Spacer(Modifier.width(6.dp))
                                            WeChip(text = if (zh) "群主" else "owner", tone = colors.accent)
                                        } else if (adminIds.contains(member.id)) {
                                            Spacer(Modifier.width(6.dp))
                                            WeChip(text = if (zh) "管理员" else "admin", tone = colors.blue)
                                        }
                                    }
                                    val sub = listOfNotNull(member.title, member.deptName)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        Spacer(Modifier.height(2.dp))
                                        WeText(
                                            text = sub,
                                            style = WeTheme.type.caption2,
                                            color = colors.ink3,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(6.dp))
                                WeText(
                                    text = if (member.online) (if (zh) "在线" else "Online") else (if (zh) "离线" else "Offline"),
                                    style = WeTheme.type.caption2,
                                    color = if (member.online) colors.blue else colors.ink3,
                                )
                                Spacer(Modifier.width(2.dp))
                                WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 14.dp, tint = colors.ink3)
                            }
                            WeDivider(inset = 52.dp)
                        }
                    }
                }
            }
        }
    }
}

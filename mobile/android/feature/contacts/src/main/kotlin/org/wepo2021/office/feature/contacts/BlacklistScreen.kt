package org.wepo2021.office.feature.contacts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

/** 黑名单：展示被拉黑的成员，支持移出黑名单。 */
@Composable
fun BlacklistScreen(
    users: List<WeUser>,
    blockedIds: Set<String>,
    onBack: () -> Unit,
    onUnblock: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    val blocked = users.filter { blockedIds.contains(it.id) }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                title = if (zh) "黑名单" else "Blocked",
                onBack = onBack,
                meta = if (zh) "${blocked.size} 人 · 对方发来的好友申请会被静默拒绝" else "${blocked.size} blocked · their friend requests are rejected silently",
            )
        },
    ) {
        if (blocked.isEmpty()) {
            WeEmptyState(
                title = if (zh) "黑名单是空的" else "No blocked members",
                hint = if (zh) "在成员资料页可以把对方加入黑名单。" else "Block someone from their profile page.",
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 14.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(blocked, key = { it.id }) { user ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WeRadius.r12))
                            .background(colors.surface)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeAvatar(name = user.name, size = 38.dp, url = user.avatarUrl, online = user.online)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            WeText(
                                text = user.name,
                                style = WeTheme.type.callout,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = listOfNotNull(user.title, user.deptName).joinToString(" · ")
                            if (sub.isNotBlank()) {
                                WeText(text = sub, style = WeTheme.type.caption2, color = colors.ink3, maxLines = 1)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        WeButton(
                            text = if (zh) "移出黑名单" else "Unblock",
                            onClick = { onUnblock(user.id) },
                            variant = WeButtonVariant.Secondary,
                        )
                    }
                }
            }
        }
    }
}

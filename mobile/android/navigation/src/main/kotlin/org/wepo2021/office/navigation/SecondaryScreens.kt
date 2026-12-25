package org.wepo2021.office.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import org.wepo2021.office.core.model.WeAnnouncement
import org.wepo2021.office.core.model.WeEvent
import org.wepo2021.office.core.model.WeNotification
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeBadge
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

@Composable
private fun Modifier.androidClickable(onClick: () -> Unit): Modifier = this.pressable(onClick = onClick)

@Composable
fun NotificationsScreen(
    notifications: List<WeNotification>,
    onBack: () -> Unit,
    onOpen: (WeNotification) -> Unit,
    onMarkAllRead: () -> Unit,
    modifier: Modifier = Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    val strings = LocalStrings.current
    val colors = WeTheme.colors
    val zh = strings === ZhStrings

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "通知" else "Notifications",
                meta = if (zh) "${notifications.count { !it.read }} 条未读" else "${notifications.count { !it.read }} unread",
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                WeText(
                    text = if (zh) "全部已读" else "Mark all read",
                    style = WeTheme.type.caption1,
                    color = colors.ink2,
                    modifier = Modifier
                        .clip(RoundedCornerShape(WeRadius.r8))
                        .background(colors.surface)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .androidClickable(onMarkAllRead),
                )
            }
            if (notifications.isEmpty()) {
                WeEmptyState(
                    title = if (zh) "没有通知" else "No notifications",
                    hint = if (zh) "审批、公告与系统消息会出现在这里。" else "Approvals, notices and system messages appear here.",
                )
            } else {
                LazyColumn(Modifier.fillMaxSize(), state = listState) {
                    items(notifications, key = { it.id }) { item ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .androidClickable { onOpen(item) }
                                .padding(vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!item.read) {
                                        WeBadge(count = 1)
                                        Spacer(Modifier.width(7.dp))
                                    }
                                    WeText(
                                        text = item.title,
                                        style = WeTheme.type.subhead,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (item.body.isNotBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    WeText(
                                        text = item.body,
                                        style = WeTheme.type.caption1,
                                        color = colors.ink2,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.height(3.dp))
                                WeText(
                                    text = TimeFormat.listLabel(item.createdAt),
                                    style = WeTheme.type.caption2,
                                    color = colors.ink3,
                                )
                            }
                            WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 13.dp, tint = colors.ink3)
                        }
                    }
                    item { Spacer(Modifier.height(90.dp)) }
                }
            }
        }
    }
}

@Composable
fun AnnouncementsScreen(
    announcements: List<WeAnnouncement>,
    onBack: () -> Unit,
    onOpen: (WeAnnouncement) -> Unit,
    modifier: Modifier = Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "公告" else "Notices",
                meta = if (zh) "${announcements.count { !it.read }} 条未读" else "${announcements.count { !it.read }} unread",
            )
        },
    ) {
        if (announcements.isEmpty()) {
            WeEmptyState(
                title = if (zh) "没有公告" else "No notices",
                hint = if (zh) "有新公告会在这里出现。" else "New notices will show up here.",
            )
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp), state = listState) {
                items(announcements, key = { it.id }) { item ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(WeRadius.r8))
                            .androidClickable { onOpen(item) }
                            .padding(vertical = 12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!item.read) {
                                WeBadge(count = 1)
                                Spacer(Modifier.width(7.dp))
                            }
                            WeText(
                                text = item.title,
                                style = WeTheme.type.headline,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        WeText(
                            text = "${item.authorName} · ${TimeFormat.listLabel(item.createdAt)}",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                        )
                    }
                }
                item { Spacer(Modifier.height(90.dp)) }
            }
        }
    }
}

@Composable
fun AnnouncementDetailScreen(
    announcement: WeAnnouncement?,
    onBack: () -> Unit,
    onMarkRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "公告详情" else "Notice",
                meta = announcement?.authorName,
            )
        },
    ) {
        if (announcement == null) {
            WeEmptyState(title = if (zh) "公告不存在" else "Not found", hint = null)
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(16.dp))
                WeText(text = announcement.title, style = WeTheme.type.title2, color = colors.ink)
                Spacer(Modifier.height(6.dp))
                WeText(
                    text = "${announcement.authorName} · ${TimeFormat.full(announcement.createdAt)}",
                    style = WeTheme.type.caption2,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(16.dp))
                LazyColumn(Modifier.weight(1f)) {
                    item {
                        WeText(text = announcement.content, style = WeTheme.type.body, color = colors.ink)
                    }
                }
                if (!announcement.read) {
                    org.wepo2021.office.designsystem.material.WeButton(
                        text = LocalStrings.current.announcementRead,
                        onClick = onMarkRead,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    )
                } else {
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}


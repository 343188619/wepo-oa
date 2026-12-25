package org.wepo2021.office.feature.workbench

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.WeAnnouncement
import org.wepo2021.office.core.model.WeEvent
import org.wepo2021.office.core.model.WeTodo
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.R
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeBadge
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.weAppear
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSectionLabel
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.rememberFirstListEntry
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

data class WorkbenchApp(
    val key: String,
    val title: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val badge: Int = 0,
    val enabled: Boolean = true,
)

/**
 * 工作台首页：今天要处理什么，排在应用网格之前。
 * 未实现的应用不出现在网格里，避免「看起来能用」的假入口。
 */
@Composable
fun WorkbenchScreen(
    userName: String,
    dateLabel: String,
    roleLabel: String = "",
    unread: Int,
    pendingApprovals: Int,
    openTodos: Int,
    apps: List<WorkbenchApp>,
    todayEvents: List<WeEvent>,
    announcements: List<WeAnnouncement>,
    columns: Int,
    onOpenApp: (String) -> Unit,
    onOpenAnnouncement: (WeAnnouncement) -> Unit,
    onOpenAllEvents: () -> Unit = {},
    modifier: Modifier = Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    val colors = WeTheme.colors
    val strings = LocalStrings.current
    val zh = strings === ZhStrings
    val hour = java.time.LocalTime.now().hour
    val greeting = when (hour) {
        in 0..4, 23 -> if (zh) "夜深了" else "Working late"
        in 5..8 -> if (zh) "早上好" else "Good morning"
        in 9..11 -> if (zh) "上午好" else "Good morning"
        in 12..13 -> if (zh) "中午好" else "Good noon"
        in 14..17 -> if (zh) "下午好" else "Good afternoon"
        else -> if (zh) "晚上好" else "Good evening"
    }
    val pendingTotal = pendingApprovals + openTodos

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                title = strings.tabWorkbench,
                meta = dateLabel,
            )
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // 平板 / 大屏：内容居中限宽 1120dp，应用网格自动增列，日程与公告并排展示
            val wide = maxWidth >= 720.dp
            val gridColumns = when {
                maxWidth >= 1040.dp -> 8
                maxWidth >= 880.dp -> 7
                maxWidth >= 720.dp -> 6
                else -> columns.coerceAtLeast(4)
            }
            val horizontalPad = if (wide) 22.dp else 14.dp
            val allowEntryAnim = rememberFirstListEntry("workbench-apps")
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxHeight().widthIn(max = 1120.dp).fillMaxWidth(),
            contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = 10.dp, bottom = 96.dp),
        ) {
            item {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(RoundedCornerShape(WeRadius.r12)),
                ) {
                    if (WeTheme.decor.pictures) {
                        Image(
                            painter = painterResource(R.drawable.wepo_vision),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alignment = androidx.compose.ui.BiasAlignment(0.84f, 0.72f),
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(colors.canvas.copy(alpha = 0.94f), colors.canvas.copy(alpha = 0.35f)),
                                ),
                            ),
                    )
                    Column(
                        Modifier
                            .matchParentSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WeText(
                                text = "$greeting，$userName",
                                style = WeTheme.type.headline,
                                color = colors.headerInk,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (roleLabel.isNotBlank()) {
                                WeText(
                                    text = roleLabel,
                                    style = WeTheme.type.caption2.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                                    color = colors.headerInk,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(colors.sand.copy(alpha = 0.92f))
                                        .padding(horizontal = 9.dp, vertical = 4.dp),
                                    maxLines = 1,
                                )
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        WeText(
                            text = if (pendingTotal > 0) {
                                if (zh) "今天还有 $pendingTotal 件事等你处理（$pendingApprovals 个待审批 · $openTodos 个待办）"
                                else "$pendingTotal things wait for you today ($pendingApprovals approvals · $openTodos to-dos)"
                            } else {
                                if (zh) "今天没有待处理事项，注意劳逸结合" else "Nothing pending today. Take a breather."
                            },
                            style = WeTheme.type.caption1,
                            color = colors.headerInk.copy(alpha = 0.68f),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatCard(
                        value = "$unread",
                        label = if (zh) "未读消息" else "Unread",
                        modifier = Modifier.weight(1f),
                    )
                    StatCard(
                        value = "$pendingApprovals",
                        label = if (zh) "待我审批" else "Approvals",
                        modifier = Modifier.weight(1f),
                    )
                    StatCard(
                        value = "$openTodos",
                        label = if (zh) "进行待办" else "To-dos",
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(14.dp))
                WeSectionLabel(text = if (zh) "常用" else "Apps")
                Spacer(Modifier.height(6.dp))
            }
            item {
                // 每格 42dp 图标 + 标题，行高 74dp；手机一行 4 个，紧凑不松散
                LazyVerticalGrid(
                    columns = GridCells.Fixed(gridColumns),
                    modifier = Modifier.fillMaxWidth().height((((apps.size + gridColumns - 1) / gridColumns) * 74).dp),
                    userScrollEnabled = false,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    gridItems(apps, key = { it.key }) { app ->
                        Column(
                            Modifier
                                .weAppear(index = apps.indexOf(app), riseDp = 8f, enabled = allowEntryAnim)
                                .clip(RoundedCornerShape(WeRadius.r10))
                                .pressable(enabled = app.enabled, scaleDown = 0.93f, onClick = { onOpenApp(app.key) })
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box {
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(WeRadius.r12))
                                        .background(colors.surface),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    WeIcon(app.icon, contentDescription = null, size = 19.dp, tint = colors.ink2)
                                }
                                if (app.badge > 0) {
                                    WeBadge(
                                        count = app.badge,
                                        compact = true,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 4.dp, y = (-5).dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            WeText(
                                text = app.title,
                                style = WeTheme.type.caption2,
                                color = colors.ink2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            if (wide) {
                // 大屏：今日日程与最新公告并排两栏，充分利用横向空间
                item {
                    Spacer(Modifier.height(18.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        Column(Modifier.weight(1f)) {
                            WeSectionLabel(
                                text = if (zh) "今日日程" else "Today",
                                trailing = if (zh) "查看全部" else "All",
                                onTrailingClick = onOpenAllEvents,
                            )
                            Spacer(Modifier.height(6.dp))
                            if (todayEvents.isEmpty()) {
                                WeText(
                                    text = if (zh) "今天没有日程。" else "Nothing scheduled today.",
                                    style = WeTheme.type.caption1,
                                    color = colors.ink3,
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                                )
                            } else {
                                todayEvents.forEach { event -> EventRow(event) }
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            val unreadNotices = announcements.count { !it.read }
                            WeSectionLabel(
                                text = if (zh) "最新公告" else "Latest notices",
                                trailing = if (unreadNotices > 0) {
                                    "$unreadNotices ${if (zh) "条未读" else "unread"}"
                                } else {
                                    if (zh) "全部" else "All"
                                },
                            )
                            Spacer(Modifier.height(6.dp))
                            if (announcements.isEmpty()) {
                                WeText(
                                    text = if (zh) "没有新公告。" else "No notices yet.",
                                    style = WeTheme.type.caption1,
                                    color = colors.ink3,
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                                )
                            } else {
                                announcements.take(4).forEach { announcement ->
                                    AnnouncementRow(announcement = announcement, onClick = { onOpenAnnouncement(announcement) })
                                }
                            }
                        }
                    }
                }
            } else {
                item {
                    WeSectionLabel(
                        text = if (zh) "今日日程" else "Today",
                        trailing = if (zh) "查看全部" else "All",
                        onTrailingClick = onOpenAllEvents,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                if (todayEvents.isEmpty()) {
                    item {
                        WeText(
                            text = if (zh) "今天没有日程。" else "Nothing scheduled today.",
                            style = WeTheme.type.caption1,
                            color = colors.ink3,
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                        )
                    }
                } else {
                    items(todayEvents, key = { "event-${it.id}" }) { event ->
                        EventRow(event)
                    }
                }
                item {
                    Spacer(Modifier.height(18.dp))
                    val unreadNotices = announcements.count { !it.read }
                    WeSectionLabel(
                        text = if (zh) "最新公告" else "Latest notices",
                        trailing = if (unreadNotices > 0) {
                            "$unreadNotices ${if (zh) "条未读" else "unread"}"
                        } else {
                            if (zh) "全部" else "All"
                        },
                    )
                }
                if (announcements.isEmpty()) {
                    item {
                        WeText(
                            text = if (zh) "没有新公告。" else "No notices yet.",
                            style = WeTheme.type.caption1,
                            color = colors.ink3,
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                        )
                    }
                } else {
                    items(announcements.take(3), key = { "ann-${it.id}" }) { announcement ->
                        AnnouncementRow(announcement = announcement, onClick = { onOpenAnnouncement(announcement) })
                    }
                }
            }
            item {
                Spacer(Modifier.height(22.dp))
                Column(
                    Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    WeText(
                        text = if (zh) "维科生态协会 · 青年主导 · 科学赋能 · 立足本土 · 链接全球" else "WEPO · Youth-led · Science-driven · Local roots · Global reach",
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Spacer(Modifier.height(3.dp))
                    WeText(
                        text = "弥合发展与保护的鸿沟 · wepo2021.org",
                        style = WeTheme.type.caption2,
                        color = colors.ink3.copy(alpha = 0.8f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
            }
        }
    }
}

@Composable
private fun AnnouncementRow(announcement: WeAnnouncement, onClick: () -> Unit) {
    val colors = WeTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r8))
            .pressable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!announcement.read) {
            WeBadge(count = 1)
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            WeText(
                text = announcement.title,
                style = WeTheme.type.subhead,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            WeText(
                text = "${announcement.authorName} · ${TimeFormat.listLabel(announcement.createdAt)}",
                style = WeTheme.type.caption2,
                color = colors.ink3,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = WeTheme.colors
    Column(
        modifier
            .clip(RoundedCornerShape(WeRadius.r10))
            .background(colors.surface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        WeText(text = value, style = WeTheme.type.title3, color = colors.ink)
        Spacer(Modifier.height(2.dp))
        WeText(text = label, style = WeTheme.type.caption2, color = colors.ink3)
    }
}

@Composable
private fun EventRow(event: WeEvent) {
    val colors = WeTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r8))
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeText(
            text = if (event.endAt - event.startAt >= 24 * 60 * 60 * 1000L) (if (LocalStrings.current === ZhStrings) "全天" else "All day") else TimeFormat.time(event.startAt),
            style = WeTheme.type.caption1,
            color = colors.ink3,
        )
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .width(2.dp)
                .height(24.dp)
                .background(colors.sand),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            WeText(
                text = event.title,
                style = WeTheme.type.subhead,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            event.location?.let {
                WeText(text = it, style = WeTheme.type.caption2, color = colors.ink3, maxLines = 1)
            }
        }
    }
}

/** 待办清单（工作台入口）。 */
@Composable
fun TodoListPanel(
    todos: List<WeTodo>,
    onToggle: (WeTodo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    Column(modifier.fillMaxWidth()) {
        if (todos.isEmpty()) {
            WeText(
                text = if (zh) "没有待办。" else "No to-dos.",
                style = WeTheme.type.caption1,
                color = colors.ink3,
                modifier = Modifier.padding(vertical = 10.dp),
            )
        }
        todos.forEach { todo ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .pressable(onClick = { onToggle(todo) })
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (todo.done) colors.header else colors.surface)
                        .then(
                            if (todo.done) Modifier
                            else Modifier.background(colors.surface),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (todo.done) {
                        WeIcon(WeIcons.Check, contentDescription = null, size = 12.dp, tint = colors.headerInk)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    WeText(
                        text = todo.title,
                        style = WeTheme.type.subhead,
                        color = if (todo.done) colors.ink3 else colors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    todo.dueAt?.let {
                        WeText(
                            text = TimeFormat.listLabel(it),
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                        )
                    }
                }
            }
        }
    }
}

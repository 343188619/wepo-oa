package org.wepo2021.office.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.WeDocBrief
import org.wepo2021.office.core.model.WeDriveItem
import org.wepo2021.office.core.model.WeMessage
import org.wepo2021.office.core.model.WeSearchResults
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSectionLabel
import org.wepo2021.office.designsystem.material.WeSkeletonList
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

/** 全局搜索：一次查询，分组呈现联系人、消息、公告、文件、审批、公文，全部支持精确跳转。 */
@Composable
fun GlobalSearchScreen(
    query: String,
    results: WeSearchResults?,
    loading: Boolean,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    onOpenUser: (WeUser) -> Unit,
    onOpenMessage: (WeMessage) -> Unit,
    onOpenAnnouncement: (String) -> Unit,
    onOpenApproval: (String) -> Unit,
    onOpenFile: (WeDriveItem) -> Unit,
    onOpenDocument: (WeDocBrief) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val strings = LocalStrings.current
    val zh = strings === ZhStrings

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "搜索" else "Search",
                meta = if (zh) "成员、消息、公告、文件" else "People, messages, notices, files",
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(12.dp))
            WeTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = if (zh) "搜点什么" else "Search",
                imeAction = ImeAction.Search,
                onImeAction = onSubmit,
                keyboardType = KeyboardType.Text,
            )
            Spacer(Modifier.height(10.dp))
            when {
                loading -> WeSkeletonList(rows = 5)
                results == null -> WeEmptyState(
                    title = if (zh) "输入关键词开始搜索" else "Type to search",
                    hint = if (zh) "支持姓名、消息内容、公告标题与文件名。" else "Names, message text, notice titles and files.",
                )
                results.isEmpty -> WeEmptyState(
                    title = if (zh) "没有找到「$query」" else "Nothing found for \"$query\"",
                    hint = if (zh) "换个关键词试试。" else "Try a different keyword.",
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    state = org.wepo2021.office.designsystem.material.rememberStoredLazyListState("search-results"),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    if (results.contacts.isNotEmpty()) {
                        item { WeSectionLabel(if (zh) "成员" else "People"); Spacer(Modifier.height(4.dp)) }
                        items(results.contacts, key = { "u-${it.id}" }) { user ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WeRadius.r8))
                                    .pressable(onClick = { onOpenUser(user) })
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WeAvatar(name = user.name, size = 34.dp, url = user.avatarUrl)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        WeText(
                                            text = user.name,
                                            style = WeTheme.type.subhead,
                                            color = colors.ink,
                                            maxLines = 1,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (user.verified) {
                                            Spacer(Modifier.width(4.dp))
                                            org.wepo2021.office.designsystem.material.WeVerifiedBadge(14.dp)
                                        }
                                    }
                                    val sub = listOfNotNull(user.title, user.deptName).joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        WeText(text = sub, style = WeTheme.type.caption2, color = colors.ink3, maxLines = 1)
                                    }
                                }
                                WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 13.dp, tint = colors.ink3)
                            }
                            RowDivider()
                        }
                    }
                    if (results.messages.isNotEmpty()) {
                        item { WeSectionLabel(if (zh) "消息" else "Messages"); Spacer(Modifier.height(4.dp)) }
                        items(results.messages, key = { "m-${it.id}" }) { message ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WeRadius.r8))
                                    .pressable(onClick = { onOpenMessage(message) })
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    WeText(
                                        text = message.senderName.ifBlank { if (zh) "消息" else "Message" },
                                        style = WeTheme.type.caption1,
                                        color = colors.ink3,
                                        maxLines = 1,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    WeText(
                                        text = message.content,
                                        style = WeTheme.type.subhead,
                                        color = colors.ink,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    WeText(
                                        text = TimeFormat.listLabel(message.createdAt),
                                        style = WeTheme.type.caption2,
                                        color = colors.ink3,
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 13.dp, tint = colors.ink3)
                            }
                            RowDivider()
                        }
                    }
                    if (results.announcements.isNotEmpty()) {
                        item { WeSectionLabel(if (zh) "公告" else "Notices"); Spacer(Modifier.height(4.dp)) }
                        items(results.announcements, key = { "a-${it.id}" }) { item ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WeRadius.r8))
                                    .pressable(onClick = { onOpenAnnouncement(item.id) })
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    WeText(text = item.title, style = WeTheme.type.subhead, color = colors.ink, maxLines = 1)
                                    WeText(
                                        text = TimeFormat.listLabel(item.createdAt),
                                        style = WeTheme.type.caption2,
                                        color = colors.ink3,
                                    )
                                }
                                WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 13.dp, tint = colors.ink3)
                            }
                            RowDivider()
                        }
                    }
                    if (results.files.isNotEmpty()) {
                        item { WeSectionLabel(if (zh) "文件" else "Files"); Spacer(Modifier.height(4.dp)) }
                        items(results.files, key = { "f-${it.id}" }) { file ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WeRadius.r8))
                                    .pressable(onClick = { onOpenFile(file) })
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WeIcon(WeIcons.File, contentDescription = null, size = 16.dp, tint = colors.ink3)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    WeText(text = file.name, style = WeTheme.type.subhead, color = colors.ink, maxLines = 1)
                                    WeText(
                                        text = if (file.isFolder) (if (zh) "文件夹" else "Folder") else TimeFormat.fileSize(file.size),
                                        style = WeTheme.type.caption2,
                                        color = colors.ink3,
                                    )
                                }
                                WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 13.dp, tint = colors.ink3)
                            }
                            RowDivider()
                        }
                    }
                    if (results.approvals.isNotEmpty()) {
                        item { WeSectionLabel(if (zh) "审批" else "Approvals"); Spacer(Modifier.height(4.dp)) }
                        items(results.approvals, key = { "ap-${it.id}" }) { approval ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WeRadius.r8))
                                    .pressable(onClick = { onOpenApproval(approval.id) })
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    WeText(text = approval.title, style = WeTheme.type.subhead, color = colors.ink, maxLines = 1)
                                    WeText(
                                        text = TimeFormat.listLabel(approval.createdAt),
                                        style = WeTheme.type.caption2,
                                        color = colors.ink3,
                                    )
                                }
                                WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 13.dp, tint = colors.ink3)
                            }
                            RowDivider()
                        }
                    }
                    if (results.documents.isNotEmpty()) {
                        item { WeSectionLabel(if (zh) "公文" else "Documents"); Spacer(Modifier.height(4.dp)) }
                        items(results.documents, key = { "d-${it.id}" }) { doc ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WeRadius.r8))
                                    .pressable(onClick = { onOpenDocument(doc) })
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    WeText(text = doc.title, style = WeTheme.type.subhead, color = colors.ink, maxLines = 1)
                                    val sub = listOf(doc.docNo, doc.status).filter { it.isNotBlank() }.joinToString(" · ")
                                    if (sub.isNotBlank()) {
                                        WeText(text = sub, style = WeTheme.type.caption2, color = colors.ink3)
                                    }
                                }
                                WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 13.dp, tint = colors.ink3)
                            }
                            RowDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(WeTheme.colors.line.copy(alpha = 0.5f)),
    )
}

package org.wepo2021.office.feature.workbench

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.WeMoment
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.material.WeAsyncImage
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeCard
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

/**
 * 企业朋友圈：动态、配图、点赞与评论。
 * 图片地址是 /api/files/xxx 相对路径，交给 WeAsyncImage 补全并带 Token。
 */
@Composable
fun MomentsScreen(
    moments: List<WeMoment>,
    meId: String,
    avatarOf: (String) -> String?,
    busy: Boolean,
    notice: String?,
    onBack: () -> Unit,
    onLike: (WeMoment) -> Unit,
    onComment: (WeMoment, String) -> Unit,
    onPublish: (String) -> Unit,
    onOpenImage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    var publishing by remember { mutableStateOf(false) }
    var commentTarget by remember { mutableStateOf<String?>(null) }
    var commentDraft by remember { mutableStateOf("") }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = "朋友圈",
                meta = "${moments.size} 条动态",
                actions = {
                    Row {
                        WeIconButton(label = "发布动态", onClick = { publishing = true }) {
                            WeIcon(WeIcons.Plus, contentDescription = null, size = 20.dp, tint = colors.headerInk)
                        }

                    }
                },
            )
        },
    ) {
        if (moments.isEmpty()) {
            WeEmptyState(
                title = "还没有动态",
                hint = "发一条动态，同事就能在朋友圈看到。",
                actionText = "发布动态",
                onAction = { publishing = true },
            )
        } else {
            val listState = org.wepo2021.office.designsystem.material.rememberStoredLazyListState("moments-list")
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                notice?.let { text ->
                    item { WeText(text = text, style = WeTheme.type.caption1, color = colors.ink3) }
                }
                items(moments, key = { it.id }) { moment ->
                    MomentCard(
                        moment = moment,
                        meId = meId,
                        avatar = avatarOf(moment.authorId),
                        busy = busy,
                        commenting = commentTarget == moment.id,
                        commentDraft = commentDraft,
                        onCommentDraft = { commentDraft = it },
                        onToggleComment = {
                            commentTarget = if (commentTarget == moment.id) null else moment.id
                            commentDraft = ""
                        },
                        onSendComment = { text ->
                            commentTarget = null
                            commentDraft = ""
                            onComment(moment, text)
                        },
                        onLike = { onLike(moment) },
                        onOpenImage = onOpenImage,
                    )
                }
            }
        }

        if (publishing) {
            PublishMomentSheet(
                busy = busy,
                onDismiss = { publishing = false },
                onSubmit = { text ->
                    publishing = false
                    onPublish(text)
                },
            )
        }
    }
}

@Composable
private fun MomentCard(
    moment: WeMoment,
    meId: String,
    avatar: String?,
    busy: Boolean,
    commenting: Boolean,
    commentDraft: String,
    onCommentDraft: (String) -> Unit,
    onToggleComment: () -> Unit,
    onSendComment: (String) -> Unit,
    onLike: () -> Unit,
    onOpenImage: (String) -> Unit,
) {
    val colors = WeTheme.colors
    val liked = moment.likes.contains(meId)
    WeCard(padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeAvatar(name = moment.authorName, size = 36.dp, url = avatar)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                WeText(
                    text = moment.authorName.ifBlank { "同事" },
                    style = WeTheme.type.headline,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                WeText(
                    text = TimeFormat.full(moment.createdAt),
                    style = WeTheme.type.caption2,
                    color = colors.ink3,
                    maxLines = 1,
                )
            }
            if (moment.visibility.isNotBlank()) {
                WeText(
                    text = moment.visibility,
                    style = WeTheme.type.caption2,
                    color = colors.ink3,
                    maxLines = 1,
                )
            }
        }
        if (moment.content.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            WeText(text = moment.content, style = WeTheme.type.body, color = colors.ink)
        }
        if (moment.images.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                moment.images.take(3).forEach { image ->
                    WeAsyncImage(
                        url = image,
                        contentDescription = "动态图片",
                        contentScale = ContentScale.Crop,
                        fallbackColor = colors.surfaceSunken,
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(WeRadius.r10))
                            .pressable(onClick = { onOpenImage(image) }),
                    )
                }
            }
            if (moment.images.size > 3) {
                Spacer(Modifier.height(4.dp))
                WeText(
                    text = "共 ${moment.images.size} 张图片",
                    style = WeTheme.type.caption2,
                    color = colors.ink3,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(WeRadius.r8))
                    .pressable(enabled = !busy, onClick = onLike, scaleDown = 0.92f)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                WeText(
                    text = if (liked) "已赞 ${moment.likes.size}" else "赞 ${moment.likes.size}",
                    style = WeTheme.type.caption1,
                    color = if (liked) colors.accent else colors.ink2,
                )
            }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(WeRadius.r8))
                    .pressable(onClick = onToggleComment, scaleDown = 0.92f)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                WeText(
                    text = "评论 ${moment.comments.size}",
                    style = WeTheme.type.caption1,
                    color = colors.ink2,
                )
            }
        }
        if (moment.comments.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r10))
                    .background(colors.surfaceSunken)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Column {
                    moment.comments.forEach { comment ->
                        WeText(
                            text = "${comment.userName.ifBlank { "同事" }}：${comment.content}",
                            style = WeTheme.type.caption1,
                            color = colors.ink2,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            }
        }
        if (commenting) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WeTextField(
                    value = commentDraft,
                    onValueChange = onCommentDraft,
                    placeholder = "写评论",
                    modifier = Modifier.weight(1f),
                    maxLength = 200,
                )
                WeButton(
                    text = "发送",
                    onClick = { onSendComment(commentDraft.trim()) },
                    enabled = commentDraft.isNotBlank() && !busy,
                    variant = WeButtonVariant.Secondary,
                    modifier = Modifier.widthIn(min = 76.dp),
                )
            }
        }
    }
}

@Composable
private fun PublishMomentSheet(
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val colors = WeTheme.colors
    var text by remember { mutableStateOf("") }
    WeSheet(
        onDismiss = onDismiss,
        title = "发布动态",
        subtitle = "同事在朋友圈就能看到这条动态。",
    ) {
        WeTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = "这一刻的想法…",
            maxLength = 500,
        )
        Spacer(Modifier.height(8.dp))
        WeText(
            text = "配图请到「云盘」上传后在网页端补充；这里先发纯文字动态。",
            style = WeTheme.type.caption2,
            color = colors.ink3,
        )
        Spacer(Modifier.height(14.dp))
        WeButton(
            text = if (busy) "发布中…" else "发布",
            onClick = { onSubmit(text.trim()) },
            enabled = text.isNotBlank() && !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
    }
}

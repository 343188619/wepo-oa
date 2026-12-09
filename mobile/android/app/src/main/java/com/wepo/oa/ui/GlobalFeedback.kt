package com.wepo.oa.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wepo.oa.data.AppState
import com.wepo.oa.data.ToastKind
import com.wepo.oa.data.ToastMessage
import com.wepo.oa.data.TransferStatus
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.ui.theme.TransferOnSurface
import com.wepo.oa.ui.theme.TransferSurface
import com.wepo.oa.util.fileSize
import kotlinx.coroutines.delay

@Composable
fun GlobalFeedbackLayer(state: AppState, modifier: Modifier = Modifier) {
    // 独立应用内子窗口位于所有 Dialog 之上，不需要“显示在其他应用上层”权限。
    androidx.compose.ui.window.Popup(
        properties = androidx.compose.ui.window.PopupProperties(
            focusable = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        FeedbackContent(state, modifier)
    }
}

@Composable
private fun FeedbackContent(state: AppState, modifier: Modifier = Modifier) {
    val message = state.toast
    LaunchedEffect(message?.id) {
        if (message != null) {
            delay(message.duration)
            if (state.toast?.id == message.id) state.dismissToast()
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AnimatedVisibility(
            visible = message != null,
            enter = slideInVertically { -it - 40 } + fadeIn(),
            exit = slideOutVertically { -it - 40 } + fadeOut()
        ) {
            if (message != null) {
                ToastCard(message) { state.dismissToast() }
            }
        }
        val active = state.transfers.tasks.filter {
            it.status == TransferStatus.RUNNING || it.status == TransferStatus.ERROR ||
                it.status == TransferStatus.CANCELLED || it.status == TransferStatus.SUCCESS
        }.take(3)
        if (active.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                active.forEach { task ->
                    TransferCard(
                        name = task.name,
                        progress = task.progress,
                        received = task.received,
                        total = task.total,
                        speed = task.speed,
                        status = task.status,
                        error = task.error,
                        kind = task.kind,
                        onCancel = { state.transfers.cancel(task.id) },
                        onRetry = { state.transfers.retry(task.id) },
                        onDismiss = { state.transfers.dismiss(task.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ToastCard(message: ToastMessage, onDismiss: () -> Unit) {
    val accent = when (message.kind) {
        ToastKind.SUCCESS -> Color(0xFF167A43)
        ToastKind.ERROR -> Danger
        ToastKind.INFO -> Ink
        ToastKind.BUSY -> Muted
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Panel)
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .clickable { onDismiss() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = when (message.kind) {
                    ToastKind.SUCCESS -> "操作成功"
                    ToastKind.ERROR -> "操作未完成"
                    ToastKind.BUSY -> "处理中"
                    ToastKind.INFO -> "提示"
                },
                fontSize = 9.sp,
                color = accent,
                fontWeight = FontWeight.Black
            )
            Text(message.text, fontSize = 12.sp, color = Ink, lineHeight = 17.sp)
        }
        Text("×", fontSize = 18.sp, color = Muted, modifier = Modifier.padding(horizontal = 8.dp))
    }
}

@Composable
private fun TransferCard(
    name: String,
    progress: Float,
    received: Long,
    total: Long,
    speed: Long,
    status: TransferStatus,
    error: String?,
    kind: String,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(TransferSurface)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (kind == "upload") "上传" else "下载",
                fontSize = 9.sp,
                color = Acid,
                fontWeight = FontWeight.Black
            )
            Spacer(Modifier.width(8.dp))
            Text(
                name,
                fontSize = 11.sp,
                color = TransferOnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            when (status) {
                TransferStatus.RUNNING -> Text("取消", fontSize = 10.sp, color = TransferOnSurface.copy(alpha = 0.72f), modifier = Modifier.clickable { onCancel() })
                TransferStatus.ERROR -> Text("重试", fontSize = 10.sp, color = Acid, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onRetry() })
                else -> Text("关闭", fontSize = 10.sp, color = TransferOnSurface.copy(alpha = 0.72f), modifier = Modifier.clickable { onDismiss() })
            }
        }
        Spacer(Modifier.height(7.dp))
        if (status == TransferStatus.RUNNING) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = Acid,
                trackColor = Paper2.copy(alpha = 0.28f)
            )
            Spacer(Modifier.height(5.dp))
            Text(
                "${fileSize(received)} / ${fileSize(total)} · ${(progress * 100).toInt()}%" +
                    if (speed > 0) " · ${fileSize(speed)}/s" else "",
                fontSize = 9.sp,
                color = TransferOnSurface.copy(alpha = 0.72f)
            )
        } else {
            Text(
                when (status) {
                    TransferStatus.ERROR -> error ?: "传输失败，请重试"
                    TransferStatus.CANCELLED -> "已取消，临时分片将由服务器清理"
                    TransferStatus.SUCCESS -> "传输完成"
                    else -> ""
                },
                fontSize = 10.sp,
                color = if (status == TransferStatus.ERROR) Color(0xFFFFB4A8) else TransferOnSurface.copy(alpha = 0.72f),
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
fun FriendRequestsDialog(state: AppState, onDismiss: () -> Unit) {
    val requests = state.friendRequests
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .wepoCard(radius = WepoRadiusLarge)
                .padding(20.dp)
        ) {
            Text("好友申请", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Ink)
            Text("接受后可发起新的单聊；既有会话和群聊不受影响。", fontSize = 10.sp, color = Muted)
            Spacer(Modifier.height(12.dp))
            if (requests.isEmpty()) EmptyState("暂无好友申请")
            LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                items(requests.take(50), key = { it.id }) { request ->
                    FriendRequestRow(state, request)
                    Hairline()
                }
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton("关闭", onClick = onDismiss)
        }
    }
}

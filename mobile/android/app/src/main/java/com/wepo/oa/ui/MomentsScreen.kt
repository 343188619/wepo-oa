package com.wepo.oa.ui

import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import com.wepo.oa.data.AppState
import com.wepo.oa.data.Comment
import com.wepo.oa.data.Moment
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.util.compressImage
import com.wepo.oa.util.relativeTime
import com.wepo.oa.util.saveImageToGallery
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MomentsScreen(state: AppState) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var composing by remember { mutableStateOf(false) }
    var content by remember { mutableStateOf("") }
    val defaultMomentVisibility = (boot.me.settings as? kotlinx.serialization.json.JsonObject)
        ?.get("momentsScope")?.let { runCatching { it.toString().toBooleanStrict() }.getOrNull() }
        ?: true
    var visibility by remember { mutableStateOf(if (defaultMomentVisibility) "全员可见" else "仅自己") }
    var uploaded by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var commentTarget by remember { mutableStateOf<Moment?>(null) }
    val momentListState = rememberPersistentLazyListState("moments")
    var commentText by remember { mutableStateOf("") }
    var viewer by remember { mutableStateOf<String?>(null) }
    var coverBusy by remember { mutableStateOf(false) }
    var confirmRemoveCover by remember { mutableStateOf(false) }
    var deleteMomentTarget by remember { mutableStateOf<Moment?>(null) }
    var deleteCommentTarget by remember { mutableStateOf<Pair<Moment, Comment>?>(null) }
    var deleteBusy by remember { mutableStateOf(false) }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                coverBusy = true
                try {
                    val bytes = compressImage(context, uri, 1600, 82) ?: throw Exception("封面读取失败")
                    val dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                    state.updateProfile(coverUrl = dataUrl)
                        .onSuccess { state.toast("朋友圈封面已更新") }
                        .onFailure { state.toast(it.message ?: "封面更新失败") }
                } catch (e: Exception) {
                    state.toast(e.message ?: "封面更新失败")
                } finally {
                    coverBusy = false
                }
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            try {
                val added = uploaded.toMutableList()
                uris.take(9 - added.size).forEach { uri ->
                    val bytes = compressImage(context, uri) ?: return@forEach
                    val name = "moment_${System.currentTimeMillis()}.jpg"
                    val item = state.api.upload(name, bytes, "image/jpeg", null, source = "message")
                    added.add(item.item.id to "/api/files/${item.item.id}")
                }
                uploaded = added
            } catch (e: Exception) {
                state.toast(e.message ?: "图片上传失败")
            } finally {
                busy = false
            }
        }
    }

    fun publish() {
        if (content.isBlank() && uploaded.isEmpty()) {
            state.toast("请输入内容或添加图片")
            return
        }
        busy = true
        scope.launch {
            try {
                state.api.createMoment(content.trim(), uploaded.map { it.second }, visibility)
                state.refresh()
                composing = false
                content = ""
                uploaded = emptyList()
                state.toast("已发布")
            } catch (e: Exception) {
                state.toast(e.message ?: "发布失败")
            } finally {
                busy = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "朋友圈",
            subtitle = "${boot.moments.size} 条企业动态",
            onBack = { state.pop() },
            actions = { SmallAction("发布") { composing = true } }
        )
        LazyColumn(state = momentListState, modifier = Modifier.fillMaxSize()) {
            item {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(168.dp)
                            .background(Paper2)
                    ) {
                        val cover = state.api.fileUrl(
                            com.wepo.oa.data.MediaCache.profileImage(
                                boot.me.coverUrl,
                                boot.me.coverVersion ?: boot.me.profileImageVersion
                            )
                        )
                        if (!cover.isNullOrBlank()) {
                            AsyncImage(
                                model = coil.request.ImageRequest.Builder(context)
                                    .data(cover)
                                    .memoryCacheKey(com.wepo.oa.data.MediaCache.imageKey(cover))
                                    .diskCacheKey(com.wepo.oa.data.MediaCache.imageKey(cover))
                                    .build(),
                                contentDescription = t("朋友圈封面"),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                "设置一张朋友圈封面，展示你的个人主页",
                                fontSize = 11.sp,
                                color = Muted,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(Paper.copy(alpha = 0.9f))
                                    .clickable { coverPicker.launch("image/*") }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    if (coverBusy) "上传中…" else if (cover.isNullOrBlank()) "设置封面" else "更换封面",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Ink
                                )
                            }
                            if (!boot.me.coverUrl.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier
                                        .background(Paper.copy(alpha = 0.9f))
                                        .clickable { confirmRemoveCover = true }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text("移除", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Ink)
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Panel)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(user = boot.me, size = 46.dp, state = state)
                        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(boot.me.name, fontSize = 15.sp, fontWeight = FontWeight.Black, color = Ink)
                            Text("${boot.me.title} · ${state.deptName(boot.me.deptId)}", fontSize = 10.sp, color = Muted)
                        }
                        Box(
                            modifier = Modifier
                                .background(Ink)
                                .clickable { composing = true }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text("发动态", color = Paper, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Hairline()
                }
            }
            itemsIndexed(boot.moments, key = { _, moment -> moment.id }) { index, moment ->
                StaggeredAppear(index = index, key = moment.id) {
                    MomentCard(
                        state = state,
                        moment = moment,
                        onLike = {
                            scope.launch {
                                try {
                                    state.api.likeMoment(moment.id)
                                    state.refresh()
                                } catch (e: Exception) {
                                    state.toast(e.message ?: "操作失败")
                                }
                            }
                        },
                        onComment = {
                            commentTarget = moment
                            commentText = ""
                        },
                        onImage = { viewer = state.api.fileUrl(it) },
                        onDeleteMoment = if (moment.authorId == boot.me.id || boot.me.role == "admin") {
                            { deleteMomentTarget = moment }
                        } else null,
                        onDeleteComment = { comment ->
                            if (comment.userId == boot.me.id || moment.authorId == boot.me.id || boot.me.role == "admin") {
                                deleteCommentTarget = moment to comment
                            }
                        }
                    )
                }
            }
            if (boot.moments.isEmpty()) item { EmptyState("还没有动态", "发布第一条企业朋友圈") }
            item { Spacer(Modifier.height(26.dp)) }
        }
    }

    if (composing) {
        Dialog(onDismissRequest = { if (!busy) composing = false }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("发布动态", fontSize = 19.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(12.dp))
                WField("内容", content, { content = it }, "分享工作进展或团队时刻…", singleLine = false, minLines = 4)
                Spacer(Modifier.height(10.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("全员可见", "仅自己", state.deptName(boot.me.deptId)).forEach { option ->
                        Chip(option, selected = visibility == option) { visibility = option }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton(if (busy) "处理中…" else "添加图片") { picker.launch("image/*") }
                    Text("${uploaded.size}/9", fontSize = 11.sp, color = Muted, modifier = Modifier.padding(top = 12.dp))
                }
                if (uploaded.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 10.dp)) {
                        uploaded.take(4).forEach { (_, url) ->
                            AsyncImage(
                                model = state.api.fileUrl(url),
                                contentDescription = t("预览"),
                                modifier = Modifier.size(52.dp).background(Paper2)
                            )
                        }
                        if (uploaded.size > 4) {
                            Box(Modifier.size(52.dp).background(Paper2), contentAlignment = Alignment.Center) {
                                Text("+${uploaded.size - 4}", fontSize = 12.sp, color = Ink, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { if (!busy) composing = false }
                    PrimaryButton(if (busy) "发布中…" else "发布", modifier = Modifier.weight(1f), enabled = !busy) { publish() }
                }
            }
        }
    }

    val target = commentTarget
    if (target != null) {
        Dialog(onDismissRequest = { commentTarget = null }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("评论", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Text(
                    target.content.take(40),
                    fontSize = 11.sp,
                    color = Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                Spacer(Modifier.height(8.dp))
                WField("评论内容", commentText, { commentText = it }, "说点什么…", singleLine = false, minLines = 2)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { commentTarget = null }
                    PrimaryButton("发送") {
                        if (commentText.isBlank()) {
                            state.error("评论内容不能为空")
                            return@PrimaryButton
                        }
                        scope.launch {
                            try {
                                state.api.commentMoment(target.id, commentText.trim())
                                state.refresh()
                                commentTarget = null
                            } catch (e: Exception) {
                                state.toast(e.message ?: "评论失败")
                            }
                        }
                    }
                }
            }
        }
    }

    val momentToDelete = deleteMomentTarget
    if (momentToDelete != null) {
        ConfirmDialog(
            title = "删除动态",
            message = "确定删除这条动态及其全部评论？删除后无法恢复，也不提供撤销。",
            confirmText = "确认删除",
            danger = true,
            busy = deleteBusy,
            onConfirm = {
                if (deleteBusy) return@ConfirmDialog
                deleteBusy = true
                scope.launch {
                    try {
                        state.api.deleteMoment(momentToDelete.id)
                        state.refresh()
                        deleteMomentTarget = null
                        state.toast("动态已删除，无法恢复")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "删除失败，请重试")
                    } finally {
                        deleteBusy = false
                    }
                }
            },
            onDismiss = { deleteMomentTarget = null }
        )
    }

    val commentToDelete = deleteCommentTarget
    if (commentToDelete != null) {
        ConfirmDialog(
            title = "删除评论",
            message = "确定删除这条评论？删除后无法恢复。",
            confirmText = "确认删除",
            danger = true,
            busy = deleteBusy,
            onConfirm = {
                if (deleteBusy) return@ConfirmDialog
                deleteBusy = true
                scope.launch {
                    try {
                        state.api.deleteMomentComment(commentToDelete.first.id, commentToDelete.second.id)
                        state.refresh()
                        deleteCommentTarget = null
                        state.toast("评论已删除")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "删除失败，请重试")
                    } finally {
                        deleteBusy = false
                    }
                }
            },
            onDismiss = { deleteCommentTarget = null }
        )
    }

    if (confirmRemoveCover) {
        ConfirmDialog(
            title = "移除朋友圈封面",
            message = "确定移除当前封面？移除后不保留原图，需要重新上传才能恢复。",
            confirmText = "确认移除",
            danger = true,
            busy = coverBusy,
            onConfirm = {
                if (coverBusy) return@ConfirmDialog
                coverBusy = true
                scope.launch {
                    state.updateProfile(coverUrl = "")
                        .onSuccess {
                            confirmRemoveCover = false
                            state.toast("封面已移除，无法撤销")
                        }
                        .onFailure { state.toast(it.message ?: "移除失败") }
                    coverBusy = false
                }
            },
            onDismiss = { confirmRemoveCover = false }
        )
    }

    val image = viewer
    if (image != null) {
        MediaViewerDialog(
            url = image,
            onClose = { viewer = null },
            onSave = {
                scope.launch {
                    try {
                        val bytes = state.api.downloadRaw(image)
                        val ok = saveImageToGallery(context, bytes)
                        state.toast(if (ok) "已保存到相册" else "保存失败，请检查存储权限")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "保存失败")
                    }
                }
            }
        )
    }
}

@Composable
private fun MomentCard(
    state: AppState,
    moment: Moment,
    onLike: () -> Unit,
    onComment: () -> Unit,
    onImage: (String) -> Unit,
    onDeleteMoment: (() -> Unit)? = null,
    onDeleteComment: (Comment) -> Unit = {}
) {
    val author = state.userById(moment.authorId)
    val me = state.me
    val liked = moment.likes.contains(me?.id)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Panel)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(user = author, size = 40.dp, state = state)
            Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                Text(author?.name ?: "成员", fontSize = 14.sp, fontWeight = FontWeight.Black, color = Ink)
                Text(
                    "${author?.title ?: ""} · ${relativeTime(moment.createdAt)} · ${moment.visibility}",
                    fontSize = 9.sp,
                    color = Muted
                )
            }
            if (onDeleteMoment != null) {
                Text(
                    "删除",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Danger,
                    modifier = Modifier.clickable { onDeleteMoment() }.padding(6.dp)
                )
            }
        }
        if (moment.content.isNotBlank()) {
            Text(
                moment.content,
                fontSize = 14.sp,
                color = Ink,
                lineHeight = 22.sp,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
        if (moment.images.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            moment.images.chunked(3).forEach { rowImages ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                    rowImages.forEach { src ->
                        AsyncImage(
                            model = state.api.fileUrl(src),
                            contentDescription = t("动态图片"),
                            modifier = Modifier
                                .weight(1f)
                                .height(96.dp)
                                .background(Paper2)
                                .pressClickable(pressScale = 0.97f) { onImage(src) }
                        )
                    }
                    repeat(3 - rowImages.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (liked) "已赞 ${moment.likes.size}" else "赞 ${moment.likes.size}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (liked) Ink else Muted,
                modifier = Modifier
                    .clickable { onLike() }
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            )
            Spacer(Modifier.width(16.dp))
            Text(
                text = "评论 ${moment.comments.size}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Muted,
                modifier = Modifier
                    .clickable { onComment() }
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            )
        }
        if (moment.likes.isNotEmpty()) {
            Text(
                text = "❤ " + moment.likes.mapNotNull { state.userById(it)?.name }.joinToString("、"),
                fontSize = 10.sp,
                color = Muted,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Paper2)
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            )
        }
        moment.comments.forEach { comment ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Paper2)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    "${state.userById(comment.userId)?.name ?: "成员"}：",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink
                )
                Text(
                    comment.content,
                    fontSize = 10.sp,
                    color = Ink,
                    lineHeight = 16.sp,
                    modifier = Modifier.weight(1f)
                )
                if (comment.userId == me?.id || moment.authorId == me?.id || me?.role == "admin") {
                    Text(
                        "删除",
                        fontSize = 9.sp,
                        color = Danger,
                        modifier = Modifier.clickable { onDeleteComment(comment) }
                            .padding(start = 8.dp, top = 2.dp, bottom = 2.dp)
                    )
                }
            }
        }
    }
    Hairline(Line)
}

package org.wepo2021.office.navigation

import android.graphics.Bitmap
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.wepo2021.office.core.AppContainer
import org.wepo2021.office.core.model.WeBootstrap
import org.wepo2021.office.core.model.WeConversation
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.share.ShareInbox
import org.wepo2021.office.core.share.ShareItem
import org.wepo2021.office.core.share.SharePayload
import org.wepo2021.office.core.ui.ProgressHub
import org.wepo2021.office.core.ui.WeToast
import org.wepo2021.office.core.util.WeVideoThumbs
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeSegmented
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.theme.WeTheme
import java.io.File

private const val SHARE_MAX_BYTES = 24L * 1024 * 1024

private data class ShareTargetOption(
    val key: String,
    val conversationId: String?,
    val userId: String?,
    val name: String,
    val avatarUrl: String?,
    val isGroup: Boolean,
    val subtitle: String,
    val online: Boolean = false,
)

/**
 * 系统分享接收页：预览分享进来的文件/图片/视频/文字，搜索并多选会话、好友或群聊，
 * 一键发送到维科办公（单聊/群聊走与聊天页相同的上传与消息通道，带进度条与结果提示）。
 */
@Composable
fun ShareTargetScreen(
    container: AppContainer,
    bootstrap: WeBootstrap,
    meId: String,
    onClose: () -> Unit,
    onSent: (String) -> Unit,
) {
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val payload by ShareInbox.pending.collectAsStateWithLifecycle()

    BackHandler {
        ShareInbox.consume()
        onClose()
    }

    val current = payload
    if (current == null) {
        Box(Modifier.fillMaxSize().background(colors.canvas))
        return
    }

    var query by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(0) }
    var selectedKeys by remember(current.id) { mutableStateOf<Set<String>>(emptySet()) }
    var sending by remember { mutableStateOf(false) }

    val usersById = remember(bootstrap.users) { bootstrap.users.associateBy { it.id } }
    val directByUserId = remember(bootstrap.conversations) {
        bootstrap.conversations.filter { !it.isGroup && !it.peerId.isNullOrBlank() }
            .associateBy { it.peerId!! }
    }
    val allTargets = remember(bootstrap.conversations, bootstrap.friends, bootstrap.users) {
        val recent = bootstrap.conversations
            .filterNot { it.isSystem }
            .sortedWith(compareByDescending<WeConversation> { it.pinned }.thenByDescending { it.lastMessageAt })
            .map { conv ->
                ShareTargetOption(
                    key = "c:${conv.id}",
                    conversationId = conv.id,
                    userId = conv.peerId,
                    name = conv.name,
                    avatarUrl = conv.avatarUrl,
                    isGroup = conv.isGroup,
                    subtitle = if (conv.isGroup) {
                        (if (zh) "群聊" else "Group") + " · " + conv.memberCount + (if (zh) " 人" else " members")
                    } else {
                        conv.lastMessagePreview.takeIf { it.isNotBlank() } ?: (if (zh) "好友" else "Friend")
                    },
                    online = if (conv.isGroup) false else usersById[conv.peerId]?.online == true,
                )
            }
        val friends = bootstrap.friends
            .filterNot { it.id == meId || it.role == "bot" }
            .map { user: WeUser ->
                val conv = directByUserId[user.id]
                ShareTargetOption(
                    key = if (conv != null) "c:${conv.id}" else "u:${user.id}",
                    conversationId = conv?.id,
                    userId = user.id,
                    name = user.name,
                    avatarUrl = user.avatarUrl,
                    isGroup = false,
                    subtitle = listOfNotNull(user.title, user.deptName).filter { it.isNotBlank() }
                        .joinToString(" · ").ifBlank { if (zh) "好友" else "Friend" },
                    online = user.online,
                )
            }
        val groups = bootstrap.conversations
            .filter { it.isGroup && !it.isSystem }
            .sortedWith(compareByDescending<WeConversation> { it.pinned }.thenByDescending { it.lastMessageAt })
            .map { conv ->
                ShareTargetOption(
                    key = "c:${conv.id}",
                    conversationId = conv.id,
                    userId = null,
                    name = conv.name,
                    avatarUrl = conv.avatarUrl,
                    isGroup = true,
                    subtitle = (if (zh) "群聊" else "Group") + " · " + conv.memberCount + (if (zh) " 人" else " members"),
                )
            }
        // 合并去重：同一会话（最近/好友/群聊）只保留一个选项，选中状态跨标签一致
        (recent + friends + groups).distinctBy { it.key }
    }
    val tabTargets = remember(allTargets, tab) {
        val base = when (tab) {
            0 -> allTargets.filter { it.conversationId in bootstrap.conversations.map { c -> c.id }.toSet() }
            1 -> allTargets.filter { it.userId != null && !it.isGroup }
            else -> allTargets.filter { it.isGroup }
        }
        if (tab == 1) base.sortedBy { it.name } else base
    }
    val visibleTargets = remember(tabTargets, query) {
        val q = query.trim().lowercase()
        if (q.isBlank()) tabTargets else tabTargets.filter {
            it.name.lowercase().contains(q) || it.subtitle.lowercase().contains(q)
        }
    }
    val selectedTargets = remember(selectedKeys, allTargets) {
        allTargets.filter { it.key in selectedKeys }
    }

    fun sendNow() {
        if (sending || current.loading) return
        val chosen = selectedTargets
        if (chosen.isEmpty()) {
            WeToast.error(if (zh) "请先选择要分享到的会话、好友或群聊" else "Pick a chat first")
            return
        }
        if (current.items.isEmpty() && current.text.isNullOrBlank()) {
            WeToast.error(if (zh) "没有可分享的内容" else "Nothing to share")
            return
        }
        sending = true
        scope.launch {
            val totalOps = chosen.size * (current.items.size + if (!current.text.isNullOrBlank()) 1 else 0)
                .coerceAtLeast(1)
            val progress = ProgressHub.start(
                title = if (zh) "正在分享到维科办公" else "Sharing to WEPO",
                detail = if (zh) "准备发送…" else "Preparing…",
                fraction = 0f,
            )
            var okTargets = 0
            var failed = 0
            var lastError: String? = null
            var firstConversationId: String? = null
            var completedOps = 0f
            try {
                for ((targetIndex, target) in chosen.withIndex()) {
                    progress.update(
                        (completedOps / totalOps).coerceIn(0f, 1f),
                        (if (zh) "正在发送到「${target.name}」" else "Sending to ${target.name}"),
                        "${targetIndex + 1}/${chosen.size}",
                    )
                    var convId = target.conversationId
                    if (convId == null && target.userId != null) {
                        when (val r = container.workspace.startDirectConversation(target.userId)) {
                            is ApiResult.Ok -> convId = r.value.id
                            is ApiResult.Err -> {
                                failed += 1
                                lastError = r.error.serverMessage.orEmpty().ifBlank { null }
                            }
                        }
                    }
                    if (convId == null) continue
                    if (firstConversationId == null) firstConversationId = convId
                    var targetOk = true
                    for (item in current.items) {
                        val path = item.filePath
                        if (path == null) {
                            targetOk = false
                            lastError = if (zh) "「${item.name}」读取失败" else "Failed to read ${item.name}"
                            completedOps += 1f
                            continue
                        }
                        val file = File(path)
                        if (file.length() > SHARE_MAX_BYTES) {
                            targetOk = false
                            lastError = if (zh) "「${item.name}」超过 24MB，暂不支持发送" else "${item.name} is over 24MB"
                            completedOps += 1f
                            continue
                        }
                        val mime = item.mime.ifBlank { "application/octet-stream" }
                        val name = item.name
                        progress.update(
                            (completedOps / totalOps).coerceIn(0f, 1f),
                            (if (zh) "正在上传「$name」到「${target.name}」" else "Uploading $name to ${target.name}"),
                            "${targetIndex + 1}/${chosen.size}",
                        )
                        val prepared = withContext(Dispatchers.IO) {
                            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@withContext null
                            val dataUrl = "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                            val thumb = if (mime.startsWith("video/")) WeVideoThumbs.dataUrlFromFile(file) else null
                            Triple(dataUrl, bytes.size.toLong(), thumb)
                        }
                        if (prepared == null) {
                            targetOk = false
                            lastError = if (zh) "读取「$name」失败" else "Failed to read $name"
                            completedOps += 1f
                            continue
                        }
                        val result = container.workspace.sendAttachment(
                            conversationId = convId,
                            name = name,
                            mime = mime,
                            dataUrl = prepared.first,
                            isImage = mime.startsWith("image/"),
                            size = prepared.second,
                            onProgress = { p ->
                                if (p >= 0f) {
                                    progress.update(
                                        ((completedOps + p) / totalOps).coerceIn(0f, 1f),
                                        null,
                                        "${targetIndex + 1}/${chosen.size}",
                                    )
                                }
                            },
                            thumbDataUrl = prepared.third,
                        )
                        completedOps += 1f
                        if (result is ApiResult.Err) {
                            targetOk = false
                            lastError = result.error.serverMessage.orEmpty().ifBlank { null }
                        }
                    }
                    val caption = current.text?.trim().orEmpty()
                    if (caption.isNotEmpty()) {
                        progress.update(
                            (completedOps / totalOps).coerceIn(0f, 1f),
                            (if (zh) "正在发送文字到「${target.name}」" else "Sending text to ${target.name}"),
                            "${targetIndex + 1}/${chosen.size}",
                        )
                        when (val r = container.workspace.sendText(convId, caption)) {
                            is ApiResult.Ok -> Unit
                            is ApiResult.Err -> {
                                targetOk = false
                                lastError = r.error.serverMessage.orEmpty().ifBlank { null }
                            }
                        }
                        completedOps += 1f
                    }
                    if (targetOk) okTargets += 1 else failed += 1
                }
            } catch (e: Exception) {
                failed += 1
                lastError = e.message
            } finally {
                progress.dismiss()
                sending = false
            }
            if (okTargets > 0) {
                if (failed == 0) {
                    WeToast.success(
                        if (chosen.size > 1) {
                            if (zh) "已分享到 ${chosen.size} 个会话" else "Shared to ${chosen.size} chats"
                        } else {
                            if (zh) "已分享到「${chosen.first().name}」" else "Shared to ${chosen.first().name}"
                        },
                    )
                } else {
                    WeToast.error(
                        if (zh) "已分享到 $okTargets 个会话，$failed 个失败" + (lastError?.let { "：$it" } ?: "")
                        else "Shared to $okTargets, failed $failed",
                    )
                }
                ShareInbox.consume(current.id)
                val openId = firstConversationId
                if (openId != null) onSent(openId) else onClose()
            } else {
                WeToast.error(
                    if (zh) "分享失败" + (lastError?.let { "：$it" } ?: "，请检查网络后重试")
                    else "Share failed" + (lastError?.let { ": $it" } ?: ". Check the network."),
                )
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.page)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // 顶部墨绿品牌页头（与主应用页头一致），下方纸面区域承载会话列表，保证浅色/深色模式下文字都有足够对比度。
        Column(
            Modifier
                .fillMaxWidth()
                .background(colors.canvas)
                .statusBarsPadding(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .pressable(onClick = {
                            if (!sending) {
                                ShareInbox.consume()
                                onClose()
                            }
                        }),
                    contentAlignment = Alignment.Center,
                ) {
                    WeIcon(WeIcons.Close, contentDescription = if (zh) "关闭" else "Close", size = 20.dp, tint = colors.headerInk)
                }
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    WeText(
                        text = if (zh) "分享到维科办公" else "Share to WEPO",
                        style = WeTheme.type.title3,
                        color = colors.headerInk,
                    )
                    val fileCount = current.items.size
                    WeText(
                        text = when {
                            current.loading && fileCount == 0 -> if (zh) "正在读取分享内容…" else "Reading shared content…"
                            fileCount > 0 -> (if (zh) "共 $fileCount 个文件" else "$fileCount files") +
                                (current.text?.takeIf { it.isNotBlank() }?.let { if (zh) " · 附带文字" else " · with text" } ?: "")
                            else -> if (zh) "文字消息" else "Text"
                        },
                        style = WeTheme.type.caption1,
                        color = colors.headerInk.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 分享内容预览
        if (current.loading || current.items.isNotEmpty() || !current.text.isNullOrBlank()) {
            LazyRow(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (current.loading) {
                    item(key = "loading") {
                        Row(
                            Modifier
                                .height(78.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WeText(
                                text = if (zh) "正在读取分享的文件…" else "Reading shared files…",
                                style = WeTheme.type.caption1,
                                color = colors.ink2,
                            )
                        }
                    }
                }
                items(current.items, key = { it.id }) { item ->
                    ShareItemPreview(item)
                }
                val caption = current.text?.trim().orEmpty()
                if (caption.isNotEmpty()) {
                    item(key = "text") {
                        Column(
                            Modifier
                                .widthIn(max = 220.dp)
                                .height(78.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            WeText(
                                text = if (zh) "文字" else "Text",
                                style = WeTheme.type.caption2,
                                color = colors.accent,
                            )
                            Spacer(Modifier.height(4.dp))
                            WeText(
                                text = caption,
                                style = WeTheme.type.caption1,
                                color = colors.ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // 搜索框
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WeIcon(WeIcons.Search, contentDescription = null, size = 16.dp, tint = colors.ink3)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    WeText(
                        text = if (zh) "搜索会话、好友或群聊" else "Search chats, friends or groups",
                        style = WeTheme.type.subhead,
                        color = colors.ink3,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = WeTheme.type.subhead.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.ink),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                WeIcon(
                    WeIcons.Close,
                    contentDescription = null,
                    size = 14.dp,
                    tint = colors.ink3,
                    modifier = Modifier
                        .clip(CircleShape)
                        .pressable(onClick = { query = "" })
                        .padding(4.dp),
                )
            }
        }

        // 分类标签（iOS 风格分段滑块）
        val tabs = listOf(
            if (zh) "最近会话" else "Recent",
            if (zh) "好友" else "Friends",
            if (zh) "群聊" else "Groups",
        )
        WeSegmented(
            options = tabs,
            selectedIndex = tab.coerceIn(0, tabs.lastIndex),
            onSelect = { tab = it },
            fillWidth = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )

        // 目标列表
        if (visibleTargets.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    WeIcon(WeIcons.Chat, contentDescription = null, size = 30.dp, tint = colors.ink3)
                    Spacer(Modifier.height(10.dp))
                    WeText(
                        text = when {
                            query.isNotBlank() -> if (zh) "没有找到匹配的会话" else "No matching chats"
                            tab == 1 -> if (zh) "还没有好友，去通讯录添加吧" else "No friends yet"
                            tab == 2 -> if (zh) "还没有群聊" else "No groups yet"
                            else -> if (zh) "还没有会话" else "No chats yet"
                        },
                        style = WeTheme.type.subhead,
                        color = colors.ink2,
                    )
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(visibleTargets, key = { it.key }) { target ->
                    val checked = target.key in selectedKeys
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable(
                                enabled = !sending,
                                scaleDown = 0.985f,
                                onClick = {
                                    selectedKeys = if (checked) selectedKeys - target.key else selectedKeys + target.key
                                },
                            )
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeAvatar(
                            name = target.name,
                            size = 42.dp,
                            url = target.avatarUrl,
                            online = !target.isGroup && target.online,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (target.isGroup) {
                                    WeIcon(
                                        WeIcons.People,
                                        contentDescription = null,
                                        size = 13.dp,
                                        tint = colors.ink3,
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                WeText(
                                    text = target.name,
                                    style = WeTheme.type.callout,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            WeText(
                                text = target.subtitle,
                                style = WeTheme.type.caption2,
                                color = colors.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(if (checked) colors.accent else Color.Transparent)
                                .border(1.5.dp, if (checked) colors.accent else colors.line, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (checked) {
                                WeIcon(WeIcons.Check, contentDescription = null, size = 14.dp, tint = Color.White)
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }

        // 底部发送栏
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                WeText(
                    text = if (selectedTargets.isEmpty()) {
                        if (zh) "选择要分享到的会话" else "Choose a chat"
                    } else {
                        if (zh) "已选择 ${selectedTargets.size} 个" else "${selectedTargets.size} selected"
                    },
                    style = WeTheme.type.caption1,
                    color = colors.ink2,
                    maxLines = 1,
                )
                val names = selectedTargets.take(3).joinToString("、") { it.name }
                if (names.isNotBlank()) {
                    WeText(
                        text = names + if (selectedTargets.size > 3) "…" else "",
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            val enabled = selectedTargets.isNotEmpty() && !sending && !current.loading
            Box(
                Modifier
                    .height(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (enabled) {
                            Brush.horizontalGradient(listOf(colors.header, colors.header.copy(alpha = 0.86f)))
                        } else {
                            Brush.horizontalGradient(listOf(colors.surfaceSunken, colors.surfaceSunken))
                        },
                    )
                    .pressable(enabled = enabled, scaleDown = 0.96f, onClick = { sendNow() })
                    .padding(horizontal = 22.dp),
                contentAlignment = Alignment.Center,
            ) {
                WeText(
                    text = when {
                        sending -> if (zh) "发送中…" else "Sending…"
                        selectedTargets.isNotEmpty() -> (if (zh) "发送" else "Send") + " (${selectedTargets.size})"
                        else -> if (zh) "发送" else "Send"
                    },
                    style = WeTheme.type.callout,
                    color = if (enabled) colors.headerInk else colors.ink3,
                )
            }
        }
    }
}

@Composable
private fun ShareItemPreview(item: ShareItem) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    when (item.kind) {
        "image", "video" -> {
            val thumb by produceState<Pair<ImageBitmap?, Int?>>(null to null, item.filePath, item.kind) {
                value = withContext(Dispatchers.IO) {
                    val path = item.filePath
                    if (path == null) {
                        null to null
                    } else {
                        val file = File(path)
                        if (item.kind == "image") {
                            WeVideoThumbs.decodeFile(file, 480)?.asImageBitmap() to null
                        } else {
                            WeVideoThumbs.frameFromFile(file, 480)?.asImageBitmap() to WeVideoThumbs.durationSecondsFromFile(file)
                        }
                    }
                }
            }
            Box(
                Modifier
                    .size(78.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceSunken)
                    .border(1.dp, colors.line, RoundedCornerShape(14.dp)),
            ) {
                thumb.first?.let { bitmap ->
                    Image(
                        bitmap = bitmap,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (item.kind == "video") {
                    Box(
                        Modifier
                            .align(Alignment.Center)
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(WeIcons.Video, contentDescription = null, size = 15.dp, tint = Color.White)
                    }
                    thumb.second?.let { seconds ->
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(5.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            WeText(
                                text = formatShareDuration(seconds),
                                style = WeTheme.type.caption2,
                                color = Color.White,
                            )
                        }
                    }
                }
                if (item.filePath == null) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(WeIcons.Close, contentDescription = null, size = 20.dp, tint = Color(0xFFFF6B6B))
                    }
                }
            }
        }
        else -> {
            Column(
                Modifier
                    .widthIn(min = 132.dp, max = 176.dp)
                    .height(78.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 11.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.accentSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(WeIcons.File, contentDescription = null, size = 15.dp, tint = colors.accent)
                    }
                    Spacer(Modifier.width(8.dp))
                    WeText(
                        text = item.name,
                        style = WeTheme.type.caption1,
                        color = colors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                WeText(
                    text = when {
                        item.filePath == null -> if (zh) "读取失败" else "Read failed"
                        item.size > 0 -> formatShareSize(item.size)
                        else -> item.name.substringAfterLast('.', "").uppercase()
                    },
                    style = WeTheme.type.caption2,
                    color = if (item.filePath == null) colors.danger else colors.ink3,
                )
            }
        }
    }
}

private fun formatShareDuration(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return "%d:%02d".format(m, s)
}

private fun formatShareSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

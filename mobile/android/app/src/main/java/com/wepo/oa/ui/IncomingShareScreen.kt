package com.wepo.oa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wepo.oa.data.AppState
import com.wepo.oa.data.Conversation
import com.wepo.oa.data.DriveItem
import com.wepo.oa.data.SharedFile
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.OnAccent
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.util.fileNameOf
import com.wepo.oa.util.mimeOf
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Composable
fun IncomingShareScreen(state: AppState) {
    val files = state.incomingShare
    if (files.isEmpty()) return
    val scope = rememberCoroutineScope()
    val me = state.me
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var sending by remember { mutableStateOf(false) }
    var completed by remember { mutableIntStateOf(0) }
    var failed by remember { mutableIntStateOf(0) }
    var currentName by remember { mutableStateOf("") }
    val conversations = remember(state.boot?.conversations, query) {
        state.boot?.conversations.orEmpty()
            .filter { it.type != "system" }
            .filter { query.isBlank() || state.conversationName(it).contains(query, true) }
            .sortedByDescending { it.pinned.contains(me?.id) }
    }

    fun cancel() {
        if (!sending) state.clearIncomingShare()
    }
    BackHandler(enabled = true) { cancel() }

    suspend fun sendOne(conversationId: String, file: SharedFile, index: Int): Boolean {
        return kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            var resumed = false
            fun finish(result: Boolean) {
                if (resumed) return
                resumed = true
                if (continuation.isActive) continuation.resumeWith(Result.success(result))
            }
            runCatching {
                val context = state.appContext
                val uri = android.net.Uri.parse(file.uri)
                val name = file.name.ifBlank { fileNameOf(context, uri) }
                val mime = file.mimeType.takeIf { it.isNotBlank() && it != "*/*" }
                    ?: mimeOf(context, uri)
                state.transfers.uploadUri(
                    uri = uri,
                    source = "message",
                    preferredName = name,
                    mimeType = mime,
                    onError = { error ->
                        state.error("文件读取或上传失败：$error")
                        finish(false)
                    },
                    onSuccess = { uploaded ->
                        scope.launch {
                            val result = sendUploadedFile(state, conversationId, uploaded, name)
                            finish(result)
                        }
                    }
                )
            }.onFailure { finish(false) }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "分享到 WEPO",
            subtitle = "${files.size} 个文件 · 原类型发送，不限制扩展名",
            onBack = { cancel() },
            actions = { SmallAction("取消") { cancel() } }
        )
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
            files.take(3).forEach { file ->
                val actualName = remember(file.uri) {
                    file.name.ifBlank { runCatching { fileNameOf(state.appContext, android.net.Uri.parse(file.uri)) }.getOrDefault("未命名文件") }
                }
                Text(
                    "· $actualName",
                    fontSize = 11.sp,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (files.size > 3) Text("…另有 ${files.size - 3} 个文件", fontSize = 10.sp, color = Faint)
        }
        WField("搜索会话", query, { query = it }, "搜索单聊或群聊")
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("选择一个或多个会话", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.weight(1f))
            if (selected.isNotEmpty()) Text("已选 ${selected.size} 个", fontSize = 11.sp, color = Muted)
        }
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(conversations, key = { it.id }) { conv ->
                ShareConversationRow(
                    state = state,
                    conv = conv,
                    selected = selected.contains(conv.id),
                    enabled = !sending
                ) {
                    selected = if (selected.contains(conv.id)) selected - conv.id else selected + conv.id
                }
            }
            if (conversations.isEmpty()) item { EmptyState("没有匹配的会话", "可先在消息页创建单聊或群聊") }
        }
        if (sending) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Paper2).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(
                    "正在发送 ${completed + failed + 1}/${files.size * selected.size}：$currentName",
                    fontSize = 11.sp,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 10.dp).weight(1f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PrimaryButton(
                text = if (sending) "发送中…" else "发送到所选会话",
                enabled = !sending && selected.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (sending || selected.isEmpty()) return@PrimaryButton
                    sending = true
                    completed = 0
                    failed = 0
                    val targets = selected.toList()
                    scope.launch {
                        for (conversationId in targets) {
                            for ((index, file) in files.withIndex()) {
                                currentName = file.name
                                val ok = sendOne(conversationId, file, index)
                                if (ok) completed += 1 else failed += 1
                            }
                        }
                        sending = false
                        if (failed == 0) {
                            state.success("已发送 $completed 个文件到 ${targets.size} 个会话")
                            state.clearIncomingShare()
                            state.push("chat", targets.first())
                        } else {
                            state.error("完成 $completed 个，失败 $failed 个；请在传输任务中重试")
                        }
                    }
                }
            )
        }
    }
}

private suspend fun sendUploadedFile(
    state: AppState,
    conversationId: String,
    uploaded: DriveItem,
    fallbackName: String
): Boolean {
    val name = uploaded.name.ifBlank { fallbackName }
    return state.sendMessage(
        conversationId,
        if (uploaded.mime?.startsWith("image/") == true) "image" else "file",
        "",
        buildJsonObject {
            put("url", "/api/files/${uploaded.id}")
            put("fileId", uploaded.id)
            put("name", name)
            put("size", uploaded.size)
            put("mime", uploaded.mime ?: "*/*")
            put("ext", name.substringAfterLast('.', ""))
        }
    ).isSuccess
}

@Composable
private fun ShareConversationRow(
    state: AppState,
    conv: Conversation,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val me = state.me
    val peer = if (conv.type == "direct") {
        state.userById(conv.memberIds.firstOrNull { it != me?.id })
    } else null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) Paper2 else Paper)
            .pressClickableNoRipple(pressScale = 0.99f) { if (enabled) onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .background(if (selected) Acid else Paper2)
                .padding(4.dp),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Text("✓", color = OnAccent, fontSize = 12.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.size(10.dp))
        Avatar(
            name = state.conversationName(conv),
            user = peer,
            size = 40.dp,
            state = state,
            showOnline = true,
            imageUrl = if (conv.type == "group" && conv.avatarVersion > 0) {
                "/api/conversations/${conv.id}/avatar?v=${conv.avatarVersion}"
            } else null
        )
        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
            Text(
                state.conversationName(conv),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (conv.type == "direct") "单聊" else "${conv.memberCount} 位成员",
                fontSize = 10.sp,
                color = Muted
            )
        }
    }
    Hairline(Line)
}

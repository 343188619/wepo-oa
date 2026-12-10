package com.wepo.oa.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.wepo.oa.data.AppState
import com.wepo.oa.data.Message
import com.wepo.oa.data.MessageMeta
import com.wepo.oa.data.User
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.OnAccent
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.util.VoiceRecorder
import com.wepo.oa.util.compressImage
import com.wepo.oa.util.fileNameOf
import com.wepo.oa.util.fileSize
import com.wepo.oa.util.formatDateTime
import com.wepo.oa.util.openLocalFile
import com.wepo.oa.util.parseIso
import com.wepo.oa.util.readBytes
import com.wepo.oa.util.relativeTime
import com.wepo.oa.util.saveImageToGallery
import com.wepo.oa.util.saveVideoToGallery
import com.wepo.oa.util.videoDurationSeconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(state: AppState, conversationId: String, embedded: Boolean = false) {
    val conv = state.conversationById(conversationId)
    if (conv == null) {
        Column(modifier = Modifier.fillMaxSize().background(Paper)) {
            AppHeader(title = "会话", onBack = { state.pop() })
            EmptyState("会话不存在或无权访问")
        }
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val listState = rememberPersistentLazyListState("chat:$conversationId")
    var messages by remember { mutableStateOf(state.messagesFor(conversationId)) }
    var hasMoreHistory by remember(conversationId) { mutableStateOf(false) }
    var loadingEarlier by remember(conversationId) { mutableStateOf(false) }
    var initialScrollDone by remember(conversationId) { mutableStateOf(false) }
    val shouldLoadEarlier by remember(conversationId) {
        derivedStateOf {
            hasMoreHistory && !loadingEarlier &&
                (listState.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: 99) <= 2
        }
    }

    suspend fun loadEarlierMessages() {
        val oldest = messages.firstOrNull() ?: return
        if (loadingEarlier || !hasMoreHistory) return
        loadingEarlier = true
        runCatching {
            val response = state.api.conversationMessages(
                conversationId,
                limit = 60,
                before = oldest.createdAt,
                beforeId = oldest.id
            )
            val older = response.messages.filter { existing -> messages.none { it.id == existing.id } }
            messages = older + messages
            hasMoreHistory = response.hasMore
            // 保持用户当前阅读位置：在列表头部插入后补偿条目高度。
            val firstVisible = listState.firstVisibleItemIndex
            val firstOffset = listState.firstVisibleItemScrollOffset
            listState.scrollToItem(firstVisible + older.size, firstOffset)
        }.onFailure { state.error(it.message ?: "加载更早消息失败") }
        loadingEarlier = false
    }
    var text by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<Message?>(null) }
    var showMore by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    var showGroupManage by remember { mutableStateOf(false) }
    var showInvite by remember { mutableStateOf(false) }
    var showDing by remember { mutableStateOf(false) }
    var menuMessage by remember { mutableStateOf<Message?>(null) }
    var recallTarget by remember { mutableStateOf<Message?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    var dangerBusy by remember { mutableStateOf(false) }
    var favoriteUndo by remember { mutableStateOf<Message?>(null) }
    var mediaView by remember { mutableStateOf<MediaView?>(null) }
    var showCallSheet by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var showAttach by remember { mutableStateOf(false) }
    var playingId by remember { mutableStateOf<String?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var recording by remember { mutableStateOf(false) }
    var recordMs by remember { mutableStateOf(0L) }
    var recordCancelled by remember { mutableStateOf(false) }
    var voiceMode by remember { mutableStateOf(false) }
    var showEmoji by remember { mutableStateOf(false) }
    var showMentions by remember { mutableStateOf(false) }
    var mentionIds by remember { mutableStateOf(setOf<String>()) }
    var showFullscreenEditor by remember { mutableStateOf(false) }
    var inputSelection by remember { mutableStateOf(androidx.compose.ui.text.TextRange(0)) }
    var friendRequiredFor by remember { mutableStateOf<String?>(null) }
    val recorder = remember {
        VoiceRecorder(context) {
            recording = false
            recordCancelled = true
            recordMs = 0L
            state.error("音频焦点已丢失，录音已取消")
        }
    }
    val me = state.me
    // 读取 onlineVersion 触发 typing/presence 局部重组，避免为每个事件刷新整个 boot。
    val onlineTick = state.onlineVersion
    val typingUsers = remember(conversationId, onlineTick) { state.typingUserIds(conversationId) }
    val peer = if (conv.type == "direct") {
        state.userById(conv.memberIds.firstOrNull { it != me?.id })
    } else null
    val onlineMembers = remember(conv, onlineTick) {
        conv.memberIds.count { id -> id != me?.id && state.userById(id)?.online == true }
    }
    val typingText = when {
        typingUsers.isEmpty() -> null
        conv.type == "direct" -> "对方正在输入…"
        typingUsers.size == 1 -> "${state.userById(typingUsers.first())?.name ?: "成员"}正在输入…"
        typingUsers.size == 2 -> typingUsers.joinToString("、") { state.userById(it)?.name ?: "成员" } + "正在输入…"
        else -> "${typingUsers.take(2).joinToString("、") { state.userById(it)?.name ?: "成员" }} 等 ${typingUsers.size} 人正在输入"
    }

    DisposableEffect(conversationId) {
        onDispose { state.sendTyping(conversationId, active = false); state.clearTyping(conversationId) }
    }

    val audioPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) state.toast("需要麦克风权限才能发送语音")
    }
    var pendingCallMode by remember { mutableStateOf<String?>(null) }
    val scopeForCall = rememberCoroutineScope()
    val callPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val mode = pendingCallMode
        pendingCallMode = null
        val micOk = result[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val cameraOk = result[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val peer = conv.memberIds.firstOrNull { it != me?.id }
        if (mode != null && micOk && (mode == "audio" || cameraOk) && peer != null) {
            scopeForCall.launch {
                try {
                    val response = state.api.createCall(peer, mode)
                    state.refresh()
                    state.push("rtc", response.meeting.id)
                } catch (e: Exception) {
                    state.toast(e.message ?: "发起通话失败")
                }
            }
        } else {
            state.toast("需要摄像头和麦克风权限才能通话")
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNullOrEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            state.info("正在处理 ${uris.size} 张图片…")
            uris.forEachIndexed { index, uri ->
                try {
                    val bytes = compressImage(context, uri) ?: throw Exception("图片读取失败")
                    val name = "IMG_${System.currentTimeMillis()}_${index + 1}.jpg"
                    val uploaded = state.api.upload(name, bytes, "image/jpeg", null, source = "message")
                    state.sendMessage(
                        conversationId, "image", "",
                        buildJsonObject {
                            put("url", "/api/files/${uploaded.item.id}")
                            put("fileId", uploaded.item.id)
                            put("name", name)
                            put("size", bytes.size)
                        }
                    ).onFailure { state.error("第 ${index + 1} 张图片：${it.message}") }
                } catch (e: Exception) {
                    state.error("第 ${index + 1} 张图片：${e.message}")
                }
            }
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNullOrEmpty()) return@rememberLauncherForActivityResult
        uris.forEachIndexed { index, uri ->
            val rawName = fileNameOf(context, uri)
            val name = if (rawName.contains('.')) rawName
                else "VIDEO_${System.currentTimeMillis()}_${index + 1}.mp4"
            val duration = videoDurationSeconds(context, uri)
            state.transfers.uploadUri(uri, source = "message", preferredName = name) { uploaded ->
                scope.launch {
                    state.sendMessage(
                        conversationId, "video", "",
                        buildJsonObject {
                            put("url", "/api/files/${uploaded.id}")
                            put("fileId", uploaded.id)
                            put("name", name)
                            put("size", uploaded.size)
                            if (duration != null) put("duration", duration)
                            put("ext", name.substringAfterLast('.', "mp4"))
                        }
                    ).onSuccess { if (uris.size == 1) state.success("视频已发送") }
                        .onFailure { state.error("视频 ${index + 1}：${it.message}") }
                }
            }
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = fileNameOf(context, uri)
            state.transfers.uploadUri(uri, source = "message", preferredName = name) { uploaded ->
                scope.launch {
                    state.sendMessage(
                        conversationId, "file", "",
                        buildJsonObject {
                            put("url", "/api/files/${uploaded.id}")
                            put("fileId", uploaded.id)
                            put("name", name)
                            put("size", uploaded.size)
                            put("ext", name.substringAfterLast('.', ""))
                        }
                    ).onSuccess { state.success("文件已发送") }
                        .onFailure { state.error(it.message) }
                }
            }
        }
    }

    LaunchedEffect(conversationId) {
        messages = state.messagesFor(conversationId)
        if (state.isForeground) state.markRead(conversationId, embedded)
        runCatching {
            val response = state.api.conversationMessages(conversationId, 100)
            messages = response.messages
            hasMoreHistory = response.hasMore
            if (state.isForeground) state.markRead(conversationId, embedded)
        }
    }
    LaunchedEffect(conversationId) {
        state.messageFlow.collect { message ->
            if (message.conversationId == conversationId) {
                if (messages.none { it.id == message.id }) {
                    messages = messages + message
                }
                if (state.isForeground) state.markRead(conversationId, embedded)
            }
        }
    }
    LaunchedEffect(conversationId) {
        state.historyClearFlow.collect { clearedConversationId ->
            if (clearedConversationId == conversationId) {
                messages = emptyList()
                replyTo = null
                hasMoreHistory = false
            }
        }
    }
    LaunchedEffect(messages.lastOrNull()?.id) {
        if (messages.isEmpty()) return@LaunchedEffect
        if (!initialScrollDone) {
            initialScrollDone = true
            listState.scrollToItem(messages.lastIndex)
        } else {
            // 仅在用户接近底部时跟随新消息；向上翻阅历史时不被强制拉回。
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (lastVisible >= messages.lastIndex - 3) {
                listState.animateScrollToItem(messages.lastIndex)
            }
        }
    }
    LaunchedEffect(shouldLoadEarlier) {
        if (shouldLoadEarlier) loadEarlierMessages()
    }
    LaunchedEffect(messages.map { it.id to it.encrypted }) {
        messages.filter { it.encrypted }.forEach { state.ensureDecrypted(it) }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, conversationId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && state.isForeground) {
                state.scope.launch { state.markRead(conversationId, embedded) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            player?.release()
            recorder.cancel()
        }
    }

    fun insertMention(token: String, userId: String? = null) {
        val start = inputSelection.start.coerceIn(0, text.length)
        val end = inputSelection.end.coerceIn(start, text.length)
        var prefix = text.substring(0, start)
        val suffix = text.substring(end)
        // 如果用户已经手动输入了 @，避免选择成员后变成 @@姓名。
        if (prefix.endsWith("@")) prefix = prefix.dropLast(1)
        val needsSpace = prefix.isNotEmpty() && !prefix.last().isWhitespace()
        val insertion = buildString {
            if (needsSpace) append(' ')
            append(token)
            append(' ')
        }
        text = prefix + insertion + suffix
        val cursor = prefix.length + insertion.length
        inputSelection = androidx.compose.ui.text.TextRange(cursor)
        if (userId != null) mentionIds = mentionIds + userId
    }

    fun sendText() {
        val content = text.trim()
        if (content.isBlank() || sending) return
        state.sendTyping(conversationId, active = false)
        sending = true
        scope.launch {
            val result = state.sendText(conversationId, content, replyTo?.id, mentionIds.toList())
            result.onSuccess {
                text = ""
                inputSelection = androidx.compose.ui.text.TextRange(0)
                replyTo = null
                mentionIds = emptySet()
                showFullscreenEditor = false
            }.onFailure { error ->
                if (error is com.wepo.oa.data.ApiException && error.friendRequired && conv.type == "direct") {
                    friendRequiredFor = conv.memberIds.firstOrNull { it != me?.id }
                } else {
                    state.error(error.message)
                }
            }
            sending = false
        }
    }

    fun startRecord() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        recordMs = 0L
        recordCancelled = false
        recording = recorder.start()
        if (!recording) state.error("无法开始录音，请检查麦克风权限或音频占用")
    }

    fun stopRecord(send: Boolean = true) {
        if (!recording) return
        recording = false
        recordMs = recorder.elapsedMs
        if (!send || recordCancelled) {
            recorder.cancel()
            state.info("录音已取消")
            return
        }
        val result = recorder.stop()
        if (result == null) {
            state.toast("录音时间太短或无法保存")
            return
        }
        val (file, seconds) = result
        val name = "VOICE_${System.currentTimeMillis()}.m4a"
        state.transfers.uploadUri(
            uri = android.net.Uri.fromFile(file),
            source = "message",
            preferredName = name,
            mimeType = "audio/mp4"
        ) { uploaded ->
            scope.launch {
                state.sendMessage(
                    conversationId, "voice", "",
                    buildJsonObject {
                        put("url", "/api/files/${uploaded.id}")
                        put("fileId", uploaded.id)
                        put("name", name)
                        put("size", uploaded.size)
                        put("duration", seconds)
                        put("ext", "m4a")
                    }
                ).onFailure { state.error(it.message) }
                file.delete()
            }
        }
    }

    LaunchedEffect(recording) {
        if (recording) {
            while (recording) {
                recordMs = recorder.elapsedMs
                if (recordMs >= 60_000) {
                    stopRecord(send = true)
                    break
                }
                delay(100)
            }
        }
    }

    fun playVoice(message: Message) {
        if (playingId == message.id) {
            player?.release()
            player = null
            playingId = null
            return
        }
        player?.release()
        val url = state.api.fileUrl(message.meta.url) ?: return
        val instance = MediaPlayer()
        try {
            instance.setDataSource(url)
            instance.setOnCompletionListener {
                playingId = null
                it.release()
            }
            instance.prepareAsync()
            instance.setOnPreparedListener { it.start() }
            player = instance
            playingId = message.id
        } catch (e: Exception) {
            state.toast("无法播放语音")
        }
    }

    fun downloadAndOpen(meta: MessageMeta) {
        val fileId = meta.fileId ?: meta.url?.substringAfterLast('/')
        if (fileId.isNullOrBlank()) {
            state.error("文件地址无效")
            return
        }
        state.info("开始下载，可在顶部查看真实进度")
        state.transfers.downloadFile(
            com.wepo.oa.data.DriveItem(
                id = fileId,
                name = meta.name ?: "wepo_file",
                size = meta.size ?: 0,
                mime = meta.ext
            )
        ) { file -> openLocalFile(context, file, null) }
    }

    fun playVideo(message: Message) {
        val meta = message.meta
        val fileId = meta.fileId ?: meta.url?.substringAfterLast('/')
        if (fileId.isNullOrBlank()) {
            state.error("视频地址无效")
            return
        }
        state.info("开始加载视频，可在顶部查看进度")
        state.transfers.downloadFile(
            com.wepo.oa.data.DriveItem(
                id = fileId,
                name = meta.name ?: "WEPO_video.mp4",
                size = meta.size ?: 0
            )
        ) { file -> openLocalFile(context, file, "video/*") }
    }

    fun saveMedia(media: MediaView) {
        scope.launch {
            try {
                state.toast("正在保存…")
                val bytes = media.fileId?.let { state.api.downloadFile(it) }
                    ?: state.api.downloadRaw(media.url)
                val fallback = if (media.video) {
                    "WEPO_${System.currentTimeMillis()}.mp4"
                } else {
                    "WEPO_${System.currentTimeMillis()}.jpg"
                }
                val name = media.name?.takeIf { it.isNotBlank() } ?: fallback
                val ok = if (media.video) {
                    saveVideoToGallery(context, bytes, name)
                } else {
                    saveImageToGallery(context, bytes, name)
                }
                state.toast(if (ok) "已保存到相册" else "保存失败，请检查存储权限")
            } catch (e: Exception) {
                state.toast(e.message ?: "保存失败")
            }
        }
    }

    fun launchCall(mode: String) {
        val peer = conv.memberIds.firstOrNull { it != me?.id }
        if (peer == null) {
            state.toast("请先选择一位成员再发起通话")
            return
        }
        val peerName = state.userById(peer)?.name ?: state.conversationName(conv)
        state.startPrivateCall(peer, peerName, mode)
    }

    fun startCall(mode: String) {
        val peer = conv.memberIds.firstOrNull { it != me?.id }
        if (peer == null) {
            state.toast("请先选择一位成员再发起通话")
            return
        }
        if (mode == "video") {
            val cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            val micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (!cameraGranted || !micGranted) {
                pendingCallMode = mode
                callPermissionLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                return
            }
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingCallMode = mode
            callPermissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }
        launchCall(mode)
    }

    fun updateFavorites(messageId: String, favoritedBy: List<String>) {
        messages = messages.map { if (it.id == messageId) it.copy(favoritedBy = favoritedBy) else it }
        state.boot?.let { current ->
            state.boot = current.copy(
                messages = current.messages.map {
                    if (it.id == messageId) it.copy(favoritedBy = favoritedBy) else it
                }
            )
        }
    }

    fun changeFavorite(message: Message, favorite: Boolean, isUndo: Boolean = false) {
        scope.launch {
            try {
                val previousAt = state.me?.id?.let { message.favoriteAt[it] }
                val response = state.api.setMessageFavorite(
                    message.id,
                    favorite,
                    if (favorite) previousAt else null
                )
                updateFavorites(message.id, response.message.favoritedBy)
                if (!favorite) {
                    favoriteUndo = message
                } else {
                    favoriteUndo = null
                    state.toast(if (isUndo) "已恢复收藏" else "已收藏")
                }
            } catch (e: Exception) {
                state.toast(e.message ?: if (favorite) "收藏失败" else "取消收藏失败")
            }
        }
    }

    val e2ePeerId = if (conv.type == "direct") conv.memberIds.firstOrNull { it != me?.id } else null
    val e2eReady = when {
        conv.type == "direct" -> state.e2eEnabled && e2ePeerId != null &&
            state.boot?.publicKeys?.containsKey(e2ePeerId) == true
        else -> conv.e2e != null
    }
    val e2eText = when {
        !state.e2eEnabled -> "端到端加密未开启"
        conv.type == "direct" && e2ePeerId == null -> "本机会话"
        conv.type == "direct" && !e2eReady -> "端到端加密未就绪"
        conv.type == "direct" -> "端到端加密 · 仅收发双方可读"
        e2eReady -> "群密钥端到端加密"
        else -> "群密钥未就绪"
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper).imePadding()) {
        AppHeader(
            title = state.conversationName(conv),
            titleContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        state.conversationName(conv),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (conv.type == "direct") {
                        Spacer(Modifier.width(6.dp))
                        VerifiedBadge(state, peer?.id)
                    }
                }
            },
            subtitle = when {
                typingText != null -> typingText
                conv.type == "direct" -> peer?.let { "${it.title.ifBlank { "成员" }} · ${if (it.online) "在线" else "离线"}" }
                else -> "$onlineMembers 人在线 · ${conv.memberCount} 位成员${when {
                    conv.allHands == true -> " · 全员群"
                    conv.departmentId != null -> " · 部门群"
                    else -> ""
                }}"
            },
            onBack = if (embedded) null else ({ state.pop() }),
            actions = {
                if (conv.type == "direct") {
                    SmallAction("通话") { showCallSheet = true }
                }
                SmallAction("更多") { showMore = true }
            }
        )
        if (conv.type == "direct") {
            OnlineStatusBanner(online = peer?.online == true, typing = typingText != null)
        } else if (typingText != null) {
            TypingStatusBanner(typingText)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Paper2)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = if (state.e2eEnabled && (conv.type != "direct" || e2eReady)) Ink else Faint,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = e2eText,
                fontSize = 10.sp,
                color = if (state.e2eEnabled && (conv.type != "direct" || e2eReady)) Ink else Muted,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        if (!conv.announcement.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Paper2)
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("公告", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(
                    conv.announcement,
                    fontSize = 11.sp,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 10.dp)
        ) {
            itemsIndexed(messages, key = { _, item -> item.id }) { index, message ->
                val previous = messages.getOrNull(index - 1)
                val showTime = previous == null || timeGap(previous.createdAt, message.createdAt)
                val showName = conv.type != "direct" && message.senderId != me?.id &&
                    (previous == null || previous.senderId != message.senderId || showTime)
                Column(modifier = Modifier.animateItem()) {
                    if (showTime) {
                        Text(
                            text = formatDateTime(message.createdAt),
                            fontSize = 9.sp,
                            color = Faint,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                    MessageItem(
                        state = state,
                        message = message,
                        mine = message.senderId == me?.id,
                        showName = showName,
                        playing = playingId == message.id,
                        onLongPress = { menuMessage = message },
                        onAvatar = { state.push("profile", message.senderId) },
                        onImage = {
                            mediaView = MediaView(
                                url = message.meta.url.orEmpty(),
                                fileId = message.meta.fileId,
                                name = message.meta.name,
                                video = false
                            )
                        },
                        onVideo = { playVideo(message) },
                        onFile = { downloadAndOpen(message.meta) },
                        onVoice = { playVoice(message) }
                    )
                }
            }
            if (messages.isEmpty()) {
                item { EmptyState("开始你们的对话", "消息端到端实时同步") }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
        favoriteUndo?.let { message ->
            UndoSnackbar(
                visible = true,
                message = "已取消收藏",
                onUndo = { changeFavorite(message, favorite = true, isUndo = true) },
                onDismiss = { favoriteUndo = null }
            )
        }
        if (replyTo != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Paper2)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("回复 ${state.lastSenderName(replyTo)}：${state.previewText(replyTo)}", fontSize = 11.sp, color = Muted, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("×", fontSize = 18.sp, color = Ink, modifier = Modifier.padding(start = 10.dp).pointerInput(Unit) { detectTapGestures { replyTo = null } })
            }
        }
        if (showAttach) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Paper2).padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GhostButton("图片/多选") { showAttach = false; imagePicker.launch("image/*") }
                GhostButton("视频/多选") { showAttach = false; videoPicker.launch("video/*") }
                GhostButton("文件") { showAttach = false; filePicker.launch(arrayOf("*/*")) }
            }
        }
        if (showEmoji && !voiceMode) {
            EmojiPanel(onEmoji = { emoji ->
                val start = inputSelection.start.coerceIn(0, text.length)
                val end = inputSelection.end.coerceIn(start, text.length)
                text = text.substring(0, start) + emoji + text.substring(end)
                val cursor = start + emoji.length
                inputSelection = androidx.compose.ui.text.TextRange(cursor)
            }, onBackspace = {
                val start = inputSelection.start
                val end = inputSelection.end
                if (start != end) {
                    text = text.substring(0, start) + text.substring(end)
                    inputSelection = androidx.compose.ui.text.TextRange(start)
                } else if (start > 0) {
                    val before = text.substring(0, start)
                    val removeCount = if (before.length >= 2) {
                        val codePoint = before.codePointCount(0, before.length)
                        if (codePoint > 0) before.offsetByCodePoints(before.length, -1).let { before.length - it } else 1
                    } else 1
                    text = before.dropLast(removeCount) + text.substring(start)
                    inputSelection = androidx.compose.ui.text.TextRange(start - removeCount)
                }
            })
        }
        if (recording) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Ink).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(8.dp).background(Acid))
                val seconds = recordMs / 1000
                Text(
                    " 正在录音 %02d:%02d".format(seconds / 60, seconds % 60),
                    color = Paper,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                Text(
                    if (recordCancelled) "松开取消" else "上滑或点取消",
                    color = Paper.copy(alpha = 0.6f),
                    fontSize = 10.sp
                )
                Text(
                    "  取消",
                    color = if (recordCancelled) Danger else Paper,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickableNoRipple { recordCancelled = true; stopRecord(send = false) }
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Paper)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (voiceMode) "键盘" else "语音",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Ink,
                modifier = Modifier
                    .clickableNoRipple { voiceMode = !voiceMode }
                    .padding(horizontal = 4.dp, vertical = 8.dp)
            )
            if (voiceMode) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .background(if (recording) Ink else Panel)
                        .border(1.dp, Line)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                recordCancelled = false
                                startRecord()
                                var cancelled = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    // 上滑超过 72dp 标记取消；松手后只清理录音，不再上传。
                                    cancelled = cancelled || change.position.y < -72.dp.toPx()
                                    recordCancelled = cancelled
                                    if (!change.pressed) break
                                }
                                stopRecord(send = !cancelled && !recordCancelled)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (recording) "松开发送" else "按住 说话",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (recording) Paper else Ink
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(Panel)
                        .border(1.dp, Line)
                        .padding(horizontal = 12.dp, vertical = 11.dp)
                ) {
                    if (text.isEmpty()) {
                        Text("输入消息…", fontSize = 14.sp, color = Faint)
                    }
                    BasicTextField(
                        value = androidx.compose.ui.text.input.TextFieldValue(text, inputSelection),
                        onValueChange = {
                            text = it.text
                            inputSelection = it.selection
                            if (it.text.isNotBlank()) state.sendTyping(conversationId)
                            else state.sendTyping(conversationId, active = false)
                        },
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = Ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(Ink),
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (!voiceMode) {
                if (conv.type == "group") {
                    Text(
                        text = "@",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black,
                        color = if (mentionIds.isEmpty()) Muted else Ink,
                        modifier = Modifier
                            .clickableNoRipple { showMentions = true; showEmoji = false; showAttach = false }
                            .padding(horizontal = 6.dp)
                    )
                }
                Text(
                    text = "☺",
                    fontSize = 19.sp,
                    color = if (showEmoji) Ink else Muted,
                    modifier = Modifier
                        .clickableNoRipple { showEmoji = !showEmoji; showAttach = false }
                        .padding(horizontal = 6.dp)
                )
                if (text.length >= 120 || text.lineSequence().count() >= 2) {
                    Text(
                        text = "全屏",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                        modifier = Modifier
                            .clickableNoRipple { showFullscreenEditor = true }
                            .padding(horizontal = 5.dp, vertical = 8.dp)
                    )
                }
            }
            Text(
                text = "＋",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Ink,
                modifier = Modifier
                    .clickableNoRipple { showAttach = !showAttach }
                    .padding(horizontal = 10.dp)
            )
            Box(
                modifier = Modifier
                    .background(if (sending) Paper2 else Acid)
                    .clickableNoRipple {
                        if (voiceMode) state.info("按住录音按钮说话，松开后发送") else sendText()
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Text(if (sending) "发送中" else "发送", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (sending) Ink else OnAccent)
            }
        }
    }

    friendRequiredFor?.let { userId ->
        FriendRequiredDialog(state, userId) { friendRequiredFor = null }
    }

    if (showFullscreenEditor) {
        FullscreenMessageEditor(
            text = text,
            selection = inputSelection,
            sending = sending,
            onDismiss = { showFullscreenEditor = false },
            onValueChange = { value ->
                text = value.text
                inputSelection = value.selection
                if (value.text.isNotBlank()) state.sendTyping(conversationId)
                else state.sendTyping(conversationId, active = false)
            },
            onSend = { sendText() }
        )
    }

    if (showMore) {
        ModalBottomSheet(onDismissRequest = { showMore = false }, containerColor = Panel) {
            Column(modifier = Modifier.padding(bottom = 26.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(
                        name = state.conversationName(conv),
                        size = 46.dp,
                        state = state,
                        imageUrl = if (conv.type == "group" && conv.avatarVersion > 0) {
                            "/api/conversations/${conv.id}/avatar?v=${conv.avatarVersion}"
                        } else null
                    )
                    Column(modifier = Modifier.padding(start = 12.dp)) {
                        Text(state.conversationName(conv), fontSize = 16.sp, fontWeight = FontWeight.Black, color = Ink)
                        Text(
                            text = if (conv.type == "direct") "单聊会话" else "${conv.memberCount} 位成员 · 群主 ${state.userById(conv.ownerId)?.name ?: "-"}",
                            fontSize = 11.sp,
                            color = Muted
                        )
                    }
                }
                Hairline()
                SheetAction(if (conv.pinned.contains(me?.id)) "取消置顶" else "置顶会话") {
                    scope.launch {
                        runCatching { state.api.pinConversation(conv.id) }
                        state.refresh()
                        showMore = false
                    }
                }
                SheetAction(if (conv.muted.contains(me?.id)) "取消免打扰" else "消息免打扰") {
                    scope.launch {
                        runCatching { state.api.muteConversation(conv.id) }
                        state.refresh()
                        showMore = false
                    }
                }
                if (conv.allHands != true && conv.departmentId == null ||
                    me?.role == "admin" || me?.role == "exec" || conv.ownerId == me?.id
                ) {
                    SheetAction("DING 提醒成员") { showMore = false; showDing = true }
                }
                SheetAction("查看群成员") { showMore = false; showMembers = true }
                SheetAction("删除我的聊天记录", danger = true) {
                    showMore = false
                    confirmClearHistory = true
                }
                if (isGroupManager(conv, state)) {
                    SheetAction("邀请新成员") { showMore = false; showInvite = true }
                    SheetAction("群管理") { showMore = false; showGroupManage = true }
                }
                if (conv.type == "group" && conv.allHands != true && conv.departmentId == null) {
                    SheetAction("退出群聊", danger = true) {
                        showMore = false
                        confirmLeave = true
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showDing) {
        var dingText by remember { mutableStateOf("请尽快查看会话") }
        Dialog(onDismissRequest = { showDing = false }) {
            Column(modifier = Modifier.background(Panel).padding(20.dp)) {
                Text("DING 提醒", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(10.dp))
                WField("提醒内容", dingText, { dingText = it }, "请尽快查看会话")
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { showDing = false }
                    PrimaryButton("发送 DING", modifier = Modifier.weight(1f)) {
                        scope.launch {
                            try {
                                state.api.dingConversation(conv.id, dingText)
                                state.toast("DING 已发送")
                                showDing = false
                            } catch (e: Exception) {
                                state.toast(e.message ?: "DING 发送失败")
                            }
                        }
                    }
                }
            }
        }
    }

    val menu = menuMessage
    if (menu != null) {
        ModalBottomSheet(onDismissRequest = { menuMessage = null }, containerColor = Panel) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = state.previewText(menu),
                    fontSize = 12.sp,
                    color = Muted,
                    maxLines = 2,
                    localize = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
                Hairline()
                if (menu.type == "voice") {
                    SheetAction(if (playingId == menu.id) "停止播放" else "播放语音") {
                        playVoice(menu)
                        menuMessage = null
                    }
                }
                if (menu.type == "video") {
                    SheetAction("播放视频") {
                        playVideo(menu)
                        menuMessage = null
                    }
                }
                if (menu.type == "image" || menu.type == "video") {
                    SheetAction(if (menu.type == "video") "保存视频" else "保存图片") {
                        saveMedia(
                            MediaView(
                                url = menu.meta.url.orEmpty(),
                                fileId = menu.meta.fileId,
                                name = menu.meta.name,
                                video = menu.type == "video"
                            )
                        )
                        menuMessage = null
                    }
                }
                val attachmentFileId = menu.meta.fileId
                if (!attachmentFileId.isNullOrBlank() && menu.type in setOf("file", "image", "video")) {
                    SheetAction("系统分享") {
                        val shareMessage = menu
                        menuMessage = null
                        scope.launch {
                            state.info("正在准备分享文件…")
                            runCatching {
                                com.wepo.oa.data.OutgoingShare(context, state.api).shareRemoteFile(
                                    "/api/drive/$attachmentFileId/download",
                                    shareMessage.meta.name ?: "WEPO_${shareMessage.id}",
                                    shareMessage.meta.ext
                                )
                            }.onFailure { state.error("分享准备失败：${it.message}") }
                        }
                    }
                }
                if (!attachmentFileId.isNullOrBlank()) {
                    SheetAction("保存到云盘") {
                        menuMessage = null
                        scope.launch {
                            runCatching { state.api.saveDriveToCloud(attachmentFileId) }
                                .onSuccess {
                                    state.refresh()
                                    state.success("已保存到云盘")
                                }
                                .onFailure { state.error(it.message ?: "保存到云盘失败") }
                        }
                    }
                }
                if (!menu.recalled && menu.type == "text") {
                    val translatableText = state.decryptedMessages[menu.id] ?: menu.content
                    if (translatableText.isNotBlank()) {
                        SheetAction(
                            if (state.translatedMessages.containsKey(menu.id)) "重新翻译" else "翻译消息"
                        ) {
                            val target = menu
                            menuMessage = null
                            scope.launch { state.translateMessage(target) }
                        }
                        if (state.translatedMessages.containsKey(menu.id)) {
                            SheetAction("收起译文") {
                                state.clearTranslation(menu.id)
                                menuMessage = null
                            }
                        }
                    }
                }
                if (menu.content.isNotBlank() && menu.type != "image" && menu.type != "video" && menu.type != "voice") {
                    SheetAction("复制内容") {
                        clipboard.setText(AnnotatedString(menu.content))
                        menuMessage = null
                        state.toast("已复制")
                    }
                }
                SheetAction("回复") {
                    replyTo = menu
                    menuMessage = null
                }
                if (!menu.recalled) {
                    val favorited = me?.id?.let { menu.favoritedBy.contains(it) } == true
                    SheetAction(if (favorited) "取消收藏" else "收藏") {
                        val target = menu
                        menuMessage = null
                        changeFavorite(target, favorite = !favorited)
                    }
                }
                if (menu.senderId == me?.id && !menu.recalled) {
                    SheetAction("撤回消息", danger = true) {
                        recallTarget = menu
                        menuMessage = null
                    }
                }
            }
        }
    }

    val recalling = recallTarget
    if (recalling != null) {
        ConfirmDialog(
            title = "撤回消息",
            message = "撤回后无法恢复，本操作不提供撤销。确定撤回这条消息？",
            confirmText = "确认撤回",
            danger = true,
            busy = dangerBusy,
            onConfirm = {
                if (dangerBusy) return@ConfirmDialog
                dangerBusy = true
                scope.launch {
                    try {
                        state.api.recallMessage(recalling.id)
                        messages = messages.map {
                            if (it.id == recalling.id) it.copy(recalled = true, content = "") else it
                        }
                        state.boot?.let { current ->
                            state.boot = current.copy(
                                messages = current.messages.map {
                                    if (it.id == recalling.id) it.copy(recalled = true, content = "") else it
                                }
                            )
                        }
                        recallTarget = null
                        state.toast("消息已撤回，无法恢复")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "撤回失败，请重试")
                    } finally {
                        dangerBusy = false
                    }
                }
            },
            onDismiss = { recallTarget = null }
        )
    }

    if (confirmClearHistory) {
        ConfirmDialog(
            title = "删除我的聊天记录",
            message = "将清除你在当前会话中的历史消息、未读和列表预览，且无法恢复。对方及其他成员的记录不受影响。",
            confirmText = "仅删除我的",
            danger = true,
            busy = dangerBusy,
            onConfirm = {
                if (dangerBusy) return@ConfirmDialog
                dangerBusy = true
                scope.launch {
                    try {
                        state.api.clearConversationHistory(conv.id)
                        messages = emptyList()
                        state.boot?.let { current ->
                            val counts = current.unreadCounts.toMutableMap().apply { this[conv.id] = 0 }
                            state.boot = current.copy(
                                messages = current.messages.filter { it.conversationId != conv.id },
                                unreadCounts = counts
                            )
                        }
                        confirmClearHistory = false
                        state.toast("已删除你的聊天记录")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "删除失败，请重试")
                    } finally {
                        dangerBusy = false
                    }
                }
            },
            onDismiss = { confirmClearHistory = false }
        )
    }

    if (confirmLeave) {
        ConfirmDialog(
            title = "退出群聊",
            message = "退出后将不再接收本群消息，也不能查看群内新消息；重新加入需要群成员邀请。确定退出？",
            confirmText = "退出群聊",
            danger = true,
            busy = dangerBusy,
            onConfirm = {
                if (dangerBusy) return@ConfirmDialog
                dangerBusy = true
                scope.launch {
                    try {
                        val result = state.api.leaveConversation(conv.id)
                        if (!result.ok) throw Exception("退出失败")
                        confirmLeave = false
                        state.refresh()
                        state.pop()
                        state.toast("已退出群聊")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "退出失败，请重试")
                    } finally {
                        dangerBusy = false
                    }
                }
            },
            onDismiss = { confirmLeave = false }
        )
    }

    if (showMentions) {
        Dialog(onDismissRequest = { showMentions = false }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("提醒谁查看", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    val canMentionAll = me?.role == "admin" || me?.role == "exec" ||
                        conv.ownerId == me?.id || conv.adminIds.contains(me?.id)
                    if (canMentionAll) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickableNoRipple {
                                        insertMention("@所有人", "all")
                                        showMentions = false
                                    }
                                    .padding(vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(34.dp).background(Acid),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("全", fontSize = 13.sp, fontWeight = FontWeight.Black, color = OnAccent)
                                }
                                Text(
                                    "所有人",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Ink,
                                    modifier = Modifier.padding(start = 10.dp)
                                )
                            }
                            Hairline(Line)
                        }
                    }
                    itemsIndexed(conv.memberIds.filter { it != me?.id }) { _, id ->
                        val member = state.userById(id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickableNoRipple {
                                    insertMention("@${member?.name ?: "成员"}", id)
                                    showMentions = false
                                }
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(user = member, size = 34.dp, state = state)
                            Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(member?.name ?: "成员", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                                    Spacer(Modifier.width(5.dp))
                                    VerifiedBadge(state, id, size = 13.dp)
                                }
                                Text(member?.title ?: "", fontSize = 9.sp, color = Muted)
                            }
                        }
                        Hairline(Line)
                    }
                }
            }
        }
    }

    if (showInvite) {
        InviteMembersDialog(
            state = state,
            conv = conv,
            onDismiss = { showInvite = false },
            onDone = { showInvite = false }
        )
    }

    if (showGroupManage) {
        GroupManageDialog(
            state = state,
            conv = conv,
            onDismiss = { showGroupManage = false },
            onChanged = { /* 刷新由对话框内部完成 */ }
        )
    }

    val memberDialog = showMembers
    if (memberDialog) {
        Dialog(onDismissRequest = { showMembers = false }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("群成员 · ${conv.memberCount}", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.height(360.dp)) {
                    itemsIndexed(conv.memberIds) { _, id ->
                        val member = state.userById(id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickableNoRipple {
                                    showMembers = false
                                    state.push("profile", id)
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Avatar(user = member, size = 34.dp, state = state, showOnline = true)
                            Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                                Text(
                                    (member?.name ?: "成员") + if (id == me?.id) "（我）" else "",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Ink
                                )
                                Text(member?.title ?: "", fontSize = 9.sp, color = Muted)
                            }
                            if (conv.ownerId == id) Badge("群主")
                        }
                        Hairline()
                    }
                }
            }
        }
    }

    if (showCallSheet) {
        ModalBottomSheet(onDismissRequest = { showCallSheet = false }, containerColor = Panel) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    "选择通话方式",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    color = Ink,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
                Hairline()
                SheetAction("语音通话") {
                    showCallSheet = false
                    startCall("audio")
                }
                SheetAction("视频通话") {
                    showCallSheet = false
                    startCall("video")
                }
            }
        }
    }

    val viewer = mediaView
    if (viewer != null) {
        MediaViewerDialog(
            url = state.api.fileUrl(viewer.url) ?: viewer.url,
            onClose = { mediaView = null },
            onSave = {
                saveMedia(viewer)
                mediaView = null
            }
        )
    }
}

@Composable
private fun OnlineStatusBanner(online: Boolean, typing: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (online || typing) Acid.copy(alpha = 0.16f) else Paper2)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(if (online || typing) Acid else Faint)
        )
        Text(
            if (typing) "对方正在输入…" else if (online) "在线 · 消息可实时送达" else "当前离线 · 消息将在上线后同步",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (online || typing) Ink else Muted,
            modifier = Modifier.padding(start = 7.dp)
        )
    }
}

@Composable
private fun TypingStatusBanner(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().background(Acid.copy(alpha = 0.16f)).padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).background(Color(0xFF087F5B)))
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF075E46), modifier = Modifier.padding(start = 7.dp))
    }
}

private data class MediaView(
    val url: String,
    val fileId: String?,
    val name: String?,
    val video: Boolean
)

@Composable
fun MediaViewerDialog(url: String, onClose: () -> Unit, onSave: () -> Unit) {
    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 5f)
        if (scale > 1f) {
            offsetX += panChange.x
            offsetY += panChange.y
        } else {
            offsetX = 0f
            offsetY = 0f
        }
    }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            AsyncImage(
                model = url,
                contentDescription = t("图片预览"),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY
                    )
                    .transformable(transformState)
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ViewerAction("保存") { onSave() }
                ViewerAction("重置") {
                    scale = 1f
                    offsetX = 0f
                    offsetY = 0f
                }
                ViewerAction("关闭") { onClose() }
            }
        }
    }
}

@Composable
private fun ViewerAction(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(Color.Black.copy(alpha = 0.55f))
            .clickableNoRipple { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp)
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageItem(
    state: AppState,
    message: Message,
    mine: Boolean,
    showName: Boolean,
    playing: Boolean,
    onLongPress: () -> Unit,
    onAvatar: () -> Unit,
    onImage: () -> Unit,
    onVideo: () -> Unit,
    onFile: () -> Unit,
    onVoice: () -> Unit
) {
    val sender = state.userById(message.senderId)
    val onTap: () -> Unit = when (message.type) {
        "image" -> onImage
        "video" -> onVideo
        "voice" -> onVoice
        "file" -> onFile
        "card" -> {
            val videoId = message.meta.videoId
            if (videoId.isNullOrBlank()) ({}) else ({ state.openVideo(videoId) })
        }
        else -> ({})
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!mine) {
            Box(modifier = Modifier.pressClickableNoRipple(pressScale = 0.94f) { onAvatar() }) {
                Avatar(user = sender, size = 34.dp, state = state)
            }
            Spacer(Modifier.width(8.dp))
        }
        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            if (showName) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .pressClickableNoRipple(pressScale = 0.96f) { onAvatar() }
                        .padding(bottom = 3.dp)
                ) {
                    Text(sender?.name ?: "成员", fontSize = 10.sp, color = Muted)
                    Spacer(Modifier.width(4.dp))
                    VerifiedBadge(state, sender?.id, size = 12.dp)
                }
            }
            Box(
                modifier = Modifier
                    .widthIn(max = 274.dp)
                    .background(if (mine) Acid else Panel)
                    .then(if (mine) Modifier else Modifier.border(1.dp, Line))
                    .combinedClickable(
                        onClick = { if (!message.recalled) onTap() },
                        onLongClick = onLongPress
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Column {
                    val quoted = message.replyTo?.let { id ->
                        state.boot?.messages?.firstOrNull { it.id == id }
                    }
                    if (quoted != null) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 240.dp)
                                .background(if (mine) OnAccent.copy(alpha = 0.10f) else Paper2)
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = state.lastSenderName(quoted),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (mine) OnAccent.copy(alpha = 0.75f) else Muted
                            )
                            Text(
                                text = state.previewText(quoted),
                                fontSize = 10.sp,
                                color = if (mine) OnAccent.copy(alpha = 0.62f) else Muted,
                                maxLines = 1,
                                localize = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                    }
                    if (message.recalled) {
                        Text("消息已撤回", fontSize = 12.sp, color = if (mine) OnAccent.copy(alpha = 0.66f) else Muted)
                    } else {
                        when (message.type) {
                            "image" -> {
                                val url = state.api.fileUrl(message.meta.url)
                                MediaLoadingImage(
                                    url = url,
                                    contentDescription = t("图片消息"),
                                    modifier = Modifier
                                        .width(210.dp)
                                        .height(150.dp)
                                )
                            }
                            "video" -> Box(
                                modifier = Modifier
                                    .width(210.dp)
                                    .height(150.dp)
                                    .background(Paper2),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("▶", fontSize = 30.sp, color = Ink)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = message.meta.name ?: "视频",
                                        fontSize = 10.sp,
                                        color = Muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp)
                                    )
                                    val duration = message.meta.duration ?: 0
                                    if (duration > 0) {
                                        Text(
                                            text = "${duration / 60}:${(duration % 60).toString().padStart(2, '0')}",
                                            fontSize = 9.sp,
                                            color = Faint
                                        )
                                    }
                                }
                            }
                            "voice" -> Row(
                                modifier = Modifier.width(120.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (playing) "■" else "▶", color = if (mine) OnAccent else Ink, fontSize = 16.sp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "${message.meta.duration ?: 1}\"",
                                    color = if (mine) OnAccent else Ink,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            "file" -> Column {
                                Text(
                                    text = message.meta.name ?: message.content.ifBlank { "文件" },
                                    color = if (mine) OnAccent else Ink,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${fileSize(message.meta.size ?: 0)} · 点击下载",
                                    color = if (mine) OnAccent.copy(alpha = 0.66f) else Muted,
                                    fontSize = 10.sp
                                )
                            }
                            "link", "card" -> Column {
                                Text(
                                    text = message.meta.title ?: message.content,
                                    color = if (mine) OnAccent else Ink,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (!message.meta.desc.isNullOrBlank()) {
                                    Text(
                                        text = message.meta.desc ?: "",
                                        color = if (mine) OnAccent.copy(alpha = 0.66f) else Muted,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            else -> Text(
                                text = state.decryptedMessages[message.id] ?: message.content,
                                color = if (mine) OnAccent else Ink,
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                                localize = false
                            )
                        }
                    }
                    if (!message.recalled && message.type == "text") {
                        state.translationRevision
                        val translation = state.translatedMessages[message.id]
                        val translating = state.translatingMessages[message.id] == true
                        if (translating || translation != null) {
                            Spacer(Modifier.height(7.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (mine) OnAccent.copy(alpha = 0.10f) else Paper2)
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Column {
                                    Text(
                                        if (translating) "AI 翻译中…" else "AI 译文",
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (mine) OnAccent.copy(alpha = 0.68f) else Muted
                                    )
                                    if (translation != null) {
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            translation,
                                            fontSize = 12.sp,
                                            lineHeight = 18.sp,
                                            color = if (mine) OnAccent else Ink,
                                            localize = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.padding(top = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(relativeTime(message.createdAt), fontSize = 9.sp, color = Faint)
                if (mine && !message.recalled) {
                    val receiptText = when {
                        message.id.startsWith("local-") || message.id.startsWith("pending-") -> "发送中"
                        message.recipientCount > 1 && message.readCount > 0 ->
                            if (message.isRead) "全部已读" else "已读 ${message.readCount}/${message.recipientCount}"
                        message.isRead || (message.recipientCount <= 0 && message.readCount > 0) -> "已读"
                        else -> "已送达"
                    }
                    Text(receiptText, fontSize = 9.sp, color = if (message.isRead) Muted else Faint)
                }
            }
        }
        if (mine) {
            Spacer(Modifier.width(8.dp))
            Avatar(user = sender, size = 34.dp, state = state)
        }
    }
}

@Composable
private fun SheetAction(text: String, danger: Boolean = false, onClick: () -> Unit) {
    Text(
        text = text,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = if (danger) Danger else Ink,
        modifier = Modifier
            .fillMaxWidth()
            .clickableNoRipple { onClick() }
            .padding(horizontal = 18.dp, vertical = 13.dp)
    )
}

fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.pressClickableNoRipple(pressScale = 0.97f, onClick = onClick)

private fun timeGap(previous: String, current: String): Boolean {
    val a = parseIso(previous)?.time ?: return true
    val b = parseIso(current)?.time ?: return true
    return b - a > 5 * 60 * 1000
}

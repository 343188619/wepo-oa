package org.wepo2021.office.feature.messages

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import org.wepo2021.office.core.model.ChatRecord
import org.wepo2021.office.core.model.MessageState
import org.wepo2021.office.core.model.WeConversation
import org.wepo2021.office.core.model.WeMessage
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.net.bool
import org.wepo2021.office.core.net.int
import org.wepo2021.office.core.net.obj
import org.wepo2021.office.core.net.str
import org.wepo2021.office.core.util.LinkUtils
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.ConfigureWeEdgeToEdgeWindow
import org.wepo2021.office.designsystem.material.WeAsyncImage
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.weLongPress
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeDialog
import org.wepo2021.office.designsystem.material.WeGlassBackButton
import org.wepo2021.office.designsystem.material.WeGroupAvatar
import org.wepo2021.office.designsystem.material.WeGroupAvatarMember
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeSkeleton
import org.wepo2021.office.designsystem.material.WeSpinner
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeText as TextAlias
import org.wepo2021.office.designsystem.material.WeHaptic
import org.wepo2021.office.designsystem.material.rememberWeHaptics
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

/**
 * 会话页：历史分页、乐观发送、失败重试、撤回、引用跳转、时间分组、DING 强提醒、已读回执、语音/视频/文件。
 * 端到端加密消息在本机解密后正常展示；解不开时明确提示「无法解密」，绝不显示 base64 密文。
 */
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    conversation: WeConversation?,
    myUserId: String,
    /** 会话 id：用于按会话保存滚动位置 / 是否贴底 / 阅读锚点，退出再进入时恢复。 */
    conversationId: String = "",
    /** 按用户 id 解析显示名（服务端消息不带 senderName，用于撤回提示、引用预览、发送者名称）。 */
    userNameOf: (String) -> String = { "" },
    onBack: () -> Unit,
    /** 横屏双栏聊天内嵌时不需要返回箭头（右侧常驻聊天面板）。 */
    showBack: Boolean = true,
    /** 横屏双栏内嵌：输入栏与消息面板保持一致的内缩圆角画框。 */
    embedded: Boolean = false,
    onOpenUser: (String) -> Unit,
    /** 点击我方头像进入自己的主页（「我的」页）。 */
    onOpenMe: () -> Unit = {},
    onSendDing: (String, (Boolean) -> Unit) -> Unit = { _, done -> done(true) },
    typingText: String? = null,
    onPickImage: () -> Unit = {},
    onPickFile: () -> Unit = {},
    onPickVideo: () -> Unit = {},
    onVoiceCall: () -> Unit = {},
    onVideoCall: () -> Unit = {},
    attaching: Boolean = false,
    recording: Boolean = false,
    onVoiceStart: () -> Unit = {},
    onVoiceRelease: (Boolean) -> Unit = {},
    onOpenMedia: (WeMessage) -> Unit = {},
    /** 链接卡片/文本链接在 App 内直接打开网页（内置 WebView 路由）。 */
    onOpenLink: (String) -> Unit = {},
    onOpenGroupManage: () -> Unit = {},
    onOpenGroupMembers: () -> Unit = {},
    onSystemShare: (WeMessage) -> Unit = {},
    onTranslate: (WeMessage) -> Unit = {},
    translations: Map<String, String> = emptyMap(),
    avatarOf: (String) -> String? = { null },
    forwardTargets: List<WeConversation> = emptyList(),
    members: List<WeUser> = emptyList(),
    peerUser: WeUser? = null,
    /** 当前登录用户（用于聊天页水印展示姓名 + 手机号）。 */
    myUser: WeUser? = null,
    isPlatformAdmin: Boolean = false,
    highlightMessageId: String? = null,
    onHighlightConsumed: () -> Unit = {},
    loadVideoCover: suspend (WeMessage) -> ImageBitmap? = { null },
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val zh = strings === ZhStrings
    val colors = WeTheme.colors
    val haptics = rememberWeHaptics()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val liveConversation by viewModel.conversation.collectAsStateWithLifecycle()
    val loadingHistory by viewModel.loadingHistory.collectAsStateWithLifecycle()
    val hasMore by viewModel.hasMore.collectAsStateWithLifecycle()
    val security by viewModel.security.collectAsStateWithLifecycle()
    val peerOnline by viewModel.peerOnline.collectAsStateWithLifecycle()
    val translatingId = viewModel.translatingId
    val transcribingIds = viewModel.transcribingIds
    // 聊天列表滚动状态与阅读位置按会话存入全局 PageStateStore：退出聊天/切会话/进入图片或网页后返回，
    // 仍保留原高度；离开时贴着底部则再次进入自动贴底（新消息到达也不会让列表停在半空）。
    val chatStateKey = "chat:${conversationId.ifBlank { "default" }}"
    val listState = org.wepo2021.office.designsystem.material.rememberStoredLazyListState("$chatStateKey:list")
    val savedAtBottom = org.wepo2021.office.designsystem.material.rememberPageState("$chatStateKey:atBottom") { true }
    val savedAnchorId = org.wepo2021.office.designsystem.material.rememberPageState("$chatStateKey:anchorId") { "" }
    val savedAnchorOffset = org.wepo2021.office.designsystem.material.rememberPageState("$chatStateKey:anchorOffset") { 0 }
    val scope = rememberCoroutineScope()
    var actionTarget by remember { mutableStateOf<WeMessage?>(null) }
    var recallTarget by remember { mutableStateOf<WeMessage?>(null) }
    var moreOpen by remember { mutableStateOf(false) }
    var dingOpen by remember { mutableStateOf(false) }
    var dingText by remember { mutableStateOf("") }
    var dingSent by remember { mutableStateOf(false) }
    var dingSending by remember { mutableStateOf(false) }
    var dingError by remember { mutableStateOf<String?>(null) }
    var playingVoiceId by remember { mutableStateOf<String?>(null) }
    var highlightId by remember { mutableStateOf<String?>(null) }
    // 未接来电卡片「消息回复」：点击后让输入框获得焦点并退出语音模式
    var focusInputTick by remember { mutableIntStateOf(0) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var forwardRequest by remember { mutableStateOf<ForwardRequest?>(null) }
    var recordViewer by remember { mutableStateOf<ChatRecordView?>(null) }
    // 空会话短暂占位：首次进入先显示骨架气泡，避免数据尚未到达时出现空白或闪一下「还没有消息」
    var emptySettled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(650)
        emptySettled = true
    }
    val shown = conversation ?: liveConversation
    // 对方水印与禁止截图：会话内其他成员开启了该功能时，本页铺满姓名+手机号水印并禁止截屏
    val chatContext = LocalContext.current
    val watermarkActive = shown != null && !shown.isAi && shown.watermarkBy.any { it.isNotBlank() && it != myUserId }
    val watermarkLabel = listOfNotNull(myUser?.name, myUser?.safePhone).filter { it.isNotBlank() }.joinToString(" ")
    val watermarkMeasurer = rememberTextMeasurer()
    val watermarkLayout = remember(watermarkLabel, colors.ink) {
        watermarkMeasurer.measure(
            text = watermarkLabel.ifBlank { " " },
            style = TextStyle(color = colors.ink.copy(alpha = 0.13f), fontSize = 12.sp, fontWeight = FontWeight.Medium),
        )
    }
    androidx.compose.runtime.DisposableEffect(watermarkActive) {
        val activity = chatContext.findActivity()
        if (watermarkActive) {
            runCatching { activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
        } else {
            runCatching { activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
        }
        onDispose {
            if (watermarkActive) {
                runCatching { activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
            }
        }
    }
    var burnViewContent by remember { mutableStateOf<String?>(null) }
    // AI 助手首次使用条款与数据授权弹窗：未同意前强制展示，用户必须同意后才能继续使用
    var showAiConsentDialog by remember { mutableStateOf(false) }
    var aiConsentDismissed by remember { mutableStateOf(false) }
    LaunchedEffect(shown?.isAi, viewModel.aiConsentAgreed) {
        if (shown?.isAi == true && viewModel.aiConsentAgreed == false && !aiConsentDismissed) {
            showAiConsentDialog = true
        }
    }
    // 同意成功后立即关闭授权弹窗，避免弹窗停留
    LaunchedEffect(viewModel.aiConsentAgreed) {
        if (viewModel.aiConsentAgreed == true) {
            showAiConsentDialog = false
            aiConsentDismissed = false
        }
    }
    fun openBurnMessage(message: WeMessage) {
        if (message.burned) return
        if (message.senderId == myUserId) {
            viewModel.showNotice(if (zh) "阅后即焚消息仅对方可查看一次" else "Only the recipient can view this burn message")
            return
        }
        scope.launch {
            when (val result = viewModel.revealBurn(message)) {
                is ApiResult.Ok -> {
                    burnViewContent = result.value.ifBlank { if (zh) "（消息内容为空）" else "(Empty message)" }
                }
                is ApiResult.Err -> viewModel.showNotice(
                    result.error.serverMessage.orEmpty().ifBlank {
                        if (zh) "消息已销毁或查看失败" else "Message destroyed or unavailable"
                    },
                )
            }
        }
    }
    val groupAvatarMembers = remember(members) {
        members.map { WeGroupAvatarMember(name = it.name, avatarUrl = it.avatarUrl) }
    }
    // 引用目标快速查找（id / clientId），用于展示被引用的原文、图片、文件等摘要
    val messageLookup = remember(messages) {
        val map = HashMap<String, WeMessage>(messages.size * 2)
        for (item in messages) {
            map[item.id] = item
            item.clientId?.let { cid -> if (!map.containsKey(cid)) map[cid] = item }
        }
        map
    }

    fun exitSelection() {
        selectionMode = false
        selectedIds = emptySet()
    }
    BackHandler(enabled = selectionMode) { exitSelection() }
    BackHandler(enabled = recordViewer != null) { recordViewer = null }

    // 是否贴近底部（最后一条可见）。用 derivedStateOf 只在「是否贴底」真正翻转时重组，
    // 避免滚动时每帧读取 layoutInfo 触发整页（列表+输入栏）重复组合。
    val atBottom: Boolean? by remember(listState, messages) {
        androidx.compose.runtime.derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= messages.lastIndex - 1 }
        }
    }
    var bottomAnchorId by rememberSaveable { mutableStateOf<String?>(null) }
    val newCount: Int by remember(messages, bottomAnchorId) {
        androidx.compose.runtime.derivedStateOf {
            bottomAnchorId?.let { anchor ->
                val idx = messages.indexOfFirst { it.id == anchor }
                if (idx >= 0) (messages.lastIndex - idx).coerceAtLeast(0) else 0
            } ?: 0
        }
    }

    LaunchedEffect(Unit) {
        viewModel.open()
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            viewModel.close()
            // 离开聊天页时释放语音播放器，避免单例回调继续持有已销毁页面的 scope/状态
            runCatching { VoicePlayer.stop() }
        }
    }
    // App 退到后台 / 锁屏时立即结束「正在输入」上报，避免对端长时间看到输入中
    val chatLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(chatLifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) viewModel.stopTypingNow()
        }
        chatLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { chatLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // 键盘（IME）高度变化感知：键盘弹出/收起会改变列表视口高度，非 reverse 的 LazyColumn
    // 会保持首项位置不动，导致「关闭键盘后最后一条消息不在底部、要再往下滑」。
    val imeDensity = androidx.compose.ui.platform.LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(imeDensity)
    val imeOpen = imeBottomPx > 0
    var followBottom by remember { mutableStateOf(true) }
    var lastImeOpen by remember { mutableStateOf(false) }
    // 键盘打开时是否原本贴底（最后一条消息可见）：只有贴底时，最后一条气泡（无论谁发送）随键盘升降始终贴在键盘正上方；
    // 若用户正停在历史消息中打开键盘，则保持当前消息位置不动。
    var stickBottomDuringIme by remember { mutableStateOf(false) }
    // 用户手动回到底部时恢复自动贴底；上滑查看历史后不强行拉回
    LaunchedEffect(atBottom) {
        if (atBottom == true) followBottom = true
    }
    /** 轻量贴底（无延迟）：键盘高度逐帧变化时每帧调用，把最后一条消息严格钉在视口底部。 */
    suspend fun pinToBottomImmediate() {
        val list = viewModel.messages.value.ifEmpty { messages }
        if (list.isEmpty()) return
        listState.scrollToItem(list.lastIndex)
        if (listState.canScrollForward) runCatching { listState.scrollBy(1_000_000f) }
        bottomAnchorId = list.lastOrNull()?.id
    }
    /** 严格贴底（带两次布局校准）：首帧布局/键盘/输入栏变化时一次 scrollToItem 可能只到半途。 */
    suspend fun pinToBottom() {
        val list = viewModel.messages.value.ifEmpty { messages }
        if (list.isEmpty()) return
        listState.scrollToItem(list.lastIndex)
        if (listState.canScrollForward) runCatching { listState.scrollBy(1_000_000f) }
        delay(16)
        val latest = viewModel.messages.value.ifEmpty { messages }
        if (latest.isNotEmpty()) {
            listState.scrollToItem(latest.lastIndex)
            if (listState.canScrollForward) runCatching { listState.scrollBy(1_000_000f) }
        }
        bottomAnchorId = latest.lastOrNull()?.id
    }
    val lastMessageId = messages.lastOrNull()?.id
    // 每次进入聊天页只做一次定位（positioned 为本次组合状态）；读取上次离开时的贴底标记 / 阅读锚点：
    // - 离开时贴底（含首次进入）→ 重新进入后严格贴底，不会出现「回到列表再进来不处于最底部」；
    // - 离开时正在上滑看历史 → 按锚点消息与像素偏移精确回到原高度。
    var positioned by remember(chatStateKey) { mutableStateOf(false) }
    var handledLastMessageId by remember(chatStateKey) { mutableStateOf<String?>(null) }
    // 键盘开合：记录打开前是否贴底；键盘收起且原本贴底时再校准一次底部
    LaunchedEffect(imeOpen, positioned) {
        val wasOpen = lastImeOpen
        lastImeOpen = imeOpen
        if (imeOpen) {
            if (!wasOpen) {
                stickBottomDuringIme = positioned && savedAtBottom.value && viewModel.messages.value.isNotEmpty()
            }
        } else {
            if (wasOpen && stickBottomDuringIme && positioned && viewModel.messages.value.isNotEmpty()) {
                delay(60)
                pinToBottom()
            }
            stickBottomDuringIme = false
        }
    }
    // 键盘动画的每一帧（ime 高度变化）都持续贴底：最后一条消息气泡始终刚好在键盘上方，而不是停在键盘后或被遮挡
    LaunchedEffect(imeBottomPx, messages.size, positioned, stickBottomDuringIme) {
        if (!positioned || imeBottomPx <= 0 || !stickBottomDuringIme) return@LaunchedEffect
        pinToBottomImmediate()
    }
    LaunchedEffect(messages.isNotEmpty(), lastMessageId) {
        if (positioned || messages.isEmpty()) return@LaunchedEffect
        val last = messages.lastOrNull() ?: return@LaunchedEffect
        if (savedAtBottom.value) {
            followBottom = true
            delay(24)
            pinToBottom()
            // 再校准一次，覆盖首帧布局高度变化（输入栏/横幅/系统栏变化）
            delay(60)
            if (savedAtBottom.value && viewModel.messages.value.isNotEmpty()) pinToBottom()
        } else {
            val anchor = savedAnchorId.value
            val idx = if (anchor.isNotBlank()) {
                messages.indexOfFirst { it.id == anchor || it.clientId == anchor }
            } else -1
            if (idx >= 0) {
                listState.scrollToItem(idx, savedAnchorOffset.value.coerceAtLeast(0))
                bottomAnchorId = last.id
            } else {
                pinToBottom()
            }
            followBottom = false
        }
        handledLastMessageId = last.id
        positioned = true
    }
    val lastContentLen = messages.lastOrNull()?.content?.length ?: 0
    LaunchedEffect(lastMessageId, lastContentLen, positioned) {
        if (!positioned) return@LaunchedEffect
        val last = messages.lastOrNull() ?: return@LaunchedEffect
        // AI 思考/流式气泡高度随内容变化时保持贴底，避免回复被输入栏/快捷指令遮挡
        if (last.meta?.bool("streaming") == true && followBottom) {
            listState.scrollToItem(messages.lastIndex)
            if (listState.canScrollForward) runCatching { listState.scrollBy(1_000_000f) }
            return@LaunchedEffect
        }
        if (last.id == handledLastMessageId) return@LaunchedEffect
        val mine = last.senderId == myUserId
        handledLastMessageId = last.id
        if (mine || (shown?.isAi == true && followBottom)) {
            // 自己刚发出 / AI 回复到达：立即贴底，不走位移动画，避免连续发送/键盘高度变化时气泡位移动画互相重叠
            followBottom = true
            delay(16)
            if (messages.isNotEmpty()) pinToBottom()
        } else if (atBottom == true) {
            listState.animateScrollToItem(messages.lastIndex)
            bottomAnchorId = last.id
        }
    }
    // 记录阅读位置：贴底标记 + 非贴底时的锚点消息与像素偏移
    LaunchedEffect(messages.size, atBottom, positioned) {
        if (!positioned) return@LaunchedEffect
        if (atBottom == true) {
            savedAtBottom.value = true
            bottomAnchorId = messages.lastOrNull()?.id
        } else if (atBottom == false && !(imeOpen && stickBottomDuringIme)) {
            // 键盘展开动画过程中视口收缩可能让 atBottom 短暂变 false，此时保持“原本贴底”的意图不被覆盖
            savedAtBottom.value = false
        }
    }
    LaunchedEffect(listState, positioned) {
        if (!positioned) return@LaunchedEffect
        snapshotFlow {
            val first = listState.layoutInfo.visibleItemsInfo.firstOrNull()
            (first?.index ?: -1) to (first?.offset ?: 0)
        }.collect { (index, offset) ->
            if (atBottom != false) return@collect
            val msg = messages.getOrNull(index) ?: return@collect
            savedAnchorId.value = msg.id
            savedAnchorOffset.value = offset
        }
    }
    // 用 snapshotFlow 监听首个可见项：不在组合期间读取滚动状态，避免滚动跨项时整页重组
    LaunchedEffect(listState, messages.size, positioned, hasMore, loadingHistory) {
        if (!positioned) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }.collect { index ->
            if (index <= 1 && hasMore && !loadingHistory && messages.isNotEmpty()) {
                viewModel.loadMore()
            }
        }
    }

    // 定位并高亮被引用 / 通知点进来的那条消息；若目标在更早的历史里，自动继续加载历史后再定位
    suspend fun revealMessage(targetId: String): Boolean {
        suspend fun findIndex(): Int =
            viewModel.messages.value.indexOfFirst { it.id == targetId || it.clientId == targetId }
        var index = findIndex()
        var pages = 0
        while (index < 0 && viewModel.hasMore.value && pages < 12) {
            pages += 1
            val sizeBefore = viewModel.messages.value.size
            viewModel.loadMore()
            var waited = 0
            while (waited < 5_000) {
                delay(100)
                waited += 100
                if (!viewModel.loadingHistory.value) {
                    if (viewModel.messages.value.size > sizeBefore || !viewModel.hasMore.value) break
                    if (waited >= 800) break
                }
            }
            index = findIndex()
        }
        if (index < 0) return false
        val target = viewModel.messages.value.getOrNull(index) ?: return false
        listState.animateScrollToItem(index)
        highlightId = target.id
        return true
    }
    LaunchedEffect(highlightMessageId, messages.size) {
        val target = highlightMessageId ?: return@LaunchedEffect
        // 目标消息可能还没合并进列表：未找到时保持待定位状态，等 messages.size 变化后再试
        if (revealMessage(target)) {
            onHighlightConsumed()
        }
    }
    // 高亮单独计时清除：避免父级把 highlightMessageId 置空时取消协程导致高亮框一直残留
    // 延长到 3.8 秒：配合呼吸脉冲 + 沙金描边 + 底色提亮，给足用户找到被引用原消息的时间
    LaunchedEffect(highlightId) {
        if (highlightId != null) {
            delay(3_800)
            highlightId = null
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(colors.canvas)
            .drawWithContent {
                drawContent()
                if (watermarkActive && watermarkLabel.isNotBlank()) {
                    drawRepeatingWatermark(watermarkLayout)
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            if (selectionMode) {
                val selectable = messages.filter { !it.recalled }
                val allSelected = selectable.isNotEmpty() && selectable.all { it.id in selectedIds }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeIconButton(label = strings.cancel, onClick = { exitSelection() }) {
                        WeIcon(WeIcons.Close, contentDescription = null, size = 18.dp, tint = colors.headerInk)
                    }
                    WeText(
                        text = if (zh) "已选 ${selectedIds.size} 条" else "${selectedIds.size} selected",
                        style = WeTheme.type.headline,
                        color = colors.headerInk,
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                    WeText(
                        text = if (allSelected) (if (zh) "取消全选" else "Clear") else (if (zh) "全选" else "Select all"),
                        style = WeTheme.type.callout,
                        color = colors.headerInk,
                        modifier = Modifier
                            .clip(RoundedCornerShape(WeRadius.r8))
                            .pressable(onClick = {
                                selectedIds = if (allSelected) emptySet() else selectable.map { it.id }.toSet()
                            })
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    // 双栏内嵌时聊天页头与左侧 WeHeader 紧凑页头等高（92dp），两侧纸面板顶部对齐
                    .then(if (embedded) Modifier.heightIn(min = 92.dp) else Modifier)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showBack) {
                    WeGlassBackButton(
                        label = if (zh) "返回" else "Back",
                        onClick = onBack,
                        tint = colors.headerInk,
                        onDark = true,
                    )
                    Spacer(Modifier.width(2.dp))
                }
                Row(
                    Modifier
                        .weight(1f)
                        .padding(start = if (showBack) 4.dp else 8.dp)
                        .then(
                            when {
                                shown?.isGroup == true -> Modifier.pressable(onClick = { moreOpen = true }, scaleDown = 0.98f)
                                shown?.peerId != null -> Modifier.pressable(onClick = { shown.peerId?.let(onOpenUser) }, scaleDown = 0.98f)
                                else -> Modifier
                            },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 顶部名字左侧：单聊显示对方头像（带在线绿点），群聊显示成员头像拼合的群头像
                    if (shown != null) {
                        if (shown.isAi) {
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color.White),
                                contentAlignment = Alignment.Center,
                            ) {
                                org.wepo2021.office.designsystem.material.WeOfficialLogo(size = 31.dp)
                            }
                        } else if (shown.isGroup) {
                            WeGroupAvatar(
                                name = shown.name,
                                members = groupAvatarMembers,
                                size = 36.dp,
                            )
                        } else {
                            WeAvatar(
                                name = shown.name,
                                url = shown.avatarUrl ?: peerUser?.avatarUrl ?: shown.peerId?.let { avatarOf(it) },
                                size = 36.dp,
                                online = peerOnline,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            WeText(
                                text = shown?.name ?: "—",
                                style = WeTheme.type.headline,
                                color = colors.headerInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (shown?.isAi == true) {
                                Spacer(Modifier.width(5.dp))
                                AiBadge()
                            }
                            // 常任理事会（服务端 verified）成员显示蓝色官方认证徽章
                            if (shown?.isGroup != true && shown?.isAi != true && peerUser?.verified == true) {
                                Spacer(Modifier.width(5.dp))
                                VerifiedBadge()
                            }
                        }
                        val badge = groupBadge(shown)
                        val onlineMembers = members.count { it.online }
                        val meta = when {
                            shown == null -> ""
                            shown.isAi -> if (zh) "AI 智能助手 · 可查询数据并代为办理" else "AI assistant · query & act"
                            shown.isGroup -> listOfNotNull(
                                badge,
                                "${shown.memberCount.coerceAtLeast(members.size)} ${if (zh) "人" else "members"}",
                                if (onlineMembers > 0) "${onlineMembers} ${if (zh) "人在线" else "online"}" else null,
                                securityLabel(security),
                            ).joinToString(" · ")
                            else -> listOfNotNull(
                                peerUser?.deptName?.takeIf { it.isNotBlank() },
                                peerUser?.title?.takeIf { it.isNotBlank() },
                                if (peerOnline) (if (zh) "在线" else "Online") else (if (zh) "离线" else "Offline"),
                                securityLabel(security),
                            ).joinToString(" · ")
                        }
                        if (!typingText.isNullOrBlank()) {
                            // 对方正在输入：优先于普通资料/在线状态显示；AI 会话用动态三点表示思考中
                            if (shown?.isAi == true) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    WeText(
                                        text = if (zh) "维科 AI 正在思考" else "WEPO AI is thinking",
                                        style = WeTheme.type.caption2,
                                        color = colors.headerInk.copy(alpha = 0.92f),
                                        maxLines = 1,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    AiThinkingDots(
                                        color = colors.headerInk.copy(alpha = 0.92f),
                                        dotSize = 4.dp,
                                    )
                                }
                            } else {
                                WeText(
                                    text = typingText,
                                    style = WeTheme.type.caption2,
                                    color = colors.headerInk.copy(alpha = 0.92f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else if (meta.isNotEmpty()) {
                            WeText(
                                text = meta,
                                style = WeTheme.type.caption2,
                                color = colors.headerInk.copy(alpha = 0.6f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (shown?.isSystem == false && shown?.isAi != true) {
                    WeIconButton(
                        label = if (zh) "DING 强提醒" else "DING",
                        onClick = {
                            dingText = if (zh) "请尽快查看会话" else "Please check this chat"
                            dingOpen = true
                        },
                    ) {
                        // 带震动波纹的响铃图标，直观表达「强提醒 / 会响铃」
                        WeIcon(WeIcons.Ding, contentDescription = null, size = 19.dp, tint = colors.headerInk)
                    }
                }
                if (shown?.isSystem == false && shown?.isAi != true) {
                    WeIconButton(
                        label = if (zh) "更多" else "More",
                        onClick = { moreOpen = true },
                    ) {
                        WeIcon(WeIcons.More, contentDescription = null, size = 18.dp, tint = colors.headerInk)
                    }
                }
            }

            }

            val announcement = shown?.announcement
            if (shown?.isGroup == true && !announcement.isNullOrBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .background(colors.sand.copy(alpha = 0.22f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeIcon(WeIcons.Horn, contentDescription = null, size = 13.dp, tint = colors.headerInk)
                    Spacer(Modifier.width(6.dp))
                    WeText(
                        text = announcement,
                        style = WeTheme.type.caption1,
                        color = colors.headerInk.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // 聊天界面内横幅（远程热更新下发；内容区域可原生或 HTML，由导航层注入）
            org.wepo2021.office.designsystem.material.LocalChatBannerSlot.current?.invoke()

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .clip(RoundedCornerShape(topStart = WeRadius.r12, topEnd = WeRadius.r12))
                    .background(colors.page),
            ) {
                // 聊天背景（远程热更新配置：全局背景 + 指定会话覆盖 + 压暗；支持 HTML 背景）
                val backdrop = org.wepo2021.office.designsystem.material.LocalChatBackdrop.current
                val activeConversationId = (conversation ?: liveConversation)?.id
                val chatBgUrl = backdrop.urlFor(activeConversationId)
                val htmlBg = backdrop.htmlFor(activeConversationId)
                val htmlSlot = org.wepo2021.office.designsystem.material.LocalHotHtmlSlot.current
                if (htmlBg != null && htmlSlot != null) {
                    // 聊天背景区域：HTML 渲染，压暗层保持原生
                    htmlSlot(htmlBg.first, htmlBg.second, Modifier.matchParentSize(), false, false) {}
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(Color.Black.copy(alpha = backdrop.dim.coerceIn(0f, 0.8f))),
                    )
                } else if (!chatBgUrl.isNullOrBlank()) {
                    WeAsyncImage(
                        url = chatBgUrl,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(Color.Black.copy(alpha = backdrop.dim.coerceIn(0f, 0.8f))),
                    )
                }
                if (messages.isEmpty()) {
                    if (loadingHistory || !emptySettled) {
                        ChatSkeletonPlaceholder(zh = zh)
                    } else {
                        Column(
                            Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            WeText(
                                text = if (shown?.isAi == true) {
                                    if (zh) "维科 AI · 随时为你解答" else "WEPO AI · Ask me anything"
                                } else {
                                    if (zh) "还没有消息" else "No messages yet"
                                },
                                style = WeTheme.type.subhead,
                                color = colors.ink2,
                            )
                            if (shown?.isAi == true) {
                                Spacer(Modifier.height(6.dp))
                                WeText(
                                    text = if (zh) "维科生态协会 · 以科学与教育，激发积极变革" else "WEPO · Inspiring positive change through science and education",
                                    style = WeTheme.type.caption2,
                                    color = colors.ink3,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp,
                        ),
                    ) {
                        if (loadingHistory) {
                            item(key = "history-loading") { HistoryLoadingPlaceholder(zh = zh) }
                        }
                        itemsIndexed(messages, key = { _, it -> it.id }) { index, message ->
                            // 使用 itemsIndexed 直接拿到下标，避免每条消息 indexOf 造成 O(n²) 扫描
                            val previous = messages.getOrNull(index - 1)
                            val showDay = previous == null ||
                                TimeFormat.dayLabel(previous.createdAt) != TimeFormat.dayLabel(message.createdAt)
                            val senderName = message.senderName.ifBlank { userNameOf(message.senderId) }
                            val replyTarget = message.replyToId?.let { messageLookup[it] }
                            val replyTargetName = replyTarget?.let {
                                it.senderName.ifBlank { userNameOf(it.senderId) }
                            }.orEmpty()
                            // 不使用 animateItem：连续发送两条或键盘伸缩时，位移动画会让新旧气泡短暂重叠
                            Column {
                                if (showDay) {
                                    DaySeparator(TimeFormat.dayLabel(message.createdAt))
                                }
                                MessageBubble(
                                    message = message,
                                    mine = message.senderId == myUserId,
                                    myUserId = myUserId,
                                    senderName = senderName,
                                    replyTarget = replyTarget,
                                    replyTargetName = replyTargetName,
                                    mentionMe = message.senderId != myUserId &&
                                        (message.mentionAll || message.mentions.contains(myUserId)),
                                    avatar = avatarOf(message.senderId),
                                    translation = translations[message.id],
                                    translating = translatingId == message.id,
                                    transcribing = message.id in transcribingIds,
                                    highlighted = highlightId != null &&
                                        (message.id == highlightId || message.clientId == highlightId),
                                    voicePlaying = playingVoiceId == message.id,
                                    selecting = selectionMode,
                                    selected = message.id in selectedIds,
                                    onToggleSelect = {
                                        if (!message.recalled) {
                                            selectedIds = if (message.id in selectedIds) {
                                                selectedIds - message.id
                                            } else {
                                                selectedIds + message.id
                                            }
                                        }
                                    },
                                    onToggleVoice = {
                                        haptics.tap()
                                        val url = message.mediaUrl
                                        if (url.isNullOrBlank()) {
                                            viewModel.showNotice(if (zh) "语音地址缺失，无法播放" else "Voice URL missing")
                                        } else {
                                            playingVoiceId = message.id
                                            VoicePlayer.toggle(message.id, url) { doneId ->
                                                if (playingVoiceId == doneId) playingVoiceId = null
                                            }
                                        }
                                    },
                                    onJumpToReply = {
                                        message.replyToId?.let { target ->
                                            scope.launch {
                                                if (revealMessage(target)) {
                                                    delay(3_800)
                                                    highlightId = null
                                                } else {
                                                    viewModel.showNotice(if (zh) "被引用的消息可能已被删除" else "The quoted message may have been deleted")
                                                }
                                            }
                                        }
                                    },
                                    onLongPress = {
                                        if (!selectionMode) {
                                            // 长按触感（连续微振动两下）由气泡外层的 weLongPress 统一播放
                                            actionTarget = message
                                        }
                                    },
                                    onReplyFromCard = { focusInputTick += 1 },
                                    onCallBack = { callMode ->
                                        if (callMode == "video") onVideoCall() else onVoiceCall()
                                    },
                                    onOpenAvatar = {
                                        if (message.senderId == myUserId) onOpenMe() else onOpenUser(message.senderId)
                                    },
                                    onRetry = { viewModel.retry(message) },
                                    onOpenMedia = { onOpenMedia(message) },
                                    onOpenLink = onOpenLink,
                                    onOpenBurn = { openBurnMessage(message) },
                                    loadVideoCover = loadVideoCover,
                                    onOpenRecord = {
                                        if (message.meta?.str("cardType") == "chat_record") {
                                            val record = ChatRecord.parse(message.plaintext)
                                                ?: ChatRecord.parse(message.meta?.obj("record"))
                                            recordViewer = ChatRecordView(
                                                title = record?.source?.takeIf { it.isNotBlank() }
                                                    ?: shown?.name.orEmpty(),
                                                record = record,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                // 右下角常驻：不在底部时显示「查看 X 条新消息」或纯图标回到底部
                if (messages.isNotEmpty() && atBottom == false) {
                    Row(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 10.dp)
                            .clip(CircleShape)
                            .background(colors.header)
                            .pressable(onClick = {
                                scope.launch {
                                    followBottom = true
                                    savedAtBottom.value = true
                                    pinToBottom()
                                }
                            })
                            .padding(horizontal = if (newCount > 0) 12.dp else 9.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeIcon(WeIcons.ChevronDown, contentDescription = null, size = 14.dp, tint = colors.headerInk)
                        if (newCount > 0) {
                            Spacer(Modifier.width(4.dp))
                            WeText(
                                text = if (zh) "查看 $newCount 条新消息" else "$newCount new messages",
                                style = WeTheme.type.caption1,
                                color = colors.headerInk,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (!selectionMode) {
                val replyState = viewModel.replyTo
                ReplyPreview(
                    message = replyState,
                    senderName = replyState?.let {
                        it.senderName.ifBlank { userNameOf(it.senderId) }
                    }.orEmpty(),
                    onClear = { viewModel.reply(null) },
                )
            }
            viewModel.notice?.let { text ->
                LaunchedEffect(text) {
                    delay(6_000)
                    viewModel.clearNotice()
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceSunken)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeText(
                        text = text,
                        style = WeTheme.type.caption1,
                        color = colors.danger,
                        modifier = Modifier.weight(1f),
                    )
                    WeIcon(
                        WeIcons.Close,
                        contentDescription = null,
                        size = 12.dp,
                        tint = colors.ink3,
                        modifier = Modifier
                            .pressable(onClick = { viewModel.clearNotice() })
                            .padding(6.dp),
                    )
                }
            }
            if (selectionMode) {
                SelectionBar(
                    count = selectedIds.size,
                    onOneByOne = {
                        val picked = messages.filter { it.id in selectedIds && !it.recalled }.sortedBy { it.createdAt }
                        if (picked.isNotEmpty()) forwardRequest = ForwardRequest(picked, asRecord = false)
                    },
                    onRecord = {
                        val picked = messages.filter { it.id in selectedIds && !it.recalled }.sortedBy { it.createdAt }
                        if (picked.isNotEmpty()) forwardRequest = ForwardRequest(picked, asRecord = true)
                    },
                )
            } else {
                Box(
                    if (embedded) {
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                            .clip(RoundedCornerShape(bottomStart = WeRadius.r12, bottomEnd = WeRadius.r12))
                            .background(colors.page)
                    } else {
                        Modifier.fillMaxWidth()
                    },
                ) {
                    ChatInputBar(
                        viewModel = viewModel,
                        conversation = shown,
                        members = members,
                        myUserId = myUserId,
                        isPlatformAdmin = isPlatformAdmin,
                        focusInputTick = focusInputTick,
                        onPickImage = onPickImage,
                        onPickFile = onPickFile,
                        onPickVideo = onPickVideo,
                        onVoiceCall = onVoiceCall,
                        onVideoCall = onVideoCall,
                        canCall = shown?.isGroup == false && shown?.peerId != null && shown?.isSystem != true,
                        attaching = attaching,
                        recording = recording,
                        onVoiceStart = onVoiceStart,
                        onVoiceRelease = onVoiceRelease,
                        textOnly = shown?.isAi == true,
                        onOpenAiConsent = { showAiConsentDialog = true },
                    )
                }
            }
        }

        if (showAiConsentDialog && shown?.isAi == true) {
            val terms = viewModel.aiConsentTerms
            WeDialog(
                title = if (zh) "AI 助手服务条款与数据授权" else "AI Assistant Terms & Data Authorization",
                message = null,
                confirmText = when {
                    viewModel.aiConsentSubmitting -> if (zh) "提交中…" else "Submitting…"
                    else -> if (zh) "同意并授权" else "Agree & authorize"
                },
                onConfirm = {
                    if (viewModel.aiConsentSubmitting) return@WeDialog
                    viewModel.agreeAiConsent()
                },
                dismissText = if (zh) "暂不同意" else "Decline",
                onDismiss = {
                    if (!viewModel.aiConsentSubmitting) {
                        showAiConsentDialog = false
                        aiConsentDismissed = true
                    }
                },
                content = {
                    if (zh) {
                        WeText(
                            text = "首次使用维科 AI 助手前，请阅读并同意以下条款，并授权你的个人数据（维科办公相关数据）给 AI 助手：",
                            style = WeTheme.type.subhead,
                            color = colors.ink2,
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    terms.forEach { line ->
                        WeText(
                            text = line,
                            style = WeTheme.type.footnote,
                            color = colors.ink2,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    WeText(
                        text = if (zh) "点击「同意并授权」即表示你已阅读、理解并同意上述全部条款与数据授权；不同意将无法继续使用 AI 助手。" else "By tapping Agree & authorize you accept all terms above and authorize your data for the AI assistant.",
                        style = WeTheme.type.caption1,
                        color = colors.ink3,
                    )
                },
            )
        }

        recordViewer?.let { view ->
            ChatRecordViewer(
                view = view,
                myUserId = myUserId,
                avatarOf = avatarOf,
                onBack = { recordViewer = null },
                onOpenUser = onOpenUser,
                onOpenMe = onOpenMe,
            )
        }
    }

    actionTarget?.let { target ->
        MessageActions(
            message = target,
            mine = target.senderId == myUserId,
            onDismiss = { actionTarget = null },
            onReply = {
                viewModel.reply(target)
                actionTarget = null
            },
            onRecall = {
                recallTarget = target
                actionTarget = null
            },
            onCopy = {
                val text = target.plaintext ?: target.content
                clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                actionTarget = null
            },
            onForward = {
                actionTarget = null
                forwardRequest = ForwardRequest(listOf(target), asRecord = false)
            },
            onSystemShare = {
                actionTarget = null
                onSystemShare(target)
            },
            onMultiSelect = {
                actionTarget = null
                selectionMode = true
                selectedIds = setOf(target.id)
            },
            onTranslate = {
                actionTarget = null
                onTranslate(target)
            },
            onTranscribe = {
                actionTarget = null
                viewModel.transcribe(target)
            },
        )
    }

    recallTarget?.let { target ->
        WeDialog(
            title = if (zh) "撤回消息" else "Recall message",
            message = if (zh) "确定撤回这条消息？撤回后双方都将看不到它，且无法恢复。" else "Recall this message? It will disappear for everyone and can't be undone.",
            confirmText = if (zh) "撤回" else "Recall",
            dismissText = if (zh) "取消" else "Cancel",
            destructive = true,
            onConfirm = {
                recallTarget = null
                viewModel.recall(target)
            },
            onDismiss = { recallTarget = null },
        )
    }

    // 转发目标选择：单条 / 逐条 / 合并为聊天记录卡片共用
    forwardRequest?.let { request ->
        WeSheet(
            onDismiss = { forwardRequest = null },
            title = when {
                request.asRecord -> if (zh) "批量转发到（合并为聊天记录卡片）" else "Forward as chat history to"
                request.messages.size > 1 -> if (zh) "逐条转发到" else "Forward each message to"
                else -> if (zh) "转发到" else "Forward to"
            },
        ) {
            if (forwardTargets.isEmpty()) {
                WeText(
                    text = if (zh) "没有其他会话可转发。" else "No other chats to forward to.",
                    style = WeTheme.type.caption1,
                    color = colors.ink2,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                LazyColumn(Modifier.height(360.dp)) {
                    items(forwardTargets, key = { it.id }) { conv ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .pressable(onClick = {
                                    if (request.asRecord) {
                                        viewModel.forwardAsRecord(request.messages, conv.id, shown?.name.orEmpty())
                                    } else if (request.messages.size == 1) {
                                        viewModel.forward(request.messages.first(), conv.id)
                                    } else {
                                        viewModel.forwardOneByOne(request.messages, conv.id)
                                    }
                                    forwardRequest = null
                                    exitSelection()
                                })
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WeAvatar(name = conv.name, size = 34.dp, url = conv.avatarUrl)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                WeText(text = conv.name, style = WeTheme.type.callout, color = colors.ink)
                                groupBadge(conv)?.let {
                                    WeText(text = it, style = WeTheme.type.caption2, color = colors.ink3)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (dingOpen) {
        DingSheet(
            value = dingText,
            onValueChange = { if (!dingSending && !dingSent) dingText = it.take(200) },
            sending = dingSending,
            sent = dingSent,
            error = dingError,
            onDismiss = {
                if (!dingSending) {
                    dingOpen = false
                    dingSent = false
                    dingError = null
                }
            },
            onSend = {
                // 发送期间与发送成功后都禁止重复点击，避免连点发出多条 DING
                if (!dingSending && !dingSent) {
                    val text = dingText.trim().ifBlank { "请尽快查看会话" }
                    dingSending = true
                    dingError = null
                    onSendDing(text) { ok ->
                        dingSending = false
                        if (ok) {
                            dingSent = true
                            scope.launch {
                                delay(900)
                                if (dingSent) {
                                    dingOpen = false
                                    dingSent = false
                                    dingError = null
                                }
                            }
                        } else {
                            dingError = if (zh) "发送失败，请稍后重试" else "Failed to send, please retry"
                        }
                    }
                }
            },
        )
    }

    if (moreOpen && shown != null) {
        if (shown.isGroup) {
            GroupMoreSheet(
                conversation = shown,
                members = members,
                meId = myUserId,
                isPlatformAdmin = isPlatformAdmin,
                security = security,
                onDismiss = { moreOpen = false },
                onOpenUser = { id ->
                    moreOpen = false
                    onOpenUser(id)
                },
                onOpenManage = {
                    moreOpen = false
                    onOpenGroupManage()
                },
                onOpenAllMembers = {
                    moreOpen = false
                    onOpenGroupMembers()
                },
                onTogglePin = { viewModel.togglePin() },
                onToggleMute = { viewModel.toggleMute() },
                onToggleE2e = { viewModel.toggleE2e() },
                onClearHistory = {
                    moreOpen = false
                    viewModel.clearHistory()
                },
                onLeave = {
                    moreOpen = false
                    viewModel.leave(onBack)
                },
            )
        } else {
            DirectMoreSheet(
                conversation = shown,
                security = security,
                myUserId = myUserId,
                onDismiss = { moreOpen = false },
                onOpenProfile = {
                    moreOpen = false
                    shown.peerId?.let(onOpenUser)
                },
                onTogglePin = { viewModel.togglePin() },
                onToggleMute = { viewModel.toggleMute() },
                onToggleWatermark = { viewModel.toggleWatermark() },
                onToggleE2e = { viewModel.toggleE2e() },
                onClearHistory = {
                    moreOpen = false
                    viewModel.clearHistory()
                },
                onLeave = {
                    moreOpen = false
                    viewModel.leave(onBack)
                },
            )
        }
    }

    burnViewContent?.let { content ->
        Dialog(
            onDismissRequest = { burnViewContent = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WeRadius.r16))
                        .background(colors.surface)
                        .border(1.dp, colors.line, RoundedCornerShape(WeRadius.r16))
                        .padding(18.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WeIcon(WeIcons.Shield, contentDescription = null, size = 18.dp, tint = colors.accent)
                        Spacer(Modifier.width(8.dp))
                        WeText(
                            text = if (zh) "阅后即焚消息" else "Burn-after-read message",
                            style = WeTheme.type.headline,
                            color = colors.ink,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    WeText(
                        text = if (zh) "仅可查看一次，关闭后双方均不可再查看该消息内容" else "One-time view only; once closed, neither side can view it again",
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                    )
                    Spacer(Modifier.height(12.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                            .clip(RoundedCornerShape(WeRadius.r10))
                            .background(colors.surfaceSunken.copy(alpha = 0.5f))
                            .padding(12.dp),
                    ) {
                        WeText(text = content, style = WeTheme.type.body, color = colors.ink)
                    }
                    Spacer(Modifier.height(14.dp))
                    WeButton(
                        text = if (zh) "我已查看并销毁" else "Viewed & destroy",
                        onClick = { burnViewContent = null },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** 在聊天页根节点上绘制重复斜向水印；仅在绘制阶段叠加，不参与触摸命中，不会阻挡点击。 */
private fun DrawScope.drawRepeatingWatermark(layout: TextLayoutResult) {
    if (size.width <= 0f || size.height <= 0f || layout.size.width <= 0) return
    val stepX = layout.size.width + 96f
    val stepY = layout.size.height + 130f
    rotate(degrees = -28f, pivot = Offset(size.width / 2f, size.height / 2f)) {
        var y = -size.height * 0.65f
        while (y < size.height * 1.65f) {
            var x = -size.width * 0.45f
            while (x < size.width * 1.45f) {
                drawText(layout, topLeft = Offset(x, y))
                x += stepX
            }
            y += stepY
        }
    }
}

/** 阅后即焚消息气泡：未查看显示占位可点击，已销毁双方均不可见正文。 */
@Composable
private fun BurnMessageBubble(
    message: WeMessage,
    mine: Boolean,
    zh: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    val burned = message.burned
    val clickable = !burned && !mine && enabled
    Row(
        Modifier
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(if (mine) colors.headerInk.copy(alpha = 0.10f) else colors.surfaceSunken)
            .then(if (clickable) Modifier.pressable(onClick = onClick, scaleDown = 0.97f) else Modifier)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeIcon(
            WeIcons.Shield,
            contentDescription = null,
            size = 16.dp,
            tint = if (burned) colors.ink3 else if (mine) colors.headerInk else colors.accent,
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f, fill = false)) {
            WeText(
                text = when {
                    burned -> if (zh) "阅后即焚消息已销毁" else "Burn message destroyed"
                    mine -> if (zh) "阅后即焚消息已发送" else "Burn message sent"
                    else -> if (zh) "阅后即焚消息 · 点击查看" else "Burn message · Tap to view"
                },
                style = WeTheme.type.subhead,
                color = if (mine) colors.headerInk else if (burned) colors.ink3 else colors.ink,
            )
            if (!burned) {
                WeText(
                    text = if (mine) {
                        if (zh) "对方查看一次后双方均不可再查看" else "Destroyed after recipient views once"
                    } else {
                        if (zh) "仅可查看一次，查看后立即销毁" else "One-time view only; destroyed after viewing"
                    },
                    style = WeTheme.type.caption2,
                    color = if (mine) colors.headerInk.copy(alpha = 0.62f) else colors.ink3,
                )
            }
        }
        if (clickable) {
            Spacer(Modifier.width(6.dp))
            WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 13.dp, tint = colors.accent)
        }
    }
}

/** 蓝色官方认证徽章（常任理事会成员）：统一使用设计系统的精绘版本。 */
@Composable
fun VerifiedBadge(size: Int = 16) {
    org.wepo2021.office.designsystem.material.WeVerifiedBadge(size.dp)
}

/** DING 发送面板：明确告诉用户这是会响铃的强提醒，避免误触打扰全员；发送中/已发送禁止重复点击。 */
@Composable
private fun DingSheet(
    value: String,
    onValueChange: (String) -> Unit,
    sending: Boolean,
    sent: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSend: () -> Unit,
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    val locked = sending || sent
    WeSheet(onDismiss = onDismiss, title = if (zh) "DING 强提醒" else "DING") {
        WeText(
            text = if (zh) {
                "对方手机会以闹钟音量语音播报、强振动并全屏弹出提醒，直到处理。请只在真正紧急时使用。"
            } else {
                "The recipient's phone reads it aloud at alarm volume, vibrates and shows a full-screen alert until handled. Use only for urgent matters."
            },
            style = WeTheme.type.caption1,
            color = colors.ink2,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(WeRadius.r12))
                .background(colors.surface)
                .border(1.dp, colors.line, RoundedCornerShape(WeRadius.r12))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (value.isEmpty()) {
                WeText(
                    text = if (zh) "DING 内容" else "Message",
                    style = WeTheme.type.body,
                    color = colors.ink3,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = !locked,
                textStyle = WeTheme.type.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surfaceSunken)
                    .pressable(enabled = !sending, onClick = onDismiss, scaleDown = 0.96f),
                contentAlignment = Alignment.Center,
            ) {
                WeText(text = if (zh) "取消" else "Cancel", style = WeTheme.type.body, color = colors.ink2)
            }
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(
                        when {
                            sent -> colors.accentSoft
                            sending -> colors.header.copy(alpha = 0.55f)
                            else -> colors.header
                        },
                    )
                    .pressable(enabled = !locked, onClick = onSend, scaleDown = 0.96f),
                contentAlignment = Alignment.Center,
            ) {
                WeText(
                    text = when {
                        sent -> if (zh) "已经发送" else "Sent"
                        sending -> if (zh) "发送中…" else "Sending…"
                        else -> if (zh) "发送 DING" else "Send DING"
                    },
                    style = WeTheme.type.body,
                    color = if (sent) colors.accent else colors.headerInk,
                )
            }
        }
        if (sent) {
            WeText(
                text = if (zh) "已经发送，对方会收到强提醒。" else "Sent. The recipient will be alerted.",
                style = WeTheme.type.caption1,
                color = colors.accent,
                modifier = Modifier.padding(top = 10.dp),
            )
        } else if (error != null) {
            WeText(
                text = error,
                style = WeTheme.type.caption1,
                color = colors.danger,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** 本人消息的已读状态：单聊「未读/已读」，群聊「已读 x · 未读 y / 全部已读」。 */
private fun receiptLabel(message: WeMessage, zh: Boolean): String? {
    if (message.state != MessageState.Sent) return null
    return if (message.recipientCount > 1) {
        val unread = (message.recipientCount - message.readCount).coerceAtLeast(0)
        when {
            message.isRead || unread == 0 -> if (zh) "全部已读" else "All read"
            message.readCount > 0 -> if (zh) "已读 ${message.readCount} · 未读 $unread" else "${message.readCount} read · $unread unread"
            else -> if (zh) "已读 0 · 未读 $unread" else "0 read · $unread unread"
        }
    } else {
        if (message.isRead || message.readCount > 0) (if (zh) "已读" else "Read") else (if (zh) "未读" else "Unread")
    }
}

@Composable
private fun DaySeparator(label: String) {
    val colors = WeTheme.colors
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        WeText(
            text = label,
            style = WeTheme.type.caption2,
            color = colors.ink3,
            modifier = Modifier
                .clip(CircleShape)
                .background(colors.surfaceSunken)
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * 视频气泡：外层直接展示视频封面（优先消息自带缩略图，其次封面缓存/静默抽帧），
 * 叠加渐变、播放按钮、视频角标与时长；点击进入全屏播放器。
 */
@Composable
private fun VideoBubble(
    message: WeMessage,
    mine: Boolean,
    zh: Boolean,
    selecting: Boolean,
    loadCover: suspend (WeMessage) -> ImageBitmap?,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    val cover by produceState<ImageBitmap?>(
        initialValue = null,
        message.mediaUrl,
        message.meta?.str("thumb"),
        message.localPath,
    ) {
        value = runCatching { loadCover(message) }.getOrNull()
    }
    val duration = message.duration ?: message.meta?.int("duration")
    val metaRatio = remember(message.id) { messageMediaRatio(message) }
    val mediaRatio = cover?.let { it.width.toFloat() / it.height.toFloat().coerceAtLeast(1f) }
        ?: metaRatio
        ?: (16f / 9f)
    val (bubbleWidth, bubbleHeight) = mediaBubbleSize(mediaRatio, maxWidth = 220.dp, maxHeight = 300.dp)
    Box(
        Modifier
            .width(bubbleWidth)
            .height(bubbleHeight)
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(if (mine) colors.headerInk.copy(alpha = 0.12f) else colors.surfaceSunken)
            .then(
                if (selecting) Modifier else Modifier.pressable(onClick = onClick, scaleDown = 0.985f),
            ),
    ) {
        val bitmap = cover
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = message.fileName ?: if (zh) "视频" else "Video",
                contentScale = ContentScale.Fit,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                if (mine) colors.header.copy(alpha = 0.55f) else colors.surfaceSunken,
                                if (mine) colors.headerInk.copy(alpha = 0.22f) else colors.line.copy(alpha = 0.55f),
                            ),
                        ),
                    ),
            )
        }
        // 底部压暗，保证角标与时长清晰
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.48f)))),
        )
        // 中央播放按钮
        Box(
            Modifier
                .align(Alignment.Center)
                .size(46.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.42f))
                .border(1.dp, Color.White.copy(alpha = 0.48f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            WeIcon(
                WeIcons.Play,
                contentDescription = if (zh) "播放" else "Play",
                size = 20.dp,
                tint = Color.White,
            )
        }
        // 左上角视频角标
        Row(
            Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.36f))
                .padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WeIcon(WeIcons.Video, contentDescription = null, size = 11.dp, tint = Color.White)
            Spacer(Modifier.width(4.dp))
            WeText(
                text = if (zh) "视频" else "Video",
                style = WeTheme.type.caption2,
                color = Color.White,
            )
        }
        if (duration != null && duration > 0) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.56f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                WeText(
                    text = formatVideoDuration(duration),
                    style = WeTheme.type.caption2,
                    color = Color.White,
                )
            }
        }
    }
}

private fun formatVideoDuration(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return "%d:%02d".format(safe / 60, safe % 60)
}

/**
 * 媒体气泡尺寸：按图片/视频真实宽高比计算展示区域，限制最大与最小尺寸，
 * 气泡随媒体比例拉伸/收缩，配合 ContentScale.Fit 保证内容完整预览不裁切。
 */
private fun mediaBubbleSize(
    ratio: Float,
    maxWidth: Dp = 220.dp,
    maxHeight: Dp = 300.dp,
): Pair<Dp, Dp> {
    val safeRatio = ratio.coerceIn(0.32f, 3.2f)
    val minWidth = 96.dp
    val minHeight = 96.dp
    var width = maxWidth
    var height = width / safeRatio
    if (height > maxHeight) {
        height = maxHeight
        width = height * safeRatio
    }
    if (width < minWidth) {
        width = minWidth
        height = width / safeRatio
    }
    if (height < minHeight) {
        height = minHeight
        width = height * safeRatio
    }
    if (width > maxWidth) {
        val scale = maxWidth.value / width.value
        width = maxWidth
        height *= scale
    }
    if (height > maxHeight) {
        val scale = maxHeight.value / height.value
        height = maxHeight
        width *= scale
    }
    return width to height
}

private fun messageMediaRatio(message: WeMessage): Float? {
    val w = message.meta?.str("width")?.toFloatOrNull()
    val h = message.meta?.str("height")?.toFloatOrNull()
    return if (w != null && h != null && w > 0f && h > 0f) w / h else null
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: WeMessage,
    mine: Boolean,
    myUserId: String = "",
    senderName: String = "",
    replyTarget: WeMessage? = null,
    replyTargetName: String = "",
    mentionMe: Boolean = false,
    avatar: String?,
    translation: String?,
    translating: Boolean = false,
    transcribing: Boolean = false,
    highlighted: Boolean,
    voicePlaying: Boolean,
    selecting: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: () -> Unit = {},
    onOpenRecord: () -> Unit = {},
    onToggleVoice: () -> Unit,
    onJumpToReply: () -> Unit,
    onLongPress: () -> Unit,
    /** 未接来电卡片：点击「消息回复」聚焦输入框。 */
    onReplyFromCard: () -> Unit = {},
    /** 未接来电卡片：点击「回电」，参数为 audio / video。 */
    onCallBack: (String) -> Unit = {},
    onOpenAvatar: () -> Unit = {},
    onRetry: () -> Unit,
    onOpenMedia: () -> Unit,
    onOpenLink: (String) -> Unit = {},
    /** 点击接收方阅后即焚消息气泡：一次性查看正文。 */
    onOpenBurn: () -> Unit = {},
    loadVideoCover: suspend (WeMessage) -> ImageBitmap? = { null },
) {
    val colors = WeTheme.colors
    val strings = LocalStrings.current
    val zh = strings === ZhStrings
    // AI 助手消息：支持 Markdown 深度渲染，气泡适当加宽以便展示表格/代码块
    val isAiMessage = message.senderId == "bot" || message.meta?.bool("ai") == true
    // 流式临时气泡（thinking/streaming）：隐藏时间与已读，改为思考/生成动画
    val isStreamingBubble = message.meta?.bool("streaming") == true
    // 图片消息：优先使用消息携带的宽高，其次等待图片解码后回传真实宽高，实现气泡按比例自适应。
    val metaMediaRatio = remember(message.id) { messageMediaRatio(message) }
    var loadedImageRatio by remember(message.id) { mutableStateOf<Float?>(null) }

    if (message.recalled) {
        val who = senderName.ifBlank { if (zh) "对方" else "Someone" }
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            WeText(
                text = if (mine) {
                    if (zh) "你撤回了一个消息" else "You recalled a message"
                } else {
                    if (zh) "$who 撤回了一个消息" else "$who recalled a message"
                },
                style = WeTheme.type.caption2,
                color = colors.ink3,
            )
        }
        return
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .then(
                if (selecting) {
                    Modifier
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .pressable(onClick = onToggleSelect, haptic = WeHaptic.Selection)
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) {
            SelectionMark(selected = selected)
            Spacer(Modifier.width(8.dp))
        }
        Row(
            Modifier.weight(1f),
            horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Top,
        ) {
        if (!mine) {
            ChatAvatar(
                name = senderName.ifBlank { if (zh) "对方" else "Member" },
                url = avatar,
                enabled = !selecting && !isAiMessage,
                onClick = onOpenAvatar,
                ai = isAiMessage,
            )
            Spacer(Modifier.width(8.dp))
        }
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .then(Modifier.fillMaxWidth(if (isAiMessage) 0.88f else 0.78f)),
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        ) {
            if (!mine) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 2.dp, bottom = 3.dp),
                ) {
                    WeText(
                        text = senderName,
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                    )
                    if (isAiMessage) {
                        Spacer(Modifier.width(5.dp))
                        AiBadge()
                    }
                    if (mentionMe) {
                        Spacer(Modifier.width(5.dp))
                        Box(
                            Modifier
                                .clip(CircleShape)
                                .background(colors.sand),
                        ) {
                            WeText(
                                text = if (message.mentionAll && !message.mentions.contains(myUserId)) {
                                    if (zh) "@所有人" else "@all"
                                } else {
                                    if (zh) "有人@我" else "@me"
                                },
                                style = WeTheme.type.caption2,
                                color = colors.header,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
            val shape = RoundedCornerShape(
                topStart = WeRadius.r12,
                topEnd = WeRadius.r12,
                bottomStart = if (mine) WeRadius.r12 else WeRadius.r8,
                bottomEnd = if (mine) WeRadius.r8 else WeRadius.r12,
            )
            // 引用跳转定位高亮：底色提亮 + 呼吸脉冲描边 + 轻微缩放，3.8 秒后渐隐，两侧气泡都清晰可见
            val highlightAmount by animateFloatAsState(
                targetValue = if (highlighted) 1f else 0f,
                animationSpec = tween(
                    durationMillis = if (highlighted) 200 else 460,
                    easing = FastOutSlowInEasing,
                ),
                label = "messageHighlightAmount",
            )
            val highlightPulse = rememberHighlightPulse(highlighted)
            val baseBubble = if (mine) colors.header else colors.surface
            val bubbleColor = if (highlightAmount > 0.001f) {
                lerp(baseBubble, colors.sand, (if (mine) 0.22f else 0.30f) * highlightAmount)
            } else {
                baseBubble
            }
            val highlightStroke = if (mine) colors.sand else colors.accent
            Box(
                Modifier
                    .graphicsLayer {
                        val s = 1f + 0.022f * highlightAmount * (0.35f + 0.65f * highlightPulse)
                        scaleX = s
                        scaleY = s
                    }
                    .clip(shape)
                    .background(bubbleColor)
                    .then(
                        when {
                            highlightAmount > 0.01f -> Modifier.border(
                                width = 2.dp + 1.6.dp * highlightPulse * highlightAmount,
                                color = highlightStroke.copy(alpha = 0.72f + 0.28f * highlightPulse),
                                shape = shape,
                            )
                            mentionMe -> Modifier.border(1.5.dp, colors.sand, shape)
                            mine -> Modifier
                            else -> Modifier.border(1.dp, colors.line, RoundedCornerShape(WeRadius.r12))
                        },
                    )
                    // 整条气泡统一走 Initial 阶段长按检测：图片/视频/链接/文件/卡片等内部可点元素不会再吞掉长按
                    .weLongPress(
                        enabled = !selecting,
                        haptic = WeHaptic.DoubleTick,
                        onLongPress = onLongPress,
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Column {
                    // 引用/回复预览：文本、图片、文件、语音、视频、卡片与加密消息统一展示在气泡顶部
                    if (message.replyToId != null || replyTarget != null || !message.replyPreview.isNullOrBlank()) {
                        val quotedName = replyTargetName.ifBlank { replyTarget?.senderName.orEmpty() }
                        val quotedPreview = replyTarget?.quotePreview
                            ?: message.replyPreview?.takeIf { it.isNotBlank() }
                            ?: (if (zh) "引用的消息" else "Quoted message")
                        ReplyQuote(
                            senderName = quotedName,
                            preview = quotedPreview,
                            mine = mine,
                            enabled = !selecting,
                            onClick = onJumpToReply,
                        )
                    }
                    if (message.type == "card") {
                        val meta = message.meta
                        val cardType = meta?.str("cardType")
                        val isLink = cardType == "link"
                        val isRecord = cardType == "chat_record"
                        val isMissedCall = cardType == "missed_call"
                        if (isMissedCall && meta != null) {
                            MissedCallCard(
                                meta = meta,
                                mine = mine,
                                zh = zh,
                                senderName = senderName,
                                enabled = !selecting,
                                onCallBack = { onCallBack(meta.str("mode") ?: "audio") },
                                onReplyMessage = onReplyFromCard,
                            )
                        } else if (isLink && meta != null) {
                            LinkCard(
                                meta = meta,
                                mine = mine,
                                zh = zh,
                                enabled = !selecting,
                                onClick = {
                                    val url = meta.str("url")
                                    if (!url.isNullOrBlank()) onOpenLink(url)
                                },
                            )
                        } else {
                            val title = meta?.str("title")?.takeIf { it.isNotBlank() }
                                ?: if (isRecord) (if (zh) "聊天记录" else "Chat history") else (if (zh) "卡片消息" else "Card")
                            val desc = meta?.str("desc").orEmpty()
                            val count = meta?.int("count") ?: 0
                            Column(
                                Modifier
                                    .width(230.dp)
                                    .clip(RoundedCornerShape(WeRadius.r8))
                                    .background(if (mine) colors.headerInk.copy(alpha = 0.10f) else colors.surfaceSunken)
                                    .then(if (isRecord) Modifier.pressable(enabled = !selecting, onClick = onOpenRecord, scaleDown = 0.97f) else Modifier)
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    WeIcon(
                                        WeIcons.File,
                                        contentDescription = null,
                                        size = 16.dp,
                                        tint = if (mine) colors.headerInk else colors.accent,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    WeText(
                                        text = title,
                                        style = WeTheme.type.subhead,
                                        color = if (mine) colors.headerInk else colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (desc.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    WeText(
                                        text = desc,
                                        style = WeTheme.type.caption1,
                                        color = if (mine) colors.headerInk.copy(alpha = 0.75f) else colors.ink2,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (isRecord) {
                                    Spacer(Modifier.height(6.dp))
                                    WeText(
                                        text = if (zh) {
                                            "聊天记录" + (if (count > 0) " · $count 条" else "") + " · 点击查看"
                                        } else {
                                            "Chat history" + (if (count > 0) " · $count messages" else "") + " · Tap to view"
                                        },
                                        style = WeTheme.type.caption2,
                                        color = if (mine) colors.headerInk.copy(alpha = 0.65f) else colors.ink3,
                                    )
                                }
                            }
                        }
                    } else if (message.e2eEncrypted) {
                        val plain = message.plaintext
                        if (plain != null) {
                            WeText(
                                text = plain,
                                style = WeTheme.type.body,
                                color = if (mine) colors.headerInk else colors.ink,
                            )
                            LinkUtils.extractFirstUrl(plain)?.let { url ->
                                LinkChip(
                                    url = url,
                                    mine = mine,
                                    zh = zh,
                                    enabled = !selecting,
                                    onClick = { onOpenLink(url) },
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            WeText(
                                text = if (zh) "端到端加密 · 本机解密" else "End-to-end encrypted",
                                style = WeTheme.type.caption2,
                                color = if (mine) colors.headerInk.copy(alpha = 0.55f) else colors.ink3,
                            )
                        } else {
                            WeText(
                                text = if (message.e2eFailed) {
                                    if (zh) {
                                        "无法解密 · 密钥不匹配\n在已登录的其他设备上打开本会话可自动补齐密钥"
                                    } else {
                                        "Can't decrypt: key mismatch.\nOpen this chat on another signed-in device to sync the key."
                                    }
                                } else {
                                    if (zh) "正在解密…" else "Decrypting…"
                                },
                                style = WeTheme.type.subhead,
                                color = if (mine) colors.headerInk.copy(alpha = 0.75f) else colors.ink2,
                            )
                        }
                    } else if (message.type == "image" && message.mediaUrl != null) {
                        val ratio = metaMediaRatio ?: loadedImageRatio ?: 1.45f
                        val (bubbleWidth, bubbleHeight) = mediaBubbleSize(ratio, maxWidth = 220.dp, maxHeight = 300.dp)
                        WeAsyncImage(
                            url = message.mediaUrl,
                            contentDescription = message.fileName,
                            contentScale = ContentScale.Fit,
                            fallbackColor = if (mine) colors.headerInk.copy(alpha = 0.12f) else colors.surfaceSunken,
                            onIntrinsicSize = { w, h ->
                                if (w > 0 && h > 0) {
                                    val next = w.toFloat() / h.toFloat()
                                    if (loadedImageRatio == null || kotlin.math.abs((loadedImageRatio ?: 0f) - next) > 0.001f) {
                                        loadedImageRatio = next
                                    }
                                }
                            },
                            modifier = Modifier
                                .width(bubbleWidth)
                                .height(bubbleHeight)
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .pressable(enabled = !selecting, onClick = onOpenMedia, scaleDown = 0.97f),
                        )
                    } else if (message.type == "video" && message.mediaUrl != null) {
                        VideoBubble(
                            message = message,
                            mine = mine,
                            zh = zh,
                            selecting = selecting,
                            loadCover = loadVideoCover,
                            onClick = onOpenMedia,
                        )
                    } else if (message.type == "file") {
                        // 语音文件按「文件」处理：点开预览/外部应用，不与语音消息混在一起
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .background(if (mine) colors.headerInk.copy(alpha = 0.10f) else colors.surfaceSunken)
                                .pressable(enabled = !selecting, onClick = onOpenMedia, scaleDown = 0.96f)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WeIcon(
                                WeIcons.File,
                                contentDescription = null,
                                size = 18.dp,
                                tint = if (mine) colors.headerInk else colors.ink2,
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                WeText(
                                    text = message.fileName ?: if (zh) "附件" else "Attachment",
                                    style = WeTheme.type.subhead,
                                    color = if (mine) colors.headerInk else colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                WeText(
                                    text = if (zh) "点击预览 / 打开" else "Tap to preview",
                                    style = WeTheme.type.caption2,
                                    color = if (mine) colors.headerInk.copy(alpha = 0.6f) else colors.ink3,
                                )
                            }
                        }
                    } else if (message.type == "voice") {
                        // 语音消息：气泡内直接播放，不再跳到新页面
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .background(if (mine) colors.headerInk.copy(alpha = 0.10f) else colors.surfaceSunken)
                                .pressable(
                                    enabled = !selecting,
                                    onClick = onToggleVoice,
                                    scaleDown = 0.98f,
                                )
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WeIcon(
                                WeIcons.Horn,
                                contentDescription = null,
                                size = 16.dp,
                                tint = if (voicePlaying) (if (mine) colors.headerInk else colors.accent) else if (mine) colors.headerInk else colors.ink2,
                            )
                            Spacer(Modifier.width(8.dp))
                            WeText(
                                text = "${message.duration ?: 0}″  " + when {
                                    voicePlaying -> if (zh) "播放中…" else "Playing…"
                                    else -> if (zh) "点击播放" else "Play"
                                },
                                style = WeTheme.type.subhead,
                                color = if (mine) colors.headerInk else colors.ink,
                            )
                        }
                        // 语音转文字：识别中显示骨架占位，完成后在气泡内展示识别文本
                        if (transcribing) {
                            Spacer(Modifier.height(6.dp))
                            BubbleLoadingBox(
                                mine = mine,
                                label = if (zh) "正在转文字…" else "Transcribing…",
                            )
                        } else if (!message.transcript.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            TranscriptBox(
                                mine = mine,
                                text = message.transcript.orEmpty(),
                                label = if (zh) "语音转文字" else "Transcript",
                            )
                        }
                    } else if (message.meta?.bool("ding") == true || message.content.startsWith("【DING】")) {
                        // DING 强提醒消息：收发双方统一展示酒红鎏金紧急卡片（更紧急、高级、重要）
                        DingMessageCard(
                            text = message.content.removePrefix("【DING】").trim().ifBlank { message.content.trim() },
                            mine = mine,
                            zh = zh,
                        )
                    } else if (message.burnAfterRead) {
                        BurnMessageBubble(
                            message = message,
                            mine = mine,
                            zh = zh,
                            enabled = !selecting,
                            onClick = onOpenBurn,
                        )
                    } else if (isAiMessage) {
                        if (isStreamingBubble && message.content.isEmpty()) {
                            // 已发送、等待模型首 token：思考动画占位气泡
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AiThinkingDots(
                                    color = if (mine) colors.headerInk else colors.ink2,
                                    dotSize = 5.dp,
                                )
                                Spacer(Modifier.width(8.dp))
                                WeText(
                                    text = if (zh) "正在思考…" else "Thinking…",
                                    style = WeTheme.type.subhead,
                                    color = if (mine) colors.headerInk else colors.ink2,
                                )
                            }
                        } else {
                            // AI 输出深度 Markdown 适配：标题/列表/表格/代码块/引用/链接等
                            MarkdownText(
                                markdown = message.content,
                                textColor = if (mine) colors.headerInk else colors.ink,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (isStreamingBubble) {
                                // 流式生成中：尾部闪烁光标 + 动态三点，明确表达仍在输出
                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AiThinkingDots(
                                        color = if (mine) colors.headerInk.copy(alpha = 0.7f) else colors.accent.copy(alpha = 0.85f),
                                        dotSize = 4.dp,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    WeText(
                                        text = if (zh) "正在生成…" else "Generating…",
                                        style = WeTheme.type.caption2,
                                        color = if (mine) colors.headerInk.copy(alpha = 0.62f) else colors.ink3,
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    AiTypingCursor(
                                        color = if (mine) colors.headerInk.copy(alpha = 0.7f) else colors.accent,
                                    )
                                }
                            }
                        }
                    } else {
                        WeText(
                            text = message.content,
                            style = WeTheme.type.body,
                            color = if (mine) colors.headerInk else colors.ink,
                        )
                        // 文本消息兜底：历史消息/预览失败退回文本时，链接仍可一键在 App 内打开
                        LinkUtils.extractFirstUrl(message.content)?.let { url ->
                            LinkChip(
                                url = url,
                                mine = mine,
                                zh = zh,
                                enabled = !selecting,
                                onClick = { onOpenLink(url) },
                            )
                        }
                    }
                    if (translating) {
                        Spacer(Modifier.height(6.dp))
                        BubbleLoadingBox(
                            mine = mine,
                            label = if (zh) "正在翻译…" else "Translating…",
                        )
                    } else if (!translation.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Column(
                            Modifier
                                .clip(RoundedCornerShape(WeRadius.r8))
                                .background(
                                    if (mine) colors.headerInk.copy(alpha = 0.10f) else colors.surfaceSunken,
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            WeText(
                                text = if (zh) "译文" else "Translation",
                                style = WeTheme.type.caption2,
                                color = if (mine) colors.headerInk.copy(alpha = 0.6f) else colors.ink3,
                            )
                            Spacer(Modifier.height(2.dp))
                            WeText(
                                text = translation,
                                style = WeTheme.type.subhead,
                                color = if (mine) colors.headerInk else colors.ink,
                            )
                        }
                    }
                    if (!isStreamingBubble) {
                        Spacer(Modifier.height(3.dp))
                        val timeColor = if (mine) colors.headerInk.copy(alpha = 0.55f) else colors.ink3
                        Row(
                            modifier = Modifier.align(Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            WeText(
                                text = TimeFormat.time(message.createdAt),
                                style = WeTheme.type.caption2,
                                color = timeColor,
                            )
                            if (mine) {
                                receiptLabel(message, zh)?.let { receipt ->
                                    Spacer(Modifier.width(5.dp))
                                    WeText(
                                        text = "· $receipt",
                                        style = WeTheme.type.caption2,
                                        color = timeColor,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // 发送体验：消息气泡先按“已发送成功”呈现，不立即显示加载符号；
            // 仅当仍在发送中（超过短暂宽限）或失败重试/等待网络时，才在气泡旁显示小加载环。
            if (mine && (message.state == MessageState.Sending || message.state == MessageState.Failed)) {
                var showPendingSpinner by remember(message.id, message.state) {
                    mutableStateOf(message.state == MessageState.Failed)
                }
                LaunchedEffect(message.id, message.state) {
                    if (message.state == MessageState.Sending) {
                        delay(1_200)
                        showPendingSpinner = true
                    } else {
                        showPendingSpinner = message.state == MessageState.Failed
                    }
                }
                if (showPendingSpinner) {
                    Box(
                        Modifier
                            .align(Alignment.End)
                            .padding(top = 4.dp)
                            .then(
                                if (message.state == MessageState.Failed) {
                                    Modifier.pressable(onClick = onRetry, scaleDown = 0.9f)
                                } else {
                                    Modifier
                                },
                            )
                            .padding(2.dp),
                    ) {
                        WeSpinner(size = 12.dp, color = colors.ink3, stroke = 1.5.dp)
                    }
                }
            }
        }
        if (mine) {
            Spacer(Modifier.width(8.dp))
            ChatAvatar(
                name = senderName.ifBlank { if (zh) "我" else "Me" },
                url = avatar,
                enabled = !selecting,
                onClick = onOpenAvatar,
            )
        }
        }
    }
}

/** 气泡内的引用预览块：展示被引用的原文/图片/文件摘要，点击跳转并高亮原消息。 */
@Composable
private fun ReplyQuote(
    senderName: String,
    preview: String,
    mine: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    Row(
        Modifier
            .padding(bottom = 5.dp)
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(if (mine) colors.headerInk.copy(alpha = 0.10f) else colors.surfaceSunken)
            .pressable(enabled = enabled, onClick = onClick, scaleDown = 0.96f)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(2.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(if (mine) colors.sand else colors.accent),
        )
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            WeText(
                text = senderName.takeIf { it.isNotBlank() }?.let {
                    if (zh) "回复 $it" else "Reply to $it"
                } ?: if (zh) "引用消息" else "Quoted message",
                style = WeTheme.type.caption2,
                color = if (mine) colors.headerInk.copy(alpha = 0.72f) else colors.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            WeText(
                text = preview,
                style = WeTheme.type.caption1,
                color = if (mine) colors.headerInk.copy(alpha = 0.92f) else colors.ink2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(4.dp))
        WeIcon(
            WeIcons.ChevronRight,
            contentDescription = null,
            size = 11.dp,
            tint = if (mine) colors.headerInk.copy(alpha = 0.55f) else colors.ink3,
        )
    }
}

/** DING 消息卡片（收发双方统一）：酒红鎏金紧急卡片 + 呼吸描边 + 紧急标签 + 响铃徽章。 */
@Composable
private fun DingMessageCard(text: String, mine: Boolean, zh: Boolean) {
    val gold = Color(0xFFE8C27A)
    val goldInk = Color(0xFF3A1A12)
    val ivory = Color(0xFFFAF3E6)
    val muted = Color(0xFFD9BE8A)
    val pulse by rememberInfiniteTransition(label = "dingCardPulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 950), repeatMode = RepeatMode.Reverse),
        label = "dingCardGlow",
    )
    val shape = RoundedCornerShape(WeRadius.r12)
    Column(
        Modifier
            .width(250.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF3D141B), Color(0xFF200B10))))
            .border(
                width = (1.3f + 0.9f * pulse).dp,
                color = gold.copy(alpha = 0.68f + 0.32f * pulse),
                shape = shape,
            )
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(38.dp)
                        .graphicsLayer {
                            scaleX = 1f + 0.10f * pulse
                            scaleY = 1f + 0.10f * pulse
                            alpha = 0.22f * (1f - pulse * 0.5f)
                        }
                        .clip(CircleShape)
                        .background(gold),
                )
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xFFFFE3AC), gold))),
                    contentAlignment = Alignment.Center,
                ) {
                    WeIcon(WeIcons.Ding, contentDescription = null, size = 16.dp, tint = goldInk)
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                WeText(
                    text = if (zh) "DING 强提醒" else "DING Priority",
                    style = WeTheme.type.headline.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                    color = Color(0xFFF7E7C6),
                    maxLines = 1,
                )
                WeText(
                    text = if (zh) "重要消息 · 请立即查看" else "Important · Review now",
                    style = WeTheme.type.caption2.copy(letterSpacing = 0.3.sp),
                    color = gold.copy(alpha = 0.92f),
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFC2363F))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                WeText(
                    text = if (zh) "紧急" else "URGENT",
                    style = WeTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(gold.copy(alpha = 0.26f)))
        Spacer(Modifier.height(9.dp))
        WeText(
            text = text,
            style = WeTheme.type.body.copy(fontWeight = FontWeight.Medium, lineHeight = 22.sp),
            color = ivory,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeIcon(WeIcons.Shield, contentDescription = null, size = 11.dp, tint = muted)
            Spacer(Modifier.width(4.dp))
            WeText(
                text = if (mine) {
                    if (zh) "已发送 · 强提醒已送达对方" else "Sent · strong alert delivered"
                } else {
                    if (zh) "请及时打开内部加密办公系统查看" else "Open the internal encrypted workspace"
                },
                style = WeTheme.type.caption2,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** 定位高亮呼吸脉冲（仅在命中高亮时启动动画，普通气泡零额外开销）。 */
@Composable
private fun rememberHighlightPulse(active: Boolean): Float {
    if (!active) return 0f
    val transition = rememberInfiniteTransition(label = "messageHighlightPulse")
    val value by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 760, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "messageHighlightPulseValue",
    )
    return value
}

/**
 * 未接来电卡片：呼出 90 秒无人接听或对方不在线时由主叫方自动发送到会话。
 * - 被叫方（!mine）：展示未接来电原因，并提供「回电」与「消息回复」两个入口；
 * - 主叫方（mine）：展示提醒已发送状态。
 */
@Composable
private fun MissedCallCard(
    meta: JsonObject,
    mine: Boolean,
    zh: Boolean,
    senderName: String,
    enabled: Boolean,
    onCallBack: () -> Unit,
    onReplyMessage: () -> Unit,
) {
    val colors = WeTheme.colors
    val mode = meta.str("mode") ?: "audio"
    val isVideo = mode == "video"
    val offline = (meta.str("reason") ?: "timeout") == "offline"
    val callerName = meta.str("callerName")?.takeIf { it.isNotBlank() } ?: senderName.ifBlank { if (zh) "对方" else "Colleague" }
    val ink = if (mine) colors.headerInk else colors.ink
    val subInk = if (mine) colors.headerInk.copy(alpha = 0.76f) else colors.ink2
    val actionInk = if (mine) colors.headerInk else colors.accent
    val cardShape = RoundedCornerShape(WeRadius.r12)
    Column(
        Modifier
            .width(248.dp)
            .clip(cardShape)
            .background(if (mine) colors.headerInk.copy(alpha = 0.10f) else colors.surface)
            .border(1.dp, if (mine) colors.headerInk.copy(alpha = 0.18f) else colors.line, cardShape)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (mine) colors.headerInk.copy(alpha = 0.16f) else colors.danger.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                WeIcon(
                    icon = if (isVideo) WeIcons.Video else WeIcons.Phone,
                    contentDescription = null,
                    size = 16.dp,
                    tint = if (mine) colors.headerInk else colors.danger,
                )
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                WeText(
                    text = if (mine) {
                        if (zh) "未接来电提醒已发送" else "Missed-call reminder sent"
                    } else {
                        if (zh) "未接来电" else "Missed call"
                    },
                    style = WeTheme.type.subhead,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                WeText(
                    text = when {
                        mine -> if (zh) {
                            "${if (isVideo) "视频" else "语音"}通话未接通，已提醒对方回电或回复消息"
                        } else {
                            "No answer. Reminded them to call back or reply."
                        }
                        else -> if (zh) {
                            "$callerName 的${if (isVideo) "视频" else "语音"}通话" +
                                if (offline) "（呼叫时你不在线）" else "（无人接听）"
                        } else {
                            "${if (isVideo) "Video" else "Voice"} call from $callerName" +
                                if (offline) " (you were offline)" else " (no answer)"
                        }
                    },
                    style = WeTheme.type.caption2,
                    color = subInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!mine) {
            Spacer(Modifier.height(9.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .background(colors.header)
                        .pressable(enabled = enabled, onClick = onCallBack, scaleDown = 0.96f),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeIcon(
                        icon = if (isVideo) WeIcons.Video else WeIcons.Phone,
                        contentDescription = null,
                        size = 14.dp,
                        tint = colors.headerInk,
                    )
                    Spacer(Modifier.width(5.dp))
                    WeText(
                        text = if (zh) "回电" else "Call back",
                        style = WeTheme.type.caption1,
                        color = colors.headerInk,
                        maxLines = 1,
                    )
                }
                Row(
                    Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .background(colors.headerInk.copy(alpha = 0.05f))
                        .border(1.dp, colors.line, RoundedCornerShape(WeRadius.r10))
                        .pressable(enabled = enabled, onClick = onReplyMessage, scaleDown = 0.96f),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeIcon(WeIcons.Chat, contentDescription = null, size = 14.dp, tint = actionInk)
                    Spacer(Modifier.width(5.dp))
                    WeText(
                        text = if (zh) "消息回复" else "Reply",
                        style = WeTheme.type.caption1,
                        color = actionInk,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 链接卡片顶部的认证标识小胶囊（官方认证 / 权威认证）。 */
@Composable
private fun VerifyPill(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    background: Color,
    foreground: Color,
) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(background)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeIcon(icon, contentDescription = null, size = 11.dp, tint = foreground)
        Spacer(Modifier.width(3.dp))
        WeText(text = text, style = WeTheme.type.caption2, color = foreground, maxLines = 1)
    }
}

/**
 * 链接解析卡片：顶部认证栏（官方认证 / 权威认证）+ 预览图 + 标题/描述 + 站点来源。
 * 点击直接在 App 内打开网页。
 */
@Composable
private fun LinkCard(
    meta: JsonObject,
    mine: Boolean,
    zh: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    val verified = meta.bool("verified") == true
    val authority = meta.bool("authority") == true
    val title = meta.str("title")?.takeIf { it.isNotBlank() }
        ?: meta.str("host")?.takeIf { it.isNotBlank() }
        ?: if (zh) "网页链接" else "Web link"
    val desc = meta.str("desc").orEmpty()
    val host = meta.str("host").orEmpty().ifBlank { LinkUtils.hostOf(meta.str("url").orEmpty()) }
    val siteName = meta.str("siteName")?.takeIf { it.isNotBlank() } ?: host
    val organization = meta.str("organization").orEmpty()
    val footerSite = organization.ifBlank { siteName }
    val image = meta.str("image")
    val favicon = meta.str("favicon")
    val ink = if (mine) colors.headerInk else colors.ink
    val subInk = if (mine) colors.headerInk.copy(alpha = 0.76f) else colors.ink2
    val faintInk = if (mine) colors.headerInk.copy(alpha = 0.62f) else colors.ink3
    val cardShape = RoundedCornerShape(WeRadius.r12)
    Column(
        Modifier
            .width(248.dp)
            .clip(cardShape)
            .background(if (mine) colors.headerInk.copy(alpha = 0.10f) else colors.surface)
            .border(1.dp, if (mine) colors.headerInk.copy(alpha = 0.18f) else colors.line, cardShape)
            .pressable(enabled = enabled, onClick = onClick, scaleDown = 0.97f),
    ) {
        // 顶部认证栏位：官方/权威认证标识固定显示在卡片最上方
        Row(
            Modifier
                .fillMaxWidth()
                .background(
                    if (verified) colors.sand.copy(alpha = if (mine) 0.26f else 0.22f)
                    else if (mine) colors.headerInk.copy(alpha = 0.06f) else colors.surfaceSunken,
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (verified) {
                if (authority) {
                    VerifyPill(
                        text = if (zh) "权威认证" else "Authority",
                        icon = WeIcons.Shield,
                        background = colors.sand,
                        foreground = colors.header,
                    )
                    Spacer(Modifier.width(5.dp))
                }
                VerifyPill(
                    text = if (zh) "官方认证" else "Official",
                    icon = WeIcons.Shield,
                    background = if (authority) colors.header.copy(alpha = 0.92f) else colors.header,
                    foreground = colors.headerInk,
                )
                if (organization.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    WeText(
                        text = organization,
                        style = WeTheme.type.caption2,
                        color = subInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                WeIcon(WeIcons.Globe, contentDescription = null, size = 12.dp, tint = faintInk)
                Spacer(Modifier.width(5.dp))
                WeText(
                    text = host.ifBlank { if (zh) "网页链接" else "Web link" },
                    style = WeTheme.type.caption2,
                    color = subInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        // 预览图：服务端通过 /api/link/image 代理，规避外站防盗链与明文图片
        if (!image.isNullOrBlank()) {
            WeAsyncImage(
                url = image,
                contentDescription = title,
                fallbackColor = if (mine) colors.headerInk.copy(alpha = 0.12f) else colors.surfaceSunken,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp),
            )
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(88.dp)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                colors.accent.copy(alpha = if (mine) 0.36f else 0.16f),
                                colors.sand.copy(alpha = if (mine) 0.30f else 0.24f),
                            ),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                WeIcon(
                    WeIcons.Globe,
                    contentDescription = null,
                    size = 30.dp,
                    tint = if (mine) colors.headerInk.copy(alpha = 0.86f) else colors.ink2,
                )
            }
        }
        Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            WeText(
                text = title,
                style = WeTheme.type.subhead,
                color = ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (desc.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                WeText(
                    text = desc,
                    style = WeTheme.type.caption1,
                    color = subInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(7.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!favicon.isNullOrBlank()) {
                    WeAsyncImage(
                        url = favicon,
                        contentDescription = null,
                        fallbackColor = Color.Transparent,
                        targetWidthPx = 72,
                        animatePlaceholder = false,
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape),
                    )
                } else {
                    WeIcon(
                        WeIcons.Globe,
                        contentDescription = null,
                        size = 12.dp,
                        tint = faintInk,
                    )
                }
                Spacer(Modifier.width(5.dp))
                WeText(
                    text = footerSite.ifBlank { host },
                    style = WeTheme.type.caption2,
                    color = faintInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(4.dp))
                WeText(
                    text = if (zh) "打开" else "Open",
                    style = WeTheme.type.caption2,
                    color = if (mine) colors.sand else colors.accent,
                    maxLines = 1,
                )
                WeIcon(
                    WeIcons.ChevronRight,
                    contentDescription = null,
                    size = 11.dp,
                    tint = if (mine) colors.sand else colors.accent,
                )
            }
        }
    }
}

/** 文本消息中的链接兜底入口：点击在 App 内打开。 */
@Composable
private fun LinkChip(
    url: String,
    mine: Boolean,
    zh: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    val host = LinkUtils.hostOf(url)
        .ifBlank { url.removePrefix("https://").removePrefix("http://").substringBefore("/") }
    Row(
        Modifier
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(if (mine) colors.headerInk.copy(alpha = 0.12f) else colors.surfaceSunken)
            .pressable(enabled = enabled, onClick = onClick, scaleDown = 0.97f)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeIcon(
            WeIcons.Link,
            contentDescription = null,
            size = 13.dp,
            tint = if (mine) colors.headerInk else colors.accent,
        )
        Spacer(Modifier.width(5.dp))
        WeText(
            text = host,
            style = WeTheme.type.caption1,
            color = if (mine) colors.headerInk else colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 168.dp),
        )
        Spacer(Modifier.width(5.dp))
        WeText(
            text = if (zh) "打开" else "Open",
            style = WeTheme.type.caption2,
            color = if (mine) colors.headerInk.copy(alpha = 0.78f) else colors.accent,
            maxLines = 1,
        )
    }
}

/** 聊天头像：我方与对方头像均可点击进入对应主页（选择消息模式下让位给整行多选）。 */
@Composable
private fun ChatAvatar(
    name: String,
    url: String?,
    enabled: Boolean,
    onClick: () -> Unit,
    ai: Boolean = false,
) {
    val zh = LocalStrings.current === ZhStrings
    Box(
        Modifier
            .clip(CircleShape)
            .pressable(enabled = enabled, role = Role.Button, onClick = onClick, scaleDown = 0.92f)
            .semantics {
                contentDescription = if (zh) "查看 $name 的主页" else "Open $name's profile"
            },
    ) {
        if (ai) {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                org.wepo2021.office.designsystem.material.WeOfficialLogo(size = 26.dp)
            }
        } else {
            WeAvatar(name = name, size = 30.dp, url = url)
        }
    }
}

@Composable
private fun ReplyPreview(message: WeMessage?, senderName: String, onClear: () -> Unit) {
    val colors = WeTheme.colors
    AnimatedVisibility(visible = message != null) {
        if (message == null) return@AnimatedVisibility
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.page)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .width(2.dp)
                    .height(28.dp)
                    .background(colors.sand),
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                WeText(
                    text = if (LocalStrings.current === ZhStrings) {
                        "回复 ${senderName.ifBlank { message.senderName }}"
                    } else {
                        "Replying to ${senderName.ifBlank { message.senderName }}"
                    },
                    style = WeTheme.type.caption2,
                    color = colors.ink3,
                )
                WeText(
                    text = message.quotePreview,
                    style = WeTheme.type.caption1,
                    color = colors.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            WeIconButton(label = "取消", onClick = onClear) {
                WeIcon(WeIcons.Close, contentDescription = null, size = 14.dp, tint = colors.ink3)
            }
        }
    }
}

/**
 * 输入栏宿主：draft / sending 在这个小组件作用域内读取，输入每个字符只重组输入栏本身，
 * 不会把整页聊天（包含长消息列表）一起重组。
 */
@Composable
private fun ChatInputBar(
    viewModel: ChatViewModel,
    conversation: WeConversation?,
    members: List<WeUser>,
    myUserId: String,
    isPlatformAdmin: Boolean,
    focusInputTick: Int = 0,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onPickVideo: () -> Unit,
    onVoiceCall: () -> Unit,
    onVideoCall: () -> Unit,
    canCall: Boolean,
    attaching: Boolean,
    recording: Boolean,
    onVoiceStart: () -> Unit,
    onVoiceRelease: (Boolean) -> Unit,
    textOnly: Boolean = false,
    onOpenAiConsent: () -> Unit = {},
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    val mentionEnabled = conversation?.isGroup == true
    val canMentionAll = mentionEnabled && conversation != null &&
        conversation.canManage(myUserId, isPlatformAdmin)
    val ownerId = conversation?.ownerId
    val adminIds = conversation?.adminIds.orEmpty()
    val mentionMembers = remember(members, myUserId, ownerId, adminIds) {
        members
            .filter { it.id.isNotBlank() && it.id != myUserId && it.id != "bot" }
            .sortedWith(
                compareBy<WeUser> {
                    when {
                        it.id == ownerId -> 0
                        adminIds.contains(it.id) -> 1
                        else -> 2
                    }
                }.thenBy { it.name },
            )
    }
    Column(Modifier.fillMaxWidth()) {
        val aiLocked = conversation?.isAi == true && viewModel.aiConsentAgreed != true
        if (aiLocked) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surface)
                    .border(1.dp, colors.sand.copy(alpha = 0.6f), RoundedCornerShape(WeRadius.r12))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AiBadge()
                    Spacer(Modifier.width(6.dp))
                    WeText(
                        text = if (zh) "使用维科 AI 前需同意条款并授权个人数据" else "Agree to terms before using AI",
                        style = WeTheme.type.subhead,
                        color = colors.ink,
                    )
                }
                Spacer(Modifier.height(5.dp))
                WeText(
                    text = if (viewModel.aiConsentAgreed == null) {
                        if (zh) "正在检查授权状态…" else "Checking authorization…"
                    } else {
                        if (zh) "请阅读 AI 助手条款，同意并授权你的个人数据（维科办公相关数据）后继续使用。" else "Please read and authorize your data to continue."
                    },
                    style = WeTheme.type.caption1,
                    color = colors.ink2,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                WeButton(
                    text = if (viewModel.aiConsentAgreed == null) {
                        if (zh) "请稍候…" else "Please wait…"
                    } else {
                        if (zh) "查看条款并同意授权" else "Review & agree"
                    },
                    onClick = {
                        if (viewModel.aiConsentAgreed == null) viewModel.refreshAiConsent() else onOpenAiConsent()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else if (conversation?.isAi == true) {
            val prompts = viewModel.quickPrompts
            val loadingPrompts = viewModel.quickPromptsLoading
            if (prompts.isNotEmpty() || loadingPrompts) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(WeRadius.r12))
                        .background(colors.surface)
                        .border(1.dp, colors.line, RoundedCornerShape(WeRadius.r12))
                        .padding(vertical = 7.dp),
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AiBadge()
                        Spacer(Modifier.width(6.dp))
                        WeText(
                            text = if (zh) "快捷指令 · 点击直接问 AI" else "Quick prompts · Tap to ask AI",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    if (prompts.isEmpty() && loadingPrompts) {
                        WeText(
                            text = if (zh) "正在为你生成个性化快捷指令…" else "Generating personalized prompts…",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    } else {
                        Row(
                            Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            prompts.forEach { prompt ->
                                Row(
                                    Modifier
                                        .clip(RoundedCornerShape(WeRadius.r16))
                                        .background(colors.accentSoft.copy(alpha = 0.75f))
                                        .border(1.dp, colors.sand.copy(alpha = 0.45f), RoundedCornerShape(WeRadius.r16))
                                        .pressable(onClick = { viewModel.sendPrompt(prompt) }, scaleDown = 0.96f)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    WeText(
                                        text = prompt,
                                        style = WeTheme.type.caption1,
                                        color = colors.ink,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!aiLocked) {
            InputBar(
                value = viewModel.draft,
                onValueChange = viewModel::onDraftChange,
                sending = viewModel.sending,
                focusInputTick = focusInputTick,
                onSend = { mentions, mentionAll -> viewModel.send(mentions, mentionAll) },
                onSendBurn = if (!textOnly && conversation != null && !conversation.isGroup && !conversation.isAi && !conversation.isSystem) {
                    ({ viewModel.sendBurn() })
                } else {
                    null
                },
                onPickImage = onPickImage,
                onPickFile = onPickFile,
                onPickVideo = onPickVideo,
                onVoiceCall = onVoiceCall,
                onVideoCall = onVideoCall,
                canCall = canCall,
                attaching = attaching,
                recording = recording,
                onVoiceStart = onVoiceStart,
                onVoiceRelease = onVoiceRelease,
                mentionEnabled = mentionEnabled,
                mentionCanAll = canMentionAll,
                mentionMembers = mentionMembers,
                mentionOwnerId = ownerId,
                mentionAdminIds = adminIds,
                textOnly = textOnly,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InputBar(
    value: String,
    onValueChange: (String) -> Unit,
    sending: Boolean,
    focusInputTick: Int = 0,
    onSend: (List<String>, Boolean) -> Unit,
    onSendBurn: (() -> Unit)? = null,
    onPickImage: () -> Unit,
    onPickFile: () -> Unit,
    onPickVideo: () -> Unit,
    onVoiceCall: () -> Unit,
    onVideoCall: () -> Unit,
    canCall: Boolean,
    attaching: Boolean,
    recording: Boolean,
    onVoiceStart: () -> Unit,
    onVoiceRelease: (Boolean) -> Unit,
    mentionEnabled: Boolean = false,
    mentionCanAll: Boolean = false,
    mentionMembers: List<WeUser> = emptyList(),
    mentionOwnerId: String? = null,
    mentionAdminIds: List<String> = emptyList(),
    textOnly: Boolean = false,
) {
    val colors = WeTheme.colors
    val strings = LocalStrings.current
    val zh = strings === ZhStrings
    var voiceMode by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var burnMenuOpen by remember { mutableStateOf(false) }
    var cancelHint by remember { mutableStateOf(false) }
    // 输入超过 3 行时显示「全屏输入」按钮；点击后进入全屏编辑
    var inputLineCount by remember { mutableIntStateOf(1) }
    var fullscreenOpen by remember { mutableStateOf(false) }
    val inputFocusRequester = remember { FocusRequester() }
    // 外部请求聚焦（如未接来电卡片的「消息回复」）：退出语音模式并聚焦输入框
    LaunchedEffect(focusInputTick) {
        if (focusInputTick > 0) {
            voiceMode = false
            delay(60)
            runCatching { inputFocusRequester.requestFocus() }
        }
    }
    // 受控 TextFieldValue：程序化插入 @提及 后把光标移到末尾，避免继续输入时插到 @ 后面
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(text = value, selection = TextRange(value.length)))
    }
    if (fieldValue.text != value) {
        fieldValue = TextFieldValue(text = value, selection = TextRange(value.length))
    }

    // @ 提及：输入 @ 后自动弹出成员面板；@ 后继续输入即实时搜索（姓名/部门/职务/工号）
    val mentionQuery: String? = if (mentionEnabled && !voiceMode) {
        val at = value.lastIndexOf('@')
        if (at >= 0) {
            val suffix = value.substring(at + 1)
            if (suffix.length <= 24 && suffix.none { it.isWhitespace() || it == '@' }) suffix else null
        } else {
            null
        }
    } else {
        null
    }
    val query = mentionQuery?.trim().orEmpty()
    val filteredMembers = remember(mentionQuery, mentionMembers) {
        if (query.isBlank()) {
            mentionMembers
        } else {
            mentionMembers.filter { user ->
                user.name.contains(query, ignoreCase = true) ||
                    user.deptName?.contains(query, ignoreCase = true) == true ||
                    user.title?.contains(query, ignoreCase = true) == true ||
                    user.employeeNo?.contains(query, ignoreCase = true) == true
            }
        }
    }
    fun applyMention(label: String) {
        val at = value.lastIndexOf('@')
        val next = if (at >= 0) {
            value.substring(0, at) + "@" + label + " "
        } else {
            "$value@$label "
        }
        onValueChange(next)
    }
    fun collectMentionsAndSend() {
        if (!mentionEnabled) {
            onSend(emptyList(), false)
            return
        }
        val ids = mentionMembers.filter { user ->
            user.name.isNotBlank() &&
                Regex("@" + Regex.escape(user.name) + "(?=\\s|$|[，。,.!?！？、:：])").containsMatchIn(value)
        }.map { it.id }
        val all = mentionCanAll && value.contains("@所有人")
        onSend(ids, all)
    }

    // 底部安全距离：导航栏与输入法高度取较大者，避免键盘弹出时二者叠加导致输入栏悬空
    val holdHaptics = rememberWeHaptics()
    val insetsDensity = androidx.compose.ui.platform.LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(insetsDensity)
    val navBottom = WindowInsets.navigationBars.getBottom(insetsDensity)
    val bottomInset = with(insetsDensity) { maxOf(imeBottom, navBottom).toDp() }
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.page),
    ) {
        if (mentionQuery != null) {
            MentionPanel(
                query = query,
                canMentionAll = mentionCanAll,
                members = filteredMembers,
                ownerId = mentionOwnerId,
                adminIds = mentionAdminIds,
                zh = zh,
                onPickAll = { applyMention(if (zh) "所有人" else "all") },
                onPickMember = { applyMention(it.name) },
                modifier = Modifier
                    .padding(start = 10.dp, end = 10.dp, top = 6.dp)
                    .widthIn(max = 520.dp),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp + bottomInset),
            verticalAlignment = Alignment.Bottom,
        ) {
        // 左：语音/键盘切换（AI 助手会话仅支持文字，隐藏语音入口）
        if (!textOnly) {
            RoundIconButton(
                icon = if (voiceMode) WeIcons.Edit else WeIcons.Horn,
                label = if (voiceMode) (if (zh) "切换键盘" else "Keyboard") else (if (zh) "语音消息" else "Voice"),
                active = voiceMode,
                enabled = !attaching,
                onClick = { voiceMode = !voiceMode },
            )
            Spacer(Modifier.width(6.dp))
        }
        if (voiceMode && !textOnly) {
            // 长按录音，松手发送，上滑取消（微信式）
            val holdBg = when {
                cancelHint -> colors.danger.copy(alpha = 0.18f)
                recording -> colors.header.copy(alpha = 0.90f)
                else -> colors.surface
            }
            val holdInk = if (recording && !cancelHint) colors.headerInk else if (cancelHint) colors.danger else colors.ink
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(holdBg)
                    .border(1.dp, if (cancelHint) colors.danger else colors.line, RoundedCornerShape(WeRadius.r12))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startY = down.position.y
                            cancelHint = false
                            // 按住说话：开始录音给一次「拿起」触感，上滑到取消阈值给一次警告触感，松手补轻点
                            holdHaptics.longPress()
                            onVoiceStart()
                            var canceled = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                val nowCancel = (change.position.y - startY) < -70.dp.toPx()
                                if (nowCancel != cancelHint) {
                                    cancelHint = nowCancel
                                    if (nowCancel) holdHaptics.warning()
                                }
                                canceled = nowCancel
                            }
                            onVoiceRelease(!canceled)
                            if (!canceled) holdHaptics.tap()
                            cancelHint = false
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                WeText(
                    text = when {
                        cancelHint -> if (zh) "松开 取消" else "Release to cancel"
                        recording -> if (zh) "松手 发送 · 上滑取消" else "Release to send · swipe up to cancel"
                        else -> if (zh) "按住 说话" else "Hold to talk"
                    },
                    style = WeTheme.type.callout,
                    color = holdInk,
                )
            }
        } else {
            val showFullscreenButton = value.isNotBlank() && inputLineCount > 3
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surface)
                    .border(1.dp, colors.line, RoundedCornerShape(WeRadius.r12))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                if (value.isEmpty()) {
                    WeText(
                        text = if (textOnly) {
                            if (zh) "问问维科 AI，例如：总结今天的待办…" else "Ask Wepo AI, e.g. summarize today's todos…"
                        } else {
                            if (zh) "发消息" else "Message"
                        },
                        style = WeTheme.type.body,
                        color = colors.ink3,
                    )
                }
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { next ->
                        fieldValue = next
                        if (next.text != value) onValueChange(next.text)
                    },
                    textStyle = WeTheme.type.body.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.ink),
                    maxLines = 5,
                    onTextLayout = { layout ->
                        val lines = layout.lineCount.coerceAtLeast(1)
                        if (lines != inputLineCount) inputLineCount = lines
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(inputFocusRequester)
                        .padding(end = if (showFullscreenButton) 28.dp else 0.dp),
                )
                // 输入超过 3 行：右下角出现「全屏输入」按钮，点击进入全屏编辑
                if (showFullscreenButton) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(colors.surfaceSunken)
                            .border(1.dp, colors.line, CircleShape)
                            .pressable(
                                onClick = { fullscreenOpen = true },
                                scaleDown = 0.9f,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(
                            WeIcons.Expand,
                            contentDescription = if (zh) "全屏输入" else "Full-screen input",
                            size = 13.dp,
                            tint = colors.accent,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        // 最右：有文字时是发送，否则是「更多」（图片/文件/视频/语音通话/视频通话）
        if (value.isNotBlank() && !voiceMode) {
            // 连续发送：发送中仍可继续发送下一条（发送状态只用于气泡上的进度展示）
            val enabled = true
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (enabled) colors.header else colors.surfaceSunken)
                    .combinedClickable(
                        enabled = enabled,
                        onClick = { collectMentionsAndSend() },
                        onLongClick = { burnMenuOpen = true },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                WeIcon(
                    WeIcons.Send,
                    contentDescription = if (zh) "发送（长按可发送阅后即焚消息）" else "Send (long press for burn-after-read)",
                    size = 18.dp,
                    tint = if (enabled) colors.headerInk else colors.ink3,
                )
            }
        } else if (!textOnly) {
            RoundIconButton(
                icon = WeIcons.Plus,
                label = if (zh) "更多功能" else "More",
                enabled = !attaching,
                onClick = { moreOpen = true },
            )
        }
        }
    }

    if (moreOpen) {
        WeSheet(
            onDismiss = { moreOpen = false },
            title = if (zh) "更多" else "More",
            subtitle = if (zh) "发图片、文件、视频，或直接发起通话" else "Send photos, files, videos, or start a call",
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoreAction(if (zh) "图片" else "Photo", WeIcons.Image, Modifier.weight(1f)) {
                    moreOpen = false
                    onPickImage()
                }
                MoreAction(if (zh) "文件" else "File", WeIcons.File, Modifier.weight(1f)) {
                    moreOpen = false
                    onPickFile()
                }
                MoreAction(if (zh) "视频" else "Video", WeIcons.Video, Modifier.weight(1f)) {
                    moreOpen = false
                    onPickVideo()
                }
            }
            if (canCall) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoreAction(if (zh) "语音通话" else "Voice call", WeIcons.Horn, Modifier.weight(1f), accent = true) {
                        moreOpen = false
                        onVoiceCall()
                    }
                    MoreAction(if (zh) "视频通话" else "Video call", WeIcons.Video, Modifier.weight(1f), accent = true) {
                        moreOpen = false
                        onVideoCall()
                    }
                }
            }
            if (attaching) {
                Spacer(Modifier.height(8.dp))
                WeText(
                    text = if (zh) "正在上传附件…" else "Uploading…",
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (burnMenuOpen) {
        val burnAllowed = onSendBurn != null
        WeSheet(
            onDismiss = { burnMenuOpen = false },
            title = if (zh) "发送选项" else "Send options",
            subtitle = if (burnAllowed) {
                if (zh) "选择发送方式" else "Choose how to send"
            } else {
                if (zh) "阅后即焚仅支持单聊文本消息" else "Burn-after-read is only for direct text chats"
            },
        ) {
            if (onSendBurn != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WeRadius.r12))
                        .background(colors.surfaceSunken)
                        .pressable(onClick = {
                            burnMenuOpen = false
                            onSendBurn()
                        })
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeIcon(WeIcons.Shield, contentDescription = null, size = 18.dp, tint = colors.accent)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        WeText(
                            text = if (zh) "发送阅后即焚消息" else "Send burn-after-read message",
                            style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.ink,
                        )
                        WeText(
                            text = if (zh) "对方只能查看一次，查看后双方均不可再查看" else "Recipient can view once; then destroyed for both",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            } else {
                WeText(
                    text = if (zh) "当前会话不支持阅后即焚（仅单聊文本消息可用）" else "Not available in this chat",
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (fullscreenOpen) {
        FullscreenInputDialog(
            value = fieldValue,
            onValueChange = { next ->
                fieldValue = next
                if (next.text != value) onValueChange(next.text)
            },
            zh = zh,
            sending = sending,
            onDismiss = { fullscreenOpen = false },
            onSend = {
                collectMentionsAndSend()
                fullscreenOpen = false
            },
        )
    }
}

/**
 * 全屏输入 / 编辑：输入超过 3 行时从输入栏进入，整屏编辑长文本，
 * 顶部取消 / 完成，底部字数统计与发送按钮；与输入栏共享同一份草稿。
 */
@Composable
private fun FullscreenInputDialog(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    zh: Boolean,
    sending: Boolean,
    onDismiss: () -> Unit,
    onSend: () -> Unit,
) {
    val colors = WeTheme.colors
    val focusRequester = remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    BackHandler(onBack = onDismiss)
    LaunchedEffect(Unit) {
        delay(160)
        runCatching { focusRequester.requestFocus() }
        runCatching { keyboard?.show() }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ConfigureWeEdgeToEdgeWindow()
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WeText(
                    text = if (zh) "取消" else "Cancel",
                    style = WeTheme.type.callout,
                    color = colors.headerInk.copy(alpha = 0.78f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .pressable(onClick = onDismiss)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
                WeText(
                    text = if (zh) "全屏输入" else "Full-screen input",
                    style = WeTheme.type.headline,
                    color = colors.headerInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                WeText(
                    text = if (zh) "完成" else "Done",
                    style = WeTheme.type.callout,
                    color = colors.sand,
                    modifier = Modifier
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .pressable(onClick = {
                            runCatching { keyboard?.hide() }
                            onDismiss()
                        })
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .clip(RoundedCornerShape(WeRadius.r16))
                    .background(colors.surface)
                    .border(1.dp, colors.sand.copy(alpha = 0.55f), RoundedCornerShape(WeRadius.r16))
                    .padding(16.dp),
            ) {
                if (value.text.isEmpty()) {
                    WeText(
                        text = if (zh) "输入消息内容…" else "Type a message…",
                        style = WeTheme.type.body.copy(fontSize = 17.sp, lineHeight = 26.sp),
                        color = colors.ink3,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = WeTheme.type.body.copy(color = colors.ink, fontSize = 17.sp, lineHeight = 26.sp),
                    cursorBrush = SolidColor(colors.ink),
                    maxLines = Int.MAX_VALUE,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .focusRequester(focusRequester),
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WeText(
                    text = if (zh) "${value.text.length} 字" else "${value.text.length} chars",
                    style = WeTheme.type.caption1,
                    color = colors.headerInk.copy(alpha = 0.62f),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(WeRadius.r12))
                        .background(
                            if (value.text.isNotBlank() && !sending) colors.sand
                            else colors.headerInk.copy(alpha = 0.12f),
                        )
                        .pressable(
                            enabled = value.text.isNotBlank() && !sending,
                            onClick = {
                                runCatching { keyboard?.hide() }
                                onSend()
                            },
                            scaleDown = 0.96f,
                        )
                        .padding(horizontal = 22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    WeText(
                        text = when {
                            sending -> if (zh) "发送中…" else "Sending…"
                            else -> if (zh) "发送" else "Send"
                        },
                        style = WeTheme.type.callout,
                        color = if (value.text.isNotBlank() && !sending) colors.ink else colors.headerInk.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}

/** 群聊 @ 成员面板：输入 @ 自动弹出，继续输入实时搜索；群主/管理员首项为 @所有人。 */
@Composable
private fun MentionPanel(
    query: String,
    canMentionAll: Boolean,
    members: List<WeUser>,
    ownerId: String?,
    adminIds: List<String>,
    zh: Boolean,
    onPickAll: () -> Unit,
    onPickMember: (WeUser) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val showAll = canMentionAll && (
        query.isBlank() ||
            "所有人".contains(query) ||
            "全部".contains(query) ||
            "all".contains(query, ignoreCase = true)
        )
    val panelShape = RoundedCornerShape(WeRadius.r16)
    Column(
        modifier
            .fillMaxWidth()
            .clip(panelShape)
            .background(colors.surface)
            .border(1.dp, colors.line, panelShape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WeIcon(WeIcons.Search, contentDescription = null, size = 13.dp, tint = colors.ink3)
            Spacer(Modifier.width(6.dp))
            WeText(
                text = if (query.isBlank()) {
                    if (zh) "输入姓名 / 部门搜索成员" else "Type a name or department to search"
                } else {
                    (if (zh) "搜索：" else "Search: ") + query
                },
                style = WeTheme.type.caption1,
                color = if (query.isBlank()) colors.ink3 else colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            WeText(
                text = if (zh) "@ 成员" else "@ Members",
                style = WeTheme.type.caption2,
                color = colors.accent,
                maxLines = 1,
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.line),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 236.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            if (showAll) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable(onClick = onPickAll, scaleDown = 0.98f)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(colors.sand.copy(alpha = 0.30f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(WeIcons.People, contentDescription = null, size = 16.dp, tint = colors.header)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        WeText(
                            text = if (zh) "所有人" else "All members",
                            style = WeTheme.type.callout,
                            color = colors.ink,
                            maxLines = 1,
                        )
                        WeText(
                            text = if (zh) "提醒群内全部成员（群主 / 管理员）" else "Notify everyone (owner / admin)",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    WeText(
                        text = "@所有人",
                        style = WeTheme.type.caption2,
                        color = colors.accent,
                        maxLines = 1,
                    )
                }
                if (members.isNotEmpty()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .height(1.dp)
                            .background(colors.line.copy(alpha = 0.6f)),
                    )
                }
            }
            if (members.isEmpty()) {
                if (!showAll) {
                    WeText(
                        text = if (zh) "没有匹配的成员" else "No matching members",
                        style = WeTheme.type.caption1,
                        color = colors.ink3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                    )
                }
            } else {
                members.forEach { user ->
                    val isOwner = ownerId != null && user.id == ownerId
                    val isAdmin = adminIds.contains(user.id)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .pressable(onClick = { onPickMember(user) }, scaleDown = 0.98f)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeAvatar(name = user.name, size = 32.dp, url = user.avatarUrl)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                WeText(
                                    text = user.name,
                                    style = WeTheme.type.callout,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (isOwner) {
                                    Spacer(Modifier.width(5.dp))
                                    RoleTag(
                                        text = if (zh) "群主" else "Owner",
                                        background = colors.sand.copy(alpha = 0.32f),
                                        foreground = colors.header,
                                    )
                                } else if (isAdmin) {
                                    Spacer(Modifier.width(5.dp))
                                    RoleTag(
                                        text = if (zh) "管理员" else "Admin",
                                        background = colors.accentSoft,
                                        foreground = colors.accent,
                                    )
                                }
                            }
                            val sub = listOfNotNull(
                                user.deptName?.takeIf { it.isNotBlank() },
                                user.title?.takeIf { it.isNotBlank() },
                            ).joinToString(" · ")
                            if (sub.isNotBlank()) {
                                WeText(
                                    text = sub,
                                    style = WeTheme.type.caption2,
                                    color = colors.ink3,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        WeText(
                            text = "@",
                            style = WeTheme.type.subhead,
                            color = colors.accent,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoleTag(text: String, background: Color, foreground: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(background),
    ) {
        WeText(
            text = text,
            style = WeTheme.type.caption2,
            color = foreground,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun RoundIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(if (active) colors.header else colors.surface)
            .border(1.dp, if (active) colors.header else colors.line, CircleShape)
            .pressable(enabled = enabled, onClick = onClick, scaleDown = 0.9f),
        contentAlignment = Alignment.Center,
    ) {
        WeIcon(icon, contentDescription = label, size = 18.dp, tint = if (active) colors.headerInk else colors.ink2)
    }
}

@Composable
private fun MoreAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    Column(
        modifier
            .clip(RoundedCornerShape(WeRadius.r12))
            .background(if (accent) colors.header else colors.surfaceSunken)
            .pressable(onClick = onClick, scaleDown = 0.96f)
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WeIcon(icon, contentDescription = null, size = 20.dp, tint = if (accent) colors.headerInk else colors.ink2)
        Spacer(Modifier.height(6.dp))
        WeText(
            text = label,
            style = WeTheme.type.caption1,
            color = if (accent) colors.headerInk else colors.ink,
            maxLines = 1,
        )
    }
}

@Composable
private fun MessageActions(
    message: WeMessage,
    mine: Boolean,
    onDismiss: () -> Unit,
    onReply: () -> Unit,
    onRecall: () -> Unit,
    onCopy: () -> Unit,
    onForward: () -> Unit,
    onSystemShare: () -> Unit,
    onMultiSelect: () -> Unit,
    onTranslate: () -> Unit,
    onTranscribe: () -> Unit,
) {
    val strings = LocalStrings.current
    val colors = WeTheme.colors
    val zh = strings === ZhStrings
    val recallable = mine && !message.recalled &&
        System.currentTimeMillis() - message.createdAt <= 3 * 60 * 1000
    val isVoice = message.type == "voice"
    val hasText = !isVoice && !message.recalled &&
        (if (message.e2eEncrypted) !message.plaintext.isNullOrBlank() else message.content.isNotBlank())
    WeSheet(onDismiss = onDismiss, title = null) {
        if (isVoice) {
            ActionRow(
                label = if (message.transcript.isNullOrBlank()) {
                    if (zh) "转文字" else "Transcribe"
                } else {
                    if (zh) "重新转文字" else "Transcribe again"
                },
                onClick = onTranscribe,
            )
        }
        if (hasText) {
            ActionRow(
                label = if (zh) "复制" else "Copy",
                onClick = onCopy,
            )
            ActionRow(
                label = if (zh) "翻译" else "Translate",
                onClick = onTranslate,
            )
        }
        ActionRow(
            label = if (strings === ZhStrings) "转发" else "Forward",
            onClick = onForward,
        )
        ActionRow(
            label = if (strings === ZhStrings) "系统分享" else "System share",
            onClick = onSystemShare,
        )
        ActionRow(
            label = if (strings === ZhStrings) "多选" else "Select",
            onClick = onMultiSelect,
        )
        ActionRow(
            label = if (strings === ZhStrings) "引用回复" else "Reply",
            onClick = onReply,
        )
        if (recallable) {
            ActionRow(
                label = if (strings === ZhStrings) "撤回" else "Recall",
                danger = true,
                onClick = onRecall,
            )
        } else if (mine) {
            WeText(
                text = if (strings === ZhStrings) "超过 3 分钟，不能撤回。" else "Messages can only be recalled within 3 minutes.",
                style = WeTheme.type.caption1,
                color = colors.ink3,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ActionRow(label: String, danger: Boolean = false, onClick: () -> Unit) {
    val colors = WeTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(WeRadius.r8))
            .pressable(onClick = onClick, scaleDown = 0.98f)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextAlias(
            text = label,
            style = WeTheme.type.body,
            color = if (danger) colors.danger else colors.ink,
        )
    }
}

/** 气泡内的翻译 / 转文字加载占位：文字提示 + 呼吸骨架条，避免用户干等。 */
@Composable
private fun BubbleLoadingBox(mine: Boolean, label: String) {
    val colors = WeTheme.colors
    Column(
        Modifier
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(if (mine) colors.headerInk.copy(alpha = 0.10f) else colors.surfaceSunken)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        WeText(
            text = label,
            style = WeTheme.type.caption2,
            color = if (mine) colors.headerInk.copy(alpha = 0.75f) else colors.ink3,
        )
        Spacer(Modifier.height(5.dp))
        WeSkeleton(width = 148.dp, height = 10.dp, corner = WeRadius.r8)
        Spacer(Modifier.height(5.dp))
        WeSkeleton(width = 100.dp, height = 10.dp, corner = WeRadius.r8)
    }
}

@Composable
private fun TranscriptBox(mine: Boolean, text: String, label: String) {
    val colors = WeTheme.colors
    Column(
        Modifier
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(if (mine) colors.headerInk.copy(alpha = 0.10f) else colors.surfaceSunken)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        WeText(
            text = label,
            style = WeTheme.type.caption2,
            color = if (mine) colors.headerInk.copy(alpha = 0.6f) else colors.ink3,
        )
        Spacer(Modifier.height(2.dp))
        WeText(
            text = text,
            style = WeTheme.type.subhead,
            color = if (mine) colors.headerInk else colors.ink,
        )
    }
}

/** 进入会话 / 首次加载消息时的骨架气泡占位，避免空白。 */
@Composable
private fun ChatSkeletonPlaceholder(zh: Boolean) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(5) { index ->
                val mine = index % 2 == 1
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
                    verticalAlignment = Alignment.Top,
                ) {
                    if (!mine) {
                        WeSkeleton(width = 30.dp, height = 30.dp, corner = 15.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Column(
                        Modifier.widthIn(max = 230.dp),
                        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
                    ) {
                        WeSkeleton(width = if (index % 2 == 0) 86.dp else 118.dp, height = 10.dp)
                        Spacer(Modifier.height(6.dp))
                        WeSkeleton(width = if (index % 2 == 0) 190.dp else 150.dp, height = 38.dp, corner = WeRadius.r12)
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        WeText(
            text = if (zh) "正在加载消息…" else "Loading messages…",
            style = WeTheme.type.caption2,
            color = WeTheme.colors.ink3,
        )
    }
}

/** 上翻加载更早消息时的行内占位。 */
@Composable
private fun HistoryLoadingPlaceholder(zh: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeSkeleton(width = 24.dp, height = 8.dp)
        Spacer(Modifier.width(8.dp))
        WeText(
            text = if (zh) "正在加载更早的消息…" else "Loading earlier messages…",
            style = WeTheme.type.caption2,
            color = WeTheme.colors.ink3,
        )
    }
}

private data class ForwardRequest(val messages: List<WeMessage>, val asRecord: Boolean)

private data class ChatRecordView(val title: String, val record: ChatRecord?)

@Composable
private fun SelectionMark(selected: Boolean) {
    val colors = WeTheme.colors
    Box(
        Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) colors.accent else Color.Transparent)
            .border(1.5.dp, if (selected) colors.accent else colors.ink3, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            WeIcon(WeIcons.Check, contentDescription = null, size = 13.dp, tint = Color.White)
        }
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    onOneByOne: () -> Unit,
    onRecord: () -> Unit,
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.page)
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeText(
            text = if (zh) "已选 $count 条" else "$count selected",
            style = WeTheme.type.caption1,
            color = colors.ink2,
            modifier = Modifier.weight(0.8f),
        )
        WeButton(
            text = if (zh) "逐条转发" else "Forward each",
            onClick = onOneByOne,
            enabled = count > 0,
            variant = WeButtonVariant.Secondary,
            modifier = Modifier.weight(1.1f),
        )
        WeButton(
            text = if (zh) "批量转发" else "Forward as chat",
            onClick = onRecord,
            enabled = count > 0,
            modifier = Modifier.weight(1.1f),
        )
    }
}

/** 聊天记录卡片查看页：展示来源会话名称、每位发送者头像与昵称以及逐条消息。 */
@Composable
private fun ChatRecordViewer(
    view: ChatRecordView,
    myUserId: String,
    avatarOf: (String) -> String?,
    onBack: () -> Unit,
    onOpenUser: (String) -> Unit = {},
    onOpenMe: () -> Unit = {},
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    val record = view.record
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WeGlassBackButton(
                label = if (zh) "返回" else "Back",
                onClick = onBack,
                tint = colors.headerInk,
                onDark = true,
            )
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                WeText(
                    text = if (zh) "聊天记录" else "Chat history",
                    style = WeTheme.type.headline,
                    color = colors.headerInk,
                )
                val sourceName = record?.source?.takeIf { it.isNotBlank() } ?: view.title
                val meta = if (record != null && record.records.isNotEmpty()) {
                    val name = sourceName.ifBlank { if (zh) "聊天" else "Chat" }
                    if (zh) "$name · ${record.records.size} 条记录" else "$name · ${record.records.size} messages"
                } else {
                    if (zh) "无法解密或内容为空" else "Can't decrypt or empty"
                }
                WeText(
                    text = meta,
                    style = WeTheme.type.caption2,
                    color = colors.headerInk.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (record == null || record.records.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                WeText(
                    text = if (zh) {
                        "聊天记录无法解密或内容为空\n请在已登录的其他设备上打开原会话同步密钥后再试"
                    } else {
                        "Chat history can't be decrypted or is empty.\nOpen the original chat on another signed-in device to sync the key."
                    },
                    style = WeTheme.type.subhead,
                    color = colors.ink2,
                )
            }
        } else {
            LazyColumn(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(topStart = WeRadius.r12, topEnd = WeRadius.r12))
                    .background(colors.page),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 10.dp, bottom = 28.dp),
            ) {
                item {
                    WeText(
                        text = if (zh) {
                            "聊天记录 · " + (record.source.ifBlank { view.title.ifBlank { "聊天" } })
                        } else {
                            "Chat history · " + (record.source.ifBlank { view.title.ifBlank { "Chat" } })
                        },
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                        modifier = Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 8.dp),
                    )
                }
                items(record.records) { item ->
                    val mine = item.senderId == myUserId
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 2.dp),
                        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
                        verticalAlignment = Alignment.Top,
                    ) {
                        if (!mine) {
                            ChatAvatar(
                                name = item.senderName.ifBlank { if (zh) "对方" else "Member" },
                                url = avatarOf(item.senderId),
                                enabled = true,
                                onClick = { onOpenUser(item.senderId) },
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                WeText(text = item.senderName, style = WeTheme.type.caption2, color = colors.ink3)
                                if (item.time > 0L) {
                                    Spacer(Modifier.width(6.dp))
                                    WeText(text = TimeFormat.time(item.time), style = WeTheme.type.caption2, color = colors.ink3)
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Box(
                                Modifier
                                    .widthIn(max = 250.dp)
                                    .clip(RoundedCornerShape(WeRadius.r10))
                                    .background(if (mine) colors.header else colors.surface)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                WeText(
                                    text = item.text.ifBlank { if (zh) "[消息]" else "[Message]" },
                                    style = WeTheme.type.subhead,
                                    color = if (mine) colors.headerInk else colors.ink,
                                )
                            }
                        }
                        if (mine) {
                            Spacer(Modifier.width(8.dp))
                            ChatAvatar(
                                name = item.senderName.ifBlank { if (zh) "我" else "Me" },
                                url = avatarOf(item.senderId),
                                enabled = true,
                                onClick = onOpenMe,
                            )
                        }
                    }
                }
                item {
                    WeText(
                        text = if (zh) "— 以上是转发的聊天记录 —" else "— End of forwarded history —",
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                    )
                }
            }
        }
    }
}

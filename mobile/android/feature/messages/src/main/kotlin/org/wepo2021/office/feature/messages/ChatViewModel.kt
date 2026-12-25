package org.wepo2021.office.feature.messages

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.model.ChatRecordItem
import org.wepo2021.office.core.model.WeConversation
import org.wepo2021.office.core.model.WeMessage
import org.wepo2021.office.core.model.toChatRecordItem
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.repo.ConversationSecurity
import org.wepo2021.office.core.repo.WorkspaceRepository
import org.wepo2021.office.core.ui.WeToast
import org.wepo2021.office.core.ui.WeToastTone

class ChatViewModel(
    private val repo: WorkspaceRepository,
    private val conversationId: String,
) : ViewModel() {

    val messages: StateFlow<List<WeMessage>> = combine(repo.messages, repo.aiStreams, repo.typing) { map, streams, typing ->
        val base = map[conversationId].orEmpty()
        val stream = streams[conversationId]
        val botTyping = typing[conversationId]?.containsKey("bot") == true
        when {
            // AI 流式输出：追加一个临时 AI 气泡实时渲染 Markdown（空内容时显示“正在思考”动画），
            // 最终 message:new 到达后由真实消息替换，全程保持同一类气泡结构，避免闪烁或消失。
            stream != null -> base + WeMessage(
                id = "stream:$conversationId",
                conversationId = conversationId,
                senderId = "bot",
                senderName = "维科 AI",
                type = "text",
                content = stream,
                createdAt = System.currentTimeMillis(),
                meta = buildJsonObject {
                    put("ai", true)
                    put("streaming", true)
                    if (stream.isEmpty()) put("thinking", true)
                },
            )
            // 已发送但模型还在排队/调用工具、尚未吐出首 token：显示“正在思考”占位气泡
            botTyping && base.lastOrNull()?.senderId != "bot" -> base + WeMessage(
                id = "thinking:$conversationId",
                conversationId = conversationId,
                senderId = "bot",
                senderName = "维科 AI",
                type = "text",
                content = "",
                createdAt = System.currentTimeMillis(),
                meta = buildJsonObject {
                    put("ai", true)
                    put("streaming", true)
                    put("thinking", true)
                },
            )
            else -> base
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), repo.messagesFor(conversationId))

    /** AI 快捷指令（进入 AI 会话时拉取，由服务端结合用户数据由 AI 定制生成）。 */
    var quickPrompts by mutableStateOf<List<String>>(emptyList())
        private set

    var quickPromptsLoading by mutableStateOf(false)
        private set

    private var quickPromptsLoaded = false

    /** AI 助手条款与个人数据授权状态：null=检查中，false=未同意（必须同意后才能继续使用），true=已同意。 */
    var aiConsentAgreed by mutableStateOf<Boolean?>(null)
        private set

    var aiConsentTerms by mutableStateOf<List<String>>(emptyList())
        private set

    var aiConsentSubmitting by mutableStateOf(false)
        private set

    private var aiConsentLoaded = false

    private val fallbackConsentTerms = listOf(
        "欢迎使用「维科 AI」智能助手。首次使用前，请仔细阅读并同意以下服务条款与数据授权：",
        "一、服务内容：维科 AI 可依据你的指令提供信息查询、消息总结、提醒、起草与代办服务。",
        "二、数据授权：你同意并授权维科 AI 访问、读取、分析你在「维科办公」中的个人数据及相关办公数据（维科生态协会官网：wepo2021.org），用于为你提供个性化回答、快捷指令与主动关心服务。",
        "三、权限范围：AI 助手仅在你本人的账号权限范围内操作，涉及发送消息、审批、加好友等操作以你的明确指令为准。",
        "四、数据安全：你的数据仅用于向你提供 AI 助手服务，端到端加密会话仍保持加密保护。",
        "五、如不同意本条款或不同意授权个人数据，将无法继续使用 AI 助手功能。",
    )

    fun isAiConversation(): Boolean = repo.conversation(conversationId)?.isAi == true

    fun aiConsentAllowed(): Boolean = !isAiConversation() || aiConsentAgreed == true

    private fun loadAiConsent() {
        if (!isAiConversation()) return
        if (aiConsentLoaded) return
        viewModelScope.launch {
            when (val result = repo.assistantConsent()) {
                is ApiResult.Ok -> {
                    aiConsentAgreed = result.value.first
                    if (result.value.second.isNotEmpty()) aiConsentTerms = result.value.second
                    else if (aiConsentTerms.isEmpty()) aiConsentTerms = fallbackConsentTerms
                    aiConsentLoaded = true
                    if (result.value.first) loadQuickPrompts()
                }
                else -> {
                    aiConsentAgreed = false
                    if (aiConsentTerms.isEmpty()) aiConsentTerms = fallbackConsentTerms
                }
            }
        }
    }

    /** 同意 AI 助手条款并授权个人数据；成功后立即解锁快捷指令与输入。 */
    fun agreeAiConsent() {
        if (aiConsentSubmitting) return
        aiConsentSubmitting = true
        viewModelScope.launch {
            when (val result = repo.agreeAssistantConsent()) {
                is ApiResult.Ok -> {
                    aiConsentAgreed = true
                    aiConsentLoaded = true
                    if (result.value.second.isNotEmpty()) aiConsentTerms = result.value.second
                    else if (aiConsentTerms.isEmpty()) aiConsentTerms = fallbackConsentTerms
                    WeToast.success("已同意 AI 助手条款并完成数据授权")
                    loadQuickPrompts()
                }
                is ApiResult.Err -> notifyError(result.error.serverMessage, "授权失败，请稍后重试")
            }
            aiConsentSubmitting = false
        }
    }

    /** 重新拉取授权状态（例如网络失败后重试）。 */
    fun refreshAiConsent() {
        if (!isAiConversation()) return
        aiConsentLoaded = false
        loadAiConsent()
    }

    private fun loadQuickPrompts() {
        val conv = repo.conversation(conversationId)
        if (conv?.isAi != true) return
        if (quickPromptsLoaded || quickPromptsLoading) return
        quickPromptsLoading = true
        viewModelScope.launch {
            when (val result = repo.assistantQuickPrompts()) {
                is ApiResult.Ok -> {
                    quickPrompts = result.value
                    if (result.value.isNotEmpty()) quickPromptsLoaded = true
                }
                else -> Unit
            }
            quickPromptsLoading = false
        }
    }

    /** 点击快捷指令：填入输入框并直接发送。 */
    fun sendPrompt(text: String) {
        if (text.isBlank()) return
        if (!aiConsentAllowed()) {
            notify("请先同意 AI 助手服务条款并授权个人数据")
            return
        }
        draft = text
        send()
    }

    val conversation: StateFlow<WeConversation?> = repo.bootstrap
        .map { bootstrap -> bootstrap.conversations.firstOrNull { it.id == conversationId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val loadingHistory: StateFlow<Boolean> = repo.loadingHistory
        .map { it.contains(conversationId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val hasMore: StateFlow<Boolean> = repo.hasMore
        .map { it[conversationId] ?: true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    /** 端到端加密状态：单聊看对方密钥，普通群看群密钥，组织群显示传输加密。 */
    val security: StateFlow<ConversationSecurity> = combine(repo.bootstrap, repo.messages) { _, _ ->
        repo.securityOf(repo.conversation(conversationId))
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        repo.securityOf(repo.conversation(conversationId)),
    )

    /** 单聊对方在线状态（随 WS presence 更新）。 */
    val peerOnline: StateFlow<Boolean> = repo.bootstrap
        .map { repo.peerOnline(repo.conversation(conversationId)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** 对方正在输入提示（群聊列出正在输入的成员名）。 */
    val typingText: StateFlow<String?> = combine(repo.typing, repo.bootstrap) { typing, bootstrap ->
        val ids = typing[conversationId]?.keys?.filter { it != bootstrap.me?.id }.orEmpty()
        if (ids.isEmpty()) return@combine null
        val conv = bootstrap.conversations.firstOrNull { it.id == conversationId }
        if (conv?.isAi == true) return@combine "维科 AI 正在思考…"
        val others = ids.filter { it != "bot" }
        if (conv?.isGroup == true && others.isNotEmpty()) {
            val names = others.map { id -> bootstrap.users.firstOrNull { it.id == id }?.name ?: "成员" }
            "${names.take(3).joinToString("、")}正在输入…"
        } else {
            "对方正在输入…"
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private var typingStopJob: kotlinx.coroutines.Job? = null
    private var lastTypingSentAt = 0L
    private var typingActive = false

    var draft by mutableStateOf("")
        private set

    var replyTo by mutableStateOf<WeMessage?>(null)
        private set

    var sending by mutableStateOf(false)
        private set
    private var sendingCount = 0

    /** 发送被拒绝时的明确提示（例如缺少群密钥），不静默降级为明文。 */
    var notice by mutableStateOf<String?>(null)
        private set

    /** 同时写入会话内提示条与全局居中顶层提示，保证任何操作结果用户都能看到。 */
    private fun notify(text: String, tone: WeToastTone = WeToastTone.Info) {
        notice = text
        WeToast.show(text, tone)
    }

    private fun notifyError(message: String?, fallback: String = "操作失败，请稍后重试") {
        notify(message?.takeIf { it.isNotBlank() } ?: fallback, WeToastTone.Error)
    }

    /** 消息译文：messageId → 译文。 */
    var translations by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    var translatingId by mutableStateOf<String?>(null)
        private set

    fun onDraftChange(value: String) {
        draft = value.take(MAX_LENGTH)
        if (value.isNotBlank()) {
            // 活跃期间每 2.5 秒续报一次；首次发送（或上次失败后）按 500ms 节流重试
            val now = System.currentTimeMillis()
            val interval = if (typingActive) 2_500L else 500L
            if (now - lastTypingSentAt >= interval) {
                lastTypingSentAt = now
                if (repo.sendTyping(conversationId, true)) typingActive = true
            }
            // 停止输入 3 秒后自动结束；输入清空、发送、离开聊天或退到后台时立即结束
            typingStopJob?.cancel()
            typingStopJob = viewModelScope.launch {
                kotlinx.coroutines.delay(3_000)
                typingStopJob = null
                endTypingSession()
            }
        } else {
            stopTyping()
        }
    }

    /** 立即结束本轮「正在输入」上报（可由页面生命周期 ON_STOP 直接调用）。 */
    fun stopTypingNow() {
        stopTyping()
    }

    private fun stopTyping() {
        typingStopJob?.cancel()
        typingStopJob = null
        endTypingSession()
    }

    /** 仅当本轮确实上报过「正在输入」才发送结束事件；发送失败时短延迟补发一次，避免对端一直显示输入中。 */
    private fun endTypingSession() {
        if (!typingActive) {
            lastTypingSentAt = 0L
            return
        }
        typingActive = false
        lastTypingSentAt = 0L
        if (!repo.sendTyping(conversationId, false)) {
            viewModelScope.launch {
                kotlinx.coroutines.delay(1_500)
                if (!typingActive) repo.sendTyping(conversationId, false)
            }
        }
    }

    fun reply(message: WeMessage?) {
        replyTo = message
    }

    fun open() {
        repo.setOpenConversation(conversationId)
        repo.ensureDecrypted(conversationId)
        viewModelScope.launch { repo.markRead(conversationId) }
        if (isAiConversation()) loadAiConsent() else loadQuickPrompts()
    }

    fun close() {
        stopTyping()
        repo.setOpenConversation(null)
    }

    fun send(mentions: List<String> = emptyList(), mentionAll: Boolean = false) {
        val text = draft.trim()
        if (text.isEmpty()) return
        if (!aiConsentAllowed()) {
            notify("请先同意 AI 助手服务条款并授权个人数据")
            return
        }
        stopTyping()
        val reply = replyTo
        draft = ""
        replyTo = null
        // 支持连续快速发送：不因上一条仍在路上而丢弃/禁用下一条输入
        sendingCount += 1
        sending = true
        viewModelScope.launch {
            try {
                // NonCancellable：离开聊天页/切换会话时也不取消已发出的发送请求，避免气泡永久停在“发送中”
                val result = withContext(NonCancellable) {
                    repo.sendText(
                        conversationId = conversationId,
                        text = text,
                        replyTo = reply,
                        mentions = mentions,
                        mentionAll = mentionAll,
                    )
                }
                if (result is org.wepo2021.office.core.net.ApiResult.Err) {
                    notifyError(result.error.serverMessage, "发送失败，请重试")
                }
            } finally {
                sendingCount = (sendingCount - 1).coerceAtLeast(0)
                sending = sendingCount > 0
            }
        }
    }

    /** 发送阅后即焚消息（仅文本、仅单聊）：发送后本机也不保留正文，对方一次性查看后销毁。 */
    fun sendBurn() {
        val text = draft.trim()
        if (text.isEmpty()) return
        stopTyping()
        val reply = replyTo
        draft = ""
        replyTo = null
        sendingCount += 1
        sending = true
        viewModelScope.launch {
            try {
                val result = withContext(NonCancellable) {
                    repo.sendText(
                        conversationId = conversationId,
                        text = text,
                        replyTo = reply,
                        burnAfterRead = true,
                    )
                }
                if (result is ApiResult.Err) {
                    notifyError(result.error.serverMessage, "发送失败，请重试")
                }
            } finally {
                sendingCount = (sendingCount - 1).coerceAtLeast(0)
                sending = sendingCount > 0
            }
        }
    }

    /** 一次性查看阅后即焚消息：服务端返回正文后立即销毁。 */
    suspend fun revealBurn(message: WeMessage): ApiResult<String> = repo.viewBurnMessage(message)

    /** 开启/关闭「对方水印与禁止截图」。 */
    fun toggleWatermark() {
        viewModelScope.launch {
            when (val result = repo.toggleWatermark(conversationId)) {
                is ApiResult.Ok -> {
                    val myId = repo.bootstrap.value.me?.id.orEmpty()
                    notify(
                        if (result.value.contains(myId)) "已开启对方水印与禁止截图" else "已关闭对方水印与禁止截图",
                        WeToastTone.Success,
                    )
                }
                is ApiResult.Err -> notifyError(result.error.serverMessage)
            }
        }
    }

    /** 按会话开启/关闭端到端加密：单聊需双方都开启才生效；群聊由群主/管理员开启。 */
    fun toggleE2e() {
        viewModelScope.launch {
            when (val result = repo.toggleE2e(conversationId)) {
                is ApiResult.Ok -> {
                    val conv = repo.conversation(conversationId)
                    val meId = repo.bootstrap.value.me?.id.orEmpty()
                    if (conv?.isGroup == true) {
                        notify(
                            if (result.value.isNotEmpty()) "已开启本群端到端加密" else "已关闭本群端到端加密，消息将明文传输",
                            WeToastTone.Success,
                        )
                    } else if (result.value.contains(meId)) {
                        notify(
                            if (conv?.e2eActiveFor(meId) == true) "已开启端到端加密"
                            else "已开启端到端加密，需对方也开启后才会加密发送",
                            WeToastTone.Success,
                        )
                    } else {
                        notify("已关闭端到端加密，消息将明文传输", WeToastTone.Success)
                    }
                }
                is ApiResult.Err -> notifyError(result.error.serverMessage)
            }
        }
    }

    fun clearNotice() {
        notice = null
    }

    fun showNotice(text: String) {
        notify(text)
    }

    /** 置顶 / 取消置顶（服务端切换语义，返回值即最终状态）。 */
    fun togglePin() {
        viewModelScope.launch {
            when (val result = repo.togglePin(conversationId)) {
                is ApiResult.Ok -> notify(if (result.value) "已置顶会话" else "已取消置顶", WeToastTone.Success)
                is ApiResult.Err -> notifyError(result.error.serverMessage)
            }
        }
    }

    /** 消息免打扰开关。 */
    fun toggleMute() {
        viewModelScope.launch {
            when (val result = repo.toggleMute(conversationId)) {
                is ApiResult.Ok -> notify(if (result.value) "已开启消息免打扰" else "已关闭消息免打扰", WeToastTone.Success)
                is ApiResult.Err -> notifyError(result.error.serverMessage)
            }
        }
    }

    /** 单向清空当前会话记录：仅气泡消失、留在当前会话，只影响自己。 */
    fun clearHistory() {
        stopTyping()
        viewModelScope.launch {
            when (val result = repo.clearHistory(conversationId)) {
                is ApiResult.Ok -> {
                    translations = emptyMap()
                    notify("已清空聊天记录（仅自己）", WeToastTone.Success)
                }
                is ApiResult.Err -> notifyError(result.error.serverMessage)
            }
        }
    }

    /** 退出当前会话：删除本地单方面记录后立即由调用方关闭页面返回聊天列表。 */
    fun leave(onLeft: () -> Unit) {
        stopTyping()
        viewModelScope.launch {
            when (val result = repo.leaveGroup(conversationId)) {
                is ApiResult.Ok -> {
                    WeToast.success("已退出会话")
                    onLeft()
                }
                is ApiResult.Err -> notifyError(result.error.serverMessage)
            }
        }
    }

    fun retry(message: WeMessage) {
        viewModelScope.launch {
            when (val result = withContext(NonCancellable) { repo.retry(message) }) {
                is ApiResult.Ok -> WeToast.success("已重新发送")
                is ApiResult.Err -> notifyError(result.error.serverMessage, "重发失败，请检查网络后重试")
            }
        }
    }

    fun recall(message: WeMessage) {
        viewModelScope.launch {
            when (val result = repo.recall(message)) {
                is ApiResult.Ok -> WeToast.success("已撤回消息")
                is ApiResult.Err -> notifyError(result.error.serverMessage, "撤回失败")
            }
        }
    }

    /** 翻译成 App 当前设置语言：中文界面译成中文（zh），英文界面译成英文（en）。 */
    fun translate(message: WeMessage, target: String) {
        if (translatingId == message.id) return
        translatingId = message.id
        viewModelScope.launch {
            val result = repo.translate(message, target)
            when (result) {
                is org.wepo2021.office.core.net.ApiResult.Ok -> {
                    translations = translations + (message.id to result.value)
                    WeToast.success(if (target == "en") "Translated" else "已翻译")
                }
                is org.wepo2021.office.core.net.ApiResult.Err ->
                    notifyError(result.error.serverMessage, if (target == "en") "Translation failed, please retry" else "翻译失败，请稍后重试")
            }
            if (translatingId == message.id) translatingId = null
        }
    }

    /** 当前正在转文字的语音消息 id 集合（气泡内显示「正在转文字…」占位动画）。 */
    var transcribingIds by mutableStateOf<Set<String>>(emptySet())
        private set

    /** 语音消息转文字：调用服务端 ASR，识别结果写回消息 transcript 并展示在气泡中。 */
    fun transcribe(message: WeMessage) {
        if (message.id in transcribingIds) return
        transcribingIds = transcribingIds + message.id
        viewModelScope.launch {
            when (val result = repo.transcribeMessage(message)) {
                is ApiResult.Ok -> Unit
                is ApiResult.Err ->
                    notifyError(result.error.serverMessage, "转文字失败，请稍后重试")
            }
            transcribingIds = transcribingIds - message.id
        }
    }

    /** 单条转发：文本/聊天记录重新加密发送，图片/视频/文件/语音保留原类型与附件信息。 */
    fun forward(message: WeMessage, targetConversationId: String) {
        viewModelScope.launch {
            when (val result = repo.forwardMessage(message, targetConversationId)) {
                is ApiResult.Ok -> notify("已转发", WeToastTone.Success)
                is ApiResult.Err -> notifyError(result.error.serverMessage, "转发失败")
            }
        }
    }

    /** 逐条转发：按时间顺序把选中的消息一条一条作为普通消息转发过去。 */
    fun forwardOneByOne(messages: List<WeMessage>, targetConversationId: String) {
        val list = messages.filter { !it.recalled }.sortedBy { it.createdAt }
        if (list.isEmpty()) {
            notify("没有可转发的消息", WeToastTone.Error)
            return
        }
        viewModelScope.launch {
            var ok = 0
            var lastError: String? = null
            for (message in list) {
                when (val result = repo.forwardMessage(message, targetConversationId)) {
                    is ApiResult.Ok -> ok += 1
                    is ApiResult.Err -> lastError = result.error.serverMessage
                }
            }
            if (lastError != null) {
                notify("已转发 $ok/${list.size} 条：$lastError", WeToastTone.Error)
            } else {
                notify("已逐条转发 $ok 条消息", WeToastTone.Success)
            }
        }
    }

    /** 批量转发：合并成一张聊天记录卡片发送，点击卡片可查看来源与聊天记录。 */
    fun forwardAsRecord(messages: List<WeMessage>, targetConversationId: String, sourceName: String) {
        val list = messages.filter { !it.recalled }.sortedBy { it.createdAt }
        if (list.isEmpty()) {
            notify("没有可转发的消息", WeToastTone.Error)
            return
        }
        viewModelScope.launch {
            val users = repo.bootstrap.value.users
            val items: List<ChatRecordItem> = list.map { message ->
                val name = message.senderName.ifBlank {
                    users.firstOrNull { it.id == message.senderId }?.name.orEmpty()
                }
                message.toChatRecordItem(name)
            }
            when (val result = repo.sendChatRecord(targetConversationId, items, sourceName)) {
                is ApiResult.Ok -> notify("已合并转发 ${items.size} 条聊天记录", WeToastTone.Success)
                is ApiResult.Err -> notifyError(result.error.serverMessage, "合并转发失败")
            }
        }
    }

    fun loadMore() {
        viewModelScope.launch { repo.loadHistory(conversationId) }
    }

    companion object {
        const val MAX_LENGTH = 20_000

        fun factory(repo: WorkspaceRepository, conversationId: String): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    ChatViewModel(repo, conversationId) as T
            }
    }
}

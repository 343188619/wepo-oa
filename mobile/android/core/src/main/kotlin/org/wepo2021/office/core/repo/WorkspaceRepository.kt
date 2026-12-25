package org.wepo2021.office.core.repo

import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.api.OaApi
import org.wepo2021.office.core.auth.Ids
import org.wepo2021.office.core.crypto.E2eManager
import org.wepo2021.office.core.crypto.deviceEnvelopesJson
import org.wepo2021.office.core.model.BootstrapParser
import org.wepo2021.office.core.model.MessageState
import org.wepo2021.office.core.model.WeAnnouncement
import org.wepo2021.office.core.model.WeApproval
import org.wepo2021.office.core.model.ChatRecord
import org.wepo2021.office.core.model.ChatRecordItem
import org.wepo2021.office.core.model.WeBootstrap
import org.wepo2021.office.core.model.WeAttendanceRecord
import org.wepo2021.office.core.model.WeConversation
import org.wepo2021.office.core.model.WeDocument
import org.wepo2021.office.core.model.WeDriveItem
import org.wepo2021.office.core.model.WeEvent
import org.wepo2021.office.core.model.WeFriendRequest
import org.wepo2021.office.core.model.WeMeeting
import org.wepo2021.office.core.model.WeMessage
import org.wepo2021.office.core.model.WeMoment
import org.wepo2021.office.core.model.WeMomentComment
import org.wepo2021.office.core.model.WeNotification
import org.wepo2021.office.core.model.WeTodo
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.model.from
import org.wepo2021.office.core.model.pinAiFourth
import org.wepo2021.office.core.net.ApiError
import org.wepo2021.office.core.net.ApiErrors
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.net.WeJson
import org.wepo2021.office.core.net.arr
import org.wepo2021.office.core.net.bool
import org.wepo2021.office.core.net.epochMillis
import org.wepo2021.office.core.net.int
import org.wepo2021.office.core.net.obj
import org.wepo2021.office.core.net.runApiSuspend
import org.wepo2021.office.core.net.str
import org.wepo2021.office.core.net.stringList
import org.wepo2021.office.core.util.LinkUtils
import org.wepo2021.office.core.ws.RealtimeClient

enum class ConnectionState { Online, Connecting, Offline }

/** 本地清空全部聊天记录的存储键（纯本机水位，不同步服务端）。 */
private const val KEY_LOCAL_CLEAR_ALL = "cleared_all_at"

/** 实时连接连续失败多少次、或持续多久仍未连上，才向界面暴露「已断开」。 */
private const val OFFLINE_REVEAL_FAILURES = 4
private const val OFFLINE_REVEAL_DELAY_MS = 12_000L

/** 首次进入 App 全量同步完成标记前缀（按用户区分）：首次登录 / 首次安装且无本地快照时拉取全量消息与数据。 */
private const val KEY_FULL_SYNC_PREFIX = "full_sync_done_v1_"

/** 会话当前的加密状态，与 Web 端顶栏/会话信息里的文案一一对应。 */
enum class E2eStatus {
    Disabled,
    DirectReady,
    DirectNoKey,
    GroupTransport,
    GroupReady,
    GroupNotReady,
}

data class ConversationSecurity(
    val status: E2eStatus,
    val registeredKeys: Int = 0,
    val totalMembers: Int = 0,
)

/** 需要系统通知/强提醒的领域事件。 */
sealed interface AppEvent {
    data class MessageArrived(
        val conversation: WeConversation?,
        val message: WeMessage,
        /** 这条消息是否 @ 到了当前登录用户（含 @所有人）。 */
        val mentionMe: Boolean = false,
    ) : AppEvent

    data class Ding(
        val title: String,
        val body: String,
        val conversationId: String?,
        val senderName: String,
        val deptName: String = "",
        val senderTitle: String = "",
    ) : AppEvent

    data class Notice(
        val id: String,
        val type: String,
        val title: String,
        val body: String,
        val link: String?,
    ) : AppEvent

    /** 收到来电（WS call:incoming）：由原生全屏来电界面展示，接听后进入通话页。 */
    data class IncomingCall(
        val callId: String,
        val fromId: String,
        val fromName: String,
        val mode: String,
    ) : AppEvent

    /**
     * 通话信令（WS call:accepted / call:rejected / call:ended / call:busy / call:unavailable）：
     * 原生层据此在「未接通前对方挂断/拒接/忙线/不在线」时立即结束通话页或关闭来电界面，
     * 不再依赖 WebView 内网页的状态刷新。
     */
    data class CallSignal(
        val type: String,
        val callId: String,
        val fromId: String,
    ) : AppEvent
}


/** 通过好友申请后自动发送到单聊的第一条消息。 */
private const val FRIEND_ACCEPT_GREETING = "我通过了你的好友申请，现在可以开始聊天了"

/**
 * 工作区仓库：bootstrap 全量、WS 增量、会话消息分页与乐观发送。
 * 所有写操作失败都保留本地状态（可重试），不静默丢弃用户输入。
 */
class WorkspaceRepository(
    private val api: OaApi,
    private val realtime: RealtimeClient,
    private val auth: AuthRepository,
    private val e2e: E2eManager,
    private val blocks: org.wepo2021.office.core.store.BlockStore? = null,
    /** 本地聊天清理水位等纯本机状态（不上报服务端）。 */
    private val localPrefs: SharedPreferences? = null,
    /** 工作区快照缓存文件：二次进入时先读本地快照秒开，再后台增量刷新。 */
    private val cacheFile: java.io.File? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * 本机已解密的明文缓存（messageId → 明文），持久化到账号私有文件：
     * 进入 APP / 重新进入会话时直接命中本地明文，无需对本地发出的消息和已读历史重复做 ECDH/AES 解密。
     */
    private val plainCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile
    private var plainCacheUser: String? = null
    @Volatile
    private var plainCacheDirty = false
    private var plainCacheSaveJob: Job? = null
    /** 每个会话只保留一个在跑的解密任务，快速反复进出会话时不会堆积多个全量解密把主线程/动画拖卡。 */
    private val decryptJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()

    // 刷新并发合并：同一时刻只允许一个 bootstrap 请求在飞，其余调用复用同一个结果，避免重连/轮询同时打爆服务端
    private val refreshGate = Any()
    private var refreshInFlight: kotlinx.coroutines.CompletableDeferred<ApiResult<Unit>>? = null
    private val applyMutex = kotlinx.coroutines.sync.Mutex()
    private var fullSyncJob: Job? = null
    @Volatile
    private var lastRefreshSuccessAt = 0L

    /** 用户设置里的端到端加密开关，由 UI 层同步进来。 */
    @Volatile
    var e2eEnabled: Boolean = true

    private val _appEvents = MutableSharedFlow<AppEvent>(extraBufferCapacity = 64)
    val appEvents: SharedFlow<AppEvent> = _appEvents

    /** 服务端下发 `app:config`（热更新配置变更）时触发，界面据此立即重新拉取配置。 */
    private val _hotConfigUpdates = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val hotConfigUpdates: SharedFlow<Unit> = _hotConfigUpdates

    /**
     * 服务端通过 WS 实时推送客户端新版本（app:update / app:release / version:update 等）时触发：
     * 推送体若带完整版本清单（versionName/versionCode/apkUrl…）则直接下发该对象，否则为 null，由界面调用版本检查接口。
     */
    private val _updatePushes = MutableSharedFlow<JsonObject?>(extraBufferCapacity = 4)
    val updatePushes: SharedFlow<JsonObject?> = _updatePushes

    /** AI 助手在会话中返回的客户端动作（打电话 / 清缓存 / 打开页面 / 全球加速）。 */
    private val _assistantActions = MutableSharedFlow<List<JsonObject>>(extraBufferCapacity = 6)
    val assistantActions: SharedFlow<List<JsonObject>> = _assistantActions

    /** AI 流式回复临时文本（conversationId → 当前累计内容），收到最终 message:new 后清除。 */
    private val _aiStreams = MutableStateFlow<Map<String, String>>(emptyMap())
    val aiStreams: StateFlow<Map<String, String>> = _aiStreams

    /** 正在输入状态：conversationId → (userId → 最近一次 typing 活跃时间)。 */
    private val _typing = MutableStateFlow<Map<String, Map<String, Long>>>(emptyMap())
    val typing: StateFlow<Map<String, Map<String, Long>>> = _typing

    private var identityRefreshScheduled = false
    private var retryJob: kotlinx.coroutines.Job? = null
    private var keyPollJob: Job? = null
    /** 密钥补同步的退避步数：限制自动重试次数，避免永久无法解密的历史消息造成 bootstrap 轮询风暴。 */
    private var keyPollStep = 0
    private var identityRefreshAttempts = 0
    private var lastIdentityRefreshAt = 0L
    private var keyUpdateSyncJob: Job? = null
    private var lastKeyUpdateSyncAt = 0L
    private var lastSnapshotAt = 0L

    @Volatile
    private var lastKeySyncRequestAt = 0L

    private val _bootstrap = MutableStateFlow(WeBootstrap.Empty)
    val bootstrap: StateFlow<WeBootstrap> = _bootstrap

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    private val _error = MutableStateFlow<ApiError?>(null)
    val error: StateFlow<ApiError?> = _error

    // 启动/断线重连期间保持 Connecting（界面不提示），连续失败或持续离线后才切换 Offline
    private val _connection = MutableStateFlow(ConnectionState.Connecting)
    val connection: StateFlow<ConnectionState> = _connection

    private val _messages = MutableStateFlow<Map<String, List<WeMessage>>>(emptyMap())
    val messages: StateFlow<Map<String, List<WeMessage>>> = _messages

    private val _hasMore = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val hasMore: StateFlow<Map<String, Boolean>> = _hasMore

    private val _loadingHistory = MutableStateFlow<Set<String>>(emptySet())
    val loadingHistory: StateFlow<Set<String>> = _loadingHistory

    private val started = MutableStateFlow(false)

    /** 实时通道连续失败次数与延迟暴露离线的计时器：短暂抖动只在后台静默重连。 */
    private var realtimeFailures = 0
    private var offlineRevealJob: Job? = null

    fun start(token: String) {
        if (started.value) return
        started.value = true
        realtimeFailures = 0
        keyPollStep = 0
        identityRefreshAttempts = 0
        offlineRevealJob?.cancel()
        offlineRevealJob = null
        _connection.value = ConnectionState.Connecting
        realtime.start(token)
        scope.launch { collectRealtime() }
        scope.launch {
            // 先读本地快照秒开界面，再做增量刷新；首次账号再在后台补全量同步
            applySnapshotCacheIfAny()
            refresh()
        }
        startKeyPolling()
    }

    fun stop() {
        started.value = false
        persistPlainCache()
        decryptJobs.values.forEach { it.cancel() }
        decryptJobs.clear()
        keyPollJob?.cancel()
        keyPollJob = null
        offlineRevealJob?.cancel()
        offlineRevealJob = null
        realtimeFailures = 0
        realtime.stop()
        _connection.value = ConnectionState.Offline
    }

    /**
     * 端到端加密密钥轮询：只要还有解不开的加密消息、本机设备公钥尚未进目录，或存在加密会话，
     * 就持续定期补拉目录与消息信封并强制补齐信封，直到同步成功（不依赖 WS 一次送达）。
     */
    private fun startKeyPolling() {
        if (keyPollJob?.isActive == true) return
        keyPollJob = scope.launch {
            while (isActive && started.value) {
                val failed = failedE2eByConversation()
                val missingOwnKey = !e2e.serverHasOurDeviceKey()
                val needWork = failed.isNotEmpty() || missingOwnKey
                // 退避节奏 4s → 8s → 15s → 30s，最多自动补同步 4 次；之后只在 keys:update / 重连时重置。
                // 之前只要存在一条永久无法解密的旧消息，就会每 30 秒拉一次 300KB+ 的整份 bootstrap，
                // 在移动网络/加速隧道里打满带宽，导致发消息/视频时 WS 频繁掉线重连。
                val delayMs = when {
                    !needWork -> {
                        keyPollStep = 0
                        60_000L
                    }
                    keyPollStep == 0 -> 4_000L
                    keyPollStep == 1 -> 8_000L
                    keyPollStep == 2 -> 15_000L
                    keyPollStep == 3 -> 30_000L
                    else -> 60_000L
                }
                delay(delayMs)
                if (!started.value) break
                val failedNow = failedE2eByConversation()
                val missingNow = !e2e.serverHasOurDeviceKey()
                if (failedNow.isEmpty() && !missingNow) {
                    keyPollStep = 0
                    // 常规情况下只做本地信封补齐（内部有 2 秒节流），不发任何网络请求
                    runCatching { e2e.syncEnvelopes(_bootstrap.value.conversations, _messages.value, force = false) }
                    continue
                }
                if (keyPollStep >= 4) continue
                keyPollStep += 1
                runCatching { syncKeyStateLightweight(failedNow, missingNow) }
            }
        }
    }

    /** 当前仍解密失败的消息（按会话分组），只用于轻量补同步，不再触发整份 bootstrap。 */
    private fun failedE2eByConversation(): List<Pair<String, List<String>>> =
        _messages.value.mapNotNull { (cid, list) ->
            val ids = list.filter { it.e2eEncrypted && it.plaintext == null && it.e2eFailed && !it.recalled }
                .map { it.id }
            if (ids.isEmpty()) null else cid to ids
        }

    /** 只拉取轻量密钥目录（几 KB），替代为了刷新目录而整份 bootstrap（300KB+）。 */
    private suspend fun refreshKeyDirectory(): Boolean {
        val res = runApiSuspend { api.e2eDirectory() }
        if (res !is ApiResult.Ok) return false
        val obj = res.value as? JsonObject ?: return false
        val dir = org.wepo2021.office.core.crypto.E2eKeyDirectory.parse(obj)
        if (dir.deviceKeys.isEmpty() && dir.publicKeys.isEmpty()) return false
        e2e.updateDirectory(dir)
        return true
    }

    /**
     * 轻量密钥补同步：登记本机缺失公钥 → 拉密钥目录 → 仅对存在解密失败消息的会话补拉最近一页消息并重解。
     * 全程不请求 /api/bootstrap，避免移动网络下的大包轮询拖垮实时连接。
     */
    private suspend fun syncKeyStateLightweight(
        failed: List<Pair<String, List<String>>>,
        missingOwnKey: Boolean,
    ) {
        val meId = _bootstrap.value.me?.id.orEmpty()
        if (meId.isBlank()) return
        if (missingOwnKey) {
            runCatching { e2e.prepareIdentity(meId, auth.loginPassword) }
        }
        refreshKeyDirectory()
        if (failed.isEmpty()) return
        failed.forEach { (cid, _) ->
            val res = runApiSuspend { api.messages(cid, limit = 60) }
            if (res !is ApiResult.Ok) return@forEach
            val page = parseMessagePage(res.value, cid)
            if (page.isEmpty()) return@forEach
            val decrypted = runCatching {
                e2e.decryptAll(mapOf(cid to page), _bootstrap.value.conversations)[cid]
            }.getOrNull() ?: page
            val updates = decrypted.associateBy { it.id }
            if (messagesFor(cid).isEmpty()) return@forEach
            var changed = false
            // 只把解出的明文/信封增量回填到当前最新列表，绝不用旧快照覆盖期间新增的消息
            updateMessages(cid) { current ->
                val next = current.map { cur ->
                    val upd = updates[cur.id] ?: return@map cur
                    if (!cur.e2eEncrypted) return@map cur
                    val plaintext = cur.plaintext ?: upd.plaintext
                    val failedNow = if (plaintext != null) false else upd.e2eFailed
                    val envelopes = if (cur.keyEnvelopes.isEmpty()) upd.keyEnvelopes else cur.keyEnvelopes
                    if (cur.content == upd.content && cur.iv == upd.iv && cur.e2e == upd.e2e &&
                        cur.keyEnvelopes == envelopes && cur.e2eEncrypted == upd.e2eEncrypted &&
                        cur.plaintext == plaintext && cur.e2eFailed == failedNow
                    ) {
                        return@map cur
                    }
                    changed = true
                    cur.copy(
                        content = upd.content,
                        iv = upd.iv,
                        e2e = upd.e2e,
                        keyEnvelopes = envelopes,
                        e2eEncrypted = upd.e2eEncrypted,
                        plaintext = plaintext,
                        e2eFailed = failedNow,
                    )
                }
                next
            }
            if (!changed) return@forEach
            _bootstrap.value = _bootstrap.value.copy(
                conversations = recomputePreviews(_bootstrap.value.conversations, _messages.value),
            )
            runCatching {
                e2e.syncEnvelopes(_bootstrap.value.conversations, mapOf(cid to messagesFor(cid)), force = true)
            }
        }
    }

    /**
     * 全部消息列表变更的唯一写入口：始终基于最新的 `_messages` 做原子替换（CAS），
     * 任何异步回调（解密、刷新、分页、WS）都只允许增量合并，禁止用旧快照整体覆盖，
     * 从根源上杜绝「发出/收到的消息气泡出现后又被旧列表覆盖消失」。
     */
    private fun updateMessages(conversationId: String, transform: (List<WeMessage>) -> List<WeMessage>) {
        _messages.update { map ->
            val current = map[conversationId].orEmpty()
            val next = transform(current)
            if (next == current) map else map + (conversationId to next)
        }
    }

    /** 同会话消息排序：按时间升序，时间相同保持原有先后（稳定），避免客户端/服务器时钟差导致跳动。 */
    private fun sortMessages(list: List<WeMessage>): List<WeMessage> =
        list.sortedBy { if (it.createdAt > 0L) it.createdAt else Long.MAX_VALUE }

    /**
     * 把 incoming（服务端快照/分页/WS 确认消息）增量合并进 current（本机最新列表）：
     * - 同 id 或同 clientId 视为同一条消息：保留本机已解出的明文、本地路径、语音转写等本机信息；
     * - incoming 中没有的本机消息（发送中的乐观消息、已加载的更早分页、失败待重试消息）一律保留；
     * - 合并结果去重后按时间排序。该函数只做“并集+更新”，永远不会丢消息。
     */
    private fun mergeMessageLists(current: List<WeMessage>, incoming: List<WeMessage>): List<WeMessage> {
        if (incoming.isEmpty()) return current
        if (current.isEmpty()) return sortMessages(incoming.distinctBy { it.id.ifBlank { it.clientId ?: "" } })
        val byId = HashMap<String, WeMessage>(current.size * 2)
        val byClientId = HashMap<String, WeMessage>()
        current.forEach { m ->
            if (m.id.isNotBlank()) byId[m.id] = m
            m.clientId?.let { cid -> if (!byClientId.containsKey(cid)) byClientId[cid] = m }
        }
        val usedIds = HashSet<String>()
        val result = ArrayList<WeMessage>(maxOf(current.size, incoming.size) + 4)
        val incomingIds = HashSet<String>()
        for (inc in incoming) {
            val matched = (
                byId[inc.id]
                    ?: inc.clientId?.let { byClientId[it] }
                )?.takeIf { it.id.isBlank() || it.id !in usedIds }
            if (matched != null) {
                usedIds.add(matched.id)
                val plaintext = inc.plaintext ?: matched.plaintext
                result.add(
                    inc.copy(
                        plaintext = plaintext,
                        e2eFailed = if (plaintext != null) false else inc.e2eFailed,
                        // 保留本机已下载/缓存的媒体、转写与本地发送态信息
                        localPath = matched.localPath ?: inc.localPath,
                        transcript = inc.transcript ?: matched.transcript,
                        burned = inc.burned || matched.burned,
                        // 本机明文已知但服务端未携带时仍按本机内容展示
                        content = if (inc.content.isBlank() && inc.type == "text" && !inc.e2eEncrypted &&
                            !inc.burned && !inc.recalled && matched.content.isNotBlank()
                        ) matched.content else inc.content,
                        keyEnvelopes = if (inc.keyEnvelopes.isEmpty()) matched.keyEnvelopes else inc.keyEnvelopes,
                    ),
                )
                if (inc.id.isNotBlank()) incomingIds.add(inc.id)
            } else {
                result.add(inc)
                if (inc.id.isNotBlank()) incomingIds.add(inc.id)
            }
        }
        val confirmedClientIds = incoming.mapNotNull { it.clientId }.toSet()
        current.forEach { local ->
            if (local.id !in usedIds && local.id !in incomingIds) {
                // 已被服务端确认消息（同 clientId）取代的本地乐观占位不再保留
                if (local.id.startsWith("local:") && local.clientId != null && local.clientId in confirmedClientIds) return@forEach
                result.add(local)
            }
        }
        // 同 id 去重（保留先出现的版本）
        val seenIds = HashSet<String>()
        val deduped = result.filter { m ->
            if (m.id.isNotBlank() && !seenIds.add(m.id)) return@filter false
            true
        }
        return sortMessages(deduped)
    }

    /** 把服务端快照增量合并进当前消息状态（provisional/decrypted 两次调用都走这里，永远基于最新列表）。 */
    private fun applyServerSnapshot(
        server: Map<String, List<WeMessage>>,
        conversations: List<WeConversation>,
        knownPlain: Map<String, String> = emptyMap(),
    ) {
        val snapshot = HashMap<String, List<WeMessage>>()
        conversations.forEach { conv ->
            val fresh = server[conv.id].orEmpty()
            if (fresh.isEmpty()) return@forEach
            snapshot[conv.id] = if (knownPlain.isEmpty()) fresh else fresh.map { message ->
                val cached = knownPlain[message.id]
                if (message.e2eEncrypted && message.plaintext == null && cached != null) {
                    message.copy(plaintext = cached, e2eFailed = false)
                } else {
                    message
                }
            }
        }
        if (snapshot.isNotEmpty()) {
            _messages.update { current ->
                val out = HashMap(current)
                snapshot.forEach { (cid, fresh) ->
                    out[cid] = mergeMessageLists(current[cid].orEmpty(), fresh)
                }
                out
            }
        }
        _bootstrap.value = _bootstrap.value.copy(
            conversations = recomputePreviews(_bootstrap.value.conversations, _messages.value),
        )
    }

    /** 收到 keys:update：合并短时间内的多次广播，仅补目录+信封，不整份刷新 bootstrap。 */
    private fun scheduleKeyUpdateSync() {
        if (keyUpdateSyncJob?.isActive == true) return
        if (System.currentTimeMillis() - lastKeyUpdateSyncAt < 5_000L) return
        keyUpdateSyncJob = scope.launch {
            delay(800)
            lastKeyUpdateSyncAt = System.currentTimeMillis()
            runCatching {
                refreshKeyDirectory()
                e2e.syncEnvelopes(_bootstrap.value.conversations, _messages.value, force = true)
            }
        }
    }

    private var refreshSoonJob: Job? = null
    private var refreshSoonQueued = false
    private var refreshSoonForce = false

    /** 后台刷新，不阻塞调用方；合并并发请求，进行中再次调用会在本轮结束后补刷一次。 */
    fun refreshSoon(forceKeySync: Boolean = false) {
        if (refreshSoonJob?.isActive == true) {
            refreshSoonQueued = true
            if (forceKeySync) refreshSoonForce = true
            return
        }
        if (forceKeySync) refreshSoonForce = true
        refreshSoonJob = scope.launch {
            do {
                refreshSoonQueued = false
                val force = refreshSoonForce
                refreshSoonForce = false
                refresh(forceKeySync = force)
            } while (refreshSoonQueued)
        }
    }

    /* -------------------- 写操作后的立即本地状态更新（不等全量 bootstrap 刷新） -------------------- */

    fun userNameMap(): Map<String, String> {
        val b = _bootstrap.value
        val map = HashMap<String, String>()
        b.users.forEach { map[it.id] = it.name }
        b.friends.forEach { map[it.id] = it.name }
        b.me?.let { map[it.id] = it.name }
        return map
    }

    /** 资料（姓名/职务/头像/封面/手机号）修改后立即同步到 me、成员列表、好友与单聊会话。 */
    fun applyUserUpdate(user: WeUser) {
        val b = _bootstrap.value
        val online = b.users.firstOrNull { it.id == user.id }?.online ?: b.me?.online ?: user.online
        // 写操作返回的用户对象通常只有 deptId，这里兜底保留/回填部门名，避免更新资料后部门变空
        val deptName = user.deptName?.takeIf { it.isNotBlank() }
            ?: b.departments.firstOrNull { it.id == user.deptId }?.name
            ?: b.users.firstOrNull { it.id == user.id }?.deptName?.takeIf { it.isNotBlank() }
            ?: b.me?.takeIf { it.id == user.id }?.deptName?.takeIf { it.isNotBlank() }
        val patched = user.copy(online = online, deptName = deptName ?: user.deptName)
        _bootstrap.value = b.copy(
            me = b.me?.let { if (it.id == patched.id) patched else it } ?: patched,
            users = b.users.map { if (it.id == patched.id) patched else it },
            friends = b.friends.map { if (it.id == patched.id) patched else it },
            conversations = b.conversations.map { conv ->
                if (conv.peerId == patched.id) {
                    conv.copy(
                        name = if (conv.isGroup) conv.name else patched.name.ifBlank { conv.name },
                        avatarUrl = patched.avatarUrl,
                    )
                } else conv
            },
        )
    }

    fun applyApproval(approval: WeApproval) {
        val b = _bootstrap.value
        val list = if (b.approvals.any { it.id == approval.id }) {
            b.approvals.map { if (it.id == approval.id) approval else it }
        } else {
            listOf(approval) + b.approvals
        }
        _bootstrap.value = b.copy(approvals = list)
    }

    fun applyDocument(document: WeDocument) {
        val b = _bootstrap.value
        val list = if (b.documents.any { it.id == document.id }) {
            b.documents.map { if (it.id == document.id) document else it }
        } else {
            listOf(document) + b.documents
        }
        _bootstrap.value = b.copy(documents = list)
    }

    fun applyDriveItem(item: WeDriveItem) {
        val b = _bootstrap.value
        val list = if (b.drive.any { it.id == item.id }) {
            b.drive.map { if (it.id == item.id) item else it }
        } else {
            b.drive + item
        }
        _bootstrap.value = b.copy(drive = list)
    }

    fun patchDriveItem(id: String, transform: (WeDriveItem) -> WeDriveItem) {
        val b = _bootstrap.value
        _bootstrap.value = b.copy(drive = b.drive.map { if (it.id == id) transform(it) else it })
    }

    fun removeDriveItem(id: String) {
        val b = _bootstrap.value
        val removed = HashSet<String>()
        removed.add(id)
        var changed = true
        while (changed) {
            changed = false
            b.drive.forEach { item ->
                if (item.parentId != null && item.parentId in removed && item.id !in removed) {
                    removed.add(item.id)
                    changed = true
                }
            }
        }
        _bootstrap.value = b.copy(drive = b.drive.filterNot { it.id in removed })
    }

    fun applyMeeting(meeting: WeMeeting) {
        val b = _bootstrap.value
        val list = if (b.meetings.any { it.id == meeting.id }) {
            b.meetings.map { if (it.id == meeting.id) meeting else it }
        } else {
            listOf(meeting) + b.meetings
        }
        _bootstrap.value = b.copy(meetings = list)
    }

    fun applyEvent(event: WeEvent) {
        val b = _bootstrap.value
        val list = if (b.events.any { it.id == event.id }) {
            b.events.map { if (it.id == event.id) event else it }
        } else {
            b.events + event
        }
        _bootstrap.value = b.copy(events = list)
    }

    fun removeEvent(id: String) {
        val b = _bootstrap.value
        _bootstrap.value = b.copy(events = b.events.filterNot { it.id == id })
    }

    fun applyTodo(todo: WeTodo) {
        val b = _bootstrap.value
        val list = if (b.todos.any { it.id == todo.id }) {
            b.todos.map { if (it.id == todo.id) todo else it }
        } else {
            b.todos + todo
        }
        _bootstrap.value = b.copy(todos = list)
    }

    fun patchTodo(id: String, transform: (WeTodo) -> WeTodo) {
        val b = _bootstrap.value
        _bootstrap.value = b.copy(todos = b.todos.map { if (it.id == id) transform(it) else it })
    }

    fun removeTodo(id: String) {
        val b = _bootstrap.value
        _bootstrap.value = b.copy(todos = b.todos.filterNot { it.id == id })
    }

    fun applyAttendance(record: WeAttendanceRecord) {
        val b = _bootstrap.value
        val list = if (b.attendance.any { it.id == record.id || it.date == record.date }) {
            b.attendance.map { if (it.id == record.id || it.date == record.date) record else it }
        } else {
            listOf(record) + b.attendance
        }
        _bootstrap.value = b.copy(attendance = list.sortedByDescending { it.date })
    }

    fun applyMoment(moment: WeMoment) {
        val b = _bootstrap.value
        val list = if (b.moments.any { it.id == moment.id }) {
            b.moments.map { if (it.id == moment.id) moment else it }
        } else {
            listOf(moment) + b.moments
        }
        _bootstrap.value = b.copy(moments = list)
    }

    fun removeMoment(id: String) {
        val b = _bootstrap.value
        _bootstrap.value = b.copy(moments = b.moments.filterNot { it.id == id })
    }

    fun applyFriendRequest(request: WeFriendRequest) {
        val b = _bootstrap.value
        val list = if (b.friendRequests.any { it.id == request.id }) {
            b.friendRequests.map { if (it.id == request.id) request else it }
        } else {
            b.friendRequests + request
        }
        _bootstrap.value = b.copy(friendRequests = list)
    }

    fun removeFriendRequest(id: String) {
        val b = _bootstrap.value
        _bootstrap.value = b.copy(friendRequests = b.friendRequests.filterNot { it.id == id })
    }

    fun applyFriendAccepted(other: WeUser) {
        val b = _bootstrap.value
        val friends = if (b.friends.any { it.id == other.id }) b.friends.map { if (it.id == other.id) other else it } else b.friends + other
        _bootstrap.value = b.copy(friends = friends)
    }

    fun dropFriend(userId: String) {
        val b = _bootstrap.value
        _bootstrap.value = b.copy(friends = b.friends.filterNot { it.id == userId })
    }

    fun applyConversation(conv: WeConversation) {
        val b = _bootstrap.value
        val list = if (b.conversations.any { it.id == conv.id }) {
            b.conversations.map { if (it.id == conv.id) conv else it }
        } else listOf(conv) + b.conversations
        _bootstrap.value = b.copy(conversations = list)
    }

    fun removeConversation(id: String) {
        val b = _bootstrap.value
        _bootstrap.value = b.copy(conversations = b.conversations.filterNot { it.id == id })
    }

    suspend fun refresh(forceKeySync: Boolean = false): ApiResult<Unit> {
        // 单飞合并：并发调用复用同一个在飞请求，避免 WS 重连、保活轮询、页面恢复同时触发多个 bootstrap
        var owner: kotlinx.coroutines.CompletableDeferred<ApiResult<Unit>>? = null
        var waiter: kotlinx.coroutines.CompletableDeferred<ApiResult<Unit>>? = null
        synchronized(refreshGate) {
            val cur = refreshInFlight
            if (cur == null) {
                val d = kotlinx.coroutines.CompletableDeferred<ApiResult<Unit>>()
                refreshInFlight = d
                owner = d
                waiter = d
            } else {
                waiter = cur
            }
        }
        val mine = owner ?: return waiter!!.await()
        var result: ApiResult<Unit> = ApiResult.Err(ApiErrors.map(400, message = "同步失败"))
        try {
            result = doRefresh(forceKeySync)
            return result
        } finally {
            synchronized(refreshGate) { if (refreshInFlight === mine) refreshInFlight = null }
            mine.complete(result)
        }
    }

    private suspend fun doRefresh(forceKeySync: Boolean): ApiResult<Unit> {
        val hadData = _bootstrap.value.me != null
        if (!hadData) _loading.value = true
        // 统一先走轻量 bootstrap（每会话最近 60 条，全量业务数据）保证首屏秒开；
        // 全量历史消息改为首屏渲染完成后再后台低优先级补拉，避免首次进入长时间卡在「正在同步工作区」。
        // 原始 JSON 只在本地保留到写入磁盘快照为止，不挂进 WeBootstrap 常驻内存。
        var rawForSnapshot: JsonElement? = null
        val result = runApiSuspend {
            val raw = api.bootstrap(full = false)
            rawForSnapshot = raw
            BootstrapParser.parse(raw)
        }
        when (result) {
            is ApiResult.Ok -> {
                val value = result.value
                applyMutex.withLock {
                    applyBootstrap(value, fullSync = false)
                    // 预览/列表只解最近 24 条/会话；更早历史在打开会话时按需解密
                    prepareEncryption(value, forceKeySync, maxDecryptPerConversation = 24)
                }
                _error.value = null
                lastRefreshSuccessAt = System.currentTimeMillis()
                retryJob?.cancel()
                retryJob = null
                rawForSnapshot?.let { raw ->
                    saveSnapshot(raw)
                }
                rawForSnapshot = null
                val syncedId = value.me?.id?.takeIf { it.isNotBlank() } ?: currentUserId()
                if (!syncedId.isNullOrBlank() && !hasFullSynced(syncedId)) {
                    scheduleBackgroundFullSync(syncedId)
                }
                autoRejectBlockedRequests(value.friendRequests)
            }
            is ApiResult.Err -> {
                _error.value = result.error
                if (result.error.kind == org.wepo2021.office.core.net.ApiErrorKind.Unauthorized) {
                    auth.forceSignOut()
                } else if (result.error.retryable) {
                    scheduleRefreshRetry()
                }
            }
        }
        _loading.value = false
        return when (result) {
            is ApiResult.Ok -> ApiResult.Ok(Unit)
            is ApiResult.Err -> ApiResult.Err(result.error)
        }
    }

    /** 首次账号全量补拉：在首屏渲染后延迟执行，不阻塞界面；成功后写入全量标记。 */
    private fun scheduleBackgroundFullSync(userId: String) {
        synchronized(refreshGate) {
            if (fullSyncJob?.isActive == true) return
        }
        fullSyncJob = scope.launch {
            // 按用户 id 打散 3~13 秒，避免所有升级用户在同一时刻并发全量同步压垮服务端
            val stagger = ((userId.hashCode().toLong() and 0x7FFFFFFFL) % 10_000L)
            delay(3_000L + stagger)
            runCatching { performBackgroundFullSync(userId) }
        }
    }

    private suspend fun performBackgroundFullSync(userId: String) {
        if (hasFullSynced(userId)) return
        val result = runApiSuspend { BootstrapParser.parse(api.bootstrap(full = true)) }
        if (result !is ApiResult.Ok) return
        val value = result.value
        val serverFull = value.fullSync
        applyMutex.withLock {
            applyBootstrap(value, fullSync = serverFull)
            prepareEncryption(value, forceKeySync = false, maxDecryptPerConversation = 24)
        }
        if (serverFull) {
            val syncedId = value.me?.id?.takeIf { it.isNotBlank() } ?: userId
            markFullSynced(syncedId)
        }
    }

    /** 二次进入：优先读本地工作区快照秒开列表，网络刷新随后在后台完成并覆盖。 */
    private suspend fun applySnapshotCacheIfAny() {
        val file = cacheFile ?: return
        if (_bootstrap.value.me != null) return
        val cached = withContext(Dispatchers.IO) {
            runCatching {
                if (!file.exists()) return@runCatching null
                val age = System.currentTimeMillis() - file.lastModified()
                if (age > 7L * 24 * 3600 * 1000) return@runCatching null
                BootstrapParser.parse(WeJson.parseToJsonElement(file.readText())).takeIf { it.me != null }
            }.getOrNull()
        } ?: return
        if (_bootstrap.value.me != null) return
        applyMutex.withLock {
            applyBootstrap(cached, fullSync = false)
            prepareEncryption(cached, forceKeySync = false, maxDecryptPerConversation = 24)
        }
    }

    private fun saveSnapshot(raw: JsonElement) {
        val file = cacheFile ?: return
        val now = System.currentTimeMillis()
        if (now - lastSnapshotAt < 20_000L) return
        lastSnapshotAt = now
        scope.launch(Dispatchers.IO) {
            runCatching {
                file.parentFile?.mkdirs()
                val tmp = java.io.File(file.parentFile, file.name + ".tmp")
                tmp.writeText(raw.toString())
                if (file.exists()) file.delete()
                tmp.renameTo(file)
            }
        }
    }

    /** 当前账号 id：优先取已同步的 me，其次取本地会话缓存，用于判断该账号是否已完成首次全量同步。 */
    private fun currentUserId(): String? {
        _bootstrap.value.me?.id?.takeIf { it.isNotBlank() }?.let { return it }
        auth.cachedUser?.id?.takeIf { it.isNotBlank() }?.let { return it }
        return when (val state = auth.state.value) {
            is AuthState.SignedIn -> state.user.id
            is AuthState.Frozen -> state.user.id
            else -> null
        }?.takeIf { it.isNotBlank() }
    }

    private fun hasFullSynced(userId: String): Boolean =
        localPrefs?.getBoolean(KEY_FULL_SYNC_PREFIX + userId, false) ?: true

    private fun markFullSynced(userId: String) {
        localPrefs?.edit()?.putBoolean(KEY_FULL_SYNC_PREFIX + userId, true)?.apply()
    }

    private fun scheduleRefreshRetry() {
        if (retryJob?.isActive == true) return
        retryJob = scope.launch {
            // 失败重试克制次数并退避，避免服务端抖动时所有客户端密集重试形成雪崩
            val delays = longArrayOf(3_000, 8_000, 15_000)
            for (delayMs in delays) {
                delay(delayMs)
                if (_error.value == null) return@launch
                runCatching { refresh() }
                if (_error.value == null) return@launch
            }
        }
    }

    private fun applyBootstrap(value: WeBootstrap, fullSync: Boolean = false) {
        // 服务端会话对象不含客户端计算的最近消息摘要：刷新瞬间先沿用旧摘要/时间，
        // 等 prepareEncryption 用合并后的消息重算，避免聊天列表消息突然空白然后再出现。
        val previousById = _bootstrap.value.conversations.associateBy { it.id }
        val preserved = value.conversations.map { conv ->
            val old = previousById[conv.id] ?: return@map conv
            if (conv.lastMessagePreview.isBlank() && old.lastMessagePreview.isNotBlank()) {
                conv.copy(
                    lastMessagePreview = old.lastMessagePreview,
                    lastMessageAt = if (conv.lastMessageAt > 0L) conv.lastMessageAt else old.lastMessageAt,
                )
            } else conv
        }
        _bootstrap.value = value.copy(conversations = preserved)
        value.me?.let(auth::onBootstrapUser)
        // 服务端黑名单同步到本地（旧服务端没有 blockedIds 字段时为 null，保留本地数据）
        value.blockedIds?.let { list -> blocks?.syncFromServer(list.toSet()) }
        if (value.conversations.isNotEmpty()) {
            if (fullSync) {
                // 首次全量同步已拿回所有会话的全部历史消息，不再按 60 条分页标记「还有更多」
                _hasMore.value = _hasMore.value + value.conversations.associate { it.id to false }
            } else {
                _hasMore.value = _hasMore.value + value.messagesByConversation.mapValues { it.value.size >= 60 }
            }
        }
    }

    /**
     * 身份与解密：登记/恢复设备密钥 → 解开 bootstrap 里的加密消息 → 补齐缺失密钥信封。
     * 任何一步失败都不阻塞正常消息浏览，解密失败的条目保留明确的失败标记。
     * 合并服务端最新一页与本机已加载的更早历史/发送中的乐观消息，轮询刷新不会清掉翻上去的历史。
     */
    private suspend fun prepareEncryption(
        value: WeBootstrap,
        forceKeySync: Boolean = false,
        maxDecryptPerConversation: Int? = null,
    ) {
        val meId = value.me?.id.orEmpty()
        if (meId.isBlank()) return
        e2e.updateDirectory(value.keyDirectory)
        e2e.updateConversationStates(value.conversations)
        val knownPlain = buildKnownPlain()
        // 「清空本地所有聊天记录」的纯本地水位：只隐藏本机上早于水位的消息，不通知服务端、不影响其他设备
        val localCutoff = localClearedAllAt()
        val serverMessages = if (localCutoff > 0L) {
            value.messagesByConversation.mapValues { (_, list) ->
                list.filter { it.id.startsWith("local:") || it.createdAt > localCutoff }
            }
        } else {
            value.messagesByConversation
        }
        if (localCutoff > 0L) {
            // 修正会话的未读数与摘要：被本地清掉的历史不再计入未读、不再回显到列表预览
            _bootstrap.value = _bootstrap.value.copy(
                conversations = _bootstrap.value.conversations.map { conv ->
                    val kept = serverMessages[conv.id] ?: return@map conv
                    val unread = kept.count { msg ->
                        msg.senderId != meId && !msg.readBy.contains(meId) && !msg.recalled
                    }
                    val last = kept.lastOrNull()
                    conv.copy(
                        unread = unread,
                        lastMessagePreview = last?.safePreview ?: "",
                        lastMessageAt = last?.createdAt ?: conv.lastMessageAt,
                    )
                },
            ).let { b -> b.copy(unreadTotal = b.conversations.sumOf { it.unread }) }
        }
        // 先把服务端最新消息（带已知明文缓存）增量合并进当前列表：保留期间新收到/刚发出的消息，
        // 且不等待逐条解密，避免首次打开会话时显示空白或气泡闪现后消失。
        applyServerSnapshot(serverMessages, value.conversations, knownPlain)
        // 先完成消息合并与列表摘要更新（同步、无网络），再做可能耗时/联网的身份准备与解密：
        // 避免刷新时列表摘要长时间空白、看起来像消息被“吞掉”，过一会儿才重新出现。
        runCatching { e2e.prepareIdentity(meId, auth.loginPassword) }
        if (!e2e.serverHasOurDeviceKey() && !identityRefreshScheduled && identityRefreshAttempts < 3 &&
            System.currentTimeMillis() - lastIdentityRefreshAt > 8_000L
        ) {
            // 刚注册的本机设备公钥还没进目录：最多补拉 3 次轻量密钥目录（不再整份刷新 bootstrap）
            identityRefreshScheduled = true
            lastIdentityRefreshAt = System.currentTimeMillis()
            identityRefreshAttempts += 1
            scope.launch {
                delay(1_500)
                identityRefreshScheduled = false
                runCatching { refreshKeyDirectory() }
            }
        }
        val decrypted = runCatching {
            e2e.decryptAll(
                serverMessages,
                value.conversations,
                knownPlain,
                maxPerConversation = maxDecryptPerConversation,
            )
        }.getOrDefault(serverMessages)
        // 新解出的明文写入本地明文缓存，下次进入 APP 直接命中缓存，不再重复解密
        decrypted.forEach { (_, list) ->
            list.forEach { m -> if (m.e2eEncrypted && m.plaintext != null) rememberPlain(m.id, m.plaintext) }
        }
        // 第二遍同样基于“当前最新列表”增量合并，并带上明文缓存，避免覆盖期间新到的消息或丢失已解出的明文
        applyServerSnapshot(decrypted, value.conversations, buildKnownPlain())
        val merged = _messages.value
        scope.launch {
            runCatching { e2e.syncEnvelopes(_bootstrap.value.conversations, merged, force = forceKeySync) }
        }
        // bootstrap 里的 messagesByConversation 只用于合并/解密：完成后立即释放，
        // 避免全量历史（数千条消息）同时挂在 bootstrap 和 _messages 两处长期占内存、触发 GC 掉帧。
        if (_bootstrap.value.messagesByConversation.isNotEmpty()) {
            _bootstrap.value = _bootstrap.value.copy(messagesByConversation = emptyMap())
        }
    }

    private fun localClearedAllAt(): Long = localPrefs?.getLong(KEY_LOCAL_CLEAR_ALL, 0L) ?: 0L

    private fun plainCacheFile(userId: String): java.io.File? {
        val base = cacheFile ?: return null
        val dir = base.parentFile ?: return null
        return java.io.File(dir, "e2e_plain_$userId.json")
    }

    /** 加载当前账号的明文缓存（每个账号一次）；旧版本无缓存时自动忽略。 */
    private fun ensurePlainCacheLoaded() {
        val uid = _bootstrap.value.me?.id?.takeIf { it.isNotBlank() }
            ?: auth.cachedUser?.id?.takeIf { it.isNotBlank() }
            ?: return
        if (plainCacheUser == uid) return
        plainCacheUser = uid
        plainCache.clear()
        runCatching {
            val raw = plainCacheFile(uid)?.takeIf { it.exists() && it.length() > 0L }?.readText()
                ?: localPrefs?.getString("e2e_plain_$uid", null)
                ?: return
            val obj = WeJson.parseToJsonElement(raw) as? JsonObject ?: return
            obj.forEach { (id, value) ->
                (value as? JsonPrimitive)?.content?.let { if (id.isNotBlank()) plainCache[id] = it }
            }
        }
    }

    private fun persistPlainCache() {
        if (!plainCacheDirty) return
        val uid = plainCacheUser ?: return
        plainCacheDirty = false
        val snapshot = HashMap(plainCache)
        runCatching {
            val json = buildJsonObject { snapshot.forEach { (k, v) -> put(k, v) } }.toString()
            val file = plainCacheFile(uid)
            if (file != null) {
                file.parentFile?.mkdirs()
                val tmp = java.io.File(file.parentFile, file.name + ".tmp")
                tmp.writeText(json)
                if (file.exists()) file.delete()
                tmp.renameTo(file)
            } else {
                localPrefs?.edit()?.putString("e2e_plain_$uid", json)?.apply()
            }
        }
    }

    /** 记住一条消息的本地明文（防抖写盘），后续进入 APP / 会话直接命中缓存。 */
    private fun rememberPlain(id: String, text: String?) {
        if (id.isBlank() || text == null) return
        if (text.length > 8000) return
        if (plainCache[id] == text) return
        if (plainCache.size > 12000) return
        plainCache[id] = text
        plainCacheDirty = true
        if (plainCacheSaveJob?.isActive == true) return
        plainCacheSaveJob = scope.launch {
            delay(900)
            persistPlainCache()
        }
    }

    private fun forgetPlain(id: String) {
        if (id.isBlank()) return
        if (plainCache.remove(id) != null) {
            plainCacheDirty = true
            if (plainCacheSaveJob?.isActive != true) {
                plainCacheSaveJob = scope.launch {
                    delay(900)
                    persistPlainCache()
                }
            }
        }
    }

    private fun buildKnownPlain(messages: Iterable<WeMessage>? = null, conversationId: String? = null): HashMap<String, String> {
        ensurePlainCacheLoaded()
        val knownPlain = HashMap<String, String>()
        knownPlain.putAll(plainCache)
        fun collect(list: List<WeMessage>?) {
            list?.forEach { m -> if (m.e2eEncrypted && m.plaintext != null) knownPlain[m.id] = m.plaintext }
        }
        if (conversationId != null) {
            collect(messagesFor(conversationId))
        } else {
            _messages.value.forEach { (_, list) -> collect(list) }
        }
        messages?.let { collect(it.toList()) }
        return knownPlain
    }

    /**
     * 清空本机所有会话的聊天记录（仅本地）：记录本地水位并立即清空内存中的全部消息与列表预览；
     * 服务端历史与其他设备不受影响，之后新到达的消息正常显示，旧服务端历史在本地不再回显。
     */
    fun clearAllLocalHistory() {
        val now = System.currentTimeMillis()
        localPrefs?.edit()?.putLong(KEY_LOCAL_CLEAR_ALL, now)?.apply()
        plainCache.clear()
        plainCacheDirty = true
        persistPlainCache()
        _messages.value = emptyMap()
        _hasMore.value = emptyMap()
        _loadingHistory.value = emptySet()
        _typing.value = emptyMap()
        _bootstrap.value = _bootstrap.value.copy(
            conversations = _bootstrap.value.conversations.map {
                it.copy(lastMessagePreview = "", unread = 0)
            },
        ).let { b -> b.copy(unreadTotal = 0) }
    }

    private fun recomputePreviews(
        conversations: List<WeConversation>,
        messages: Map<String, List<WeMessage>>,
    ): List<WeConversation> = conversations.map { conv ->
        val last = messages[conv.id]?.lastOrNull()
        if (last == null) conv
        else conv.copy(lastMessagePreview = last.safePreview, lastMessageAt = last.createdAt)
    }.sortedWith(compareByDescending<WeConversation> { it.pinned }.thenByDescending { it.lastMessageAt }).pinAiFourth()

    /**
     * 打开会话时主动补一次解密，并触发一次强制密钥同步（让本机持有的密钥为会话内其它设备补齐信封，
     * 也顺便拉取其它设备刚为本机补齐的信封），避免界面停在「正在解密…」。
     */
    fun ensureDecrypted(conversationId: String) {
        scheduleDecrypt(conversationId)
        val conv = conversation(conversationId)
        if (conv?.e2e != null) requestKeySyncSoon()
    }

    /** 触发一次强制刷新 + 信封补齐（3 秒内去重，避免频繁请求）。 */
    private fun requestKeySyncSoon() {
        val now = System.currentTimeMillis()
        if (now - lastKeySyncRequestAt < 3_000L) return
        lastKeySyncRequestAt = now
        scope.launch { runCatching { refresh(forceKeySync = true) } }
    }

    /**
     * 消息插入后异步补一次解密：
     * - 先用持久化明文缓存直接补全（本地发出的消息、历史已读消息直接命中，不再做 ECDH/AES）；
     * - 仍有缺失时才做批量解密；只对当前打开的会话做全量后台解密（离开会话立即取消），
     *   避免快速在多个会话间来回切换时堆积大量解密任务拖慢动画。
     */
    private fun scheduleDecrypt(conversationId: String) {
        decryptJobs[conversationId]?.cancel()
        val job = scope.launch {
            // 短暂合并：快速连续收到多条消息时只跑一次
            delay(60)
            val list = messagesFor(conversationId)
            if (list.none { it.e2eEncrypted && it.plaintext == null }) return@launch
            val knownPlain = buildKnownPlain(conversationId = conversationId)
            // 只收集「明文/失败标记/信封」补丁，不保存整份列表快照：
            // 解密期间可能又发出/收到新消息，写回时必须按消息 id 合并进最新列表，绝不能整体覆盖。
            val patches = HashMap<String, WeMessage>()
            list.forEach { m ->
                if (m.e2eEncrypted && m.plaintext == null) {
                    knownPlain[m.id]?.let { patches[m.id] = m.copy(plaintext = it, e2eFailed = false) }
                }
            }
            val stillPending = list.any { it.e2eEncrypted && it.plaintext == null && !patches.containsKey(it.id) }
            if (stillPending && conversationId == openConversationId) {
                val pendingList = list.map { patches[it.id] ?: it }
                val decrypted = runCatching {
                    e2e.decryptAll(mapOf(conversationId to pendingList), _bootstrap.value.conversations, knownPlain)[conversationId]
                }.getOrNull()
                if (decrypted != null) {
                    decrypted.forEach { m ->
                        if (m.e2eEncrypted && m.plaintext != null) {
                            rememberPlain(m.id, m.plaintext)
                            patches[m.id] = m
                        } else if (m.e2eEncrypted && patches[m.id] == null) {
                            patches[m.id] = m
                        }
                    }
                }
            }
            if (patches.isNotEmpty()) {
                var changed = false
                updateMessages(conversationId) { current ->
                    val next = current.map { cur ->
                        val upd = patches[cur.id] ?: return@map cur
                        val plaintext = cur.plaintext ?: upd.plaintext
                        val nextFailed = if (plaintext != null) false else upd.e2eFailed
                        val envelopes = if (cur.keyEnvelopes.isEmpty()) upd.keyEnvelopes else cur.keyEnvelopes
                        if (cur.plaintext == plaintext && cur.e2eFailed == nextFailed && cur.keyEnvelopes == envelopes) {
                            return@map cur
                        }
                        changed = true
                        cur.copy(plaintext = plaintext, e2eFailed = nextFailed, keyEnvelopes = envelopes)
                    }
                    next
                }
                if (changed) {
                    _bootstrap.value = _bootstrap.value.copy(
                        conversations = recomputePreviews(_bootstrap.value.conversations, _messages.value),
                    )
                }
            }
            decryptJobs.remove(conversationId)
        }
        decryptJobs[conversationId] = job
    }

    fun messagesFor(conversationId: String): List<WeMessage> =
        _messages.value[conversationId].orEmpty()

    fun conversation(conversationId: String): WeConversation? =
        _bootstrap.value.conversations.firstOrNull { it.id == conversationId }

    suspend fun loadHistory(conversationId: String, limit: Int = 60): ApiResult<Unit> {
        if (_loadingHistory.value.contains(conversationId)) return ApiResult.Ok(Unit)
        _loadingHistory.value = _loadingHistory.value + conversationId
        val existing = messagesFor(conversationId)
        val oldest = existing.firstOrNull()
        val result = runApiSuspend {
            api.messages(
                conversationId = conversationId,
                limit = limit,
                before = oldest?.createdAt?.takeIf { it > 0 }
                    ?.let { java.time.Instant.ofEpochMilli(it).toString() },
                beforeId = oldest?.id,
            )
        }
        _loadingHistory.value = _loadingHistory.value - conversationId
        return when (result) {
            is ApiResult.Ok -> {
                val rawPage = parseMessagePage(result.value, conversationId)
                val cutoff = localClearedAllAt()
                val page = if (cutoff > 0L) rawPage.filter { it.id.startsWith("local:") || it.createdAt > cutoff } else rawPage
                val hasMoreRemote = (result.value as? JsonObject)?.bool("hasMore") ?: (rawPage.size >= limit)
                if (page.isNotEmpty()) {
                    val knownPlain = buildKnownPlain(conversationId = conversationId)
                    val decryptedPage = runCatching {
                        e2e.decryptAll(
                            mapOf(conversationId to page),
                            _bootstrap.value.conversations,
                            knownPlain,
                        )[conversationId]
                    }.getOrNull() ?: page
                    decryptedPage.forEach { m ->
                        if (m.e2eEncrypted && m.plaintext != null) rememberPlain(m.id, m.plaintext)
                    }
                    // 分页结果与当前最新列表合并：请求期间新发出/新收到的消息不会被旧快照覆盖
                    updateMessages(conversationId) { current -> mergeMessageLists(current, decryptedPage) }
                    _bootstrap.value = _bootstrap.value.copy(
                        conversations = recomputePreviews(_bootstrap.value.conversations, _messages.value),
                    )
                }
                _hasMore.value = _hasMore.value + (conversationId to hasMoreRemote)
                scheduleDecrypt(conversationId)
                ApiResult.Ok(Unit)
            }
            is ApiResult.Err -> {
                if (result.error.kind == org.wepo2021.office.core.net.ApiErrorKind.Unauthorized) auth.forceSignOut()
                result
            }
        }
    }

    private fun parseMessagePage(element: kotlinx.serialization.json.JsonElement, conversationId: String): List<WeMessage> {
        val list = when (element) {
            is kotlinx.serialization.json.JsonArray -> element
            is JsonObject -> element.arr("messages", "items", "data")
            else -> kotlinx.serialization.json.JsonArray(emptyList())
        }
        return list.mapNotNull { (it as? JsonObject)?.let { o -> WeMessage.from(o, conversationId) } }
            .sortedBy { it.createdAt }
    }

    /**
     * 乐观发送：先本地插入，拿到服务端消息后按 clientId 去重替换，重复发送只出现一条。
     * 端到端加密开启且会话可加密时，正文以密文上行；本机同时留下明文用于展示与失败重发。
     */
    suspend fun sendText(
        conversationId: String,
        text: String,
        replyTo: WeMessage? = null,
        mentions: List<String> = emptyList(),
        mentionAll: Boolean = false,
        burnAfterRead: Boolean = false,
    ): ApiResult<WeMessage> {
        val clientId = Ids.clientId()
        val me = _bootstrap.value.me
        val conversation = conversation(conversationId)
        val isAiChat = conversation?.isAi == true
        val burn = burnAfterRead && conversation?.isGroup != true && !isAiChat
        // 拉黑校验（本地先行拦截，服务端同样强制校验）：被自己拉黑的人不能继续发消息
        if (conversation != null && !conversation.isGroup && !isAiChat) {
            val peerId = conversation.peerId
                ?: conversation.memberIds.firstOrNull { it != me?.id && it != "bot" }
            if (peerId != null && blocks?.isBlocked(peerId) == true) {
                return ApiResult.Err(ApiErrors.map(403, message = "对方已被你拉黑，无法再发送消息"))
            }
        }
        // AI 助手会话与阅后即焚消息不启用端到端加密：服务端需要读取明文（AI 生成回复 / 阅后即焚一次性下发后销毁）
        val decision = if (isAiChat || burn) EncryptDecision.Plain else decideEncryption(conversation, text)
        if (decision is EncryptDecision.Blocked) {
            return ApiResult.Err(ApiErrors.map(400, message = decision.reason))
        }
        val payload = (decision as? EncryptDecision.Encrypted)?.payload
        // 服务端约定 mentions 包含 "all" 时视为 @所有人（仅群主/管理员生效，服务端还会二次校验）
        val effectiveMentions = (mentions + if (mentionAll) listOf("all") else emptyList()).distinct()
        val optimistic = WeMessage(
            id = "local:$clientId",
            clientId = clientId,
            conversationId = conversationId,
            senderId = me?.id.orEmpty(),
            senderName = me?.name.orEmpty(),
            // 阅后即焚：本机也不保留正文，仅占位等待服务端确认
            content = if (burn) "" else if (payload != null) payload.content else text,
            createdAt = System.currentTimeMillis(),
            state = MessageState.Sending,
            replyToId = replyTo?.id,
            replyPreview = replyTo?.quotePreview ?: replyTo?.plaintext ?: replyTo?.content,
            mentions = effectiveMentions,
            mentionAll = mentionAll,
            meta = if (burn) buildJsonObject { put("burnAfterRead", true) } else null,
            e2eEncrypted = payload != null,
            e2e = payload?.mode,
            iv = payload?.iv,
            keyEnvelopes = payload?.keyEnvelopes.orEmpty(),
            plaintext = if (burn || payload != null) text else null,
            burnAfterRead = burn,
            burned = false,
        )
        appendMessage(conversationId, optimistic)
        // 文本中包含链接（无协议短链 / 主域名 / 子域名 / 带路径参数）时由服务端解析为卡片，解析失败自动退回普通文本
        // AI 助手会话与阅后即焚消息保持纯文本
        val linkMeta = if (isAiChat || burn) null else LinkUtils.extractFirstUrl(text)?.let { url ->
            runCatching { parseLinkPreviewMeta(api.previewLink(url), url) }.getOrNull()
        }
        val pending = if (linkMeta != null) {
            optimistic.copy(type = "card", meta = linkMeta).also {
                replaceMessage(conversationId, optimistic.id, it)
            }
        } else {
            optimistic
        }
        val assistantContext = if (isAiChat) buildAssistantLocalContext() else null
        if (isAiChat) {
            // AI 回复偶发 WS 抖动时，延迟补拉两次服务端已落库消息，避免回复被“吞掉”
            scope.launch { delay(12_000); runCatching { refresh() } }
            scope.launch { delay(30_000); runCatching { refresh() } }
        }
        suspend fun attemptSend(): ApiResult<WeMessage> = runApiSuspend {
            val response = api.sendMessage(
                conversationId = conversationId,
                clientId = clientId,
                type = pending.type,
                content = payload?.content ?: text,
                meta = linkMeta,
                replyTo = replyTo?.id,
                mentions = effectiveMentions,
                encrypted = payload != null,
                iv = payload?.iv,
                e2e = payload?.mode,
                keyEnvelopes = payload?.keyEnvelopes?.takeIf { it.isNotEmpty() }
                    ?.let { deviceEnvelopesJson(it) },
                assistantContext = assistantContext,
                burnAfterRead = burn,
            )
            val obj = (response as? JsonObject)?.obj("message") ?: (response as JsonObject)
            withReceipt(WeMessage.from(obj, conversationId).copy(
                clientId = clientId,
                state = MessageState.Sent,
                plaintext = if (payload != null && !burn) text else null,
                e2eFailed = false,
            ))
        }
        // 弱网/瞬断自动重试：同一 clientId 幂等上行，网络抖动时不会把消息卡在半路或直接失败。
        var result = attemptSend()
        var attemptIndex = 0
        while (result is ApiResult.Err && result.error.retryable && attemptIndex < 4) {
            delay(900L * (attemptIndex + 1) + (0..450L).random())
            attemptIndex += 1
            result = attemptSend()
        }
        return when (result) {
            is ApiResult.Ok -> {
                // 本地发出的加密消息立即写入明文缓存，之后进入 APP/会话直接命中，不再重复解密
                if (payload != null) rememberPlain(result.value.id, text)
                replaceMessage(conversationId, optimistic.id, result.value)
                updateConversationPreview(conversationId, result.value)
                if (payload != null) scheduleDecrypt(conversationId)
                ApiResult.Ok(result.value)
            }
            is ApiResult.Err -> {
                replaceMessage(
                    conversationId,
                    optimistic.id,
                    pending.copy(state = MessageState.Failed),
                )
                result
            }
        }
    }

    /** 服务端 /api/link/preview 返回值 → 卡片消息 meta（cardType=link）。 */
    private fun parseLinkPreviewMeta(element: JsonElement, fallbackUrl: String): JsonObject? {
        val o = (element as? JsonObject)?.let { it.obj("card") ?: it } ?: return null
        val url = o.str("finalUrl")?.takeIf { it.isNotBlank() }
            ?: o.str("url")?.takeIf { it.isNotBlank() }
            ?: LinkUtils.normalize(fallbackUrl)
            ?: return null
        val host = o.str("host")?.takeIf { it.isNotBlank() } ?: LinkUtils.hostOf(url)
        val title = o.str("title")?.trim().orEmpty().ifBlank { host }
        if (host.isBlank() && title.isBlank()) return null
        return buildJsonObject {
            put("cardType", "link")
            put("url", url)
            put("sourceUrl", o.str("url") ?: fallbackUrl)
            put("host", host)
            put("title", title)
            val desc = o.str("description")?.trim().orEmpty()
            if (desc.isNotBlank()) put("desc", desc)
            val image = o.str("image")
            if (!image.isNullOrBlank()) put("image", image)
            val favicon = o.str("favicon")
            if (!favicon.isNullOrBlank()) put("favicon", favicon)
            val siteName = o.str("siteName")
            if (!siteName.isNullOrBlank()) put("siteName", siteName)
            put("official", o.bool("official") == true)
            put("authority", o.bool("authority") == true)
            put("verified", o.bool("verified") == true)
            val label = o.str("verifiedLabel")
            if (!label.isNullOrBlank()) put("verifiedLabel", label)
            val organization = o.str("organization")
            if (!organization.isNullOrBlank()) put("organization", organization)
        }
    }

    /**
     * 发给 AI 助手会话的本机明文上下文：E2E 加密聊天只能在本机解密，
     * 这里把最近会话的明文（含语音转写）压缩后随消息一起提交给服务端 Agent 用于总结与问答。
     */
    private fun buildAssistantLocalContext(): String {
        val boot = _bootstrap.value
        val meId = boot.me?.id.orEmpty()
        val map = _messages.value
        val sb = StringBuilder()
        // 上下文预算：只带最近 8 个会话、每会话最近 28 条消息，总量控制在 7500 字以内，避免过长拖慢模型响应
        val budget = 7500
        val conversations = boot.conversations
            .filterNot { it.isAi }
            .sortedByDescending { conv -> maxOf(conv.lastMessageAt, map[conv.id]?.lastOrNull()?.createdAt ?: 0L) }
        for (conv in conversations.take(8)) {
            if (sb.length >= budget) break
            val list = map[conv.id] ?: continue
            if (list.isEmpty()) continue
            val name = if (conv.isGroup) conv.name else boot.users.firstOrNull { it.id == conv.peerId }?.name ?: conv.name
            val header = "\n[会话] $name (id=${conv.id})"
            if (sb.length + header.length > budget) break
            sb.append(header)
            for (m in list.takeLast(28)) {
                if (m.recalled || m.burnAfterRead) continue
                val plain = (m.plaintext ?: if (!m.e2eEncrypted) m.content else null)?.trim().orEmpty()
                if (plain.isBlank()) continue
                val sender = if (m.senderId == meId) "我" else (boot.users.firstOrNull { it.id == m.senderId }?.name ?: m.senderName.ifBlank { "成员" })
                val body = if (m.type == "voice" && !m.transcript.isNullOrBlank()) "[语音] ${m.transcript}" else plain
                val line = "\n- $sender: ${body.replace('\n', ' ').take(200)}"
                if (sb.length + line.length > budget) break
                sb.append(line)
            }
        }
        return sb.toString().trim()
    }

    /** 发送前的加密决策：加密 / 普通 / 因加密条件不满足而阻止（不允许静默降级到明文）。 */
    private sealed interface EncryptDecision {
        data class Encrypted(val payload: org.wepo2021.office.core.crypto.E2eSendPayload) : EncryptDecision
        data object Plain : EncryptDecision
        data class Blocked(val reason: String) : EncryptDecision
    }

    private suspend fun decideEncryption(conversation: WeConversation?, text: String): EncryptDecision {
        // 端到端加密默认关闭：只有在会话「更多」里手动开启后才加密。
        // 单聊需双方都开启；群聊由群主/管理员开启；其余一律明文传输。
        if (conversation == null) return EncryptDecision.Plain
        if (conversation.isSystem || conversation.isAi || conversation.isOrganizationGroup) return EncryptDecision.Plain
        val meId = _bootstrap.value.me?.id.orEmpty()
        if (!conversation.e2eActiveFor(meId)) return EncryptDecision.Plain
        if (!e2e.hasIdentity()) {
            return EncryptDecision.Blocked("本会话已开启端到端加密，但本机加密身份尚未就绪，请稍后重试。")
        }
        return try {
            if (conversation.isGroup) {
                val members = conversation.memberIds.filter { it.isNotBlank() && it != "bot" }
                val missing = members.any { it != e2e.meId && !e2e.hasUsableKey(it) }
                if (conversation.e2e == null && missing) {
                    return EncryptDecision.Blocked("群内有成员尚未注册加密密钥；所有成员登录并注册密钥后即可发送加密消息。")
                }
                val payload = e2e.encryptGroup(conversation, text)
                    ?: return EncryptDecision.Blocked(
                        "本会话已启用端到端加密，但本机还没有群密钥。请先在已登录的其他设备上打开该会话，密钥会自动补齐。",
                    )
                EncryptDecision.Encrypted(payload)
            } else {
                val peer = conversation.peerId
                if (peer == null || !e2e.hasUsableKey(peer)) {
                    return EncryptDecision.Blocked("对方尚未注册加密密钥，暂时无法发送端到端加密消息。")
                }
                val payload = e2e.encryptDirect(peer, text)
                    ?: return EncryptDecision.Blocked("对方已启用端到端加密，本机暂时无法生成密钥信封，请稍后重试。")
                EncryptDecision.Encrypted(payload)
            }
        } catch (e: Exception) {
            EncryptDecision.Blocked("端到端加密失败，消息未发送。")
        }
    }

    suspend fun retry(message: WeMessage): ApiResult<WeMessage> {
        val clientId = message.clientId
            ?: return ApiResult.Err(ApiErrors.map(400, message = "缺少 clientId，无法幂等重发"))
        replaceMessage(
            message.conversationId,
            message.id,
            message.copy(state = MessageState.Sending),
        )
        val plain = message.plaintext ?: message.content
        val retryMentions = if (message.mentionAll && "all" !in message.mentions) {
            message.mentions + "all"
        } else {
            message.mentions
        }
        val retryAiChat = conversation(message.conversationId)?.isAi == true
        val retryAssistantContext = if (retryAiChat) buildAssistantLocalContext() else null
        val retryBurn = message.burnAfterRead
        val retryContent = if (retryBurn) (message.plaintext ?: "") else message.content
        val result = runApiSuspend {
            val response = api.sendMessage(
                conversationId = message.conversationId,
                clientId = clientId,
                type = message.type,
                content = retryContent,
                meta = message.meta,
                replyTo = message.replyToId,
                mentions = retryMentions,
                encrypted = message.e2eEncrypted && !retryBurn,
                iv = message.iv,
                e2e = message.e2e,
                keyEnvelopes = message.keyEnvelopes.takeIf { it.isNotEmpty() }
                    ?.let { deviceEnvelopesJson(it) },
                assistantContext = retryAssistantContext,
                burnAfterRead = retryBurn,
            )
            val obj = (response as? JsonObject)?.obj("message") ?: (response as JsonObject)
            WeMessage.from(obj, message.conversationId).copy(
                clientId = clientId,
                state = MessageState.Sent,
                plaintext = if (message.e2eEncrypted && !retryBurn) plain else null,
                e2eFailed = false,
            )
        }
        return when (result) {
            is ApiResult.Ok -> {
                updateMessages(message.conversationId) { current -> mergeMessageLists(current, listOf(result.value)) }
                updateConversationPreview(message.conversationId, result.value)
                ApiResult.Ok(result.value)
            }
            is ApiResult.Err -> {
                replaceMessage(
                    message.conversationId,
                    message.id,
                    message.copy(state = MessageState.Failed),
                )
                result
            }
        }
    }

    /** DING 强提醒：服务端给会话其他成员推送 type=ding 通知。 */
    suspend fun sendDing(conversationId: String, text: String): ApiResult<Int> = runApiSuspend {
        val response = api.ding(conversationId, text) as? JsonObject
        response?.int("dinged") ?: 0
    }

    // ---------------------------------------------------------------- 群组

    suspend fun createGroup(name: String, memberIds: List<String>): ApiResult<WeConversation> {
        val meId = _bootstrap.value.me?.id.orEmpty()
        val result = runApiSuspend {
            val response = api.createGroup(name, memberIds) as? JsonObject
            val conv = response?.obj("conversation")
                ?: throw org.wepo2021.office.core.net.ApiException(
                    org.wepo2021.office.core.net.ApiErrors.map(400, message = "创建群聊失败"),
                )
            WeConversation.from(conv, meId, 0)
        }
        if (result is ApiResult.Ok) {
            _bootstrap.value = _bootstrap.value.copy(
                conversations = listOf(result.value) + _bootstrap.value.conversations,
            )
            refreshSoon()
        }
        return result
    }

    /** 发起单聊：已有直接会话则直接复用，没有则创建并立即并入本地会话列表（系统分享给好友时使用）。 */
    suspend fun startDirectConversation(userId: String): ApiResult<WeConversation> {
        if (userId.isBlank()) {
            return ApiResult.Err(org.wepo2021.office.core.net.ApiErrors.map(400, message = "缺少好友账号"))
        }
        _bootstrap.value.conversations.firstOrNull { it.peerId == userId && !it.isGroup }?.let {
            return ApiResult.Ok(it)
        }
        val meId = _bootstrap.value.me?.id.orEmpty()
        val result = runApiSuspend {
            val response = api.createConversation("direct", null, listOf(userId)) as? JsonObject
            val conv = response?.obj("conversation")
                ?: response?.takeIf { it.str("id") != null }
                ?: throw org.wepo2021.office.core.net.ApiException(
                    org.wepo2021.office.core.net.ApiErrors.map(400, message = "无法发起单聊"),
                )
            WeConversation.from(conv, meId, 0)
        }
        if (result is ApiResult.Ok) {
            val existing = _bootstrap.value.conversations
            if (existing.none { it.id == result.value.id }) {
                _bootstrap.value = _bootstrap.value.copy(conversations = listOf(result.value) + existing)
            }
            refreshSoon()
        }
        return result
    }

    suspend fun addGroupMembers(conversationId: String, memberIds: List<String>): ApiResult<Unit> {
        val result = runApiSuspend { api.addGroupMembers(conversationId, memberIds); Unit }
        if (result is ApiResult.Ok) {
            // 立即把新成员并入本地会话，群成员/人数马上可见，再后台全量同步
            conversation(conversationId)?.let { conv ->
                applyConversation(conv.copy(memberIds = (conv.memberIds + memberIds).distinct()))
            }
            refreshSoon()
        }
        return result
    }

    /** 退出会话：群聊把自己移出，单聊只对自己隐藏；不再用「移出成员」接口（会 400）。 */
    suspend fun leaveGroup(conversationId: String): ApiResult<Unit> {
        val result = runApiSuspend { api.leaveConversation(conversationId); Unit }
        if (result is ApiResult.Ok) {
            // 立即删除本地单方面记录与全部缓存（不等待全量刷新），界面可马上返回聊天列表
            _messages.update { it - conversationId }
            _hasMore.value = _hasMore.value - conversationId
            _loadingHistory.value = _loadingHistory.value - conversationId
            _typing.value = _typing.value - conversationId
            e2e.forgetConversation(conversationId)
            _bootstrap.value = _bootstrap.value.copy(
                conversations = _bootstrap.value.conversations.filterNot { it.id == conversationId },
            ).let { b -> b.copy(unreadTotal = b.conversations.sumOf { it.unread }) }
            refreshSoon()
        }
        return result
    }

    /** 阅后即焚：向服务端一次性获取正文（服务端同时销毁），随后本地把该消息标记为已销毁。 */
    suspend fun viewBurnMessage(message: WeMessage): ApiResult<String> = runApiSuspend {
        val response = api.viewBurnMessage(message.id) as? JsonObject
        val content = response?.str("content").orEmpty()
        val cid = message.conversationId
        updateMessages(cid) { current ->
            current.map {
                if (it.id == message.id) it.copy(burned = true, content = "", plaintext = null) else it
            }
        }
        _bootstrap.value = _bootstrap.value.copy(
            conversations = recomputePreviews(_bootstrap.value.conversations, _messages.value),
        )
        content
    }

    /** AI 快捷指令：服务端按当前用户数据/角色/最近会话由 AI 生成并每日缓存。 */
    suspend fun assistantQuickPrompts(): ApiResult<List<String>> = runApiSuspend {
        val o = api.assistantQuickPrompts() as? JsonObject
        o?.stringList("prompts").orEmpty().filter { it.isNotBlank() }.take(6)
    }

    /** AI 助手条款同意状态与条款文本：返回 (是否已同意, 条款列表)。同意状态本机缓存，弱网离线时仍可正常使用。 */
    suspend fun assistantConsent(): ApiResult<Pair<Boolean, List<String>>> {
        val result = runApiSuspend {
            val o = api.assistantConsent() as? JsonObject
            val agreed = o?.bool("agreed") == true
            val terms = o?.stringList("terms").orEmpty().filter { it.isNotBlank() }
            agreed to terms
        }
        val meId = _bootstrap.value.me?.id.orEmpty()
        if (result is ApiResult.Ok) {
            if (meId.isNotBlank()) localPrefs?.edit()?.putBoolean("ai_consent_$meId", result.value.first)?.apply()
            return result
        }
        // 网络不可用时回退到本机已授权缓存，避免离线被授权弹窗/检查状态卡住
        if (meId.isNotBlank() && localPrefs?.getBoolean("ai_consent_$meId", false) == true) {
            return ApiResult.Ok(true to emptyList())
        }
        return result
    }

    /** 同意 AI 助手条款并授权个人数据（维科办公数据）。 */
    suspend fun agreeAssistantConsent(): ApiResult<Pair<Boolean, List<String>>> {
        val result = runApiSuspend {
            val o = api.agreeAssistantConsent() as? JsonObject
            val agreed = o?.bool("agreed") == true
            val terms = o?.stringList("terms").orEmpty().filter { it.isNotBlank() }
            agreed to terms
        }
        if (result is ApiResult.Ok && result.value.first) {
            val meId = _bootstrap.value.me?.id.orEmpty()
            if (meId.isNotBlank()) localPrefs?.edit()?.putBoolean("ai_consent_$meId", true)?.apply()
        }
        return result
    }

    /** 开启/关闭「对方水印与禁止截图」：任一成员开启后，会话内其他成员聊天页铺水印并禁止截图。 */
    suspend fun toggleWatermark(conversationId: String): ApiResult<List<String>> {
        val conv = conversation(conversationId)
            ?: return ApiResult.Err(ApiErrors.map(404, message = "会话不存在"))
        val myId = _bootstrap.value.me?.id.orEmpty()
        val enabled = !conv.watermarkBy.contains(myId)
        val result = runApiSuspend {
            val o = api.setConversationWatermark(conversationId, enabled) as? JsonObject
            o?.stringList("watermarkBy") ?: emptyList()
        }
        if (result is ApiResult.Ok) {
            _bootstrap.value = _bootstrap.value.copy(
                conversations = _bootstrap.value.conversations.map {
                    if (it.id == conversationId) it.copy(watermarkBy = result.value) else it
                },
            )
        }
        return result
    }

    /** 按会话开启/关闭端到端加密（默认关闭；单聊需双方都开启，群聊仅群主/管理员可操作）。 */
    suspend fun toggleE2e(conversationId: String): ApiResult<List<String>> {
        val conv = conversation(conversationId)
            ?: return ApiResult.Err(ApiErrors.map(404, message = "会话不存在"))
        val myId = _bootstrap.value.me?.id.orEmpty()
        val enabled = !conv.e2eOptedIn(myId)
        val result = runApiSuspend {
            val o = api.setConversationE2e(conversationId, enabled) as? JsonObject
            o?.stringList("e2eEnabledBy") ?: emptyList()
        }
        if (result is ApiResult.Ok) {
            applyConversationE2ePref(conversationId, result.value)
        }
        return result
    }

    private fun applyConversationE2ePref(conversationId: String, list: List<String>) {
        _bootstrap.value = _bootstrap.value.copy(
            conversations = _bootstrap.value.conversations.map {
                if (it.id == conversationId) it.copy(e2eEnabledBy = list) else it
            },
        )
    }

    /** 单向清空聊天记录：只清空气泡，留在当前会话；服务端记录本人删除水位用于多端同步。 */
    suspend fun clearHistory(conversationId: String): ApiResult<Unit> {
        // 先立即清空本机气泡，不等网络；随后上报服务端水位（失败时保留本地已清空状态并返回错误提示）
        _messages.update { it + (conversationId to emptyList()) }
        _hasMore.value = _hasMore.value + (conversationId to false)
        _typing.value = _typing.value - conversationId
        _bootstrap.value = _bootstrap.value.copy(
            conversations = _bootstrap.value.conversations.map {
                if (it.id == conversationId) it.copy(lastMessagePreview = "", unread = 0) else it
            },
        ).let { b -> b.copy(unreadTotal = b.conversations.sumOf { it.unread }) }
        return runApiSuspend { api.clearConversationMessages(conversationId); Unit }
    }

    /** 修改群资料（群名 / 群公告 / 管理员名单），仅群主或管理员可调用。 */
    suspend fun updateGroup(
        conversationId: String,
        name: String? = null,
        announcement: String? = null,
        adminIds: List<String>? = null,
    ): ApiResult<Unit> {
        val body = buildJsonObject {
            if (name != null) put("name", name.trim().take(60))
            if (announcement != null) put("announcement", announcement.take(1000))
            if (adminIds != null) {
                put("adminIds", kotlinx.serialization.json.JsonArray(adminIds.map { JsonPrimitive(it) }))
            }
        }
        val result = runApiSuspend { api.patchConversation(conversationId, body); Unit }
        if (result is ApiResult.Ok) {
            _bootstrap.value = _bootstrap.value.copy(
                conversations = _bootstrap.value.conversations.map {
                    if (it.id != conversationId) it
                    else it.copy(
                        name = name?.trim()?.takeIf { n -> n.isNotBlank() } ?: it.name,
                        announcement = announcement ?: it.announcement,
                        adminIds = adminIds ?: it.adminIds,
                    )
                },
            )
            refreshSoon()
        }
        return result
    }

    /** 群主/管理员移出成员（不能移出群主，不能移出自己）。 */
    suspend fun removeGroupMember(conversationId: String, userId: String): ApiResult<Unit> {
        val result = runApiSuspend { api.removeGroupMember(conversationId, userId); Unit }
        if (result is ApiResult.Ok) {
            conversation(conversationId)?.let { conv ->
                applyConversation(conv.copy(memberIds = conv.memberIds.filterNot { it == userId }))
            }
            refreshSoon()
        }
        return result
    }

    /** 解散群聊：仅群主或平台管理员。 */
    suspend fun dissolveGroup(conversationId: String): ApiResult<Unit> {
        val result = runApiSuspend { api.dissolveGroup(conversationId); Unit }
        if (result is ApiResult.Ok) {
            _messages.update { it - conversationId }
            _bootstrap.value = _bootstrap.value.copy(
                conversations = _bootstrap.value.conversations.filterNot { it.id == conversationId },
            ).let { b -> b.copy(unreadTotal = b.conversations.sumOf { it.unread }) }
            refreshSoon()
        }
        return result
    }

    /** 端到端加密状态：与 Web 端一致，区分单聊、普通群与组织群。 */
    fun securityOf(conversation: WeConversation?): ConversationSecurity {
        if (conversation == null) return ConversationSecurity(E2eStatus.Disabled, 0, 0)
        if (conversation.isSystem || conversation.isAi) return ConversationSecurity(E2eStatus.Disabled, 0, 0)
        if (conversation.isOrganizationGroup) return ConversationSecurity(E2eStatus.GroupTransport, 0, 0)
        val meId = _bootstrap.value.me?.id.orEmpty()
        if (!conversation.e2eActiveFor(meId)) return ConversationSecurity(E2eStatus.Disabled, 0, 0)
        return when {
            conversation.isGroup -> {
                val members = conversation.memberIds.filter { it.isNotBlank() && it != "bot" }
                val registered = members.count { e2e.hasUsableKey(it) }
                val ready = (e2e.conversationState(conversation.id) ?: conversation.e2e) != null
                ConversationSecurity(
                    status = if (ready) E2eStatus.GroupReady else E2eStatus.GroupNotReady,
                    registeredKeys = registered,
                    totalMembers = members.size,
                )
            }
            else -> {
                val peer = conversation.peerId
                ConversationSecurity(
                    status = if (peer != null && e2e.hasUsableKey(peer)) E2eStatus.DirectReady else E2eStatus.DirectNoKey,
                    registeredKeys = 0,
                    totalMembers = 0,
                )
            }
        }
    }

    /** 会话对方是否在线（单聊）。 */
    fun peerOnline(conversation: WeConversation?): Boolean {
        val peer = conversation?.peerId ?: return false
        return _bootstrap.value.users.firstOrNull { it.id == peer }?.online == true
    }

    /**
     * 把消息翻译成目标语言（zh / en），文本以本机明文为准，避免翻译密文。
     * 普通消息同时携带 messageId 交由服务端校验权限并以服务端原文翻译；端到端加密消息只传本机明文。
     */
    suspend fun translate(message: WeMessage, target: String): ApiResult<String> = runApiSuspend {
        val text = message.plaintext ?: message.content
        if (text.isBlank()) {
            throw org.wepo2021.office.core.net.ApiException(
                org.wepo2021.office.core.net.ApiErrors.map(400, message = "这条消息没有可翻译的文字"),
            )
        }
        val messageId = message.id.takeIf { !message.e2eEncrypted && !it.startsWith("local:") && it.isNotBlank() }
        val response = api.translate(text, target, messageId) as? JsonObject
        response?.str("translatedText")?.takeIf { it.isNotBlank() }
            ?: throw org.wepo2021.office.core.net.ApiException(
                org.wepo2021.office.core.net.ApiErrors.map(502, message = "翻译暂时不可用，请稍后再试"),
            )
    }

    /**
     * 语音消息转文字：调用服务端 /api/messages/:id/transcribe（本地 SenseVoice ASR 识别并缓存），
     * 返回识别文本，同时立即更新本地消息的 transcript，界面无需等 WS 广播即可展示。
     */
    suspend fun transcribeMessage(message: WeMessage): ApiResult<String> = runApiSuspend {
        if (message.type != "voice") {
            throw org.wepo2021.office.core.net.ApiException(
                org.wepo2021.office.core.net.ApiErrors.map(400, message = "仅语音消息支持转文字"),
            )
        }
        if (message.id.isBlank() || message.id.startsWith("local:")) {
            throw org.wepo2021.office.core.net.ApiException(
                org.wepo2021.office.core.net.ApiErrors.map(400, message = "消息发送完成后再转文字"),
            )
        }
        val response = api.transcribeMessage(message.id) as? JsonObject
        val text = response?.str("text", "transcript")?.trim().orEmpty()
        if (text.isBlank()) {
            throw org.wepo2021.office.core.net.ApiException(
                org.wepo2021.office.core.net.ApiErrors.map(502, message = "未能识别出文字，请重试"),
            )
        }
        patchMessage(message.conversationId, message.id) { it.copy(transcript = text) }
        text
    }

    // ---------------------------------------------------------------- 好友 / 黑名单

    val blockedIds: StateFlow<Set<String>> get() = blocks?.blocked ?: MutableStateFlow(emptySet())

    fun setBlocked(userId: String, blocked: Boolean) {
        blocks?.setBlocked(userId, blocked)
        scope.launch {
            runCatching {
                if (blocked) api.blockUser(userId) else api.unblockUser(userId)
            }
        }
        if (blocked) {
            // 拉黑后把对方仍在等待的申请静默拒绝
            val pending = _bootstrap.value.friendRequests.filter {
                it.incoming && it.status == "pending" && it.fromUserId == userId
            }
            if (pending.isNotEmpty()) {
                scope.launch {
                    pending.forEach { runCatching { api.handleFriendRequest(it.id, "reject") } }
                    runCatching { refresh() }
                }
            }
        }
    }

    /** 被拉黑的人发来的好友申请静默拒绝：不提示发送方、不出现在申请列表。 */
    private fun autoRejectBlockedRequests(requests: List<WeFriendRequest>) {
        val blocked = blocks?.blocked?.value.orEmpty()
        if (blocked.isEmpty()) return
        val targets = requests.filter { it.incoming && it.status == "pending" && blocked.contains(it.fromUserId) }
        if (targets.isEmpty()) return
        scope.launch {
            targets.forEach { runCatching { api.handleFriendRequest(it.id, "reject") } }
            runCatching { refresh() }
        }
    }

    /** 好友申请列表：过滤掉已拉黑成员发来的申请。 */
    fun visibleFriendRequests(): List<WeFriendRequest> {
        val blocked = blocks?.blocked?.value.orEmpty()
        return _bootstrap.value.friendRequests.filterNot { it.incoming && blocked.contains(it.fromUserId) }
    }

    /**
     * 处理好友申请。同意时：立即并入好友 → 自动发起（或复用）与对方的单聊 → 发送
     * 「我通过了你的好友申请，现在可以开始聊天了」。
     * 返回值：同意时为单聊会话 id（供界面直接打开聊天页），拒绝时为 null。
     */
    suspend fun respondFriendRequest(id: String, accept: Boolean, otherId: String): ApiResult<String?> {
        val result = runApiSuspend { api.handleFriendRequest(id, if (accept) "accept" else "reject"); Unit }
        if (result is ApiResult.Ok) {
            // 立即移除申请；同意时把对方并入好友列表，不需要等全量刷新
            removeFriendRequest(id)
            if (accept && otherId.isNotBlank()) {
                _bootstrap.value.users.firstOrNull { it.id == otherId }?.let { applyFriendAccepted(it) }
            }
            refreshSoon()
            if (accept && otherId.isNotBlank()) {
                return ApiResult.Ok(greetAfterAccept(otherId))
            }
            return ApiResult.Ok(null)
        }
        return when (result) {
            is ApiResult.Ok -> ApiResult.Ok(null)
            is ApiResult.Err -> ApiResult.Err(result.error)
        }
    }

    suspend fun withdrawFriendRequest(id: String): ApiResult<Unit> {
        val result = runApiSuspend { api.handleFriendRequest(id, "withdraw"); Unit }
        if (result is ApiResult.Ok) {
            removeFriendRequest(id)
            refreshSoon()
        }
        return result
    }

    /** 发送好友申请：必须附带申请原因（1~200 字），服务端已支持 message 字段。 */
    suspend fun requestFriend(userId: String, reason: String?): ApiResult<Unit> {
        val message = reason?.trim().orEmpty()
        if (message.isBlank()) {
            return ApiResult.Err(
                org.wepo2021.office.core.net.ApiErrors.map(400, message = "请填写好友申请原因"),
            )
        }
        if (message.length > 200) {
            return ApiResult.Err(
                org.wepo2021.office.core.net.ApiErrors.map(400, message = "好友申请原因不能超过 200 字"),
            )
        }
        val result = runApiSuspend { api.sendFriendRequest(userId, message); Unit }
        if (result is ApiResult.Ok) refreshSoon()
        return result
    }

    suspend fun removeFriend(userId: String): ApiResult<Unit> {
        val result = runApiSuspend { api.deleteFriend(userId); Unit }
        if (result is ApiResult.Ok) {
            dropFriend(userId)
            refreshSoon()
        }
        return result
    }

    /** 通过好友申请后：自动发起（或复用已有）单聊，并发送通过申请的问候语。返回会话 id。 */
    private suspend fun greetAfterAccept(otherId: String): String? {
        val conv = when (val started = startDirectConversation(otherId)) {
            is ApiResult.Ok -> started.value
            is ApiResult.Err -> return null
        }
        runCatching { sendText(conv.id, FRIEND_ACCEPT_GREETING) }
        return conv.id
    }

    // ---------------------------------------------------------------- 朋友圈 / 公文

    private fun momentFromResponse(response: JsonElement?): WeMoment? {
        val obj = response as? JsonObject ?: return null
        val m = obj.obj("moment") ?: (obj.takeIf { it.str("id") != null && it.str("content") != null })
        val b = _bootstrap.value
        return m?.let { BootstrapParser.parseMoment(it, b.me?.id.orEmpty(), userNameMap()) }
    }

    private fun documentFromResponse(response: JsonElement?): WeDocument? {
        val obj = response as? JsonObject ?: return null
        val doc = obj.obj("document") ?: (obj.takeIf { it.str("id") != null && it.str("title") != null })
        return doc?.let { BootstrapParser.parseDocument(it, userNameMap()) }
    }

    suspend fun toggleMomentLike(id: String): ApiResult<Unit> {
        val result = runApiSuspend { api.likeMoment(id) }
        if (result is ApiResult.Ok) {
            val updated = momentFromResponse(result.value)
            if (updated != null) {
                applyMoment(updated)
            } else {
                // 立即本地切换点赞状态与头像列表
                val me = _bootstrap.value.me
                _bootstrap.value.moments.firstOrNull { it.id == id }?.let { moment ->
                    val mine = me?.id.orEmpty()
                    val liked = mine in moment.likes
                    applyMoment(
                        moment.copy(
                            likes = if (liked) moment.likes.filterNot { it == mine } else moment.likes + mine,
                        ),
                    )
                }
            }
            refreshSoon()
        }
        return when (result) {
            is ApiResult.Ok -> ApiResult.Ok(Unit)
            is ApiResult.Err -> result
        }
    }

    suspend fun commentMoment(id: String, content: String): ApiResult<Unit> {
        val text = content.trim()
        val result = runApiSuspend { api.commentMoment(id, text) }
        if (result is ApiResult.Ok) {
            val updated = momentFromResponse(result.value)
            if (updated != null) {
                applyMoment(updated)
            } else {
                val me = _bootstrap.value.me
                _bootstrap.value.moments.firstOrNull { it.id == id }?.let { moment ->
                    applyMoment(
                        moment.copy(
                            comments = moment.comments + WeMomentComment(
                                id = "local-${System.currentTimeMillis()}",
                                userId = me?.id.orEmpty(),
                                userName = me?.name.orEmpty(),
                                content = text,
                                createdAt = System.currentTimeMillis(),
                            ),
                        ),
                    )
                }
            }
            refreshSoon()
        }
        return when (result) {
            is ApiResult.Ok -> ApiResult.Ok(Unit)
            is ApiResult.Err -> result
        }
    }

    suspend fun publishMoment(content: String): ApiResult<Unit> {
        val result = runApiSuspend { api.publishMoment(content.trim(), emptyList()) }
        if (result is ApiResult.Ok) {
            momentFromResponse(result.value)?.let { applyMoment(it) }
            refreshSoon()
        }
        return when (result) {
            is ApiResult.Ok -> ApiResult.Ok(Unit)
            is ApiResult.Err -> result
        }
    }

    suspend fun deleteMoment(id: String): ApiResult<Unit> {
        val result = runApiSuspend { api.deleteMoment(id); Unit }
        if (result is ApiResult.Ok) {
            removeMoment(id)
            refreshSoon()
        }
        return result
    }

    suspend fun createDocument(title: String, type: String, secrecy: String, content: String): ApiResult<Unit> {
        val result = runApiSuspend { api.createDocument(title.trim(), type, secrecy, content) }
        if (result is ApiResult.Ok) {
            documentFromResponse(result.value)?.let { applyDocument(it) }
            refreshSoon()
        }
        return when (result) {
            is ApiResult.Ok -> ApiResult.Ok(Unit)
            is ApiResult.Err -> result
        }
    }

    suspend fun actOnDocument(
        id: String,
        approve: Boolean,
        comment: String,
        signature: String? = null,
    ): ApiResult<Unit> {
        val result = runApiSuspend {
            api.documentAction(id, if (approve) "approve" else "reject", comment.trim(), signature)
        }
        if (result is ApiResult.Ok) {
            documentFromResponse(result.value)?.let { applyDocument(it) }
            refreshSoon()
        }
        return when (result) {
            is ApiResult.Ok -> ApiResult.Ok(Unit)
            is ApiResult.Err -> result
        }
    }

    suspend fun resubmitDocument(id: String): ApiResult<Unit> {
        val result = runApiSuspend { api.resubmitDocument(id) }
        if (result is ApiResult.Ok) {
            documentFromResponse(result.value)?.let { applyDocument(it) }
            refreshSoon()
        }
        return when (result) {
            is ApiResult.Ok -> ApiResult.Ok(Unit)
            is ApiResult.Err -> result
        }
    }

    /** 下载聊天附件到本地缓存，供预览或外部应用打开；onProgress 回传 0f..1f（未知长度 -1f）。 */
    suspend fun downloadMedia(
        pathOrUrl: String,
        destination: java.io.File,
        onProgress: ((Float) -> Unit)? = null,
    ): Boolean = api.downloadMedia(pathOrUrl, destination, onProgress)

    private fun decodeDataUrlBytes(dataUrl: String): ByteArray? {
        val comma = dataUrl.indexOf(',')
        if (comma < 0) return null
        return runCatching {
            android.util.Base64.decode(dataUrl.substring(comma + 1), android.util.Base64.DEFAULT)
        }.getOrNull()
    }

    /**
     * 大附件分片上传（2MB/片，PUT 原始二进制）：
     * - 避免 24MB base64 JSON 单请求超时/被网关截断；
     * - 每片失败自动查询服务端进度并断点续传；完成接口幂等可安全重试。
     */
    private suspend fun uploadChunkedAttachment(
        name: String,
        mime: String,
        bytes: ByteArray,
        onProgress: ((Float) -> Unit)?,
    ): JsonObject {
        val chunkSize = 2 * 1024 * 1024
        val initObj = api.uploadInit(name, bytes.size.toLong(), mime, "message", chunkSize) as? JsonObject
        val uploadInfo = initObj?.obj("upload")
        val uploadId = uploadInfo?.str("id").orEmpty()
        if (uploadId.isBlank()) {
            throw org.wepo2021.office.core.net.ApiException(
                org.wepo2021.office.core.net.ApiErrors.map(400, message = "无法创建上传任务"),
            )
        }
        fun receivedOf(obj: JsonObject?): Long? {
            val up = obj?.obj("upload") ?: return null
            return (up["received"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull()
        }
        val total = bytes.size.toLong()
        var received = (receivedOf(initObj) ?: 0L).coerceIn(0L, total)
        var failures = 0
        while (received < total) {
            val end = minOf(total, received + chunkSize).toInt()
            val chunk = bytes.copyOfRange(received.toInt(), end)
            try {
                val response = api.uploadPart(uploadId, received, chunk) as? JsonObject
                val expected = minOf(total, received + chunk.size)
                val next = receivedOf(response)?.takeIf { it > received && it <= total } ?: expected
                received = next.coerceAtLeast(received + 1).coerceAtMost(total)
                failures = 0
                onProgress?.invoke((received.toFloat() / total).coerceIn(0f, 1f))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failures += 1
                if (failures > 6) throw e
                delay(700L * failures)
                val statusObj = runCatching { api.uploadStatus(uploadId) as? JsonObject }.getOrNull()
                val serverReceived = receivedOf(statusObj)
                if (serverReceived != null) {
                    if (serverReceived >= total) {
                        received = total
                        break
                    }
                    if (serverReceived > received) received = serverReceived
                }
            }
        }
        var lastError: Exception? = null
        for (attempt in 0 until 5) {
            try {
                val done = api.uploadComplete(uploadId) as? JsonObject
                val item = done?.obj("item")
                    ?: throw org.wepo2021.office.core.net.ApiException(
                        org.wepo2021.office.core.net.ApiErrors.map(400, message = "上传完成返回异常"),
                    )
                onProgress?.invoke(1f)
                return item
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val apiError = (e as? org.wepo2021.office.core.net.ApiException)?.error
                val canRetry = attempt < 4 && (apiError == null || apiError.retryable || apiError.httpStatus == 409)
                if (!canRetry) throw e
                delay(900L * (attempt + 1))
            }
        }
        throw lastError ?: org.wepo2021.office.core.net.ApiException(
            org.wepo2021.office.core.net.ApiErrors.map(400, message = "上传失败"),
        )
    }

    /**
     * 聊天附件：小文件走普通 dataUrl 上传；大文件（图片/视频/文件）自动走分片上传并支持断点续传，
     * 随后发送 image/file/video 消息；发送接口弱网自动重试且不会被 WS 已确认消息误判失败。
     */
    suspend fun sendAttachment(
        conversationId: String,
        name: String,
        mime: String,
        dataUrl: String,
        isImage: Boolean,
        size: Long,
        durationSeconds: Int? = null,
        onProgress: ((Float) -> Unit)? = null,
        thumbDataUrl: String? = null,
    ): ApiResult<WeMessage> {
        val uploadResult = runApiSuspend {
            val chunkedBytes = if (dataUrl.length > 1_400_000) decodeDataUrlBytes(dataUrl) else null
            val response = if (chunkedBytes != null && chunkedBytes.size > 1024 * 1024) {
                val item = uploadChunkedAttachment(name, mime, chunkedBytes, onProgress)
                buildJsonObject { put("item", item) }
            } else {
                api.uploadFile(
                    name = name,
                    dataUrl = dataUrl,
                    parentId = null,
                    source = "message",
                    onProgress = onProgress,
                ) as? JsonObject
            }
            val item = response?.obj("item")
                ?: throw org.wepo2021.office.core.net.ApiException(
                    org.wepo2021.office.core.net.ApiErrors.map(400, message = "上传失败"),
                )
            item.str("id").orEmpty() to (item.str("ext") ?: name.substringAfterLast('.', ""))
        }
        val fileId = when (uploadResult) {
            is ApiResult.Ok -> uploadResult.value.first
            is ApiResult.Err -> return uploadResult
        }
        if (fileId.isBlank()) {
            return ApiResult.Err(ApiErrors.map(400, message = "上传返回缺少文件标识"))
        }
        val clientId = Ids.clientId()
        val me = _bootstrap.value.me
        val type = when {
            isImage || mime.startsWith("image/") -> "image"
            mime.startsWith("video/") -> "video"
            mime.startsWith("audio/") -> "voice"
            else -> "file"
        }
        val url = "/api/files/$fileId"
        val attachmentMeta = kotlinx.serialization.json.buildJsonObject {
            put("name", name)
            put("size", size)
            put("url", url)
            put("fileId", fileId)
            put("ext", name.substringAfterLast('.', ""))
            if (durationSeconds != null) put("duration", durationSeconds)
            if (!thumbDataUrl.isNullOrBlank()) put("thumb", thumbDataUrl)
        }
        val optimistic = WeMessage(
            id = "local:$clientId",
            clientId = clientId,
            conversationId = conversationId,
            senderId = me?.id.orEmpty(),
            senderName = me?.name.orEmpty(),
            type = type,
            content = "",
            createdAt = System.currentTimeMillis(),
            state = MessageState.Sending,
            meta = attachmentMeta,
            mediaUrl = url,
            fileName = name,
        )
        appendMessage(conversationId, optimistic)
        suspend fun attemptSend(): ApiResult<WeMessage> = runApiSuspend {
            val response = api.sendMessage(
                conversationId = conversationId,
                clientId = clientId,
                type = type,
                content = "",
                meta = attachmentMeta,
            )
            val obj = (response as? JsonObject)?.obj("message") ?: (response as JsonObject)
            withReceipt(WeMessage.from(obj, conversationId).copy(clientId = clientId, state = MessageState.Sent))
        }
        // 同 clientId 幂等重试：弱网/超时不会把已经落库的消息标记失败
        var result = attemptSend()
        var attemptIndex = 0
        while (result is ApiResult.Err && result.error.retryable && attemptIndex < 4) {
            delay(900L * (attemptIndex + 1) + (0..450L).random())
            attemptIndex += 1
            result = attemptSend()
        }
        return when (result) {
            is ApiResult.Ok -> {
                replaceMessage(conversationId, optimistic.id, result.value)
                updateConversationPreview(conversationId, result.value)
                ApiResult.Ok(result.value)
            }
            is ApiResult.Err -> {
                // 服务端已通过 WS 回推确认消息时，即使 HTTP 响应超时也视为成功，清除乐观气泡并停止转圈。
                val confirmed = messagesFor(conversationId).firstOrNull {
                    it.clientId == clientId && it.id != optimistic.id &&
                        it.state != MessageState.Failed && it.state != MessageState.Sending
                }
                if (confirmed != null) {
                    updateConversationPreview(conversationId, confirmed)
                    return ApiResult.Ok(confirmed)
                }
                replaceMessage(conversationId, optimistic.id, optimistic.copy(state = MessageState.Failed))
                result
            }
        }
    }

    /**
     * 聊天记录批量转发：发送一条 card 消息，正文是合并记录 JSON（端到端加密会话里随正文一起加密），
     * meta 只带标题、摘要与条数；非加密会话额外在 meta.record 里保留一份记录供其它客户端查看。
     */
    suspend fun sendChatRecord(
        conversationId: String,
        records: List<ChatRecordItem>,
        sourceName: String,
    ): ApiResult<WeMessage> {
        if (records.isEmpty()) return ApiResult.Err(ApiErrors.map(400, message = "没有可转发的消息"))
        val record = ChatRecord(source = sourceName, records = records)
        val plain = record.encodeLimited()
        val parsed = ChatRecord.parse(plain)
        val count = parsed?.records?.size ?: records.size
        val conversation = conversation(conversationId)
        val decision = decideEncryption(conversation, plain)
        if (decision is EncryptDecision.Blocked) {
            return ApiResult.Err(ApiErrors.map(400, message = decision.reason))
        }
        val payload = (decision as? EncryptDecision.Encrypted)?.payload
        val me = _bootstrap.value.me
        val clientId = Ids.clientId()
        val sourceLabel = sourceName.ifBlank { "聊天" }
        val desc = "来自「$sourceLabel」的 $count 条聊天记录"
        val meta = buildJsonObject {
            put("cardType", "chat_record")
            put("title", "聊天记录")
            put("desc", desc)
            put("count", count)
            put("source", sourceName)
            if (payload == null && parsed != null) put("record", parsed.toJson())
        }
        val optimistic = WeMessage(
            id = "local:$clientId",
            clientId = clientId,
            conversationId = conversationId,
            senderId = me?.id.orEmpty(),
            senderName = me?.name.orEmpty(),
            type = "card",
            content = payload?.content ?: plain,
            createdAt = System.currentTimeMillis(),
            state = MessageState.Sending,
            meta = meta,
            e2eEncrypted = payload != null,
            e2e = payload?.mode,
            iv = payload?.iv,
            keyEnvelopes = payload?.keyEnvelopes.orEmpty(),
            plaintext = if (payload != null) plain else null,
        )
        appendMessage(conversationId, optimistic)
        val result = runApiSuspend {
            val response = api.sendMessage(
                conversationId = conversationId,
                clientId = clientId,
                type = "card",
                content = payload?.content ?: plain,
                meta = meta,
                encrypted = payload != null,
                iv = payload?.iv,
                e2e = payload?.mode,
                keyEnvelopes = payload?.keyEnvelopes?.takeIf { it.isNotEmpty() }?.let { deviceEnvelopesJson(it) },
            )
            val obj = (response as? JsonObject)?.obj("message") ?: (response as JsonObject)
            withReceipt(
                WeMessage.from(obj, conversationId).copy(
                    clientId = clientId,
                    state = MessageState.Sent,
                    plaintext = if (payload != null) plain else null,
                    e2eFailed = false,
                ),
            )
        }
        return when (result) {
            is ApiResult.Ok -> {
                replaceMessage(conversationId, optimistic.id, result.value)
                updateConversationPreview(conversationId, result.value)
                if (payload != null) scheduleDecrypt(conversationId)
                ApiResult.Ok(result.value)
            }
            is ApiResult.Err -> {
                replaceMessage(conversationId, optimistic.id, optimistic.copy(state = MessageState.Failed))
                result
            }
        }
    }

    /**
     * 未接来电卡片：呼出 90 秒无人接听或对方不在线时由主叫方发送到单聊会话，
     * 提醒对方回电或用消息回复（cardType=missed_call，仅携带呼叫模式、原因与时间，不加密）。
     */
    suspend fun sendMissedCallCard(
        conversationId: String,
        callId: String,
        mode: String,
        reason: String,
        callerName: String,
    ): ApiResult<WeMessage> {
        val clientId = Ids.clientId()
        val me = _bootstrap.value.me
        val now = System.currentTimeMillis()
        val safeCaller = callerName.ifBlank { me?.name.orEmpty() }
        val meta = buildJsonObject {
            put("cardType", "missed_call")
            put("title", "未接来电")
            put("mode", mode)
            put("reason", reason)
            put("callId", callId)
            put("callerId", me?.id.orEmpty())
            put("callerName", safeCaller)
            put("callAt", now)
        }
        val content = "未接来电"
        val optimistic = WeMessage(
            id = "local:$clientId",
            clientId = clientId,
            conversationId = conversationId,
            senderId = me?.id.orEmpty(),
            senderName = safeCaller,
            type = "card",
            content = content,
            createdAt = now,
            state = MessageState.Sending,
            meta = meta,
        )
        appendMessage(conversationId, optimistic)
        val result = runApiSuspend {
            val response = api.sendMessage(
                conversationId = conversationId,
                clientId = clientId,
                type = "card",
                content = content,
                meta = meta,
            )
            val obj = (response as? JsonObject)?.obj("message") ?: (response as JsonObject)
            withReceipt(
                WeMessage.from(obj, conversationId).copy(
                    clientId = clientId,
                    state = MessageState.Sent,
                ),
            )
        }
        return when (result) {
            is ApiResult.Ok -> {
                replaceMessage(conversationId, optimistic.id, result.value)
                updateConversationPreview(conversationId, result.value)
                ApiResult.Ok(result.value)
            }
            is ApiResult.Err -> {
                replaceMessage(conversationId, optimistic.id, optimistic.copy(state = MessageState.Failed))
                result
            }
        }
    }

    /** 单条转发：文本与聊天记录重新按目标会话加密发送；图片/视频/文件/语音按原类型与附件 meta 转发。 */
    suspend fun forwardMessage(message: WeMessage, targetConversationId: String): ApiResult<WeMessage> {
        if (message.recalled) return ApiResult.Err(ApiErrors.map(400, message = "已撤回的消息不能转发"))
        return when (message.type) {
            "text" -> sendText(targetConversationId, message.plaintext ?: message.content)
            "card" -> {
                val meta = message.meta
                if (meta?.str("cardType") == "chat_record") {
                    val record = ChatRecord.parse(message.plaintext) ?: ChatRecord.parse(meta.obj("record"))
                    if (record == null || record.records.isEmpty()) {
                        sendText(targetConversationId, "[聊天记录]")
                    } else {
                        sendChatRecord(targetConversationId, record.records, record.source)
                    }
                } else {
                    sendText(targetConversationId, "[" + (meta?.str("title") ?: "卡片消息") + "]")
                }
            }
            "image", "video", "file", "voice" -> {
                val clientId = Ids.clientId()
                val me = _bootstrap.value.me
                val baseMeta = buildJsonObject {
                    message.meta?.forEach { (key, value) ->
                        if (key != "clientId" && key != "attachmentBound") put(key, value)
                    }
                }
                val optimistic = WeMessage(
                    id = "local:$clientId",
                    clientId = clientId,
                    conversationId = targetConversationId,
                    senderId = me?.id.orEmpty(),
                    senderName = me?.name.orEmpty(),
                    type = message.type,
                    content = message.content,
                    createdAt = System.currentTimeMillis(),
                    state = MessageState.Sending,
                    meta = baseMeta,
                    mediaUrl = message.mediaUrl,
                    fileName = message.fileName,
                    duration = message.duration,
                )
                appendMessage(targetConversationId, optimistic)
                val result = runApiSuspend {
                    val response = api.sendMessage(
                        conversationId = targetConversationId,
                        clientId = clientId,
                        type = message.type,
                        content = message.content,
                        meta = baseMeta,
                    )
                    val obj = (response as? JsonObject)?.obj("message") ?: (response as JsonObject)
                    withReceipt(WeMessage.from(obj, targetConversationId).copy(clientId = clientId, state = MessageState.Sent))
                }
                when (result) {
                    is ApiResult.Ok -> {
                        replaceMessage(targetConversationId, optimistic.id, result.value)
                        updateConversationPreview(targetConversationId, result.value)
                        ApiResult.Ok(result.value)
                    }
                    is ApiResult.Err -> {
                        replaceMessage(targetConversationId, optimistic.id, optimistic.copy(state = MessageState.Failed))
                        result
                    }
                }
            }
            else -> sendText(targetConversationId, message.plaintext ?: message.content)
        }
    }

    /** 为本人发出的消息补全已读回执字段（WS 推送的 message:new 只有 readBy，没有 readCount/recipientCount）。 */
    private fun withReceipt(message: WeMessage): WeMessage {
        val meId = _bootstrap.value.me?.id ?: return message
        if (message.senderId != meId) return message
        val conv = conversation(message.conversationId) ?: return message
        if (conv.isAi) {
            // AI 助手会话：收件方为 AI（bot），AI 读取/开始回复后服务端会把 bot 写入 readBy 并广播已读
            val readByBot = message.readBy.contains("bot")
            return message.copy(
                recipientCount = 1,
                readCount = if (readByBot) 1 else 0,
                isRead = readByBot,
            )
        }
        val recipients = if (conv.allHands) {
            _bootstrap.value.users.filter { it.id != message.senderId && it.id != "bot" }.map { it.id }
        } else {
            conv.memberIds.filter { it != message.senderId && it != "bot" }
        }
        val recipientCount = maxOf(message.recipientCount, recipients.size)
        val readCount = maxOf(message.readCount, recipients.count { it in message.readBy })
        return message.copy(
            recipientCount = recipientCount,
            readCount = readCount,
            isRead = message.isRead || (recipientCount > 0 && readCount >= recipientCount),
        )
    }

    suspend fun recall(message: WeMessage): ApiResult<Unit> = runApiSuspend {
        api.recallMessage(message.id)
        patchMessage(message.conversationId, message.id) {
            it.copy(recalled = true, state = MessageState.Recalled, content = "")
        }
    }

    suspend fun markRead(conversationId: String) {
        _bootstrap.value = _bootstrap.value.copy(
            conversations = _bootstrap.value.conversations.map {
                if (it.id == conversationId) it.copy(unread = 0) else it
            },
        ).let { b -> b.copy(unreadTotal = b.conversations.sumOf { it.unread }) }
        try {
            api.markRead(conversationId)
        } catch (e: Exception) {
            // 已读失败不打断浏览，下次进入会话会再同步
        }
    }

    /** 服务端是切换语义，返回值才是最终状态。 */
    suspend fun togglePin(conversationId: String): ApiResult<Boolean> = runApiSuspend {
        val response = api.togglePin(conversationId) as? JsonObject
        val pinned = response?.bool("pinned") ?: conversation(conversationId)?.pinned?.not() ?: false
        _bootstrap.value = _bootstrap.value.copy(
            conversations = _bootstrap.value.conversations
                .map { if (it.id == conversationId) it.copy(pinned = pinned) else it }
                .sortedWith(compareByDescending<WeConversation> { it.pinned }.thenByDescending { it.lastMessageAt }).pinAiFourth(),
        )
        pinned
    }

    suspend fun toggleMute(conversationId: String): ApiResult<Boolean> = runApiSuspend {
        val response = api.toggleMute(conversationId) as? JsonObject
        val muted = response?.bool("muted") ?: conversation(conversationId)?.muted?.not() ?: false
        _bootstrap.value = _bootstrap.value.copy(
            conversations = _bootstrap.value.conversations.map {
                if (it.id == conversationId) it.copy(muted = muted) else it
            },
        )
        muted
    }

    suspend fun readAnnouncement(id: String): ApiResult<Unit> = runApiSuspend {
        api.readAnnouncement(id)
        _bootstrap.value = _bootstrap.value.copy(
            announcements = _bootstrap.value.announcements.map {
                if (it.id == id) it.copy(read = true) else it
            },
        )
    }

    suspend fun markNotificationRead(id: String) {
        _bootstrap.value = _bootstrap.value.copy(
            notifications = _bootstrap.value.notifications.map {
                if (it.id == id) it.copy(read = true) else it
            },
        )
        runCatching { api.readNotification(id) }
    }

    suspend fun markAllNotificationsRead() {
        _bootstrap.value = _bootstrap.value.copy(
            notifications = _bootstrap.value.notifications.map { it.copy(read = true) },
        )
        runCatching { api.readAllNotifications() }
    }

    private var autoRetryingFailed = false

    /** 网络恢复后自动重发此前因断网/弱网失败的本机消息（最多 6 条，避免一次压垮网络）。 */
    private suspend fun autoRetryFailedMessages() {
        if (autoRetryingFailed) return
        val meId = _bootstrap.value.me?.id ?: return
        val targets = _messages.value.entries
            .flatMap { (_, list) ->
                list.filter { it.senderId == meId && it.state == MessageState.Failed && !it.clientId.isNullOrBlank() }
            }
            .take(6)
        if (targets.isEmpty()) return
        autoRetryingFailed = true
        try {
            for (msg in targets) {
                if (conversation(msg.conversationId) == null) continue
                retry(msg)
                delay(250)
            }
        } finally {
            autoRetryingFailed = false
        }
    }

    // ---- 内部状态操作 ----

    private fun appendMessage(conversationId: String, message: WeMessage) {
        // 统一走增量合并：同 id / 同 clientId（乐观占位）自动替换为确认消息并保留本机明文，
        // 其他消息原样保留，绝不因重复/乱序到达而丢掉气泡。
        updateMessages(conversationId) { current -> mergeMessageLists(current, listOf(message)) }
    }

    private fun replaceMessage(conversationId: String, oldId: String, next: WeMessage) {
        updateMessages(conversationId) { current ->
            // 防御：HTTP 响应超时/丢包时，WS 可能已经回推服务端已落库消息（同 clientId）。
            // 此时绝不能再用本地 Failed 乐观占位覆盖已确认消息，否则会出现“实际已发送但界面一直转圈/提示失败”。
            if (next.state == MessageState.Failed && next.clientId != null) {
                val confirmed = current.firstOrNull {
                    it.clientId == next.clientId && it.id != oldId && it.id != next.id &&
                        it.state != MessageState.Failed && it.state != MessageState.Sending
                }
                if (confirmed != null) return@updateMessages current
            }
            val withoutOld = current.filterNot { item ->
                item.id == oldId || (next.clientId != null && item.clientId == next.clientId && item.id != next.id)
            }
            val existingNext = withoutOld.firstOrNull { it.id == next.id }
            val merged = if (existingNext != null) {
                withoutOld.map { item ->
                    if (item.id == next.id) next.copy(plaintext = next.plaintext ?: item.plaintext) else item
                }
            } else {
                withoutOld + next
            }
            sortMessages(merged)
        }
    }

    private fun patchMessage(conversationId: String, messageId: String, transform: (WeMessage) -> WeMessage) {
        updateMessages(conversationId) { current ->
            if (current.none { it.id == messageId }) current
            else current.map { if (it.id == messageId) transform(it) else it }
        }
    }

    private fun updateConversationPreview(conversationId: String, message: WeMessage) {
        val preview = message.safePreview
        _bootstrap.value = _bootstrap.value.copy(
            conversations = _bootstrap.value.conversations
                .map {
                    if (it.id == conversationId) {
                        it.copy(lastMessagePreview = preview, lastMessageAt = message.createdAt)
                    } else {
                        it
                    }
                }
                .sortedWith(compareByDescending<WeConversation> { it.pinned }.thenByDescending { it.lastMessageAt }).pinAiFourth(),
        )
    }

    // ---- WS ----

    private suspend fun collectRealtime() {
        realtime.events.collect { event ->
            when (event) {
                is RealtimeClient.Event.Connected -> {
                    realtimeFailures = 0
                    keyPollStep = 0
                    offlineRevealJob?.cancel()
                    offlineRevealJob = null
                    _connection.value = ConnectionState.Online
                    // 重连后尽快补拉一次，避免断线期间漏掉消息；并自动重发断网时失败的消息
                    if (event.resumed || System.currentTimeMillis() - lastRefreshSuccessAt > 3_000L) {
                        refreshSoon(forceKeySync = true)
                    }
                    scope.launch { autoRetryFailedMessages() }
                }
                RealtimeClient.Event.Disconnected -> {
                    // 短暂抖动不打扰用户：先回到「连接中」并静默重连；
                    // 连续失败达到阈值，或持续 8 秒仍没连上，才真正显示离线提示。
                    realtimeFailures += 1
                    if (_connection.value == ConnectionState.Online) {
                        _connection.value = ConnectionState.Connecting
                    }
                    if (realtimeFailures >= OFFLINE_REVEAL_FAILURES) {
                        offlineRevealJob?.cancel()
                        offlineRevealJob = null
                        _connection.value = ConnectionState.Offline
                    } else if (offlineRevealJob?.isActive != true) {
                        offlineRevealJob = scope.launch {
                            delay(OFFLINE_REVEAL_DELAY_MS)
                            offlineRevealJob = null
                            if (_connection.value != ConnectionState.Online) {
                                _connection.value = ConnectionState.Offline
                            }
                        }
                    }
                }
                is RealtimeClient.Event.Incoming -> handleIncoming(event.type, event.payload)
            }
        }
    }

    private suspend fun handleIncoming(type: String, payload: JsonObject) {
        val meId = _bootstrap.value.me?.id
        when (type) {
            "message:new" -> {
                val obj = payload.obj("message") ?: payload
                val cid = obj.str("conversationId") ?: return
                val parsed = WeMessage.from(obj, cid)
                val decrypted = if (parsed.e2eEncrypted) {
                    // 先查本机持久化明文缓存（自己发出的消息/命中过的历史消息无需再次解密）
                    ensurePlainCacheLoaded()
                    val cached = plainCache[parsed.id]
                    if (cached != null) {
                        parsed.copy(plaintext = cached, e2eFailed = false)
                    } else {
                        val text = runCatching { e2e.decryptMessage(parsed) }.getOrNull()
                        if (text != null) rememberPlain(parsed.id, text)
                        parsed.copy(
                            plaintext = text,
                            e2eFailed = text == null,
                        )
                    }
                } else {
                    parsed
                }
                val message = withReceipt(decrypted)
                appendMessage(cid, message)
                val conversation = conversation(cid)
                val isMine = message.senderId == meId
                // 被 @ 适配：群聊中 @我 或 @所有人（静音群也提醒并加未读），会话预览带 [有人@我] 标记
                val mentionMe = !isMine && meId != null &&
                    (message.mentionAll || message.mentions.contains(meId))
                _bootstrap.value = _bootstrap.value.copy(
                    conversations = _bootstrap.value.conversations.map {
                        if (it.id != cid) it
                        else it.copy(
                            lastMessagePreview = if (mentionMe) "[有人@我] ${message.safePreview}" else message.safePreview,
                            lastMessageAt = message.createdAt,
                            unread = if (isMine || it.id == openConversationId) it.unread
                            else if (it.muted && !mentionMe) it.unread
                            else it.unread + 1,
                        )
                    }.sortedWith(compareByDescending<WeConversation> { it.pinned }.thenByDescending { it.lastMessageAt }).pinAiFourth(),
                ).let { b -> b.copy(unreadTotal = b.conversations.sumOf { it.unread }) }
                if (conversation == null) refresh()
                if (message.e2eEncrypted) {
                    scheduleDecrypt(cid)
                    if (message.plaintext == null) requestKeySyncSoon()
                }
                if (!isMine) {
                    _appEvents.tryEmit(AppEvent.MessageArrived(conversation, message, mentionMe))
                }
                if (message.senderId == "bot") {
                    // 最终 AI 消息已到达：移除流式临时气泡
                    if (_aiStreams.value.containsKey(cid)) {
                        _aiStreams.value = _aiStreams.value - cid
                    }
                    val aiMeta = obj.obj("meta")
                    if (aiMeta != null) {
                        val actions = aiMeta.arr("clientActions").mapNotNull { it as? JsonObject }
                        if (actions.isNotEmpty()) _assistantActions.tryEmit(actions)
                        if (aiMeta.bool("mutated") == true) refreshSoon()
                    }
                }
            }
            "message:envelopes" -> {
                val messageId = payload.str("messageId", "id") ?: return
                val envelopes = org.wepo2021.office.core.crypto.parseDeviceEnvelopeMap(payload.obj("keyEnvelopes"))
                if (envelopes.isEmpty()) return
                var touchedConversation: String? = null
                // 原子更新最新列表中的目标消息，绝不覆盖并发新增的气泡
                _messages.update { latest ->
                    if (latest.values.none { list -> list.any { it.id == messageId } }) return@update latest
                    val out = HashMap(latest)
                    latest.forEach { (cid, list) ->
                        if (list.none { it.id == messageId }) return@forEach
                        touchedConversation = cid
                        out[cid] = list.map { message ->
                            if (message.id != messageId) return@map message
                            val merged = message.keyEnvelopes.toMutableMap()
                            envelopes.forEach { (uid, devices) ->
                                merged[uid] = merged[uid].orEmpty() + devices
                            }
                            val next = message.copy(keyEnvelopes = merged)
                            val text = runCatching { e2e.decryptMessage(next) }.getOrNull()
                            if (text != null) rememberPlain(message.id, text)
                            next.copy(plaintext = text ?: message.plaintext, e2eFailed = text == null && message.plaintext == null)
                        }
                    }
                    out
                }
                if (touchedConversation != null) {
                    _bootstrap.value = _bootstrap.value.copy(
                        conversations = recomputePreviews(_bootstrap.value.conversations, _messages.value),
                    )
                }
            }
            "message:recall" -> {
                val id = payload.str("id", "messageId") ?: return
                val cid = payload.str("conversationId")
                if (cid != null) {
                    patchMessage(cid, id) { it.copy(recalled = true, state = MessageState.Recalled, content = "") }
                }
            }
            // 语音消息转文字结果（服务端识别完成或读取缓存后广播）
            "message:transcript" -> {
                val id = payload.str("messageId", "id") ?: return
                val text = payload.str("transcript", "text")?.trim().orEmpty()
                if (text.isBlank()) return
                val cid = payload.str("conversationId")
                    ?: _messages.value.entries.firstOrNull { (_, list) -> list.any { it.id == id } }?.key
                    ?: return
                patchMessage(cid, id) { it.copy(transcript = text) }
            }
            "message:favorite" -> Unit
            "ai:stream_start" -> {
                val cid = payload.str("conversationId") ?: return
                _aiStreams.value = _aiStreams.value + (cid to "")
            }
            "ai:stream_delta" -> {
                val cid = payload.str("conversationId") ?: return
                val delta = payload.str("delta").orEmpty()
                if (delta.isNotEmpty()) {
                    _aiStreams.value = _aiStreams.value + (cid to ((_aiStreams.value[cid] ?: "") + delta))
                }
            }
            "ai:stream_reset" -> {
                val cid = payload.str("conversationId") ?: return
                _aiStreams.value = _aiStreams.value + (cid to "")
            }
            "ai:stream_end" -> {
                val cid = payload.str("conversationId") ?: return
                _aiStreams.value = _aiStreams.value - cid
            }
            "message:burned" -> {
                val mid = payload.str("messageId", "id") ?: return
                val cid = payload.str("conversationId")
                    ?: _messages.value.entries.firstOrNull { (_, list) -> list.any { it.id == mid } }?.key
                    ?: return
                forgetPlain(mid)
                if (messagesFor(cid).none { it.id == mid && !it.burned }) return
                updateMessages(cid) { current ->
                    current.map {
                        if (it.id == mid) it.copy(burned = true, content = "", plaintext = null) else it
                    }
                }
                _bootstrap.value = _bootstrap.value.copy(
                    conversations = recomputePreviews(_bootstrap.value.conversations, _messages.value),
                )
            }
            "conversation:watermark" -> {
                val cid = payload.str("conversationId", "id") ?: return
                val list = payload.stringList("watermarkBy")
                _bootstrap.value = _bootstrap.value.copy(
                    conversations = _bootstrap.value.conversations.map {
                        if (it.id == cid) it.copy(watermarkBy = list) else it
                    },
                )
            }
            "conversation:e2e-pref" -> {
                val cid = payload.str("conversationId", "id") ?: return
                val list = payload.stringList("e2eEnabledBy")
                applyConversationE2ePref(cid, list)
            }
            // 别人读了消息：只更新对应消息的已读回执，不动自己的未读数
            "conversation:read" -> {
                val cid = payload.str("id", "conversationId") ?: return
                val readerId = payload.str("userId") ?: return
                val ids = payload.stringList("messageIds").toSet()
                if (ids.isEmpty()) return
                if (messagesFor(cid).isEmpty()) return
                updateMessages(cid) { current ->
                    current.map { message ->
                        if (message.id !in ids || message.readBy.contains(readerId)) {
                            message
                        } else {
                            val readBy = message.readBy + readerId
                            val readCount = message.readCount + 1
                            message.copy(
                                readBy = readBy,
                                readCount = readCount,
                                isRead = message.isRead ||
                                    (message.recipientCount > 0 && readCount >= message.recipientCount),
                            )
                        }
                    }
                }
            }
            "conversation:history-cleared" -> {
                val cid = payload.str("id", "conversationId") ?: return
                _messages.update { it + (cid to emptyList()) }
                _hasMore.value = _hasMore.value + (cid to false)
                _bootstrap.value = _bootstrap.value.copy(
                    conversations = _bootstrap.value.conversations.map {
                        if (it.id == cid) it.copy(lastMessagePreview = "", unread = 0) else it
                    },
                ).let { b -> b.copy(unreadTotal = b.conversations.sumOf { it.unread }) }
            }
            "presence" -> {
                val userId = payload.str("userId") ?: return
                val online = payload.bool("online") ?: return
                // 状态未变化时不重建整个 bootstrap，避免无意义地触发整页重组
                val cur = _bootstrap.value
                val userChanged = cur.users.any { it.id == userId && it.online != online }
                val friendChanged = cur.friends.any { it.id == userId && it.online != online }
                if (!userChanged && !friendChanged) return
                _bootstrap.value = cur.copy(
                    users = if (userChanged) cur.users.map { if (it.id == userId) it.copy(online = online) else it } else cur.users,
                    friends = if (friendChanged) cur.friends.map { if (it.id == userId) it.copy(online = online) else it } else cur.friends,
                )
            }
            // 会话元数据（群名/成员/加密状态/水印等）变化：直接按事件里的会话对象增量更新本地，不再整份刷新 bootstrap。
            // 之前收到 E2E 补信封触发的 conversation:update 就会全量刷新，既卡顿又容易把刚发出的气泡覆盖掉。
            "conversation:update" -> {
                val obj = payload.obj("conversation")
                val meId = _bootstrap.value.me?.id.orEmpty()
                val existing = obj?.str("id")?.let { conversation(it) }
                if (obj != null && meId.isNotBlank() && existing != null) {
                    val fresh = WeConversation.from(obj, meId, existing.unread)
                    applyConversation(
                        existing.copy(
                            name = fresh.name,
                            isGroup = fresh.isGroup,
                            avatarUrl = fresh.avatarUrl ?: existing.avatarUrl,
                            memberIds = fresh.memberIds,
                            memberCount = fresh.memberCount.takeIf { it > 0 } ?: existing.memberCount,
                            peerId = fresh.peerId ?: existing.peerId,
                            ownerId = fresh.ownerId ?: existing.ownerId,
                            adminIds = fresh.adminIds,
                            announcement = fresh.announcement ?: existing.announcement,
                            description = fresh.description ?: existing.description,
                            allHands = fresh.allHands,
                            departmentId = fresh.departmentId ?: existing.departmentId,
                            e2e = fresh.e2e,
                            ai = fresh.ai || existing.ai,
                            watermarkBy = fresh.watermarkBy,
                            e2eEnabledBy = fresh.e2eEnabledBy,
                        ),
                    )
                } else {
                    refreshSoon()
                }
            }
            "conversation:new" -> refreshSoon()
            "conversation:removed" -> {
                val cid = payload.str("conversationId", "id")
                if (!cid.isNullOrBlank()) {
                    removeConversation(cid)
                    _messages.update { it - cid }
                }
                refreshSoon()
            }
            // 有新设备注册了加密公钥：立刻刷新目录并强制为所有缺失设备补齐群聊/单聊密钥信封
            "keys:update" -> {
                keyPollStep = 0
                identityRefreshAttempts = 0
                scheduleKeyUpdateSync()
            }
            "approval:update" -> {
                val obj = payload.obj("approval") ?: payload
                val id = obj.str("id") ?: return
                _bootstrap.value = _bootstrap.value.copy(
                    approvals = _bootstrap.value.approvals.map {
                        if (it.id == id) {
                            it.copy(
                                status = obj.str("status") ?: it.status,
                                revision = obj.int("revision") ?: it.revision,
                            )
                        } else {
                            it
                        }
                    },
                )
            }
            "announcement:new" -> {
                val obj = payload.obj("announcement") ?: payload
                val announcement = WeAnnouncement(
                    id = obj.str("id").orEmpty(),
                    title = obj.str("title").orEmpty(),
                    content = obj.str("content").orEmpty(),
                    authorName = obj.str("authorName").orEmpty(),
                    createdAt = System.currentTimeMillis(),
                )
                if (announcement.id.isNotBlank()) {
                    _bootstrap.value = _bootstrap.value.copy(
                        announcements = listOf(announcement) + _bootstrap.value.announcements,
                    )
                }
            }
            "notification:new" -> {
                val obj = payload.obj("notification") ?: payload
                val notification = WeNotification(
                    id = obj.str("id").orEmpty(),
                    type = obj.str("type") ?: "system",
                    title = obj.str("title").orEmpty(),
                    body = obj.str("body", "content").orEmpty(),
                    createdAt = System.currentTimeMillis(),
                    link = obj.str("link", "url", "actionUrl", "action_url"),
                )
                if (notification.id.isNotBlank()) {
                    _bootstrap.value = _bootstrap.value.copy(
                        notifications = listOf(notification) + _bootstrap.value.notifications,
                    )
                    if (notification.type == "ding") {
                        val senderName = obj.str("senderName")
                            ?: notification.title.substringBefore(" DING")
                        _appEvents.tryEmit(
                            AppEvent.Ding(
                                title = notification.title.ifBlank { "DING 提醒" },
                                body = notification.body,
                                conversationId = notification.link
                                    ?.substringAfter("/chat/", "")
                                    ?.substringBefore("?")
                                    ?.takeIf { it.isNotBlank() },
                                senderName = senderName,
                                deptName = obj.str("deptName").orEmpty(),
                                senderTitle = obj.str("senderTitle").orEmpty(),
                            ),
                        )
                    } else if (notification.type != "mention") {
                        // mention 类型通知已在 message:new 中按被 @ 消息提醒，这里不再重复弹横幅/通知
                        _appEvents.tryEmit(
                            AppEvent.Notice(
                                id = notification.id,
                                type = notification.type,
                                title = notification.title.ifBlank { "新通知" },
                                body = notification.body,
                                link = notification.link,
                            ),
                        )
                    }
                }
            }
            "account:status" -> {
                val frozen = payload.bool("frozen") ?: (payload.str("status")?.equals("frozen", true) == true)
                auth.onAccountStatus(
                    frozen = frozen,
                    reason = payload.str("freezeReason", "reason"),
                    dept = payload.str("freezeDept", "freezeDepartment"),
                    until = payload.epochMillis("frozenUntil", "freezeUntil"),
                )
            }
            "accel:visibility" -> {
                // 远控开关：管理员在后台切换后，立即更新当前用户并刷新底部导航与入口。
                val enabled = payload.bool("accelEnabled") ?: payload.bool("accel_enabled") ?: false
                val boot = _bootstrap.value
                val me = boot.me
                if (me != null) {
                    _bootstrap.value = boot.copy(me = me.copy(accelEnabled = enabled))
                }
                refresh()
            }
            "app:config" -> _hotConfigUpdates.tryEmit(Unit)
            // 客户端更新推送：兼容多种事件名与嵌套结构（release / update / data 或直接扁平版本清单）
            "app:update", "app:release", "app:version", "version:update", "update:push", "release:new" -> {
                val payloadObject = payload.obj("release") ?: payload.obj("update") ?: payload.obj("data") ?: payload
                _updatePushes.tryEmit(payloadObject)
            }
            "call:incoming" -> {
                val callId = payload.str("callId") ?: return
                val fromId = payload.str("from") ?: return
                val incoming = AppEvent.IncomingCall(
                    callId = callId,
                    fromId = fromId,
                    fromName = payload.str("fromName").orEmpty().ifBlank { "同事" },
                    mode = if (payload.str("mode") == "audio") "audio" else "video",
                )
                org.wepo2021.office.core.notify.IncomingCallBus.post(incoming)
                _appEvents.tryEmit(incoming)
            }
            // 通话信令：对方接听 / 拒接 / 挂断 / 忙线 / 不在线，交给原生层立即同步通话页与来电界面
            "call:accepted", "call:rejected", "call:ended", "call:busy", "call:unavailable" -> {
                val callId = payload.str("callId") ?: return
                if (type in setOf("call:rejected", "call:ended", "call:busy", "call:unavailable")) {
                    org.wepo2021.office.core.notify.IncomingCallBus.clear(callId)
                }
                _appEvents.tryEmit(
                    AppEvent.CallSignal(
                        type = type,
                        callId = callId,
                        fromId = payload.str("from").orEmpty(),
                    ),
                )
            }
            "friend:update" -> refresh()
            "typing" -> {
                val cid = payload.str("conversationId") ?: return
                val uid = payload.str("userId") ?: return
                if (uid == _bootstrap.value.me?.id) return
                val active = payload.bool("active") ?: true
                val now = System.currentTimeMillis()
                _typing.value = if (active) {
                    _typing.value + (cid to ((_typing.value[cid] ?: emptyMap()) + (uid to now)))
                } else {
                    val m = (_typing.value[cid] ?: emptyMap()) - uid
                    if (m.isEmpty()) _typing.value - cid else _typing.value + (cid to m)
                }
                if (active) {
                    // 网页端断线/退出时可能来不及发 active=false：4 秒无更新自动消失
                    scope.launch {
                        delay(4_000)
                        val latest = _typing.value[cid]?.get(uid) ?: return@launch
                        if (latest <= now) {
                            val m = (_typing.value[cid] ?: emptyMap()) - uid
                            _typing.value = if (m.isEmpty()) _typing.value - cid else _typing.value + (cid to m)
                        }
                    }
                }
            }
            else -> Unit
        }
    }

    /** 发送「正在输入」状态（WS typing）：活跃时对方输入栏上方显示「正在输入…」。 */
    fun sendTyping(conversationId: String, active: Boolean): Boolean {
        if (conversationId.isBlank()) return false
        val payload = buildJsonObject {
            put("type", "typing")
            put("conversationId", conversationId)
            put("active", active)
        }
        return realtime.send(payload)
    }

    /** 发送通话信令（call:reject / call:end / call:busy），与网页端走同一条实时通道。 */
    fun sendCallSignal(type: String, to: String, callId: String, mode: String? = null): Boolean {
        val payload = kotlinx.serialization.json.buildJsonObject {
            put("type", type)
            put("to", to)
            put("callId", callId)
            if (mode != null) put("mode", mode)
        }
        return realtime.send(payload)
    }

    /** 当前打开的会话 id：用于未读计数不给自己正在看的那条 +1。 */
    @Volatile
    var openConversationId: String? = null
        private set

    fun setOpenConversation(id: String?) {
        val previous = openConversationId
        openConversationId = id
        // 离开/切换会话时立即取消上一个会话还在跑的全量解密，避免快速切换时动画卡顿
        if (previous != null && previous != id) {
            decryptJobs.remove(previous)?.cancel()
        }
    }
}

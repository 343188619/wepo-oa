package com.wepo.oa.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.wepo.oa.BuildConfig
import com.wepo.oa.ui.DingSpeech
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.File
import java.security.MessageDigest

data class Route(val name: String, val arg: String? = null, val depth: Int = 0)

data class IncomingCall(
    val callId: String,
    val fromId: String,
    val fromName: String,
    val mode: String
)

enum class ToastKind { SUCCESS, ERROR, INFO, BUSY }
data class ToastMessage(
    val id: Long,
    val text: String,
    val kind: ToastKind = ToastKind.INFO,
    val duration: Long = 3200
)

private val PHONE_PATTERN = Regex("^1[3-9]\\d{9}$")

internal fun normalizedCnPhone(value: String?): String {
    var phone = value.orEmpty().filter { it.isDigit() }
    if (phone.startsWith("0086")) phone = phone.removePrefix("0086")
    else if (phone.length == 13 && phone.startsWith("86")) phone = phone.removePrefix("86")
    return phone
}

class AppState(context: Context) {
        val appContext: Context = context.applicationContext
    val session = SessionStore(appContext)
    val api = Api(session)
    val accelApi = AccelApi(appContext)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val accelJson = Json { ignoreUnknownKeys = true; isLenient = true }

    var boot by mutableStateOf<Bootstrap?>(null)
    var accelAccount by mutableStateOf(loadAccelAccount())
        private set
    var accelMode by mutableStateOf(session.accelMode)
        private set
    var accelBusy by mutableStateOf(false)
        private set
    var accelError by mutableStateOf<String?>(null)
    var loggedIn by mutableStateOf(session.loggedIn)
        private set
    var booting by mutableStateOf(false)
        private set
    var bootError by mutableStateOf<String?>(null)
        private set
    var toast by mutableStateOf<ToastMessage?>(null)
        private set
    var dingAlert by mutableStateOf<Notification?>(null)
        private set
    /** 第一遍朗读完成后才允许关闭；关闭后语音继续播放第二遍。 */
    var dingCanClose by mutableStateOf(false)
        private set
    var dingRemainingSeconds by mutableStateOf(0)
        private set
    var incomingCall by mutableStateOf<IncomingCall?>(null)
        private set
    private val incomingCallNotifyId = 0x0CA11
    var wsState by mutableStateOf("offline")
        private set
    var syncForeground by mutableStateOf(false)
        internal set
    var reduceMotion by mutableStateOf(false)
        private set
    var e2eEnabled by mutableStateOf(session.e2eEnabled)
        private set
    @JvmName("changeE2EEnabled")
    fun setE2EEnabled(enabled: Boolean) {
        e2eEnabled = enabled
        session.e2eEnabled = enabled
    }
    val decryptedMessages = androidx.compose.runtime.mutableStateMapOf<String, String>()
    val translatedMessages = androidx.compose.runtime.mutableStateMapOf<String, String>()
    val translatingMessages = mutableStateMapOf<String, Boolean>()
    var translationRevision by mutableStateOf(0)
        private set
    var languageCode by mutableStateOf(session.languageCode)
        private set
    var languageSelected by mutableStateOf(session.languageCode.isNotBlank())
        private set

    fun selectLanguage(code: String) {
        val next = if (code == "en") "en" else "zh"
        languageCode = next
        languageSelected = true
        session.languageCode = next
        com.wepo.oa.ui.I18n.setLanguage(next)
    }

    var themeMode by mutableStateOf(session.themeMode)
        private set
    @JvmName("changeThemeMode")
    fun setThemeMode(mode: String) {
        themeMode = if (mode in setOf("system", "light", "dark")) mode else "system"
        session.themeMode = themeMode
    }
    val transfers by lazy { TransferManager(appContext, api, scope) }
    val friendRequests: List<FriendRequest> get() = boot?.friendRequests.orEmpty()
    val friends: List<User> get() = boot?.friends.orEmpty()
    private val deptIndex by lazy { HashMap<String, Department?>() }
    private val userIndex by lazy { HashMap<String, User?>() }
    private var lastBootId: Bootstrap? = null

    var tab by mutableStateOf(0)
    var showFriendRequests by mutableStateOf(false)
    /** 每次通知/横幅直达时递增，确保已在好友页时也能展开并定位申请。 */
    var friendRequestFocusToken by mutableStateOf(0)
    var highlightedFriendRequestId by mutableStateOf<String?>(null)
    /** 收到新申请时显示应用内强提醒；处理或查看后消失。 */
    var friendRequestAlert by mutableStateOf<FriendRequest?>(null)
    private var lastFriendRequestSignature = ""
    private var friendRequestBaselineReady = false
    /** 从聊天卡片等入口跳转到维科视频时，待打开的视频 ID。 */
    var pendingVideoId by mutableStateOf<String?>(null)
    /** 每次点击视频卡片递增，确保连续打开也能触发定位。 */
    var videoOpenToken by mutableStateOf(0)
    val routes: SnapshotStateList<Route> = mutableStateListOf()

    /** 系统分享进入的待发送文件；非空时覆盖普通页面，取消或完成后清空。 */
    var incomingShare by mutableStateOf(IncomingShare.restore(session.pendingIncomingShare))
        private set

    fun acceptIncomingShare(files: List<SharedFile>) {
        if (files.isEmpty()) return
        incomingShare = files
        session.pendingIncomingShare = IncomingShare.serialize(files)
        tab = 0
        routes.clear()
    }

    fun clearIncomingShare() {
        incomingShare = emptyList()
        session.pendingIncomingShare = ""
    }

    fun openVideo(videoId: String) {
        if (videoId.isBlank()) return
        pendingVideoId = videoId
        videoOpenToken += 1
        routes.clear()
        tab = 3
    }

    val messageFlow = MutableSharedFlow<Message>(extraBufferCapacity = 200)
    val historyClearFlow = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val meetingChatFlow = MutableSharedFlow<MeetingChat>(extraBufferCapacity = 100)
    val tick = MutableStateFlow(0)

    /** key=conversationId:userId；value=最后一次输入事件的单调时钟时间。 */
    private val typingEvents = androidx.compose.runtime.mutableStateMapOf<String, Long>()
    private var typingExpiryJob: Job? = null
    private var lastTypingSentAt = 0L
    var onlineVersion by mutableStateOf(0)
        private set

    fun typingUserIds(conversationId: String): List<String> {
        val now = System.currentTimeMillis()
        return typingEvents.mapNotNull { (key, at) ->
            if (!key.startsWith("$conversationId:") || now - at > 5_000) return@mapNotNull null
            key.removePrefix("$conversationId:")
        }.distinct()
    }

    fun sendTyping(conversationId: String, active: Boolean = true) {
        if (!active) {
            lastTypingSentAt = 0L
            sendWs(buildJsonObject {
                put("type", "typing")
                put("conversationId", conversationId)
                put("active", false)
            })
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastTypingSentAt < 2_000) return
        lastTypingSentAt = now
        sendWs(buildJsonObject {
            put("type", "typing")
            put("conversationId", conversationId)
            put("active", true)
        })
    }

    fun clearTyping(conversationId: String? = null) {
        if (conversationId == null) typingEvents.clear()
        else typingEvents.keys.removeAll { it.startsWith("$conversationId:") }
    }

    private fun handleTypingEvent(root: JsonObject) {
        val conversationId = root["conversationId"]?.jsonPrimitive?.content ?: return
        val userId = root["userId"]?.jsonPrimitive?.content ?: return
        if (userId == me?.id) return
        val active = root["active"]?.jsonPrimitive?.content?.let { it == "true" || it == "1" } ?: true
        val key = "$conversationId:$userId"
        if (!active) {
            typingEvents.remove(key)
        } else {
            typingEvents[key] = System.currentTimeMillis()
            if (typingExpiryJob?.isActive != true) {
                typingExpiryJob = scope.launch {
                    while (true) {
                        delay(1_000)
                        val now = System.currentTimeMillis()
                        val expired = typingEvents.filterValues { now - it > 5_000 }.keys
                        if (expired.isNotEmpty()) {
                            expired.forEach(typingEvents::remove)
                            onlineVersion += 1
                        }
                        if (typingEvents.isEmpty()) break
                    }
                }
            }
            onlineVersion += 1
        }
    }

    private fun handlePresenceEvent(root: JsonObject) {
        val userId = root["userId"]?.jsonPrimitive?.content ?: return
        val online = root["online"]?.jsonPrimitive?.content?.let { it == "true" || it == "1" } ?: return
        val current = boot ?: return
        fun updated(user: User) = if (user.id == userId) user.copy(online = online) else user
        val updatedUsers = current.users.map(::updated)
        val updatedFriends = current.friends.map(::updated)
        boot = current.copy(users = updatedUsers, friends = updatedFriends)
        updatedUsers.firstOrNull { it.id == userId }?.let { userIndex[userId] = it }
            ?: updatedFriends.firstOrNull { it.id == userId }?.let { userIndex[userId] = it }
        onlineVersion += 1
    }

    private var socket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var heartbeatJob: Job? = null
    private var socketRetry = 0
    private var connectGeneration = 0
    private var foreground by mutableStateOf(false)
    val isForeground: Boolean get() = foreground
    private var lastSocketMessageAt = 0L
    private val handledNotificationIds = LinkedHashSet<String>().apply {
        addAll(session.spokenDingIds)
    }
    private var syncServiceStarted = false
    private var notificationBaselineReady = false
    private var notificationWatchJob: Job? = null
    private var notificationPolling = false
    private var lastNotificationPollAt = 0L
    private val connectivity by lazy { appContext.getSystemService(ConnectivityManager::class.java) }
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (session.token.isNotBlank()) scope.launch {
                delay(600)
                if (foreground && wsState != "online") connectSocket(force = true)
            }
        }

        override fun onLost(network: Network) {
            if (session.token.isNotBlank()) {
                wsState = "offline"
                runCatching { socket?.cancel() }
                socket = null
                scheduleReconnect()
            }
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = Unit
    }

    init {
        if (session.languageCode.isNotBlank()) com.wepo.oa.ui.I18n.setLanguage(session.languageCode)
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivity?.registerNetworkCallback(request, networkCallback)
        }
    }

    @JvmName("changeSyncForeground")
    fun setSyncForeground(enabled: Boolean) {
        syncForeground = enabled
        session.syncForeground = enabled
        if (enabled && session.token.isNotBlank()) {
            syncServiceStarted = true
            MessageForegroundService.start(appContext)
            startNotificationWatch()
            info("已开启后台 DING 值守；系统仍可能限制后台运行")
        } else {
            syncServiceStarted = false
            MessageForegroundService.stop(appContext)
            info("已关闭后台值守；仍保留系统通知，DING 实时朗读可能延迟")
        }
    }

    /** 已登录进程冷启动/恢复时也按用户设置启动值守，不只在登录动作里启动。 */
    fun ensureBackgroundWatch() {
        if (session.token.isBlank()) return
        if (session.syncForeground && !syncServiceStarted) {
            syncServiceStarted = true
            MessageForegroundService.start(appContext)
        }
        startNotificationWatch()
    }

    fun onForegroundChanged(inForeground: Boolean) {
        foreground = inForeground
        if (inForeground && loggedIn) {
            if (wsState != "online") connectSocket(force = true)
            startUpdateWatch()
            scope.launch {
                refresh(silent = true)
                pollNotifications(force = true)
            }
        } else {
            updateWatchJob?.cancel()
            updateWatchJob = null
        }
    }

    private var updateWatchJob: Job? = null

    /** 前台每 30 秒检查一次版本，管理员发布强制更新后无需重启即可弹窗。 */
    private fun startUpdateWatch() {
        if (!loggedIn || !foreground) return
        if (updateWatchJob?.isActive == true) return
        updateWatchJob = scope.launch {
            while (loggedIn && foreground) {
                checkUpdate()
                delay(30_000)
            }
        }
    }

    private fun hasNetwork(): Boolean {
        val manager = connectivity ?: return true
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // 更新状态
    var updateInfo by mutableStateOf<VersionInfo?>(null)
    var updateDownloading by mutableStateOf(false)
    var updateProgress by mutableStateOf(0f)
    var updateDownloaded by mutableStateOf(0L)
    var updateTotal by mutableStateOf(0L)
    var updateSpeed by mutableStateOf(0L)
    var updateVerifying by mutableStateOf(false)
    var updateError by mutableStateOf<String?>(null)
    var updateFile by mutableStateOf<File?>(null)
    var updateDismissed by mutableStateOf(false)

    val me: User? get() = boot?.me

    fun toast(message: String, kind: ToastKind = ToastKind.INFO, duration: Long = 3200) {
        val safe = sanitizeError(message).ifBlank { "操作未完成，请稍后重试" }
        val effective = if (kind == ToastKind.INFO) {
            when {
                safe.contains(Regex("失败|错误|无法|不能|无权|无效|超时|异常|未找到|请先|请输入|请选择|需要|超过|不可")) -> ToastKind.ERROR
                safe.startsWith("已") || safe.contains("成功") -> ToastKind.SUCCESS
                else -> kind
            }
        } else kind
        val localized = com.wepo.oa.ui.I18n.tr(safe).take(240)
        toast = ToastMessage(System.nanoTime(), localized, effective, duration)
    }

    fun success(message: String) = toast(message, ToastKind.SUCCESS)
    fun info(message: String) = toast(message, ToastKind.INFO)
    fun error(message: String?) = toast(sanitizeError(message), ToastKind.ERROR, 4600)
    fun dismissToast() { toast = null }

    fun sanitizeError(raw: String?): String {
        if (raw.isNullOrBlank()) return "网络或服务器异常，请稍后重试"
        var value = raw
            .replace(Regex("(?i)(authorization|bearer|token|password|passwd)\\s*[:=]\\s*\\S+"), "$1已隐藏")
            .replace(Regex("(?i)https?://\\S+"), "服务器地址")
            .replace(Regex("\\bat\\s+[\\w.$]+\\([^)]*\\)"), "")
            .lineSequence().firstOrNull()?.trim().orEmpty()
        if (value.length > 180 || value.contains("Exception", true) || value.contains("okhttp", true)) {
            value = when {
                raw.contains("FRIEND_REQUIRED") || raw.contains("好友") -> "你们还不是好友，需先发送好友申请"
                raw.contains("Unable to resolve host", true) || raw.contains("timeout", true) ||
                    raw.contains("ConnectException", true) || raw.contains("网络", true) -> "网络连接失败，请检查网络后重试"
                raw.contains("403") -> "没有权限执行此操作"
                raw.contains("413") || raw.contains("too large", true) -> "文件超过允许的大小"
                raw.contains("507") -> "服务器存储空间不足"
                else -> "操作失败，请稍后重试"
            }
        }
        return value.ifBlank { "操作失败，请稍后重试" }
    }

    private fun rebuildIndexes(data: Bootstrap) {
        deptIndex.clear()
        userIndex.clear()
        data.departments.associateByTo(deptIndex) { it.id }
        data.users.associateByTo(userIndex) { it.id }
        data.friends.forEach { friend -> if (userIndex[friend.id] == null) userIndex[friend.id] = friend }
    }

    fun push(name: String, arg: String? = null) {
        routes.add(Route(name, arg, routes.size + 1))
    }

    fun pop(): Boolean {
        if (routes.isNotEmpty()) {
            routes.removeAt(routes.size - 1)
            return true
        }
        return false
    }

    fun replaceRoot(name: String, arg: String? = null) {
        routes.clear()
        routes.add(Route(name, arg, 1))
    }

    fun handleDeepLink(link: String?) {
        if (link.isNullOrBlank() || !loggedIn) return
        when {
            link.startsWith("chat:") -> push("chat", link.removePrefix("chat:"))
            link.startsWith("profile:") -> push("profile", link.removePrefix("profile:"))
            link.startsWith("rtc:") -> push("rtc", link.removePrefix("rtc:"))
            link.startsWith("call:") -> push("rtc", link.removePrefix("call:"))
            link.startsWith("meeting:") -> push("meeting", link.removePrefix("meeting:"))
            link == "incomingcall" -> Unit
            link == "approvals" -> push("approvals")
            link == "documents" -> push("documents")
            link == "announcements" || link.startsWith("announcements:") ||
                link.startsWith("/announcements/") -> push("announcements")
            link == "meetings" -> push("meetings")
            link == "hr" -> push("hr")
            link == "notifications" || link.startsWith("notifications:") ||
                link.startsWith("notification:") -> push("notifications")
            link == "friends" || link.startsWith("contacts") || link.startsWith("friend-request") -> {
                val requestId = link.substringAfter(":", "").substringAfter("/", "")
                    .takeIf { it.isNotBlank() && it != "friends" && it != "requests" }
                openFriendRequests(requestId)
            }
            else -> push("notifications")
        }
    }

    fun userById(id: String?): User? {
        if (id == null) return null
        userIndex[id]?.let { return it }
        return (boot?.users?.firstOrNull { it.id == id } ?: boot?.friends?.firstOrNull { it.id == id })
            ?.also { userIndex[id] = it }
    }

    fun deptName(id: String?): String = deptById(id)?.name ?: "未分配部门"

    fun deptById(id: String?): Department? {
        if (id == null) return null
        if (deptIndex.containsKey(id)) return deptIndex[id]
        return boot?.departments?.firstOrNull { it.id == id }.also { deptIndex[id] = it }
    }

    fun isFriend(userId: String?): Boolean = userId != null && (
        boot?.friends?.any { it.id == userId } == true ||
            boot?.users?.any { it.id == userId && it.isFriend } == true
        )

    fun friendRequestWith(userId: String?): FriendRequest? = userId?.let { id ->
        boot?.friendRequests?.firstOrNull { it.status == "pending" && (it.from == id || it.to == id) }
    }

    val counts: BusinessCounts.Values get() = BusinessCounts.from(boot)

    fun pendingIncomingCount(): Int = counts.friendRequests

    fun openFriendRequests(requestId: String? = null) {
        tab = 1
        routes.clear()
        showFriendRequests = true
        highlightedFriendRequestId = requestId
        friendRequestFocusToken += 1
        friendRequestAlert = null
    }

    /** 对比增量申请，仅对本次新收到的 incoming pending 申请强提醒，避免启动时重复弹窗。 */
    private fun trackIncomingFriendRequests(requests: List<FriendRequest>) {
        val incoming = requests.filter { it.status == "pending" && it.direction == "incoming" }
        val signature = incoming.joinToString(",") { it.id }
        if (!friendRequestBaselineReady) {
            lastFriendRequestSignature = signature
            friendRequestBaselineReady = true
            return
        }
        val previous = lastFriendRequestSignature.split(',').filter { it.isNotBlank() }.toSet()
        val fresh = incoming.firstOrNull { it.id !in previous }
        if (fresh != null && fresh.id != highlightedFriendRequestId) {
            friendRequestAlert = fresh
            CallRinger.startFriendRequest(appContext)
        }
        lastFriendRequestSignature = signature
    }

    suspend fun refreshFriends() {
        try {
            val friends = api.friends().friends
            val requests = api.friendRequests().requests
            val current = boot ?: return
            boot = current.copy(friends = friends, friendRequests = requests)
            rebuildIndexes(boot!!)
            trackIncomingFriendRequests(requests)
        } catch (_: Exception) {
            // 下一次 bootstrap / WS friend:update 会继续同步。
        }
    }

    fun conversationById(id: String?): Conversation? = boot?.conversations?.firstOrNull { it.id == id }

    fun conversationName(conv: Conversation): String {
        if (conv.type == "direct") {
            val peer = conv.memberIds.firstOrNull { it != me?.id }
            return userById(peer)?.name ?: conv.name.ifBlank { "私聊" }
        }
        if (conv.name.isNotBlank()) return conv.name
        return "未命名会话"
    }

    fun messagesFor(conversationId: String): List<Message> =
        boot?.messages?.filter { it.conversationId == conversationId }?.sortedBy { it.createdAt }.orEmpty()

    fun lastMessage(conversationId: String): Message? =
        boot?.messages?.filter { it.conversationId == conversationId }?.maxByOrNull { it.createdAt }

    fun lastSenderName(message: Message?): String {
        if (message == null) return ""
        return if (message.senderId == me?.id) "我" else userById(message.senderId)?.name ?: ""
    }

    fun previewText(message: Message?): String {
        if (message == null) return com.wepo.oa.ui.I18n.tr("暂无消息")
        return when (message.type) {
            "image" -> com.wepo.oa.ui.I18n.tr("[图片]")
            "video" -> com.wepo.oa.ui.I18n.tr("[视频]") + " ${message.meta.name ?: ""}".trim()
            "file" -> com.wepo.oa.ui.I18n.tr("[文件]") + " ${message.meta.name ?: message.content}"
            "voice" -> com.wepo.oa.ui.I18n.tr("[语音]")
            "link" -> com.wepo.oa.ui.I18n.tr("[链接]") + " ${message.meta.title ?: message.content}"
            "card" -> com.wepo.oa.ui.I18n.tr("[卡片]") + " ${message.meta.title ?: message.content}"
            "system" -> message.content
            else -> when {
                message.encrypted -> decryptedMessages[message.id] ?: com.wepo.oa.ui.I18n.tr("[加密消息]")
                message.recalled -> com.wepo.oa.ui.I18n.tr("消息已撤回")
                else -> message.content
            }
        }
    }

    fun unreadOf(conversationId: String): Int = boot?.unreadCounts?.get(conversationId) ?: 0

    val totalUnread: Int get() = boot?.unreadCounts?.values?.sum() ?: 0

    // ------------------------------ 登录与刷新 ------------------------------

    suspend fun login(username: String, password: String): Result<Unit> {
        return try {
            val identifier = username.trim()
            val response = api.login(identifier, password)
            if (response.token.isBlank()) return Result.failure(Exception("登录响应无效"))
            session.lastUsername = identifier
            finishLogin(response)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loginSms(phone: String, code: String): Result<Unit> {
        return try {
            val response = api.loginSms(phone.trim(), code.trim())
            if (response.token.isBlank()) return Result.failure(Exception("登录响应无效"))
            session.lastUsername = phone.trim()
            finishLogin(response)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun finishLogin(response: LoginResponse): Result<Unit> {
        session.token = response.token
        val data = api.bootstrap()
        boot = data
        rebuildIndexes(data)
        clearTyping()
        trackIncomingFriendRequests(data.friendRequests)
        reduceMotion = motionEnabled(data)
        ensureE2EIdentity()
        loggedIn = true
        bootError = null
        if (session.syncForeground) {
            syncForeground = true
            syncServiceStarted = true
            MessageForegroundService.start(appContext)
        }
        connectSocket()
        updateDismissed = false
        checkUpdate()
        NativeNotifications.ensureChannels(appContext)
        if (session.notificationsRequested && NativeNotifications.canNotify(appContext).not()) {
            info("通知权限未开启，可在设置 → 通知与后台中开启")
        }
        // 新的 OA 登录必须重新授权加速身份，不能沿用上一位 OA 用户的加速会话。
        session.clearAccel()
        accelAccount = null
        prepareNotificationBaseline(data.notifications, firstLogin = true)
        startNotificationWatch()
        startUpdateWatch()
        return Result.success(Unit)
    }

    /** 用户在授权页明确同意后，才通过当前 OA 身份核对或开通加速账号。 */
    suspend fun accelLoginWithOa(): Result<AccelAccount> {
        if (accelBusy || session.token.isBlank()) return Result.failure(Exception("OA 登录态已失效"))
        accelBusy = true
        accelError = null
        return try {
            if (!PHONE_PATTERN.matches(normalizedCnPhone(me?.phone))) {
                throw Exception("当前账号未绑定有效的 11 位手机号，请先在个人资料中绑定")
            }
            val result = api.accelSession()
            if (result.token.isBlank()) throw Exception("全球加速未返回登录凭证")
            session.accelToken = result.token
            session.accelPhone = result.account.phone.ifBlank { me?.phone.orEmpty() }
            saveAccelAccount(result.account)
            accelAccount = result.account
            Result.success(result.account)
        } catch (e: Exception) {
            accelError = e.message ?: "全球加速账号同步失败"
            Result.failure(e)
        } finally {
            accelBusy = false
        }
    }

    suspend fun refreshAccel() {
        val token = session.accelToken
        if (token.isBlank()) return
        runCatching { accelApi.me(token) }
            .onSuccess {
                saveAccelAccount(it)
                accelAccount = it
                accelError = null
            }
            .onFailure { accelError = it.message ?: "账号状态刷新失败" }
    }

    fun changeAccelMode(mode: String) {
        val normalized = if (mode == "global") "global" else "rule"
        if (accelMode == normalized && AccelVpn.isRunning) return
        accelMode = normalized
        session.accelMode = normalized
        if (!AccelVpn.isRunning) {
            toast(if (normalized == "global") "已切换为全局模式，连接后生效" else "已切换为规则模式，连接后生效")
            return
        }
        scope.launch {
            AccelVpn.setMode(normalized)
                .onSuccess {
                    toast(if (normalized == "global") "已切换为全局模式" else "已切换为规则模式")
                }
                .onFailure { toast(it.message ?: "模式切换失败") }
        }
    }

    fun accelLogout() {
        session.clearAccel()
        accelAccount = null
        AccelVpn.stop()
    }

    private fun loadAccelAccount(): AccelAccount? {
        val raw = session.accelAccount
        if (raw.isBlank()) return null
        return runCatching { accelJson.decodeFromString<AccelAccount>(raw) }.getOrNull()
    }

    private fun saveAccelAccount(account: AccelAccount) {
        session.accelAccount = runCatching { accelJson.encodeToString(AccelAccount.serializer(), account) }.getOrDefault("")
    }

    fun momentsOf(userId: String): List<Moment> =
        boot?.moments?.filter { it.authorId == userId }?.sortedByDescending { it.createdAt }.orEmpty()

    suspend fun updateProfile(
        name: String? = null,
        title: String? = null,
        phone: String? = null,
        email: String? = null,
        avatarUrl: String? = null,
        coverUrl: String? = null,
        settings: JsonObject? = null,
        phoneSmsCode: String? = null
    ): Result<Unit> {
        return try {
            api.updateMe(name, title, phone, email, avatarUrl, coverUrl, settings, phoneSmsCode)
            refresh()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun motionEnabled(data: Bootstrap): Boolean =
        booleanSetting(data.me.settings, "reduceMotion", false)

    private var e2eRegisteredFor: String? = null

    private fun ensureE2EIdentity() {
        val data = boot ?: return
        val meId = data.me.id
        if (meId.isBlank()) return
        val publicKey = E2ECrypto.ensureIdentity(appContext, meId) ?: return
        if (e2eRegisteredFor == meId) return
        scope.launch {
            val remote = data.publicKeys[meId]
            if (remote == null || remote.toString() != publicKey.toString()) {
                runCatching { api.registerPublicKey(publicKey) }
                val current = boot
                if (current != null) {
                    boot = current.copy(publicKeys = current.publicKeys + (meId to publicKey))
                }
            }
            e2eRegisteredFor = meId
        }
    }

    suspend fun ensureDecrypted(message: Message) {
        if (!message.encrypted || decryptedMessages.containsKey(message.id)) return
        val text = runCatching { decryptMessage(message) }.getOrNull() ?: return
        decryptedMessages[message.id] = text
    }

    suspend fun translateMessage(message: Message) {
        if (translatingMessages[message.id] == true) return
        val source = decryptedMessages[message.id] ?: message.content
        if (source.isBlank() || message.recalled) return
        val target = if (languageCode == "en") "en" else "zh"
        translatingMessages[message.id] = true
        try {
            val result = api.translateMessage(message.id, source, target)
            if (result.translatedText.isNotBlank()) {
                translatedMessages[message.id] = result.translatedText
                translationRevision += 1
            }
        } catch (error: Exception) {
            toast(error.message ?: "翻译失败，请稍后重试", ToastKind.ERROR)
        } finally {
            translatingMessages.remove(message.id)
            translationRevision += 1
        }
    }

    fun clearTranslation(messageId: String) {
        translatedMessages.remove(messageId)
    }

    private fun decryptMessage(message: Message): String? {
        val data = boot ?: return null
        val meId = data.me.id
        val conv = data.conversations.firstOrNull { it.id == message.conversationId } ?: return null
        val iv = message.iv ?: return null
        if (message.e2e == "direct") {
            val peerId = conv.memberIds.firstOrNull { it != meId } ?: return null
            return E2ECrypto.decryptDirect(appContext, meId, conv.id, data.publicKeys[peerId], message.content, iv)
        }
        if (message.e2e == "group") {
            val creatorId = (conv.e2e as? JsonObject)?.get("createdBy")?.jsonPrimitive?.content ?: return null
            return E2ECrypto.decryptGroup(appContext, meId, conv.id, conv.e2e, data.publicKeys[creatorId], message.content, iv)
        }
        return null
    }

    private fun booleanSetting(settings: JsonElement?, key: String, default: Boolean): Boolean =
        (settings as? JsonObject)?.get(key)?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: default

    private fun notificationsAllowed(type: String): Boolean {
        val settings = boot?.me?.settings
        val allowed = when (type) {
            "message" -> booleanSetting(settings, "noticeMessage", true)
            "approval" -> booleanSetting(settings, "noticeApproval", true)
            "announcement", "ding" -> if (type == "ding") true else booleanSetting(settings, "noticeAnnouncement", true)
            else -> true
        }
        if (!allowed) return false
        if (type != "ding" && booleanSetting(settings, "noticeDnd", false)) {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            if (hour >= 22 || hour < 8) return false
        }
        return true
    }

    suspend fun refresh(silent: Boolean = true, announce: Boolean = false) {
        if (!silent) booting = true
        try {
            // 弱网下不能让首屏无限等待；超时后显示重试，而不是永久“正在同步”。
            val next = kotlinx.coroutines.withTimeout(25_000) { api.bootstrap() }
            boot = next
            rebuildIndexes(next)
            typingEvents.keys.removeAll { key ->
                val conversationId = key.substringBefore(':')
                next.conversations.none { it.id == conversationId }
            }
            trackIncomingFriendRequests(next.friendRequests)
            reduceMotion = motionEnabled(next)
            ensureE2EIdentity()
            if (session.syncForeground && !syncServiceStarted) {
                syncForeground = true
                syncServiceStarted = true
                MessageForegroundService.start(appContext)
            }
            bootError = null
            if (announce) success("已刷新")
        } catch (e: Exception) {
            val safe = if (e is java.net.SocketTimeoutException ||
                e is java.io.InterruptedIOException ||
                e is kotlinx.coroutines.TimeoutCancellationException
            ) {
                "同步请求超时，请检查网络后点击重试"
            } else sanitizeError(e.message)
            if (!silent) bootError = safe
            if (announce) error(safe)
            if (e is ApiException && e.status == 401) {
                logout()
                error("登录已失效，请重新登录")
            }
        } finally {
            booting = false
        }
    }

    private fun prepareNotificationBaseline(notifications: List<Notification>, firstLogin: Boolean) {
        if (!notificationBaselineReady || firstLogin) {
            handledNotificationIds.addAll(notifications.map { it.id })
            while (handledNotificationIds.size > 300) {
                val iterator = handledNotificationIds.iterator()
                if (iterator.hasNext()) {
                    iterator.next()
                    iterator.remove()
                } else break
            }
            notificationBaselineReady = true
        }
    }

    /** @return true 表示本次运行首次处理该通知，可发系统提醒/朗读。 */
    private fun markNotificationHandled(id: String): Boolean {
        if (id.isBlank()) return true
        if (!handledNotificationIds.add(id)) return false
        if (handledNotificationIds.size > 300) {
            val keep = handledNotificationIds.toList().takeLast(200)
            handledNotificationIds.clear()
            handledNotificationIds.addAll(keep)
        }
        return true
    }

    private fun rememberSpokenDing(id: String) {
        if (id.isBlank()) return
        val recent = session.spokenDingIds.toMutableList()
        recent.remove(id)
        recent.add(id)
        session.spokenDingIds = recent.takeLast(80).toSet()
    }

    private fun startNotificationWatch() {
        if (notificationWatchJob?.isActive == true) return
        notificationWatchJob = scope.launch {
            while (session.token.isNotBlank()) {
                delay(30_000)
                if (foreground || session.syncForeground) pollNotifications()
            }
        }
    }

    private suspend fun pollNotifications(force: Boolean = false) {
        if (session.token.isBlank() || notificationPolling) return
        val now = System.currentTimeMillis()
        if (!force && now - lastNotificationPollAt < 15_000) return
        lastNotificationPollAt = now
        notificationPolling = true
        try {
            val recent = api.recentNotifications(30).notifications
            val current = boot
            if (current != null) {
                val known = current.notifications.map { it.id }.toSet()
                val additions = recent.filter { it.id !in known }
                if (additions.isNotEmpty()) {
                    boot = current.copy(notifications = (additions + current.notifications)
                        .distinctBy { it.id }
                        .take(500))
                }
            }
            for (notification in recent) {
                if (notification.type != "ding" || notification.read) continue
                if (notificationBaselineReady && notification.id in handledNotificationIds) continue
                if (!markNotificationHandled(notification.id)) continue
                val createdAt = runCatching {
                    java.time.Instant.parse(notification.createdAt).toEpochMilli()
                }.getOrDefault(0L)
                // 冷启动/首次补拉不集中朗读历史积压；只处理最近 30 分钟内的遗漏。
                if (createdAt > 0 && now - createdAt <= 30 * 60_000L) {
                    notifyDingFromPoll(notification)
                }
            }
        } catch (_: Exception) {
            // 下一轮 WS/前台同步继续补拉；不在后台反复弹错误。
        } finally {
            notificationPolling = false
        }
    }

    private fun notifyDingFromPoll(notification: Notification) {
        val linkedConversationId = NotificationTargets.parse(notification.link).conversationId
        NativeNotifications.show(
            appContext,
            NativeNotifications.CHANNEL_DING,
            notification.id.hashCode(),
            notification.title.ifBlank { "DING 紧急提醒" },
            notification.body.ifBlank { "请及时查看" },
            when {
                notification.link.startsWith("/announcements/") -> "announcements"
                linkedConversationId != null -> "chat:$linkedConversationId"
                else -> "notifications:${notification.id}"
            },
            notificationId = notification.id,
            conversationId = linkedConversationId
        )
        handleDingNotification(notification)
    }

    private fun handleDingNotification(notification: Notification) {
        rememberSpokenDing(notification.id)
        dingAlert = notification
        dingCanClose = false
        dingRemainingSeconds = 0
        val dept = notification.deptName.orEmpty().trim()
        val deptText = when {
            dept.isBlank() -> ""
            dept.endsWith("部") || dept.endsWith("中心") || dept.endsWith("组") || dept.endsWith("室") -> dept
            else -> "${dept}部门"
        }
        val speaker = notification.senderName?.takeIf { it.isNotBlank() } ?: "同事"
        val titleText = notification.senderTitle.orEmpty()
            .replace("·", "")
            .replace(" ", "")
            .trim()
        val content = notification.body
            .replace(Regex("""^[^：:]{1,80}[：:]"""), "")
            .take(160)
        val announcementDing = notification.link.startsWith("/announcements/") ||
            notification.title.startsWith("催读")
        val announcementTitle = notification.title.removePrefix("催读：").removePrefix("催读:").trim()
        val spoken = if (announcementDing) {
            "你收到了来自维科生态协会${deptText}${titleText}${speaker}的公告催读。" +
                (if (announcementTitle.isNotBlank()) "公告：$announcementTitle。" else "") +
                "请及时打开维科办公阅读并确认。"
        } else {
            "你收到了来自维科生态协会${deptText}${titleText}${speaker}的DING消息。" +
                (if (content.isNotBlank()) "内容：$content。" else "") +
                "请及时打开内部办公系统查看。"
        }
        DingSpeech.speak(
            appContext,
            spoken,
            onUnavailable = {
                scope.launch {
                    dingCanClose = true
                    dingRemainingSeconds = 0
                    toast(
                        "在线语音暂不可用，请检查网络或稍后重试；DING 弹窗和通知仍会保留",
                        ToastKind.ERROR,
                        6000
                    )
                }
            },
            onProgress = { remainingMs, _ ->
                dingRemainingSeconds = if (remainingMs > 0) (remainingMs + 999) / 1000 else 0
                if (remainingMs <= 0) dingCanClose = true
            },
            onFirstPassCompleted = {
                dingCanClose = true
                dingRemainingSeconds = 0
            },
            audioPath = notification.audioUrl
        )
    }

    fun dismissDing(force: Boolean = false) {
        if (!force && !dingCanClose) {
            toast("本次 DING 需完整朗读一遍后才能关闭", ToastKind.ERROR, 3000)
            return
        }
        // 不停止朗读：关闭弹窗后第二遍继续播放。
        dingAlert = null
    }

    /** 进入时公告弹窗确认：记录已展示并标记已读。 */
    fun acknowledgeAnnouncement(item: Announcement) {
        val current = boot ?: return
        val meId = current.me.id
        boot = current.copy(
            announcements = current.announcements.map { announcement ->
                if (announcement.id != item.id) announcement
                else announcement.copy(
                    readBy = (announcement.readBy + meId).distinct(),
                    shownBy = (announcement.shownBy + meId).distinct()
                )
            }
        )
        scope.launch {
            runCatching { api.markAnnouncementShown(item.id) }
            runCatching { api.readAnnouncement(item.id) }
        }
    }

    fun deleteAnnouncement(item: Announcement) {
        scope.launch {
            try {
                api.deleteAnnouncement(item.id)
                val current = boot
                if (current != null) {
                    boot = current.copy(announcements = current.announcements.filter { it.id != item.id })
                }
                success("公告已删除")
            } catch (e: Exception) {
                error(e.message)
            }
        }
    }

    // ------------------------------ 私聊音视频（微信式 P2P 通话） ------------------------------

    fun callRouteArg(callId: String, peerId: String, peerName: String, mode: String, role: String): String =
        listOf(callId, peerId, mode, role, peerName).joinToString("|") {
            java.net.URLEncoder.encode(it, "UTF-8")
        }

    fun startPrivateCall(peerId: String, peerName: String, mode: String): Boolean {
        if (session.token.isBlank()) {
            toast("登录已失效，请重新登录", ToastKind.ERROR)
            return false
        }
        if (incomingCall != null || routes.lastOrNull()?.name == "call") {
            toast("正在通话中，请先结束当前通话")
            return false
        }
        val callId = java.util.UUID.randomUUID().toString()
        val sent = sendWs(buildJsonObject {
            put("type", "call:invite")
            put("to", peerId)
            put("callId", callId)
            put("mode", mode)
        })
        if (!sent) {
            toast("实时连接尚未建立，请稍后重试", ToastKind.ERROR)
            return false
        }
        CallRinger.startRingback(appContext, 60_000L)
        push("call", callRouteArg(callId, peerId, peerName, mode, "caller"))
        return true
    }

    fun acceptIncomingCall() {
        val call = incomingCall ?: return
        incomingCall = null
        CallRinger.stopIncoming()
        NativeNotifications.cancel(appContext, incomingCallNotifyId)
        sendWs(buildJsonObject {
            put("type", "call:accept")
            put("to", call.fromId)
            put("callId", call.callId)
        })
        push("call", callRouteArg(call.callId, call.fromId, call.fromName, call.mode, "callee"))
    }

    fun rejectIncomingCall() {
        val call = incomingCall ?: return
        incomingCall = null
        CallRinger.stopIncoming()
        NativeNotifications.cancel(appContext, incomingCallNotifyId)
        sendWs(buildJsonObject {
            put("type", "call:reject")
            put("to", call.fromId)
            put("callId", call.callId)
        })
    }

    /** 主叫在对方接听前取消：关闭被叫的来电浮层、铃声与通知。 */
    private fun dismissIncomingCall(message: String? = null) {
        incomingCall = null
        CallRinger.stopIncoming()
        NativeNotifications.cancel(appContext, incomingCallNotifyId)
        if (!message.isNullOrBlank()) toast(message)
    }

    fun endActiveCall(callId: String, peerId: String) {
        CallRinger.stopAll()
        if (callId.isBlank() || peerId.isBlank()) return
        sendWs(buildJsonObject {
            put("type", "call:end")
            put("to", peerId)
            put("callId", callId)
        })
    }

    fun logout() {
        disconnectSocket()
        updateWatchJob?.cancel()
        updateWatchJob = null
        dismissDing(force = true)
        DingSpeech.stop()
        CallRinger.stopAll()
        AccelVpn.stop()
        MessageForegroundService.stop(appContext)
        syncForeground = false
        session.clear()
        handledNotificationIds.clear()
        notificationBaselineReady = false
        notificationWatchJob?.cancel()
        notificationWatchJob = null
        syncServiceStarted = false
        DingSpeech.stop()
        boot = null
        accelAccount = null
        loggedIn = false
        routes.clear()
        tab = 0
        updateInfo = null
        updateFile = null
        updateDismissed = false
    }

    // ------------------------------ WebSocket ------------------------------

    fun connectSocket(force: Boolean = false) {
        if (session.token.isBlank()) return
        if (!force && (wsState == "online" || wsState == "connecting")) return
        disconnectSocket()
        socketRetry = 0
        openSocket()
    }

    private fun openSocket() {
        if (session.token.isBlank() || !hasNetwork()) {
            wsState = "offline"
            scheduleReconnect()
            return
        }
        val generation = ++connectGeneration
        wsState = "connecting"
        lastSocketMessageAt = System.currentTimeMillis()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (generation != connectGeneration) return
                socketRetry = 0
                lastSocketMessageAt = System.currentTimeMillis()
                wsState = "online"
                startHeartbeat(generation)
                scope.launch { pollNotifications(force = true) }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (generation != connectGeneration) return
                lastSocketMessageAt = System.currentTimeMillis()
                handleEvent(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (generation != connectGeneration) return
                wsState = "offline"
                heartbeatJob?.cancel()
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (generation != connectGeneration) return
                wsState = "offline"
                heartbeatJob?.cancel()
                scheduleReconnect()
            }
        }
        socket = api.openWebSocket(listener)
    }

    private fun scheduleReconnect() {
        if (session.token.isBlank()) return
        reconnectJob?.cancel()
        socketRetry = (socketRetry + 1).coerceAtMost(8)
        val base = minOf(30_000L, 800L * (1L shl (socketRetry - 1).coerceAtMost(5)))
        val jitter = (base * 0.25 * kotlin.random.Random.nextDouble()).toLong()
        reconnectJob = scope.launch {
            delay(base + jitter)
            if (session.token.isNotBlank() && wsState != "online" && wsState != "connecting") openSocket()
        }
    }

    private fun startHeartbeat(generation: Int) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (generation == connectGeneration && wsState == "online") {
                delay(25_000)
                if (generation != connectGeneration) break
                val now = System.currentTimeMillis()
                if (now - lastSocketMessageAt > 75_000) {
                    runCatching { socket?.cancel() }
                    wsState = "offline"
                    scheduleReconnect()
                    break
                }
                val sent = socket?.send("""{"type":"ping"}""") ?: false
                if (!sent) {
                    wsState = "offline"
                    scheduleReconnect()
                    break
                }
            }
        }
    }

    fun disconnectSocket() {
        connectGeneration++
        reconnectJob?.cancel()
        reconnectJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        socket?.close(1000, "bye")
        socket = null
        wsState = "offline"
        clearTyping()
    }

    fun sendWs(payload: JsonObject): Boolean = socket?.send(payload.toString()) ?: false

    private fun handleEvent(text: String) {
        val root = try {
            api.json.parseToJsonElement(text).jsonObject
        } catch (_: Exception) {
            return
        }
        val type = root["type"]?.jsonPrimitive?.content ?: return
        scope.launch {
            when (type) {
                "message:new" -> {
                    val message = runCatching {
                        api.json.decodeFromJsonElement(Message.serializer(), root["message"]!!)
                    }.getOrNull() ?: return@launch
                    val current = boot ?: return@launch
                    if (current.messages.any { it.id == message.id }) return@launch
                    val mine = message.senderId == current.me.id
                    val counts = current.unreadCounts.toMutableMap()
                    if (!mine) {
                        counts[message.conversationId] = (counts[message.conversationId] ?: 0) + 1
                    }
                    boot = current.copy(
                        messages = (current.messages + message).takeLast(6000),
                        unreadCounts = counts
                    )
                    messageFlow.emit(message)
                    if (!mine) {
                        clearTyping(message.conversationId)
                        val conv = current.conversations.firstOrNull { it.id == message.conversationId }
                        val muted = conv?.muted?.contains(current.me.id) == true
                        val visibleConversation = routes.lastOrNull()?.name == "chat" &&
                            routes.lastOrNull()?.arg == message.conversationId && foreground
                        if (!muted && !visibleConversation && notificationsAllowed("message")) {
                            NativeNotifications.show(
                                appContext,
                                channel = NativeNotifications.CHANNEL_MESSAGES,
                                id = message.id.hashCode(),
                                title = if (conv?.type == "direct") userById(message.senderId)?.name ?: "新消息"
                                    else conversationName(conv ?: Conversation(id = message.conversationId)),
                                body = previewText(message),
                                deepLink = "chat:${message.conversationId}",
                                conversationId = message.conversationId
                            )
                        }
                    }
                }
                "conversation:new" -> {
                    val conversation = runCatching {
                        api.json.decodeFromJsonElement(Conversation.serializer(), root["conversation"]!!)
                    }.getOrNull() ?: return@launch
                    val current = boot ?: return@launch
                    if (current.conversations.none { it.id == conversation.id }) {
                        boot = current.copy(conversations = listOf(conversation) + current.conversations)
                    }
                }
                "conversation:update" -> {
                    val conversation = runCatching {
                        api.json.decodeFromJsonElement(Conversation.serializer(), root["conversation"]!!)
                    }.getOrNull() ?: return@launch
                    val current = boot ?: return@launch
                    val exists = current.conversations.any { it.id == conversation.id }
                    boot = current.copy(
                        conversations = if (exists) {
                            current.conversations.map { if (it.id == conversation.id) conversation else it }
                        } else listOf(conversation) + current.conversations
                    )
                }
                "conversation:removed" -> {
                    val conversationId = root["conversationId"]?.jsonPrimitive?.content ?: return@launch
                    val current = boot ?: return@launch
                    boot = current.copy(
                        conversations = current.conversations.filter { it.id != conversationId },
                        messages = current.messages.filter { it.conversationId != conversationId },
                        unreadCounts = current.unreadCounts.filterKeys { it != conversationId }
                    )
                }
                "conversation:read" -> {
                    val convId = root["conversationId"]?.jsonPrimitive?.content ?: return@launch
                    val readerId = root["userId"]?.jsonPrimitive?.content
                    val readMessageIds = runCatching {
                        root["messageIds"]?.jsonArray
                            ?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }
                            ?.toSet()
                    }.getOrNull()
                    val current = boot ?: return@launch
                    val readMessages = if (readerId != null) {
                        current.messages.map { message ->
                            if (message.conversationId == convId && message.senderId == current.me.id &&
                                (readMessageIds == null || message.id in readMessageIds) &&
                                !message.readBy.contains(readerId)
                            ) {
                                val readers = message.readBy + readerId
                                val readCount = message.readCount + 1
                                message.copy(
                                    readBy = readers,
                                    readCount = readCount,
                                    isRead = message.recipientCount <= 0 || readCount >= message.recipientCount
                                )
                            } else message
                        }
                    } else current.messages
                    boot = current.copy(messages = readMessages)
                }
                "conversation:history-cleared" -> {
                    val convId = root["conversationId"]?.jsonPrimitive?.content ?: return@launch
                    if (root["userId"]?.jsonPrimitive?.content == boot?.me?.id) {
                        val current = boot
                        if (current != null) {
                            val counts = current.unreadCounts.toMutableMap().apply { this[convId] = 0 }
                            boot = current.copy(
                                messages = current.messages.filter { it.conversationId != convId },
                                unreadCounts = counts
                            )
                        }
                        historyClearFlow.emit(convId)
                        refresh(silent = true)
                    }
                }
                "meeting:chat" -> {
                    val chat = runCatching {
                        api.json.decodeFromJsonElement(MeetingChat.serializer(), root["message"]!!)
                    }.getOrNull() ?: return@launch
                    meetingChatFlow.emit(chat)
                }
                "typing" -> handleTypingEvent(root)
                "presence" -> handlePresenceEvent(root)
                "account:status" -> {
                    val status = root["status"]?.jsonPrimitive?.content ?: return@launch
                    val reason = root["freezeReason"]?.jsonPrimitive?.contentOrNull
                    val frozenAt = root["frozenAt"]?.jsonPrimitive?.contentOrNull
                    val frozenUntil = root["frozenUntil"]?.jsonPrimitive?.contentOrNull
                    val freezeDept = root["freezeDept"]?.jsonPrimitive?.contentOrNull
                    val current = boot ?: return@launch
                    val updatedMe = current.me.copy(
                        status = status,
                        freezeReason = reason,
                        frozenAt = frozenAt,
                        frozenUntil = frozenUntil,
                        freezeDept = freezeDept
                    )
                    boot = current.copy(
                        me = updatedMe,
                        users = current.users.map { if (it.id == updatedMe.id) updatedMe else it }
                    )
                    if (status == "frozen") toast("账号已被冻结", ToastKind.ERROR, 4000)
                }
                "pong" -> Unit
                "call:incoming" -> {
                    val callId = root["callId"]?.jsonPrimitive?.content ?: return@launch
                    val fromId = root["from"]?.jsonPrimitive?.content ?: return@launch
                    val fromName = root["fromName"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: "同事"
                    val mode = root["mode"]?.jsonPrimitive?.content ?: "audio"
                    if (incomingCall != null || routes.lastOrNull()?.name == "call") {
                        sendWs(buildJsonObject {
                            put("type", "call:busy")
                            put("to", fromId)
                            put("callId", callId)
                        })
                        return@launch
                    }
                    incomingCall = IncomingCall(callId, fromId, fromName, mode)
                    NativeNotifications.show(
                        appContext,
                        NativeNotifications.CHANNEL_CALLS,
                        incomingCallNotifyId,
                        if (mode == "video") "$fromName 视频来电" else "$fromName 语音来电",
                        "点击打开接听或拒绝",
                        "incomingcall"
                    )
                    CallRinger.startIncoming(appContext, 45_000L) {
                        if (incomingCall?.callId == callId) {
                            incomingCall = null
                            NativeNotifications.cancel(appContext, incomingCallNotifyId)
                            NativeNotifications.show(
                                appContext,
                                NativeNotifications.CHANNEL_CALLS,
                                incomingCallNotifyId,
                                "未接来电",
                                "$fromName 的${if (mode == "video") "视频" else "语音"}通话未接听",
                                "notifications"
                            )
                            sendWs(buildJsonObject {
                                put("type", "call:end")
                                put("to", fromId)
                                put("callId", callId)
                            })
                        }
                    }
                }
                "call:accepted" -> CallRinger.stopRingback()
                "call:rejected" -> {
                    CallRinger.stopRingback()
                    val callId = root["callId"]?.jsonPrimitive?.content
                    val pending = incomingCall
                    if (callId != null && pending?.callId == callId) {
                        dismissIncomingCall("对方已取消通话")
                    } else {
                        toast("对方拒绝了通话")
                    }
                }
                "call:busy" -> {
                    CallRinger.stopRingback()
                    toast("对方正在通话中")
                }
                "call:unavailable" -> {
                    CallRinger.stopRingback()
                    toast("对方当前不在线", ToastKind.ERROR)
                }
                "call:ended" -> {
                    CallRinger.stopRingback()
                    val callId = root["callId"]?.jsonPrimitive?.content
                    val pending = incomingCall
                    if (callId != null && pending?.callId == callId) {
                        dismissIncomingCall("对方已取消通话")
                    } else if (routes.lastOrNull()?.name != "call") {
                        toast("通话已结束")
                    }
                }
                "rtc:peer-joined" -> com.wepo.oa.data.CallRinger.stopRingback()
                "friend:update" -> {
                    scope.launch { refreshFriends() }
                    if (type == "friend:update") tick.value = tick.value + 1
                }
                "notification:new" -> {
                    val notification = runCatching {
                        api.json.decodeFromJsonElement(Notification.serializer(), root["notification"]!!)
                    }.getOrNull()
                    if (notification != null) {
                        val current = boot
                        if (current != null && current.notifications.none { it.id == notification.id }) {
                            boot = current.copy(notifications = listOf(notification) + current.notifications)
                        }
                        val firstDelivery = markNotificationHandled(notification.id)
                        if (notification.type == "ding") rememberSpokenDing(notification.id)
                        val channel = when (notification.type) {
                            "friend" -> NativeNotifications.CHANNEL_FRIENDS
                            "meeting", "call" -> NativeNotifications.CHANNEL_CALLS
                            "approval", "document" -> NativeNotifications.CHANNEL_APPROVALS
                            "ding" -> NativeNotifications.CHANNEL_DING
                            else -> NativeNotifications.CHANNEL_ANNOUNCEMENTS
                        }
                        val preferenceType = when (notification.type) {
                            "friend", "meeting", "call" -> notification.type
                            "approval", "document" -> "approval"
                            else -> "announcement"
                        }
                        val allowed = when (preferenceType) {
                            "friend", "meeting", "call", "ding" -> true
                            else -> notificationsAllowed(preferenceType)
                        }
                        val notifyId = notification.id.hashCode()
                        val meetingId = NotificationTargets.cleanId(
                            Regex("""/meetings/([^/?#]+)""")
                                .find(notification.link)?.groupValues?.getOrNull(1)
                        )
                        val friendRequestId = NotificationTargets.cleanId(
                            Regex("""[?&]request=([^&]+)""")
                                .find(notification.link)?.groupValues?.getOrNull(1)
                        )
                        val linkedConversationId = NotificationTargets.parse(notification.link).conversationId
                        val deepLink = when (notification.type) {
                            "friend" -> if (friendRequestId != null) "friend-request:$friendRequestId" else "friends"
                            "call" -> if (meetingId != null) "rtc:$meetingId" else "notifications:${notification.id}"
                            "meeting" -> if (meetingId != null) "meeting:$meetingId" else "notifications:${notification.id}"
                            "approval" -> "approvals"
                            "document" -> "documents"
                            "announcement" -> "announcements"
                            "ding" -> when {
                                notification.link.startsWith("/announcements/") -> "announcements"
                                linkedConversationId != null -> "chat:$linkedConversationId"
                                else -> "notifications:${notification.id}"
                            }
                            else -> when {
                                notification.link.startsWith("/hr") -> "hr"
                                notification.link.startsWith("/approvals") -> "approvals"
                                notification.link.startsWith("/documents") -> "documents"
                                notification.link.startsWith("/announcements") -> "announcements"
                                else -> "notifications:${notification.id}"
                            }
                        }
                        if (firstDelivery && allowed && (foreground.not() || routes.lastOrNull()?.name != "notifications")) {
                            NativeNotifications.show(
                                appContext, channel, notifyId,
                                notification.title, notification.body,
                                deepLink,
                                notificationId = notification.id,
                                conversationId = linkedConversationId
                            )
                        }
                        if (allowed && notification.type in setOf("call", "meeting")) {
                            val inCallScreen = routes.lastOrNull()?.name == "rtc"
                            if (!inCallScreen) {
                                val missed = if (notification.type == "call") {
                                    {
                                        NativeNotifications.show(
                                            appContext,
                                            NativeNotifications.CHANNEL_CALLS,
                                            notifyId,
                                            "未接来电",
                                            notification.title.ifBlank { "未接来电" },
                                            deepLink,
                                            notificationId = notification.id,
                                            conversationId = linkedConversationId
                                        )
                                    }
                                } else null
                                CallRinger.startIncoming(appContext, 60_000L, missed)
                            }
                        }
                        if (notification.type == "ding" && firstDelivery) {
                            handleDingNotification(notification)
                        }
                    }
                }
                else -> {
                    tick.value = tick.value + 1
                    scheduleRefresh()
                }
            }
        }
    }

    private var refreshJob: Job? = null

    private fun scheduleRefresh() {
        // 不再 cancel 正在执行的 bootstrap：presence/typing 等连续事件不能让同步永远重来。
        if (refreshJob?.isActive == true) return
        refreshJob = scope.launch {
            delay(600)
            refresh()
        }
    }

    // ------------------------------ 消息操作 ------------------------------

    suspend fun sendText(
        conversationId: String,
        text: String,
        replyTo: String? = null,
        mentions: List<String> = emptyList()
    ): Result<Message> =
        sendMessage(conversationId, "text", text, buildJsonObject { }, replyTo, mentions)

    suspend fun sendMessage(
        conversationId: String,
        type: String,
        content: String,
        meta: JsonObject,
        replyTo: String? = null,
        mentions: List<String> = emptyList()
    ): Result<Message> {
        return try {
            var outgoing = content
            var encrypted = false
            var iv: String? = null
            var e2eType: String? = null
            if (type == "text" && e2eEnabled) {
                val payload = encryptText(conversationId, content)
                if (payload != null) {
                    outgoing = payload.first
                    iv = payload.second
                    e2eType = payload.third
                    encrypted = true
                }
            }
            val response = api.sendMessage(
                conversationId, type, outgoing, meta, replyTo,
                mentions = mentions, encrypted = encrypted, iv = iv, e2e = e2eType
            )
            if (encrypted) decryptedMessages[response.message.id] = content
            val current = boot
            if (current != null && current.messages.none { it.id == response.message.id }) {
                boot = current.copy(messages = (current.messages + response.message).takeLast(6000))
                messageFlow.tryEmit(response.message)
            }
            Result.success(response.message)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun encryptText(conversationId: String, text: String): Triple<String, String, String>? {
        val data = boot ?: return null
        val meId = data.me.id
        val conv = data.conversations.firstOrNull { it.id == conversationId } ?: return null
        if (conv.type == "direct") {
            val peerId = conv.memberIds.firstOrNull { it != meId } ?: return null
            val peerKey = data.publicKeys[peerId] ?: return null
            val encrypted = E2ECrypto.encryptDirect(appContext, meId, conv.id, peerKey, text) ?: return null
            return Triple(encrypted.content, encrypted.iv, "direct")
        }
        if (conv.type == "group" && conv.allHands != true && conv.departmentId == null) {
            var e2e = conv.e2e
            if (e2e == null) {
                val created = E2ECrypto.createGroupKey(appContext, meId, conv.id, data.publicKeys, conv.memberIds)
                    ?: return null
                val response = api.createConversationE2E(conv.id, meId, created.second)
                val stored = response["e2e"] as? JsonObject ?: return null
                e2e = stored
                val current = boot
                if (current != null) {
                    boot = current.copy(
                        conversations = current.conversations.map {
                            if (it.id == conv.id) it.copy(e2e = stored) else it
                        }
                    )
                }
            }
            val creatorId = (e2e as? JsonObject)?.get("createdBy")?.jsonPrimitive?.content
            val creatorKey = creatorId?.let { data.publicKeys[it] } ?: data.publicKeys[meId]
            val encrypted = E2ECrypto.encryptGroup(appContext, meId, conv.id, e2e, creatorKey, text) ?: return null
            return Triple(encrypted.content, encrypted.iv, "group")
        }
        return null
    }

    suspend fun markRead(conversationId: String, embedded: Boolean = false) {
        val conversationVisible = if (embedded) {
            routes.isEmpty()
        } else {
            routes.lastOrNull()?.name == "chat" && routes.lastOrNull()?.arg == conversationId
        }
        if (!foreground || !conversationVisible) return
        applyNotificationRead(conversationId = conversationId)
        try {
            api.readConversation(conversationId)
        } catch (_: Exception) {
        }
    }

    /** 系统通知“标记已读”后的即时状态同步；随后仍会 bootstrap 与服务端对账。 */
    fun applyNotificationRead(
        notificationId: String? = null,
        conversationId: String? = null
    ) {
        val current = boot ?: return
        val meId = current.me.id
        val counts = if (conversationId != null) {
            current.unreadCounts.toMutableMap().apply { this[conversationId] = 0 }
        } else current.unreadCounts
        val notifications = if (notificationId != null) {
            current.notifications.map { item ->
                if (item.id == notificationId) item.copy(read = true) else item
            }
        } else current.notifications
        val messages = if (conversationId != null) {
            current.messages.map { message ->
                if (message.conversationId == conversationId && !message.readBy.contains(meId)) {
                    message.copy(readBy = message.readBy + meId)
                } else message
            }
        } else current.messages
        boot = current.copy(
            unreadCounts = counts,
            notifications = notifications,
            messages = messages
        )
    }

    // ------------------------------ 更新 ------------------------------

    suspend fun checkUpdate() {
        try {
            val info = api.version()
            if (info.versionCode > BuildConfig.VERSION_CODE) {
                updateInfo = info
                updateDismissed = false
            }
        } catch (_: Exception) {
        }
    }

    fun startUpdateDownload() {
        val info = updateInfo ?: return
        if (updateDownloading) return
        updateDownloading = true
        updateProgress = 0f
        updateDownloaded = 0L
        updateTotal = info.size
        updateSpeed = 0L
        updateVerifying = false
        updateError = null
        scope.launch(Dispatchers.IO) {
            val dir = File(appContext.getExternalFilesDir(null), "Download")
            dir.mkdirs()
            val finalFile = File(dir, "wepo-update-${info.versionName}.apk")
            val partFile = File(dir, "${finalFile.name}.part")
            try {
                // 已校验的同版本包直接复用，避免重复消耗流量。
                if (finalFile.exists() && info.sha256.matches(Regex("^[a-fA-F0-9]{64}$")) &&
                    sha256(finalFile).equals(info.sha256, ignoreCase = true)
                ) {
                    updateFile = finalFile
                    updateDownloaded = finalFile.length()
                    updateProgress = 1f
                    withContext(Dispatchers.Main.immediate) { onApkReady?.invoke(finalFile) }
                    return@launch
                }
                finalFile.delete()
                val mirrors = updateMirrorUrls(info)
                var attempt = 0
                while (attempt < 6) {
                    attempt += 1
                    val mirror = mirrors[(attempt - 1) % mirrors.size]
                    try {
                        updateError = null
                        downloadUpdatePart(info, partFile, mirror)
                        break
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        if (attempt >= 6) throw e
                        val host = runCatching { java.net.URI(mirror).host }.getOrNull() ?: "下载线路"
                        updateError = "$host 连接缓慢或中断，正在保留进度切换线路（第 $attempt/5 次重试）"
                        delay((1200L * attempt).coerceAtMost(4000L))
                    }
                }
                updateVerifying = true
                val actualSize = partFile.length()
                if (info.size > 0 && actualSize != info.size) {
                    throw Exception("安装包尚未完整下载：$actualSize/${info.size}，请继续下载")
                }
                if (!info.sha256.matches(Regex("^[a-fA-F0-9]{64}$"))) {
                    partFile.delete()
                    throw Exception("更新信息缺少有效的 SHA-256，已停止安装")
                }
                val digest = sha256(partFile)
                if (!digest.equals(info.sha256, ignoreCase = true)) {
                    partFile.delete()
                    throw Exception("安装包 SHA-256 校验失败，已清除损坏分片，请重新下载")
                }
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                updateFile = finalFile
                updateProgress = 1f
                updateDownloaded = finalFile.length()
                updateVerifying = false
                withContext(Dispatchers.Main.immediate) { onApkReady?.invoke(finalFile) }
            } catch (e: Exception) {
                updateError = sanitizeError(e.message)
                updateVerifying = false
                error(updateError)
            } finally {
                updateDownloading = false
                updateVerifying = false
            }
        }
    }

    /** 由 MainActivity 注入；APK 校验完成后自动调起系统安装器。 */
    var onApkReady: ((File) -> Unit)? = null

    private fun updateMirrorUrls(info: VersionInfo): List<String> {
        val primary = api.url(info.apkUrl).ifBlank { "${session.server}/downloads/wepo-android.apk" }
        val mirrors = mutableListOf(primary)
        val oaDirect = "${session.server}/downloads/wepo-android-${info.versionName}.apk"
        // OA 的固定 /wepo-android.apk 会跳转 GA；版本化路径由 OA 直接发送，才是独立备用线路。
        if (primary.contains("ga.wepo2021.org")) {
            mirrors += oaDirect
        } else {
            mirrors += "https://ga.wepo2021.org/downloads/wepo-android.apk"
            if (primary == "${session.server}/downloads/wepo-android.apk") mirrors += oaDirect
        }
        return mirrors.distinct()
    }

    private suspend fun downloadUpdatePart(info: VersionInfo, partFile: File, url: String) {
        var start = partFile.length().coerceAtLeast(0L)
        if (info.size > 0 && start > info.size) {
            partFile.delete()
            start = 0L
        }
        if (info.size > 0 && start == info.size) return
        val builder = okhttp3.Request.Builder().url(url)
        if (start > 0) builder.header("Range", "bytes=$start-")
        // 单独为 APK 下载设置停滞超时：不能复用普通 API 的 180 秒读超时让用户干等。
        val downloadClient = api.client.newBuilder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(10, java.util.concurrent.TimeUnit.MINUTES)
            .build()
        downloadClient.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) throw Exception("下载失败 (${response.code})")
            val body = response.body ?: throw Exception("下载内容为空")
            val append = start > 0 && response.code == 206
            if (start > 0 && !append) {
                // 服务器忽略 Range：只能从完整响应重写，不能把 200 内容追加到旧分片。
                start = 0L
            }
            val total = info.size.takeIf { it > 0 }
                ?: (body.contentLength().takeIf { it > 0 }?.let { it + start } ?: 0L)
            updateTotal = total
            body.byteStream().use { input ->
                java.io.RandomAccessFile(partFile, if (append) "rw" else "rw").use { output ->
                    if (append) output.seek(start) else output.setLength(0)
                    var written = start
                    var lastUi = 0L
                    var lastBytes = written
                    var lastTime = System.currentTimeMillis()
                    val startedAt = lastTime
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        written += read
                        val now = System.currentTimeMillis()
                        // 45 秒仍不足 512KB（约 96Kbps）时换线；完全无数据由 30 秒 readTimeout 兜底。
                        if (now - startedAt > 45_000 && written - start < 512 * 1024) {
                            throw java.io.IOException("下载线路持续缓慢，切换备用线路")
                        }
                        if (now - lastUi > 250) {
                            updateDownloaded = written
                            if (total > 0) updateProgress = (written.toFloat() / total).coerceIn(0f, 1f)
                            val elapsed = (now - lastTime).coerceAtLeast(1)
                            updateSpeed = (written - lastBytes) * 1000 / elapsed
                            lastBytes = written
                            lastTime = now
                            lastUi = now
                        }
                    }
                    output.fd.sync()
                    updateDownloaded = written
                    if (total > 0 && written < total) throw Exception("下载中断，保留已下载内容")
                }
            }
        }
    }

    fun resetUpdateDownload() {
        updateFile = null
        updateProgress = 0f
        updateError = null
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

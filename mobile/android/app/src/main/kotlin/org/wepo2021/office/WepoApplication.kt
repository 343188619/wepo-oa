package org.wepo2021.office

import android.app.Application
import android.os.PowerManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.wepo2021.office.core.AppContainer
import org.wepo2021.office.core.repo.AppEvent
import org.wepo2021.office.core.repo.AuthState
import org.wepo2021.office.core.repo.ConnectionState
import org.wepo2021.office.designsystem.material.WeImageLoader
import org.wepo2021.office.notify.WepoHeadsUp
import org.wepo2021.office.notify.WepoMessageAlert
import org.wepo2021.office.notify.WepoNotifications
import org.wepo2021.office.service.WepoKeepAliveService
import org.wepo2021.office.work.KeepAliveWork

class WepoApplication : Application() {

    lateinit var container: AppContainer
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var foreground = false

    @Volatile
    private var lastKeepAliveRefreshAt = 0L

    /** 后台保活为强制要求，始终开启。 */
    val keepAliveEnabled: Boolean = true

    override fun onCreate() {
        super.onCreate()
        installCrashLogger()
        com.follow.clash.common.GlobalState.init(this)
        container = AppContainer(this)
        // 媒体请求用 ?token= 形式，Token 只从会话存储读取，不落盘到别处
        WeImageLoader.tokenProvider = { container.session.token.value }
        WeImageLoader.baseUrlProvider = { container.http.oaBaseUrl }
        // 头像、封面、聊天图片与热更新素材持久化缓存到应用私有目录，内容未变化时不重复下载
        WeImageLoader.init(this)
        // DING 语音播报（服务端 TTS + 闹钟音量拉满）使用当前会话 Token 与 OA 根地址
        org.wepo2021.office.core.notify.DingAlertPlayer.tokenProvider = { container.session.token.value }
        org.wepo2021.office.core.notify.DingAlertPlayer.baseUrlProvider = { container.http.oaBaseUrl }

        WepoNotifications.ensureChannels(this)
        trackForeground()
        observeSettings()
        observeAuth()
        observeEvents()
        observeWidgets()
        KeepAliveWork.schedule(this)
    }

    /** 工作区数据/连接状态变化时刷新桌面智能卡片（节流合并，避免频繁重绘）。 */
    private fun observeWidgets() {
        scope.launch {
            container.workspace.bootstrap.collect {
                org.wepo2021.office.accelwidget.WepoCardWidgets.requestUpdate(this@WepoApplication)
            }
        }
        scope.launch {
            container.workspace.connection.collect {
                org.wepo2021.office.accelwidget.WepoCardWidgets.requestUpdate(this@WepoApplication)
            }
        }
    }

    /** 系统内存紧张时主动释放图片内存缓存，降低全量消息/大量图片场景的 OOM 与渲染异常风险。 */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
            runCatching { WeImageLoader.trimMemory() }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching { WeImageLoader.trimMemory() }
    }

    /** 记录未捕获异常到应用私有目录，便于排查偶发崩溃/绿屏类问题（不吞异常，仍交给系统处理）。 */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val dir = java.io.File(filesDir, "crash").apply { mkdirs() }
                val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrDefault("?")
                val text = buildString {
                    appendLine("time=${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())}")
                    appendLine("version=$version")
                    appendLine("device=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} android=${android.os.Build.VERSION.RELEASE}")
                    appendLine("thread=${thread.name}")
                    appendLine(android.util.Log.getStackTraceString(throwable))
                }
                java.io.File(dir, "last-crash.txt").writeText(text)
                java.io.File(dir, "crash-history.log").appendText(text + "\n---\n")
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun trackForeground() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                foreground = true
                onAppForeground()
            }

            override fun onStop(owner: LifecycleOwner) {
                foreground = false
            }
        })
    }

    /** App 每次回到前台：确保保活服务在运行并立即探测一次实时连接。 */
    fun onAppForeground() {
        // 回到自身应用时立即移除系统悬浮横幅，避免出现「悬浮窗盖在自己的应用上」的厂商提示
        runCatching { WepoHeadsUp.dismissNow() }
        val token = container.session.token.value
        if (token.isNullOrBlank() || !keepAliveEnabled) return
        runCatching { WepoKeepAliveService.start(this) }
        runCatching { org.wepo2021.office.service.KeepAliveJobService.schedule(this) }
        runCatching { org.wepo2021.office.service.KeepAliveAlarm.schedule(this) }
        runCatching {
            container.workspace.start(token)
            container.realtime.poke()
        }
    }

    /**
     * 保活定时心跳：由 AlarmManager 守护广播（每分钟）与 WorkManager 补偿任务调用。
     * 重新拉起前台服务、探测 WS 重连，离线时补拉一次工作区数据，并预约下一次守护。
     */
    fun onKeepAliveTick() {
        val token = container.session.token.value
        if (token.isNullOrBlank() || !keepAliveEnabled) return
        val lock = runCatching {
            getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "wepo:keepalive-tick")
                ?.apply { acquire(20_000L) }
        }.getOrNull()
        try {
            runCatching { WepoKeepAliveService.start(this) }
            KeepAliveWork.schedule(this)
            // 注意：这里绝不重新 schedule KeepAliveJobService——本方法本身就会由 JobService 回调触发，
            // 再次 schedule 会覆盖当前正在运行的周期任务，导致系统反复解绑重绑、应用被标记 buggy 并拖慢整机调度。
            runCatching {
                container.workspace.start(token)
                container.realtime.poke()
            }
            // 离线兜底刷新限频（至少间隔 3 分钟）：整份 bootstrap 体积大，每分钟拉一次会把移动网络打满
            val nowMs = System.currentTimeMillis()
            if (container.workspace.connection.value == ConnectionState.Offline &&
                nowMs - lastKeepAliveRefreshAt > 180_000L
            ) {
                lastKeepAliveRefreshAt = nowMs
                runCatching { kotlinx.coroutines.runBlocking { container.workspace.refresh() } }
            }
            org.wepo2021.office.service.KeepAliveAlarm.schedule(this)
        } finally {
            runCatching { lock?.release() }
        }
    }

    private fun observeSettings() {
        scope.launch {
            container.settings.settings.collect { settings ->
                container.workspace.e2eEnabled = settings.e2eEnabled
                // 后台保活为强制要求：始终拉起前台服务、定时守护与补偿任务
                if (container.session.token.value != null) {
                    WepoKeepAliveService.start(this@WepoApplication)
                    KeepAliveWork.schedule(this@WepoApplication)
                    org.wepo2021.office.service.KeepAliveJobService.schedule(this@WepoApplication)
                }
            }
        }
    }

    private fun observeAuth() {
        scope.launch {
            container.auth.state.collect { state ->
                when (state) {
                    is AuthState.SignedIn -> {
                        WepoKeepAliveService.start(this@WepoApplication)
                        KeepAliveWork.schedule(this@WepoApplication)
                        org.wepo2021.office.service.KeepAliveJobService.schedule(this@WepoApplication)
                    }
                    is AuthState.Initializing -> {
                        if (container.session.token.value != null) {
                            WepoKeepAliveService.start(this@WepoApplication)
                        }
                    }
                    is AuthState.SignedOut -> {
                        WepoKeepAliveService.stop(this@WepoApplication)
                        KeepAliveWork.cancel(this@WepoApplication)
                        org.wepo2021.office.service.KeepAliveJobService.cancel(this@WepoApplication)
                        container.e2e.onSignOut()
                        WepoHeadsUp.dismiss()
                        WepoNotifications.cancelMessages(this@WepoApplication)
                    }
                    is AuthState.Frozen -> Unit
                }
            }
        }
    }

    private fun observeEvents() {
        scope.launch {
            container.workspace.appEvents.collect { event ->
                when (event) {
                    is AppEvent.MessageArrived -> {
                        val conversation = event.conversation
                        val mentionMe = event.mentionMe
                        // 被 @（含 @所有人）时即使会话免打扰也放行提醒
                        if (conversation?.muted == true && !mentionMe) return@collect
                        val message = event.message
                        val convName = conversation?.name ?: message.senderName
                        val preview = message.safePreview
                        val title = if (mentionMe) "有人@你 · $convName" else convName
                        val link = if (message.id.isBlank()) {
                            "/chat/${message.conversationId}"
                        } else {
                            "/chat/${message.conversationId}?m=${message.id}"
                        }
                        if (foreground) {
                            // 应用在前台：顶部横幅由 Shell 展示；正在查看该会话时不打扰，其余情况补齐提示音与振动
                            val viewing = container.workspace.openConversationId == message.conversationId
                            if (!viewing) runCatching { WepoMessageAlert.message(this@WepoApplication) }
                            return@collect
                        }
                        WepoNotifications.message(
                            context = this@WepoApplication,
                            conversationId = message.conversationId,
                            conversationName = convName,
                            body = preview,
                            unread = conversation?.unread ?: 1,
                            messageId = message.id,
                            mention = mentionMe,
                        )
                        // 应用外悬浮横幅（需要悬浮窗权限；未授权时由系统高优先级通知横幅兜底）
                        WepoHeadsUp.showMessage(this@WepoApplication, title, preview, link)
                    }
                    is AppEvent.Ding -> {
                        // 强提醒：先把闹钟音量调到最大并用服务端 TTS 朗读（后台靠通知/全屏 DingActivity 展示）
                        // 播报内容：维科生态协会 + 部门 + 姓名 + 发来了一条Ding消息，请及时打开内部加密办公系统查看（循环两遍）
                        org.wepo2021.office.core.notify.DingAlertPlayer.start(
                            this@WepoApplication,
                            org.wepo2021.office.core.notify.DingAlertPlayer.announcementText(
                                senderName = event.senderName,
                                deptName = event.deptName,
                                senderTitle = event.senderTitle,
                            ),
                        )
                        if (foreground) runCatching { WepoMessageAlert.ding(this@WepoApplication) }
                        WepoNotifications.ding(
                            context = this@WepoApplication,
                            title = event.title,
                            body = event.body,
                            conversationId = event.conversationId,
                            senderName = event.senderName,
                            deptName = event.deptName,
                            senderTitle = event.senderTitle,
                        )
                        // 后台收到 DING：弹出居中大尺寸悬浮卡片（与酒红鎏金紧急卡片风格一致）；
                        // 锁屏/悬浮窗不可用时由高优先级通知 + 全屏 Intent（DingActivity）兜底
                        if (!foreground) {
                            WepoHeadsUp.showDingLarge(
                                context = this@WepoApplication,
                                title = event.title,
                                body = event.body,
                                senderName = event.senderName,
                                deptName = event.deptName,
                                senderTitle = event.senderTitle,
                                link = event.conversationId?.let { "/chat/$it" },
                            )
                        }
                    }
                    is AppEvent.Notice -> {
                        if (foreground) {
                            // 应用在前台：顶部横幅由 Shell 展示，同时补齐提示音与振动
                            runCatching { WepoMessageAlert.notice(this@WepoApplication) }
                            return@collect
                        }
                        WepoNotifications.notice(
                            context = this@WepoApplication,
                            id = event.id,
                            title = event.title,
                            body = event.body,
                            link = event.link,
                        )
                        WepoHeadsUp.showNotice(this@WepoApplication, event.title, event.body, event.link)
                    }
                    is AppEvent.IncomingCall -> {
                        // 前台由应用内全屏来电界面承接（自带循环铃声与振动）；后台用高优先级来电渠道 + 全屏提醒
                        if (foreground) return@collect
                        WepoNotifications.call(
                            context = this@WepoApplication,
                            callId = event.callId,
                            fromName = event.fromName,
                            mode = event.mode,
                        )
                        WepoHeadsUp.showCallLarge(
                            this@WepoApplication,
                            callId = event.callId,
                            fromId = event.fromId,
                            fromName = event.fromName,
                            mode = event.mode,
                        )
                    }
                    // 通话信令由前台通话页/来电界面在 Shell 内处理，后台无需额外通知
                    is AppEvent.CallSignal -> Unit
                }
            }
        }
    }
}

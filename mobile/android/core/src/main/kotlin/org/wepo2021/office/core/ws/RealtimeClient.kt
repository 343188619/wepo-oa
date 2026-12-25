package org.wepo2021.office.core.ws

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.wepo2021.office.core.net.WeJson
import org.wepo2021.office.core.net.str
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * 实时通道：wss://oa.wepo2021.org/ws?token=…
 * JSON 心跳 ping/pong；断线指数退避重连（1s→30s 封顶，带抖动）；重连成功后由上层补拉 bootstrap。
 */
class RealtimeClient(private val oaBaseUrl: String) {

    sealed interface Event {
        data class Connected(val resumed: Boolean) : Event
        data object Disconnected : Event
        data class Incoming(val type: String, val payload: JsonObject) : Event
    }

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 128)
    val events: SharedFlow<Event> = _events

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        // 弱网/大文件上传时上行拥塞，过于激进的心跳会误判离线：放宽到 45 秒，并由应用层心跳兜底。
        .pingInterval(45, TimeUnit.SECONDS)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private var socket: WebSocket? = null
    private var heartbeat: Job? = null
    private var token: String? = null
    private var attempt = 0
    private var manualClose = false

    @Volatile
    private var connectionGeneration = 0

    @Volatile
    private var connected = false

    /** 最近一次收到服务端任意帧（含 pong）的时间：用于识别「假在线」的半开连接并主动重连。 */
    @Volatile
    private var lastInboundAt = 0L

    /** 当前握手开始时间（纳秒），用于避免前台/网络回调频繁打断正在建立的连接。 */
    private var connectStartedAtNanos = 0L

    /** 上一次真正发起连接的时间（纳秒）：限制最小重连间隔，防止网络抖动时形成重连风暴。 */
    private var lastAttemptAtNanos = 0L

    /** 只允许存在一个待执行的重连任务，避免退避任务叠加后同时发起多条连接。 */
    private var reconnectJob: Job? = null

    /** 连接看门狗：握手长时间没有结果（弱网/被中间设备吞包）时兜底重建，避免一直卡在「连接中」。 */
    private var watchdog: Job? = null

    fun start(token: String) {
        if (this.token == token && (socket != null || connected)) return
        if (this.token != token) {
            // 账号切换：先彻底丢弃旧连接，避免旧 socket 继续占用 presence
            reconnectJob?.cancel()
            reconnectJob = null
            heartbeat?.cancel()
            connected = false
            socket?.cancel()
            socket = null
            attempt = 0
        }
        this.token = token
        manualClose = false
        connect()
        startWatchdog()
    }

    fun stop() {
        manualClose = true
        connectionGeneration += 1
        reconnectJob?.cancel()
        reconnectJob = null
        heartbeat?.cancel()
        socket?.close(1000, "bye")
        socket = null
        connected = false
    }

    /** 向服务端发送一条 JSON 信令（如来电拒接 call:reject）。未连接时返回 false。 */
    fun send(payload: JsonObject): Boolean {
        if (!connected) return false
        val ws = socket ?: return false
        val ok = runCatching { ws.send(payload.toString()) }.getOrDefault(false)
        if (!ok) {
            // 发送失败通常意味着连接已半开或底层已断开：立即触发重建，避免信令一直卡住
            forceReconnect(ws, "send_failed")
            return false
        }
        return true
    }

    /** 主动丢弃异常连接并尽快重建（用于心跳/发送失败、看门狗判定僵死等场景）。 */
    private fun forceReconnect(ws: WebSocket?, reason: String) {
        if (manualClose) return
        if (ws != null) {
            // 递增代际后旧 socket 的 onFailure/onClosed 会被忽略，避免一次断线被重复计为多次失败
            connectionGeneration += 1
            runCatching { ws.cancel() }
        }
        if (ws == null || socket === ws) {
            socket = null
            connected = false
            heartbeat?.cancel()
            heartbeat = null
            _events.tryEmit(Event.Disconnected)
            scheduleReconnect(immediate = true)
        }
    }

    /**
     * 立即尝试重连（网络恢复、前台服务补偿、系统唤醒时调用）。
     * 已连接则什么都不做；不做退避，避免「明明有网却等 30 秒」。
     */
    fun poke() {
        if (manualClose || connected) return
        val now = System.nanoTime()
        val current = socket
        if (current != null) {
            // 握手/刚建连阶段不要立刻 cancel：前台恢复、网络回调、保活心跳可能在 1~2 秒内连续调用 poke，
            // 反复掐断正在建立的 WebSocket 会让服务端反复判定上线/离线。
            val elapsedMs = (now - connectStartedAtNanos) / 1_000_000L
            if (elapsedMs in 0..10_000L) return
            current.cancel()
            socket = null
        }
        // 最小重连间隔：Wi-Fi/蜂窝切换时系统会连续回调，这里把重连收敛到最多每 2 秒一次
        if ((now - lastAttemptAtNanos) / 1_000_000L < 2_000L) return
        reconnectJob?.cancel()
        reconnectJob = null
        heartbeat?.cancel()
        attempt = 0
        connect()
    }

    private fun connect() {
        // 已有健康连接或正在握手时绝不重建：否则退避/网络回调会把刚连上的 socket 关掉，形成抖动
        if (manualClose || connected || socket != null) return
        val token = token ?: return
        val wsBase = oaBaseUrl.trimEnd('/')
            .replace("https://", "wss://")
            .replace("http://", "ws://")
        val request = Request.Builder().url("$wsBase/ws?token=$token").build()
        connectStartedAtNanos = System.nanoTime()
        lastAttemptAtNanos = connectStartedAtNanos
        reconnectJob?.cancel()
        reconnectJob = null
        val generation = ++connectionGeneration
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (generation != connectionGeneration) {
                    webSocket.close(1000, "stale")
                    return
                }
                val resumed = attempt > 0
                attempt = 0
                connected = true
                lastInboundAt = System.currentTimeMillis()
                reconnectJob?.cancel()
                reconnectJob = null
                this@RealtimeClient.socket = webSocket
                _events.tryEmit(Event.Connected(resumed))
                startHeartbeat(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (generation != connectionGeneration) return
                lastInboundAt = System.currentTimeMillis()
                val obj = runCatching { WeJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return
                val type = obj.str("type", "event") ?: return
                if (type == "pong") return
                _events.tryEmit(Event.Incoming(type, obj))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (generation != connectionGeneration) return
                connected = false
                heartbeat?.cancel()
                heartbeat = null
                if (socket === webSocket) socket = null
                _events.tryEmit(Event.Disconnected)
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (generation != connectionGeneration) return
                connected = false
                heartbeat?.cancel()
                heartbeat = null
                if (socket === webSocket) socket = null
                if (!manualClose) {
                    _events.tryEmit(Event.Disconnected)
                    scheduleReconnect()
                }
            }
        })
    }

    private fun startHeartbeat(webSocket: WebSocket) {
        heartbeat?.cancel()
        heartbeat = scope.launch {
            while (connected && socket === webSocket) {
                delay(25_000)
                if (!connected || socket !== webSocket) break
                // 150 秒内没有收到任何服务端帧（含 pong）才判定僵死：避免上传大文件时短暂拥塞误触发重连
                val silentMs = System.currentTimeMillis() - lastInboundAt
                if (lastInboundAt > 0L && silentMs > 150_000L) {
                    forceReconnect(webSocket, "heartbeat_timeout")
                    break
                }
                val ping = buildJsonObject { put("type", "ping"); put("at", System.currentTimeMillis()) }
                val ok = runCatching { webSocket.send(ping.toString()) }.getOrDefault(false)
                if (!ok) {
                    forceReconnect(webSocket, "ping_failed")
                    break
                }
            }
        }
    }

    private fun startWatchdog() {
        if (watchdog?.isActive == true) return
        watchdog = scope.launch {
            while (!manualClose) {
                delay(15_000)
                if (manualClose) break
                if (!connected) {
                    val current = socket ?: continue
                    // 握手超过 45 秒仍没有任何结果：判定为僵死连接，直接丢弃重建
                    val elapsedMs = (System.nanoTime() - connectStartedAtNanos) / 1_000_000L
                    if (elapsedMs > 45_000L) {
                        current.cancel()
                        if (socket === current) socket = null
                        attempt = 0
                        connect()
                    }
                } else if (lastInboundAt > 0L && System.currentTimeMillis() - lastInboundAt > 180_000L) {
                    // 已连接但长时间无任何数据/心跳响应：半开连接兜底重建
                    forceReconnect(socket, "watchdog_stale")
                }
            }
        }
    }

    private fun scheduleReconnect(immediate: Boolean = false) {
        if (manualClose) return
        // 已经有待执行的退避任务时不再叠加：否则每次失败都会多出一条重连，最终形成重连风暴
        if (!immediate && reconnectJob?.isActive == true) return
        if (immediate) {
            reconnectJob?.cancel()
            reconnectJob = null
        }
        attempt = (attempt + 1).coerceAtMost(5)
        val backoff = if (immediate) 300L else min(8_000L, 1_000L shl (attempt - 1))
        val jitter = (0..500L).random()
        reconnectJob = scope.launch {
            delay(backoff + jitter)
            reconnectJob = null
            if (!manualClose && !connected && socket == null) connect()
        }
    }
}

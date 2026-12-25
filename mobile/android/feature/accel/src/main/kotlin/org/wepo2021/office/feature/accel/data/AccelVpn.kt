package org.wepo2021.office.feature.accel.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.ConnectivityManager
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.follow.clash.common.AccessControlMode
import com.follow.clash.core.Core
import com.follow.clash.service.ServiceConfig
import com.follow.clash.service.WepoVpnService
import com.follow.clash.service.models.AccessControlProps
import com.follow.clash.service.models.VpnOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 订阅缓存最多兜底 24 小时：控制面短暂不可达时仍能重连，长期失效的账号不会靠缓存续命。 */
private const val SUBSCRIPTION_CACHE_TTL_MS = 24L * 60 * 60 * 1000
private const val PREFS = "wepo_accel"
private const val KEY_NODE = "selected_node"

/**
 * 全球加速 VPN 控制器（依据参考实现 AccelVpn.kt 移植）：
 * 拉取订阅 → 写入内核配置 → 初始化 Clash 内核 → 绑定 WepoVpnService → 启动 TUN。
 */
object AccelVpn {
    @Volatile
    var isRunning: Boolean = false
        private set

    /** 专线组可选项：由订阅决定，固定为「WEPO 香港节点」「WEPO 日本节点」两个逻辑节点。 */
    var availableNodes by mutableStateOf<List<String>>(emptyList())
        private set

    /** 当前选择；为空时使用订阅首项（低延迟的香港节点）。 */
    var currentNode by mutableStateOf<String?>(null)
        private set

    private val lock = Mutex()
    private val callId = AtomicLong(0)
    private var appContext: Context? = null
    private var connection: ServiceConnection? = null
    private var service: WepoVpnService? = null
    private var coreReady = false
    private var homeDir: File? = null

    suspend fun connect(
        context: Context,
        api: AccelApi,
        token: String,
        mode: String = "rule",
    ): Result<Unit> = lock.withLock {
        if (isRunning) return Result.success(Unit)
        return withContext(Dispatchers.IO) {
            runCatching {
                require(token.isNotBlank()) { "请先登录全球加速账号" }
                val app = context.applicationContext
                appContext = app
                val home = ensureHome(app)
                ensureGeo(app, home)
                val yaml = fetchSubscription(api, token, home).removePrefix("\uFEFF").trim()
                if (yaml.isBlank()) throw Exception("全球加速订阅为空")
                File(home, "config.yaml").writeText(tuneConfigYaml(yaml))
                availableNodes = availableFrom(yaml)
                currentNode = resolveNode(availableNodes)
                initCore(home)
                applyConfig()
                applyMode(mode)
                ServiceConfig.updateVpnOptions(defaultOptions(app))
                val bound = bindService(app)
                try {
                    bound.start()
                    Core.startListener()
                } catch (error: Throwable) {
                    runCatching { bound.stop() }
                    unbind(app)
                    throw error
                }
                service = bound
                isRunning = true
            }.onFailure {
                unbind(appContext ?: context)
            }
        }
    }

    fun serviceForRecovery(): WepoVpnService? = service

    fun stop() {
        if (!isRunning && service == null) return
        isRunning = false
        runCatching { service?.stop() }
        runCatching { Core.stopListener() }
        val context = appContext
        val current = connection
        if (context != null && current != null) {
            runCatching { context.unbindService(current) }
        }
        service = null
        connection = null
    }

    private fun ensureHome(context: Context): File {
        homeDir?.let { return it }
        val home = File(context.filesDir, "accel").apply { mkdirs() }
        homeDir = home
        return home
    }

    private fun ensureGeo(context: Context, home: File) {
        val names = listOf("ASN.mmdb", "GEOIP.dat", "GEOSITE.dat", "GEOIP.metadb")
        for (name in names) {
            val target = File(home, name)
            if (target.exists() && target.length() > 0) continue
            context.assets.open("accel/$name").use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
        }
    }

    /**
     * 控制面短暂不可达时用最近一次订阅兜底，让隧道仍能拉起；
     * 服务端明确拒绝（停用/过期/超量/未同意条款）时不兜底，否则被封账号能靠缓存继续连。
     */
    private suspend fun fetchSubscription(api: AccelApi, token: String, home: File): String = try {
        api.subscription(token)
    } catch (rejected: AccelApi.AccelSubscriptionError) {
        throw rejected
    } catch (network: Exception) {
        val cache = File(home, "config.yaml")
        val fresh = cache.exists() &&
            System.currentTimeMillis() - cache.lastModified() < SUBSCRIPTION_CACHE_TTL_MS
        if (!fresh) throw network
        android.util.Log.w("WepoAccel", "订阅拉取失败，改用本地缓存: ${network.message}")
        cache.readText()
    }

    private suspend fun initCore(home: File) {
        if (coreReady) return
        runCatching { Core.load() }.getOrElse {
            throw Exception("当前设备架构暂不支持全球加速内核（需要 arm64 / x86_64 设备）")
        }
        val response = callCore(
            "core.init",
            buildJsonObject {
                put("home-dir", home.path)
                // 内核协议要求 version 为整数（Android API Level），不是版本号字符串
                put("version", Build.VERSION.SDK_INT)
            },
        )
        checkResponse("初始化内核", response)
        coreReady = true
    }

    /**
     * 极速模式：在服务端订阅配置上补齐 Mihomo 的高性能选项。
     * - tcp-concurrent：多节点并发拨号，优先抢通最快的线路
     * - unified-delay：统一延迟计算口径，选路更稳定
     * - keep-alive-interval：缩短空闲连接探测间隔，减少首包等待
     */
    private fun tuneConfigYaml(yaml: String): String {
        val extras = listOf(
            "tcp-concurrent" to "true",
            "unified-delay" to "true",
            "find-process-mode" to "off",
            "keep-alive-interval" to "10",
            "global-client-fingerprint" to "chrome",
        )
        val missing = extras.filter { (key, _) ->
            !Regex("(?m)^\\s*" + Regex.escape(key) + "\\s*:").containsMatchIn(yaml)
        }
        if (missing.isEmpty()) return yaml
        return yaml.trimEnd() + "\n" + missing.joinToString("\n") { (key, value) -> "$key: $value" } + "\n"
    }

    private suspend fun applyConfig() {
        val response = callCore(
            "config.setup",
            buildJsonObject {
                put("selected-map", JsonObject(emptyMap()))
                put("options", buildJsonObject {
                    put("test-url", "https://www.gstatic.com/generate_204")
                    put("skip-cert-verify", false)
                    put("delay-test-timeout", 3000)
                    put("mitm-capture", false)
                })
            },
        )
        checkResponse("应用专线配置", response)
    }

    /** 规则 / 全局模式切换；全局模式需要把 GLOBAL 组指向 WEPO 专线，否则会落到直连。 */
    private suspend fun applyMode(mode: String) {
        val target = if (mode == "global") "global" else "rule"
        if (availableNodes.isEmpty()) {
            availableNodes = availableFrom(
                runCatching { File(homeDir, "config.yaml").readText() }.getOrDefault(""),
            )
        }
        // 外层 select 组固定只含香港 / 日本两个逻辑节点；每节点内部 30 端口并发由内核负载均衡。
        runCatching { selectProxy("GLOBAL", AccelConfig.GROUP) }
        resolveNode(availableNodes)?.let { node -> runCatching { selectProxy(AccelConfig.GROUP, node) } }
        val response = callCore(
            "config.update",
            buildJsonObject { put("mode", target) },
        )
        checkResponse(if (target == "global") "切换全局模式" else "切换规则模式", response)
    }

    /** 外层 select 组成员（两个逻辑节点）；订阅里没有该组时回退到 proxies 段。 */
    private fun availableFrom(yaml: String): List<String> =
        parseGroupMembers(yaml, AccelConfig.GROUP).ifEmpty { parseProxyNames(yaml) }

    private fun parseGroupMembers(yaml: String, group: String): MutableList<String> {
        var inGroups = false
        var inTarget = false
        for (raw in yaml.lineSequence()) {
            val line = raw.trimEnd()
            if (!inGroups) {
                if (line.trim() == "proxy-groups:") inGroups = true
                continue
            }
            if (line.isNotEmpty() && !line.first().isWhitespace()) break
            val nameMatch = Regex("""^\s*-\s*name:\s*["']?(.+?)["']?\s*$""").find(line)
            if (nameMatch != null) {
                inTarget = nameMatch.groupValues[1].trim().trim('"', '\'') == group
                continue
            }
            if (!inTarget) continue
            val proxies = Regex("""^\s+proxies:\s*\[(.*)]\s*$""").find(line) ?: continue
            return proxies.groupValues[1].split(',')
                .map { it.trim().trim('"', '\'') }
                .filter { it.isNotBlank() }
                .toMutableList()
        }
        return mutableListOf()
    }

    /** 旧订阅兜底：直接读 proxies 段的节点名。 */
    private fun parseProxyNames(yaml: String): List<String> {
        val names = mutableListOf<String>()
        var inProxies = false
        for (raw in yaml.lineSequence()) {
            val line = raw.trimEnd()
            if (!inProxies) {
                if (line.trim() == "proxies:") inProxies = true
                continue
            }
            // 进入下一个顶级配置段即结束。
            if (line.isNotEmpty() && !line.first().isWhitespace() && !line.startsWith("-")) break
            val match = Regex("""^\s*-\s*name:\s*["']?(.+?)["']?\s*$""").find(line) ?: continue
            val name = match.groupValues[1].trim().trim('"', '\'')
            if (name.isNotBlank()) names += name
        }
        return names.distinct()
    }

    /** 优先沿用内存或本地保存的选择；从未选过（或旧版「自动择优」已失效）则用首个成员（香港节点）。 */
    private fun resolveNode(nodes: List<String>): String? {
        if (nodes.isEmpty()) return null
        val saved = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.getString(KEY_NODE, null)
        return listOfNotNull(currentNode, saved).firstOrNull { it in nodes } ?: nodes.first()
    }

    private fun persistNode(name: String) {
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_NODE, name)?.apply()
    }

    private suspend fun selectProxy(group: String, proxy: String) {
        val response = callCore(
            "proxy.select",
            buildJsonObject {
                put("group-name", group)
                put("proxy-name", proxy)
            },
        )
        checkResponse("选择专线节点", response)
    }

    suspend fun setMode(mode: String): Result<Unit> = lock.withLock {
        if (!isRunning || !coreReady) {
            return Result.failure(Exception("请先开启全球加速"))
        }
        withContext(Dispatchers.IO) {
            runCatching { applyMode(mode) }
        }
    }

    /** 手动切换线路：已连接立即生效，未连接保存为下次连接。 */
    suspend fun setNode(name: String): Result<Unit> = lock.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                require(name.isNotBlank()) { "请选择线路" }
                if (availableNodes.isNotEmpty()) {
                    require(name in availableNodes) { "该线路不在当前订阅中" }
                }
                if (isRunning && coreReady) selectProxy(AccelConfig.GROUP, name)
                currentNode = name
                persistNode(name)
            }
        }
    }

    /** 预取订阅并解析可选线路，便于未连接时也能查看与切换。 */
    suspend fun loadNodes(api: AccelApi, token: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (token.isBlank()) return@runCatching availableNodes
                val nodes = availableFrom(api.subscription(token).removePrefix("\uFEFF"))
                if (nodes.isNotEmpty()) {
                    availableNodes = nodes
                    currentNode = resolveNode(nodes)
                }
                nodes
            }
        }

    private suspend fun bindService(context: Context): WepoVpnService = withTimeout(10_000) {
        suspendCancellableCoroutine { continuation ->
            val serviceConnection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    val local = binder as? WepoVpnService.LocalBinder
                    if (local == null) {
                        continuation.resumeWithException(Exception("全球加速服务连接失败"))
                    } else {
                        continuation.resume(local.service)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    service = null
                    isRunning = false
                }
            }
            connection = serviceConnection
            val intent = Intent(context, WepoVpnService::class.java)
            val ok = runCatching {
                context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
            }.getOrDefault(false)
            if (!ok) continuation.resumeWithException(Exception("无法启动全球加速服务"))
        }
    }

    private fun unbind(context: Context) {
        val current = connection ?: return
        runCatching { context.unbindService(current) }
        connection = null
    }

    private suspend fun callCore(method: String, arguments: JsonObject?): String {
        val payload = buildJsonObject {
            put("id", callId.incrementAndGet().toString())
            put("method", method)
            if (arguments != null) put("arguments", arguments)
        }
        return withTimeout(30_000) {
            suspendCancellableCoroutine { continuation ->
                var finished = false
                Core.invokeMethod(payload.toString()) { result ->
                    val text = result?.toString(Charsets.UTF_8).orEmpty()
                    if (!finished) {
                        finished = true
                        continuation.resume(text)
                    }
                }
            }
        }
    }

    private fun checkResponse(label: String, response: String) {
        if (response.isBlank()) throw Exception("$label 无响应")
        val root = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(response).jsonObject
        }.getOrNull() ?: return
        // 内核响应为 {result} 或 {error:{code,message}}，错误必须上报而不是静默回退默认配置
        val errorElement = root["error"]
        if (errorElement is JsonObject) {
            val code = (errorElement["code"] as? kotlinx.serialization.json.JsonPrimitive)
                ?.content?.takeIf { it.isNotBlank() }
            val message = (errorElement["message"] as? kotlinx.serialization.json.JsonPrimitive)
                ?.content?.takeIf { it.isNotBlank() }
            throw Exception(message ?: "$label 失败${code?.let { "（$it）" }.orEmpty()}")
        }
        val code = (root["code"] as? kotlinx.serialization.json.JsonPrimitive)?.intOrNull
        val message = (root["message"] as? kotlinx.serialization.json.JsonPrimitive)
            ?.content?.takeIf { it.isNotBlank() }
        if (code != null && code != 0) {
            throw Exception(message ?: "$label 失败（$code）")
        }
    }

    /**
     * TUN 的 MTU 跟随当前网络真实网卡值，不让人去设。
     * 蜂窝网常见 1400 左右，固定 1500 会让内层 UDP/QUIC 包出网时被分片或丢弃，
     * 表现为视频与语音卡顿；取实际值并夹在 1280-1500，取不到时退回 1500。
     */
    private fun autoMtu(context: Context): Int = runCatching {
        val manager =
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val link = manager.activeNetwork?.let { manager.getLinkProperties(it) }
            ?: return@runCatching 1500
        val nic = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) link.mtu else 0
        if (nic < 576) 1500 else nic.coerceIn(1280, 1500)
    }.getOrDefault(1500)

    /** 全自动：TCP 保留系统栈兼容，UDP 交给 gVisor 提升 QUIC 吞吐；MTU 跟随真实网卡。 */
    private fun defaultOptions(context: Context) = VpnOptions(
        enable = true,
        port = 7890,
        ipv6 = false,
        dnsHijacking = true,
        accessControlProps = AccessControlProps(
            enable = false,
            mode = AccessControlMode.ACCEPT_SELECTED,
            acceptList = emptyList(),
            rejectList = emptyList(),
        ),
        allowBypass = false,
        systemProxy = false,
        bypassDomain = emptyList(),
        stack = "mixed",
        routeAddress = emptyList(),
        mtu = autoMtu(context),
        congestionController = null,
    )
}

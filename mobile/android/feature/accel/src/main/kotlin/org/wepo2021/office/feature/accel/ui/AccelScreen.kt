package org.wepo2021.office.feature.accel.ui

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.wepo2021.office.core.AppContainer
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeCard
import org.wepo2021.office.designsystem.material.WeDialog
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeHeaderAction
import org.wepo2021.office.designsystem.material.LocalWeWindowInfo
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSectionLabel
import org.wepo2021.office.designsystem.material.WeSegmented
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.navBarBottomPadding
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.rememberWeHaptics
import org.wepo2021.office.designsystem.material.weAppear
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.feature.accel.data.AccelAccount
import org.wepo2021.office.feature.accel.data.AccelApi
import org.wepo2021.office.feature.accel.data.AccelConfig
import org.wepo2021.office.feature.accel.data.AccelNotice
import org.wepo2021.office.feature.accel.data.AccelVpn
import org.wepo2021.office.feature.accel.data.TermsInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val AccelJson = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }
private val CN_PHONE = Regex("^1[3-9]\\d{9}$")

/** 品牌强调色：与启动页/AudioPlayer 保持同一套深祖母绿 + 砂金 + 薄荷语言。 */
private val AccelSand = Color(0xFFE9C57C)
private val AccelSandSoft = Color(0xFFF3DDAE)
private val AccelMint = Color(0xFF8FE3BC)
private val AccelMintDeep = Color(0xFF5FD3A3)
private val AccelInk = Color(0xFF0F1E17)

private fun normalizeCnPhone(raw: String?): String {
    val digits = raw.orEmpty().filter { it.isDigit() }
    return when {
        digits.length == 13 && digits.startsWith("86") -> digits.drop(2)
        digits.length == 11 -> digits
        else -> digits.takeLast(11)
    }
}

private fun JsonObject.strOf(vararg keys: String): String =
    keys.firstNotNullOfOrNull { key ->
        val p = this[key] as? JsonPrimitive ?: return@firstNotNullOfOrNull null
        if (p is JsonNull) null else p.content.takeIf { it.isNotBlank() && it != "null" }
    }.orEmpty()

private fun JsonObject.boolOf(key: String, default: Boolean): Boolean {
    val p = this[key] as? JsonPrimitive ?: return default
    return when (p.content.trim().lowercase()) {
        "true", "1", "yes" -> true
        "false", "0", "no" -> false
        else -> default
    }
}

private fun parseAccelAccount(element: JsonElement?): AccelAccount {
    val o = element as? JsonObject ?: return AccelAccount()
    val status = o.strOf("status")
    val banned = o.boolOf("banned", false)
    val active = if (o.containsKey("active")) {
        o.boolOf("active", !banned)
    } else {
        !banned && (status.isBlank() || status == "active")
    }
    val expires = o.strOf("expires_at").ifBlank { o.strOf("expires_ts").ifBlank { o.strOf("expire_time") } }
    val limit = o.strOf("traffic_limit").toLongOrNull() ?: 0L
    val used = o.strOf("traffic_used").toLongOrNull() ?: 0L
    val remaining = o.strOf("traffic_remaining").ifBlank { o.strOf("remaining_traffic") }.toLongOrNull()
        ?: if (limit > 0) (limit - used).coerceAtLeast(0) else 0L
    return AccelAccount(
        accelEnabled = if (o.containsKey("accel_enabled")) o.boolOf("accel_enabled", true) else true,
        username = o.strOf("username"),
        phone = o.strOf("phone"),
        fullName = o.strOf("full_name", "fullName", "real_name", "name"),
        nickname = o.strOf("nickname"),
        name = o.strOf("name"),
        position = o.strOf("position", "job_title", "job", "title"),
        plan = o.strOf("plan"),
        planName = o.strOf("plan_name").ifBlank { o.strOf("plan") },
        trafficLimit = limit,
        trafficUsed = used,
        trafficRemaining = remaining,
        bandwidthKbps = o.strOf("bandwidth_kbps").toLongOrNull() ?: 0L,
        expiresAt = expires,
        status = status,
        active = active,
        subUrl = o.strOf("sub_url", "subscribe_url", "subscription_url"),
    )
}

private fun loadSavedAccount(raw: String): AccelAccount? =
    raw.takeIf { it.isNotBlank() }?.let { runCatching { AccelJson.decodeFromString<AccelAccount>(it) }.getOrNull() }

private fun persistAccount(container: AppContainer, account: AccelAccount) {
    container.session.accelAccount = runCatching {
        AccelJson.encodeToString(AccelAccount.serializer(), account)
    }.getOrDefault("")
}

private fun formatExpiry(raw: String, zh: Boolean): String {
    if (raw.isBlank()) return "—"
    val seconds = raw.trim().toLongOrNull()
    if (seconds != null) {
        if (seconds <= 0L) return if (zh) "长期有效" else "Lifetime"
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(seconds * 1000L))
        }.getOrDefault(raw)
    }
    return raw.take(10)
}

private fun formatBandwidth(kbps: Long, zh: Boolean): String {
    if (kbps <= 0) return if (zh) "不限速" else "Unlimited"
    return if (kbps >= 1000) {
        String.format(Locale.CHINA, "%.1f Mbps", kbps / 1000.0)
    } else {
        "$kbps Kbps"
    }
}

private fun formatTraffic(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index++
    }
    return if (index == 0) "${bytes} B" else String.format(Locale.US, "%.1f %s", value, units[index])
}

/**
 * 全球加速（WEPO GLOBAL）主页面：
 * 严格依据参考模块 AccelScreen 的业务流程与 GA 后端接口（oa /api/accel/session → ga /api/me、
 * /api/terms、/api/sub/:token、/api/notice、/api/accel/state），界面改用本应用「维科版画」设计系统重绘：
 * 版画页头 + 米白纸面 + 深祖母绿状态卡 + 砂金/薄荷点缀 + 滑块分段控件。
 */
@Composable
fun AccelScreen(
    container: AppContainer,
    me: WeUser,
    modifier: Modifier = Modifier,
    autoStart: Boolean = false,
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberWeHaptics()
    val api = remember(container) { AccelApi(container.session.deviceId, container.appVersion) }

    var accelToken by remember { mutableStateOf(container.session.accelToken) }
    var account by remember { mutableStateOf(loadSavedAccount(container.session.accelAccount)) }
    var accelMode by remember { mutableStateOf(container.session.accelMode) }
    var accelEnabled by remember { mutableStateOf(container.session.accelEnabled) }
    var connected by remember { mutableStateOf(AccelVpn.isRunning) }
    var busy by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<AccelNotice?>(null) }
    var noticeOpen by remember { mutableStateOf(false) }
    var terms by remember { mutableStateOf<TermsInfo?>(null) }
    var termsBusy by remember { mutableStateOf(false) }
    var showOaAuth by remember { mutableStateOf(false) }
    var showTerms by remember { mutableStateOf(false) }
    var termsReadOnly by remember { mutableStateOf(false) }
    var anthemGate by remember { mutableStateOf(false) }
    var anthemSession by remember { mutableStateOf(AnthemGate.session()) }
    var confirmLogout by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var autoStartHandled by remember { mutableStateOf(false) }

    fun notifyWidgets() {
        runCatching {
            context.sendBroadcast(
                android.content.Intent("org.wepo2021.office.action.ACCEL_STATE_CHANGED")
                    .setPackage(context.packageName),
            )
        }
    }

    fun connectVpn() {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            val result = AccelVpn.connect(context, api, accelToken, accelMode)
            result.onSuccess {
                connected = true
                // 开启全球加速成功：连续微振动两下（iOS success）
                haptics.success()
                message = if (zh) "全球加速已连接" else "Acceleration connected"
                WeToastBridge.success(message!!)
                notifyWidgets()
                runCatching { api.me(accelToken) }.onSuccess { acc ->
                    account = acc
                    persistAccount(container, acc)
                    accelEnabled = acc.accelEnabled
                    container.session.accelEnabled = acc.accelEnabled
                    notifyWidgets()
                }
            }.onFailure {
                connected = false
                haptics.warning()
                message = it.message ?: (if (zh) "连接失败" else "Connection failed")
                WeToastBridge.error(message!!)
                notifyWidgets()
            }
            busy = false
        }
    }

    val vpnPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            connectVpn()
        } else {
            val tip = if (zh) "需要授权 VPN 才能开启全球加速" else "VPN permission is required"
            message = tip
            WeToastBridge.error(tip)
        }
    }

    fun requestConnect() {
        if (busy) return
        if (!accelEnabled) {
            val tip = if (zh) "全球加速已由管理员关闭" else "Acceleration was disabled by administrator"
            message = tip
            WeToastBridge.error(tip)
            return
        }
        val term = terms
        if (term != null && term.required && !term.accepted) {
            termsReadOnly = false
            showTerms = true
            return
        }
        val sessionKey = AnthemGate.session()
        if (!AnthemGate.watched(context, me.id.ifBlank { "anon" }, sessionKey)) {
            anthemSession = sessionKey
            anthemGate = true
            return
        }
        val intent = runCatching { VpnService.prepare(context) }.getOrNull()
        if (intent != null) vpnPermission.launch(intent) else connectVpn()
    }

    fun changeMode(mode: String) {
        val normalized = if (mode == "global") "global" else "rule"
        if (accelMode == normalized && AccelVpn.isRunning) return
        accelMode = normalized
        container.session.accelMode = normalized
        if (!AccelVpn.isRunning) {
            WeToastBridge.info(
                if (normalized == "global") {
                    if (zh) "已切换为全局模式，连接后生效" else "Global mode selected · applies on connect"
                } else {
                    if (zh) "已切换为规则模式，连接后生效" else "Rule mode selected · applies on connect"
                },
            )
            return
        }
        scope.launch {
            AccelVpn.setMode(normalized)
                .onSuccess {
                    WeToastBridge.success(
                        if (normalized == "global") {
                            if (zh) "已切换为全局模式" else "Global mode enabled"
                        } else {
                            if (zh) "已切换为规则模式" else "Rule mode enabled"
                        },
                    )
                }
                .onFailure { WeToastBridge.error(it.message ?: (if (zh) "模式切换失败" else "Failed to switch mode")) }
        }
    }

    fun performOaLogin() {
        if (busy) return
        val phone = normalizeCnPhone(me.phone)
        if (!CN_PHONE.matches(phone)) {
            authError = if (zh) "当前账号未绑定有效的 11 位手机号，请先在个人资料中绑定"
            else "Bind a valid 11-digit phone number in your profile first"
            WeToastBridge.error(authError!!)
            return
        }
        busy = true
        authError = null
        scope.launch {
            runCatching {
                val root = container.oa.accelSession() as? JsonObject ?: error("全球加速账号同步失败")
                val token = root.strOf("token").ifBlank { root.strOf("access_token") }
                if (token.isBlank()) error("全球加速未返回登录凭证")
                val acc = parseAccelAccount(root["account"] ?: root["data"] ?: root)
                token to acc
            }.onSuccess { (token, acc) ->
                accelToken = token
                container.session.accelToken = token
                container.session.accelPhone = acc.phone.ifBlank { me.phone.orEmpty() }
                persistAccount(container, acc)
                account = acc
                accelEnabled = acc.accelEnabled
                container.session.accelEnabled = acc.accelEnabled
                showOaAuth = false
                message = null
                notifyWidgets()
                // 同意并登录成功后：连续微振动两下（iOS success）
                haptics.success()
                WeToastBridge.success(if (zh) "已授权登录全球加速" else "Acceleration account linked")
            }.onFailure { e ->
                haptics.warning()
                authError = e.message ?: (if (zh) "全球加速账号同步失败" else "Account sync failed")
                WeToastBridge.error(authError!!)
            }
            busy = false
        }
    }

    fun refreshAll() {
        if (refreshing) return
        refreshing = true
        scope.launch {
            notice = api.notice()?.takeIf { it.active && (it.title.isNotBlank() || it.body.isNotBlank()) }
            val token = accelToken
            if (token.isNotBlank()) {
                runCatching { api.me(token) }.onSuccess { acc ->
                    account = acc
                    persistAccount(container, acc)
                    accelEnabled = acc.accelEnabled
                    container.session.accelEnabled = acc.accelEnabled
                }.onFailure { message = it.message }
                terms = runCatching { api.terms(token) }.getOrNull()
                AccelVpn.loadNodes(api, token)
            }
            refreshing = false
            WeToastBridge.success(if (zh) "已刷新" else "Refreshed")
        }
    }

    fun logoutAccel() {
        AccelVpn.stop()
        connected = false
        container.session.clearAccel()
        accelToken = ""
        account = null
        accelMode = "rule"
        accelEnabled = true
        terms = null
        message = null
        authError = null
        confirmLogout = false
        notifyWidgets()
        WeToastBridge.info(if (zh) "已退出全球加速账号" else "Acceleration account signed out")
    }

    LaunchedEffect(accelToken) {
        val token = accelToken
        if (token.isNotBlank()) {
            runCatching { api.me(token) }.onSuccess { acc ->
                account = acc
                persistAccount(container, acc)
                accelEnabled = acc.accelEnabled
                container.session.accelEnabled = acc.accelEnabled
                if (!acc.accelEnabled) {
                    AccelVpn.stop()
                    connected = false
                }
            }.onFailure { message = it.message }
            terms = runCatching { api.terms(token) }.getOrNull()
            AccelVpn.loadNodes(api, token)
        } else {
            terms = null
        }
    }

    LaunchedEffect(Unit) {
        notice = api.notice()?.takeIf { it.active && (it.title.isNotBlank() || it.body.isNotBlank()) }
    }

    // 前台低频轮询管理端加速开关：被关闭后数秒内自动断线并禁用连接。
    LaunchedEffect(accelToken) {
        val token = accelToken
        if (token.isBlank()) return@LaunchedEffect
        while (isActive) {
            delay(12_000L)
            val enabled = runCatching { api.accelState(token) }.getOrNull() ?: continue
            accelEnabled = enabled
            container.session.accelEnabled = enabled
            if (!enabled) {
                AccelVpn.stop()
                connected = false
                message = if (zh) "全球加速已由管理员关闭" else "Acceleration was disabled by administrator"
                notifyWidgets()
            }
        }
    }

    // 桌面小组件 / 控制中心磁贴带入的自动开启请求：仍需走完条款、每日宣导与系统 VPN 授权流程
    LaunchedEffect(autoStart, accelToken, account, connected) {
        if (autoStart && !autoStartHandled && accelToken.isNotBlank() && account != null && !connected && !busy) {
            autoStartHandled = true
            requestConnect()
        }
    }

    // VPN 服务被系统/用户撤销时同步界面连接状态。
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500L)
            val running = AccelVpn.isRunning
            if (running != connected) connected = running
        }
    }

    val wideShell = LocalWeWindowInfo.current.isWide
    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                title = if (zh) "全球加速" else "Global Boost",
                meta = if (zh) "WEPO GLOBAL · 安全专线" else "WEPO GLOBAL · Private line",
                actions = {
                    WeHeaderAction(
                        label = if (zh) "刷新" else "Refresh",
                        onClick = { refreshAll() },
                    ) {
                        WeIcon(
                            WeIcons.Refresh,
                            contentDescription = null,
                            size = 20.dp,
                            tint = colors.headerInk.copy(alpha = if (refreshing) 0.4f else 0.92f),
                        )
                    }
                },
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 860.dp)
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .weAppear(riseDp = 8f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (wideShell) 22.dp else 14.dp)
                .padding(top = 12.dp, bottom = navBarBottomPadding() + if (wideShell) 24.dp else 78.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 站点公告（与 GA /api/notice 同步，可展开收起）
            notice?.let { n ->
                WeCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(AccelSand),
                        )
                        Spacer(Modifier.width(8.dp))
                        WeText(
                            text = n.title.ifBlank { if (zh) "公告" else "Notice" },
                            style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        WeText(
                            text = if (noticeOpen) (if (zh) "收起" else "Less") else (if (zh) "展开" else "More"),
                            style = WeTheme.type.caption1,
                            color = colors.ink2,
                            modifier = Modifier
                                .pressable(onClick = { noticeOpen = !noticeOpen })
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    WeText(
                        text = n.body,
                        style = WeTheme.type.footnote.copy(lineHeight = 19.sp),
                        color = colors.ink2,
                        maxLines = if (noticeOpen) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (account == null || accelToken.isBlank()) {
                AccelOnboardingHero(zh = zh)
                OaLoginCard(
                    user = me,
                    error = authError,
                    busy = busy,
                    zh = zh,
                    onLoginClick = {
                        val phone = normalizeCnPhone(me.phone)
                        if (CN_PHONE.matches(phone)) {
                            authError = null
                            showOaAuth = true
                        } else {
                            val tip = if (zh) "当前 OA 账号未绑定有效手机号，请先在个人资料中绑定"
                            else "Bind a valid phone number in your profile first"
                            authError = tip
                            WeToastBridge.error(tip)
                        }
                    },
                )
                WeText(
                    text = if (zh) "首次授权时将按 OA 绑定手机号核对全球加速账号；未开通的号码会自动创建。"
                    else "On first authorization, your bound phone number is used to match or create your acceleration account.",
                    style = WeTheme.type.caption1,
                    color = colors.ink3,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            } else {
                val acc = account!!
                AccelHeroCard(
                    account = acc,
                    fallbackName = me.name,
                    connected = connected,
                    accelMode = accelMode,
                    accelEnabled = accelEnabled,
                    zh = zh,
                )

                // 分流模式：复用应用滑块分段控件（支持平移与长按拖动）
                WeCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                    WeText(
                        text = if (zh) "分流模式" else "Routing mode",
                        style = WeTheme.type.footnote.copy(fontWeight = FontWeight.Medium),
                        color = colors.ink2,
                    )
                    Spacer(Modifier.height(8.dp))
                    WeSegmented(
                        options = listOf(if (zh) "规则模式" else "Rule", if (zh) "全局模式" else "Global"),
                        selectedIndex = if (accelMode == "global") 1 else 0,
                        onSelect = { index -> changeMode(if (index == 1) "global" else "rule") },
                        modifier = Modifier.fillMaxWidth(),
                        fillWidth = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    WeText(
                        text = if (accelMode == "global") {
                            if (zh) "全局模式：所有网站与应用流量都经过 WEPO 专线。"
                            else "Global: all traffic goes through the WEPO private line."
                        } else {
                            if (zh) "规则模式：国内网站直连，海外网站与应用走 WEPO 专线。"
                            else "Rule: domestic traffic connects directly; overseas traffic uses WEPO."
                        },
                        style = WeTheme.type.footnote.copy(lineHeight = 18.sp),
                        color = colors.ink2,
                    )
                }

                // 线路选择
                WeCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WeText(
                            text = if (zh) "线路选择" else "Route selection",
                            style = WeTheme.type.footnote.copy(fontWeight = FontWeight.Medium),
                            color = colors.ink2,
                            modifier = Modifier.weight(1f),
                        )
                        WeText(
                            text = if (zh) "当前 ${AccelVpn.currentNode ?: "WEPO 香港节点"}"
                            else "Now ${AccelVpn.currentNode ?: "Hong Kong Node"}",
                            style = WeTheme.type.caption2,
                            color = colors.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    val nodes = AccelVpn.availableNodes
                    if (nodes.isEmpty()) {
                        WeText(
                            text = if (zh) "连接后自动获取可用线路" else "Available routes will load after connecting",
                            style = WeTheme.type.footnote.copy(lineHeight = 18.sp),
                            color = colors.ink2,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            nodes.forEach { node ->
                                val selected = node == AccelVpn.currentNode
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(WeRadius.r8))
                                        .background(if (selected) colors.accentSoft else Color.Transparent)
                                        .pressable(onClick = {
                                            scope.launch {
                                                AccelVpn.setNode(node)
                                                    .onSuccess {
                                                        WeToastBridge.info(
                                                            if (AccelVpn.isRunning) {
                                                                if (zh) "已切换线路" else "Route switched"
                                                            } else {
                                                                if (zh) "已选择，连接后生效" else "Selected · applies on connect"
                                                            },
                                                        )
                                                    }
                                                    .onFailure {
                                                        WeToastBridge.error(
                                                            it.message ?: (if (zh) "线路切换失败" else "Failed to switch route"),
                                                        )
                                                    }
                                            }
                                        })
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) colors.header else colors.ink3.copy(alpha = 0.5f)),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    WeText(
                                        text = node,
                                        style = WeTheme.type.callout.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = colors.ink,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (selected) {
                                        WeIcon(WeIcons.Check, contentDescription = null, size = 16.dp, tint = colors.header)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        WeText(
                            text = if (zh) "仅显示香港与日本两个节点，每节点 30 个端口并发（合计 60 并发）；默认香港低延迟线路，可随时切换。"
                            else "Only Hong Kong and Japan nodes are shown, each with 30 concurrent ports (60 total); Hong Kong is the low-latency default and you can switch anytime.",
                            style = WeTheme.type.caption2.copy(lineHeight = 16.sp),
                            color = colors.ink3,
                        )
                    }
                }

                // 流量
                WeCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                    WeText(
                        text = if (zh) "流量" else "Traffic",
                        style = WeTheme.type.footnote.copy(fontWeight = FontWeight.Medium),
                        color = colors.ink2,
                    )
                    Spacer(Modifier.height(8.dp))
                    if (acc.unlimitedTraffic) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(Brush.horizontalGradient(listOf(AccelSand, AccelMint))),
                        )
                        Spacer(Modifier.height(6.dp))
                        WeText(
                            text = if (zh) "不限流量 · 已用 ${formatTraffic(acc.trafficUsed)}"
                            else "Unlimited · used ${formatTraffic(acc.trafficUsed)}",
                            style = WeTheme.type.footnote,
                            color = colors.ink2,
                        )
                    } else {
                        val ratio = (acc.trafficUsed.toFloat() / acc.trafficLimit).coerceIn(0f, 1f)
                        val animated by animateFloatAsState(targetValue = ratio, animationSpec = tween(420), label = "trafficRatio")
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceSunken),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(animated.coerceAtLeast(0.02f))
                                    .height(8.dp)
                                    .clip(CircleShape)
                                    .background(Brush.horizontalGradient(listOf(AccelSand, AccelMint))),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        WeText(
                            text = if (zh) {
                                "已用 ${formatTraffic(acc.trafficUsed)} · 剩余 ${formatTraffic(acc.remainingBytes)} · 总量 ${formatTraffic(acc.trafficLimit)}"
                            } else {
                                "Used ${formatTraffic(acc.trafficUsed)} · Left ${formatTraffic(acc.remainingBytes)} · Total ${formatTraffic(acc.trafficLimit)}"
                            },
                            style = WeTheme.type.footnote,
                            color = colors.ink2,
                        )
                    }
                }

                // 主操作：开启 / 断开 + 手动恢复
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeButton(
                        text = when {
                            busy -> if (zh) "正在连接…" else "Connecting…"
                            connected -> if (zh) "断开全球加速" else "Disconnect"
                            else -> if (zh) "开启全球加速" else "Enable acceleration"
                        },
                        onClick = {
                            if (connected) {
                                AccelVpn.stop()
                                connected = false
                                message = if (zh) "全球加速已断开" else "Acceleration disconnected"
                                notifyWidgets()
                                WeToastBridge.info(message!!)
                            } else {
                                requestConnect()
                            }
                        },
                        enabled = !busy && (accelEnabled || connected),
                        variant = if (connected) WeButtonVariant.Danger else WeButtonVariant.Primary,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    )
                    if (connected) {
                        WeButton(
                            text = if (zh) "手动恢复连接" else "Recover connection",
                            onClick = {
                                val service = AccelVpn.serviceForRecovery()
                                if (service != null) {
                                    service.manualRestart()
                                    message = if (zh) "已发起恢复，若授权失效请关闭后重新连接"
                                    else "Recovery started; reconnect if authorization expired"
                                } else {
                                    connected = false
                                    message = if (zh) "加速服务未运行，请重新开启" else "Service not running, please reconnect"
                                }
                            },
                            variant = WeButtonVariant.Secondary,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    message?.let { msg ->
                        WeText(
                            text = msg,
                            style = WeTheme.type.footnote,
                            color = if (!connected && msg != (if (zh) "全球加速已断开" else "Acceleration disconnected")) {
                                colors.danger
                            } else {
                                colors.ink2
                            },
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }

                // 专线信息
                WeSectionLabel(text = if (zh) "专线信息" else "PRIVATE LINE")
                WeCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                    AccelInfoRow(if (zh) "线路组" else "Group", if (zh) "WEPO 智能专线 · 香港 / 日本" else "WEPO Smart Line · Hong Kong / Japan", zh)
                    AccelInfoRow(if (zh) "接入线路" else "Route", AccelVpn.currentNode ?: if (zh) "WEPO 香港节点" else "Hong Kong Node", zh)
                    AccelInfoRow(if (zh) "调度策略" else "Policy", if (zh) "每节点 30 端口负载均衡 · 自动剔除异常端口" else "30-port load balancing per node · unhealthy ports auto-skipped", zh)
                    AccelInfoRow(if (zh) "协议" else "Protocol", "VLESS + Vision · REALITY · mixed", zh)
                    AccelInfoRow(
                        if (zh) "分流" else "Split",
                        if (accelMode == "global") {
                            if (zh) "全局模式 · 全部流量走专线" else "Global · all traffic via private line"
                        } else {
                            if (zh) "规则模式 · 国内直连 · 海外代理" else "Rule · direct domestic · proxy overseas"
                        },
                        zh,
                        showDivider = false,
                    )
                }

                // 使用条款入口
                WeCard(
                    modifier = Modifier.pressable(onClick = {
                        if (terms != null) {
                            termsReadOnly = true
                            showTerms = true
                        } else {
                            scope.launch {
                                terms = runCatching { api.terms(accelToken) }.getOrNull()
                                if (terms != null) {
                                    termsReadOnly = true
                                    showTerms = true
                                } else {
                                    WeToastBridge.error(if (zh) "条款加载失败，请点击刷新重试" else "Failed to load terms, tap refresh")
                                }
                            }
                        }
                    }),
                    padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 13.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            WeText(
                                text = if (zh) "使用条款与责任声明" else "Terms & liability statement",
                                style = WeTheme.type.callout,
                                color = colors.ink,
                            )
                            Spacer(Modifier.height(2.dp))
                            WeText(
                                text = (terms?.let { "v${it.version}" } ?: "") +
                                    when {
                                        terms == null -> if (zh) " · 点击查看" else " · Tap to view"
                                        terms?.accepted == true -> if (zh) " · 已同意" else " · Accepted"
                                        else -> if (zh) " · 尚未同意，开启加速前需确认" else " · Not accepted yet"
                                    },
                                style = WeTheme.type.caption1,
                                color = if (terms?.accepted == true) colors.ink2 else colors.danger,
                            )
                        }
                        WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 18.dp, tint = colors.ink3)
                    }
                }

                WeButton(
                    text = if (zh) "退出全球加速账号" else "Sign out acceleration account",
                    onClick = { confirmLogout = true },
                    variant = WeButtonVariant.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    if (showOaAuth) {
        OaAuthorizationDialog(
            user = me,
            busy = busy,
            zh = zh,
            error = authError,
            onDismiss = {
                if (!busy) {
                    showOaAuth = false
                    authError = null
                }
            },
            onAuthorize = { performOaLogin() },
        )
    }

    if (confirmLogout) {
        WeDialog(
            title = if (zh) "退出加速账号" else "Sign out acceleration account",
            message = if (zh) "退出后将断开全球加速并清除本机加速登录信息，需要重新登录。确定退出？"
            else "Signing out disconnects acceleration and clears local acceleration login. Continue?",
            confirmText = if (zh) "退出账号" else "Sign out",
            dismissText = if (zh) "取消" else "Cancel",
            destructive = true,
            onConfirm = { logoutAccel() },
            onDismiss = { confirmLogout = false },
        )
    }

    val termInfo = terms
    if (showTerms && termInfo != null) {
        TermsConsentDialog(
            info = termInfo,
            zh = zh,
            readOnly = termsReadOnly,
            submitting = termsBusy,
            onAgree = {
                scope.launch {
                    termsBusy = true
                    if (api.acceptTerms(accelToken, termInfo.version)) {
                        terms = termInfo.copy(acceptedAt = System.currentTimeMillis() / 1000L)
                        showTerms = false
                        if (!termsReadOnly) requestConnect()
                    } else {
                        WeToastBridge.error(if (zh) "同意记录失败，请检查网络后重试" else "Failed to record consent, please retry")
                    }
                    termsBusy = false
                }
            },
            onClose = { showTerms = false },
        )
    }

    if (anthemGate) {
        AnthemGateDialog(
            userId = me.id.ifBlank { "anon" },
            session = anthemSession,
            zh = zh,
            onCancel = {
                anthemGate = false
                WeToastBridge.info(if (zh) "需观看每日宣导后才能开启全球加速" else "Watch the daily briefing before enabling acceleration")
            },
            onComplete = {
                AnthemGate.mark(context, me.id.ifBlank { "anon" }, anthemSession)
                anthemGate = false
                requestConnect()
            },
        )
    }
}

/** 统一转调 core 的 WeToast，避免页面里散落静态调用。 */
private object WeToastBridge {
    fun info(text: String) = org.wepo2021.office.core.ui.WeToast.info(text)
    fun success(text: String) = org.wepo2021.office.core.ui.WeToast.success(text)
    fun error(text: String) = org.wepo2021.office.core.ui.WeToast.error(text)
}

@Composable
private fun AccelOnboardingHero(zh: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF1F3E31), Color(0xFF0E1F18))))
            .drawBehind {
                val sand = AccelSand
                drawCircle(
                    color = sand.copy(alpha = 0.10f),
                    radius = size.width * 0.55f,
                    center = Offset(size.width * 0.94f, size.height * 0.06f),
                    style = Stroke(width = 1.2.dp.toPx()),
                )
                drawCircle(
                    color = sand.copy(alpha = 0.07f),
                    radius = size.width * 0.76f,
                    center = Offset(size.width * 0.94f, size.height * 0.06f),
                    style = Stroke(width = 1.2.dp.toPx()),
                )
                drawCircle(
                    color = sand.copy(alpha = 0.10f),
                    radius = size.width * 0.42f,
                    center = Offset(-size.width * 0.04f, size.height * 1.02f),
                    style = Stroke(width = 1.2.dp.toPx()),
                )
            }
            .padding(18.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(AccelSand, Color(0xFFC9A45E)))),
                    contentAlignment = Alignment.Center,
                ) {
                    WeIcon(WeIcons.Globe, contentDescription = null, size = 22.dp, tint = AccelInk)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    WeText(
                        text = "WEPO GLOBAL",
                        style = WeTheme.type.caption2.copy(letterSpacing = 2.2.sp),
                        color = AccelSand.copy(alpha = 0.9f),
                    )
                    Spacer(Modifier.height(2.dp))
                    WeText(
                        text = if (zh) "全球安全专线加速" else "Secure global acceleration",
                        style = WeTheme.type.title3,
                        color = Color(0xFFF7F2E7),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            WeText(
                text = if (zh) "与维科办公账号一键打通，香港/日本双节点各 30 端口并发（合计 60 并发），规则/全局分流随心切换，智能专线加密直达。"
                else "Link with your WEPO account, Hong Kong and Japan nodes with 30 concurrent ports each (60 total), switch between rule and global modes, and travel over an encrypted private line.",
                style = WeTheme.type.subhead.copy(lineHeight = 21.sp),
                color = Color(0xFFD8E4DC),
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OnboardingFeature(WeIcons.Shield, if (zh) "智能专线" else "Private line", Modifier.weight(1f))
                OnboardingFeature(WeIcons.Globe, if (zh) "30 端口并发" else "30-port concurrency", Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OnboardingFeature(WeIcons.Refresh, if (zh) "双模式分流" else "Dual mode", Modifier.weight(1f))
                OnboardingFeature(WeIcons.Lock, if (zh) "加密直达" else "Encrypted", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun OnboardingFeature(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, AccelSand.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeIcon(icon, contentDescription = null, size = 15.dp, tint = AccelSandSoft)
        Spacer(Modifier.width(7.dp))
        WeText(
            text = label,
            style = WeTheme.type.caption1.copy(fontWeight = FontWeight.Medium),
            color = Color(0xFFE7EFE9),
            maxLines = 1,
        )
    }
}

@Composable
private fun OaLoginCard(
    user: WeUser,
    error: String?,
    busy: Boolean,
    zh: Boolean,
    onLoginClick: () -> Unit,
) {
    val colors = WeTheme.colors
    WeCard(padding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF2F5A47), Color(0xFF1D3B2E)))),
                contentAlignment = Alignment.Center,
            ) {
                WeText(
                    text = "W",
                    style = WeTheme.type.title3.copy(fontWeight = FontWeight.Bold),
                    color = AccelSandSoft,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                WeText(
                    text = if (zh) "维科办公账号" else "WEPO Office account",
                    style = WeTheme.type.headline,
                    color = colors.ink,
                )
                Spacer(Modifier.height(1.dp))
                WeText(
                    text = listOf(user.name, normalizeCnPhone(user.phone).takeIf { it.isNotBlank() }?.let { maskPhone(it) }.orEmpty())
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                        .ifBlank { if (zh) "当前已登录的 OA 身份" else "Current OA identity" },
                    style = WeTheme.type.caption1,
                    color = colors.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        WeText(
            text = if (zh) "无需再输入全球加速账号密码。授权后将使用当前维科办公身份登录 WEPO 全球加速。"
            else "No separate acceleration password needed. Your WEPO identity is used to sign in to WEPO GLOBAL.",
            style = WeTheme.type.footnote.copy(lineHeight = 19.sp),
            color = colors.ink2,
        )
        Spacer(Modifier.height(14.dp))
        WeButton(
            text = if (busy) (if (zh) "正在授权登录…" else "Authorizing…") else (if (zh) "通过维科办公一键登录" else "Continue with WEPO account"),
            onClick = onLoginClick,
            enabled = !busy,
            variant = WeButtonVariant.Primary,
            modifier = Modifier.fillMaxWidth().height(48.dp),
        )
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            WeText(
                text = error,
                style = WeTheme.type.footnote.copy(lineHeight = 18.sp),
                color = colors.danger,
            )
        }
        Spacer(Modifier.height(12.dp))
        WeText(
            text = if (zh) "授权仅用于核对或开通对应的加速账号，不会向全球加速提供 OA 登录密码。"
            else "Authorization is only used to match or create your acceleration account and never shares your OA password.",
            style = WeTheme.type.caption2.copy(lineHeight = 16.sp),
            color = colors.ink3,
        )
    }
}

private fun maskPhone(phone: String): String =
    if (phone.length == 11) "${phone.take(3)}****${phone.takeLast(4)}" else phone

@Composable
private fun AccelHeroCard(
    account: AccelAccount,
    fallbackName: String,
    connected: Boolean,
    accelMode: String,
    accelEnabled: Boolean,
    zh: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF234738), Color(0xFF0E2119))))
            .drawBehind {
                drawCircle(
                    color = AccelSand.copy(alpha = 0.10f),
                    radius = size.width * 0.52f,
                    center = Offset(size.width * 0.92f, size.height * 0.04f),
                    style = Stroke(width = 1.2.dp.toPx()),
                )
                drawCircle(
                    color = AccelSand.copy(alpha = 0.06f),
                    radius = size.width * 0.74f,
                    center = Offset(size.width * 0.92f, size.height * 0.04f),
                    style = Stroke(width = 1.2.dp.toPx()),
                )
            }
            .padding(16.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .border(1.dp, AccelSand.copy(alpha = 0.30f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    WeText(
                        text = "W",
                        style = WeTheme.type.title3.copy(fontWeight = FontWeight.Bold),
                        color = AccelSandSoft,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    WeText(
                        // 服务端昵称缺失或仅剩单字符时回退显示 OA 姓名，避免账户卡片出现“K”之类的残缺名字
                        text = account.displayName.trim().takeIf { it.length > 1 }
                            ?: fallbackName.ifBlank { if (zh) "WEPO 会员" else "WEPO member" },
                        style = WeTheme.type.headline,
                        color = Color(0xFFF4F7F2),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(1.dp))
                    WeText(
                        text = listOf(
                            account.phone.takeIf { it.isNotBlank() }?.let { maskPhone(it) }.orEmpty(),
                            account.position.ifBlank { "WEPO GLOBAL" },
                        ).filter { it.isNotBlank() }.joinToString(" · "),
                        style = WeTheme.type.caption1,
                        color = Color(0xFF9CC0DA).copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (connected) Color(0xFF1F5878) else Color.White.copy(alpha = 0.10f))
                        .border(1.dp, if (connected) AccelMint.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.14f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (connected) {
                        PulsingDot(color = AccelMint)
                        Spacer(Modifier.width(6.dp))
                    }
                    WeText(
                        text = if (connected) (if (zh) "已连接" else "Connected") else (if (zh) "未连接" else "Standby"),
                        style = WeTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold),
                        color = if (connected) Color(0xFFD9F7E7) else Color(0xFFC9DCEB),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            WeText(
                text = when {
                    !accelEnabled -> if (zh) "全球加速已关闭" else "Acceleration disabled"
                    connected -> if (zh) "安全专线已连接" else "Private line connected"
                    else -> if (zh) "尚未连接全球加速" else "Not connected"
                },
                style = WeTheme.type.title2,
                color = Color(0xFFF7F2E7),
            )
            Spacer(Modifier.height(3.dp))
            WeText(
                text = (if (zh) "当前线路 · " else "Route · ") + (AccelVpn.currentNode ?: if (zh) "WEPO 香港节点" else "Hong Kong Node") +
                    if (connected) (if (zh) " · 流量正在加密传输" else " · traffic encrypted") else "",
                style = WeTheme.type.caption1,
                color = Color(0xFFA9C4B6),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroMetric(if (zh) "套餐" else "Plan", account.planName.ifBlank { account.plan.ifBlank { "WEPO GLOBAL" } }, Modifier.weight(1f))
                HeroMetric(if (zh) "到期" else "Expiry", if (account.longTerm) (if (zh) "长期有效" else "Lifetime") else formatExpiry(account.expiresAt, zh), Modifier.weight(1f))
                HeroMetric(if (zh) "状态" else "Status", if (account.active) (if (zh) "正常" else "Active") else (if (zh) "已停用" else "Disabled"), Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HeroMetric(if (zh) "限速" else "Speed", formatBandwidth(account.bandwidthKbps, zh), Modifier.weight(1f))
                HeroMetric(if (zh) "流量" else "Traffic", if (account.unlimitedTraffic) (if (zh) "不限流量" else "Unlimited") else formatTraffic(account.trafficLimit), Modifier.weight(1f))
                HeroMetric(if (zh) "模式" else "Mode", if (accelMode == "global") (if (zh) "全局" else "Global") else (if (zh) "规则" else "Rule"), Modifier.weight(1f))
            }

            if (!accelEnabled) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x33FF8A7A))
                        .border(1.dp, Color(0x66FF8A7A), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeIcon(WeIcons.Info, contentDescription = null, size = 15.dp, tint = Color(0xFFFFC7BD))
                    Spacer(Modifier.width(7.dp))
                    WeText(
                        text = if (zh) "管理员已关闭此账号的全球加速功能，暂时无法开启。"
                        else "Acceleration has been disabled for this account by an administrator.",
                        style = WeTheme.type.caption1,
                        color = Color(0xFFFFD9D2),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        WeText(
            text = label,
            style = WeTheme.type.caption2,
            color = Color(0xFF9CC0DA).copy(alpha = 0.86f),
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        WeText(
            text = value,
            style = WeTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
            color = Color(0xFFF4F7F2),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PulsingDot(color: Color, size: Dp = 7.dp) {
    val reduce = WeTheme.motion.reduceMotion
    val transition = rememberInfiniteTransition(label = "accelPulse")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Reverse),
        label = "accelPulseAlpha",
    )
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = if (reduce) 1f else pulse)),
    )
}

@Composable
private fun AccelInfoRow(label: String, value: String, zh: Boolean, showDivider: Boolean = true) {
    val colors = WeTheme.colors
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WeText(
                text = label,
                style = WeTheme.type.subhead,
                color = colors.ink2,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            WeText(
                text = value,
                style = WeTheme.type.footnote.copy(fontWeight = FontWeight.Medium),
                color = colors.ink,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1.4f),
            )
        }
        if (showDivider) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.line.copy(alpha = 0.6f)),
            )
        }
    }
}

@Composable
private fun OaAuthorizationDialog(
    user: WeUser,
    busy: Boolean,
    zh: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onAuthorize: () -> Unit,
) {
    val colors = WeTheme.colors
    WeDialog(
        title = if (zh) "登录 WEPO 全球加速" else "Sign in to WEPO GLOBAL",
        message = if (zh) "全球加速申请获取以下账号信息，用于匹配或开通你的专属加速账号。"
        else "WEPO GLOBAL requests the following account details to match or create your acceleration account.",
        confirmText = if (busy) (if (zh) "正在登录…" else "Signing in…") else (if (zh) "同意并登录" else "Agree & sign in"),
        dismissText = if (zh) "拒绝" else "Decline",
        onConfirm = { if (!busy) onAuthorize() },
        onDismiss = { if (!busy) onDismiss() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(WeRadius.r10))
                .background(colors.surfaceSunken)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AuthProfileRow(if (zh) "姓名" else "Name", user.name.ifBlank { if (zh) "未填写" else "Not set" })
            AuthProfileRow(if (zh) "手机号" else "Phone", normalizeCnPhone(user.phone).ifBlank { if (zh) "未绑定" else "Not bound" })
            AuthProfileRow(if (zh) "职务" else "Title", user.title.orEmpty().ifBlank { if (zh) "未填写" else "Not set" })
        }
        Spacer(Modifier.height(10.dp))
        WeText(
            text = if (zh) {
                "• 用于识别已有加速账号；没有账号时按相同信息开通\n" +
                    "• 用于显示姓名、职务及账号状态，不会提供 OA 密码\n" +
                    "• 登录和连接加速服务时，仍需按系统提示授权 VPN"
            } else {
                "• Used to match an existing acceleration account or create one\n" +
                    "• Used to display name, title and account status; OA password is never shared\n" +
                    "• VPN permission is still required from the system to connect"
            },
            style = WeTheme.type.footnote.copy(lineHeight = 19.sp),
            color = colors.ink2,
        )
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            WeText(text = error, style = WeTheme.type.footnote, color = colors.danger)
        }
    }
}

@Composable
private fun AuthProfileRow(label: String, value: String) {
    val colors = WeTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        WeText(
            text = label,
            style = WeTheme.type.footnote,
            color = colors.ink2,
            modifier = Modifier.width(58.dp),
        )
        WeText(
            text = value,
            style = WeTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

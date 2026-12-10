package com.wepo.oa.ui

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wepo.oa.data.AccelConfig
import com.wepo.oa.data.AccelVpn
import com.wepo.oa.data.AppState
import com.wepo.oa.data.User
import com.wepo.oa.data.normalizedCnPhone
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import kotlinx.coroutines.launch

@Composable
fun AccelScreen(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val account = state.accelAccount
    var busy by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf(AccelVpn.isRunning) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmLogout by remember { mutableStateOf(false) }
    var showOaAuthorization by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (state.session.accelToken.isNotBlank()) {
            state.refreshAccel()
            AccelVpn.loadNodes(state.accelApi, state.session.accelToken)
        }
    }

    fun connectVpn() {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            val result = AccelVpn.connect(
                context,
                state.accelApi,
                state.session.accelToken,
                state.accelMode
            )
            result.onSuccess {
                connected = true
                message = "全球加速已连接"
                state.toast("全球加速已连接")
            }.onFailure {
                connected = false
                message = it.message ?: "连接失败"
                state.toast(message!!)
            }
            busy = false
        }
    }

    val vpnPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) connectVpn() else state.toast("需要授权 VPN 才能开启全球加速")
    }
    val accelScroll = rememberPersistentScrollState("accel")

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "全球加速",
            subtitle = "WEPO GLOBAL · 安全专线",
            actions = { SmallAction("刷新") { scope.launch { state.refreshAccel() } } }
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(accelScroll)
                .padding(18.dp)
                .padding(bottom = com.wepo.oa.LocalDockInset.current)
        ) {
            if (account == null || state.session.accelToken.isBlank()) {
                OaLoginCard(
                    user = state.me,
                    error = state.accelError,
                    busy = busy || state.accelBusy,
                    onLoginClick = {
                        val phone = normalizedCnPhone(state.me?.phone)
                        if (phone.matches(Regex("^1[3-9]\\d{9}$"))) {
                            showOaAuthorization = true
                        } else {
                            state.toast("当前 OA 账号未绑定有效手机号，请先在个人资料中绑定")
                        }
                    }
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "首次授权时将按 OA 绑定手机号核对全球加速账号；未开通的号码会自动创建。",
                    fontSize = 10.sp,
                    color = Faint,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            } else {
                PanelBox {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.size(46.dp).background(if (connected) Acid else Paper2),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("W", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Ink)
                            }
                            Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(account.displayName.ifBlank { "WEPO 会员" }, fontSize = 16.sp, fontWeight = FontWeight.Black, color = Ink)
                                Text(
                                    "${account.phone.ifBlank { state.session.accelPhone }} · ${account.position.ifBlank { "WEPO GLOBAL" }}",
                                    fontSize = 10.sp,
                                    color = Muted
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (connected) {
                                    PulsingDot(size = 7.dp, modifier = Modifier.padding(end = 6.dp))
                                }
                                Badge(if (connected) "已连接" else "未连接", tone = if (connected) Acid else Paper2)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AccelMetric("套餐", account.planName.ifBlank { account.plan.ifBlank { "WEPO GLOBAL" } }, Modifier.weight(1f))
                            AccelMetric("到期", if (account.longTerm) "长期有效" else formatExpiry(account.expiresAt), Modifier.weight(1f))
                            AccelMetric("状态", if (account.active) "正常" else "已停用", Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AccelMetric("限速", if (account.unlimitedSpeed) "不限速" else formatBandwidth(account.bandwidthKbps), Modifier.weight(1f))
                            AccelMetric("流量", if (account.unlimitedTraffic) "不限流量" else formatTraffic(account.trafficLimit), Modifier.weight(1f))
                            AccelMetric("模式", if (state.accelMode == "global") "全局" else "规则", Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("分流模式", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Muted)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Chip("规则模式", selected = state.accelMode != "global") {
                                state.changeAccelMode("rule")
                            }
                            Chip("全局模式", selected = state.accelMode == "global") {
                                state.changeAccelMode("global")
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (state.accelMode == "global") {
                                "全局模式：所有网站与应用流量都经过 WEPO 专线。"
                            } else {
                                "规则模式：国内网站直连，海外网站与应用走 WEPO 专线。"
                            },
                            fontSize = 9.sp,
                            color = Faint,
                            lineHeight = 14.sp
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("接入节点", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Muted)
                        Spacer(Modifier.height(6.dp))
                        val nodeOptions = AccelVpn.availableNodes
                        if (nodeOptions.isEmpty()) {
                            Text(
                                "连接后自动识别可用节点",
                                fontSize = 9.sp,
                                color = Faint,
                                lineHeight = 14.sp
                            )
                        } else {
                            Column {
                                nodeOptions.forEach { node ->
                                    val selected = node == AccelVpn.currentNode
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 3.dp)
                                            .background(if (selected) Acid else Paper2)
                                            .pressClickable(pressScale = 0.98f) {
                                                scope.launch {
                                                    AccelVpn.setNode(node)
                                                        .onSuccess {
                                                            state.toast(
                                                                if (AccelVpn.isRunning) "已切换节点"
                                                                else "已选择节点，连接后生效"
                                                            )
                                                        }
                                                        .onFailure { state.toast(it.message ?: "节点切换失败") }
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .background(if (selected) Ink else Faint)
                                        )
                                        Text(
                                            node,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Ink,
                                            modifier = Modifier.padding(start = 9.dp).weight(1f)
                                        )
                                        if (selected) {
                                            Text("当前", fontSize = 9.sp, color = Ink)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "手动选择日本或香港节点，切换立即生效，不叠加带宽。",
                                fontSize = 9.sp,
                                color = Faint,
                                lineHeight = 14.sp
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("流量", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Muted)
                        Spacer(Modifier.height(6.dp))
                        if (account.unlimitedTraffic) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .background(Acid)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "不限流量 · 已用 ${formatTraffic(account.trafficUsed)}",
                                fontSize = 10.sp,
                                color = Muted
                            )
                        } else {
                            TrafficBar(used = account.trafficUsed, limit = account.trafficLimit)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "已用 ${formatTraffic(account.trafficUsed)} · 剩余 ${formatTraffic(account.trafficRemaining)} · 总量 ${formatTraffic(account.trafficLimit)}",
                                fontSize = 10.sp,
                                color = Muted
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton(
                            when {
                                busy -> "正在连接…"
                                connected -> "断开全球加速"
                                else -> "开启全球加速"
                            },
                            enabled = !busy
                        ) {
                            if (connected) {
                                AccelVpn.stop()
                                connected = false
                                message = "全球加速已断开"
                                state.toast("全球加速已断开")
                            } else {
                                val intent = VpnService.prepare(context)
                                if (intent != null) vpnPermission.launch(intent) else connectVpn()
                            }
                        }
                        if (connected) {
                            GhostButton("手动恢复连接", modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                val service = com.wepo.oa.data.AccelVpn.serviceForRecovery()
                                if (service != null) {
                                    service.manualRestart()
                                    message = "已发起恢复，若授权失效请关闭后重新连接"
                                } else {
                                    connected = false
                                    message = "加速服务未运行，请重新开启"
                                }
                            }
                        }
                        if (message != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(message!!, fontSize = 10.sp, color = if (connected) Muted else Danger)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                SectionLabel("专线信息")
                val nodeNames = AccelVpn.availableNodes
                AccelInfoRow(
                    "线路组",
                    when {
                        nodeNames.size > 1 -> "WEPO 智能专线 · 双节点"
                        nodeNames.size == 1 -> "WEPO 智能专线 · 单节点"
                        else -> "WEPO 智能专线 · 手动选择"
                    }
                )
                AccelInfoRow(
                    "接入节点",
                    if (nodeNames.isEmpty()) "连接后自动识别" else nodeNames.joinToString(" / ")
                )
                AccelInfoRow("调度策略", "手动选择 · 独立线路 · 不叠加带宽")
                AccelInfoRow("协议", "VLESS + Vision · REALITY · system 栈")
                AccelInfoRow(
                    "分流",
                    if (state.accelMode == "global") "全局模式 · 全部流量走专线" else "规则模式 · 国内直连 · 海外代理"
                )
                Spacer(Modifier.height(14.dp))
                GhostButton("退出全球加速账号") { confirmLogout = true }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showOaAuthorization) {
        OaAuthorizationDialog(
            user = state.me,
            busy = busy || state.accelBusy,
            onDismiss = {
                if (!busy && !state.accelBusy) {
                    showOaAuthorization = false
                    state.accelError = null
                }
            },
            onAuthorize = {
                if (busy || state.accelBusy) return@OaAuthorizationDialog
                busy = true
                message = null
                scope.launch {
                    val result = state.accelLoginWithOa()
                    if (result.isSuccess) {
                        showOaAuthorization = false
                        state.toast("已授权登录全球加速")
                    } else {
                        state.toast(result.exceptionOrNull()?.message ?: "授权登录失败")
                    }
                    busy = false
                }
            }
        )
    }

    if (confirmLogout) {
        ConfirmDialog(
            title = "退出加速账号",
            message = "退出后将断开全球加速并清除本机加速登录信息，需要重新登录。确定退出？",
            confirmText = "退出账号",
            danger = true,
            onConfirm = {
                AccelVpn.stop()
                connected = false
                state.accelLogout()
                confirmLogout = false
            },
            onDismiss = { confirmLogout = false }
        )
    }
}

@Composable
private fun OaLoginCard(
    user: User?,
    error: String?,
    busy: Boolean,
    onLoginClick: () -> Unit
) {
    PanelBox {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(48.dp).background(Acid),
                    contentAlignment = Alignment.Center
                ) {
                    Text("W", fontSize = 23.sp, fontWeight = FontWeight.Black, color = Ink)
                }
                Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                    Text("维科办公账号", fontSize = 16.sp, fontWeight = FontWeight.Black, color = Ink)
                    Text(
                        user?.name?.takeIf { it.isNotBlank() } ?: "当前已登录的 OA 身份",
                        fontSize = 10.sp,
                        color = Muted
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "无需再输入全球加速账号密码。授权后将使用当前维科办公身份登录 WEPO 全球加速。",
                fontSize = 11.sp,
                color = Muted,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                if (busy) "正在授权登录…" else "通过维科办公一键登录",
                enabled = !busy,
                onClick = onLoginClick
            )
            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(error, fontSize = 11.sp, color = Danger, lineHeight = 17.sp)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "授权仅用于核对或开通对应的加速账号，不会向全球加速提供 OA 登录密码。",
                fontSize = 9.sp,
                color = Faint,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun OaAuthorizationDialog(
    user: User?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onAuthorize: () -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .wepoCard(radius = WepoRadiusLarge)
                .verticalScroll(rememberScrollState())
                .padding(22.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(42.dp).background(Acid),
                    contentAlignment = Alignment.Center
                ) {
                    Text("W", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Ink)
                }
                Column(modifier = Modifier.padding(start = 11.dp)) {
                    Text("维科办公", fontSize = 14.sp, fontWeight = FontWeight.Black, color = Ink)
                    Text("账号授权", fontSize = 10.sp, color = Muted)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("登录 WEPO 全球加速", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Ink)
            Text(
                "全球加速申请获取以下账号信息，用于匹配或开通你的专属加速账号。",
                fontSize = 12.sp,
                color = Muted,
                lineHeight = 20.sp,
                modifier = Modifier.padding(top = 7.dp)
            )
            Spacer(Modifier.height(16.dp))
            Column(modifier = Modifier.fillMaxWidth().background(Paper2).padding(14.dp)) {
                AuthorizationProfileRow("姓名", user?.name?.ifBlank { "未填写" } ?: "未获取")
                Spacer(Modifier.height(10.dp))
                AuthorizationProfileRow("手机号", normalizedCnPhone(user?.phone).ifBlank { "未绑定" })
                Spacer(Modifier.height(10.dp))
                AuthorizationProfileRow("职务", user?.title?.ifBlank { "未填写" } ?: "未填写")
            }
            Spacer(Modifier.height(13.dp))
            Text(
                "• 用于识别已有加速账号；没有账号时按相同信息开通\n" +
                    "• 用于显示姓名、职务及账号状态，不会提供 OA 密码\n" +
                    "• 登录和连接加速服务时，仍需按系统提示授权 VPN",
                fontSize = 10.sp,
                color = Muted,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostButton(
                    "拒绝",
                    modifier = Modifier.weight(1f).height(48.dp),
                    onClick = onDismiss
                )
                PrimaryButton(
                    if (busy) "正在登录…" else "同意并登录",
                    modifier = Modifier.weight(1f),
                    enabled = !busy,
                    onClick = onAuthorize
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "拒绝后不会登录或创建全球加速账号。",
                fontSize = 9.sp,
                color = Faint,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
private fun AuthorizationProfileRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 10.sp, color = Muted, modifier = Modifier.width(52.dp))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink)
    }
}

@Composable
private fun AccelInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 11.sp, color = Muted, modifier = Modifier.weight(1f))
        Text(value, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Ink)
    }
    Hairline()
}

@Composable
private fun AccelMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.background(Paper2).padding(10.dp)) {
        Text(label, fontSize = 9.sp, color = Muted, fontWeight = FontWeight.Bold)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1)
    }
}

@Composable
private fun TrafficBar(used: Long, limit: Long) {
    val ratio = if (limit > 0) (used.toFloat() / limit).coerceIn(0f, 1f) else 0f
    Box(modifier = Modifier.fillMaxWidth().height(8.dp).background(Paper2)) {
        Box(modifier = Modifier.fillMaxWidth(ratio).height(8.dp).background(Acid))
    }
}

private fun formatExpiry(raw: String): String {
    if (raw.isBlank()) return "—"
    val seconds = raw.toLongOrNull() ?: return raw.take(10)
    return runCatching {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
            .format(java.util.Date(seconds * 1000))
    }.getOrDefault(raw.take(10))
}

private fun formatBandwidth(kbps: Long): String {
    if (kbps <= 0) return "不限速"
    return if (kbps >= 1000) {
        String.format(java.util.Locale.CHINA, "%.1f Mbps", kbps / 1000.0)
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
    return if (index == 0) "${bytes} B" else String.format("%.1f %s", value, units[index])
}

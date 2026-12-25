package org.wepo2021.office.accelwidget

import android.content.Context
import android.content.Intent
import android.net.VpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.wepo2021.office.MainActivity
import org.wepo2021.office.WepoApplication
import org.wepo2021.office.core.net.str
import org.wepo2021.office.feature.accel.data.AccelApi
import org.wepo2021.office.feature.accel.data.AccelVpn
import org.wepo2021.office.feature.accel.ui.AnthemGate

/**
 * 控制中心磁贴 / 桌面卡片共用的一键加速入口：
 * 满足条件（已登录加速、条款已同意、当天时段已看完每日宣导、系统已授权 VPN）时直接连接；
 * 任一条件未满足时回到 App 的加速页，由页面继续完成宣导/条款/授权流程，绝不跳过每日宣导。
 */
object QuickAccel {

    sealed interface Outcome {
        data object Connected : Outcome
        data object Disconnected : Outcome
        /** 需要回到 App 处理（每日宣导、条款、VPN 授权、未登录等）。 */
        data class OpenApp(val link: String, val reason: String? = null) : Outcome
    }

    fun openApp(context: Context, link: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("deepLink", link)
        }
        runCatching { context.startActivity(intent) }
    }

    /** 一键切换全球加速；调用方需在主线程（或自行切到主线程）调用。 */
    suspend fun toggle(context: Context): Outcome {
        val app = context.applicationContext as? WepoApplication
            ?: return Outcome.OpenApp("accel-start")
        val container = app.container
        if (AccelVpn.isRunning) {
            withContext(Dispatchers.Main) { runCatching { AccelVpn.stop() } }
            return Outcome.Disconnected
        }
        val oaToken = container.session.token.value
        val accelToken = container.session.accelToken
        val userId = container.workspace.bootstrap.value.me?.id
            ?: container.session.user.value?.str("id")
            ?: container.e2e.meId
        if (oaToken.isNullOrBlank() || accelToken.isNullOrBlank() || userId.isBlank()) {
            return Outcome.OpenApp("accel-start")
        }
        // 每日宣导：上午/下午各需观看 15 秒，未观看时回 App 打开宣导弹窗，绝不在后台直接连
        if (!AnthemGate.watched(context, userId, AnthemGate.session())) {
            return Outcome.OpenApp("accel-start", "请先完成今日全球加速宣导")
        }
        val api = AccelApi(container.session.deviceId, container.appVersion)
        val enabled = withContext(Dispatchers.IO) { runCatching { api.accelState(accelToken) }.getOrNull() }
        if (enabled == false) return Outcome.OpenApp("accel", "全球加速已由管理员关闭")
        val terms = withContext(Dispatchers.IO) { runCatching { api.terms(accelToken) }.getOrNull() }
        if (terms != null && terms.required && !terms.accepted) {
            return Outcome.OpenApp("accel", "请先同意全球加速使用条款")
        }
        // VPN 尚未授权：必须回 App 拉起系统授权弹窗
        val prepare = runCatching { VpnService.prepare(context) }.getOrNull()
        if (prepare != null) return Outcome.OpenApp("accel-start")
        val mode = container.session.accelMode.ifBlank { "rule" }
        val result = AccelVpn.connect(context, api, accelToken, mode)
        return if (result.isSuccess) {
            Outcome.Connected
        } else {
            Outcome.OpenApp("accel", result.exceptionOrNull()?.message ?: "连接失败")
        }
    }

    /** 卡片上点击节点：已连接且有多个节点时直接切换到下一个节点；否则回 App 的加速页选择节点。 */
    suspend fun cycleNode(context: Context): Outcome {
        if (!AccelVpn.isRunning) return Outcome.OpenApp("accel")
        val nodes = AccelVpn.availableNodes
        if (nodes.size < 2) return Outcome.OpenApp("accel")
        val current = AccelVpn.currentNode ?: nodes.first()
        val index = nodes.indexOf(current).coerceAtLeast(-1)
        val next = nodes[(index + 1) % nodes.size]
        return AccelVpn.setNode(next).fold(
            onSuccess = { Outcome.Connected },
            onFailure = { Outcome.OpenApp("accel", it.message) },
        )
    }
}

package com.wepo.oa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wepo.oa.BuildConfig
import com.wepo.oa.data.AppState
import com.wepo.oa.data.NativeNotifications
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.util.isIgnoringBatteryOptimizations
import com.wepo.oa.util.openAutoStartSettings
import com.wepo.oa.util.openBatterySettings
import com.wepo.oa.util.requestIgnoreBatteryOptimizations

/**
 * 保活引导：首次安装或版本升级后自动提示一次；未完成项仍可随时在设置中查看。
 * 自启动无法通过 API 检测，以用户是否已前往设置为准。
 */
@Composable
fun KeepAliveGuide(state: AppState) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var canNotify by remember { mutableStateOf(NativeNotifications.canNotify(context)) }
    var battery by remember { mutableStateOf(isIgnoringBatteryOptimizations(context)) }
    var autoStart by remember { mutableStateOf(state.session.autoStartAcknowledged) }
    var visible by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canNotify = NativeNotifications.canNotify(context)
                battery = isIgnoringBatteryOptimizations(context)
                autoStart = state.session.autoStartAcknowledged
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val sync = state.syncForeground
    LaunchedEffect(state.boot) {
        if (state.boot != null &&
            state.session.keepAlivePromptVersion != BuildConfig.VERSION_CODE
        ) {
            visible = true
            state.session.keepAlivePromptVersion = BuildConfig.VERSION_CODE
            state.session.keepAliveGuideShown = true
        }
    }

    if (!visible) return

    Dialog(onDismissRequest = { visible = false }) {
        Column(modifier = Modifier.fillMaxWidth().background(Panel).padding(20.dp)) {
            Text("保持在线与提醒", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Ink)
            Spacer(Modifier.height(6.dp))
            Text(
                "为避免漏接消息、来电与 DING，建议开启以下选项。此提示每个版本仅自动出现一次，之后可在“我的 → 个人设置 → 体验”中随时调整。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = Muted
            )
            Spacer(Modifier.height(12.dp))
            KeepAliveRow(
                title = "通知权限",
                desc = if (canNotify) "已开启，可收到消息、来电与 DING 提醒" else "未开启，将收不到任何系统提醒",
                enabled = canNotify,
                action = "去开启"
            ) {
                NativeNotifications.openNotificationSettings(context)
            }
            KeepAliveRow(
                title = "忽略电池优化",
                desc = if (battery) "已允许后台运行" else "未允许，锁屏后可能断开连接",
                enabled = battery,
                action = "去设置"
            ) {
                if (!requestIgnoreBatteryOptimizations(context)) openBatterySettings(context)
            }
            KeepAliveRow(
                title = "前台同步通知",
                desc = if (sync) "已开启，持续通知并尽量维持连接" else "未开启，后台连接更容易被系统回收",
                enabled = sync,
                action = "开启"
            ) {
                state.setSyncForeground(true)
            }
            KeepAliveRow(
                title = "自启动 / 后台运行",
                desc = if (autoStart) "已前往系统设置" else "未设置，重启设备后可能收不到呼叫",
                enabled = autoStart,
                action = "去设置"
            ) {
                state.session.autoStartAcknowledged = true
                autoStart = true
                openAutoStartSettings(context)
            }
            Spacer(Modifier.height(14.dp))
            PrimaryButton(text = "我知道了") { visible = false }
        }
    }
}

@Composable
private fun KeepAliveRow(
    title: String,
    desc: String,
    enabled: Boolean,
    action: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(desc, fontSize = 11.sp, lineHeight = 16.sp, color = if (enabled) Muted else Danger)
        }
        if (enabled) {
            Text("已开启", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Muted)
        } else {
            Text(
                action,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Ink,
                modifier = Modifier
                    .border(1.dp, Line)
                    .pressClickable(pressScale = 0.96f) { onAction() }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

package org.wepo2021.office.feature.auth

import android.Manifest
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeOfficialLogo
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

private enum class GateAction {
    Runtime,
    NotificationSettings,
    Overlay,
    BackgroundPopup,
    Battery,
    ExactAlarm,
    FullScreenIntent,
    VendorAutoStart,
    InstallPackages,
    /** 打开应用信息/电池后台设置页（允许后台活动、无限制省电策略） */
    BackgroundSettings,
    /** 打开后台数据/流量节省设置页 */
    DataUsageSettings,
}

private data class GateItem(
    val key: String,
    val title: String,
    val reason: String,
    val granted: Boolean,
    val action: GateAction,
    val permissions: List<String> = emptyList(),
)

/**
 * 内部 OA 强制权限门禁：每次进入 App（冷启动与每次回到前台）都重新检测全部必要权限，
 * 缺失任意一项即展示本页并拦截所有交互；全部授予后自动进入应用。
 * 说明清楚每项权限与 DING、消息实时送达、全球加速不断线、考勤与通话的关系。
 */
@Composable
fun WePermissionGate(enabled: Boolean = true, content: @Composable () -> Unit = {}) {
    if (!enabled) {
        content()
        return
    }
    val context = LocalContext.current
    val zh = LocalStrings.current === ZhStrings
    val colors = WeTheme.colors
    var refresh by remember { mutableIntStateOf(0) }
    var deniedOnce by remember { mutableStateOf(setOf<String>()) }
    var autoStartDone by remember { mutableStateOf(GatePrefs.isAutoStartDone(context)) }
    var bgPopupDone by remember { mutableStateOf(GatePrefs.isBgPopupDone(context)) }
    var pendingKey by remember { mutableStateOf<String?>(null) }
    // 本次进入 App 已自动请求过的运行时权限 key，避免拒绝后死循环弹窗
    var autoTried by remember { mutableStateOf(setOf<String>()) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            // 每次进入 App（ON_START）/ 回到前台（ON_RESUME）都重新检测全部权限
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                autoStartDone = GatePrefs.isAutoStartDone(context)
                bgPopupDone = GatePrefs.isBgPopupDone(context)
                // 重新进入 App 时允许再次自动请求运行时权限
                if (event == Lifecycle.Event.ON_START) autoTried = emptySet()
                refresh++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val key = pendingKey
        if (key != null && (result.isEmpty() || result.values.any { !it })) {
            deniedOnce = deniedOnce + key
        }
        pendingKey = null
        refresh++
    }

    val items = remember(refresh, autoStartDone, bgPopupDone, zh) { buildGateItems(context, zh, autoStartDone, bgPopupDone) }
    val missing = items.filter { !it.granted }
    // 全部权限到位才允许渲染并进入应用内容；缺失任意一项时只渲染拦截页，应用内容完全不参与组合
    if (missing.isEmpty()) {
        content()
        return
    }

    fun openAppDetails() {
        launchSafely(
            context,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
        )
    }

    fun grant(item: GateItem) {
        when (item.action) {
            GateAction.Runtime -> {
                if (item.permissions.isEmpty()) {
                    openAppDetails()
                } else if (deniedOnce.contains(item.key)) {
                    openAppDetails()
                } else {
                    pendingKey = item.key
                    launcher.launch(item.permissions.toTypedArray())
                }
            }
            GateAction.NotificationSettings -> {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                } else {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                }
                launchSafely(context, intent, fallback = { openAppDetails() })
            }
            GateAction.Overlay -> {
                launchSafely(
                    context,
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
                    fallback = { openAppDetails() },
                )
            }
            GateAction.BackgroundPopup -> {
                GatePrefs.setBgPopupDone(context)
                bgPopupDone = true
                val intent = vendorBackgroundPopupIntent(context)
                if (intent != null) {
                    launchSafely(context, intent, fallback = { openAppDetails() })
                } else {
                    openAppDetails()
                }
                refresh++
            }
            GateAction.Battery -> {
                val direct = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${context.packageName}"),
                )
                launchSafely(
                    context,
                    direct,
                    fallback = {
                        launchSafely(
                            context,
                            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                            fallback = { openAppDetails() },
                        )
                    },
                )
            }
            GateAction.ExactAlarm -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    launchSafely(
                        context,
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
                        fallback = { openAppDetails() },
                    )
                } else {
                    openAppDetails()
                }
            }
            GateAction.FullScreenIntent -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    launchSafely(
                        context,
                        Intent(
                            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                            Uri.parse("package:${context.packageName}"),
                        ),
                        fallback = { openAppDetails() },
                    )
                } else {
                    openAppDetails()
                }
            }
            GateAction.InstallPackages -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    launchSafely(
                        context,
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}"),
                        ),
                        fallback = { openAppDetails() },
                    )
                } else {
                    openAppDetails()
                }
            }
            GateAction.VendorAutoStart -> {
                GatePrefs.setAutoStartDone(context)
                autoStartDone = true
                val intent = vendorAutoStartIntent(context)
                if (intent != null) {
                    launchSafely(context, intent, fallback = { openAppDetails() })
                } else {
                    openAppDetails()
                }
                refresh++
            }
            GateAction.BackgroundSettings -> {
                // 打开应用详情/电池设置：用户可将省电策略设为「无限制」并允许后台活动
                val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                launchSafely(context, batteryIntent, fallback = { openAppDetails() })
            }
            GateAction.DataUsageSettings -> {
                val dataIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.ACTION_DATA_USAGE_SETTINGS)
                } else {
                    Intent(Settings.ACTION_DATA_USAGE_SETTINGS)
                }
                launchSafely(context, dataIntent, fallback = { openAppDetails() })
            }
        }
    }

    // 每次进入/回到前台检测到运行时权限缺失时自动拉起系统授权请求；被拒绝后不再重复弹窗，改为引导去应用设置手动开启
    LaunchedEffect(pendingKey, missing.map { it.key }, deniedOnce) {
        if (pendingKey != null) return@LaunchedEffect
        val target = missing.firstOrNull {
            it.action == GateAction.Runtime && it.permissions.isNotEmpty() &&
                !deniedOnce.contains(it.key) && it.key !in autoTried
        } ?: return@LaunchedEffect
        autoTried = autoTried + target.key
        grant(target)
    }

    BackHandler(enabled = true) { }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 150.dp),
        ) {
            // 顶部品牌行 + 重新检测
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeOfficialLogo(size = 38.dp)
                Spacer(Modifier.width(9.dp))
                Column {
                    WeText(
                        text = if (zh) "维科办公" else "WEPO Office",
                        style = WeTheme.type.headline,
                        color = colors.headerInk,
                    )
                    WeText(
                        text = "WEPO · INTERNAL OA",
                        style = WeTheme.type.caption2.copy(letterSpacing = 2.2.sp),
                        color = colors.headerInk.copy(alpha = 0.55f),
                    )
                }
                Spacer(Modifier.weight(1f))
                WeText(
                    text = if (zh) "重新检测" else "Recheck",
                    style = WeTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.header,
                    modifier = Modifier
                        .clip(RoundedCornerShape(WeRadius.r8))
                        .background(colors.accentSoft)
                        .pressable(onClick = { refresh++ }, scaleDown = 0.94f)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
            Spacer(Modifier.height(18.dp))
            WeText(
                text = if (zh) "开启全部权限\n保障消息与加速不掉线" else "Enable all permissions\nKeep messages & VPN alive",
                style = WeTheme.type.title1.copy(fontSize = 24.sp, lineHeight = 31.sp),
                color = colors.headerInk,
            )
            Spacer(Modifier.height(8.dp))
            WeText(
                text = if (zh) {
                    "维科办公是内部 OA 系统，依靠后台常驻连接实时接收 DING、消息与全球加速隧道。请一次性授予以下全部权限，未完成将无法进入应用。"
                } else {
                    "WEPO Office is an internal OA app that relies on a persistent background connection for DING, messages and the VPN tunnel. Grant every permission below to continue."
                },
                style = WeTheme.type.subhead,
                color = colors.headerInk.copy(alpha = 0.78f),
            )

            Spacer(Modifier.height(16.dp))
            // 为什么必须全部开启
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r16))
                    .background(Brush.verticalGradient(listOf(colors.header, colors.canvas)))
                    .border(1.dp, colors.sand.copy(alpha = 0.28f), RoundedCornerShape(WeRadius.r16))
                    .padding(16.dp),
            ) {
                WeText(
                    text = if (zh) "为什么必须全部开启" else "Why all permissions are required",
                    style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.headerInk,
                )
                Spacer(Modifier.height(10.dp))
                val why = if (zh) listOf(
                    Triple(WeIcons.Ding, "DING 强提醒", "锁屏/息屏时全屏弹出 + 语音播报 + 强振动，必须开启通知、全屏提醒、悬浮窗、后台弹出界面与振动"),
                    Triple(WeIcons.Bell, "消息实时送达", "通知权限 + 悬浮通知 + 后台常驻，锁屏、桌面或其他应用上也能第一时间看到新消息"),
                    Triple(WeIcons.Globe, "深度后台保活（全球加速不断线）", "前台服务 + 电池优化白名单 + 允许后台活动/后台运行不受限 + 自启动与关联启动 + 精确闹钟守护 + 后台数据不受限，息屏、锁屏、切后台后 DING、消息与 VPN 隧道仍保持在线"),
                    Triple(WeIcons.Shield, "业务功能完整可用", "考勤与后台远程定位（定位 + 后台定位「始终允许」）、通话与语音消息的相机麦克风、发送图片视频与云盘文件都需要对应权限；后台弹出界面用于在后台弹出 DING 与音视频来电接听界面"),
                ) else listOf(
                    Triple(WeIcons.Ding, "DING critical alerts", "Full-screen popup, voice readout and strong vibration on the lock screen: notifications, full-screen alerts, overlay, background pop-up and vibration are all required"),
                    Triple(WeIcons.Bell, "Real-time messages", "Notifications + floating banners + background service so new messages reach you on the lock screen, home screen and above other apps"),
                    Triple(WeIcons.Globe, "Deep background keep-alive", "Foreground service + battery whitelist + unrestricted background activity + auto-start/associated start + exact alarm watchdog + unrestricted background data keep DING, messages and the VPN alive when the screen is off"),
                    Triple(WeIcons.Shield, "Complete business features", "Clock-in and background remote location (location + Allow all the time), camera & microphone for calls and voice messages, photos/videos and cloud drive files; background pop-up shows DING and incoming-call UI from the background"),
                )
                why.forEach { (icon, title, desc) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            WeIcon(icon, contentDescription = null, size = 14.dp, tint = colors.sand)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            WeText(
                                text = title,
                                style = WeTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.headerInk,
                            )
                            WeText(
                                text = desc,
                                style = WeTheme.type.caption1,
                                color = colors.headerInk.copy(alpha = 0.74f),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            WeText(
                text = if (zh) {
                    "权限清单 · ${items.count { it.granted }}/${items.size} 已开启"
                } else {
                    "Permissions · ${items.count { it.granted }}/${items.size} enabled"
                },
                style = WeTheme.type.caption1.copy(letterSpacing = 1.2.sp),
                color = colors.headerInk.copy(alpha = 0.72f),
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
            )
            items.forEach { item ->
                GatePermissionRow(
                    item = item,
                    zh = zh,
                    deniedOnce = deniedOnce.contains(item.key),
                    onGrant = { grant(item) },
                )
                Spacer(Modifier.height(8.dp))
            }

            // 多任务锁定 / 后台加锁引导：各品牌 ROM 清理后台前会检查「最近任务是否锁定」
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r16))
                    .background(colors.header.copy(alpha = 0.92f))
                    .border(1.dp, colors.sand.copy(alpha = 0.30f), RoundedCornerShape(WeRadius.r16))
                    .padding(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(WeIcons.Shield, contentDescription = null, size = 14.dp, tint = colors.sand)
                    }
                    Spacer(Modifier.width(9.dp))
                    WeText(
                        text = if (zh) "多任务锁定 · 后台加锁（强烈建议）" else "Lock the app in Recents (strongly recommended)",
                        style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.headerInk,
                    )
                }
                Spacer(Modifier.height(8.dp))
                WeText(
                    text = if (zh) {
                        "1. 打开系统「最近任务 / 多任务」界面，找到「维科办公」卡片；\n" +
                            "2. 按住卡片向下拉，或长按卡片选择「锁定 / 加锁」（卡片右上角出现锁图标）；\n" +
                            "3. 在系统设置中允许「自启动 / 关联启动 / 后台无限制」。\n\n" +
                            "小米：自启动 + 省电策略「无限制」+ 多任务下拉加锁；\n" +
                            "华为 / 荣耀：应用启动管理改为「手动管理」并全部开启；\n" +
                            "OPPO / vivo / 一加：允许自启动 + 后台高耗电 + 最近任务锁定；\n" +
                            "三星：电池设为「不受限制」+ 最近任务锁定。\n\n" +
                            "锁定后点击「一键清理」或划掉后台都不会结束维科办公，常驻通知栏也会持续显示「正在后台运行」。"
                    } else {
                        "1. Open Recents and find the WEPO Office card.\n" +
                            "2. Pull the card down or long-press it and choose Lock.\n" +
                            "3. Allow Auto-start / background activity in system settings.\n\n" +
                            "Once locked, clearing background apps will not kill WEPO Office."
                    },
                    style = WeTheme.type.caption1,
                    color = colors.headerInk.copy(alpha = 0.84f),
                )
            }
            Spacer(Modifier.height(18.dp))
        }

        // 底部固定操作区
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(colors.canvas.copy(alpha = 0.86f), colors.canvas)))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.sand)
                    .pressable(onClick = { missing.firstOrNull()?.let { grant(it) } }, scaleDown = 0.97f),
                contentAlignment = Alignment.Center,
            ) {
                WeText(
                    text = if (zh) "一键授权（剩余 ${missing.size} 项）" else "Grant all (${missing.size} left)",
                    style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.ink,
                )
            }
            Spacer(Modifier.height(8.dp))
            WeText(
                text = if (zh) {
                    "完成全部授权后自动进入维科办公；缺少任何一项都会影响 DING 与连接稳定性。"
                } else {
                    "You'll enter WEPO Office automatically once everything is granted."
                },
                style = WeTheme.type.caption1,
                color = colors.headerInk.copy(alpha = 0.64f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun GatePermissionRow(
    item: GateItem,
    zh: Boolean,
    deniedOnce: Boolean,
    onGrant: () -> Unit,
) {
    val colors = WeTheme.colors
    val shape = RoundedCornerShape(WeRadius.r12)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(
                width = 1.dp,
                color = if (item.granted) colors.sand.copy(alpha = 0.45f) else colors.sand.copy(alpha = 0.9f),
                shape = shape,
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (item.granted) colors.accentSoft else colors.surfaceSunken),
            contentAlignment = Alignment.Center,
        ) {
            WeIcon(
                icon = gateIcon(item.key),
                contentDescription = null,
                size = 17.dp,
                tint = if (item.granted) colors.accent else colors.ink2,
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeText(
                    text = item.title,
                    style = WeTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.ink,
                )
                if (item.granted) {
                    Spacer(Modifier.width(5.dp))
                    WeIcon(WeIcons.Check, contentDescription = null, size = 13.dp, tint = colors.accent)
                }
            }
            Spacer(Modifier.height(2.dp))
            WeText(
                text = item.reason,
                style = WeTheme.type.caption1,
                color = colors.ink3,
            )
            if (!item.granted && deniedOnce) {
                Spacer(Modifier.height(2.dp))
                WeText(
                    text = if (zh) "系统未再弹窗，点击将打开应用设置手动开启" else "System won't ask again; opens app settings",
                    style = WeTheme.type.caption2,
                    color = colors.danger,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        if (item.granted) {
            WeText(
                text = if (zh) "已开启" else "On",
                style = WeTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold),
                color = colors.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(WeRadius.r8))
                    .background(colors.accentSoft)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            )
        } else {
            WeText(
                text = if (zh) "去授权" else "Allow",
                style = WeTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold),
                color = colors.headerInk,
                modifier = Modifier
                    .clip(RoundedCornerShape(WeRadius.r10))
                    .background(colors.header)
                    .pressable(onClick = onGrant, scaleDown = 0.93f)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun gateIcon(key: String) = when (key) {
    "notifications" -> WeIcons.Bell
    "fullscreen" -> WeIcons.Ding
    "overlay" -> WeIcons.Chat
    "bgpopup" -> WeIcons.Expand
    "background" -> WeIcons.Shield
    "battery" -> WeIcons.Shield
    "exact" -> WeIcons.Clock
    "autostart" -> WeIcons.Refresh
    "bgdata" -> WeIcons.Globe
    "install" -> WeIcons.Download
    "location", "bglocation" -> WeIcons.Location
    "camera" -> WeIcons.Camera
    "mic" -> WeIcons.Horn
    "media" -> WeIcons.Image
    else -> WeIcons.Info
}

private object GatePrefs {
    private const val NAME = "wepo_permission_gate"
    private const val KEY_AUTOSTART = "autostart_done"
    private const val KEY_BG_POPUP = "bg_popup_done"

    fun isAutoStartDone(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTOSTART, false)

    fun setAutoStartDone(context: Context) {
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTOSTART, true).apply()
    }

    fun isBgPopupDone(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_BG_POPUP, false)

    fun setBgPopupDone(context: Context) {
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_BG_POPUP, true).apply()
    }
}

private fun buildGateItems(
    context: Context,
    zh: Boolean,
    autoStartDone: Boolean,
    bgPopupDone: Boolean,
): List<GateItem> {
    val result = mutableListOf<GateItem>()

    // 1. 通知权限（运行时权限 + 全局通知开关 + 四个渠道未被关闭）
    val notificationRuntimeMissing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    val notificationsGranted = !notificationRuntimeMissing &&
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        !notificationChannelsBlocked(context)
    result += GateItem(
        key = "notifications",
        title = if (zh) "通知权限" else "Notifications",
        reason = if (zh) "接收消息、DING 与来电提醒；关闭后后台与锁屏都不会提醒" else "Messages, DING and incoming calls; nothing alerts you if off",
        granted = notificationsGranted,
        action = if (notificationRuntimeMissing) GateAction.Runtime else GateAction.NotificationSettings,
        permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            emptyList()
        },
    )

    // 2. DING 全屏强提醒（Android 14+ 需单独允许）
    val fullScreenGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() ?: true
    } else {
        true
    }
    result += GateItem(
        key = "fullscreen",
        title = if (zh) "DING 全屏强提醒" else "Full-screen alerts",
        reason = if (zh) "DING 在锁屏/息屏时全屏弹出并响铃，Android 14+ 需单独允许" else "DING pops up full-screen on the lock screen; required on Android 14+",
        granted = fullScreenGranted,
        action = GateAction.FullScreenIntent,
    )

    // 3. 悬浮窗（应用外悬浮消息横幅）
    val overlayGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        Settings.canDrawOverlays(context)
    } else {
        true
    }
    result += GateItem(
        key = "overlay",
        title = if (zh) "悬浮通知权限" else "Display over other apps",
        reason = if (zh) "在桌面或其他应用之上悬浮显示新消息与来电横幅，随时可见不漏消息" else "Floating banners above other apps so new messages and calls are always visible",
        granted = overlayGranted,
        action = GateAction.Overlay,
    )

    // 4. 电池优化白名单（防止后台被系统冻结）
    val batteryGranted = context.getSystemService(PowerManager::class.java)
        ?.isIgnoringBatteryOptimizations(context.packageName) ?: false
    result += GateItem(
        key = "battery",
        title = if (zh) "电池优化白名单" else "Ignore battery optimization",
        reason = if (zh) "加入后系统才不会冻结进程：DING 及时送达、消息不延迟、全球加速不断线" else "Prevents the system from freezing the app: timely DINGs, messages and an uninterrupted VPN",
        granted = batteryGranted,
        action = GateAction.Battery,
    )

    // 5. 精确闹钟（定时守护）
    val exactGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: true
    } else {
        true
    }
    result += GateItem(
        key = "exact",
        title = if (zh) "精确闹钟守护" else "Exact alarm watchdog",
        reason = if (zh) "每分钟定时唤醒检查连接，防止息屏后进程休眠导致 DING 延迟或全球加速掉线" else "Wakes the app regularly to keep DING and the VPN alive when the screen is off",
        granted = exactGranted,
        action = GateAction.ExactAlarm,
    )

    // 6. 安装应用权限（应用内更新下载完成后直接拉起系统安装器）
    val installGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.packageManager.canRequestPackageInstalls()
    } else {
        true
    }
    result += GateItem(
        key = "install",
        title = if (zh) "安装应用权限" else "Install apps",
        reason = if (zh) "允许本应用直接下载并安装新版本；强制更新时无需再跳转系统设置手动开启" else "Lets WEPO install downloaded updates directly without extra system steps",
        granted = installGranted,
        action = GateAction.InstallPackages,
    )

    // 7. 深度后台保活核心项：系统后台运行策略（允许后台活动 + AppOps 后台运行 + 自启动广播接收器）
    val bgUnrestricted = backgroundUnrestricted(context)
    result += GateItem(
        key = "background",
        title = if (zh) "后台运行不受限制" else "Unrestricted background activity",
        reason = if (zh) "系统「允许后台活动」与后台运行策略必须放开，否则息屏或切到后台后进程会被冻结，DING、消息与全球加速都会掉线" else "System background restriction must be off, otherwise the process is frozen when the screen is off and DING, messages and the VPN drop",
        granted = bgUnrestricted,
        action = GateAction.BackgroundSettings,
    )
    // 7.1 自启动 / 关联启动：能读厂商开关时按系统真实状态判定，否则以用户在本机厂商设置页确认开启为准；所有机型都强制检查
    val vendorAutoDetected = readVendorAutoStartFlag(context)
    val autoStartGranted = vendorAutoDetected ?: autoStartDone
    result += GateItem(
        key = "autostart",
        title = if (zh) "自启动 / 关联启动" else "Auto-start / background start",
        reason = if (zh) "开机、更新或被清理后允许自动拉起并恢复后台常驻连接；请在系统自启动管理中开启本应用的「自启动、关联启动、后台弹出」，并在最近任务中锁定本应用" else "Allows WEPO to restart after reboot, update or cleanup; enable Auto-start, Associated start and Background pop-up, and lock the app in Recents",
        granted = autoStartGranted,
        action = GateAction.VendorAutoStart,
    )
    if (vendorBackgroundPopupIntent(context) != null) {
        result += GateItem(
            key = "bgpopup",
            title = if (zh) "后台弹出界面" else "Pop up in background",
            reason = if (zh) "允许在后台直接弹出 DING 提醒与音视频来电接听界面；未开启时后台来电点「接听」可能无法拉起通话页" else "Lets DING alerts and the incoming-call answer UI pop up from the background; without it, answering a background call may not open the call screen",
            granted = bgPopupDone,
            action = GateAction.BackgroundPopup,
        )
    }
    // 7.2 后台数据不受限（流量节省模式下也要允许本应用后台联网，避免 WS 实时连接被掐断）
    val bgDataGranted = backgroundDataAllowed(context)
    result += GateItem(
        key = "bgdata",
        title = if (zh) "后台数据不受限" else "Unrestricted background data",
        reason = if (zh) "关闭流量节省对维科办公的后台限制，避免息屏后实时消息连接与全球加速被系统断开" else "Keep background data available under Data Saver so the realtime connection and VPN are not cut off when the screen is off",
        granted = bgDataGranted,
        action = GateAction.DataUsageSettings,
    )

    // 8. 业务运行时权限
    val locationPerms = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    result += GateItem(
        key = "location",
        title = if (zh) "定位权限" else "Location",
        reason = if (zh) "考勤打卡定位所需（仅打卡时使用）" else "Required for attendance clock-in (only used when clocking in)",
        granted = locationPerms.all { isGranted(context, it) },
        action = GateAction.Runtime,
        permissions = locationPerms,
    )
    // 8.1 后台定位（Android 10+ 需单独授予「始终允许」，用于后台远程定位上报）
    val bgLocationGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        isGranted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    } else {
        true
    }
    result += GateItem(
        key = "bglocation",
        title = if (zh) "后台定位权限" else "Background location",
        reason = if (zh) "管理员发起远程定位或应用在后台时仍需上报位置，请在定位权限中选择「始终允许」" else "Required to report location for remote locate requests while the app is in the background; choose Allow all the time",
        granted = bgLocationGranted,
        action = GateAction.Runtime,
        permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else {
            emptyList()
        },
    )
    result += GateItem(
        key = "camera",
        title = if (zh) "相机权限" else "Camera",
        reason = if (zh) "视频通话、拍摄照片与视频、更换头像背景" else "Video calls, taking photos/videos and changing your avatar or cover",
        granted = isGranted(context, Manifest.permission.CAMERA),
        action = GateAction.Runtime,
        permissions = listOf(Manifest.permission.CAMERA),
    )
    result += GateItem(
        key = "mic",
        title = if (zh) "麦克风权限" else "Microphone",
        reason = if (zh) "语音消息、语音/视频通话与会议发言" else "Voice messages, audio/video calls and meeting audio",
        granted = isGranted(context, Manifest.permission.RECORD_AUDIO),
        action = GateAction.Runtime,
        permissions = listOf(Manifest.permission.RECORD_AUDIO),
    )
    val mediaPerms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    } else {
        listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    result += GateItem(
        key = "media",
        title = if (zh) "照片与文件权限" else "Photos & files",
        reason = if (zh) "选择并发送图片/视频、云盘文件预览与保存到本地" else "Picking and sending photos/videos, previewing and saving cloud drive files",
        granted = mediaPerms.all { isGranted(context, it) },
        action = GateAction.Runtime,
        permissions = mediaPerms,
    )

    return result
}

private fun isGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/**
 * 深度后台保活检测：系统后台受限开关、AppOps 后台运行策略、开机自启动广播接收器状态，
 * 任意一项被限制都会导致息屏后进程被冻结或重启后无法自启。
 */
private fun backgroundUnrestricted(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val am = context.getSystemService(ActivityManager::class.java)
        if (am?.isBackgroundRestricted == true) return false
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        if (!appOpAllowed(context, "android:run_in_background")) return false
        if (!appOpAllowed(context, "android:run_any_in_background")) return false
    }
    // 开机自启/包替换广播接收器必须处于启用状态，否则重启或更新后无法自动拉起保活
    val boot = ComponentName(context, "org.wepo2021.office.service.WepoBootReceiver")
    val state = runCatching { context.packageManager.getComponentEnabledSetting(boot) }
        .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
    if (state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
        state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
        state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
    ) return false
    return true
}

private fun appOpAllowed(context: Context, op: String): Boolean {
    val ops = context.getSystemService(AppOpsManager::class.java) ?: return true
    val mode = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops.unsafeCheckOpNoThrow(op, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(op, Process.myUid(), context.packageName)
        }
    }.getOrDefault(AppOpsManager.MODE_ALLOWED)
    return mode == AppOpsManager.MODE_ALLOWED || mode == AppOpsManager.MODE_DEFAULT
}

/** 后台数据是否被流量节省限制（受限时后台 WebSocket/消息/加速连接会被系统阻断）。 */
private fun backgroundDataAllowed(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return true
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
    return cm.restrictBackgroundStatus != ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
}

/**
 * 尝试读取厂商自启动开关的真实状态：读得到时以系统值为准（用户关闭后下次进入会被重新拦截），
 * 读不到时返回 null，由用户在本机自启动设置页确认开启的记录兜底。
 */
private fun readVendorAutoStartFlag(context: Context): Boolean? {
    val m = Build.MANUFACTURER.orEmpty().lowercase()
    val keys = when {
        m.contains("xiaomi") || m.contains("redmi") -> listOf("miui_auto_start", "auto_start")
        m.contains("huawei") || m.contains("honor") -> listOf("hw_auto_start", "auto_start")
        m.contains("oppo") || m.contains("realme") || m.contains("oneplus") -> listOf("oppo_auto_start", "auto_start")
        m.contains("vivo") || m.contains("iqoo") -> listOf("vivo_auto_start", "auto_start")
        else -> return null
    }
    for (key in keys) {
        runCatching { Settings.Secure.getInt(context.contentResolver, key) }.getOrNull()?.let { return it == 1 }
        runCatching { Settings.System.getInt(context.contentResolver, key) }.getOrNull()?.let { return it == 1 }
    }
    return null
}

private fun notificationChannelsBlocked(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    return listOf("wepo.messages", "wepo.ding.v2", "wepo.notice.v2", "wepo.calls.v2").any { id ->
        manager.getNotificationChannel(id)?.importance == NotificationManager.IMPORTANCE_NONE
    }
}

/** 常见厂商自启动/后台管理页；没有匹配的机型返回 null（不强求该权限）。 */
private fun vendorAutoStartIntent(context: Context): Intent? {
    val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
    val components = when {
        manufacturer.contains("xiaomi") || manufacturer.contains("redmi") -> listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        )
        manufacturer.contains("huawei") || manufacturer.contains("honor") -> listOf(
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
        )
        manufacturer.contains("oppo") || manufacturer.contains("oneplus") || manufacturer.contains("realme") -> listOf(
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
        )
        manufacturer.contains("vivo") || manufacturer.contains("iqoo") -> listOf(
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
        )
        manufacturer.contains("meizu") -> listOf(
            ComponentName("com.meizu.safe", "com.meizu.safe.security.SHOW_APPSEC"),
        )
        manufacturer.contains("samsung") -> listOf(
            ComponentName("com.samsung.android.lool", "com.samsung.android.lool.activity.SmartManagerActivity"),
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
        )
        else -> emptyList()
    }
    val pm = context.packageManager
    val resolved = components.firstOrNull { component ->
        runCatching { pm.getActivityInfo(component, 0); true }.getOrDefault(false)
    } ?: return null
    return Intent().setComponent(resolved).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/**
 * 厂商「后台弹出界面 / 后台弹出界面」权限设置页：小米（MIUI/HyperOS）、OPPO/一加/realme（ColorOS）、vivo/iQOO。
 * 没有匹配机型或找不到设置页返回 null（此时不强制该项，避免误拦纯原生系统）。
 */
private fun vendorBackgroundPopupIntent(context: Context): Intent? {
    val brand = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
    val pkg = context.packageName
    val candidates = mutableListOf<Intent>()
    when {
        brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") -> {
            candidates += Intent()
                .setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity"))
                .putExtra("extra_pkgname", pkg)
            candidates += Intent()
                .setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.permissions.AppPermissionsEditorActivity"))
                .putExtra("extra_pkgname", pkg)
        }
        brand.contains("oppo") || brand.contains("realme") || brand.contains("oneplus") -> {
            candidates += Intent().setComponent(
                ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startfrombackground.StartfrombackgroundActivity"),
            )
            candidates += Intent().setComponent(
                ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startfrombackground.StartfrombackgroundActivity"),
            )
            candidates += Intent().setComponent(
                ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            )
        }
        brand.contains("vivo") || brand.contains("iqoo") -> {
            candidates += Intent().setComponent(
                ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            )
            candidates += Intent().setComponent(
                ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            )
        }
        else -> return null
    }
    val pm = context.packageManager
    val resolved = candidates.firstOrNull { intent ->
        val comp = intent.component ?: return@firstOrNull false
        runCatching { pm.getActivityInfo(comp, 0); true }.getOrDefault(false)
    } ?: return null
    return resolved.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

private fun launchSafely(context: Context, intent: Intent, fallback: (() -> Unit)? = null) {
    val ok = runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
    if (!ok) fallback?.invoke()
}

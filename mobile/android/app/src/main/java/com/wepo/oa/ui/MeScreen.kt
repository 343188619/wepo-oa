package com.wepo.oa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.wepo.oa.BuildConfig
import com.wepo.oa.data.AppState
import com.wepo.oa.data.SessionInfo
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Danger
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Line
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Panel
import com.wepo.oa.ui.theme.Paper
import com.wepo.oa.ui.theme.Paper2
import com.wepo.oa.util.fileSize
import com.wepo.oa.util.formatDateTime
import com.wepo.oa.util.relativeTime
import com.wepo.oa.util.roleLabel
import kotlinx.coroutines.launch

@Composable
fun MeScreen(state: AppState) {
    val boot = state.boot ?: return
    val me = boot.me
    val dockInset = com.wepo.oa.LocalDockInset.current
    val meListState = rememberPersistentLazyListState("me")
    val scope = rememberCoroutineScope()
    var confirmLogout by remember { mutableStateOf(false) }
    var showLegal by remember { mutableStateOf(false) }
    val unread = boot.notifications.count { !it.read }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(
            title = "我的",
            subtitle = "${boot.tenant.name} · ${me.employeeNo}",
            actions = { SmallAction("设置") { state.push("settings") } }
        )
        LazyColumn(
            state = meListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = dockInset)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Panel)
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(user = me, size = 62.dp, state = state, showOnline = true)
                    Column(modifier = Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(me.name, fontSize = 22.sp, fontWeight = FontWeight.Black, color = Ink, letterSpacing = (-0.4).sp)
                        Text("${me.title} · ${state.deptName(me.deptId)}", fontSize = 11.sp, color = Muted)
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Badge(roleLabel(me.role))
                            Badge(if (state.wsState == "online") "实时在线" else "离线", tone = if (state.wsState == "online") Acid else Paper2)
                        }
                    }
                    Text(
                        "资料",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                        modifier = Modifier.clickable { state.push("profile", me.id) }.padding(6.dp)
                    )
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MeStat("会话", "${boot.conversations.size}", Modifier.weight(1f)) { state.routes.clear(); state.tab = 0 }
                    MeStat("同事", "${boot.users.count { it.role != "bot" }}", Modifier.weight(1f)) { state.routes.clear(); state.tab = 1 }
                    MeStat("云盘", "${boot.drive.count { it.type == "file" }}", Modifier.weight(1f)) { state.routes.clear(); state.tab = 5 }
                }
            }
            item {
                MenuRow("通知中心", if (unread > 0) "$unread 条未读" else "暂无未读") { state.push("notifications") }
                MenuRow("我的资料", "${me.employeeNo} · ${state.deptName(me.deptId)}") { state.push("profile", me.id) }
                MenuRow("个人设置", "隐私、安全、更新与关于") { state.push("settings", "0") }
                if (me.role == "admin" || me.role == "exec") {
                    MenuRow("管理后台", "成员权限、审计日志、版本发布") { state.push("admin") }
                }
                MenuRow("检查更新", "当前 V${BuildConfig.VERSION_NAME}") {
                    scope.launch {
                        state.checkUpdate()
                        if (state.updateInfo == null) state.toast("已是最新版本")
                    }
                }
                MenuRow("用户协议与隐私政策", "用户协议、隐私政策、儿童政策") { showLegal = true }
                MenuRow("外观主题", themeLabel(state.themeMode)) { state.push("settings", "3") }
                MenuRow("官方服务器", state.session.server) {
                    state.info("官方服务器由安装包固定，暂不支持修改")
                }
                MenuRow("实时连接", when (state.wsState) {
                    "online" -> "已连接"
                    "connecting" -> "连接中"
                    else -> "已断开"
                }) { state.connectSocket() }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pressClickable(pressScale = 0.99f) { confirmLogout = true }
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Text("退出登录", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Danger)
                }
                Hairline()
                Spacer(Modifier.height(24.dp))
                Text(
                    "维科办公 · 维科生态协会（WEPO）",
                    fontSize = 9.sp,
                    color = Faint,
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
                Spacer(Modifier.height(30.dp))
            }
        }
    }

    if (showLegal) {
        LegalReaderDialog(onDismiss = { showLegal = false })
    }

    if (confirmLogout) {
        ConfirmDialog(
            title = "退出登录",
            message = "退出后将断开实时连接，本机登录状态会被清除，需要重新登录。确定退出？",
            confirmText = "退出登录",
            danger = true,
            onConfirm = {
                confirmLogout = false
                state.logout()
            },
            onDismiss = { confirmLogout = false }
        )
    }
}

@Composable
private fun MeStat(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier.background(Panel).pressClickable(pressScale = 0.96f) { onClick() }.padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Black, color = Ink)
        Text(label, fontSize = 10.sp, color = Muted)
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    busy: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !busy) { onChange(!checked) }
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 14.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text(desc, fontSize = 10.sp, lineHeight = 15.sp, color = Muted)
        }
        WepoSwitch(checked = checked, enabled = !busy, onChange = onChange)
    }
    Hairline(Line)
}

private fun themeLabel(mode: String): String = when (mode) {
    "light" -> "浅色"
    "dark" -> "深色"
    else -> "跟随系统"
}

@Composable
private fun MenuRow(title: String, desc: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressClickable(pressScale = 0.99f) { onClick() }
            .heightIn(min = 56.dp)
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Ink)
            if (desc.isNotBlank()) {
                Text(desc, fontSize = 10.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text("›", fontSize = 18.sp, color = Faint)
    }
    Hairline(Line)
}

@Composable
fun SettingsScreen(state: AppState, initialSection: Int = 0) {
    val boot = state.boot ?: return
    val scope = rememberCoroutineScope()
    val me = boot.me
    var sessions by remember { mutableStateOf<List<SessionInfo>>(emptyList()) }
    var sessionsLoading by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var confirmLogout by remember { mutableStateOf(false) }
    var revokeTarget by remember { mutableStateOf<SessionInfo?>(null) }
    var revokeBusy by remember { mutableStateOf(false) }
    var confirmClearCache by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var settingsSection by remember { mutableStateOf(initialSection.coerceIn(0, 3)) }
    // “外观主题”快捷入口只在本次进入时回顶一次；之后在分区之间切换仍恢复各自位置。
    var appearanceEntryPending by rememberSaveable { mutableStateOf(initialSection == 3) }
    val settingsListState = rememberPersistentLazyListState(
        "settings:$settingsSection",
        initialIndex = if (settingsSection == 3 && appearanceEntryPending) 0 else null
    )
    LaunchedEffect(settingsSection) {
        if (settingsSection == 3) appearanceEntryPending = false
    }
    var settingBusy by remember { mutableStateOf<String?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var batteryIgnoring by remember { mutableStateOf(com.wepo.oa.util.isIgnoringBatteryOptimizations(context)) }
    var dndAccessGranted by remember { mutableStateOf(com.wepo.oa.data.NativeNotifications.canBypassDnd(context)) }

    LaunchedEffect(Unit) {
        dndAccessGranted = com.wepo.oa.data.NativeNotifications.canBypassDnd(context)
    }

    LaunchedEffect(Unit) {
        if (!state.session.batteryGuideShown) {
            state.session.batteryGuideShown = true
        }
    }

    fun settingBoolean(key: String, default: Boolean): Boolean =
        (me.settings as? JsonObject)?.get(key)?.toString()?.removePrefix("\"")?.toBooleanStrictOrNull() ?: default

    fun saveSetting(key: String, value: Boolean) {
        if (settingBusy != null) return
        settingBusy = key
        val current = (me.settings as? JsonObject).orEmpty()
        val next = JsonObject(current + (key to JsonPrimitive(value)))
        scope.launch {
            state.updateProfile(settings = next)
                .onSuccess { state.toast("设置已保存") }
                .onFailure { state.toast(it.message ?: "设置保存失败") }
            settingBusy = null
        }
    }

    LaunchedEffect(Unit) {
        sessionsLoading = true
        runCatching { sessions = state.api.sessions().sessions }
        sessionsLoading = false
    }

    Column(modifier = Modifier.fillMaxSize().background(Paper)) {
        AppHeader(title = "设置", subtitle = "账号、安全与客户端", onBack = { state.pop() })
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("账号安全", "隐私", "通知", "体验").forEachIndexed { index, label ->
                Chip(label, selected = settingsSection == index) { settingsSection = index }
            }
        }
        LazyColumn(state = settingsListState, modifier = Modifier.fillMaxSize()) {
            if (settingsSection == 1) {
                item { SectionLabel("隐私设置", "仅影响当前账号") }
                item {
                    SettingToggleRow("向他人显示手机号", "关闭后，非管理员看到的手机号将脱敏", settingBoolean("phoneVisible", false), settingBusy != null) { saveSetting("phoneVisible", it) }
                    SettingToggleRow("允许被搜索", "关闭后，其他成员无法通过姓名或工号搜索到你", settingBoolean("searchable", true), settingBusy != null) { saveSetting("searchable", it) }
                    SettingToggleRow("显示在线状态", "在通讯录和成员资料中展示在线状态", settingBoolean("onlineStatus", true), settingBusy != null) { saveSetting("onlineStatus", it) }
                    SettingToggleRow("发送已读回执", "关闭后双方都看不到已读状态", settingBoolean("readReceipt", true), settingBusy != null) { saveSetting("readReceipt", it) }
                    SettingToggleRow("朋友圈默认公开", "关闭后新动态默认仅自己可见", settingBoolean("momentsScope", true), settingBusy != null) { saveSetting("momentsScope", it) }
                    SettingToggleRow("端到端加密", "文字消息使用设备密钥加密，仅收发双方可读", state.e2eEnabled, false) { state.setE2EEnabled(it) }
                }
            } else if (settingsSection == 2) {
                item { SectionLabel("通知偏好", "与网页版共用账号设置") }
                item {
                    SettingToggleRow("新消息通知", "单聊与群聊的新消息提醒", settingBoolean("noticeMessage", true), settingBusy != null) { saveSetting("noticeMessage", it) }
                    SettingToggleRow("审批与公文", "待你处理的审批、公文节点提醒", settingBoolean("noticeApproval", true), settingBusy != null) { saveSetting("noticeApproval", it) }
                    SettingToggleRow("公告与 DING", "全员公告、部门通知与催读", settingBoolean("noticeAnnouncement", true), settingBusy != null) { saveSetting("noticeAnnouncement", it) }
                    SettingToggleRow("免打扰时段", "22:00—08:00 仅保留 DING 电话提醒", settingBoolean("noticeDnd", false), settingBusy != null) { saveSetting("noticeDnd", it) }
                }
            } else if (settingsSection == 3) {
                item { SectionLabel("语言", "仅保存在本机，立即生效") }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Chip("简体中文", selected = state.languageCode == "zh") { state.selectLanguage("zh") }
                        Chip("English", selected = state.languageCode == "en") { state.selectLanguage("en") }
                    }
                }
                item { SectionLabel("外观", "仅保存在本机，立即生效") }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (mode, label) ->
                            Chip(label, selected = state.themeMode == mode, modifier = Modifier.weight(1f)) {
                                state.setThemeMode(mode)
                            }
                        }
                    }
                    SettingToggleRow("减少动态效果", "关闭列表错峰、按压缩放和页面滑动", settingBoolean("reduceMotion", false), settingBusy != null) { saveSetting("reduceMotion", it) }
                }
                item { SectionLabel("DING 强提醒", "最大警报音量、语音朗读两遍；不受应用内公告开关和免打扰时段限制") }
                item {
                    MenuRow(
                        "静音 / 勿扰覆盖权限",
                        if (dndAccessGranted) "已授权；仍建议保留通知权限并关闭系统静默" else "未授权；点此允许 DING 在勿扰和静音时提醒"
                    ) {
                        com.wepo.oa.data.NativeNotifications.openDndAccessSettings(context)
                    }
                    MenuRow("语音播报测试", "测试最大音量、在线语音和唤醒锁（播报两遍）") {
                        DingSpeech.speak(
                            context,
                            "你收到了来自维科生态协会测试部门的DING消息，请及时打开内部办公系统查看",
                            onUnavailable = {
                                state.scope.launch {
                                    state.error("在线语音暂不可用，请稍后重试或检查网络")
                                }
                            }
                        )
                    }
                }
                item { SectionLabel("后台值守", "保持实时连接并每 30 秒补拉遗漏通知；系统杀进程后仍可能延迟") }
                item {
                    SettingToggleRow("后台 DING 值守", "默认开启；显示持续同步通知，关闭后后台朗读可能延迟", state.syncForeground, false) { enabled ->
                        state.setSyncForeground(enabled)
                    }
                    MenuRow("系统通知设置", if (com.wepo.oa.data.NativeNotifications.canNotify(context)) "DING 独立渠道、消息、好友、审批与同步" else "通知权限未开启") {
                        com.wepo.oa.data.NativeNotifications.openNotificationSettings(context)
                    }
                    MenuRow(
                        "忽略电池优化",
                        if (batteryIgnoring) "已允许，仍可能受厂商后台策略限制" else "未允许；前往系统设置减少后台断连"
                    ) {
                        if (!com.wepo.oa.util.requestIgnoreBatteryOptimizations(context)) {
                            com.wepo.oa.util.openBatterySettings(context)
                        }
                        batteryIgnoring = com.wepo.oa.util.isIgnoringBatteryOptimizations(context)
                    }
                    MenuRow("后台 / 自启动指引", "前往厂商设置；不同品牌页面可能不同") {
                        com.wepo.oa.util.openAutoStartSettings(context)
                    }
                }
                item { SectionLabel("连接与更新") }
                item {
                    MenuRow("官方服务器（已锁定）", state.session.server) {
                        state.info("服务器地址由安装包固定，不可在应用内修改")
                    }
                    MenuRow("实时状态", when (state.wsState) {
                        "online" -> "WebSocket 已连接"
                        "connecting" -> "正在连接"
                        else -> "已断开，将自动退避重连"
                    }) { state.connectSocket(force = true) }
                    MenuRow("检查客户端更新", "当前 V${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") {
                        scope.launch {
                            state.toast("正在检查更新…")
                            state.checkUpdate()
                            if (state.updateInfo == null) state.success("已是最新版本")
                        }
                    }
                    MenuRow("清除本地缓存", "临时下载与语音文件") { confirmClearCache = true }
                }
            } else {
                item { SectionLabel("账号与安全") }
                item {
                    MenuRow("修改密码", "定期更换密码以保护账号安全") { showPassword = true }
                    MenuRow("我的资料", "${me.name} · ${roleLabel(me.role)}") { state.push("profile", me.id) }
                }
                item { SectionLabel("登录设备", if (sessionsLoading) "加载中" else "${sessions.size} 台设备") }
            items(sessions, key = { it.id }) { session ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (session.current) "当前设备" else "维科办公客户端",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Ink
                        )
                        Text(
                            "${session.userAgent.take(42)} · ${formatDateTime(session.createdAt)}",
                            fontSize = 9.sp,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (session.current) {
                        Badge("在线")
                    } else {
                        Text(
                            "下线",
                            fontSize = 11.sp,
                            color = Danger,
                            modifier = Modifier.clickable(enabled = revokeTarget == null) {
                                revokeTarget = session
                            }.padding(6.dp)
                        )
                    }
                }
                    Hairline(Line)
                }
                item { SectionLabel("关于") }
                item {
                    MenuRow("维科办公原生客户端", "V${BuildConfig.VERSION_NAME} · Compose Native") { showAbout = true }
                    MenuRow("企业信息", "${boot.tenant.name} · ${boot.tenant.domain}") { showAbout = true }
                    MenuRow("退出登录", "") { confirmLogout = true }
                    Spacer(Modifier.height(30.dp))
                }
            }
        }
    }

    if (showPassword) {
        Dialog(onDismissRequest = { showPassword = false }) {
            Column(modifier = Modifier.background(Panel).padding(18.dp)) {
                Text("修改密码", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Ink)
                Spacer(Modifier.height(10.dp))
                WField("当前密码", currentPassword, { currentPassword = it }, "请输入当前密码", password = true)
                Spacer(Modifier.height(8.dp))
                WField("新密码", newPassword, { newPassword = it }, "至少 8 位", password = true)
                Spacer(Modifier.height(8.dp))
                WField("确认新密码", confirmPassword, { confirmPassword = it }, "再次输入新密码", password = true)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("取消") { showPassword = false }
                    PrimaryButton("保存") {
                        if (newPassword.length < 8) {
                            state.toast("新密码至少 8 位")
                            return@PrimaryButton
                        }
                        if (newPassword != confirmPassword) {
                            state.toast("两次输入的密码不一致")
                            return@PrimaryButton
                        }
                        scope.launch {
                            try {
                                state.api.changePassword(currentPassword, newPassword)
                                showPassword = false
                                currentPassword = ""
                                newPassword = ""
                                confirmPassword = ""
                                state.toast("密码已更新，其他设备已下线")
                                runCatching { sessions = state.api.sessions().sessions }
                            } catch (e: Exception) {
                                state.toast(e.message ?: "修改失败")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAbout) {
        Dialog(onDismissRequest = { showAbout = false }) {
            Column(modifier = Modifier.background(Panel).padding(20.dp)) {
                Text("维科办公", fontSize = 28.sp, fontWeight = FontWeight.Black, color = Ink, letterSpacing = (-1).sp)
                Text("维科生态协会 · WEPO", fontSize = 11.sp, color = Muted, letterSpacing = 1.sp)
                Spacer(Modifier.height(12.dp))
                Text(
                    "维科生态协会（WEPO）内部协同办公平台。协会立足中国西南、面向全球，志愿者网络覆盖 30 余个国家和地区，拥有五百余名专业工作人员，注册志愿者规模突破万人，落地各类生态保护项目超 100 项。",
                    fontSize = 12.sp,
                    color = Ink,
                    lineHeight = 20.sp
                )
                Spacer(Modifier.height(12.dp))
                Text("版本 V${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", fontSize = 10.sp, color = Muted)
                Text("构建：Kotlin · Jetpack Compose · OkHttp WebSocket", fontSize = 10.sp, color = Muted)
                Text("租户：${boot.tenant.name} · ${boot.tenant.founded}", fontSize = 10.sp, color = Muted)
                Spacer(Modifier.height(10.dp))
                Text(
                    "官网 wepo2021.org\n联系 contact@wepo2021.org · +86 023-8616-1804\n地址 重庆市两江新区兴盛大道33号内",
                    fontSize = 10.sp,
                    color = Faint,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(16.dp))
                PrimaryButton("关闭") { showAbout = false }
            }
        }
    }

    val sessionToRevoke = revokeTarget
    if (sessionToRevoke != null) {
        ConfirmDialog(
            title = "设备下线",
            message = "确定将该设备退出登录？下线后该设备需要重新验证登录，此操作不可撤销。",
            confirmText = "确认下线",
            danger = true,
            busy = revokeBusy,
            onConfirm = {
                if (revokeBusy) return@ConfirmDialog
                revokeBusy = true
                scope.launch {
                    try {
                        val result = state.api.revokeSession(sessionToRevoke.id)
                        if (!result.ok) throw Exception("下线失败")
                        sessions = state.api.sessions().sessions
                        revokeTarget = null
                        state.toast("设备已下线")
                    } catch (e: Exception) {
                        state.toast(e.message ?: "下线失败，请重试")
                    } finally {
                        revokeBusy = false
                    }
                }
            },
            onDismiss = { revokeTarget = null }
        )
    }

    if (confirmClearCache) {
        ConfirmDialog(
            title = "清除本地缓存",
            message = "将删除本机临时下载与语音文件，不影响服务器数据；清理后相关文件需重新下载，且无法撤销。",
            confirmText = "清除",
            danger = true,
            onConfirm = {
                val cache = state.appContext.cacheDir
                var removed = 0L
                cache.walkTopDown().forEach { file ->
                    if (file.isFile && (file.name.startsWith("voice_") || file.parentFile?.name == "downloads")) {
                        removed += file.length()
                        file.delete()
                    }
                }
                confirmClearCache = false
                state.toast("已清理 ${fileSize(removed)}，无法撤销")
            },
            onDismiss = { confirmClearCache = false }
        )
    }

    if (confirmLogout) {
        ConfirmDialog(
            title = "退出登录",
            message = "退出后将断开实时连接，本机登录状态会被清除，需要重新登录。确定退出？",
            confirmText = "退出登录",
            danger = true,
            onConfirm = {
                confirmLogout = false
                state.logout()
            },
            onDismiss = { confirmLogout = false }
        )
    }
}

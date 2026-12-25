package org.wepo2021.office.feature.me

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.WeLang
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeDialog
import org.wepo2021.office.designsystem.material.WeDivider
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeListRow
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSegmented
import org.wepo2021.office.designsystem.material.WeSwitch
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.headerCollapseFrom
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

data class MeStats(val unread: Int, val todos: Int, val approvals: Int)

/**
 * 我的：资料卡 + 统计 + 精简后的设置入口。
 * 设置项按「通用与外观 / 安全与加密 / 后台与提醒 / 账号与隐私」收进二级页，首屏更整洁。
 */
@Composable
fun MeScreen(
    user: WeUser?,
    stats: MeStats,
    language: WeLang,
    themeMode: String,
    reduceMotion: Boolean,
    decor: Boolean,
    versionName: String,
    onLanguageChange: (WeLang) -> Unit,
    onCheckUpdate: () -> Unit = {},
    updateChecking: Boolean = false,
    onOpenAbout: () -> Unit = {},
    onThemeChange: (String) -> Unit,
    onReduceMotionChange: (Boolean) -> Unit,
    onDecorChange: (Boolean) -> Unit,
    onOpenSearch: () -> Unit,
    onSignOut: () -> Unit,
    onClearCache: () -> Unit,
    onClearAllLocalHistory: () -> Unit = {},
    onEditProfile: () -> Unit = {},
    onChangeBackground: () -> Unit = {},
    backgroundUpdating: Boolean = false,
    onSessions: () -> Unit = {},
    onPassword: () -> Unit = {},
    e2eEnabled: Boolean = true,
    onE2eChange: (Boolean) -> Unit = {},
    keyFingerprint: String? = null,
    /** 隐私：是否向他人展示完整手机号（关闭后仅管理员可见完整号码）。 */
    phoneVisible: Boolean = false,
    onPhoneVisibleChange: (Boolean) -> Unit = {},
    batteryIgnored: Boolean = false,
    onRequestBatteryWhitelist: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onOpenFullScreenSettings: () -> Unit = {},
    onOpenBlacklist: () -> Unit = {},
    blockedCount: Int = 0,
    /** 当前角色中文名（管理员/高管/管理者/员工），用于管理入口副标题。 */
    roleLabel: String = "",
    onOpenAdmin: (() -> Unit)? = null,
    onOpenHr: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
) {
    val colors = WeTheme.colors
    val strings = LocalStrings.current
    val zh = strings === ZhStrings
    var sub by rememberSaveable { mutableStateOf<String?>(null) }
    // 二级设置页在系统手势/返回键下先回到「我的」首页，而不是被外层 Tab 返回逻辑直接带回聊天页
    androidx.activity.compose.BackHandler(enabled = sub != null) { sub = null }
    var confirmClearLocalHistory by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }

    when (sub) {
        "general" -> SubPage(
            title = if (zh) "通用与外观" else "General & appearance",
            onBack = { sub = null },
            modifier = modifier,
        ) {
            SettingsCard {
                Column(Modifier.padding(vertical = 4.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeText(text = if (zh) "语言" else "Language", style = WeTheme.type.callout, color = colors.ink, modifier = Modifier.weight(1f))
                        WeSegmented(
                            options = listOf("中文", "EN"),
                            selectedIndex = if (language == WeLang.Zh) 0 else 1,
                            onSelect = { index -> onLanguageChange(if (index == 0) WeLang.Zh else WeLang.En) },
                        )
                    }
                    WeDivider(inset = 14.dp)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeText(text = if (zh) "主题" else "Theme", style = WeTheme.type.callout, color = colors.ink, modifier = Modifier.weight(1f))
                        WeSegmented(
                            options = listOf(if (zh) "跟随系统" else "Auto", if (zh) "浅色" else "Light", if (zh) "深色" else "Dark"),
                            selectedIndex = when (themeMode) {
                                "light" -> 1
                                "dark" -> 2
                                else -> 0
                            },
                            onSelect = {
                                onThemeChange(
                                    when (it) {
                                        1 -> "light"
                                        2 -> "dark"
                                        else -> "system"
                                    },
                                )
                            },
                        )
                    }
                    WeDivider(inset = 14.dp)
                    SwitchRow(
                        title = if (zh) "减少动态效果" else "Reduce motion",
                        subtitle = if (zh) "关闭位移与缩放，只保留淡入淡出" else "Disable movement; keep simple fades",
                        checked = reduceMotion,
                        onCheckedChange = onReduceMotionChange,
                    )
                    WeDivider(inset = 14.dp)
                    SwitchRow(
                        title = if (zh) "装饰纹样" else "Decorative art",
                        subtitle = if (zh) "始终开启，不可关闭（版画、米纸颗粒与同心弧）" else "Always on — can't be turned off (engraving, grain, arcs)",
                        checked = true,
                        onCheckedChange = onDecorChange,
                        enabled = false,
                    )
                }
            }
        }
        "security" -> SubPage(
            title = if (zh) "安全与加密" else "Security & encryption",
            onBack = { sub = null },
            modifier = modifier,
        ) {
            SettingsCard {
                Column {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                        WeText(
                            text = if (zh) "端到端加密默认关闭" else "End-to-end encryption is off by default",
                            style = WeTheme.type.subhead,
                            color = colors.ink,
                        )
                        Spacer(Modifier.height(3.dp))
                        WeText(
                            text = if (zh) {
                                "消息默认以普通方式传输。如需加密，请在具体会话的「更多」中开启：单聊必须双方都开启，群聊由群主或管理员手动开启。"
                            } else {
                                "Messages are sent unencrypted by default. Enable it per chat in More: both sides must enable it for direct chats; group owners/admins can enable it for groups."
                            },
                            style = WeTheme.type.caption1,
                            color = colors.ink3,
                        )
                    }
                    if (!keyFingerprint.isNullOrBlank()) {
                        WeDivider(inset = 14.dp)
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                WeText(text = if (zh) "本机密钥指纹" else "Device key fingerprint", style = WeTheme.type.caption1, color = colors.ink2)
                                Spacer(Modifier.height(2.dp))
                                WeText(
                                    text = keyFingerprint,
                                    style = WeTheme.type.caption1.copy(letterSpacing = 1.sp),
                                    color = colors.ink3,
                                )
                            }
                            WeIcon(WeIcons.Lock, contentDescription = null, size = 16.dp, tint = colors.ink3)
                        }
                    }
                    WeDivider(inset = 14.dp)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            WeText(
                                text = if (zh) "加密密钥自动备份" else "Automatic key backup",
                                style = WeTheme.type.callout,
                                color = colors.ink,
                            )
                            Spacer(Modifier.height(2.dp))
                            WeText(
                                text = if (zh) {
                                    "已自动备份到你的账号（无需密码）；换机登录后自动恢复旧消息"
                                } else {
                                    "Backed up to your account automatically — no password; restored on a new phone"
                                },
                                style = WeTheme.type.caption1,
                                color = colors.ink2,
                            )
                        }
                        WeIcon(WeIcons.Shield, contentDescription = null, size = 16.dp, tint = colors.ink3)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                if (zh) "端到端加密开启时，单聊与普通群聊的正文在本机加解密；全员群、部门群使用传输加密。" else "When enabled, direct and regular group chats are encrypted on device; org groups use transport encryption.",
            )
        }
        "background" -> SubPage(
            title = if (zh) "后台与提醒" else "Background & alerts",
            onBack = { sub = null },
            modifier = modifier,
        ) {
            SettingsCard {
                Column {
                    // 后台连接为强制常开，不再提供关闭入口；此处仅展示保障项
                    WeListRow(
                        title = if (zh) "电池优化白名单" else "Ignore battery optimizations",
                        subtitle = if (zh) {
                            if (batteryIgnored) "已加入白名单" else "未加入：系统可能限制后台收消息"
                        } else {
                            if (batteryIgnored) "Already whitelisted" else "Not whitelisted: background delivery may be limited"
                        },
                        leading = { WeIcon(WeIcons.Clock, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                        onClick = onRequestBatteryWhitelist,
                    )
                    WeDivider(inset = 16.dp)
                    WeListRow(
                        title = if (zh) "通知与强提醒权限" else "Notification & full-screen alerts",
                        subtitle = if (zh) "通知被关闭时，消息与 DING 都不会提醒" else "If notifications are off, messages and DINGs stay silent",
                        leading = { WeIcon(WeIcons.Bell, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                        onClick = onOpenNotificationSettings,
                    )
                    WeDivider(inset = 16.dp)
                    WeListRow(
                        title = if (zh) "DING 全屏提醒权限" else "DING full-screen intent",
                        subtitle = if (zh) "Android 14 起需手动允许全屏提醒" else "Android 14+ requires permission for full-screen alerts",
                        leading = { WeIcon(WeIcons.Horn, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                        onClick = onOpenFullScreenSettings,
                    )
                }
            }
        }
        "account" -> SubPage(
            title = if (zh) "账号与隐私" else "Account & privacy",
            onBack = { sub = null },
            modifier = modifier,
        ) {
            SettingsCard {
                Column {
                    SwitchRow(
                        title = if (zh) "展示完整手机号" else "Show full phone number",
                        subtitle = if (zh) {
                            "关闭后仅管理员可见完整号码，其他成员只看脱敏号码"
                        } else {
                            "When off, only administrators see your full number; others see a masked one"
                        },
                        checked = phoneVisible,
                        onCheckedChange = onPhoneVisibleChange,
                    )
                    WeDivider(inset = 14.dp)
                    WeListRow(
                        title = if (zh) "编辑资料" else "Edit profile",
                        subtitle = if (zh) "姓名、邮箱与个人详细资料" else "Name, email and profile details",
                        leading = { WeIcon(WeIcons.Edit, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                        onClick = onEditProfile,
                    )
                    WeDivider(inset = 16.dp)
                    WeListRow(
                        title = if (zh) "登录设备" else "Signed-in devices",
                        subtitle = if (zh) "查看并下线其他设备" else "Review and sign out other devices",
                        leading = { WeIcon(WeIcons.Shield, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                        onClick = onSessions,
                    )
                    WeDivider(inset = 16.dp)
                    WeListRow(
                        title = if (zh) "修改密码" else "Change password",
                        subtitle = if (zh) "修改后其他设备需重新登录" else "Other devices must sign in again",
                        leading = { WeIcon(WeIcons.Lock, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                        onClick = onPassword,
                    )
                    WeDivider(inset = 16.dp)
                    WeListRow(
                        title = if (zh) "黑名单" else "Blocked members",
                        subtitle = if (zh) {
                            if (blockedCount > 0) "$blockedCount 人，对方发来的好友申请会被静默拒绝" else "暂无拉黑成员"
                        } else {
                            if (blockedCount > 0) "$blockedCount blocked" else "Nobody blocked"
                        },
                        leading = { WeIcon(WeIcons.Mute, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                        onClick = onOpenBlacklist,
                    )
                }
            }
        }
        else -> {
            // 页头固定使用维科生态版画装饰，不允许用户修改；仅个人资料封面卡片（头像后面的背景）可更换
            WeScreen(
                modifier = modifier,
                header = {
                    // 折叠进度由 WeScreen 的嵌套滚动状态自动提供：上滑时标题区随滚动收起，回滑到顶自动展开
                    WeHeader(
                        title = strings.tabMe,
                        meta = user?.let { listOfNotNull(it.title, it.deptName).joinToString(" · ") },
                        actions = {
                            org.wepo2021.office.designsystem.material.WeIconButton(
                                label = if (zh) "搜索" else "Search",
                                onClick = onOpenSearch,
                            ) {
                                WeIcon(WeIcons.Search, contentDescription = null, size = 19.dp, tint = colors.headerInk)
                            }
                        },
                    )
                },
            ) {
                // overscrollEffect = null：滑到底后继续上拉不再触发拉伸回弹，消除整页抖动
                // 平板 / 大屏：内容居中限宽 860dp，避免资料卡与设置项被横向无限拉宽
                LazyColumn(
                    modifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = 860.dp)
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    state = listState,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 12.dp, bottom = 112.dp),
                    overscrollEffect = null,
                ) {
                    item(key = "profile-cover") {
                        val cover = user?.coverUrl
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .height(210.dp)
                                .clip(RoundedCornerShape(WeRadius.r16))
                                .background(colors.header),
                        ) {
                            if (!cover.isNullOrBlank()) {
                                org.wepo2021.office.designsystem.material.WeAsyncImage(
                                    url = cover,
                                    contentDescription = if (zh) "个人资料背景" else "Profile cover",
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    fallbackColor = colors.header,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(
                                            androidx.compose.ui.graphics.Brush.linearGradient(
                                                listOf(
                                                    colors.header,
                                                    colors.header.copy(alpha = 0.88f),
                                                    colors.accent.copy(alpha = 0.72f),
                                                ),
                                            ),
                                        ),
                                )
                            }
                            // 底部压暗，保证白色资料文字可读
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        androidx.compose.ui.graphics.Brush.verticalGradient(
                                            0f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.08f),
                                            0.5f to androidx.compose.ui.graphics.Color.Transparent,
                                            1f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.62f),
                                        ),
                                    ),
                            )
                            // 右上角：更换背景（相册选图 → 矩形裁切 → 上传）
                            Row(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(androidx.compose.ui.graphics.Color(0x99000000))
                                    .pressable(enabled = !backgroundUpdating, scaleDown = 0.94f, onClick = { onChangeBackground() })
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                WeIcon(
                                    WeIcons.Image,
                                    contentDescription = null,
                                    size = 14.dp,
                                    tint = androidx.compose.ui.graphics.Color.White,
                                )
                                Spacer(Modifier.width(5.dp))
                                WeText(
                                    text = when {
                                        backgroundUpdating -> if (zh) "上传中…" else "Uploading…"
                                        else -> if (zh) "更换背景" else "Change cover"
                                    },
                                    style = WeTheme.type.caption1,
                                    color = androidx.compose.ui.graphics.Color.White,
                                )
                            }
                            // 左下角：头像 + 姓名 + 职务·部门 + 手机
                            Row(
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                WeAvatar(
                                    name = user?.name ?: "·",
                                    size = 66.dp,
                                    url = user?.avatarUrl,
                                    online = true,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        WeText(
                                            text = user?.name ?: "—",
                                            style = WeTheme.type.title2,
                                            color = androidx.compose.ui.graphics.Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (user?.verified == true) {
                                            Spacer(Modifier.width(5.dp))
                                            org.wepo2021.office.designsystem.material.WeVerifiedBadge(17.dp)
                                        }
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    WeText(
                                        text = listOfNotNull(
                                            roleLabel.takeIf { it.isNotBlank() },
                                            user?.deptName,
                                            user?.title,
                                        ).joinToString(" · ").ifBlank { "—" },
                                        style = WeTheme.type.caption1,
                                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.86f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!user?.safePhone.isNullOrBlank()) {
                                        Spacer(Modifier.height(1.dp))
                                        WeText(
                                            text = user?.safePhone.orEmpty(),
                                            style = WeTheme.type.caption2,
                                            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.72f),
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MiniStat("${stats.unread}", if (zh) "未读" else "Unread", Modifier.weight(1f))
                            MiniStat("${stats.approvals}", if (zh) "待审批" else "Approvals", Modifier.weight(1f))
                            MiniStat("${stats.todos}", if (zh) "待办" else "To-dos", Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(14.dp))
                    }

                    if (onOpenAdmin != null || onOpenHr != null) {
                        item {
                            Box(Modifier.padding(horizontal = 14.dp)) {
                                SettingsCard {
                                    Column {
                                        onOpenAdmin?.let { open ->
                                            EntryRow(
                                                title = if (zh) "管理后台" else "Admin console",
                                                subtitle = listOfNotNull(
                                                    roleLabel.takeIf { it.isNotBlank() },
                                                    if (zh) "成员、部门、注册链接、审计与浏览记录" else "Members, departments, invites, audit and views",
                                                ).joinToString(" · "),
                                                icon = WeIcons.Shield,
                                                onClick = open,
                                            )
                                        }
                                        if (onOpenAdmin != null && onOpenHr != null) WeDivider(inset = 16.dp)
                                        onOpenHr?.let { open ->
                                            EntryRow(
                                                title = if (zh) "人事中心" else "People center",
                                                subtitle = if (zh) "员工档案、合同到期与人事异动流程" else "Profiles, contracts and HR flows",
                                                icon = WeIcons.People,
                                                onClick = open,
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    }

                    item {
                        Box(Modifier.padding(horizontal = 14.dp)) {
                            SettingsCard {
                                Column {
                                    EntryRow(
                                        title = if (zh) "通用与外观" else "General & appearance",
                                        subtitle = listOf(
                                            if (language == WeLang.Zh) "中文" else "English",
                                            when (themeMode) {
                                                "light" -> if (zh) "浅色" else "Light"
                                                "dark" -> if (zh) "深色" else "Dark"
                                                else -> if (zh) "跟随系统" else "Auto"
                                            },
                                        ).joinToString(" · "),
                                        icon = WeIcons.Settings,
                                        onClick = { sub = "general" },
                                    )
                                    WeDivider(inset = 16.dp)
                                    EntryRow(
                                        title = if (zh) "安全与加密" else "Security & encryption",
                                        subtitle = if (zh) "端到端加密默认关闭 · 可在会话「更多」中按会话开启" else "E2E off by default · enable per chat in More",
                                        icon = WeIcons.Lock,
                                        onClick = { sub = "security" },
                                    )
                                    WeDivider(inset = 16.dp)
                                    EntryRow(
                                        title = if (zh) "后台与提醒" else "Background & alerts",
                                        subtitle = if (zh) "后台连接始终开启 · 电池优化、通知与 DING 权限" else "Always-on connection · battery, notifications and DING permissions",
                                        icon = WeIcons.Bell,
                                        onClick = { sub = "background" },
                                    )
                                    WeDivider(inset = 16.dp)
                                    EntryRow(
                                        title = if (zh) "账号与隐私" else "Account & privacy",
                                        subtitle = if (zh) "编辑资料、修改手机号、登录设备、修改密码、黑名单" else "Profile, phone, devices, password, blocklist",
                                        icon = WeIcons.Person,
                                        onClick = { sub = "account" },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }

                    item {
                        Box(Modifier.padding(horizontal = 14.dp)) {
                            SettingsCard {
                                Column {
                                    WeListRow(
                                        title = if (zh) "清空本地所有聊天记录" else "Clear all local chats",
                                        subtitle = if (zh) "仅清除本机所有会话的聊天记录，不影响服务器与其他设备" else "Clears local chat history on this device only; server and other devices stay intact",
                                        leading = { WeIcon(WeIcons.Chat, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                                        onClick = { confirmClearLocalHistory = true },
                                    )
                                    WeDivider(inset = 16.dp)
                                    WeListRow(
                                        title = if (zh) "清除缓存" else "Clear cache",
                                        subtitle = if (zh) "清掉头像与图片缓存，不影响消息记录" else "Clears cached images only",
                                        leading = { WeIcon(WeIcons.Cloud, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                                        onClick = onClearCache,
                                    )
                                    WeDivider(inset = 16.dp)
                                    WeListRow(
                                        title = if (zh) "版本" else "Version",
                                        subtitle = if (updateChecking) {
                                            if (zh) "正在检查更新…" else "Checking for updates…"
                                        } else {
                                            if (zh) "$versionName · 点击检查更新" else "$versionName · Tap to check for updates"
                                        },
                                        leading = { WeIcon(WeIcons.Refresh, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                                        trailing = {
                                            WeText(
                                                text = if (updateChecking) (if (zh) "检查中" else "Checking") else (if (zh) "检查更新" else "Check"),
                                                style = WeTheme.type.caption1,
                                                color = colors.accent,
                                            )
                                        },
                                        onClick = { if (!updateChecking) onCheckUpdate() },
                                    )
                                    WeDivider(inset = 16.dp)
                                    WeListRow(
                                        title = if (zh) "关于" else "About",
                                        subtitle = if (zh) "组织介绍、版本信息与协议条款" else "Organization, version and legal terms",
                                        leading = { WeIcon(WeIcons.Info, contentDescription = null, size = 17.dp, tint = colors.ink2) },
                                        onClick = onOpenAbout,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                    }

                    item {
                        Column(Modifier.padding(horizontal = 14.dp)) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(WeRadius.r12))
                                    .background(colors.surface)
                                    .pressable(onClick = { confirmSignOut = true }, scaleDown = 0.98f)
                                    .padding(vertical = 15.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                WeText(text = strings.logout, style = WeTheme.type.callout, color = colors.danger)
                            }
                            Spacer(Modifier.height(10.dp))
                            WeText(
                                text = if (zh) "退出后会清除本机保存的登录凭据。" else "Signing out removes stored credentials on this device.",
                                style = WeTheme.type.caption2,
                                color = colors.ink3,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(18.dp))
                            Column(
                                Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                WeText(
                                    text = if (zh) "维科生态协会 · WEPO" else "Weco Ecology Protection Organization",
                                    style = WeTheme.type.caption1,
                                    color = colors.ink2,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(3.dp))
                                WeText(
                                    text = if (zh) "以科学与教育，激发积极变革" else "Inspiring positive change through science and education",
                                    style = WeTheme.type.caption2,
                                    color = colors.ink3,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(2.dp))
                                WeText(
                                    text = if (zh) "青年主导 · 科学赋能 · 立足本土 · 链接全球" else "Youth-led · Science-driven · Local roots · Global reach",
                                    style = WeTheme.type.caption2,
                                    color = colors.ink3,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(2.dp))
                                WeText(
                                    text = "wepo2021.org",
                                    style = WeTheme.type.caption2,
                                    color = colors.ink3.copy(alpha = 0.8f),
                                    textAlign = TextAlign.Center,
                                )
                            }
                            Spacer(Modifier.height(20.dp))
                        }
                    }
                }
            }
        }
    }

    if (confirmClearLocalHistory) {
        WeDialog(
            title = if (zh) "清空本地所有聊天记录" else "Clear all local chats",
            message = if (zh) {
                "将清空本机所有会话的聊天记录（所有聊天气泡），仅影响本机，服务器与其他设备的记录不受影响。"
            } else {
                "All locally cached chat messages on this device will be cleared. Server history and other devices are not affected."
            },
            confirmText = if (zh) "清空" else "Clear",
            dismissText = if (zh) "取消" else "Cancel",
            destructive = true,
            onConfirm = {
                confirmClearLocalHistory = false
                onClearAllLocalHistory()
            },
            onDismiss = { confirmClearLocalHistory = false },
        )
    }

    if (confirmSignOut) {
        WeDialog(
            title = if (zh) "退出登录" else "Sign out",
            message = if (zh) {
                "退出后会清除本机保存的登录凭据，且无法继续接收消息与 DING；本地未发送的内容也会丢失。确定退出当前账号？"
            } else {
                "Signing out removes stored credentials on this device and stops messages and DINGs. Unsent content will be lost."
            },
            confirmText = if (zh) "退出登录" else "Sign out",
            dismissText = if (zh) "取消" else "Cancel",
            destructive = true,
            onConfirm = {
                confirmSignOut = false
                onSignOut()
            },
            onDismiss = { confirmSignOut = false },
        )
    }
}

@Composable
private fun SubPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = WeTheme.colors
    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(title = title, onBack = onBack)
        },
    ) {
        Column(
            Modifier
                .fillMaxHeight()
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 14.dp),
        ) {
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Text(text: String) {
    WeText(
        text = text,
        style = WeTheme.type.caption2,
        color = WeTheme.colors.ink3,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val colors = WeTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            WeText(text = title, style = WeTheme.type.callout, color = colors.ink)
            WeText(text = subtitle, style = WeTheme.type.caption2, color = colors.ink3)
        }
        WeSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            label = if (enabled) null else "$title（已锁定）",
        )
    }
}

@Composable
private fun EntryRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onClick, scaleDown = 0.985f).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeIcon(icon, contentDescription = null, size = 18.dp, tint = colors.ink2)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            WeText(text = title, style = WeTheme.type.callout, color = colors.ink)
            WeText(
                text = subtitle,
                style = WeTheme.type.caption2,
                color = colors.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 14.dp, tint = colors.ink3)
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    val colors = WeTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r12))
            .background(colors.surface),
    ) {
        content()
    }
}

@Composable
private fun MiniStat(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = WeTheme.colors
    Column(
        modifier
            .clip(RoundedCornerShape(WeRadius.r10))
            .background(colors.surface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        WeText(text = value, style = WeTheme.type.title3, color = colors.ink)
        Spacer(Modifier.height(2.dp))
        WeText(text = label, style = WeTheme.type.caption2, color = colors.ink3)
    }
}

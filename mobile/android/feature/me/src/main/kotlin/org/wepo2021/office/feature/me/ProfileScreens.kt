package org.wepo2021.office.feature.me

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.wepo2021.office.core.model.WeSession
import org.wepo2021.office.core.model.WeUser
import org.wepo2021.office.core.util.TimeFormat
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.ZhStrings
import org.wepo2021.office.designsystem.material.WeAvatar
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.WeButtonVariant
import org.wepo2021.office.designsystem.material.WeChip
import org.wepo2021.office.designsystem.material.WeDialog
import org.wepo2021.office.designsystem.material.WeDivider
import org.wepo2021.office.designsystem.material.WeEmptyState
import org.wepo2021.office.designsystem.material.WeErrorState
import org.wepo2021.office.designsystem.material.WeHeader
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIconButton
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeInlineMessage
import org.wepo2021.office.designsystem.material.WeKeyValueRow
import org.wepo2021.office.designsystem.material.WeListRow
import org.wepo2021.office.designsystem.material.WeScreen
import org.wepo2021.office.designsystem.material.WeSheet
import org.wepo2021.office.designsystem.material.WeSkeletonList
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.designsystem.token.WeSpace

/**
 * 我的三个二级页：编辑资料、登录设备、修改密码。
 * 只做界面与本地校验，提交结果与失败原因由上层的 busy / error / done 传进来。
 */

data class PhoneChangeState(
    val busy: Boolean = false,
    val error: String? = null,
    val smsSending: Boolean = false,
    val smsSent: Boolean = false,
    val done: Boolean = false,
)

@Composable
fun ProfileEditScreen(
    user: WeUser?,
    busy: Boolean,
    error: String?,
    onBack: () -> Unit,
    onSave: (email: String) -> Unit,
    modifier: Modifier = Modifier,
    avatarBusy: Boolean = false,
    phoneState: PhoneChangeState = PhoneChangeState(),
    onUploadAvatar: (String) -> Unit = {},
    onSendPhoneSms: (String) -> Unit = {},
    onChangePhone: (String, String) -> Unit = { _, _ -> },
    onResetPhoneState: () -> Unit = {},
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings

    var email by remember(user?.id) { mutableStateOf(user?.email.orEmpty()) }
    val phone = user?.safePhone.orEmpty().ifBlank { if (zh) "未绑定" else "Not linked" }
    var pendingAvatar by remember { mutableStateOf<android.net.Uri?>(null) }
    var phoneOpen by remember { mutableStateOf(false) }
    var phoneSuccess by remember { mutableStateOf(false) }
    val pickAvatar = rememberImagePicker { uri -> pendingAvatar = uri }

    LaunchedEffect(phoneState.done) {
        if (phoneState.done) {
            phoneOpen = false
            phoneSuccess = true
            onResetPhoneState()
        }
    }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "编辑资料" else "Edit profile",
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
        ) {
            Spacer(Modifier.height(18.dp))

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surface)
                    .pressable(enabled = !avatarBusy, scaleDown = 0.98f, onClick = { pickAvatar() })
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    WeAvatar(
                        name = user?.name.orEmpty().ifBlank { "·" },
                        size = 76.dp,
                        url = user?.avatarUrl,
                    )
                    Box(
                        Modifier
                            .size(26.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(colors.header),
                        contentAlignment = Alignment.Center,
                    ) {
                        WeIcon(WeIcons.Camera, contentDescription = null, size = 14.dp, tint = colors.headerInk)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    WeText(
                        text = user?.name.orEmpty().ifBlank { "—" },
                        style = WeTheme.type.title3,
                        color = colors.ink,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(3.dp))
                    WeText(
                        text = when {
                            avatarBusy -> if (zh) "正在上传头像…" else "Uploading avatar…"
                            else -> if (zh) "点击更换头像 · 支持圆形裁切" else "Tap to change avatar · circular crop"
                        },
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                    )
                }
                WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 15.dp, tint = colors.ink3)
            }

            Spacer(Modifier.height(14.dp))

            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surface),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable(
                            enabled = !phoneState.busy,
                            scaleDown = 0.98f,
                            onClick = {
                                phoneSuccess = false
                                onResetPhoneState()
                                phoneOpen = true
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        WeText(text = if (zh) "手机号" else "Phone", style = WeTheme.type.caption2, color = colors.ink3)
                        Spacer(Modifier.height(3.dp))
                        WeText(text = phone, style = WeTheme.type.callout, color = colors.ink)
                    }
                    WeText(
                        text = if (zh) "修改手机号" else "Change",
                        style = WeTheme.type.caption1,
                        color = colors.blue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(WeRadius.r8))
                            .background(colors.surfaceSunken)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
                if (phoneSuccess) {
                    WeDivider(inset = 14.dp)
                    WeText(
                        text = if (zh) "手机号已更新，下次登录可使用新手机号。" else "Phone number updated.",
                        style = WeTheme.type.caption1,
                        color = colors.blue,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            WeTextField(
                value = email,
                onValueChange = { email = it },
                placeholder = "name@wepo.cn",
                label = if (zh) "邮箱" else "Email",
                keyboardType = KeyboardType.Email,
                maxLength = 80,
                enabled = !busy,
                imeAction = ImeAction.Done,
            )

            // 详细资料由组织管理员维护，这里只读展示，不允许自行修改（含姓名、职务）
            Spacer(Modifier.height(16.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(WeRadius.r12))
                    .background(colors.surface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WeText(
                        text = if (zh) "详细资料" else "Profile details",
                        style = WeTheme.type.headline,
                        color = colors.ink,
                        modifier = Modifier.weight(1f),
                    )
                    WeIcon(WeIcons.Lock, contentDescription = null, size = 13.dp, tint = colors.ink3)
                    Spacer(Modifier.width(4.dp))
                    WeText(
                        text = if (zh) "仅可查看" else "View only",
                        style = WeTheme.type.caption2,
                        color = colors.ink3,
                    )
                }
                Spacer(Modifier.height(2.dp))
                WeText(
                    text = if (zh) {
                        "姓名、职务、部门等资料由组织管理员维护，不可自行修改。"
                    } else {
                        "Name, title, department and other details are maintained by your admin and cannot be edited here."
                    },
                    style = WeTheme.type.caption2,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(8.dp))
                WeDivider()
                val empty = "—"
                WeKeyValueRow(
                    key = if (zh) "姓名" else "Name",
                    value = user?.name?.takeIf { it.isNotBlank() } ?: empty,
                )
                WeKeyValueRow(
                    key = if (zh) "职务" else "Title",
                    value = user?.title?.takeIf { it.isNotBlank() } ?: empty,
                )
                WeKeyValueRow(
                    key = if (zh) "部门" else "Dept",
                    value = user?.deptName?.takeIf { it.isNotBlank() } ?: empty,
                )
                WeKeyValueRow(
                    key = if (zh) "角色" else "Role",
                    value = roleLabelOf(user?.role.orEmpty(), zh),
                )
                WeKeyValueRow(
                    key = if (zh) "工号" else "Staff no.",
                    value = user?.employeeNo?.takeIf { it.isNotBlank() } ?: empty,
                )
                WeKeyValueRow(
                    key = if (zh) "入职日期" else "Joined",
                    value = user?.joinDate?.takeIf { it.isNotBlank() } ?: empty,
                )
                WeKeyValueRow(
                    key = if (zh) "生日" else "Birthday",
                    value = user?.birthDate?.takeIf { it.isNotBlank() } ?: empty,
                )
                WeKeyValueRow(
                    key = if (zh) "性别" else "Gender",
                    value = genderLabelOf(user?.gender, zh),
                )
                WeKeyValueRow(
                    key = if (zh) "状态" else "Status",
                    value = when {
                        user == null -> empty
                        user.isFrozen -> if (zh) "已冻结" else "Frozen"
                        else -> if (zh) "在职" else "Active"
                    },
                )
            }

            if (error != null && error.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                WeInlineMessage(text = error)
            }

            Spacer(Modifier.height(18.dp))
            WeButton(
                text = if (zh) "保存" else "Save",
                onClick = { onSave(email.trim()) },
                enabled = !busy,
                loading = busy,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    pendingAvatar?.let { uri ->
        ImageCropDialog(
            uri = uri,
            shape = CropShape.Circle,
            onCancel = { pendingAvatar = null },
            onCropped = { bitmap ->
                pendingAvatar = null
                onUploadAvatar(bitmapToJpegDataUrl(bitmap, 90))
            },
        )
    }

    if (phoneOpen) {
        PhoneChangeSheet(
            currentPhone = phone,
            state = phoneState,
            onDismiss = { if (!phoneState.busy) phoneOpen = false },
            onSendSms = onSendPhoneSms,
            onSubmit = onChangePhone,
        )
    }
}

private fun roleLabelOf(role: String, zh: Boolean): String = when (role.lowercase()) {
    "admin" -> if (zh) "平台管理员" else "Admin"
    "exec" -> if (zh) "高管" else "Executive"
    "manager" -> if (zh) "主管" else "Manager"
    "" -> "—"
    else -> if (zh) "成员" else "Member"
}

private fun genderLabelOf(gender: String?, zh: Boolean): String = when (gender?.lowercase()) {
    "male", "m", "男" -> if (zh) "男" else "Male"
    "female", "f", "女" -> if (zh) "女" else "Female"
    "other", "其他" -> if (zh) "其他" else "Other"
    null, "" -> "—"
    else -> gender
}

/** 修改手机号：新手机号 + 短信验证码验证后提交，验证码 60 秒倒计时。 */
@Composable
private fun PhoneChangeSheet(
    currentPhone: String,
    state: PhoneChangeState,
    onDismiss: () -> Unit,
    onSendSms: (String) -> Unit,
    onSubmit: (String, String) -> Unit,
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    var newPhone by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var countdown by remember { mutableStateOf(0) }

    LaunchedEffect(state.smsSent) {
        if (state.smsSent) {
            countdown = 60
            while (countdown > 0) {
                kotlinx.coroutines.delay(1_000)
                countdown -= 1
            }
        }
    }

    val phoneValid = Regex("^1\\d{10}$").matches(newPhone.trim())
    val canSubmit = phoneValid && code.trim().length == 6 && !state.busy

    WeSheet(
        onDismiss = onDismiss,
        title = if (zh) "修改手机号" else "Change phone number",
        subtitle = if (zh) "当前手机号：$currentPhone。新手机号需通过短信验证码验证。" else "Current: $currentPhone. Verify the new number by SMS code.",
    ) {
        WeTextField(
            value = newPhone,
            onValueChange = { input -> newPhone = input.filter { it.isDigit() }.take(11) },
            placeholder = if (zh) "输入新的 11 位手机号" else "New 11-digit phone number",
            label = if (zh) "新手机号" else "New phone number",
            keyboardType = KeyboardType.Phone,
            enabled = !state.busy,
            maxLength = 11,
            error = if (newPhone.isNotEmpty() && !phoneValid && newPhone.length >= 11) {
                if (zh) "请输入有效的 11 位手机号" else "Enter a valid 11-digit number"
            } else {
                null
            },
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                WeTextField(
                    value = code,
                    onValueChange = { input -> code = input.filter { it.isDigit() }.take(6) },
                    placeholder = if (zh) "6 位短信验证码" else "6-digit SMS code",
                    label = if (zh) "验证码" else "SMS code",
                    keyboardType = KeyboardType.Number,
                    enabled = !state.busy,
                    maxLength = 6,
                )
            }
            WeButton(
                text = when {
                    state.smsSending -> if (zh) "发送中…" else "Sending…"
                    countdown > 0 -> "${countdown}s"
                    state.smsSent -> if (zh) "重新发送" else "Resend"
                    else -> if (zh) "获取验证码" else "Send code"
                },
                onClick = { onSendSms(newPhone.trim()) },
                enabled = phoneValid && countdown == 0 && !state.smsSending && !state.busy,
                variant = WeButtonVariant.Secondary,
                modifier = Modifier.padding(top = 26.dp),
            )
        }
        if (state.smsSent && state.error == null) {
            Spacer(Modifier.height(8.dp))
            WeText(
                text = if (zh) "验证码已发送到新手机号，请注意查收。" else "Code sent to the new number.",
                style = WeTheme.type.caption1,
                color = colors.blue,
            )
        }
        if (!state.error.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            WeInlineMessage(text = state.error!!)
        }
        Spacer(Modifier.height(16.dp))
        WeButton(
            text = if (zh) "确认修改" else "Confirm",
            onClick = { onSubmit(newPhone.trim(), code.trim()) },
            enabled = canSubmit,
            loading = state.busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun SessionsScreen(
    sessions: List<WeSession>,
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRevoke: (String) -> Unit,
    onRefresh: () -> Unit,
    onRevokeOthers: () -> Unit = {},
    revokingOthers: Boolean = false,
    modifier: Modifier = Modifier,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings
    var confirmId by remember { mutableStateOf<String?>(null) }
    var confirmOthers by remember { mutableStateOf(false) }
    val target = sessions.firstOrNull { it.id == confirmId }
    val otherCount = sessions.count { !it.current }

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "登录设备" else "Devices",
                meta = if (zh) "${sessions.size} 台设备" else "${sessions.size} devices",
                actions = {
                    WeIconButton(label = if (zh) "刷新" else "Refresh", onClick = onRefresh) {
                        WeIcon(WeIcons.Refresh, contentDescription = null, size = 18.dp, tint = colors.headerInk)
                    }

                },
            )
        },
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            Spacer(Modifier.height(12.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    loading && sessions.isEmpty() -> WeSkeletonList(rows = 4)
                    error != null && sessions.isEmpty() -> WeErrorState(
                        title = if (zh) "设备列表没加载出来" else "Couldn't load devices",
                        detail = error,
                        onRetry = onRefresh,
                        retryText = if (zh) "重试" else "Retry",
                    )
                    sessions.isEmpty() -> WeEmptyState(
                        title = if (zh) "还没有其他设备" else "No other devices",
                        hint = if (zh) "换一台设备登录后会出现在这里。" else "Devices you sign in on will show up here.",
                        actionText = if (zh) "刷新" else "Refresh",
                        onAction = onRefresh,
                    )
                    else -> LazyColumn(
                        Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = PaddingValues(bottom = 4.dp),
                    ) {
                        items(sessions, key = { it.id }) { session ->
                            Column {
                                SessionRow(
                                    session = session,
                                    zh = zh,
                                    onRequestRevoke = { confirmId = session.id },
                                )
                                WeDivider(inset = 16.dp)
                            }
                        }
                    }
                }
            }
            if (otherCount > 0) {
                WeButton(
                    text = if (zh) "一键下线其他所有设备（$otherCount）" else "Sign out all other devices ($otherCount)",
                    onClick = { confirmOthers = true },
                    enabled = !revokingOthers && !loading,
                    loading = revokingOthers,
                    variant = WeButtonVariant.Secondary,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
            WeText(
                text = if (zh) {
                    "修改密码后，其他设备会被强制下线。"
                } else {
                    "Changing your password signs out all other devices."
                },
                style = WeTheme.type.caption2,
                color = colors.ink3,
                modifier = Modifier.padding(start = 2.dp, top = 8.dp),
            )
            Spacer(Modifier.height(18.dp))
        }
    }

    if (target != null) {
        WeDialog(
            title = if (zh) "下线这台设备？" else "Sign out this device?",
            message = if (zh) {
                "「${target.deviceName}」会立刻退出登录，下次需要重新输入密码。"
            } else {
                "\"${target.deviceName}\" will be signed out and need the password again."
            },
            confirmText = if (zh) "下线" else "Sign out",
            onConfirm = {
                onRevoke(target.id)
                confirmId = null
            },
            onDismiss = { confirmId = null },
            dismissText = if (zh) "取消" else "Cancel",
            destructive = true,
        )
    }

    if (confirmOthers && otherCount > 0) {
        WeDialog(
            title = if (zh) "下线其他所有设备？" else "Sign out all other devices?",
            message = if (zh) {
                "将同时下线除本机外的 $otherCount 台设备，它们需要重新输入密码才能登录；本机保持登录。"
            } else {
                "All $otherCount other devices will be signed out and will need the password again. This device stays signed in."
            },
            confirmText = if (zh) "全部下线" else "Sign out all",
            onConfirm = {
                confirmOthers = false
                onRevokeOthers()
            },
            onDismiss = { confirmOthers = false },
            dismissText = if (zh) "取消" else "Cancel",
            destructive = true,
        )
    }
}

@Composable
private fun SessionRow(
    session: WeSession,
    zh: Boolean,
    onRequestRevoke: () -> Unit,
) {
    val colors = WeTheme.colors
    val seen = TimeFormat.listLabel(session.lastSeen, english = !zh)
    val platform = listOf(session.platform, session.appVersion)
        .filter { it.isNotBlank() }
        .joinToString(" · ")

    WeListRow(
        title = session.deviceName.ifBlank { if (zh) "未知设备" else "Unknown device" },
        subtitle = platform.takeIf { it.isNotBlank() },
        meta = when {
            seen.isBlank() -> null
            zh -> "最后活跃 $seen"
            else -> "Active $seen"
        },
        trailing = {
            if (session.current) {
                WeChip(text = if (zh) "本机" else "This device")
            } else {
                TextAction(
                    text = if (zh) "下线" else "Sign out",
                    color = colors.danger,
                    onClick = onRequestRevoke,
                )
            }
        },
    )
}

@Composable
fun PasswordScreen(
    busy: Boolean,
    error: String?,
    done: Boolean,
    onBack: () -> Unit,
    onSubmit: (current: String, new: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val zh = LocalStrings.current === ZhStrings

    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }

    val tooShort = next.isNotEmpty() && next.length < 8
    val mismatch = again.isNotEmpty() && next != again
    val canSubmit = current.isNotEmpty() && next.length >= 8 && next == again

    WeScreen(
        modifier = modifier,
        header = {
            WeHeader(
                onBack = onBack,
                title = if (zh) "修改密码" else "Change password",
            )
        },
    ) {
        if (done) {
            Column(
                Modifier.fillMaxSize().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(WeRadius.r16))
                        .background(colors.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    WeIcon(WeIcons.Check, contentDescription = null, size = 28.dp, tint = colors.header)
                }
                Spacer(Modifier.height(18.dp))
                WeText(
                    text = if (zh) {
                        "密码已更新，其他设备需要重新登录"
                    } else {
                        "Password updated. Other devices need to sign in again."
                    },
                    style = WeTheme.type.title3,
                    color = colors.ink,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                WeButton(
                    text = if (zh) "返回" else "Back",
                    onClick = onBack,
                    variant = WeButtonVariant.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp),
            ) {
                Spacer(Modifier.height(18.dp))
                WeTextField(
                    value = current,
                    onValueChange = { current = it },
                    placeholder = if (zh) "输入当前密码" else "Current password",
                    label = if (zh) "当前密码" else "Current password",
                    isPassword = true,
                    enabled = !busy,
                    imeAction = ImeAction.Next,
                )

                Spacer(Modifier.height(12.dp))
                WeTextField(
                    value = next,
                    onValueChange = { next = it },
                    placeholder = if (zh) "至少 8 位" else "At least 8 characters",
                    label = if (zh) "新密码" else "New password",
                    isPassword = true,
                    enabled = !busy,
                    imeAction = ImeAction.Next,
                    error = if (tooShort) {
                        if (zh) "新密码至少 8 位" else "Use at least 8 characters"
                    } else {
                        null
                    },
                )

                Spacer(Modifier.height(12.dp))
                WeTextField(
                    value = again,
                    onValueChange = { again = it },
                    placeholder = if (zh) "再输一次新密码" else "Repeat the new password",
                    label = if (zh) "再次输入" else "Confirm password",
                    isPassword = true,
                    enabled = !busy,
                    imeAction = ImeAction.Done,
                    error = if (mismatch) {
                        if (zh) "两次输入不一致" else "The two entries don't match"
                    } else {
                        null
                    },
                )

                if (error != null && error.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    WeInlineMessage(text = error)
                }

                Spacer(Modifier.height(18.dp))
                WeButton(
                    text = if (zh) "确认修改" else "Update password",
                    onClick = { onSubmit(current, next) },
                    enabled = canSubmit && !busy,
                    loading = busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                WeText(
                    text = if (zh) {
                        "改完后其他设备会被强制下线，需要用新密码重新登录。"
                    } else {
                        "Other devices will be signed out and need the new password."
                    },
                    style = WeTheme.type.caption2,
                    color = colors.ink3,
                    modifier = Modifier.padding(start = 2.dp),
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** 列表里的文字动作：红字「下线」，热区撑到 44dp。 */
@Composable
private fun TextAction(
    text: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = WeSpace.touch, minHeight = WeSpace.touch)
            .clip(RoundedCornerShape(WeRadius.r8))
            .pressable(role = Role.Button, onClick = onClick, scaleDown = 0.94f)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        WeText(text = text, style = WeTheme.type.caption1, color = color, maxLines = 1)
    }
}

package com.wepo.oa.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wepo.oa.R
import com.wepo.oa.data.AppState
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Faint
import com.wepo.oa.ui.theme.Ink
import com.wepo.oa.ui.theme.Muted
import com.wepo.oa.ui.theme.Paper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(state: AppState) {
    val windowClass = rememberWindowClass()
    var username by remember { mutableStateOf(state.session.lastUsername) }
    var password by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(0) }
    var phone by remember { mutableStateOf(state.session.lastUsername.filter { it.isDigit() }) }
    var smsCode by remember { mutableStateOf("") }
    var countdown by remember { mutableStateOf(0) }
    var sendingSms by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var entered by remember { mutableStateOf(false) }
    var showLegal by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown -= 1
        }
    }

    fun sendCode() {
        if (sendingSms || countdown > 0) return
        val target = phone.trim()
        if (!Regex("^1[3-9]\\d{9}$").matches(target)) {
            error = "请输入有效的 11 位手机号"
            state.error(error)
            return
        }
        sendingSms = true
        error = ""
        state.scope.launch {
            runCatching { state.api.sendLoginSms(target) }
                .onSuccess {
                    countdown = 60
                    state.success("验证码已发送，请留意短信")
                }
                .onFailure {
                    error = state.sanitizeError(it.message)
                    state.error(error)
                }
            sendingSms = false
        }
    }

    fun submit() {
        if (busy) return
        if (mode == 0) {
            if (username.isBlank()) {
                error = "请输入手机号或用户名"
                state.error(error)
                return
            }
            if (password.isBlank()) {
                error = "请输入密码"
                state.error(error)
                return
            }
            busy = true
            error = ""
            state.scope.launch {
                val result = state.login(username, password)
                busy = false
                result.onFailure {
                    error = state.sanitizeError(it.message)
                    state.error(error)
                }
            }
        } else {
            if (!Regex("^1[3-9]\\d{9}$").matches(phone.trim())) {
                error = "请输入有效的 11 位手机号"
                state.error(error)
                return
            }
            if (!Regex("^\\d{6}$").matches(smsCode.trim())) {
                error = "请输入 6 位短信验证码"
                state.error(error)
                return
            }
            busy = true
            error = ""
            state.scope.launch {
                val result = state.loginSms(phone.trim(), smsCode.trim())
                busy = false
                result.onFailure {
                    error = state.sanitizeError(it.message)
                    state.error(error)
                }
            }
        }
    }

    AnimatedVisibility(
        visible = entered,
        enter = fadeIn(tween(360)) + slideInVertically(tween(460)) { it / 18 },
        modifier = Modifier.fillMaxSize()
    ) {
        if (windowClass == WindowClass.Expanded) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Paper)
                    .padding(horizontal = 40.dp, vertical = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(40.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrandPanel(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    onOpenLegal = { showLegal = true }
                )
                LoginForm(
                    username = username,
                    password = password,
                    mode = mode,
                    phone = phone,
                    smsCode = smsCode,
                    countdown = countdown,
                    sendingSms = sendingSms,
                    serverText = state.session.server,
                    busy = busy,
                    error = error,
                    onUsername = { username = it },
                    onPassword = { password = it },
                    onMode = { mode = it; error = "" },
                    onPhone = { phone = it },
                    onSmsCode = { smsCode = it },
                    onSendCode = ::sendCode,
                    onSubmit = ::submit,
                    modifier = Modifier
                        .widthIn(max = 440.dp)
                        .width(440.dp)
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .wepoCard(radius = WepoRadiusLarge)
                        .padding(28.dp)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Paper)
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(horizontal = 22.dp)
                    .then(if (windowClass == WindowClass.Medium) Modifier.widthIn(max = 620.dp) else Modifier)
            ) {
                BrandPanel(compact = true, onOpenLegal = { showLegal = true })
                LoginForm(
                    username = username,
                    password = password,
                    mode = mode,
                    phone = phone,
                    smsCode = smsCode,
                    countdown = countdown,
                    sendingSms = sendingSms,
                    serverText = state.session.server,
                    busy = busy,
                    error = error,
                    onUsername = { username = it },
                    onPassword = { password = it },
                    onMode = { mode = it; error = "" },
                    onPhone = { phone = it },
                    onSmsCode = { smsCode = it },
                    onSendCode = ::sendCode,
                    onSubmit = ::submit
                )
                Spacer(Modifier.height(28.dp))
            }
        }
    }

    if (showLegal) {
        LegalReaderDialog(onDismiss = { showLegal = false })
    }
}

@Composable
private fun BrandPanel(modifier: Modifier = Modifier, compact: Boolean = false, onOpenLegal: () -> Unit) {
    Column(modifier = modifier) {
        Spacer(Modifier.height(if (compact) 28.dp else 0.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(34.dp)
            )
            Column(modifier = Modifier.padding(start = 10.dp)) {
                Text("维科办公", fontSize = 15.sp, fontWeight = FontWeight.Black, color = Ink, letterSpacing = 1.sp)
                Text("WEPO · INTERNAL OFFICE", fontSize = 8.sp, color = Muted, letterSpacing = 1.sp)
            }
            Spacer(Modifier.weight(1f))
            Text("CHONGQING · GLOBAL", fontSize = 8.sp, color = Faint, letterSpacing = 1.sp)
        }

        Spacer(Modifier.height(if (compact) 40.dp else 56.dp))
        Text(
            text = "维科办公",
            fontSize = if (compact) 44.sp else 52.sp,
            fontWeight = FontWeight.Black,
            color = Ink,
            letterSpacing = (-1).sp
        )
        Text(
            text = "生态协同 / WEPO OFFICE",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Ink,
            letterSpacing = 2.sp
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "维科生态协会（WEPO）内部办公平台。把消息、通讯录、云盘、日程、考勤、审批、公文、公告与会议收进同一个入口，让生态保护行动在同一处协同发生。",
            fontSize = 13.sp,
            color = Muted,
            lineHeight = 21.sp
        )

        Spacer(Modifier.height(26.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            listOf("30+" to "覆盖国家与地区", "500+" to "专业工作人员", "10,000+" to "注册志愿者").forEach { (value, label) ->
                Column {
                    Text(value, fontSize = 17.sp, fontWeight = FontWeight.Black, color = Ink)
                    Text(label, fontSize = 9.sp, color = Muted, letterSpacing = 0.6.sp)
                }
            }
        }

        Spacer(Modifier.height(30.dp))
        Hairline()
        Spacer(Modifier.height(18.dp))
        Text(
            "wepo2021.org · contact@wepo2021.org",
            fontSize = 9.sp,
            color = Muted,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "维科生态协会 · 重庆市两江新区兴盛大道33号内 · +86 023-8616-1804",
            fontSize = 9.sp,
            color = Faint,
            letterSpacing = 0.3.sp
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            listOf("用户协议", "隐私政策", "儿童政策").forEach { label ->
                Text(
                    label,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Muted,
                    modifier = Modifier.clickable { onOpenLegal() }
                )
            }
        }
    }
}

@Composable
private fun LoginForm(
    username: String,
    password: String,
    mode: Int,
    phone: String,
    smsCode: String,
    countdown: Int,
    sendingSms: Boolean,
    serverText: String,
    busy: Boolean,
    error: String,
    onUsername: (String) -> Unit,
    onPassword: (String) -> Unit,
    onMode: (Int) -> Unit,
    onPhone: (String) -> Unit,
    onSmsCode: (String) -> Unit,
    onSendCode: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            "登录工作空间",
            fontSize = 22.sp,
            fontWeight = FontWeight.Black,
            color = Ink,
            letterSpacing = (-0.4).sp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "使用账号密码，或通过绑定手机号收取验证码登录。",
            fontSize = 11.sp,
            color = Muted,
            lineHeight = 17.sp
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("密码登录", "验证码登录").forEachIndexed { index, label ->
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = if (mode == index) FontWeight.Black else FontWeight.Medium,
                    color = if (mode == index) Ink else Muted,
                    modifier = Modifier
                        .background(if (mode == index) Acid else Paper)
                        .border(1.dp, if (mode == index) Acid else Ink.copy(alpha = 0.12f))
                        .pressClickable(pressScale = 0.96f) { onMode(index) }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        if (mode == 0) {
            WField("手机号 / 用户名", username, onUsername, "请输入手机号或用户名")
            Spacer(Modifier.height(12.dp))
            WField("密码", password, onPassword, "请输入密码", password = true)
        } else {
            WField("手机号", phone, onPhone, "请输入绑定的手机号", keyboardType = KeyboardType.Phone)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
                WField(
                    "短信验证码",
                    smsCode,
                    onSmsCode,
                    "6 位验证码",
                    keyboardType = KeyboardType.Number,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .height(56.dp)
                        .border(1.dp, if (countdown > 0 || sendingSms) Ink.copy(alpha = 0.12f) else Ink)
                        .pressClickable(enabled = countdown == 0 && !sendingSms) { onSendCode() }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        when {
                            sendingSms -> "发送中…"
                            countdown > 0 -> "${countdown}s"
                            else -> "获取验证码"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (countdown > 0 || sendingSms) Faint else Ink
                    )
                }
            }
        }
        if (error.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(error, fontSize = 12.sp, color = com.wepo.oa.ui.theme.Danger, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(18.dp))
        PrimaryButton(
            if (busy) "正在验证…" else if (mode == 0) "登录工作空间" else "验证码登录",
            enabled = !busy,
            onClick = onSubmit
        )

        Spacer(Modifier.height(14.dp))
        Text(
            text = "官方工作空间 · $serverText",
            fontSize = 10.sp,
            color = Muted
        )

        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("协会内部", fontSize = 9.sp, color = Muted, letterSpacing = 0.5.sp)
            Text("加密传输", fontSize = 9.sp, color = Muted, letterSpacing = 0.5.sp)
            Text("实时协同", fontSize = 9.sp, color = Muted, letterSpacing = 0.5.sp)
        }
    }
}

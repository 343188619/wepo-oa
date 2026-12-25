package org.wepo2021.office.feature.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.wepo2021.office.designsystem.R
import org.wepo2021.office.designsystem.i18n.LocalStrings
import org.wepo2021.office.designsystem.i18n.WeLang
import org.wepo2021.office.designsystem.material.WeButton
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.material.WeInlineMessage
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.WeTextField
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius

enum class LoginMode { Password, Sms }

data class LoginUiState(
    val mode: LoginMode = LoginMode.Password,
    val account: String = "",
    val password: String = "",
    val phone: String = "",
    val code: String = "",
    val submitting: Boolean = false,
    val error: String? = null,
    val countdown: Int = 0,
    val termsAccepted: Boolean = true,
)

/**
 * 登录：手机竖屏是「整幅版画 + 米纸登录面板」，宽屏改为左右分栏；
 * 只做登录这一件事，不塞宣传位。
 */
@Composable
fun LoginScreen(
    language: WeLang,
    state: LoginUiState,
    onAccountChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onToggleMode: () -> Unit,
    onSendCode: () -> Unit,
    onSubmit: () -> Unit,
    onOpenTerms: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pageColors = WeTheme.colors
    BoxWithConstraints(modifier.fillMaxSize().background(WeTheme.colors.canvas)) {
        val wide = maxWidth >= 840.dp
        val shortScreen = maxHeight < 560.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                LoginHero(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    language = language,
                    compact = false,
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(WeTheme.colors.page),
                    contentAlignment = Alignment.Center,
                ) {
                    LoginForm(
                        state = state,
                        onAccountChange = onAccountChange,
                        onPasswordChange = onPasswordChange,
                        onPhoneChange = onPhoneChange,
                        onCodeChange = onCodeChange,
                        onToggleMode = onToggleMode,
                        onSendCode = onSendCode,
                        onSubmit = onSubmit,
                        onOpenTerms = onOpenTerms,
                        modifier = Modifier.widthIn(max = 430.dp).padding(32.dp),
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                LoginHero(
                    Modifier.fillMaxWidth().height(if (shortScreen) 196.dp else 292.dp),
                    language = language,
                    compact = shortScreen,
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                        .background(pageColors.page)
                        .drawBehind {
                            val r = androidx.compose.ui.geometry.CornerRadius(26.dp.toPx())
                            drawRoundRect(
                                color = pageColors.sand.copy(alpha = 0.62f),
                                topLeft = androidx.compose.ui.geometry.Offset(0.5f, 0.5f),
                                size = androidx.compose.ui.geometry.Size(size.width - 1f, size.height),
                                cornerRadius = r,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(1f),
                            )
                            val inset = 4.dp.toPx()
                            drawRoundRect(
                                color = pageColors.sand.copy(alpha = 0.26f),                                topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                                size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(26.dp.toPx() - inset),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(1f),
                            )
                        }
                        .imePadding(),
                ) {
                    LoginForm(
                        state = state,
                        onAccountChange = onAccountChange,
                        onPasswordChange = onPasswordChange,
                        onPhoneChange = onPhoneChange,
                        onCodeChange = onCodeChange,
                        onToggleMode = onToggleMode,
                        onSendCode = onSendCode,
                        onSubmit = onSubmit,
                        onOpenTerms = onOpenTerms,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun LoginHero(
    modifier: Modifier,
    language: WeLang,
    compact: Boolean,
) {
    val colors = WeTheme.colors
    val strings = LocalStrings.current
    val decor = WeTheme.decor
    Box(modifier.clip(RoundedCornerShape(bottomStart = 0.dp, bottomEnd = 0.dp))) {
        if (decor.pictures) {
            Image(
                painter = painterResource(R.drawable.wepo_vision),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.Center,
                // 官网主视觉自带文字，模糊成纹理，避免与前景字标重复
                modifier = Modifier
                    .matchParentSize()
                    .blur(if (android.os.Build.VERSION.SDK_INT >= 31) 9.dp else 0.dp),
            )
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0f to colors.canvas.copy(alpha = 0.72f),
                            0.55f to colors.canvas.copy(alpha = 0.90f),
                            1f to colors.canvas.copy(alpha = 0.98f),
                        ),
                    ),
            )
        }
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.wepo_logo),
                contentDescription = null,
                modifier = Modifier.size(if (compact) 52.dp else 72.dp),
            )
            Spacer(Modifier.height(if (compact) 10.dp else 16.dp))
            WeText(
                text = strings.appName,
                style = WeTheme.type.title2.copy(letterSpacing = 3.sp),
                color = colors.headerInk,
            )
            Spacer(Modifier.height(6.dp))
            WeText(
                text = strings.appLatin,
                style = WeTheme.type.caption1.copy(letterSpacing = 6.sp),
                color = colors.headerInk.copy(alpha = 0.55f),
            )
            if (!compact) {
                Spacer(Modifier.height(16.dp))
                WeText(
                    text = strings.tagline,
                    style = WeTheme.type.caption1,
                    color = colors.headerInk.copy(alpha = 0.42f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun LoginForm(
    state: LoginUiState,
    onAccountChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onToggleMode: () -> Unit,
    onSendCode: () -> Unit,
    onSubmit: () -> Unit,
    onOpenTerms: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val colors = WeTheme.colors
    val scroll = rememberScrollState()

    Column(
        modifier = modifier
            .verticalScroll(scroll)
            .padding(horizontal = 22.dp, vertical = 24.dp),
    ) {
        WeText(text = strings.loginTitle, style = WeTheme.type.title1, color = colors.ink)
        Spacer(Modifier.height(6.dp))
        WeText(text = strings.loginSubtitle, style = WeTheme.type.caption1, color = colors.ink3)
        Spacer(Modifier.height(22.dp))

        if (state.mode == LoginMode.Password) {
            WeTextField(
                value = state.account,
                onValueChange = onAccountChange,
                placeholder = strings.loginAccount,
                label = strings.loginAccount,
                imeAction = ImeAction.Next,
            )
            Spacer(Modifier.height(12.dp))
            WeTextField(
                value = state.password,
                onValueChange = onPasswordChange,
                placeholder = strings.loginPassword,
                label = strings.loginPassword,
                isPassword = true,
                imeAction = ImeAction.Done,
                onImeAction = onSubmit,
            )
        } else {
            WeTextField(
                value = state.phone,
                onValueChange = onPhoneChange,
                placeholder = strings.loginPhone,
                label = strings.loginPhone,
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Next,
                maxLength = 11,
            )
            Spacer(Modifier.height(12.dp))
            WeTextField(
                value = state.code,
                onValueChange = onCodeChange,
                placeholder = strings.loginCode,
                label = strings.loginCode,
                keyboardType = KeyboardType.NumberPassword,
                imeAction = ImeAction.Done,
                onImeAction = onSubmit,
                maxLength = 6,
                trailing = {
                    val enabled = state.countdown <= 0 && state.phone.length >= 11
                    WeText(
                        text = if (state.countdown > 0) "${state.countdown}${strings.loginResendIn}" else strings.loginSendCode,
                        style = WeTheme.type.caption1,
                        color = if (enabled) colors.header else colors.ink3,
                        modifier = Modifier
                            .pressable(enabled = enabled, onClick = onSendCode, scaleDown = 0.94f)
                            .padding(vertical = 8.dp, horizontal = 2.dp),
                    )
                },
            )
        }

        if (state.error != null) {
            Spacer(Modifier.height(12.dp))
            WeInlineMessage(text = state.error)
        }

        Spacer(Modifier.height(20.dp))
        WeButton(
            text = strings.loginButton,
            onClick = onSubmit,
            modifier = Modifier.fillMaxWidth(),
            loading = state.submitting,
            enabled = !state.submitting,
        )
        Spacer(Modifier.height(14.dp))
        WeText(
            text = if (state.mode == LoginMode.Password) strings.loginToSms else strings.loginToPassword,
            style = WeTheme.type.caption1,
            color = colors.ink2,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .pressable(onClick = onToggleMode, scaleDown = 0.98f)
                .padding(vertical = 10.dp),
        )
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            WeText(
                text = if (strings == org.wepo2021.office.designsystem.i18n.ZhStrings) {
                    "登录即表示同意《用户协议》《隐私政策》"
                } else {
                    "By signing in you accept the User Agreement and Privacy Policy"
                },
                style = WeTheme.type.caption2,
                color = colors.ink3,
                textAlign = TextAlign.Center,
                modifier = Modifier.pressable(onClick = onOpenTerms, scaleDown = 0.96f),
            )
        }
        Spacer(Modifier.height(24.dp))
        WeText(
            text = if (strings == org.wepo2021.office.designsystem.i18n.ZhStrings) {
                "维科生态协会 · 青年主导 · 科学赋能 · 立足本土 · 链接全球"
            } else {
                "WEPO · Youth-led · Science-driven · Local roots · Global reach"
            },
            style = WeTheme.type.caption2,
            color = colors.ink3,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        WeText(
            text = "wepo2021.org",
            style = WeTheme.type.caption2,
            color = colors.ink3.copy(alpha = 0.8f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

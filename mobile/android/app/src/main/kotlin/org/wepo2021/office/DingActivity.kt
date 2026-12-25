package org.wepo2021.office

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeLightColors
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.notify.WepoNotifications

/**
 * DING 全屏强提醒：锁屏可弹出，闹钟音量循环响铃 + 波形振动，直到用户处理。
 * 这是「强提醒」的最后一公里——通知横幅之外，用户一定看得见、听得见。
 */
class DingActivity : ComponentActivity() {

    private var vibrator: Vibrator? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        // 强制透明系统栏（浅色图标），避免 DING 全屏页顶部状态栏/底部手势条出现黑色区块
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        showOverLockScreen()

        val title = intent.getStringExtra(WepoNotifications.EXTRA_TITLE) ?: "DING 提醒"
        val body = intent.getStringExtra(WepoNotifications.EXTRA_BODY).orEmpty()
        val sender = intent.getStringExtra(WepoNotifications.EXTRA_SENDER).orEmpty()
        val senderMeta = intent.getStringExtra(WepoNotifications.EXTRA_SENDER_META).orEmpty()
        val conversationId = intent.getStringExtra(WepoNotifications.EXTRA_CONVERSATION_ID)
        // 语音播报固定文案（维科生态协会+部门+姓名+发来了一条Ding消息…，循环两遍）；旧版通知未带该字段时回退正文
        val alertText = intent.getStringExtra(WepoNotifications.EXTRA_ALERT_TEXT).orEmpty()
        startAlert(alertText.ifBlank { body.ifBlank { title } })

        setContent {
            WeTheme(colors = WeLightColors) {
                val gold = androidx.compose.ui.graphics.Color(0xFFE8C27A)
                val goldInk = androidx.compose.ui.graphics.Color(0xFF3A1A12)
                val ivory = androidx.compose.ui.graphics.Color(0xFFFAF3E6)
                val muted = androidx.compose.ui.graphics.Color(0xFFD9BE8A)
                val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "dingLockPulse").animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                        animation = androidx.compose.animation.core.tween(durationMillis = 900),
                        repeatMode = androidx.compose.animation.core.RepeatMode.Reverse,
                    ),
                    label = "dingLockGlow",
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(
                                    androidx.compose.ui.graphics.Color(0xFF240A10),
                                    androidx.compose.ui.graphics.Color(0xFF160609),
                                    androidx.compose.ui.graphics.Color(0xFF120507),
                                ),
                            ),
                        )
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(androidx.compose.ui.graphics.Color(0xFFC2363F))
                                .padding(horizontal = 14.dp, vertical = 5.dp),
                        ) {
                            WeText(
                                text = "紧急 · DING 强提醒",
                                style = WeTheme.type.caption1.copy(
                                    letterSpacing = 0.8.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = androidx.compose.ui.graphics.Color.White,
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                Modifier
                                    .size(108.dp)
                                    .graphicsLayer {
                                        scaleX = 1f + 0.08f * pulse
                                        scaleY = 1f + 0.08f * pulse
                                        alpha = 0.26f * (1f - pulse * 0.6f)
                                    }
                                    .clip(CircleShape)
                                    .background(gold),
                            )
                            Box(
                                Modifier
                                    .size(88.dp)
                                    .clip(CircleShape)
                                    .background(
                                        androidx.compose.ui.graphics.Brush.radialGradient(
                                            listOf(androidx.compose.ui.graphics.Color(0xFFFFE3AC), gold),
                                        ),
                                    )
                                    .border(2.dp, androidx.compose.ui.graphics.Color(0xFFFFE9BE).copy(alpha = 0.8f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                WeIcon(WeIcons.Ding, contentDescription = null, size = 40.dp, tint = goldInk)
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(WeRadius.r22))
                                .background(
                                    androidx.compose.ui.graphics.Brush.linearGradient(
                                        listOf(
                                            androidx.compose.ui.graphics.Color(0xFF3D141B),
                                            androidx.compose.ui.graphics.Color(0xFF200B10),
                                        ),
                                    ),
                                )
                                .border(
                                    width = (1.4f + 0.8f * pulse).dp,
                                    color = gold.copy(alpha = 0.72f + 0.28f * pulse),
                                    shape = RoundedCornerShape(WeRadius.r22),
                                )
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    WeText(
                                        text = sender.ifBlank { "维科办公" },
                                        style = WeTheme.type.headline,
                                        color = ivory,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (senderMeta.isNotBlank()) {
                                        Spacer(Modifier.height(3.dp))
                                        WeText(
                                            text = senderMeta,
                                            style = WeTheme.type.caption2,
                                            color = muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(androidx.compose.ui.graphics.Color(0xFFC2363F))
                                        .padding(horizontal = 9.dp, vertical = 3.dp),
                                ) {
                                    WeText(
                                        text = "紧急",
                                        style = WeTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold),
                                        color = androidx.compose.ui.graphics.Color.White,
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Box(Modifier.fillMaxWidth().height(1.dp).background(gold.copy(alpha = 0.28f)))
                            Spacer(Modifier.height(10.dp))
                            WeText(
                                text = body.ifBlank { "【DING】请尽快查看会话" },
                                style = WeTheme.type.body.copy(fontWeight = FontWeight.Medium, lineHeight = 24.sp),
                                color = ivory,
                            )
                            Spacer(Modifier.height(10.dp))
                            WeText(
                                text = "正在语音播报两遍 · 闹钟音量已调至最大",
                                style = WeTheme.type.caption2,
                                color = muted,
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(WeRadius.r12))
                                    .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.10f))
                                    .border(1.dp, gold.copy(alpha = 0.55f), RoundedCornerShape(WeRadius.r12))
                                    .pressable(onClick = { dismiss() }),
                                contentAlignment = Alignment.Center,
                            ) {
                                WeText(text = "知道了", style = WeTheme.type.body, color = gold)
                            }
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(WeRadius.r12))
                                    .background(gold)
                                    .pressable(onClick = { openConversation(conversationId) }),
                                contentAlignment = Alignment.Center,
                            ) {
                                WeText(
                                    text = "立即查看",
                                    style = WeTheme.type.body.copy(fontWeight = FontWeight.SemiBold),
                                    color = goldInk,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 最多响 2 分钟，防止无人处理时长鸣
        handler.postDelayed({ dismiss() }, 120_000L)
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            keyguard?.requestDismissKeyguard(this, null)
        }
    }

    private fun startAlert(text: String) {
        // 服务端 TTS 朗读 + 自动把闹钟音量调到最大（失败回退系统闹钟铃声）
        org.wepo2021.office.core.notify.DingAlertPlayer.start(this, text)
        runCatching {
            vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            val pattern = longArrayOf(0, 900, 350, 900, 350, 1400)
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
        }
    }

    private fun stopAlert() {
        runCatching { org.wepo2021.office.core.notify.DingAlertPlayer.stop() }
        runCatching { vibrator?.cancel() }
        handler.removeCallbacksAndMessages(null)
    }

    private fun dismiss() {
        stopAlert()
        finish()
    }

    private fun openConversation(conversationId: String?) {
        stopAlert()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (conversationId != null) putExtra(WepoNotifications.EXTRA_LINK, "/chat/$conversationId")
        }
        startActivity(intent)
        finish()
    }

    override fun onDestroy() {
        stopAlert()
        super.onDestroy()
    }
}

package org.wepo2021.office.navigation

import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay
import org.wepo2021.office.core.ui.WeProgressTask
import org.wepo2021.office.core.ui.ProgressHub
import org.wepo2021.office.core.ui.WeToast
import org.wepo2021.office.core.ui.WeToastMessage
import org.wepo2021.office.core.ui.WeToastTone
import org.wepo2021.office.designsystem.material.ConfigureWeEdgeToEdgeWindow
import org.wepo2021.office.designsystem.material.WeIcon
import org.wepo2021.office.designsystem.material.WeIcons
import org.wepo2021.office.designsystem.material.WeText
import org.wepo2021.office.designsystem.material.pressable
import org.wepo2021.office.designsystem.theme.WeTheme
import kotlin.math.roundToInt

/**
 * 全局反馈宿主（必须放在根界面最外层、最后绘制）：
 * - 居中顶层轻提示：Dialog 独立窗口 + 不拦截触摸，盖在页面/弹窗/底部浮层之上；
 * - 上传下载进度卡片：带百分比与渐变色进度条，支持确定/不确定进度与多任务提示。
 */
@Composable
fun WeFeedbackHost() {
    WeToastHost()
    WeProgressHost()
}

@Composable
private fun ConfigureDialogWindow(
    notTouchable: Boolean,
    fullScreen: Boolean = true,
) {
    // 全局轻提示/进度卡片同样走统一的透明沉浸式系统栏配置，避免弹出时状态栏与手势条区域变黑
    ConfigureWeEdgeToEdgeWindow(notTouchable = notTouchable, notFocusable = true)
}

@Composable
private fun WeToastHost() {
    val message by WeToast.message.collectAsState()
    var visible by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf<WeToastMessage?>(null) }

    LaunchedEffect(message?.id) {
        val incoming = message
        if (incoming != null) {
            shown = incoming
            visible = true
            delay(if (incoming.tone == WeToastTone.Error) 2_800L else 2_000L)
            if (WeToast.message.value?.id == incoming.id) WeToast.dismiss(incoming.id)
        } else if (shown != null) {
            visible = false
            delay(170L)
            if (WeToast.message.value == null) shown = null
        }
    }

    val current = shown ?: return
    val reduceMotion = WeTheme.motion.reduceMotion
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        ConfigureDialogWindow(notTouchable = true)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AnimatedVisibility(
                visible = visible,
                enter = if (reduceMotion) {
                    fadeIn(tween(120))
                } else {
                    fadeIn(tween(150)) + scaleIn(initialScale = 0.86f, animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f))
                },
                exit = if (reduceMotion) {
                    fadeOut(tween(120))
                } else {
                    fadeOut(tween(140)) + scaleOut(targetScale = 0.93f, animationSpec = tween(140))
                },
            ) {
                ToastCard(current)
            }
        }
    }
}

@Composable
private fun ToastCard(message: WeToastMessage) {
    val accent = when (message.tone) {
        WeToastTone.Success -> Color(0xFF52D69A)
        WeToastTone.Error -> Color(0xFFFF6B6B)
        WeToastTone.Info -> Color(0xFF8FB8FF)
    }
    val icon = when (message.tone) {
        WeToastTone.Success -> WeIcons.Check
        WeToastTone.Error -> WeIcons.Close
        WeToastTone.Info -> WeIcons.Info
    }
    Row(
        modifier = Modifier
            .padding(horizontal = 28.dp)
            .widthIn(max = 340.dp)
            .shadow(18.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xF51B2420), Color(0xF5101613)),
                    start = Offset(0f, 0f),
                    end = Offset(420f, 320f),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.18f))
                .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            WeIcon(icon, contentDescription = null, size = 18.dp, tint = accent)
        }
        Spacer(Modifier.width(12.dp))
        WeText(
            text = message.text,
            style = WeTheme.type.callout,
            color = Color.White,
            textAlign = TextAlign.Start,
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun WeProgressHost() {
    val tasks by ProgressHub.tasks.collectAsState()
    val task = tasks.lastOrNull() ?: return
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        ConfigureDialogWindow(notTouchable = false)
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x66000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {},
            contentAlignment = Alignment.Center,
        ) {
            ProgressCard(
                task = task,
                extraCount = (tasks.size - 1).coerceAtLeast(0),
                onCancel = { ProgressHub.cancel(task.id) },
            )
        }
    }
}

@Composable
private fun ProgressCard(task: WeProgressTask, extraCount: Int, onCancel: () -> Unit) {
    val sand = Color(0xFFE9C57C)
    val mint = Color(0xFF7FE0B0)
    val fraction = task.fraction
    val animated by animateFloatAsState(
        targetValue = fraction ?: 0f,
        animationSpec = tween(durationMillis = if (fraction == null) 0 else 150),
        label = "progressFraction",
    )
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val reduceMotion = WeTheme.motion.reduceMotion
    val enterAnim by animateFloatAsState(
        targetValue = if (entered || reduceMotion) 1f else 0.9f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 520f),
        label = "progressEnter",
    )
    Column(
        Modifier
            .padding(horizontal = 32.dp)
            .widthIn(max = 340.dp)
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = enterAnim
                scaleY = enterAnim
                alpha = enterAnim
            }
            .shadow(22.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFA1D2823), Color(0xFA101613)),
                    start = Offset(0f, 0f),
                    end = Offset(460f, 360f),
                ),
            )
            .border(1.dp, sand.copy(alpha = 0.30f), RoundedCornerShape(24.dp))
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Brush.linearGradient(listOf(sand.copy(alpha = 0.34f), mint.copy(alpha = 0.22f)))),
                contentAlignment = Alignment.Center,
            ) {
                WeIcon(WeIcons.Upload, contentDescription = null, size = 18.dp, tint = sand)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                WeText(
                    text = task.title,
                    style = WeTheme.type.callout,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = listOfNotNull(task.detail, task.countLabel?.takeIf { it.isNotBlank() }).joinToString(" · ")
                if (sub.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    WeText(
                        text = sub,
                        style = WeTheme.type.caption2,
                        color = Color.White.copy(alpha = 0.62f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (fraction != null) {
                Spacer(Modifier.width(10.dp))
                WeText(
                    text = "${(animated * 100f).roundToInt().coerceIn(0, 100)}%",
                    style = WeTheme.type.title3,
                    color = sand,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(9.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f)),
        ) {
            if (fraction != null) {
                Box(
                    Modifier
                        .fillMaxWidth(animated.coerceIn(0.015f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(sand, mint))),
                ) {
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 2.dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.85f)),
                    )
                }
            } else {
                val transition = rememberInfiniteTransition(label = "indeterminate")
                val phase by transition.animateFloat(
                    initialValue = -0.35f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(1050, easing = LinearEasing)),
                    label = "indeterminatePhase",
                )
                val barWidth = maxWidth * 0.34f
                Box(
                    Modifier
                        .width(barWidth)
                        .fillMaxHeight()
                        .offset(x = maxWidth * phase)
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(sand.copy(alpha = 0.2f), sand, mint, mint.copy(alpha = 0.2f)))),
                )
            }
        }
        if (extraCount > 0) {
            Spacer(Modifier.height(10.dp))
            WeText(
                text = "还有 $extraCount 项传输任务正在进行…",
                style = WeTheme.type.caption2,
                color = Color.White.copy(alpha = 0.55f),
            )
        }
        val cancelLabel = task.cancelLabel
        if (cancelLabel != null) {
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.09f))
                        .border(1.dp, sand.copy(alpha = 0.38f), CircleShape)
                        .pressable(onClick = onCancel)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WeIcon(WeIcons.Close, contentDescription = null, size = 14.dp, tint = sand)
                    Spacer(Modifier.width(6.dp))
                    WeText(text = cancelLabel, style = WeTheme.type.footnote, color = sand)
                }
            }
        }
    }
}

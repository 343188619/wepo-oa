package org.wepo2021.office.designsystem.material

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.wepo2021.office.designsystem.R
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.designsystem.token.WeSpace

/** 骨架块：iOS 风格流光从左向右扫过；减少动态效果时静止显示。 */
@Composable
fun WeSkeleton(
    modifier: Modifier = Modifier,
    height: Dp = 14.dp,
    width: Dp? = null,
    corner: Dp = WeRadius.r8,
) {
    val colors = WeTheme.colors
    val motion = WeTheme.motion
    val shimmer: Float = if (motion.reduceMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "skeleton")
        val phase by transition.animateFloat(
            initialValue = -0.6f,
            targetValue = 1.6f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
            ),
            label = "skeletonPhase",
        )
        phase
    }
    val highlight = if (colors.isDark) Color.White.copy(alpha = 0.065f) else Color.White.copy(alpha = 0.55f)
    Box(
        modifier = modifier
            .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
            .height(height)
            .clip(RoundedCornerShape(corner))
            .background(colors.surfaceSunken)
            .drawBehind {
                if (!motion.reduceMotion) {
                    val w = size.width
                    val band = w * 0.55f
                    val x = shimmer * w
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.Transparent, highlight, Color.Transparent),
                            start = Offset(x - band, 0f),
                            end = Offset(x + band, size.height),
                        ),
                    )
                }
            }
            .then(if (motion.reduceMotion) Modifier.alpha(0.75f) else Modifier),
    )
}

@Composable
fun WeSkeletonList(rows: Int = 6, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        repeat(rows) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WeSkeleton(width = 40.dp, height = 40.dp, corner = 20.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    WeSkeleton(width = 132.dp, height = 12.dp)
                    Spacer(Modifier.height(8.dp))
                    WeSkeleton(height = 10.dp)
                }
            }
        }
    }
}

/**
 * 工作区首次同步全屏加载：官方 Logo 呼吸 + 进度条 + 列表骨架占位，
 * 避免登录后 / 冷启动等待 bootstrap 期间出现空白页或黑屏干等。
 */
@Composable
fun WeWorkspaceLoadingScreen(zh: Boolean = true, modifier: Modifier = Modifier) {
    val colors = WeTheme.colors
    val motion = WeTheme.motion
    val transition = rememberInfiniteTransition(label = "workspaceLoading")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (motion.reduceMotion) 1 else 1100),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "logoPulse",
    )
    val glow by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (motion.reduceMotion) 1 else 1100),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "logoGlow",
    )
    val progress by transition.animateFloat(
        initialValue = 0.18f,
        targetValue = 0.86f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (motion.reduceMotion) 1 else 1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "progress",
    )
    Box(
        modifier
            .fillMaxSize()
            .background(colors.canvas)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(colors.header.copy(alpha = 0.55f), colors.canvas),
                        center = Offset(size.width / 2, size.height * 0.36f),
                        radius = size.width * 0.95f,
                    ),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 360.dp)
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.wepo_logo),
                contentDescription = "维科生态协会 WEPO",
                modifier = Modifier
                    .size(112.dp)
                    .graphicsLayer {
                        val scale = if (motion.reduceMotion) 1f else pulse
                        scaleX = scale
                        scaleY = scale
                        alpha = if (motion.reduceMotion) 1f else glow
                    },
            )
            Spacer(Modifier.height(14.dp))
            WeText(
                text = if (zh) "维科办公" else "WEPO Office",
                style = WeTheme.type.title2,
                color = colors.headerInk,
            )
            Spacer(Modifier.height(6.dp))
            WeText(
                text = if (zh) "正在同步工作区…" else "Syncing workspace…",
                style = WeTheme.type.caption1,
                color = colors.headerInk.copy(alpha = 0.68f),
            )
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(WeRadius.r8))
                    .background(colors.headerInk.copy(alpha = 0.16f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.coerceIn(0.05f, 1f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(WeRadius.r8))
                        .background(colors.sand),
                )
            }
            Spacer(Modifier.height(30.dp))
            Column(Modifier.fillMaxWidth().graphicsLayer { alpha = 0.42f }) {
                repeat(4) { index ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WeSkeleton(width = 38.dp, height = 38.dp, corner = 19.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            WeSkeleton(width = if (index % 2 == 0) 132.dp else 104.dp, height = 11.dp)
                            Spacer(Modifier.height(8.dp))
                            WeSkeleton(height = 9.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WeEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = WeTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().weAppear().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(WeRadius.r16))
                .background(colors.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            WeIcon(WeIcons.Info, contentDescription = null, tint = colors.ink2, size = 24.dp)
        }
        Spacer(Modifier.height(16.dp))
        WeText(
            text = title,
            style = WeTheme.type.headline,
            color = colors.ink,
            textAlign = TextAlign.Center,
        )
        if (hint != null) {
            Spacer(Modifier.height(8.dp))
            WeText(
                text = hint,
                style = WeTheme.type.subhead,
                color = colors.ink2,
                textAlign = TextAlign.Center,
            )
        }
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            WeButton(text = actionText, onClick = onAction, variant = WeButtonVariant.Secondary)
        }
    }
}

@Composable
fun WeErrorState(
    title: String,
    detail: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryText: String = "重试",
) {
    val colors = WeTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().weAppear().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(WeRadius.r16))
                .background(colors.danger.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            WeIcon(WeIcons.WifiOff, contentDescription = null, tint = colors.danger, size = 24.dp)
        }
        Spacer(Modifier.height(16.dp))
        WeText(text = title, style = WeTheme.type.headline, color = colors.ink, textAlign = TextAlign.Center)
        if (detail != null) {
            Spacer(Modifier.height(8.dp))
            WeText(
                text = detail,
                style = WeTheme.type.subhead,
                color = colors.ink2,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(20.dp))
        WeButton(text = retryText, onClick = onRetry, variant = WeButtonVariant.Secondary)
    }
}

@Composable
fun WeOfflineBar(message: String, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    val colors = WeTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(colors.surfaceSunken)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeIcon(WeIcons.WifiOff, contentDescription = null, size = 15.dp, tint = colors.ink2)
        Spacer(Modifier.width(8.dp))
        WeText(
            text = message,
            style = WeTheme.type.caption1,
            color = colors.ink2,
            modifier = Modifier.weight(1f),
        )
        if (onRetry != null) {
            WeText(
                text = "重试",
                style = WeTheme.type.caption1,
                color = colors.header,
                modifier = Modifier.pressable(onClick = onRetry).padding(4.dp),
            )
        }
    }
}

/** 行内错误提示，用于表单与操作失败。 */
@Composable
fun WeInlineMessage(
    text: String,
    modifier: Modifier = Modifier,
    tone: MessageTone = MessageTone.Error,
) {
    val colors = WeTheme.colors
    val color = when (tone) {
        MessageTone.Error -> colors.danger
        MessageTone.Info -> colors.ink2
        MessageTone.Success -> colors.blue
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(color.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.Top,
    ) {
        WeIcon(WeIcons.Info, contentDescription = null, size = 15.dp, tint = color)
        Spacer(Modifier.width(8.dp))
        WeText(text = text, style = WeTheme.type.caption1, color = color, modifier = Modifier.weight(1f))
    }
}

enum class MessageTone { Error, Info, Success }

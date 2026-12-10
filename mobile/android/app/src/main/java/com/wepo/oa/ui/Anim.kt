package com.wepo.oa.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wepo.oa.ui.theme.Acid
import com.wepo.oa.ui.theme.Ink
import kotlinx.coroutines.delay

val LocalWepoReduceMotion = compositionLocalOf { false }

/**
 * 统一的按压缩放反馈：几乎所有可点击元素都通过它获得“按下回弹”的手感。
 */
fun Modifier.pressClickable(
    enabled: Boolean = true,
    pressScale: Float = 0.96f,
    onClick: () -> Unit
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduceMotion = LocalWepoReduceMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduceMotion) pressScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.62f,
            stiffness = Spring.StiffnessHigh
        ),
        label = "pressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = LocalIndication.current,
            enabled = enabled,
            onClick = onClick
        )
}

fun Modifier.pressClickableNoRipple(
    enabled: Boolean = true,
    pressScale: Float = 0.96f,
    onClick: () -> Unit
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduceMotion = LocalWepoReduceMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduceMotion) pressScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.62f,
            stiffness = Spring.StiffnessHigh
        ),
        label = "pressScale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}

/**
 * 列表 / 卡片错峰入场：淡入 + 上移，索引越大延迟越长。
 * animate=false 时直接显示，用于首屏之后的滚动项，避免长列表滑动时逐行动画造成卡顿。
 */
@Composable
fun StaggeredAppear(
    index: Int,
    modifier: Modifier = Modifier,
    key: Any? = null,
    animate: Boolean = true,
    content: @Composable () -> Unit
) {
    val reduceMotion = LocalWepoReduceMotion.current
    val shouldAnimate = animate && !reduceMotion
    if (!shouldAnimate) {
        // 首屏之后新组合的行直接渲染，跳过 AnimatedVisibility 的过渡与布局开销。
        Box(modifier = modifier) { content() }
        return
    }
    var visible by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) {
        delay((index.coerceAtMost(8) * 26).toLong())
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 10 },
        exit = fadeOut(tween(120)),
        modifier = modifier
    ) {
        content()
    }
}

@Composable
fun WepoSpinner(
    size: Dp = 26.dp,
    color: Color = Ink,
    strokeWidth: Dp = 2.dp
) {
    val reduceMotion = LocalWepoReduceMotion.current
    val transition = rememberInfiniteTransition(label = "spinner")
    val animatedAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "angle"
    )
    val angle = if (reduceMotion) 0f else animatedAngle
    Canvas(modifier = Modifier.size(size).rotate(angle)) {
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 260f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset.Zero,
            size = Size(this.size.width, this.size.height),
            style = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
        )
    }
}

/**
 * 呼吸灯：用于“已连接 / 在线”等状态点。
 */
@Composable
fun PulsingDot(
    color: Color = Acid,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalWepoReduceMotion.current
    val transition = rememberInfiniteTransition(label = "pulse")
    val animatedScale by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotScale"
    )
    val animatedAlpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotAlpha"
    )
    val scale = if (reduceMotion) 1f else animatedScale
    val alpha = if (reduceMotion) 1f else animatedAlpha
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .clip(CircleShape)
            .background(color)
    )
}

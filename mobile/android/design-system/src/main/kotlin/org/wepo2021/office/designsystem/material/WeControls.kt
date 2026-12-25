package org.wepo2021.office.designsystem.material

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withTimeout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.designsystem.token.WeSpace

/**
 * 通用点击修饰符：使用主题提供的轻量按压变深反馈（WePressIndication），无涟漪、无动画器、无常驻 graphicsLayer。
 * 列表行与卡片大量使用该修饰符，按压层只在按下/松开时重绘一次该元素，不拖慢高刷滚动；
 * 需要按压缩放反馈的场景使用 [WePressable] / [WeIconButton] 等独立组件。
 */
@Composable
fun Modifier.pressable(
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: Role = Role.Button,
    scaleDown: Float = 0.97f,
    onClickLabel: String? = null,
    haptic: WeHaptic = WeHaptic.Tap,
): Modifier {
    // 显式传入 MutableInteractionSource + 主题 indication，走非 composed 的 clickable Node 重载，
    // 避免 180+ 个可点元素各自创建 Compose 子作用域。
    val interaction = remember { MutableInteractionSource() }
    val indication = LocalIndication.current
    val haptics = rememberWeHaptics()
    return this.clickable(
        interactionSource = interaction,
        indication = indication,
        enabled = enabled,
        onClickLabel = onClickLabel,
        role = role,
        onClick = {
            if (enabled) haptics.play(haptic)
            onClick()
        },
    )
}

/**
 * 长按检测（Initial 阶段抢在子元素之前观察按下事件）：
 * - 图片、视频、链接/文件卡片等消息内部通常还有自己的可点区域，普通 detectTapGestures 在父子手势竞争时
 *   经常收不到完整按下/抬起序列，导致长按菜单很难触发；这里在 Initial 阶段只“观察”不消费，
 *   超过系统长按时长后触发回调并消费到松手，既保证长按可靠，松手时又不会再误触内部点击。
 * - 手指移动超过 touchSlop 时放弃（交还给列表滚动）。
 */
fun Modifier.weLongPress(
    enabled: Boolean = true,
    haptic: WeHaptic = WeHaptic.DoubleTick,
    onLongPress: () -> Unit,
): Modifier = composed {
    val haptics = rememberWeHaptics()
    val latestOnLongPress by rememberUpdatedState(onLongPress)
    if (!enabled) return@composed this
    this.pointerInput(enabled) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            try {
                withTimeout(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeout
                        if (!change.pressed) return@withTimeout
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@withTimeout
                    }
                }
            } catch (_: androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException) {
                haptics.play(haptic)
                latestOnLongPress()
                // 长按已触发：消费后续事件直到松手，避免内部点击在抬手时被同时触发
                while (true) {
                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                    if (event.changes.none { it.pressed }) break
                }
            }
        }
    }
}

/** 带按压弹簧的可点区域：scale 0.97 + 回弹，减少动态效果时只保留点击。 */
@Composable
fun WePressable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    role: Role = Role.Button,
    onClickLabel: String? = null,
    haptic: WeHaptic = WeHaptic.Tap,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = WeTheme.motion
    val indication = LocalIndication.current
    val haptics = rememberWeHaptics()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !motion.reduceMotion) motion.pressScale else 1f,
        animationSpec = WeMotionSpecs.press(),
        label = "pressScale",
    )
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interaction,
                indication = indication,
                enabled = enabled,
                onClickLabel = onClickLabel,
                role = role,
                onClick = {
                    if (enabled) haptics.play(haptic)
                    onClick()
                },
            ),
        content = content,
    )
}

@Composable
fun WeIconButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    haptic: WeHaptic = WeHaptic.Tap,
    content: @Composable () -> Unit,
) {
    val motion = WeTheme.motion
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val indication = LocalIndication.current
    val haptics = rememberWeHaptics()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !motion.reduceMotion) 0.88f else 1f,
        animationSpec = WeMotionSpecs.press(),
        label = "iconBtnScale",
    )
    Box(
        modifier = modifier
            .size(WeSpace.touch)
            .graphicsLayer { scaleX = scale; scaleY = scale },
        contentAlignment = Alignment.Center,
    ) {
        // 点击层与按压变深只裁成圆形；内容（含右上角未读红点）绘制在点击层之上，不再被圆形 clip 裁掉
        Box(
            Modifier
                .matchParentSize()
                .clip(CircleShape)
                .clickable(
                    interactionSource = interaction,
                    indication = indication,
                    enabled = enabled,
                    onClickLabel = label,
                    role = Role.Button,
                    onClick = {
                        if (enabled) haptics.play(haptic)
                        onClick()
                    },
                )
                .semantics { contentDescription = label },
        )
        content()
    }
}

/**
 * iOS 风格液态玻璃圆形底：半透明渐变 + 左上高光斑 + 细亮边 + 底部内阴影 + 柔和投影。
 * onDark=true 用于深色/图片页头上的浅色图标；false 用于浅色页面上的深色图标。
 */
@Composable
fun Modifier.weLiquidGlassCircle(onDark: Boolean = true): Modifier {
    val fillTop = if (onDark) Color.White.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.94f)
    val fillBottom = if (onDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.62f)
    val rim = if (onDark) Color.White.copy(alpha = 0.40f) else Color.White.copy(alpha = 0.96f)
    val shade = if (onDark) Color.Black.copy(alpha = 0.20f) else Color.Black.copy(alpha = 0.10f)
    val specular = if (onDark) 0.46f else 0.92f
    return this
        .shadow(5.dp, CircleShape, clip = false)
        .clip(CircleShape)
        .background(Brush.verticalGradient(listOf(fillTop, fillBottom)))
        .border(0.8.dp, rim, CircleShape)
        .drawBehind {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = specular), Color.Transparent),
                    center = Offset(size.width * 0.32f, size.height * 0.20f),
                    radius = size.minDimension * 0.62f,
                ),
            )
            drawCircle(
                color = shade,
                style = Stroke(width = 1.1.dp.toPx()),
                radius = size.minDimension / 2f - 1.1.dp.toPx(),
            )
        }
}

/**
 * 统一的简洁圆形返回按钮（参考 iOS 风格）：
 * - 38dp 纯白圆 + 1dp 浅灰细描边 + 轻微投影，居中黑色圆角粗折线箭头（视觉更轻巧，不压过标题）；
 * - 触摸热区为 44dp 圆形：仅圆形范围内响应，四角空白区域不触发点击，也没有矩形水波纹；
 * - 全局统一位置：所有页面顶栏左侧留白 12dp、状态栏下方 8dp（视觉圆心/圆边一致），
 *   二级页（WeHeader）与聊天、资料、查看器、条款等自定义顶栏保持同一基线；
 * - 按下时轻微缩放反馈，减少动效时保持静止。
 * 保留 onDark / tint / icon 参数以兼容既有调用方，新样式在所有背景下保持一致的简洁外观。
 */
@Composable
fun WeGlassBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "返回",
    tint: Color? = null,
    onDark: Boolean = true,
    icon: ImageVector = WeIcons.Back,
    iconSize: Dp = 18.dp,
) {
    val motion = WeTheme.motion
    val currentOnClick by rememberUpdatedState(onClick)
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberWeHaptics()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !motion.reduceMotion) 0.9f else 1f,
        animationSpec = WeMotionSpecs.press(),
        label = "backScale",
    )
    val chevronColor = Color(0xFF141414)
    Box(
        modifier = modifier
            .size(WeSpace.touch)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = minOf(size.width, size.height) / 2f
                    // 圆形热区判定：四角不响应
                    if ((down.position - center).getDistance() > radius) return@awaitEachGesture
                    down.consume()
                    val press = PressInteraction.Press(down.position)
                    interaction.tryEmit(press)
                    var released = false
                    var canceled = false
                    var upPosition = down.position
                    while (!released) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        upPosition = change.position
                        if (!change.pressed) {
                            released = true
                            change.consume()
                            break
                        }
                        // 移出圆形热区或超出触摸 slop：取消本次点击
                        if ((change.position - center).getDistance() > radius ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        ) {
                            canceled = true
                            interaction.tryEmit(PressInteraction.Cancel(press))
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                ch.consume()
                                if (!ch.pressed) break
                            }
                            released = true
                            break
                        }
                    }
                    if (released && !canceled) {
                        interaction.tryEmit(PressInteraction.Release(press))
                        if ((upPosition - center).getDistance() <= radius) {
                            // 全 App 所有页面返回按钮：点击后连续微振动两下
                            haptics.doubleTick()
                            currentOnClick()
                        }
                    }
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = label
                semanticsOnClick(label = label) {
                    currentOnClick()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .shadow(2.dp, CircleShape, clip = false)
                .clip(CircleShape)
                .background(Color.White)
                .border(1.dp, Color(0xFFE2E2E2), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (icon === WeIcons.Back) {
                Canvas(Modifier.size(19.dp)) {
                    val w = size.width
                    val h = size.height
                    val path = Path().apply {
                        moveTo(w * 0.64f, h * 0.17f)
                        lineTo(w * 0.31f, h * 0.50f)
                        lineTo(w * 0.64f, h * 0.83f)
                    }
                    drawPath(
                        path = path,
                        color = chevronColor,
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            } else {
                WeIcon(icon, contentDescription = null, size = iconSize, tint = chevronColor)
            }
        }
    }
}

enum class WeButtonVariant { Primary, Secondary, Quiet, Danger }

@Composable
fun WeButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: WeButtonVariant = WeButtonVariant.Primary,
    loading: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    haptic: WeHaptic = WeHaptic.Tap,
) {
    val colors = WeTheme.colors
    val motion = WeTheme.motion
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberWeHaptics()
    val pressed by interaction.collectIsPressedAsState()
    val indication = LocalIndication.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !loading && !motion.reduceMotion) motion.pressScale else 1f,
        animationSpec = WeMotionSpecs.press(),
        label = "btnScale",
    )
    val (bg, fg) = when (variant) {
        WeButtonVariant.Primary -> colors.header to colors.headerInk
        WeButtonVariant.Secondary -> colors.surface to colors.ink
        WeButtonVariant.Quiet -> Color.Transparent to colors.ink2
        WeButtonVariant.Danger -> colors.danger.copy(alpha = 0.12f) to colors.danger
    }
    val alpha = if (enabled && !loading) 1f else 0.45f
    Box(
        modifier = modifier
            .height(46.dp)
            .graphicsLayer { this.alpha = alpha; scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(WeRadius.r10))
            .background(bg)
            .then(
                if (variant == WeButtonVariant.Secondary) {
                    Modifier.border(1.dp, colors.line, RoundedCornerShape(WeRadius.r10))
                } else if (variant == WeButtonVariant.Primary) {
                    Modifier.drawBehind {
                        drawRoundRect(
                            color = colors.sand.copy(alpha = 0.45f),
                            topLeft = Offset(1f, 1f),
                            size = Size(size.width - 2f, size.height - 2f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(WeRadius.r10.toPx()),
                            style = Stroke(width = 1f),
                        )
                    }
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interaction,
                indication = indication,
                enabled = enabled && !loading,
                role = Role.Button,
                onClick = {
                    if (enabled && !loading) haptics.play(haptic)
                    onClick()
                },
            )
            .padding(horizontal = WeSpace.l),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (loading) {
                WeSpinner(size = 15.dp, color = fg, stroke = 1.8.dp)
                Spacer(Modifier.width(WeSpace.s))
            } else if (leading != null) {
                leading()
                Spacer(Modifier.width(WeSpace.s))
            }
            WeText(
                text = if (loading) "请稍候" else text,
                style = WeTheme.type.callout.copy(letterSpacing = 0.6.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                color = fg,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun WeTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
    error: String? = null,
    enabled: Boolean = true,
    maxLength: Int? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = WeTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val borderColor by animateColorAsState(
        targetValue = when {
            error != null -> colors.danger
            focused -> colors.ink.copy(alpha = 0.55f)
            else -> colors.line
        },
        label = "fieldBorder",
    )
    Column(modifier) {
        if (label != null) {
            WeText(
                text = label,
                style = WeTheme.type.caption1.copy(letterSpacing = 0.6.sp),
                color = colors.ink3,
                modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
            )
        }
        BasicTextField(
            value = value,
            onValueChange = { next ->
                if (maxLength == null || next.length <= maxLength) onValueChange(next)
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            textStyle = WeTheme.type.body.copy(color = colors.ink),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
            keyboardActions = KeyboardActions(onAny = { onImeAction() }),
            singleLine = true,
            interactionSource = interaction,
            cursorBrush = SolidColor(colors.ink),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            decorationBox = { inner ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(WeRadius.r10))
                        .background(colors.surface)
                        .border(1.dp, borderColor, RoundedCornerShape(WeRadius.r10))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (leading != null) {
                        leading()
                        Spacer(Modifier.width(WeSpace.s))
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            WeText(
                                text = placeholder,
                                style = WeTheme.type.body,
                                color = colors.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                    if (trailing != null) {
                        Spacer(Modifier.width(WeSpace.s))
                        trailing()
                    }
                }
            },
        )
        if (error != null) {
            WeText(
                text = error,
                style = WeTheme.type.caption1,
                color = colors.danger,
                modifier = Modifier.padding(start = 2.dp, top = 6.dp),
            )
        }
    }
}

/** 复选框：44dp 热区，选中用墨绿实心 + 勾。 */
@Composable
fun WeCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String? = null,
) {
    val colors = WeTheme.colors
    val motion = WeTheme.motion
    val haptics = rememberWeHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled && !motion.reduceMotion) 0.86f else 1f,
        animationSpec = WeMotionSpecs.press(),
        label = "checkboxPress",
    )
    val fill by animateColorAsState(
        targetValue = if (checked) colors.header else colors.surface,
        animationSpec = tween(durationMillis = 160),
        label = "checkboxFill",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) colors.header else colors.ink3.copy(alpha = 0.6f),
        animationSpec = tween(durationMillis = 160),
        label = "checkboxBorder",
    )
    // 勾选：对勾以轻微过冲的弹簧弹出，取消时快速缩回
    val checkScale = remember { Animatable(if (checked) 1f else 0f) }
    LaunchedEffect(checked) {
        if (motion.reduceMotion) {
            checkScale.snapTo(if (checked) 1f else 0f)
        } else {
            checkScale.animateTo(if (checked) 1f else 0f, WeMotionSpecs.bouncy())
        }
    }
    Box(
        modifier = modifier
            .size(44.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Checkbox,
                onClick = {
                    if (enabled) haptics.selection()
                    onCheckedChange(!checked)
                },
            )
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(WeRadius.r8))
                .background(fill)
                .border(1.dp, borderColor, RoundedCornerShape(WeRadius.r8)),
            contentAlignment = Alignment.Center,
        ) {
            // 勾选缩放动画只在绘制层读取：常驻组合、逐帧不触发重组
            WeIcon(
                WeIcons.Check,
                contentDescription = null,
                size = 13.dp,
                tint = colors.headerInk,
                modifier = Modifier.graphicsLayer {
                    val s = checkScale.value
                    scaleX = s
                    scaleY = s
                    alpha = s.coerceIn(0f, 1f)
                },
            )
        }
    }
}

@Composable
fun WeSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String? = null,
) {
    val colors = WeTheme.colors
    val motion = WeTheme.motion
    val haptics = rememberWeHaptics()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val track by animateColorAsState(
        targetValue = if (checked) colors.header else colors.surfaceSunken,
        animationSpec = tween(durationMillis = 180),
        label = "switchTrack",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) colors.header else colors.line,
        animationSpec = tween(durationMillis = 180),
        label = "switchBorder",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) colors.headerInk else colors.surface,
        animationSpec = tween(durationMillis = 180),
        label = "switchThumbColor",
    )
    // iOS 开关手感：按下时拇指横向拉长，松手回弹归位；切换带轻微触感
    val thumbWidth by animateDpAsState(
        targetValue = if (pressed && enabled && !motion.reduceMotion) 30.dp else 24.dp,
        animationSpec = WeMotionSpecs.snappy(),
        label = "switchThumbWidth",
    )
    val thumbX by animateDpAsState(
        targetValue = if (checked) 46.dp - 2.dp - thumbWidth else 2.dp,
        animationSpec = WeMotionSpecs.snappy(),
        label = "switchThumbX",
    )
    Box(
        modifier = modifier
            .size(52.dp, 44.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onClick = {
                    if (enabled) haptics.selection()
                    onCheckedChange(!checked)
                },
            )
            .semantics { if (label != null) contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(46.dp)
                .height(28.dp)
                .clip(CircleShape)
                .background(track)
                .border(1.dp, borderColor, CircleShape),
        ) {
            Box(
                Modifier
                    .padding(top = 2.dp)
                    .size(width = thumbWidth, height = 24.dp)
                    .graphicsLayer { translationX = thumbX.toPx() }
                    .shadow(1.dp, CircleShape)
                    .background(thumbColor, CircleShape),
            )
        }
    }
}

@Composable
fun WeChip(text: String, modifier: Modifier = Modifier, tone: Color? = null) {
    val colors = WeTheme.colors
    val fg = tone ?: colors.ink2
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(WeRadius.r8))
            .background(fg.copy(alpha = 0.10f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        WeText(
            text = text,
            style = WeTheme.type.caption2,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
fun WeDivider(modifier: Modifier = Modifier, inset: Dp = 0.dp) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = inset)
            .height(1.dp)
            .background(WeTheme.colors.line),
    )
}

/** 44dp 高、可带说明副文的列表行。 */
@Composable
fun WeListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    meta: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    showChevron: Boolean = false,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
) {
    val colors = WeTheme.colors
    // iOS 列表行按压：无涟漪，按下出现一层极淡的墨色高亮，松手淡出
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptics = rememberWeHaptics()
    val highlight by animateColorAsState(
        targetValue = if (pressed && onClick != null) colors.ink.copy(alpha = 0.055f) else Color.Transparent,
        animationSpec = tween(durationMillis = if (pressed) 70 else 220),
        label = "listRowHighlight",
    )
    val base = modifier
        .fillMaxWidth()
        .defaultMinSize(minHeight = WeSpace.touch)
        .background(highlight)
    val clickable = if (onClick != null) {
        base.clickable(
            interactionSource = interaction,
            indication = null,
            role = Role.Button,
            onClick = {
                haptics.tap()
                onClick()
            },
        )
    } else {
        base
    }
    Row(
        modifier = clickable.padding(padding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(WeSpace.m))
        }
        Column(Modifier.weight(1f)) {
            WeText(
                text = title,
                style = WeTheme.type.headline,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(3.dp))
                WeText(
                    text = subtitle,
                    style = WeTheme.type.subhead,
                    color = colors.ink2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (meta != null) {
            Spacer(Modifier.width(WeSpace.s))
            WeText(
                text = meta,
                style = WeTheme.type.caption1,
                color = colors.ink3,
                maxLines = 1,
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(WeSpace.s))
            trailing()
        }
        if (showChevron) {
            Spacer(Modifier.width(WeSpace.xs))
            WeIcon(WeIcons.ChevronRight, contentDescription = null, size = 15.dp, tint = colors.ink3)
        }
    }
}

/** 头像：纸面底 + 沙金细环 + 首字，无外部图片时也不空。 */
@Composable
fun WeAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    url: String? = null,
    badge: Int? = null,
    online: Boolean = false,
) {
    val colors = WeTheme.colors
    val density = LocalDensity.current
    // 头像按显示尺寸解码（而非统一 720px），列表滚动时解码更快、内存更省
    val avatarTargetPx = with(density) { size.roundToPx() }.coerceIn(64, 512)
    val initial = name.trim().takeLast(2).take(1).ifBlank { "·" }
    val dotBrush = rememberAvatarDotBrush()
    Box(modifier.size(size)) {
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(colors.accentSoft)
                .border(1.dp, colors.sand.copy(alpha = 0.7f), CircleShape)
                .drawBehind {
                    // 平铺一张小瓦片代替逐圆点绘制，减少每帧绘制指令数量
                    drawRect(brush = dotBrush)
                },
            contentAlignment = Alignment.Center,
        ) {
            if (url.isNullOrBlank()) {
                WeText(
                    text = initial,
                    style = WeTheme.type.headline.copy(fontSize = (size.value * 0.36f).sp),
                    color = colors.ink,
                )
            } else {
                WeAsyncImage(
                    url = url,
                    contentDescription = null,
                    modifier = Modifier.size(size).clip(CircleShape),
                    targetWidthPx = avatarTargetPx,
                    animatePlaceholder = false,
                )
            }
        }
        if (badge != null && badge > 0) {
            // 头像未读数字徽章：小头像自动缩一点，避免压住头像主体
            val factor = if (size.value < 38f) 0.84f else 1f
            WeBadge(
                count = badge,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (size.value * 0.18f).dp, y = (-(size.value * 0.12f)).dp)
                    .graphicsLayer {
                        if (factor != 1f) {
                            scaleX = factor
                            scaleY = factor
                            transformOrigin = TransformOrigin(1f, 0f)
                        }
                    },
            )
        }
        if (online) {
            // 在线绿点：带一圈页面底色描边，落在浅色/深色头像上都清晰
            val dot = (size.value * 0.26f).coerceIn(9f, 14f)
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(dot.dp)
                    .clip(CircleShape)
                    .background(colors.page)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF34A853)),
            )
        }
    }
}

/**
 * 全 App 统一数字徽章（红点提醒）：
 * - 赤珊瑚三段渐变 + 上半部高光 + 白色细环 + 柔和投影，白字加粗，任何底色上都清晰精致；
 * - 永远显示数字，超过 99 显示 99+；单数字接近正圆，多数字自动拉成胶囊；
 * - [muted] 为免打扰会话的灰阶版本，同样显示数字；
 * - [compact] 贴图标角落的小尺寸版本（16dp），尽量少遮挡图标本体，用于底部 Tab / 侧栏 / 工作台图标 / 页头铃铛；
 * - count <= 0 时不渲染。
 */
@Composable
fun WeBadge(count: Int, modifier: Modifier = Modifier, muted: Boolean = false, compact: Boolean = false) {
    if (count <= 0) return
    val motion = WeTheme.motion
    // 仅在未读数量增加时轻弹一下；首次出现/切页重建不再触发弹跳，避免整屏徽章同时动画造成卡顿
    val pop = remember { Animatable(1f) }
    var popping by remember { mutableStateOf(false) }
    var lastCount by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(count) {
        val previous = lastCount
        lastCount = count
        if (!motion.reduceMotion && previous != null && count > previous) {
            popping = true
            pop.snapTo(0.65f)
            pop.animateTo(1f, WeMotionSpecs.bouncy())
            popping = false
        } else if (motion.reduceMotion) {
            pop.snapTo(1f)
        }
    }
    val text = if (count > 99) "99+" else count.toString()
    val long = text.length >= 3
    val shape = CircleShape
    val gradient = if (muted) {
        Brush.verticalGradient(listOf(Color(0xFFB8BDC6), Color(0xFF8B929C)))
    } else {
        Brush.linearGradient(listOf(Color(0xFFFF7D6B), Color(0xFFEE2A45), Color(0xFFC8102E)))
    }
    val glow = if (muted) Color.Black.copy(alpha = 0.22f) else Color(0xFFE0223C).copy(alpha = 0.5f)
    val minSide = if (compact) 16.dp else 19.dp
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = minSide, minHeight = minSide)
            .then(
                if (popping) {
                    Modifier.graphicsLayer {
                        val s = pop.value.coerceIn(0f, 1.2f)
                        scaleX = s
                        scaleY = s
                        alpha = pop.value.coerceIn(0f, 1f)
                    }
                } else {
                    Modifier
                },
            )
            .then(
                if (compact) {
                    Modifier
                } else {
                    Modifier.shadow(
                        elevation = if (muted) 1.dp else 3.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = glow,
                        spotColor = glow,
                    )
                },
            )
            .clip(shape)
            .background(gradient)
            .drawBehind {
                // 上半部高光：让徽章像一颗有弧度的宝石，而不是平涂色块
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.34f),
                        0.56f to Color.Transparent,
                    ),
                )
            }
            .border(
                width = if (compact) 1.dp else 1.2.dp,
                color = if (muted) Color.White.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.92f),
                shape = shape,
            )
            .padding(
                horizontal = when {
                    long -> if (compact) 3.5.dp else 5.dp
                    text.length == 2 -> if (compact) 3.5.dp else 4.5.dp
                    else -> if (compact) 1.5.dp else 2.dp
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        WeText(
            text = text,
            style = WeTheme.type.caption2.copy(
                fontSize = when {
                    long -> if (compact) 7.5.sp else 9.sp
                    compact -> 9.sp
                    else -> 10.5.sp
                },
                lineHeight = when {
                    long -> if (compact) 8.sp else 10.sp
                    compact -> 10.sp
                    else -> 12.sp
                },
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.sp,
            ),
            color = Color.White,
            maxLines = 1,
        )
    }
}

/**
 * 官方认证蓝色徽章（常任理事会成员）：白环 + 蓝色宝石渐变 + 顶部高光投影 + 手绘圆头白色对勾，
 * 统一用于聊天列表 / 通讯录 / 聊天页头 / 搜索结果 / 群成员 / 我的资料卡，小尺寸下依然清晰。
 */
@Composable
fun WeVerifiedBadge(size: Dp = 16.dp, modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "官方认证" },
    ) {
        val w = this.size.width
        val h = this.size.height
        val c = Offset(w / 2f, h / 2f)
        val r = w / 2f
        // 柔和蓝色投影
        drawCircle(
            color = Color(0xFF1D6FE8).copy(alpha = 0.30f),
            radius = r * 0.96f,
            center = Offset(c.x, c.y + h * 0.06f),
        )
        // 白色外环
        drawCircle(color = Color.White, radius = r * 0.98f, center = c)
        // 蓝色渐变主体
        val inner = r * 0.84f
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF66B6FF), Color(0xFF2F80ED), Color(0xFF1A5BD4)),
                start = Offset(w * 0.14f, h * 0.08f),
                end = Offset(w * 0.86f, h * 0.94f),
            ),
            radius = inner,
            center = c,
        )
        // 上半部高光，增加宝石质感
        drawCircle(
            brush = Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.34f), Color.Transparent),
                startY = 0f,
                endY = h * 0.56f,
            ),
            radius = inner,
            center = c,
        )
        // 圆头白色对勾
        val check = Path().apply {
            moveTo(w * 0.29f, h * 0.52f)
            lineTo(w * 0.44f, h * 0.67f)
            lineTo(w * 0.72f, h * 0.35f)
        }
        drawPath(
            path = check,
            color = Color.White,
            style = Stroke(
                width = w * 0.14f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

/** 纸面卡片：用于表单分组与内容块，不用阴影，靠明度差分层。 */
@Composable
fun WeCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScopeAlias.() -> Unit,
) {
    val colors = WeTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(WeRadius.r12))
            .background(colors.surface)
            .border(1.dp, colors.line.copy(alpha = 0.7f), RoundedCornerShape(WeRadius.r12))
            .padding(padding),
        content = content,
    )
}

typealias ColumnScopeAlias = androidx.compose.foundation.layout.ColumnScope

/** 行内键值对。 */
@Composable
fun WeKeyValueRow(key: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top,
    ) {
        WeText(
            text = key,
            style = WeTheme.type.subhead,
            color = WeTheme.colors.ink3,
            modifier = Modifier.width(84.dp),
        )
        WeText(
            text = value,
            style = WeTheme.type.subhead,
            color = WeTheme.colors.ink,
            modifier = Modifier.weight(1f),
        )
    }
}

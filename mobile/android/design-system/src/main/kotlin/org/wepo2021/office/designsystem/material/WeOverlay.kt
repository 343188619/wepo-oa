package org.wepo2021.office.designsystem.material

import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import org.wepo2021.office.designsystem.token.WeSpace

/**
 * 统一把弹窗/全局浮层的系统栏配置为透明沉浸式，避免任何设备上弹出 Dialog 时：
 * - 顶部状态栏突然变成黑色背景；
 * - 底部全面屏手势条区域出现黑色区块。
 * 同时关闭系统对比度蒙层、延展到刘海/挖孔区域，并让底层页面内容透出。
 */
@Composable
fun ConfigureWeEdgeToEdgeWindow(
    notTouchable: Boolean = false,
    notFocusable: Boolean = false,
) {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        window.setDimAmount(0f)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        // 与 Activity 主窗口保持一致：声明由窗口绘制系统栏背景（配合透明色），
        // 不再使用 LAYOUT_NO_LIMITS（该标记会让 SystemUI 把弹窗当成非沉浸式窗口，
        // 从而在状态栏与底部手势条区域强制铺黑底）。
        var flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
        if (notFocusable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        window.addFlags(flags)
        window.clearFlags(
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
                WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION,
        )
        if (notTouchable) {
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        }
        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        applyDialogSystemBarStyle(window)
        // 窗口刚创建时 decor 可能尚未 attach，attach 后再补一次外观设置，确保浅色图标/透明栏生效
        window.decorView.post { applyDialogSystemBarStyle(window) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        window.attributes = window.attributes.apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // 不因任何系统栏 insets 收缩内容，内容始终铺满全屏
                fitInsetsTypes = 0
                fitInsetsSides = 0
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
            }
        }
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
    }
}

/** 弹窗窗口统一与主界面一致的沉浸式系统栏外观：浅色图标（深底）+ 透明背景 + 内容延展到系统栏区域。 */
private fun applyDialogSystemBarStyle(window: android.view.Window) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        window.setDecorFitsSystemWindows(false)
        val controller = window.insetsController ?: return
        controller.setSystemBarsAppearance(
            0,
            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
        )
        controller.systemBarsBehavior =
            android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    } else {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (window.decorView.systemUiVisibility and
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv() and
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()) or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }
}

@Composable
fun WeScrim(onDismiss: () -> Unit) {
    val colors = WeTheme.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.canvas.copy(alpha = if (colors.isDark) 0.72f else 0.46f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    )
}

/** 对话框：宽屏限宽居中，绝不在横屏铺满。 */
@Composable
fun WeDialog(
    title: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    message: String? = null,
    dismissText: String? = "取消",
    destructive: Boolean = false,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    // iOS 系统弹窗手感：遮罩淡入 + 卡片从 0.88 弹簧放大到 1.0（轻微过冲），减少动态效果时直接呈现
    val motion = WeTheme.motion
    val enter = remember { Animatable(if (motion.reduceMotion) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (motion.reduceMotion) enter.snapTo(1f)
        else enter.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 480f))
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ConfigureWeEdgeToEdgeWindow()
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = enter.value.coerceIn(0f, 1f) },
            ) {
                WeScrim(onDismiss)
            }
            val colors = WeTheme.colors
            // 弹窗最高不超过屏幕的 86%，标题与按钮固定，中间说明/内容可独立滚动，避免长文案被裁切
            val maxDialogHeight = LocalConfiguration.current.screenHeightDp.dp * 0.86f
            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .heightIn(max = maxDialogHeight)
                    .padding(horizontal = 28.dp)
                    .graphicsLayer {
                        val p = enter.value
                        val s = 0.88f + 0.12f * p
                        scaleX = s
                        scaleY = s
                        alpha = p.coerceIn(0f, 1f)
                    }
                    .clip(RoundedCornerShape(WeRadius.r22))
                    .background(colors.surface)
                    .padding(20.dp),
            ) {
                WeText(text = title, style = WeTheme.type.title3, color = colors.ink)
                if (message != null || content != null) {
                    Column(
                        Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        if (message != null) {
                            Spacer(Modifier.height(10.dp))
                            WeText(text = message, style = WeTheme.type.subhead, color = colors.ink2)
                        }
                        content?.let {
                            Spacer(Modifier.height(12.dp))
                            it()
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (dismissText != null) {
                        WeButton(
                            text = dismissText,
                            onClick = onDismiss,
                            variant = WeButtonVariant.Secondary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    WeButton(
                        text = confirmText,
                        onClick = onConfirm,
                        variant = if (destructive) WeButtonVariant.Danger else WeButtonVariant.Primary,
                        haptic = if (destructive) WeHaptic.Heavy else WeHaptic.Tap,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * 底部弹层宿主状态：挂在应用根节点（WepoRoot）。
 * 调用方仍可照旧用 `if (show) WeSheet(...) { ... }` 条件渲染；当调用方把 WeSheet 从组合中移除时，
 * 宿主会保留最后一次内容并把弹层「缩回」屏幕底部后再真正卸载，而不是瞬间消失。
 */
class SheetHostState {
    internal val entries = mutableStateListOf<SheetEntry>()

    internal fun newEntry(): SheetEntry = SheetEntry()

    internal fun attach(entry: SheetEntry) {
        if (entry !in entries) entries.add(entry)
        entry.exiting = false
    }

    internal fun detach(entry: SheetEntry) {
        if (entry in entries) entry.exiting = true
    }

    internal fun remove(entry: SheetEntry) {
        entries.remove(entry)
    }
}

internal class SheetSpec(
    val title: String?,
    val subtitle: String?,
    val onDismiss: () -> Unit,
    val content: @Composable ColumnScope.() -> Unit,
)

internal class SheetEntry {
    var spec by mutableStateOf<SheetSpec>(SheetSpec(null, null, {}, {}))
    var exiting by mutableStateOf(false)
}

val LocalSheetHost = compositionLocalOf<SheetHostState?> { null }

/** 全局弹层宿主：渲染当前栈顶底部弹层，负责滑入与关闭时缩回动画。 */
@Composable
fun WeSheetHost(host: SheetHostState) {
    val entry = host.entries.lastOrNull() ?: return
    key(entry) {
        PortalSheet(entry = entry, onFinished = { host.remove(entry) })
    }
}

/**
 * 底部浮层：限宽 640dp、限高 90%，键盘弹出时整体上推。
 * - 弹出：从屏幕底部滑入；
 * - 关闭（点击遮罩、返回键、内容里的关闭/取消/确认等任何让调用方卸载弹层的操作）：
 *   先播放缩回屏幕底部的退场动画 + 遮罩淡出，动画结束后才真正关闭。
 */
@Composable
fun WeSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val host = LocalSheetHost.current
    if (host == null) {
        // 兜底：未挂宿主（如预览/独立使用）时退回旧的内联实现
        LegacyWeSheet(onDismiss, title, subtitle, content)
        return
    }
    val entry = remember { host.newEntry() }
    SideEffect {
        entry.spec = SheetSpec(title, subtitle, onDismiss, content)
    }
    DisposableEffect(entry) {
        host.attach(entry)
        onDispose { host.detach(entry) }
    }
}

@Composable
private fun PortalSheet(entry: SheetEntry, onFinished: () -> Unit) {
    val colors = WeTheme.colors
    val reduceMotion = WeTheme.motion.reduceMotion
    val spec = entry.spec
    var sheetHeight by remember { mutableIntStateOf(0) }
    val progress = remember { Animatable(0f) }
    // iOS 弹层下滑关闭：按住顶部区域（把手/标题）向下拖动，松手按距离或速度决定关闭或弹回
    val dragY = remember { Animatable(0f) }
    val dragScope = rememberCoroutineScope()
    val currentOnFinished by androidx.compose.runtime.rememberUpdatedState(onFinished)
    val currentOnDismiss by androidx.compose.runtime.rememberUpdatedState(spec.onDismiss)
    // 进入：从底部滑上来；退出：从当前位置缩回屏幕底部，动画完成后才卸载弹层
    LaunchedEffect(entry.exiting) {
        if (!entry.exiting) {
            dragY.snapTo(0f)
            if (reduceMotion) progress.snapTo(1f)
            else progress.animateTo(1f, WeMotionSpecs.sheet())
        } else {
            if (reduceMotion) progress.snapTo(0f)
            else progress.animateTo(0f, tween(durationMillis = 240, easing = FastOutSlowInEasing))
            currentOnFinished()
        }
    }
    val scrimInteraction = remember { MutableInteractionSource() }
    Dialog(
        onDismissRequest = { if (!entry.exiting) currentOnDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ConfigureWeEdgeToEdgeWindow()
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            // 遮罩跟随进度淡入淡出；下拉弹层时同步变淡
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val h = if (sheetHeight > 0) sheetHeight.toFloat() else 1000f
                        val dragFade = 1f - (dragY.value / h * 0.45f).coerceIn(0f, 0.45f)
                        alpha = progress.value.coerceIn(0f, 1f) * dragFade
                    }
                    .background(colors.canvas.copy(alpha = if (colors.isDark) 0.72f else 0.46f))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        enabled = !entry.exiting,
                        onClick = { if (!entry.exiting) currentOnDismiss() },
                    ),
            )
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // 横屏（平板/手机横屏）：底部弹层收窄为居中的圆角卡片，避免在超宽屏上被拉伸成一条巨幅面板；
                // 竖屏保持通栏底部弹层（最大 640dp）。
                val landscape = maxWidth > maxHeight && maxWidth >= 640.dp
                val sheetMaxWidth = 560.dp
                val sideMargin = if (landscape) 24.dp else 0.dp
                val bottomMargin = if (landscape) 12.dp else 0.dp
                val corner = WeRadius.r22
                val shape = RoundedCornerShape(
                    topStart = corner,
                    topEnd = corner,
                    bottomStart = if (landscape) corner else 0.dp,
                    bottomEnd = if (landscape) corner else 0.dp,
                )
                val maxSheet = maxHeight * if (landscape) 0.86f else 0.9f
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = sideMargin, end = sideMargin, bottom = bottomMargin)
                        .then(if (landscape) Modifier.widthIn(max = sheetMaxWidth) else Modifier)
                        .fillMaxWidth()
                        .onSizeChanged { sheetHeight = it.height }
                        .graphicsLayer {
                            val p = progress.value.coerceIn(0f, 1f)
                            // 用实测弹层高度做位移：退场时完整缩回屏幕底部之外（首帧尚未测量时用兜底高度）
                            val h = if (sheetHeight > 0) sheetHeight.toFloat() else 1000f
                            translationY = (1f - p) * h + dragY.value
                        }
                        .imePadding()
                        .navigationBarsPadding()
                        .clip(shape)
                        .background(colors.surface)
                        .drawBehind {
                            drawRoundRect(
                                color = colors.sand.copy(alpha = 0.5f),
                                topLeft = Offset(0.5f, 0.5f),
                                size = Size(size.width - 1f, size.height),
                                cornerRadius = CornerRadius(WeRadius.r22.toPx()),
                                style = Stroke(width = 1f),
                            )
                        }
                        .heightIn(max = maxSheet),
                ) {
                    // 顶部可拖拽区：把手 + 标题 + 副标题，向下拖动可关闭弹层
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .pointerInput(entry.exiting, sheetHeight) {
                                if (entry.exiting) return@pointerInput
                                val tracker = VelocityTracker()
                                detectVerticalDragGestures(
                                    onDragStart = {
                                        tracker.resetTracking()
                                    },
                                    onVerticalDrag = { change, dragAmount ->
                                        change.consume()
                                        tracker.addPosition(change.uptimeMillis, change.position)
                                        dragScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                            dragY.snapTo((dragY.value + dragAmount).coerceAtLeast(0f))
                                        }
                                    },
                                    onDragEnd = {
                                        val h = if (sheetHeight > 0) sheetHeight.toFloat() else 1000f
                                        val vy = tracker.calculateVelocity().y
                                        if (dragY.value > h * 0.22f || (vy > 1250f && dragY.value > 16f)) {
                                            currentOnDismiss()
                                        } else {
                                            dragScope.launch {
                                                dragY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 480f))
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        dragScope.launch {
                                            dragY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 480f))
                                        }
                                    },
                                )
                            },
                    ) {
                        Box(
                            Modifier
                                .padding(top = 8.dp)
                                .width(38.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(colors.line)
                                .align(Alignment.CenterHorizontally),
                        )
                        if (spec.title != null) {
                            WeText(
                                text = spec.title,
                                style = WeTheme.type.title3,
                                color = colors.ink,
                                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
                            )
                        }
                        if (spec.subtitle != null) {
                            Spacer(Modifier.height(6.dp))
                            WeText(
                                text = spec.subtitle,
                                style = WeTheme.type.subhead,
                                color = colors.ink2,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                    ) {
                        spec.content.invoke(this)
                    }
                }
            }
        }
    }
}

/** 未挂宿主时的内联兜底实现（保留旧行为）。 */
@Composable
private fun LegacyWeSheet(
    onDismiss: () -> Unit,
    title: String?,
    subtitle: String?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = WeTheme.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ConfigureWeEdgeToEdgeWindow()
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { entered = true }
        val progress by animateFloatAsState(
            targetValue = if (entered) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.9f, stiffness = 420f),
            label = "sheetIn",
        )
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            WeScrim(onDismiss)
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val landscape = maxWidth > maxHeight && maxWidth >= 640.dp
                val sheetMaxWidth = 560.dp
                val sideMargin = if (landscape) 24.dp else 0.dp
                val bottomMargin = if (landscape) 12.dp else 0.dp
                val corner = WeRadius.r22
                val shape = RoundedCornerShape(
                    topStart = corner,
                    topEnd = corner,
                    bottomStart = if (landscape) corner else 0.dp,
                    bottomEnd = if (landscape) corner else 0.dp,
                )
                val maxSheet = maxHeight * if (landscape) 0.86f else 0.9f
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = sideMargin, end = sideMargin, bottom = bottomMargin)
                        .then(if (landscape) Modifier.widthIn(max = sheetMaxWidth) else Modifier)
                        .fillMaxWidth()
                        .graphicsLayer { translationY = (1f - progress) * 260f; alpha = progress }
                        .imePadding()
                        .navigationBarsPadding()
                        .clip(shape)
                        .background(colors.surface)
                        .heightIn(max = maxSheet),
                ) {
                    Box(
                        Modifier
                            .padding(top = 8.dp)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.line)
                            .align(Alignment.CenterHorizontally),
                    )
                    if (title != null) {
                        WeText(
                            text = title,
                            style = WeTheme.type.title3,
                            color = colors.ink,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
                        )
                    }
                    if (subtitle != null) {
                        Spacer(Modifier.height(6.dp))
                        WeText(
                            text = subtitle,
                            style = WeTheme.type.subhead,
                            color = colors.ink2,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        content = content,
                    )
                }
            }
        }
    }
}

/** 轻提示：短句、可手动关闭，不遮挡主要操作。 */
@Composable
fun WeSnackbar(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    tone: MessageTone = MessageTone.Info,
) {
    val colors = WeTheme.colors
    val toneColor = when (tone) {
        MessageTone.Error -> colors.danger
        MessageTone.Info -> colors.ink
        MessageTone.Success -> colors.blue
    }
    Row(
        modifier = modifier
            .widthIn(max = 560.dp)
            .clip(RoundedCornerShape(WeRadius.r12))
            .background(colors.surface)
            .drawBehind {
                drawRoundRect(
                    color = toneColor.copy(alpha = 0.35f),
                    cornerRadius = CornerRadius(WeRadius.r12.toPx()),
                    style = Stroke(width = 1f),
                )
            }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeText(text = text, style = WeTheme.type.subhead, color = colors.ink, modifier = Modifier.weight(1f))
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(0.dp))
            WeText(
                text = actionText,
                style = WeTheme.type.subhead,
                color = toneColor,
                textAlign = TextAlign.End,
                modifier = Modifier.pressable(onClick = onAction).padding(6.dp),
            )
        } else {
            WeIconButton(label = "关闭", onClick = onDismiss, modifier = Modifier.height(44.dp)) {
                WeIcon(WeIcons.Close, contentDescription = null, size = 15.dp, tint = colors.ink3)
            }
        }
    }
}

/** 全屏遮罩：用于冻结账号、强制更新等不可跳过状态。 */
@Composable
fun WeBlockingOverlay(
    title: String,
    message: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = WeTheme.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.canvas.copy(alpha = 0.94f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .padding(28.dp)
                .clip(RoundedCornerShape(WeRadius.r22))
                .background(colors.page)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WeIcon(WeIcons.Lock, contentDescription = null, size = 28.dp, tint = colors.ink2)
            Spacer(Modifier.height(14.dp))
            WeText(text = title, style = WeTheme.type.title3, color = colors.ink, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            WeText(text = message, style = WeTheme.type.subhead, color = colors.ink2, textAlign = TextAlign.Center)
            extra?.let {
                Spacer(Modifier.height(14.dp))
                it()
            }
            if (actionText != null && onAction != null) {
                Spacer(Modifier.height(20.dp))
                WeButton(text = actionText, onClick = onAction, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

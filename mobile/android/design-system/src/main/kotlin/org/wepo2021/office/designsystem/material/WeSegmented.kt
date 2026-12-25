package org.wepo2021.office.designsystem.material

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.wepo2021.office.designsystem.theme.WeTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * iOS 风格分段控件：全 App 所有横向选项（顶部筛选、表单单选等）统一使用。
 *
 * - 选中项下方是一枚独立的胶囊滑块：切换选中项时滑块平移到新位置（不是先消失再出现）；
 * - 支持直接点击任意选项切换；
 * - 长按滑块（或任意选项）「拿起」滑块：滑块放大并跟随手指移动；
 * - 拖动到其它选项上方时滑块自动缩小并吸附到该选项上，松手即选中（类似 iOS 的分段拖动选择）；
 * - 在纵向滚动容器里，未到长按时长就被父容器接管的拖动不会被误判为长按，不影响页面滚动；
 * - [fillWidth] 为 true 时平分整行宽度，否则按文字宽度自适应排列。
 */
@Composable
fun WeSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
    enabled: Boolean = true,
) {
    if (options.isEmpty()) return
    val colors = WeTheme.colors
    val reduceMotion = WeTheme.motion.reduceMotion
    val density = LocalDensity.current
    val haptics = rememberWeHaptics()
    val animScope = rememberCoroutineScope()
    val safeSelected = selectedIndex.coerceIn(0, options.lastIndex)
    val currentSelected by rememberUpdatedState(safeSelected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val bounds = remember { mutableStateMapOf<Int, Rect>() }
    var layoutVersion by remember { mutableIntStateOf(0) }
    var trackWidth by remember { mutableFloatStateOf(0f) }
    var trackHeight by remember { mutableFloatStateOf(0f) }
    val pillX = remember { Animatable(0f) }
    val pillWidth = remember { Animatable(0f) }
    val pillScale = remember { Animatable(1f) }
    var pillPlaced by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var hoverIndex by remember { mutableStateOf<Int?>(null) }
    // 拖动经过选项间隙时：滑块不靠动画而是直接跟随手指（避免在受限挂起作用域里操作 Animatable）
    var followX by remember { mutableStateOf<Float?>(null) }
    var followWidth by remember { mutableFloatStateOf(0f) }

    val settleSpec = spring<Float>(dampingRatio = 0.78f, stiffness = 480f)

    // 选项数量变化时清掉多余索引的测量值
    LaunchedEffect(options.size) {
        val stale = bounds.keys.filter { it !in options.indices }
        stale.forEach { bounds.remove(it) }
    }

    // 外部选中项变化 / 首次测量 / 文字宽度变化：滑块平移到选中项
    LaunchedEffect(safeSelected, options.size, layoutVersion) {
        if (dragging) return@LaunchedEffect
        val target = bounds[safeSelected] ?: return@LaunchedEffect
        when {
            !pillPlaced -> {
                pillX.snapTo(target.left)
                pillWidth.snapTo(target.width)
                pillScale.snapTo(1f)
                pillPlaced = true
            }
            reduceMotion -> {
                pillX.snapTo(target.left)
                pillWidth.snapTo(target.width)
            }
            else -> {
                launch { pillX.animateTo(target.left, settleSpec) }
                launch { pillWidth.animateTo(target.width, settleSpec) }
            }
        }
    }

    fun indexAt(x: Float): Int? {
        for (i in options.indices) {
            val b = bounds[i] ?: continue
            if (x >= b.left && x <= b.right) return i
        }
        return null
    }

    fun nearestIndex(x: Float): Int {
        var best = currentSelected.coerceIn(0, options.lastIndex)
        var bestDist = Float.MAX_VALUE
        for (i in options.indices) {
            val b = bounds[i] ?: continue
            val d = abs(x - b.center.x)
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }

    val gestureModifier = Modifier.pointerInput(enabled, options.size) {
        if (!enabled || options.size <= 1) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val downX = down.position.x
            // 先等一个长按超时：超时前抬手 = 点击；被父容器（滚动）接管 = 放弃
            var tapUp: PointerInputChange? = null
            var finishedBeforeTimeout = false
            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                tapUp = waitForUpOrCancellation()
                finishedBeforeTimeout = true
            }
            if (finishedBeforeTimeout) {
                val up = tapUp
                if (up != null) {
                    val idx = indexAt(up.position.x)
                    if (idx != null && idx != currentSelected) {
                        haptics.selection()
                        currentOnSelect(idx)
                    }
                }
                return@awaitEachGesture
            }

            // —— 长按：拿起滑块 ——
            val base = indexAt(downX) ?: currentSelected
            val scaleUp = 1.15f
            dragging = true
            hoverIndex = base
            followX = null
            haptics.longPress()
            val baseRect = bounds[base]
            animScope.launch {
                if (baseRect != null) {
                    pillX.animateTo(baseRect.left, tween(120))
                    pillWidth.animateTo(baseRect.width, tween(120))
                }
            }
            animScope.launch {
                pillScale.animateTo(
                    targetValue = scaleUp,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = 640f),
                )
            }

            var leftBase = false
            var pointerX = downX
            var released = false
            while (!released) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                pointerX = change.position.x
                change.consume()
                if (!change.pressed) {
                    released = true
                    break
                }
                val baseBounds = bounds[base]
                if (!leftBase && baseBounds != null &&
                    (pointerX < baseBounds.left || pointerX > baseBounds.right)
                ) {
                    leftBase = true
                }
                if (!leftBase) continue
                val target = indexAt(pointerX)
                if (target != hoverIndex) {
                    hoverIndex = target
                    if (target != null) {
                        val b = bounds[target] ?: continue
                        haptics.selection()
                        // 手拖到某个选项上：滑块缩小并吸附到该选项
                        val prevFollow = followX
                        followX = null
                        animScope.launch {
                            if (prevFollow != null) pillX.snapTo(prevFollow)
                            launch { pillScale.animateTo(1f, tween(110)) }
                            launch { pillX.animateTo(b.left, spring(dampingRatio = 0.86f, stiffness = 680f)) }
                            launch { pillWidth.animateTo(b.width, spring(dampingRatio = 0.86f, stiffness = 680f)) }
                        }
                    } else {
                        // 离开选项间隙：滑块放大并跟随手指
                        val w = pillWidth.value
                        followWidth = w
                        val maxX = (trackWidth - w).coerceAtLeast(0f)
                        followX = (pointerX - w / 2f).coerceIn(0f, maxX)
                        animScope.launch {
                            pillWidth.snapTo(w)
                            pillScale.animateTo(scaleUp, tween(110))
                        }
                    }
                }
                if (target == null) {
                    val w = followWidth
                    val maxX = (trackWidth - w).coerceAtLeast(0f)
                    followX = (pointerX - w / 2f).coerceIn(0f, maxX)
                }
            }

            // —— 松手：落位到命中选项（间隙中则取最近项） ——
            val target = hoverIndex ?: nearestIndex(pointerX)
            val prevFollow = followX
            val prevFollowWidth = followWidth
            followX = null
            dragging = false
            hoverIndex = null
            if (reduceMotion) {
                bounds[target]?.let { b ->
                    animScope.launch {
                        if (prevFollow != null) pillX.snapTo(prevFollow)
                        pillX.snapTo(b.left)
                        pillWidth.snapTo(b.width)
                        pillScale.snapTo(1f)
                    }
                }
            } else {
                animScope.launch {
                    if (prevFollow != null) {
                        pillX.snapTo(prevFollow)
                        if (prevFollowWidth > 0f) pillWidth.snapTo(prevFollowWidth)
                    }
                    launch { pillScale.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 620f)) }
                    bounds[target]?.let { b ->
                        launch { pillX.animateTo(b.left, settleSpec) }
                        launch { pillWidth.animateTo(b.width, settleSpec) }
                    }
                }
            }
            if (target != currentSelected) currentOnSelect(target)
        }
    }

    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(colors.surfaceSunken)
            .then(if (enabled) Modifier else Modifier.alpha(0.5f))
            .padding(3.dp),
    ) {
        // 滑块：位置/宽度/缩放全部在布局与绘制阶段读取动画状态，动画期间不触发重组
        if (pillPlaced && trackHeight > 0f) {
            Box(
                Modifier
                    .offset { IntOffset((followX ?: pillX.value).roundToInt(), 0) }
                    .layout { measurable, _ ->
                        val w = (if (followX != null) followWidth else pillWidth.value)
                            .roundToInt()
                            .coerceAtLeast(0)
                        val h = trackHeight.roundToInt().coerceAtLeast(1)
                        val placeable = measurable.measure(Constraints.fixed(w, h))
                        layout(w, h) { placeable.place(0, 0) }
                    }
                    .graphicsLayer {
                        scaleX = pillScale.value
                        scaleY = pillScale.value
                    }
                    .shadow(2.dp, CircleShape, clip = false)
                    .clip(CircleShape)
                    .background(colors.surface),
            )
        }
        Row(
            modifier = Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .onSizeChanged { size ->
                    trackWidth = size.width.toFloat()
                    trackHeight = size.height.toFloat()
                }
                .then(gestureModifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { index, label ->
                val active = if (dragging) {
                    (hoverIndex ?: currentSelected) == index
                } else {
                    currentSelected == index
                }
                val textColor by animateColorAsState(
                    targetValue = if (active) colors.ink else colors.ink2,
                    animationSpec = tween(140),
                    label = "segTextColor",
                )
                Box(
                    modifier = Modifier
                        .then(if (fillWidth) Modifier.weight(1f) else Modifier)
                        .onGloballyPositioned { coords ->
                            val r = coords.boundsInParent()
                            if (bounds[index] != r) {
                                bounds[index] = r
                                layoutVersion++
                            }
                        }
                        .semantics(mergeDescendants = true) {
                            role = Role.Tab
                            selected = currentSelected == index
                        }
                        .defaultMinSize(minHeight = 32.dp)
                        .padding(horizontal = 13.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    WeText(
                        text = label,
                        style = WeTheme.type.caption1.copy(
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = textColor,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

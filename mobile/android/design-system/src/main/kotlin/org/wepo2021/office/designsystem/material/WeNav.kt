package org.wepo2021.office.designsystem.material

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.wepo2021.office.designsystem.R
import org.wepo2021.office.designsystem.theme.WeTheme
import org.wepo2021.office.designsystem.token.WeRadius
import kotlin.math.abs
import kotlin.math.roundToInt

data class WeTabItem(
    val label: String,
    val icon: ImageVector,
    val badge: Int = 0,
)

/**
 * 玻璃层：只用于导航与浮层。上缘高光 + 外描边 + 内环沙金。
 * 说明：Compose 无跨层背景模糊，这里用高透明 + 高光模拟折射，不伪造模糊。
 */
@Composable
fun Modifier.weGlass(
    shape: Shape = RoundedCornerShape(WeRadius.capsule),
    floating: Boolean = true,
    /** 可选覆盖玻璃底色透明度（0f~1f）；不传则使用主题默认玻璃色。 */
    surfaceAlpha: Float? = null,
): Modifier {
    val colors = WeTheme.colors
    val base = if (floating) this.shadow(18.dp, shape, clip = false) else this
    val bg = if (surfaceAlpha != null) colors.glass.copy(alpha = surfaceAlpha.coerceIn(0.05f, 1f)) else colors.glass
    // 深色模式大幅减弱顶部白色高光，避免玻璃上缘泛白；浅色保留柔和折射感
    val topHighlight = if (colors.isDark) Color.White.copy(alpha = 0.045f) else Color.White.copy(alpha = 0.30f)
    return base
        .clip(shape)
        .background(bg)
        .drawBehind {
            drawRect(
                brush = Brush.verticalGradient(
                    0f to topHighlight,
                    0.34f to Color.Transparent,
                    1f to Color.Transparent,
                ),
            )
            drawRoundRect(
                color = colors.glassLine,
                topLeft = Offset(0.5f, 0.5f),
                size = Size(size.width - 1f, size.height - 1f),
                cornerRadius = CornerRadius(WeRadius.capsule.toPx()),
                style = Stroke(width = 1f),
            )
            val inset = 1.5.dp.toPx()
            drawRoundRect(
                color = colors.sand.copy(alpha = if (colors.isDark) 0.10f else 0.16f),
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                cornerRadius = CornerRadius(WeRadius.capsule.toPx()),
                style = Stroke(width = 1f),
            )
        }
}

/**
 * 底部浮空胶囊 Tab：Compact 使用，最宽 312dp，绝不拉成超宽条。
 *
 * 选中块交互与 [WeSegmented] 保持一致：
 * - 选中项下方是一枚独立的实心胶囊滑块，切换时从旧位置平滑平移到新位置（不再消失后重新出现）；
 * - 支持直接点击任意 Tab 切换；
 * - 长按任意 Tab「拿起」滑块（滑块放大并跟随手指移动），拖到其它 Tab 上方时缩小并吸附，
 *   松手即切换选中项（带触感反馈）；拖到行外松手则吸附到最近的 Tab；
 * - 纵向滚动容器优先接管未到长按时长的拖动，不会误触发拿起滑块。
 */
@Composable
fun WeTabBar(
    items: List<WeTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val colors = WeTheme.colors
    val reduceMotion = WeTheme.motion.reduceMotion
    val density = LocalDensity.current
    val haptics = rememberWeHaptics()
    val animScope = rememberCoroutineScope()
    val safeSelected = selectedIndex.coerceIn(0, items.lastIndex)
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
    var followX by remember { mutableStateOf<Float?>(null) }
    var followWidth by remember { mutableFloatStateOf(0f) }

    val settleSpec = spring<Float>(dampingRatio = 0.78f, stiffness = 480f)

    LaunchedEffect(items.size) {
        val stale = bounds.keys.filter { it !in items.indices }
        stale.forEach { bounds.remove(it) }
    }

    // 外部选中项变化 / 首次测量 / 宽度变化：滑块平移到选中项
    LaunchedEffect(safeSelected, items.size, layoutVersion) {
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
        for (i in items.indices) {
            val b = bounds[i] ?: continue
            if (x >= b.left && x <= b.right) return i
        }
        return null
    }

    fun nearestIndex(x: Float): Int {
        var best = currentSelected.coerceIn(0, items.lastIndex)
        var bestDist = Float.MAX_VALUE
        for (i in items.indices) {
            val b = bounds[i] ?: continue
            val d = abs(x - b.center.x)
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }

    val gestureModifier = Modifier.pointerInput(items.size) {
        if (items.size <= 1) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val downX = down.position.x
            // 先等一个长按超时：超时前抬手 = 点击；被父容器接管 = 放弃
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
            val scaleUp = 1.12f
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
                        // 拖到某个 Tab 上方：滑块缩小并吸附到该 Tab
                        val prevFollow = followX
                        followX = null
                        animScope.launch {
                            if (prevFollow != null) pillX.snapTo(prevFollow)
                            launch { pillScale.animateTo(1f, tween(110)) }
                            launch { pillX.animateTo(b.left, spring(dampingRatio = 0.86f, stiffness = 680f)) }
                            launch { pillWidth.animateTo(b.width, spring(dampingRatio = 0.86f, stiffness = 680f)) }
                        }
                    } else {
                        // 离开 Tab 区域：滑块放大并跟随手指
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

            // —— 松手：落位到命中 Tab（行外则取最近项） ——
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
            .widthIn(max = 340.dp)
            .height(58.dp)
            // 玻璃底提高不透明度，保证在米白列表/图片上方文字和红点都清晰可读
            .weGlass(
                floating = true,
                surfaceAlpha = if (colors.isDark) 0.84f else 0.94f,
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
    ) {
        // 选中滑块：位置/宽度/缩放全部在布局与绘制阶段读取动画状态，切换动画期间不触发整栏重组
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
                    .background(colors.accent),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    trackWidth = size.width.toFloat()
                    trackHeight = size.height.toFloat()
                }
                .then(gestureModifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val active = if (dragging) {
                    (hoverIndex ?: currentSelected) == index
                } else {
                    currentSelected == index
                }
                WeTabBarItem(
                    item = item,
                    active = active,
                    reduceMotion = reduceMotion,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onGloballyPositioned { coords ->
                            val r = coords.boundsInParent()
                            if (bounds[index] != r) {
                                bounds[index] = r
                                layoutVersion++
                            }
                        }
                        .semantics {
                            role = Role.Tab
                            selected = currentSelected == index
                            semanticsOnClick(label = item.label) {
                                if (currentSelected != index) currentOnSelect(index)
                                true
                            }
                        },
                )
            }
        }
    }
}

/** 单个底部 Tab：颜色/图标弹跳动画状态收敛在子组件内，切换时只重组变化的那一项。 */
@Composable
private fun WeTabBarItem(
    item: WeTabItem,
    active: Boolean,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = WeTheme.colors
    val tint by animateColorAsState(
        targetValue = if (active) colors.accentInk else colors.ink2.copy(alpha = 0.86f),
        label = "tabTint",
    )
    // iOS Tab 图标弹跳：选中状态从「否」变为「是」时图标轻微回弹（首次显示不触发）
    val iconScale = remember { Animatable(1f) }
    var bouncing by remember { mutableStateOf(false) }
    var wasActive by remember { mutableStateOf(active) }
    LaunchedEffect(active) {
        if (active && !wasActive && !reduceMotion) {
            bouncing = true
            iconScale.snapTo(0.8f)
            iconScale.animateTo(1f, WeMotionSpecs.bouncy())
            bouncing = false
        } else if (active) {
            iconScale.snapTo(1f)
        }
        wasActive = active
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            if (bouncing) {
                Modifier.graphicsLayer {
                    scaleX = iconScale.value
                    scaleY = iconScale.value
                }
            } else {
                Modifier
            },
        ) {
            WeIcon(item.icon, contentDescription = null, size = 20.dp, tint = tint)
            if (item.badge > 0) {
                // compact 小徽章 + 外移到图标右上角空白处，避免盖住图标本体
                WeBadge(
                    count = item.badge,
                    compact = true,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 8.dp, y = (-2).dp),
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        WeText(text = item.label, style = WeTheme.type.caption2, color = tint, maxLines = 1)
    }
}

/** 细长左侧导航轨：横屏平板单栏/双栏布局使用，顶部对齐、通高墨绿面板 + 沙金选中胶囊。 */
@Composable
fun WeGlassRail(
    items: List<WeTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
) {
    val colors = WeTheme.colors
    val decor = WeTheme.decor
    val grain = rememberGrainBrush()
    val haptics = rememberWeHaptics()
    val darkNav = !colors.isDark
    val corner = 24.dp
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(if (showLabels) 86.dp else 68.dp)
            .clip(RoundedCornerShape(corner))
            .background(if (darkNav) colors.header else colors.glass)
            .drawBehind {
                if (decor.grain) drawRect(brush = grain, alpha = if (darkNav) 0.05f else 0.04f)
                val r = CornerRadius(corner.toPx(), corner.toPx())
                if (darkNav) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.08f),
                            0.4f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.10f),
                        ),
                    )
                } else {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.045f),
                            0.28f to Color.Transparent,
                            1f to Color.Transparent,
                        ),
                    )
                }
                drawRoundRect(
                    color = colors.sand.copy(alpha = if (darkNav) 0.38f else 0.28f),
                    topLeft = Offset(0.5f, 0.5f),
                    size = Size(size.width - 1f, size.height - 1f),
                    cornerRadius = r,
                    style = Stroke(width = 1f),
                )
            }
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.drawable.wepo_logo),
            contentDescription = null,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .width(38.dp)
                .height(1.dp)
                .background(colors.sand.copy(alpha = 0.28f)),
        )
        Spacer(Modifier.height(10.dp))
        items.forEachIndexed { index, item ->
            WeRailItem(
                item = item,
                selected = index == selectedIndex,
                showLabels = showLabels,
                onClick = {
                    onSelect(index)
                },
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun WeRailItem(
    item: WeTabItem,
    selected: Boolean,
    showLabels: Boolean,
    onClick: () -> Unit,
) {
    val colors = WeTheme.colors
    val darkNav = !colors.isDark
    val selectedBg = if (darkNav) colors.sand else colors.accent
    val selectedTint = if (darkNav) colors.header else colors.accentInk
    val idleTint = if (darkNav) colors.headerInk.copy(alpha = 0.80f) else colors.ink2.copy(alpha = 0.86f)
    val tint by animateColorAsState(
        targetValue = if (selected) selectedTint else idleTint,
        label = "railTint",
    )
    val bg by animateColorAsState(
        targetValue = if (selected) selectedBg else Color.Transparent,
        label = "railBg",
    )
    Box(
        modifier = Modifier
            .width(if (showLabels) 70.dp else 54.dp)
            .height(if (showLabels) 58.dp else 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(16.dp))
                .background(bg)
                .pressable(role = Role.Tab, scaleDown = 0.95f, onClick = onClick, haptic = WeHaptic.Selection),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            WeIcon(item.icon, contentDescription = item.label, size = 20.dp, tint = tint)
            if (showLabels) {
                Spacer(Modifier.height(3.dp))
                WeText(text = item.label, style = WeTheme.type.caption2, color = tint, maxLines = 1)
            }
        }
        // 红点放在被裁切的选中胶囊之外，避免未读数被圆角裁掉
        if (item.badge > 0) {
            WeBadge(
                count = item.badge,
                compact = true,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(x = 16.dp, y = 4.dp),
            )
        }
    }
}

/**
 * 左侧导航 Sidebar：宽屏平板使用。
 * 浅色主题采用与画布/页头一致的墨绿渐变面板 + 沙金选中胶囊；深色主题沿用深色玻璃，
 * 与米白纸面内容区形成清晰层次，不再是发灰的浅色块。
 */
@Composable
fun WeGlassSidebar(
    items: List<WeTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    footer: (@Composable () -> Unit)? = null,
    title: String = "维科办公",
    width: Dp = 232.dp,
) {
    val colors = WeTheme.colors
    val decor = WeTheme.decor
    val grain = rememberGrainBrush()
    val haptics = rememberWeHaptics()
    val darkNav = !colors.isDark
    val corner = 24.dp
    val navText = if (darkNav) colors.headerInk else colors.ink
    val navSub = if (darkNav) colors.sand.copy(alpha = 0.92f) else colors.ink3
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(width)
            .clip(RoundedCornerShape(corner))
            .background(if (darkNav) colors.header else colors.glass)
            .drawBehind {
                if (decor.grain) {
                    drawRect(brush = grain, alpha = if (darkNav) 0.05f else 0.04f)
                }
                val r = CornerRadius(corner.toPx(), corner.toPx())
                if (darkNav) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.08f),
                            0.4f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.10f),
                        ),
                    )
                } else {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.045f),
                            0.28f to Color.Transparent,
                            1f to Color.Transparent,
                        ),
                    )
                }
                drawRoundRect(
                    color = colors.sand.copy(alpha = if (darkNav) 0.38f else 0.28f),
                    topLeft = Offset(0.5f, 0.5f),
                    size = Size(size.width - 1f, size.height - 1f),
                    cornerRadius = r,
                    style = Stroke(width = 1f),
                )
            },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 14.dp, top = 18.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(R.drawable.wepo_logo),
                contentDescription = null,
                modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                WeText(
                    text = title,
                    style = WeTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = navText,
                )
                WeText(
                    text = "WEPO",
                    style = WeTheme.type.caption2.copy(letterSpacing = 2.4.sp),
                    color = navSub,
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .height(1.dp)
                .background(colors.sand.copy(alpha = if (darkNav) 0.22f else 0.30f)),
        )
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            items.forEachIndexed { index, item ->
                WeSideItem(
                    item = item,
                    selected = index == selectedIndex,
                    onClick = {
                        onSelect(index)
                    },
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .height(1.dp)
                .background(colors.sand.copy(alpha = if (darkNav) 0.20f else 0.26f)),
        )
        footer?.invoke()
    }
}

@Composable
private fun WeSideItem(item: WeTabItem, selected: Boolean, onClick: () -> Unit) {
    val colors = WeTheme.colors
    val darkNav = !colors.isDark
    val selectedBg = if (darkNav) colors.sand else colors.accent
    val selectedTint = if (darkNav) colors.header else colors.accentInk
    val idleTint = if (darkNav) colors.headerInk.copy(alpha = 0.80f) else colors.ink2.copy(alpha = 0.86f)
    val tint by animateColorAsState(
        targetValue = if (selected) selectedTint else idleTint,
        label = "sideTint",
    )
    val bg by animateColorAsState(
        targetValue = if (selected) selectedBg else Color.Transparent,
        label = "sideBg",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .pressable(role = Role.Tab, scaleDown = 0.97f, onClick = onClick, haptic = WeHaptic.Selection)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeIcon(item.icon, contentDescription = item.label, size = 19.dp, tint = tint)
        Spacer(Modifier.width(10.dp))
        WeText(
            text = item.label,
            style = WeTheme.type.callout.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = tint,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (item.badge > 0) {
            WeBadge(count = item.badge, compact = true)
        }
    }
}

/** 浮空导航底部留白：手势条 + 12dp。 */
@Composable
fun navBarBottomPadding(): Dp {
    val density = LocalDensity.current
    val bottom = WindowInsets.navigationBars.getBottom(density)
    return with(density) { bottom.toDp() } + 12.dp
}

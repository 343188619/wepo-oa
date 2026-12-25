package org.wepo2021.office.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute

/** 底部菜单栏顺序：消息 0 / 通讯录 1 / 工作台 2 / 加速 3 / 我的 4。 */
private fun tabIndexOf(dest: NavDestination): Int? = when {
    dest.hasRoute(MessagesRoute::class) -> 0
    dest.hasRoute(ContactsRoute::class) -> 1
    dest.hasRoute(WorkbenchRoute::class) -> 2
    dest.hasRoute(AccelRoute::class) -> 3
    dest.hasRoute(MeRoute::class) -> 4
    else -> null
}

/** 是否在两个一级 Tab 之间切换。 */
fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch(): Boolean =
    tabIndexOf(initialState.destination) != null && tabIndexOf(targetState.destination) != null

/**
 * 页面转场（3.0.1 重新设计）：
 * - 底部菜单栏 Tab 切换：不再整屏横向平移，改为 iOS / Material 风格的「淡入淡出 + 轻微缩放」：
 *   旧页快速淡出并轻微缩小（120ms），新页延迟 40ms 淡入并从 0.96 放大到 1（220ms）；
 *   只做透明度与渲染层缩放，不触发整页重新布局，手机上更顺滑，平板上也不会出现整屏横飞的怪异感；
 * - 二级页推入 / 返回：
 *   · 手机（Compact）：保持 iOS 风格整屏右滑入 + 旧页 1/3 视差；
 *   · 平板 / 大屏（wide）：改为短距离位移（约 1/10 屏）+ 淡入淡出，横跨 1000dp 的整屏滑动不再突兀；
 * - 「减少动态效果」：全部退化为 160/120ms 纯淡入淡出，不做位移与缩放。
 */
fun AnimatedContentTransitionScope<NavBackStackEntry>.weEnterTransition(
    reduceMotion: Boolean,
    wide: Boolean = false,
): EnterTransition = when {
    reduceMotion -> fadeIn(tween(durationMillis = 160, easing = FastOutSlowInEasing))
    isTabSwitch() -> fadeIn(
        animationSpec = tween(durationMillis = 200, delayMillis = 40, easing = FastOutSlowInEasing),
    ) + scaleIn(
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        initialScale = 0.96f,
    )
    wide -> fadeIn(tween(durationMillis = 220, easing = FastOutSlowInEasing)) +
        slideInHorizontally(
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        ) { fullWidth -> fullWidth / 10 }
    else -> slideInHorizontally(
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
    ) { fullWidth -> fullWidth }
}

fun AnimatedContentTransitionScope<NavBackStackEntry>.weExitTransition(
    reduceMotion: Boolean,
    wide: Boolean = false,
): ExitTransition = when {
    reduceMotion -> fadeOut(tween(durationMillis = 120, easing = FastOutLinearInEasing))
    isTabSwitch() -> fadeOut(
        animationSpec = tween(durationMillis = 120, easing = FastOutLinearInEasing),
    ) + scaleOut(
        animationSpec = tween(durationMillis = 140, easing = FastOutLinearInEasing),
        targetScale = 0.985f,
    )
    wide -> fadeOut(tween(durationMillis = 160, easing = FastOutLinearInEasing)) +
        slideOutHorizontally(
            animationSpec = tween(durationMillis = 220, easing = FastOutLinearInEasing),
        ) { fullWidth -> -fullWidth / 20 }
    else -> slideOutHorizontally(
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
    ) { fullWidth -> -fullWidth / 3 }
}

fun AnimatedContentTransitionScope<NavBackStackEntry>.wePopEnterTransition(
    reduceMotion: Boolean,
    wide: Boolean = false,
): EnterTransition = when {
    reduceMotion -> fadeIn(tween(durationMillis = 160, easing = FastOutSlowInEasing))
    isTabSwitch() -> fadeIn(
        animationSpec = tween(durationMillis = 200, delayMillis = 40, easing = FastOutSlowInEasing),
    ) + scaleIn(
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        initialScale = 0.96f,
    )
    wide -> fadeIn(tween(durationMillis = 220, easing = FastOutSlowInEasing)) +
        slideInHorizontally(
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        ) { fullWidth -> -fullWidth / 16 }
    else -> slideInHorizontally(
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
    ) { fullWidth -> -fullWidth / 3 }
}

fun AnimatedContentTransitionScope<NavBackStackEntry>.wePopExitTransition(
    reduceMotion: Boolean,
    wide: Boolean = false,
): ExitTransition = when {
    reduceMotion -> fadeOut(tween(durationMillis = 120, easing = FastOutLinearInEasing))
    isTabSwitch() -> fadeOut(
        animationSpec = tween(durationMillis = 120, easing = FastOutLinearInEasing),
    ) + scaleOut(
        animationSpec = tween(durationMillis = 140, easing = FastOutLinearInEasing),
        targetScale = 0.985f,
    )
    wide -> fadeOut(tween(durationMillis = 160, easing = FastOutLinearInEasing)) +
        slideOutHorizontally(
            animationSpec = tween(durationMillis = 220, easing = FastOutLinearInEasing),
        ) { fullWidth -> fullWidth / 12 }
    else -> slideOutHorizontally(
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
    ) { fullWidth -> fullWidth }
}

/**
 * 底部 Tab 栏显隐动画容器：一级页上滑淡入，进入二级页时下滑淡出；
 * 「减少动态效果」只保留淡入淡出。独立成函数以避开 ColumnScope.AnimatedVisibility 的作用域歧义。
 */
@Composable
fun WeAnimatedTabBarSlot(
    visible: Boolean,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = if (reduceMotion) {
            fadeIn(tween(durationMillis = 160))
        } else {
            fadeIn(tween(durationMillis = 200)) +
                slideInVertically(
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                ) { height -> height / 2 }
        },
        exit = if (reduceMotion) {
            fadeOut(tween(durationMillis = 140))
        } else {
            fadeOut(tween(durationMillis = 160)) +
                slideOutVertically(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                ) { height -> height / 2 }
        },
        modifier = modifier,
    ) {
        content()
    }
}

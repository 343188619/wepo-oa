package org.wepo2021.office.navigation

import android.os.SystemClock
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import java.util.WeakHashMap

/**
 * 统一导航入口：所有页面跳转都经过这里，解决三个长期问题：
 * 1. 连点/多指同时点在列表项上时，navigate 会被调用两次，压入两个完全相同的页面
 *    （返回时要按两次、上一步的 ViewModel/WebView/列表状态全部残留在返回栈里占内存，转场还会互相叠加出怪异动画）；
 * 2. 通知/DING 深链或系统重建 Activity 导致同一目标重复投递；
 * 3. 上一次二级页转场还没结束就再次推栈，新旧两段过渡动画同时跑，出现「闪一下/来回滑」的怪动画。
 *
 * 规则：
 * - 底部一级 Tab：同 Tab 不重复导航，允许快速切换（不做转场互斥）；
 * - 二级页：相同目标 1.2s 内只允许一次；任意二级页导航 360ms 内只允许一次；窗口内点同一类页面也直接忽略；
 * - 全部默认 launchSingleTop，已经在目标页时不重复创建实例。
 */
private class NavGuardState {
    var lastTabKey: String? = null
    var lastTabAt: Long = 0L
    var lastDetailKey: String? = null
    var lastDetailAt: Long = 0L
    var lastPushAt: Long = 0L
}

private val navGuardStates = WeakHashMap<NavHostController, NavGuardState>()

@Synchronized
private fun guardStateOf(nav: NavHostController): NavGuardState =
    navGuardStates.getOrPut(nav) { NavGuardState() }

private fun isTabRootRoute(route: Any): Boolean = when (route) {
    is MessagesRoute, is ContactsRoute, is WorkbenchRoute, is AccelRoute, is MeRoute -> true
    else -> false
}

private fun routeKey(route: Any): String = route::class.java.name + "#" + route.toString()

fun NavHostController.weNavigate(route: Any, builder: NavOptionsBuilder.() -> Unit = {}) {
    val now = SystemClock.uptimeMillis()
    val key = routeKey(route)
    val state = guardStateOf(this)
    val top = currentBackStackEntry?.destination

    if (isTabRootRoute(route)) {
        // 已经在目标一级页：不再压栈/重建（与旧 goTab 的 launchSingleTop 行为一致）
        if (top?.hasRoute(route::class) == true) return
        if (key == state.lastTabKey && now - state.lastTabAt < 350L) return
        state.lastTabKey = key
        state.lastTabAt = now
        navigate(route) {
            launchSingleTop = true
            builder()
            launchSingleTop = true
        }
        return
    }

    // 360ms 内的连续推栈（连点/多指同点/重复深链）只允许第一次，避免压入两个页面与转场叠加；
    // 超过这个窗口后如果用户已经返回（顶部不再是同类页面），仍可正常再次进入同一页面。
    if (now - state.lastPushAt < 360L) return
    // 顶部已经停留在同类页面且刚完成过导航（转场尚未稳定）：不重复打开（返回后顶部会变回列表，不受此限制）
    if (top?.hasRoute(route::class) == true && now - state.lastDetailAt < 1_200L) return

    state.lastDetailKey = key
    state.lastDetailAt = now
    state.lastPushAt = now
    navigate(route) {
        launchSingleTop = true
        builder()
        launchSingleTop = true
    }
}

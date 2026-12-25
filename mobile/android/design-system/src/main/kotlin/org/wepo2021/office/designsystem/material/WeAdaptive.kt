package org.wepo2021.office.designsystem.material

import androidx.compose.runtime.compositionLocalOf

/**
 * 窗口宽度分档（按可用宽度 dp 计算，与 Material 3 WindowSizeClass 对齐并细分大屏）：
 * - Compact    < 600dp   手机竖屏：底部浮空胶囊 Tab 栏
 * - Medium     600~839dp 小平板 / 折叠屏展开：左侧玻璃 Rail
 * - Expanded   840~1199dp 平板：左侧玻璃 Sidebar
 * - Large      1200~1599dp 大平板 / 横屏：Sidebar + 更宽内容区
 * - ExtraLarge >= 1600dp 超大屏 / 桌面：Sidebar + 居中限宽内容区
 */
enum class WeWindowClass { Compact, Medium, Expanded, Large, ExtraLarge }

data class WeWindowInfo(
    val widthDp: Int,
    val heightDp: Int,
    val windowClass: WeWindowClass,
    /** 高度紧凑（手机横屏 / 半屏分屏）：导航改用图标 Rail，避免高侧栏溢出。 */
    val heightCompact: Boolean,
) {
    val isCompact: Boolean get() = windowClass == WeWindowClass.Compact
    val isMedium: Boolean get() = windowClass == WeWindowClass.Medium
    val isExpanded: Boolean get() = windowClass == WeWindowClass.Expanded
    val isLargeOrUp: Boolean get() = windowClass == WeWindowClass.Large || windowClass == WeWindowClass.ExtraLarge
    val isWide: Boolean get() = windowClass != WeWindowClass.Compact
}

val LocalWeWindowInfo = compositionLocalOf {
    WeWindowInfo(widthDp = 411, heightDp = 915, windowClass = WeWindowClass.Compact, heightCompact = false)
}

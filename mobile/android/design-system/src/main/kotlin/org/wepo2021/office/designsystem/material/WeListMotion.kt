package org.wepo2021.office.designsystem.material

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

/**
 * 列表滚动速度 → 入场动画强度（0f~1f）。
 * 以普通字段供条目在首次组合时读取，不触发 Compose 重组，避免滚动时整屏刷新。
 */
@Stable
class WeListMotion internal constructor() {
    @Volatile
    var strength: Float = 1f
        internal set
}

/**
 * 监听 [listState] 的滚动速度：静止/慢速=1（保留完整错峰入场），高速滑动逐渐降到 0（新条目直接呈现）。
 * 用首项索引变化折算项高叠加像素偏移估算速度，不依赖额外手势拦截，不影响列表原生滚动与 fling。
 */
@Composable
fun rememberWeListMotion(listState: LazyListState): WeListMotion {
    val motion = remember(listState) { WeListMotion() }
    LaunchedEffect(listState) {
        // 只监听「是否正在滚动」这个布尔量：滑动期间关闭入场动画（新进入视口的条目直接呈现），
        // 停止滚动后恢复，避免之前每帧读取滚动偏移并在主线程做速度计算。
        snapshotFlow { listState.isScrollInProgress }.collectLatest { scrolling ->
            motion.strength = if (scrolling) 0f else 1f
        }
    }
    return motion
}

private object ListEntranceOnce {
    private val seen = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun claim(key: String): Boolean = seen.add(key)
}

/**
 * 每个列表页面在一次进程内只有首次进入时允许错峰入场；
 * 之后从底部 Tab 切回/返回时直接呈现，避免整屏条目同时启动入场动画拖慢切换转场与滑动。
 */
@Composable
fun rememberFirstListEntry(key: String): Boolean {
    val first = remember(key) { ListEntranceOnce.claim(key) }
    var allow by remember(key) { mutableStateOf(first) }
    LaunchedEffect(key) {
        if (first) {
            delay(800)
            allow = false
        }
    }
    return allow
}

package org.wepo2021.office.designsystem.material

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

/**
 * 全局页面状态仓库（由 Shell 持有，随登录态常驻，切换账号时清空）。
 *
 * 为什么需要它：Compose 里 `remember { ... }` 的状态在页面离开组合（返回上一页、切 Tab、条件分支切换）就会丢失；
 * `rememberLazyListState()` 虽然带 Saver，但在「列表暂未挂载 / 异步加载为空 / popUpTo 后新建 Entry / 条件分支被替换」
 * 等情况下恢复时机不可靠，表现为「有时能保留高度、有时不能」。把列表状态和页面 UI 状态（标签、筛选、展开项等）
 * 按 key 存在仓库里，页面重组/重建时取回同一个对象，状态就不依赖组合生命周期，滚动高度与界面状态始终保留。
 */
class PageStateStore {
    private val lists = mutableMapOf<String, LazyListState>()
    private val scrolls = mutableMapOf<String, ScrollState>()
    private val values = mutableMapOf<String, MutableState<Any?>>()

    fun list(key: String): LazyListState = lists.getOrPut(key) { LazyListState() }

    fun scroll(key: String): ScrollState = scrolls.getOrPut(key) { ScrollState(0) }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> state(key: String, initial: () -> T): MutableState<T> =
        values.getOrPut(key) { mutableStateOf(initial()) } as MutableState<T>

    fun put(key: String, value: Any?) {
        values[key] = mutableStateOf(value)
    }

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> get(key: String): T? = values[key]?.value as? T

    fun clear() {
        lists.clear()
        scrolls.clear()
        values.clear()
    }
}

/** 由 WepoRoot Shell 提供；未提供时（预览/独立页面）自动退化为普通 remember。 */
val LocalPageStateStore = compositionLocalOf<PageStateStore?> { null }

/** 按 key 持久化 LazyListState：页面被销毁重建、切换 Tab、分支切换后仍保留原滚动位置。 */
@Composable
fun rememberStoredLazyListState(key: String): LazyListState {
    val store = LocalPageStateStore.current
    return remember(key, store) { store?.list(key) ?: LazyListState() }
}

/** 按 key 持久化 ScrollState（verticalScroll / horizontalScroll）。 */
@Composable
fun rememberStoredScrollState(key: String): ScrollState {
    val store = LocalPageStateStore.current
    return remember(key, store) { store?.scroll(key) ?: ScrollState(0) }
}

/** 按 key 持久化任意页面 UI 状态（标签页、筛选、搜索词、展开项等）。 */
@Composable
fun <T : Any> rememberPageState(key: String, initial: () -> T): MutableState<T> {
    val store = LocalPageStateStore.current
    return if (store != null) {
        remember(key, store) { store.state(key, initial) }
    } else {
        remember(key) { mutableStateOf(initial()) }
    }
}

package com.wepo.oa.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow

/**
 * 跨页面/标签切换的滚动位置记忆。
 * Compose 的 rememberSaveable 在自定义 AnimatedContent 切换时并不总是保留，
 * 这里按业务 key 显式记录，回到页面时恢复。
 */
object ScrollMemory {
    private val lazyPositions = mutableMapOf<String, Pair<Int, Int>>()
    private val plainPositions = mutableMapOf<String, Int>()

    fun lazy(key: String): Pair<Int, Int>? = lazyPositions[key]
    fun putLazy(key: String, index: Int, offset: Int) {
        lazyPositions[key] = index to offset
    }

    fun plain(key: String): Int = plainPositions[key] ?: 0
    fun putPlain(key: String, value: Int) {
        plainPositions[key] = value
    }
}

@Composable
fun rememberPersistentLazyListState(key: String, initialIndex: Int? = null): LazyListState {
    val saved = ScrollMemory.lazy(key)
    val state = remember(key, initialIndex) {
        val index = initialIndex ?: saved?.first ?: 0
        val offset = if (initialIndex != null) 0 else saved?.second ?: 0
        LazyListState(index, offset)
    }
    LaunchedEffect(key, state) {
        snapshotFlow { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }
            .collect { (index, offset) -> ScrollMemory.putLazy(key, index, offset) }
    }
    return state
}

@Composable
fun rememberPersistentScrollState(key: String): ScrollState {
    val state = remember(key) { ScrollState(ScrollMemory.plain(key)) }
    LaunchedEffect(key, state) {
        snapshotFlow { state.value }.collect { ScrollMemory.putPlain(key, it) }
    }
    return state
}

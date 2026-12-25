package org.wepo2021.office.core.nav

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 通知/DING 深链的中转站：Activity 收到 Intent 后写入，Compose 导航树消费一次。
 * 用 /chat/:id、/approvals/:id、/meetings/:id 这种与 Web 端一致的路径。
 */
object WeDeepLinks {
    val pending = MutableStateFlow<String?>(null)

    private var lastPosted: String? = null
    private var lastPostedAt = 0L

    fun post(link: String?) {
        if (link.isNullOrBlank()) return
        val now = SystemClock.uptimeMillis()
        // 同一条通知/深链在极短时间内被重复投递（连点通知、onCreate 重建、onNewIntent 重入）时只处理一次
        if (link == lastPosted && now - lastPostedAt < 1_500L) return
        lastPosted = link
        lastPostedAt = now
        pending.value = link
    }

    fun consume(): String? {
        val value = pending.value
        pending.value = null
        return value
    }
}

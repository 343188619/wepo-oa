package org.wepo2021.office.core.notify

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.wepo2021.office.core.repo.AppEvent

/**
 * 后台来电悬浮窗 / 通知的「接听 / 拒绝」操作转交给应用内导航树处理。
 * 用 StateFlow 保存待处理动作：应用在前台（或 Activity 重建后）都会立即消费。
 */
object CallActionBus {
    data class Action(
        val accept: Boolean,
        val callId: String,
        val fromId: String,
        val fromName: String,
        val mode: String,
    )

    private val _pending = MutableStateFlow<Action?>(null)
    val pending: StateFlow<Action?> = _pending

    fun post(action: Action) {
        _pending.value = action
    }

    fun consume(): Action? {
        val action = _pending.value
        _pending.value = null
        return action
    }
}

/**
 * 当前正在响铃的来电：保证应用被切到后台后重新打开（甚至 Activity 重建）仍能恢复全屏来电界面。
 */
object IncomingCallBus {
    private val _current = MutableStateFlow<AppEvent.IncomingCall?>(null)
    val current: StateFlow<AppEvent.IncomingCall?> = _current

    @Volatile
    var currentAt: Long = 0L
        private set

    fun post(event: AppEvent.IncomingCall) {
        _current.value = event
        currentAt = System.currentTimeMillis()
    }

    fun clear(callId: String? = null) {
        val active = _current.value
        if (callId == null || active == null || active.callId == callId) {
            _current.value = null
            currentAt = 0L
        }
    }

    /** 60 秒内仍有效的来电（主叫 90 秒超时 / 来电 35 秒超时内的安全窗口）。 */
    fun fresh(maxAgeMs: Long = 60_000L): AppEvent.IncomingCall? {
        val event = _current.value ?: return null
        if (System.currentTimeMillis() - currentAt > maxAgeMs) {
            _current.value = null
            return null
        }
        return event
    }
}

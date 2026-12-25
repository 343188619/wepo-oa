package org.wepo2021.office.core.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicLong

/** 全局轻提示的语气：成功 / 失败 / 普通信息。 */
enum class WeToastTone { Success, Error, Info }

data class WeToastMessage(
    val id: Long,
    val text: String,
    val tone: WeToastTone = WeToastTone.Info,
)

/**
 * 全局居中顶层轻提示：任何模块都可以直接调用，由根界面最外层的宿主统一绘制。
 * 使用 Dialog 窗口承载，保证盖在页面、弹窗、底部浮层等所有内容之上；不拦截触摸。
 */
object WeToast {
    private val counter = AtomicLong(0L)
    private val _message = MutableStateFlow<WeToastMessage?>(null)
    val message: StateFlow<WeToastMessage?> = _message

    fun show(text: String, tone: WeToastTone = WeToastTone.Info) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        _message.value = WeToastMessage(counter.incrementAndGet(), clean, tone)
    }

    fun success(text: String) = show(text, WeToastTone.Success)
    fun error(text: String) = show(text, WeToastTone.Error)
    fun info(text: String) = show(text, WeToastTone.Info)

    fun dismiss(id: Long? = null) {
        if (id == null || _message.value?.id == id) _message.value = null
    }
}

data class WeProgressTask(
    val id: Long,
    val title: String,
    val detail: String? = null,
    /** 0f..1f 为确定进度；null 表示不确定进度（无限循环动画）。 */
    val fraction: Float? = null,
    /** 例如「2/5」。 */
    val countLabel: String? = null,
    /** 非空时在进度卡片上显示取消按钮（例如「取消下载」）。 */
    val cancelLabel: String? = null,
)

/** 单个进行中任务的句柄：由 [ProgressHub.start] 返回，结束时务必调用 [dismiss]。 */
class ProgressHandle internal constructor(val id: Long) {
    fun update(fraction: Float?, detail: String? = null, countLabel: String? = null) {
        ProgressHub.update(id, fraction, detail, countLabel)
    }

    fun setFraction(fraction: Float?) = ProgressHub.update(id, fraction, null, null)

    fun dismiss() = ProgressHub.dismiss(id)
}

/**
 * 全局上传/下载进度中心：所有耗时传输都在这里登记，根界面统一显示美观的进度卡片。
 * 同一时间支持多个任务，界面优先展示最新开始的一个，其余以「还有 N 项」提示。
 * 传入 cancelLabel + onCancel 的任务会在卡片上显示取消按钮，点击后立即移除卡片并回调 onCancel。
 */
object ProgressHub {
    private val taskCounter = AtomicLong(0L)
    private val lock = Any()
    private val _tasks = MutableStateFlow<List<WeProgressTask>>(emptyList())
    val tasks: StateFlow<List<WeProgressTask>> = _tasks
    private val cancelHandlers = HashMap<Long, () -> Unit>()

    fun start(
        title: String,
        detail: String? = null,
        fraction: Float? = null,
        cancelLabel: String? = null,
        onCancel: (() -> Unit)? = null,
    ): ProgressHandle {
        val handle = ProgressHandle(taskCounter.incrementAndGet())
        val canCancel = cancelLabel != null && onCancel != null
        synchronized(lock) {
            if (canCancel && onCancel != null) cancelHandlers[handle.id] = onCancel
            _tasks.value = _tasks.value + WeProgressTask(
                id = handle.id,
                title = title,
                detail = detail,
                fraction = fraction?.coerceIn(0f, 1f),
                countLabel = null,
                cancelLabel = cancelLabel?.takeIf { canCancel },
            )
        }
        return handle
    }

    internal fun update(id: Long, fraction: Float?, detail: String?, countLabel: String?) {
        synchronized(lock) {
            val current = _tasks.value
            if (current.none { it.id == id }) return
            _tasks.value = current.map { task ->
                if (task.id != id) {
                    task
                } else {
                    task.copy(
                        fraction = if (fraction == null) task.fraction else fraction.coerceIn(0f, 1f),
                        detail = detail ?: task.detail,
                        countLabel = countLabel ?: task.countLabel,
                    )
                }
            }
        }
    }

    internal fun dismiss(id: Long) {
        synchronized(lock) {
            cancelHandlers.remove(id)
            _tasks.value = _tasks.value.filterNot { it.id == id }
        }
    }

    /** 用户点击取消：立即移除进度卡片，并在锁外触发取消回调（如取消下载协程）。 */
    fun cancel(id: Long) {
        val handler = synchronized(lock) {
            val h = cancelHandlers.remove(id)
            _tasks.value = _tasks.value.filterNot { it.id == id }
            h
        }
        handler?.invoke()
    }

    fun clear() {
        synchronized(lock) {
            cancelHandlers.clear()
            _tasks.value = emptyList()
        }
    }
}

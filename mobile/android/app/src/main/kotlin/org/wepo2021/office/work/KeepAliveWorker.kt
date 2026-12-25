package org.wepo2021.office.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.wepo2021.office.WepoApplication
import java.util.concurrent.TimeUnit

/**
 * 15 分钟一次的补偿任务：系统把进程清掉后，即便前台服务与定时守护没能自动重启，
 * WorkManager 也会把我们唤醒，重连 WS 并补拉一次 bootstrap，避免消息长时间不达。
 */
class KeepAliveWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        val app = applicationContext as? WepoApplication ?: return Result.success()
        val token = app.container.session.token.value
        if (token.isNullOrBlank() || !app.keepAliveEnabled) return Result.success()
        runCatching { app.onKeepAliveTick() }
        return Result.success()
    }
}

object KeepAliveWork {

    private const val NAME = "wepo-keepalive"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<KeepAliveWorker>(15, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 1, TimeUnit.MINUTES)
            .build()
        runCatching {
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }

    fun cancel(context: Context) {
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(NAME) }
    }
}

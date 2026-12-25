package org.wepo2021.office.service

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import org.wepo2021.office.WepoApplication

/**
 * JobScheduler 持久化守护任务（15 分钟周期，重启后仍保留）：
 * 当应用被系统清理、前台服务与闹钟均失效时，由系统任务调度再次拉起保活进程并重连 WS。
 */
class KeepAliveJobService : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext as? WepoApplication
        Thread {
            try {
                app?.onKeepAliveTick()
            } finally {
                // 周期任务由系统按 15 分钟周期自动重排；这里绝不能传 true（会立即重排形成死循环，
                // 系统会把应用标记为 buggy 并导致通知/闹钟风暴与调度降速），也不再重复 schedule 自己。
                runCatching { jobFinished(params, false) }
            }
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val JOB_ID = 0x5745

        fun schedule(context: Context) {
            val app = context.applicationContext
            val token = (app as? WepoApplication)?.container?.session?.token?.value
            if (token.isNullOrBlank()) return
            val scheduler = app.getSystemService(JobScheduler::class.java) ?: return
            // 已存在待执行的周期任务时不重复 schedule：反复覆盖同一任务会触发 JobScheduler 反复解绑/重绑服务呈风暴
            runCatching { if (scheduler.getPendingJob(JOB_ID) != null) return }
            val builder = JobInfo.Builder(JOB_ID, ComponentName(app, KeepAliveJobService::class.java))
                .setPersisted(true)
                .setPeriodic(15 * 60 * 1000L)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            runCatching { scheduler.schedule(builder.build()) }
        }

        fun cancel(context: Context) {
            runCatching {
                context.applicationContext.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
            }
        }
    }
}

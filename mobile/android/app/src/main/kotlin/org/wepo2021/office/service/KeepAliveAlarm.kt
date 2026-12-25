package org.wepo2021.office.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.wepo2021.office.WepoApplication

/**
 * 后台定时守护：AlarmManager 每隔 60 秒唤醒一次（Doze 下使用 AllowWhileIdle，授权精确闹钟后为精确唤醒），
 * 由 [KeepAliveAlarmReceiver] 拉起保活服务、重连 WS 并补拉一次工作区数据。
 * 与前台服务（进程优先级）+ WorkManager（15 分钟兜底）+ 厂商自启动共同构成多层保活。
 */
object KeepAliveAlarm {

    const val ACTION = "org.wepo2021.office.action.KEEPALIVE_TICK"
    const val INTERVAL_MS = 60_000L
    private const val REQUEST_CODE = 0x5745

    fun schedule(context: Context, delayMs: Long = INTERVAL_MS) {
        val app = context.applicationContext
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        val pi = pendingIntent(app)
        val triggerAt = System.currentTimeMillis() + delayMs.coerceAtLeast(1_000L)
        runCatching {
            val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            if (exact) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                } else {
                    am.setExact(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                } else {
                    am.set(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                }
            }
        }
    }

    fun cancel(context: Context) {
        runCatching {
            context.applicationContext.getSystemService(AlarmManager::class.java)
                ?.cancel(pendingIntent(context.applicationContext))
        }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, KeepAliveAlarmReceiver::class.java).setAction(ACTION)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** 定时守护广播：交给应用统一执行保活心跳，并顺延下一次唤醒。 */
class KeepAliveAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != KeepAliveAlarm.ACTION) return
        val app = context.applicationContext as? WepoApplication ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.onKeepAliveTick()
            } finally {
                pending.finish()
            }
        }
    }
}

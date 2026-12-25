package org.wepo2021.office.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.wepo2021.office.WepoApplication
import org.wepo2021.office.work.KeepAliveWork

/**
 * 开机/应用更新/快速开机后恢复保活：只要本机还有登录会话，就把前台服务、定时守护与周期补偿重新拉起来。
 */
class WepoBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }
        val app = context.applicationContext as? WepoApplication ?: return
        if (app.container.session.token.value.isNullOrBlank()) return
        WepoKeepAliveService.start(context)
        KeepAliveWork.schedule(context)
        KeepAliveAlarm.schedule(context)
        KeepAliveJobService.schedule(context)
    }
}

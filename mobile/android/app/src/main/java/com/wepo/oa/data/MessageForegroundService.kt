package com.wepo.oa.data

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.launch

/**
 * 可选的用户主动同步前台服务。只展示真实“同步已开启”状态，不承诺永久在线。
 * 本版本不自动常驻启动，避免在 Android 14/15 上滥用 dataSync 后台启动限制。
 */
class MessageForegroundService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NativeNotifications.ensureChannels(this)
        val notification = NotificationCompat.Builder(this, NativeNotifications.CHANNEL_SYNC)
            .setSmallIcon(com.wepo.oa.R.mipmap.ic_launcher)
            .setContentTitle("维科办公后台 DING 值守")
            .setContentText("保持实时连接并补拉 DING 通知；系统仍可能限制后台运行。")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else 0
        try {
            // 必须先满足系统的 startForeground 时限，再执行任何网络/State 初始化。
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        val state = (application as? com.wepo.oa.WepoApplication)?.appState
        if (state == null || state.session.token.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        state.syncForeground = true
        state.connectSocket(force = true)
        state.ensureBackgroundWatch()
        if (state.boot == null) state.scope.launch { state.refresh(silent = true) }
        return START_STICKY
    }

    companion object {
        private const val NOTIFICATION_ID = 4201
        fun start(context: Context) {
            val intent = Intent(context, MessageForegroundService::class.java)
            runCatching {
                androidx.core.content.ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MessageForegroundService::class.java))
        }
    }
}

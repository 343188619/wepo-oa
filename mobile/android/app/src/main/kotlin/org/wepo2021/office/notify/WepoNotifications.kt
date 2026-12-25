package org.wepo2021.office.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.wepo2021.office.DingActivity
import org.wepo2021.office.MainActivity
import org.wepo2021.office.R

/**
 * 通知渠道与各类通知的构造。
 * - messages：普通消息，高优先级 + 默认提示音 + 振动（悬浮横幅 / 锁屏可见）
 * - ding：DING 强提醒，强振动 + 全屏 Intent（语音由 DingAlertPlayer 以闹钟通道朗读）
 * - notice：审批/公告/会议等业务通知，高优先级 + 默认提示音 + 振动
 * - calls：来电通知，高优先级 + 铃声 + 振动 + 全屏 Intent
 * - keepalive：常驻前台服务，最低优先级、无声
 */
object WepoNotifications {

    const val CHANNEL_MESSAGES = "wepo.messages"
    const val CHANNEL_DING = "wepo.ding.v2"
    const val CHANNEL_NOTICE = "wepo.notice.v2"
    // v2：渠道静音，来电铃声与振动由 App 自研提示音（CallTones）+ 来电界面/悬浮卡片统一播放，避免与系统默认铃声重叠
    const val CHANNEL_CALLS = "wepo.calls.v2"
    // v2：使用 IMPORTANCE_LOW（静音但常驻显示在通知栏），旧版 MIN 渠道会被系统折叠看不见
    const val CHANNEL_KEEPALIVE = "wepo.keepalive.v2"
    private const val CHANNEL_KEEPALIVE_LEGACY = "wepo.keepalive"

    const val EXTRA_LINK = "wepo.link"
    const val EXTRA_CONVERSATION_ID = "wepo.conversationId"
    const val EXTRA_TITLE = "wepo.title"
    const val EXTRA_BODY = "wepo.body"
    const val EXTRA_SENDER = "wepo.sender"
    const val EXTRA_SENDER_META = "wepo.senderMeta"
    const val EXTRA_ALERT_TEXT = "wepo.alertText"

    private const val KEEPALIVE_ID = 1001
    private const val GROUP_MESSAGES = "wepo.messages.group"

    private val messageAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val callAudioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private fun defaultNotificationSound(): Uri? =
        runCatching { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) }.getOrNull()

    private fun defaultRingtoneSound(): Uri? =
        runCatching { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE) }.getOrNull()
            ?: defaultNotificationSound()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val defaultSound = defaultNotificationSound()
        // 旧版渠道升级：删除不再使用的旧 ID，让新版 DING / 业务通知渠道按新配置（提示音、振动、高优先级）重新创建
        runCatching { manager.deleteNotificationChannel("wepo.ding") }
        runCatching { manager.deleteNotificationChannel("wepo.notice") }
        runCatching { manager.deleteNotificationChannel(CHANNEL_KEEPALIVE_LEGACY) }
        runCatching { manager.deleteNotificationChannel("wepo.calls") }

        // —— 普通消息：高优先级 + 系统默认提示音 + 振动 ——
        val existingMessages = manager.getNotificationChannel(CHANNEL_MESSAGES)
        if (existingMessages != null && (
                existingMessages.importance < NotificationManager.IMPORTANCE_HIGH ||
                    existingMessages.sound == null ||
                    existingMessages.vibrationPattern == null
                )
        ) {
            runCatching { manager.deleteNotificationChannel(CHANNEL_MESSAGES) }
        }
        val messages = NotificationChannel(
            CHANNEL_MESSAGES,
            "消息通知",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "新消息提醒：悬浮横幅、提示音与振动"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 180, 120, 180)
            if (defaultSound != null) setSound(defaultSound, messageAudioAttributes)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            setShowBadge(true)
        }

        // —— DING：渠道本身静音，语音由 DingAlertPlayer 走闹钟通道朗读，避免与默认铃声重叠 ——
        val existingDing = manager.getNotificationChannel(CHANNEL_DING)
        if (existingDing != null && (
                existingDing.sound != null ||
                    existingDing.importance < NotificationManager.IMPORTANCE_HIGH ||
                    existingDing.vibrationPattern == null
                )
        ) {
            runCatching { manager.deleteNotificationChannel(CHANNEL_DING) }
        }
        val ding = NotificationChannel(
            CHANNEL_DING,
            "DING 强提醒",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "DING 消息会以闹钟音量语音播报、强振动和全屏提醒通知你"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 900, 350, 900, 350, 1400)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(null, null)
            setBypassDnd(true)
        }

        // —— 业务通知（审批/公告/会议/日程）：高优先级 + 提示音 + 振动 ——
        val existingNotice = manager.getNotificationChannel(CHANNEL_NOTICE)
        if (existingNotice != null && (
                existingNotice.importance < NotificationManager.IMPORTANCE_HIGH ||
                    existingNotice.sound == null ||
                    existingNotice.vibrationPattern == null
                )
        ) {
            runCatching { manager.deleteNotificationChannel(CHANNEL_NOTICE) }
        }
        val notice = NotificationChannel(
            CHANNEL_NOTICE,
            "业务通知",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "审批、公告、会议与日程提醒：悬浮横幅、提示音与振动"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 150, 100, 150)
            if (defaultSound != null) setSound(defaultSound, messageAudioAttributes)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            setShowBadge(true)
        }

        // —— 来电：高优先级 + 全屏提醒（渠道静音，铃声/振动由 App 自研 CallTones 与来电界面/悬浮卡片统一负责） ——
        val existingCalls = manager.getNotificationChannel(CHANNEL_CALLS)
        if (existingCalls != null && (
                existingCalls.importance < NotificationManager.IMPORTANCE_HIGH ||
                    existingCalls.sound != null ||
                    existingCalls.vibrationPattern != null
                )
        ) {
            runCatching { manager.deleteNotificationChannel(CHANNEL_CALLS) }
        }
        val calls = NotificationChannel(
            CHANNEL_CALLS,
            "语音与视频来电",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "来电全屏提醒（铃声与振动由 App 自研提示音统一播放）"
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }

        val existingKeepAlive = manager.getNotificationChannel(CHANNEL_KEEPALIVE)
        if (existingKeepAlive != null && existingKeepAlive.importance < NotificationManager.IMPORTANCE_LOW) {
            runCatching { manager.deleteNotificationChannel(CHANNEL_KEEPALIVE) }
        }
        val keepAlive = NotificationChannel(
            CHANNEL_KEEPALIVE,
            "后台常驻运行",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "常驻通知：保持消息、DING 与全球加速在线，防止被系统清理"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        manager.createNotificationChannels(listOf(messages, ding, notice, calls, keepAlive))
    }

    private fun canNotify(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun openAppIntent(context: Context, link: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (!link.isNullOrBlank()) putExtra(EXTRA_LINK, link)
        }
        return PendingIntent.getActivity(
            context,
            (link ?: "home").hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun message(
        context: Context,
        conversationId: String,
        conversationName: String,
        body: String,
        unread: Int,
        messageId: String? = null,
        mention: Boolean = false,
    ) {
        if (!canNotify(context)) return
        val link = if (messageId.isNullOrBlank()) "/chat/$conversationId" else "/chat/$conversationId?m=$messageId"
        val title = if (mention) {
            "有人@你 · ${conversationName.ifBlank { "新消息" }}"
        } else {
            conversationName.ifBlank { "新消息" }
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setNumber(unread.coerceAtLeast(1))
            .setGroup(GROUP_MESSAGES)
            .setAutoCancel(true)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openAppIntent(context, link))
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(conversationId.hashCode(), notification)
        }
    }

    /** DING：高优先级 + 全屏 Intent，锁屏也能直接弹出。 */
    fun ding(
        context: Context,
        title: String,
        body: String,
        conversationId: String?,
        senderName: String,
        deptName: String = "",
        senderTitle: String = "",
    ) {
        if (!canNotify(context)) return
        // 锁屏全屏页的语音播报文案与前台保持一致：维科生态协会 + 部门 + 职务 + 姓名 + 固定提示语（循环两遍）
        val alertText = org.wepo2021.office.core.notify.DingAlertPlayer.announcementText(senderName, deptName, senderTitle)
        val senderMeta = listOf("维科生态协会", deptName.trim().takeIf { it.isNotEmpty() }, senderTitle.trim().takeIf { it.isNotEmpty() })
            .filterNotNull().joinToString(" · ")
        val fullScreenIntent = Intent(context, DingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_BODY, body)
            putExtra(EXTRA_SENDER, senderName)
            putExtra(EXTRA_SENDER_META, senderMeta)
            putExtra(EXTRA_ALERT_TEXT, alertText)
            if (conversationId != null) putExtra(EXTRA_CONVERSATION_ID, conversationId)
        }
        val pending = PendingIntent.getActivity(
            context,
            ("ding:" + (conversationId ?: "x")).hashCode(),
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_DING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOngoing(false)
            .setWhen(System.currentTimeMillis())
            .setTimeoutAfter(60_000L)
            .setContentIntent(pending)
            .setFullScreenIntent(pending, true)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(DING_ID, notification)
        }
    }

    fun notice(context: Context, id: String, title: String, body: String, link: String?) {
        if (!canNotify(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_NOTICE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent(context, link))
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(id.hashCode(), notification)
        }
    }

    /** 后台来电：高优先级 + 铃声 + 振动 + 全屏来电提醒。 */
    fun call(context: Context, callId: String, fromName: String, mode: String) {
        if (!canNotify(context)) return
        val pending = openAppIntent(context, null)
        val title = if (mode == "video") "视频来电" else "语音来电"
        val notification = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText("$fromName 邀请你进行通话")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOngoing(false)
            .setWhen(System.currentTimeMillis())
            .setTimeoutAfter(40_000L)
            .setContentIntent(pending)
            .setFullScreenIntent(pending, true)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(("call:$callId").hashCode(), notification)
        }
    }

    fun keepAlive(context: Context): Notification =
        NotificationCompat.Builder(context, CHANNEL_KEEPALIVE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("维科办公正在后台运行")
            .setContentText("消息、DING 与全球加速保持在线 · 请勿清除本通知")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("消息、DING 与全球加速保持在线。为防止被系统清理，请在最近任务中下拉或长按锁定「维科办公」。"),
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent(context, null))
            .build()

    /** 取消某通来电对应的系统通知（接听/拒绝/悬浮卡片关闭后调用，避免通知与通话界面重复）。 */
    fun cancelCall(context: Context, callId: String) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(("call:$callId").hashCode())
        }
    }

    fun cancelMessages(context: Context) {
        runCatching {
            val manager = NotificationManagerCompat.from(context)
            manager.cancelAll()
        }
    }

    const val DING_ID = 2001
}

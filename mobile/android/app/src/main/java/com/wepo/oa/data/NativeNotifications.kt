package com.wepo.oa.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.wepo.oa.MainActivity
import com.wepo.oa.R
import com.wepo.oa.WepoApplication

object NativeNotifications {
    // v3：旧版本的审批渠道为 DEFAULT。Android 不会通过 createNotificationChannel
    // 提高已存在渠道的重要性，因此使用新 ID 并清理旧渠道，确保升级后配置真正生效。
    const val CHANNEL_MESSAGES = "wepo_messages_v3"
    const val CHANNEL_FRIENDS = "wepo_friends_v3"
    const val CHANNEL_APPROVALS = "wepo_approvals_v3"
    const val CHANNEL_ANNOUNCEMENTS = "wepo_announcements_v3"
    const val CHANNEL_DING = "wepo_ding_v4"
    const val CHANNEL_CALLS = "wepo_calls_v3"
    const val CHANNEL_SYNC = "wepo_sync_v3"

    const val ACTION_MARK_READ = "com.wepo.oa.notification.action.MARK_READ"
    const val ACTION_DISMISS = "com.wepo.oa.notification.action.DISMISS"
    const val EXTRA_NOTIFICATION_ID = "notification_id"
    const val EXTRA_NOTIFY_ID = "notify_id"
    const val EXTRA_CONVERSATION_ID = "conversation_id"
    const val EXTRA_DEEP_LINK = "deep_link"
    const val EXTRA_CHANNEL = "channel"

    private val LEGACY_CHANNELS = listOf(
        "wepo_messages",
        "wepo_friends", "wepo_friends_v2",
        "wepo_approvals",
        "wepo_announcements",
        "wepo_calls", "wepo_calls_v2",
        "wepo_sync"
    )

    private val GREEN_LIGHT = 0xFF48CB9B.toInt()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannels(
            listOf(
                channel(
                    context,
                    CHANNEL_MESSAGES, "消息", "单聊、群聊新消息",
                    NotificationManager.IMPORTANCE_HIGH,
                    longArrayOf(0, 90, 60, 120)
                ),
                channel(
                    context,
                    CHANNEL_FRIENDS, "好友申请", "新的好友申请、处理结果与角标提醒",
                    NotificationManager.IMPORTANCE_HIGH,
                    longArrayOf(0, 120, 90, 160)
                ),
                channel(
                    context,
                    CHANNEL_APPROVALS, "审批与公文", "待办审批、公文与流程进展",
                    NotificationManager.IMPORTANCE_HIGH,
                    longArrayOf(0, 100, 70, 120)
                ),
                channel(
                    context,
                    CHANNEL_ANNOUNCEMENTS, "公告与催读", "全员公告、催读通知（DING 另有强提醒渠道）",
                    NotificationManager.IMPORTANCE_HIGH,
                    longArrayOf(0, 140, 80, 160)
                ),
                channel(
                    context,
                    CHANNEL_DING, "DING 紧急提醒", "DING 语音强提醒；静音/勿扰下由应用拉满警报音量朗读",
                    NotificationManager.IMPORTANCE_HIGH,
                    longArrayOf(0, 180, 100, 220),
                    alarmSpeech = true
                ),
                channel(
                    context,
                    CHANNEL_CALLS, "会议与通话", "来电、会议开始提醒",
                    NotificationManager.IMPORTANCE_HIGH,
                    longArrayOf(0)
                ),
                channel(
                    context,
                    CHANNEL_SYNC, "后台同步", "实时连接与传输状态",
                    NotificationManager.IMPORTANCE_LOW,
                    longArrayOf(0)
                )
            )
        )
        LEGACY_CHANNELS.forEach { id ->
            runCatching { manager.deleteNotificationChannel(id) }
        }
    }

    private fun channel(
        context: Context,
        id: String,
        name: String,
        description: String,
        importance: Int,
        vibration: LongArray,
        alarmSpeech: Boolean = false
    ): NotificationChannel = NotificationChannel(id, name, importance).apply {
        this.description = description
        val backgroundSync = id == CHANNEL_SYNC
        val calls = id == CHANNEL_CALLS || alarmSpeech
        setShowBadge(!backgroundSync)
        lockscreenVisibility = if (backgroundSync) Notification.VISIBILITY_SECRET else Notification.VISIBILITY_PUBLIC
        enableLights(!backgroundSync)
        lightColor = GREEN_LIGHT
        if (alarmSpeech && canBypassDnd(context)) {
            runCatching { setBypassDnd(true) }
        }
        enableVibration(!backgroundSync && !calls)
        if (!backgroundSync && !calls) vibrationPattern = vibration
        if (calls || backgroundSync) {
            // 来电与 DING 的语音/节奏振动由专用播放器统一处理，避免系统提示音叠加。
            setSound(null, null)
        } else {
            val audio = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            setSound(Settings.System.DEFAULT_NOTIFICATION_URI, audio)
        }
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    fun show(
        context: Context,
        channel: String,
        id: Int,
        title: String,
        body: String,
        deepLink: String,
        notificationId: String? = null,
        conversationId: String? = null
    ) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val target = NotificationTargets.parse(deepLink, notificationId, conversationId)

        val contentIntent = Intent(context, MainActivity::class.java).apply {
            action = "com.wepo.oa.DEEP_LINK"
            data = notificationUri(channel, id, "open")
            // MainActivity 沿用历史 "deepLink" extra；EXTRA_DEEP_LINK 供 Receiver 使用。
            putExtra("deepLink", deepLink)
            putExtra(EXTRA_DEEP_LINK, deepLink)
            putExtra(EXTRA_CHANNEL, channel)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            requestCode(id, channel, "open"),
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val readPending = actionPendingIntent(
            context, ACTION_MARK_READ, "read", id, channel, deepLink, target
        )
        val deletePending = actionPendingIntent(
            context, ACTION_DISMISS, "delete", id, channel, deepLink, target
        )

        val backgroundSync = channel == CHANNEL_SYNC
        val calls = channel == CHANNEL_CALLS
        val ding = channel == CHANNEL_DING
        val important = !backgroundSync
        val category = categoryFor(channel)
        val unread = (context.applicationContext as? WepoApplication)
            ?.appState?.totalUnread?.coerceIn(0, 999) ?: 0
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setNumber(unread)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setTicker("$title：$body")
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setOngoing(false)
            .setVisibility(
                if (backgroundSync) NotificationCompat.VISIBILITY_SECRET
                else NotificationCompat.VISIBILITY_PUBLIC
            )
            .setCategory(category)
            .setBadgeIconType(NotificationCompat.BADGE_ICON_SMALL)
            .setPriority(
                if (important) NotificationCompat.PRIORITY_HIGH
                else NotificationCompat.PRIORITY_LOW
            )
            .setContentIntent(contentPending)
            .addAction(
                NotificationCompat.Action.Builder(
                    R.drawable.ic_notification_read,
                    "标记已读",
                    readPending
                )
                    .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
                    .setShowsUserInterface(false)
                    .build()
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    R.drawable.ic_notification_delete,
                    "删除",
                    deletePending
                )
                    .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_DELETE)
                    .setShowsUserInterface(false)
                    .build()
            )

        if (important && !calls && !ding) {
            // Android 8+ 的 AudioAttributes 由渠道设置；兼容旧系统的 Builder 只接收 URI。
            builder.setSound(Settings.System.DEFAULT_NOTIFICATION_URI)
            builder.setVibrate(vibrationFor(channel))
        } else {
            // Android 7.x 及以下没有渠道，也要显式静音，避免与 CallRinger 叠加。
            builder.setSound(null)
            builder.setVibrate(longArrayOf(0L))
        }
        if (important) {
            builder.setLights(GREEN_LIGHT, 450, 1200)
        }

        runCatching { NotificationManagerCompat.from(context).notify(id, builder.build()) }
    }

    private fun vibrationFor(channel: String): LongArray = when (channel) {
        CHANNEL_FRIENDS -> longArrayOf(0, 120, 90, 160)
        CHANNEL_APPROVALS -> longArrayOf(0, 100, 70, 120)
        CHANNEL_ANNOUNCEMENTS -> longArrayOf(0, 140, 80, 160)
        else -> longArrayOf(0, 90, 60, 120)
    }

    private fun categoryFor(channel: String): String = when (channel) {
        CHANNEL_MESSAGES -> NotificationCompat.CATEGORY_MESSAGE
        CHANNEL_FRIENDS -> NotificationCompat.CATEGORY_SOCIAL
        CHANNEL_APPROVALS -> NotificationCompat.CATEGORY_EMAIL
        CHANNEL_ANNOUNCEMENTS, CHANNEL_DING -> NotificationCompat.CATEGORY_REMINDER
        CHANNEL_CALLS -> NotificationCompat.CATEGORY_CALL
        else -> NotificationCompat.CATEGORY_SERVICE
    }

    private fun actionPendingIntent(
        context: Context,
        action: String,
        kind: String,
        id: Int,
        channel: String,
        deepLink: String,
        target: NotificationTargets.Parsed
    ): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            this.action = action
            data = notificationUri(channel, id, kind)
            putExtra(EXTRA_NOTIFY_ID, id)
            putExtra(EXTRA_CHANNEL, channel)
            putExtra(EXTRA_DEEP_LINK, deepLink)
            putExtra(EXTRA_NOTIFICATION_ID, target.notificationId)
            putExtra(EXTRA_CONVERSATION_ID, target.conversationId)
            setPackage(context.packageName)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(id, channel, kind),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun notificationUri(channel: String, id: Int, kind: String): Uri =
        Uri.Builder()
            .scheme("wepo")
            .authority("notification")
            .appendPath(kind)
            .appendPath(channel)
            .appendPath(id.toString())
            .build()

    private fun requestCode(id: Int, channel: String, kind: String): Int =
        "$channel#$id#$kind".hashCode()

    fun cancel(context: Context, id: Int) {
        runCatching { NotificationManagerCompat.from(context).cancel(id) }
    }

    fun canBypassDnd(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.isNotificationPolicyAccessGranted
    }

    fun openDndAccessSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

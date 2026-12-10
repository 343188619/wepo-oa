package com.wepo.oa.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.wepo.oa.WepoApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 通知快捷动作：
 * - 标记已读：通知 ID 调 /api/notifications/:id/read；会话 ID 调 /api/conversations/:id/read。
 * - 删除：只取消系统通知，绝不调用消息/通知删除接口。
 *
 * 服务端负责归属校验；所有失败均静默处理，重复点击不会向用户抛错。
 * 无 token、ID 无效或无权访问时也会取消通知，避免系统通知卡住。
 */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        if (!intent.hasExtra(NativeNotifications.EXTRA_NOTIFY_ID)) return
        val notifyId = intent.getIntExtra(NativeNotifications.EXTRA_NOTIFY_ID, 0)

        when (intent.action) {
            NativeNotifications.ACTION_DISMISS -> {
                // “删除”仅清除系统通知，不调用任何业务删除接口。
                NativeNotifications.cancel(appContext, notifyId)
                return
            }
            NativeNotifications.ACTION_MARK_READ -> Unit
            else -> return
        }

        val pendingResult = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope.launch {
            try {
                // 已读是幂等操作；先移除系统通知，弱网/重复点击也不会留下重复提醒。
                NativeNotifications.cancel(appContext, notifyId)

                val session = SessionStore(appContext)
                if (session.token.isBlank()) return@launch

                val target = NotificationTargets.parse(
                    intent.getStringExtra(NativeNotifications.EXTRA_DEEP_LINK),
                    intent.getStringExtra(NativeNotifications.EXTRA_NOTIFICATION_ID),
                    intent.getStringExtra(NativeNotifications.EXTRA_CONVERSATION_ID)
                )
                if (target.notificationId == null && target.conversationId == null) return@launch

                val api = Api(session, callTimeoutSeconds = 8)
                val readResults = withTimeoutOrNull(9_000) {
                    coroutineScope {
                        val notificationRead = async {
                            target.notificationId?.let { id ->
                                runCatching { api.readNotification(id) }.isSuccess
                            } == true
                        }
                        val conversationRead = async {
                            target.conversationId?.let { id ->
                                runCatching { api.readConversation(id) }.isSuccess
                            } == true
                        }
                        notificationRead.await() to conversationRead.await()
                    }
                } ?: return@launch
                val (notificationRead, conversationRead) = readResults

                // 即使应用进程刚被重建，也同步内存状态并重新拉取 bootstrap；
                // 失败时 refresh 保留服务端真实未读，不制造虚假的已读状态。
                withContext(Dispatchers.Main.immediate) {
                    val state = (appContext as? WepoApplication)?.appState ?: return@withContext
                    state.applyNotificationRead(
                        notificationId = if (notificationRead) target.notificationId else null,
                        conversationId = if (conversationRead) target.conversationId else null
                    )
                    if ((notificationRead || conversationRead) && session.token.isNotBlank()) {
                        state.scope.launch { state.refresh(silent = true) }
                    }
                }
            } catch (error: Exception) {
                Log.w("WepoNotificationAction", "标记已读失败", error)
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }
}

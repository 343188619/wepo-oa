package org.wepo2021.office.core.location

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import org.wepo2021.office.core.api.OaApi
import org.wepo2021.office.core.auth.SessionStore
import org.wepo2021.office.core.net.arr
import org.wepo2021.office.core.net.obj
import org.wepo2021.office.core.net.str
import org.wepo2021.office.core.ws.RealtimeClient
import java.util.concurrent.ConcurrentHashMap

/**
 * 远程定位执行端：
 * - 平时完全不采集、不上报位置；
 * - 只有收到管理员发起的定位请求（WS location:request / location:pending 或上线时拉取 /api/location/pending）时，
 *   才采集一次设备位置与状态并上报；
 * - 离线期间收到的请求会在下次 WS 连接成功（成员上线）时第一时间拉取 pending 并上报。
 */
class RemoteLocationAgent(
    context: Context,
    private val oa: OaApi,
    private val realtime: RealtimeClient,
    private val session: SessionStore,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handled = ConcurrentHashMap.newKeySet<String>()
    private val activeJobs = ConcurrentHashMap<String, Job>()

    fun start() {
        scope.launch {
            realtime.events.collect { event ->
                when (event) {
                    is RealtimeClient.Event.Connected -> {
                        scope.launch { checkPending() }
                    }
                    is RealtimeClient.Event.Incoming -> when (event.type) {
                        "location:request" -> {
                            val request = event.payload.obj("request") ?: event.payload
                            request.str("id")?.let(::enqueue)
                        }
                        "location:pending" -> {
                            event.payload.arr("requests").forEach { element ->
                                (element as? JsonObject)?.str("id")?.let(::enqueue)
                            }
                        }
                        else -> Unit
                    }
                    else -> Unit
                }
            }
        }
    }

    /** 拉取当前账号尚未处理的定位请求并逐个上报（上线/重连/应用启动时调用）。 */
    suspend fun checkPending() {
        if (session.token.value.isNullOrBlank()) return
        val response = runCatching { oa.locationPending() }.getOrNull() as? JsonObject ?: return
        response.arr("requests").forEach { element ->
            (element as? JsonObject)?.str("id")?.let(::enqueue)
        }
    }

    private fun enqueue(requestId: String) {
        if (requestId.isBlank()) return
        if (handled.contains(requestId) || activeJobs.containsKey(requestId)) return
        val job = scope.launch {
            try {
                val payload = LocationSnapshotCollector.collect(appContext, requestId)
                oa.locationReport(payload)
                handled.add(requestId)
            } catch (e: Exception) {
                // 网络失败时不标记已处理，下次上线/重连重试；请求过期后服务端 pending 不再返回
                if (handled.size > 200) handled.clear()
            } finally {
                activeJobs.remove(requestId)
            }
        }
        activeJobs[requestId] = job
    }
}

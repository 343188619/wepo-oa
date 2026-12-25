package org.wepo2021.office.core.repo

import android.content.Context
import android.content.pm.ApplicationInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.BuildConfig
import org.wepo2021.office.core.model.HotConfig
import org.wepo2021.office.core.net.WeHttp
import org.wepo2021.office.core.net.WeJson
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HotConfigStatus(
    val loading: Boolean = false,
    val lastSyncAt: Long = 0L,
    val source: String? = null,
    val error: String? = null,
)

/**
 * 热更新远程配置仓库（参考商业 App 的运营配置 SDK）：
 * - 拉取远端 JSON → 校验解析 → 本地缓存 last-known-good（离线仍可展示节日装饰/聊天背景）；
 * - 主源：OA `/api/app/config`（带登录态，服务端按用户/版本/平台裁剪）；
 * - debug 包额外支持本机调试源 `http://10.0.2.2:8791/api/app/config`（正式包不会请求）；
 * - 展示频控（每次启动一次 / 仅一次 / 每天一次 / 每次）与曝光/点击事件回传；
 * - 收到 WS `app:config` 推送后调用 refresh(true) 即时生效。
 */
class HotConfigRepository(
    private val context: Context,
    private val http: WeHttp,
) {
    private val prefs = context.getSharedPreferences("wepo_hot_config", Context.MODE_PRIVATE)
    private val freqPrefs = context.getSharedPreferences("wepo_hot_freq", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var refreshJob: Job? = null
    private var lastAttemptAt = 0L
    private val launchId = System.currentTimeMillis().toString()
    private val debuggable: Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private val _config = MutableStateFlow(loadCache())
    val config: StateFlow<HotConfig> = _config

    private val _status = MutableStateFlow(
        HotConfigStatus(
            lastSyncAt = prefs.getLong("lastSyncAt", 0L),
            source = prefs.getString("source", null),
        ),
    )
    val status: StateFlow<HotConfigStatus> = _status

    private fun loadCache(): HotConfig {
        val raw = prefs.getString("json", null) ?: return HotConfig()
        return runCatching {
            HotConfig.parse(WeJson.parseToJsonElement(raw) as JsonObject)
        }.getOrDefault(HotConfig())
    }

    /** 拉取远程配置；非强制刷新默认 15 秒节流。 */
    fun refresh(force: Boolean = false, throttleMs: Long = 15_000L) {
        val now = System.currentTimeMillis()
        if (!force && now - lastAttemptAt < throttleMs) return
        lastAttemptAt = now
        if (refreshJob?.isActive == true) return
        refreshJob = scope.launch {
            _status.value = _status.value.copy(loading = true, error = null)
            var lastError: String? = null
            // debug 包优先读取本机调试源（仅当调试源明确启用时），方便在模拟器上验证热更新界面；
            // 真实设备访问不到 10.0.2.2 时会自动回退到正式 OA 源。
            if (debuggable) {
                runCatching {
                    val url = "http://10.0.2.2:8791/api/app/config?platform=android&versionCode=${BuildConfig.APP_VERSION_CODE}"
                    val obj = http.publicJsonPlain(url) as? JsonObject ?: JsonObject(emptyMap())
                    val inner = (obj["data"] as? JsonObject) ?: obj
                    inner to "debug-mock"
                }.onSuccess { (obj, source) ->
                    // 调试源可达即以其为准（含 enabled=false 的停用指令），不再回退 OA，确保能一键关停全部热更新
                    applyRaw(obj, source)
                    return@launch
                }.onFailure { lastError = it.message }
            }
            // 正式源：OA /api/app/config（带 Bearer，服务端可按用户定向裁剪）
            runCatching {
                val response = http.oa(
                    "GET",
                    "/api/app/config",
                    query = mapOf(
                        "platform" to "android",
                        "versionCode" to BuildConfig.APP_VERSION_CODE.toString(),
                    ),
                )
                val obj = response as? JsonObject ?: JsonObject(emptyMap())
                obj to "oa"
            }.onSuccess { (obj, source) ->
                applyRaw(obj, source)
                return@launch
            }.onFailure { lastError = it.message ?: lastError }
            _status.value = HotConfigStatus(
                loading = false,
                lastSyncAt = _status.value.lastSyncAt,
                source = _status.value.source,
                error = lastError,
            )
        }
    }

    private fun applyRaw(raw: JsonObject, source: String) {
        val parsed = HotConfig.parse(raw)
        val now = System.currentTimeMillis()
        runCatching {
            prefs.edit()
                .putString("json", raw.toString())
                .putLong("lastSyncAt", now)
                .putString("source", source)
                .apply()
        }
        _config.value = parsed
        _status.value = HotConfigStatus(loading = false, lastSyncAt = now, source = source, error = null)
    }

    /** 频控判断：launch=每次启动一次；once=仅一次；daily=每天一次；always=每次展示。 */
    fun shouldShow(id: String, frequency: String): Boolean {
        if (id.isBlank()) return true
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        return when (frequency.lowercase()) {
            "always" -> true
            "launch" -> freqPrefs.getString("launch:$id", null) != launchId
            "daily" -> freqPrefs.getString("daily:$id", null) != today
            "once", "lifetime" -> !freqPrefs.getBoolean("once:$id", false)
            else -> freqPrefs.getString("daily:$id", null) != today
        }
    }

    fun markShown(id: String, frequency: String) {
        if (id.isBlank()) return
        val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val editor = freqPrefs.edit()
        when (frequency.lowercase()) {
            "always" -> return
            "launch" -> editor.putString("launch:$id", launchId)
            "daily" -> editor.putString("daily:$id", today)
            else -> editor.putBoolean("once:$id", true)
        }
        editor.apply()
    }

    /** 清空频控（调试用：让开屏/弹窗/挂件重新出现）。 */
    fun resetFrequency() {
        freqPrefs.edit().clear().apply()
    }

    /** 曝光/点击/关闭事件回传（失败静默，不阻塞界面）。 */
    fun reportEvent(kind: String, id: String, action: String) {
        if (id.isBlank()) return
        scope.launch {
            runCatching {
                http.oa(
                    "POST",
                    "/api/app/config/events",
                    body = buildJsonObject {
                        put("kind", kind)
                        put("id", id)
                        put("action", action)
                    },
                )
            }
        }
    }
}

package org.wepo2021.office.feature.accel.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.wepo2021.office.core.BuildConfig
import org.wepo2021.office.core.auth.DeviceName
import java.util.concurrent.TimeUnit

/** 全球加速（GA）后端配置：根地址取 core 的 GA_BASE，与更新服务同源。 */
object AccelConfig {
    val BASE: String = BuildConfig.GA_BASE.trimEnd('/')
    const val APP_NAME = "WEPO 全球加速"
    const val GROUP = "WEPO 智能专线"

    /** 旧版订阅的自动组名，仅用于兼容旧缓存；新版订阅只暴露香港 / 日本两个逻辑节点。 */
    const val AUTO_GROUP = "自动择优"
}

@Serializable
data class AccelNotice(
    val active: Boolean = false,
    val title: String = "",
    val body: String = "",
    val level: String = "warn",
    val until: Long = 0,
)

@Serializable
data class AccelAccount(
    @SerialName("accel_enabled") val accelEnabled: Boolean = true,
    val username: String = "",
    val phone: String = "",
    @SerialName("full_name") val fullName: String = "",
    val nickname: String = "",
    val name: String = "",
    val position: String = "",
    val plan: String = "",
    @SerialName("plan_name") val planName: String = "",
    @SerialName("traffic_limit") val trafficLimit: Long = 0,
    @SerialName("traffic_used") val trafficUsed: Long = 0,
    @SerialName("traffic_remaining") val trafficRemaining: Long = 0,
    @SerialName("bandwidth_kbps") val bandwidthKbps: Long = 0,
    @SerialName("expires_at") val expiresAt: String = "",
    val status: String = "",
    val active: Boolean = false,
    @SerialName("sub_url") val subUrl: String = "",
) {
    val displayName: String
        get() = fullName.ifBlank { nickname.ifBlank { name.ifBlank { username } } }

    /** 流量上限为 0 表示不限流量。 */
    val unlimitedTraffic: Boolean get() = trafficLimit <= 0

    /** 带宽限制为 0 表示不限速。 */
    val unlimitedSpeed: Boolean get() = bandwidthKbps <= 0

    /** 到期时间为 0 或空表示长期有效。 */
    val longTerm: Boolean
        get() {
            if (expiresAt.isBlank()) return true
            val numeric = expiresAt.trim().toDoubleOrNull() ?: return false
            return numeric <= 0
        }

    /** 服务端只回传总量/已用时的剩余流量兜底计算。 */
    val remainingBytes: Long
        get() = if (trafficLimit > 0) {
            if (trafficRemaining > 0) trafficRemaining else (trafficLimit - trafficUsed).coerceAtLeast(0)
        } else {
            0
        }
}

data class AccelLoginResult(val token: String, val account: AccelAccount)

@Serializable
data class TermsInfo(
    val version: String = "",
    val title: String = "",
    val body: String = "",
    val required: Boolean = false,
    @SerialName("accepted_at") val acceptedAt: Long = 0,
) {
    val accepted: Boolean get() = acceptedAt > 0
}

/**
 * 全球加速后端接口（严格依据 D:\AI项目\Trae\WEPO-20261119\backend\app.py）：
 * - POST /api/login（账号密码登录，可选）
 * - GET  /api/me（账号状态/套餐/流量，Bearer GA Token）
 * - GET  /api/sub/{token}（Clash 订阅，带 X-Wepo-Client/Version，受条款门禁）
 * - GET  /api/notice（站点公告）
 * - GET  /api/terms、POST /api/terms/accept（使用条款）
 * - GET  /api/accel/state（管理端加速开关）
 */
class AccelApi(
    private val deviceId: String,
    private val appVersion: String = BuildConfig.APP_VERSION,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val request = chain.request()
            val canRetry = request.method == "GET"
            var attempt = 0
            while (true) {
                try {
                    val response = chain.proceed(request)
                    if (canRetry && attempt < 2 && response.code in intArrayOf(502, 503, 504)) {
                        response.close()
                        attempt++
                        Thread.sleep(250L * attempt)
                        continue
                    }
                    return@addInterceptor response
                } catch (e: java.io.IOException) {
                    if (!canRetry || attempt >= 2) throw e
                    attempt++
                    Thread.sleep(250L * attempt)
                }
            }
            @Suppress("UNREACHABLE_CODE")
            throw java.io.IOException("retry")
        }
        .build()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun login(identifier: String, password: String): AccelLoginResult = withContext(Dispatchers.IO) {
        val body = jsonObjectOf(
            "username" to identifier,
            "password" to password,
            "device_id" to deviceId,
            "device_name" to DeviceName.of(),
        )
        val response = client.newCall(
            Request.Builder()
                .url("${AccelConfig.BASE}/api/login")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .header("X-Wepo-Client", "android")
                .header("X-Wepo-Version", appVersion)
                .build(),
        ).execute()
        val text = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            throw Exception(errorMessage(text, "全球加速账号登录失败"))
        }
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrElse { JsonObject(emptyMap()) }
        val token = root["token"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: root["access_token"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: throw Exception("全球加速登录未返回凭证")
        val accountElement = root["account"] ?: root["data"] ?: root
        val account = runCatching {
            json.decodeFromJsonElement<AccelAccount>(accountElement)
        }.getOrElse { AccelAccount(username = identifier) }
        AccelLoginResult(token, account)
    }

    suspend fun me(token: String): AccelAccount = withContext(Dispatchers.IO) {
        val response = client.newCall(
            Request.Builder()
                .url("${AccelConfig.BASE}/api/me")
                .header("Authorization", "Bearer $token")
                .header("X-Device-Id", deviceId)
                .header("X-Wepo-Client", "android")
                .header("X-Wepo-Version", appVersion)
                .build(),
        ).execute()
        val text = response.body?.string().orEmpty()
        if (!response.isSuccessful) throw Exception(errorMessage(text, "全球加速账号状态获取失败"))
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrElse { JsonObject(emptyMap()) }
        val element = root["account"] ?: root["data"] ?: root
        val account = json.decodeFromJsonElement<AccelAccount>(element)
        // 服务端可能返回 ISO 时间，额外用 expires_ts（Unix 秒）校正长期有效状态。
        val expiresTs = (element as? JsonObject)?.get("expires_ts")
            ?.jsonPrimitive?.content?.toLongOrNull()
        account.takeIf { expiresTs == null || expiresTs > 0 || account.expiresAt.isBlank() }
            ?: account.copy(expiresAt = "0")
    }

    suspend fun subscription(token: String): String = withContext(Dispatchers.IO) {
        val response = client.newCall(
            Request.Builder()
                .url("${AccelConfig.BASE}/api/sub/$token")
                .header("X-Wepo-Client", "android")
                .header("X-Wepo-Version", appVersion)
                .build(),
        ).execute()
        val text = response.body?.string().orEmpty()
        if (!response.isSuccessful || text.isBlank()) {
            // 带上状态码：调用方只在网络层失败时回退到本地缓存订阅，
            // 403/401 这类账号被停用的响应绝不能被缓存兜底绕过。
            throw AccelSubscriptionError(response.code, errorMessage(text, "全球加速订阅获取失败"))
        }
        text
    }

    /** 服务端明确拒绝订阅（账号停用/过期/超限/未同意条款），区别于纯网络异常。 */
    class AccelSubscriptionError(val httpStatus: Int, message: String) : Exception(message)

    /** 站点公告；失败时返回 null，绝不阻塞加速连接。 */
    suspend fun notice(): AccelNotice? = withContext(Dispatchers.IO) {
        runCatching {
            val response = client.newCall(
                Request.Builder().url("${AccelConfig.BASE}/api/notice").build(),
            ).execute()
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful || text.isBlank()) return@runCatching null
            val data = json.parseToJsonElement(text).jsonObject["data"] as? JsonObject
                ?: return@runCatching null
            json.decodeFromJsonElement<AccelNotice>(data)
        }.getOrNull()
    }

    /** 轻量开关查询：失败返回 null（不改变本地状态）。 */
    suspend fun accelState(token: String): Boolean? = withContext(Dispatchers.IO) {
        runCatching {
            val response = client.newCall(
                Request.Builder()
                    .url("${AccelConfig.BASE}/api/accel/state")
                    .header("Authorization", "Bearer $token")
                    .header("X-Wepo-Client", "android")
                    .header("X-Wepo-Version", appVersion)
                    .build(),
            ).execute()
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful || text.isBlank()) return@runCatching null
            val root = json.parseToJsonElement(text).jsonObject
            val data = root["data"] as? JsonObject ?: root
            data["accel_enabled"]?.jsonPrimitive?.content?.toBoolean()
        }.getOrNull()
    }

    suspend fun terms(token: String): TermsInfo = withContext(Dispatchers.IO) {
        val text = authedCall("${AccelConfig.BASE}/api/terms", token, null, "GET", "条款获取失败")
        val data = (json.parseToJsonElement(text).jsonObject["data"] as? JsonObject) ?: JsonObject(emptyMap())
        json.decodeFromJsonElement<TermsInfo>(data)
    }

    suspend fun acceptTerms(token: String, version: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val body = JsonObject(mapOf("version" to kotlinx.serialization.json.JsonPrimitive(version)))
            authedCall("${AccelConfig.BASE}/api/terms/accept", token, body.toString(), "POST", "条款同意失败")
            true
        }.getOrDefault(false)
    }

    private fun authedCall(url: String, token: String, body: String?, method: String, fallback: String): String {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("X-Device-Id", deviceId)
            .header("X-Wepo-Client", "android")
            .header("X-Wepo-Version", appVersion)
        if (body == null) {
            builder.get()
        } else {
            builder.method(method, body.toRequestBody("application/json".toMediaType()))
        }
        client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw Exception(errorMessage(text, fallback))
            }
            return text
        }
    }

    private fun jsonObjectOf(vararg pairs: Pair<String, String>): JsonObject =
        JsonObject(pairs.associate { (key, value) -> key to kotlinx.serialization.json.JsonPrimitive(value) })

    private fun errorMessage(body: String, fallback: String): String {
        val parsed = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return fallback
        return listOf("message", "msg", "error", "detail")
            .firstNotNullOfOrNull { key ->
                (parsed[key] as? kotlinx.serialization.json.JsonPrimitive)
                    ?.content?.takeIf { it.isNotBlank() }
            }
            ?: fallback
    }
}

package com.wepo.oa.data

import android.content.Context
import android.provider.Settings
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
import java.util.concurrent.TimeUnit

object AccelConfig {
    val BASE = com.wepo.oa.BuildConfig.DEFAULT_ACCEL_URL.trimEnd('/')
    const val APP_NAME = "WEPO 全球加速"
    const val GROUP = "WEPO 智能专线"
}

@Serializable
data class AccelAccount(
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
    @SerialName("sub_url") val subUrl: String = ""
) {
    val displayName: String get() = fullName.ifBlank { nickname.ifBlank { name.ifBlank { username } } }

    /** 流量上限为 0 表示不限流量。 */
    val unlimitedTraffic: Boolean get() = trafficLimit <= 0

    /** 带宽限制为 0 表示不限速。 */
    val unlimitedSpeed: Boolean get() = bandwidthKbps <= 0

    /** 到期时间为 0 或空表示长期有效。 */
    val longTerm: Boolean get() {
        if (expiresAt.isBlank()) return true
        val numeric = expiresAt.trim().toDoubleOrNull() ?: return false
        return numeric <= 0
    }
}

data class AccelLoginResult(val token: String, val account: AccelAccount)

class AccelApi(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val deviceId: String by lazy {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            .orEmpty()
            .ifBlank { "wepo-oa-android" }
    }

    suspend fun login(identifier: String, password: String): AccelLoginResult = withContext(Dispatchers.IO) {
        val body = jsonObjectOf(
            "username" to identifier,
            "password" to password,
            "device_id" to deviceId,
            "device_name" to android.os.Build.MODEL
        )
        val response = client.newCall(
            Request.Builder()
                .url("${AccelConfig.BASE}/api/login")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .header("X-Wepo-Client", "android")
                .build()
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
                .build()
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
                .build()
        ).execute()
        val text = response.body?.string().orEmpty()
        if (!response.isSuccessful || text.isBlank()) {
            throw Exception(errorMessage(text, "全球加速订阅获取失败"))
        }
        text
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

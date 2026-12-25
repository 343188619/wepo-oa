package org.wepo2021.office.core.auth

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.wepo2021.office.core.net.WeJson
import kotlinx.serialization.json.JsonObject
import java.security.SecureRandom
import java.util.UUID

/**
 * 会话存储：Token 只落在 EncryptedSharedPreferences（Keystore 主密钥）。
 * 若设备 Keystore 异常，降级为「仅内存会话」，本次进程内可用，退出即失效——不落明文。
 */
class SessionStore(private val context: Context) {

    private val prefs: SharedPreferences? = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "wepo_session",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    } catch (e: Exception) {
        null
    }

    private var memoryToken: String? = null
    private var memoryUser: String? = null

    private val _token = MutableStateFlow(loadToken())
    val token: StateFlow<String?> = _token

    private val _user = MutableStateFlow(loadUser())
    val user: StateFlow<JsonObject?> = _user

    private fun loadToken(): String? = prefs?.getString(KEY_TOKEN, null) ?: memoryToken

    private fun loadUser(): JsonObject? {
        val raw = prefs?.getString(KEY_USER, null) ?: memoryUser ?: return null
        return runCatching { WeJson.parseToJsonElement(raw) as JsonObject }.getOrNull()
    }

    fun save(token: String, user: JsonObject) {
        memoryToken = token
        memoryUser = user.toString()
        prefs?.edit()?.putString(KEY_TOKEN, token)?.putString(KEY_USER, user.toString())?.apply()
        _token.value = token
        _user.value = user
    }

    fun updateUser(user: JsonObject) {
        memoryUser = user.toString()
        prefs?.edit()?.putString(KEY_USER, user.toString())?.apply()
        _user.value = user
    }

    fun clear() {
        memoryToken = null
        memoryUser = null
        prefs?.edit()?.clear()?.apply()
        _token.value = null
        _user.value = null
    }

    val hasSession: Boolean get() = !_token.value.isNullOrBlank()

    // ---- 设备标识（仅供接口请求头使用） ----

    /** 设备标识：接口请求头使用，首次生成后固定，不含任何个人信息。 */
    val deviceId: String by lazy {
        val existing = prefs?.getString(KEY_DEVICE_ID, null)
        if (existing != null) return@lazy existing
        val generated = UUID.randomUUID().toString().replace("-", "").take(24)
        prefs?.edit()?.putString(KEY_DEVICE_ID, generated)?.apply()
        generated
    }

    private companion object {
        const val KEY_TOKEN = "oa_token"
        const val KEY_USER = "oa_user"
        const val KEY_DEVICE_ID = "device_id"
    }
}

/** 设备名只用于「登录设备」列表展示，取厂商与型号，不含用户信息。 */
object DeviceName {
    fun of(): String {
        val manufacturer = android.os.Build.MANUFACTURER?.trim().orEmpty()
        val model = android.os.Build.MODEL?.trim().orEmpty()
        val name = listOf(manufacturer, model).filter { it.isNotBlank() }.joinToString(" ")
        return name.ifBlank { "Android" }.take(80)
    }
}

/** 生成一次性的随机串，用于幂等 clientId 或本地草稿键。 */
object Ids {
    private val random = SecureRandom()

    fun clientId(): String {
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun local(): String = UUID.randomUUID().toString()
}

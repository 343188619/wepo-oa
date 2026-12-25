package org.wepo2021.office.core.crypto

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.wepo2021.office.core.net.WeJson
import org.wepo2021.office.core.net.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.util.UUID

/**
 * 身份密钥存储：私钥只进 EncryptedSharedPreferences（Keystore 主密钥）。
 * Keystore 不可用时退化为「仅内存身份」——本次进程可收发加密消息，重启后重新生成，
 * 旧消息会明确显示「无法解密」，绝不把私钥落成明文。
 */
class E2eIdentityStore(context: Context) {

    private val appContext: Context = context.applicationContext

    private val prefs: SharedPreferences? = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "wepo_e2e",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    } catch (e: Exception) {
        null
    }

    private val memory = mutableMapOf<String, String>()
    private var memoryDeviceId: String? = null
    /** 当前身份 + 历史归档私钥列表缓存：避免批量解密时每条消息都反序列化一次 JSON。 */
    @Volatile
    private var privateKeysCache: Pair<String, List<E2eJwk>>? = null

    private fun read(key: String): String? = prefs?.getString(key, null) ?: memory[key]

    private fun write(key: String, value: String?) {
        if (key == DEVICE_ID) {
            // 设备 ID 变化不影响私钥列表缓存
        } else {
            privateKeysCache = null
        }
        if (value == null) {
            memory.remove(key)
            prefs?.edit()?.remove(key)?.apply()
        } else {
            memory[key] = value
            prefs?.edit()?.putString(key, value)?.apply()
        }
    }

    /** 本机在端到端加密里的设备标识；首次生成后固定，换机恢复身份时会随之恢复。 */
    val deviceId: String
        get() {
            val existing = read(DEVICE_ID) ?: memoryDeviceId
            if (!existing.isNullOrBlank() && DEVICE_ID_RE.matches(existing)) {
                memoryDeviceId = existing
                return existing
            }
            val generated = UUID.randomUUID().toString()
            memoryDeviceId = generated
            write(DEVICE_ID, generated)
            return generated
        }

    fun setDeviceId(value: String): Boolean {
        if (!DEVICE_ID_RE.matches(value)) return false
        memoryDeviceId = value
        write(DEVICE_ID, value)
        return true
    }

    fun privateKey(userId: String): E2eJwk? = parse(read(privateKeyName(userId)))

    fun publicKey(userId: String): E2eJwk? = parse(read(publicKeyName(userId)))

    fun hasIdentity(userId: String): Boolean = privateKey(userId)?.isPrivate == true

    /** 本账号可用的全部私钥：当前主身份 + 历史/迁移归档身份（用于解旧消息，不改变当前注册密钥）。 */
    fun privateKeys(userId: String): List<E2eJwk> {
        privateKeysCache?.let { cached -> if (cached.first == userId) return cached.second }
        val out = mutableListOf<E2eJwk>()
        val seen = mutableSetOf<String>()
        privateKey(userId)?.takeIf { it.isPrivate }?.let { if (seen.add(it.signature)) out += it }
        readHistory(privateHistoryName(userId)).forEach { key ->
            if (key.isPrivate && seen.add(key.signature)) out += key
        }
        privateKeysCache = userId to out
        return out
    }

    fun saveIdentity(userId: String, privateKey: E2eJwk, publicKey: E2eJwk) {
        val existing = privateKey(userId)
        if (existing != null && existing.isPrivate && existing.signature != privateKey.signature) {
            archiveKey(userId, existing)
        }
        write(privateKeyName(userId), privateKey.toJson().toString())
        write(publicKeyName(userId), publicKey.publicOnly().toJson().toString())
    }

    /** 把额外/旧版本私钥放入历史归档，之后解密会逐一尝试，不会影响当前主身份。 */
    fun archivePrivateKey(userId: String, key: E2eJwk) {
        if (!key.isPrivate) return
        val current = privateKey(userId)
        if (current != null && current.signature == key.signature) return
        archiveKey(userId, key)
    }

    private fun archiveKey(userId: String, key: E2eJwk) {
        if (!key.isPrivate) return
        val history = readHistory(privateHistoryName(userId)).toMutableList()
        if (history.none { it.signature == key.signature }) {
            history += key.publicOnly().copy(d = key.d)
            writeHistory(privateHistoryName(userId), history.takeLast(16))
        }
    }

    private fun readHistory(name: String): List<E2eJwk> {
        val raw = read(name) ?: return emptyList()
        return runCatching {
            val arr = WeJson.parseToJsonElement(raw) as? JsonArray ?: return@runCatching emptyList()
            arr.mapNotNull { el -> E2eJwk.from(el as? JsonObject) }
        }.getOrDefault(emptyList())
    }

    private fun writeHistory(name: String, keys: List<E2eJwk>) {
        val arr = JsonArray(keys.map { it.toJson() })
        write(name, arr.toString())
    }

    /**
     * 从老版本 APP 的 SharedPreferences（wepo.e2e）迁移身份密钥与设备 ID：
     * 老版本使用明文 prefs + PKCS#8 私钥，新版本使用加密 prefs + JWK。
     * 同包名升级时两者共享沙箱，可直接读旧 prefs 恢复旧身份，旧私聊/群聊消息立即可解密。
     */
    fun importLegacyIdentity(userId: String): Boolean {
        val legacy = runCatching { appContext.getSharedPreferences("wepo.e2e", Context.MODE_PRIVATE) }.getOrNull() ?: return false
        val privB64 = legacy.getString("priv.$userId", null)?.takeIf { it.isNotBlank() } ?: return false
        val pubRaw = legacy.getString("pub.$userId", null).orEmpty()
        val key = runCatching { WeCrypto.jwkFromLegacyBackup(privB64, pubRaw) }.getOrNull() ?: return false
        val legacyDevice = legacy.getString("device_id", null)
        if (privateKey(userId) == null) {
            if (!legacyDevice.isNullOrBlank() && DEVICE_ID_RE.matches(legacyDevice)) setDeviceId(legacyDevice)
            write(privateKeyName(userId), key.toJson().toString())
            write(publicKeyName(userId), key.publicOnly().toJson().toString())
        } else {
            archivePrivateKey(userId, key)
        }
        return true
    }

    private fun parse(raw: String?): E2eJwk? {
        if (raw.isNullOrBlank()) return null
        return runCatching { E2eJwk.from(WeJson.parseToJsonElement(raw) as JsonObject) }.getOrNull()
    }

    private fun privateKeyName(userId: String) = "priv.$userId"

    private fun publicKeyName(userId: String) = "pub.$userId"

    private fun privateHistoryName(userId: String) = "privhs.$userId"

    private companion object {
        const val DEVICE_ID = "e2e.device"
        val DEVICE_ID_RE = Regex("^[A-Za-z0-9_.:-]{4,80}$")
    }
}

/** 解析 /api/e2e/backup 返回的备份块。 */
fun parseBackupBlob(element: kotlinx.serialization.json.JsonElement?): E2eBackupBlob? {
    val obj = element as? JsonObject ?: return null
    val payload = obj["backup"] as? JsonObject ?: obj
    return parseBackupObject(payload)
}

private fun parseBackupObject(payload: JsonObject?): E2eBackupBlob? {
    if (payload == null) return null
    val salt = payload.str("salt") ?: return null
    val iv = payload.str("iv") ?: return null
    val data = payload.str("data") ?: return null
    if (salt.isBlank() || iv.isBlank() || data.isBlank()) return null
    return E2eBackupBlob(salt = salt, iv = iv, data = data, v = payload.str("v")?.toIntOrNull() ?: 1)
}

/** 解析备份历史列表（服务端保留的旧备份密文），用于找回旧身份私钥。 */
fun parseBackupHistory(element: kotlinx.serialization.json.JsonElement?): List<E2eBackupBlob> {
    val obj = element as? JsonObject ?: return emptyList()
    val arr = obj["history"] as? JsonArray ?: return emptyList()
    return arr.mapNotNull { parseBackupObject(it as? JsonObject) }
}

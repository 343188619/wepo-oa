package org.wepo2021.office.core.crypto

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.net.obj
import org.wepo2021.office.core.net.str

/** 单个密钥信封：iv + 用 ECDH 共享密钥加密后的 CEK/群密钥。 */
data class E2eEnvelope(val iv: String, val data: String, val by: String? = null) {

    fun toJson(): JsonObject = buildJsonObject {
        put("iv", iv)
        put("data", data)
        if (by != null) put("by", by)
    }

    companion object {
        fun from(obj: JsonObject?): E2eEnvelope? {
            val iv = obj?.str("iv") ?: return null
            val data = obj.str("data") ?: return null
            if (iv.isBlank() || data.isBlank()) return null
            return E2eEnvelope(iv = iv, data = data, by = obj.str("by"))
        }
    }
}

/** 群会话密钥状态（服务端 /api/conversations/:id/e2e 的响应）。 */
data class ConversationE2e(
    val createdBy: String,
    /** 旧版单信封（按用户，兼容 Web 老实现）。 */
    val envelopes: Map<String, E2eEnvelope>,
    /** 多设备信封：userId → deviceId → 信封。 */
    val deviceEnvelopes: Map<String, Map<String, E2eEnvelope>>,
    val v: Int = 1,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("createdBy", createdBy)
        put("envelopes", envelopesJson(envelopes))
        if (deviceEnvelopes.isNotEmpty()) {
            put("deviceEnvelopes", deviceEnvelopesJson(deviceEnvelopes))
            put("v", 2)
        }
    }

    companion object {
        fun parse(element: JsonElement?): ConversationE2e? {
            val obj = element as? JsonObject ?: return null
            val createdBy = obj.str("createdBy").orEmpty()
            val legacy = parseEnvelopeMap(obj.obj("envelopes"))
            val devices = parseDeviceEnvelopeMap(obj.obj("deviceEnvelopes"))
            if (legacy.isEmpty() && devices.isEmpty() && createdBy.isBlank()) return null
            return ConversationE2e(createdBy, legacy, devices)
        }
    }
}

/** 服务端下发的公钥目录：主公钥 + 设备公钥 + 历史公钥（用于解密旧消息）。 */
data class E2eKeyDirectory(
    val publicKeys: Map<String, E2eJwk>,
    val deviceKeys: Map<String, Map<String, E2eJwk>>,
    val keyHistory: Map<String, List<E2eJwk>>,
) {
    companion object {
        val Empty = E2eKeyDirectory(emptyMap(), emptyMap(), emptyMap())

        fun parse(root: JsonObject?): E2eKeyDirectory {
            if (root == null) return Empty
            val publicKeys = mutableMapOf<String, E2eJwk>()
            root.obj("publicKeys")?.forEach { (uid, value) ->
                E2eJwk.from(value as? JsonObject)?.let { publicKeys[uid] = it.publicOnly() }
            }
            val deviceKeys = mutableMapOf<String, Map<String, E2eJwk>>()
            root.obj("deviceKeys")?.forEach { (uid, value) ->
                val devices = mutableMapOf<String, E2eJwk>()
                (value as? JsonObject)?.forEach { (deviceId, jwk) ->
                    E2eJwk.from(jwk as? JsonObject)?.let { devices[deviceId] = it.publicOnly() }
                }
                if (devices.isNotEmpty()) deviceKeys[uid] = devices
            }
            val keyHistory = mutableMapOf<String, List<E2eJwk>>()
            root.obj("keyHistory")?.forEach { (uid, value) ->
                val items = (value as? kotlinx.serialization.json.JsonArray)
                    ?.mapNotNull { E2eJwk.from(it as? JsonObject)?.publicOnly() }
                    .orEmpty()
                if (items.isNotEmpty()) keyHistory[uid] = items
            }
            return E2eKeyDirectory(publicKeys, deviceKeys, keyHistory)
        }
    }
}

fun parseEnvelopeMap(obj: JsonObject?): Map<String, E2eEnvelope> {
    if (obj == null) return emptyMap()
    val out = mutableMapOf<String, E2eEnvelope>()
    obj.forEach { (uid, value) ->
        E2eEnvelope.from(value as? JsonObject)?.let { out[uid] = it }
    }
    return out
}

fun parseDeviceEnvelopeMap(obj: JsonObject?): Map<String, Map<String, E2eEnvelope>> {
    if (obj == null) return emptyMap()
    val out = mutableMapOf<String, Map<String, E2eEnvelope>>()
    obj.forEach { (uid, value) ->
        val devices = mutableMapOf<String, E2eEnvelope>()
        (value as? JsonObject)?.forEach { (deviceId, env) ->
            E2eEnvelope.from(env as? JsonObject)?.let { devices[deviceId] = it }
        }
        if (devices.isNotEmpty()) out[uid] = devices
    }
    return out
}

fun envelopesJson(map: Map<String, E2eEnvelope>): JsonObject = buildJsonObject {
    map.forEach { (uid, env) -> put(uid, env.toJson()) }
}

fun deviceEnvelopesJson(map: Map<String, Map<String, E2eEnvelope>>): JsonObject = buildJsonObject {
    map.forEach { (uid, devices) ->
        if (devices.isNotEmpty()) put(uid, envelopesJson(devices))
    }
}

/**
 * 目录里某个用户的全部候选公钥（设备公钥 → 历史公钥 → 主公钥，去重）。
 * 与 Web 端 candidateKeys 顺序一致，用于解密旧消息。
 */
fun E2eKeyDirectory.candidatesOf(userId: String?): List<E2eJwk> {
    if (userId.isNullOrBlank()) return emptyList()
    val out = mutableListOf<E2eJwk>()
    val seen = mutableSetOf<String>()
    fun push(jwk: E2eJwk?) {
        if (jwk == null) return
        if (seen.add(jwk.signature)) out += jwk
    }
    deviceKeys[userId]?.values?.forEach(::push)
    keyHistory[userId]?.forEach(::push)
    push(publicKeys[userId])
    return out
}

/** 目录里的全部公钥，作为兜底候选（发送方信息缺失时也能解出旧消息）。 */
fun E2eKeyDirectory.allCandidates(): List<E2eJwk> {
    val out = mutableListOf<E2eJwk>()
    val seen = mutableSetOf<String>()
    fun push(jwk: E2eJwk?) {
        if (jwk == null) return
        if (seen.add(jwk.signature)) out += jwk
    }
    deviceKeys.values.forEach { devices -> devices.values.forEach(::push) }
    keyHistory.values.forEach { items -> items.forEach(::push) }
    publicKeys.values.forEach(::push)
    return out
}

fun E2eKeyDirectory.candidatesWithFallback(userId: String?): List<E2eJwk> {
    val out = mutableListOf<E2eJwk>()
    val seen = mutableSetOf<String>()
    fun push(jwk: E2eJwk?) {
        if (jwk == null) return
        if (seen.add(jwk.signature)) out += jwk
    }
    candidatesOf(userId).forEach(::push)
    allCandidates().forEach(::push)
    return out
}

fun E2eKeyDirectory.hasUsableKey(userId: String?): Boolean = candidatesOf(userId).isNotEmpty()

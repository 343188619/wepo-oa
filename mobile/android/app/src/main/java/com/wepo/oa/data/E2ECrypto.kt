package com.wepo.oa.data

import android.content.Context
import android.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 与网页端一致的端到端加密：
 * - ECDH P-256 身份密钥，公钥注册服务端，私钥仅保存在本机；
 * - 单聊：双方协商 AES-256-GCM；
 * - 群聊：随机会话密钥，用成员公钥包装后分发。
 */
object E2ECrypto {
    private const val PREFS = "wepo.e2e"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val keyCache = ConcurrentHashMap<String, SecretKey>()
    private val random = SecureRandom()

    data class Encrypted(val content: String, val iv: String)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun privateKeyName(userId: String) = "priv.$userId"
    private fun publicKeyName(userId: String) = "pub.$userId"

    fun ensureIdentity(context: Context, userId: String): JsonObject? {
        val store = prefs(context)
        val existing = store.getString(publicKeyName(userId), null)
        val privateEncoded = store.getString(privateKeyName(userId), null)
        if (!existing.isNullOrBlank() && !privateEncoded.isNullOrBlank()) {
            return runCatching { json.parseToJsonElement(existing).jsonObject }.getOrNull()
        }
        return runCatching {
            val generator = KeyPairGenerator.getInstance("EC")
            generator.initialize(ECGenParameterSpec("secp256r1"))
            val pair = generator.generateKeyPair()
            val publicKey = pair.public as ECPublicKey
            val jwk = buildJsonObject {
                put("kty", "EC")
                put("crv", "P-256")
                put("x", base64Url(fixed(publicKey.w.affineX, 32)))
                put("y", base64Url(fixed(publicKey.w.affineY, 32)))
                put("ext", true)
            }
            store.edit()
                .putString(privateKeyName(userId), Base64.encodeToString(pair.private.encoded, Base64.NO_WRAP))
                .putString(publicKeyName(userId), jwk.toString())
                .apply()
            jwk
        }.getOrNull()
    }

    fun hasIdentity(context: Context, userId: String): Boolean =
        prefs(context).getString(privateKeyName(userId), null) != null

    private fun base64Url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun fromBase64Url(value: String): ByteArray {
        val standard = value.replace('-', '+').replace('_', '/')
        val padded = standard + "=".repeat((4 - standard.length % 4) % 4)
        return Base64.decode(padded, Base64.DEFAULT)
    }

    private fun base64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
    private fun fromBase64(value: String): ByteArray = Base64.decode(value, Base64.DEFAULT)

    private fun fixed(value: BigInteger, size: Int): ByteArray {
        val raw = value.toByteArray()
        return when {
            raw.size == size -> raw
            raw.size == size + 1 && raw[0] == 0.toByte() -> raw.copyOfRange(1, raw.size)
            raw.size < size -> ByteArray(size).also { System.arraycopy(raw, 0, it, size - raw.size, raw.size) }
            else -> raw.takeLast(size).toByteArray()
        }
    }

    private fun loadPrivate(context: Context, userId: String): PrivateKey? {
        val encoded = prefs(context).getString(privateKeyName(userId), null) ?: return null
        return runCatching {
            KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(Base64.decode(encoded, Base64.DEFAULT)))
        }.getOrNull()
    }

    private fun params(): java.security.spec.ECParameterSpec {
        val algorithm = java.security.AlgorithmParameters.getInstance("EC")
        algorithm.init(ECGenParameterSpec("secp256r1"))
        return algorithm.getParameterSpec(java.security.spec.ECParameterSpec::class.java)
    }

    private fun parsePublic(jwk: JsonElement?): java.security.PublicKey? {
        val obj = jwk as? JsonObject ?: return null
        val x = obj["x"]?.jsonPrimitive?.content ?: return null
        val y = obj["y"]?.jsonPrimitive?.content ?: return null
        return runCatching {
            val point = ECPoint(BigInteger(1, fromBase64Url(x)), BigInteger(1, fromBase64Url(y)))
            KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, params()))
        }.getOrNull()
    }

    private fun sharedKey(context: Context, userId: String, peerJwk: JsonElement?): SecretKey? {
        val own = loadPrivate(context, userId) ?: return null
        val peer = parsePublic(peerJwk) ?: return null
        return runCatching {
            val agreement = KeyAgreement.getInstance("ECDH")
            agreement.init(own)
            agreement.doPhase(peer, true)
            SecretKeySpec(agreement.generateSecret(), "AES")
        }.getOrNull()
    }

    private fun aesEncrypt(key: SecretKey, plain: String): Encrypted? =
        aesEncryptBytes(key, plain.toByteArray(Charsets.UTF_8))

    private fun aesEncryptBytes(key: SecretKey, plain: ByteArray): Encrypted? = runCatching {
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        Encrypted(base64(cipher.doFinal(plain)), base64(iv))
    }.getOrNull()

    private fun aesDecrypt(key: SecretKey, content: String, iv: String): String? =
        aesDecryptBytes(key, content, iv)?.toString(Charsets.UTF_8)

    private fun aesDecryptBytes(key: SecretKey, content: String, iv: String): ByteArray? = runCatching {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, fromBase64(iv)))
        cipher.doFinal(fromBase64(content))
    }.getOrNull()

    private fun aesKey(raw: ByteArray): SecretKey = SecretKeySpec(raw, "AES")

    fun encryptDirect(context: Context, userId: String, conversationId: String, peerJwk: JsonElement?, text: String): Encrypted? {
        val cacheKey = "d:$userId:$conversationId"
        val key = keyCache.getOrPut(cacheKey) { sharedKey(context, userId, peerJwk) ?: return null }
        return aesEncrypt(key, text)
    }

    fun decryptDirect(context: Context, userId: String, conversationId: String, peerJwk: JsonElement?, content: String, iv: String): String? {
        val cacheKey = "d:$userId:$conversationId"
        val key = keyCache.getOrPut(cacheKey) { sharedKey(context, userId, peerJwk) ?: return null }
        return aesDecrypt(key, content, iv)
    }

    fun createGroupKey(context: Context, userId: String, conversationId: String, publicKeys: Map<String, JsonElement>, memberIds: List<String>): Pair<SecretKey, JsonObject>? {
        val raw = ByteArray(32).also(random::nextBytes)
        val envelopes = buildJsonObject {
            for (memberId in memberIds) {
                val peer = publicKeys[memberId] ?: continue
                val wrapKey = sharedKey(context, userId, peer) ?: continue
                val encrypted = aesEncryptBytes(wrapKey, raw) ?: continue
                put(memberId, buildJsonObject {
                    put("iv", encrypted.iv)
                    put("data", encrypted.content)
                })
            }
        }
        if (envelopes.isEmpty()) return null
        val key = aesKey(raw)
        keyCache["g:$userId:$conversationId"] = key
        return key to envelopes
    }

    fun groupKey(context: Context, userId: String, conversationId: String, e2e: JsonElement?, creatorJwk: JsonElement?): SecretKey? {
        val cacheKey = "g:$userId:$conversationId"
        keyCache[cacheKey]?.let { return it }
        val obj = e2e as? JsonObject ?: return null
        val envelope = (obj["envelopes"] as? JsonObject)?.get(userId) as? JsonObject ?: return null
        val iv = envelope["iv"]?.jsonPrimitive?.content ?: return null
        val data = envelope["data"]?.jsonPrimitive?.content ?: return null
        val wrapKey = sharedKey(context, userId, creatorJwk) ?: return null
        val raw = aesDecryptBytes(wrapKey, data, iv) ?: return null
        val key = aesKey(raw)
        keyCache[cacheKey] = key
        return key
    }

    fun encryptGroup(context: Context, userId: String, conversationId: String, e2e: JsonElement?, creatorJwk: JsonElement?, text: String): Encrypted? {
        val key = groupKey(context, userId, conversationId, e2e, creatorJwk) ?: return null
        return aesEncrypt(key, text)
    }

    fun decryptGroup(context: Context, userId: String, conversationId: String, e2e: JsonElement?, creatorJwk: JsonElement?, content: String, iv: String): String? {
        val key = groupKey(context, userId, conversationId, e2e, creatorJwk) ?: return null
        return aesDecrypt(key, content, iv)
    }
}

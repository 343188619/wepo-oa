package org.wepo2021.office.core.crypto

import android.util.Base64
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.net.WeJson
import org.wepo2021.office.core.net.str
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * P-256 公钥（JWK）。x/y 为 base64url 无填充的 32 字节坐标，与 Web 端 crypto.subtle 导出的 JWK 完全一致。
 * d 只在身份私钥里出现，绝不离开本机（备份除外，且备份本身用密码加密）。
 */
data class E2eJwk(
    val crv: String = "P-256",
    val x: String,
    val y: String,
    val d: String? = null,
) {
    val isPrivate: Boolean get() = d != null

    fun publicOnly(): E2eJwk = copy(d = null)

    fun toJson(): JsonObject = buildJsonObject {
        put("kty", "EC")
        put("crv", crv)
        put("x", x)
        put("y", y)
        if (d != null) put("d", d)
        put("ext", true)
    }

    /** 用于去重/缓存的稳定指纹。 */
    val signature: String get() = "$crv:$x:$y"

    companion object {
        fun from(obj: JsonObject?): E2eJwk? {
            if (obj == null) return null
            val x = obj.str("x") ?: return null
            val y = obj.str("y") ?: return null
            val crv = obj.str("crv") ?: "P-256"
            if (crv != "P-256") return null
            return E2eJwk(crv = crv, x = x, y = y, d = obj.str("d"))
        }
    }
}

/** AES-GCM 密文块：content 为正文密文，iv 为 12 字节随机向量，都是标准 base64。 */
data class E2eCipher(val content: String, val iv: String)

/** 密码保护的身份备份（与服务端 /api/e2e/backup 的字段一致）。 */
data class E2eBackupBlob(val salt: String, val iv: String, val data: String, val v: Int = 1)

/**
 * 纯 JCA 实现的端到端加密原语，算法与 Web 端 WebCrypto 完全对齐：
 * ECDH(P-256) 派生 256 位 AES-GCM 包装密钥；正文用随机 32 字节 CEK 做 AES-256-GCM。
 */
object WeCrypto {

    private val random = SecureRandom()
    private const val BACKUP_ITERATIONS = 120_000

    fun randomBytes(size: Int): ByteArray = ByteArray(size).also { random.nextBytes(it) }

    /** 标准 base64（正文 / iv / 信封 data）。 */
    fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    /** base64url 无填充（JWK 坐标）。 */
    fun b64Url(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    /**
     * 同时兼容标准与 url-safe 两种 base64 的宽松解码。
     * 先把 '-'/'_' 归一化成 '+'/'/'，再补齐 '=' 填充——Android 的 DEFAULT 解码器对
     * 无填充的 43 字符 JWK 坐标会解出错位字节（表现为 POINT_IS_NOT_ON_CURVE），必须自己补齐。
     */
    fun unb64(value: String): ByteArray? {
        val cleaned = value.trim()
        if (cleaned.isEmpty()) return null
        val normalized = cleaned.replace('-', '+').replace('_', '/').trimEnd('=')
        val padded = when (normalized.length % 4) {
            2 -> "$normalized=="
            3 -> "$normalized="
            1 -> return null
            else -> normalized
        }
        return runCatching { Base64.decode(padded, Base64.DEFAULT) }.getOrNull()
    }

    private val ecParams: ECParameterSpec by lazy {
        val params = AlgorithmParameters.getInstance("EC")
        params.init(ECGenParameterSpec("secp256r1"))
        params.getParameterSpec(ECParameterSpec::class.java)
    }

    /** 生成 EC P-256 身份密钥对，返回 (私钥 JWK, 公钥 JWK)。 */
    fun generateIdentity(): Pair<E2eJwk, E2eJwk> {
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec("secp256r1"), random)
        val pair = generator.generateKeyPair()
        val pub = pair.public as ECPublicKey
        val priv = pair.private as ECPrivateKey
        val x = fixed(pub.w.affineX)
        val y = fixed(pub.w.affineY)
        val d = fixed(priv.s)
        return E2eJwk(x = b64Url(x), y = b64Url(y), d = b64Url(d)) to
            E2eJwk(x = b64Url(x), y = b64Url(y))
    }

    private fun fixed(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        // BigInteger 可能带一个符号位 0x00，也可能不足 32 字节
        return when {
            raw.size == 32 -> raw
            raw.size == 33 && raw[0] == 0.toByte() -> raw.copyOfRange(1, 33)
            raw.size < 32 -> ByteArray(32 - raw.size) + raw
            else -> raw.copyOfRange(raw.size - 32, raw.size)
        }
    }

    fun publicKeyOf(jwk: E2eJwk): PublicKey {
        val x = unb64(jwk.x) ?: error("公钥 x 无法解析")
        val y = unb64(jwk.y) ?: error("公钥 y 无法解析")
        val point = ECPoint(BigInteger(1, x), BigInteger(1, y))
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, ecParams))
    }

    fun privateKeyOf(jwk: E2eJwk): PrivateKey {
        val d = jwk.d?.let(::unb64) ?: error("缺少身份私钥")
        return KeyFactory.getInstance("EC")
            .generatePrivate(ECPrivateKeySpec(BigInteger(1, d), ecParams))
    }

    /** ECDH 派生的 32 字节共享秘密（与 WebCrypto deriveBits 256 一致）。 */
    fun deriveRaw(privateJwk: E2eJwk, target: E2eJwk): ByteArray? = runCatching {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(privateKeyOf(privateJwk))
        agreement.doPhase(publicKeyOf(target), true)
        agreement.generateSecret()
    }.getOrNull()?.takeIf { it.size == 32 }

    fun aesKey(raw: ByteArray): SecretKey = SecretKeySpec(raw, "AES")

    fun aesEncrypt(key: SecretKey, text: String): E2eCipher? = runCatching {
        val iv = randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        E2eCipher(content = b64(cipher.doFinal(text.toByteArray(Charsets.UTF_8))), iv = b64(iv))
    }.getOrNull()

    fun aesDecrypt(key: SecretKey, content: String, iv: String): String? = runCatching {
        val ivBytes = unb64(iv) ?: return null
        val data = unb64(content) ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, ivBytes))
        String(cipher.doFinal(data), Charsets.UTF_8)
    }.getOrNull()

    /** AES-GCM 加密原始字节（密钥信封与 Web 端 crypto.subtle.encrypt(raw Uint8Array) 对齐）。 */
    fun aesEncryptBytes(key: SecretKey, plain: ByteArray): E2eCipher? = runCatching {
        val iv = randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        E2eCipher(content = b64(cipher.doFinal(plain)), iv = b64(iv))
    }.getOrNull()

    /** AES-GCM 解密为原始字节；认证失败返回 null。 */
    fun aesDecryptBytes(key: SecretKey, content: String, iv: String): ByteArray? = runCatching {
        val ivBytes = unb64(iv) ?: return null
        val data = unb64(content) ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, ivBytes))
        cipher.doFinal(data)
    }.getOrNull()

    /**
     * 用 ECDH 包装密钥加密 32 字节 CEK / 群密钥。
     * 注意：密文内直接是 32 字节原始密钥（与 Web 端 wrapRaw 完全一致），
     * 不能再把 base64 文本当明文加密——否则 Web 端解出来是 44 字节字符串，判定长度不为 32 而失败。
     */
    fun wrapRaw(privateJwk: E2eJwk, target: E2eJwk, raw: ByteArray): E2eCipher? = runCatching {
        val shared = deriveRaw(privateJwk, target) ?: return null
        aesEncryptBytes(aesKey(shared), raw)
    }.getOrNull()

    /**
     * 兼容旧版安卓云端备份：privateKey 是 PKCS#8 DER 的 base64 字符串，publicKey 可能是
     * JWK 的 JSON 字符串或 X.509 DER 的 base64 字符串；统一转回当前 JWK 结构并带上 d，
     * 让换机/重装能恢复原设备身份并解开旧消息。
     */
    fun jwkFromLegacyBackup(privateB64: String, publicRaw: String): E2eJwk? {
        return runCatching {
            val privDer = unb64(privateB64) ?: return null
            val factory = KeyFactory.getInstance("EC")
            val priv = factory.generatePrivate(PKCS8EncodedKeySpec(privDer)) as ECPrivateKey
            val pub = parseLegacyPublic(publicRaw) ?: return null
            pub.copy(d = b64Url(fixed(priv.s)))
        }.getOrNull()
    }

    private fun parseLegacyPublic(raw: String): E2eJwk? {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) {
            val obj = runCatching { WeJson.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
            E2eJwk.from(obj)?.let { return it.publicOnly() }
        }
        return runCatching {
            val der = unb64(trimmed) ?: return null
            val pk = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der)) as ECPublicKey
            E2eJwk(x = b64Url(fixed(pk.w.affineX)), y = b64Url(fixed(pk.w.affineY)))
        }.getOrNull()
    }

    /** 兼容旧版备份字段：既可能是 JWK 对象，也可能是装着 JWK JSON 的字符串。 */
    fun parseJwkElement(element: kotlinx.serialization.json.JsonElement?): E2eJwk? {
        (element as? JsonObject)?.let { obj -> E2eJwk.from(obj)?.let { return it } }
        val text = (element as? kotlinx.serialization.json.JsonPrimitive)?.content?.trim() ?: return null
        if (!text.startsWith("{")) return null
        val obj = runCatching { WeJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        return E2eJwk.from(obj)
    }

    /** 依次尝试候选公钥解包，返回 32 字节 CEK。AES-GCM 认证标签保证误判可忽略。 */
    fun unwrapRaw(privateJwk: E2eJwk, candidates: List<E2eJwk>, iv: String, data: String): ByteArray? {
        for (candidate in candidates) {
            val shared = deriveRaw(privateJwk, candidate) ?: continue
            val key = aesKey(shared)
            val bytes = aesDecryptBytes(key, data, iv) ?: continue
            // Web 端标准格式：明文就是 32 字节原始密钥
            if (bytes.size == 32) return bytes
            // 兼容旧版安卓信封：明文是 32 字节密钥的 base64 文本（44 字节）
            val legacy = unb64(String(bytes, Charsets.UTF_8))
            if (legacy != null && legacy.size == 32) return legacy
        }
        return null
    }

    /** 密码 → PBKDF2-SHA256(120000) → AES-256-GCM 备份密钥。 */
    private fun backupKey(password: String, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(password.toCharArray(), salt, BACKUP_ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    fun encryptBackup(password: String, payload: String): E2eBackupBlob? = runCatching {
        val salt = randomBytes(16)
        val iv = randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, backupKey(password, salt), GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(payload.toByteArray(Charsets.UTF_8))
        E2eBackupBlob(salt = b64(salt), iv = b64(iv), data = b64(encrypted))
    }.getOrNull()

    fun decryptBackup(password: String, blob: E2eBackupBlob): String? = runCatching {
        val salt = unb64(blob.salt) ?: return null
        val iv = unb64(blob.iv) ?: return null
        val data = unb64(blob.data) ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, backupKey(password, salt), GCMParameterSpec(128, iv))
        String(cipher.doFinal(data), Charsets.UTF_8)
    }.getOrNull()

    /** 与 Web 端一致的指纹展示：对公钥集排序后 SHA-256 取前 8 字节。 */
    fun fingerprint(keys: List<E2eJwk>): String {
        val data = keys.map { it.publicOnly().toJson().toString() }.sorted().joinToString("|")
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(data.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }.uppercase()
    }
}

package org.wepo2021.office.core.crypto

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.api.OaApi
import org.wepo2021.office.core.model.WeConversation
import org.wepo2021.office.core.model.WeMessage
import org.wepo2021.office.core.net.WeJson
import org.wepo2021.office.core.net.obj
import org.wepo2021.office.core.net.str
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKey

/** 一条待发送消息的加密结果。 */
data class E2eSendPayload(
    val content: String,
    val iv: String,
    val mode: String,
    val keyEnvelopes: Map<String, Map<String, E2eEnvelope>>,
)

/**
 * 端到端加密编排：身份密钥、设备密钥目录、单聊 CEK 信封、群密钥信封、密码加密备份。
 *
 * 与 Web 端（web/src/crypto.ts）协议一致：
 * - 单聊：随机 32 字节 CEK，AES-256-GCM 加密正文；用 ECDH(本机私钥, 每个设备公钥) 派生的 AES 密钥
 *   分别包装 CEK，按 userId → deviceId 存进 keyEnvelopes。
 * - 群聊：随机群密钥，按成员全部设备生成本机信封（deviceEnvelopes），保留旧版单信封兼容。
 * - 解密时对「设备公钥 → 历史公钥 → 主公钥 → 全目录兜底」逐个尝试，AES-GCM 认证标签保证不会误判。
 * - 新设备登录后，其他持有密钥的设备会自动为它补齐缺失信封，这就是密钥同步鲁棒性的关键一环。
 */
class E2eManager(
    private val api: OaApi,
    private val identities: E2eIdentityStore,
) {
    val deviceId: String get() = identities.deviceId

    @Volatile
    var meId: String = ""
        private set

    @Volatile
    private var directory: E2eKeyDirectory = E2eKeyDirectory.Empty

    private val conversationStates = ConcurrentHashMap<String, ConversationE2e>()
    private val wrapCache = ConcurrentHashMap<String, SecretKey>()
    /** ECDH 派生密钥缓存（按 私钥签名→目标公钥签名），避免同会话几百条消息逐条重复做 KeyAgreement。 */
    private val sharedKeyCache = ConcurrentHashMap<String, SecretKey>()
    /** 发送方候选公钥缓存，目录变化时清空。 */
    private val candidateCache = ConcurrentHashMap<String, List<E2eJwk>>()
    private val groupCache = ConcurrentHashMap<String, ByteArray>()
    /**
     * 本会话群密钥当前解不开时记录失败的群状态，避免 decryptAll 对同状态的每条群消息反复做昂贵的 ECDH 尝试；
     * 群状态（信封/成员）一旦更新就不再命中失败缓存，自动重试。
     */
    private val failedGroupStates = ConcurrentHashMap<String, ConversationE2e>()

    private val identityLock = Mutex()
    private var preparedFor: String? = null
    private var backupPassword: String? = null
    /** 本次会话已确认/上传自动备份的账号，避免每次刷新都重复请求。 */
    private var autoBackupDoneFor: String? = null

    @Volatile
    private var lastSyncAt: Long = 0L

    private val syncLock = Mutex()

    fun updateDirectory(value: E2eKeyDirectory) {
        if (directory != value) candidateCache.clear()
        directory = value
    }

    fun directorySnapshot(): E2eKeyDirectory = directory

    fun updateConversationStates(conversations: List<WeConversation>) {
        conversations.forEach { conv ->
            val state = conv.e2e
            if (state != null) {
                val previous = conversationStates[conv.id]
                conversationStates[conv.id] = state
                failedGroupStates.remove(cacheKey(conv.id))
                // 服务端群密钥状态有变化（新设备信封补齐 / 重建）时，丢弃旧的群密钥缓存重新解包
                if (previous != null && previous != state) groupCache.remove(cacheKey(conv.id))
            }
        }
    }

    /** 退出/删除会话时清掉该会话的本地密钥缓存。 */
    fun forgetConversation(conversationId: String) {
        conversationStates.remove(conversationId)
        groupCache.remove(cacheKey(conversationId))
        failedGroupStates.remove(cacheKey(conversationId))
    }

    fun conversationState(conversationId: String?): ConversationE2e? =
        conversationId?.let { conversationStates[it] }

    fun setConversationState(conversationId: String, state: ConversationE2e) {
        conversationStates[conversationId] = state
        groupCache.remove(cacheKey(conversationId))
        failedGroupStates.remove(cacheKey(conversationId))
    }

    /** 登录密码只保存在内存，用于建/恢复身份备份；退出登录即失效。 */
    fun rememberPassword(password: String?) {
        backupPassword = password
    }

    /** 退出登录：清运行缓存，身份私钥保留（同机同账号下次直接可用）。 */
    fun onSignOut() {
        conversationStates.clear()
        wrapCache.clear()
        sharedKeyCache.clear()
        candidateCache.clear()
        groupCache.clear()
        failedGroupStates.clear()
        directory = E2eKeyDirectory.Empty
        preparedFor = null
        autoBackupDoneFor = null
        meId = ""
        backupPassword = null
        lastSyncAt = 0L
    }

    fun hasIdentity(userId: String = meId): Boolean = identities.hasIdentity(userId)

    /** 目录里是否已有该用户可用的加密公钥（决定单聊/群聊能否端到端加密）。 */
    fun hasUsableKey(userId: String?): Boolean = directory.hasUsableKey(userId)

    fun publicKey(userId: String = meId): E2eJwk? = identities.publicKey(userId)

    /** 服务端目录里是否已经有本机设备公钥；没有说明刚注册、目录还没刷新。 */
    fun serverHasOurDeviceKey(): Boolean {
        val pub = identities.publicKey(meId) ?: return false
        return directory.deviceKeys[meId]?.get(deviceId)?.signature == pub.signature
    }

    /** 设置页展示用的密钥指纹。 */
    fun fingerprint(): String? = publicKey()?.let { WeCrypto.fingerprint(listOf(it)) }

    /**
     * 登录后准备身份：优先恢复服务端备份（自动备份或旧版密码备份），换机/重装能继续解旧消息，
     * 其次生成新身份；随后把本机设备公钥登记到服务端（多设备目录），并自动上传密钥备份。
     */
    suspend fun prepareIdentity(userId: String, password: String?): Boolean = identityLock.withLock {
        if (userId.isBlank()) return false
        meId = userId
        if (!password.isNullOrBlank()) backupPassword = password
        val pwd = password?.takeIf { it.isNotBlank() } ?: backupPassword

        // 本次会话已经准备过、身份仍在、目录里也有本机设备公钥：不重复请求
        if (preparedFor == userId && identities.hasIdentity(userId) && serverHasOurDeviceKey()) {
            if (autoBackupDoneFor != userId) runCatching { ensureAutoBackup(userId) }
            return true
        }

        if (!identities.hasIdentity(userId)) {
            // 1) 同设备从老版本 APP 的明文 prefs（wepo.e2e）直接迁移身份，升级/覆盖安装无需网络或密码即可解旧消息
            runCatching { identities.importLegacyIdentity(userId) }
        }
        if (!identities.hasIdentity(userId)) {
            // 2) 再从服务端最新备份及历史备份中恢复：自动口令优先，兼容旧版登录密码加密的备份
            val restored = restoreFromServer(
                userId,
                listOfNotNull(autoBackupPassphrase(userId), pwd),
            )
            if (!restored) {
                val (privateKey, publicKey) = WeCrypto.generateIdentity()
                identities.saveIdentity(userId, privateKey, publicKey)
            }
        }
        // 每次准备身份都补做一次老版本 prefs 迁移/归档：即使本机已生成新身份，也把旧私钥归档用于解旧消息
        runCatching { identities.importLegacyIdentity(userId) }

        val pub = identities.publicKey(userId) ?: return false
        val serverKey = directory.deviceKeys[userId]?.get(deviceId)
        if (serverKey == null || serverKey.signature != pub.signature) {
            runCatching { api.registerKey(pub.toJson(), deviceId) }
        }
        // 密钥自动备份：无需用户手动触发、无需输入密码，登录后静默上传
        runCatching { ensureAutoBackup(userId) }
        candidateCache.clear()
        preparedFor = userId
        return true
    }

    /** 自动备份口令：与账号绑定、无需用户输入，换机登录同一账号即可自动恢复。 */
    private fun autoBackupPassphrase(userId: String): String = "wepo-auto-backup-v2:$userId"

    /** 自动备份：先把服务端最新/历史备份里能解出的旧私钥归档，再确保本机当前身份已备份。 */
    suspend fun ensureAutoBackup(userId: String = meId): Boolean {
        if (userId.isBlank()) return false
        val passphrase = autoBackupPassphrase(userId)
        // 恢复历史备份中的旧身份私钥（含旧版本密码加密备份），只归档不替换当前主身份，用于找回旧私聊/群聊明文
        runCatching {
            val candidates = collectBackupIdentities(userId, listOfNotNull(passphrase, backupPassword))
            candidates.forEach { identities.archivePrivateKey(userId, it.privateKey) }
        }
        return runCatching {
            val ok = ensureBackup(userId, passphrase)
            if (ok) autoBackupDoneFor = userId
            ok
        }.getOrDefault(false)
    }

    /** 设置页「立即备份」：不再要求输入密码，直接走自动备份。 */
    suspend fun backupNow(password: String = ""): Boolean {
        val userId = meId
        if (userId.isBlank()) return false
        if (password.isNotBlank()) backupPassword = password
        return runCatching { ensureAutoBackup(userId) }.getOrDefault(false)
    }

    /** 设置页「从备份恢复」：只在本地没有身份时生效，避免覆盖正在用的密钥。 */
    suspend fun restoreNow(password: String = ""): Boolean = identityLock.withLock {
        val userId = meId
        if (userId.isBlank()) return false
        if (identities.hasIdentity(userId)) return false
        runCatching { identities.importLegacyIdentity(userId) }
        if (identities.hasIdentity(userId)) return true
        val restored = restoreFromServer(
            userId,
            listOfNotNull(autoBackupPassphrase(userId), password.takeIf { it.isNotBlank() }),
        )
        if (restored) prepareIdentity(userId, password.ifBlank { null })
        restored
    }

    private data class BackupIdentity(
        val privateKey: E2eJwk,
        val publicKey: E2eJwk,
        val deviceId: String?,
        val password: String,
    )

    private suspend fun fetchBackupBlobs(): List<E2eBackupBlob> {
        val blobs = mutableListOf<E2eBackupBlob>()
        // 依次读取：跨端共享自动备份（最新，安卓/网页通用）→ 安卓槽（兼容旧版）→ 网页槽（密码备份，可解密则归档）
        for (platform in listOf("shared", "android", "web")) {
            val element = runCatching { api.e2eBackup(platform) }.getOrNull() ?: continue
            parseBackupBlob(element)?.let { blobs += it }
            blobs += parseBackupHistory(element)
        }
        return blobs.distinctBy { "${it.salt}:${it.iv}:${it.data}" }
    }

    private fun decodeBackupIdentity(userId: String, blob: E2eBackupBlob, passwords: List<String>): BackupIdentity? {
        val candidates = passwords.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        for (password in candidates) {
            val plain = WeCrypto.decryptBackup(password, blob) ?: continue
            val obj = runCatching { WeJson.parseToJsonElement(plain) as JsonObject }.getOrNull() ?: continue
            if (obj.str("userId") != userId) continue
            // 兼容所有来源：android / web / shared 的备份负载结构一致（ECDH P-256 JWK + PBKDF2/AES-GCM），
            // 只要能用候选口令解开就接受，不再按 platform 过滤，避免网页与客户端互相恢复不了密钥。
            val privateEl = obj["privateKey"]
            val publicEl = obj["publicKey"]
            var privateKey: E2eJwk? = WeCrypto.parseJwkElement(privateEl)
            var publicKey: E2eJwk? = WeCrypto.parseJwkElement(publicEl)
            if (privateKey == null && privateEl is JsonPrimitive && publicEl is JsonPrimitive) {
                // 旧版安卓备份：privateKey 是 PKCS#8 DER base64；publicKey 是 JWK JSON 字符串或 X.509 DER base64
                privateKey = WeCrypto.jwkFromLegacyBackup(privateEl.content, publicEl.content)
                if (privateKey != null) publicKey = privateKey.publicOnly()
            }
            val priv = privateKey?.takeIf { it.isPrivate } ?: continue
            return BackupIdentity(
                privateKey = priv,
                publicKey = publicKey?.publicOnly() ?: priv.publicOnly(),
                deviceId = obj.str("deviceId"),
                password = password,
            )
        }
        return null
    }

    private suspend fun collectBackupIdentities(userId: String, passwords: List<String>): List<BackupIdentity> {
        val out = mutableListOf<BackupIdentity>()
        for (blob in fetchBackupBlobs()) {
            val identity = decodeBackupIdentity(userId, blob, passwords) ?: continue
            if (out.none { it.privateKey.signature == identity.privateKey.signature }) out += identity
        }
        return out
    }

    private suspend fun restoreFromServer(userId: String, passwords: List<String>): Boolean {
        val candidates = collectBackupIdentities(userId, passwords)
        if (candidates.isEmpty()) {
            android.util.Log.w(TAG, "restore: no decryptable Android backup on server")
            return false
        }
        var restoredAny = false
        if (!identities.hasIdentity(userId)) {
            val chosen = candidates.first()
            chosen.deviceId?.takeIf { it.isNotBlank() }?.let { identities.setDeviceId(it) }
            identities.saveIdentity(userId, chosen.privateKey, chosen.publicKey)
            backupPassword = chosen.password
            restoredAny = true
        }
        // 其余历史身份私钥全部归档：同一账号不同时期的旧私聊/群聊消息都能逐一尝试解密
        candidates.forEach { identities.archivePrivateKey(userId, it.privateKey) }
        return restoredAny || identities.hasIdentity(userId)
    }

    private suspend fun ensureBackup(userId: String, password: String): Boolean {
        val privateKey = identities.privateKey(userId) ?: return false
        val publicKey = identities.publicKey(userId)?.publicOnly() ?: privateKey.publicOnly()
        val currentSig = publicKey.signature
        suspend fun slotHasCurrentKey(platform: String): Boolean {
            val element = runCatching { api.e2eBackup(platform) }.getOrNull() ?: return false
            val blob = parseBackupBlob(element) ?: return false
            val plain = WeCrypto.decryptBackup(password, blob) ?: return false
            val obj = runCatching { WeJson.parseToJsonElement(plain) as? JsonObject }.getOrNull() ?: return false
            val pub = WeCrypto.parseJwkElement(obj["publicKey"])?.publicOnly() ?: return false
            return pub.signature == currentSig
        }
        val sharedOk = slotHasCurrentKey("shared")
        val androidOk = slotHasCurrentKey("android")
        if (sharedOk && androidOk) return true
        val payload = buildJsonObject {
            put("v", 1)
            put("platform", "android")
            put("userId", userId)
            put("deviceId", identities.deviceId)
            put("publicKey", publicKey.toJson())
            put("privateKey", privateKey.toJson())
        }
        val blob = WeCrypto.encryptBackup(password, payload.toString()) ?: return false
        // shared：安卓与网页版共用的自动备份槽（换机、重装、重新登录、跨端登录都能恢复同一身份）
        if (!sharedOk) {
            val ok = runCatching { api.putE2eBackup(blob, "shared") }.isSuccess
            if (!ok) return false
        }
        // android：继续维护旧版客户端可读的备份槽，兼容未升级设备
        if (!androidOk) runCatching { api.putE2eBackup(blob, "android") }
        return true
    }

    // ---------------------------------------------------------------- 单聊

    /** 单聊加密：对端有多设备目录则逐设备信封；只有旧版主公钥则退回单密钥 ECDH。 */
    suspend fun encryptDirect(peerId: String, text: String): E2eSendPayload? {
        val me = meId
        if (me.isBlank() || peerId.isBlank()) return null
        val privateKey = identities.privateKey(me) ?: return null
        val peerDevices = directory.deviceKeys[peerId].orEmpty()
        if (peerDevices.isNotEmpty()) {
            val raw = WeCrypto.randomBytes(32)
            val cipher = WeCrypto.aesEncrypt(WeCrypto.aesKey(raw), text) ?: return null
            val envelopes = mutableMapOf<String, Map<String, E2eEnvelope>>()

            val peerInner = mutableMapOf<String, E2eEnvelope>()
            peerDevices.forEach { (devId, jwk) ->
                WeCrypto.wrapRaw(privateKey, jwk, raw)?.let { peerInner[devId] = E2eEnvelope(it.iv, it.content) }
            }
            if (peerInner.isEmpty()) return null
            envelopes[peerId] = peerInner

            val myDevices = directory.deviceKeys[me].orEmpty().toMutableMap()
            identities.publicKey(me)?.let { myDevices[deviceId] = it }
            val myInner = mutableMapOf<String, E2eEnvelope>()
            myDevices.forEach { (devId, jwk) ->
                WeCrypto.wrapRaw(privateKey, jwk, raw)?.let { myInner[devId] = E2eEnvelope(it.iv, it.content) }
            }
            if (myInner.isNotEmpty()) envelopes[me] = myInner
            return E2eSendPayload(cipher.content, cipher.iv, "direct", envelopes)
        }
        // 旧版对端：只用主公钥，优先当前主公钥而不是历史公钥
        val legacy = directory.publicKeys[peerId] ?: directory.keyHistory[peerId]?.lastOrNull() ?: return null
        val sharedKey = cachedSharedKey(privateKey, legacy) ?: return null
        val cipher = WeCrypto.aesEncrypt(sharedKey, text) ?: return null
        return E2eSendPayload(cipher.content, cipher.iv, "direct", emptyMap())
    }

    // ---------------------------------------------------------------- 群聊

    suspend fun encryptGroup(conversation: WeConversation, text: String): E2eSendPayload? {
        val me = meId
        if (me.isBlank()) return null
        val privateKey = identities.privateKey(me) ?: return null
        val members = conversation.memberIds.filter { it.isNotBlank() && it != "bot" }
        if (members.isEmpty()) return null
        if (members.any { it != me && !directory.hasUsableKey(it) }) return null

        var state = conversationState(conversation.id) ?: fetchConversationE2e(conversation.id)
        if (state == null) {
            val created = createGroupKey(conversation.id, members) ?: return null
            val stored = runCatching { api.createConversationE2e(conversation.id, created.toJson()) }.getOrNull()
            state = ConversationE2e.parse((stored as? JsonObject)?.obj("e2e") ?: stored)
                ?: fetchConversationE2e(conversation.id)
            if (state == null) return null
            setConversationState(conversation.id, state)
        }

        var raw = loadGroupKey(conversation.id, state)
        if (raw == null) {
            val fresh = fetchConversationE2e(conversation.id)
            if (fresh != null) {
                state = fresh
                raw = loadGroupKey(conversation.id, fresh)
            }
        }
        if (raw == null) return null

        runCatching { padGroupEnvelopes(conversation.id, state, members, raw, privateKey) }
        val cipher = WeCrypto.aesEncrypt(WeCrypto.aesKey(raw), text) ?: return null
        return E2eSendPayload(cipher.content, cipher.iv, "group", emptyMap())
    }

    private fun createGroupKey(conversationId: String, members: List<String>): ConversationE2e? {
        val me = meId
        val privateKey = identities.privateKey(me) ?: return null
        val raw = WeCrypto.randomBytes(32)
        val legacy = mutableMapOf<String, E2eEnvelope>()
        val devices = mutableMapOf<String, Map<String, E2eEnvelope>>()
        members.forEach { uid ->
            directory.publicKeys[uid]?.let { jwk ->
                WeCrypto.wrapRaw(privateKey, jwk, raw)?.let { legacy[uid] = E2eEnvelope(it.iv, it.content) }
            }
            val targetDevices = directory.deviceKeys[uid].orEmpty().toMutableMap()
            if (uid == me) identities.publicKey(me)?.let { targetDevices[deviceId] = it }
            val inner = mutableMapOf<String, E2eEnvelope>()
            targetDevices.forEach { (devId, jwk) ->
                WeCrypto.wrapRaw(privateKey, jwk, raw)?.let { inner[devId] = E2eEnvelope(it.iv, it.content, me) }
            }
            if (inner.isNotEmpty()) devices[uid] = inner
        }
        if (legacy.isEmpty() && devices.isEmpty()) return null
        groupCache[cacheKey(conversationId)] = raw
        return ConversationE2e(createdBy = me, envelopes = legacy, deviceEnvelopes = devices, v = 2)
    }

    private fun loadGroupKey(conversationId: String, state: ConversationE2e): ByteArray? {
        groupCache[cacheKey(conversationId)]?.let { return it }
        if (failedGroupStates[cacheKey(conversationId)] == state) return null
        val privateKeys = identities.privateKeys(meId)
        if (privateKeys.isEmpty()) return null
        val mineDevices = state.deviceEnvelopes[meId].orEmpty()
        fun tryEnvelope(envelope: E2eEnvelope): ByteArray? {
            val by = envelope.by ?: state.createdBy
            val senderCandidates = candidatesFor(by)
            for (key in privateKeys) {
                unwrapCached(key, senderCandidates, envelope.iv, envelope.data)?.let { return it }
            }
            return null
        }
        // 当前设备信封优先；缺失或解不开时再尝试本账号其余设备/历史备份恢复的旧私钥与旧设备信封
        val ordered = buildList {
            mineDevices[deviceId]?.let { add(it) }
            mineDevices.filterKeys { it != deviceId }.values.forEach { add(it) }
        }
        for (envelope in ordered) {
            tryEnvelope(envelope)?.let {
                groupCache[cacheKey(conversationId)] = it
                return it
            }
        }
        state.envelopes[meId]?.let { envelope ->
            tryEnvelope(envelope)?.let {
                groupCache[cacheKey(conversationId)] = it
                return it
            }
        }
        android.util.Log.w(
            TAG,
            "group key unavailable conv=$conversationId me=$meId device=$deviceId " +
                "myDevices=${mineDevices.keys} myLegacy=${state.envelopes.containsKey(meId)} createdBy=${state.createdBy}",
        )
        failedGroupStates[cacheKey(conversationId)] = state
        return null
    }

    /** 为群内所有已注册设备补齐缺失信封，并把服务端合并后的状态写回本地。 */
    private suspend fun padGroupEnvelopes(
        conversationId: String,
        state: ConversationE2e,
        members: List<String>,
        raw: ByteArray,
        privateKey: E2eJwk,
    ) {
        val patch = mutableMapOf<String, Map<String, E2eEnvelope>>()
        members.forEach { uid ->
            val devices = directory.deviceKeys[uid].orEmpty().toMutableMap()
            if (uid == meId) identities.publicKey(meId)?.let { devices[deviceId] = it }
            val existing = state.deviceEnvelopes[uid].orEmpty()
            val inner = mutableMapOf<String, E2eEnvelope>()
            devices.forEach { (devId, jwk) ->
                if (existing.containsKey(devId)) return@forEach
                WeCrypto.wrapRaw(privateKey, jwk, raw)?.let { inner[devId] = E2eEnvelope(it.iv, it.content, meId) }
            }
            if (inner.isNotEmpty()) patch[uid] = inner
        }
        if (patch.isEmpty()) return
        val response = runCatching { api.addConversationEnvelopes(conversationId, deviceEnvelopesJson(patch)) }.getOrNull()
            ?: return
        val obj = response as? JsonObject
        val merged = ConversationE2e.parse(obj?.obj("e2e") ?: response)
        if (merged != null) {
            conversationStates[conversationId] = merged
            groupCache[cacheKey(conversationId)] = raw
        }
    }

    suspend fun fetchConversationE2e(conversationId: String): ConversationE2e? {
        val response = runCatching { api.conversationE2e(conversationId) }.getOrNull() ?: return null
        val state = ConversationE2e.parse((response as? JsonObject)?.obj("e2e") ?: response) ?: return null
        val previous = conversationStates[conversationId]
        conversationStates[conversationId] = state
        // 拉到新状态（例如其它设备刚补齐信封）后清掉失败缓存与旧群密钥，确保本次即可重试解密
        if (previous != state) {
            failedGroupStates.remove(cacheKey(conversationId))
            groupCache.remove(cacheKey(conversationId))
        }
        return state
    }

    // ---------------------------------------------------------------- 解密

    /** 解密单条消息；返回 null 表示密钥不匹配或缺少信封。 */
    suspend fun decryptMessage(message: WeMessage): String? {
        if (!message.e2eEncrypted) return message.content
        val iv = message.iv ?: return null
        if (message.e2e == "group") {
            var state = conversationState(message.conversationId)
                ?: fetchConversationE2e(message.conversationId)
                ?: return null
            var raw = loadGroupKey(message.conversationId, state)
            if (raw == null) {
                state = fetchConversationE2e(message.conversationId) ?: return null
                raw = loadGroupKey(message.conversationId, state)
            }
            if (raw == null) return null
            return WeCrypto.aesDecrypt(WeCrypto.aesKey(raw), message.content, iv)
        }
        return decryptDirect(message)
    }

    private fun decryptDirect(message: WeMessage): String? {
        val privateKeys = identities.privateKeys(meId)
        if (privateKeys.isEmpty()) return null
        val iv = message.iv ?: return null
        val senderCandidates = candidatesFor(message.senderId)
        val envelopes = message.keyEnvelopes[meId].orEmpty()
        // 当前设备信封优先，其次本账号旧设备信封（换机恢复/老版本升级后设备 ID 不同也能解开）
        val ordered = buildList {
            envelopes[deviceId]?.let { add(it) }
            envelopes.filterKeys { it != deviceId }.values.forEach { add(it) }
        }
        for (envelope in ordered) {
            for (key in privateKeys) {
                val raw = unwrapCached(key, senderCandidates, envelope.iv, envelope.data) ?: continue
                val text = WeCrypto.aesDecrypt(WeCrypto.aesKey(raw), message.content, iv)
                if (text != null) return text
            }
        }
        // 旧版单密钥消息：逐个候选公钥与历史私钥尝试
        for (key in privateKeys) {
            for (candidate in senderCandidates) {
                val sharedKey = cachedSharedKey(key, candidate) ?: continue
                val text = WeCrypto.aesDecrypt(sharedKey, message.content, iv)
                if (text != null) return text
            }
        }
        return null
    }

    /** 批量解密（bootstrap / 历史分页 / 收到新消息）；knownPlain 复用本机已解出的明文，减少重复计算。
     *  [maxPerConversation] 不为空时只解密每个会话最新的 N 条（用于首屏/全量同步预览提速），
     *  更早的消息保持待解密状态，打开会话时由 scheduleDecrypt 再按需解密。 */
    suspend fun decryptAll(
        messages: Map<String, List<WeMessage>>,
        conversations: List<WeConversation>,
        knownPlain: Map<String, String> = emptyMap(),
        maxPerConversation: Int? = null,
    ): Map<String, List<WeMessage>> = withContext(Dispatchers.IO) {
        updateConversationStates(conversations)
        val out = mutableMapOf<String, List<WeMessage>>()
        for ((conversationId, list) in messages) {
            if (list.none { it.e2eEncrypted }) {
                out[conversationId] = list
                continue
            }
            try {
                val updated = ArrayList<WeMessage>(list.size)
                val decryptFrom = if (maxPerConversation != null && list.size > maxPerConversation) {
                    list.size - maxPerConversation
                } else {
                    0
                }
                for ((index, message) in list.withIndex()) {
                    if (!message.e2eEncrypted) {
                        updated += message
                        continue
                    }
                    if (index < decryptFrom) {
                        // 尚未轮到解密的历史消息：保持原样（不标记失败，避免误触发密钥轮询/刷新风暴）
                        updated += message
                        continue
                    }
                    val known = knownPlain[message.id]
                    if (known != null) {
                        updated += message.copy(plaintext = known, e2eFailed = false)
                        continue
                    }
                    val text = runCatching { decryptMessage(message) }.getOrNull()
                    updated += if (text == null) {
                        message.copy(plaintext = null, e2eFailed = true)
                    } else {
                        message.copy(plaintext = text, e2eFailed = false)
                    }
                }
                out[conversationId] = updated
            } catch (e: Exception) {
                // 单个会话解密异常不影响其它会话，失败条目明确标记
                out[conversationId] = list.map {
                    if (it.e2eEncrypted) it.copy(plaintext = null, e2eFailed = true) else it
                }
            }
        }
        out
    }

    private fun candidatesFor(userId: String?): List<E2eJwk> {
        val cacheKey = userId ?: "__null__"
        candidateCache[cacheKey]?.let { return it }
        val base = directory.candidatesOf(userId).toMutableList()
        if (userId == meId) identities.publicKey(meId)?.let { base += it }
        val seen = mutableSetOf<String>()
        val out = mutableListOf<E2eJwk>()
        (base + directory.allCandidates()).forEach { jwk ->
            if (seen.add(jwk.signature)) out += jwk
        }
        candidateCache[cacheKey] = out
        return out
    }

    /** 带缓存的 ECDH 共享密钥：同一对（本机私钥, 目标公钥）只派生一次。 */
    private fun cachedSharedKey(privateJwk: E2eJwk, target: E2eJwk): SecretKey? {
        val cacheKey = "${privateJwk.signature}->${target.signature}"
        sharedKeyCache[cacheKey]?.let { return it }
        val raw = WeCrypto.deriveRaw(privateJwk, target) ?: return null
        val key = WeCrypto.aesKey(raw)
        sharedKeyCache[cacheKey] = key
        return key
    }

    /** 带密钥缓存的信封解包（与 WeCrypto.unwrapRaw 逻辑一致，兼容旧版 base64 明文信封）。 */
    private fun unwrapCached(privateJwk: E2eJwk, candidates: List<E2eJwk>, iv: String, data: String): ByteArray? {
        for (candidate in candidates) {
            val key = cachedSharedKey(privateJwk, candidate) ?: continue
            val bytes = WeCrypto.aesDecryptBytes(key, data, iv) ?: continue
            if (bytes.size == 32) return bytes
            val legacy = WeCrypto.unb64(String(bytes, Charsets.UTF_8))
            if (legacy != null && legacy.size == 32) return legacy
        }
        return null
    }

    // ---------------------------------------------------------------- 信封同步

    /**
     * 目录变化（其它设备新注册）后补齐信封：
     * 1) 群聊：为自己能解开的每个群补齐所有成员缺失的设备信封；
     * 2) 单聊：对最近能解开的加密消息，为双方缺失设备补信封。
     * 普通调用节流 2 秒避免抖动；force=true（收到 keys:update、重连、打开会话、轮询补齐）时立即执行。
     */
    suspend fun syncEnvelopes(
        conversations: List<WeConversation>,
        messages: Map<String, List<WeMessage>>,
        force: Boolean = false,
    ) {
        val now = System.currentTimeMillis()
        if (!force && now - lastSyncAt < 2_000) return
        if (force) {
            syncLock.withLock { runEnvelopeSync(conversations, messages) }
        } else {
            if (!syncLock.tryLock()) return
            try {
                runEnvelopeSync(conversations, messages)
            } finally {
                syncLock.unlock()
            }
        }
    }

    private suspend fun runEnvelopeSync(
        conversations: List<WeConversation>,
        messages: Map<String, List<WeMessage>>,
    ) {
        lastSyncAt = System.currentTimeMillis()
        val privateKey = identities.privateKey(meId) ?: return
        conversations.filter { it.isGroup && !it.isSystem }.forEach { conv ->
            val state = conversationState(conv.id) ?: return@forEach
            val members = conv.memberIds.filter { it.isNotBlank() && it != "bot" }
            if (members.isEmpty()) return@forEach
            val raw = loadGroupKey(conv.id, state) ?: return@forEach
            runCatching { padGroupEnvelopes(conv.id, state, members, raw, privateKey) }
        }
        val directPeer = conversations.filter { !it.isGroup }.associate { it.id to it.peerId }
        messages.forEach { (conversationId, list) ->
            val peerId = directPeer[conversationId] ?: return@forEach
            list.filter { it.e2eEncrypted && it.e2e != "group" && it.keyEnvelopes.isNotEmpty() }
                .takeLast(12)
                .forEach { message ->
                    runCatching { padDirectEnvelopes(message, peerId) }
                }
        }
    }

    private suspend fun padDirectEnvelopes(message: WeMessage, peerId: String?) {
        val me = meId
        val privateKey = identities.privateKey(me) ?: return
        val mine = message.keyEnvelopes[me]?.get(deviceId) ?: return
        val raw = unwrapCached(privateKey, candidatesFor(message.senderId), mine.iv, mine.data) ?: return
        val participants = listOfNotNull(
            message.senderId.takeIf { it.isNotBlank() },
            peerId?.takeIf { it.isNotBlank() },
            me,
        ).distinct()
        val patch = mutableMapOf<String, Map<String, E2eEnvelope>>()
        participants.forEach { uid ->
            val devices = directory.deviceKeys[uid].orEmpty().toMutableMap()
            if (uid == me) identities.publicKey(me)?.let { devices[deviceId] = it }
            val existing = message.keyEnvelopes[uid].orEmpty()
            val inner = mutableMapOf<String, E2eEnvelope>()
            devices.forEach { (devId, jwk) ->
                if (existing.containsKey(devId)) return@forEach
                WeCrypto.wrapRaw(privateKey, jwk, raw)?.let { inner[devId] = E2eEnvelope(it.iv, it.content) }
            }
            if (inner.isNotEmpty()) patch[uid] = inner
        }
        if (patch.isEmpty()) return
        runCatching { api.addMessageEnvelopes(message.id, deviceEnvelopesJson(patch)) }
    }

    private fun cacheKey(conversationId: String) = "$meId:$conversationId"

    private companion object {
        const val TAG = "WepoE2e"
    }
}

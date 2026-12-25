package org.wepo2021.office.core.api

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.net.WeHttp

/**
 * OA 业务接口。路径与字段以服务端 D:\AI项目\Trae\wepo-web\server\index.js 为准。
 */
class OaApi(private val http: WeHttp) {

    // ---- 登录 ----

    suspend fun login(username: String, password: String): JsonElement = http.oa(
        "POST", "/api/login",
        body = buildJsonObject {
            put("username", username)
            put("password", password)
        },
        authorized = false,
    )

    suspend fun loginSmsSend(phone: String): JsonElement = http.oa(
        "POST", "/api/login/sms/send",
        body = buildJsonObject { put("phone", phone) },
        authorized = false,
    )

    suspend fun loginSms(phone: String, code: String): JsonElement = http.oa(
        "POST", "/api/login/sms",
        body = buildJsonObject {
            put("phone", phone)
            put("code", code)
        },
        authorized = false,
    )

    suspend fun logout(): JsonElement = http.oa("POST", "/api/logout")

    /**
     * 工作区全量数据。`full=true` 时服务端不再把各会话消息截断为最近 60 条，
     * 用于首次进入 App（首次登录 / 首次安装且本机无快照）一次性拉取全量消息与全部业务数据。
     */
    suspend fun bootstrap(full: Boolean = false): JsonElement = http.oa(
        "GET", "/api/bootstrap",
        query = if (full) mapOf("full" to "1") else emptyMap(),
    )

    // ---- 消息 ----

    suspend fun messages(
        conversationId: String,
        limit: Int = 50,
        before: String? = null,
        beforeId: String? = null,
    ): JsonElement = http.oa(
        "GET", "/api/conversations/$conversationId/messages",
        query = mapOf(
            "limit" to limit.toString(),
            "before" to before,
            "beforeId" to beforeId,
        ),
    )

    suspend fun sendMessage(
        conversationId: String,
        clientId: String,
        type: String,
        content: String,
        meta: JsonObject? = null,
        replyTo: String? = null,
        mentions: List<String> = emptyList(),
        encrypted: Boolean = false,
        iv: String? = null,
        e2e: String? = null,
        keyEnvelopes: JsonObject? = null,
        /** AI 助手会话专用：本机解密的聊天明文上下文，仅本次请求使用，不落库。 */
        assistantContext: String? = null,
        /** 阅后即焚：仅文本消息；接收方查看一次后销毁。 */
        burnAfterRead: Boolean = false,
    ): JsonElement = http.oa(
        "POST", "/api/conversations/$conversationId/messages",
        body = buildJsonObject {
            put("clientId", clientId)
            put("type", type)
            put("content", content)
            put("meta", meta ?: buildJsonObject { })
            if (burnAfterRead) put("burnAfterRead", true)
            if (replyTo != null) put("replyTo", replyTo)
            if (mentions.isNotEmpty()) {
                put("mentions", kotlinx.serialization.json.JsonArray(mentions.map { JsonPrimitive(it) }))
            }
            if (encrypted) {
                put("encrypted", true)
                if (iv != null) put("iv", iv)
                if (e2e != null) put("e2e", e2e)
                if (keyEnvelopes != null) put("keyEnvelopes", keyEnvelopes)
            }
            if (!assistantContext.isNullOrBlank()) put("assistantContext", assistantContext)
        },
    )

    // ---- 链接预览 ----

    /** 服务端解析链接为卡片（标题/描述/预览图/官方认证/权威认证），支持无协议与短链。 */
    suspend fun previewLink(url: String): JsonElement = http.oa(
        "POST", "/api/link/preview",
        body = buildJsonObject { put("url", url) },
    )

    // ---- 端到端加密：身份密钥 / 会话密钥 / 信封 ----

    suspend fun registerKey(publicKey: JsonObject, deviceId: String): JsonElement =
        http.oa(
            "POST", "/api/keys",
            body = buildJsonObject {
                put("publicKey", publicKey)
                put("deviceId", deviceId)
            },
        )

    suspend fun keysOf(userId: String): JsonElement = http.oa("GET", "/api/keys/$userId")

    /** 轻量密钥目录（publicKeys/deviceKeys/keyHistory）：用于轮询密钥变化，避免反复拉取整份 bootstrap。 */
    suspend fun e2eDirectory(): JsonElement = http.oa("GET", "/api/e2e/directory")

    suspend fun e2eBackup(platform: String = "android"): JsonElement =
        http.oa("GET", "/api/e2e/backup", query = mapOf("platform" to platform))

    suspend fun putE2eBackup(
        blob: org.wepo2021.office.core.crypto.E2eBackupBlob,
        platform: String = "android",
    ): JsonElement =
        http.oa(
            "PUT", "/api/e2e/backup",
            body = buildJsonObject {
                put("platform", platform)
                put(
                    "backup",
                    buildJsonObject {
                        put("v", blob.v)
                        put("salt", blob.salt)
                        put("iv", blob.iv)
                        put("data", blob.data)
                    },
                )
            },
        )

    suspend fun conversationE2e(conversationId: String): JsonElement =
        http.oa("GET", "/api/conversations/$conversationId/e2e")

    suspend fun createConversationE2e(conversationId: String, payload: JsonObject): JsonElement =
        http.oa("POST", "/api/conversations/$conversationId/e2e", body = payload)

    suspend fun addConversationEnvelopes(conversationId: String, envelopes: JsonObject): JsonElement =
        http.oa(
            "POST", "/api/conversations/$conversationId/e2e/envelopes",
            body = buildJsonObject { put("envelopes", envelopes) },
        )

    suspend fun addMessageEnvelopes(messageId: String, envelopes: JsonObject): JsonElement =
        http.oa(
            "POST", "/api/messages/$messageId/e2e/envelopes",
            body = buildJsonObject { put("envelopes", envelopes) },
        )

    /** DING：强提醒。服务端会给会话其他成员推送 type=ding 通知。 */
    suspend fun ding(conversationId: String, text: String): JsonElement =
        http.oa(
            "POST", "/api/conversations/$conversationId/ding",
            body = buildJsonObject { put("text", text.take(200)) },
        )

    // ---- 群组 ----

    suspend fun createGroup(name: String, memberIds: List<String>): JsonElement =
        http.oa(
            "POST", "/api/conversations",
            body = buildJsonObject {
                put("type", "group")
                put("name", name.take(60))
                put("memberIds", kotlinx.serialization.json.JsonArray(memberIds.map { JsonPrimitive(it) }))
            },
        )

    suspend fun addGroupMembers(conversationId: String, memberIds: List<String>): JsonElement =
        http.oa(
            "POST", "/api/conversations/$conversationId/members",
            body = buildJsonObject {
                put("memberIds", kotlinx.serialization.json.JsonArray(memberIds.map { JsonPrimitive(it) }))
            },
        )

    suspend fun removeGroupMember(conversationId: String, userId: String): JsonElement =
        http.oa("DELETE", "/api/conversations/$conversationId/members/$userId")

    /** 退出会话：群聊移除自己，单聊只对自己隐藏。 */
    suspend fun leaveConversation(conversationId: String): JsonElement =
        http.oa("POST", "/api/conversations/$conversationId/leave")

    /** 修改群资料：name / announcement / adminIds，服务端仅群主或管理员可改。 */
    suspend fun patchConversation(conversationId: String, body: JsonObject): JsonElement =
        http.oa("PATCH", "/api/conversations/$conversationId", body = body)

    /** 解散群聊：仅群主或平台管理员。 */
    suspend fun dissolveGroup(conversationId: String): JsonElement =
        http.oa("DELETE", "/api/conversations/$conversationId")

    /** 单向清空：只清除当前账号在该会话的历史、未读与列表预览。 */
    suspend fun clearConversationMessages(conversationId: String): JsonElement =
        http.oa("DELETE", "/api/conversations/$conversationId/messages")

    // ---- 翻译 / 语音转文字 ----

    suspend fun translate(text: String, target: String, messageId: String? = null): JsonElement =
        http.oa(
            "POST", "/api/translate",
            body = buildJsonObject {
                put("text", text.take(10_000))
                put("target", if (target == "en") "en" else "zh")
                // 普通（非端到端加密）消息带上 messageId：服务端校验会话权限并以服务端原文为准
                if (!messageId.isNullOrBlank()) put("messageId", messageId)
            },
        )

    /** 语音消息转文字：服务端调用本地 ASR 识别并缓存结果，返回 { text, cached }。 */
    suspend fun transcribeMessage(messageId: String): JsonElement =
        http.oa("POST", "/api/messages/$messageId/transcribe")

    /** 带 Token 下载媒体到本地（图片/视频/文件预览）；onProgress 回传 0f..1f，未知长度时 -1f。 */
    suspend fun downloadMedia(
        pathOrUrl: String,
        destination: java.io.File,
        onProgress: ((Float) -> Unit)? = null,
    ): Boolean = http.oaDownload(pathOrUrl, destination, onProgress)

    // ---- 朋友圈 ----

    suspend fun publishMoment(content: String, images: List<String>): JsonElement =
        http.oa(
            "POST", "/api/moments",
            body = buildJsonObject {
                put("content", content.take(2_000))
                put("images", kotlinx.serialization.json.JsonArray(images.map { JsonPrimitive(it) }))
            },
        )

    /** 点赞是切换语义。 */
    suspend fun likeMoment(id: String): JsonElement = http.oa("POST", "/api/moments/$id/like")

    suspend fun commentMoment(id: String, content: String): JsonElement =
        http.oa(
            "POST", "/api/moments/$id/comments",
            body = buildJsonObject { put("content", content.take(500)) },
        )

    suspend fun deleteMoment(id: String): JsonElement = http.oa("DELETE", "/api/moments/$id")

    // ---- 公文流转 ----

    suspend fun createDocument(title: String, type: String, secrecy: String, content: String): JsonElement =
        http.oa(
            "POST", "/api/documents",
            body = buildJsonObject {
                put("title", title.take(120))
                put("type", type)
                put("secrecy", secrecy)
                put("content", content.take(20_000))
            },
        )

    /** action 取 approve / reject；签发节点 approve 必须携带手写签名 PNG data URL。 */
    suspend fun documentAction(id: String, action: String, comment: String, signature: String? = null): JsonElement =
        http.oa(
            "POST", "/api/documents/$id/action",
            body = buildJsonObject {
                put("action", action)
                put("comment", comment.take(500))
                if (!signature.isNullOrBlank()) put("signature", signature)
            },
        )

    /** 已退回公文由拟稿人或管理员重新提交，重走流转。 */
    suspend fun resubmitDocument(id: String): JsonElement =
        http.oa("POST", "/api/documents/$id/resubmit")


    suspend fun recallMessage(messageId: String): JsonElement =
        http.oa("POST", "/api/messages/$messageId/recall")

    suspend fun favoriteMessage(messageId: String): JsonElement =
        http.oa("POST", "/api/messages/$messageId/favorite")

    suspend fun markRead(conversationId: String): JsonElement =
        http.oa("POST", "/api/conversations/$conversationId/read")

    /** 服务端是切换语义，无请求体，返回 {pinned}。 */
    suspend fun togglePin(conversationId: String): JsonElement =
        http.oa("POST", "/api/conversations/$conversationId/pin")

    suspend fun toggleMute(conversationId: String): JsonElement =
        http.oa("POST", "/api/conversations/$conversationId/mute")

    suspend fun createConversation(type: String, name: String?, memberIds: List<String>): JsonElement =
        http.oa(
            "POST", "/api/conversations",
            body = buildJsonObject {
                put("type", type)
                if (!name.isNullOrBlank()) put("name", name)
                put("memberIds", kotlinx.serialization.json.JsonArray(memberIds.map { JsonPrimitive(it) }))
            },
        )

    // ---- 通知 ----

    suspend fun notifications(): JsonElement = http.oa("GET", "/api/notifications")

    suspend fun readNotification(id: String): JsonElement =
        http.oa("POST", "/api/notifications/$id/read")

    suspend fun readAllNotifications(): JsonElement =
        http.oa("POST", "/api/notifications/read-all")

    suspend fun deleteNotification(id: String): JsonElement =
        http.oa("DELETE", "/api/notifications/$id")

    // ---- 通讯录 ----

    suspend fun searchFriends(query: String): JsonElement =
        http.oa("GET", "/api/friends/search", query = mapOf("q" to query))

    suspend fun sendFriendRequest(userId: String, message: String?): JsonElement =
        http.oa(
            "POST", "/api/friends/requests",
            body = buildJsonObject {
                put("to", userId)
                if (!message.isNullOrBlank()) put("message", message)
            },
        )

    suspend fun deleteFriend(userId: String): JsonElement =
        http.oa("DELETE", "/api/friends/$userId")

    suspend fun handleFriendRequest(id: String, action: String): JsonElement =
        http.oa("POST", "/api/friends/requests/$id/$action")

    // ---- 审批 ----

    suspend fun approvalAction(
        id: String,
        action: String,
        revision: Int,
        stepIndex: Int,
        comment: String? = null,
    ): JsonElement = http.oa(
        "POST", "/api/approvals/$id/action",
        body = buildJsonObject {
            put("action", action)
            put("revision", revision)
            put("stepIndex", stepIndex)
            if (!comment.isNullOrBlank()) put("comment", comment)
        },
    )

    suspend fun transferApproval(id: String, revision: Int, stepIndex: Int, to: String): JsonElement =
        http.oa(
            "POST", "/api/approvals/$id/transfer",
            body = buildJsonObject {
                put("revision", revision)
                put("stepIndex", stepIndex)
                put("to", to)
            },
        )

    suspend fun addSigner(id: String, revision: Int, stepIndex: Int, approverId: String): JsonElement =
        http.oa(
            "POST", "/api/approvals/$id/add-signer",
            body = buildJsonObject {
                put("revision", revision)
                put("stepIndex", stepIndex)
                put("approverId", approverId)
            },
        )

    suspend fun withdrawApproval(id: String, revision: Int, stepIndex: Int): JsonElement =
        http.oa(
            "POST", "/api/approvals/$id/withdraw",
            body = buildJsonObject {
                put("revision", revision)
                put("stepIndex", stepIndex)
            },
        )

    suspend fun resubmitApproval(id: String, revision: Int, stepIndex: Int): JsonElement =
        http.oa(
            "POST", "/api/approvals/$id/resubmit",
            body = buildJsonObject {
                put("revision", revision)
                put("stepIndex", stepIndex)
            },
        )

    suspend fun createApproval(payload: JsonObject): JsonElement =
        http.oa("POST", "/api/approvals", body = payload)

    suspend fun approvalTemplate(): JsonElement = http.oa("GET", "/api/approvals/template")

    // ---- 公告 ----

    suspend fun readAnnouncement(id: String): JsonElement =
        http.oa("POST", "/api/announcements/$id/read")

    /** 登录后弹窗展示上报，服务端记录 shownBy。 */
    suspend fun shownAnnouncement(id: String): JsonElement =
        http.oa("POST", "/api/announcements/$id/shown")

    // ---- 考勤 ----

    suspend fun attendanceRecords(): JsonElement = http.oa("GET", "/api/attendance")

    /** type = in/out；非外勤必须带真实经纬度。 */
    suspend fun clockAttendance(
        type: String,
        field: Boolean,
        latitude: Double?,
        longitude: Double?,
        accuracy: Float?,
    ): JsonElement = http.oa(
        "POST", "/api/attendance/clock",
        body = buildJsonObject {
            put("type", type)
            put("field", field)
            if (latitude != null) put("latitude", latitude)
            if (longitude != null) put("longitude", longitude)
            if (accuracy != null) put("accuracy", accuracy)
        },
    )

    // ---- 日程 / 待办 ----

    suspend fun createEvent(payload: JsonObject): JsonElement = http.oa("POST", "/api/events", body = payload)

    suspend fun updateEvent(id: String, payload: JsonObject): JsonElement =
        http.oa("PATCH", "/api/events/$id", body = payload)

    suspend fun deleteEvent(id: String): JsonElement = http.oa("DELETE", "/api/events/$id")

    suspend fun createTodo(payload: JsonObject): JsonElement = http.oa("POST", "/api/todos", body = payload)

    suspend fun updateTodo(id: String, payload: JsonObject): JsonElement =
        http.oa("PATCH", "/api/todos/$id", body = payload)

    suspend fun deleteTodo(id: String): JsonElement = http.oa("DELETE", "/api/todos/$id")

    // ---- 云盘 ----

    suspend fun driveList(): JsonElement = http.oa("GET", "/api/drive")

    suspend fun createFolder(name: String, parentId: String?): JsonElement =
        http.oa(
            "POST", "/api/drive/folder",
            body = buildJsonObject {
                put("name", name)
                if (parentId != null) put("parentId", parentId)
            },
        )

    /** ≤24MB 普通上传：dataUrl 形式；onProgress 回传上传进度 0f..1f。 */
    suspend fun uploadFile(
        name: String,
        dataUrl: String,
        parentId: String?,
        source: String = "drive",
        onProgress: ((Float) -> Unit)? = null,
    ): JsonElement = http.oa(
        "POST", "/api/drive/upload",
        body = buildJsonObject {
            put("name", name)
            put("dataUrl", dataUrl)
            if (parentId != null) put("parentId", parentId)
            put("source", source)
        },
        onProgress = onProgress,
    )

    // ---- 大文件分片上传（弱网/视频更稳，支持断点续传） ----

    suspend fun uploadInit(
        name: String,
        size: Long,
        mime: String,
        source: String = "message",
        chunkSize: Int = 2 * 1024 * 1024,
        parentId: String? = null,
        visibility: String? = null,
    ): JsonElement = http.oa(
        "POST", "/api/drive/uploads/init",
        body = buildJsonObject {
            put("name", name)
            put("size", size)
            put("mime", mime)
            put("source", source)
            put("chunkSize", chunkSize)
            if (parentId != null) put("parentId", parentId)
            if (visibility != null) put("visibility", visibility)
        },
    )

    suspend fun uploadStatus(id: String): JsonElement = http.oa("GET", "/api/drive/uploads/$id")

    suspend fun uploadPart(id: String, offset: Long, bytes: ByteArray): JsonElement =
        http.oaBytes("PUT", "/api/drive/uploads/$id?offset=$offset", bytes)

    suspend fun uploadComplete(id: String, sha256: String? = null): JsonElement = http.oa(
        "POST", "/api/drive/uploads/$id/complete",
        body = buildJsonObject { if (!sha256.isNullOrBlank()) put("sha256", sha256) },
    )

    suspend fun uploadCancel(id: String): JsonElement = http.oa("DELETE", "/api/drive/uploads/$id")

    suspend fun renameDriveItem(id: String, name: String): JsonElement =
        http.oa("PATCH", "/api/drive/$id", body = buildJsonObject { put("name", name) })

    suspend fun deleteDriveItem(id: String): JsonElement = http.oa("DELETE", "/api/drive/$id")

    suspend fun shareDriveItem(id: String): JsonElement = http.oa("POST", "/api/drive/$id/share")

    suspend fun unshareDriveItem(id: String): JsonElement = http.oa("DELETE", "/api/drive/$id/share")

    // ---- 会议 ----

    suspend fun createMeeting(payload: JsonObject): JsonElement =
        http.oa("POST", "/api/meetings", body = payload)

    suspend fun meetingByCode(code: String): JsonElement =
        http.oa("GET", "/api/meetings/by-code/$code")

    suspend fun joinMeeting(id: String): JsonElement = http.oa("POST", "/api/meetings/$id/join")

    suspend fun meetingChat(id: String): JsonElement = http.oa("GET", "/api/meetings/$id/chat")

    suspend fun sendMeetingChat(id: String, content: String): JsonElement =
        http.oa("POST", "/api/meetings/$id/chat", body = buildJsonObject { put("content", content) })

    suspend fun endMeeting(id: String): JsonElement = http.oa("POST", "/api/meetings/$id/end")

    // ---- 我 ----

    suspend fun me(): JsonElement = http.oa("GET", "/api/me")

    suspend fun patchMe(payload: JsonObject): JsonElement = http.oa("PATCH", "/api/me", body = payload)

    suspend fun phoneSms(phone: String): JsonElement =
        http.oa("POST", "/api/me/phone/sms", body = buildJsonObject { put("phone", phone) })

    suspend fun sessions(): JsonElement = http.oa("GET", "/api/me/sessions")

    suspend fun revokeSession(id: String): JsonElement = http.oa("DELETE", "/api/me/sessions/$id")

    suspend fun changePassword(currentPassword: String, newPassword: String): JsonElement =
        http.oa(
            "POST", "/api/me/password",
            body = buildJsonObject {
                put("currentPassword", currentPassword)
                put("newPassword", newPassword)
            },
        )

    suspend fun favorites(): JsonElement = http.oa("GET", "/api/me/favorites")

    // ---- 全局搜索 ----

    suspend fun search(query: String): JsonElement =
        http.oa("GET", "/api/search", query = mapOf("q" to query))

    // ---- 黑名单 ----

    suspend fun blocks(): JsonElement = http.oa("GET", "/api/blocks")

    suspend fun blockUser(userId: String): JsonElement =
        http.oa("POST", "/api/blocks", body = buildJsonObject { put("userId", userId) })

    suspend fun unblockUser(userId: String): JsonElement = http.oa("DELETE", "/api/blocks/$userId")

    // ---- 全球加速 ----

    suspend fun accelSession(): JsonElement = http.oa("POST", "/api/accel/session")

    // ---- 管理后台（管理员 / 高管） ----

    suspend fun adminStats(): JsonElement = http.oa("GET", "/api/admin/stats")

    suspend fun adminAudit(query: String?, limit: Int = 100, offset: Int = 0): JsonElement =
        http.oa(
            "GET", "/api/admin/audit",
            query = mapOf(
                "q" to query?.takeIf { it.isNotBlank() },
                "limit" to limit.toString(),
                "offset" to offset.toString(),
            ),
        )

    suspend fun adminViews(
        query: String?,
        type: String?,
        userId: String?,
        limit: Int = 100,
        offset: Int = 0,
    ): JsonElement = http.oa(
        "GET", "/api/admin/views",
        query = mapOf(
            "q" to query?.takeIf { it.isNotBlank() },
            "type" to type?.takeIf { it.isNotBlank() },
            "userId" to userId?.takeIf { it.isNotBlank() },
            "limit" to limit.toString(),
            "offset" to offset.toString(),
        ),
    )

    suspend fun adminRegisterLinks(): JsonElement = http.oa("GET", "/api/admin/register-links")

    suspend fun adminCreateRegisterLink(
        name: String,
        deptId: String,
        title: String,
        expiresInHours: Int,
        maxUses: Int,
    ): JsonElement = http.oa(
        "POST", "/api/admin/register-links",
        body = buildJsonObject {
            put("name", name)
            put("deptId", deptId)
            put("title", title)
            put("expiresInHours", expiresInHours)
            put("maxUses", maxUses)
        },
    )

    suspend fun adminRevokeRegisterLink(id: String): JsonElement =
        http.oa("POST", "/api/admin/register-links/$id/revoke")

    suspend fun adminCreateUser(name: String, title: String, deptId: String, role: String): JsonElement =
        http.oa(
            "POST", "/api/admin/users",
            body = buildJsonObject {
                put("name", name)
                put("title", title)
                put("deptId", deptId)
                put("role", role)
            },
        )

    suspend fun adminPatchUser(id: String, payload: JsonObject): JsonElement =
        http.oa("PATCH", "/api/admin/users/$id", body = payload)

    suspend fun adminCreateDepartment(name: String, leaderId: String): JsonElement =
        http.oa(
            "POST", "/api/admin/departments",
            body = buildJsonObject {
                put("name", name)
                if (leaderId.isNotBlank()) put("leaderId", leaderId)
            },
        )

    suspend fun adminPatchDepartment(id: String, name: String, leaderId: String): JsonElement =
        http.oa(
            "PATCH", "/api/admin/departments/$id",
            body = buildJsonObject {
                put("name", name)
                put("leaderId", leaderId)
            },
        )

    suspend fun adminDeleteDepartment(id: String): JsonElement =
        http.oa("DELETE", "/api/admin/departments/$id")

    suspend fun adminApprovePending(): JsonElement = http.oa("POST", "/api/admin/approve-pending")

    suspend fun adminSimulationStatus(): JsonElement = http.oa("GET", "/api/admin/simulation/status")

    suspend fun adminSimulationTrigger(): JsonElement = http.oa("POST", "/api/admin/simulation/trigger")

    // ---- AI 助手（Agent：服务端工具调用，可查询与代办） ----
    suspend fun assistantAgent(
        message: String,
        history: List<Pair<String, String>>,
        localContext: String,
    ): JsonElement = http.oa(
        "POST", "/api/assistant/agent",
        body = buildJsonObject {
            put("message", message)
            put(
                "history",
                kotlinx.serialization.json.JsonArray(
                    history.map { (role, content) ->
                        buildJsonObject {
                            put("role", role)
                            put("content", content)
                        }
                    },
                ),
            )
            put("localContext", localContext)
        },
    )

    // ---- 远程定位：管理员发起 / 查询，成员上报 ----

    suspend fun locationPending(): JsonElement = http.oa("GET", "/api/location/pending")

    suspend fun locationReport(payload: JsonObject): JsonElement =
        http.oa("POST", "/api/location/report", body = payload)

    suspend fun locationRequest(userId: String, note: String = ""): JsonElement = http.oa(
        "POST", "/api/location/request",
        body = buildJsonObject {
            put("userId", userId)
            if (note.isNotBlank()) put("note", note)
        },
    )

    suspend fun locationRequests(targetId: String = "", limit: Int = 20): JsonElement = http.oa(
        "GET", "/api/location/requests",
        query = mapOf(
            "userId" to targetId.takeIf { it.isNotBlank() },
            "limit" to limit.toString(),
        ),
    )

    suspend fun revokeLocationRequest(requestId: String): JsonElement =
        http.oa("POST", "/api/location/requests/$requestId/revoke")

    // ---- AI 快捷指令 ----

    suspend fun assistantQuickPrompts(): JsonElement = http.oa("GET", "/api/assistant/quick-prompts")

    // ---- AI 助手条款同意与个人数据授权 ----

    suspend fun assistantConsent(): JsonElement = http.oa("GET", "/api/assistant/consent")

    suspend fun agreeAssistantConsent(): JsonElement = http.oa(
        "POST", "/api/assistant/consent",
        body = buildJsonObject { put("agreed", true) },
    )

    // ---- 阅后即焚 / 水印与防截图 ----

    suspend fun viewBurnMessage(messageId: String): JsonElement =
        http.oa("POST", "/api/messages/$messageId/view-burn")

    suspend fun setConversationWatermark(conversationId: String, enabled: Boolean): JsonElement = http.oa(
        "POST", "/api/conversations/$conversationId/watermark",
        body = buildJsonObject { put("enabled", enabled) },
    )

    /** 按会话开启/关闭端到端加密：单聊各自开启（双方都开才生效），群聊由群主/管理员开启。 */
    suspend fun setConversationE2e(conversationId: String, enabled: Boolean): JsonElement = http.oa(
        "POST", "/api/conversations/$conversationId/e2e-pref",
        body = buildJsonObject { put("enabled", enabled) },
    )

    // ---- 客户端更新（登录后拉取，按推送名单与版本策略过滤）----

    suspend fun appUpdateInfo(): JsonElement = http.oa("GET", "/api/app/update")

    suspend fun adminAppReleaseConfig(): JsonElement = http.oa("GET", "/api/app/release-config")

    suspend fun adminPatchAppPolicy(payload: JsonObject): JsonElement =
        http.oa("PATCH", "/api/app/policy", body = payload)
}

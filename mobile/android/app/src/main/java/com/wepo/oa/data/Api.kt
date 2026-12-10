package com.wepo.oa.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(message: String, val status: Int, val code: String? = null) : Exception(message) {
    val friendRequired: Boolean get() = status == 403 && (code == "FRIEND_REQUIRED" || message?.contains("好友") == true)
}

class Api(val session: SessionStore, callTimeoutSeconds: Long = 0) {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        isLenient = true
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(300, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .apply {
            // 通知快捷动作需要在 BroadcastReceiver 的 goAsync 窗口内收尾。
            if (callTimeoutSeconds > 0) callTimeout(callTimeoutSeconds, TimeUnit.SECONDS)
        }
        .build()

    private val mediaJson = "application/json; charset=utf-8".toMediaType()

    fun url(path: String): String {
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        return session.server.trimEnd('/') + path
    }

    fun fileUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        if (raw.startsWith("data:") || raw.startsWith("file:") || raw.startsWith("content:")) return raw
        val full = AttachmentUrls.resolve(raw, session.server) ?: return null
        val token = session.token
        if (token.isBlank()) return full
        return full + (if (full.contains('?')) "&" else "?") + "token=" + URLEncoder.encode(token, "UTF-8")
    }

    fun wsUrl(): String {
        val base = session.server.trimEnd('/')
        val ws = base.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
        return "$ws/ws?token=" + URLEncoder.encode(session.token, "UTF-8")
    }

    suspend fun raw(method: String, path: String, body: JsonObject? = null): String =
        rawAt(method, url(path), body, withAuth = true)

    private suspend fun rawAt(method: String, fullUrl: String, body: JsonObject?, withAuth: Boolean): String =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder().url(fullUrl)
            val token = session.token
            if (withAuth && token.isNotBlank()) builder.header("Authorization", "Bearer $token")
            val requestBody = body?.toString()?.toRequestBody(mediaJson)
            when (method) {
                "GET" -> builder.get()
                "POST" -> builder.post(requestBody ?: "{}".toRequestBody(mediaJson))
                "PATCH" -> builder.patch(requestBody ?: "{}".toRequestBody(mediaJson))
                "DELETE" -> builder.delete()
                else -> builder.method(method, requestBody)
            }
            client.newCall(builder.build()).execute().use { response ->
                readResponse(response)
            }
        }

    private suspend fun rawWithBody(method: String, path: String, body: okhttp3.RequestBody): String =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder()
                .url(url(path))
                .header("Authorization", "Bearer ${session.token}")
                .method(method, body)
            client.newCall(builder.build()).execute().use { readResponse(it) }
        }

    private fun readResponse(response: Response): String {
        val text = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            var code: String? = null
            val message = try {
                json.parseToJsonElement(text).let { element ->
                    val obj = element as? JsonObject
                    code = (obj?.get("code") as? JsonPrimitive)?.content
                    (obj?.get("error") as? JsonPrimitive)?.content ?: "请求失败"
                }
            } catch (_: Exception) {
                when (response.code) {
                    401 -> "登录已失效，请重新登录"
                    403 -> "没有权限执行此操作"
                    404 -> "请求的内容不存在"
                    413 -> "文件超过允许的大小"
                    429 -> "操作过于频繁，请稍后再试"
                    in 500..599 -> "服务器暂时不可用，请稍后重试"
                    else -> "请求失败 (${response.code})"
                }
            }
            throw ApiException(message.take(180), response.code, code)
        }
        return text
    }

    suspend inline fun <reified T> get(path: String): T =
        json.decodeFromString(raw("GET", path))

    suspend inline fun <reified T> post(path: String, body: JsonObject = buildJsonObject { }): T =
        json.decodeFromString(raw("POST", path, body))

    suspend inline fun <reified T> patch(path: String, body: JsonObject): T =
        json.decodeFromString(raw("PATCH", path, body))

    suspend inline fun <reified T> delete(path: String): T =
        json.decodeFromString(raw("DELETE", path))

    // ------------------------------ 认证与同步 ------------------------------

    suspend fun login(username: String, password: String): LoginResponse = post(
        "/api/login",
        buildJsonObject {
            put("username", username)
            put("password", password)
        }
    )

    suspend fun sendLoginSms(phone: String): SimpleOk = post(
        "/api/login/sms/send",
        buildJsonObject { put("phone", phone) }
    )

    suspend fun loginSms(phone: String, code: String): LoginResponse = post(
        "/api/login/sms",
        buildJsonObject {
            put("phone", phone)
            put("code", code)
        }
    )

    suspend fun sendPhoneChangeSms(phone: String): SimpleOk = post(
        "/api/me/phone/sms",
        buildJsonObject { put("phone", phone) }
    )

    suspend fun bootstrap(): Bootstrap = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url("/api/bootstrap"))
            .header("Authorization", "Bearer ${session.token}")
            .get()
            .build()
        // 首屏同步必须有硬超时，避免弱网/连接黑洞让“正在同步”无限停留。
        val syncClient = client.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
        val text = syncClient.newCall(request).execute().use { readResponse(it) }
        json.decodeFromString<Bootstrap>(text)
    }

    // ------------------------------ 好友 ------------------------------

    suspend fun friends(): FriendsResponse = get("/api/friends")

    suspend fun friendRequests(): FriendRequestsResponse = get("/api/friends/requests")

    suspend fun searchFriends(query: String): FriendSearchResponse =
        get("/api/friends/search?q=" + URLEncoder.encode(query.trim(), "UTF-8"))

    suspend fun sendFriendRequest(userId: String, message: String): FriendRequestResponse = post(
        "/api/friends/requests",
        buildJsonObject {
            put("to", userId)
            put("message", message.take(200))
        }
    )

    suspend fun acceptFriendRequest(id: String): FriendRequestResponse =
        post("/api/friends/requests/$id/accept")

    suspend fun rejectFriendRequest(id: String): FriendRequestResponse =
        post("/api/friends/requests/$id/reject")

    suspend fun withdrawFriendRequest(id: String): SimpleOk =
        post("/api/friends/requests/$id/withdraw")

    suspend fun deleteFriend(userId: String): SimpleOk = delete("/api/friends/$userId")

    // 版本检查与安装包下载统一走全球加速服务器。
    suspend fun version(): VersionInfo = json.decodeFromString(
        rawAt("GET", AccelConfig.BASE + "/api/app/version?platform=android", null, withAuth = false)
    )

    suspend fun health(): String = raw("GET", "/api/health")

    // ------------------------------ 会话与消息 ------------------------------

    suspend fun createConversation(type: String, name: String?, memberIds: List<String>): ConversationResponse {
        val body = buildJsonObject {
            put("type", type)
            if (name != null) put("name", name)
            put("memberIds", strArray(memberIds))
        }
        return post("/api/conversations", body)
    }

    suspend fun conversationMessages(
        id: String,
        limit: Int = 100,
        before: String? = null,
        beforeId: String? = null
    ): MessagesResponse {
        val query = buildList {
            add("limit=$limit")
            // 服务端游标按 createdAt + 同毫秒消息 ID 稳定翻页。
            if (!before.isNullOrBlank()) add("before=" + URLEncoder.encode(before, "UTF-8"))
            if (!beforeId.isNullOrBlank()) add("beforeId=" + URLEncoder.encode(beforeId, "UTF-8"))
        }.joinToString("&")
        return get("/api/conversations/$id/messages?$query")
    }

    suspend fun sendMessage(
        conversationId: String,
        type: String,
        content: String,
        meta: JsonObject = buildJsonObject { },
        replyTo: String? = null,
        clientId: String? = null,
        mentions: List<String> = emptyList(),
        encrypted: Boolean = false,
        iv: String? = null,
        e2e: String? = null
    ): MessageResponse {
        val body = buildJsonObject {
            put("type", type)
            put("content", content)
            put("meta", meta)
            if (replyTo != null) put("replyTo", replyTo)
            if (clientId != null) put("clientId", clientId)
            if (mentions.isNotEmpty()) put("mentions", strArray(mentions))
            if (encrypted) {
                put("encrypted", true)
                if (iv != null) put("iv", iv)
                if (e2e != null) put("e2e", e2e)
            }
        }
        return post("/api/conversations/$conversationId/messages", body)
    }

    suspend fun registerPublicKey(publicKey: JsonElement): SimpleOk = post(
        "/api/keys",
        buildJsonObject { put("publicKey", publicKey) }
    )

    suspend fun conversationE2E(id: String): JsonObject = get("/api/conversations/$id/e2e")

    suspend fun createConversationE2E(id: String, createdBy: String, envelopes: JsonObject): JsonObject = post(
        "/api/conversations/$id/e2e",
        buildJsonObject {
            put("createdBy", createdBy)
            put("envelopes", envelopes)
        }
    )

    suspend fun dingSpeech(text: String): ByteArray = withContext(Dispatchers.IO) {
        val payload = buildJsonObject { put("text", text) }
        val request = Request.Builder()
            .url(url("/api/tts/ding"))
            .header("Authorization", "Bearer ${session.token}")
            .post(payload.toString().toRequestBody(mediaJson))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) readResponse(response)
            response.body?.bytes() ?: throw ApiException("语音内容为空", response.code)
        }
    }

    suspend fun readConversation(id: String): SimpleOk = post("/api/conversations/$id/read")

    suspend fun clearConversationHistory(id: String): JsonObject =
        delete("/api/conversations/$id/messages")

    suspend fun pinConversation(id: String): JsonObject = post("/api/conversations/$id/pin")

    suspend fun muteConversation(id: String): JsonObject = post("/api/conversations/$id/mute")

    suspend fun dingConversation(id: String, text: String): JsonObject = post(
        "/api/conversations/$id/ding", buildJsonObject { put("text", text) }
    )

    suspend fun leaveConversation(id: String): SimpleOk = post("/api/conversations/$id/leave")

    suspend fun addMembers(id: String, memberIds: List<String>): ConversationResponse {
        val body = buildJsonObject { put("memberIds", strArray(memberIds)) }
        return post("/api/conversations/$id/members", body)
    }

    suspend fun updateConversation(
        id: String,
        name: String? = null,
        announcement: String? = null,
        adminIds: List<String>? = null,
        avatarUrl: String? = null
    ): ConversationResponse {
        val body = buildJsonObject {
            if (name != null) put("name", name)
            if (announcement != null) put("announcement", announcement)
            if (adminIds != null) put("adminIds", strArray(adminIds))
            if (avatarUrl != null) put("avatarUrl", avatarUrl)
        }
        return patch("/api/conversations/$id", body)
    }

    suspend fun removeConversationMember(id: String, userId: String): ConversationResponse =
        delete("/api/conversations/$id/members/$userId")

    suspend fun dissolveConversation(id: String): SimpleOk =
        delete("/api/conversations/$id")

    suspend fun translateMessage(messageId: String, text: String, target: String): TranslationResponse =
        post("/api/translate", buildJsonObject {
            put("messageId", messageId)
            put("text", text)
            put("target", target)
        })

    suspend fun recallMessage(id: String): MessageResponse = post("/api/messages/$id/recall")

    suspend fun myFavorites(): MessagesResponse = get("/api/me/favorites")

    suspend fun setMessageFavorite(id: String, favorite: Boolean, favoriteAt: String? = null): MessageResponse = post(
        "/api/messages/$id/favorite",
        buildJsonObject {
            put("favorite", favorite)
            if (favoriteAt != null) put("favoriteAt", favoriteAt)
        }
    )

    // ------------------------------ 朋友圈 ------------------------------

    suspend fun createMoment(content: String, images: List<String>, visibility: String): MomentResponse {
        val body = buildJsonObject {
            put("content", content)
            put("images", strArray(images))
            put("visibility", visibility)
        }
        return post("/api/moments", body)
    }

    suspend fun deleteMoment(id: String): SimpleOk = delete("/api/moments/$id")

    suspend fun deleteMomentComment(id: String, commentId: String): SimpleOk =
        delete("/api/moments/$id/comments/$commentId")

    suspend fun likeMoment(id: String): LikesResponse = post("/api/moments/$id/like")

    suspend fun commentMoment(id: String, content: String): CommentsResponse = post(
        "/api/moments/$id/comments", buildJsonObject { put("content", content) }
    )

    // ------------------------------ 考勤 ------------------------------

    suspend fun attendance(): RecordsResponse = get("/api/attendance")

    suspend fun clock(type: String, field: Boolean, lat: Double?, lng: Double?, accuracy: Double?): AttendanceResponse {
        val body = buildJsonObject {
            put("type", type)
            put("field", field)
            if (lat != null) put("latitude", lat)
            if (lng != null) put("longitude", lng)
            if (accuracy != null) put("accuracy", accuracy)
        }
        return post("/api/attendance/clock", body)
    }

    // ------------------------------ 审批 ------------------------------

    suspend fun createApproval(
        title: String,
        type: String,
        amount: Double?,
        reason: String,
        approverIds: List<String>,
        form: Map<String, String> = emptyMap(),
        hrAction: JsonObject? = null
    ): ApprovalResponse {
        val body = buildJsonObject {
            put("title", title)
            put("type", type)
            if (amount != null) put("amount", amount)
            put("reason", reason)
            put("approverIds", strArray(approverIds))
            put("form", JsonObject(form.mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) }))
            if (hrAction != null) put("hrAction", hrAction)
        }
        return post("/api/approvals", body)
    }

    suspend fun approvalAction(id: String, action: String, comment: String = "", stepIndex: Int? = null, revision: Int? = null): ApprovalResponse = post(
        "/api/approvals/$id/action",
        buildJsonObject {
            put("action", action)
            put("comment", comment)
            if (stepIndex != null) put("stepIndex", stepIndex)
            if (revision != null) put("revision", revision)
        }
    )

    suspend fun transferApproval(id: String, to: String, comment: String = "", stepIndex: Int? = null, revision: Int? = null): ApprovalResponse = post(
        "/api/approvals/$id/transfer",
        buildJsonObject {
            put("to", to)
            put("comment", comment)
            if (stepIndex != null) put("stepIndex", stepIndex)
            if (revision != null) put("revision", revision)
        }
    )

    suspend fun addSigner(id: String, signerId: String, stepIndex: Int? = null, revision: Int? = null): ApprovalResponse = post(
        "/api/approvals/$id/add-signer",
        buildJsonObject {
            put("userId", signerId)
            if (stepIndex != null) put("stepIndex", stepIndex)
            if (revision != null) put("revision", revision)
        }
    )

    // ------------------------------ 公文 ------------------------------

    suspend fun createDocument(title: String, type: String, secrecy: String, content: String): DocumentResponse = post(
        "/api/documents",
        buildJsonObject {
            put("title", title)
            put("type", type)
            put("secrecy", secrecy)
            put("content", content)
        }
    )

    suspend fun documentAction(id: String, action: String, comment: String = "", signature: String? = null): DocumentResponse = post(
        "/api/documents/$id/action",
        buildJsonObject {
            put("action", action)
            put("comment", comment)
            if (!signature.isNullOrBlank()) put("signature", signature)
        }
    )

    // ------------------------------ 公告 ------------------------------

    suspend fun createAnnouncement(
        title: String,
        content: String,
        scope: String,
        category: String,
        pinned: Boolean,
        showOnEntry: Boolean = true,
        showOnce: Boolean = true
    ): AnnouncementResponse {
        val body = buildJsonObject {
            put("title", title)
            put("content", content)
            put("scope", scope)
            put("category", category)
            put("pinned", pinned)
            put("showOnEntry", showOnEntry)
            put("showOnce", showOnce)
        }
        return post("/api/announcements", body)
    }

    suspend fun readAnnouncement(id: String): JsonObject = post("/api/announcements/$id/read")

    suspend fun markAnnouncementShown(id: String): JsonObject = post("/api/announcements/$id/shown")

    suspend fun deleteAnnouncement(id: String): SimpleOk = delete("/api/announcements/$id")

    suspend fun dingAnnouncement(id: String): JsonObject = post("/api/announcements/$id/ding")

    // ------------------------------ 维科视频 ------------------------------

    suspend fun videoFeed(exclude: List<String> = emptyList(), limit: Int = 8): VideoFeedResponse {
        val query = buildString {
            append("/api/videos/feed?limit=$limit")
            if (exclude.isNotEmpty()) {
                append("&exclude=")
                append(URLEncoder.encode(exclude.joinToString(","), "UTF-8"))
            }
        }
        return get(query)
    }

    suspend fun likeVideo(id: String): VideoToggleResponse = post("/api/videos/$id/like")

    suspend fun favoriteVideo(id: String): VideoToggleResponse = post("/api/videos/$id/favorite")

    suspend fun videoComments(id: String): VideoCommentsResponse = get("/api/videos/$id/comments")

    suspend fun videoById(id: String): VideoResponse = get("/api/videos/$id")

    suspend fun myVideos(kind: String = "favorite"): VideoFeedResponse =
        get("/api/videos/mine?kind=" + URLEncoder.encode(kind, "UTF-8"))

    suspend fun commentVideo(id: String, content: String, parentId: String? = null): VideoCommentsResponse = post(
        "/api/videos/$id/comments",
        buildJsonObject {
            put("content", content)
            if (parentId != null) put("parentId", parentId)
        }
    )

    suspend fun deleteVideoComment(id: String, commentId: String): VideoCommentsResponse =
        delete("/api/videos/$id/comments/$commentId")

    /** 管理员最高权限：一键通过全部待审批与待办公文。 */
    suspend fun adminApprovePending(): JsonObject = post("/api/admin/approve-pending")

    // ------------------------------ 云盘 ------------------------------

    suspend fun createFolder(name: String, parentId: String?): DriveItemResponse = post(
        "/api/drive/folder",
        buildJsonObject {
            put("name", name)
            if (parentId != null) put("parentId", parentId)
        }
    )

    suspend fun upload(
        name: String,
        bytes: ByteArray,
        mime: String,
        parentId: String?,
        source: String = "drive"
    ): DriveItemResponse {
        val dataUrl = "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        val body = buildJsonObject {
            put("name", name)
            put("dataUrl", dataUrl)
            put("source", source)
            if (parentId != null && source == "drive") put("parentId", parentId)
            put("size", bytes.size)
        }
        return post("/api/drive/upload", body)
    }

    suspend fun initUpload(
        name: String,
        mime: String,
        size: Long,
        chunkSize: Long = 4 * 1024 * 1024,
        source: String = "drive",
        parentId: String? = null,
        visibility: String = "enterprise"
    ): UploadInitResponse = post(
        "/api/drive/uploads/init",
        buildJsonObject {
            put("name", name)
            put("mime", mime)
            put("size", size)
            put("chunkSize", chunkSize)
            put("source", source)
            if (parentId != null && source == "drive") put("parentId", parentId)
            if (source == "drive") put("visibility", visibility)
        }
    )

    suspend fun uploadChunk(id: String, offset: Long, body: okhttp3.RequestBody): UploadStatusResponse =
        json.decodeFromString(rawWithBody("PUT", "/api/drive/uploads/$id?offset=$offset", body))

    suspend fun uploadStatus(id: String): UploadStatusResponse = get("/api/drive/uploads/$id")

    suspend fun driveItem(id: String): DriveItem = get<DriveItemResponse>("/api/drive?itemId=$id").item

    suspend fun completeUpload(id: String, sha256: String? = null): UploadCompleteResponse = post(
        "/api/drive/uploads/$id/complete",
        buildJsonObject { if (!sha256.isNullOrBlank()) put("sha256", sha256) }
    )

    suspend fun cancelUpload(id: String): SimpleOk = delete("/api/drive/uploads/$id")

    suspend fun saveDriveToCloud(id: String, parentId: String? = null): DriveItemResponse = post(
        "/api/drive/$id/save",
        buildJsonObject { if (parentId != null) put("parentId", parentId) }
    )

    suspend fun renameDriveItem(id: String, name: String): DriveItemResponse = patch(
        "/api/drive/$id", buildJsonObject { put("name", name) }
    )

    suspend fun deleteDriveItem(id: String): JsonObject = delete("/api/drive/$id")

    suspend fun downloadFile(id: String): ByteArray = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url("/api/drive/$id/download"))
            .header("Authorization", "Bearer ${session.token}")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ApiException("下载失败 (${response.code})", response.code)
            response.body?.bytes() ?: ByteArray(0)
        }
    }

    // ------------------------------ 日程 / 待办 ------------------------------

    suspend fun createEvent(title: String, start: String, end: String, location: String, attendees: List<String>): EventResponse {
        val body = buildJsonObject {
            put("title", title)
            put("start", start)
            put("end", end)
            put("location", location)
            put("attendees", strArray(attendees))
        }
        return post("/api/events", body)
    }

    suspend fun updateEvent(
        id: String,
        title: String,
        start: String,
        end: String,
        location: String,
        attendees: List<String>
    ): EventResponse = patch(
        "/api/events/$id",
        buildJsonObject {
            put("title", title)
            put("start", start)
            put("end", end)
            put("location", location)
            put("attendees", strArray(attendees))
        }
    )

    suspend fun deleteEvent(id: String): SimpleOk = delete("/api/events/$id")

    suspend fun createTodo(title: String, due: String, priority: String, related: String): TodoResponse = post(
        "/api/todos",
        buildJsonObject {
            put("title", title)
            put("due", due)
            put("priority", priority)
            put("related", related)
        }
    )

    suspend fun updateTodo(id: String, done: Boolean): TodoResponse = patch(
        "/api/todos/$id", buildJsonObject { put("done", done) }
    )

    suspend fun deleteTodo(id: String): JsonObject = delete("/api/todos/$id")

    // ------------------------------ 会议 / 通话 ------------------------------

    suspend fun createMeeting(
        title: String,
        start: String,
        duration: Int,
        participants: List<String>,
        password: String,
        visibility: String = "public"
    ): MeetingResponse {
        val body = buildJsonObject {
            put("title", title)
            put("start", start)
            put("duration", duration)
            put("participants", strArray(participants))
            put("password", password)
            put("visibility", visibility)
        }
        return post("/api/meetings", body)
    }

    suspend fun createCall(peerId: String, mode: String): MeetingResponse = post(
        "/api/calls",
        buildJsonObject {
            put("peerId", peerId)
            put("mode", mode)
        }
    )

    suspend fun meetingByCode(code: String): MeetingResponse =
        get("/api/meetings/by-code/" + URLEncoder.encode(code, "UTF-8"))

    suspend fun joinMeeting(id: String, password: String): MeetingResponse = post(
        "/api/meetings/$id/join",
        buildJsonObject { put("password", password) }
    )

    suspend fun inviteMeeting(id: String, userIds: List<String>): MeetingResponse {
        val body = buildJsonObject { put("userIds", strArray(userIds)) }
        return post("/api/meetings/$id/invite", body)
    }

    suspend fun meetingChat(id: String, text: String): JsonObject = post(
        "/api/meetings/$id/chat",
        buildJsonObject { put("text", text) }
    )

    suspend fun meetingNotes(id: String, notes: String): SimpleOk = post(
        "/api/meetings/$id/notes",
        buildJsonObject { put("notes", notes) }
    )

    suspend fun endMeeting(id: String): MeetingResponse = post("/api/meetings/$id/end")

    // ------------------------------ 搜索 / 通知 / 管理 ------------------------------

    suspend fun search(query: String): SearchResult = get("/api/search?q=" + URLEncoder.encode(query, "UTF-8"))

    suspend fun recentNotifications(limit: Int = 30): NotificationsResponse =
        get("/api/notifications?limit=$limit")

    suspend fun readNotification(id: String): SimpleOk = post("/api/notifications/$id/read")

    suspend fun readAllNotifications(): SimpleOk = post("/api/notifications/read-all")

    suspend fun sessions(): SessionsResponse = get("/api/me/sessions")

    suspend fun revokeSession(id: String): SimpleOk = delete("/api/me/sessions/$id")

    suspend fun changePassword(currentPassword: String, newPassword: String): SimpleOk = post(
        "/api/me/password",
        buildJsonObject {
            put("currentPassword", currentPassword)
            put("newPassword", newPassword)
        }
    )

    suspend fun updateMe(
        name: String? = null,
        title: String? = null,
        phone: String? = null,
        email: String? = null,
        avatarUrl: String? = null,
        coverUrl: String? = null,
        settings: JsonObject? = null,
        smsCode: String? = null
    ): UserResponse {
        val body = buildJsonObject {
            if (name != null) put("name", name)
            if (title != null) put("title", title)
            if (phone != null) put("phone", phone)
            if (email != null) put("email", email)
            if (avatarUrl != null) put("avatarUrl", avatarUrl)
            if (coverUrl != null) put("coverUrl", coverUrl)
            if (settings != null) put("settings", settings)
            if (smsCode != null) put("smsCode", smsCode)
        }
        return patch("/api/me", body)
    }

    suspend fun downloadRaw(raw: String): ByteArray = withContext(Dispatchers.IO) {
        val full = fileUrl(raw) ?: throw ApiException("文件地址无效", 400)
        val request = Request.Builder().url(full).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ApiException("下载失败 (${response.code})", response.code)
            response.body?.bytes() ?: ByteArray(0)
        }
    }

    suspend fun adminStats(): AdminStats = get("/api/admin/stats")

    suspend fun adminAudit(query: String = ""): AuditPage =
        get("/api/admin/audit?limit=200&q=" + URLEncoder.encode(query, "UTF-8"))

    suspend fun adminAuditCsv(query: String = ""): String =
        raw("GET", "/api/admin/audit/export?q=" + URLEncoder.encode(query, "UTF-8"))

    suspend fun accelSession(): AccelSessionResponse = post("/api/accel/session")

    suspend fun adminCreateDepartment(name: String, parentId: String): DepartmentResponse = post(
        "/api/admin/departments",
        buildJsonObject {
            put("name", name)
            put("parentId", parentId)
        }
    )

    suspend fun adminUpdateDepartment(id: String, name: String, parentId: String): DepartmentResponse = patch(
        "/api/admin/departments/$id",
        buildJsonObject {
            put("name", name)
            put("parentId", parentId)
        }
    )

    suspend fun adminDeleteDepartment(id: String): SimpleOk = delete("/api/admin/departments/$id")

    suspend fun adminRegisterLinks(): RegisterLinksResponse = get("/api/admin/register-links")

    suspend fun adminCreateRegisterLink(
        deptId: String,
        title: String,
        expiresInHours: Int,
        maxUses: Int,
        name: String = ""
    ): RegisterLinkResponse = post(
        "/api/admin/register-links",
        buildJsonObject {
            put("deptId", deptId)
            put("title", title)
            put("name", name)
            put("expiresInHours", expiresInHours)
            put("maxUses", maxUses)
        }
    )

    suspend fun adminRevokeRegisterLink(id: String): RegisterLinkResponse = post(
        "/api/admin/register-links/$id/revoke",
        buildJsonObject { }
    )

    suspend fun adminCreateUser(name: String, title: String, deptId: String, role: String): UserResponse = post(
        "/api/admin/users",
        buildJsonObject {
            put("name", name)
            put("title", title)
            put("deptId", deptId)
            put("role", role)
        }
    )

    suspend fun adminUpdateUser(
        id: String,
        role: String?,
        status: String?,
        freezeReason: String? = null
    ): UserResponse {
        val body = buildJsonObject {
            if (role != null) put("role", role)
            if (status != null) put("status", status)
            if (freezeReason != null) put("freezeReason", freezeReason)
        }
        return patch("/api/admin/users/$id", body)
    }

    suspend fun adminSendDingAudio(
        to: String,
        name: String,
        dataUrl: String,
        text: String? = null
    ): JsonObject = post(
        "/api/admin/ding/audio",
        buildJsonObject {
            put("to", to)
            put("name", name)
            put("dataUrl", dataUrl)
            if (!text.isNullOrBlank()) put("text", text)
        }
    )

    suspend fun publishRelease(versionCode: Int, versionName: String, notes: String, force: Boolean, apkUrl: String): JsonObject = post(
        "/api/app/release",
        buildJsonObject {
            put("versionCode", versionCode)
            put("versionName", versionName)
            put("notes", notes)
            put("force", force)
            put("apkUrl", apkUrl)
        }
    )

    fun openWebSocket(listener: okhttp3.WebSocketListener): WebSocket {
        val request = Request.Builder().url(wsUrl()).build()
        return client.newWebSocket(request, listener)
    }
}

fun strArray(values: List<String>): JsonArray = JsonArray(values.map { JsonPrimitive(it) })

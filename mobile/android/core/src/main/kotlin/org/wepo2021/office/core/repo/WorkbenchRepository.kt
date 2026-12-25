package org.wepo2021.office.core.repo

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.wepo2021.office.core.api.OaApi
import org.wepo2021.office.core.model.BootstrapParser
import org.wepo2021.office.core.model.WeAttendanceRecord
import org.wepo2021.office.core.net.ApiErrorKind
import org.wepo2021.office.core.net.ApiResult
import org.wepo2021.office.core.net.obj
import org.wepo2021.office.core.net.runApiSuspend
import org.wepo2021.office.core.net.str

/**
 * 工作台写操作。审批冲突遵循：409 → 重新拉 bootstrap → 让用户确认后用新 revision 再提交。
 * 写成功后先用响应数据立即更新本地状态（审批/日程/待办/云盘/会议/考勤），再后台刷新兜底。
 * 字段名严格对齐服务端 index.js：考勤 /attendance/clock、日程 start/end、待办 due/done。
 */
class WorkbenchRepository(
    private val api: OaApi,
    private val workspace: WorkspaceRepository,
) {

    private fun meId(): String = workspace.bootstrap.value.me?.id.orEmpty()

    private fun names(): Map<String, String> = workspace.userNameMap()

    private fun patchApprovalFromResponse(value: JsonElement?): Boolean {
        val approval = (value as? JsonObject)?.obj("approval")
            ?: ((value as? JsonObject)?.takeIf { it.str("id") != null && it.str("title") != null })
            ?: return false
        workspace.applyApproval(BootstrapParser.parseApproval(approval, meId(), names()))
        return true
    }

    // ---- 考勤 ----

    suspend fun clock(
        type: String,
        field: Boolean,
        latitude: Double?,
        longitude: Double?,
        accuracy: Float?,
    ): ApiResult<WeAttendanceRecord?> = runApiSuspend {
        val response = api.clockAttendance(type, field, latitude, longitude, accuracy) as? JsonObject
        val recordObj = response?.get("record") as? JsonObject
        val parsed = recordObj?.let { o ->
            WeAttendanceRecord(
                id = o.str("id").orEmpty(),
                date = o.str("date").orEmpty(),
                clockIn = o.str("clockIn"),
                clockOut = o.str("clockOut"),
                status = o.str("status") ?: "正常",
                location = o.str("location"),
                method = o.str("method"),
            )
        }
        parsed?.let(workspace::applyAttendance)
        workspace.refreshSoon()
        parsed
    }

    // ---- 审批 ----

    suspend fun approvalAction(
        id: String,
        action: String,
        revision: Int,
        stepIndex: Int,
        comment: String? = null,
    ): ApiResult<Unit> = approvalWrite {
        api.approvalAction(id, action, revision, stepIndex, comment)
    }

    suspend fun transferApproval(id: String, revision: Int, stepIndex: Int, to: String): ApiResult<Unit> =
        approvalWrite { api.transferApproval(id, revision, stepIndex, to) }

    suspend fun addSigner(id: String, revision: Int, stepIndex: Int, approverId: String): ApiResult<Unit> =
        approvalWrite { api.addSigner(id, revision, stepIndex, approverId) }

    suspend fun withdrawApproval(id: String, revision: Int, stepIndex: Int): ApiResult<Unit> =
        approvalWrite { api.withdrawApproval(id, revision, stepIndex) }

    suspend fun resubmitApproval(id: String, revision: Int, stepIndex: Int): ApiResult<Unit> =
        approvalWrite { api.resubmitApproval(id, revision, stepIndex) }

    private suspend fun approvalWrite(block: suspend () -> JsonElement): ApiResult<Unit> {
        val result = runApiSuspend { block() }
        return when (result) {
            is ApiResult.Ok -> {
                // 服务端返回 { approval }，立即替换本地审批列表中的对应项
                patchApprovalFromResponse(result.value)
                workspace.refreshSoon()
                ApiResult.Ok(Unit)
            }
            is ApiResult.Err -> {
                if (result.error.kind == ApiErrorKind.RevisionConflict) {
                    // 先刷新拿到新 revision，由界面提示「已刷新，请确认重试」
                    workspace.refresh()
                }
                ApiResult.Err(result.error)
            }
        }
    }

    suspend fun createApproval(
        title: String,
        type: String,
        reason: String,
        amount: String?,
        approverIds: List<String>,
    ): ApiResult<Unit> = runApiSuspend {
        val response = api.createApproval(
            buildJsonObject {
                put("title", title)
                put("type", type)
                put("reason", reason)
                if (!amount.isNullOrBlank()) put("amount", amount)
                put("approverIds", JsonArray(approverIds.map { JsonPrimitive(it) }))
            },
        )
        patchApprovalFromResponse(response)
        workspace.refreshSoon()
        Unit
    }

    /** 审批通过/驳回后立即更新指定审批的本地状态（服务端返回结构不符时的兜底）。 */
    fun patchApprovalLocally(id: String, action: String, comment: String? = null) {
        val b = workspace.bootstrap.value
        val approval = b.approvals.firstOrNull { it.id == id } ?: return
        val updated = if (action == "reject") {
            approval.copy(status = "rejected")
        } else {
            approval.copy(status = if (approval.currentStepIndex >= 0 && approval.currentStepIndex == approval.steps.lastIndex) "approved" else approval.status)
        }
        workspace.applyApproval(updated)
    }

    // ---- 日程 / 待办 ----

    suspend fun createEvent(
        title: String,
        startIso: String,
        endIso: String,
        location: String?,
        attendees: List<String>,
    ): ApiResult<Unit> = runApiSuspend {
        val response = api.createEvent(
            buildJsonObject {
                put("title", title)
                put("start", startIso)
                put("end", endIso)
                if (!location.isNullOrBlank()) put("location", location)
                if (attendees.isNotEmpty()) {
                    put("attendees", JsonArray(attendees.map { JsonPrimitive(it) }))
                }
            },
        )
        (response as? JsonObject)?.obj("event")?.let { workspace.applyEvent(BootstrapParser.parseEvent(it)) }
        workspace.refreshSoon()
        Unit
    }

    suspend fun updateEvent(
        id: String,
        title: String?,
        startIso: String?,
        endIso: String?,
        location: String?,
    ): ApiResult<Unit> = runApiSuspend {
        val payload = buildJsonObject {
            if (title != null) put("title", title)
            if (startIso != null) put("start", startIso)
            if (endIso != null) put("end", endIso)
            if (location != null) put("location", location)
        }
        val response = api.updateEvent(id, payload)
        val eventObj = (response as? JsonObject)?.obj("event")
        if (eventObj != null) {
            workspace.applyEvent(BootstrapParser.parseEvent(eventObj))
        } else {
            workspace.bootstrap.value.events.firstOrNull { it.id == id }?.let { old ->
                workspace.applyEvent(
                    old.copy(
                        title = title ?: old.title,
                        location = location ?: old.location,
                    ),
                )
            }
        }
        workspace.refreshSoon()
        Unit
    }

    suspend fun deleteEvent(id: String): ApiResult<Unit> = runApiSuspend {
        api.deleteEvent(id)
        workspace.removeEvent(id)
        workspace.refreshSoon()
        Unit
    }

    suspend fun createTodo(title: String, dueIso: String?, priority: String, related: String?): ApiResult<Unit> =
        runApiSuspend {
            val response = api.createTodo(
                buildJsonObject {
                    put("title", title)
                    if (dueIso != null) put("due", dueIso)
                    put("priority", priority)
                    if (!related.isNullOrBlank()) put("related", related)
                },
            )
            (response as? JsonObject)?.obj("todo")?.let { workspace.applyTodo(BootstrapParser.parseTodo(it)) }
            workspace.refreshSoon()
            Unit
        }

    suspend fun setTodoDone(id: String, done: Boolean): ApiResult<Unit> = runApiSuspend {
        val response = api.updateTodo(id, buildJsonObject { put("done", done) })
        val todoObj = (response as? JsonObject)?.obj("todo")
        if (todoObj != null) {
            workspace.applyTodo(BootstrapParser.parseTodo(todoObj))
        } else {
            workspace.patchTodo(id) { it.copy(done = done) }
        }
        workspace.refreshSoon()
        Unit
    }

    suspend fun deleteTodo(id: String): ApiResult<Unit> = runApiSuspend {
        api.deleteTodo(id)
        workspace.removeTodo(id)
        workspace.refreshSoon()
        Unit
    }

    // ---- 云盘 ----

    suspend fun createFolder(name: String, parentId: String?): ApiResult<Unit> = runApiSuspend {
        val response = api.createFolder(name, parentId)
        (response as? JsonObject)?.obj("item")?.let { workspace.applyDriveItem(BootstrapParser.parseDriveItem(it)) }
        workspace.refreshSoon()
        Unit
    }

    suspend fun renameDriveItem(id: String, name: String): ApiResult<Unit> = runApiSuspend {
        val response = api.renameDriveItem(id, name)
        val itemObj = (response as? JsonObject)?.obj("item")
        if (itemObj != null) {
            workspace.applyDriveItem(BootstrapParser.parseDriveItem(itemObj))
        } else {
            workspace.patchDriveItem(id) { it.copy(name = name) }
        }
        workspace.refreshSoon()
        Unit
    }

    suspend fun deleteDriveItem(id: String): ApiResult<Unit> = runApiSuspend {
        api.deleteDriveItem(id)
        workspace.removeDriveItem(id)
        workspace.refreshSoon()
        Unit
    }

    suspend fun setDriveShared(id: String, shared: Boolean): ApiResult<Unit> = runApiSuspend {
        if (shared) api.shareDriveItem(id) else api.unshareDriveItem(id)
        workspace.patchDriveItem(id) { it.copy(shared = shared) }
        workspace.refreshSoon()
        Unit
    }

    /** 生成/获取云盘文件的公开下载直链（无需登录即可下载）。 */
    suspend fun driveShareLink(id: String): ApiResult<DriveShareLink> = runApiSuspend {
        val response = api.shareDriveItem(id) as? JsonObject ?: JsonObject(emptyMap())
        workspace.patchDriveItem(id) { it.copy(shared = true) }
        DriveShareLink(
            token = response.str("token").orEmpty(),
            url = response.str("url").orEmpty(),
            name = response.str("name").orEmpty(),
            size = response.str("size")?.toLongOrNull() ?: 0L,
        )
    }

    data class DriveShareLink(val token: String, val url: String, val name: String, val size: Long)

    suspend fun uploadFile(
        name: String,
        dataUrl: String,
        parentId: String?,
        source: String = "drive",
        onProgress: ((Float) -> Unit)? = null,
    ): ApiResult<Unit> =
        runApiSuspend {
            val response = api.uploadFile(name, dataUrl, parentId, source, onProgress)
            if (source == "drive") {
                (response as? JsonObject)?.obj("item")?.let { workspace.applyDriveItem(BootstrapParser.parseDriveItem(it)) }
                workspace.refreshSoon()
            }
            Unit
        }

    /**
     * 云盘/聊天超大文件上传（无大小限制）：按 ContentResolver 流式读取分片，逐片直传服务端并转到腾讯云 COS 分片，
     * 不在手机内存里缓存整个文件，也不占用业务服务器磁盘；每片失败自动查询服务端进度并断点续传。
     */
    suspend fun uploadFileFromUri(
        context: android.content.Context,
        uri: android.net.Uri,
        parentId: String? = null,
        source: String = "drive",
        onProgress: ((Float) -> Unit)? = null,
    ): ApiResult<Unit> = runApiSuspend {
        val resolver = context.contentResolver
        var displayName: String? = null
        var declaredSize = -1L
        runCatching {
            resolver.query(
                uri,
                arrayOf(android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val ni = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (ni >= 0 && !cursor.isNull(ni)) displayName = cursor.getString(ni)
                    val si = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if (si >= 0 && !cursor.isNull(si)) declaredSize = cursor.getLong(si)
                }
            }
        }
        val name = displayName?.takeIf { it.isNotBlank() } ?: "file-${System.currentTimeMillis()}"
        val mime = runCatching { resolver.getType(uri) }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: "application/octet-stream"
        if (declaredSize <= 0L) {
            declaredSize = runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            }.getOrDefault(-1L)
        }
        if (declaredSize <= 0L) {
            // 极少数文件管理器不返回大小：流式数一遍（不缓存内容），保证服务端能拿到准确总长度
            declaredSize = runCatching {
                resolver.openInputStream(uri)?.use { stream ->
                    var total = 0L
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = stream.read(buffer)
                        if (n < 0) break
                        total += n
                    }
                    total
                } ?: -1L
            }.getOrDefault(-1L)
        }
        val initObj = api.uploadInit(
            name = name,
            size = declaredSize,
            mime = mime,
            source = source,
            chunkSize = 4 * 1024 * 1024,
            parentId = if (source == "drive") parentId else null,
            visibility = if (source == "drive") "enterprise" else null,
        ) as? JsonObject
        val upload = initObj?.obj("upload")
        val uploadId = upload?.str("id").orEmpty()
        val size = (upload?.get("size") as? JsonPrimitive)?.content?.toLongOrNull() ?: declaredSize
        if (uploadId.isBlank() || size <= 0L || upload == null) {
            throw org.wepo2021.office.core.net.ApiException(
                org.wepo2021.office.core.net.ApiErrors.map(400, message = "无法创建上传任务或无法读取文件大小"),
            )
        }
        val serverChunk = ((upload["chunkSize"] as? JsonPrimitive)?.content?.toIntOrNull()
            ?: (4 * 1024 * 1024)).coerceIn(256 * 1024, 16 * 1024 * 1024)

        fun skipFully(input: java.io.InputStream, count: Long) {
            var left = count
            val skipBuf = ByteArray(64 * 1024)
            while (left > 0) {
                val want = minOf(left, skipBuf.size.toLong()).toInt()
                val n = input.read(skipBuf, 0, want)
                if (n < 0) break
                left -= n
            }
        }

        var received = ((upload?.get("received") as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L)
            .coerceIn(0L, size)
        var input: java.io.InputStream? = null
        var failures = 0
        try {
            while (received < size) {
                if (input == null) {
                    val stream = resolver.openInputStream(uri)
                        ?: throw org.wepo2021.office.core.net.ApiException(
                            org.wepo2021.office.core.net.ApiErrors.map(400, message = "无法打开文件"),
                        )
                    if (received > 0) skipFully(stream, received)
                    input = stream
                }
                val want = minOf(serverChunk.toLong(), size - received).toInt()
                val buf = ByteArray(want)
                var read = 0
                while (read < want) {
                    val n = input.read(buf, read, want - read)
                    if (n < 0) break
                    read += n
                }
                if (read <= 0) {
                    throw org.wepo2021.office.core.net.ApiException(
                        org.wepo2021.office.core.net.ApiErrors.map(400, message = "读取文件提前结束，请重试"),
                    )
                }
                val chunk = if (read == want) buf else buf.copyOf(read)
                try {
                    val resp = api.uploadPart(uploadId, received, chunk) as? JsonObject
                    val serverReceived = (resp?.obj("upload")?.get("received") as? JsonPrimitive)?.content?.toLongOrNull()
                    val expected = minOf(size, received + chunk.size)
                    val next = serverReceived?.takeIf { it > received && it <= size } ?: expected
                    received = next.coerceAtLeast(received + 1).coerceAtMost(size)
                    failures = 0
                    onProgress?.invoke((received.toFloat() / size.toFloat()).coerceIn(0f, 1f))
                    if (received >= size) { runCatching { input?.close() }; input = null }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failures += 1
                    if (failures > 6) throw e
                    kotlinx.coroutines.delay(800L * failures)
                    runCatching { input?.close() }
                    input = null
                    val statusObj = runCatching { api.uploadStatus(uploadId) as? JsonObject }.getOrNull()
                    val serverReceived = (statusObj?.obj("upload")?.get("received") as? JsonPrimitive)
                        ?.content?.toLongOrNull()
                    if (serverReceived != null && serverReceived > received) {
                        received = minOf(serverReceived, size)
                    }
                }
            }
        } finally {
            runCatching { input?.close() }
        }
        var lastError: Exception? = null
        for (attempt in 0 until 5) {
            try {
                val done = api.uploadComplete(uploadId) as? JsonObject
                val item = done?.obj("item")
                    ?: throw org.wepo2021.office.core.net.ApiException(
                        org.wepo2021.office.core.net.ApiErrors.map(400, message = "上传完成返回异常"),
                    )
                onProgress?.invoke(1f)
                if (source == "drive") {
                    workspace.applyDriveItem(BootstrapParser.parseDriveItem(item))
                    workspace.refreshSoon()
                }
                return@runApiSuspend Unit
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val apiError = (e as? org.wepo2021.office.core.net.ApiException)?.error
                val canRetry = attempt < 4 && (apiError == null || apiError.retryable || apiError.httpStatus == 409)
                if (!canRetry) throw e
                kotlinx.coroutines.delay(900L * (attempt + 1))
            }
        }
        throw lastError ?: org.wepo2021.office.core.net.ApiException(
            org.wepo2021.office.core.net.ApiErrors.map(400, message = "上传失败"),
        )
    }

    // ---- 会议 ----

    suspend fun createMeeting(
        title: String,
        startIso: String,
        durationMinutes: Int,
        participants: List<String>,
        password: String?,
        visibility: String,
    ): ApiResult<String?> = runApiSuspend {
        val response = api.createMeeting(
            buildJsonObject {
                put("title", title)
                put("start", startIso)
                put("duration", durationMinutes)
                put("visibility", visibility)
                if (!password.isNullOrBlank()) put("password", password)
                if (participants.isNotEmpty()) {
                    put("participants", JsonArray(participants.map { JsonPrimitive(it) }))
                }
            },
        ) as? JsonObject
        val meetingObj = response?.get("meeting") as? JsonObject
        meetingObj?.let { workspace.applyMeeting(BootstrapParser.parseMeeting(it, names())) }
        workspace.refreshSoon()
        meetingObj?.str("id")
    }

    suspend fun joinMeetingById(id: String): ApiResult<Unit> = runApiSuspend {
        val response = api.joinMeeting(id)
        (response as? JsonObject)?.obj("meeting")?.let { workspace.applyMeeting(BootstrapParser.parseMeeting(it, names())) }
        workspace.refreshSoon()
        Unit
    }

    suspend fun findByRoomCode(code: String): ApiResult<JsonObject?> = runApiSuspend {
        val response = api.meetingByCode(code.trim().uppercase()) as? JsonObject
        response?.get("meeting") as? JsonObject
    }

    suspend fun meetingChat(id: String): ApiResult<JsonArray> = runApiSuspend {
        val response = api.meetingChat(id) as? JsonObject
        (response?.get("chat") as? JsonArray) ?: JsonArray(emptyList())
    }

    suspend fun sendMeetingChat(id: String, content: String): ApiResult<Unit> = runApiSuspend {
        api.sendMeetingChat(id, content)
        Unit
    }

    suspend fun endMeeting(id: String): ApiResult<Unit> = runApiSuspend {
        val response = api.endMeeting(id)
        val meetingObj = (response as? JsonObject)?.obj("meeting")
        if (meetingObj != null) {
            workspace.applyMeeting(BootstrapParser.parseMeeting(meetingObj, names()))
        } else {
            workspace.bootstrap.value.meetings.firstOrNull { it.id == id }?.let { m ->
                workspace.applyMeeting(m.copy(status = "ended"))
            }
        }
        workspace.refreshSoon()
        Unit
    }
}

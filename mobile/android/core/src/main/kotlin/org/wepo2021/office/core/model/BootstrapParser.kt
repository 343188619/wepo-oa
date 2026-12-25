package org.wepo2021.office.core.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.wepo2021.office.core.net.arr
import org.wepo2021.office.core.net.bool
import org.wepo2021.office.core.net.epochMillis
import org.wepo2021.office.core.net.int
import org.wepo2021.office.core.net.long
import org.wepo2021.office.core.net.obj
import org.wepo2021.office.core.net.str
import org.wepo2021.office.core.net.stringList

/**
 * /api/bootstrap 解析。字段以服务端 index.js（1636-1674）为准：
 * pinned/muted 是用户 id 数组、未读在 unreadCounts、考勤是记录数组、消息是扁平数组。
 */
object BootstrapParser {

    fun parse(element: JsonElement): WeBootstrap {
        val root = (element as? JsonObject)?.let { it.obj("data") ?: it } ?: return WeBootstrap.Empty
        // 部门表要先解析：服务端用户只有 deptId，名称需按部门 id 回填，否则所有页面部门都是空的
        val departments = root.arr("departments", "depts").mapNotNull { (it as? JsonObject)?.let(::department) }
        val deptNames = departments.mapNotNull { dept ->
            dept.id.takeIf { it.isNotBlank() }?.let { it to dept.name }
        }.toMap()
        val me = root.obj("me")?.let(WeUser::from)?.let { WeUser.resolveDepartments(it, deptNames) }
        val meId = me?.id.orEmpty()
        val users = root.arr("users")
            .mapNotNull { (it as? JsonObject)?.let(WeUser::from) }
            .map { WeUser.resolveDepartments(it, deptNames) }
            // 只有 me 的 raw 会被会话存储复用；其余成员的原始 JSON 不再常驻内存，避免全量用户表放大堆占用
            .map { it.copy(raw = JsonObject(emptyMap())) }
        val nameById = users.associate { it.id to it.name }.toMutableMap()
        me?.let { nameById[it.id] = it.name }

        // 未读：{ conversationId: count }
        val unreadMap = root.obj("unreadCounts")?.let { counts ->
            counts.keys.associateWith { key -> (counts[key] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() ?: 0 }
        }.orEmpty()

        // 消息：扁平数组，按会话分组；同时推导会话的最后一条
        val messages = mutableMapOf<String, MutableList<WeMessage>>()
        root.arr("messages").forEach { item ->
            val o = item as? JsonObject ?: return@forEach
            val cid = o.str("conversationId") ?: return@forEach
            messages.getOrPut(cid) { mutableListOf() }.add(WeMessage.from(o, cid))
        }
        messages.values.forEach { list -> list.sortBy { it.createdAt } }

        val conversations = root.arr("conversations")
            .mapNotNull { (it as? JsonObject)?.let { o -> WeConversation.from(o, meId, unreadMap[o.str("id")] ?: 0) } }
            .map { conv ->
                val last = messages[conv.id]?.lastOrNull()
                // 会话本身不带头像；单聊用对方资料里的头像，与通讯录保持一致
                val avatar = conv.avatarUrl ?: conv.peerId?.let { id -> users.firstOrNull { it.id == id }?.avatarUrl }
                if (last == null) {
                    conv.copy(avatarUrl = avatar)
                } else {
                    conv.copy(
                        avatarUrl = avatar,
                        lastMessagePreview = last.safePreview,
                        lastMessageAt = last.createdAt,
                    )
                }
            }
            .sortedWith(compareByDescending<WeConversation> { it.pinned }.thenByDescending { it.lastMessageAt })
            .pinAiFourth()

        val friends = root.arr("friends").mapNotNull { (it as? JsonObject)?.let { o ->
            if (o.str("id") == null && o.obj("user") != null) WeUser.from(o.obj("user")!!) else WeUser.from(o)
        } }.map { WeUser.resolveDepartments(it, deptNames) }
            .map { it.copy(raw = JsonObject(emptyMap())) }
        val friendRequests = root.arr("friendRequests", "friend_requests")
            .mapNotNull { (it as? JsonObject)?.let { o -> friendRequest(o, meId) } }
        val approvals = root.arr("approvals")
            .mapNotNull { (it as? JsonObject)?.let { o -> approval(o, meId, nameById) } }
        val announcements = root.arr("announcements")
            .mapNotNull { (it as? JsonObject)?.let { o -> announcement(o, meId, nameById) } }
        val todos = root.arr("todos").mapNotNull { (it as? JsonObject)?.let(::todo) }
        val events = root.arr("events").mapNotNull { (it as? JsonObject)?.let(::event) }
        val meetings = root.arr("meetings").mapNotNull { (it as? JsonObject)?.let { o -> meeting(o, nameById) } }
        val drive = root.arr("drive").mapNotNull { (it as? JsonObject)?.let(::driveItem) }
        val notifications = root.arr("notifications").mapNotNull { (it as? JsonObject)?.let(::notification) }
        val attendance = root.arr("attendance", "attendanceRecords").mapNotNull { (it as? JsonObject)?.let(::attendance) }
        val moments = root.arr("moments").mapNotNull { (it as? JsonObject)?.let { o -> moment(o, meId, nameById) } }
        val documents = root.arr("documents").mapNotNull { (it as? JsonObject)?.let { o -> document(o, nameById) } }

        return WeBootstrap(
            tenant = root.obj("tenant")?.let {
                WeTenant(
                    name = it.str("name").orEmpty().ifBlank { "维科办公" },
                    short = it.str("short").orEmpty().ifBlank { "WEPO" },
                    slogan = it.str("slogan", "sub"),
                )
            },
            me = me,
            users = users,
            departments = departments,
            conversations = conversations,
            messagesByConversation = messages,
            unreadTotal = unreadMap.values.sum(),
            friends = friends,
            friendRequests = friendRequests,
            approvals = approvals,
            announcements = announcements.sortedByDescending { it.createdAt },
            todos = todos,
            events = events,
            meetings = meetings.sortedBy { it.startAt },
            drive = drive,
            notifications = notifications,
            attendance = attendance.sortedByDescending { it.date },
            moments = moments.sortedByDescending { it.createdAt },
            documents = documents.sortedByDescending { it.createdAt },
            keyDirectory = org.wepo2021.office.core.crypto.E2eKeyDirectory.parse(root),
            fullSync = root.bool("fullSync") == true,
            blockedIds = if (root.containsKey("blockedIds")) root.stringList("blockedIds") else null,
        )
    }

    private fun department(o: JsonObject) = WeDepartment(
        id = o.str("id", "_id", "deptId", "departmentId").orEmpty(),
        name = o.str("name", "title", "deptName").orEmpty().ifBlank { "未命名部门" },
        parentId = o.str("parentId", "parent", "parent_id"),
        memberCount = o.int("memberCount", "count", "member_count") ?: o.arr("members").size,
        leaderId = o.str("leaderId", "leaderUserId", "managerId"),
        leaderName = o.str("leaderName", "leader", "managerName"),
    )

    private fun friendRequest(o: JsonObject, meId: String): WeFriendRequest {
        val fromId = o.str("from") ?: o.obj("fromUser")?.str("id") ?: o.str("fromUserId").orEmpty()
        val toId = o.str("to") ?: o.obj("toUser")?.str("id") ?: o.str("toUserId").orEmpty()
        val fromName = o.obj("fromUser")?.str("name") ?: o.str("fromName").orEmpty()
        return WeFriendRequest(
            id = o.str("id").orEmpty(),
            fromUserId = fromId,
            fromName = fromName,
            toUserId = toId,
            message = o.str("message", "note").orEmpty(),
            status = o.str("status") ?: "pending",
            createdAt = o.epochMillis("createdAt") ?: 0L,
            incoming = toId == meId || (toId.isEmpty() && o.str("direction") != "outgoing"),
        )
    }

    private fun approval(o: JsonObject, meId: String, names: Map<String, String>): WeApproval {
        val steps = o.arr("steps").map { item ->
            val s = item as? JsonObject ?: JsonObject(emptyMap())
            val approverId = s.str("approverId", "userId").orEmpty()
            ApprovalStep(
                approverId = approverId,
                approverName = s.str("approverName") ?: names[approverId].orEmpty(),
                status = s.str("status") ?: "pending",
                comment = s.str("comment"),
                time = s.epochMillis("time"),
            )
        }
        val currentIndex = steps.indexOfFirst { it.status == "current" }
            .let { if (it >= 0) it else steps.indexOfFirst { it.status == "pending" } }
        val applicantId = o.str("applicantId").orEmpty()
        return WeApproval(
            id = o.str("id").orEmpty(),
            title = o.str("title", "name").orEmpty().ifBlank { "未命名审批" },
            type = o.str("type", "kind").orEmpty(),
            status = o.str("status") ?: "pending",
            applicantName = o.str("applicantName") ?: names[applicantId].orEmpty(),
            applicantId = applicantId,
            reason = o.str("reason", "summary", "content").orEmpty(),
            amount = o.str("amount"),
            createdAt = o.epochMillis("createdAt") ?: 0L,
            revision = o.int("revision") ?: 0,
            steps = steps,
            mine = applicantId == meId,
            canAct = currentIndex >= 0 && steps[currentIndex].approverId == meId && o.str("status") == "pending",
            currentStepIndex = currentIndex,
            currentStepName = o.str("currentStep"),
            raw = JsonObject(emptyMap()),
        )
    }

    private fun announcement(o: JsonObject, meId: String, names: Map<String, String>): WeAnnouncement {
        val readBy = o.stringList("readBy")
        val shownBy = o.stringList("shownBy")
        val authorId = o.str("authorId", "author").orEmpty()
        return WeAnnouncement(
            id = o.str("id").orEmpty(),
            title = o.str("title").orEmpty().ifBlank { "未命名公告" },
            content = o.str("content", "body").orEmpty(),
            authorName = o.str("authorName") ?: names[authorId].orEmpty(),
            authorId = authorId,
            scope = o.str("scope") ?: "全员",
            category = o.str("category").orEmpty(),
            createdAt = o.epochMillis("createdAt", "publishedAt") ?: 0L,
            read = readBy.contains(meId),
            shown = shownBy.contains(meId),
            pinned = o.bool("pinned") ?: false,
            showOnEntry = o.bool("showOnEntry") ?: true,
            showOnce = o.bool("showOnce") ?: true,
        )
    }

    private fun todo(o: JsonObject) = WeTodo(
        id = o.str("id").orEmpty(),
        title = o.str("title", "content").orEmpty().ifBlank { "未命名待办" },
        dueAt = o.epochMillis("due", "dueAt"),
        done = o.bool("done", "completed") ?: false,
        priority = o.str("priority") ?: "medium",
        related = o.str("related"),
    )

    private fun event(o: JsonObject) = WeEvent(
        id = o.str("id").orEmpty(),
        title = o.str("title", "name").orEmpty().ifBlank { "未命名日程" },
        startAt = o.epochMillis("start", "startAt") ?: 0L,
        endAt = o.epochMillis("end", "endAt") ?: 0L,
        location = o.str("location", "place"),
        attendees = o.stringList("attendees"),
        ownerId = o.str("ownerId"),
        type = o.str("type") ?: "日程",
    )

    private fun meeting(o: JsonObject, names: Map<String, String>) = WeMeeting(
        id = o.str("id").orEmpty(),
        title = o.str("title", "name").orEmpty().ifBlank { "未命名会议" },
        roomCode = o.str("roomCode", "roomNo").orEmpty(),
        startAt = o.epochMillis("start", "startAt") ?: 0L,
        durationMinutes = o.int("duration") ?: 30,
        hostId = o.str("hostId").orEmpty(),
        hostName = names[o.str("hostId")].orEmpty(),
        status = o.str("status") ?: "upcoming",
        kind = o.str("kind") ?: "meeting",
        visibility = o.str("visibility") ?: "public",
        hasPassword = o.bool("hasPassword") ?: false,
        participants = o.stringList("participants"),
        chatCount = o.arr("chat").size,
        notes = o.str("notes").orEmpty(),
    )

    private fun driveItem(o: JsonObject) = WeDriveItem(
        id = o.str("id").orEmpty(),
        name = o.str("name", "filename").orEmpty().ifBlank { "未命名文件" },
        isFolder = (o.str("type")?.equals("folder", true) == true) || (o.bool("isFolder") ?: false),
        size = o.long("size") ?: 0L,
        updatedAt = o.epochMillis("updatedAt", "createdAt", "modifiedAt") ?: 0L,
        mime = o.str("mime", "mimeType"),
        parentId = o.str("parentId"),
        ownerId = o.str("ownerId"),
        visibility = o.str("visibility") ?: "private",
        savedToDrive = o.bool("savedToDrive") ?: true,
    )

    private fun notification(o: JsonObject) = WeNotification(
        id = o.str("id").orEmpty(),
        type = o.str("type") ?: "system",
        title = o.str("title").orEmpty().ifBlank { "通知" },
        body = o.str("body", "content").orEmpty(),
        createdAt = o.epochMillis("createdAt") ?: 0L,
        read = o.bool("read", "isRead") ?: false,
        link = o.str("link"),
    )

    private fun attendance(o: JsonObject) = WeAttendanceRecord(
        id = o.str("id").orEmpty(),
        date = o.str("date").orEmpty(),
        clockIn = o.str("clockIn"),
        clockOut = o.str("clockOut"),
        status = o.str("status") ?: "正常",
        location = o.str("location"),
        method = o.str("method"),
    )

    private fun moment(o: JsonObject, meId: String, names: Map<String, String>): WeMoment {
        val authorId = o.str("authorId").orEmpty()
        val comments = o.arr("comments").mapNotNull { it as? JsonObject }.map { c ->
            val userId = c.str("userId").orEmpty()
            WeMomentComment(
                id = c.str("id").orEmpty(),
                userId = userId,
                userName = names[userId].orEmpty(),
                content = c.str("content").orEmpty(),
                createdAt = c.epochMillis("createdAt") ?: 0L,
            )
        }
        return WeMoment(
            id = o.str("id").orEmpty(),
            authorId = authorId,
            authorName = names[authorId].orEmpty(),
            content = o.str("content").orEmpty(),
            images = o.stringList("images"),
            visibility = o.str("visibility") ?: "全员可见",
            createdAt = o.epochMillis("createdAt") ?: 0L,
            likes = o.stringList("likes"),
            comments = comments.sortedBy { it.createdAt },
            mine = authorId == meId,
        )
    }

    private fun document(o: JsonObject, names: Map<String, String>): WeDocument {
        val authorId = o.str("authorId").orEmpty()
        val steps = o.arr("steps").mapNotNull { it as? JsonObject }.map { s ->
            val userId = s.str("userId")
            WeDocumentStep(
                name = s.str("name").orEmpty(),
                userId = userId,
                userName = names[userId].orEmpty(),
                status = s.str("status") ?: "waiting",
                comment = s.str("comment").orEmpty(),
                time = s.epochMillis("time"),
            )
        }
        return WeDocument(
            id = o.str("id").orEmpty(),
            title = o.str("title").orEmpty().ifBlank { "未命名公文" },
            docNo = o.str("docNo").orEmpty(),
            type = o.str("type") ?: "发文",
            secrecy = o.str("secrecy") ?: "内部",
            status = o.str("status") ?: "待处理",
            authorId = authorId,
            authorName = names[authorId].orEmpty(),
            content = o.str("content").orEmpty(),
            createdAt = o.epochMillis("createdAt") ?: 0L,
            steps = steps,
            attachments = o.stringList("attachments"),
            signature = o.str("signature"),
        )
    }

    @Suppress("unused")
    private fun emptyArray() = JsonArray(emptyList())

    /** 以下单条对象解析供写操作成功后立即本地刷新界面使用（与 bootstrap 解析完全一致）。 */
    fun parseApproval(o: JsonObject, meId: String, names: Map<String, String>): WeApproval = approval(o, meId, names)

    fun parseAnnouncement(o: JsonObject, meId: String, names: Map<String, String>): WeAnnouncement =
        announcement(o, meId, names)

    fun parseTodo(o: JsonObject): WeTodo = todo(o)

    fun parseEvent(o: JsonObject): WeEvent = event(o)

    fun parseMeeting(o: JsonObject, names: Map<String, String>): WeMeeting = meeting(o, names)

    fun parseDriveItem(o: JsonObject): WeDriveItem = driveItem(o)

    fun parseNotification(o: JsonObject): WeNotification = notification(o)

    fun parseAttendance(o: JsonObject): WeAttendanceRecord = attendance(o)

    fun parseMoment(o: JsonObject, meId: String, names: Map<String, String>): WeMoment = moment(o, meId, names)

    fun parseDocument(o: JsonObject, names: Map<String, String>): WeDocument = document(o, names)

    fun parseFriendRequest(o: JsonObject, meId: String): WeFriendRequest = friendRequest(o, meId)
}

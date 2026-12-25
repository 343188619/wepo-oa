package org.wepo2021.office.core.model

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.wepo2021.office.core.net.arr
import org.wepo2021.office.core.net.bool
import org.wepo2021.office.core.net.epochMillis
import org.wepo2021.office.core.net.int
import org.wepo2021.office.core.net.long
import org.wepo2021.office.core.net.obj
import org.wepo2021.office.core.net.str
import org.wepo2021.office.core.net.stringList

data class WeUser(
    val id: String,
    val name: String,
    val avatarUrl: String? = null,
    val coverUrl: String? = null,
    val title: String? = null,
    val role: String = "user",
    val deptId: String? = null,
    val deptName: String? = null,
    val phone: String? = null,
    val email: String? = null,
    val gender: String? = null,
    val employeeNo: String? = null,
    val birthDate: String? = null,
    val joinDate: String? = null,
    /** 合同到期日（yyyy-MM-dd），人事异动「合同续签」通过后由服务端写入。 */
    val contractEnd: String? = null,
    /** formal / probation 等用工类型。 */
    val employmentType: String? = null,
    val leftAt: String? = null,
    val status: String = "active",
    val freezeReason: String? = null,
    val freezeDept: String? = null,
    val frozenUntil: Long? = null,
    val online: Boolean = false,
    /** 全球加速入口是否开启：默认关闭，由管理员后台按成员开启，开启后才显示底部加速按钮与入口。 */
    val accelEnabled: Boolean = false,
    val verified: Boolean = false,
    val settings: JsonObject? = null,
    val storageQuota: Long? = null,
    val storageUsed: Long? = null,
    val raw: JsonObject = JsonObject(emptyMap()),
) {
    val isFrozen: Boolean get() = status.equals("frozen", true)
    /** 内置 AI 助手账号（role=bot）。 */
    val isAi: Boolean get() = role.equals("bot", true)
    /** 兼容旧逻辑：管理员与高管都视为平台管理层。 */
    val isAdmin: Boolean get() = role.equals("admin", true) || role.equals("exec", true)
    /** 仅系统管理员可执行成员、部门、注册链接等敏感管理操作。 */
    val isSuperAdmin: Boolean get() = role.equals("admin", true)
    val isExecutive: Boolean get() = role.equals("exec", true)
    val isManagerRole: Boolean get() = role.equals("manager", true)
    /** 管理后台访问权：管理员与高管。 */
    val canViewAdminConsole: Boolean get() = isAdmin
    /** 组织与成员管理权：仅管理员。 */
    val canManageOrganization: Boolean get() = isSuperAdmin
    /** 人事管理权：管理员、高管，或职位/部门属于人事线。 */
    val canManageHr: Boolean
        get() = isAdmin || (title ?: "").let { it.contains("人事") || it.contains("人力资源") || it.contains("HR", true) } ||
            (deptName ?: "").let { it.contains("人事") || it.contains("人力资源") }
    /** 角色中文名。 */
    val roleLabelZh: String
        get() = when {
            isSuperAdmin -> "管理员"
            isExecutive -> "高管"
            isManagerRole -> "管理者"
            role.equals("bot", true) -> "机器人"
            else -> "员工"
        }
    val roleLabelEn: String
        get() = when {
            isSuperAdmin -> "Administrator"
            isExecutive -> "Executive"
            isManagerRole -> "Manager"
            role.equals("bot", true) -> "Bot"
            else -> "Employee"
        }
    val initial: String get() = name.trim().takeLast(2).take(1).ifBlank { "·" }
    /** 服务端已按「本人 / 管理员 / 隐私设置」决定是否脱敏，这里不再二次打码。 */
    val safePhone: String get() = phone.orEmpty()
    /** 隐私设置：是否向其他成员展示完整手机号。 */
    val phoneVisible: Boolean
        get() = (settings?.get("phoneVisible") as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false

    companion object {
        fun from(obj: JsonObject): WeUser {
            val statusRaw = obj.str("status", "state") ?: "active"
            return WeUser(
                id = obj.str("id", "userId", "_id").orEmpty(),
                name = obj.str("name", "nickname", "displayName").orEmpty().ifBlank { "未命名成员" },
                avatarUrl = obj.str("avatarUrl", "avatar"),
                coverUrl = obj.str("coverUrl", "cover"),
                title = obj.str("title", "position", "jobTitle"),
                role = obj.str("role") ?: "user",
                deptId = obj.str("deptId", "departmentId", "dept_id", "department_id"),
                deptName = obj.str("deptName", "departmentName", "dept_name", "department_name"),
                phone = obj.str("phone"),
                email = obj.str("email"),
                gender = obj.str("gender"),
                employeeNo = obj.str("employeeNo"),
                birthDate = obj.str("birthDate"),
                joinDate = obj.str("joinDate"),
                contractEnd = obj.str("contractEnd"),
                employmentType = obj.str("employmentType"),
                leftAt = obj.str("leftAt"),
                status = statusRaw,
                freezeReason = obj.str("freezeReason"),
                freezeDept = obj.str("freezeDept", "freezeDepartment"),
                frozenUntil = obj.epochMillis("frozenUntil"),
                online = obj.bool("online") ?: false,
                accelEnabled = obj.bool("accelEnabled") ?: false,
                verified = obj.bool("verified") ?: false,
                settings = obj.obj("settings"),
                storageQuota = obj.long("storageQuota"),
                storageUsed = obj.long("storageUsed"),
                raw = obj,
            )
        }

        fun maskPhone(phone: String?): String {
            if (phone.isNullOrBlank()) return ""
            return if (phone.length >= 11) phone.substring(0, 3) + "****" + phone.takeLast(4) else phone
        }

        /**
         * 服务端用户对象只带 deptId，部门名在 departments 数组里（Web 端同样按 id 查表）。
         * 用「部门 id → 部门名」映射回填 deptName，避免各页面部门显示为空。
         */
        fun resolveDepartments(user: WeUser, deptNames: Map<String, String>): WeUser {
            if (!user.deptName.isNullOrBlank()) return user
            val id = user.deptId?.takeIf { it.isNotBlank() } ?: return user
            val name = deptNames[id]?.takeIf { it.isNotBlank() } ?: return user
            return user.copy(deptName = name)
        }
    }
}

data class WeTenant(val name: String, val short: String, val slogan: String? = null)

data class WeDepartment(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val memberCount: Int = 0,
    val leaderId: String? = null,
    val leaderName: String? = null,
)

data class WeConversation(
    val id: String,
    val name: String,
    val isGroup: Boolean,
    val isSystem: Boolean = false,
    val avatarUrl: String? = null,
    val lastMessagePreview: String = "",
    val lastMessageAt: Long = 0L,
    val unread: Int = 0,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val memberCount: Int = 0,
    val memberIds: List<String> = emptyList(),
    val peerId: String? = null,
    val ownerId: String? = null,
    val adminIds: List<String> = emptyList(),
    val announcement: String? = null,
    val description: String? = null,
    val allHands: Boolean = false,
    val departmentId: String? = null,
    val e2e: org.wepo2021.office.core.crypto.ConversationE2e? = null,
    /** 内置 AI 助手会话：标注为 AI、不可删除、固定显示在消息列表第 4 位。 */
    val ai: Boolean = false,
    /** 已开启「对方水印与禁止截图」的成员 id：存在其他成员时，当前成员聊天页铺水印并禁止截图。 */
    val watermarkBy: List<String> = emptyList(),
    /** 已开启端到端加密的成员 id：单聊需双方都在列表内才生效；群聊由群主/管理员开启（非空即开启）。 */
    val e2eEnabledBy: List<String> = emptyList(),
) {
    val isAi: Boolean get() = ai || peerId == "bot"
    /** 全员群/部门群属于组织群，按 Web 端策略只做传输加密，不启用端到端加密。 */
    val isOrganizationGroup: Boolean get() = isGroup && (allHands || !departmentId.isNullOrBlank())

    /** 当前成员是否已为本会话开启端到端加密（单聊只看自己是否打开；群聊看群是否已开启）。 */
    fun e2eOptedIn(meId: String): Boolean =
        if (isGroup) e2eEnabledBy.isNotEmpty() else e2eEnabledBy.contains(meId)

    /** 本会话当前是否真正启用端到端加密：默认关闭；单聊需双方都开启；群聊由群主/管理员开启。 */
    fun e2eActiveFor(meId: String): Boolean {
        if (isSystem || isAi || isOrganizationGroup) return false
        if (!isGroup) {
            val members = memberIds.filter { it.isNotBlank() && it != "bot" }
            if (members.size < 2) return false
            val set = e2eEnabledBy.toSet()
            return members.all { it in set }
        }
        return e2eEnabledBy.isNotEmpty()
    }

    /** 群主、群管理员或平台管理员都能管理群（与 Web 端 canManageGroup 对齐）。 */
    fun canManage(meId: String, isPlatformAdmin: Boolean): Boolean =
        isGroup && (isPlatformAdmin || ownerId == meId || adminIds.contains(meId))

    companion object
}

/** AI 助手会话永久固定在消息列表第 4 位（其余会话保持原有顺序）。 */
fun List<WeConversation>.pinAiFourth(): List<WeConversation> {
    val ai = firstOrNull { it.isAi } ?: return this
    val others = filterNot { it.isAi }
    val result = others.toMutableList()
    val index = if (result.size >= 3) 3 else result.size
    result.add(index, ai)
    return result
}


enum class MessageState { Sending, Sent, Failed, Recalled }

data class WeMessage(
    val id: String,
    val clientId: String? = null,
    val conversationId: String,
    val senderId: String,
    val senderName: String = "",
    val type: String = "text",
    val content: String = "",
    val createdAt: Long = 0L,
    val state: MessageState = MessageState.Sent,
    val recalled: Boolean = false,
    val favorite: Boolean = false,
    /** 已读回执：服务端按查看者隐私设置裁剪后的 readBy / readCount / recipientCount / isRead。 */
    val readBy: List<String> = emptyList(),
    val readCount: Int = 0,
    val recipientCount: Int = 0,
    val isRead: Boolean = false,
    val replyToId: String? = null,
    val replyPreview: String? = null,
    val mentions: List<String> = emptyList(),
    val mentionAll: Boolean = false,
    val meta: JsonObject? = null,
    val e2eEncrypted: Boolean = false,
    /** direct / group，对应服务端 message.e2e。 */
    val e2e: String? = null,
    val iv: String? = null,
    val keyEnvelopes: Map<String, Map<String, org.wepo2021.office.core.crypto.E2eEnvelope>> = emptyMap(),
    /** 本机解密出的明文；null 且 e2eEncrypted 表示尚未解开。 */
    val plaintext: String? = null,
    /** 解密失败（缺少信封或密钥不匹配）。 */
    val e2eFailed: Boolean = false,
    val raw: JsonObject? = null,
    val mediaUrl: String? = null,
    val fileName: String? = null,
    val duration: Int? = null,
    val localPath: String? = null,
    /** 语音消息转文字结果（服务端 ASR 识别后缓存并随消息/WS 下发）。 */
    val transcript: String? = null,
    /** 阅后即焚消息：仅文本；接收方一次性查看后销毁，双方均不可再查看内容。 */
    val burnAfterRead: Boolean = false,
    val burned: Boolean = false,
) {
    /** 会话列表/通知里安全可展示的文本，绝不再泄漏 base64 密文。 */
    val safePreview: String
        get() = when {
            recalled -> "[消息已撤回]"
            burnAfterRead -> if (burned) "[阅后即焚消息已销毁]" else "[阅后即焚消息]"
            !e2eEncrypted -> when (type) {
                "image" -> "[图片]"
                "file" -> "[文件]"
                "voice" -> "[语音]"
                "video" -> "[视频]"
                "card" -> cardPreview
                else -> content
            }
            plaintext != null -> if (type == "card") cardPreview else plaintext
            e2eFailed -> "[加密消息]"
            else -> "[加密消息]"
        }

    /** 引用/回复预览文本：图片、文件、卡片等按类型给出可读摘要，不显示空白或 base64 密文。 */
    val quotePreview: String
        get() = when {
            recalled -> "[消息已撤回]"
            burnAfterRead -> if (burned) "[阅后即焚消息已销毁]" else "[阅后即焚消息]"
            type == "image" -> "[图片]"
            type == "video" -> "[视频]"
            type == "voice" -> "[语音]"
            type == "file" -> "[文件]" + (fileName?.takeIf { it.isNotBlank() }?.let { " $it" } ?: "")
            type == "card" -> cardPreview
            plaintext != null -> plaintext
            e2eEncrypted -> "[加密消息]"
            else -> content.ifBlank { "[消息]" }
        }

    /** 卡片消息在会话列表/通知里的摘要：链接卡片显示 [链接] 标题，聊天记录显示 [标题]。 */
    val cardPreview: String
        get() = if (meta?.str("cardType") == "link") {
            "[链接] " + (meta?.str("title")?.takeIf { it.isNotBlank() } ?: meta?.str("host") ?: "网页")
        } else {
            "[" + (meta?.str("title") ?: "聊天记录") + "]"
        }

    companion object
}


data class WeAnnouncement(
    val id: String,
    val title: String,
    val content: String = "",
    val authorName: String = "",
    val authorId: String = "",
    val scope: String = "全员",
    val category: String = "",
    val createdAt: Long = 0L,
    val read: Boolean = false,
    val shown: Boolean = false,
    val pinned: Boolean = false,
    val showOnEntry: Boolean = true,
    val showOnce: Boolean = true,
)

data class ApprovalStep(
    val approverId: String,
    val approverName: String = "",
    val status: String = "pending",
    val comment: String? = null,
    val time: Long? = null,
)

data class WeApproval(
    val id: String,
    val title: String,
    val type: String = "",
    val status: String = "pending",
    val applicantName: String = "",
    val applicantId: String = "",
    val reason: String = "",
    val amount: String? = null,
    val createdAt: Long = 0L,
    val revision: Int = 0,
    val steps: List<ApprovalStep> = emptyList(),
    val mine: Boolean = false,
    val canAct: Boolean = false,
    val currentStepIndex: Int = -1,
    val currentStepName: String? = null,
    val raw: JsonObject = JsonObject(emptyMap()),
)

data class WeTodo(
    val id: String,
    val title: String,
    val dueAt: Long? = null,
    val done: Boolean = false,
    val priority: String = "medium",
    val related: String? = null,
)

data class WeEvent(
    val id: String,
    val title: String,
    val startAt: Long = 0L,
    val endAt: Long = 0L,
    val location: String? = null,
    val attendees: List<String> = emptyList(),
    val ownerId: String? = null,
    val type: String = "日程",
)

data class WeMeeting(
    val id: String,
    val title: String,
    val roomCode: String = "",
    val startAt: Long = 0L,
    val durationMinutes: Int = 30,
    val hostId: String = "",
    val hostName: String = "",
    val status: String = "upcoming",
    val kind: String = "meeting",
    val visibility: String = "public",
    val hasPassword: Boolean = false,
    val participants: List<String> = emptyList(),
    val chatCount: Int = 0,
    val notes: String = "",
) {
    val endAt: Long get() = startAt + durationMinutes * 60_000L
    val isEnded: Boolean get() = status == "ended"
}

data class WeDriveItem(
    val id: String,
    val name: String,
    val isFolder: Boolean,
    val size: Long = 0L,
    val updatedAt: Long = 0L,
    val mime: String? = null,
    val parentId: String? = null,
    val ownerId: String? = null,
    val visibility: String = "private",
    val savedToDrive: Boolean = true,
    val shared: Boolean = false,
)

data class WeNotification(
    val id: String,
    val type: String,
    val title: String,
    val body: String = "",
    val createdAt: Long = 0L,
    val read: Boolean = false,
    val link: String? = null,
)

data class WeFriendRequest(
    val id: String,
    val fromUserId: String,
    val fromName: String,
    val toUserId: String = "",
    val message: String = "",
    val status: String = "pending",
    val createdAt: Long = 0L,
    val incoming: Boolean = true,
)

data class WeAttendanceRecord(
    val id: String,
    val date: String,
    val clockIn: String? = null,
    val clockOut: String? = null,
    val status: String = "正常",
    val location: String? = null,
    val method: String? = null,
) {
    val late: Boolean get() = status.contains("迟到")
    val isField: Boolean get() = method == "外勤" || (location?.startsWith("外勤") == true)
}

data class WeMomentComment(
    val id: String,
    val userId: String,
    val userName: String = "",
    val content: String = "",
    val createdAt: Long = 0L,
)

/** 企业朋友圈动态；图片是 /api/files/xxx 形式的相对路径。 */
data class WeMoment(
    val id: String,
    val authorId: String,
    val authorName: String = "",
    val content: String = "",
    val images: List<String> = emptyList(),
    val visibility: String = "全员可见",
    val createdAt: Long = 0L,
    val likes: List<String> = emptyList(),
    val comments: List<WeMomentComment> = emptyList(),
    val mine: Boolean = false,
)

data class WeDocumentStep(
    val name: String,
    val userId: String? = null,
    val userName: String = "",
    val status: String = "waiting",
    val comment: String = "",
    val time: Long? = null,
)

/** 公文流转：发文/收文/签报与流转步骤。 */
data class WeDocument(
    val id: String,
    val title: String,
    val docNo: String = "",
    val type: String = "发文",
    val secrecy: String = "内部",
    val status: String = "待处理",
    val authorId: String = "",
    val authorName: String = "",
    val content: String = "",
    val createdAt: Long = 0L,
    val steps: List<WeDocumentStep> = emptyList(),
    val attachments: List<String> = emptyList(),
    /** 签发节点的 PNG data URL 手写签名。 */
    val signature: String? = null,
)

/** bootstrap 全量工作区的解析结果。 */
data class WeBootstrap(
    val tenant: WeTenant?,
    val me: WeUser?,
    val users: List<WeUser>,
    val departments: List<WeDepartment>,
    val conversations: List<WeConversation>,
    val messagesByConversation: Map<String, List<WeMessage>>,
    val unreadTotal: Int,
    val friends: List<WeUser>,
    val friendRequests: List<WeFriendRequest>,
    val approvals: List<WeApproval>,
    val announcements: List<WeAnnouncement>,
    val todos: List<WeTodo>,
    val events: List<WeEvent>,
    val meetings: List<WeMeeting>,
    val drive: List<WeDriveItem>,
    val notifications: List<WeNotification>,
    val attendance: List<WeAttendanceRecord>,
    val moments: List<WeMoment> = emptyList(),
    val documents: List<WeDocument> = emptyList(),
    val keyDirectory: org.wepo2021.office.core.crypto.E2eKeyDirectory,
    /** 服务端本次返回的是否为全量历史（首次全量同步标记用），不再持有整棵原始 JSON 树。 */
    val fullSync: Boolean = false,
    /** 服务端黑名单用户 id；旧服务端没有该字段时为 null，保留本地黑名单。 */
    val blockedIds: List<String>? = null,
) {
    /**
     * 今日考勤：以服务端记录日期为准。设备与服务端时区不一致时（相差一天），
     * 只要最新记录在设备日期的 ±1 天内也算今天，避免「刚打完卡今日卡还是空的」。
     */
    val todayAttendance: WeAttendanceRecord?
        get() {
            val today = todayKey()
            attendance.firstOrNull { it.date == today }?.let { return it }
            val newest = attendance.firstOrNull() ?: return null
            val deviceDate = runCatching { java.time.LocalDate.now() }.getOrNull() ?: return null
            val recordDate = runCatching { java.time.LocalDate.parse(newest.date) }.getOrNull() ?: return null
            return newest.takeIf { kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(deviceDate, recordDate)) <= 1 }
        }

    companion object {
        val Empty = WeBootstrap(
            tenant = null, me = null, users = emptyList(), departments = emptyList(),
            conversations = emptyList(), messagesByConversation = emptyMap(), unreadTotal = 0,
            friends = emptyList(), friendRequests = emptyList(), approvals = emptyList(),
            announcements = emptyList(), todos = emptyList(), events = emptyList(),
            meetings = emptyList(), drive = emptyList(), notifications = emptyList(),
            attendance = emptyList(),
            keyDirectory = org.wepo2021.office.core.crypto.E2eKeyDirectory.Empty,
        )

        fun todayKey(): String = java.time.LocalDate.now().toString()
    }
}

internal fun JsonObject.listObjects(key: String) = arr(key).mapNotNull { it as? JsonObject }

internal fun JsonObject.primitiveString(key: String): String? =
    (this[key] as? JsonPrimitive)?.content

/** 会话解析：pinned/muted 是用户 id 数组，未读来自 unreadCounts。 */
fun WeConversation.Companion.from(obj: JsonObject, meId: String, unread: Int): WeConversation {
    val type = obj.str("type") ?: "group"
    val memberIds = obj.stringList("memberIds")
    val peerId = if (type == "direct") memberIds.firstOrNull { it != meId && it != "bot" } else null
    return WeConversation(
        id = obj.str("id", "conversationId").orEmpty(),
        name = obj.str("name", "title").orEmpty().ifBlank { "未命名会话" },
        isGroup = type == "group",
        isSystem = type == "system",
        avatarUrl = obj.str("avatarUrl", "avatar"),
        unread = unread,
        pinned = obj.stringList("pinned").contains(meId),
        muted = obj.stringList("muted").contains(meId),
        memberCount = obj.int("memberCount") ?: memberIds.size,
        memberIds = memberIds,
        peerId = peerId,
        ownerId = obj.str("ownerId"),
        adminIds = obj.stringList("adminIds"),
        announcement = obj.str("announcement"),
        description = obj.str("description"),
        allHands = obj.bool("allHands") == true,
        departmentId = obj.str("departmentId"),
        e2e = org.wepo2021.office.core.crypto.ConversationE2e.parse(obj["e2e"]),
        ai = obj.bool("ai") == true || peerId == "bot",
        watermarkBy = obj.stringList("watermarkBy"),
        e2eEnabledBy = obj.stringList("e2eEnabledBy"),
    )
}

fun WeMessage.Companion.from(obj: JsonObject, conversationId: String): WeMessage {
    val recalled = obj.bool("recalled", "isRecalled") ?: false
    val meta = obj.obj("meta")
    val type = obj.str("type") ?: "text"
    val mediaUrl = meta?.str("url", "imageUrl", "fileUrl")
    val e2eMode = obj.str("e2e")
    val encrypted = obj.bool("encrypted") == true && e2eMode != null
    // 引用预览：加密消息的 replyTo.content 是密文，不直接展示 base64
    val rawReplyPreview = (obj["replyTo"] as? JsonObject)?.str("content", "text") ?: obj.str("replyPreview")
    val replyPreview = if (encrypted && rawReplyPreview != null && rawReplyPreview.length > 48) "[加密消息]" else rawReplyPreview
    return WeMessage(
        id = obj.str("id", "messageId").orEmpty(),
        // 服务端把 clientId 存在 meta.clientId 里，顶层只有入参
        clientId = meta?.str("clientId") ?: obj.str("clientId"),
        conversationId = obj.str("conversationId") ?: conversationId,
        senderId = obj.str("senderId", "from", "userId").orEmpty(),
        senderName = obj.str("senderName", "fromName").orEmpty(),
        type = type,
        content = obj.str("content", "text").orEmpty(),
        createdAt = obj.epochMillis("createdAt", "at", "time") ?: 0L,
        state = if (recalled) MessageState.Recalled else MessageState.Sent,
        recalled = recalled,
        favorite = obj.arr("favoritedBy").isNotEmpty(),
        readBy = obj.stringList("readBy"),
        readCount = obj.int("readCount") ?: 0,
        recipientCount = obj.int("recipientCount") ?: 0,
        isRead = obj.bool("isRead") ?: false,
        replyToId = obj.str("replyToId")
            ?: (obj["replyTo"] as? JsonObject)?.str("id")
            ?: obj.str("replyTo"),
        replyPreview = replyPreview,
        mentions = obj.stringList("mentions"),
        mentionAll = obj.bool("mentionAll") ?: false,
        meta = meta,
        e2eEncrypted = encrypted,
        e2e = e2eMode,
        iv = obj.str("iv"),
        keyEnvelopes = org.wepo2021.office.core.crypto.parseDeviceEnvelopeMap(obj.obj("keyEnvelopes")),
        // 不再把每条消息的原始 JSON 挂到数据模型上：长会话/全量同步时这些引用会把整棵 JSON 树留在堆里
        mediaUrl = mediaUrl,
        fileName = meta?.str("name"),
        duration = meta?.int("duration"),
        transcript = obj.str("transcript")?.takeIf { it.isNotBlank() },
        burnAfterRead = obj.bool("burnAfterRead") == true || meta?.bool("burnAfterRead") == true,
        burned = obj.bool("burned") == true,
    )
}


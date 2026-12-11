package com.wepo.oa.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class Tenant(
    val name: String = "",
    val short: String = "",
    val sub: String = "",
    val slogan: String = "",
    val domain: String = "",
    val founded: String = ""
)

@Serializable
data class User(
    val id: String = "",
    val name: String = "",
    val username: String = "",
    val title: String = "",
    val deptId: String = "",
    val role: String = "employee",
    val employeeNo: String = "",
    val joinDate: String = "",
    val contractEnd: String? = null,
    val email: String = "",
    val phone: String = "",
    val avatarTone: Int = 0,
    val avatarUrl: String? = null,
    val coverUrl: String? = null,
    val avatarVersion: Int? = null,
    val coverVersion: Int? = null,
    val profileImageVersion: Int? = null,
    val verified: Boolean? = null,
    val gender: String? = null,
    val birthDate: String? = null,
    val status: String = "active",
    val freezeReason: String? = null,
    val frozenAt: String? = null,
    val frozenUntil: String? = null,
    val freezeDept: String? = null,
    val online: Boolean = false,
    val searchableByViewer: Boolean = true,
    val isFriend: Boolean = false,
    val storageQuota: Long? = null,
    val storageUsed: Long? = null,
    val requestStatus: String? = null,
    val settings: JsonElement? = null
)

@Serializable
data class FriendRequest(
    val id: String = "",
    val from: String = "",
    val to: String = "",
    val message: String = "",
    val status: String = "pending",
    val direction: String = "incoming",
    val fromUser: User? = null,
    val toUser: User? = null,
    val createdAt: String = "",
    val updatedAt: String? = null
)

@Serializable
data class Department(
    val id: String = "",
    val name: String = "",
    val parentId: String? = null,
    val leaderId: String? = null,
    val memberCount: Int = 0
)

@Serializable
data class E2eEnvelope(
    val iv: String = "",
    val data: String = ""
)

@Serializable
data class Conversation(
    val id: String = "",
    val type: String = "group",
    val name: String = "",
    val ownerId: String = "",
    val memberIds: List<String> = emptyList(),
    val memberCount: Int = 0,
    val adminIds: List<String> = emptyList(),
    val description: String? = null,
    val announcement: String? = null,
    val allHands: Boolean? = null,
    val departmentId: String? = null,
    val avatarVersion: Int = 0,
    val pinned: List<String> = emptyList(),
    val muted: List<String> = emptyList(),
    val createdAt: String = "",
    val e2e: JsonElement? = null
)

@Serializable
data class MessageMeta(
    val url: String? = null,
    val name: String? = null,
    val size: Long? = null,
    val ext: String? = null,
    val duration: Int? = null,
    val title: String? = null,
    val desc: String? = null,
    val action: String? = null,
    val clientId: String? = null,
    val fileId: String? = null,
    val ding: Boolean? = null,
    val width: Int? = null,
    val height: Int? = null,
    val mentions: List<String>? = null,
    val videoId: String? = null
)

@Serializable
data class Message(
    val id: String = "",
    val conversationId: String = "",
    val senderId: String = "",
    val type: String = "text",
    val content: String = "",
    val meta: MessageMeta = MessageMeta(),
    val createdAt: String = "",
    val readBy: List<String> = emptyList(),
    val readCount: Int = 0,
    val recipientCount: Int = 0,
    val isRead: Boolean = false,
    val recalled: Boolean = false,
    val replyTo: String? = null,
    val encrypted: Boolean = false,
    val iv: String? = null,
    val e2e: String? = null,
    val favoritedBy: List<String> = emptyList(),
    val favoriteAt: Map<String, String> = emptyMap()
)

@Serializable
data class Comment(
    val id: String = "",
    val userId: String = "",
    val content: String = "",
    val createdAt: String = ""
)

@Serializable
data class Moment(
    val id: String = "",
    val authorId: String = "",
    val content: String = "",
    val images: List<String> = emptyList(),
    val visibility: String = "全员可见",
    val createdAt: String = "",
    val likes: List<String> = emptyList(),
    val comments: List<Comment> = emptyList()
)

@Serializable
data class ApprovalStep(
    val name: String = "",
    val approverId: String = "",
    val status: String = "pending",
    val comment: String? = null,
    val time: String? = null
)

@Serializable
data class Approval(
    val id: String = "",
    val title: String = "",
    val type: String = "通用",
    val applicantId: String = "",
    val amount: Double? = null,
    val reason: String = "",
    val status: String = "pending",
    val revision: Int = 0,
    val steps: List<ApprovalStep> = emptyList(),
    val createdAt: String = "",
    val form: Map<String, String> = emptyMap()
)

@Serializable
data class DocumentStep(
    val name: String = "",
    val userId: String = "",
    val status: String = "waiting",
    val time: String? = null,
    val comment: String? = null,
    val signature: String? = null
)

@Serializable
data class DocumentItem(
    val id: String = "",
    val title: String = "",
    val docNo: String = "",
    val type: String = "发文",
    val secrecy: String = "内部",
    val status: String = "",
    val authorId: String = "",
    val createdAt: String = "",
    val content: String = "",
    val steps: List<DocumentStep> = emptyList(),
    val attachments: List<String> = emptyList(),
    val signature: String? = null
)

@Serializable
data class Announcement(
    val id: String = "",
    val title: String = "",
    val content: String = "",
    val authorId: String = "",
    val scope: String = "全员",
    val category: String = "公司通知",
    val pinned: Boolean = false,
    val showOnEntry: Boolean = true,
    val showOnce: Boolean = true,
    val createdAt: String = "",
    val readBy: List<String> = emptyList(),
    val shownBy: List<String> = emptyList()
)

@Serializable
data class DriveItem(
    val id: String = "",
    val name: String = "",
    val type: String = "file",
    val parentId: String? = null,
    val ownerId: String = "",
    val createdAt: String = "",
    val size: Long = 0,
    val mime: String? = null,
    val ext: String? = null,
    val storedName: String? = null,
    val visibility: String? = null,
    val source: String? = null,
    val savedToDrive: Boolean = true,
    val sha256: String? = null
)

@Serializable
data class UploadSession(
    val id: String = "",
    val name: String = "",
    val size: Long = 0,
    val received: Long = 0,
    val chunkSize: Long = 4 * 1024 * 1024,
    val status: String = "initialized",
    val source: String = "drive",
    val fileId: String = "",
    val createdAt: String = ""
)

@Serializable
data class EventItem(
    val id: String = "",
    val title: String = "",
    val start: String = "",
    val end: String = "",
    val location: String = "",
    val ownerId: String = "",
    val attendees: List<String> = emptyList(),
    val type: String = "日程"
)

@Serializable
data class Todo(
    val id: String = "",
    val title: String = "",
    val done: Boolean = false,
    val due: String = "",
    val ownerId: String = "",
    val priority: String = "medium",
    val related: String = ""
)

@Serializable
data class MeetingChat(
    val id: String = "",
    val userId: String = "",
    val name: String = "",
    val text: String = "",
    val at: String = ""
)

@Serializable
data class Meeting(
    val id: String = "",
    val title: String = "",
    val start: String = "",
    val duration: Int = 30,
    val hostId: String = "",
    val participants: List<String> = emptyList(),
    val status: String = "upcoming",
    val roomCode: String = "",
    val hasPassword: Boolean? = null,
    val kind: String? = null,
    val mode: String? = null,
    val visibility: String = "public",
    val chat: List<MeetingChat> = emptyList(),
    val notes: String? = null
)

@Serializable
data class AttendanceRecord(
    val id: String = "",
    val userId: String = "",
    val date: String = "",
    val clockIn: String? = null,
    val clockOut: String? = null,
    val status: String = "",
    val location: String = "",
    val method: String = ""
)

@Serializable
data class Notification(
    val id: String = "",
    val userId: String = "",
    val type: String = "",
    val title: String = "",
    val body: String = "",
    val read: Boolean = false,
    val createdAt: String = "",
    val link: String = "",
    val senderId: String? = null,
    val senderName: String? = null,
    val senderTitle: String? = null,
    val deptName: String? = null,
    val audioUrl: String? = null,
    val audioName: String? = null
)

@Serializable
data class AuditLog(
    val id: String = "",
    val userId: String = "",
    val action: String = "",
    val target: String = "",
    val ip: String = "",
    val createdAt: String = ""
)

@Serializable
data class Bootstrap(
    val tenant: Tenant = Tenant(),
    val me: User = User(),
    val users: List<User> = emptyList(),
    val friends: List<User> = emptyList(),
    val friendRequests: List<FriendRequest> = emptyList(),
    val departments: List<Department> = emptyList(),
    val conversations: List<Conversation> = emptyList(),
    val messages: List<Message> = emptyList(),
    val messagePageSize: Int = 50,
    val unreadCounts: Map<String, Int> = emptyMap(),
    val moments: List<Moment> = emptyList(),
    val approvals: List<Approval> = emptyList(),
    val documents: List<DocumentItem> = emptyList(),
    val announcements: List<Announcement> = emptyList(),
    val drive: List<DriveItem> = emptyList(),
    val events: List<EventItem> = emptyList(),
    val todos: List<Todo> = emptyList(),
    val meetings: List<Meeting> = emptyList(),
    val attendance: List<AttendanceRecord> = emptyList(),
    val notifications: List<Notification> = emptyList(),
    val auditLogs: List<AuditLog> = emptyList(),
    val publicKeys: Map<String, JsonElement> = emptyMap()
)

@Serializable
data class NotificationsResponse(val notifications: List<Notification> = emptyList())

@Serializable
data class LoginResponse(
    val token: String = "",
    val user: User = User()
)

@Serializable
data class ConversationResponse(val conversation: Conversation = Conversation())

@Serializable
data class MessageResponse(
    val message: Message = Message(),
    val deduped: Boolean = false
)

@Serializable
data class MessagesResponse(
    val messages: List<Message> = emptyList(),
    val hasMore: Boolean = false,
    val conversation: Conversation? = null
)

@Serializable
data class MomentResponse(val moment: Moment = Moment())

@Serializable
data class LikesResponse(val likes: List<String> = emptyList())

@Serializable
data class CommentsResponse(val comments: List<Comment> = emptyList())

@Serializable
data class ApprovalResponse(val approval: Approval = Approval())

@Serializable
data class DocumentResponse(val document: DocumentItem = DocumentItem())

@Serializable
data class AnnouncementResponse(val announcement: Announcement = Announcement())

@Serializable
data class VideoItem(
    val id: String = "",
    val video: String = "",
    val videoh: String = "",
    val desc: String = "",
    val nickname: String = "",
    val type: String = "",
    val size: Long = 0,
    val createTime: String = "",
    val likes: Int = 0,
    val favorites: Int = 0,
    val comments: Int = 0,
    val liked: Boolean = false,
    val favorited: Boolean = false,
    val views: Int = 0
)

@Serializable
data class VideoFeedResponse(
    val videos: List<VideoItem> = emptyList(),
    val poolSize: Int = 0
)

@Serializable
data class VideoToggleResponse(
    val liked: Boolean = false,
    val likes: Int = 0,
    val favorited: Boolean = false,
    val favorites: Int = 0
)

@Serializable
data class VideoComment(
    val id: String = "",
    val userId: String = "",
    val name: String = "",
    val content: String = "",
    val createdAt: String = "",
    val parentId: String? = null
)

@Serializable
data class VideoCommentsResponse(
    val comments: List<VideoComment> = emptyList(),
    val count: Int = 0,
    val comment: VideoComment = VideoComment(),
    val deleted: Int = 0
)

@Serializable
data class VideoResponse(val video: VideoItem = VideoItem())

@Serializable
data class DriveItemResponse(val item: DriveItem = DriveItem())

@Serializable
data class EventResponse(val event: EventItem = EventItem())

@Serializable
data class TodoResponse(val todo: Todo = Todo())

@Serializable
data class MeetingResponse(
    val meeting: Meeting = Meeting(),
    val added: List<String> = emptyList()
)

@Serializable
data class AttendanceResponse(
    val record: AttendanceRecord = AttendanceRecord(),
    val distance: Double? = null
)

@Serializable
data class RecordsResponse(val records: List<AttendanceRecord> = emptyList())

@Serializable
data class AuditResponse(val logs: List<AuditLog> = emptyList())

@Serializable
data class UserResponse(val user: User = User(), val initialPassword: String = "")

@Serializable
data class FriendsResponse(val friends: List<User> = emptyList())

@Serializable
data class FriendSearchResponse(val users: List<User> = emptyList())

@Serializable
data class FriendRequestsResponse(val requests: List<FriendRequest> = emptyList())

@Serializable
data class FriendRequestResponse(val request: FriendRequest = FriendRequest())

@Serializable
data class UploadInitResponse(val upload: UploadSession = UploadSession(), val maxFileSize: Long = 15L * 1024 * 1024 * 1024)

@Serializable
data class UploadStatusResponse(val upload: UploadSession = UploadSession())

@Serializable
data class UploadCompleteResponse(val item: DriveItem = DriveItem(), val upload: UploadSession = UploadSession())

@Serializable
data class RegisterLink(
    val id: String = "",
    val url: String = "",
    val createdAt: String = "",
    val expiresAt: String = "",
    val maxUses: Int = 0,
    val usedCount: Int = 0,
    val deptId: String = "",
    val title: String = "",
    val name: String = "",
    val status: String = ""
)

@Serializable
data class RegisterLinksResponse(val links: List<RegisterLink> = emptyList())

@Serializable
data class RegisterLinkResponse(val link: RegisterLink = RegisterLink())

@Serializable
data class AccelSessionResponse(
    val token: String = "",
    val account: AccelAccount = AccelAccount()
)

@Serializable
data class DepartmentResponse(val department: Department = Department())

@Serializable
data class AdminStats(
    val users: Int = 0,
    val departments: Int = 0,
    val conversations: Int = 0,
    val groups: Int = 0,
    val messages: Int = 0,
    val pendingApprovals: Int = 0,
    val pendingDocuments: Int = 0,
    val storage: Long = 0,
    val online: Int = 0,
    val audit: Int = 0
)

@Serializable
data class AuditPage(
    val logs: List<AuditLog> = emptyList(),
    val total: Int = 0,
    val limit: Int = 100,
    val offset: Int = 0
)

@Serializable
data class SearchResult(
    val contacts: List<User> = emptyList(),
    val messages: List<Message> = emptyList(),
    val documents: List<DocumentItem> = emptyList(),
    val announcements: List<Announcement> = emptyList(),
    val files: List<DriveItem> = emptyList(),
    val approvals: List<Approval> = emptyList()
)

@Serializable
data class VersionInfo(
    val platform: String = "android",
    val versionCode: Int = 0,
    val versionName: String = "",
    val apkUrl: String = "",
    val size: Long = 0,
    val sha256: String = "",
    val notes: String = "",
    val force: Boolean = false,
    val minSupportedVersionCode: Int = 1,
    val publishedAt: String? = null
)

@Serializable
data class PongResponse(val type: String = "", val at: String = "")

@Serializable
data class SessionInfo(
    val id: String = "",
    val createdAt: String = "",
    val expiresAt: String = "",
    val userAgent: String = "",
    val ip: String = "",
    val current: Boolean = false
)

@Serializable
data class SessionsResponse(val sessions: List<SessionInfo> = emptyList())

@Serializable
data class SimpleOk(val ok: Boolean = false)

@Serializable
data class WsEvent(
    val type: String = "",
    @SerialName("conversationId") val conversationId: String? = null,
    val message: Message? = null,
    val moment: Moment? = null,
    val approval: Approval? = null,
    val announcement: Announcement? = null,
    val meeting: Meeting? = null,
    val notification: Notification? = null,
    val userId: String? = null,
    val at: String? = null
)

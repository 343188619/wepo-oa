package org.wepo2021.office.navigation

import kotlinx.serialization.Serializable

@Serializable
data object MessagesRoute

@Serializable
data class ChatRoute(val conversationId: String, val highlightMessageId: String? = null)

/** 内嵌 WebView 的通话 / 视频会议页（/call/:callId、/meetings/:id）。 */
@Serializable
data class WebRoomRoute(val url: String, val immersive: Boolean = false)

/** 原生通话界面：底层 WebView 跑 WebRTC，上层原生绘制头像/资料/时长/控制/录音。 */
@Serializable
data class CallRoute(
    val callId: String,
    val peerId: String,
    val peerName: String = "",
    val peerTitle: String = "",
    val peerDept: String = "",
    val peerAvatar: String? = null,
    val mode: String = "audio",
    val role: String = "caller",
    /** 单聊会话 id：主叫 90 秒无人接听时用于发送未接来电卡片。 */
    val conversationId: String = "",
)

/** 黑名单管理。 */
@Serializable
data object BlacklistRoute

@Serializable
data object NotificationsRoute

@Serializable
data object ContactsRoute

@Serializable
data class UserDetailRoute(val userId: String)

@Serializable
data object WorkbenchRoute

@Serializable
data object AnnouncementsRoute

@Serializable
data class AnnouncementDetailRoute(val announcementId: String)

@Serializable
data object ScheduleRoute

@Serializable
data object SearchRoute

@Serializable
data object MeRoute

/** 全球加速（WEPO GLOBAL）：账号授权、分流模式、线路选择、连接/断开与流量面板；autoStart 用于快捷入口。 */
@Serializable
data class AccelRoute(val autoStart: Boolean = false)

/** 关于页：应用/组织信息、联系方式与三份协议全文。 */
@Serializable
data object AboutRoute

@Serializable
data object AttendanceRoute

@Serializable
data object ApprovalsRoute

@Serializable
data class ApprovalDetailRoute(val approvalId: String)

@Serializable
data object DriveRoute

@Serializable
data object MeetingsRoute

@Serializable
data object MomentsRoute

/** 公文流转列表；docId 非空时进入后直接打开该公文详情。 */
@Serializable
data class DocumentsRoute(val docId: String? = null)

@Serializable
data class MeetingDetailRoute(val meetingId: String)

@Serializable
data object ProfileEditRoute

@Serializable
data object SessionsRoute

@Serializable
data object PasswordRoute

/** 运营落地页 / 远程活动网页（热更新配置中的链接跳转目标）。 */
@Serializable
data class HotWebRoute(val url: String, val title: String = "")

/** 图片/视频/文件预览：url 为服务端相对路径或绝对地址。 */
@Serializable
data class MediaViewerRoute(
    val url: String,
    val kind: String,
    val name: String = "",
)

/** 群管理：改群名/群公告、成员与管理员管理、邀请、解散与退群。 */
@Serializable
data class GroupManageRoute(val conversationId: String)

/** 群成员整页列表：成员较多时从群更多面板展开，支持搜索。 */
@Serializable
data class GroupMembersRoute(val conversationId: String)

/** 新建群聊：先选成员再命名。 */
@Serializable
data object CreateGroupRoute

/** 系统分享到维科办公：展示分享内容并选择会话/好友/群聊发送。 */
@Serializable
data object ShareTargetRoute

/** 管理后台：管理员与高管专属（成员、组织、注册链接、浏览记录、审计日志）。 */
@Serializable
data object AdminConsoleRoute

/** 人事中心：管理员、高管与人事线成员专属（员工档案、合同、人事异动流程）。 */
@Serializable
data object HrCenterRoute
